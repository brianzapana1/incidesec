package com.incidesec.smtp.integracion;

import com.incidesec.smtp.cola.SistemaArchivos;
import com.incidesec.smtp.politicas.Politica;

import java.io.IOException;
import java.math.BigDecimal;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.charset.StandardCharsets;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermissions;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Properties;
import java.util.Set;
import java.util.TreeMap;
import java.util.concurrent.atomic.AtomicReference;
import java.util.logging.Logger;
import java.util.regex.Pattern;

/**
 * Políticas de correo administradas desde IncideSec (F5, D-SMTP-F5-02). IncideSec (frontend + backend) es la fuente de
 * verdad: este servidor descarga cada despliegue, comprueba su huella, lo TRADUCE a su formato propio y lo valida con
 * {@link Politica#desde} (esquema cerrado). Solo entonces lo publica en su caché durable y lo activa de forma atómica;
 * después confirma a IncideSec el resultado real.
 * <p>
 * Traducción (adaptación explícita, H-INT-18):
 * <ul>
 *   <li>{@code dominiosDestino}, {@code remitentes}, {@code adjuntosSha256}: iguales.</li>
 *   <li>{@code simbolos}: solo si TODOS son indicadores propios {@code ISC_*} (se evalúan como {@code indicadores}).
 *       Un símbolo de Rspamd no existe en este servidor: despliegue FALLIDO, nunca se ignora.</li>
 *   <li>{@code puntuacionMinima}: en IncideSec es la puntuación de Rspamd; la puntuación ISC tiene otra escala. No se
 *       reinterpreta: FALLIDO.</li>
 *   <li>{@code spf}, {@code dkim}, {@code dmarc}: solo cuando el servidor los evalúa de verdad (F7); antes, FALLIDO.</li>
 * </ul>
 * Si IncideSec no responde se sigue aplicando la última configuración válida confirmada (nunca una incompleta).
 */
public final class PoliticasRemotas {

    private static final Logger LOG = Logger.getLogger(PoliticasRemotas.class.getName());
    static final String DIR = "politicas-incidesec";
    static final Set<String> CLAVES_CONFIG = Set.of("accion", "activa", "codigo", "condiciones", "politicaId", "prioridad", "version");
    static final Set<String> CLAVES_CONDICION = Set.of("dominiosDestino", "remitentes", "simbolos", "spf", "dkim", "dmarc",
            "adjuntosSha256", "puntuacionMinima");
    private static final Pattern UUID = Pattern.compile("[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}");
    private static final Pattern SHA256 = Pattern.compile("[0-9a-f]{64}");
    static final int MAX_CONFIG = 64 * 1024;

    /** Despliegue rechazado con un código de motivo fijo (sin texto del usuario: lo leen personas con FUENTES_LEER). */
    static final class Invalido extends Exception {
        private static final long serialVersionUID = 1L;
        final String codigo;

        Invalido(String codigo) {
            super(codigo);
            this.codigo = codigo;
        }
    }

    private final Path dir;
    private final Path resultados;
    private final SistemaArchivos fs;
    private final boolean autenticacion;
    private final AtomicReference<Politica> vigente = new AtomicReference<>();
    /**
     * false mientras la cache este VACIA y IncideSec no haya confirmado que no hay nada que reaplicar (gateway nuevo, cola nueva o cache perdida). Sin esto, el mensaje que llegue
     * en ese intervalo se decidiria con la politica predeterminada y se ENTREGARIA aunque exista una politica publicada de retencion (revision 2026-12-05).
     */
    private final java.util.concurrent.atomic.AtomicBoolean sincronizada = new java.util.concurrent.atomic.AtomicBoolean();
    /** Configuración aplicada por politicaId (texto JSON tal como lo firmó IncideSec). */
    private final Map<String, String> aplicadas = new TreeMap<>();

    /**
     * Carga la caché. Un archivo de la caché que no se pueda validar impide arrancar: aplicar el resto podría ser más
     * permisivo que lo que IncideSec confirmó (falta una regla de RECHAZAR, por ejemplo).
     */
    public PoliticasRemotas(Path directorioCola, SistemaArchivos fs) throws IOException {
        this(directorioCola, fs, false);
    }

