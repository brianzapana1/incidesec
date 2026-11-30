import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.Statement;
import java.util.HexFormat;

/**
 * Huella reproducible del esquema (SOLO LECTURA: transaccion READ ONLY, solo SELECT sobre catalogos).
 * Congelacion de la base (D-DB-58): la huella SHA-256 es la referencia definitiva de la estructura.
 * Uso:  java -cp <postgresql.jar> tools/HuellaEsquema.java <ruta_salida.txt> [forma]
 * Modo `forma`: omite la posicion fisica de columna (attnum), que cambia si la base de origen tuvo columnas borradas, y compara por nombre; sirve para comprobar que una base
 * reconstruida desde el SQL del repositorio tiene la MISMA estructura que Incidesec_test. Para una base desechable `incidesec_recon_xxxxxxxx` defina INCIDESEC_HUELLA_URL.
 * Variables: INCIDESEC_TEST_DB_URL/USER/PASSWORD (como VerificarEsquema; exige current_database() = Incidesec_test).
 * Base cloud (Neon): defina INCIDESEC_HUELLA_URL (jdbc:postgresql://HOST/neondb?sslmode=require), INCIDESEC_HUELLA_USER, INCIDESEC_HUELLA_PASSWORD e INCIDESEC_HUELLA_BD_NUBE=<nombre exacto de la base> y use el modo `forma`.
 * La huella de forma de una base cloud recien instalada debe ser identica a la de referencia (solo lectura).
 * Escribe el inventario canonico (tablas, columnas, restricciones, indices, triggers, funciones) y su SHA-256 en <ruta>.sha256.
 * No incluye datos, OIDs, nombres de servidor ni credenciales: dos bases con la misma estructura dan la misma huella.
 */
public class HuellaEsquema {

    static final String[][] SECCIONES = {
        {"COLUMNAS (tabla|pos|columna|tipo|not_null|default)",
         "SELECT c.relname||'|'||@POS@a.attname||'|'||format_type(a.atttypid,a.atttypmod)||'|'||a.attnotnull||'|'||COALESCE(pg_get_expr(d.adbin,d.adrelid),'')"
         + " FROM pg_attribute a JOIN pg_class c ON c.oid=a.attrelid JOIN pg_namespace n ON n.oid=c.relnamespace"
         + " LEFT JOIN pg_attrdef d ON d.adrelid=a.attrelid AND d.adnum=a.attnum"
         + " WHERE n.nspname='public' AND c.relkind='r' AND a.attnum>0 AND NOT a.attisdropped ORDER BY c.relname, @ORDEN@"},
        {"RESTRICCIONES (tabla|nombre|tipo|definicion)",
         "SELECT conrelid::regclass||'|'||conname||'|'||contype::text||'|'||pg_get_constraintdef(oid) FROM pg_constraint"
         + " WHERE connamespace='public'::regnamespace AND conrelid<>0 ORDER BY conrelid::regclass::text, conname"},
        {"INDICES (tabla|nombre|definicion)",
         "SELECT tablename||'|'||indexname||'|'||indexdef FROM pg_indexes WHERE schemaname='public' ORDER BY tablename, indexname"},
        {"TRIGGERS (tabla|nombre|definicion)",
         "SELECT tgrelid::regclass||'|'||tgname||'|'||pg_get_triggerdef(oid) FROM pg_trigger WHERE NOT tgisinternal ORDER BY tgrelid::regclass::text, tgname"},
        {"FUNCIONES (nombre|argumentos|md5 del cuerpo)",
         "SELECT proname||'|'||pg_get_function_identity_arguments(oid)||'|'||md5(@SRC@) FROM pg_proc WHERE pronamespace='public'::regnamespace ORDER BY 1"},
    };

