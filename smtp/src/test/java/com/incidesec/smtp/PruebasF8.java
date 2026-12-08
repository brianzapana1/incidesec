package com.incidesec.smtp;

import static com.incidesec.smtp.PruebasCola.enTemporal;
import static com.incidesec.smtp.PruebasPoliticas.CABECERAS_OK;
import static com.incidesec.smtp.PruebasSmtp.igual;
import static com.incidesec.smtp.PruebasSmtp.lanza;
import static com.incidesec.smtp.PruebasSmtp.prueba;
import static com.incidesec.smtp.PruebasSmtp.verdadero;

import com.incidesec.smtp.arranque.Opciones;
import com.incidesec.smtp.cola.ColaDurable;
import com.incidesec.smtp.cola.EstadoMensaje;
import com.incidesec.smtp.cola.Metadatos;
import com.incidesec.smtp.cola.SistemaArchivos;
import com.incidesec.smtp.entrega.EntregaMaildir;
import com.incidesec.smtp.integracion.Evaluaciones;
import com.incidesec.smtp.integracion.Integracion;
import com.incidesec.smtp.integracion.Json;
import com.incidesec.smtp.integracion.Ordenes;
import com.incidesec.smtp.integracion.Outbox;
import com.incidesec.smtp.politicas.ClasificadorPoliticas;

import java.nio.file.Path;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Pruebas de F8 en el servidor SMTP: evaluación preentrega obligatoria (contrato v1, doc 22). El backend aquí es el
 * SIMULADO de F5 (doble de pruebas): estas pruebas verifican el lado SMTP del contrato, NO la integración real.
 */
final class PruebasF8 {

    private PruebasF8() {
    }

    private static final ColaDurable.Limites LIMITES = new ColaDurable.Limites(100, 10L * 1024 * 1024, 0, 64 * 1024);
    static final String ENTREGAR_TODO = "formato=incidesec-smtp-politica/1\nversion=1\nreglas=1\nregla.1.codigo=e\nregla.1.prioridad=1\n"
            + "regla.1.accion=ENTREGAR\nregla.1.dominiosDestino=lab.invalid\n";
    static final String MENSAJE = CABECERAS_OK + "\r\nVisite http://banco.example/login hoy.\r\n";
    static final String V1 = "aaaaaaaa-1111-2222-3333-444444444444";
    static final String V2 = "bbbbbbbb-1111-2222-3333-444444444444";

    static ColaDurable cola(Path dir, String politica) throws Exception {
        return ColaDurable.abrir(dir.resolve("cola"), LIMITES, SistemaArchivos.REAL,
                Evaluaciones.obligatoria(new ClasificadorPoliticas(PruebasPoliticas.politica(politica))));
    }

    static Map<String, Object> veredicto(String id, Metadatos md, String veredicto, String categoria) {
        Map<String, Object> v = new LinkedHashMap<>();
        v.put("id", id);
        v.put("smtpQueueId", md.id());
        v.put("sha256", md.sha256());
        v.put("veredicto", veredicto);
        v.put("categoria", categoria);
        v.put("versionMotor", "motor-correo-v1");
        return v;
    }