    /** @param autenticacion F7: el servidor evalúa SPF/DKIM/DMARC, así que esas condiciones son evaluables */
    public PoliticasRemotas(Path directorioCola, SistemaArchivos fs, boolean autenticacion) throws IOException {
        this.autenticacion = autenticacion;
        this.fs = fs;
        this.dir = crear(directorioCola.resolve(DIR));
        this.resultados = crear(dir.resolve("resultados"));
        for (Path f : listar(dir)) {
            String n = f.getFileName().toString();
            if (!n.endsWith(".json") || !Files.isRegularFile(f, LinkOption.NOFOLLOW_LINKS)) {
                continue;
            }
            String id = n.substring(0, n.length() - 5);
            if (!UUID.matcher(id).matches() || Files.size(f) > MAX_CONFIG) {
                throw new IOException("cache de politicas: archivo no valido " + n);
            }
            aplicadas.put(id, Files.readString(f, StandardCharsets.UTF_8));
        }
        try {
            vigente.set(construir(aplicadas, autenticacion));
        } catch (Invalido e) {
            throw new IOException("cache de politicas no valida: " + e.codigo);
        }
        sincronizada.set(!aplicadas.isEmpty());
        LOG.info("politicas IncideSec en cache: " + aplicadas.size() + " sha256=" + vigente.get().huella()
                + (aplicadas.isEmpty() ? " (cache vacia: no se acepta correo hasta sincronizar con IncideSec)" : ""));
    }

    /** true si la cache tiene politicas o IncideSec ya confirmo la resincronizacion. */
    public boolean sincronizada() {
        return sincronizada.get();
    }

    public void marcarSincronizada() {
        if (sincronizada.compareAndSet(false, true)) {
            LOG.info("politicas: sincronizacion inicial con IncideSec completada");
        }
    }

    /** La política vigente; la lee {@code ClasificadorPoliticas} en cada mensaje. */
    public Politica actual() {
        return vigente.get();
    }

    /** Resultado de tratar un despliegue: estado para IncideSec, huella aplicada y código de error. */
    public record Resultado(String estado, String hashAplicado, String error) {
        Map<String, Object> comoJson() {
            Map<String, Object> m = new java.util.LinkedHashMap<>();
            m.put("estado", estado);
            m.put("hashAplicado", hashAplicado);
            m.put("error", error);
            return m;
        }
    }

    /**
     * Trata un despliegue {@code {id, tipo, politicaId, config, hash}} y devuelve el resultado a confirmar. Si ya se
     * trató (el resultado está guardado), devuelve el mismo sin volver a aplicarlo: confirmar es idempotente.
     */
    public synchronized Resultado tratar(Map<String, Object> d) throws IOException {
        String id = d.get("id") instanceof String s && UUID.matcher(s).matches() ? s : null;
        if (id == null) {
            throw new IOException("despliegue sin id valido"); // no hay a quien informar
        }
        Optional<Resultado> previo = guardado(id);
        if (previo.isPresent()) {
            return previo.get();
        }
        Resultado r;
        try {
            r = aplicar(d);
        } catch (Invalido e) {
            r = new Resultado("FALLIDO", null, e.codigo);
            LOG.warning("politicas: despliegue " + id + " FALLIDO " + e.codigo);
        }
        guardar(id, r);
        return r;
    }

