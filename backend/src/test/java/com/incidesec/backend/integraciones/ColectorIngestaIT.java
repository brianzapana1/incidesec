package com.incidesec.backend.integraciones;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import com.incidesec.backend.agentes.repositorio.AgenteRepositorio;
import com.incidesec.backend.integraciones.repositorio.FuenteRepositorio;
import com.incidesec.backend.integraciones.servicio.ClaveApi;
import com.incidesec.backend.seguridad.IntegracionBase;
import com.incidesec.backend.seguridad.Permisos;
import com.incidesec.backend.seguridad.entidad.Rol;

import tools.jackson.databind.JsonNode;

/**
 * Endpoint maquina a maquina (D6) contra Incidesec_test CON credenciales_fuente real (V4 aplicada, D-DB-41). Ejercita HTTP real
 * sobre MockMvc: administracion de claves con sesion, ingesta con clave de API, separacion de ambas autenticaciones, aislamiento por
 * organizacion, idempotencia, concurrencia, revocacion, expiracion, rotacion, limites de tamano y de frecuencia, y auditoria sin
 * secretos. Los limites de frecuencia se bajan solo aqui (8 por credencial y minuto; 4 fallos por IP y minuto); cada peticion usa una
 * IP simulada distinta salvo la prueba de limite. Si V4 no esta aplicada, se omite (no se presenta como aprobada).
 */
@TestPropertySource(properties = { "incidesec.colector.max-peticiones-minuto=8", "incidesec.colector.max-fallos-ip-minuto=4" })
class ColectorIngestaIT extends IntegracionBase {

    private static final String FUENTES = "/api/integraciones/fuentes";
    private static final String ING = "/api/ingesta";

    @Autowired FuenteRepositorio fuentes;
    @Autowired AgenteRepositorio agentes;

    private record Admin(UsuarioPrueba usuario, String token) {
    }

    private void exigirV4() {
        Assumptions.assumeTrue(Boolean.TRUE.equals(jdbc.queryForObject("SELECT to_regclass('public.credenciales_fuente') IS NOT NULL", Boolean.class)),
                "V4 no esta aplicada en esta base: prueba omitida");
    }

    private Admin admin(OrgPrueba org) throws Exception {
        Rol rol = crearRol(org, "COLECTORES", Permisos.FUENTES_LEER, Permisos.FUENTES_GESTIONAR);
        UsuarioPrueba u = crearUsuario(org, rol);
        return new Admin(u, token(u));
    }

    private UUID fuente(OrgPrueba org, String tipo, boolean activa) {
        String modo = tipo.equals("WAZUH") ? "PULL" : "PUSH";
        return tx(() -> {
            UUID f = fuentes.insertar(org.id(), tipo, "f-" + aleatorio(), "Fuente colector IT", modo, null, "{}", "vault:it/ref", modo.equals("PULL") ? 60 : null);
            if (activa) fuentes.fijarActiva(org.id(), f, true);
            return f;
        });
    }

    private ResultActions sesion(MockHttpServletRequestBuilder req, Admin a, Object cuerpo) throws Exception {
        MockHttpServletRequestBuilder b = req.header("Authorization", "Bearer " + a.token());
        if (cuerpo != null) b = b.contentType(MediaType.APPLICATION_JSON).content(JSON.writeValueAsString(cuerpo));
        return mvc.perform(b);
    }

    private record Clave(UUID id, String completa, String publico, String secreto) {
    }

    private Clave crearClave(Admin a, UUID fuenteId, Integer expiraEnDias) throws Exception {
        Map<String, Object> c = new HashMap<>(Map.of("passwordActual", a.usuario().password()));
        if (expiraEnDias != null) c.put("expiraEnDias", expiraEnDias);
        return aClave(JSON.readTree(sesion(post(FUENTES + "/" + fuenteId + "/credenciales"), a, c).andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString()));
    }

    private static Clave aClave(JsonNode n) {
        String completa = n.get("claveApi").asString();
        ClaveApi.Presentada p = ClaveApi.analizar(completa).orElseThrow();
        return new Clave(UUID.fromString(n.get("id").asString()), completa, p.identificadorPublico(), p.secreto());
    }

