package com.incidesec.backend;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.UUID;

import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * Prueba la PROPUESTA backend/sql/propuestas/V4__credenciales_fuente.sql (y su rollback) SOLO en una base TEMPORAL creada y destruida
 * aqui (incidesec_fw_it_*), tras aplicar V1-V3 con Flyway. No toca incidesec_dev ni Incidesec_test.
 */
@Tag("integration")
class PropuestaCredencialesFuenteIT {

    private static final Path PROPUESTA = Path.of("sql", "propuestas", "V4__credenciales_fuente.sql");
    private static final Path ROLLBACK = Path.of("sql", "propuestas", "V4__credenciales_fuente_ROLLBACK.sql");
    private static final String HASH = "a".repeat(64);

    private String urlBase;
    private String usuario;
    private String clave;
    private String temporal;

    @BeforeEach
    void crearBaseTemporal() throws Exception {
        String url = System.getenv("INCIDESEC_TEST_DB_URL");
        usuario = System.getenv("INCIDESEC_TEST_DB_USER");
        clave = System.getenv("INCIDESEC_TEST_DB_PASSWORD");
        assumeTrue(url != null && usuario != null && clave != null && url.endsWith("/Incidesec_test"), "faltan variables INCIDESEC_TEST_DB_*");
        urlBase = url.substring(0, url.lastIndexOf('/') + 1);
        temporal = "incidesec_fw_it_" + UUID.randomUUID().toString().replace("-", "").substring(0, 12);
        try (Connection c = DriverManager.getConnection(urlBase + "postgres", usuario, clave); Statement s = c.createStatement()) {
            s.execute("CREATE DATABASE " + temporal);
        }
        Flyway.configure().dataSource(urlBase + temporal, usuario, clave).locations("classpath:db/migration").cleanDisabled(true).load().migrate();
        ejecutar(Files.readString(PROPUESTA));
        ejecutar("INSERT INTO organizaciones(id, nombre) VALUES ('11111111-1111-1111-1111-111111111111','A'), ('22222222-2222-2222-2222-222222222222','B')");
        ejecutar("INSERT INTO usuarios(id, organizacion_id, correo, nombre, password_hash) VALUES "
                + "('aaaaaaaa-0000-0000-0000-000000000001','11111111-1111-1111-1111-111111111111','a@a.example','A','x')");
        ejecutar("INSERT INTO fuentes_integracion(id, organizacion_id, tipo, clave, nombre, modo) VALUES "
                + "('f0000000-0000-0000-0000-00000000000a','11111111-1111-1111-1111-111111111111','API','k','n','PUSH'),"
                + "('f0000000-0000-0000-0000-00000000000b','22222222-2222-2222-2222-222222222222','API','k','n','PUSH')");
    }

    @AfterEach
    void destruirBaseTemporal() throws SQLException {
        if (temporal == null || !temporal.startsWith("incidesec_fw_it_")) return;
        try (Connection c = DriverManager.getConnection(urlBase + "postgres", usuario, clave); Statement s = c.createStatement()) {
            s.execute("DROP DATABASE IF EXISTS " + temporal + " WITH (FORCE)");
        }
    }

    private void ejecutar(String sql) throws SQLException {
        try (Connection c = DriverManager.getConnection(urlBase + temporal, usuario, clave); Statement s = c.createStatement()) {
            s.execute(sql);
        }
    }

    private String escalar(String sql) throws SQLException {
        try (Connection c = DriverManager.getConnection(urlBase + temporal, usuario, clave); Statement s = c.createStatement(); ResultSet r = s.executeQuery(sql)) {
            r.next();
            return r.getString(1);
        }
    }

    private static String fila(String publico, String hash, String extra) {
        return "INSERT INTO credenciales_fuente(organizacion_id, fuente_id, identificador_publico, secreto_hash, creada_por" + (extra.isEmpty() ? "" : ", estado, revocada_at")
                + ") VALUES ('11111111-1111-1111-1111-111111111111','f0000000-0000-0000-0000-00000000000a','" + publico + "','" + hash
                + "','aaaaaaaa-0000-0000-0000-000000000001'" + extra + ")";
    }

    @Test
    void aceptaUnaCredencialValidaYRechazaLasInvalidas() throws Exception {
        ejecutar(fila("ABCDEFGH12345678", HASH, ""));
        assertEquals("ACTIVA", escalar("SELECT estado FROM credenciales_fuente"));
        assertThrows(SQLException.class, () -> ejecutar(fila("ABCDEFGH12345678", HASH, ""))); // identificador publico unico
        assertThrows(SQLException.class, () -> ejecutar(fila("CORTO", HASH, "")));
        assertThrows(SQLException.class, () -> ejecutar(fila("ZZZZZZZZ12345678", "no-es-hash", "")));
        assertThrows(SQLException.class, () -> ejecutar(fila("YYYYYYYY12345678", "A".repeat(64), ""))); // solo hex en minuscula
        assertThrows(SQLException.class, () -> ejecutar(fila("XXXXXXXX12345678", HASH, ", 'REVOCADA', NULL"))); // revocada sin fecha
        assertThrows(SQLException.class, () -> ejecutar(fila("WWWWWWWW12345678", HASH, ", 'ACTIVA', now()"))); // fecha sin revocar
        assertThrows(SQLException.class, () -> ejecutar(fila("VVVVVVVV12345678", HASH, ", 'REVOCADA', now()"))); // revocada sin revocada_por
        ejecutar("INSERT INTO credenciales_fuente(organizacion_id, fuente_id, identificador_publico, secreto_hash, creada_por, estado, revocada_at, revocada_por) "
                + "VALUES ('11111111-1111-1111-1111-111111111111','f0000000-0000-0000-0000-00000000000a','UUUUUUUU12345678','" + HASH
                + "','aaaaaaaa-0000-0000-0000-000000000001','REVOCADA', now(), 'aaaaaaaa-0000-0000-0000-000000000001')");
    }

    @Test
    void noPermiteVincularUnaFuenteDeOtraOrganizacion() {
        assertThrows(SQLException.class, () -> ejecutar("INSERT INTO credenciales_fuente(organizacion_id, fuente_id, identificador_publico, secreto_hash, creada_por) "
                + "VALUES ('11111111-1111-1111-1111-111111111111','f0000000-0000-0000-0000-00000000000b','TTTTTTTT12345678','" + HASH
                + "','aaaaaaaa-0000-0000-0000-000000000001')"));
    }

    @Test
    void elRollbackEliminaLaTablaSinAfectarElResto() throws Exception {
        ejecutar(Files.readString(ROLLBACK));
        assertEquals("0", escalar("SELECT count(*) FROM pg_class WHERE relname = 'credenciales_fuente'"));
        assertEquals("1", escalar("SELECT count(*) FROM fuentes_integracion WHERE organizacion_id = '11111111-1111-1111-1111-111111111111'"));
    }
}
