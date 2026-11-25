package com.incidesec.smtp;

import static com.incidesec.smtp.PruebasIntegracion.base;
import static com.incidesec.smtp.PruebasIntegracion.con;
import static com.incidesec.smtp.PruebasIntegracion.confirmaCon;
import static com.incidesec.smtp.PruebasIntegracion.hastaDestinatario;
import static com.incidesec.smtp.PruebasSmtp.empieza;
import static com.incidesec.smtp.PruebasSmtp.igual;
import static com.incidesec.smtp.PruebasSmtp.lanza;
import static com.incidesec.smtp.PruebasSmtp.prueba;
import static com.incidesec.smtp.PruebasSmtp.verdadero;

import com.incidesec.smtp.cola.ColaDurable;
import com.incidesec.smtp.cola.EstadoMensaje;
import com.incidesec.smtp.cola.IdCola;
import com.incidesec.smtp.cola.Metadatos;
import com.incidesec.smtp.cola.SistemaArchivos;
import com.incidesec.smtp.protocolo.LectorLineas;
import com.incidesec.smtp.recepcion.Aceptacion;
import com.incidesec.smtp.recepcion.LectorDatos;

import java.io.BufferedReader;
import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.nio.channels.FileChannel;
import java.nio.charset.StandardCharsets;
import java.nio.file.FileSystemException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

/**
 * Pruebas de F2: cola durable, fallos de disco inyectados, recuperación, límites y reinicio de un proceso real.
 * Todo se hace en directorios temporales propios con datos ficticios; nada toca otra cola.
 */
final class PruebasCola {

    private PruebasCola() {
    }

    private static final ColaDurable.Limites LIMITES = new ColaDurable.Limites(100, 10L * 1024 * 1024, 0, 2048);
    private static final String CONTENIDO = "Subject: F2\r\n\r\nhola\r\n.linea con punto\r\n";
    private static final Pattern ENCOLADO = Pattern.compile("250 2\\.0\\.0 OK queued as ([0-9A-Z]{20})");

    @FunctionalInterface
    interface ConDirectorio {
        void ejecutar(Path dir) throws Exception;
    }

    static void enTemporal(ConDirectorio cuerpo) throws Exception {
        Path dir = Files.createTempDirectory("isc-cola-");
        try {
            cuerpo.ejecutar(dir);
        } finally {
            try (Stream<Path> s = Files.walk(dir)) {
                for (Path p : s.sorted(Comparator.reverseOrder()).toList()) {
                    Files.deleteIfExists(p);
                }
            }
        }
    }

    /** Envía CONTENIDO (con dot-stuffing en la línea que empieza por punto) y devuelve la respuesta tras DATA. */
    static String enviarMensaje(ClientePrueba c) throws IOException {
        hastaDestinatario(c);
        igual("354 End data with <CR><LF>.<CR><LF>", c.enviar("DATA"));
        return c.enviar("Subject: F2\r\n\r\nhola\r\n..linea con punto\r\n.");
    }

    static String idDe(String respuesta) {
        Matcher m = ENCOLADO.matcher(respuesta);
        verdadero(m.matches(), "respuesta sin identificador de cola: " + respuesta);
        return m.group(1);
    }

    static List<String> nombres(Path dir) throws IOException {
        try (Stream<Path> s = Files.list(dir)) {
            return s.map(p -> p.getFileName().toString()).sorted().toList();
        }
    }