    /** Peticion de colector con IP simulada propia (el limite por IP de una prueba no afecta a otra). */
    private ResultActions colector(String ruta, String clave, Object cuerpo, String ip) throws Exception {
        MockHttpServletRequestBuilder b = post(ING + ruta).contentType(MediaType.APPLICATION_JSON).with(r -> { r.setRemoteAddr(ip); return r; });
        if (clave != null) b = b.header(ClaveApi.CABECERA, clave);
        if (cuerpo != null) b = b.content(cuerpo instanceof String s ? s : JSON.writeValueAsString(cuerpo));
        return mvc.perform(b);
    }

    private ResultActions colector(String ruta, String clave, Object cuerpo) throws Exception {
        return colector(ruta, clave, cuerpo, ipAleatoria());
    }

    private static Map<String, Object> evento(String id) {
        return Map.of("identificadorExterno", id, "titulo", "Alerta " + id, "descripcion", "evento sintetico de prueba",
                "fechaEvento", Instant.now().minusSeconds(30).toString(), "severidadTecnica", 40);
    }

    @SafeVarargs
    private static Map<String, Object> lote(String idem, Map<String, Object>... eventos) {
        Map<String, Object> l = new HashMap<>();
        if (idem != null) l.put("idempotenciaClave", idem);
        l.put("eventos", List.of(eventos));
        return l;
    }

    private int senales(OrgPrueba org, String id) {
        return jdbc.queryForObject("SELECT count(*) FROM senales WHERE organizacion_id = ? AND identificador_externo = ?", Integer.class, org.id(), id);
    }

    private int auditoria(OrgPrueba org, String accion) {
        return jdbc.queryForObject("SELECT count(*) FROM eventos_auditoria WHERE organizacion_id = ? AND accion = ?", Integer.class, org.id(), accion);
    }

    @Test
    void laClaveSeMuestraUnaVezSoloSeGuardaSuHuellaYLasLecturasNoLaRevelan() throws Exception {
        exigirV4();
        OrgPrueba org = crearOrg();
        Admin a = admin(org);
        UUID f = fuente(org, "API", true);
        // reautenticacion incorrecta: 403 y no se crea nada
        sesion(post(FUENTES + "/" + f + "/credenciales"), a, Map.of("passwordActual", "incorrecta")).andExpect(status().isForbidden());
        assertEquals(0, jdbc.queryForObject("SELECT count(*) FROM credenciales_fuente WHERE organizacion_id = ?", Integer.class, org.id()));
        Clave k = crearClave(a, f, null);
        assertTrue(k.completa().startsWith("isc_"));
        var fila = jdbc.queryForMap("SELECT secreto_hash, identificador_publico, estado, creada_por FROM credenciales_fuente WHERE id = ?", k.id());
        assertEquals(ClaveApi.huella(k.secreto()), ((String) fila.get("secreto_hash")).trim());
        assertNotEquals(k.secreto(), fila.get("secreto_hash"));
        assertEquals(k.publico(), fila.get("identificador_publico"));
        assertEquals(a.usuario().id(), fila.get("creada_por"));
        // ninguna columna ni lectura contiene el secreto
        assertEquals(0, jdbc.queryForObject("SELECT count(*) FROM credenciales_fuente WHERE id = ? AND (identificador_publico || secreto_hash) LIKE ?", Integer.class,
                k.id(), "%" + k.secreto() + "%"));
        String lista = sesion(get(FUENTES + "/" + f + "/credenciales"), a, null).andExpect(status().isOk()).andExpect(jsonPath("$[0].estado").value("ACTIVA"))
                .andExpect(jsonPath("$[0].vigente").value(true)).andReturn().getResponse().getContentAsString();
        assertFalse(lista.contains(k.secreto()), "la lectura no revela el secreto");
        assertFalse(lista.contains(ClaveApi.huella(k.secreto())), "la lectura no revela la huella");
        assertFalse(lista.contains("claveApi"));
        // auditoria sin secretos
        assertEquals(1, auditoria(org, "CREDENCIAL_FUENTE_CREADA"));
        assertEquals(0, jdbc.queryForObject("SELECT count(*) FROM eventos_auditoria WHERE organizacion_id = ? AND (coalesce(antes::text,'') || coalesce(despues::text,'')) LIKE ?",
                Integer.class, org.id(), "%" + k.secreto() + "%"));
        assertEquals(0, jdbc.queryForObject("SELECT count(*) FROM eventos_auditoria WHERE organizacion_id = ? AND (coalesce(antes::text,'') || coalesce(despues::text,'')) LIKE ?",
                Integer.class, org.id(), "%" + a.usuario().password() + "%"));
    }

