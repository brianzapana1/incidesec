package com.incidesec.backend.integraciones;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;

import org.junit.jupiter.api.Test;

import com.incidesec.backend.integraciones.servicio.NormalizadorSenal.Rechazo;
import com.incidesec.backend.integraciones.servicio.WazuhNormalizador;
import com.incidesec.backend.integraciones.servicio.WazuhNormalizador.Alerta;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Documentos SINTETICOS con la forma de _source del Wazuh Indexer 4.x (construidos a mano para la prueba): no provienen de un
 * Wazuh real, asi que esto NO valida la integracion con Wazuh.
 */
class WazuhNormalizadorTest {

    private static final JsonMapper JSON = JsonMapper.builder().build();
    private static final Clock RELOJ = Clock.fixed(Instant.parse("2026-11-10T15:00:00Z"), ZoneOffset.UTC);

    private static final String DEFENDER = """
            {"timestamp":"2026-11-10T14:22:05.123+0000","id":"1731248525.1234567",
             "rule":{"level":12,"description":"Windows Defender: malware detectado (SINTETICO)","id":"62123","groups":["windows","windows_defender"]},
             "agent":{"id":"001","name":"WIN-SINTETICO-01","ip":"10.9.9.9"},"manager":{"name":"wazuh-manager-lab"},
             "decoder":{"name":"windows_eventchannel"},"location":"EventChannel","full_log":"NO DEBE GUARDARSE",
             "data":{"srcip":"203.0.113.7","win":{"system":{"eventID":"1116","channel":"Microsoft-Windows-Windows Defender/Operational",
             "providerName":"Microsoft-Windows-Windows Defender"},"eventdata":{"threatName":"Trojan:Win32/Sintetico","severityName":"Severe"}}}}
            """;

    private static Alerta norm(String json) {
        return WazuhNormalizador.normalizar(JSON.readTree(json), "doc-1", RELOJ);
    }

    private static String codigo(String json) {
        return assertThrows(Rechazo.class, () -> norm(json)).codigo();
    }

    private static String con(String clave, String valorJson) {
        ObjectNodeHelper h = new ObjectNodeHelper(JSON.readTree(DEFENDER));
        return h.set(clave, valorJson);
    }

    /** Reemplaza un campo por ruta "a.b.c" (valor JSON; "null" elimina el campo). */
    private record ObjectNodeHelper(JsonNode raiz) {
        String set(String ruta, String valorJson) {
            tools.jackson.databind.node.ObjectNode o = (tools.jackson.databind.node.ObjectNode) raiz.deepCopy();
            String[] p = ruta.split("\\.");
            tools.jackson.databind.node.ObjectNode cur = o;
            for (int i = 0; i < p.length - 1; i++) {
                JsonNode siguiente = cur.get(p[i]);
                cur = siguiente != null && siguiente.isObject() ? (tools.jackson.databind.node.ObjectNode) siguiente : cur.putObject(p[i]);
            }
            if (valorJson == null) cur.remove(p[p.length - 1]);
            else cur.set(p[p.length - 1], JSON.readTree(valorJson));
            return o.toString();
        }
    }

    @Test
    void normalizaUnaAlertaDeDefenderConSusCamposTecnicos() {
        Alerta a = norm(DEFENDER);
        assertEquals("1731248525.1234567", a.alertaId());
        assertEquals("62123", a.reglaId());
        assertEquals(12, a.nivel());
        assertEquals(80, a.severidadTecnica()); // 12/15 escalado a 0-100 (no es el riesgo de IncideSec)
        assertEquals("001", a.agenteId());
        assertEquals("WIN-SINTETICO-01", a.agenteNombre());
        assertEquals("1116", a.eventoWindowsId());
        assertEquals("Microsoft-Windows-Windows Defender/Operational", a.canalWindows());
        assertEquals("Trojan:Win32/Sintetico", a.amenazaDefender());
        assertEquals("203.0.113.7", a.ipOrigen());
        assertEquals("doc-1", a.indexerDocumentoId());
        assertEquals(Instant.parse("2026-11-10T14:22:05.123Z"), a.fechaEvento());
        assertTrue(a.titulo().startsWith("Wazuh regla 62123: "));
        assertTrue(a.hashOrigen().matches("[0-9a-f]{64}"));
    }

