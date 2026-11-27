package com.incidesec.backend.plataforma;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicReference;

import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.transaction.support.TransactionTemplate;

import com.incidesec.backend.plataforma.repositorio.PlataformaRepositorio;
import com.incidesec.backend.plataforma.servicio.EnvioInvitacion;
import com.incidesec.backend.plataforma.servicio.InvitacionService;
import com.incidesec.backend.plataforma.servicio.PlataformaService;
import com.incidesec.backend.seguridad.mfa.Base32;
import com.incidesec.backend.seguridad.mfa.MfaCripto;
import com.incidesec.backend.seguridad.mfa.Totp;
import com.incidesec.backend.seguridad.servicio.LimitadorLogin;
import com.incidesec.backend.seguridad.web.ApiException;

/**
 * Servicios REALES del plano de plataforma contra PostgreSQL en la base TEMPORAL incidesec_plataforma_tmp (41 tablas + V6 PROPUESTA),
 * creada por scripts/ensayo-plataforma.ps1 Crear. NO usa Spring ni toca Incidesec_test/incidesec_dev: comprueba current_database() y se
 * omite si INCIDESEC_PLATAFORMA_TMP_URL no esta definida. MfaCripto y el limitador son dobles (el cifrado AES real se prueba en MfaCriptoTest).
 */
@Tag("integration")
class PlataformaBdTemporalIT {

    private static JdbcTemplate jdbc;
    private static PlataformaRepositorio repo;
    private static PlataformaService plataforma;
    private static InvitacionService invitaciones;
    private static final List<String> ENLACES = new CopyOnWriteArrayList<>();
    private static final AtomicReference<RuntimeException> FALLO_SMTP = new AtomicReference<>();
    private static final BCryptPasswordEncoder ENCODER = new BCryptPasswordEncoder(4);

    @BeforeAll
    static void base() {
        String url = System.getenv("INCIDESEC_PLATAFORMA_TMP_URL");
        Assumptions.assumeTrue(url != null && !url.isBlank(), "PlataformaBdTemporalIT omitida: ejecute scripts/ensayo-plataforma.ps1 Crear");
        DriverManagerDataSource ds = new DriverManagerDataSource(url, System.getenv("INCIDESEC_TEST_DB_USER"), System.getenv("INCIDESEC_TEST_DB_PASSWORD"));
        jdbc = new JdbcTemplate(ds);
        String db = jdbc.queryForObject("SELECT current_database()", String.class);
        // solo bases temporales: la de ensayo-plataforma.ps1, la de ensayo-v6-v7.ps1 o la de reconstruir-bd.ps1 (nombre unico)
        assertTrue(db.equals("incidesec_plataforma_tmp") || db.matches("incidesec_ensayo_v67_[a-z0-9]{8}") || db.matches("incidesec_recon_[a-z0-9]{8}"),
                "solo la base temporal: " + db);
        repo = new PlataformaRepositorio(jdbc);
        assertTrue(repo.esquemaDisponible());
        MfaCripto cripto = mock(MfaCripto.class);
        when(cripto.cifrar(any(), any(), any())).thenAnswer(i -> i.getArgument(0));
        when(cripto.descifrar(any(), any(), any())).thenAnswer(i -> i.getArgument(0));
        LimitadorLogin limitador = mock(LimitadorLogin.class);
        when(limitador.reservarTodos(anyList())).thenReturn(0L);
        TransactionTemplate tx = new TransactionTemplate(new DataSourceTransactionManager(ds));
        EnvioInvitacion envio = (correo, org, enlace, vigencia) -> {
            if (FALLO_SMTP.get() != null) throw FALLO_SMTP.get();
            ENLACES.add(enlace);
        };
        plataforma = new PlataformaService(repo, ENCODER, cripto, limitador, tx, envio, "https://demo.incidesec.invalid", Duration.ofHours(72),
                Duration.ofMinutes(120));
        invitaciones = new InvitacionService(repo, ENCODER, limitador, tx);
    }

