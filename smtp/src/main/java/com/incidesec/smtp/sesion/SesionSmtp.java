package com.incidesec.smtp.sesion;

import com.incidesec.smtp.arranque.Configuracion;
import com.incidesec.smtp.destinatarios.PoliticaDestinatarios;
import com.incidesec.smtp.protocolo.Comando;
import com.incidesec.smtp.protocolo.LectorLineas;
import com.incidesec.smtp.protocolo.RutaSmtp;
import com.incidesec.smtp.recepcion.Aceptacion;
import com.incidesec.smtp.recepcion.LectorDatos;
import com.incidesec.smtp.recepcion.Sobre;

import java.io.BufferedOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.net.Socket;
import java.net.SocketTimeoutException;
import javax.net.ssl.SSLSocket;
import javax.net.ssl.SSLSocketFactory;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.logging.Logger;

/**
 * Una conexión SMTP: lee comandos, aplica la máquina de estados y escribe las respuestas.
 * Nunca registra argumentos ni contenido: solo el verbo, el código de respuesta, el tamaño y la huella.
 */
public final class SesionSmtp {

    private static final Logger LOG = Logger.getLogger(SesionSmtp.class.getName());
    /** Límite de una línea de comando, CR LF incluido (RFC 5321 §4.5.3.1.4). */
    private static final int MAX_LINEA_COMANDO = 512;
    private static final Pattern SIZE = Pattern.compile("(?i)SIZE=([0-9]{1,10})");
    private static final String SECUENCIA = "503 5.5.1 Bad sequence of commands";

    /** Socket actual: el TCP original o, tras STARTTLS, el {@link SSLSocket} montado sobre él (F7). */
    private Socket socket;
    private final Configuracion config;
    private final SSLSocketFactory tls;
    private final boolean tlsObligatorio;
    /** Protocolo y suite tras STARTTLS; vacío mientras la sesión es texto plano. */
    private String tlsInfo = "";
    private long limiteNanos;
    private final PoliticaDestinatarios politica;
    private final Aceptacion aceptacion;
    private final String id;
    private OutputStream salida;
    private LectorLineas lector;
    private EstadoSesion estado = EstadoSesion.SALUDO;
    private String helo;
    private String remitente;
    private final List<String> destinatarios = new ArrayList<>();
    private int errores;
    /** Líneas de comando leídas (F3, tope {@code maxComandosSesion}). */
    private int comandos;
    /** Transacciones que llegaron a enviar contenido (F3, tope {@code maxMensajesSesion}). */
    private int transacciones;

    public SesionSmtp(Socket socket, Configuracion config, PoliticaDestinatarios politica,
                      Aceptacion aceptacion, String id) {
        this(socket, config, politica, aceptacion, id, null, false);
    }

    /** F7: {@code tls} no nulo anuncia y acepta STARTTLS (RFC 3207). */
    public SesionSmtp(Socket socket, Configuracion config, PoliticaDestinatarios politica,
                      Aceptacion aceptacion, String id, SSLSocketFactory tls, boolean tlsObligatorio) {
        this.tls = tls;
        this.tlsObligatorio = tlsObligatorio;
        this.socket = socket;
        this.config = config;
        this.politica = politica;
        this.aceptacion = aceptacion;
        this.id = id;
    }

    /** Atiende la conexión hasta QUIT, cierre del cliente, error o tiempo de espera. No cierra el socket. */
    public void atender() {
        try {
            // Cada lectura espera lo menor entre el tiempo de lectura y lo que le queda a la sesión (H-F1-05).
            limiteNanos = System.nanoTime() + config.duracionMaxSesionMs() * 1_000_000L;
            lector = new LectorLineas(socket.getInputStream(), limiteNanos,
                    restanteMs -> socket.setSoTimeout(Math.min(restanteMs, config.timeoutLecturaMs())));
            salida = new BufferedOutputStream(socket.getOutputStream());
            responder("220 " + config.nombreServidor() + " ESMTP IncideSec-SMTP laboratorio");
            while (estado != EstadoSesion.CERRADA) {
                LectorLineas.Linea linea = lector.leer(MAX_LINEA_COMANDO);
                if (linea == null) {
                    LOG.info(id + " el cliente cerro la conexion sin QUIT");
                    return;
                }
                // F3: tope de comandos por sesión (NOOP o RSET en bucle no pueden retener una conexión indefinidamente).
                if (++comandos > config.maxComandosSesion()) {
                    LOG.warning(id + " demasiados comandos en la sesion");
                    cerrar("421 4.7.0 Too many commands, closing connection");
                    return;
                }
                procesar(linea);
                if (estado != EstadoSesion.CERRADA && errores >= config.maxErrores()) {
                    cerrar("421 4.7.0 Too many errors, closing connection");
                }
            }
        } catch (SocketTimeoutException e) {
            LOG.info(id + " tiempo de espera agotado en estado " + estado);
            try {
                responder("421 4.4.2 Timeout, closing connection");
            } catch (IOException ignorada) {
                LOG.fine(id + " no se pudo avisar el tiempo de espera");
            }
        } catch (IOException e) {
            LOG.info(id + " conexion interrumpida en estado " + estado + ": " + e.getClass().getSimpleName());
        } catch (RuntimeException e) {
            // F3: un error de programación no debe dejar trazas con datos del cliente ni la conexión a medias.
            LOG.warning(id + " error interno en estado " + estado + ": " + e.getClass().getSimpleName());
            try {
                responder("421 4.3.0 Internal error, closing connection");
            } catch (IOException | RuntimeException ignorada) {
                LOG.fine(id + " no se pudo avisar el error interno");
            }
        }
    }