    static void registrar() {
        prueba("F8-EVA-01 evaluacion obligatoria: ENTREGAR y RETENER quedan PENDIENTE_EVALUACION; no se entrega; entrada minima", () -> enTemporal(dir -> {
            try (ColaDurable c = cola(dir, ENTREGAR_TODO)) {
                String id = PruebasF6.aceptar(c, List.of("buzon@lab.invalid"), MENSAJE);
                Metadatos md = c.leer(id).orElseThrow();
                igual(EstadoMensaje.PENDIENTE_EVALUACION, md.estado());
                igual("ENTREGAR", md.atributos().get("decision.accion"));
                EntregaMaildir m = PruebasF6.maildir(c, dir, PruebasF6.BUZONES, new AtomicReference<>(Instant.now()));
                m.ejecutar();
                igual(List.of(), PruebasF6.en(dir, "buzon@lab.invalid", "new"));
                Evaluaciones ev = new Evaluaciones(c);
                igual(List.of(id), ev.pendientesDeEnvio(10));
                Map<String, Object> e = ev.entrada(id).orElseThrow();
                igual(md.sha256(), e.get("sha256"));
                igual("prueba", e.get("asunto"));
                igual("ENTREGAR", e.get("accionPolitica"));
                verdadero(((List<?>) e.get("urls")).contains("http://banco.example/login"), "URL como texto");
                verdadero(((String) e.get("texto")).contains("Visite"), "texto plano");
                ev.enviada(id, "REGISTRADA");
                igual(List.of(), ev.pendientesDeEnvio(10));
            }
            try (ColaDurable c = ColaDurable.abrir(dir.resolve("cola2"), LIMITES, SistemaArchivos.REAL,
                    Evaluaciones.obligatoria(new ClasificadorPoliticas(PruebasPoliticas.politica(PruebasF6.RETENER_TODO))))) {
                String id = PruebasF6.aceptar(c, List.of("buzon@lab.invalid"), MENSAJE);
                igual(EstadoMensaje.PENDIENTE_EVALUACION, c.leer(id).orElseThrow().estado());
            }
        }));
        prueba("F8-EVA-02 veredictos: transiciones, idempotencia, hash distinto, incoherentes y ya decididos", () -> enTemporal(dir -> {
            try (ColaDurable c = cola(dir, ENTREGAR_TODO)) {
                Evaluaciones ev = new Evaluaciones(c);
                String a = PruebasF6.aceptar(c, List.of("buzon@lab.invalid"), MENSAJE);
                Metadatos ma = c.leer(a).orElseThrow();
                Map<String, Object> malo = veredicto(V1, ma, "ENTREGAR", "PHISHING");
                igual("VEREDICTO_INVALIDO", ev.aplicar(malo).orElseThrow().codigo());
                Map<String, Object> otroHash = veredicto(V2, ma, "ENTREGAR", "LEGITIMO");
                otroHash.put("sha256", "0".repeat(64));
                igual("HASH_DISTINTO", ev.aplicar(otroHash).orElseThrow().codigo());
                igual(EstadoMensaje.PENDIENTE_EVALUACION, c.leer(a).orElseThrow().estado());
                String v3 = "cccccccc-1111-2222-3333-444444444444";
                igual("APLICADO", ev.aplicar(veredicto(v3, ma, "BLOQUEAR", "PHISHING")).orElseThrow().codigo());
                Metadatos bloqueado = c.leer(a).orElseThrow();
                igual(EstadoMensaje.BLOQUEADO, bloqueado.estado());
                igual("PHISHING", bloqueado.atributos().get("evaluacion.categoria"));
                igual("APLICADO", ev.aplicar(veredicto(v3, ma, "BLOQUEAR", "PHISHING")).orElseThrow().codigo()); // repetición
                String v4 = "dddddddd-1111-2222-3333-444444444444";
                igual("ESTADO_NO_EVALUABLE", ev.aplicar(veredicto(v4, ma, "ENTREGAR", "LEGITIMO")).orElseThrow().codigo());
                igual(EstadoMensaje.BLOQUEADO, c.leer(a).orElseThrow().estado()); // un bloqueo no se convierte en entrega
                verdadero(ev.aplicar(Map.of("id", "no-uuid")).isEmpty(), "sin id valido no hay a quien informar");
                for (String[] caso : new String[][] {{"RETENER_NO_LIBERABLE", "SPAM", "BLOQUEADO"},
                        {"RETENER_LIBERABLE", "LEGITIMO", "RETENIDO"}, {"RETENER_LIBERABLE", "INCIERTO", "RETENIDO"}, {"ENTREGAR", "LEGITIMO", "PENDIENTE_ENTREGA"},
                        {"BLOQUEAR", "MALWARE_INDICIO", "BLOQUEADO"}}) {
                    String q = PruebasF6.aceptar(c, List.of("buzon@lab.invalid"), MENSAJE);
                    String vid = java.util.UUID.randomUUID().toString();
                    igual("APLICADO", ev.aplicar(veredicto(vid, c.leer(q).orElseThrow(), caso[0], caso[1])).orElseThrow().codigo());
                    igual(caso[2], c.leer(q).orElseThrow().estado().name());
                }
            }
        }));
        prueba("F8-EVA-03 ordenes: LIBERAR un BLOQUEADO es NO_LIBERABLE; RETENER un pendiente es NO_APLICABLE; liberable si se libera", () -> enTemporal(dir -> {
            try (ColaDurable c = cola(dir, ENTREGAR_TODO)) {
                Evaluaciones ev = new Evaluaciones(c);
                Ordenes o = new Ordenes(c);
                String p = PruebasF6.aceptar(c, List.of("buzon@lab.invalid"), MENSAJE);
                igual("NO_APLICABLE", o.tratar(Map.of("id", java.util.UUID.randomUUID().toString(), "tipo", "RETENER", "smtpQueueId", p))
                        .orElseThrow().codigo());
                igual("NO_EN_HOLD", o.tratar(Map.of("id", java.util.UUID.randomUUID().toString(), "tipo", "LIBERAR", "smtpQueueId", p))
                        .orElseThrow().codigo());
                // ENTREGAR con categoria INCIERTO sigue siendo invalido: la incertidumbre nunca entrega
                igual("VEREDICTO_INVALIDO", ev.aplicar(veredicto(java.util.UUID.randomUUID().toString(), c.leer(p).orElseThrow(), "ENTREGAR", "INCIERTO")).orElseThrow().codigo());
                ev.aplicar(veredicto(java.util.UUID.randomUUID().toString(), c.leer(p).orElseThrow(), "RETENER_NO_LIBERABLE", "SPAM"));
                igual("NO_LIBERABLE", o.tratar(Map.of("id", java.util.UUID.randomUUID().toString(), "tipo", "LIBERAR", "smtpQueueId", p))
                        .orElseThrow().codigo());
                igual("NO_APLICABLE", o.tratar(Map.of("id", java.util.UUID.randomUUID().toString(), "tipo", "RETENER", "smtpQueueId", p))
                        .orElseThrow().codigo());
                String r = PruebasF6.aceptar(c, List.of("buzon@lab.invalid"), MENSAJE);
                ev.aplicar(veredicto(java.util.UUID.randomUUID().toString(), c.leer(r).orElseThrow(), "RETENER_LIBERABLE", "LEGITIMO"));
                igual("LIBERADA", o.tratar(Map.of("id", java.util.UUID.randomUUID().toString(), "tipo", "LIBERAR", "smtpQueueId", r))
                        .orElseThrow().codigo());
                igual(EstadoMensaje.LIBERADO, c.leer(r).orElseThrow().estado());
            }
        }));
        prueba("F8-EVA-03b orden LIBERAR de un mensaje con evaluacion INCIERTA: solo con la marca del backend; sin ella NO_EN_HOLD", () -> enTemporal(dir -> {
            try (ColaDurable c = cola(dir, ENTREGAR_TODO)) {
                Ordenes o = new Ordenes(c);
                String p = PruebasF6.aceptar(c, List.of("buzon@lab.invalid"), MENSAJE);
                igual("NO_EN_HOLD", o.tratar(Map.of("id", java.util.UUID.randomUUID().toString(), "tipo", "LIBERAR", "smtpQueueId", p, "evaluacionIncierta", false))
                        .orElseThrow().codigo());
                igual(EstadoMensaje.PENDIENTE_EVALUACION, c.leer(p).orElseThrow().estado());
                igual("LIBERADA", o.tratar(Map.of("id", java.util.UUID.randomUUID().toString(), "tipo", "LIBERAR", "smtpQueueId", p, "evaluacionIncierta", true))
                        .orElseThrow().codigo());
                igual(EstadoMensaje.LIBERADO, c.leer(p).orElseThrow().estado());
                // un BLOQUEADO nunca se libera, aunque llegue la marca
                String b = PruebasF6.aceptar(c, List.of("buzon@lab.invalid"), MENSAJE);
                new Evaluaciones(c).aplicar(veredicto(java.util.UUID.randomUUID().toString(), c.leer(b).orElseThrow(), "BLOQUEAR", "PHISHING"));
                igual("NO_LIBERABLE", o.tratar(Map.of("id", java.util.UUID.randomUUID().toString(), "tipo", "LIBERAR", "smtpQueueId", b, "evaluacionIncierta", true))
                        .orElseThrow().codigo());
            }
        }));
        prueba("F8-ID-01 asunto y Message-ID viajan como atributos ASCII (sin control, recortados); sin cabecera no hay atributo", () -> {
            byte[] m = ("From: a@x.test\r\nTo: b@y.test\r\nSubject: Prueba \u00f1 uno\r\nMessage-ID: <abc@x.test>\r\nDate: Sat, 5 Dec 2026 10:00:00 -0400\r\n\r\ncuerpo\r\n")
                    .getBytes(java.nio.charset.StandardCharsets.ISO_8859_1);
            var at = com.incidesec.smtp.analisis.AnalizadorMensaje.analizar(m, "a@x.test").comoAtributos();
            String a = at.get("analisis.asunto"); // octeto Latin-1 sin codificar: viaja como palabra codificada UTF-8 y el backend la decodifica
            verdadero(a.startsWith("=?UTF-8?B?") && a.endsWith("?="), a);
            igual("Prueba ñ uno", new String(java.util.Base64.getDecoder().decode(a.substring(10, a.length() - 2)), java.nio.charset.StandardCharsets.UTF_8));
            byte[] utf8 = "From: a@x.test\r\nSubject: Reunión de seguimiento ¿mañana?\r\n\r\ncuerpo\r\n".getBytes(java.nio.charset.StandardCharsets.UTF_8);
            String b = com.incidesec.smtp.analisis.AnalizadorMensaje.analizar(utf8, "a@x.test").comoAtributos().get("analisis.asunto");
            igual("Reunión de seguimiento ¿mañana?", new String(java.util.Base64.getDecoder().decode(b.substring(10, b.length() - 2)), java.nio.charset.StandardCharsets.UTF_8));
            byte[] mime = "From: a@x.test\r\nSubject: =?UTF-8?B?UmV1bmnDs24=?=\r\n\r\ncuerpo\r\n".getBytes(java.nio.charset.StandardCharsets.ISO_8859_1);
            igual("=?UTF-8?B?UmV1bmnDs24=?=", com.incidesec.smtp.analisis.AnalizadorMensaje.analizar(mime, "a@x.test").comoAtributos().get("analisis.asunto")); // ya codificado: pasa tal cual
            igual("<abc@x.test>", at.get("analisis.messageId"));
            byte[] sin = ("From: a@x.test\r\n\r\ncuerpo\r\n").getBytes(java.nio.charset.StandardCharsets.ISO_8859_1);
            var at2 = com.incidesec.smtp.analisis.AnalizadorMensaje.analizar(sin, "a@x.test").comoAtributos();
            igual(false, at2.containsKey("analisis.asunto") || at2.containsKey("analisis.messageId"));
        });
        prueba("F8-EVA-04 ciclo con backend SIMULADO: entrada enviada (INGESTA), veredicto BLOQUEAR aplicado y confirmado (ORDENES), sin entrega", () -> enTemporal(dir -> {
            try (ColaDurable c = cola(dir, ENTREGAR_TODO); PruebasF5.Simulado s = new PruebasF5.Simulado()) {
                String id = PruebasF6.aceptar(c, List.of("buzon@lab.invalid"), MENSAJE);
                Metadatos md = c.leer(id).orElseThrow();
                s.rutas.put("POST /api/ingesta/correo", p -> new Object[] {200, Map.of("resultados", List.of())});
                s.rutas.put("POST /api/ingesta/correo/evaluaciones", p -> new Object[] {202, Map.of("id", V1, "estado", "PENDIENTE")});
                s.rutas.put("GET /api/ingesta/correo/ordenes", p -> new Object[] {200, Map.of("ordenes", List.of())});
                s.rutas.put("GET /api/ingesta/correo/ordenes/contenido", p -> new Object[] {200, Map.of("solicitudes", List.of())});
                s.rutas.put("GET /api/ingesta/correo/ordenes/veredictos", p -> new Object[] {200, Map.of("veredictos", List.of())});
                EntregaMaildir m = PruebasF6.maildir(c, dir, PruebasF6.BUZONES, new AtomicReference<>(Instant.now()));
                Integracion i = new Integracion(s.cliente(), c, new Outbox(c, "test"), null, new Ordenes(c), m::ejecutar,
                        new Evaluaciones(c), 1000);
                i.ciclo(); // primera vuelta: FILTRADO y entrada; aún sin veredicto, nada se entrega
                igual(1, s.de("POST", "/api/ingesta/correo/evaluaciones").size());
                igual(EstadoMensaje.PENDIENTE_EVALUACION, c.leer(id).orElseThrow().estado());
                igual(List.of(), PruebasF6.en(dir, "buzon@lab.invalid", "new"));
                s.rutas.put("GET /api/ingesta/correo/ordenes/veredictos",
                        p -> new Object[] {200, Map.of("veredictos", List.of(veredicto(V2, md, "BLOQUEAR", "PHISHING")))});
                s.rutas.put("POST /api/ingesta/correo/ordenes/veredictos/" + V2 + "/resultado", p -> new Object[] {200, Map.of()});
                i.ciclo();
                @SuppressWarnings("unchecked")
                Map<String, Object> enviada = (Map<String, Object>) Json.leer(s.de("POST", "/api/ingesta/correo/evaluaciones").get(0).cuerpo());
                igual(md.sha256(), enviada.get("sha256"));
                igual(EstadoMensaje.BLOQUEADO, c.leer(id).orElseThrow().estado());
                igual("{\"codigo\":\"APLICADO\",\"estado\":\"APLICADO\"}".length(),
                        s.de("POST", "/api/ingesta/correo/ordenes/veredictos/" + V2 + "/resultado").get(0).cuerpo().length());
                i.ciclo(); // segunda vuelta: ni reenvía la entrada ni entrega el bloqueado
                igual(1, s.de("POST", "/api/ingesta/correo/evaluaciones").size());
                igual(List.of(), PruebasF6.en(dir, "buzon@lab.invalid", "new"));
            }
        }));
        prueba("F9-PUB-01 perfil publico: dominio piloto explicito, sin comodin ni 0.0.0.0; fuera de loopback exige TLS, evaluacion y DNS real", () -> {
            lanza(IllegalArgumentException.class, () -> com.incidesec.smtp.arranque.Configuracion.desdeArgumentos(
                    "--destinatarios=piloto@incidesec.mayecy.com"));
            com.incidesec.smtp.arranque.Configuracion c = com.incidesec.smtp.arranque.Configuracion.desdeArgumentos(
                    "--destinatarios=piloto@incidesec.mayecy.com", "--dominios-piloto=incidesec.mayecy.com",
                    "--escucha=10.0.0.4", "--directorio-cola=cola");
            igual(java.util.Set.of("incidesec.mayecy.com"), c.dominiosPiloto());
            lanza(IllegalArgumentException.class, () -> com.incidesec.smtp.arranque.Configuracion.desdeArgumentos(
                    "--destinatarios=x@otro.mayecy.com", "--dominios-piloto=incidesec.mayecy.com")); // solo el dominio exacto
            lanza(IllegalArgumentException.class, () -> com.incidesec.smtp.arranque.Configuracion.desdeArgumentos("--dominios-piloto=*.mayecy.com"));
            lanza(IllegalArgumentException.class, () -> com.incidesec.smtp.arranque.Configuracion.desdeArgumentos("--escucha=0.0.0.0"));
            lanza(IllegalArgumentException.class, () -> com.incidesec.smtp.arranque.Configuracion.desdeArgumentos("--escucha=mx.example"));
            Opciones incompletas = Opciones.desdeArgumentos(List.of("--incidesec-url=http://127.0.0.1:8080/api/ingesta/correo",
                    "--evaluacion-obligatoria=true"));
            lanza(IllegalArgumentException.class, () -> com.incidesec.smtp.arranque.Principal.exigirPerfilPublico(c, incompletas));
            Opciones completas = Opciones.desdeArgumentos(List.of("--incidesec-url=http://127.0.0.1:8080/api/ingesta/correo",
                    "--evaluacion-obligatoria=true", "--tls-almacen=smtp.p12", "--dns-sistema=true"));
            com.incidesec.smtp.arranque.Principal.exigirPerfilPublico(c, completas); // no lanza
            com.incidesec.smtp.arranque.Principal.exigirPerfilPublico(com.incidesec.smtp.arranque.Configuracion.desdeArgumentos(), incompletas);
        });
        prueba("F9-PUB-02 las tres direcciones aprobadas del piloto y el nombre del MX arrancan solo con el perfil publico completo; otro dominio o la raiz se rechazan", () -> {
            String[] base = { "--puerto=2525", "--nombre-servidor=mx-incidesec.mayecy.com", "--escucha=10.0.0.4", "--dominios-piloto=incidesec.mayecy.com",
                "--destinatarios=admin@incidesec.mayecy.com,administracion@incidesec.mayecy.com,soporte@incidesec.mayecy.com", "--directorio-cola=cola" };
            com.incidesec.smtp.arranque.Configuracion c = com.incidesec.smtp.arranque.Configuracion.desdeArgumentos(base);
            igual(3, c.destinatarios().size());
            igual("mx-incidesec.mayecy.com", c.nombreServidor());
            Opciones completas = Opciones.desdeArgumentos(List.of("--incidesec-url=http://127.0.0.1:18080/api/ingesta/correo", "--evaluacion-obligatoria=true",
                    "--tls-almacen=smtp.p12", "--tls-obligatorio=true", "--dns-sistema=true"));
            com.incidesec.smtp.arranque.Principal.exigirPerfilPublico(c, completas); // no lanza
            Opciones sinTls = Opciones.desdeArgumentos(List.of("--incidesec-url=http://127.0.0.1:18080/api/ingesta/correo", "--evaluacion-obligatoria=true", "--dns-sistema=true"));
            lanza(IllegalArgumentException.class, () -> com.incidesec.smtp.arranque.Principal.exigirPerfilPublico(c, sinTls));
            // S107.12: mayecy.com (raiz) declarado EXPLICITAMENTE como dominio piloto: se aceptan solo los tres destinatarios listados; subdominios y comodines siguen rechazados
            var raiz = com.incidesec.smtp.arranque.Configuracion.desdeArgumentos("--escucha=10.0.0.4", "--dominios-piloto=mayecy.com", "--nombre-servidor=mail.mayecy.com",
                    "--destinatarios=admin@mayecy.com,ventas@mayecy.com,soporte@mayecy.com", "--directorio-cola=cola");
            igual(java.util.Set.of("mayecy.com"), raiz.dominiosPiloto());
            lanza(IllegalArgumentException.class, () -> com.incidesec.smtp.arranque.Configuracion.desdeArgumentos("--escucha=10.0.0.4", "--dominios-piloto=mayecy.com",
                    "--destinatarios=admin@mail.mayecy.com", "--directorio-cola=cola")); // subdominio no autorizado por ser el raiz
            lanza(IllegalArgumentException.class, () -> com.incidesec.smtp.arranque.Configuracion.desdeArgumentos("--escucha=10.0.0.4", "--dominios-piloto=*.mayecy.com",
                    "--destinatarios=admin@mayecy.com", "--directorio-cola=cola"));
            lanza(IllegalArgumentException.class, () -> com.incidesec.smtp.arranque.Configuracion.desdeArgumentos("--escucha=10.0.0.4", "--dominios-piloto=mayecy.com",
                    "--destinatarios=admin@otro.com", "--directorio-cola=cola")); // lista cerrada: otro dominio no
            // el dominio RAIZ no es piloto: ni siquiera con el dominio piloto declarado se acepta un destinatario de mayecy.com
            lanza(IllegalArgumentException.class, () -> com.incidesec.smtp.arranque.Configuracion.desdeArgumentos("--escucha=10.0.0.4", "--dominios-piloto=incidesec.mayecy.com",
                    "--destinatarios=admin@mayecy.com", "--directorio-cola=cola"));
        });
        prueba("F8-EVA-05 opciones: --evaluacion-obligatoria exige --incidesec-url", () -> {
            lanza(IllegalArgumentException.class, () -> Opciones.desdeArgumentos(List.of("--evaluacion-obligatoria=true")));
            verdadero(Opciones.desdeArgumentos(List.of("--incidesec-url=http://127.0.0.1:8080/api/ingesta/correo",
                    "--evaluacion-obligatoria=true")).evaluacionObligatoria(), "activada con URL");
        });
        prueba("F8-EVA-06 H-F8-02: 25 pendientes sin original integro no acaparan la ventana de 20; el valido si se envia", () -> enTemporal(dir -> {
            try (ColaDurable c = cola(dir, ENTREGAR_TODO); PruebasF5.Simulado s = new PruebasF5.Simulado()) {
                List<String> ids = new java.util.ArrayList<>();
                for (int k = 0; k < 26; k++) {
                    ids.add(PruebasF6.aceptar(c, List.of("buzon@lab.invalid"), MENSAJE));
                }
                java.util.Collections.sort(ids);
                for (String id : ids.subList(0, 25)) {
                    java.nio.file.Files.write(c.contenido(id), new byte[0]); // original no íntegro: entrada vacía, queda sin entregar
                }
                s.rutas.put("POST /api/ingesta/correo", p -> new Object[] {200, Map.of("resultados", List.of())});
                s.rutas.put("POST /api/ingesta/correo/evaluaciones", p -> new Object[] {202, Map.of("id", V1, "estado", "PENDIENTE")});
                s.rutas.put("GET /api/ingesta/correo/ordenes", p -> new Object[] {200, Map.of("ordenes", List.of())});
                s.rutas.put("GET /api/ingesta/correo/ordenes/contenido", p -> new Object[] {200, Map.of("solicitudes", List.of())});
                s.rutas.put("GET /api/ingesta/correo/ordenes/veredictos", p -> new Object[] {200, Map.of("veredictos", List.of())});
                EntregaMaildir m = PruebasF6.maildir(c, dir, PruebasF6.BUZONES, new AtomicReference<>(Instant.now()));
                Integracion i = new Integracion(s.cliente(), c, new Outbox(c, "test"), null, new Ordenes(c), m::ejecutar,
                        new Evaluaciones(c), 1000);
                i.ciclo();
                igual(1, s.de("POST", "/api/ingesta/correo/evaluaciones").size()); // con el código anterior eran 0
                for (String id : ids) {
                    igual(EstadoMensaje.PENDIENTE_EVALUACION, c.leer(id).orElseThrow().estado()); // ninguno se entrega ni se descarta
                }
                igual(List.of(), PruebasF6.en(dir, "buzon@lab.invalid", "new"));
            }
        }));
        prueba("F8-EVA-07 H-F8-07: ENTREGAR del backend sobre una politica RETENER deja el mensaje RETENIDO, no PENDIENTE_ENTREGA", () -> enTemporal(dir -> {
            try (ColaDurable c = cola(dir, PruebasF6.RETENER_TODO)) {
                Evaluaciones ev = new Evaluaciones(c);
                String q = PruebasF6.aceptar(c, List.of("buzon@lab.invalid"), MENSAJE);
                igual("RETENER", c.leer(q).orElseThrow().atributos().get("decision.accion"));
                igual("APLICADO", ev.aplicar(veredicto(java.util.UUID.randomUUID().toString(), c.leer(q).orElseThrow(), "ENTREGAR", "LEGITIMO"))
                        .orElseThrow().codigo());
                igual(EstadoMensaje.RETENIDO, c.leer(q).orElseThrow().estado());
            }
        }));
        prueba("F8-EVA-08 H-F8-01: la alerta cuenta los pendientes de mas de 60 min sin cambiar su estado", () -> enTemporal(dir -> {
            try (ColaDurable c = cola(dir, ENTREGAR_TODO)) {
                Evaluaciones ev = new Evaluaciones(c);
                String a = PruebasF6.aceptar(c, List.of("buzon@lab.invalid"), MENSAJE);
                PruebasF6.aceptar(c, List.of("buzon@lab.invalid"), MENSAJE);
                Instant ahora = Instant.now();
                java.time.Duration hora = java.time.Duration.ofMinutes(60);
                igual(0L, ev.sinVeredictoDesde(ahora, hora));
                igual(2L, ev.sinVeredictoDesde(ahora.plus(java.time.Duration.ofMinutes(61)), hora));
                ev.aplicar(veredicto(java.util.UUID.randomUUID().toString(), c.leer(a).orElseThrow(), "BLOQUEAR", "PHISHING"));
                igual(1L, ev.sinVeredictoDesde(ahora.plus(java.time.Duration.ofMinutes(61)), hora)); // el decidido ya no cuenta
            }
        }));
    }
}