    @Test
    void noConservaElLogCompletoNiElDocumentoYSoloUnDetalleTecnicoAcotado() {
        Alerta a = norm(DEFENDER);
        assertFalse(a.detalleJson().contains("NO DEBE GUARDARSE"));
        assertFalse(a.descripcion().contains("NO DEBE GUARDARSE"));
        JsonNode d = JSON.readTree(a.detalleJson());
        assertEquals("windows_defender", d.get("grupos").get(1).asString());
        assertEquals("windows_eventchannel", d.get("decoder").asString());
        assertEquals("wazuh-manager-lab", d.get("manager").asString());
        assertEquals("Severe", d.get("defenderSeveridad").asString());
        assertNull(d.get("full_log"));
    }

    @Test
    void laIdentidadEsElIdDeLaAlertaYNoElAgenteNiLaReglaNiElNombre() {
        String base = norm(DEFENDER).alertaId();
        assertEquals(base, norm(con("agent.id", "\"099\"")).alertaId());
        assertEquals(base, norm(con("agent.name", "\"otro\"")).alertaId());
        assertEquals(base, norm(con("rule.id", "\"1\"")).alertaId());
        assertNotEquals(base, norm(con("id", "\"1731248525.9999999\"")).alertaId());
        assertEquals("SIN_IDENTIFICADOR", codigo(con("id", null)));
        assertEquals("SIN_IDENTIFICADOR", codigo(con("id", "\"  \"")));
        assertEquals("IDENTIFICADOR_INVALIDO", codigo(con("id", "\"" + "a".repeat(256) + "\"")));
        assertEquals("IDENTIFICADOR_INVALIDO", codigo(con("id", "{\"x\":1}")));
    }

    @Test
    void laHuellaCambiaSiCambiaElContenidoConLaMismaIdentidad() {
        String h = norm(DEFENDER).hashOrigen();
        assertEquals(h, norm(DEFENDER).hashOrigen());
        assertNotEquals(h, norm(con("rule.level", "3")).hashOrigen());
        assertNotEquals(h, norm(con("data.win.eventdata.threatName", "\"Otra\"")).hashOrigen());
    }

    @Test
    void validaReglaNivelAgenteYFecha() {
        assertEquals("ALERTA_INVALIDA", assertThrows(Rechazo.class, () -> WazuhNormalizador.normalizar(null, null, RELOJ)).codigo());
        assertEquals("ALERTA_INVALIDA", assertThrows(Rechazo.class, () -> WazuhNormalizador.normalizar(JSON.readTree("[1]"), null, RELOJ)).codigo());
        assertEquals("REGLA_INVALIDA", codigo(con("rule.id", null)));
        assertEquals("NIVEL_INVALIDO", codigo(con("rule.level", "17")));
        assertEquals("NIVEL_INVALIDO", codigo(con("rule.level", "-1")));
        assertEquals("NIVEL_INVALIDO", codigo(con("rule.level", "\"alto\"")));
        assertEquals(15, norm(con("rule.level", "\"15\"")).nivel());
        // escala documentada: severidad = round(nivel * 100 / 15); el umbral comun de ALTA sospecha (70) cae entre el nivel 10 (67) y el 11 (73)
        int[][] esperado = { { 3, 20 }, { 4, 27 }, { 5, 33 }, { 10, 67 }, { 11, 73 }, { 12, 80 }, { 15, 100 } };
        for (int[] e : esperado) assertEquals(e[1], norm(con("rule.level", Integer.toString(e[0]))).severidadTecnica(), "nivel " + e[0]);
        assertNull(norm(con("rule.level", null)).severidadTecnica());
        // nivel 16 (reservado por Wazuh a reglas personalizadas): no se descarta; severidad 100 y columna 15 (CHECK 0-15), nivel real en la descripcion
        var l16 = norm(con("rule.level", "16"));
        assertEquals(100, l16.severidadTecnica());
        assertEquals(15, l16.nivel());
        assertTrue(l16.descripcion().contains("(nivel 16)"));
        assertEquals("AGENTE_INVALIDO", codigo(con("agent.id", null)));
        assertEquals("AGENTE_INVALIDO", codigo(con("agent.id", "\"" + "9".repeat(101) + "\"")));
        assertEquals("FECHA_INVALIDA", codigo(con("timestamp", null)));
        assertEquals("FECHA_INVALIDA", codigo(con("timestamp", "\"ayer\"")));
        assertEquals("FECHA_INVALIDA", codigo(con("timestamp", "\"1999-01-01T00:00:00.000+0000\"")));
        assertEquals("FECHA_INVALIDA", codigo(con("timestamp", "\"2026-11-12T00:00:00.000+0000\"")));
        assertEquals(Instant.parse("2026-11-10T14:00:00Z"), norm(con("timestamp", "\"2026-11-10T14:00:00Z\"")).fechaEvento());
    }