    private void procesar(LectorLineas.Linea linea) throws IOException {
        if (linea.excedida()) {
            responder("500 5.5.6 Line too long");
            return;
        }
        if (linea.finInvalido()) {
            responder("500 5.5.2 Bare CR or LF not allowed");
            return;
        }
        Comando c = Comando.analizar(linea.contenido());
        if (c == null) {
            responder("500 5.5.2 Syntax error: invalid characters");
            return;
        }
        LOG.fine(id + " comando " + c.verbo() + " en estado " + estado);
        switch (c.verbo()) {
            case "HELO" -> saludar(c.argumento(), false);
            case "EHLO" -> saludar(c.argumento(), true);
            case "MAIL" -> mail(c.argumento());
            case "RCPT" -> rcpt(c.argumento());
            case "DATA" -> data(c.argumento());
            case "RSET" -> sinArgumento(c, () -> {
                reiniciarTransaccion();
                responder("250 2.0.0 OK");
            });
            case "NOOP" -> responder("250 2.0.0 OK");
            case "VRFY" -> responder("252 2.5.0 Cannot VRFY user");
            case "QUIT" -> sinArgumento(c, () -> cerrar("221 2.0.0 Bye"));
            case "STARTTLS" -> {
                if (tls == null) {
                    responder("502 5.5.1 Command not implemented");
                } else {
                    starttls(c);
                }
            }
            case "EXPN", "HELP", "AUTH", "BDAT", "ETRN", "TURN" ->
                    responder("502 5.5.1 Command not implemented");
            default -> responder("500 5.5.2 Command not recognized");
        }
    }

    private void saludar(String argumento, boolean extendido) throws IOException {
        if (argumento.isEmpty() || argumento.indexOf(' ') >= 0) {
            responder("501 5.5.4 Syntax: " + (extendido ? "EHLO" : "HELO") + " domain");
            return;
        }
        helo = argumento;
        reiniciarTransaccion();
        if (!extendido) {
            responder("250 " + config.nombreServidor());
            return;
        }
        // Solo se anuncia lo implementado: SIZE (parámetro de MAIL) y los códigos ampliados que ya se envían.
        // F7: STARTTLS solo si está configurado y la sesión aún no es TLS (RFC 3207 §4.2: no se anuncia tras el handshake).
        responder("250-" + config.nombreServidor() + "\r\n250-SIZE " + config.maxOctetosMensaje()
                + (tls != null && tlsInfo.isEmpty() ? "\r\n250-STARTTLS" : "") + "\r\n250 ENHANCEDSTATUSCODES");
    }

    private void mail(String argumento) throws IOException {
        if (estado != EstadoSesion.LISTO) {
            responder(estado == EstadoSesion.SALUDO ? SECUENCIA : "503 5.5.1 Nested MAIL command");
            return;
        }
        if (tlsObligatorio && tlsInfo.isEmpty()) {
            responder("530 5.7.0 Must issue a STARTTLS command first"); // RFC 3207 §4
            return;
        }
        if (transacciones >= config.maxMensajesSesion()) {
            LOG.warning(id + " demasiados mensajes en la sesion");
            cerrar("421 4.7.0 Too many messages in this session, closing connection");
            return;
        }
        RutaSmtp ruta = RutaSmtp.analizar(argumento, "FROM:");
        if (ruta == null) {
            responder("501 5.1.7 Syntax error in sender address");
            return;
        }
        if (!ruta.parametros().isEmpty()) {
            Matcher m = SIZE.matcher(ruta.parametros());
            if (!m.matches()) {
                responder("555 5.5.4 Unsupported MAIL parameters");
                return;
            }
            if (Long.parseLong(m.group(1)) > config.maxOctetosMensaje()) {
                responder("552 5.3.4 Message size exceeds fixed limit");
                return;
            }
        }
        remitente = ruta.direccion();
        estado = EstadoSesion.TRANSACCION;
        responder("250 2.1.0 OK");
    }

