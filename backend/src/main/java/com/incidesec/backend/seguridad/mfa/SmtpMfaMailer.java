package com.incidesec.backend.seguridad.mfa;

import java.time.Duration;
import java.util.Arrays;
import java.util.Locale;
import java.util.Map;
import java.util.Properties;
import java.util.Set;
import java.util.stream.Collectors;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.JavaMailSenderImpl;
import org.springframework.stereotype.Component;

import com.incidesec.backend.seguridad.config.SeguridadProperties;

/**
 * Envia el codigo por SMTP saliente (spring.mail.* / variables SPRING_MAIL_HOST, SPRING_MAIL_PORT,
 * SPRING_MAIL_USERNAME, SPRING_MAIL_PASSWORD). El codigo solo viaja en el cuerpo; no se registra en logs.
 * Que send() termine sin error significa que el servidor SMTP ACEPTO el mensaje, no que llego al buzon. Con un host loopback
 * (Mailpit de laboratorio) el mensaje se queda en la maquina: {@link #capturaLocal()} lo informa para que la interfaz no diga "enviado".
 */
@Component
public class SmtpMfaMailer implements MfaMailer {

    private static final Logger log = LoggerFactory.getLogger(SmtpMfaMailer.class);

    private final JavaMailSender sender;
    private final String remitente;
    /** Solo iniciar.ps1 -Correo (Mailpit) lo declara: un relay real en localhost (p. ej. Postfix) NO es captura local (auditoria M4). */
    private final boolean capturaDeclarada;
    /**
     * Entrega PRIVADA (S101): los dominios de laboratorio (.test) no existen en Internet, pero sus buzones SI existen en el SMTP propio de IncideSec
     * + Dovecot. Para esos dominios (y solo ellos) el codigo se entrega por ese SMTP (loopback, tunel SSH) y no por el proveedor real.
     * Vacio = desactivado (comportamiento anterior: SMTP_DESTINO_RESERVADO).
     */
    private final Map<String, JavaMailSender> rutas; // dominio autorizado -> SMTP propio (loopback) que atiende SUS buzones: un SMTP distinto por organizacion/servidor, nunca el sufijo
    /** Referencias de un solo uso que permiten al backend reconocer SU propio mensaje al evaluarlo (sin confiar en el remitente). */
    private final InternoAutenticacion interno;

    @Autowired
    public SmtpMfaMailer(ObjectProvider<JavaMailSender> sender, SeguridadProperties props,
            @Value("${incidesec.mfa.captura-local:false}") boolean capturaDeclarada,
            @Value("${incidesec.mfa.entrega-privada.dominios:}") String dominios,
            @Value("${incidesec.mfa.entrega-privada.host:}") String hostPrivado,
            @Value("${incidesec.mfa.entrega-privada.puerto:2530}") int puertoPrivado, InternoAutenticacion interno,
            @Value("${incidesec.mfa.entrega-privada.rutas:}") String rutasExtra) {
        // Sin SMTP configurado el bean existe igual (MfaDisponibilidad impide declarar disponible el correo sin remitente real).
        this(sender.getIfAvailable(), props.mfa().remitente(), capturaDeclarada, construirRutas(dominios, hostPrivado, puertoPrivado, rutasExtra), interno);
    }

