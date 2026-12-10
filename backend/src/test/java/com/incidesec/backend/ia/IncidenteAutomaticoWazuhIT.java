package com.incidesec.backend.ia;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import com.incidesec.backend.integraciones.repositorio.FuenteRepositorio;
import com.incidesec.backend.integraciones.servicio.IncidenteAutomaticoWazuh;
import com.incidesec.backend.integraciones.servicio.IncidenteAutomaticoWazuh.Resultado;
import com.incidesec.backend.seguridad.IntegracionBase;
import com.incidesec.backend.seguridad.Permisos;

/**
 * Creacion automatica de incidentes desde senales de Wazuh contra PostgreSQL real (base desechable) y un DOBLE del servicio de IA (StubIa; el servicio Python real se prueba aparte).
 * Cubre: criterio de severidad, clasificacion de IA1, incidente NUEVO sin responsable y pendiente de revision humana, trazabilidad, agrupacion/deduplicacion, abstencion, fuente sin
 * automatizacion, aislamiento entre organizaciones y que NUNCA se cierra, descarta ni contiene. Datos SINTETICOS; el modelo del doble es BORRADOR (solo laboratorio).
 */
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
class IncidenteAutomaticoWazuhIT extends IntegracionBase {

    @DynamicPropertySource
    static void propiedades(DynamicPropertyRegistry r) {
        int puerto = StubIa.iniciar();
        r.add("incidesec.ia.habilitada", () -> "true");
        r.add("incidesec.ia.url", () -> "http://127.0.0.1:" + puerto);
        r.add("incidesec.ia.timeout-ms", () -> "1000");
        r.add("incidesec.ia.token", () -> "token-de-prueba-it");
        r.add("incidesec.wazuh.incidentes-automaticos.permitir-no-validado", () -> "true");
        r.add("incidesec.wazuh.incidentes-automaticos.intervalo-ms", () -> "3600000"); // el ciclo programado no interfiere: la prueba llama a procesarLote
        r.add("spring.datasource.hikari.maximum-pool-size", () -> "4");
    }

    @Autowired IncidenteAutomaticoWazuh servicio;
    @Autowired FuenteRepositorio fuentes;

    @BeforeEach
    void limpiar() {
        StubIa.reiniciar();
        StubIa.versionModelo = "stub-wz-" + aleatorio();
    }

    /** Organizacion con usuario activo, categorias y una fuente WAZUH con la automatizacion encendida (o no). */
    private record Entorno(OrgPrueba org, UUID fuente, UUID responsable) {
    }

    private Entorno entorno(boolean automatizar) throws Exception {
        OrgPrueba org = crearOrg();
        UsuarioPrueba u = crearUsuario(org, crearRol(org, "AUTO", Permisos.INCIDENTES_LEER));
        jdbc.update("INSERT INTO categorias_incidente (organizacion_id, codigo, nombre) VALUES (?, 'PHISHING', 'Phishing')", org.id());
        String cfg = automatizar ? "{\"incidentesAutomaticos\":true,\"incidentesCreadoPor\":\"" + u.id() + "\",\"incidentesSeveridadMinima\":\"70\"}" : "{}";
        UUID f = tx(() -> {
            UUID id = fuentes.insertar(org.id(), "WAZUH", "wz-" + aleatorio(), "Wazuh IT", "PULL", "https://wazuh.it.example:9443", cfg, "vault:it/wz", 3600);
            fuentes.fijarActiva(org.id(), id, true);
            return id;
        });
        return new Entorno(org, f, u.id());
    }