    @Test
    void textosConControlOBidiOExcesivosSeRechazan() {
        assertEquals("CAMPO_INVALIDO", codigo(con("agent.name", "\"a\\nb\"")));
        assertEquals("CAMPO_INVALIDO", codigo(con("agent.name", "\"x\\u202Ey\"")));
        assertEquals("CAMPO_INVALIDO", codigo(con("rule.description", "\"" + "d".repeat(501) + "\"")));
        assertEquals("CAMPO_INVALIDO", codigo(con("data.win.system.channel", "{\"a\":1}")));
    }

    @Test
    void elDetectionIdDeDefenderSeConservaSoloSiEsUnGuidYUneDeteccionYAccion() {
        String ev = "{\"threatName\":\"Trojan:Win32/Sintetico\",\"severityName\":\"Severe\",\"detectionID\":\"{0A689A6C-6D70-49AB-B9E4-8F141F67FADD}\"}";
        Alerta a = norm(con("data.win.eventdata", ev));
        assertEquals("0a689a6c-6d70-49ab-b9e4-8f141f67fadd", JSON.readTree(a.detalleJson()).get("detectionId").asString());
        String malo = "{\"threatName\":\"Trojan:Win32/Sintetico\",\"detectionID\":\"no-es-un-guid\"}";
        assertNull(JSON.readTree(norm(con("data.win.eventdata", malo)).detalleJson()).get("detectionId"));
    }

    @Test
    void sinProveedorDefenderNoSeInventaUnaAmenaza() {
        Alerta a = norm(con("data.win.system.providerName", "\"Microsoft-Windows-Security-Auditing\""));
        assertNull(a.amenazaDefender());
        assertEquals("1116", a.eventoWindowsId());
    }

    @Test
    void nivelesNoEnterosOQueDesbordanSeRechazanYLosNumerosNoSustituyenATexto() {
        assertEquals("NIVEL_INVALIDO", codigo(con("rule.level", "4294967305"))); // 2^32+9 se truncaria a 9
        assertEquals("NIVEL_INVALIDO", codigo(con("rule.level", "12.9")));
        assertEquals("NIVEL_INVALIDO", codigo(con("rule.level", "true")));
        // un id numerico perderia ceros o precision y fusionaria alertas distintas: solo texto
        assertEquals("IDENTIFICADOR_INVALIDO", codigo(con("id", "1731248525.10")));
        assertEquals("IDENTIFICADOR_INVALIDO", codigo(con("id", "true")));
        assertEquals("AGENTE_INVALIDO", codigo(con("agent.id", "1")));
        assertEquals("REGLA_INVALIDA", codigo(con("rule.id", "62123")));
    }

