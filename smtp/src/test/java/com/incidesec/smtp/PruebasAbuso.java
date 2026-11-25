package com.incidesec.smtp;

import static com.incidesec.smtp.PruebasCola.enTemporal;
import static com.incidesec.smtp.PruebasCola.enviarMensaje;
import static com.incidesec.smtp.PruebasCola.hastaDestinatario2;
import static com.incidesec.smtp.PruebasCola.idDe;
import static com.incidesec.smtp.PruebasCola.nombres;
import static com.incidesec.smtp.PruebasIntegracion.base;
import static com.incidesec.smtp.PruebasIntegracion.con;
import static com.incidesec.smtp.PruebasIntegracion.config;
import static com.incidesec.smtp.PruebasIntegracion.hastaDestinatario;
import static com.incidesec.smtp.PruebasSmtp.empieza;
import static com.incidesec.smtp.PruebasSmtp.igual;
import static com.incidesec.smtp.PruebasSmtp.lanza;
import static com.incidesec.smtp.PruebasSmtp.prueba;
import static com.incidesec.smtp.PruebasSmtp.verdadero;

import com.incidesec.smtp.arranque.Configuracion;
import com.incidesec.smtp.cola.ColaDurable;
import com.incidesec.smtp.cola.SistemaArchivos;
import com.incidesec.smtp.recepcion.Aceptacion;

import java.io.OutputStream;
import java.net.InetAddress;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Pruebas de F3: controles de abuso y regresión de F1 y F2 con la cola durable activa.
 * Cada prueba lleva en su nombre la amenaza; la tabla completa (precondición, acción, esperado, limitación) está en
 * {@code docs_maestra/MODULOS/18_SERVIDOR_SMTP_PROPIO/14_IMPLEMENTACION_F3_ABUSO.md}.
 */
final class PruebasAbuso {

    private PruebasAbuso() {
    }

    private static final ColaDurable.Limites LIMITES = new ColaDurable.Limites(100, 10L * 1024 * 1024, 0, 2048);

    static void esperar(java.util.function.BooleanSupplier condicion) throws InterruptedException {
        for (int i = 0; i < 150 && !condicion.getAsBoolean(); i++) {
            Thread.sleep(20);
        }
    }