    private static String ultimoToken() {
        String e = ENLACES.get(ENLACES.size() - 1);
        assertTrue(e.startsWith("https://demo.incidesec.invalid/activar#t="), "enlace con origen configurado y token en el fragmento");
        return e.substring(e.indexOf("#t=") + 3);
    }

    private static String codigo(String secretoBase32, long desfase) {
        return Totp.generar(Base32.decodificar(secretoBase32), Totp.paso(Instant.now()) + desfase);
    }

    private static String codigoError(Runnable r) {
        return assertThrows(ApiException.class, r::run).getCodigo();
    }

    /** SUPERADMIN activo listo para operar (bootstrap -> inscripcion TOTP -> confirmacion con contrasena nueva -> sesion). */
    private static PlataformaRepositorio.Admin superadmin() {
        String correo = "op-" + UUID.randomUUID().toString().substring(0, 8) + "@incidesec.invalid";
        repo.crearAdmin(correo, "Operador", ENCODER.encode("Temporal-Bootstrap-2026"), null);
        var ins = plataforma.inscribir(correo, "Temporal-Bootstrap-2026", "127.0.0.1");
        plataforma.confirmar(correo, "Temporal-Bootstrap-2026", "Nueva-Clave-Segura-2026!", codigo(ins.secretoBase32(), 0), "127.0.0.1");
        String token = plataforma.iniciarSesion(correo, "Nueva-Clave-Segura-2026!", codigo(ins.secretoBase32(), 1), "127.0.0.1");
        return plataforma.sesion(token).orElseThrow();
    }

    @Test
    void elAltaVencidaNoSeCompletaConLaTemporalYSoloLaRenuevaElBootstrap() {
        superadmin(); // garantiza un ACTIVO en la base temporal
        String correo = "op-" + UUID.randomUUID().toString().substring(0, 8) + "@incidesec.invalid";
        repo.crearAdmin(correo, "Operador", ENCODER.encode("Temporal-Bootstrap-2026"), null);
        var ins = plataforma.inscribir(correo, "Temporal-Bootstrap-2026", "127.0.0.1");
        jdbc.update("UPDATE administradores_plataforma SET created_at = now() - interval '61 minutes' WHERE correo = ?", correo);
        // auditoria A1: pasada la ventana, la contrasena temporal ya no permite inscribir ni confirmar (401 generico, evento auditado)
        assertEquals("PLATAFORMA_CREDENCIALES_INVALIDAS", codigoError(() -> plataforma.inscribir(correo, "Temporal-Bootstrap-2026", "127.0.0.1")));
        assertEquals("PLATAFORMA_CREDENCIALES_INVALIDAS", codigoError(() -> plataforma.confirmar(correo, "Temporal-Bootstrap-2026", "Nueva-Clave-Segura-2026!",
                codigo(ins.secretoBase32(), 0), "127.0.0.1")));
        assertEquals("PENDIENTE_MFA", repo.adminPorCorreo(correo).orElseThrow().estado());
        assertTrue(jdbc.queryForObject("SELECT count(*) FROM eventos_plataforma e JOIN administradores_plataforma a ON a.id = e.administrador_id "
                + "WHERE a.correo = ? AND e.accion = 'SUPERADMIN_ALTA_VENCIDA'", Integer.class, correo) >= 2);
        // con un administrador ACTIVO el bootstrap no renueva nada
        assertFalse(repo.renovarAltaVencida(correo, ENCODER.encode("Otra-Temporal-2026-x"), PlataformaService.VENTANA_ALTA));
        // sin ningun ACTIVO (simulado en una transaccion que se revierte) renueva: contrasena nueva, semilla descartada y ventana reiniciada
        TransactionTemplate tx = new TransactionTemplate(new DataSourceTransactionManager(jdbc.getDataSource()));
        tx.executeWithoutResult(st -> {
            jdbc.execute("SET LOCAL session_replication_role = replica"); // solo aqui: permite suspender a todos dentro de la transaccion revertida
            jdbc.update("UPDATE administradores_plataforma SET estado = 'SUSPENDIDO' WHERE estado = 'ACTIVO'");
            assertTrue(repo.renovarAltaVencida(correo, ENCODER.encode("Otra-Temporal-2026-x"), PlataformaService.VENTANA_ALTA));
            PlataformaRepositorio.Admin a = repo.adminPorCorreo(correo).orElseThrow();
            assertTrue(a.totpCifrado() == null && a.creadoAt().isAfter(Instant.now().minusSeconds(60)));
            assertTrue(ENCODER.matches("Otra-Temporal-2026-x", a.passwordHash()));
            assertFalse(a.toString().contains(a.passwordHash()), "toString sin el hash");
            assertFalse(repo.renovarAltaVencida(correo, ENCODER.encode("Tercera-Temporal-2026"), PlataformaService.VENTANA_ALTA), "vigente: no se renueva");
            st.setRollbackOnly();
        });
    }