    @Test
    void soloLasFuentesPushTienenClaveYSeExigePermisoYSeAislaPorOrganizacion() throws Exception {
        exigirV4();
        OrgPrueba orgA = crearOrg();
        OrgPrueba orgB = crearOrg();
        Admin a = admin(orgA);
        Admin b = admin(orgB);
        UUID wazuh = fuente(orgA, "WAZUH", true);
        sesion(post(FUENTES + "/" + wazuh + "/credenciales"), a, Map.of("passwordActual", a.usuario().password())).andExpect(status().isConflict())
                .andExpect(jsonPath("$.codigo").value("FUENTE_NO_PUSH"));
        UUID api = fuente(orgA, "API", true);
        Clave k = crearClave(a, api, null);
        // otra organizacion: la fuente y la credencial no existen para ella
        sesion(get(FUENTES + "/" + api + "/credenciales"), b, null).andExpect(status().isNotFound());
        sesion(post(FUENTES + "/" + api + "/credenciales"), b, Map.of("passwordActual", b.usuario().password())).andExpect(status().isNotFound());
        sesion(post(FUENTES + "/" + api + "/credenciales/" + k.id() + "/revocar"), b, Map.of("passwordActual", b.usuario().password())).andExpect(status().isNotFound());
        sesion(post(FUENTES + "/" + api + "/credenciales/" + k.id() + "/rotar"), b, Map.of("passwordActual", b.usuario().password())).andExpect(status().isNotFound());
        // sin permiso FUENTES_GESTIONAR: 403; sin sesion: 401
        Rol soloLeer = crearRol(orgA, "LECTOR", Permisos.FUENTES_LEER);
        UsuarioPrueba u = crearUsuario(orgA, soloLeer);
        Admin lector = new Admin(u, token(u));
        sesion(get(FUENTES + "/" + api + "/credenciales"), lector, null).andExpect(status().isOk());
        sesion(post(FUENTES + "/" + api + "/credenciales"), lector, Map.of("passwordActual", u.password())).andExpect(status().isForbidden());
        mvc.perform(get(FUENTES + "/" + api + "/credenciales")).andExpect(status().isUnauthorized());
        // la credencial sigue vigente: nadie ajeno pudo tocarla
        colector("/eventos", k.completa(), lote(null, evento("ok-" + aleatorio()))).andExpect(status().isOk());
        // entradas invalidas
        sesion(post(FUENTES + "/" + api + "/credenciales"), a, Map.of("passwordActual", a.usuario().password(), "expiraEnDias", 9999)).andExpect(status().isBadRequest());
    }

    @Test
    void ingestaConClaveValidaUsaLaOrganizacionDeLaCredencialNuncaLaDelCuerpo() throws Exception {
        exigirV4();
        OrgPrueba orgA = crearOrg();
        OrgPrueba orgB = crearOrg();
        Admin a = admin(orgA);
        UUID f = fuente(orgA, "API", true);
        Clave k = crearClave(a, f, null);
        String id = "al-" + aleatorio();
        Map<String, Object> ev = new HashMap<>(evento(id));
        ev.put("organizacionId", orgB.id().toString()); // intento de suplantar otra organizacion
        ev.put("dominio", orgB.dominio());
        Map<String, Object> l = new HashMap<>(lote(null, ev));
        l.put("organizacionId", orgB.id().toString());
        l.put("fuenteId", UUID.randomUUID().toString());
        colector("/eventos", k.completa(), l).andExpect(status().isOk()).andExpect(jsonPath("$.estado").value("COMPLETADA"))
                .andExpect(jsonPath("$.registrados").value(1)).andExpect(jsonPath("$.resultados[0].resultado").value("REGISTRADA"));
        assertEquals(1, senales(orgA, id));
        assertEquals(0, senales(orgB, id), "la organizacion del cuerpo se ignora");
        var s = jdbc.queryForMap("SELECT estado, fuente_tipo FROM senales WHERE organizacion_id = ? AND identificador_externo = ?", orgA.id(), id);
        assertEquals("PENDIENTE", s.get("estado"));
        assertEquals("API", s.get("fuente_tipo"));
        assertEquals(1, jdbc.queryForObject("SELECT count(*) FROM eventos_auditoria WHERE organizacion_id = ? AND accion = 'INGESTA_REGISTRADA' AND actor_id IS NULL", Integer.class, orgA.id()));
        assertEquals(0, jdbc.queryForObject("SELECT count(*) FROM eventos_auditoria WHERE organizacion_id = ? AND accion = 'INGESTA_REGISTRADA'", Integer.class, orgB.id()));
        // ultimo uso registrado
        assertTrue(jdbc.queryForObject("SELECT ultimo_uso_at IS NOT NULL FROM credenciales_fuente WHERE id = ?", Boolean.class, k.id()));
    }