    @Test
    void elTituloCabeEnVarchar250YNoPartePares() {
        Alerta a = norm(con("rule.id", "\"" + "r".repeat(80) + "\"").replace("Windows Defender: malware detectado (SINTETICO)", "d".repeat(499)));
        assertEquals(250, a.titulo().codePointCount(0, a.titulo().length()));
        String emojis = "\\uD83D\\uDE00".repeat(300); // 300 puntos de codigo de 2 chars
        Alerta b = norm(con("rule.description", "\"" + emojis.substring(0, "\\uD83D\\uDE00".length() * 100) + "\""));
        assertTrue(b.titulo().codePointCount(0, b.titulo().length()) <= 250);
        assertFalse(Character.isHighSurrogate(b.titulo().charAt(b.titulo().length() - 1)));
    }

    @Test
    void agente000DelManagerSeAceptaYUnaAlertaSinAgenteSeRechaza() {
        // Politica documentada: el agente 000 (el propio Manager) se registra como cualquier otro id; no atribuye organizacion.
        assertEquals("000", norm(con("agent.id", "\"000\"")).agenteId());
        assertEquals("AGENTE_INVALIDO", codigo(con("agent", null)));
    }

    @Test
    void ipv4ConCerosALaIzquierdaSeDescartaYUnSurrogateSueltoSeRechaza() {
        assertNull(norm(con("data.srcip", "\"010.1.1.1\"")).ipOrigen());
        assertEquals("CAMPO_INVALIDO", codigo(con("agent.name", "\"a\\uD800b\"")));
    }

    @Test
    void sinCampoDeOrganizacionEnElContratoDeSalida() {
        // la organizacion no sale de la alerta: el record de salida no tiene ningun campo para ella
        for (var c : Alerta.class.getRecordComponents()) {
            assertFalse(c.getName().toLowerCase().contains("organizacion"), c.getName());
        }
        // y dos alertas que solo difieren en hostname, IP, grupo o manager tienen la misma identidad
        String id = norm(DEFENDER).alertaId();
        assertEquals(id, norm(con("manager.name", "\"otro-manager\"")).alertaId());
        assertEquals(id, norm(con("agent.ip", "\"1.1.1.1\"")).alertaId());
        assertEquals(id, norm(con("rule.groups", "[\"otro\"]")).alertaId());
    }

    @Test
    void ipDeOrigenSoloSeAceptaComoLiteral() {
        assertEquals("2001:db8::1", norm(con("data.srcip", "\"2001:db8::1\"")).ipOrigen());
        assertNull(norm(con("data.srcip", "\"host.ejemplo.com\"")).ipOrigen());
        assertNull(norm(con("data.srcip", "\"999.1.1.1\"")).ipOrigen());
        assertNull(norm(con("data.srcip", "\"dead:beef:zz\"")).ipOrigen());
        assertNull(norm(con("data.srcip", null)).ipOrigen());
    }

    // ------------------------------------------------------------------------------------------------ B13 (hito Wazuh real)
    /**
     * Forma de alertas Windows EventChannel de Wazuh 4.x para las reglas observadas en el laboratorio (62107, 62130, 62154, 60110).
     * SINTETICAS: estructura escrita a mano (campos y tipos de wazuh-template.json 4.14), valores inventados; no son capturas.
     * Incluyen lo que trae una alerta real y el normalizador NO debe guardar: data.win.system.message con comillas y \r\n,
     * datos de cuenta de usuario (4738), rule.mitre y agent.ip.
     */
    private static String windows(String regla, int nivel, String desc, String evento, String grupos, String eventdata) {
        return """
                {"timestamp":"2026-11-10T14:30:01.512+0000","id":"1762785001.%s","_comentario":"SINTETICO",
                 "rule":{"level":%d,"description":"%s","id":"%s","firedtimes":3,"mail":false,"groups":[%s],
                         "mitre":{"id":["T1098"],"tactic":["Persistence"],"technique":["Account Manipulation"]}},
                 "agent":{"id":"002","name":"BRIAN-SINTETICO","ip":"100.98.16.122"},"manager":{"name":"vm-sintetica"},
                 "decoder":{"name":"windows_eventchannel"},"location":"EventChannel","input":{"type":"log"},
                 "data":{"win":{"system":{"providerName":"%s","eventID":"%s","level":"4","channel":"%s",
                   "computer":"BRIAN-SINTETICO","systemTime":"2026-11-10T14:30:00.9876543Z","eventRecordID":"48213",
                   "message":"\\"Texto con comillas\\"\\r\\nSegunda linea\\r\\n\\tTabulada"},
                   "eventdata":{%s}}}}
                """.formatted(regla, nivel, desc, regla, grupos,
                evento.equals("4738") ? "Microsoft-Windows-Security-Auditing" : "Microsoft-Windows-Windows Defender", evento,
                evento.equals("4738") ? "Security" : "Microsoft-Windows-Windows Defender/Operational", eventdata);
    }

