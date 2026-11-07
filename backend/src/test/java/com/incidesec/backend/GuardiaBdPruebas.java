package com.incidesec.backend;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.springframework.context.ApplicationContextInitializer;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.core.env.ConfigurableEnvironment;

/**
 * Se ejecuta antes de crear el contexto Spring en las pruebas de integracion.
 * Aborta si la conexion efectiva no es exactamente la BD Incidesec_test. Solo lee (SELECT current_database()).
 */
public final class GuardiaBdPruebas implements ApplicationContextInitializer<ConfigurableApplicationContext> {

    static final String BD_PERMITIDA = "Incidesec_test"; // nombre real, con mayuscula inicial; equals() distingue mayusculas
    private static final Pattern URL_PG = Pattern.compile("^jdbc:postgresql://[^/?;]+/([^/?;]+)(?:[?;].*)?$");

    @Override
    public void initialize(ConfigurableApplicationContext ctx) {
        ConfigurableEnvironment env = ctx.getEnvironment();
        if (!env.acceptsProfiles(org.springframework.core.env.Profiles.of("test"))) {
            throw new IllegalStateException("Pruebas de integracion sin perfil 'test': abortado.");
        }
        verificar(env.getProperty("spring.datasource.url"),
                env.getProperty("spring.datasource.username"),
                env.getProperty("spring.datasource.password"));
    }

    static void verificar(String url, String usuario, String clave) {
        if (esVacio(url) || esVacio(usuario) || esVacio(clave)) {
            throw new IllegalStateException(
                    "Defina INCIDESEC_TEST_DB_URL, INCIDESEC_TEST_DB_USER e INCIDESEC_TEST_DB_PASSWORD. Pruebas abortadas.");
        }
        // 1) Nombre declarado en la URL, antes de abrir ninguna conexion.
        if (!BD_PERMITIDA.equals(nombreBdDeUrl(url))) {
            throw new IllegalStateException("La URL de pruebas no apunta a '" + BD_PERMITIDA + "'. Pruebas abortadas.");
        }
        // 2) Nombre real informado por el servidor.
        try (Connection c = DriverManager.getConnection(url, usuario, clave)) {
            c.setReadOnly(true);
            try (var st = c.createStatement(); ResultSet rs = st.executeQuery("SELECT current_database()")) {
                if (!rs.next() || !BD_PERMITIDA.equals(rs.getString(1))) {
                    throw new IllegalStateException("current_database() no es '" + BD_PERMITIDA + "'. Pruebas abortadas.");
                }
            }
        } catch (SQLException e) {
            // Sin url ni credenciales en el mensaje.
            throw new IllegalStateException("No se pudo comprobar la BD de pruebas (" + e.getSQLState() + "). Pruebas abortadas.");
        }
    }

    static String nombreBdDeUrl(String url) {
        if (url == null) return null;
        Matcher m = URL_PG.matcher(url.trim());
        return m.matches() ? m.group(1) : null;
    }

    private static boolean esVacio(String s) {
        return s == null || s.isBlank();
    }
}
