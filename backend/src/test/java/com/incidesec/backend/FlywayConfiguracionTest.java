package com.incidesec.backend;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.Properties;

import org.junit.jupiter.api.Test;

/** Flyway no debe poder migrar por accidente las bases existentes, y V1 no se edita tras su adopcion. */
class FlywayConfiguracionTest {

    @Test
    void flywayApagadoSinBaselineAutomaticoYConCleanDeshabilitado() throws Exception {
        Properties p = new Properties();
        try (InputStream in = getClass().getResourceAsStream("/application.properties")) {
            p.load(in);
        }
        assertEquals("false", p.getProperty("spring.flyway.enabled"));
        assertEquals("false", p.getProperty("spring.flyway.baseline-on-migrate"));
        assertEquals("true", p.getProperty("spring.flyway.clean-disabled"));
        assertEquals("true", p.getProperty("spring.flyway.validate-on-migrate"));
        assertEquals("false", p.getProperty("spring.flyway.clean-on-validation-error"));
    }

    @Test
    void v1EstaFijadoPorHashYLasMigracionesSiguientesSonDistintas() throws Exception {
        String sql;
        try (InputStream in = getClass().getResourceAsStream("/db/migration/V1__esquema_integrado_39_tablas.sql")) {
            sql = new String(in.readAllBytes(), StandardCharsets.UTF_8).replace("\r\n", "\n");
        }
        String hash = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(sql.getBytes(StandardCharsets.UTF_8)));
        assertEquals("a3413c086fca90c4a1461f33f7257d958f88fb1226eb46dba5c0671418da162a", hash, "V1 cambio: crear una migracion nueva en lugar de editarlo");
        assertTrue(getClass().getResource("/db/migration/V2__triggers_historial_y_politicas.sql") != null);
        assertTrue(getClass().getResource("/db/migration/V3__politicas_longitud_minima_15.sql") != null);
    }
}
