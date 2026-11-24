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

    private final Socket socket;
    private final Configuracion config;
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

    public SesionSmtp(Socket socket, Configuracion config, PoliticaDestinatarios politica,
                      Aceptacion aceptacion, String id) {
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
            lector = new LectorLineas(socket.getInputStream(),
                    System.nanoTime() + config.duracionMaxSesionMs() * 1_000_000L,
                    restanteMs -> socket.setSoTimeout(Math.min(restanteMs, config.timeoutLecturaMs())));
            salida = new BufferedOutputStream(socket.getOutputStream());
            responder("220 " + config.nombreServidor() + " ESMTP IncideSec-SMTP F1 laboratorio");
            while (estado != EstadoSesion.CERRADA) {
                LectorLineas.Linea linea = lector.leer(MAX_LINEA_COMANDO);
                if (linea == null) {
                    LOG.info(id + " el cliente cerro la conexion sin QUIT");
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
            case "EXPN", "HELP", "STARTTLS", "AUTH", "BDAT", "ETRN", "TURN" ->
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
        responder("250-" + config.nombreServidor() + "\r\n250-SIZE " + config.maxOctetosMensaje()
                + "\r\n250 ENHANCEDSTATUSCODES");
    }

    private void mail(String argumento) throws IOException {
        if (estado != EstadoSesion.LISTO) {
            responder(estado == EstadoSesion.SALUDO ? SECUENCIA : "503 5.5.1 Nested MAIL command");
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
        estado = EstadoSesion.DATOS;
        responder("354 End data with <CR><LF>.<CR><LF>");
        LectorDatos.Mensaje mensaje = LectorDatos.leer(lector, config.maxOctetosMensaje());
        String respuesta = switch (mensaje.defecto()) {
            case TAMANO_EXCEDIDO -> "552 5.3.4 Message size exceeds fixed limit";
            case FIN_DE_LINEA_INVALIDO -> "550 5.6.0 Bare CR or LF not allowed in message";
            case LINEA_DEMASIADO_LARGA -> "550 5.6.0 Message line too long";
            case OCTETO_8_BITS -> "550 5.6.0 8-bit data not allowed: 8BITMIME not offered";
            case NINGUNO -> confiar(mensaje);
        };
        LOG.info(id + " DATA octetos=" + mensaje.octetos() + " defecto=" + mensaje.defecto()
                + " sha256=" + mensaje.sha256() + " respuesta=" + respuesta.substring(0, 3));
        reiniciarTransaccion();
        responder(respuesta);
    }

    /** Entrega el mensaje válido a {@link Aceptacion}. Sin aceptación durable nunca devuelve 250. */
    private String confiar(LectorDatos.Mensaje mensaje) {
        try {
            Aceptacion.Resultado r = aceptacion.aceptar(
                    new Sobre(helo, remitente, destinatarios), mensaje.contenido());
            if (r == Aceptacion.Resultado.DURABLE) {
                return "250 2.0.0 OK";
            }
            return "451 4.3.0 Message validated but not stored: no durable queue in F1, try again later";
        } catch (Exception e) {
            LOG.warning(id + " fallo al aceptar el mensaje: " + e.getClass().getSimpleName());
            return "451 4.3.0 Temporary failure accepting message, try again later";
        }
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