    @Test
    void superadminExigeTotpNoReutilizaCodigosYLaTemporalDejaDeServir() {
        String correo = "op-" + UUID.randomUUID().toString().substring(0, 8) + "@incidesec.invalid";
        repo.crearAdmin(correo, "Operador", ENCODER.encode("Temporal-Bootstrap-2026"), null);
        assertEquals("PLATAFORMA_CREDENCIALES_INVALIDAS", codigoError(() -> plataforma.iniciarSesion(correo, "Temporal-Bootstrap-2026", "123456", "127.0.0.1")),
                "sin TOTP inscrito no hay sesion");
        var ins = plataforma.inscribir(correo, "Temporal-Bootstrap-2026", "127.0.0.1");
        assertTrue(ins.otpauthUri().startsWith("otpauth://totp/IncideSec:"));
        assertEquals("PASSWORD_DEBIL", codigoError(() -> plataforma.confirmar(correo, "Temporal-Bootstrap-2026", "Temporal-Bootstrap-2026",
                codigo(ins.secretoBase32(), 0), "127.0.0.1")), "debe cambiar la contrasena temporal");
        plataforma.confirmar(correo, "Temporal-Bootstrap-2026", "Nueva-Clave-Segura-2026!", codigo(ins.secretoBase32(), 0), "127.0.0.1");
        assertEquals("PLATAFORMA_MFA_YA_ACTIVO", codigoError(() -> plataforma.inscribir(correo, "Nueva-Clave-Segura-2026!", "127.0.0.1")));
        assertEquals("PLATAFORMA_CREDENCIALES_INVALIDAS", codigoError(() -> plataforma.iniciarSesion(correo, "Temporal-Bootstrap-2026",
                codigo(ins.secretoBase32(), 1), "127.0.0.1")), "la contrasena temporal ya no sirve");
        assertEquals("PLATAFORMA_CREDENCIALES_INVALIDAS", codigoError(() -> plataforma.iniciarSesion(correo, "Nueva-Clave-Segura-2026!",
                codigo(ins.secretoBase32(), 0), "127.0.0.1")), "el codigo usado para confirmar no se reutiliza");
        String token = plataforma.iniciarSesion(correo, "Nueva-Clave-Segura-2026!", codigo(ins.secretoBase32(), 1), "127.0.0.1");
        assertTrue(plataforma.sesion(token).isPresent());
        assertEquals("PLATAFORMA_CREDENCIALES_INVALIDAS", codigoError(() -> plataforma.iniciarSesion(correo, "Nueva-Clave-Segura-2026!",
                codigo(ins.secretoBase32(), 1), "127.0.0.1")), "el mismo codigo no abre una segunda sesion");
        assertEquals(1, jdbc.queryForObject("SELECT count(*) FROM sesiones_plataforma s JOIN administradores_plataforma a ON a.id = s.administrador_id "
                + "WHERE a.correo = ? AND s.token_hash <> ?", Integer.class, correo, token), "en la base solo hay el hash del token");
        plataforma.cerrarSesion(plataforma.sesion(token).orElseThrow(), token);
        assertTrue(plataforma.sesion(token).isEmpty(), "sesion revocada");
    }