    /**
     * Rutas privadas: la forma antigua (dominios + host + puerto: un solo SMTP) y/o {@code rutas}= "dominio=host:puerto,otro.test=127.0.0.1:2531". Cada dominio tiene SU SMTP (p. ej. el de Mayecy por
     * otro reenvio SSH): un dominio ausente NO se enruta, aunque termine en .test. Todo host debe ser loopback (sin TLS ni autenticacion). Un dominio repetido con otro destino es un error de arranque.
     */
    static Map<String, JavaMailSender> construirRutas(String dominios, String host, int puerto, String rutas) {
        Map<String, JavaMailSender> m = new java.util.HashMap<>();
        JavaMailSender unico = crearPrivado(dominios, host, puerto);
        if (unico != null) conjunto(dominios).forEach(d -> m.put(d, unico));
        if (rutas != null && !rutas.isBlank()) {
            for (String r : rutas.split(",")) {
                String t = r.trim();
                if (t.isEmpty()) continue;
                java.util.regex.Matcher x = java.util.regex.Pattern.compile("([a-z0-9.-]+)=([^:]+):([0-9]{2,5})").matcher(t.toLowerCase(Locale.ROOT));
                if (!x.matches()) throw new IllegalStateException("incidesec.mfa.entrega-privada.rutas: formato invalido (use dominio=host:puerto)");
                if (m.containsKey(x.group(1))) throw new IllegalStateException("incidesec.mfa.entrega-privada.rutas: dominio repetido " + x.group(1));
                m.put(x.group(1), crearPrivado(x.group(1), x.group(2), Integer.parseInt(x.group(3))));
            }
        }
        return Map.copyOf(m);
    }

    /** Sender hacia el SMTP propio: sin autenticacion ni TLS, por eso SOLO loopback (el arranque falla si no lo es). */
    static JavaMailSender crearPrivado(String dominios, String host, int puerto) {
        if (dominios == null || dominios.isBlank() || host == null || host.isBlank()) return null;
        String h = host.trim().toLowerCase(Locale.ROOT);
        if (!(h.equals("localhost") || h.equals("127.0.0.1") || h.equals("::1") || h.equals("[::1]"))) {
            throw new IllegalStateException("incidesec.mfa.entrega-privada.host solo puede ser loopback (sin TLS ni autenticacion).");
        }
        JavaMailSenderImpl i = new JavaMailSenderImpl();
        i.setHost(h);
        i.setPort(puerto);
        Properties p = i.getJavaMailProperties();
        p.put("mail.smtp.auth", "false");
        p.put("mail.smtp.starttls.enable", "false");
        p.put("mail.smtp.connectiontimeout", "5000");
        p.put("mail.smtp.timeout", "15000");
        p.put("mail.smtp.writetimeout", "15000");
        return i;
    }

    private static Set<String> conjunto(String dominios) {
        return dominios == null ? Set.of() : Arrays.stream(dominios.split(",")).map(d -> d.trim().toLowerCase(Locale.ROOT)).filter(d -> !d.isEmpty())
                .collect(Collectors.toUnmodifiableSet());
    }

    /** Para pruebas: SMTP real + SMTP privado explicitos. */
    public SmtpMfaMailer(JavaMailSender sender, String remitente, boolean capturaDeclarada, JavaMailSender privado, String dominiosPrivados) {
        this(sender, remitente, capturaDeclarada, privado, dominiosPrivados, new InternoAutenticacion());
    }

    public SmtpMfaMailer(JavaMailSender sender, String remitente, boolean capturaDeclarada, JavaMailSender privado, String dominiosPrivados, InternoAutenticacion interno) {
        this(sender, remitente, capturaDeclarada, privado == null ? Map.of() : conjunto(dominiosPrivados).stream().collect(java.util.stream.Collectors.toUnmodifiableMap(d -> d, d -> privado)), interno);
    }

    public SmtpMfaMailer(JavaMailSender sender, String remitente, boolean capturaDeclarada, Map<String, JavaMailSender> rutas, InternoAutenticacion interno) {
        this.interno = interno;
        this.sender = sender;
        this.remitente = remitente;
        this.capturaDeclarada = capturaDeclarada;
        this.rutas = rutas;
    }

    /** Para pruebas con un JavaMailSender explicito (captura local declarada: equivale a Mailpit si el host es loopback). */
    public SmtpMfaMailer(JavaMailSender sender, String remitente) {
        this(sender, remitente, true);
    }

    public SmtpMfaMailer(JavaMailSender sender, String remitente, boolean capturaDeclarada) {
        this(sender, remitente, capturaDeclarada, null, "");
    }

    private String host() {
        return sender instanceof JavaMailSenderImpl i && i.getHost() != null ? i.getHost().trim().toLowerCase(Locale.ROOT) : "";
    }

