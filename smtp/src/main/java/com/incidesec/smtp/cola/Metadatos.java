package com.incidesec.smtp.cola;

import com.incidesec.smtp.protocolo.RutaSmtp;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.time.Instant;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.TreeMap;
import java.util.regex.Pattern;

/**
 * Sobre y datos de control de un mensaje de la cola, guardados en {@code estado/<id>.properties}.
 * Formato {@link Properties} en ASCII (los caracteres no ASCII se escapan como {@code \}{@code uXXXX}): el JDK lo lee y lo
 * escribe sin dependencias. Al leerlo se valida todo; un archivo que no cumple es corrupto, no se «arregla».
 *
 * @param id            identificador de cola; coincide con el nombre de los dos archivos
 * @param estado        estado del mensaje aceptado
 * @param recibido      instante de la aceptación, en UTC
 * @param helo          argumento de HELO o EHLO
 * @param remitente     ruta inversa de MAIL FROM; vacía para {@code <>}
 * @param destinatarios buzones canónicos aceptados por RCPT, en orden; cada uno queda pendiente de entrega (F6)
 * @param octetos       tamaño del contenido guardado
 * @param sha256        huella del contenido guardado, en hexadecimal en minúsculas
 * @param sesion        identificador interno de la conexión ({@code c<n>}), para cruzar con el registro
 * @param ipCliente     dirección del cliente (en F2 siempre de loopback)
 * @param atributos     F4: resultado del análisis ({@code analisis.*}) y de la política ({@code decision.*}); vacío en F2
 */