    @Test
    void credencialesInvalidasRevocadasVencidasOConFuenteInactivaRecibenElMismo401() throws Exception {
        exigirV4();
        OrgPrueba org = crearOrg();
        Admin a = admin(org);
        UUID f = fuente(org, "API", true);
        Clave k = crearClave(a, f, null);
        String cuerpo = JSON.writeValueAsString(lote(null, evento("x-" + aleatorio())));
        List<String> malas = new ArrayList<>();
        malas.add(null); // sin cabecera
        malas.add("");
        malas.add("basura");
        malas.add("Bearer " + k.completa()); // no es la forma
        malas.add("isc_" + k.publico() + "." + ClaveApi.generar().secreto()); // identificador real, secreto erroneo
        malas.add(ClaveApi.generar().completa()); // identificador desconocido
        for (String mala : malas) {
            colector("/eventos", mala, cuerpo).andExpect(status().isUnauthorized()).andExpect(jsonPath("$.codigo").value("CLAVE_API_INVALIDA"));
        }
        // la sesion web NO sirve en el endpoint del colector
        mvc.perform(post(ING + "/eventos").header("Authorization", "Bearer " + a.token()).contentType(MediaType.APPLICATION_JSON).content(cuerpo))
                .andExpect(status().isUnauthorized());
        // la clave de API NO sirve en la API de la aplicacion
        mvc.perform(get(FUENTES).header(ClaveApi.CABECERA, k.completa())).andExpect(status().isUnauthorized());
        // vencida: la fecha de expiracion la fija el servidor; se fuerza hacia el pasado respetando el CHECK
        Clave vencida = crearClave(a, f, 1);
        jdbc.update("UPDATE credenciales_fuente SET creada_at = now() - interval '3 days', expira_at = now() - interval '1 day' WHERE id = ?", vencida.id());
        colector("/eventos", vencida.completa(), cuerpo).andExpect(status().isUnauthorized()).andExpect(jsonPath("$.codigo").value("CLAVE_API_INVALIDA"));
        // revocada
        sesion(post(FUENTES + "/" + f + "/credenciales/" + k.id() + "/revocar"), a, Map.of("passwordActual", a.usuario().password())).andExpect(status().isOk())
                .andExpect(jsonPath("$.estado").value("REVOCADA"));
        colector("/eventos", k.completa(), cuerpo).andExpect(status().isUnauthorized());
        sesion(post(FUENTES + "/" + f + "/credenciales/" + k.id() + "/revocar"), a, Map.of("passwordActual", a.usuario().password())).andExpect(status().isConflict());
        // fuente desactivada: una credencial vigente deja de servir
        Clave k2 = crearClave(a, f, null);
        colector("/eventos", k2.completa(), cuerpo).andExpect(status().isOk());
        jdbc.update("UPDATE fuentes_integracion SET activa = FALSE WHERE organizacion_id = ? AND id = ?", org.id(), f);
        colector("/eventos", k2.completa(), cuerpo).andExpect(status().isUnauthorized());
        // un fallo con una credencial CONOCIDA se audita como maximo una vez por minuto POR credencial (k, la vencida y k2 = 3; los
        // intentos con formato malo o identificador desconocido no se auditan: no hay organizacion que atribuir) y sin secretos
        assertEquals(3, auditoria(org, "COLECTOR_AUTENTICACION_FALLIDA"));
        assertEquals(0, jdbc.queryForObject("SELECT count(*) FROM eventos_auditoria WHERE organizacion_id = ? AND (coalesce(antes::text,'') || coalesce(despues::text,'')) LIKE ?",
                Integer.class, org.id(), "%" + k.secreto() + "%"));
    }