    private Resultado aplicar(Map<String, Object> d) throws Invalido, IOException {
        String tipo = d.get("tipo") instanceof String s ? s : "";
        String politicaId = d.get("politicaId") instanceof String s && UUID.matcher(s).matches() ? s : null;
        String config = d.get("config") instanceof String s ? s : null;
        String hash = d.get("hash") instanceof String s && SHA256.matcher(s).matches() ? s : null;
        if (politicaId == null || config == null || hash == null || !Set.of("PUBLICAR", "DESACTIVAR").contains(tipo)
                || config.length() > MAX_CONFIG) {
            throw new Invalido("DESPLIEGUE_MALFORMADO");
        }
        if (!sha256(config).equals(hash)) {
            throw new Invalido("HASH_NO_COINCIDE");
        }
        Map<String, Object> cfg = leerConfig(config);
        if (!politicaId.equals(cfg.get("politicaId")) || !Boolean.valueOf(tipo.equals("PUBLICAR")).equals(cfg.get("activa"))) {
            throw new Invalido("CONFIG_INVALIDA");
        }
        Map<String, String> candidato = new TreeMap<>(aplicadas);
        if (tipo.equals("PUBLICAR")) {
            candidato.put(politicaId, config);
        } else {
            candidato.remove(politicaId);
        }
        Politica nueva = construir(candidato, autenticacion); // valida el CONJUNTO antes de tocar nada
        Path archivo = dir.resolve(politicaId + ".json");
        if (tipo.equals("PUBLICAR")) {
            escribirDurable(archivo, config.getBytes(StandardCharsets.UTF_8));
        } else {
            Files.deleteIfExists(archivo);
            fs.sincronizarDirectorio(dir);
        }
        aplicadas.clear();
        aplicadas.putAll(candidato);
        vigente.set(nueva); // atómico: un mensaje se evalúa con la anterior o con la nueva, nunca con una mezcla
        LOG.info("politicas: " + tipo + " " + politicaId + " aplicado; conjunto sha256=" + nueva.huella() + " reglas="
                + nueva.reglas().size());
        return new Resultado("CONFIRMADO", hash, null);
    }

    /** Valida y traduce todas las configuraciones a una {@link Politica} propia; ENTREGAR si ninguna coincide. */
    static Politica construir(Map<String, String> configs, boolean autenticacion) throws Invalido {
        Properties p = new Properties();
        p.setProperty("formato", Politica.FORMATO);
        p.setProperty("version", Long.toString(versionDelConjunto(configs)));
        p.setProperty("predeterminada", "ENTREGAR"); // semántica del backend: sin política coincidente, se entrega
        p.setProperty("reglas", Integer.toString(configs.size()));
        int i = 0;
        for (String config : configs.values()) {
            i++;
            traducir(leerConfig(config), i, p, autenticacion);
        }
        try {
            return Politica.desde(p, autenticacion);
        } catch (IllegalArgumentException e) {
            throw new Invalido("POLITICA_INVALIDA");
        }
    }

    /**
     * Version del CONJUNTO vigente = suma de la version de cada politica activa (la que asigna el backend al editarla). Antes era la constante 1 (HM-10, 2026-12-03):
     * el evento decia «version 1» con cualquier conjunto. Cambia al publicar o editar una politica; NO es unica (dos conjuntos distintos pueden sumar lo mismo):
     * el identificador exacto del conjunto es su SHA-256 ({@code politica.sha256}). Sin politicas, 1.
     */
    static long versionDelConjunto(Map<String, String> configs) throws Invalido {
        long suma = 0;
        for (String config : configs.values()) {
            if (!(leerConfig(config).get("version") instanceof BigDecimal v)) {
                throw new Invalido("CONFIG_INVALIDA");
            }
            try {
                int n = v.intValueExact();
                if (n < 1) {
                    throw new Invalido("CONFIG_INVALIDA");
                }
                suma += n;
            } catch (ArithmeticException e) {
                throw new Invalido("CONFIG_INVALIDA");
            }
        }
        return Math.max(1, Math.min(suma, Integer.MAX_VALUE));
    }

    static Map<String, Object> leerConfig(String config) throws Invalido {
        Map<String, Object> cfg;
        try {
            cfg = Json.objeto(Json.leer(config), "config");
        } catch (IllegalArgumentException e) {
            throw new Invalido("CONFIG_INVALIDA");
        }
        if (!cfg.keySet().equals(CLAVES_CONFIG)) {
            throw new Invalido("CONFIG_INVALIDA");
        }
        return cfg;
    }

