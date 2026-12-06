package com.incidesec.smtp;

import static com.incidesec.smtp.PruebasCola.enTemporal;
import static com.incidesec.smtp.PruebasCola.idDe;
import static com.incidesec.smtp.PruebasPoliticas.CABECERAS_OK;
import static com.incidesec.smtp.PruebasPoliticas.adjunto;
import static com.incidesec.smtp.PruebasPoliticas.enviar;
import static com.incidesec.smtp.PruebasPoliticas.multipart;
import static com.incidesec.smtp.PruebasSmtp.igual;
import static com.incidesec.smtp.PruebasSmtp.lanza;
import static com.incidesec.smtp.PruebasSmtp.prueba;
import static com.incidesec.smtp.PruebasSmtp.verdadero;

import com.incidesec.smtp.analisis.AnalizadorMensaje;
import com.incidesec.smtp.arranque.Opciones;
import com.incidesec.smtp.cola.ColaDurable;
import com.incidesec.smtp.cola.EstadoMensaje;
import com.incidesec.smtp.cola.Metadatos;
import com.incidesec.smtp.cola.SistemaArchivos;
import com.incidesec.smtp.integracion.ClienteIncideSec;
import com.incidesec.smtp.integracion.ClienteIncideSec.Ambito;
import com.incidesec.smtp.integracion.Integracion;
import com.incidesec.smtp.integracion.Json;
import com.incidesec.smtp.integracion.Ordenes;
import com.incidesec.smtp.integracion.Outbox;
import com.incidesec.smtp.integracion.PoliticasRemotas;
import com.incidesec.smtp.politicas.ClasificadorPoliticas;
import com.incidesec.smtp.politicas.Politica;
import com.sun.net.httpserver.HttpServer;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Function;

/**
 * Pruebas de F5: JSON, cliente HTTP, outbox, políticas remotas, órdenes y contenido bajo demanda. El «backend» es un
 * servidor HTTP SIMULADO del JDK en 127.0.0.1 (no es IncideSec real): estas pruebas no demuestran integración extremo a
 * extremo con el backend Spring Boot, que queda para la validación con {@code Incidesec_test} (doc 21).
 */
final class PruebasF5 {

    private PruebasF5() {
    }

    static final String CLAVE = "isc_ABCDEFGHIJKLMNOP." + "a".repeat(43);
    private static final ColaDurable.Limites LIMITES = new ColaDurable.Limites(100, 10L * 1024 * 1024, 0, 64 * 1024);

    /** Petición recibida por el backend simulado. */
    record Peticion(String metodo, String ruta, String clave, String cuerpo) {
    }

    /** Backend simulado: ruta → respuesta (estado y JSON). Registra todas las peticiones. */
    static final class Simulado implements AutoCloseable {
        final HttpServer http;
        final List<Peticion> peticiones = new CopyOnWriteArrayList<>();
        final Map<String, Function<Peticion, Object[]>> rutas = new ConcurrentHashMap<>();

        Simulado() throws IOException {
            http = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
            http.createContext("/", ex -> {
                String cuerpo = new String(ex.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
                Peticion p = new Peticion(ex.getRequestMethod(), ex.getRequestURI().getPath(),
                        ex.getRequestHeaders().getFirst("X-Incidesec-Api-Key"), cuerpo);
                peticiones.add(p);
                Function<Peticion, Object[]> f = rutas.getOrDefault(ex.getRequestMethod() + " " + p.ruta(), x -> new Object[] {404, Map.of()});
                Object[] r = f.apply(p);
                byte[] b = r[1] instanceof String s ? s.getBytes(StandardCharsets.UTF_8) : Json.escribir(r[1]).getBytes(StandardCharsets.UTF_8);
                ex.getResponseHeaders().add("Content-Type", "application/json");
                if (r.length > 2) {
                    ex.getResponseHeaders().add((String) r[2], (String) r[3]);
                }
                ex.sendResponseHeaders((int) r[0], b.length == 0 ? -1 : b.length);
                try (OutputStream o = ex.getResponseBody()) {
                    o.write(b);
                }
            });
            http.start();
        }

        URI base() {
            return URI.create("http://127.0.0.1:" + http.getAddress().getPort() + "/api/ingesta/correo");
        }

        ClienteIncideSec cliente() {
            return new ClienteIncideSec(base(), Map.of(Ambito.INGESTA, CLAVE, Ambito.POLITICAS, CLAVE, Ambito.ORDENES, CLAVE),
                    Map.of(), Duration.ofSeconds(3));
        }

        List<Peticion> de(String metodo, String ruta) {
            return peticiones.stream().filter(p -> p.metodo().equals(metodo) && p.ruta().equals(ruta)).toList();
        }

        @Override
        public void close() {
            http.stop(0);
        }
    }

