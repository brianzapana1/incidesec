import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.Statement;

/**
 * Verificacion de esquema SOLO LECTURA (solo SELECT sobre catalogos y conteos).
 * Uso:  java -cp <postgresql.jar> tools/VerificarEsquema.java dev|test
 * dev  -> INCIDESEC_DB_URL/USER/PASSWORD       y exige current_database() = incidesec_dev
 * test -> INCIDESEC_TEST_DB_URL/USER/PASSWORD  y exige current_database() = Incidesec_test
 * No imprime URL, usuario ni contrasena.
 */
public class VerificarEsquema {

    static final String[] IDENTIDAD = {"organizaciones", "usuarios", "roles", "permisos",
            "usuario_roles", "rol_permisos", "sesiones", "eventos_auditoria"};

    public static void main(String[] args) throws Exception {
        if (args.length != 1 || !(args[0].equals("dev") || args[0].equals("test"))) {
            System.err.println("Uso: VerificarEsquema dev|test");
            System.exit(2);
        }
        String esperada = args[0].equals("dev") ? "incidesec_dev" : "Incidesec_test";
        String pref = args[0].equals("dev") ? "INCIDESEC_DB_" : "INCIDESEC_TEST_DB_";
        String url = System.getenv(pref + "URL"), user = System.getenv(pref + "USER"), pass = System.getenv(pref + "PASSWORD");
        if (url == null || user == null || pass == null) {
            System.err.println("Faltan variables " + pref + "URL, " + pref + "USER, " + pref + "PASSWORD");
            System.exit(2);
        }
        try (Connection c = DriverManager.getConnection(url, user, pass)) {
            c.setReadOnly(true);
            c.setAutoCommit(false); // transaccion READ ONLY
            try (Statement st = c.createStatement()) {
                String bd = uno(st, "SELECT current_database()");
                if (!esperada.equals(bd)) {
                    System.err.println("ABORTADO: current_database() no es " + esperada);
                    System.exit(3);
                }
                System.out.println("== base=" + bd + " version=" + uno(st, "SHOW server_version")
                        + " read_only_tx=" + uno(st, "SHOW transaction_read_only"));
                System.out.println("tablas=" + uno(st, "SELECT count(*) FROM information_schema.tables WHERE table_schema='public' AND table_type='BASE TABLE'"));
                System.out.println("columnas=" + uno(st, "SELECT count(*) FROM information_schema.columns c JOIN information_schema.tables t USING (table_schema,table_name) WHERE c.table_schema='public' AND t.table_type='BASE TABLE'"));
                System.out.println("fks=" + uno(st, "SELECT count(*) FROM pg_constraint WHERE contype='f' AND connamespace='public'::regnamespace"));
                System.out.println("triggers_usuario=" + uno(st, "SELECT count(*) FROM pg_trigger WHERE NOT tgisinternal"));
                System.out.println("flyway=" + uno(st, "SELECT count(*) FROM information_schema.tables WHERE table_schema='public' AND table_name='flyway_schema_history'"));
                String in = "('" + String.join("','", IDENTIDAD) + "')";

                System.out.println("-- TODAS (tabla|columna|tipo|null)");
                imprimir(st, "SELECT c.table_name||'|'||c.column_name||'|'||c.data_type||COALESCE('('||c.character_maximum_length||')','')||'|'||c.is_nullable"
                        + " FROM information_schema.columns c JOIN information_schema.tables t USING (table_schema,table_name)"
                        + " WHERE c.table_schema='public' AND t.table_type='BASE TABLE' ORDER BY c.table_name, c.ordinal_position");
                System.out.println("-- CHECKS (tabla|definicion)");
                imprimir(st, "SELECT conrelid::regclass||'|'||pg_get_constraintdef(oid) FROM pg_constraint"
                        + " WHERE contype='c' AND connamespace='public'::regnamespace ORDER BY 1");
                System.out.println("-- INDICES NOMBRADOS (indice)");
                imprimir(st, "SELECT indexname FROM pg_indexes WHERE schemaname='public' AND indexname ~ '^(ix|ux)_' ORDER BY 1");
                System.out.println("-- FKS (tabla|definicion)");
                imprimir(st, "SELECT conrelid::regclass||'|'||pg_get_constraintdef(oid) FROM pg_constraint"
                        + " WHERE contype='f' AND connamespace='public'::regnamespace ORDER BY 1");

                System.out.println("-- COLUMNAS (tabla|pos|columna|tipo|null|default)");
                imprimir(st, "SELECT table_name||'|'||ordinal_position||'|'||column_name||'|'||data_type"
                        + "||COALESCE('('||character_maximum_length||')','')||'|'||is_nullable||'|'||COALESCE(column_default,'-')"
                        + " FROM information_schema.columns WHERE table_schema='public' AND table_name IN " + in
                        + " ORDER BY table_name, ordinal_position");

                System.out.println("-- CONSTRAINTS (tabla|nombre|tipo|definicion)");
                imprimir(st, "SELECT conrelid::regclass||'|'||conname||'|'||contype::text||'|'||pg_get_constraintdef(oid)"
                        + " FROM pg_constraint WHERE connamespace='public'::regnamespace AND conrelid::regclass::text IN " + in
                        + " ORDER BY conrelid::regclass::text, conname");

                System.out.println("-- INDICES");
                imprimir(st, "SELECT tablename||'|'||indexdef FROM pg_indexes WHERE schemaname='public' AND tablename IN " + in
                        + " ORDER BY tablename, indexname");

                System.out.println("-- TRIGGERS (identidad)");
                imprimir(st, "SELECT tgrelid::regclass||'|'||tgname FROM pg_trigger WHERE NOT tgisinternal AND tgrelid::regclass::text IN " + in
                        + " ORDER BY 1");

                System.out.println("-- FILAS (solo conteos)");
                for (String t : IDENTIDAD) {
                    System.out.println(t + "=" + uno(st, "SELECT count(*) FROM " + t));
                }
            }
            c.rollback();
        }
    }

    static String uno(Statement st, String sql) throws Exception {
        try (ResultSet rs = st.executeQuery(sql)) {
            return rs.next() ? rs.getString(1) : "?";
        }
    }

    static void imprimir(Statement st, String sql) throws Exception {
        try (ResultSet rs = st.executeQuery(sql)) {
            while (rs.next()) System.out.println(rs.getString(1));
        }
    }
}
