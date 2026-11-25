package com.incidesec.smtp.politicas;

import com.incidesec.smtp.analisis.Analisis;
import com.incidesec.smtp.analisis.Indicador;
import com.incidesec.smtp.recepcion.Sobre;

import java.io.IOException;
import java.io.InputStream;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HexFormat;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Properties;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.regex.Pattern;

/**
 * Política de laboratorio del servidor propio (F4). Misma semántica que el backend
 * ({@code PoliticaCorreoSimulador.cumple} y el Lua del gateway): todas las condiciones presentes deben cumplirse (Y),
 * dentro de una lista basta un valor (O), gana la primera regla por prioridad ascendente y, en empate, por código; si
 * ninguna coincide, se aplica la acción predeterminada. Esquema CERRADO: lo que este servidor no sabe evaluar (SPF, DKIM,
 * DMARC hasta F7, símbolos de Rspamd) se rechaza al cargar en vez de ignorarse.
 * <p>
 * Es una configuración local de laboratorio, NO una segunda fuente de verdad: la configuración operativa vendrá de
 * IncideSec en F5 (con su propia huella). Se carga una vez al arrancar; un archivo inválido impide arrancar.
 */
public final class Politica {

    public static final String FORMATO = "incidesec-smtp-politica/1";
    static final int MAX_REGLAS = 200;
    static final int MAX_LISTA = 50;
    static final Set<String> CONDICIONES = Set.of("indicadores", "puntuacionMinima", "dominiosDestino", "remitentes",
            "adjuntosSha256");
    static final Set<String> NO_EVALUABLES = Set.of("spf", "dkim", "dmarc", "simbolos");
    /** F7: condiciones de autenticación; evaluables solo si el servidor evalúa SPF/DKIM/DMARC de verdad. */
    static final Set<String> AUTENTICACION = Set.of("spf", "dkim", "dmarc");
    private static final Set<String> RESULTADOS = Set.of("PASS", "FAIL", "SOFTFAIL", "NEUTRAL", "NONE", "TEMPERROR", "PERMERROR");
    private static final Pattern CODIGO = Pattern.compile("[A-Za-z0-9][A-Za-z0-9_.-]{0,79}");
    private static final String ETIQUETA = "[a-z0-9]([a-z0-9-]{0,61}[a-z0-9])?";
    private static final Pattern DOMINIO = Pattern.compile(ETIQUETA + "(\\." + ETIQUETA + ")+");
    private static final Pattern REMITENTE = Pattern.compile("[a-z0-9!#$%&'*+/=?^_`{|}~.-]{0,64}@" + ETIQUETA + "(\\." + ETIQUETA + ")+");
    private static final Pattern SHA256 = Pattern.compile("[0-9a-f]{64}");
    private static final Pattern CLAVE_REGLA = Pattern.compile("regla\\.([1-9][0-9]{0,2})\\.([A-Za-z][A-Za-z0-9]*)");

    /**
     * @param codigo            identificador de la regla (único en la política)
     * @param prioridad         1 a 100000; menor se evalúa antes
     * @param accion            acción si coincide
     * @param listas            condiciones de lista en forma canónica (claves y valores ordenados, sin duplicados)
     * @param puntuacionMinima  umbral de la puntuación propia; {@code null} si la regla no lo usa
     */
    public record Regla(String codigo, int prioridad, Accion accion, Map<String, List<String>> listas,
                        BigDecimal puntuacionMinima) {

        public Regla {
            listas = Map.copyOf(listas);
        }

        /** Y entre condiciones, O dentro de cada lista. */
        public boolean cumple(Analisis analisis, Sobre sobre) {
            return cumple(analisis, sobre, Map.of());
        }

        /**
         * F7: con los resultados propios de autenticación ({@code spf}, {@code dkim}, {@code dmarc}). Una condición de
         * autenticación sin resultado (no evaluado) NO se cumple: lo desconocido nunca equivale a PASS.
         */
        public boolean cumple(Analisis analisis, Sobre sobre, Map<String, String> autenticacion) {
            for (String campo : AUTENTICACION) {
                List<String> esperados = listas.get(campo);
                if (esperados != null && !esperados.contains(autenticacion.getOrDefault(campo, "NO_EVALUADO"))) {
                    return false;
                }
            }
            if (puntuacionMinima != null && BigDecimal.valueOf(analisis.puntuacion()).compareTo(puntuacionMinima) < 0) {
                return false;
            }
            List<String> indicadores = listas.get("indicadores");
            if (indicadores != null && analisis.indicadores().stream().map(Enum::name).noneMatch(indicadores::contains)) {
                return false;
            }
            List<String> dominios = listas.get("dominiosDestino");
            if (dominios != null && sobre.destinatarios().stream().map(Politica::dominio)
                    .noneMatch(d -> d != null && dominios.contains(d))) {
                return false;
            }
            List<String> remitentes = listas.get("remitentes");
            if (remitentes != null) {
                String r = sobre.remitente().toLowerCase(Locale.ROOT);
                String d = dominio(r);
                if (!remitentes.contains(r) && !(d != null && remitentes.contains("@" + d))) {
                    return false; // MAIL FROM:<> (remitente vacío) no coincide con ninguna lista de remitentes
                }
            }
            List<String> huellas = listas.get("adjuntosSha256");
            return huellas == null || analisis.adjuntosSha256().stream().anyMatch(huellas::contains);
        }

        String canonica() {
            StringBuilder s = new StringBuilder("regla=").append(codigo).append('|').append(prioridad).append('|').append(accion);
            for (Map.Entry<String, List<String>> e : new TreeMap<>(listas).entrySet()) {
                s.append('|').append(e.getKey()).append('=').append(String.join(",", e.getValue()));
            }
            if (puntuacionMinima != null) {
                s.append("|puntuacionMinima=").append(puntuacionMinima.toPlainString());
            }
            return s.toString();
        }
    }

