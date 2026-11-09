package com.incidesec.backend.seguridad;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Instant;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import com.incidesec.backend.seguridad.entidad.Organizacion;
import com.incidesec.backend.seguridad.entidad.Usuario;
import com.incidesec.backend.seguridad.servicio.EmisorSesion;
import com.incidesec.backend.seguridad.web.ApiException;

/**
 * M2: el login (validacion de clave + emision de sesion) no puede producir una sesion valida con una clave ya reemplazada.
 * Determinista: la sincronizacion es por latches y por la espera REAL del bloqueo en PostgreSQL (pg_stat_activity), sin sleeps fijos.
 */
class SesionConcurrenciaIT extends IntegracionBase {

    @Autowired EmisorSesion emisor;
    @Autowired PlatformTransactionManager tm;
    @Autowired com.incidesec.backend.seguridad.repositorio.SesionRepository repoSesiones;

    private int sesiones(UUID usuario) {
        return jdbc.queryForObject("SELECT count(*) FROM sesiones WHERE usuario_id = ?", Integer.class, usuario);
    }

    private Organizacion org(UUID id) {
        return organizaciones.findByIdAndDeletedAtIsNull(id).orElseThrow();
    }

    @Test
    void rotarEsCompareAndSetSobreElHashAnterior_laSegundaRotacionConElMismoHashNoActualiza() throws Exception {
        UsuarioPrueba u = crearUsuario(crearOrg());
        String viejo = com.incidesec.backend.seguridad.servicio.TokenService.hash(token(u));
        UUID id = jdbc.queryForObject("SELECT id FROM sesiones WHERE token_hash = ?", UUID.class, viejo);
        String h1 = com.incidesec.backend.seguridad.servicio.TokenService.hash(com.incidesec.backend.seguridad.servicio.TokenService.generar());
        String h2 = com.incidesec.backend.seguridad.servicio.TokenService.hash(com.incidesec.backend.seguridad.servicio.TokenService.generar());
        assertEquals(1, transaccion(() -> repoSesiones.rotar(id, u.orgId(), viejo, h1)));
        assertEquals(0, transaccion(() -> repoSesiones.rotar(id, u.orgId(), viejo, h2)), "la peticion paralela ya roto: no se pisa");
        assertEquals(h1, jdbc.queryForObject("SELECT token_hash FROM sesiones WHERE id = ?", String.class, id));
    }

    private <T> T transaccion(java.util.function.Supplier<T> s) {
        return new TransactionTemplate(tm).execute(st -> s.get());
    }

    @Test
    void emitirConElHashYaReemplazadoSeRechazaYNoCreaSesion() throws Exception {
        UsuarioPrueba u = crearUsuario(crearOrg());
        Usuario obsoleto = usuarios.findByIdAndOrganizacionIdAndDeletedAtIsNull(u.id(), u.orgId()).orElseThrow(); // hash que "valido" el login
        String t = token(u); // sesion previa
        mvc.perform(post("/api/auth/password").header("Authorization", "Bearer " + t).contentType(MediaType.APPLICATION_JSON)
                .content(JSON.writeValueAsString(Map.of("passwordActual", u.password(), "passwordNueva", "Clave-" + UUID.randomUUID()))))
                .andExpect(status().isNoContent());
        int antes = sesiones(u.id());
        ApiException e = assertThrows(ApiException.class, () -> emisor.emitir(org(u.orgId()), obsoleto));
        assertEquals("CREDENCIALES_INVALIDAS", e.getCodigo());
        assertEquals(antes, sesiones(u.id()));
    }

    @Test
    void laEmisionEsperaElBloqueoDelCambioYDespuesSeRechaza() throws Exception {
        UsuarioPrueba u = crearUsuario(crearOrg());
        Usuario obsoleto = usuarios.findByIdAndOrganizacionIdAndDeletedAtIsNull(u.id(), u.orgId()).orElseThrow();
        Organizacion organizacion = org(u.orgId());
        int antes = sesiones(u.id());
        CountDownLatch bloqueado = new CountDownLatch(1);
        CountDownLatch soltar = new CountDownLatch(1);
        TransactionTemplate tx = new TransactionTemplate(tm);
        // A: cambio de clave en curso (fila bloqueada, aun sin confirmar)
        CompletableFuture<Void> cambio = CompletableFuture.runAsync(() -> tx.executeWithoutResult(s -> {
            Usuario a = usuarios.bloquear(u.id(), u.orgId()).orElseThrow();
            a.setPasswordHash(encoder.encode("Otra-" + UUID.randomUUID()));
            a.setPasswordCambiadaAt(Instant.now());
            usuarios.saveAndFlush(a);
            bloqueado.countDown();
            try {
                assertTrue(soltar.await(20, TimeUnit.SECONDS));
            } catch (InterruptedException ex) {
                Thread.currentThread().interrupt();
            }
        }));
        assertTrue(bloqueado.await(20, TimeUnit.SECONDS));
        // B: emision con el hash obsoleto; debe quedar esperando el bloqueo
        CompletableFuture<Object> emision = CompletableFuture.supplyAsync(() -> {
            try {
                return emisor.emitir(organizacion, obsoleto);
            } catch (ApiException ex) {
                return ex;
            }
        });
        esperarBloqueoReal();
        assertTrue(!emision.isDone(), "la emision debe esperar el bloqueo de la fila del usuario");
        soltar.countDown();
        cambio.get(20, TimeUnit.SECONDS);
        Object resultado = emision.get(20, TimeUnit.SECONDS);
        assertTrue(resultado instanceof ApiException, "tras el cambio, la emision con la clave vieja se rechaza");
        assertEquals("CREDENCIALES_INVALIDAS", ((ApiException) resultado).getCodigo());
        assertEquals(antes, sesiones(u.id()));
    }

    @Test
    void sinCambioConcurrenteLaEmisionFunciona() {
        UsuarioPrueba u = crearUsuario(crearOrg());
        Usuario vigente = usuarios.findByIdAndOrganizacionIdAndDeletedAtIsNull(u.id(), u.orgId()).orElseThrow();
        int antes = sesiones(u.id());
        emisor.emitir(org(u.orgId()), vigente);
        assertEquals(antes + 1, sesiones(u.id()));
    }

    /** Espera (con tope) a que exista una consulta FOR UPDATE esperando un bloqueo: evidencia real de serializacion. */
    private void esperarBloqueoReal() throws InterruptedException, ExecutionException {
        long limite = System.nanoTime() + TimeUnit.SECONDS.toNanos(15);
        while (System.nanoTime() < limite) {
            Integer n = jdbc.queryForObject("SELECT count(*) FROM pg_stat_activity WHERE datname = current_database() "
                    + "AND wait_event_type = 'Lock' AND query ILIKE '%usuarios%' AND query ILIKE '%for%update%'", Integer.class);
            if (n != null && n > 0) return;
            Thread.sleep(10); // sondeo de una condicion externa con tope, no una espera fija
        }
        throw new AssertionError("no se observo la espera de bloqueo en PostgreSQL");
    }
}
