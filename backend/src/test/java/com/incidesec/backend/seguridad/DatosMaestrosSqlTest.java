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
        // Los maestros congelan el catalogo ANTERIOR a V9; CORREO_LIBERAR_DIRECTO lo agrega V9 (la reconstruccion la aplica despues, como V8 en su momento)
        Map<String, String> sinV9 = new TreeMap<>(Permisos.CATALOGO);
        sinV9.remove(Permisos.CORREO_LIBERAR_DIRECTO);
        assertEquals(sinV9, permisosDe("sql/reconstruccion/01_DATOS_MAESTROS.sql"));
        assertEquals(sinV9, permisosDe(FINAL + "/02_DATOS_MAESTROS.sql")); // copia de la carpeta final
    }

    @Test
    void elPermisoDeV9CoincideConElCatalogoYNoSeAsignaAningunRol() throws IOException {
        Map<String, String> v9 = new TreeMap<>(permisosDe("sql/propuestas/V9__liberacion_directa.sql"));
        v9.keySet().removeIf(k -> !k.startsWith("CORREO_")); // el patron tambien encaja con las listas de los CHECK ('DOBLE', 'DIRECTA')
        assertEquals(Map.of(Permisos.CORREO_LIBERAR_DIRECTO, Permisos.CATALOGO.get(Permisos.CORREO_LIBERAR_DIRECTO)), v9);
        String sql = Files.readString(Path.of(System.getProperty("user.dir"), "sql/propuestas/V9__liberacion_directa.sql"), StandardCharsets.UTF_8).toLowerCase();
        assertFalse(sql.contains("insert into rol_permisos"), "V9 no concede el permiso: lo concede cada organizacion desde Roles");
    }

    private static final String FINAL = "sql/historico/BASE DE DATOS FINAL 48 TABLAS";
    /** Estructura OFICIAL de instalacion (49 tablas, V1 a V10 consolidadas). */
    private static final String BD_FINAL = "sql/propuestas/BD FINAL";

    @Test
    void losDatosInicialesDeBdFinalSonExactamenteElCatalogoYNoTienenCuentasNiSecretos() throws IOException {
        assertEquals(new TreeMap<>(Permisos.CATALOGO), permisosDe(BD_FINAL + "/02_DATOS_INICIALES.sql"));
        for (String archivo : new String[] { BD_FINAL + "/01_ESQUEMA_COMPLETO.sql", BD_FINAL + "/02_DATOS_INICIALES.sql" }) {
            String sql = Files.readString(Path.of(System.getProperty("user.dir"), archivo), StandardCharsets.UTF_8).toLowerCase();
            for (String prohibido : new String[] { "insert into usuarios", "insert into roles", "insert into administradores_plataforma",
                    "$2a$", "$2b$", "insert into factores_mfa", "drop table", "drop database" }) {
                assertFalse(sql.contains(prohibido), archivo + ": " + prohibido);
            }
        }
    }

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
