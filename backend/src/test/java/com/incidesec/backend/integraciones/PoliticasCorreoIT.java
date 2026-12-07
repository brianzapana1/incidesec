package com.incidesec.backend.integraciones;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import com.incidesec.backend.integraciones.repositorio.FuenteRepositorio;
import com.incidesec.backend.seguridad.IntegracionBase;
import com.incidesec.backend.seguridad.Permisos;

import tools.jackson.databind.JsonNode;

/**
 * Politicas de correo de extremo a extremo por HTTP (MockMvc) contra Incidesec_test: administrador con sesion -> publicacion -> el gateway
 * tira con la clave de su fuente CORREO -> confirma -> APLICADA. Datos SINTETICOS; ningun gateway real.
 */
class PoliticasCorreoIT extends IntegracionBase {

    @Autowired FuenteRepositorio fuentes;

    private record Admin(UsuarioPrueba u, String token) {
    }

    private Admin admin(OrgPrueba org, String... permisos) throws Exception {
        UsuarioPrueba u = crearUsuario(org, crearRol(org, "POLITICAS", permisos));
        return new Admin(u, token(u));
    }

    private Admin admin(OrgPrueba org) throws Exception {
        return admin(org, Permisos.FUENTES_LEER, Permisos.FUENTES_GESTIONAR, Permisos.CORREO_POLITICAS_GESTIONAR, Permisos.CORREO_POLITICAS_PUBLICAR);
    }

    private UUID fuente(OrgPrueba org, String tipo) {
        return tx(() -> {
            UUID f = fuentes.insertar(org.id(), tipo, "gw-" + aleatorio(), "Gateway IT", "PUSH", null, "{}", "vault:it/ref", null);
            fuentes.fijarActiva(org.id(), f, true);
            return f;
        });
    }

    private ResultActions web(MockHttpServletRequestBuilder r, Admin a, Object cuerpo) throws Exception {
        r = r.header("Authorization", "Bearer " + a.token());
        if (cuerpo != null) r = r.contentType(MediaType.APPLICATION_JSON).content(JSON.writeValueAsString(cuerpo));
        return mvc.perform(r);
    }

    private ResultActions gw(MockHttpServletRequestBuilder r, String clave, Object cuerpo) throws Exception {
        r = r.header("X-Incidesec-Api-Key", clave).with(x -> { x.setRemoteAddr(ipAleatoria()); return x; });
        if (cuerpo != null) r = r.contentType(MediaType.APPLICATION_JSON).content(JSON.writeValueAsString(cuerpo));
        return mvc.perform(r);
    }

    /** Clave del canal de politicas (H-14: la de ingesta no sirve aqui). */
    private String clave(Admin a, UUID fuente) throws Exception {
        return clave(a, fuente, "POLITICAS");
    }

    private String clave(Admin a, UUID fuente, String ambito) throws Exception {
        return JSON.readTree(web(post("/api/integraciones/fuentes/" + fuente + "/credenciales"), a, Map.of("passwordActual", a.u().password(), "ambito", ambito))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString()).get("claveApi").asString();
    }

