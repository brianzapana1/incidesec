package com.incidesec.smtp;

import static com.incidesec.smtp.PruebasSmtp.empieza;
import static com.incidesec.smtp.PruebasSmtp.igual;
import static com.incidesec.smtp.PruebasSmtp.prueba;
import static com.incidesec.smtp.PruebasSmtp.verdadero;

import com.incidesec.smtp.arranque.Configuracion;
import com.incidesec.smtp.recepcion.Aceptacion;
import com.incidesec.smtp.red.ServidorSmtp;

import java.io.IOException;
import java.net.ConnectException;
import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.NetworkInterface;
import java.net.Socket;
import java.net.SocketTimeoutException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

/** Pruebas de integración: servidor real en 127.0.0.1 con puerto efímero y clientes TCP reales. */
final class PruebasIntegracion {

    private PruebasIntegracion() {
    }

    private static final String CUERPO_PRIVADO = "CUERPO-PRIVADO-7f3a";

    @FunctionalInterface
    interface ConServidor {
        void ejecutar(ServidorSmtp servidor) throws Exception;
    }

    static Configuracion config(int maxConexiones, int maxDestinatarios, int maxOctetos, int timeoutMs,
                                long duracionMs, int maxErrores) {
        return new Configuracion(0, "smtp.lab.invalid", Set.of("buzon@lab.invalid", "otro@lab.invalid"),
                maxConexiones, maxDestinatarios, maxOctetos, timeoutMs, duracionMs, maxErrores);
    }

    static Configuracion base() {
        return config(4, 3, 2048, 3000, 60_000, 10);
    }

    static void con(Configuracion c, Aceptacion a, ConServidor cuerpo) throws Exception {
        try (ServidorSmtp s = new ServidorSmtp(c, a)) {
            s.iniciar();
            cuerpo.ejecutar(s);
        }
    }

    /**
     * Aceptación de prueba que dice ser durable y guarda lo recibido en memoria (solo para probar la ruta del 250 sin
     * disco). {@code llamadas} cuenta las confirmaciones, no las aperturas.
     */
    static final class Captura implements Aceptacion {
        final AtomicReference<byte[]> contenido = new AtomicReference<>();
        final AtomicReference<com.incidesec.smtp.recepcion.Sobre> sobre = new AtomicReference<>();
        final AtomicInteger llamadas = new AtomicInteger();

        @Override
        public Borrador abrir(com.incidesec.smtp.recepcion.Sobre s, String sesion, String ip) {
            java.io.ByteArrayOutputStream buf = new java.io.ByteArrayOutputStream();
            return new Borrador() {
                @Override
                public java.io.OutputStream salida() {
                    return buf;
                }

                @Override
                public Respuesta confirmar(long octetos, String sha256) {
                    llamadas.incrementAndGet();
                    sobre.set(s);
                    contenido.set(buf.toByteArray());
                    return new Respuesta("250 2.0.0 OK", "CAPTURA");
                }

                @Override
                public void close() {
                }
            };
        }
    }

    /** Borrador que descarta el contenido y responde lo que diga {@code confirmar}; para simular fallos. */
    @FunctionalInterface
    interface Confirmacion {
        Aceptacion.Respuesta confirmar() throws IOException;
    }

    static Aceptacion confirmaCon(Confirmacion f) {
        return (sobre, sesion, ip) -> new Aceptacion.Borrador() {
            @Override
            public java.io.OutputStream salida() {
                return java.io.OutputStream.nullOutputStream();
            }

            @Override
            public Aceptacion.Respuesta confirmar(long octetos, String sha256) throws IOException {
                return f.confirmar();
            }

            @Override
            public void close() {
            }
        };
    }

    static void hastaDestinatario(ClientePrueba c) throws IOException {
        empieza("220 ", c.respuesta());
        empieza("250", c.enviar("EHLO cliente.test"));
        igual("250 2.1.0 OK", c.enviar("MAIL FROM:<remitente@origen.test>"));
        igual("250 2.1.5 OK", c.enviar("RCPT TO:<buzon@lab.invalid>"));
    }