    @Override
    public boolean capturaLocal() {
        String h = host();
        return capturaDeclarada && (h.equals("localhost") || h.equals("127.0.0.1") || h.equals("::1") || h.equals("[::1]"));
    }

    @Override
    public void enviar(String correoDestino, String codigo, Duration vigencia) {
        String dom = correoDestino == null || correoDestino.indexOf('@') < 0 ? "" : correoDestino.substring(correoDestino.lastIndexOf('@') + 1).trim().toLowerCase(Locale.ROOT);
        if (rutas.containsKey(dom)) {
            enviarPrivado(rutas.get(dom), correoDestino, codigo, vigencia, dom);
            return;
        }
        if (sender == null) {
            throw new MfaEnvioException("SMTP_NO_CONFIGURADO", "No hay servidor SMTP configurado", null);
        }
        SimpleMailMessage m = new SimpleMailMessage();
        m.setFrom(remitente);
        m.setTo(correoDestino);
        m.setSubject("IncideSec: codigo de verificacion");
        m.setText("Su codigo de verificacion es: " + codigo + "\n\nVence en " + vigencia.toMinutes()
                + " minutos y solo puede usarse una vez.\nSi usted no inicio esta operacion, ignore este mensaje y avise al administrador.");
        String dominio = correoDestino == null || correoDestino.indexOf('@') < 0 ? "?" : correoDestino.substring(correoDestino.lastIndexOf('@') + 1);
        int puerto = sender instanceof JavaMailSenderImpl i ? i.getPort() : -1;
        if (!capturaLocal() && reservado(dominio)) {
            // Cuentas de prueba (.example, .test, .invalid): por un SMTP real solo generarian rebotes y danarian la reputacion del remitente.
            log.warn("Correo MFA: NO ENVIADO codigo=SMTP_DESTINO_RESERVADO host={} destino=***@{}", host(), dominio);
            throw new MfaEnvioException("SMTP_DESTINO_RESERVADO", "Destino de un dominio reservado para pruebas", null);
        }
        try {
            sender.send(m);
        } catch (RuntimeException e) {
            // No se propaga el mensaje original: podria contener direcciones o detalles del servidor.
            String codigoFallo = clasificar(e);
            log.warn("Correo MFA: RECHAZADO por SMTP codigo={} host={} puerto={} destino=***@{}", codigoFallo, host(), puerto, dominio);
            throw new MfaEnvioException(codigoFallo, "No se pudo entregar el correo al servidor SMTP (" + e.getClass().getSimpleName() + ")", e);
        }
        // Metadatos sin secretos: ni codigo, ni usuario, ni contrasena, ni direccion completa.
        log.info("Correo MFA: ACEPTADO por SMTP host={} puerto={} destino=***@{} capturaLocal={} (aceptado no es entregado al buzon)", host(), puerto,
                dominio, capturaLocal());
    }

    @Override
    public void enviarTexto(String correoDestino, String asunto, String texto) {
        String dom = correoDestino == null || correoDestino.indexOf('@') < 0 ? "" : correoDestino.substring(correoDestino.lastIndexOf('@') + 1).trim().toLowerCase(Locale.ROOT);
        SimpleMailMessage m = new SimpleMailMessage();
        m.setFrom(remitente);
        m.setTo(correoDestino);
        m.setText(texto);
        JavaMailSender via;
        if (rutas.containsKey(dom)) {
            via = rutas.get(dom);
            m.setSubject(asunto + " [ref:" + interno.reservar(correoDestino) + "]"); // la referencia (no el remitente) permite al backend reconocer SU mensaje y no enviarlo a la IA
        } else {
            if (sender == null) throw new MfaEnvioException("SMTP_NO_CONFIGURADO", "No hay servidor SMTP configurado", null);
            if (!capturaLocal() && reservado(dom)) {
                log.warn("Correo interno: NO ENVIADO codigo=SMTP_DESTINO_RESERVADO destino=***@{}", dom);
                throw new MfaEnvioException("SMTP_DESTINO_RESERVADO", "Destino de un dominio reservado para pruebas", null);
            }
            via = sender;
            m.setSubject(asunto);
        }
        try {
            via.send(m);
        } catch (RuntimeException e) {
            String c = clasificar(e);
            log.warn("Correo interno: RECHAZADO codigo={} destino=***@{}", c, dom);
            throw new MfaEnvioException(c, "No se pudo entregar el mensaje (" + e.getClass().getSimpleName() + ")", e);
        }
        log.info("Correo interno: ACEPTADO destino=***@{} privado={} (aceptado no es leido en el buzon)", dom, rutas.containsKey(dom));
    }