    public static void main(String[] args) throws Exception {
        if (args.length < 1) { System.err.println("Uso: HuellaEsquema <ruta_salida.txt>"); System.exit(2); }
        boolean forma = args.length > 1 && args[1].equals("forma");
        String url = System.getenv("INCIDESEC_HUELLA_URL") != null ? System.getenv("INCIDESEC_HUELLA_URL") : System.getenv("INCIDESEC_TEST_DB_URL"), user = System.getenv("INCIDESEC_HUELLA_USER") != null ? System.getenv("INCIDESEC_HUELLA_USER") : System.getenv("INCIDESEC_TEST_DB_USER"), pass = System.getenv("INCIDESEC_HUELLA_PASSWORD") != null ? System.getenv("INCIDESEC_HUELLA_PASSWORD") : System.getenv("INCIDESEC_TEST_DB_PASSWORD");
        if (url == null || user == null || pass == null) { System.err.println("Faltan INCIDESEC_TEST_DB_URL/USER/PASSWORD"); System.exit(2); }
        StringBuilder sb = new StringBuilder();
        try (Connection c = DriverManager.getConnection(url, user, pass)) {
            c.setReadOnly(true);
            c.setAutoCommit(false);
            try (Statement st = c.createStatement()) {
                String bd = uno(st, "SELECT current_database()");
                if (!(bd.equals("Incidesec_test") || bd.matches("incidesec_recon_[a-z0-9]{8}") || (System.getenv("INCIDESEC_HUELLA_BD_NUBE") != null && bd.equals(System.getenv("INCIDESEC_HUELLA_BD_NUBE"))))) { System.err.println("ABORTADO: base no permitida"); System.exit(3); }
                sb.append("# Huella de esquema IncideSec (solo estructura; sin datos)\n");
                sb.append("tablas=").append(uno(st, "SELECT count(*) FROM pg_class c JOIN pg_namespace n ON n.oid=c.relnamespace WHERE n.nspname='public' AND c.relkind='r'")).append('\n');
                sb.append("columnas=").append(uno(st, "SELECT count(*) FROM pg_attribute a JOIN pg_class c ON c.oid=a.attrelid JOIN pg_namespace n ON n.oid=c.relnamespace WHERE n.nspname='public' AND c.relkind='r' AND a.attnum>0 AND NOT a.attisdropped")).append('\n');
                sb.append("fks=").append(uno(st, "SELECT count(*) FROM pg_constraint WHERE contype='f' AND connamespace='public'::regnamespace")).append('\n');
                sb.append("indices=").append(uno(st, "SELECT count(*) FROM pg_indexes WHERE schemaname='public'")).append('\n');
                sb.append("triggers_usuario=").append(uno(st, "SELECT count(*) FROM pg_trigger WHERE NOT tgisinternal")).append('\n');
                sb.append("funciones_public=").append(uno(st, "SELECT count(*) FROM pg_proc WHERE pronamespace='public'::regnamespace")).append('\n');
                for (String[] s : SECCIONES) {
                    sb.append("\n-- ").append(s[0]).append('\n');
                    String q = s[1].replace("@POS@", forma ? "" : "a.attnum||'|'||").replace("@ORDEN@", forma ? "a.attname" : "a.attnum")
                            .replace("@SRC@", forma ? "replace(prosrc, chr(13), '')" : "prosrc");
                    try (ResultSet rs = st.executeQuery(q)) { while (rs.next()) sb.append(forma ? normalizar(rs.getString(1)) : rs.getString(1)).append('\n'); }
                }
            }
            c.rollback();
        }
        Path out = Path.of(args[0]);
        Files.writeString(out, sb.toString(), StandardCharsets.UTF_8);
        String h = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(sb.toString().getBytes(StandardCharsets.UTF_8)));
        Files.writeString(Path.of(args[0] + ".sha256"), h + "  " + out.getFileName() + "\n");
        System.out.println(sb.substring(0, sb.indexOf("\n\n")));
        System.out.println("sha256=" + h);
    }

    /** Modo forma: PostgreSQL vuelve a escribir CHECK e indices de otra manera al restaurar un volcado (casts y parentesis); se comparan sin casts, parentesis ni espacios. */
    static String normalizar(String s) {
        return s.replaceAll("::[a-z_]+( [a-z_]+)?(\\[\\])?", "").replaceAll("[()\\s]+", "");
    }

    static String uno(Statement st, String q) throws Exception {
        try (ResultSet rs = st.executeQuery(q)) { rs.next(); return rs.getString(1); }
    }
}