    static void registrar() {
        prueba("I-CON-01 banner, QUIT y cierre por el servidor", () -> con(base(), Aceptacion.SIN_PERSISTENCIA_F1, s -> {
            try (ClientePrueba c = new ClientePrueba(s.puerto())) {
                igual("220 smtp.lab.invalid ESMTP IncideSec-SMTP laboratorio", c.respuesta());
                igual("221 2.0.0 Bye", c.enviar("QUIT"));
                verdadero(c.cerradoPorServidor(), "el servidor debia cerrar tras QUIT");
            }
        }));
        prueba("I-CON-02 solo escucha en 127.0.0.1", () -> con(base(), Aceptacion.SIN_PERSISTENCIA_F1, s -> {
            igual("127.0.0.1", s.direccion().getHostAddress());
            InetAddress externa = direccionNoLoopback();
            if (externa == null) {
                System.out.println("       (I-CON-02: no hay interfaz IPv4 no loopback; se omite el intento externo)");
                return;
            }
            try (Socket intento = new Socket()) {
                intento.connect(new InetSocketAddress(externa, s.puerto()), 1000);
                throw new AssertionError("se pudo conectar por " + externa.getHostAddress());
            } catch (ConnectException | SocketTimeoutException esperado) {
                // rechazada (Linux) o descartada por el cortafuegos (Windows): en ambos casos no hay conexión
            }
        }));
        prueba("I-SMTP-01 EHLO anuncia solo SIZE y ENHANCEDSTATUSCODES", () -> con(base(), Aceptacion.SIN_PERSISTENCIA_F1, s -> {
            try (ClientePrueba c = new ClientePrueba(s.puerto())) {
                c.respuesta();
                String ehlo = c.enviar("EHLO cliente.test");
                igual("250-smtp.lab.invalid\n250-SIZE 2048\n250 ENHANCEDSTATUSCODES", ehlo);
                for (String ausente : List.of("STARTTLS", "AUTH", "PIPELINING", "8BITMIME", "SMTPUTF8", "CHUNKING")) {
                    verdadero(!ehlo.contains(ausente), "no debia anunciar " + ausente);
                }
            }
        }));
        prueba("I-SMTP-02 HELO sin extensiones y HELO sin argumento", () -> con(base(), Aceptacion.SIN_PERSISTENCIA_F1, s -> {
            try (ClientePrueba c = new ClientePrueba(s.puerto())) {
                c.respuesta();
                igual("501 5.5.4 Syntax: HELO domain", c.enviar("HELO"));
                igual("501 5.5.4 Syntax: EHLO domain", c.enviar("EHLO a b"));
                igual("250 smtp.lab.invalid", c.enviar("HELO cliente.test"));
            }
        }));
        prueba("I-SMTP-03 transaccion completa en F1 termina en 451 (sin cola durable)", () -> con(base(), Aceptacion.SIN_PERSISTENCIA_F1, s -> {
            try (ClientePrueba c = new ClientePrueba(s.puerto())) {
                hastaDestinatario(c);
                igual("354 End data with <CR><LF>.<CR><LF>", c.enviar("DATA"));
                String r = c.enviar("Subject: F1\r\n\r\n" + CUERPO_PRIVADO + "\r\n.");
                igual("451 4.3.0 Message validated but not stored: no durable queue in F1, try again later", r);
                igual("503 5.5.1 Bad sequence of commands", c.enviar("RCPT TO:<buzon@lab.invalid>"));
                igual("221 2.0.0 Bye", c.enviar("QUIT"));
            }
        }));
        prueba("I-SMTP-04 RSET a mitad de la transaccion; MAIL vuelve a funcionar", () -> con(base(), Aceptacion.SIN_PERSISTENCIA_F1, s -> {
            try (ClientePrueba c = new ClientePrueba(s.puerto())) {
                hastaDestinatario(c);
                igual("250 2.0.0 OK", c.enviar("RSET"));
                igual("503 5.5.1 Bad sequence of commands", c.enviar("DATA"));
                igual("250 2.1.0 OK", c.enviar("MAIL FROM:<>"));
                igual("501 5.5.4 Syntax: RSET takes no arguments", c.enviar("RSET x"));
            }
        }));
        prueba("I-SMTP-05 NOOP, VRFY y comandos no implementados", () -> con(base(), Aceptacion.SIN_PERSISTENCIA_F1, s -> {
            try (ClientePrueba c = new ClientePrueba(s.puerto())) {
                c.respuesta();
                igual("250 2.0.0 OK", c.enviar("NOOP"));
                igual("250 2.0.0 OK", c.enviar("noop cualquier cosa"));
                igual("252 2.5.0 Cannot VRFY user", c.enviar("VRFY buzon"));
                for (String no : List.of("STARTTLS", "AUTH PLAIN", "EXPN lista", "HELP", "BDAT 10 LAST")) {
                    igual("502 5.5.1 Command not implemented", c.enviar(no));
                }
            }
        }));
        prueba("I-SEQ-01 comandos fuera de orden", () -> con(base(), Aceptacion.SIN_PERSISTENCIA_F1, s -> {
            try (ClientePrueba c = new ClientePrueba(s.puerto())) {
                c.respuesta();
                igual("503 5.5.1 Bad sequence of commands", c.enviar("MAIL FROM:<a@b.test>"));
                igual("503 5.5.1 Bad sequence of commands", c.enviar("RCPT TO:<buzon@lab.invalid>"));
                igual("503 5.5.1 Bad sequence of commands", c.enviar("DATA"));
                c.enviar("EHLO cliente.test");
                igual("503 5.5.1 Bad sequence of commands", c.enviar("RCPT TO:<buzon@lab.invalid>"));
                igual("503 5.5.1 Bad sequence of commands", c.enviar("DATA"));
                c.enviar("MAIL FROM:<a@b.test>");
                igual("503 5.5.1 Nested MAIL command", c.enviar("MAIL FROM:<a@b.test>"));
                igual("554 5.5.1 No valid recipients", c.enviar("DATA"));
            }
        }));
        prueba("I-SEQ-02 sintaxis incorrecta; la sesion continua", () -> con(config(4, 3, 2048, 3000, 60_000, 50), Aceptacion.SIN_PERSISTENCIA_F1, s -> {
            try (ClientePrueba c = new ClientePrueba(s.puerto())) {
                c.respuesta();
                c.enviar("EHLO cliente.test");
                igual("500 5.5.2 Command not recognized", c.enviar("FOO"));
                igual("500 5.5.2 Command not recognized", c.enviar(""));
                igual("501 5.1.7 Syntax error in sender address", c.enviar("MAIL FRM:<a@b.test>"));
                igual("501 5.1.7 Syntax error in sender address", c.enviar("MAIL FROM:a@b.test"));
                igual("555 5.5.4 Unsupported MAIL parameters", c.enviar("MAIL FROM:<a@b.test> BODY=8BITMIME"));
                igual("250 2.1.0 OK", c.enviar("MAIL FROM: <a@b.test>"));
                igual("501 5.1.3 Syntax error in recipient address", c.enviar("RCPT TO:<>"));
                igual("501 5.1.3 Syntax error in recipient address", c.enviar("RCPT TO:<@x.test:buzon@lab.invalid>"));
                igual("555 5.5.4 Unsupported RCPT parameters", c.enviar("RCPT TO:<buzon@lab.invalid> NOTIFY=NEVER"));
                igual("501 5.5.4 Syntax: DATA", c.enviar("DATA x"));
                igual("500 5.5.2 Syntax error: invalid characters", c.enviar("NO\tOP"));
                igual("250 2.0.0 OK", c.enviar("NOOP"));
            }
        }));
        prueba("I-SEQ-03 demasiados errores: 421 y cierre", () -> con(config(4, 3, 2048, 3000, 60_000, 3), Aceptacion.SIN_PERSISTENCIA_F1, s -> {
            try (ClientePrueba c = new ClientePrueba(s.puerto())) {
                c.respuesta();
                c.enviar("FOO");
                c.enviar("FOO");
                igual("500 5.5.2 Command not recognized", c.enviar("FOO"));
                igual("421 4.7.0 Too many errors, closing connection", c.respuesta());
                verdadero(c.cerradoPorServidor(), "debia cerrar");
            }
        }));
        prueba("I-SEQ-04 comandos encadenados en un solo envio: respuestas en orden (P-SEQ-06)", () -> con(base(), Aceptacion.SIN_PERSISTENCIA_F1, s -> {
            try (ClientePrueba c = new ClientePrueba(s.puerto())) {
                c.respuesta();
                c.bruto("EHLO cliente.test\r\nMAIL FROM:<a@b.test>\r\nRCPT TO:<buzon@lab.invalid>\r\nDATA\r\n");
                empieza("250-", c.respuesta());
                igual("250 2.1.0 OK", c.respuesta());
                igual("250 2.1.5 OK", c.respuesta());
                empieza("354", c.respuesta());
            }
        }));
        prueba("I-DAT-01 dot-stuffing y terminacion (aceptacion de prueba durable)", () -> {
            Captura captura = new Captura();
            con(base(), captura, s -> {
                try (ClientePrueba c = new ClientePrueba(s.puerto())) {
                    hastaDestinatario(c);
                    c.enviar("DATA");
                    igual("250 2.0.0 OK", c.enviar("Subject: x\r\n\r\n..linea con punto\r\nfin.\r\n."));
                    igual("Subject: x\r\n\r\n.linea con punto\r\nfin.\r\n",
                            new String(captura.contenido.get(), StandardCharsets.ISO_8859_1));
                    igual("250 2.1.0 OK", c.enviar("MAIL FROM:<a@b.test>"));
                }
            });
        });
        prueba("I-DAT-02 LF suelto en un comando: 500 y la sesion sigue", () -> con(base(), Aceptacion.SIN_PERSISTENCIA_F1, s -> {
            try (ClientePrueba c = new ClientePrueba(s.puerto())) {
                c.respuesta();
                igual("500 5.5.2 Bare CR or LF not allowed", c.enviar("NOOP\nNOOP"));
                igual("250 2.0.0 OK", c.enviar("NOOP"));
            }
        }));
        prueba("I-DAT-03 SMTP smuggling: el mensaje no se parte y lo escondido no se ejecuta", () -> {
            Captura captura = new Captura();
            con(base(), captura, s -> {
                try (ClientePrueba c = new ClientePrueba(s.puerto())) {
                    hastaDestinatario(c);
                    c.enviar("DATA");
                    c.bruto("Hola\r\n.\nMAIL FROM:<x@evil.test>\r\nRCPT TO:<buzon@lab.invalid>\r\nDATA\r\n"
                            + "contrabando\r\n.\r\n");
                    igual("550 5.6.0 Bare CR or LF not allowed in message", c.respuesta());
                    igual("250 2.0.0 OK", c.enviar("NOOP"));
                    igual(0, captura.llamadas.get());
                }
            });
        });
        prueba("I-LIM-01 SIZE declarado mayor que el maximo: 552 en MAIL (P-LIM-01)", () -> con(base(), Aceptacion.SIN_PERSISTENCIA_F1, s -> {
            try (ClientePrueba c = new ClientePrueba(s.puerto())) {
                c.respuesta();
                c.enviar("EHLO cliente.test");
                igual("552 5.3.4 Message size exceeds fixed limit", c.enviar("MAIL FROM:<a@b.test> SIZE=4096"));
                igual("250 2.1.0 OK", c.enviar("MAIL FROM:<a@b.test> size=100"));
            }
        }));
        prueba("I-LIM-02 mensaje mayor que el maximo sin declarar: 552 tras DATA (P-LIM-02)", () -> {
            Captura captura = new Captura();
            con(base(), captura, s -> {
                try (ClientePrueba c = new ClientePrueba(s.puerto())) {
                    hastaDestinatario(c);
                    c.enviar("DATA");
                    igual("552 5.3.4 Message size exceeds fixed limit", c.enviar(("x".repeat(500) + "\r\n").repeat(5) + "."));
                    igual(0, captura.llamadas.get());
                    igual("250 2.0.0 OK", c.enviar("NOOP"));
                }
            });
        });
        prueba("I-LIM-03 linea de comando de 600 octetos: 500 y la sesion sigue", () -> con(base(), Aceptacion.SIN_PERSISTENCIA_F1, s -> {
            try (ClientePrueba c = new ClientePrueba(s.puerto())) {
                c.respuesta();
                igual("500 5.5.6 Line too long", c.enviar("NOOP " + "x".repeat(595)));
                igual("250 2.0.0 OK", c.enviar("NOOP"));
            }
        }));
        prueba("I-LIM-04 limite de destinatarios: 452 (P-LIM-05)", () -> con(config(4, 1, 2048, 3000, 60_000, 10), Aceptacion.SIN_PERSISTENCIA_F1, s -> {
            try (ClientePrueba c = new ClientePrueba(s.puerto())) {
                hastaDestinatario(c);
                igual("452 4.5.3 Too many recipients", c.enviar("RCPT TO:<otro@lab.invalid>"));
            }
        }));
        prueba("I-REL-01 relay a dominio externo 550 5.7.1; buzon inexistente 550 5.1.1", () -> con(base(), Aceptacion.SIN_PERSISTENCIA_F1, s -> {
            try (ClientePrueba c = new ClientePrueba(s.puerto())) {
                c.respuesta();
                c.enviar("EHLO cliente.test");
                c.enviar("MAIL FROM:<a@b.test>");
                igual("550 5.7.1 Relaying denied", c.enviar("RCPT TO:<alguien@gmail.com>"));
                igual("550 5.7.1 Relaying denied", c.enviar("RCPT TO:<buzon@lab.invalid.evil.test>"));
                igual("550 5.1.1 Mailbox unavailable", c.enviar("RCPT TO:<nadie@lab.invalid>"));
                igual("550 5.1.1 Mailbox unavailable", c.enviar("RCPT TO:<buzon%gmail.com@lab.invalid>"));
                igual("554 5.5.1 No valid recipients", c.enviar("DATA"));
                igual("250 2.1.5 OK", c.enviar("RCPT TO:<BUZON@lab.invalid>"));
            }
        }));
        prueba("I-RCP-01 destinatario repetido exactamente: 250 y una sola entrada (H-F1-01)",
                () -> destinatariosDelSobre(base(), List.of("buzon@lab.invalid"),
                        "RCPT TO:<buzon@lab.invalid>", "250 2.1.5 OK",
                        "RCPT TO:<buzon@lab.invalid>", "250 2.1.5 OK"));
        prueba("I-RCP-02 variaciones de mayusculas del mismo buzon: una entrada canonica (H-F1-01)",
                () -> destinatariosDelSobre(base(), List.of("buzon@lab.invalid"),
                        "RCPT TO:<BUZON@lab.invalid>", "250 2.1.5 OK",
                        "RCPT TO:<buzon@LAB.Invalid>", "250 2.1.5 OK",
                        "RCPT TO:<Buzon@Lab.Invalid>", "250 2.1.5 OK"));
        prueba("I-RCP-03 dos buzones diferentes: dos entradas en orden",
                () -> destinatariosDelSobre(base(), List.of("otro@lab.invalid", "buzon@lab.invalid"),
                        "RCPT TO:<otro@lab.invalid>", "250 2.1.5 OK",
                        "RCPT TO:<buzon@lab.invalid>", "250 2.1.5 OK"));
        prueba("I-RCP-04 destinatarios no autorizados: 550 y fuera del sobre",
                () -> destinatariosDelSobre(base(), List.of("buzon@lab.invalid"),
                        "RCPT TO:<alguien@gmail.com>", "550 5.7.1 Relaying denied",
                        "RCPT TO:<nadie@lab.invalid>", "550 5.1.1 Mailbox unavailable",
                        "RCPT TO:<buzon@lab.invalid>", "250 2.1.5 OK"));
        prueba("I-RCP-05 un repetido no consume cupo: 250 en el limite; uno nuevo 452",
                () -> destinatariosDelSobre(config(4, 1, 2048, 3000, 60_000, 10), List.of("buzon@lab.invalid"),
                        "RCPT TO:<buzon@lab.invalid>", "250 2.1.5 OK",
                        "RCPT TO:<BUZON@lab.invalid>", "250 2.1.5 OK",
                        "RCPT TO:<otro@lab.invalid>", "452 4.5.3 Too many recipients"));
        prueba("I-TMP-03 la lectura no bloquea mas alla de la duracion de sesion (H-F1-05)", () -> con(config(4, 3, 2048, 5000, 400, 10), Aceptacion.SIN_PERSISTENCIA_F1, s -> {
            try (ClientePrueba c = new ClientePrueba(s.puerto())) {
                c.respuesta();
                long inicio = System.nanoTime();
                // Lectura de 5 s y sesión de 400 ms: antes de H-F1-05 el 421 llegaba a los ~5 s.
                igual("421 4.4.2 Timeout, closing connection", c.respuesta());
                long ms = (System.nanoTime() - inicio) / 1_000_000;
                verdadero(ms < 2500, "el 421 tardo " + ms + " ms; debia llegar cerca de 400 ms");
            }
        }));
        prueba("I-DAT-04 octeto de 8 bits sin 8BITMIME: 550 5.6.0 y nada se acepta (H-F1-07)", () -> {
            Captura captura = new Captura();
            con(base(), captura, s -> {
                try (ClientePrueba c = new ClientePrueba(s.puerto())) {
                    hastaDestinatario(c);
                    c.enviar("DATA");
                    igual("550 5.6.0 8-bit data not allowed: 8BITMIME not offered",
                            c.enviar("Subject: x\r\n\r\ncafé\r\n."));
                    igual("250 2.0.0 OK", c.enviar("NOOP"));
                    igual(0, captura.llamadas.get());
                }
            });
        });
        prueba("I-TMP-01 tiempo de espera de lectura: 421 y cierre (P-LIM-04)", () -> con(config(4, 3, 2048, 300, 60_000, 10), Aceptacion.SIN_PERSISTENCIA_F1, s -> {
            try (ClientePrueba c = new ClientePrueba(s.puerto())) {
                c.respuesta();
                igual("421 4.4.2 Timeout, closing connection", c.respuesta());
                verdadero(c.cerradoPorServidor(), "debia cerrar");
            }
        }));
        prueba("I-TMP-02 duracion maxima de sesion frente a un cliente lento", () -> con(config(4, 3, 2048, 2000, 600, 10), Aceptacion.SIN_PERSISTENCIA_F1, s -> {
            try (ClientePrueba c = new ClientePrueba(s.puerto())) {
                c.respuesta();
                // Un octeto cada 150 ms: el tiempo de lectura (2 s) nunca vence, pero la duración máxima (600 ms) sí.
                long limite = System.nanoTime() + 5_000_000_000L;
                while (!c.hayDatos() && System.nanoTime() < limite) {
                    c.bruto("x");
                    Thread.sleep(150);
                }
                igual("421 4.4.2 Timeout, closing connection", c.respuesta());
            }
        }));
        prueba("I-DES-01 desconexion a mitad de DATA: nada se acepta y el servidor sigue", () -> {
            Captura captura = new Captura();
            con(base(), captura, s -> {
                try (ClientePrueba c = new ClientePrueba(s.puerto())) {
                    hastaDestinatario(c);
                    c.enviar("DATA");
                    c.bruto("Subject: incompleto\r\nmitad");
                }
                try (ClientePrueba c = new ClientePrueba(s.puerto())) {
                    empieza("220 ", c.respuesta());
                }
                igual(0, captura.llamadas.get());
            });
        });
        prueba("I-MUL-01 cuatro sesiones simultaneas completas", () -> {
            Captura captura = new Captura();
            con(base(), captura, s -> {
                ExecutorService hilos = Executors.newFixedThreadPool(4);
                try {
                    List<Future<String>> resultados = new ArrayList<>();
                    for (int i = 0; i < 4; i++) {
                        resultados.add(hilos.submit(() -> {
                            try (ClientePrueba c = new ClientePrueba(s.puerto())) {
                                hastaDestinatario(c);
                                c.enviar("DATA");
                                return c.enviar("hola\r\n.");
                            }
                        }));
                    }
                    for (Future<String> f : resultados) {
                        igual("250 2.0.0 OK", f.get());
                    }
                } finally {
                    hilos.shutdownNow();
                }
                igual(4, captura.llamadas.get());
            });
        });
        prueba("I-LIM-05 limite de conexiones: 421 para la sobrante (P-LIM-03)", () -> con(config(2, 3, 2048, 3000, 60_000, 10), Aceptacion.SIN_PERSISTENCIA_F1, s -> {
            try (ClientePrueba a = new ClientePrueba(s.puerto()); ClientePrueba b = new ClientePrueba(s.puerto())) {
                empieza("220 ", a.respuesta());
                empieza("220 ", b.respuesta());
                try (ClientePrueba tercera = new ClientePrueba(s.puerto())) {
                    igual("421 4.7.0 Too many connections, try again later", tercera.respuesta());
                    verdadero(tercera.cerradoPorServidor(), "debia cerrar la sobrante");
                }
                a.enviar("QUIT");
            }
            // Tras liberar cupos, una conexión nueva vuelve a recibir el banner (la liberación es asíncrona).
            String r = null;
            for (int i = 0; i < 20 && (r == null || !r.startsWith("220")); i++) {
                Thread.sleep(50);
                try (ClientePrueba d = new ClientePrueba(s.puerto())) {
                    r = d.respuesta();
                }
            }
            empieza("220 ", r);
        }));
        prueba("I-ACE-01 fallo al abrir la aceptacion: 451 antes del 354 y la sesion sigue", () -> con(base(), (sobre, sesion, ip) -> {
            throw new IOException("disco averiado simulado");
        }, s -> {
            try (ClientePrueba c = new ClientePrueba(s.puerto())) {
                hastaDestinatario(c);
                igual("451 4.3.0 Temporary failure accepting message, try again later", c.enviar("DATA"));
                igual("250 2.0.0 OK", c.enviar("NOOP"));
                igual("250 2.1.0 OK", c.enviar("MAIL FROM:<remitente@origen.test>"));
            }
        }));
        prueba("I-ACE-03 fallo al confirmar: 451 tras el contenido y la sesion sigue", () -> con(base(), confirmaCon(() -> {
            throw new IOException("fsync fallido simulado");
        }), s -> {
            try (ClientePrueba c = new ClientePrueba(s.puerto())) {
                hastaDestinatario(c);
                c.enviar("DATA");
                igual("451 4.3.0 Temporary failure accepting message, try again later", c.enviar("hola\r\n."));
                igual("250 2.0.0 OK", c.enviar("NOOP"));
            }
        }));
        prueba("I-ACE-04 un 250 sin identificador de cola se trata como fallo: 451", () -> con(base(),
                confirmaCon(() -> new Aceptacion.Respuesta("250 2.0.0 OK", null)), s -> {
            try (ClientePrueba c = new ClientePrueba(s.puerto())) {
                hastaDestinatario(c);
                c.enviar("DATA");
                empieza("451 ", c.enviar("hola\r\n."));
            }
        }));
        prueba("I-ACE-02 la aceptacion F1 nunca responde 250", () -> con(base(), Aceptacion.SIN_PERSISTENCIA_F1, s -> {
            try (ClientePrueba c = new ClientePrueba(s.puerto())) {
                hastaDestinatario(c);
                c.enviar("DATA");
                empieza("451 ", c.enviar("."));
            }
        }));
        prueba("I-PAR-01 cerrar el servidor cierra las sesiones activas", () -> {
            ServidorSmtp s = new ServidorSmtp(base(), Aceptacion.SIN_PERSISTENCIA_F1);
            s.iniciar();
            try (ClientePrueba c = new ClientePrueba(s.puerto())) {
                c.respuesta();
                s.close();
                verdadero(c.cerradoPorServidor(), "la sesion debia cerrarse");
            }
        });
        prueba("I-LOG-01 el registro no contiene cuerpos ni direcciones", () -> {
            List<String> copia;
            synchronized (PruebasSmtp.REGISTRO) {
                copia = new ArrayList<>(PruebasSmtp.REGISTRO);
            }
            verdadero(!copia.isEmpty(), "se esperaban registros");
            for (String m : copia) {
                for (String prohibido : List.of(CUERPO_PRIVADO, "buzon@lab.invalid", "remitente@origen.test", "contrabando")) {
                    verdadero(!m.contains(prohibido), "registro con dato privado: " + m);
                }
            }
        });
    }