    /** Entrega por el SMTP propio (buzon Dovecot). Aceptado por ese SMTP != leido: igual que el SMTP real, no se marca como recibido. */
    private void enviarPrivado(JavaMailSender privado, String correoDestino, String codigo, Duration vigencia, String dominio) {
        SimpleMailMessage m = new SimpleMailMessage();
        m.setFrom(remitente);
        m.setTo(correoDestino);
        // la referencia (no el remitente) es lo que permite al backend reconocer este mensaje al evaluarlo: de un solo uso, 3 min, un unico destinatario
        m.setSubject("IncideSec: codigo de verificacion [ref:" + interno.reservar(correoDestino) + "]");
        m.setText("Su codigo de verificacion es: " + codigo + "\n\nVence en " + vigencia.toMinutes()
                + " minutos y solo puede usarse una vez.\nSi usted no inicio esta operacion, ignore este mensaje y avise al administrador.");
        try {
            privado.send(m);
        } catch (RuntimeException e) {
            String c = clasificar(e);
            log.warn("Correo MFA: RECHAZADO por el SMTP propio codigo={} destino=***@{}", c, dominio);
            throw new MfaEnvioException(c, "No se pudo entregar el codigo al SMTP propio (" + e.getClass().getSimpleName() + ")", e);
        }
        log.info("Correo MFA: ACEPTADO por el SMTP propio (entrega privada) destino=***@{} (aceptado no es leido en el buzon)", dominio);
    }

    /** Dominios que nunca reciben correo real (RFC 2606 y RFC 6761). */
    public static boolean reservado(String dominio) {
        String d = dominio == null ? "" : dominio.trim().toLowerCase(Locale.ROOT);
        return d.isEmpty() || d.equals("?") || d.matches("(.+\\.)?(example|test|invalid|localhost)") || d.matches("(.+\\.)?example\\.(com|net|org)");
    }

    /** Codigo estable del fallo segun la causa (auditoria y diagnostico); nunca el texto del servidor. */
    public static String clasificar(Throwable e) {
        if (e instanceof org.springframework.mail.MailAuthenticationException) return "SMTP_AUTENTICACION";
        // MailSendException guarda las causas por mensaje (getCause() puede ser null)
        if (e instanceof org.springframework.mail.MailSendException s && s.getCause() == null) {
            for (Exception x : s.getMessageExceptions()) {
                String c = clasificar(x);
                if (!c.equals("SMTP_ERROR")) return c;
            }
        }
        for (Throwable c = e; c != null; c = c.getCause()) {
            String n = c.getClass().getName();
            if (n.endsWith("AuthenticationFailedException")) return "SMTP_AUTENTICACION";
            if (c instanceof javax.net.ssl.SSLException || n.contains("SSLHandshake")) return "SMTP_TLS";
            if (n.endsWith("AddressException")) return "SMTP_DESTINATARIO";
            if (n.endsWith("SendFailedException")) return "SMTP_RECHAZADO"; // destinatario, relay o politica del proveedor
            if (c instanceof java.net.ConnectException || c instanceof java.net.UnknownHostException || n.endsWith("MailConnectException")) return "SMTP_CONEXION";
            if (c instanceof java.net.SocketTimeoutException) return "SMTP_TIEMPO_AGOTADO";
        }
        return "SMTP_ERROR";
    }
}