    private void rcpt(String argumento) throws IOException {
        if (estado != EstadoSesion.TRANSACCION && estado != EstadoSesion.CON_DESTINATARIOS) {
            responder(SECUENCIA);
            return;
        }
        RutaSmtp ruta = RutaSmtp.analizar(argumento, "TO:");
        if (ruta == null || ruta.direccion().isEmpty()) {
            responder("501 5.1.3 Syntax error in recipient address");
            return;
        }
        if (!ruta.parametros().isEmpty()) {
            responder("555 5.5.4 Unsupported RCPT parameters");
            return;
        }
        switch (politica.evaluar(ruta.direccion())) {
            case RELAY_DENEGADO -> responder("550 5.7.1 Relaying denied");
            case BUZON_DESCONOCIDO -> responder("550 5.1.1 Mailbox unavailable");
            case PERMITIDO -> {
                // Se guarda la identidad canónica: dos escrituras del mismo buzón son una sola entrega (H-F1-01).
                String buzon = politica.buzonCanonico(ruta.direccion());
                if (!destinatarios.contains(buzon)) {
                    if (destinatarios.size() >= config.maxDestinatarios()) {
                        responder("452 4.5.3 Too many recipients");
                        return;
                    }
                    destinatarios.add(buzon);
                }
                estado = EstadoSesion.CON_DESTINATARIOS;
                responder("250 2.1.5 OK");
            }
        }
    }

    private void data(String argumento) throws IOException {
        if (!argumento.isEmpty()) {
            responder("501 5.5.4 Syntax: DATA");
            return;
        }
        if (estado == EstadoSesion.TRANSACCION) {
            responder("554 5.5.1 No valid recipients");
            return;
        }
        if (estado != EstadoSesion.CON_DESTINATARIOS) {
            responder(SECUENCIA);
            return;
        }
        // F2: el espacio se reserva ANTES del 354; si no hay, el cliente no envía el contenido en balde.
        Aceptacion.Borrador borrador;
        try {
            borrador = aceptacion.abrir(new Sobre(helo, remitente, destinatarios, tlsInfo), id,
                    socket.getInetAddress().getHostAddress());
        } catch (Aceptacion.SinEspacio e) {
            LOG.warning(id + " DATA sin espacio en la cola: " + e.getMessage());
            reiniciarTransaccion();
            responder("452 4.3.1 Insufficient system storage");
            return;
        } catch (Exception e) {
            LOG.warning(id + " fallo al preparar la aceptacion: " + e.getClass().getSimpleName());
            reiniciarTransaccion();
            responder(TEMPORAL);
            return;
        }
        try (borrador) { // cerrarlo sin confirmar descarta el contenido parcial (también si la conexión se corta)
            estado = EstadoSesion.DATOS;
            transacciones++;
            responder("354 End data with <CR><LF>.<CR><LF>");
            LectorDatos.Mensaje mensaje = LectorDatos.leer(lector, config.maxOctetosMensaje(), borrador.salida());
            Aceptacion.Respuesta respuesta = switch (mensaje.defecto()) {
                case TAMANO_EXCEDIDO -> rechazo("552 5.3.4 Message size exceeds fixed limit");
                case FIN_DE_LINEA_INVALIDO -> rechazo("550 5.6.0 Bare CR or LF not allowed in message");
                case LINEA_DEMASIADO_LARGA -> rechazo("550 5.6.0 Message line too long");
                case OCTETO_8_BITS -> rechazo("550 5.6.0 8-bit data not allowed: 8BITMIME not offered");
                case OCTETO_NUL -> rechazo("550 5.6.0 NUL octet not allowed in message");
                case FALLO_DESTINO -> rechazo(TEMPORAL);
                case NINGUNO -> confiar(borrador, mensaje);
            };
            LOG.info(id + " DATA octetos=" + mensaje.octetos() + " defecto=" + mensaje.defecto()
                    + " sha256=" + mensaje.sha256() + " respuesta=" + respuesta.linea().substring(0, 3)
                    + (respuesta.idCola() == null ? "" : " cola=" + respuesta.idCola()));
            reiniciarTransaccion();
            // Si esta escritura falla, el mensaje ya es durable: el cliente reintentará y habrá un duplicado, no una pérdida.
            responder(respuesta.linea());
        }
    }

