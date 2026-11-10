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
 * Prueba la PROPUESTA backend/sql/propuestas/V5__agentes_wazuh.sql (y su rollback) SOLO en una base TEMPORAL (incidesec_fw_it_*),
 * tras aplicar V1-V3 con Flyway. No toca incidesec_dev ni Incidesec_test.
 */
@Tag("integration")
class AgentesWazuhMigracionIT {

    private static final String A = "11111111-1111-1111-1111-111111111111";
    private static final String B = "22222222-2222-2222-2222-222222222222";
    private static final String UA = "aaaaaaaa-0000-0000-0000-000000000001";
    private static final String UB = "bbbbbbbb-0000-0000-0000-000000000001";
    private static final String FA = "f0000000-0000-0000-0000-00000000000a"; // WAZUH de A
    private static final String FA2 = "f0000000-0000-0000-0000-0000000000a2"; // WAZUH de A (otra instancia)
    private static final String FB = "f0000000-0000-0000-0000-00000000000b"; // WAZUH de B
    private static final String FC = "f0000000-0000-0000-0000-00000000000c"; // CORREO de A
    private static final String ACT_A = "c0000000-0000-0000-0000-00000000000a";
    private static final String ACT_B = "c0000000-0000-0000-0000-00000000000b";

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
        ejecutar(Files.readString(Path.of("sql", "propuestas", "V5__agentes_wazuh.sql")));
        ejecutar("INSERT INTO organizaciones(id, nombre) VALUES ('" + A + "','A'), ('" + B + "','B')");
        ejecutar("INSERT INTO usuarios(id, organizacion_id, correo, nombre, password_hash) VALUES ('" + UA + "','" + A + "','a@a.example','A','x'), ('" + UB + "','" + B + "','b@b.example','B','x')");
        ejecutar("INSERT INTO fuentes_integracion(id, organizacion_id, tipo, clave, nombre, modo, intervalo_segundos) VALUES "
                + "('" + FA + "','" + A + "','WAZUH','wz1','n','PULL',60),('" + FA2 + "','" + A + "','WAZUH','wz2','n','PULL',60),"
                + "('" + FB + "','" + B + "','WAZUH','wz1','n','PULL',60),('" + FC + "','" + A + "','CORREO','gw','n','PUSH',NULL)");
        ejecutar("INSERT INTO activos(id, organizacion_id, nombre, tipo) VALUES ('" + ACT_A + "','" + A + "','PC A','ESTACION'),('" + ACT_B + "','" + B + "','PC B','ESTACION')");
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

    private static String solicitud(String org, String fuente, String agente, String usuario, String activo) {
        return "INSERT INTO agentes_wazuh(organizacion_id, fuente_id, wazuh_agent_id, nombre_equipo, solicitado_por, activo_id) VALUES ('" + org + "','" + fuente + "',"
                + (agente == null ? "NULL" : "'" + agente + "'") + ",'equipo','" + usuario + "'," + (activo == null ? "NULL" : "'" + activo + "'") + ")";
    }

    private void rechaza(String sql) {
        assertThrows(SQLException.class, () -> ejecutar(sql), sql);
    }

    @Test
    void admiteSolicitudesPendientesSinIdTecnicoYConActivoPropio() throws Exception {
        ejecutar(solicitud(A, FA, null, UA, null));
        ejecutar(solicitud(A, FA, "001", UA, ACT_A));
        assertEquals("2", escalar("SELECT count(*) FROM agentes_wazuh"));
        assertEquals("SOLICITADO/DESCONOCIDO", escalar("SELECT estado_vinculacion || '/' || estado_conexion FROM agentes_wazuh WHERE wazuh_agent_id = '001'")); // no se inventa conexion
        // varios pendientes sin id tecnico no chocan entre si
        ejecutar(solicitud(A, FA, null, UA, null));
    }

    @Test
    void noPermiteAsociacionesCruzadasEntreOrganizaciones() {
        rechaza(solicitud(A, FB, "002", UA, null)); // fuente de B
        rechaza(solicitud(A, FA, "002", UB, null)); // solicitante de B
        rechaza(solicitud(A, FA, "002", UA, ACT_B)); // activo de B
        rechaza("INSERT INTO agentes_wazuh(organizacion_id, fuente_id, nombre_equipo, solicitado_por, aprobado_por, aprobado_at, estado_vinculacion, wazuh_agent_id) VALUES ('"
                + A + "','" + FA + "','e','" + UA + "','" + UB + "',now(),'APROBADO','003')"); // aprobador de B
    }

    @Test
    void laFuenteDebeSerDeTipoWazuh() {
        rechaza(solicitud(A, FC, "001", UA, null)); // fuente CORREO
    }

    @Test
    void evitaDuplicadosVigentesPorFuenteYAgentePeroNoEntreFuentesNiOrganizaciones() throws Exception {
        ejecutar(solicitud(A, FA, "010", UA, null));
        rechaza(solicitud(A, FA, "010", UA, null)); // mismo agente en la misma fuente
        ejecutar(solicitud(A, FA2, "010", UA, null)); // otra instancia Wazuh de la misma organizacion
        ejecutar(solicitud(B, FB, "010", UB, null)); // otra organizacion y fuente
        // tras revocar queda libre para una nueva solicitud, conservando el historial
        ejecutar("UPDATE agentes_wazuh SET estado_vinculacion = 'RECHAZADO', revocado_por = '" + UA + "', revocado_at = now(), motivo_revocacion = 'no corresponde' WHERE fuente_id = '" + FA + "' AND wazuh_agent_id = '010'");
        ejecutar(solicitud(A, FA, "010", UA, null));
        assertEquals("2", escalar("SELECT count(*) FROM agentes_wazuh WHERE fuente_id = '" + FA + "' AND wazuh_agent_id = '010'"));
    }

