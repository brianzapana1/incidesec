package com.incidesec.backend.integraciones.servicio;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;

import java.security.SecureRandom;
import java.util.Base64;
import java.util.UUID;

import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.transaction.support.TransactionTemplate;

import com.incidesec.backend.integraciones.repositorio.CredencialSalienteRepositorio;
import com.incidesec.backend.integraciones.repositorio.FuenteRepositorio;
import com.incidesec.backend.plataforma.repositorio.PlataformaRepositorio;
import com.incidesec.backend.plataforma.servicio.PlataformaWazuhService;
import com.incidesec.backend.seguridad.seguridad.UsuarioAutenticado;
import com.incidesec.backend.seguridad.servicio.AuditoriaService;
import com.incidesec.backend.seguridad.servicio.PoliticaAutenticacionService;
import com.incidesec.backend.seguridad.web.ApiException;

/**
 * Precongelacion (2026-11-13): V7 y la confirmacion del SUPERADMIN contra PostgreSQL en una base TEMPORAL de ensayo (41 + V6 + V7 = 47
 * tablas), creada por scripts/ensayo-v6-v7.ps1. NO usa Spring ni toca Incidesec_test/incidesec_dev: exige el nombre
 * incidesec_ensayo_v67_xxxxxxxx y se omite sin INCIDESEC_ENSAYO_TMP_URL. Reautenticacion y auditoria organizacional son dobles.
 */
@Tag("integration")
class PrecongelacionBdTemporalIT {

    private static JdbcTemplate jdbc;
    private static FuenteRepositorio fuentes;
    private static CredencialSalienteRepositorio credRepo;
    private static TransactionTemplate tx;
    private static final String INST = "wazuh.ensayo.bo:9200";

    @BeforeAll
    static void base() {
        String url = System.getenv("INCIDESEC_ENSAYO_TMP_URL");
        Assumptions.assumeTrue(url != null && !url.isBlank(), "PrecongelacionBdTemporalIT omitida: ejecute scripts/ensayo-v6-v7.ps1");
        DriverManagerDataSource ds = new DriverManagerDataSource(url, System.getenv("INCIDESEC_TEST_DB_USER"), System.getenv("INCIDESEC_TEST_DB_PASSWORD"));
        jdbc = new JdbcTemplate(ds);
        String db = jdbc.queryForObject("SELECT current_database()", String.class);
        assertTrue(db.matches("incidesec_ensayo_v67_[a-z0-9]{8}"), "solo la base temporal de ensayo: " + db);
        assertEquals(47, jdbc.queryForObject("SELECT count(*) FROM pg_class WHERE relnamespace='public'::regnamespace AND relkind IN ('r','p')", Integer.class));
        fuentes = new FuenteRepositorio(jdbc);
        credRepo = new CredencialSalienteRepositorio(jdbc);
        tx = new TransactionTemplate(new DataSourceTransactionManager(ds));
    }

    private static String clave() {
        byte[] b = new byte[32];
        new SecureRandom().nextBytes(b);
        return Base64.getEncoder().encodeToString(b);
    }

    private record Org(UUID id, UUID usuario) {
    }

    private static Org org() {
        UUID o = jdbc.queryForObject("INSERT INTO organizaciones (nombre) VALUES (?) RETURNING id", UUID.class, "Ensayo " + UUID.randomUUID());
        UUID u = jdbc.queryForObject("INSERT INTO usuarios (organizacion_id, correo, nombre, password_hash) VALUES (?, ?, 'Admin', 'x') RETURNING id",
                UUID.class, o, "admin-" + UUID.randomUUID() + "@ensayo.bo");
        return new Org(o, u);
    }

    private static UUID fuente(Org o, String tipo, String cfg) {
        return jdbc.queryForObject("""
                INSERT INTO fuentes_integracion (organizacion_id, tipo, clave, nombre, modo, endpoint_publico, configuracion_no_secreta, activa, intervalo_segundos)
                VALUES (?, ?, ?, 'Fuente de ensayo', ?, ?, ?::jsonb, true, ?) RETURNING id
                """, UUID.class, o.id(), tipo, "f-" + UUID.randomUUID().toString().substring(0, 8), tipo.equals("WAZUH") ? "PULL" : "PUSH",
                tipo.equals("WAZUH") ? "https://" + INST : null, cfg, tipo.equals("WAZUH") ? 300 : null);
    }