    @Test
    void sincronizarPermisosConcedeAlAdminSoloLoQueFaltaEsIdempotenteYNoTocaOtrosRoles() {
        var actor = superadmin();
        String dominio = "emp-" + UUID.randomUUID().toString().substring(0, 8) + ".invalid";
        var creada = plataforma.crearOrganizacion(actor, "[DEMO] Sincronizar", dominio, "admin@" + dominio, "Ana");
        UUID org = creada.organizacionId();
        UUID rol = jdbc.queryForObject("SELECT id FROM roles WHERE organizacion_id = ? AND upper(codigo) = 'ADMIN'", UUID.class, org);
        int catalogo = jdbc.queryForObject("SELECT count(*) FROM permisos", Integer.class);
        assertEquals(catalogo, jdbc.queryForObject("SELECT count(*) FROM rol_permisos WHERE rol_id = ?", Integer.class, rol), "el ADMIN nuevo nace con todo el catalogo");
        // organizacion antigua simulada: le faltan dos permisos
        jdbc.update("DELETE FROM rol_permisos WHERE rol_id = ? AND permiso_id IN (SELECT id FROM permisos WHERE codigo IN ('CORREO_LIBERAR_DIRECTO', 'CORREO_RETENER'))", rol);
        long otros = jdbc.queryForObject("SELECT count(*) FROM rol_permisos WHERE rol_id <> ?", Long.class, rol);
        assertEquals(List.of("CORREO_LIBERAR_DIRECTO", "CORREO_RETENER"), plataforma.sincronizarPermisos(actor, org));
        assertEquals(catalogo, jdbc.queryForObject("SELECT count(*) FROM rol_permisos WHERE rol_id = ?", Integer.class, rol));
        assertEquals(otros, jdbc.queryForObject("SELECT count(*) FROM rol_permisos WHERE rol_id <> ?", Long.class, rol), "no toca otros roles ni organizaciones");
        assertTrue(plataforma.sincronizarPermisos(actor, org).isEmpty(), "idempotente");
        assertEquals(2, jdbc.queryForObject("SELECT count(*) FROM eventos_auditoria WHERE organizacion_id = ? AND accion = 'SINCRONIZACION_PERMISOS_PLATAFORMA'", Integer.class, org));
        assertThrows(ApiException.class, () -> plataforma.sincronizarPermisos(actor, UUID.randomUUID()));
    }

