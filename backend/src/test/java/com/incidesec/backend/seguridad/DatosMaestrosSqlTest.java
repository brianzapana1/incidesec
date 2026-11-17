package com.incidesec.backend.seguridad;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.TreeMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.junit.jupiter.api.Test;

/**
 * El SQL de datos maestros de la reconstruccion desde cero (backend/sql/reconstruccion/01_DATOS_MAESTROS.sql) y V8 deben declarar EXACTAMENTE
 * el catalogo de Permisos.CATALOGO: una instalacion nueva no puede quedar con permisos de menos ni con textos distintos del codigo.
 */
class DatosMaestrosSqlTest {

    private static final Pattern FILA = Pattern.compile("\\('([A-Z_]+)', '([^']*)'\\)");

    private static Map<String, String> permisosDe(String archivo) throws IOException {
        Map<String, String> m = new TreeMap<>();
        Matcher x = FILA.matcher(Files.readString(Path.of(System.getProperty("user.dir"), archivo), StandardCharsets.UTF_8));
        while (x.find()) m.put(x.group(1), x.group(2));
        return m;
    }

    @Test
    void elSqlDeDatosMaestrosCoincideConElCatalogoDelCodigo() throws IOException {
        assertEquals(new TreeMap<>(Permisos.CATALOGO), permisosDe("sql/reconstruccion/01_DATOS_MAESTROS.sql"));
        assertEquals(new TreeMap<>(Permisos.CATALOGO), permisosDe(FINAL + "/02_DATOS_MAESTROS.sql")); // copia de la carpeta final
    }

    private static final String FINAL = "../docs/sql/BASE DE DATOS FINAL 48 TABLAS";

    @Test
    void losPermisosDeV8CoincidenConElCatalogo() throws IOException {
        Map<String, String> v8 = new TreeMap<>(permisosDe("sql/propuestas/V8__control_gateway_correo.sql"));
        v8.keySet().removeIf(k -> !k.startsWith("CORREO_")); // el patron tambien encaja con listas de los CHECK ('LIBERAR', 'RETENER')
        assertEquals(5, v8.size());
        v8.forEach((k, v) -> assertEquals(Permisos.CATALOGO.get(k), v, k));
    }

    @Test
    void elSqlNoContieneSecretosNiCuentas() throws IOException {
        for (String archivo : new String[] { "sql/reconstruccion/01_DATOS_MAESTROS.sql", FINAL + "/02_DATOS_MAESTROS.sql", FINAL + "/01_ESQUEMA_COMPLETO.sql" }) {
            String sql = Files.readString(Path.of(System.getProperty("user.dir"), archivo), StandardCharsets.UTF_8).toLowerCase();
            for (String prohibido : new String[] { "insert into usuarios", "insert into roles", "$2a$", "$2b$", "insert into factores_mfa" }) {
                assertFalse(sql.contains(prohibido), archivo + ": " + prohibido);
            }
        }
    }
}