    @Test
    void cadaClaveSirveSoloParaSuFuncionYLaFuenteDeCorreoAdmiteUnSoloGateway() throws Exception {
        OrgPrueba org = crearOrg();
        Admin a = admin(org);
        UUID f = fuente(org, "CORREO");
        String ingesta = clave(a, f, "INGESTA");
        String politicas = clave(a, f, "POLITICAS");
        gw(get("/api/ingesta/correo/politicas"), ingesta, null).andExpect(status().isForbidden()); // la de ingesta no tira politicas
        gw(get("/api/ingesta/correo/ordenes"), politicas, null).andExpect(status().isForbidden()); // la de politicas no tira ordenes
        gw(post("/api/ingesta/correo"), politicas, Map.of("eventos", java.util.List.of(Map.of("fase", "FILTRADO", "smtpQueueId", "ABCDEF1234",
                "fechaEvento", java.time.Instant.now().minusSeconds(5).toString())))).andExpect(status().isForbidden()); // ni envia eventos
        gw(get("/api/ingesta/correo/politicas"), politicas, null).andExpect(status().isOk());
        // un segundo gateway con otra clave de la misma funcion: error explicito (para cambiarla se rota)
        web(post("/api/integraciones/fuentes/" + f + "/credenciales"), a, Map.of("passwordActual", a.u().password(), "ambito", "POLITICAS"))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.codigo").value("GATEWAY_YA_REGISTRADO"));
        String id = jdbc.queryForObject("SELECT id::text FROM credenciales_fuente WHERE organizacion_id = ? AND fuente_id = ? AND ambito = 'POLITICAS'",
                String.class, org.id(), f);
        web(post("/api/integraciones/fuentes/" + f + "/credenciales/" + id + "/rotar"), a, Map.of("passwordActual", a.u().password(), "solapamientoHoras", 0))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.ambito").value("POLITICAS"));
        gw(get("/api/ingesta/correo/politicas"), politicas, null).andExpect(status().isUnauthorized()); // la rotada sin solapamiento ya no vale
        // FUENTES_GESTIONAR solo: ni claves de politicas u ordenes, ni crear ni publicar politicas
        Admin fuentesSolo = admin(org, Permisos.FUENTES_LEER, Permisos.FUENTES_GESTIONAR);
        UUID g = fuente(org, "CORREO");
        web(post("/api/integraciones/fuentes/" + g + "/credenciales"), fuentesSolo, Map.of("passwordActual", fuentesSolo.u().password(), "ambito", "POLITICAS"))
                .andExpect(status().isForbidden());
        web(post("/api/integraciones/fuentes/" + g + "/credenciales"), fuentesSolo, Map.of("passwordActual", fuentesSolo.u().password(), "ambito", "ORDENES"))
                .andExpect(status().isForbidden());
        web(post("/api/integraciones/fuentes/" + g + "/politicas-correo"), fuentesSolo, politica("x1", "RETENER")).andExpect(status().isForbidden());
        String nueva = jdbc.queryForObject("SELECT id::text FROM credenciales_fuente WHERE organizacion_id = ? AND fuente_id = ? AND ambito = 'POLITICAS' AND estado = 'ACTIVA'",
                String.class, org.id(), f);
        web(post("/api/integraciones/fuentes/" + f + "/credenciales/" + nueva + "/rotar"), fuentesSolo, Map.of("passwordActual", fuentesSolo.u().password()))
                .andExpect(status().isForbidden()); // rotar tambien entregaria la clave: mismo permiso que crearla
        // gestionar sin publicar: crea el borrador pero no lo publica
        Admin redactor = admin(org, Permisos.FUENTES_LEER, Permisos.CORREO_POLITICAS_GESTIONAR);
        String pid = cuerpo(web(post("/api/integraciones/fuentes/" + g + "/politicas-correo"), redactor, politica("x2", "RETENER"))
                .andExpect(status().isCreated())).get("id").asString();
        web(post("/api/integraciones/fuentes/" + g + "/politicas-correo/" + pid + "/publicar"), redactor, null).andExpect(status().isForbidden());
        // politicas y ordenes solo en fuentes de correo
        UUID api = fuente(org, "API");
        web(post("/api/integraciones/fuentes/" + api + "/credenciales"), a, Map.of("passwordActual", a.u().password(), "ambito", "POLITICAS"))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.codigo").value("AMBITO_INVALIDO"));
    }