    static String sha256(String s) throws Exception {
        return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(s.getBytes(StandardCharsets.UTF_8)));
    }

    static final String POL_ID = "11111111-2222-3333-4444-555555555555";
    static final String DES_ID = "aaaaaaaa-bbbb-cccc-dddd-eeeeeeeeeeee";

    static String config(String accion, boolean activa, String condiciones) {
        return "{\"accion\":\"" + accion + "\",\"activa\":" + activa + ",\"codigo\":\"retener-lab\",\"condiciones\":" + condiciones
                + ",\"politicaId\":\"" + POL_ID + "\",\"prioridad\":10,\"version\":2}";
    }

    static Map<String, Object> despliegue(String id, String tipo, String config) throws Exception {
        return Map.of("id", id, "tipo", tipo, "politicaId", POL_ID, "config", config, "hash", sha256(config));
    }

    static ColaDurable colaCon(Path dir, PoliticasRemotas remotas) throws IOException {
        return ColaDurable.abrir(dir, LIMITES, SistemaArchivos.REAL,
                new ClasificadorPoliticas(remotas::actual, "INCIDESEC", AnalizadorMensaje::analizar));
    }

    @SuppressWarnings("unchecked")
    static List<Map<String, Object>> eventosDe(Peticion p) {
        return (List<Map<String, Object>>) ((Map<String, Object>) Json.leer(p.cuerpo())).get("eventos");
    }