    @Test
    void altaDeOrganizacionInvitacionYActivacionDeUnSoloUso() {
        var actor = superadmin();
        String dominio = "emp-" + UUID.randomUUID().toString().substring(0, 8) + ".invalid";
        var creada = plataforma.crearOrganizacion(actor, "[DEMO] Empresa", dominio, "Admin@Correo.invalid", "Ana");
        assertTrue(creada.invitacionEnviada());
        String token = ultimoToken();
        assertEquals(1, jdbc.queryForObject("SELECT count(*) FROM invitaciones_admin WHERE token_hash = encode(sha256(convert_to(?, 'UTF8')), 'hex')",
                Integer.class, token), "se guarda el SHA-256, no el token");
        assertEquals(0, jdbc.queryForObject("SELECT count(*) FROM invitaciones_admin WHERE token_hash = ?", Integer.class, token));
        assertFalse(jdbc.queryForObject("SELECT activa FROM organizaciones WHERE id = ?", Boolean.class, creada.organizacionId()), "pendiente");
        assertFalse(jdbc.queryForObject("SELECT activo FROM usuarios WHERE organizacion_id = ?", Boolean.class, creada.organizacionId()));
        assertEquals(37, jdbc.queryForObject("SELECT count(*) FROM rol_permisos WHERE organizacion_id = ?", Integer.class, creada.organizacionId()),
                "rol ADMIN con el catalogo completo");
        assertEquals("DOMINIO_DUPLICADO", codigoError(() -> plataforma.crearOrganizacion(actor, "Otra", dominio.toUpperCase(), "x@y.invalid", null)));

        var datos = invitaciones.validar(token, "127.0.0.1");
        assertEquals(dominio, datos.dominio());
        assertEquals("admin@correo.invalid", datos.correo());
        assertEquals("PASSWORD_DEBIL", codigoError(() -> invitaciones.aceptar(token, "corta", "127.0.0.1")));
        invitaciones.aceptar(token, "Clave-Del-Admin-2026!", "127.0.0.1");
        assertTrue(jdbc.queryForObject("SELECT activa FROM organizaciones WHERE id = ?", Boolean.class, creada.organizacionId()));
        String hash = jdbc.queryForObject("SELECT password_hash FROM usuarios WHERE organizacion_id = ?", String.class, creada.organizacionId());
        assertTrue(ENCODER.matches("Clave-Del-Admin-2026!", hash), "la contrasena la eligio el invitado");
        assertEquals("INVITACION_NO_VALIDA", codigoError(() -> invitaciones.aceptar(token, "Otra-Clave-Segura-2026!", "127.0.0.1")), "un solo uso");
        assertEquals("INVITACION_NO_VALIDA", codigoError(() -> invitaciones.validar(token, "127.0.0.1")));
        assertEquals("INVITACION_YA_USADA", codigoError(() -> plataforma.reenviarInvitacion(actor, creada.organizacionId())));
        UUID admin = jdbc.queryForObject("SELECT id FROM usuarios WHERE organizacion_id = ?", UUID.class, creada.organizacionId());
        assertFalse(repo.activarAdmin(creada.organizacionId(), admin, ENCODER.encode("Pisada-2026-xxxxx")), "auditoria M2: un ADMIN ya activo no se reactiva");
        assertTrue(ENCODER.matches("Clave-Del-Admin-2026!", jdbc.queryForObject("SELECT password_hash FROM usuarios WHERE id = ?", String.class, admin)));
        assertEquals(1, jdbc.queryForObject("SELECT count(*) FROM eventos_auditoria WHERE organizacion_id = ? AND accion = 'ADMIN_INICIAL_ACTIVADO'",
                Integer.class, creada.organizacionId()));
        String eventos = jdbc.queryForObject("SELECT string_agg(detalle::text, ' ') FROM eventos_plataforma WHERE organizacion_id = ?", String.class,
                creada.organizacionId());
        assertFalse(eventos.contains(token) || eventos.contains("Clave-Del-Admin"), "la auditoria no guarda tokens ni contrasenas");
        plataforma.fijarEstado(actor, creada.organizacionId(), false);
        assertFalse(jdbc.queryForObject("SELECT activa FROM organizaciones WHERE id = ?", Boolean.class, creada.organizacionId()), "suspendida");
        plataforma.fijarEstado(actor, creada.organizacionId(), true);
    }