    private UUID senal(Entorno e, String titulo, int severidad, String regla, String agente) {
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO senales (id, organizacion_id, fuente_tipo, identificador_externo, titulo, descripcion, fecha_evento, severidad_tecnica, estado) VALUES (?, ?, 'WAZUH', ?, ?, ?, now(), ?, 'PENDIENTE')",
                id, e.org().id(), "ext-" + id, titulo, "Intentos de autenticacion fallidos observados por Wazuh en el equipo", severidad);
        jdbc.update("INSERT INTO senales_wazuh (organizacion_id, senal_id, fuente_id, wazuh_alert_id, wazuh_rule_id, wazuh_rule_level, wazuh_agent_id, wazuh_agent_name) VALUES (?, ?, ?, ?, ?, 10, ?, 'windows-escritorio')",
                e.org().id(), id, e.fuente(), "al-" + id, regla, agente);
        return id;
    }

    private String estadoSenal(UUID s) {
        return jdbc.queryForObject("SELECT estado FROM senales WHERE id = ?", String.class, s);
    }

    private long incidentes(OrgPrueba o) {
        return jdbc.queryForObject("SELECT count(*) FROM incidentes WHERE organizacion_id = ?", Long.class, o.id());
    }

    private List<Resultado> deLaOrg(List<Resultado> r, UUID... senales) {
        List<UUID> ids = List.of(senales);
        return r.stream().filter(x -> ids.contains(x.senalId())).toList();
    }

    @Test
    void unaAlertaGraveClasificadaCreaUnIncidenteNuevoPendienteDeRevisionHumanaConTrazabilidad() throws Exception {
        Entorno e = entorno(true);
        UUID s = senal(e, "Multiple Windows logon failures", 85, "60250", "001");
        var r = deLaOrg(servicio.procesarLote(), s);
        assertEquals(1, r.size());
        assertEquals("CREADO", r.get(0).estado());
        UUID inc = r.get(0).incidenteId();
        assertEquals("NUEVO", jdbc.queryForObject("SELECT estado FROM incidentes WHERE id = ?", String.class, inc)); // no confirmado: la IA no avanza el estado
        assertEquals(null, jdbc.queryForObject("SELECT responsable_id FROM incidentes WHERE id = ?", UUID.class, inc)); // sin responsable: lo asigna una persona
        assertEquals("ASOCIADA", estadoSenal(s));
        String d = jdbc.queryForObject("SELECT descripcion FROM incidentes WHERE id = ?", String.class, inc);
        assertTrue(d.contains("PENDIENTE DE REVISION HUMANA") && d.contains("no demuestra un acceso exitoso") && d.contains("60250") && d.contains("001") && d.contains("BORRADOR"), d);
        assertTrue(d.contains("Clave de agrupacion: wazuh|001|60250"));
        assertEquals(inc, jdbc.queryForObject("SELECT incidente_id FROM incidente_senal WHERE organizacion_id = ? AND senal_id = ?", UUID.class, e.org().id(), s));
        assertEquals(1, jdbc.queryForObject("SELECT count(*) FROM eventos_auditoria WHERE organizacion_id = ? AND accion = 'WAZUH_INCIDENTE_AUTOMATICO' AND entidad_id = ?", Long.class, e.org().id(), s));
        assertEquals(inc, jdbc.queryForObject("SELECT id FROM incidentes WHERE organizacion_id = ? AND categoria_id IS NOT NULL", UUID.class, e.org().id())); // categoria de la organizacion segun IA1
        assertEquals(1, incidentes(e.org()));
    }

    @Test
    void repetirLaConsultaNoDuplicaYLaMismaAlertaDelMismoAgenteSeAgrupa() throws Exception {
        Entorno e = entorno(true);
        UUID a = senal(e, "Multiple Windows logon failures", 85, "60250", "001");
        deLaOrg(servicio.procesarLote(), a);
        assertTrue(deLaOrg(servicio.procesarLote(), a).isEmpty(), "una senal ya procesada no se vuelve a evaluar");
        UUID b = senal(e, "Multiple Windows logon failures", 90, "60250", "001"); // mismo agente y regla, dentro de 24 h
        var r = deLaOrg(servicio.procesarLote(), b);
        assertEquals("AGRUPADO", r.get(0).estado());
        assertEquals(1, incidentes(e.org()), "no se crea un segundo incidente");
        assertEquals(2, jdbc.queryForObject("SELECT count(*) FROM incidente_senal WHERE organizacion_id = ?", Long.class, e.org().id()));
        UUID otroAgente = senal(e, "Multiple Windows logon failures", 90, "60250", "002"); // otro agente: incidente distinto
        assertEquals("CREADO", deLaOrg(servicio.procesarLote(), otroAgente).get(0).estado());
        assertEquals(2, incidentes(e.org()));
    }

    private UUID fallo(Entorno e, String agente) {
        UUID s = senal(e, "Inicio de sesion fallido", 47, "60122", agente);
        jdbc.update("UPDATE senales_wazuh SET windows_event_id = '4625', wazuh_rule_level = 5 WHERE organizacion_id = ? AND senal_id = ?", e.org().id(), s);
        return s;
    }

    @Test
    void cincoFallosDeAutenticacionDelMismoAgenteCreanUnSoloIncidenteSinDependerDeIa1() throws Exception {
        Entorno e = entorno(true);
        StubIa.MODOS.put("/v1/clasificar", StubIa.Modo.ABSTENCION); // la abstencion de IA 1 no anula la evidencia tecnica
        UUID[] f = new UUID[5];
        for (int i = 0; i < 4; i++) f[i] = fallo(e, "009");
        assertEquals(0, deLaOrg(servicio.procesarLote(), f[0], f[1], f[2], f[3]).stream().filter(x -> x.incidenteId() != null).count(), "4 fallos: relevantes, pero aun no incidente");
        assertEquals(0, incidentes(e.org()));
        f[4] = fallo(e, "009");
        var r = deLaOrg(servicio.procesarLote(), f[4]);
        assertEquals("CREADO", r.get(0).estado());
        assertEquals(1, incidentes(e.org()), "un incidente, no uno por alerta");
        UUID inc = r.get(0).incidenteId();
        assertEquals("NUEVO", jdbc.queryForObject("SELECT estado FROM incidentes WHERE id = ?", String.class, inc));
        assertEquals(5, jdbc.queryForObject("SELECT count(*) FROM incidente_senal WHERE organizacion_id = ? AND incidente_id = ?", Long.class, e.org().id(), inc), "los 5 fallos de la correlacion quedan asociados");
        String d = jdbc.queryForObject("SELECT descripcion FROM incidentes WHERE id = ?", String.class, inc);
        assertTrue(d.contains("FALLOS_AUTENTICACION_REPETIDOS") && d.contains("PENDIENTE DE REVISION HUMANA") && d.contains("no prueban un acceso exitoso") && d.contains("relevancia-senales-v1"), d);
        // otro agente con 4 fallos no cruza el umbral; la sexta alerta del mismo agente se agrupa en el incidente abierto
        for (int i = 0; i < 4; i++) fallo(e, "010");
        servicio.procesarLote();
        assertEquals(1, incidentes(e.org()));
        UUID sexta = fallo(e, "009");
        assertEquals("AGRUPADO", deLaOrg(servicio.procesarLote(), sexta).get(0).estado());
        assertEquals(1, incidentes(e.org()));
    }

    private UUID falloDe(Entorno e, String agente, String cuentaHash) {
        UUID s = fallo(e, agente);
        jdbc.update("UPDATE senales_wazuh SET detalle_tecnico = jsonb_build_object('cuentaHash', ?::text) WHERE organizacion_id = ? AND senal_id = ?", cuentaHash, e.org().id(), s);
        return s;
    }

    @Test
    void losFallosDeCuentasDistintasDelMismoAgenteNoSeMezclanParaCrearIncidente() throws Exception {
        Entorno e = entorno(true);
        StubIa.MODOS.put("/v1/clasificar", StubIa.Modo.ABSTENCION);
        for (int i = 0; i < 4; i++) { falloDe(e, "020", "aaaaaaaaaaaaaaaa"); falloDe(e, "020", "bbbbbbbbbbbbbbbb"); } // 8 fallos del agente, pero 4 + 4 por cuenta
        servicio.procesarLote();
        assertEquals(0, incidentes(e.org()), "ninguna cuenta llega a 5 por si sola");
        UUID quinta = falloDe(e, "020", "aaaaaaaaaaaaaaaa");
        var r = deLaOrg(servicio.procesarLote(), quinta);
        assertEquals("CREADO", r.get(0).estado());
        assertEquals(5, jdbc.queryForObject("SELECT count(*) FROM incidente_senal WHERE organizacion_id = ? AND incidente_id = ?", Long.class, e.org().id(), r.get(0).incidenteId()),
                "solo los fallos de LA MISMA cuenta entran al incidente");
    }

    @Test
    void laReglaCorrelacionadaDeWazuhAgrupaEnElMismoIncidenteQueLosFallosQueLaComponen() throws Exception {
        Entorno e = entorno(true);
        StubIa.MODOS.put("/v1/clasificar", StubIa.Modo.ABSTENCION);
        for (int i = 0; i < 5; i++) fallo(e, "030");
        servicio.procesarLote();
        assertEquals(1, incidentes(e.org()));
        UUID correlada = senal(e, "Multiple Windows Logon Failures", 67, "60204", "030");
        assertEquals("AGRUPADO", deLaOrg(servicio.procesarLote(), correlada).get(0).estado());
        assertEquals(1, incidentes(e.org()), "la alerta correlacionada no duplica el incidente ni cuenta dos veces los mismos eventos");
    }

    @Test
    void unaDeteccionDeDefenderConNombreDeAmenazaCreaIncidentePeroUnEscaneoNo() throws Exception {
        Entorno e = entorno(true);
        StubIa.MODOS.put("/v1/clasificar", StubIa.Modo.ABSTENCION);
        UUID escaneo = senal(e, "Windows Defender: Antimalware scan started", 20, "62107", "001");
        assertNotEquals("CREADO", deLaOrg(servicio.procesarLote(), escaneo).get(0).estado());
        UUID det = senal(e, "Windows Defender: malware detected", 60, "62123", "001");
        jdbc.update("UPDATE senales_wazuh SET defender_amenaza = 'Trojan:Win32/Prueba' WHERE organizacion_id = ? AND senal_id = ?", e.org().id(), det);
        var r = deLaOrg(servicio.procesarLote(), det);
        assertEquals("CREADO", r.get(0).estado());
        assertTrue(jdbc.queryForObject("SELECT descripcion FROM incidentes WHERE id = ?", String.class, r.get(0).incidenteId()).contains("DEFENDER_DETECCION"));
        assertEquals(1, incidentes(e.org()));
    }

    @Test
    void severidadBajaOAbstencionNoCreanNadaYLaSenalSigueParaRevisionHumana() throws Exception {
        Entorno e = entorno(true);
        UUID baja = senal(e, "Evento de bajo nivel", 30, "5501", "001");
        assertEquals("SEVERIDAD_INSUFICIENTE", deLaOrg(servicio.procesarLote(), baja).get(0).motivo());
        assertEquals("PENDIENTE", estadoSenal(baja));
        StubIa.MODOS.put("/v1/clasificar", StubIa.Modo.ABSTENCION);
        UUID dudosa = senal(e, "Evento ambiguo", 90, "60109", "001");
        var r = deLaOrg(servicio.procesarLote(), dudosa);
        assertEquals("ABSTENCION_O_SIN_CATEGORIA", r.get(0).motivo());
        assertEquals("PENDIENTE", estadoSenal(dudosa));
        assertEquals(0, incidentes(e.org()));
        assertTrue(servicio.procesarLote().stream().noneMatch(x -> x.senalId().equals(baja) || x.senalId().equals(dudosa)), "lo evaluado y omitido no se reevalua");
    }

    @Test
    void sinModeloOConFalloDeIaNoSeCreaNiSeAnotaYSeReintenta() throws Exception {
        Entorno e = entorno(true);
        UUID s = senal(e, "Multiple Windows logon failures", 85, "60250", "001");
        for (StubIa.Modo m : new StubIa.Modo[] { StubIa.Modo.SIN_MODELO, StubIa.Modo.ERROR_500, StubIa.Modo.MALFORMADO, StubIa.Modo.CAIDO }) {
            StubIa.MODOS.put("/v1/clasificar", m);
            assertTrue(deLaOrg(servicio.procesarLote(), s).isEmpty(), m.name());
            assertEquals("PENDIENTE", estadoSenal(s), m.name());
            assertEquals(0, jdbc.queryForObject("SELECT count(*) FROM eventos_auditoria WHERE organizacion_id = ? AND accion = 'WAZUH_AUTOMATIZACION_EVALUADA'", Long.class, e.org().id()), m.name());
        }
        StubIa.MODOS.remove("/v1/clasificar");
        assertEquals("CREADO", deLaOrg(servicio.procesarLote(), s).get(0).estado()); // cuando IA vuelve, se procesa
    }

    @Test
    void unaFuenteSinAutomatizacionYOtraOrganizacionNoSeMezclan() throws Exception {
        Entorno apagada = entorno(false);
        UUID s = senal(apagada, "Multiple Windows logon failures", 95, "60250", "001");
        Entorno activa = entorno(true);
        UUID t = senal(activa, "Multiple Windows logon failures", 95, "60250", "001");
        var r = servicio.procesarLote();
        assertTrue(deLaOrg(r, s).isEmpty(), "la fuente sin incidentesAutomaticos no se automatiza");
        assertEquals("PENDIENTE", estadoSenal(s));
        assertEquals(0, incidentes(apagada.org()));
        assertEquals("CREADO", deLaOrg(r, t).get(0).estado());
        UUID inc = deLaOrg(r, t).get(0).incidenteId();
        assertEquals(activa.org().id(), jdbc.queryForObject("SELECT organizacion_id FROM incidentes WHERE id = ?", UUID.class, inc));
        assertEquals(0, jdbc.queryForObject("SELECT count(*) FROM incidente_senal WHERE organizacion_id = ?", Long.class, apagada.org().id()));
    }

    @Test
    void sinResponsableAutomaticoValidoNoSeCreaYLaIaNuncaCierraNiDescarta() throws Exception {
        Entorno e = entorno(true);
        jdbc.update("UPDATE fuentes_integracion SET configuracion_no_secreta = jsonb_set(configuracion_no_secreta, '{incidentesCreadoPor}', to_jsonb(?::text)) WHERE id = ?", UUID.randomUUID().toString(), e.fuente());
        UUID s = senal(e, "Multiple Windows logon failures", 85, "60250", "001");
        assertEquals("SIN_RESPONSABLE_AUTOMATICO", deLaOrg(servicio.procesarLote(), s).get(0).motivo());
        assertEquals(0, incidentes(e.org()));
        // y lo creado en otros casos nunca queda cerrado ni como falso positivo
        assertEquals(0, jdbc.queryForObject("SELECT count(*) FROM incidentes WHERE estado IN ('CERRADO', 'FALSO_POSITIVO') AND organizacion_id = ?", Long.class, e.org().id()));
        assertEquals("PENDIENTE", estadoSenal(s));
    }

    @Test
    void lasComprobacionesDeCumplimientoScaNuncaSeAutomatizanAunqueLaSeveridadSeaAlta() throws Exception {
        Entorno e = entorno(true);
        UUID cis = senal(e, "Wazuh regla 19007: CIS Microsoft Windows 11 Enterprise Benchmark", 95, "19007", "001");
        var r = deLaOrg(servicio.procesarLote(), cis);
        assertEquals("EVENTO_DE_CUMPLIMIENTO", r.get(0).motivo());
        assertEquals("PENDIENTE", estadoSenal(cis));
        assertEquals(0, incidentes(e.org()));
        assertEquals(0, StubIa.recibidos("/v1/clasificar").size(), "ni siquiera se consulta a la IA");
    }

    private final java.time.Instant BASE = java.time.Instant.now().truncatedTo(java.time.temporal.ChronoUnit.SECONDS);

    /** Fallo 4625 con tiempo de EVENTO desplazado {@code min} minutos respecto de ahora (negativo = pasado). */
    private UUID falloEn(Entorno e, String agente, int min) {
        UUID s = fallo(e, agente);
        jdbc.update("UPDATE senales SET fecha_evento = ? WHERE id = ?", java.sql.Timestamp.from(BASE.plusSeconds(min * 60L)), s); // instante fijo: los limites de 10 min son exactos
        return s;
    }

    /** Procesa el lote y devuelve el resultado de ESA senal (la senal debe existir antes de procesar). */
    private Resultado proc(UUID s) {
        return deLaOrg(servicio.procesarLote(), s).get(0);
    }

    private long asociadas(UUID inc) {
        return jdbc.queryForObject("SELECT count(*) FROM incidente_senal WHERE incidente_id = ?", Long.class, inc);
    }

    @Test
    void episodiosIndependientesDeFallosCreanIncidentesIndependientesAunqueElAnteriorSigaAbierto() throws Exception {
        Entorno e = entorno(true);
        StubIa.MODOS.put("/v1/clasificar", StubIa.Modo.ABSTENCION);
        for (int m = -100; m <= -97; m++) assertEquals(null, proc(falloEn(e, "040", m)).incidenteId(), "4 fallos: aun no hay incidente");
        var quinta = proc(falloEn(e, "040", -96));
        assertEquals("CREADO", quinta.estado());
        UUID a = quinta.incidenteId();
        assertEquals("AGRUPADO", proc(falloEn(e, "040", -95)).estado());
        assertEquals("AGRUPADO", proc(falloEn(e, "040", -94)).estado());
        // evento tardio y fuera de orden (llega despues, su ventana propia no suma 5): a 6 min de una senal del episodio -> mismo episodio
        assertEquals("AGRUPADO", proc(falloEn(e, "040", -100 - 6)).estado());
        // limite exacto: a 10 min de la ultima senal del episodio (-94 -> -84) sigue siendo el mismo episodio
        assertEquals("AGRUPADO", proc(falloEn(e, "040", -84)).estado());
        assertEquals(9, asociadas(a));
        // 11 min despues (-73): otro episodio. Un fallo aislado no reutiliza el incidente anterior ni crea otro
        UUID unico = falloEn(e, "040", -73);
        assertEquals(null, deLaOrg(servicio.procesarLote(), unico).get(0).incidenteId());
        assertEquals("PENDIENTE", estadoSenal(unico));
        assertEquals(1, incidentes(e.org()));
        assertEquals(9, asociadas(a), "los eventos nuevos no se suman al incidente antiguo");
        // cuatro fallos mas (total 5 del NUEVO episodio): crea otro incidente aunque el primero siga abierto
        for (int m = -72; m <= -70; m++) assertEquals(null, proc(falloEn(e, "040", m)).incidenteId());
        var nueva = proc(falloEn(e, "040", -69));
        assertEquals("CREADO", nueva.estado());
        assertNotEquals(a, nueva.incidenteId());
        assertEquals(5, asociadas(nueva.incidenteId()), "solo los 5 eventos del episodio nuevo");
        assertEquals(9, asociadas(a));
        assertEquals("NUEVO", jdbc.queryForObject("SELECT estado FROM incidentes WHERE id = ?", String.class, a));
        assertEquals(2, incidentes(e.org()));
        assertTrue(servicio.procesarLote().isEmpty(), "idempotencia: nada pendiente que reevaluar");
    }

    @Test
    void defenderUnaDeteccionY_suAccionSonUnIncidenteYDeteccionesIndependientesSonOtros() throws Exception {
        Entorno e = entorno(true);
        StubIa.MODOS.put("/v1/clasificar", StubIa.Modo.ABSTENCION);
        UUID d1 = defender(e, "1116", "11111111-aaaa-4bbb-8ccc-000000000001");
        var r1 = deLaOrg(servicio.procesarLote(), d1).get(0);
        assertEquals("CREADO", r1.estado());
        UUID acc = defender(e, "1117", "11111111-aaaa-4bbb-8ccc-000000000001"); // la accion de proteccion del MISMO hallazgo
        assertEquals(r1.incidenteId(), deLaOrg(servicio.procesarLote(), acc).get(0).incidenteId());
        assertEquals(1, incidentes(e.org()));
        UUID otra = defender(e, "1116", "22222222-aaaa-4bbb-8ccc-000000000002"); // misma amenaza, otra deteccion
        var r2 = deLaOrg(servicio.procesarLote(), otra).get(0);
        assertEquals("CREADO", r2.estado());
        assertNotEquals(r1.incidenteId(), r2.incidenteId());
        assertEquals(2, incidentes(e.org()));
        assertEquals("NUEVO", jdbc.queryForObject("SELECT estado FROM incidentes WHERE id = ?", String.class, r2.incidenteId()));
    }

    @Test
    void conLaMismaHoraDeRecepcionElIncidenteDeDefenderNaceDeLaDeteccionNoDeSuCuarentena() throws Exception {
        Entorno e = entorno(true);
        StubIa.MODOS.put("/v1/clasificar", StubIa.Modo.ABSTENCION);
        String det = "5d53f7a7-a9f4-4b6d-a715-48ff73f9270c";
        UUID cuarentena = defender(e, "1117", det);
        jdbc.update("UPDATE senales SET titulo = 'Wazuh regla 62124: cuarentena', severidad_tecnica = 20 WHERE id = ?", cuarentena);
        UUID deteccion = defender(e, "1116", det);
        jdbc.update("UPDATE senales SET titulo = 'Wazuh regla 62123: deteccion', severidad_tecnica = 80 WHERE id = ?", deteccion);
        jdbc.update("UPDATE senales SET recibida_at = TIMESTAMPTZ '2026-12-09 23:15:07+00' WHERE id IN (?, ?)", cuarentena, deteccion); // misma hora: antes el orden era indefinido
        servicio.procesarLote();
        assertEquals(1, incidentes(e.org()));
        assertTrue(jdbc.queryForObject("SELECT titulo FROM incidentes WHERE organizacion_id = ?", String.class, e.org().id()).contains("62123"));
        assertEquals(2, jdbc.queryForObject("SELECT count(*) FROM incidente_senal WHERE organizacion_id = ?", Long.class, e.org().id())); // la cuarentena (nivel bajo) se conserva en el mismo incidente
    }

    private UUID defender(Entorno e, String evento, String deteccionId) {
        UUID s = senal(e, "Windows Defender: malware", 60, "62151", "001");
        jdbc.update("UPDATE senales_wazuh SET defender_amenaza = 'Virus:DOS/EICAR_Test_File', windows_event_id = ?, detalle_tecnico = jsonb_build_object('detectionId', ?::text) WHERE organizacion_id = ? AND senal_id = ?",
                evento, deteccionId, e.org().id(), s);
        return s;
    }

    @Test
    void ciclosConcurrentesNoCreanDosIncidentesParaUnMismoEpisodioYLasOrganizacionesNoSeMezclan() throws Exception {
        Entorno e = entorno(true);
        Entorno otra = entorno(true);
        StubIa.MODOS.put("/v1/clasificar", StubIa.Modo.ABSTENCION);
        for (int i = 0; i < 5; i++) { fallo(e, "050"); fallo(otra, "050"); } // mismo agente "050" en dos organizaciones
        var pool = java.util.concurrent.Executors.newFixedThreadPool(2);
        try {
            var f1 = pool.submit(() -> servicio.procesarLote());
            var f2 = pool.submit(() -> servicio.procesarLote());
            f1.get(); f2.get();
        } finally {
            pool.shutdownNow();
        }
        assertEquals(1, incidentes(e.org()), "un solo incidente por episodio aunque corran dos ciclos a la vez");
        assertEquals(1, incidentes(otra.org()));
    }
}