    /**
     * Abre una transacción, envía los pares (comando RCPT, respuesta esperada), termina DATA contra una
     * aceptación de prueba durable y comprueba la lista de destinatarios que llegó al {@code Sobre}.
     */
    private static void destinatariosDelSobre(Configuracion conf, List<String> esperados, String... pares)
            throws Exception {
        Captura captura = new Captura();
        con(conf, captura, s -> {
            try (ClientePrueba c = new ClientePrueba(s.puerto())) {
                empieza("220 ", c.respuesta());
                empieza("250", c.enviar("EHLO cliente.test"));
                igual("250 2.1.0 OK", c.enviar("MAIL FROM:<remitente@origen.test>"));
                for (int i = 0; i < pares.length; i += 2) {
                    igual(pares[i + 1], c.enviar(pares[i]));
                }
                igual("354 End data with <CR><LF>.<CR><LF>", c.enviar("DATA"));
                igual("250 2.0.0 OK", c.enviar("Subject: x\r\n\r\nhola\r\n."));
            }
        });
        igual(esperados, captura.sobre.get().destinatarios());
    }

    private static InetAddress direccionNoLoopback() throws IOException {
        for (NetworkInterface ni : Collections.list(NetworkInterface.getNetworkInterfaces())) {
            if (!ni.isUp() || ni.isLoopback()) {
                continue;
            }
            for (InetAddress a : Collections.list(ni.getInetAddresses())) {
                if (a instanceof Inet4Address) {
                    return a;
                }
            }
        }
        return null;
    }
}