    static String sha256(byte[] b) throws Exception {
        return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(b));
    }

    /** Sistema de archivos real que falla en la n-ésima llamada (1 = primera) de una operación concreta. */
    static final class Falla implements SistemaArchivos {
        private final String operacion;
        private final int enLaLlamada;
        private final Map<String, Integer> cuenta = new HashMap<>();
        volatile long espacio = Long.MAX_VALUE;

        Falla(String operacion, int enLaLlamada) {
            this.operacion = operacion;
            this.enLaLlamada = enLaLlamada;
        }

        private synchronized void quizas(String op) throws IOException {
            int n = cuenta.merge(op, 1, Integer::sum);
            if (op.equals(operacion) && n == enLaLlamada) {
                throw new IOException("falla simulada en " + op);
            }
        }

        @Override
        public FileChannel crear(Path archivo) throws IOException {
            quizas("crear");
            return REAL.crear(archivo);
        }

        @Override
        public void forzar(FileChannel canal) throws IOException {
            quizas("forzar");
            REAL.forzar(canal);
        }

        @Override
        public void mover(Path origen, Path destino) throws IOException {
            quizas("mover");
            REAL.mover(origen, destino);
        }

        @Override
        public void sincronizarDirectorio(Path directorio) throws IOException {
            quizas("sincronizar");
            REAL.sincronizarDirectorio(directorio);
        }

        @Override
        public long espacioUtil(Path directorio) {
            return espacio;
        }

        @Override
        public boolean sincronizaDirectorios() {
            return REAL.sincronizaDirectorios();
        }
    }

    /** La cola queda sin rastro del intento: nada aceptado, nada en tmp/, mensajes/ ni estado/. */
    static void sinRastro(Path dir) throws IOException {
        igual(List.of(), nombres(dir.resolve("tmp")));
        igual(List.of(), nombres(dir.resolve("mensajes")));
        igual(List.of(), nombres(dir.resolve("estado")));
    }

    static Metadatos ejemplo(String id) {
        return new Metadatos(id, EstadoMensaje.ACEPTADO, Instant.parse("2026-11-25T12:00:00Z"), "cliente.test",
                "remitente@origen.test", List.of("buzon@lab.invalid", "otro@lab.invalid"), 5, "a".repeat(64), "c7",
                "127.0.0.1", Map.of());
    }

    /** Fallo inyectado en la operación indicada durante el compromiso: 451 tras el contenido y la cola limpia. */
    static void falloEnCompromiso(String operacion, int llamada) throws Exception {
        enTemporal(dir -> {
            Falla fs = new Falla(operacion, llamada);
            try (ColaDurable cola = ColaDurable.abrir(dir, LIMITES, fs)) {
                // La recuperación al abrir ya hizo 5 «sincronizar»: se cuentan aparte.
                con(base(), cola, s -> {
                    try (ClientePrueba c = new ClientePrueba(s.puerto())) {
                        igual("451 4.3.0 Temporary failure accepting message, try again later", enviarMensaje(c));
                        igual("250 2.0.0 OK", c.enviar("NOOP"));
                    }
                });
                igual(0, cola.aceptados());
                igual(0, cola.enCurso());
                sinRastro(dir);
            }
        });
    }

    static void registrar() {
        prueba("F2-ID-01 identificadores de 20 [0-9A-Z], validos para el backend y sin colision en 4 hilos x 5000", () -> {
            IdCola gen = new IdCola();
            Set<String> vistos = ConcurrentHashMap.newKeySet();
            ExecutorService hilos = Executors.newFixedThreadPool(4);
            List<Future<?>> f = new ArrayList<>();
            for (int h = 0; h < 4; h++) {
                f.add(hilos.submit(() -> {
                    for (int i = 0; i < 5000; i++) {
                        String id = gen.nuevo();
                        verdadero(IdCola.valido(id) && id.matches("[0-9A-Za-z]{6,20}"), "forma no valida: " + id);
                        verdadero(vistos.add(id), "colision: " + id);
                    }
                }));
            }
            for (Future<?> x : f) {
                x.get();
            }
            hilos.shutdown();
            igual(20_000, vistos.size());
            for (String malo : List.of("", "abc", "../../etc/passwd", "AAAAAAAAAAAAAAAAAAA/", "aaaaaaaaaaaaaaaaaaaa",
                    "AAAAAAAAAAAAAAAAAAAAA", "AAAAAAAAAAAAAAAAAA.\u0000")) {
                verdadero(!IdCola.valido(malo), "debia rechazarse: " + malo);
            }
            verdadero(!IdCola.valido(null), "null debia rechazarse");
        });
        prueba("F2-MET-01 metadatos: ida y vuelta exacta en formato Properties ASCII", () -> {
            Metadatos m = ejemplo("ABCDEFGHIJ0123456789");
            byte[] texto = m.serializar();
            for (byte b : texto) {
                verdadero(b >= 0, "el archivo de estado debe ser ASCII");
            }
            igual(m, Metadatos.leer(texto, "ABCDEFGHIJ0123456789", 2048));
        });
        prueba("F2-MET-02 metadatos manipulados o incoherentes se rechazan", () -> {
            String id = "ABCDEFGHIJ0123456789";
            String bueno = new String(ejemplo(id).serializar(), StandardCharsets.ISO_8859_1);
            Map<String, String> casos = new java.util.LinkedHashMap<>();
            casos.put("id de otro archivo", bueno.replace("id=" + id, "id=ZZZZZZZZZZZZZZZZZZZZ"));
            casos.put("estado inventado", bueno.replace("estado=ACEPTADO", "estado=INVENTADO"));
            casos.put("formato desconocido", bueno.replace("formato=incidesec-smtp-cola/1", "formato=otro/9"));
            casos.put("sha256 no hexadecimal", bueno.replace("sha256=" + "a".repeat(64), "sha256=../../x"));
            casos.put("tamano mayor que el maximo", bueno.replace("octetos=5", "octetos=99999"));
            casos.put("tamano negativo", bueno.replace("octetos=5", "octetos=-1"));
            casos.put("sin destinatarios", bueno.replace("destinatarios=2", "destinatarios=0"));
            casos.put("destinatario con ruta", bueno.replace("destinatario.1=buzon@lab.invalid", "destinatario.1=../x"));
            casos.put("escape unicode roto", bueno + "\nx=\\u12");
            casos.put("fecha invalida", bueno.replaceAll("recibido=[^\r\n]*", "recibido=ayer")); // store() escapa los dos puntos
            for (Map.Entry<String, String> e : casos.entrySet()) {
                verdadero(!e.getValue().equals(bueno), "el caso no cambio nada: " + e.getKey());
                lanza(IOException.class, () -> Metadatos.leer(e.getValue().getBytes(StandardCharsets.ISO_8859_1), id, 2048));
            }
            lanza(IOException.class, () -> Metadatos.leer(new byte[Metadatos.MAX_OCTETOS_ARCHIVO + 1], id, 2048));
        });
        prueba("F2-DAT-01 NUL en el contenido: defecto OCTETO_NUL; TAB y 7 bits siguen aceptados", () -> {
            LectorDatos.Mensaje m = LectorDatos.leer(new LectorLineas(new ByteArrayInputStream(
                    "a\u0000b\r\n.\r\n".getBytes(StandardCharsets.ISO_8859_1)), Long.MAX_VALUE), 2048);
            igual(LectorDatos.Defecto.OCTETO_NUL, m.defecto());
            igual(LectorDatos.Defecto.NINGUNO, LectorDatos.leer(new LectorLineas(new ByteArrayInputStream(
                    "a\tb\r\n.\r\n".getBytes(StandardCharsets.ISO_8859_1)), Long.MAX_VALUE), 2048).defecto());
        });
        prueba("F2-DAT-02 el destino falla a mitad de DATA: FALLO_DESTINO y se lee hasta el punto final", () -> {
            byte[] entrada = "uno\r\ndos\r\n.\r\nNOOP\r\n".getBytes(StandardCharsets.US_ASCII);
            LectorLineas l = new LectorLineas(new ByteArrayInputStream(entrada), Long.MAX_VALUE);
            OutputStream roto = new OutputStream() {
                @Override
                public void write(int b) throws IOException {
                    throw new IOException("disco lleno simulado");
                }

                @Override
                public void write(byte[] b, int o, int n) throws IOException {
                    throw new IOException("disco lleno simulado");
                }
            };
            igual(LectorDatos.Defecto.FALLO_DESTINO, LectorDatos.leer(l, 2048, roto).defecto());
            igual("NOOP", new String(l.leer(512).contenido(), StandardCharsets.US_ASCII)); // sincronizado
        });
        prueba("F2-DAT-03 streaming: la SHA-256 se calcula sobre lo escrito, sin dot-stuffing", () -> {
            java.io.ByteArrayOutputStream destino = new java.io.ByteArrayOutputStream();
            LectorDatos.Mensaje m = LectorDatos.leer(new LectorLineas(new ByteArrayInputStream(
                    "Subject: F2\r\n\r\nhola\r\n..linea con punto\r\n.\r\n".getBytes(StandardCharsets.US_ASCII)),
                    Long.MAX_VALUE), 2048, destino);
            igual(null, m.contenido());
            igual(CONTENIDO, destino.toString(StandardCharsets.US_ASCII));
            igual(sha256(destino.toByteArray()), m.sha256());
        });
        prueba("F2-ACE-01 aceptacion durable: 250 con id, contenido exacto, huella y sobre en estado/", () -> enTemporal(dir -> {
            try (ColaDurable cola = ColaDurable.abrir(dir, LIMITES, SistemaArchivos.REAL)) {
                String[] id = new String[1];
                con(base(), cola, s -> {
                    try (ClientePrueba c = new ClientePrueba(s.puerto())) {
                        id[0] = idDe(enviarMensaje(c));
                        igual("221 2.0.0 Bye", c.enviar("QUIT"));
                    }
                });
                byte[] guardado = Files.readAllBytes(dir.resolve("mensajes").resolve(id[0] + ".eml"));
                igual(CONTENIDO, new String(guardado, StandardCharsets.US_ASCII));
                Metadatos md = Metadatos.leer(Files.readAllBytes(dir.resolve("estado").resolve(id[0] + ".properties")),
                        id[0], 2048);
                igual(sha256(guardado), md.sha256());
                igual((long) guardado.length, md.octetos());
                igual(List.of("buzon@lab.invalid"), md.destinatarios());
                igual("remitente@origen.test", md.remitente());
                igual("cliente.test", md.helo());
                igual(EstadoMensaje.ACEPTADO, md.estado());
                igual(List.of(), nombres(dir.resolve("tmp")));
                igual(1, cola.aceptados());
                igual(0, cola.enCurso());
            }
        }));
        prueba("F2-ACE-02 NUL, CR suelto y desconexion a mitad de DATA: nada queda en la cola", () -> enTemporal(dir -> {
            try (ColaDurable cola = ColaDurable.abrir(dir, LIMITES, SistemaArchivos.REAL)) {
                con(base(), cola, s -> {
                    try (ClientePrueba c = new ClientePrueba(s.puerto())) {
                        hastaDestinatario(c);
                        c.enviar("DATA");
                        igual("550 5.6.0 NUL octet not allowed in message", c.enviar("a\u0000b\r\n."));
                        hastaDestinatario2(c);
                        c.enviar("DATA");
                        igual("550 5.6.0 Bare CR or LF not allowed in message", c.enviar("a\rb\r\n."));
                    }
                    try (ClientePrueba c = new ClientePrueba(s.puerto())) {
                        hastaDestinatario(c);
                        c.enviar("DATA");
                        c.bruto("parte del mensaje\r\n"); // y se corta la conexión
                    }
                    for (int i = 0; i < 100 && cola.enCurso() > 0; i++) {
                        Thread.sleep(20);
                    }
                });
                igual(0, cola.aceptados());
                igual(0, cola.enCurso());
                sinRastro(dir);
            }
        }));
        prueba("F2-FAL-01 no se puede crear el borrador: 451 antes del 354", () -> enTemporal(dir -> {
            try (ColaDurable cola = ColaDurable.abrir(dir, LIMITES, new Falla("crear", 1))) {
                con(base(), cola, s -> {
                    try (ClientePrueba c = new ClientePrueba(s.puerto())) {
                        hastaDestinatario(c);
                        igual("451 4.3.0 Temporary failure accepting message, try again later", c.enviar("DATA"));
                    }
                });
                igual(0, cola.enCurso());
                sinRastro(dir);
            }
        }));
        prueba("F2-FAL-02 falla el fsync del contenido: 451 y sin rastro", () -> falloEnCompromiso("forzar", 1));
        prueba("F2-FAL-03 falla la escritura del estado: 451 y sin rastro", () -> falloEnCompromiso("crear", 2));
        prueba("F2-FAL-04 falla el fsync del estado: 451 y sin rastro", () -> falloEnCompromiso("forzar", 2));
        prueba("F2-FAL-05 falla la publicacion del contenido: 451 y sin rastro", () -> falloEnCompromiso("mover", 1));
        prueba("F2-FAL-06 falla la sincronizacion de mensajes/: 451 y sin rastro", () -> falloEnCompromiso("sincronizar", 6));
        prueba("F2-FAL-07 falla la publicacion del estado: 451 y el contenido publicado se retira", () -> falloEnCompromiso("mover", 2));
        prueba("F2-FAL-08 falla el fsync de estado/ tras publicarlo: 451, estado y contenido retirados", () -> falloEnCompromiso("sincronizar", 7));
        prueba("F2-FAL-09 el destino falla durante DATA: 451 y la sesion sigue sincronizada", () -> con(base(),
                (sobre, sesion, ip) -> new Aceptacion.Borrador() {
                    @Override
                    public OutputStream salida() {
                        return new OutputStream() {
                            @Override
                            public void write(int b) throws IOException {
                                throw new IOException("disco lleno simulado");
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
                igual("451 4.3.0 Temporary failure accepting message, try again later", c.enviar("hola\r\nadios\r\n."));
                igual("250 2.0.0 OK", c.enviar("NOOP"));
            }
        }));
        prueba("F2-LIM-01 cola llena por numero de mensajes: 452 4.3.1 antes del 354", () -> enTemporal(dir -> {
            try (ColaDurable cola = ColaDurable.abrir(dir, new ColaDurable.Limites(1, 1 << 20, 0, 2048), SistemaArchivos.REAL)) {
                con(base(), cola, s -> {
                    try (ClientePrueba c = new ClientePrueba(s.puerto())) {
                        idDe(enviarMensaje(c));
                        hastaDestinatario2(c);
                        igual("452 4.3.1 Insufficient system storage", c.enviar("DATA"));
                        igual("250 2.0.0 OK", c.enviar("NOOP"));
                    }
                });
                igual(1, cola.aceptados());
            }
        }));
        prueba("F2-LIM-02 cuota de octetos y reserva por recepcion: 452 4.3.1", () -> enTemporal(dir -> {
            // Cuota 2060 y reserva de 2048 (el tamaño máximo) por recepción: el primero entra (0 + 2048 <= 2060); tras
            // guardar sus 39 octetos, el segundo ya no (39 + 2048 > 2060), aunque el disco tenga sitio.
            try (ColaDurable cola = ColaDurable.abrir(dir, new ColaDurable.Limites(100, 2060, 0, 2048), SistemaArchivos.REAL)) {
                con(base(), cola, s -> {
                    try (ClientePrueba c = new ClientePrueba(s.puerto())) {
                        idDe(enviarMensaje(c));
                        hastaDestinatario2(c);
                        igual("452 4.3.1 Insufficient system storage", c.enviar("DATA"));
                    }
                });
                igual((long) CONTENIDO.length(), cola.octetos());
            }
        }));
        prueba("F2-LIM-03 espacio libre del disco por debajo del minimo: 452 4.3.1", () -> enTemporal(dir -> {
            Falla fs = new Falla("ninguna", 0);
            fs.espacio = 1000; // menos que minLibre (0) + tamaño máximo (2048)
            try (ColaDurable cola = ColaDurable.abrir(dir, LIMITES, fs)) {
                con(base(), cola, s -> {
                    try (ClientePrueba c = new ClientePrueba(s.puerto())) {
                        hastaDestinatario(c);
                        igual("452 4.3.1 Insufficient system storage", c.enviar("DATA"));
                    }
                });
                igual(0, cola.enCurso());
            }
        }));
        prueba("F2-CER-01 una segunda instancia sobre la misma cola se rechaza (cerrojo)", () -> enTemporal(dir -> {
            try (ColaDurable cola = ColaDurable.abrir(dir, LIMITES, SistemaArchivos.REAL)) {
                igual(dir.toRealPath(), cola.directorio());
                lanza(IOException.class, () -> ColaDurable.abrir(dir, LIMITES, SistemaArchivos.REAL));
            }
            try (ColaDurable otra = ColaDurable.abrir(dir, LIMITES, SistemaArchivos.REAL)) {
                igual(0, otra.aceptados()); // tras cerrar, se puede volver a abrir
            }
        }));
        prueba("F2-REC-01 recuperacion: borra tmp/, aparta incoherentes, conserva validos y no toca lo desconocido", () -> enTemporal(dir -> {
            String valido;
            try (ColaDurable cola = ColaDurable.abrir(dir, LIMITES, SistemaArchivos.REAL)) {
                String[] id = new String[1];
                con(base(), cola, s -> {
                    try (ClientePrueba c = new ClientePrueba(s.puerto())) {
                        id[0] = idDe(enviarMensaje(c));
                    }
                });
                valido = id[0];
            }
            Path tmp = dir.resolve("tmp");
            Path msj = dir.resolve("mensajes");
            Path est = dir.resolve("estado");
            Files.writeString(tmp.resolve("AAAAAAAAAAAAAAAAAAAA.eml"), "a medias");           // recepción interrumpida
            Files.writeString(msj.resolve("BBBBBBBBBBBBBBBBBBBB.eml"), "sin estado");         // nunca recibió 250
            Files.write(est.resolve("CCCCCCCCCCCCCCCCCCCC.properties"), ejemplo("CCCCCCCCCCCCCCCCCCCC").serializar()); // sin contenido
            Files.writeString(msj.resolve("DDDDDDDDDDDDDDDDDDDD.eml"), "12345");             // huella distinta
            Files.write(est.resolve("DDDDDDDDDDDDDDDDDDDD.properties"), ejemplo("DDDDDDDDDDDDDDDDDDDD").serializar());
            Files.writeString(msj.resolve("EEEEEEEEEEEEEEEEEEEE.eml"), "12345");
            Files.writeString(est.resolve("EEEEEEEEEEEEEEEEEEEE.properties"), "esto no es un estado");
            Files.writeString(est.resolve("notas.txt"), "archivo ajeno");
            try (ColaDurable cola = ColaDurable.abrir(dir, LIMITES, SistemaArchivos.REAL)) {
                ColaDurable.Recuperacion r = cola.recuperacion();
                igual(new ColaDurable.Recuperacion(1, 1, 3, 1, 1), r);
                igual(1, cola.aceptados());
                igual(List.of(), nombres(tmp));
                igual(List.of(valido + ".eml"), nombres(msj));
                igual(List.of(valido + ".properties", "notas.txt"), nombres(est));
                igual(List.of("BBBBBBBBBBBBBBBBBBBB.eml"), nombres(dir.resolve("huerfanos")));
                igual(List.of("CCCCCCCCCCCCCCCCCCCC.properties", "DDDDDDDDDDDDDDDDDDDD.eml", "DDDDDDDDDDDDDDDDDDDD.properties",
                        "EEEEEEEEEEEEEEEEEEEE.eml", "EEEEEEEEEEEEEEEEEEEE.properties"), nombres(dir.resolve("corruptos")));
                verdadero(cola.octetos() > 0, "los apartados cuentan en la cuota");
            }
        }));
        prueba("F2-REC-02 integridad: un contenido alterado tras aceptarse se aparta a corruptos/ al reiniciar", () -> enTemporal(dir -> {
            String[] id = new String[1];
            try (ColaDurable cola = ColaDurable.abrir(dir, LIMITES, SistemaArchivos.REAL)) {
                con(base(), cola, s -> {
                    try (ClientePrueba c = new ClientePrueba(s.puerto())) {
                        id[0] = idDe(enviarMensaje(c));
                    }
                });
            }
            Files.writeString(dir.resolve("mensajes").resolve(id[0] + ".eml"), CONTENIDO.replace("hola", "HOLA"));
            try (ColaDurable cola = ColaDurable.abrir(dir, LIMITES, SistemaArchivos.REAL)) {
                igual(1, cola.recuperacion().corruptos());
                igual(0, cola.aceptados());
                verdadero(nombres(dir.resolve("corruptos")).contains(id[0] + ".eml"), "el contenido debia conservarse");
            }
        }));
        prueba("F2-RUT-01 enlaces simbolicos: subdirectorio enlazado rechaza el arranque; estado enlazado es corrupto", () -> enTemporal(dir -> {
            Path fuera = Files.createTempDirectory("isc-fuera-");
            try {
                try (ColaDurable cola = ColaDurable.abrir(dir, LIMITES, SistemaArchivos.REAL)) {
                    igual(0, cola.aceptados());
                }
                Path est = dir.resolve("estado");
                Files.delete(est);
                try {
                    Files.createSymbolicLink(est, fuera);
                } catch (UnsupportedOperationException | FileSystemException e) {
                    // Windows sin privilegio de enlaces: la prueba no aplica en este entorno; se informa como OMITIDA.
                    Files.createDirectory(est);
                    throw new PruebasSmtp.Omitida("el sistema no permite crear enlaces simbolicos (" + e.getClass().getSimpleName() + ")");
                }
                lanza(IOException.class, () -> ColaDurable.abrir(dir, LIMITES, SistemaArchivos.REAL));
                Files.delete(est);
                Files.createDirectory(est);
                Path secreto = fuera.resolve("secreto.txt");
                Files.writeString(secreto, "no tocar");
                Files.createSymbolicLink(est.resolve("FFFFFFFFFFFFFFFFFFFF.properties"), secreto);
                try (ColaDurable cola = ColaDurable.abrir(dir, LIMITES, SistemaArchivos.REAL)) {
                    igual(1, cola.recuperacion().corruptos());
                }
                igual("no tocar", Files.readString(secreto)); // se movió el enlace, no el destino
            } finally {
                try (Stream<Path> s = Files.walk(fuera)) {
                    for (Path p : s.sorted(Comparator.reverseOrder()).toList()) {
                        Files.deleteIfExists(p);
                    }
                }
            }
        }));
        prueba("F2-CON-01 cuatro sesiones concurrentes x 5 mensajes: 20 ids distintos y todos validos al reabrir", () -> enTemporal(dir -> {
            Set<String> ids = ConcurrentHashMap.newKeySet();
            try (ColaDurable cola = ColaDurable.abrir(dir, LIMITES, SistemaArchivos.REAL)) {
                con(base(), cola, s -> {
                    ExecutorService hilos = Executors.newFixedThreadPool(4);
                    List<Future<?>> f = new ArrayList<>();
                    for (int h = 0; h < 4; h++) {
                        f.add(hilos.submit(() -> {
                            try (ClientePrueba c = new ClientePrueba(s.puerto())) {
                                ids.add(idDe(enviarMensaje(c)));
                                for (int i = 0; i < 4; i++) {
                                    hastaDestinatario2(c);
                                    c.enviar("DATA");
                                    ids.add(idDe(c.enviar("Subject: " + i + "\r\n\r\ncuerpo\r\n.")));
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
            }
            igual(20, ids.size());
            try (ColaDurable cola = ColaDurable.abrir(dir, LIMITES, SistemaArchivos.REAL)) {
                igual(20, cola.recuperacion().validos());
                igual(0, cola.recuperacion().corruptos());
            }
        }));
        prueba("F2-ACK-01 el cliente cierra sin leer el 250: el mensaje queda aceptado (posible duplicado, no perdida)", () -> enTemporal(dir -> {
            try (ColaDurable cola = ColaDurable.abrir(dir, LIMITES, SistemaArchivos.REAL)) {
                con(base(), cola, s -> {
                    try (ClientePrueba c = new ClientePrueba(s.puerto())) {
                        hastaDestinatario(c);
                        c.enviar("DATA");
                        c.bruto("Subject: ack\r\n\r\nperdido\r\n.\r\n"); // se cierra sin leer la respuesta
                    }
                    for (int i = 0; i < 100 && cola.aceptados() == 0; i++) {
                        Thread.sleep(20);
                    }
                });
                igual(1, cola.aceptados());
            }
        }));
        prueba("F2-PRO-01 proceso real terminado a la fuerza tras el 250 (sin shutdown hook): el mensaje sobrevive", () -> enTemporal(dir -> {
            Process p = lanzarServidor(dir);
            try {
                int puerto = puertoDe(p);
                String id;
                try (ClientePrueba c = new ClientePrueba(puerto)) {
                    id = idDe(enviarMensaje(c));
                }
                p.destroyForcibly(); // SIGKILL en Linux, TerminateProcess en Windows: no ejecuta hooks
                verdadero(p.waitFor(10, TimeUnit.SECONDS), "el proceso debia terminar");
                try (ColaDurable cola = ColaDurable.abrir(dir, LIMITES, SistemaArchivos.REAL)) {
                    igual(1, cola.recuperacion().validos());
                    igual(CONTENIDO, Files.readString(dir.resolve("mensajes").resolve(id + ".eml"), StandardCharsets.US_ASCII));
                }
            } finally {
                p.destroyForcibly();
            }
        }));
        prueba("F2-REG-01 regresion F1: sin --directorio-cola todo DATA valido sigue en 451 y nada se guarda", () -> con(base(),
                Aceptacion.SIN_PERSISTENCIA_F1, s -> {
            try (ClientePrueba c = new ClientePrueba(s.puerto())) {
                igual(Aceptacion.RESPUESTA_F1, enviarMensaje(c));
            }
        }));
        prueba("F2-REG-02 una aceptacion que confirma con 4xx no se trata como aceptada", () -> con(base(),
                confirmaCon(() -> new Aceptacion.Respuesta("451 4.7.1 diferido", null)), s -> {
            try (ClientePrueba c = new ClientePrueba(s.puerto())) {
                igual("451 4.7.1 diferido", enviarMensaje(c));
            }
        }));
    }

    /** Tras un DATA ya respondido: nueva transacción en la misma sesión. */
    static void hastaDestinatario2(ClientePrueba c) throws IOException {
        igual("250 2.1.0 OK", c.enviar("MAIL FROM:<remitente@origen.test>"));
        igual("250 2.1.5 OK", c.enviar("RCPT TO:<buzon@lab.invalid>"));
    }

    /** Lanza el JAR... en realidad las clases compiladas, en otra JVM, con la cola en {@code dir} y puerto efímero. */
    static Process lanzarServidor(Path dir) throws Exception {
        String clases = Path.of(ColaDurable.class.getProtectionDomain().getCodeSource().getLocation().toURI()).toString();
        String java = Path.of(System.getProperty("java.home"), "bin", "java").toString();
        ProcessBuilder pb = new ProcessBuilder(java, "-cp", clases, "com.incidesec.smtp.arranque.Principal", "--puerto=0",
                "--max-octetos-mensaje=2048", "--min-libre-octetos=0", "--directorio-cola=" + dir);
        pb.redirectErrorStream(true);
        pb.redirectInput(ProcessBuilder.Redirect.from(new File(System.getProperty("os.name").startsWith("Windows") ? "NUL" : "/dev/null")));
        return pb.start();
    }

    /** Lee la salida del proceso hasta la línea «escuchando en …:puerto». */
    static int puertoDe(Process p) throws Exception {
        BufferedReader r = new BufferedReader(new InputStreamReader(p.getInputStream(), StandardCharsets.UTF_8));
        Pattern escucha = Pattern.compile(".*escuchando en .*:([0-9]{1,5})$");
        long hasta = System.nanoTime() + TimeUnit.SECONDS.toNanos(15);
        for (String l; System.nanoTime() < hasta && (l = r.readLine()) != null; ) {
            Matcher m = escucha.matcher(l);
            if (m.matches()) {
                Thread lector = new Thread(() -> {
                    try {
                        while (r.readLine() != null) {
                            // se vacía la salida para que el proceso no se bloquee
                        }
                    } catch (IOException e) {
                        // el proceso terminó
                    }
                });
                lector.setDaemon(true);
                lector.start();
                return Integer.parseInt(m.group(1));
            }
        }
        throw new AssertionError("el servidor no anuncio su puerto");
    }
}