    /**
     * Trazabilidad de una decisión: qué acción, por qué regla, con qué versión y huella de la política.
     *
     * @param regla       código de la regla aplicada, o {@code PREDETERMINADA}, o {@code ERROR_ANALISIS}
     * @param coincidentes todas las reglas que coincidían, en orden de evaluación (la primera es la aplicada)
     */
    public record Decision(Accion accion, String regla, int version, String huella, List<String> coincidentes) {

        public Decision {
            coincidentes = List.copyOf(coincidentes);
        }

        /** Atributos {@code decision.*} para el estado de la cola. */
        public Map<String, String> comoAtributos() {
            Map<String, String> a = new LinkedHashMap<>();
            a.put("decision.accion", accion.name());
            a.put("decision.regla", regla);
            a.put("decision.politica.version", Integer.toString(version));
            a.put("decision.politica.sha256", huella);
            // H-F4-07: como mucho 20 códigos (20 x 80 < 8192, el tope de un valor del estado) y el total aparte.
            a.put("decision.coincidentes", String.join(",", coincidentes.subList(0, Math.min(20, coincidentes.size()))));
            a.put("decision.coincidentes.total", Integer.toString(coincidentes.size()));
            return a;
        }
    }

    /** Sin archivo de política: ninguna regla y ENTREGAR (todo mensaje válido queda pendiente de entrega). */
    public static final Politica PREDETERMINADA = new Politica(0, Accion.ENTREGAR, List.of());

    private final int version;
    private final Accion predeterminada;
    private final List<Regla> reglas;
    private final String huella;

    private Politica(int version, Accion predeterminada, List<Regla> reglas) {
        this.version = version;
        this.predeterminada = predeterminada;
        this.reglas = reglas.stream().sorted(Comparator.comparingInt(Regla::prioridad).thenComparing(Regla::codigo)).toList();
        this.huella = sha256(canonica());
    }

    /** Carga y valida un archivo {@code .properties}; un enlace simbólico o un archivo mayor de 256 KiB se rechazan. */
    public static Politica cargar(Path archivo) throws IOException {
        return cargar(archivo, false);
    }

    public static Politica cargar(Path archivo, boolean autenticacion) throws IOException {
        if (!Files.isRegularFile(archivo, LinkOption.NOFOLLOW_LINKS) || Files.size(archivo) > 256 * 1024) {
            throw new IOException("archivo de politica ausente, enlazado o demasiado grande");
        }
        Properties p = new Properties();
        try (InputStream in = Files.newInputStream(archivo, LinkOption.NOFOLLOW_LINKS)) {
            p.load(in);
        } catch (IllegalArgumentException e) {
            throw new IOException("archivo de politica ilegible", e);
        }
        try {
            return desde(p, autenticacion);
        } catch (IllegalArgumentException e) {
            throw new IOException("politica invalida: " + e.getMessage(), e);
        }
    }

    /**
     * Valida una política ya leída.
     *
     * @throws IllegalArgumentException con un motivo sin datos sensibles
     */
    public static Politica desde(Properties p) {
        return desde(p, false);
    }