    @Test
    void laClaveDeUnTipoNoSirveParaOtroContrato() throws Exception {
        exigirV4();
        OrgPrueba org = crearOrg();
        Admin a = admin(org);
        Clave api = crearClave(a, fuente(org, "API", true), null);
        Clave correo = crearClave(a, fuente(org, "CORREO", true), null);
        colector("/correo", api.completa(), Map.of("eventos", List.of(Map.of("smtpQueueId", "Q1")))).andExpect(status().isForbidden())
                .andExpect(jsonPath("$.codigo").value("FUENTE_NO_AUTORIZADA"));
        colector("/eventos", correo.completa(), lote(null, evento("x-" + aleatorio()))).andExpect(status().isForbidden())
                .andExpect(jsonPath("$.codigo").value("FUENTE_NO_AUTORIZADA"));
        // la fuente de correo si procesa su contrato (un evento valido de gateway)
        String cola = "SINT" + aleatorio();
        Map<String, Object> ev = new HashMap<>();
        ev.put("smtpQueueId", cola);
        ev.put("destinatario", "d@lab.invalid");
        ev.put("fase", "FILTRADO");
        ev.put("fechaEvento", Instant.now().minusSeconds(5).toString());
        ev.put("puntuacionRspamd", 2);
        ev.put("accionRspamd", "no action");
        colector("/correo", correo.completa(), Map.of("eventos", List.of(ev))).andExpect(status().isOk()).andExpect(jsonPath("$.registrados").value(1));
        assertEquals(1, jdbc.queryForObject("SELECT count(*) FROM senales_correo WHERE organizacion_id = ? AND smtp_queue_id = ?", Integer.class, org.id(), cola));
    }

    @Test
    void idempotenciaDeLoteYDeduplicacionPorIdentificadorExterno() throws Exception {
        exigirV4();
        OrgPrueba org = crearOrg();
        Clave k = crearClave(admin(org), fuente(org, "API", true), null);
        String id = "dup-" + aleatorio();
        String idem = "lote-" + aleatorio();
        colector("/eventos", k.completa(), lote(idem, evento(id))).andExpect(status().isOk()).andExpect(jsonPath("$.repetida").value(false))
                .andExpect(jsonPath("$.registrados").value(1));
        colector("/eventos", k.completa(), lote(idem, evento(id))).andExpect(status().isOk()).andExpect(jsonPath("$.repetida").value(true))
                .andExpect(jsonPath("$.registrados").value(1));
        colector("/eventos", k.completa(), lote(null, evento(id))).andExpect(status().isOk()).andExpect(jsonPath("$.resultados[0].resultado").value("DUPLICADA"));
        assertEquals(1, senales(org, id));
        // una entrada invalida se rechaza con 400 sin tocar datos; los eventos incorrectos se rechazan uno por uno
        colector("/eventos", k.completa(), "{\"eventos\":[]}").andExpect(status().isBadRequest());
        colector("/eventos", k.completa(), "no es json").andExpect(status().isBadRequest());
        colector("/eventos", k.completa(), lote(null, Map.of("titulo", "sin identificador"))).andExpect(status().isOk())
                .andExpect(jsonPath("$.resultados[0].resultado").value("RECHAZADA")).andExpect(jsonPath("$.resultados[0].motivo").value("SIN_IDENTIFICADOR"));
    }

    @Test
    void peticionesConcurrentesConElMismoEventoRegistranUnaSolaSenal() throws Exception {
        exigirV4();
        OrgPrueba org = crearOrg();
        Clave k = crearClave(admin(org), fuente(org, "API", true), null);
        String id = "conc-" + aleatorio();
        String cuerpo = JSON.writeValueAsString(lote(null, evento(id)));
        int hilos = 6;
        ExecutorService pool = Executors.newFixedThreadPool(hilos);
        CountDownLatch salida = new CountDownLatch(1);
        List<Future<String>> res = new ArrayList<>();
        for (int i = 0; i < hilos; i++) {
            res.add(pool.submit(() -> {
                salida.await();
                String r = colector("/eventos", k.completa(), cuerpo, "10.9.9." + (1 + (int) (Math.random() * 250))).andReturn().getResponse().getContentAsString();
                return JSON.readTree(r).get("resultados").get(0).get("resultado").asString();
            }));
        }
        salida.countDown();
        int registradas = 0;
        int duplicadas = 0;
        for (Future<String> f : res) {
            String r = f.get();
            if (r.equals("REGISTRADA")) registradas++;
            else if (r.equals("DUPLICADA")) duplicadas++;
        }
        pool.shutdown();
        assertEquals(1, registradas);
        assertEquals(hilos - 1, duplicadas);
        assertEquals(1, senales(org, id));
    }