    private static void traducir(Map<String, Object> cfg, int i, Properties p, boolean autenticacion) throws Invalido {
        String pre = "regla." + i + ".";
        if (!(cfg.get("codigo") instanceof String codigo) || !(cfg.get("accion") instanceof String accion)
                || !(cfg.get("prioridad") instanceof BigDecimal prioridad) || !(cfg.get("version") instanceof BigDecimal)) {
            throw new Invalido("CONFIG_INVALIDA");
        }
        p.setProperty(pre + "codigo", codigo);
        p.setProperty(pre + "accion", accion);
        p.setProperty(pre + "prioridad", prioridad.toPlainString());
        Map<String, Object> cond;
        try {
            cond = Json.objeto(cfg.get("condiciones"), "condiciones");
        } catch (IllegalArgumentException e) {
            throw new Invalido("CONFIG_INVALIDA");
        }
        if (cond.isEmpty() || !CLAVES_CONDICION.containsAll(cond.keySet())) {
            throw new Invalido("CONFIG_INVALIDA");
        }
        for (Map.Entry<String, Object> c : cond.entrySet()) {
            String campo = c.getKey();
            if (campo.equals("puntuacionMinima")) {
                throw new Invalido("CONDICION_NO_EVALUABLE:puntuacionMinima"); // escala de Rspamd, no la ISC
            }
            List<String> valores = new ArrayList<>();
            try {
                for (Object v : Json.lista(c.getValue(), campo)) {
                    valores.add(Json.texto(v, campo));
                }
            } catch (IllegalArgumentException e) {
                throw new Invalido("CONFIG_INVALIDA");
            }
            if (valores.isEmpty() || valores.stream().anyMatch(v -> v.contains(",") || v.isBlank())) {
                throw new Invalido("CONFIG_INVALIDA");
            }
            String destino = campo;
            if (campo.equals("simbolos")) {
                if (!valores.stream().allMatch(v -> v.startsWith("ISC_"))) {
                    throw new Invalido("CONDICION_NO_EVALUABLE:simbolos"); // símbolos de Rspamd: este servidor no los tiene
                }
                destino = "indicadores";
            }
            if (!Politica.evaluable(destino, autenticacion)) {
                throw new Invalido("CONDICION_NO_EVALUABLE:" + campo);
            }
            p.setProperty(pre + destino, String.join(",", valores));
        }
    }

    // ------------------------------------------------------------------ persistencia

    private Optional<Resultado> guardado(String despliegue) throws IOException {
        Path f = resultados.resolve(despliegue);
        if (!Files.isRegularFile(f, LinkOption.NOFOLLOW_LINKS)) {
            return Optional.empty();
        }
        String[] t = Files.readString(f, StandardCharsets.US_ASCII).strip().split(" ", -1);
        if (t.length == 2 && t[0].equals("CONFIRMADO") && SHA256.matcher(t[1]).matches()) {
            return Optional.of(new Resultado("CONFIRMADO", t[1], null));
        }
        if (t.length == 2 && t[0].equals("FALLIDO")) {
            return Optional.of(new Resultado("FALLIDO", null, t[1]));
        }
        throw new IOException("resultado guardado ilegible: " + despliegue);
    }

    private void guardar(String despliegue, Resultado r) throws IOException {
        String linea = r.estado() + " " + (r.estado().equals("CONFIRMADO") ? r.hashAplicado() : r.error());
        escribirDurable(resultados.resolve(despliegue), linea.getBytes(StandardCharsets.US_ASCII));
    }

    private void escribirDurable(Path destino, byte[] datos) throws IOException {
        Path temporal = destino.resolveSibling(destino.getFileName() + ".tmp");
        Files.deleteIfExists(temporal);
        try (FileChannel c = fs.crear(temporal)) {
            ByteBuffer b = ByteBuffer.wrap(datos);
            while (b.hasRemaining()) {
                c.write(b);
            }
            fs.forzar(c);
        }
        fs.reemplazar(temporal, destino);
        fs.sincronizarDirectorio(destino.getParent());
    }

    private static Path crear(Path d) throws IOException {
        if (Files.isSymbolicLink(d)) {
            throw new IOException("enlace simbolico en " + d.getFileName());
        }
        if (!Files.exists(d, LinkOption.NOFOLLOW_LINKS)) {
            Files.createDirectory(d);
        }
        if (d.getFileSystem().supportedFileAttributeViews().contains("posix")) {
            Files.setPosixFilePermissions(d, PosixFilePermissions.fromString("rwx------"));
        }
        return d;
    }

    private static List<Path> listar(Path d) throws IOException {
        List<Path> r = new ArrayList<>();
        try (DirectoryStream<Path> ds = Files.newDirectoryStream(d)) {
            ds.forEach(r::add);
        }
        return r;
    }

    static String sha256(String texto) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(texto.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