    static void registrar() {
        prueba("F5-JSON-01 JSON estricto: ida y vuelta, claves repetidas, sobrante, control, anidamiento y numeros", () -> {
            Object v = Json.leer("{\"a\":[1,2.5,-3e2,true,null,\"x\\n\\u00e9\"],\"b\":{}}");
            igual("{\"a\":[1,2.5,-300,true,null,\"x\\né\"],\"b\":{}}", Json.escribir(v));
            for (String malo : List.of("{\"a\":1,\"a\":2}", "{} x", "\"a\u0001\"", "[".repeat(40) + "]".repeat(40), "01", "+1",
                    "{\"a\":}", "\"\\q\"", "")) {
                lanza(IllegalArgumentException.class, () -> Json.leer(malo));
            }
            igual("{\"k\":\"\\\"\\\\\\u0007\"}", Json.escribir(Map.of("k", "\"\\\u0007")));
        });
        prueba("F5-CLI-01 destino: HTTPS, o HTTP solo a loopback literal; sin usuario ni consulta; clave con forma valida", () -> {
            igual("https://incidesec.example/api/ingesta/correo",
                    ClienteIncideSec.validarBase(URI.create("https://incidesec.example/api/ingesta/correo/")).toString());
            igual("http://127.0.0.1:8080/api/ingesta/correo",
                    ClienteIncideSec.validarBase(URI.create("http://127.0.0.1:8080/api/ingesta/correo")).toString());
            for (String malo : List.of("http://localhost:8080/x", "http://incidesec.example/x", "ftp://127.0.0.1/x",
                    "https://u:p@incidesec.example/x", "https://incidesec.example/x?a=1", "http://10.0.0.1/x")) {
                lanza(IllegalArgumentException.class, () -> ClienteIncideSec.validarBase(URI.create(malo)));
            }
            IllegalArgumentException e = lanza(IllegalArgumentException.class, () -> new ClienteIncideSec(
                    URI.create("https://incidesec.example/x"), Map.of(Ambito.INGESTA, "secreto-no-valido"), Map.of(), Duration.ofSeconds(1)));
            verdadero(!e.getMessage().contains("secreto-no-valido"), "el mensaje de error no contiene la clave");
            igual(Map.of(Ambito.ORDENES, CLAVE), ClienteIncideSec.clavesDelEntorno(Map.of("INCIDESEC_SMTP_CLAVE_ORDENES", CLAVE)));
            lanza(IllegalArgumentException.class, () -> ClienteIncideSec.accesoDelEntorno(Map.of("INCIDESEC_CF_ACCESS_CLIENT_ID", "x")));
        });
        prueba("F5-CLI-02 sin redirecciones, respuesta acotada y tiempo de espera; la clave viaja solo en su cabecera", () -> {
            try (Simulado s = new Simulado()) {
                s.rutas.put("GET /api/ingesta/correo/ordenes", p -> new Object[] {302, Map.of(), "Location", "http://127.0.0.1:1/robo"});
                ClienteIncideSec c = s.cliente();
                igual(302, c.get("/ordenes", Ambito.ORDENES).estado());
                igual(1, s.peticiones.size());
                igual(CLAVE, s.peticiones.get(0).clave());
                s.rutas.put("GET /api/ingesta/correo/politicas", p -> new Object[] {200, "\"" + "x".repeat(1024 * 1024 + 10) + "\""});
                lanza(IOException.class, () -> c.get("/politicas", Ambito.POLITICAS));
                s.rutas.put("GET /api/ingesta/correo/ordenes/contenido", p -> {
                    try {
                        Thread.sleep(4000);
                    } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                    }
                    return new Object[] {200, Map.of()};
                });
                lanza(IOException.class, () -> c.get("/ordenes/contenido", Ambito.ORDENES)); // HttpTimeoutException
                lanza(IllegalArgumentException.class, () -> c.get("/../admin", Ambito.ORDENES));
            }
        });
        prueba("F5-POL-SYNC cache vacia: no sincronizada hasta confirmarlo; con politicas en cache: sincronizada", () -> enTemporal(dir -> {
            PoliticasRemotas vacia = new PoliticasRemotas(Files.createDirectories(dir.resolve("a")), SistemaArchivos.REAL);
            igual(false, vacia.sincronizada());
            vacia.marcarSincronizada();
            igual(true, vacia.sincronizada());
            Path b = Files.createDirectories(dir.resolve("b"));
            PoliticasRemotas p1 = new PoliticasRemotas(b, SistemaArchivos.REAL);
            String cfg = config("RETENER", true, "{\"remitentes\":[\"x@y.test\"]}");
            p1.tratar(despliegue("00000000-0000-0000-0000-0000000000a1", "PUBLICAR", cfg));
            igual(true, new PoliticasRemotas(b, SistemaArchivos.REAL).sincronizada()); // reinicio con cache: ya sincronizada
        }));
        prueba("F5-OUT-01 aceptado: un evento FILTRADO por destinatario, sin campos de Rspamd; confirmado no se reenvia", () -> enTemporal(dir -> {
            PoliticasRemotas remotas = new PoliticasRemotas(Files.createDirectories(dir), SistemaArchivos.REAL);
            try (ColaDurable cola = colaCon(dir, remotas); Simulado s = new Simulado()) {
                Outbox outbox = new Outbox(cola, "test");
                String id = idDe(enviar(cola, "remitente@origen.test",
                        multipart("b1", "Content-Type: text/plain\r\n\r\nhola", adjunto("informe.pdf", new byte[] {1, 2}))));
                List<Outbox.Pendiente> p = outbox.pendientes(100);
                igual(1, p.size());
                Map<String, Object> e = p.get(0).eventos().get(0);
                igual(id, e.get("smtpQueueId"));
                igual("FILTRADO", e.get("fase"));
                igual("ENTREGAR", e.get("accionSmtp"));
                igual(250, e.get("codigoRespuestaSmtp"));
                igual("PENDIENTE", e.get("estadoRelay"));
                igual("buzon@lab.invalid", e.get("destinatario"));
                for (String rspamd : List.of("accionRspamd", "puntuacionRspamd", "simbolosRspamd")) {
                    verdadero(!e.containsKey(rspamd), "no se rellena " + rspamd);
                }
                String motivo = (String) e.get("motivoTecnico");
                verdadero(motivo.startsWith("motor=incidesec-smtp/test; procedencia=analisis propio ISC (no Rspamd)"), motivo);
                verdadero(motivo.contains("politica.origen=INCIDESEC"), motivo);
                igual(1, ((List<?>) e.get("adjuntos")).size());
                s.rutas.put("POST /api/ingesta/correo", x -> new Object[] {200, Map.of("estado", "COMPLETADA",
                        "resultados", List.of(Map.of("indice", 0, "resultado", "REGISTRADA")))});
                new Integracion(s.cliente(), cola, outbox, null, null, null, 1000).ciclo();
                igual(1, s.de("POST", "/api/ingesta/correo").size());
                igual(0, outbox.pendientes(100).size());
                igual(1, eventosDe(s.de("POST", "/api/ingesta/correo").get(0)).size());
            }
            try (ColaDurable cola = ColaDurable.abrir(dir, LIMITES, SistemaArchivos.REAL)) { // reinicio
                igual(0, new Outbox(cola, "test").pendientes(100).size());
            }
        }));
        prueba("F5-OUT-02 backend caido: nada se marca, la recepcion sigue; al volver se envia con la misma idempotencia", () -> enTemporal(dir -> {
            PoliticasRemotas remotas = new PoliticasRemotas(Files.createDirectories(dir), SistemaArchivos.REAL);
            try (ColaDurable cola = colaCon(dir, remotas); Simulado s = new Simulado()) {
                Outbox outbox = new Outbox(cola, "test");
                s.rutas.put("POST /api/ingesta/correo", x -> new Object[] {503, Map.of("codigo", "COLECTOR_NO_DISPONIBLE")});
                idDe(enviar(cola, "remitente@origen.test", CABECERAS_OK + "\r\nuno\r\n"));
                Integracion i = new Integracion(s.cliente(), cola, outbox, null, null, null, 1000);
                i.ciclo();
                igual(1, outbox.pendientes(100).size());
                idDe(enviar(cola, "remitente@origen.test", CABECERAS_OK + "\r\ndos\r\n")); // la recepcion no depende del backend
                i.ciclo(); // en espera (backoff): no se vuelve a llamar enseguida
                igual(1, s.de("POST", "/api/ingesta/correo").size());
                s.rutas.put("POST /api/ingesta/correo", x -> new Object[] {200, Map.of("resultados", List.of())});
                new Integracion(s.cliente(), cola, outbox, null, null, null, 1000).ciclo();
                igual(0, outbox.pendientes(100).size());
                igual(2, eventosDe(s.de("POST", "/api/ingesta/correo").get(1)).size());
            }
        }));
        prueba("F5-OUT-03 RECHAZADA o 400 aislado: la unidad se descarta (no bucle); 400 en lote se parte por unidad", () -> enTemporal(dir -> {
            PoliticasRemotas remotas = new PoliticasRemotas(Files.createDirectories(dir), SistemaArchivos.REAL);
            try (ColaDurable cola = colaCon(dir, remotas); Simulado s = new Simulado()) {
                Outbox outbox = new Outbox(cola, "test");
                idDe(enviar(cola, "remitente@origen.test", CABECERAS_OK + "\r\nuno\r\n"));
                idDe(enviar(cola, "remitente@origen.test", CABECERAS_OK + "\r\ndos\r\n"));
                s.rutas.put("POST /api/ingesta/correo", x -> eventosDe(x).size() > 1 ? new Object[] {400, Map.of()}
                        : new Object[] {200, Map.of("resultados", List.of(Map.of("indice", 0, "resultado", "RECHAZADA", "motivo", "CONFLICTO_IDENTIDAD")))});
                new Integracion(s.cliente(), cola, outbox, null, null, null, 1000).ciclo();
                igual(3, s.de("POST", "/api/ingesta/correo").size()); // lote + una por unidad
                igual(0, outbox.pendientes(100).size());
                igual(2, PruebasCola.nombres(dir.resolve("outbox").resolve("descartados")).size());
            }
        }));
        prueba("F5-OUT-04 RECHAZAR por politica: evento durable de rechazo 550 sin cola y sin contenido guardado", () -> enTemporal(dir -> {
            PoliticasRemotas remotas = new PoliticasRemotas(Files.createDirectories(dir), SistemaArchivos.REAL);
            remotas.tratar(despliegue(DES_ID, "PUBLICAR", config("RECHAZAR", true, "{\"remitentes\":[\"@spam.test\"]}")));
            try (ColaDurable cola = colaCon(dir, remotas)) {
                Outbox outbox = new Outbox(cola, "test");
                cola.observarRechazos(outbox);
                igual(ClasificadorPoliticas.RECHAZO, enviar(cola, "malo@spam.test", CABECERAS_OK + "\r\nx\r\n"));
                igual(0, cola.aceptados());
                List<Outbox.Pendiente> p = outbox.pendientes(100);
                igual(1, p.size());
                Map<String, Object> e = p.get(0).eventos().get(0);
                igual("RECHAZAR", e.get("accionSmtp"));
                igual(550, e.get("codigoRespuestaSmtp"));
                igual("NO_APLICA", e.get("estadoRelay"));
                verdadero(!e.containsKey("smtpQueueId") && ((String) e.get("smtpSesionId")).matches("c[0-9]+-[0-9A-Z]{20}"), "id de rechazo");
                outbox.confirmar(p.get(0));
                igual(0, outbox.pendientes(100).size());
            }
        }));
        prueba("F5-POL-VER HM-10: la version del conjunto cambia con cada politica (suma) y el hash identifica el conjunto exacto", () -> enTemporal(dir -> {
            PoliticasRemotas r = new PoliticasRemotas(dir, SistemaArchivos.REAL);
            String idB = "22222222-2222-3333-4444-555555555555";
            String a = config("RETENER", true, "{\"remitentes\":[\"@a.test\"]}"); // version 2
            String b = config("RETENER", true, "{\"remitentes\":[\"@b.test\"]}").replace(POL_ID, idB).replace("retener-lab", "retener-b").replace("\"version\":2", "\"version\":3");
            igual("CONFIRMADO", r.tratar(despliegue(DES_ID, "PUBLICAR", a)).estado());
            igual(2, r.actual().version());
            String huellaA = r.actual().huella();
            igual("CONFIRMADO", r.tratar(Map.of("id", "bbbbbbbb-bbbb-cccc-dddd-eeeeeeeeeeee", "tipo", "PUBLICAR", "politicaId", idB, "config", b, "hash", sha256(b))).estado());
            igual(5, r.actual().version()); // 2 + 3
            verdadero(!huellaA.equals(r.actual().huella()), "otro conjunto, otro hash");
            String a4 = a.replace("\"version\":2", "\"version\":4"); // la politica A se edita y publica de nuevo
            igual("CONFIRMADO", r.tratar(despliegue("cccccccc-bbbb-cccc-dddd-eeeeeeeeeeee", "PUBLICAR", a4)).estado());
            igual(7, r.actual().version()); // 4 + 3
            String bOff = b.replace("\"activa\":true", "\"activa\":false");
            igual("CONFIRMADO", r.tratar(Map.of("id", "dddddddd-bbbb-cccc-dddd-eeeeeeeeeeee", "tipo", "DESACTIVAR", "politicaId", idB, "config", bOff, "hash", sha256(bOff))).estado());
            igual(4, r.actual().version()); // solo A (version 4)
            igual(4, new PoliticasRemotas(dir, SistemaArchivos.REAL).actual().version()); // sobrevive al reinicio
        }));
        prueba("F5-POL-01 PUBLICAR valido: traduce ISC_* a indicadores, persiste, confirma y sobrevive a un reinicio", () -> enTemporal(dir -> {
            PoliticasRemotas r = new PoliticasRemotas(dir, SistemaArchivos.REAL);
            String cfg = config("RETENER", true, "{\"simbolos\":[\"ISC_URL_IP\"],\"dominiosDestino\":[\"lab.invalid\"]}");
            PoliticasRemotas.Resultado res = r.tratar(despliegue(DES_ID, "PUBLICAR", cfg));
            igual("CONFIRMADO", res.estado());
            igual(sha256(cfg), res.hashAplicado());
            igual(1, r.actual().reglas().size());
            igual(List.of("ISC_URL_IP"), r.actual().reglas().get(0).listas().get("indicadores"));
            PoliticasRemotas otra = new PoliticasRemotas(dir, SistemaArchivos.REAL);
            igual(r.actual().huella(), otra.actual().huella());
            igual(res, otra.tratar(despliegue(DES_ID, "PUBLICAR", "{}"))); // ya tratado: mismo resultado, no se reaplica
        }));
        prueba("F5-POL-02 no evaluables y huella: simbolos Rspamd, puntuacionMinima, spf, hash; la vigente no cambia", () -> enTemporal(dir -> {
            PoliticasRemotas r = new PoliticasRemotas(dir, SistemaArchivos.REAL);
            r.tratar(despliegue(DES_ID, "PUBLICAR", config("RETENER", true, "{\"dominiosDestino\":[\"lab.invalid\"]}")));
            String antes = r.actual().huella();
            String[][] casos = {{"{\"simbolos\":[\"BAYES_SPAM\"]}", "CONDICION_NO_EVALUABLE:simbolos"},
                    {"{\"puntuacionMinima\":5}", "CONDICION_NO_EVALUABLE:puntuacionMinima"},
                    {"{\"spf\":[\"FAIL\"]}", "CONDICION_NO_EVALUABLE:spf"}, {"{\"desconocida\":[\"x\"]}", "CONFIG_INVALIDA"}};
            int n = 0;
            for (String[] c : casos) {
                String id = "aaaaaaaa-bbbb-cccc-dddd-00000000000" + n++;
                igual(c[1], r.tratar(despliegue(id, "PUBLICAR", config("RECHAZAR", true, c[0]))).error());
            }
            Map<String, Object> malHash = new java.util.HashMap<>(despliegue("aaaaaaaa-bbbb-cccc-dddd-000000000009", "PUBLICAR",
                    config("RECHAZAR", true, "{\"remitentes\":[\"@x.test\"]}")));
            malHash.put("hash", "0".repeat(64));
            igual("HASH_NO_COINCIDE", r.tratar(malHash).error());
            igual(antes, r.actual().huella());
        }));
        prueba("F5-POL-03 DESACTIVAR retira la regla; cache manipulada impide arrancar", () -> enTemporal(dir -> {
            PoliticasRemotas r = new PoliticasRemotas(dir, SistemaArchivos.REAL);
            r.tratar(despliegue(DES_ID, "PUBLICAR", config("RETENER", true, "{\"dominiosDestino\":[\"lab.invalid\"]}")));
            igual("CONFIRMADO", r.tratar(despliegue("aaaaaaaa-bbbb-cccc-dddd-ffffffffffff", "DESACTIVAR",
                    config("RETENER", false, "{\"dominiosDestino\":[\"lab.invalid\"]}"))).estado());
            igual(0, r.actual().reglas().size());
            Files.writeString(dir.resolve("politicas-incidesec").resolve(POL_ID + ".json"), "{no es json");
            lanza(IOException.class, () -> new PoliticasRemotas(dir, SistemaArchivos.REAL));
        }));
        prueba("F5-POL-04 integracion: GET despliegues, POST resultado CONFIRMADO y el mensaje siguiente usa la nueva", () -> enTemporal(dir -> {
            PoliticasRemotas remotas = new PoliticasRemotas(Files.createDirectories(dir), SistemaArchivos.REAL);
            try (ColaDurable cola = colaCon(dir, remotas); Simulado s = new Simulado()) {
                String cfg = config("RETENER", true, "{\"dominiosDestino\":[\"lab.invalid\"]}");
                Map<String, Object> d = despliegue(DES_ID, "PUBLICAR", cfg);
                s.rutas.put("GET /api/ingesta/correo/politicas", x -> new Object[] {200, Map.of("despliegues", List.of(d))});
                s.rutas.put("POST /api/ingesta/correo/politicas/" + DES_ID + "/resultado", x -> new Object[] {200, Map.of("estado", "CONFIRMADO")});
                new Integracion(s.cliente(), cola, new Outbox(cola, "t"), remotas, null, null, 1000).ciclo();
                Map<?, ?> enviado = (Map<?, ?>) Json.leer(s.de("POST", "/api/ingesta/correo/politicas/" + DES_ID + "/resultado").get(0).cuerpo());
                igual("CONFIRMADO", enviado.get("estado"));
                igual(sha256(cfg), enviado.get("hashAplicado"));
                String id = idDe(enviar(cola, "remitente@origen.test", CABECERAS_OK + "\r\nx\r\n"));
                igual(EstadoMensaje.RETENIDO, cola.leer(id).orElseThrow().estado());
                igual("retener-lab", cola.leer(id).orElseThrow().atributos().get("decision.regla"));
            }
        }));
        prueba("F5-ORD-01 LIBERAR y RETENER: estado real, idempotencia, otro mensaje, inexistente y orden invalida", () -> enTemporal(dir -> {
            PoliticasRemotas remotas = new PoliticasRemotas(Files.createDirectories(dir), SistemaArchivos.REAL);
            remotas.tratar(despliegue(DES_ID, "PUBLICAR", config("RETENER", true, "{\"remitentes\":[\"@retener.test\"]}")));
            try (ColaDurable cola = colaCon(dir, remotas)) {
                Ordenes o = new Ordenes(cola);
                String ret = idDe(enviar(cola, "a@retener.test", CABECERAS_OK + "\r\nx\r\n"));
                String pen = idDe(enviar(cola, "a@origen.test", CABECERAS_OK + "\r\ny\r\n"));
                String o1 = "00000000-0000-0000-0000-000000000001";
                igual("EJECUTADA LIBERADA", texto(o.tratar(orden(o1, "LIBERAR", ret, "buzon@lab.invalid"))));
                igual(EstadoMensaje.LIBERADO, cola.leer(ret).orElseThrow().estado());
                igual(o1, cola.leer(ret).orElseThrow().atributos().get("orden.liberar.id"));
                igual("EJECUTADA LIBERADA", texto(o.tratar(orden(o1, "LIBERAR", ret, "buzon@lab.invalid")))); // repetida
                igual("FALLIDA NO_EN_HOLD", texto(o.tratar(orden("00000000-0000-0000-0000-000000000002", "LIBERAR", pen, ""))));
                igual("FALLIDA NO_EN_COLA", texto(o.tratar(orden("00000000-0000-0000-0000-000000000003", "LIBERAR", "AAAAAAAAAAAAAAAAAAAA", ""))));
                igual("FALLIDA MENSAJE_DISTINTO", texto(o.tratar(orden("00000000-0000-0000-0000-000000000004", "RETENER", pen, "otro@lab.invalid"))));
                igual("FALLIDA ORDEN_INVALIDA", texto(o.tratar(orden("00000000-0000-0000-0000-000000000005", "BORRAR", pen, ""))));
                igual(java.util.Optional.empty(), o.tratar(orden("no-es-uuid", "LIBERAR", ret, "")));
                igual("EJECUTADA RETENIDA", texto(o.tratar(orden("00000000-0000-0000-0000-000000000006", "RETENER", pen, ""))));
                igual(EstadoMensaje.RETENIDO, cola.leer(pen).orElseThrow().estado());
                igual("FALLIDA YA_EN_HOLD", texto(o.tratar(orden("00000000-0000-0000-0000-000000000007", "RETENER", pen, ""))));
                // Caída simulada entre el cambio de estado y el registro del resultado: se reconoce como ya ejecutada.
                String o8 = "00000000-0000-0000-0000-000000000008";
                cola.cambiarEstado(pen, java.util.Set.of(EstadoMensaje.RETENIDO), EstadoMensaje.LIBERADO, Map.of("orden.liberar.id", o8));
                igual("EJECUTADA LIBERADA", texto(o.tratar(orden(o8, "LIBERAR", pen, ""))));
            }
        }));
        prueba("F5-ORD-02 integracion: GET ordenes, POST resultado; 409 no repite y la orden no se reejecuta", () -> enTemporal(dir -> {
            PoliticasRemotas remotas = new PoliticasRemotas(Files.createDirectories(dir), SistemaArchivos.REAL);
            remotas.tratar(despliegue(DES_ID, "PUBLICAR", config("RETENER", true, "{\"dominiosDestino\":[\"lab.invalid\"]}")));
            try (ColaDurable cola = colaCon(dir, remotas); Simulado s = new Simulado()) {
                String id = idDe(enviar(cola, "a@origen.test", CABECERAS_OK + "\r\nx\r\n"));
                String oid = "00000000-0000-0000-0000-0000000000aa";
                s.rutas.put("GET /api/ingesta/correo/ordenes", x -> new Object[] {200, Map.of("ordenes",
                        List.of(Map.of("id", oid, "tipo", "LIBERAR", "smtpQueueId", id, "destinatario", "buzon@lab.invalid")))});
                s.rutas.put("POST /api/ingesta/correo/ordenes/" + oid + "/resultado", x -> new Object[] {409, Map.of("codigo", "ORDEN_CERRADA")});
                s.rutas.put("GET /api/ingesta/correo/ordenes/contenido", x -> new Object[] {200, Map.of("solicitudes", List.of())});
                Integracion i = new Integracion(s.cliente(), cola, new Outbox(cola, "t"), null, new Ordenes(cola), null, 1000);
                i.ciclo();
                i.ciclo();
                igual(EstadoMensaje.LIBERADO, cola.leer(id).orElseThrow().estado());
                Map<?, ?> r = (Map<?, ?>) Json.leer(s.de("POST", "/api/ingesta/correo/ordenes/" + oid + "/resultado").get(0).cuerpo());
                igual("EJECUTADA", r.get("estado"));
                igual("LIBERADA", r.get("codigo"));
            }
        }));
        prueba("F5-CON-01 contenido bajo demanda: lista blanca de cabeceras, texto, html, urls, adjuntos; errores", () -> enTemporal(dir -> {
            PoliticasRemotas remotas = new PoliticasRemotas(Files.createDirectories(dir), SistemaArchivos.REAL);
            try (ColaDurable cola = colaCon(dir, remotas)) {
                String alt = "Content-Type: multipart/alternative; boundary=b2\r\n\r\n--b2\r\nContent-Type: text/plain\r\n\r\n"
                        + "ver https://banco.example/login\r\n--b2\r\nContent-Type: text/html\r\n\r\n<p>hola</p>\r\n--b2--";
                String id = idDe(enviar(cola, "a@origen.test", "Received: from x\r\n" + multipart("b1", alt, adjunto("informe.pdf", new byte[] {1, 2, 3}))));
                Integracion i = new Integracion(null, cola, null, null, null, null, 1000);
                Map<String, Object> r = i.contenidoDe(Map.of("id", "x", "smtpQueueId", id, "destinatario", "BUZON@lab.invalid"));
                igual("LISTO", r.get("estado"));
                @SuppressWarnings("unchecked")
                Map<String, Object> c = (Map<String, Object>) r.get("contenido");
                verdadero(!((Map<?, ?>) c.get("cabeceras")).containsKey("received"), "Received no esta en la lista blanca");
                igual("prueba", ((Map<?, ?>) c.get("cabeceras")).get("subject"));
                verdadero(((String) c.get("texto")).contains("ver https://banco.example/login"), "texto");
                igual("<p>hola</p>", ((String) c.get("html")).strip());
                igual(List.of("https://banco.example/login"), c.get("urls"));
                igual(1, ((List<?>) c.get("adjuntos")).size());
                igual("COLA_NO_ENCONTRADA", i.contenidoDe(Map.of("smtpQueueId", "AAAAAAAAAAAAAAAAAAAA")).get("codigo"));
                igual("MENSAJE_DISTINTO", i.contenidoDe(Map.of("smtpQueueId", id, "destinatario", "otro@lab.invalid")).get("codigo"));
                Path f = cola.contenido(id);
                byte[] b = Files.readAllBytes(f);
                b[b.length - 3] ^= 1; // mismo tamaño, otro contenido
                Files.write(f, b);
                igual("INTEGRIDAD_FALLIDA", i.contenidoDe(Map.of("smtpQueueId", id)).get("codigo"));
            }
        }));
        prueba("F5-CFG-01 opciones: separacion de argumentos, rangos, exclusiones; sin opciones nada cambia", () -> {
            Opciones o = Opciones.desdeArgumentos(List.of("--incidesec-url=http://127.0.0.1:8080/api/ingesta/correo",
                    "--integracion-intervalo-ms=2000"));
            igual(2000L, o.intervaloMs());
            lanza(IllegalArgumentException.class, () -> Opciones.desdeArgumentos(List.of("--integracion-intervalo-ms=10")));
            lanza(IllegalArgumentException.class, () -> Opciones.desdeArgumentos(List.of("--tls-obligatorio=true")));
            lanza(IllegalArgumentException.class, () -> Opciones.desdeArgumentos(List.of("--incidesec-otra=1")));
            igual(Opciones.NINGUNA, Opciones.desdeArgumentos(List.of()));
        });
        prueba("F5-COL-01 cambiarEstado: comparar y cambiar, durable, sin tocar el contenido; reinicio lo conserva", () -> enTemporal(dir -> {
            String id;
            try (ColaDurable cola = ColaDurable.abrir(dir, LIMITES, SistemaArchivos.REAL, new ClasificadorPoliticas(Politica.PREDETERMINADA))) {
                id = idDe(enviar(cola, "a@origen.test", CABECERAS_OK + "\r\nx\r\n"));
                String sha = cola.leer(id).orElseThrow().sha256();
                igual(java.util.Optional.empty(), cola.cambiarEstado(id, java.util.Set.of(EstadoMensaje.RETENIDO), EstadoMensaje.LIBERADO, Map.of()));
                Metadatos md = cola.cambiarEstado(id, java.util.Set.of(EstadoMensaje.PENDIENTE_ENTREGA), EstadoMensaje.RETENIDO,
                        Map.of("orden.retener.id", "x")).orElseThrow();
                igual(sha, md.sha256());
                lanza(IllegalArgumentException.class, () -> cola.cambiarEstado(id, java.util.Set.of(EstadoMensaje.RETENIDO),
                        EstadoMensaje.LIBERADO, Map.of("ajeno.clave", "x")));
            }
            try (ColaDurable cola = ColaDurable.abrir(dir, LIMITES, SistemaArchivos.REAL)) {
                igual(1, cola.recuperacion().validos());
                igual(EstadoMensaje.RETENIDO, cola.leer(id).orElseThrow().estado());
            }
        }));
    }

    static Map<String, Object> orden(String id, String tipo, String cola, String dest) {
        return Map.of("id", id, "tipo", tipo, "smtpQueueId", cola, "destinatario", dest);
    }

    static String texto(java.util.Optional<Ordenes.Resultado> r) {
        return r.map(x -> x.estado() + " " + x.codigo()).orElse("VACIO");
    }

    static List<String> lista(String... s) {
        return new ArrayList<>(List.of(s));
    }
}