    private static CredencialSalienteService servicio(String clave, String anteriores) {
        return new CredencialSalienteService(credRepo, fuentes, new CifradoCredenciales(clave, anteriores), mock(AuditoriaService.class),
                mock(PoliticaAutenticacionService.class));
    }

    private static UsuarioAutenticado actor(Org o) {
        return new UsuarioAutenticado(o.usuario(), o.id(), UUID.randomUUID(), "admin@ensayo.bo", "Admin");
    }

    private static <T> T enTx(java.util.function.Supplier<T> s) {
        return tx.execute(st -> s.get());
    }

    @Test
    void v7CifraRotaAislaRevocaYRecifraConLaClaveNueva() {
        String k1 = clave(), k2 = clave();
        CredencialSalienteService s = servicio(k1, null);
        Org a = org(), b = org();
        UUID fa = fuente(a, "WAZUH", "{\"managerUrl\":\"https://wazuh.ensayo.bo:55000\"}");
        UUID fb = fuente(b, "WAZUH", "{}");

        var meta = enTx(() -> s.registrar(actor(a), fa, "indexer", "lector-a", "secreto-1".toCharArray(), "pw"));
        assertEquals(1, meta.size());
        assertEquals("ACTIVA", meta.get(0).estado());
        var cred = s.buscar(a.id(), fuentes.porId(a.id(), fa).orElseThrow(), "INDEXER").orElseThrow();
        assertEquals("lector-a", cred.usuario());
        assertEquals("secreto-1", cred.password());
        assertFalse(cred.toString().contains("secreto-1"));
        String guardado = jdbc.queryForObject("SELECT encode(secreto_cifrado, 'escape') FROM credenciales_salientes_fuente WHERE fuente_id = ?", String.class, fa);
        assertFalse(guardado.contains("secreto-1"), "en la base solo hay cifrado");

        // rotacion: la anterior queda REVOCADA y hay una sola ACTIVA
        enTx(() -> s.registrar(actor(a), fa, "INDEXER", "lector-a2", "secreto-2".toCharArray(), "pw"));
        assertEquals(1, jdbc.queryForObject("SELECT count(*) FROM credenciales_salientes_fuente WHERE fuente_id = ? AND estado = 'ACTIVA'", Integer.class, fa));
        assertEquals(1, jdbc.queryForObject("SELECT count(*) FROM credenciales_salientes_fuente WHERE fuente_id = ? AND estado = 'REVOCADA'", Integer.class, fa));
        assertEquals("secreto-2", s.buscar(a.id(), fuentes.porId(a.id(), fa).orElseThrow(), "INDEXER").orElseThrow().password());
        // el indice unico impide dos ACTIVAS aunque se intente por SQL
        assertThrows(DataAccessException.class, () -> jdbc.update("""
                INSERT INTO credenciales_salientes_fuente (organizacion_id, fuente_id, proposito, usuario, secreto_cifrado, clave_version, creada_por)
                SELECT organizacion_id, fuente_id, proposito, 'x', secreto_cifrado, clave_version, creada_por FROM credenciales_salientes_fuente
                 WHERE fuente_id = ? AND estado = 'ACTIVA'""", fa));

        // aislamiento: el cifrado de A copiado a una fila de B no se descifra (datos asociados), ni otra organizacion ve la fuente de A
        jdbc.update("""
                INSERT INTO credenciales_salientes_fuente (organizacion_id, fuente_id, proposito, usuario, secreto_cifrado, clave_version, creada_por)
                SELECT ?, ?, 'INDEXER', 'robada', secreto_cifrado, clave_version, ? FROM credenciales_salientes_fuente WHERE fuente_id = ? AND estado = 'ACTIVA'
                """, b.id(), fb, b.usuario(), fa);
        assertTrue(s.buscar(b.id(), fuentes.porId(b.id(), fb).orElseThrow(), "INDEXER").isEmpty(), "sustitucion entre organizaciones");
        assertEquals(404, assertThrows(ApiException.class, () -> s.listar(actor(b), fa)).getEstado().value());
        assertTrue(s.buscar(a.id(), fuentes.porId(a.id(), fa).orElseThrow(), "MANAGER").isEmpty(), "otro proposito no tiene credencial");

        // el trigger impide reescribir el secreto sin rotar la clave maestra, borrar o tocar una revocada
        assertThrows(DataAccessException.class, () -> jdbc.update("UPDATE credenciales_salientes_fuente SET secreto_cifrado = '\\x00'::bytea || secreto_cifrado WHERE fuente_id = ? AND estado = 'ACTIVA'", fa));
        assertThrows(DataAccessException.class, () -> jdbc.update("DELETE FROM credenciales_salientes_fuente WHERE fuente_id = ?", fa));
        assertThrows(DataAccessException.class, () -> jdbc.update("UPDATE credenciales_salientes_fuente SET usuario = 'z' WHERE fuente_id = ? AND estado = 'REVOCADA'", fa));

        // rotacion de la clave maestra: k2 vigente, k1 solo para descifrar; despues basta k2
        int n = enTx(() -> servicio(k2, k1).recifrarPendientes());
        assertTrue(n >= 1);
        assertEquals("secreto-2", servicio(k2, null).buscar(a.id(), fuentes.porId(a.id(), fa).orElseThrow(), "INDEXER").orElseThrow().password());
        assertTrue(servicio(k1, null).buscar(a.id(), fuentes.porId(a.id(), fa).orElseThrow(), "INDEXER").isEmpty(), "la clave retirada ya no sirve");

        // cambiar el destino de la fuente invalida la credencial (nunca se envia a otro servidor)
        jdbc.update("UPDATE fuentes_integracion SET endpoint_publico = 'https://atacante.example:9200' WHERE id = ?", fa);
        assertTrue(servicio(k2, null).buscar(a.id(), fuentes.porId(a.id(), fa).orElseThrow(), "INDEXER").isEmpty());
        jdbc.update("UPDATE fuentes_integracion SET endpoint_publico = ? WHERE id = ?", "https://" + INST, fa);

        // revocar: deja de usarse
        enTx(() -> servicio(k2, null).revocar(actor(a), fa, "INDEXER", "pw"));
        assertTrue(servicio(k2, null).buscar(a.id(), fuentes.porId(a.id(), fa).orElseThrow(), "INDEXER").isEmpty());

        // V7: solo fuentes WAZUH
        UUID correo = fuente(a, "CORREO", "{}");
        assertThrows(DataAccessException.class, () -> credRepo.insertar(a.id(), correo, "INDEXER", "x", new byte[40], "v1:000000000000", a.usuario()));
        assertEquals(409, assertThrows(ApiException.class, () -> enTx(() -> s.registrar(actor(a), correo, "INDEXER", "x", "y".toCharArray(), "pw")))
                .getEstado().value());
    }