    /** @param autenticacion {@code true} si el servidor evalúa SPF, DKIM y DMARC (F7, {@code --dns-zona} o {@code --dns-sistema}) */
    public static Politica desde(Properties p, boolean autenticacion) {
        if (!FORMATO.equals(p.getProperty("formato"))) {
            throw new IllegalArgumentException("formato desconocido");
        }
        int version = entero(p.getProperty("version"), 1, Integer.MAX_VALUE, "version");
        Accion predeterminada = accion(p.getProperty("predeterminada", "ENTREGAR"));
        if (predeterminada == Accion.RECHAZAR || predeterminada == Accion.DIFERIR) {
            // Una política que rechaza por defecto bloquearía todo el correo ante un error de configuración.
            throw new IllegalArgumentException("la accion predeterminada debe ser ENTREGAR, ADVERTIR o RETENER");
        }
        int n = entero(p.getProperty("reglas", "0"), 0, MAX_REGLAS, "reglas");
        Map<Integer, Map<String, String>> porRegla = new TreeMap<>();
        for (String clave : p.stringPropertyNames()) {
            if (Set.of("formato", "version", "predeterminada", "reglas").contains(clave)) {
                continue;
            }
            var m = CLAVE_REGLA.matcher(clave);
            if (!m.matches() || Integer.parseInt(m.group(1)) > n) {
                throw new IllegalArgumentException("clave desconocida o fuera de rango");
            }
            String campo = m.group(2);
            if (NO_EVALUABLES.contains(campo) && !(autenticacion && AUTENTICACION.contains(campo))) {
                throw new IllegalArgumentException("condicion " + campo + " no evaluable por este servidor (SPF/DKIM/DMARC llegan en F7; "
                        + "no hay simbolos de Rspamd)");
            }
            if (!CONDICIONES.contains(campo) && !AUTENTICACION.contains(campo) && !Set.of("codigo", "prioridad", "accion").contains(campo)) {
                throw new IllegalArgumentException("condicion desconocida: " + campo);
            }
            porRegla.computeIfAbsent(Integer.parseInt(m.group(1)), k -> new TreeMap<>()).put(campo, p.getProperty(clave));
        }
        List<Regla> reglas = new ArrayList<>();
        Set<String> codigos = new HashSet<>();
        for (int i = 1; i <= n; i++) {
            Map<String, String> c = porRegla.getOrDefault(i, Map.of());
            String codigo = c.getOrDefault("codigo", "").strip();
            if (!CODIGO.matcher(codigo).matches() || !codigos.add(codigo)) {
                throw new IllegalArgumentException("regla " + i + ": codigo invalido o repetido");
            }
            int prioridad = entero(c.get("prioridad"), 1, 100_000, "regla " + i + " prioridad");
            Accion accion = accion(c.get("accion"));
            Map<String, List<String>> listas = new TreeMap<>();
            BigDecimal minima = null;
            for (Map.Entry<String, String> e : c.entrySet()) {
                switch (e.getKey()) {
                    case "codigo", "prioridad", "accion" -> {
                    }
                    case "puntuacionMinima" -> minima = puntuacion(e.getValue(), i);
                    default -> listas.put(e.getKey(), lista(e.getKey(), e.getValue(), i));
                }
            }
            if (listas.isEmpty() && minima == null) {
                throw new IllegalArgumentException("regla " + i + ": necesita al menos una condicion");
            }
            reglas.add(new Regla(codigo, prioridad, accion, listas, minima));
        }
        return new Politica(version, predeterminada, reglas);
    }

    /** {@code true} si este servidor sabe evaluar la condición {@code campo} (F5 lo usa para traducir políticas remotas). */
    public static boolean evaluable(String campo) {
        return evaluable(campo, false);
    }

    public static boolean evaluable(String campo, boolean autenticacion) {
        return CONDICIONES.contains(campo) || (autenticacion && AUTENTICACION.contains(campo));
    }

    private static int entero(String v, int min, int max, String que) {
        try {
            int x = Integer.parseInt(v == null ? "" : v.strip());
            if (x < min || x > max) {
                throw new IllegalArgumentException(que + " fuera de rango");
            }
            return x;
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException(que + " no es un entero");
        }
    }

