package com.incidesec.backend.seguridad;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.env.Environment;
import org.springframework.dao.DataAccessException;

import com.incidesec.backend.seguridad.config.SeguridadProperties;
import com.incidesec.backend.seguridad.config.SeguridadProperties.Bootstrap;
import com.incidesec.backend.seguridad.servicio.AuditoriaService;
import com.incidesec.backend.seguridad.servicio.BootstrapService;
import com.incidesec.backend.seguridad.servicio.BootstrapService.Resultado;

/** RNF-04 (auditoria append-only) y bootstrap controlado, ambos contra Incidesec_test. */
class AuditoriaBootstrapIT extends IntegracionBase {

    @Autowired BootstrapService bootstrap;
    @Autowired AuditoriaService auditoria;
    @Autowired SeguridadProperties props;
    @Autowired Environment env;

    @Test
    void elBootstrapEstaApagadoPorDefectoYEnElPerfilDePruebas() {
        assertFalse(props.bootstrap().enabled());
        assertFalse(env.getProperty("incidesec.bootstrap.enabled", Boolean.class, false));
    }

    @Test
    void eventoDeAuditoriaNoSePuedeModificarNiEliminar() {
        OrgPrueba org = crearOrg();
        auditoria.registrar(org.id(), null, "PRUEBA_INMUTABLE", "organizacion", org.id(), "PRUEBA");
        UUID id = jdbc.queryForObject("SELECT id FROM eventos_auditoria WHERE organizacion_id = ?", UUID.class, org.id());
        assertNotNull(id);
        assertThrows(DataAccessException.class, () -> jdbc.update("UPDATE eventos_auditoria SET accion = 'X' WHERE id = ?", id));
        assertThrows(DataAccessException.class, () -> jdbc.update("DELETE FROM eventos_auditoria WHERE id = ?", id));
        assertEquals("PRUEBA_INMUTABLE", jdbc.queryForObject("SELECT accion FROM eventos_auditoria WHERE id = ?", String.class, id));
    }

    @Test
    void auditoriaRechazaMotivosQueNoSonLiteralesInternos() {
        OrgPrueba org = crearOrg();
        // Un motivo con comillas (posible inyeccion de JSON) no se escribe y el evento no se crea.
        auditoria.registrar(org.id(), null, "PRUEBA", "organizacion", org.id(), "x\",\"y\":\"z");
        assertEquals(0, jdbc.queryForObject("SELECT count(*) FROM eventos_auditoria WHERE organizacion_id = ?", Integer.class, org.id()));
    }