    private static String verificada(String cluster) {
        return "{\"modalidad\":\"DEDICADA\",\"verificacion\":{\"instancia\":\"" + INST + "\",\"clusterUuid\":\"" + cluster + "\"}}";
    }

    @Test
    void elSuperadminConfirmaDesdeLaInterfazSinTransferenciasNiBloqueosPermanentes() {
        // instancia propia de esta prueba: la base temporal conserva fuentes de la otra prueba
        jdbc.update("UPDATE fuentes_integracion SET deleted_at = now() WHERE tipo = 'WAZUH' AND deleted_at IS NULL");
        PlataformaRepositorio pr = new PlataformaRepositorio(jdbc);
        UUID adminId = pr.crearAdmin("sa-" + UUID.randomUUID() + "@ensayo.bo", "SA ensayo", "x", null);
        PlataformaRepositorio.Admin admin = pr.admin(adminId).orElseThrow();
        PlataformaWazuhService sa = new PlataformaWazuhService(fuentes, pr, tx);
        VinculacionWazuh v = new VinculacionWazuh(fuentes, new AsignacionesWazuh(""));
        String cluster = "cl-" + UUID.randomUUID();
        Org a = org(), b = org();
        UUID fa = fuente(a, "WAZUH", verificada(cluster));

        assertEquals("DEDICADA_SIN_CONFIRMAR", v.estado(a.id(), fuentes.porId(a.id(), fa).orElseThrow()));
        assertTrue(sa.dedicadas().stream().anyMatch(d -> d.fuenteId().equals(fa) && !d.confirmada()));
        assertEquals("PRUEBA_CAMBIADA", assertThrows(ApiException.class, () -> sa.confirmar(admin, fa, INST, "otro-cluster")).getCodigo());
        sa.confirmar(admin, fa, INST, cluster);
        assertEquals("DEDICADA_VERIFICADA", v.estado(a.id(), fuentes.porId(a.id(), fa).orElseThrow()));
        assertEquals(1, jdbc.queryForObject("SELECT count(*) FROM eventos_plataforma WHERE accion = 'WAZUH_DEDICADA_CONFIRMADA' AND organizacion_id = ?",
                Integer.class, a.id()));

        // B demuestra acceso a la misma instancia: A pasa a CONFLICTO y B no puede ser confirmada (no hay transferencia silenciosa)
        UUID fb = fuente(b, "WAZUH", verificada(cluster));
        assertEquals("CONFLICTO", v.estado(a.id(), fuentes.porId(a.id(), fa).orElseThrow()));
        assertEquals("INSTANCIA_COMPARTIDA", assertThrows(ApiException.class, () -> sa.confirmar(admin, fb, INST, cluster)).getCodigo());

        FuenteService fs = new FuenteService(fuentes, mock(AuditoriaService.class), credRepo);
        // la fuente de B se activa con su credencial de servicio registrada desde la interfaz (V7), sin referencia del operador
        jdbc.update("UPDATE fuentes_integracion SET activa = false WHERE id = ?", fb);
        assertEquals("FUENTE_INCOMPLETA", assertThrows(ApiException.class, () -> fs.activar(actor(b), fb)).getCodigo());
        enTx(() -> servicio(clave(), null).registrar(actor(b), fb, "INDEXER", "lector-b", "s".toCharArray(), "pw"));
        fs.activar(actor(b), fb);

        // 6B (auditoria A1): B desactiva su fuente -> su prueba de acceso SE CONSERVA y A sigue en CONFLICTO (B puede tener credenciales:
        // no hay recuperacion silenciosa de la propiedad). Solo el SUPERADMIN la descarta, de forma explicita y auditada.
        fs.desactivar(actor(b), fb);
        assertTrue(fuentes.porId(b.id(), fb).orElseThrow().configuracion().contains("verificacion"));
        assertEquals("CONFLICTO", v.estado(a.id(), fuentes.porId(a.id(), fa).orElseThrow()));
        assertTrue(sa.dedicadas().stream().anyMatch(d -> d.fuenteId().equals(fb) && !d.activa()), "el SUPERADMIN ve el acceso de B aunque este inactiva");
        fs.activar(actor(b), fb);
        assertEquals("FUENTE_ACTIVA", assertThrows(ApiException.class, () -> sa.descartarAcceso(admin, fb)).getCodigo(), "solo con la fuente inactiva");
        fs.desactivar(actor(b), fb);
        sa.descartarAcceso(admin, fb);
        assertEquals("DEDICADA_VERIFICADA", v.estado(a.id(), fuentes.porId(a.id(), fa).orElseThrow()), "sin bloqueo permanente: decision auditada");
        assertEquals(1, jdbc.queryForObject("SELECT count(*) FROM eventos_plataforma WHERE accion = 'WAZUH_ACCESO_DESCARTADO' AND organizacion_id = ?",
                Integer.class, b.id()));
        // B no puede quedarse con la instancia confirmada de A aunque vuelva a demostrar acceso; y entonces A vuelve a CONFLICTO
        jdbc.update("UPDATE fuentes_integracion SET configuracion_no_secreta = ?::jsonb WHERE id = ?", verificada(cluster), fb);
        assertEquals("INSTANCIA_COMPARTIDA", assertThrows(ApiException.class, () -> sa.confirmar(admin, fb, INST, cluster)).getCodigo());
        assertEquals("CONFLICTO", v.estado(a.id(), fuentes.porId(a.id(), fa).orElseThrow()));
        // la organizacion ve su confirmacion, pero no que administrador la hizo
        assertFalse(fs.obtener(actor(a), fa).configuracion().path("confirmacion").has("confirmadaPor"));

        // retirar la confirmacion vuelve a exigirla
        sa.retirar(admin, fa);
        jdbc.update("UPDATE fuentes_integracion SET deleted_at = now() WHERE id = ?", fb);
        assertEquals("DEDICADA_SIN_CONFIRMAR", v.estado(a.id(), fuentes.porId(a.id(), fa).orElseThrow()));
        assertEquals(1, jdbc.queryForObject("SELECT count(*) FROM eventos_plataforma WHERE accion = 'WAZUH_DEDICADA_RETIRADA' AND organizacion_id = ?",
                Integer.class, a.id()));
        // eventos_plataforma es de solo insercion
        assertThrows(DataAccessException.class, () -> jdbc.update("DELETE FROM eventos_plataforma WHERE organizacion_id = ?", a.id()));
    }
}