    private static Accion accion(String v) {
        try {
            return Accion.valueOf(v == null ? "" : v.strip().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException("accion invalida (ENTREGAR, ADVERTIR, RETENER, RECHAZAR o DIFERIR)");
        }
    }

    private static BigDecimal puntuacion(String v, int i) {
        try {
            BigDecimal b = new BigDecimal(v.strip());
            if (b.abs().compareTo(BigDecimal.valueOf(1000)) > 0) {
                throw new IllegalArgumentException("regla " + i + ": puntuacionMinima fuera de rango");
            }
            return b.setScale(3, RoundingMode.HALF_UP);
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException("regla " + i + ": puntuacionMinima no numerica");
        }
    }

    /** Lista separada por comas, validada y en forma canónica (ordenada y sin duplicados). */
    private static List<String> lista(String campo, String valor, int i) {
        TreeSet<String> r = new TreeSet<>();
        for (String bruto : valor.split(",", -1)) {
            String v = bruto.strip();
            boolean ok = switch (campo) {
                case "indicadores" -> esIndicador(v = v.toUpperCase(Locale.ROOT));
                case "dominiosDestino" -> v.length() <= 253 && DOMINIO.matcher(v = v.toLowerCase(Locale.ROOT)).matches();
                case "remitentes" -> v.length() <= 320 && REMITENTE.matcher(v = v.toLowerCase(Locale.ROOT)).matches();
                case "adjuntosSha256" -> SHA256.matcher(v = v.toLowerCase(Locale.ROOT)).matches();
                case "spf", "dkim", "dmarc" -> RESULTADOS.contains(v = v.toUpperCase(Locale.ROOT));
                default -> false;
            };
            if (!ok) {
                throw new IllegalArgumentException("regla " + i + ": valor no valido en " + campo);
            }
            r.add(v);
        }
        if (r.isEmpty() || r.size() > MAX_LISTA) {
            throw new IllegalArgumentException("regla " + i + ": cada lista tiene de 1 a " + MAX_LISTA + " valores");
        }
        return List.copyOf(r);
    }

    private static boolean esIndicador(String v) {
        for (Indicador x : Indicador.values()) {
            if (x.name().equals(v)) {
                return true;
            }
        }
        return false;
    }

    /** Decide la acción para un mensaje analizado; nunca lanza. */
    public Decision evaluar(Analisis analisis, Sobre sobre) {
        return evaluar(analisis, sobre, Map.of());
    }

    /** F7: con los resultados de autenticación propios. */
    public Decision evaluar(Analisis analisis, Sobre sobre, Map<String, String> autenticacion) {
        List<String> coincidentes = reglas.stream().filter(r -> r.cumple(analisis, sobre, autenticacion)).map(Regla::codigo).toList();
        if (coincidentes.isEmpty()) {
            return new Decision(predeterminada, "PREDETERMINADA", version, huella, coincidentes);
        }
        Regla primera = reglas.stream().filter(r -> r.codigo().equals(coincidentes.get(0))).findFirst().orElseThrow();
        return new Decision(primera.accion(), primera.codigo(), version, huella, coincidentes);
    }

    /**
     * Reglas con la misma prioridad y distinta acción: el empate se resuelve por código, pero conviene revisarlo.
     * Cada elemento es {@code PRIORIDAD_IGUAL <codigo> <codigo>}.
     */
    public List<String> conflictos() {
        List<String> r = new ArrayList<>();
        for (int i = 0; i < reglas.size(); i++) {
            for (int j = i + 1; j < reglas.size() && reglas.get(j).prioridad() == reglas.get(i).prioridad(); j++) {
                if (reglas.get(i).accion() != reglas.get(j).accion()) {
                    r.add("PRIORIDAD_IGUAL " + reglas.get(i).codigo() + " " + reglas.get(j).codigo());
                }
            }
        }
        return r;
    }

    String canonica() {
        StringBuilder s = new StringBuilder("formato=").append(FORMATO).append('\n')
                .append("version=").append(version).append('\n')
                .append("predeterminada=").append(predeterminada).append('\n');
        for (Regla r : reglas) {
            s.append(r.canonica()).append('\n');
        }
        return s.toString();
    }

    private static String sha256(String texto) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(texto.getBytes(StandardCharsets.US_ASCII)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("el JDK no ofrece SHA-256", e);
        }
    }

    static String dominio(String direccion) {
        int i = direccion.lastIndexOf('@');
        return i < 0 || i == direccion.length() - 1 ? null : direccion.substring(i + 1).toLowerCase(Locale.ROOT);
    }

    public int version() {
        return version;
    }

    public Accion predeterminada() {
        return predeterminada;
    }

    public List<Regla> reglas() {
        return reglas;
    }

    /** SHA-256 de la forma canónica: dos archivos con las mismas reglas en otro orden tienen la misma huella. */
    public String huella() {
        return huella;
    }
}