    @Test
    void cicloDeVidaCoherenteYTrazableConAprobacionYRevocacion() throws Exception {
        ejecutar(solicitud(A, FA, null, UA, null));
        rechaza("UPDATE agentes_wazuh SET estado_vinculacion = 'APROBADO', aprobado_por = '" + UA + "', aprobado_at = now()"); // aprobar sin id tecnico
        ejecutar("UPDATE agentes_wazuh SET wazuh_agent_id = '020'");
        rechaza("UPDATE agentes_wazuh SET estado_vinculacion = 'APROBADO'"); // sin aprobador
        ejecutar("UPDATE agentes_wazuh SET estado_vinculacion = 'APROBADO', aprobado_por = '" + UA + "', aprobado_at = now()");
        rechaza("UPDATE agentes_wazuh SET estado_vinculacion = 'REVOCADO', revocado_por = '" + UA + "', revocado_at = now()"); // sin motivo
        // sin vuelta atras: un APROBADO no regresa a SOLICITADO ni pasa a RECHAZADO, y la aprobacion registrada no se reescribe
        rechaza("UPDATE agentes_wazuh SET estado_vinculacion = 'SOLICITADO', aprobado_por = NULL, aprobado_at = NULL");
        rechaza("UPDATE agentes_wazuh SET estado_vinculacion = 'RECHAZADO', aprobado_por = NULL, aprobado_at = NULL, revocado_por = '" + UA + "', revocado_at = now(), motivo_revocacion = 'x'");
        rechaza("UPDATE agentes_wazuh SET aprobado_at = now() + interval '1 day'");
        rechaza("UPDATE agentes_wazuh SET wazuh_agent_id = '021'"); // la identidad aprobada no cambia
        rechaza("UPDATE agentes_wazuh SET fuente_id = '" + FA2 + "'");
        ejecutar("UPDATE agentes_wazuh SET estado_vinculacion = 'REVOCADO', revocado_por = '" + UA + "', revocado_at = now(), motivo_revocacion = 'equipo dado de baja'");
        // un REVOCADO conserva quien aprobo y quien reviso; no se reactiva ni se borra
        assertEquals("REVOCADO", escalar("SELECT estado_vinculacion FROM agentes_wazuh"));
        rechaza("UPDATE agentes_wazuh SET estado_vinculacion = 'APROBADO', revocado_por = NULL, revocado_at = NULL, motivo_revocacion = NULL");
        rechaza("DELETE FROM agentes_wazuh");
        ejecutar("UPDATE agentes_wazuh SET nombre_equipo = 'renombrado'"); // datos informativos si se pueden actualizar
    }

    @Test
    void unaSolicitudNoSeRevocaSinAprobarseSoloSeRechaza() throws Exception {
        ejecutar(solicitud(A, FA, "040", UA, null));
        rechaza("UPDATE agentes_wazuh SET estado_vinculacion = 'REVOCADO', revocado_por = '" + UA + "', revocado_at = now(), motivo_revocacion = 'x'"); // CHECK/trigger
        ejecutar("UPDATE agentes_wazuh SET estado_vinculacion = 'RECHAZADO', revocado_por = '" + UA + "', revocado_at = now(), motivo_revocacion = 'no corresponde'");
        assertEquals("RECHAZADO", escalar("SELECT estado_vinculacion FROM agentes_wazuh"));
    }

    @Test
    void laConexionConocidaExigeFechaYNoImplicaAprobacion() throws Exception {
        ejecutar(solicitud(A, FA, "030", UA, null));
        rechaza("UPDATE agentes_wazuh SET estado_conexion = 'CONECTADO'"); // sin fecha de ultima conexion
        ejecutar("UPDATE agentes_wazuh SET estado_conexion = 'CONECTADO', ultima_conexion_at = now()");
        assertEquals("SOLICITADO/CONECTADO", escalar("SELECT estado_vinculacion || '/' || estado_conexion FROM agentes_wazuh")); // conectado pero NO aprobado
        rechaza("UPDATE agentes_wazuh SET estado_conexion = 'EN_LINEA'");
        rechaza(solicitud(A, FA, "id con espacios", UA, null));
        rechaza(solicitud(A, FA, "x'; DROP TABLE agentes_wazuh;--", UA, null));
    }

    @Test
    void noHayColumnasParaSecretosYElRollbackLaElimina() throws Exception {
        assertEquals("0", escalar("SELECT count(*) FROM information_schema.columns WHERE table_name = 'agentes_wazuh' AND (column_name ILIKE '%secret%' OR column_name ILIKE '%password%' "
                + "OR column_name ILIKE '%token%' OR column_name ILIKE '%clave%' OR column_name ILIKE '%key%')"));
        ejecutar(Files.readString(Path.of("sql", "propuestas", "V5__agentes_wazuh_ROLLBACK.sql")));
        assertEquals("0", escalar("SELECT count(*) FROM pg_class WHERE relname = 'agentes_wazuh'"));
        assertEquals("1", escalar("SELECT count(*) FROM fuentes_integracion WHERE id = '" + FA + "'"));
    }
}
