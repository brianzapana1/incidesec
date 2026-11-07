package com.incidesec.backend.seguridad;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.sql.Timestamp;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import com.incidesec.backend.seguridad.servicio.SesionService;

/** Expiracion por inactividad deslizante, techo absoluto y limpieza de sesiones vencidas (ventana por defecto: 30 min). */
class SesionesIT extends IntegracionBase {

    @Autowired SesionService sesionService;

    private String bearer(String t) {
        return "Bearer " + t;
    }

    private Instant expira(UUID usuario) {
        return jdbc.queryForObject("SELECT expira_at FROM sesiones WHERE usuario_id = ?", Timestamp.class, usuario).toInstant();
    }

    @Test
    void laSesionNaceConVentanaDeInactividadYNoConElTechoAbsoluto() throws Exception {
        UsuarioPrueba u = crearUsuario(crearOrg());
        login(u.dominio(), u.correo(), u.password(), ipAleatoria()).andExpect(status().isOk())
                .andExpect(jsonPath("$.expiresIn").value(480 * 60));
        long minutos = jdbc.queryForObject("SELECT extract(epoch FROM (expira_at - creada_at))::bigint / 60 FROM sesiones WHERE usuario_id = ?",
                Long.class, u.id());
        assertTrue(minutos >= 29 && minutos <= 30, "ventana de inactividad inesperada: " + minutos + " min");
    }

    @Test
    void usarLaSesionConPocaVentanaRestanteLaRenuevaSinPasarDelTecho() throws Exception {
        UsuarioPrueba u = crearUsuario(crearOrg());
        String token = token(u);
        jdbc.update("UPDATE sesiones SET expira_at = now() + interval '20 seconds' WHERE usuario_id = ?", u.id());

        mvc.perform(get("/api/auth/me").header("Authorization", bearer(token))).andExpect(status().isOk());

        Instant nueva = expira(u.id());
        assertTrue(nueva.isAfter(Instant.now().plus(25, ChronoUnit.MINUTES)), "no se renovo: " + nueva);
        Instant techo = jdbc.queryForObject("SELECT creada_at + interval '480 minutes' FROM sesiones WHERE usuario_id = ?",
                Timestamp.class, u.id()).toInstant();
        assertFalse(nueva.isAfter(techo.plusSeconds(1)), "supero el techo absoluto");
    }

    @Test
    void noEscribeEnCadaPeticionSiLaVentanaTodaviaEsAmplia() throws Exception {
        UsuarioPrueba u = crearUsuario(crearOrg());
        String token = token(u);
        jdbc.update("UPDATE sesiones SET expira_at = now() + interval '25 minutes' WHERE usuario_id = ?", u.id());
        Instant antes = expira(u.id());
        for (int i = 0; i < 3; i++) mvc.perform(get("/api/auth/me").header("Authorization", bearer(token))).andExpect(status().isOk());
        assertEquals(antes, expira(u.id()));
    }

    @Test
    void unaSesionRevocadaNoSeReactivaAlUsarla() throws Exception {
        UsuarioPrueba u = crearUsuario(crearOrg());
        String token = token(u);
        jdbc.update("UPDATE sesiones SET revocada_at = now() WHERE usuario_id = ?", u.id());
        mvc.perform(get("/api/auth/me").header("Authorization", bearer(token))).andExpect(status().isUnauthorized());
        assertTrue(jdbc.queryForObject("SELECT revocada_at IS NOT NULL FROM sesiones WHERE usuario_id = ?", Boolean.class, u.id()));
    }

    @Test
    void laLimpiezaEliminaSoloSesionesMuertasHaceMasDeLaRetencion() {
        OrgPrueba org = crearOrg();
        UsuarioPrueba u = crearUsuario(org);
        UUID vencidaVieja = insertarSesion(org, u, "now() - interval '40 days'", "now() - interval '39 days'", null);
        UUID revocadaVieja = insertarSesion(org, u, "now() - interval '40 days'", "now() + interval '1 hour'", "now() - interval '35 days'");
        UUID vencidaReciente = insertarSesion(org, u, "now() - interval '2 days'", "now() - interval '1 day'", null);
        UUID activa = insertarSesion(org, u, "now() - interval '1 minute'", "now() + interval '1 hour'", null);
        int auditoriaAntes = jdbc.queryForObject("SELECT count(*) FROM eventos_auditoria", Integer.class);

        int eliminadas = sesionService.limpiarVencidas(Instant.now());

        assertTrue(eliminadas >= 2);
        assertEquals(0, existe(vencidaVieja));
        assertEquals(0, existe(revocadaVieja));
        assertEquals(1, existe(vencidaReciente));
        assertEquals(1, existe(activa));
        assertTrue(jdbc.queryForObject("SELECT count(*) FROM eventos_auditoria", Integer.class) >= auditoriaAntes, "la limpieza no debe tocar la auditoria");
    }

    @Test
    void laLimpiezaNuncaTocaSesionesDeOtraOrganizacionVigentes() {
        OrgPrueba a = crearOrg();
        OrgPrueba b = crearOrg();
        UUID activaB = insertarSesion(b, crearUsuario(b), "now() - interval '1 minute'", "now() + interval '1 hour'", null);
        sesionService.limpiarVencidas(Instant.now());
        assertEquals(1, existe(activaB));
        assertTrue(a.id() != null);
    }

    private UUID insertarSesion(OrgPrueba org, UsuarioPrueba u, String creada, String expira, String revocada) {
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO sesiones (id, organizacion_id, usuario_id, token_hash, creada_at, expira_at, revocada_at) VALUES (?, ?, ?, ?, "
                + creada + ", " + expira + ", " + (revocada == null ? "NULL" : revocada) + ")",
                id, org.id(), u.id(), UUID.randomUUID().toString().replace("-", "") + UUID.randomUUID().toString().replace("-", ""));
        return id;
    }

    private int existe(UUID sesion) {
        return jdbc.queryForObject("SELECT count(*) FROM sesiones WHERE id = ?", Integer.class, sesion);
    }
}