    @Test
    void politicaAsistidaPorIaSeAplicaEnIncideSecSinPasarPorElGatewayYNoSeSimula() throws Exception {
        OrgPrueba org = crearOrg();
        Admin a = admin(org);
        UUID f = fuente(org, "CORREO");
        String politicas = clave(a, f, "POLITICAS");
        Map<String, Object> ia = Map.of("codigo", "ia-" + aleatorio(), "nombre", "Retener sospechosos del proveedor", "prioridad", 20, "accion", "RETENER",
                "condiciones", Map.of("sospechaIa", java.util.List.of("SOSPECHOSO", "ALTA"), "remitentes", java.util.List.of("@proveedor.bo")));
        String pid = cuerpo(web(post("/api/integraciones/fuentes/" + f + "/politicas-correo"), a, ia).andExpect(status().isCreated())).get("id").asString();
        // sin sospecha NORMAL ni condiciones que solo el gateway entiende: se rechaza al crear
        web(post("/api/integraciones/fuentes/" + f + "/politicas-correo"), a, Map.of("codigo", "mala", "nombre", "x", "prioridad", 5, "accion", "RETENER",
                "condiciones", Map.of("sospechaIa", java.util.List.of("NORMAL")))).andExpect(status().isBadRequest());
        web(post("/api/integraciones/fuentes/" + f + "/politicas-correo"), a, Map.of("codigo", "mala2", "nombre", "x", "prioridad", 5, "accion", "RETENER",
                "condiciones", Map.of("sospechaIa", java.util.List.of("ALTA"), "simbolos", java.util.List.of("GTUBE")))).andExpect(status().isBadRequest());
        // publicar: aplicada de inmediato, SIN despliegue para el gateway (que no la conoce)
        web(post("/api/integraciones/fuentes/" + f + "/politicas-correo/" + pid + "/publicar"), a, null).andExpect(status().isOk())
                .andExpect(jsonPath("$.estado").value("APLICADA")).andExpect(jsonPath("$.sincronizacion").value("SINCRONIZADA"));
        gw(get("/api/ingesta/correo/politicas"), politicas, null).andExpect(status().isOk()).andExpect(jsonPath("$.despliegues.length()").value(0));
        assertEquals(0, jdbc.queryForObject("SELECT count(*) FROM despliegues_politica_correo WHERE organizacion_id = ? AND politica_id = ?", Integer.class, org.id(), UUID.fromString(pid)));
        // el simulador no la evalua (ignoraria sospechaIa y la daria por coincidente con todo): avisa
        web(post("/api/integraciones/fuentes/" + f + "/politicas-correo/simular"), a, Map.of("mensaje", Map.of("destinatarios", java.util.List.of("x@ventas.lab.invalid"), "remitente", "a@proveedor.bo")))
                .andExpect(status().isOk()).andExpect(jsonPath("$.accionResultante").value("SIN_POLITICA")).andExpect(jsonPath("$.advertencias[0]").value("POLITICA_IA_NO_SIMULADA:" + ia.get("codigo")));
        // editarla la devuelve a BORRADOR: deja de aplicarse hasta publicarla de nuevo
        web(put("/api/integraciones/fuentes/" + f + "/politicas-correo/" + pid), a, Map.of("nombre", "Retener sospechosos v2", "prioridad", 20, "accion", "RETENER",
                "condiciones", Map.of("sospechaIa", java.util.List.of("ALTA")))).andExpect(status().isOk()).andExpect(jsonPath("$.estado").value("BORRADOR"));
        assertEquals(0, jdbc.queryForObject("SELECT count(*) FROM politicas_correo WHERE organizacion_id = ? AND id = ? AND estado_aplicacion = 'APLICADA'", Integer.class, org.id(), UUID.fromString(pid)));
        // desactivar una IA no necesita gateway
        web(post("/api/integraciones/fuentes/" + f + "/politicas-correo/" + pid + "/desactivar"), a, null).andExpect(status().isOk()).andExpect(jsonPath("$.estado").value("INACTIVA"));
    }

    private static JsonNode cuerpo(ResultActions r) throws Exception {
        return JSON.readTree(r.andReturn().getResponse().getContentAsString());
    }

    private static Map<String, Object> politica(String codigo, String accion) {
        return Map.of("codigo", codigo, "nombre", "Retener GTUBE", "prioridad", 10, "accion", accion,
                "condiciones", Map.of("simbolos", java.util.List.of("GTUBE"), "dominiosDestino", java.util.List.of("ventas.lab.invalid")));
    }