    @Test
    void rotacionConSolapamientoLimiteDeVigentesYRevocacionDeLaAnterior() throws Exception {
        exigirV4();
        OrgPrueba org = crearOrg();
        Admin a = admin(org);
        UUID f = fuente(org, "API", true);
        Clave vieja = crearClave(a, f, null);
        String cuerpo = JSON.writeValueAsString(lote(null, evento("r-" + aleatorio())));
        Clave nueva = aClave(JSON.readTree(sesion(post(FUENTES + "/" + f + "/credenciales/" + vieja.id() + "/rotar"), a,
                Map.of("passwordActual", a.usuario().password(), "solapamientoHoras", 24)).andExpect(status().isCreated()).andReturn().getResponse().getContentAsString()));
        assertNotEquals(vieja.publico(), nueva.publico());
        // solapamiento: las dos claves sirven; la anterior ya tiene una fecha de expiracion
        colector("/eventos", vieja.completa(), cuerpo).andExpect(status().isOk());
        colector("/eventos", nueva.completa(), cuerpo).andExpect(status().isOk());
        assertTrue(jdbc.queryForObject("SELECT expira_at IS NOT NULL AND expira_at > now() FROM credenciales_fuente WHERE id = ?", Boolean.class, vieja.id()));
        // limite: con dos vigentes no se crea ni se rota una tercera
        sesion(post(FUENTES + "/" + f + "/credenciales"), a, Map.of("passwordActual", a.usuario().password())).andExpect(status().isConflict())
                .andExpect(jsonPath("$.codigo").value("LIMITE_CREDENCIALES"));
        sesion(post(FUENTES + "/" + f + "/credenciales/" + nueva.id() + "/rotar"), a, Map.of("passwordActual", a.usuario().password())).andExpect(status().isConflict());
        // se revoca la anterior: deja de servir; la nueva sigue
        sesion(post(FUENTES + "/" + f + "/credenciales/" + vieja.id() + "/revocar"), a, Map.of("passwordActual", a.usuario().password())).andExpect(status().isOk());
        colector("/eventos", vieja.completa(), cuerpo).andExpect(status().isUnauthorized());
        colector("/eventos", nueva.completa(), cuerpo).andExpect(status().isOk());
        // rotacion sin solapamiento: la anterior se revoca de inmediato
        Clave tercera = aClave(JSON.readTree(sesion(post(FUENTES + "/" + f + "/credenciales/" + nueva.id() + "/rotar"), a,
                Map.of("passwordActual", a.usuario().password(), "solapamientoHoras", 0)).andExpect(status().isCreated()).andReturn().getResponse().getContentAsString()));
        colector("/eventos", nueva.completa(), cuerpo).andExpect(status().isUnauthorized());
        colector("/eventos", tercera.completa(), cuerpo).andExpect(status().isOk());
        assertEquals(1, auditoria(org, "CREDENCIAL_FUENTE_CREADA"));
        assertEquals(2, auditoria(org, "CREDENCIAL_FUENTE_ROTADA"));
        assertEquals(1, auditoria(org, "CREDENCIAL_FUENTE_REVOCADA"));
    }