public record Metadatos(String id, EstadoMensaje estado, Instant recibido, String helo, String remitente,
                        List<String> destinatarios, long octetos, String sha256, String sesion, String ipCliente,
                        Map<String, String> atributos) {

    public static final String FORMATO = "incidesec-smtp-cola/1";
    /** Un archivo de estado mayor que esto no se lee: es corrupto (evita cargar en memoria un archivo arbitrario). */
    public static final int MAX_OCTETOS_ARCHIVO = 256 * 1024; // F6: hasta 100 destinatarios con su entrega
    private static final Pattern SHA256 = Pattern.compile("[0-9a-f]{64}");
    private static final Pattern TEXTO = Pattern.compile("[\\x21-\\x7E]{0,512}"); // HELO y MAIL caben en una línea de comando de 512
    private static final Pattern SESION = Pattern.compile("c[0-9]{1,19}");
    private static final Pattern IP = Pattern.compile("[0-9A-Fa-f.:%]{1,64}");
    /**
     * Espacios de nombres de atributos; nunca pisan los campos de control. analisis/decision: F4; orden: F5;
     * entrega: F6 ({@code entrega.<n>.estado} da el valor de {@code destinatario.<n>.entrega}); autenticacion: F7; evaluacion: F8.
     */
    static final List<String> ESPACIOS = List.of("analisis.", "decision.", "orden.", "entrega.", "autenticacion.", "evaluacion.");
    private static final Pattern CLAVE_ATRIBUTO = Pattern.compile("(analisis|decision|orden|entrega|autenticacion|evaluacion)\\.[A-Za-z0-9.]{1,60}");
    private static final Pattern VALOR_ATRIBUTO = Pattern.compile("[\\x20-\\x7E]{0,8192}");
    private static final Pattern ENTREGA = Pattern.compile("PENDIENTE|ENTREGADO|FALLIDO");
    static final int MAX_ATRIBUTOS = 512;

    public Metadatos {
        destinatarios = List.copyOf(destinatarios);
        if (atributos.size() > MAX_ATRIBUTOS) {
            throw new IllegalArgumentException("demasiados atributos");
        }
        for (Map.Entry<String, String> e : atributos.entrySet()) {
            if (!CLAVE_ATRIBUTO.matcher(e.getKey()).matches() || !VALOR_ATRIBUTO.matcher(e.getValue()).matches()) {
                throw new IllegalArgumentException("atributo no valido");
            }
            if (e.getKey().startsWith("entrega.") && e.getKey().endsWith(".estado") && !ENTREGA.matcher(e.getValue()).matches()) {
                throw new IllegalArgumentException("estado de entrega no valido");
            }
        }
        atributos = Map.copyOf(new TreeMap<>(atributos));
    }

    /** Texto del archivo de estado. */
    public byte[] serializar() throws IOException {
        Properties p = new Properties();
        p.setProperty("formato", FORMATO);
        p.setProperty("id", id);
        p.setProperty("estado", estado.name());
        p.setProperty("recibido", recibido.toString());
        p.setProperty("helo", helo);
        p.setProperty("remitente", remitente);
        p.setProperty("destinatarios", Integer.toString(destinatarios.size()));
        for (int i = 0; i < destinatarios.size(); i++) {
            p.setProperty("destinatario." + (i + 1), destinatarios.get(i));
            p.setProperty("destinatario." + (i + 1) + ".entrega", entrega(i + 1));
        }
        p.setProperty("octetos", Long.toString(octetos));
        p.setProperty("sha256", sha256);
        p.setProperty("sesion", sesion);
        p.setProperty("ipCliente", ipCliente);
        atributos.forEach(p::setProperty);
        ByteArrayOutputStream salida = new ByteArrayOutputStream();
        p.store(salida, null); // ISO-8859-1 con escapes \\uXXXX: el archivo es ASCII
        return salida.toByteArray();
    }

    /**
     * Lee y valida un archivo de estado.
     *
     * @param idEsperado el identificador que indica el nombre del archivo
     * @throws IOException si el archivo no es un estado válido de ese identificador
     */
    public static Metadatos leer(byte[] datos, String idEsperado, long maxOctetosMensaje) throws IOException {
        if (datos.length > MAX_OCTETOS_ARCHIVO) {
            throw new IOException("archivo de estado demasiado grande");
        }
        Properties p = new Properties();
        try {
            p.load(new ByteArrayInputStream(datos));
        } catch (IllegalArgumentException e) {
            throw new IOException("archivo de estado ilegible", e); // escape \\u mal formado
        }
        if (!FORMATO.equals(p.getProperty("formato"))) {
            throw new IOException("formato desconocido");
        }
        String id = p.getProperty("id");
        if (!IdCola.valido(id) || !id.equals(idEsperado)) {
            throw new IOException("el identificador no coincide con el nombre del archivo");
        }
        EstadoMensaje estado;
        Instant recibido;
        long octetos;
        int n;
        try {
            estado = EstadoMensaje.valueOf(requerido(p, "estado"));
            recibido = Instant.parse(requerido(p, "recibido"));
            octetos = Long.parseLong(requerido(p, "octetos"));
            n = Integer.parseInt(requerido(p, "destinatarios"));
        } catch (IllegalArgumentException | DateTimeParseException e) {
            throw new IOException("campo de estado no valido", e); // NumberFormatException es IllegalArgumentException
        }
        if (octetos < 0 || octetos > maxOctetosMensaje) {
            throw new IOException("tamano fuera de rango");
        }
        if (n < 1 || n > 100) {
            throw new IOException("numero de destinatarios fuera de rango");
        }
        List<String> destinatarios = new ArrayList<>(n);
        for (int i = 1; i <= n; i++) {
            String d = requerido(p, "destinatario." + i);
            if (!RutaSmtp.buzonValido(d)) {
                throw new IOException("destinatario no valido");
            }
            destinatarios.add(d);
        }
        String sha = requerido(p, "sha256");
        String helo = requerido(p, "helo");
        String remitente = requerido(p, "remitente");
        String sesion = requerido(p, "sesion");
        String ip = requerido(p, "ipCliente");
        if (!SHA256.matcher(sha).matches() || !TEXTO.matcher(helo).matches() || !TEXTO.matcher(remitente).matches()
                || !SESION.matcher(sesion).matches() || !IP.matcher(ip).matches()) {
            throw new IOException("campo de estado con forma no valida");
        }
        Map<String, String> atributos = new TreeMap<>();
        for (String clave : p.stringPropertyNames()) {
            if (ESPACIOS.stream().anyMatch(clave::startsWith)) {
                atributos.put(clave, p.getProperty(clave));
            }
        }
        try {
            return new Metadatos(id, estado, recibido, helo, remitente, destinatarios, octetos, sha, sesion, ip, atributos);
        } catch (IllegalArgumentException e) {
            throw new IOException("atributo de estado no valido", e);
        }
    }

    /** Estado de entrega del destinatario {@code n} (1..N): PENDIENTE, ENTREGADO o FALLIDO. */
    public String entrega(int n) {
        return atributos.getOrDefault("entrega." + n + ".estado", "PENDIENTE");
    }

    /** Copia con otro estado y los atributos combinados; un valor vacío en {@code cambios} elimina ese atributo. */
    public Metadatos con(EstadoMensaje nuevo, Map<String, String> cambios) {
        Map<String, String> a = new TreeMap<>(atributos);
        cambios.forEach((k, v) -> {
            if (v.isEmpty()) {
                a.remove(k);
            } else {
                a.put(k, v);
            }
        });
        return new Metadatos(id, nuevo, recibido, helo, remitente, destinatarios, octetos, sha256, sesion, ipCliente, a);
    }

    private static String requerido(Properties p, String clave) throws IOException {
        String v = p.getProperty(clave);
        if (v == null) {
            throw new IOException("falta el campo " + clave);
        }
        return v;
    }
}