    static void registrar() {
        prueba("F3-IP-01 agotamiento por una sola direccion: la tercera conexion de la misma IP recibe 421", () ->
                con(config(4, 3, 2048, 3000, 60_000, 10).conLimitesAbuso(2, 1000, 20), Aceptacion.SIN_PERSISTENCIA_F1, s -> {
            InetAddress local = InetAddress.getLoopbackAddress();
            try (ClientePrueba a = new ClientePrueba(s.puerto()); ClientePrueba b = new ClientePrueba(s.puerto())) {
                empieza("220 ", a.respuesta());
                empieza("220 ", b.respuesta());
                try (ClientePrueba c = new ClientePrueba(s.puerto())) {
                    igual("421 4.7.0 Too many connections from your address, try again later", c.respuesta());
                    verdadero(c.cerradoPorServidor(), "la conexion sobrante debia cerrarse");
                }
                igual(2, s.conexionesDe(local));
            }
            esperar(() -> s.conexionesDe(local) == 0);
            try (ClientePrueba d = new ClientePrueba(s.puerto())) {
                empieza("220 ", d.respuesta()); // al cerrar, el cupo de la direccion se devuelve
            }
        }));
        prueba("F3-IP-02 el mapa por direccion no crece: 50 conexiones seguidas dejan 0 entradas", () -> con(base(),
                Aceptacion.SIN_PERSISTENCIA_F1, s -> {
            for (int i = 0; i < 50; i++) {
                try (ClientePrueba c = new ClientePrueba(s.puerto())) {
                    c.respuesta();
                    c.enviar("QUIT");
                }
            }
            esperar(() -> s.direccionesActivas() == 0);
            igual(0, s.direccionesActivas());
        }));
        prueba("F3-CMD-01 abuso de comandos: el comando 11 con tope 10 recibe 421 y se cierra", () ->
                con(base().conLimitesAbuso(4, 10, 20), Aceptacion.SIN_PERSISTENCIA_F1, s -> {
            try (ClientePrueba c = new ClientePrueba(s.puerto())) {
                c.respuesta();
                for (int i = 0; i < 10; i++) {
                    igual("250 2.0.0 OK", c.enviar("NOOP"));
                }
                igual("421 4.7.0 Too many commands, closing connection", c.enviar("NOOP"));
                verdadero(c.cerradoPorServidor(), "la sesion debia cerrarse");
            }
        }));
        prueba("F3-MSG-01 demasiados mensajes en una sesion: el tercer MAIL con tope 2 recibe 421", () ->
                con(base().conLimitesAbuso(4, 1000, 2), new PruebasIntegracion.Captura(), s -> {
            try (ClientePrueba c = new ClientePrueba(s.puerto())) {
                hastaDestinatario(c);
                c.enviar("DATA");
                igual("250 2.0.0 OK", c.enviar("uno\r\n."));
                hastaDestinatario2(c);
                c.enviar("DATA");
                igual("250 2.0.0 OK", c.enviar("dos\r\n."));
                igual("421 4.7.0 Too many messages in this session, closing connection", c.enviar("MAIL FROM:<a@b.test>"));
                verdadero(c.cerradoPorServidor(), "la sesion debia cerrarse");
            }
        }));
        prueba("F3-EXC-01 excepcion inesperada en la aceptacion: 421 sin detalles y el servidor sigue atendiendo", () ->
                con(base(), (sobre, sesion, ip) -> new Aceptacion.Borrador() {
                    @Override
                    public OutputStream salida() {
                        return new OutputStream() {
                            @Override
                            public void write(int b) {
                                throw new IllegalStateException("error de programacion simulado");
                            }
                        };
                    }

                    @Override
                    public Aceptacion.Respuesta confirmar(long octetos, String sha256) {
                        throw new AssertionError("no debia confirmarse");
                    }

                    @Override
                    public void close() {
                    }
                }, s -> {
            try (ClientePrueba c = new ClientePrueba(s.puerto())) {
                hastaDestinatario(c);
                c.enviar("DATA");
                igual("421 4.3.0 Internal error, closing connection", c.enviar("hola\r\n."));
            }
            try (ClientePrueba d = new ClientePrueba(s.puerto())) {
                empieza("220 ", d.respuesta());
            }
        }));
        prueba("F3-LEN-01 clientes lentos ocupan todos los cupos: el tiempo de espera los libera", () ->
                con(config(2, 3, 2048, 300, 60_000, 10), Aceptacion.SIN_PERSISTENCIA_F1, s -> {
            try (ClientePrueba a = new ClientePrueba(s.puerto()); ClientePrueba b = new ClientePrueba(s.puerto())) {
                a.respuesta();
                b.respuesta();
                igual("421 4.4.2 Timeout, closing connection", a.respuesta());
                igual("421 4.4.2 Timeout, closing connection", b.respuesta());
            }
            esperar(() -> s.direccionesActivas() == 0);
            try (ClientePrueba c = new ClientePrueba(s.puerto())) {
                empieza("220 ", c.respuesta());
            }
        }));
        prueba("F3-DSK-01 presion concurrente sobre la cuota: exactamente 5 aceptados, el resto 452 y tmp/ vacio", () -> enTemporal(dir -> {
            AtomicInteger aceptados = new AtomicInteger();
            AtomicInteger sinEspacio = new AtomicInteger();
            try (ColaDurable cola = ColaDurable.abrir(dir, new ColaDurable.Limites(5, 1 << 20, 0, 2048), SistemaArchivos.REAL)) {
                con(base(), cola, s -> {
                    ExecutorService hilos = Executors.newFixedThreadPool(4);
                    List<Future<?>> f = new ArrayList<>();
                    for (int h = 0; h < 4; h++) {
                        f.add(hilos.submit(() -> {
                            try (ClientePrueba c = new ClientePrueba(s.puerto())) {
                                hastaDestinatario(c);
                                for (int i = 0; i < 3; i++) {
                                    if (i > 0) {
                                        hastaDestinatario2(c);
                                    }
                                    String r = c.enviar("DATA");
                                    if (r.startsWith("452 4.3.1")) {
                                        sinEspacio.incrementAndGet();
                                        continue;
                                    }
                                    igual("354 End data with <CR><LF>.<CR><LF>", r);
                                    idDe(c.enviar("x\r\n."));
                                    aceptados.incrementAndGet();
                                }
                            }
                            return null;
                        }));
                    }
                    for (Future<?> x : f) {
                        x.get(20, TimeUnit.SECONDS);
                    }
                    hilos.shutdown();
                });
                igual(5, aceptados.get());
                igual(7, sinEspacio.get());
                igual(5, cola.aceptados());
                igual(List.of(), nombres(dir.resolve("tmp")));
            }
        }));
        prueba("F3-REL-01 relay abierto con la cola activa: externos, %-hack y rutas raras no entran en la cola", () -> enTemporal(dir -> {
            try (ColaDurable cola = ColaDurable.abrir(dir, LIMITES, SistemaArchivos.REAL)) {
                con(base(), cola, s -> {
                    try (ClientePrueba c = new ClientePrueba(s.puerto())) {
                        c.respuesta();
                        c.enviar("EHLO cliente.test");
                        igual("250 2.1.0 OK", c.enviar("MAIL FROM:<remitente@origen.test>"));
                        igual("550 5.7.1 Relaying denied", c.enviar("RCPT TO:<victima@externo.test>"));
                        igual("550 5.1.1 Mailbox unavailable", c.enviar("RCPT TO:<victima%externo.test@lab.invalid>"));
                        empieza("5", c.enviar("RCPT TO:<@externo.test:victima@lab.invalid>"));
                        empieza("5", c.enviar("RCPT TO:<buzon@lab.invalid.>"));
                        igual("554 5.5.1 No valid recipients", c.enviar("DATA"));
                    }
                });
                igual(0, cola.aceptados());
            }
        }));
        prueba("F3-SMU-01 smuggling con la cola activa: 550 5.6.0 y nada aceptado ni a medias", () -> enTemporal(dir -> {
            try (ColaDurable cola = ColaDurable.abrir(dir, LIMITES, SistemaArchivos.REAL)) {
                con(base(), cola, s -> {
                    try (ClientePrueba c = new ClientePrueba(s.puerto())) {
                        hastaDestinatario(c);
                        c.enviar("DATA");
                        c.bruto("Subject: x\r\n\r\nparte1\n.\nMAIL FROM:<oculto@origen.test>\r\n.\r\n");
                        igual("550 5.6.0 Bare CR or LF not allowed in message", c.respuesta());
                        igual("250 2.0.0 OK", c.enviar("NOOP"));
                    }
                });
                igual(0, cola.aceptados());
                PruebasCola.sinRastro(dir);
            }
        }));
        prueba("F3-CFG-01 limites de abuso: predeterminados, argumentos y valores fuera de rango", () -> {
            Configuracion c = Configuracion.desdeArgumentos();
            igual(4, c.maxConexionesPorIp());
            igual(1000, c.maxComandosSesion());
            igual(20, c.maxMensajesSesion());
            Configuracion d = Configuracion.desdeArgumentos("--max-conexiones=2", "--max-conexiones-por-ip=1",
                    "--max-comandos-sesion=50", "--max-mensajes-sesion=3");
            igual(1, d.maxConexionesPorIp());
            igual(50, d.maxComandosSesion());
            igual(3, d.maxMensajesSesion());
            igual(2, Configuracion.desdeArgumentos("--max-conexiones=2").maxConexionesPorIp()); // nunca más que el global
            for (String malo : List.of("--max-conexiones-por-ip=0", "--max-conexiones=2 --max-conexiones-por-ip=3",
                    "--max-comandos-sesion=9", "--max-mensajes-sesion=0", "--max-mensajes-sesion=1001")) {
                lanza(IllegalArgumentException.class, () -> Configuracion.desdeArgumentos(malo.split(" ")));
            }
        });
        prueba("F3-REG-01 regresion F2 con limites F3: un mensaje normal se acepta y se guarda integro", () -> enTemporal(dir -> {
            try (ColaDurable cola = ColaDurable.abrir(dir, LIMITES, SistemaArchivos.REAL)) {
                con(base().conLimitesAbuso(1, 20, 1), cola, s -> {
                    try (ClientePrueba c = new ClientePrueba(s.puerto())) {
                        idDe(enviarMensaje(c));
                    }
                });
                igual(1, cola.aceptados());
            }
        }));
    }

    /** Se registra el último: revisa todo el registro de F1, F2 y F3 (incluida la cola). */
    static void registrarRevisionDelRegistro() {
        prueba("F3-LOG-01 registros sensibles: ninguna linea de F1-F3 contiene direcciones ni contenido", () -> {
            List<String> copia;
            synchronized (PruebasSmtp.REGISTRO) {
                copia = new ArrayList<>(PruebasSmtp.REGISTRO);
            }
            verdadero(copia.stream().anyMatch(m -> m.startsWith("cola: recuperacion")), "se esperaban registros de la cola");
            for (String m : copia) {
                for (String prohibido : List.of("buzon@lab.invalid", "remitente@origen.test", "victima", "oculto@origen.test",
                        "linea con punto", "parte1", "perdido", "CUERPO-PRIVADO-7f3a")) {
                    verdadero(!m.contains(prohibido), "registro con dato privado: " + m);
                }
            }
        });
    }
}