    private static final String TEMPORAL = "451 4.3.0 Temporary failure accepting message, try again later";

    private static Aceptacion.Respuesta rechazo(String linea) {
        return new Aceptacion.Respuesta(linea, null);
    }

    /** Pide la aceptación durable del mensaje válido. Ante cualquier fallo responde 451, nunca 250. */
    private Aceptacion.Respuesta confiar(Aceptacion.Borrador borrador, LectorDatos.Mensaje mensaje) {
        try {
            Aceptacion.Respuesta r = borrador.confirmar(mensaje.octetos(), mensaje.sha256());
            if (r.linea().startsWith("250") && r.idCola() == null) {
                throw new IllegalStateException("250 sin identificador de cola");
            }
            return r;
        } catch (Exception e) {
            LOG.warning(id + " fallo al aceptar el mensaje: " + e.getClass().getSimpleName());
            return rechazo(TEMPORAL);
        }
    }

    /**
     * STARTTLS (RFC 3207). Tras {@code 220} el MISMO socket TCP pasa a TLS con JSSE; si el handshake falla, la conexión
     * se cierra (nunca se vuelve en silencio a texto plano). Después todo el conocimiento SMTP previo se olvida (§4.2):
     * vuelve a SALUDO y el cliente debe repetir EHLO. Texto plano ya recibido detrás de STARTTLS no pasa a la sesión
     * cifrada: se rechaza y se cierra (inyección de comandos, §6).
     */
    private void starttls(Comando c) throws IOException {
        if (!c.argumento().isEmpty()) {
            responder("501 5.5.4 Syntax: STARTTLS");
            return;
        }
        if (!tlsInfo.isEmpty()) {
            responder("503 5.5.1 TLS already active");
            return;
        }
        if (estado != EstadoSesion.SALUDO && estado != EstadoSesion.LISTO) {
            responder(SECUENCIA); // no en mitad de una transacción
            return;
        }
        if (lector.pendientes() > 0) {
            LOG.warning(id + " datos en texto plano tras STARTTLS; se cierra la conexion");
            cerrar("554 5.5.1 Error: data after STARTTLS");
            return;
        }
        responder("220 2.0.0 Ready to start TLS");
        SSLSocket s = (SSLSocket) tls.createSocket(socket, socket.getInetAddress().getHostAddress(), socket.getPort(), true);
        s.setUseClientMode(false);
        s.setEnabledProtocols(java.util.Arrays.stream(s.getSupportedProtocols())
                .filter(p -> p.equals("TLSv1.3") || p.equals("TLSv1.2")).toArray(String[]::new)); // RFC 8996: sin TLS 1.0/1.1
        s.setSoTimeout(config.timeoutLecturaMs());
        try {
            s.startHandshake();
        } catch (IOException e) {
            LOG.info(id + " handshake TLS fallido: " + e.getClass().getSimpleName());
            estado = EstadoSesion.CERRADA; // sin respuesta en claro: el canal ya no es SMTP en texto plano
            return;
        }
        socket = s;
        lector = new LectorLineas(s.getInputStream(), limiteNanos,
                restanteMs -> socket.setSoTimeout(Math.min(restanteMs, config.timeoutLecturaMs())));
        salida = new BufferedOutputStream(s.getOutputStream());
        tlsInfo = s.getSession().getProtocol() + " " + s.getSession().getCipherSuite();
        helo = null;
        reiniciarTransaccion(); // estado SALUDO: hay que repetir EHLO
        LOG.info(id + " sesion TLS establecida: " + tlsInfo);
    }

    /** Descarta la transacción en curso; el estado vuelve a LISTO, o a SALUDO si no hubo HELO/EHLO. */
    private void reiniciarTransaccion() {
        remitente = null;
        destinatarios.clear();
        estado = helo == null ? EstadoSesion.SALUDO : EstadoSesion.LISTO;
    }

    private interface Accion {
        void ejecutar() throws IOException;
    }

    private void sinArgumento(Comando c, Accion accion) throws IOException {
        if (!c.argumento().isEmpty()) {
            responder("501 5.5.4 Syntax: " + c.verbo() + " takes no arguments");
            return;
        }
        accion.ejecutar();
    }

    private void cerrar(String respuesta) throws IOException {
        responder(respuesta);
        estado = EstadoSesion.CERRADA;
    }

    /** Escribe la respuesta con CR LF. Cada respuesta 5xx cuenta como error de la sesión. */
    private void responder(String respuesta) throws IOException {
        if (respuesta.charAt(0) == '5') {
            errores++;
        }
        salida.write((respuesta + "\r\n").getBytes(StandardCharsets.US_ASCII));
        salida.flush();
    }
}
