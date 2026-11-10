package com.incidesec.backend;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.UUID;

import org.flywaydb.core.Flyway;
import org.flywaydb.core.api.FlywayException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * Migraciones Flyway SOLO contra una base TEMPORAL independiente creada y destruida por la propia prueba
 * (incidesec_fw_it_*). Nunca toca incidesec_dev ni Incidesec_test: solo usa la conexion de administracion para CREATE/DROP DATABASE.
 */
@Tag("integration")
class FlywayMigracionesIT {

    private String urlBase;   // jdbc:postgresql://host:puerto/
    private String usuario;
    private String clave;
    private String temporal;

    @BeforeEach
    void crearBaseTemporal() throws SQLException {
        String url = System.getenv("INCIDESEC_TEST_DB_URL");
        usuario = System.getenv("INCIDESEC_TEST_DB_USER");
        clave = System.getenv("INCIDESEC_TEST_DB_PASSWORD");
        assumeTrue(url != null && usuario != null && clave != null, "faltan variables INCIDESEC_TEST_DB_*");
        // Misma regla que GuardiaBdPruebas: solo se opera en el servidor configurado para Incidesec_test.
        assumeTrue(url != null && url.endsWith("/Incidesec_test"), "INCIDESEC_TEST_DB_URL no apunta a Incidesec_test");
        urlBase = url.substring(0, url.lastIndexOf('/') + 1);
        temporal = "incidesec_fw_it_" + UUID.randomUUID().toString().replace("-", "").substring(0, 12);
        try (Connection c = DriverManager.getConnection(urlBase + "postgres", usuario, clave); Statement s = c.createStatement()) {
            s.execute("CREATE DATABASE " + temporal);
        }
    }

    @AfterEach
    void destruirBaseTemporal() throws SQLException {
        if (temporal == null || !temporal.startsWith("incidesec_fw_it_")) return; // solo bases creadas aqui
        try (Connection c = DriverManager.getConnection(urlBase + "postgres", usuario, clave); Statement s = c.createStatement()) {
            s.execute("DROP DATABASE IF EXISTS " + temporal + " WITH (FORCE)");
        }
    }

    private Flyway flyway(String objetivo, boolean baselineOnMigrate) {
        var cfg = Flyway.configure().dataSource(urlBase + temporal, usuario, clave).locations("classpath:db/migration")
                .cleanDisabled(true).baselineOnMigrate(baselineOnMigrate);
        if (objetivo != null) cfg.target(objetivo);
        return cfg.load();
    }

    private Connection conexion() throws SQLException {
        return DriverManager.getConnection(urlBase + temporal, usuario, clave);
    }

    private String escalar(String sql) throws SQLException {
        try (Connection c = conexion(); Statement s = c.createStatement(); ResultSet r = s.executeQuery(sql)) {
            r.next();
            return r.getString(1);
        }
    }

    private void ejecutar(String sql) throws SQLException {
        try (Connection c = conexion(); Statement s = c.createStatement()) {
            s.execute(sql);
        }
    }

    private static final String SIN_HISTORIAL = " c.relname <> 'flyway_schema_history' ";

    private String conteos() throws SQLException {
        return escalar("SELECT (SELECT count(*) FROM pg_class c WHERE c.relnamespace='public'::regnamespace AND c.relkind IN ('r','p') AND" + SIN_HISTORIAL + ")"
                + "||'/'||(SELECT count(*) FROM pg_attribute a JOIN pg_class c ON c.oid=a.attrelid WHERE c.relnamespace='public'::regnamespace AND c.relkind IN ('r','p') AND a.attnum>0 AND NOT a.attisdropped AND" + SIN_HISTORIAL + ")"
                + "||'/'||(SELECT count(*) FROM pg_constraint WHERE contype='f' AND connamespace='public'::regnamespace)"
                + "||'/'||(SELECT count(*) FROM pg_class c WHERE c.relnamespace='public'::regnamespace AND c.relkind IN ('i','I') AND c.relname NOT LIKE 'flyway_schema_history%')"
                + "||'/'||(SELECT count(*) FROM pg_trigger t JOIN pg_class c ON c.oid=t.tgrelid WHERE c.relnamespace='public'::regnamespace AND NOT t.tgisinternal)");
    }