    @Test
    void alertasWindowsYDefenderDelLaboratorioSeNormalizanSinDatosPersonalesNiMensajeCompleto() {
        String[][] casos = {
                {"62107", "3", "Windows Defender: Antimalware scan started.", "1000", "\"windows\",\"windows_defender\"", "\"scanType\":\"Quick Scan\""},
                {"62130", "3", "Windows Defender: Antimalware definitions updated successfully.", "2000", "\"windows\",\"windows_defender\"", "\"currentSignatureVersion\":\"1.0.0.0\""},
                {"62154", "5", "Windows Defender: Antimalware platform feature configuration changed.", "5007", "\"windows\",\"windows_defender\"", "\"newValue\":\"HKLM\\\\SOFTWARE\\\\Sintetico = 0x1\""},
                {"60110", "8", "User account changed.", "4738", "\"windows\",\"windows_security\",\"account_changed\"",
                        "\"targetUserName\":\"usuario.sintetico\",\"subjectUserName\":\"admin.sintetico\",\"targetSid\":\"S-1-5-21-0-0-0-1001\""},
        };
        for (String[] c : casos) {
            Alerta a = norm(windows(c[0], Integer.parseInt(c[1]), c[2], c[3], c[4], c[5]));
            assertEquals("1762785001." + c[0], a.alertaId());
            assertEquals(c[0], a.reglaId());
            assertEquals(Integer.parseInt(c[1]), a.nivel());
            assertEquals("002", a.agenteId());
            assertEquals(c[3], a.eventoWindowsId(), "eventID es texto en el Indexer");
            assertEquals(Instant.parse("2026-11-10T14:30:01.512Z"), a.fechaEvento(), "timestamp de Wazuh (+0000) como instante UTC");
            assertEquals("Wazuh regla " + c[0] + ": " + c[2], a.titulo());
            assertNull(a.amenazaDefender(), "sin threatName: no hay amenaza");
            assertNull(a.ipOrigen(), "agent.ip no es la IP de origen del evento");
            String guardado = a.titulo() + a.descripcion() + a.detalleJson();
            for (String nunca : new String[] {"Segunda linea", "usuario.sintetico", "admin.sintetico", "S-1-5-21", "T1098", "100.98.16.122", "HKLM"}) {
                assertFalse(guardado.contains(nunca), c[0] + " no guarda " + nunca);
            }
        }
        assertEquals("Security", norm(windows("60110", 8, "User account changed.", "4738", "\"windows\"", "")).canalWindows());
    }

    @Test
    void laFechaAceptaDesfaseConDosPuntosYZuluComoElMismoInstante() {
        Instant esperado = Instant.parse("2026-11-10T14:30:01.512Z");
        for (String f : new String[] {"2026-11-10T14:30:01.512+0000", "2026-11-10T14:30:01.512+00:00", "2026-11-10T14:30:01.512Z",
                "2026-11-10T10:30:01.512-0400", "2026-11-10T10:30:01.512-04:00"}) {
            assertEquals(esperado, norm(windows("62107", 3, "x", "1000", "\"windows\"", "").replace("2026-11-10T14:30:01.512+0000", f)).fechaEvento(), f);
        }
    }