    @Test
    void bootstrapCreaOrganizacionRolPermisosYAdministradorQuePuedeEntrar() throws Exception {
        String sufijo = aleatorio();
        String dominio = "bs-" + sufijo + ".example";
        String correo = "admin@" + dominio;
        String clave = "Bs-" + UUID.randomUUID();
        Bootstrap p = new Bootstrap(true, dominio, null, "Org Bootstrap " + sufijo, correo, "Admin", clave);

        Resultado r = bootstrap.ejecutar(p);
        assertTrue(r.organizacionCreada());
        assertTrue(r.adminCreado());

        String token = token(new UsuarioPrueba(r.adminId(), r.organizacionId(), dominio, correo, clave));
        mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get("/api/admin/usuarios")
                .header("Authorization", "Bearer " + token)).andExpect(status().isOk());
        assertEquals(Permisos.CATALOGO.size(), jdbc.queryForObject(
                "SELECT count(*) FROM rol_permisos WHERE organizacion_id = ?", Integer.class, r.organizacionId()));
        List<String> acciones = jdbc.queryForList(
                "SELECT despues->>'motivo' FROM eventos_auditoria WHERE organizacion_id = ? AND accion = 'BOOTSTRAP'",
                String.class, r.organizacionId());
        assertTrue(acciones.containsAll(List.of("ORGANIZACION_CREADA", "ROL_CREADO", "ADMIN_CREADO")), acciones.toString());
        assertFalse(acciones.toString().contains(clave));
    }

    @Test
    void bootstrapEsIdempotenteYNoToca_unAdministradorExistente() throws Exception {
        String dominio = "bi-" + aleatorio() + ".example";
        String correo = "admin@" + dominio;
        String claveOriginal = "Bs-" + UUID.randomUUID();
        Resultado primero = bootstrap.ejecutar(new Bootstrap(true, dominio, null, "Org Idem", correo, "Admin", claveOriginal));

        // Segunda ejecucion con OTRA contrasena: no crea nada nuevo ni cambia la clave existente.
        Resultado segundo = bootstrap.ejecutar(new Bootstrap(true, dominio, null, "Org Idem", correo, "Admin", "Otra-" + UUID.randomUUID()));
        assertEquals(primero.organizacionId(), segundo.organizacionId());
        assertEquals(primero.adminId(), segundo.adminId());
        assertFalse(segundo.organizacionCreada());
        assertFalse(segundo.adminCreado());
        assertEquals(1, jdbc.queryForObject("SELECT count(*) FROM usuarios WHERE organizacion_id = ?", Integer.class, primero.organizacionId()));
        assertEquals(1, jdbc.queryForObject("SELECT count(*) FROM roles WHERE organizacion_id = ?", Integer.class, primero.organizacionId()));
        assertEquals(1, jdbc.queryForObject("SELECT count(*) FROM usuario_roles WHERE organizacion_id = ?", Integer.class, primero.organizacionId()));
        login(dominio, correo, claveOriginal, ipAleatoria()).andExpect(status().isOk());
    }

    @Test
    void reiniciarConElBootstrapEncendidoNoRestauraElRolAdminDeUnaDegradacionDeliberada() {
        String dominio = "bd-" + aleatorio() + ".example";
        String correo = "admin@" + dominio;
        String clave = "Bs-" + UUID.randomUUID();
        Bootstrap p = new Bootstrap(true, dominio, null, "Org Degradacion", correo, "Admin", clave);
        Resultado r = bootstrap.ejecutar(p);

        // Se crea un segundo admin y se degrada al original (como haria un administrador por la API).
        OrgPrueba orgPrueba = new OrgPrueba(r.organizacionId(), dominio);
        UUID rolAdmin = jdbc.queryForObject("SELECT id FROM roles WHERE organizacion_id = ? AND lower(codigo) = 'admin'", UUID.class, r.organizacionId());
        UsuarioPrueba segundo = tx(() -> {
            var u = usuarios.saveAndFlush(new com.incidesec.backend.seguridad.entidad.Usuario(
                    r.organizacionId(), "otro@" + dominio, "Otro", encoder.encode("Bs-" + UUID.randomUUID())));
            usuarios.asignarRol(r.organizacionId(), u.getId(), rolAdmin);
            return new UsuarioPrueba(u.getId(), r.organizacionId(), dominio, u.getCorreo(), "");
        });
        jdbc.update("DELETE FROM usuario_roles WHERE usuario_id = ?", r.adminId());

        bootstrap.ejecutar(p); // "reinicio" con el bootstrap aun encendido
        assertEquals(0, jdbc.queryForObject("SELECT count(*) FROM usuario_roles WHERE usuario_id = ?", Integer.class, r.adminId()));
        assertEquals(1, jdbc.queryForObject("SELECT count(*) FROM usuario_roles WHERE usuario_id = ?", Integer.class, segundo.id()));
        assertNotNull(orgPrueba);
    }

    @Test
    void bootstrapRecuperaElRolAdminSiLaOrganizacionSeQuedoSinAdministradores() {
        String dominio = "bf-" + aleatorio() + ".example";
        Bootstrap p = new Bootstrap(true, dominio, null, "Org Recuperacion", "admin@" + dominio, "Admin", "Bs-" + UUID.randomUUID());
        Resultado r = bootstrap.ejecutar(p);
        jdbc.update("DELETE FROM usuario_roles WHERE usuario_id = ?", r.adminId()); // edicion manual en BD: sin admins
        bootstrap.ejecutar(p);
        assertEquals(1, jdbc.queryForObject("SELECT count(*) FROM usuario_roles WHERE usuario_id = ?", Integer.class, r.adminId()));
    }

    @Test
    void bootstrapRechazaClavesDebilesSinCrearNada() {
        String dominio = "bw-" + aleatorio() + ".example";
        assertThrows(IllegalStateException.class,
                () -> bootstrap.ejecutar(new Bootstrap(true, dominio, null, "Org Debil", "admin@" + dominio, "Admin", "corta")));
        assertEquals(0, organizaciones.findAll().stream().filter(o -> dominio.equals(o.getDominio())).count());
    }

    @Test
    void bootstrapConOrganizacionInexistenteFallaSinCrearNada() {
        String dominio = "br-" + aleatorio() + ".example";
        assertThrows(IllegalStateException.class, () -> bootstrap.ejecutar(
                new Bootstrap(true, null, UUID.randomUUID().toString(), null, "admin@" + dominio, "Admin", "Bs-" + UUID.randomUUID())));
        assertEquals(0, jdbc.queryForObject("SELECT count(*) FROM usuarios WHERE correo = ?", Integer.class, "admin@" + dominio));
    }
}