    private static String sha256(String s) throws Exception {
        return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(s.getBytes(StandardCharsets.UTF_8)));
    }

    @Test
    void cicloCompletoPublicarTirarConfirmarYDesactivar() throws Exception {
        OrgPrueba org = crearOrg();
        Admin a = admin(org);
        UUID f = fuente(org, "CORREO");
        String base = "/api/integraciones/fuentes/" + f + "/politicas-correo";
        String clave = clave(a, f);
        String id = cuerpo(web(post(base), a, politica("retener-gtube", "RETENER")).andExpect(status().isCreated())
                .andExpect(jsonPath("$.estado").value("BORRADOR")).andExpect(jsonPath("$.version").value(1))).get("id").asString();

        // sin publicar, el gateway no recibe nada: almacenar no equivale a aplicar
        gw(get("/api/ingesta/correo/politicas"), clave, null).andExpect(status().isOk()).andExpect(jsonPath("$.despliegues.length()").value(0));

        web(post(base + "/" + id + "/publicar"), a, null).andExpect(status().isOk()).andExpect(jsonPath("$.estado").value("PENDIENTE"))
                .andExpect(jsonPath("$.versionVigente").doesNotExist());
        // con una publicacion en curso no se edita ni se vuelve a publicar
        web(post(base + "/" + id + "/publicar"), a, null).andExpect(status().isConflict()).andExpect(jsonPath("$.codigo").value("DESPLIEGUE_EN_CURSO"));

        JsonNode d = cuerpo(gw(get("/api/ingesta/correo/politicas"), clave, null).andExpect(status().isOk())).get("despliegues").get(0);
        assertEquals("PUBLICAR", d.get("tipo").asString());
        assertEquals(sha256(d.get("config").asString()), d.get("hash").asString()); // el gateway puede comprobar la huella
        assertEquals("RETENER", JSON.readTree(d.get("config").asString()).get("accion").asString());
        // tirar otra vez devuelve el mismo despliegue (un adaptador reiniciado no lo pierde)
        assertEquals(d.get("id").asString(), cuerpo(gw(get("/api/ingesta/correo/politicas"), clave, null)).get("despliegues").get(0).get("id").asString());

        String res = "/api/ingesta/correo/politicas/" + d.get("id").asString() + "/resultado";
        Map<String, Object> ok = Map.of("estado", "CONFIRMADO", "hashAplicado", d.get("hash").asString(), "referencia", "rspamd reload");
        gw(post(res), clave, ok).andExpect(status().isOk()).andExpect(jsonPath("$.estado").value("CONFIRMADO"));
        gw(post(res), clave, ok).andExpect(status().isOk()); // confirmacion duplicada: idempotente
        gw(post(res), clave, Map.of("estado", "FALLIDO", "error", "x")).andExpect(status().isConflict());
        web(get(base), a, null).andExpect(jsonPath("$[0].estado").value("APLICADA")).andExpect(jsonPath("$[0].versionVigente").value(1));

        // editar crea la version 2 en BORRADOR; el gateway sigue aplicando la 1 hasta confirmar otra
        Map<String, Object> cambio = Map.of("nombre", "Rechazar GTUBE", "prioridad", 5, "accion", "RECHAZAR", "condiciones", Map.of("simbolos", java.util.List.of("GTUBE")));
        web(put(base + "/" + id), a, cambio).andExpect(status().isOk()).andExpect(jsonPath("$.version").value(2))
                .andExpect(jsonPath("$.estado").value("BORRADOR")).andExpect(jsonPath("$.versionVigente").value(1));

        web(post(base + "/" + id + "/desactivar"), a, null).andExpect(jsonPath("$.estado").value("PENDIENTE"));
        JsonNode des = cuerpo(gw(get("/api/ingesta/correo/politicas"), clave, null)).get("despliegues").get(0);
        assertEquals("DESACTIVAR", des.get("tipo").asString());
        gw(post("/api/ingesta/correo/politicas/" + des.get("id").asString() + "/resultado"), clave,
                Map.of("estado", "CONFIRMADO", "hashAplicado", des.get("hash").asString())).andExpect(status().isOk());
        JsonNode p = cuerpo(web(get(base), a, null)).get(0);
        assertEquals("INACTIVA", p.get("estado").asString());
        assertTrue(p.path("versionVigente").isNull() || p.path("versionVigente").isMissingNode()); // el gateway ya no la aplica
        assertEquals(2, cuerpo(web(get(base + "/" + id + "/despliegues"), a, null)).size());
        assertEquals(4, jdbc.queryForObject("SELECT count(*) FROM eventos_auditoria WHERE organizacion_id = ? AND entidad = 'politica_correo' AND accion LIKE 'CORREO_POLITICA_%' AND accion <> 'CORREO_POLITICA_CREADA' AND accion <> 'CORREO_POLITICA_ACTUALIZADA'",
                Integer.class, org.id()));
    }

    @Test
    void unGatewayConLaCacheVaciaRecibeDeNuevoLoQueTuvoConfirmadoSinCambiarElEstadoDeNada() throws Exception {
        OrgPrueba org = crearOrg();
        Admin a = admin(org);
        UUID f = fuente(org, "CORREO");
        String base = "/api/integraciones/fuentes/" + f + "/politicas-correo";
        String clave = clave(a, f);
        // sin nada confirmado, resincronizar no crea nada
        gw(post("/api/ingesta/correo/politicas/resincronizar"), clave, Map.of()).andExpect(status().isOk()).andExpect(jsonPath("$.solicitadas").value(0));
        String id = cuerpo(web(post(base), a, politica("retener-sync", "RETENER")).andExpect(status().isCreated())).get("id").asString();
        web(post(base + "/" + id + "/publicar"), a, null).andExpect(status().isOk());
        JsonNode d = cuerpo(gw(get("/api/ingesta/correo/politicas"), clave, null)).get("despliegues").get(0);
        gw(post("/api/ingesta/correo/politicas/" + d.get("id").asString() + "/resultado"), clave, Map.of("estado", "CONFIRMADO", "hashAplicado", d.get("hash").asString())).andExpect(status().isOk());
        // una edicion en borrador no se publica por resincronizar
        web(put(base + "/" + id), a, Map.of("nombre", "Borrador nuevo", "prioridad", 5, "accion", "RECHAZAR", "condiciones", Map.of("simbolos", java.util.List.of("GTUBE")))).andExpect(status().isOk());
        // el gateway nuevo (cache vacia) pide resincronizar: recibe la version 1 confirmada, con la misma huella
        gw(post("/api/ingesta/correo/politicas/resincronizar"), clave, Map.of()).andExpect(status().isOk()).andExpect(jsonPath("$.solicitadas").value(1));
        gw(post("/api/ingesta/correo/politicas/resincronizar"), clave, Map.of()).andExpect(status().isOk()).andExpect(jsonPath("$.solicitadas").value(0)); // idempotente: ya hay uno en curso
        JsonNode r = cuerpo(gw(get("/api/ingesta/correo/politicas"), clave, null)).get("despliegues").get(0);
        assertEquals("PUBLICAR", r.get("tipo").asString());
        assertEquals(d.get("hash").asString(), r.get("hash").asString());
        assertEquals("RETENER", JSON.readTree(r.get("config").asString()).get("accion").asString());
        gw(post("/api/ingesta/correo/politicas/" + r.get("id").asString() + "/resultado"), clave, Map.of("estado", "CONFIRMADO", "hashAplicado", r.get("hash").asString())).andExpect(status().isOk());
        // el estado de la politica sigue siendo el del borrador (no se marca APLICADA la version 2) y queda auditado
        web(get(base), a, null).andExpect(jsonPath("$[0].estado").value("BORRADOR")).andExpect(jsonPath("$[0].version").value(2)).andExpect(jsonPath("$[0].versionVigente").value(1));
        assertEquals(2, jdbc.queryForObject("SELECT count(*) FROM eventos_auditoria WHERE organizacion_id = ? AND accion IN ('CORREO_POLITICA_RESINCRONIZACION_SOLICITADA','CORREO_POLITICA_RESINCRONIZADA')", Integer.class, org.id()));
        // otra organizacion no ve ni dispara nada ajeno
        OrgPrueba otra = crearOrg();
        Admin b = admin(otra);
        UUID fb = fuente(otra, "CORREO");
        gw(post("/api/ingesta/correo/politicas/resincronizar"), clave(b, fb), Map.of()).andExpect(jsonPath("$.solicitadas").value(0));
    }

    @Test
    void unaHuellaDistintaOUnFalloDejanLaPoliticaEnErrorSinFigurarComoAplicada() throws Exception {
        OrgPrueba org = crearOrg();
        Admin a = admin(org);
        UUID f = fuente(org, "CORREO");
        String base = "/api/integraciones/fuentes/" + f + "/politicas-correo";
        String clave = clave(a, f);
        String id = cuerpo(web(post(base), a, politica("p-" + aleatorio(), "RECHAZAR"))).get("id").asString();
        web(post(base + "/" + id + "/publicar"), a, null).andExpect(status().isOk());
        JsonNode d = cuerpo(gw(get("/api/ingesta/correo/politicas"), clave, null)).get("despliegues").get(0);
        gw(post("/api/ingesta/correo/politicas/" + d.get("id").asString() + "/resultado"), clave,
                Map.of("estado", "CONFIRMADO", "hashAplicado", "0".repeat(64))).andExpect(jsonPath("$.estado").value("FALLIDO"))
                .andExpect(jsonPath("$.error").value("HASH_DISTINTO"));
        web(get(base), a, null).andExpect(jsonPath("$[0].estado").value("ERROR")).andExpect(jsonPath("$[0].versionVigente").doesNotExist());
        // tras el error se puede volver a publicar
        web(post(base + "/" + id + "/publicar"), a, null).andExpect(status().isOk()).andExpect(jsonPath("$.estado").value("PENDIENTE"));
    }

    @Test
    void aislamientoEntreOrganizacionesFuentesYPermisos() throws Exception {
        OrgPrueba o1 = crearOrg();
        OrgPrueba o2 = crearOrg();
        Admin a1 = admin(o1);
        Admin a2 = admin(o2);
        UUID f1 = fuente(o1, "CORREO");
        UUID f2 = fuente(o2, "CORREO");
        String id = cuerpo(web(post("/api/integraciones/fuentes/" + f1 + "/politicas-correo"), a1, politica("p1", "RETENER"))).get("id").asString();
        web(post("/api/integraciones/fuentes/" + f1 + "/politicas-correo/" + id + "/publicar"), a1, null).andExpect(status().isOk());

        // otra organizacion: la fuente y la politica no existen para ella
        web(get("/api/integraciones/fuentes/" + f1 + "/politicas-correo"), a2, null).andExpect(status().isNotFound());
        web(post("/api/integraciones/fuentes/" + f2 + "/politicas-correo/" + id + "/publicar"), a2, null).andExpect(status().isNotFound());
        // el gateway de otra organizacion no ve ni confirma el despliegue ajeno
        String clave2 = clave(a2, f2);
        gw(get("/api/ingesta/correo/politicas"), clave2, null).andExpect(jsonPath("$.despliegues.length()").value(0));
        UUID desp = jdbc.queryForObject("SELECT id FROM despliegues_politica_correo WHERE organizacion_id = ?", UUID.class, o1.id());
        gw(post("/api/ingesta/correo/politicas/" + desp + "/resultado"), clave2, Map.of("estado", "FALLIDO")).andExpect(status().isNotFound());
        // otra fuente CORREO de la misma organizacion tampoco (cada gateway, sus politicas)
        UUID f1b = fuente(o1, "CORREO");
        gw(get("/api/ingesta/correo/politicas"), clave(a1, f1b), null).andExpect(jsonPath("$.despliegues.length()").value(0));
        // fuente que no es CORREO: 404 al administrar
        web(get("/api/integraciones/fuentes/" + fuente(o1, "API") + "/politicas-correo"), a1, null).andExpect(status().isNotFound());
        // sin FUENTES_GESTIONAR no se crea ni publica; sin clave no hay canal de gateway; la sesion no sirve en el canal del gateway
        Admin lector = admin(o1, Permisos.FUENTES_LEER);
        web(post("/api/integraciones/fuentes/" + f1 + "/politicas-correo/" + id + "/desactivar"), lector, null).andExpect(status().isForbidden());
        mvc.perform(get("/api/ingesta/correo/politicas")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/ingesta/correo/politicas").header("Authorization", "Bearer " + a1.token())).andExpect(status().isUnauthorized());
        // la clave del colector no sirve en la API web
        mvc.perform(get("/api/integraciones/fuentes/" + f1 + "/politicas-correo").header("X-Incidesec-Api-Key", clave(a1, f1))).andExpect(status().isUnauthorized());
        // codigo duplicado en la misma fuente
        web(post("/api/integraciones/fuentes/" + f1 + "/politicas-correo"), a1, politica("P1", "ENTREGAR")).andExpect(status().isConflict());
    }

    @Test
    void simularConflictosYSincronizacionSonSoloDeIncidesecYAisladosPorOrganizacion() throws Exception {
        OrgPrueba org = crearOrg();
        OrgPrueba otra = crearOrg();
        Admin a = admin(org);
        UUID f = fuente(org, "CORREO");
        String base = "/api/integraciones/fuentes/" + f + "/politicas-correo";
        String id = cuerpo(web(post(base), a, politica("retener-gt", "RETENER")).andExpect(status().isCreated())
                .andExpect(jsonPath("$.sincronizacion").value("NO_APLICADA"))).get("id").asString();
        Map<String, Object> mensaje = Map.of("destinatarios", java.util.List.of("ana@ventas.lab.invalid"), "simbolos", java.util.List.of("GTUBE"), "puntuacion", 1.5);
        // un borrador no esta activo: sin candidata la simulacion no encuentra politica
        web(post(base + "/simular"), a, Map.of("mensaje", mensaje)).andExpect(status().isOk()).andExpect(jsonPath("$.tipo").value("SIMULACION"))
                .andExpect(jsonPath("$.aplicadaEnGateway").value(false)).andExpect(jsonPath("$.accionResultante").value("SIN_POLITICA"));
        // con la candidata (sin guardar) si decide, y se rotula como tal
        web(post(base + "/simular"), a, Map.of("mensaje", mensaje, "candidata", Map.of("prioridad", 10, "accion", "RETENER",
                "condiciones", Map.of("simbolos", java.util.List.of("GTUBE")))))
                .andExpect(jsonPath("$.accionResultante").value("RETENER")).andExpect(jsonPath("$.coincidentes[0].candidata").value(true));
        // publicada y confirmada por el gateway: SINCRONIZADA; la simulacion usa la politica real
        web(post(base + "/" + id + "/publicar"), a, null).andExpect(status().isOk()).andExpect(jsonPath("$.sincronizacion").value("PENDIENTE"));
        String clave = clave(a, f);
        JsonNode pendiente = JSON.readTree(gw(get("/api/ingesta/correo/politicas"), clave, null).andReturn().getResponse().getContentAsString()).get("despliegues").get(0);
        gw(post("/api/ingesta/correo/politicas/" + pendiente.get("id").asString() + "/resultado"), clave, Map.of("estado", "CONFIRMADO", "hashAplicado", pendiente.get("hash").asString()))
                .andExpect(status().isOk());
        web(get(base), a, null).andExpect(jsonPath("$[0].sincronizacion").value("SINCRONIZADA"));
        web(post(base + "/simular"), a, Map.of("mensaje", mensaje)).andExpect(jsonPath("$.codigoGanadora").value("retener-gt"))
                .andExpect(jsonPath("$.advertencias.length()").value(0));
        // editar sin publicar: el gateway sigue con la version anterior -> DESINCRONIZADA, y la simulacion lo advierte
        web(put(base + "/" + id), a, Map.of("nombre", "Retener GTUBE", "prioridad", 10, "accion", "ADVERTIR",
                "condiciones", Map.of("simbolos", java.util.List.of("GTUBE")))).andExpect(jsonPath("$.sincronizacion").value("DESINCRONIZADA"));
        web(post(base + "/simular"), a, Map.of("mensaje", mensaje)).andExpect(jsonPath("$.advertencias[0]").value("NO_SINCRONIZADA:retener-gt"));
        // conflicto: una politica posterior que la anterior ya cubre por completo
        web(post(base), a, Map.of("codigo", "otra", "nombre", "Otra", "prioridad", 50, "accion", "RECHAZAR",
                "condiciones", Map.of("simbolos", java.util.List.of("GTUBE"), "spf", java.util.List.of("FAIL")))).andExpect(status().isCreated());
        web(get(base + "/conflictos"), a, null).andExpect(jsonPath("$[0].tipo").value("SOMBREADA")).andExpect(jsonPath("$[0].codigo").value("otra"))
                .andExpect(jsonPath("$[0].conOtra").value("retener-gt"));
        // entradas invalidas: resultado SPF desconocido y accion desconocida de la candidata
        web(post(base + "/simular"), a, Map.of("mensaje", Map.of("destinatarios", java.util.List.of("a@b.invalid"), "spf", "QUIZAS"))).andExpect(status().isBadRequest());
        web(post(base + "/simular"), a, Map.of("mensaje", mensaje, "candidata", Map.of("prioridad", 1, "accion", "BORRAR",
                "condiciones", Map.of("simbolos", java.util.List.of("GTUBE"))))).andExpect(status().isBadRequest());
        java.util.List<String> conNulo = new java.util.ArrayList<>(); conNulo.add(null);
        web(post(base + "/simular"), a, Map.of("mensaje", Map.of("destinatarios", conNulo))).andExpect(status().isBadRequest()); // null en una lista: 400, no 500
        // permisos: leer no basta para simular; la otra organizacion no ve la fuente
        web(post(base + "/simular"), admin(org, Permisos.FUENTES_LEER), Map.of("mensaje", mensaje)).andExpect(status().isForbidden());
        Admin ajeno = admin(otra);
        web(post(base + "/simular"), ajeno, Map.of("mensaje", mensaje)).andExpect(status().isNotFound());
        web(get(base + "/conflictos"), ajeno, null).andExpect(status().isNotFound());
    }
}