    @Test
    void limitesDeTamanoDeCuerpoYDeFrecuencia() throws Exception {
        exigirV4();
        OrgPrueba org = crearOrg();
        Clave k = crearClave(admin(org), fuente(org, "API", true), null);
        // cuerpo mayor al maximo: 413 sin leerlo ni autenticar; sin Content-Length: 411
        String gordo = " ".repeat(2 * 1024 * 1024 + 10);
        colector("/eventos", k.completa(), gordo).andExpect(status().is(413)).andExpect(jsonPath("$.codigo").value("CUERPO_DEMASIADO_GRANDE"));
        mvc.perform(post(ING + "/eventos").header(ClaveApi.CABECERA, k.completa()).contentType(MediaType.APPLICATION_JSON)).andExpect(status().is(411));
        // frecuencia por credencial: 8 por minuto en esta prueba
        String ip = ipAleatoria();
        int ok = 0;
        int limitadas = 0;
        for (int i = 0; i < 12; i++) {
            int s = colector("/eventos", k.completa(), lote(null, evento("f-" + aleatorio())), ip).andReturn().getResponse().getStatus();
            if (s == 200) ok++;
            else if (s == 429) limitadas++;
        }
        assertEquals(8, ok);
        assertEquals(4, limitadas);
        colector("/eventos", k.completa(), lote(null, evento("f-" + aleatorio())), ip).andExpect(status().isTooManyRequests())
                .andExpect(jsonPath("$.codigo").value("DEMASIADAS_PETICIONES")).andExpect(header().exists("Retry-After"));
        // fallos de autenticacion por IP: tras 4, incluso una clave correcta desde esa IP espera
        String ipMala = ipAleatoria();
        for (int i = 0; i < 4; i++) colector("/eventos", ClaveApi.generar().completa(), "{}", ipMala).andExpect(status().isUnauthorized());
        colector("/eventos", ClaveApi.generar().completa(), "{}", ipMala).andExpect(status().isTooManyRequests()).andExpect(jsonPath("$.codigo").value("DEMASIADOS_INTENTOS"));
        // una clave VALIDA desde esa misma IP no se bloquea (el bloqueo solo afecta al camino de fallo)
        Clave valida = crearClave(admin(org), fuente(org, "API", true), null);
        colector("/eventos", valida.completa(), lote(null, evento("ip-" + aleatorio())), ipMala).andExpect(status().isOk());
        // Transfer-Encoding no se acepta (el tamano solo se acota con Content-Length)
        mvc.perform(post(ING + "/eventos").header(ClaveApi.CABECERA, valida.completa()).header("Transfer-Encoding", "chunked")
                .contentType(MediaType.APPLICATION_JSON).content("{}").with(r -> { r.setRemoteAddr(ipAleatoria()); return r; })).andExpect(status().is(411));
    }

    @Test
    void unaOrganizacionInactivaDejaDeAceptarIngesta() throws Exception {
        exigirV4();
        OrgPrueba org = crearOrg();
        Clave k = crearClave(admin(org), fuente(org, "API", true), null);
        colector("/eventos", k.completa(), lote(null, evento("o-" + aleatorio()))).andExpect(status().isOk());
        jdbc.update("UPDATE organizaciones SET activa = FALSE WHERE id = ?", org.id());
        colector("/eventos", k.completa(), lote(null, evento("o-" + aleatorio()))).andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.codigo").value("CLAVE_API_INVALIDA"));
    }

    @Test
    void elMapeoDeAgentesWazuhSoloLoDaUnaVinculacionAprobadaDeEsaFuenteYOrganizacion() throws Exception {
        exigirV4();
        Assumptions.assumeTrue(agentes.disponible(), "V5 no aplicada");
        OrgPrueba orgA = crearOrg();
        OrgPrueba orgB = crearOrg();
        UsuarioPrueba u = crearUsuario(orgA, crearRol(orgA, "AG", Permisos.AGENTES_APROBAR));
        UUID f = fuente(orgA, "WAZUH", true);
        UUID fb = fuente(orgB, "WAZUH", true);
        UUID id = tx(() -> agentes.insertar(orgA.id(), f, null, "007", "pc-contabilidad", u.id()));
        assertFalse(agentes.agenteAprobado(orgA.id(), f, "007"), "solicitado no es aprobado");
        tx(() -> { agentes.aprobar(orgA.id(), id, "007", u.id()); return null; });
        assertTrue(agentes.agenteAprobado(orgA.id(), f, "007"));
        assertFalse(agentes.agenteAprobado(orgA.id(), f, "008"), "otro id tecnico");
        assertFalse(agentes.agenteAprobado(orgB.id(), f, "007"), "otra organizacion");
        assertFalse(agentes.agenteAprobado(orgB.id(), fb, "007"), "otra fuente de otra organizacion");
        assertFalse(agentes.agenteAprobado(orgA.id(), fb, "007"), "otra fuente");
        // el nombre del equipo (hostname) no atribuye nada
        assertFalse(agentes.agenteAprobado(orgA.id(), f, "pc-contabilidad"));
    }
}