    @Test
    void instalacionNuevaAplicaV1V2V3YDejaElEsquemaIntegradoCompleto() throws Exception {
        var r = flyway(null, false).migrate();
        assertTrue(r.success);
        assertEquals(3, r.migrationsExecuted);
        assertEquals("39/453/92/118/21", conteos()); // 19 del consolidado + los 2 de V2
        assertEquals("3", escalar("SELECT max(version) FROM flyway_schema_history WHERE success"));
        assertTrue(escalar("SELECT pg_get_constraintdef(oid) FROM pg_constraint WHERE conname='politicas_autenticacion_longitud_minima_check'")
                .contains("15"));
        // El historial de contrasenas es append-only
        assertEquals("1", escalar("SELECT count(*) FROM pg_trigger WHERE tgname='trg_proteger_historial_contrasenas'"));
    }

    @Test
    void migrateEsIdempotenteLaSegundaVezNoEjecutaNada() throws Exception {
        flyway(null, false).migrate();
        assertEquals(0, flyway(null, false).migrate().migrationsExecuted);
    }

    @Test
    void adopcionDeUnaInstalacionExistenteBaselineEnV1SinReejecutarElEsquemaYConvergeConV2V3() throws Exception {
        // 1) Emula el estado REAL de Incidesec_test: esquema V1 + diferencias conocidas del catalogo (12/90, sin 2 triggers), sin historial Flyway.
        flyway("1", false).migrate();
        ejecutar("DROP TABLE flyway_schema_history");
        assertEquals("39/453/92/118/19", conteos()); // V1 solo no trae los 2 triggers; la BD real si
        ejecutar("CREATE TRIGGER trg_proteger_historial_contrasenas BEFORE DELETE OR UPDATE ON historial_contrasenas FOR EACH ROW EXECUTE FUNCTION fn_impedir_modificacion_historial()");
        ejecutar("CREATE TRIGGER trg_politicas_autenticacion_updated BEFORE UPDATE ON politicas_autenticacion FOR EACH ROW EXECUTE FUNCTION fn_actualizar_updated_at()");
        ejecutar("ALTER TABLE politicas_autenticacion DROP CONSTRAINT politicas_autenticacion_longitud_minima_check");
        ejecutar("ALTER TABLE politicas_autenticacion ADD CONSTRAINT politicas_autenticacion_longitud_minima_check CHECK (longitud_minima BETWEEN 12 AND 128)");
        ejecutar("ALTER TABLE politicas_autenticacion ALTER COLUMN longitud_minima SET DEFAULT 12, ALTER COLUMN rotacion_intervalo_valor SET DEFAULT 90");
        ejecutar("INSERT INTO organizaciones(id, nombre) VALUES ('11111111-1111-1111-1111-111111111111','Org temporal')");
        ejecutar("INSERT INTO politicas_autenticacion(organizacion_id, longitud_minima) VALUES ('11111111-1111-1111-1111-111111111111', 12)");

        // 2) Sin baseline, migrar es rechazado (baseline-on-migrate=false): no se toca nada.
        assertThrows(FlywayException.class, () -> flyway(null, false).migrate());
        assertEquals("12", escalar("SELECT longitud_minima FROM politicas_autenticacion"));

        // 3) Baseline EXPLICITO en 1 y migrate: solo V2 y V3.
        flyway(null, false).baseline(); // baselineVersion por defecto = 1
        var r = flyway(null, false).migrate();
        assertEquals(2, r.migrationsExecuted);
        assertEquals("39/453/92/118/21", conteos());
        assertEquals("15", escalar("SELECT longitud_minima FROM politicas_autenticacion")); // fila de 12 elevada
        assertEquals("1", escalar("SELECT version FROM flyway_schema_history WHERE type='BASELINE'"));
        assertEquals("2", escalar("SELECT count(*) FROM flyway_schema_history WHERE type='SQL' AND success"));
        assertFalse(escalar("SELECT pg_get_expr(adbin, adrelid) FROM pg_attrdef d JOIN pg_attribute a ON a.attrelid=d.adrelid AND a.attnum=d.adnum "
                + "WHERE a.attrelid='politicas_autenticacion'::regclass AND a.attname='rotacion_intervalo_valor'").contains("90"));
    }

    @Test
    void cleanEstaDeshabilitado() {
        flyway(null, false).migrate();
        assertThrows(FlywayException.class, () -> flyway(null, false).clean());
    }

    @Test
    void sinBaselineUnEsquemaNoVacioSinHistorialSeRechaza() throws Exception {
        ejecutar("CREATE TABLE preexistente(id int)");
        assertThrows(FlywayException.class, () -> flyway(null, false).migrate());
        assertEquals("0", escalar("SELECT count(*) FROM pg_class WHERE relname='organizaciones'"));
    }
}