    @Test
    void reenvioInvalidaElEnlaceAnteriorVencidoNoSirveYSmtpCaidoNoPierdeLaOrganizacion() {
        var actor = superadmin();
        var creada = plataforma.crearOrganizacion(actor, "Empresa B", "emp-" + UUID.randomUUID().toString().substring(0, 8) + ".invalid",
                "b@correo.invalid", null);
        String primero = ultimoToken();
        assertTrue(plataforma.reenviarInvitacion(actor, creada.organizacionId()));
        String segundo = ultimoToken();
        assertEquals("INVITACION_NO_VALIDA", codigoError(() -> invitaciones.validar(primero, "127.0.0.1")), "el enlace anterior queda invalidado");
        assertNotNull(invitaciones.validar(segundo, "127.0.0.1"));
        jdbc.update("UPDATE invitaciones_admin SET creada_at = now() - interval '2 hours', expira_at = now() - interval '1 hour' WHERE organizacion_id = ? AND estado = 'PENDIENTE'",
                creada.organizacionId());
        assertEquals("INVITACION_NO_VALIDA", codigoError(() -> invitaciones.aceptar(segundo, "Clave-Del-Admin-2026!", "127.0.0.1")), "vencida");
        assertEquals("ORGANIZACION_PENDIENTE", codigoError(() -> plataforma.fijarEstado(actor, creada.organizacionId(), true)));

        FALLO_SMTP.set(new IllegalStateException("smtp caido"));
        try {
            assertFalse(plataforma.reenviarInvitacion(actor, creada.organizacionId()), "SMTP caido: se informa y se puede reenviar");
            assertEquals("FALLIDO", jdbc.queryForObject("SELECT envio_estado FROM invitaciones_admin WHERE organizacion_id = ? AND estado = 'PENDIENTE'",
                    String.class, creada.organizacionId()));
        } finally {
            FALLO_SMTP.set(null);
        }
        assertEquals("INVITACION_NO_VALIDA", codigoError(() -> invitaciones.validar("token-con-formato-invalido", "127.0.0.1")));
    }

    @Test
    void dosActivacionesSimultaneasDelMismoEnlaceSoloUnaGana() throws Exception {
        var actor = superadmin();
        var creada = plataforma.crearOrganizacion(actor, "Empresa C", "emp-" + UUID.randomUUID().toString().substring(0, 8) + ".invalid",
                "c@correo.invalid", null);
        String token = ultimoToken();
        var pool = Executors.newFixedThreadPool(4);
        try {
            Callable<Boolean> intento = () -> {
                try {
                    invitaciones.aceptar(token, "Clave-Concurrente-2026!", "127.0.0.1");
                    return true;
                } catch (ApiException e) {
                    return false;
                }
            };
            long ok = pool.invokeAll(List.of(intento, intento, intento, intento)).stream().filter(f -> {
                try {
                    return f.get();
                } catch (Exception e) {
                    return false;
                }
            }).count();
            assertEquals(1, ok, "consumo atomico: una sola activacion");
        } finally {
            pool.shutdownNow();
        }
        assertEquals(1, jdbc.queryForObject("SELECT count(*) FROM eventos_auditoria WHERE organizacion_id = ? AND accion = 'ADMIN_INICIAL_ACTIVADO'",
                Integer.class, creada.organizacionId()));
    }

    @Test
    void noSePuedeSuspenderNiBorrarAlUltimoSuperadminActivo() {
        superadmin(); // al menos uno ACTIVO, sin depender del orden de las pruebas
        jdbc.update("UPDATE administradores_plataforma SET estado = 'SUSPENDIDO' WHERE estado = 'ACTIVO' AND id NOT IN "
                + "(SELECT id FROM administradores_plataforma WHERE estado = 'ACTIVO' ORDER BY created_at LIMIT 1)");
        UUID ultimo = jdbc.queryForObject("SELECT id FROM administradores_plataforma WHERE estado = 'ACTIVO' LIMIT 1", UUID.class);
        assertThrows(DataAccessException.class, () -> jdbc.update("UPDATE administradores_plataforma SET estado = 'SUSPENDIDO' WHERE id = ?", ultimo));
        assertThrows(DataAccessException.class, () -> jdbc.update("DELETE FROM administradores_plataforma WHERE id = ?", ultimo));
        assertThrows(DataAccessException.class, () -> jdbc.update("UPDATE eventos_plataforma SET accion = 'X'"), "auditoria global solo insercion");
        jdbc.update("UPDATE administradores_plataforma SET estado = 'ACTIVO' WHERE estado = 'SUSPENDIDO' AND totp_confirmado_at IS NOT NULL");
    }
}