    @Test
    void laCorrelacionDeAutenticacionUsaHuellaDeCuentaTipoDeInicioYOrigenSinGuardarElNombre() {
        String fallo = """
                {"timestamp":"2026-11-10T14:22:05.123+0000","id":"1731248525.9","rule":{"level":5,"description":"Logon failure","id":"60122"},
                 "agent":{"id":"001","name":"A"},"data":{"win":{"system":{"eventID":"4625","channel":"Security"},
                 "eventdata":{"targetUserName":"Maria.Perez","logonType":"3","ipAddress":"10.0.0.7"}}}}""";
        Alerta a = norm(fallo);
        assertTrue(a.detalleJson().matches(".*\"cuentaHash\":\"[0-9a-f]{16}\".*"), a.detalleJson());
        assertTrue(a.detalleJson().contains("\"tipoLogon\":\"3\""));
        assertFalse(a.detalleJson().contains("Maria") || a.descripcion().contains("Maria") || a.titulo().contains("Maria"), "el nombre de la cuenta no se conserva");
        assertEquals("10.0.0.7", a.ipOrigen(), "origen tomado de eventdata.ipAddress cuando no hay srcip");
        // la misma cuenta (mayusculas distintas) da la misma huella; otra cuenta, otra
        String hash = a.detalleJson().replaceAll(".*\"cuentaHash\":\"([0-9a-f]{16})\".*", "$1");
        assertTrue(norm(fallo.replace("Maria.Perez", "MARIA.PEREZ")).detalleJson().contains(hash));
        assertFalse(norm(fallo.replace("Maria.Perez", "otra.cuenta")).detalleJson().contains(hash));
        // ausentes o invalidos: no se inventa nada
        Alerta sin = norm(fallo.replace("\"targetUserName\":\"Maria.Perez\",\"logonType\":\"3\",\"ipAddress\":\"10.0.0.7\"", "\"x\":\"y\""));
        assertFalse(sin.detalleJson().contains("cuentaHash") || sin.detalleJson().contains("tipoLogon"));
        assertNull(sin.ipOrigen());
        assertFalse(norm(fallo.replace("Maria.Perez", "-")).detalleJson().contains("cuentaHash"));
        assertFalse(norm(fallo.replace("\"3\"", "\"99\"")).detalleJson().contains("tipoLogon"));
    }

    @Test
    void conservaElResultadoScaYElEventoFimDelRegistroSinRutasDeArchivo() {
        String sca = """
                {"timestamp":"2026-11-10T14:22:05.123+0000","id":"1731248525.1","rule":{"level":7,"description":"CIS Windows 11: Ensure 'X' is set to 'Enabled'.","id":"19007"},
                 "agent":{"id":"001","name":"A"},"data":{"sca":{"check":{"result":"Failed"}}}}""";
        Alerta a = norm(sca);
        assertTrue(a.descripcion().contains("Resultado SCA: failed"), a.descripcion());
        assertTrue(a.detalleJson().contains("\"scaResultado\":\"failed\""));
        String reg = """
                {"timestamp":"2026-11-10T14:22:05.123+0000","id":"1731248525.2","rule":{"level":5,"description":"Registry Value Integrity Checksum Changed","id":"750"},
                 "agent":{"id":"001","name":"A"},"syscheck":{"event":"modified","path":"HKEY_LOCAL_MACHINE/Software/X"}}""";
        Alerta r = norm(reg);
        assertTrue(r.descripcion().contains("FIM: modified HKEY_LOCAL_MACHINE"), r.descripcion());
        String archivo = """
                {"timestamp":"2026-11-10T14:22:05.123+0000","id":"1731248525.3","rule":{"level":5,"description":"File changed","id":"550"},
                 "agent":{"id":"001","name":"A"},"syscheck":{"event":"modified","path":"C:/Users/persona/doc.txt"}}""";
        Alerta f = norm(archivo);
        assertTrue(f.descripcion().contains("FIM: modified") && !f.descripcion().contains("persona"), f.descripcion());
        // valores fuera del vocabulario cerrado no se guardan
        Alerta x = norm(sca.replace("\"Failed\"", "\"<script>raro</script>\""));
        assertFalse(x.descripcion().contains("Resultado SCA") || x.descripcion().contains("script"));
    }
}
