package com.incidesec.backend.integraciones.servicio;

import java.time.Clock;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;

import com.incidesec.backend.integraciones.servicio.NormalizadorSenal.Rechazo;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.ObjectNode;

/**
 * Normaliza UNA alerta de Wazuh (documento tal como la guarda el Wazuh Indexer, campo _source) a los campos de `senales` y
 * `senales_wazuh`, sin red ni BD. Una alerta es una SENAL tecnica: no es un incidente ni un nivel de riesgo de IncideSec.
 * La organizacion NO sale de la alerta (ni de agent.name, agent.ip, grupos o manager): la fija la fuente autenticada y, cuando exista,
 * el registro aprobado de agentes. Identidad de la senal = clave de la fuente (instancia Wazuh) + id de la alerta; sin id no hay
 * deduplicacion fiable y se rechaza. Solo se conserva un subconjunto tecnico acotado: nunca full_log ni el documento completo.
 * Todo rechazo lleva un codigo fijo; el dato recibido no se devuelve.
 */
public final class WazuhNormalizador {

    private static final JsonMapper JSON = JsonMapper.builder().build();
    private static final DateTimeFormatter FECHA_WAZUH = DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ss[.SSS][.SS][.S]xx");
    private static final Pattern CONTROL = Pattern.compile(".*[\\p{Cntrl}\\p{Cf}\\p{Zl}\\p{Zp}\\p{Cs}\\p{Co}\\p{Cn}].*", Pattern.DOTALL);
    /** Octetos sin ceros a la izquierda ("010" seria octal en otros analizadores). */
    private static final Pattern IPV4 = Pattern.compile("(25[0-5]|2[0-4]\\d|1\\d\\d|[1-9]?\\d)(\\.(25[0-5]|2[0-4]\\d|1\\d\\d|[1-9]?\\d)){3}");
    private static final Pattern IPV6 = Pattern.compile("[0-9A-Fa-f:.]{2,45}");
    static final int MAX_GRUPOS = 20;

    /** Alerta normalizada. severidadTecnica = nivel Wazuh (0-15) escalado a 0-100; NO es el riesgo de IncideSec. */
    public record Alerta(String alertaId, String reglaId, Integer nivel, String agenteId, String agenteNombre, String eventoWindowsId,
            String canalWindows, String amenazaDefender, String ipOrigen, String indexerDocumentoId, Instant fechaEvento, String titulo,
            String descripcion, Integer severidadTecnica, String detalleJson, String hashOrigen) {
    }

    private WazuhNormalizador() {
    }

    private static Rechazo no(String codigo) {
        return new Rechazo(codigo);
    }

    /** indexerDocumentoId: _id del documento en el Indexer (opcional, solo procedencia). */
    public static Alerta normalizar(JsonNode a, String indexerDocumentoId, Clock reloj) {
        if (a == null || !a.isObject()) throw no("ALERTA_INVALIDA");
        String alertaId = texto(a.get("id"), 255, "IDENTIFICADOR_INVALIDO");
        if (alertaId == null) throw no("SIN_IDENTIFICADOR");
        JsonNode regla = a.path("rule");
        String reglaId = texto(regla.get("id"), 80, "REGLA_INVALIDA");
        if (reglaId == null) throw no("REGLA_INVALIDA");
        Integer nivel = null;
        JsonNode n = regla.get("level");
        if (n != null && !n.isNull()) {
            // entero exacto: 12.9 o 4294967305 (que desbordaria a 9) no son niveles validos
            boolean entero = n.isIntegralNumber() && n.canConvertToInt();
            if (!entero && !(n.isString() && n.asString().matches("\\d{1,2}"))) throw no("NIVEL_INVALIDO");
            nivel = entero ? n.intValue() : Integer.parseInt(n.asString());
            if (nivel < 0 || nivel > 16) throw no("NIVEL_INVALIDO"); // 16: reservado por Wazuh a reglas personalizadas (documentacion oficial); no se descarta
        }
        String descRegla = texto(regla.get("description"), 500, "CAMPO_INVALIDO");
        JsonNode ag = a.path("agent");
        String agenteId = texto(ag.get("id"), 100, "AGENTE_INVALIDO");
        if (agenteId == null) throw no("AGENTE_INVALIDO");
        String agenteNombre = texto(ag.get("name"), 200, "CAMPO_INVALIDO");
        JsonNode win = a.path("data").path("win");
        String eventoWin = texto(win.path("system").get("eventID"), 80, "CAMPO_INVALIDO");
        String canal = texto(win.path("system").get("channel"), 250, "CAMPO_INVALIDO");
        String proveedor = texto(win.path("system").get("providerName"), 250, "CAMPO_INVALIDO");
        String amenaza = null;
        String severidadDefender = null;
        if (proveedor != null && proveedor.toLowerCase(Locale.ROOT).contains("windows defender")) {
            amenaza = texto(win.path("eventdata").get("threatName"), 255, "CAMPO_INVALIDO");
            severidadDefender = texto(win.path("eventdata").get("severityName"), 80, "CAMPO_INVALIDO");
        }
        // Campos de decision que antes se perdian (piloto de revision humana 2026-12-05): resultado de una comprobacion SCA/CIS y evento FIM sobre el REGISTRO de Windows.
        // Solo valores de un vocabulario cerrado o claves HKEY_* acotadas; nunca full_log ni rutas de archivos (pueden llevar nombres de usuario).
        String scaResultado = vocabulario(a.path("data").path("sca").path("check").get("result"), "passed", "failed", "not applicable");
        String fimEvento = vocabulario(a.path("syscheck").get("event"), "added", "modified", "deleted");
        String fimClave = null;
        String fimPath = texto(a.path("syscheck").get("path"), 250, "CAMPO_INVALIDO");
        if (fimPath != null && fimPath.toUpperCase(Locale.ROOT).contains("HKEY_")) fimClave = fimPath;
        // Correlacion de autenticacion: se recupera del JSON, SIN esquema nuevo y sin inventar nada. La cuenta NO se guarda (dato personal): solo una huella truncada para comparar
        // «misma cuenta»; el tipo de inicio de sesion es un entero del vocabulario de Windows; el origen sale de srcip o de eventdata.ipAddress (nunca «-» ni nombres).
        JsonNode ev = win.path("eventdata");
        String cuentaHash = huellaCuenta(ev.get("targetUserName"));
        String tipoLogon = vocabularioLogon(ev.get("logonType"));
        String ip = ip(a.path("data").get("srcip"));
        if (ip == null) ip = ip(ev.get("ipAddress"));
        Instant fecha = fecha(a.get("timestamp"), reloj);
        String docId = indexerDocumentoId == null || indexerDocumentoId.isBlank() ? null : indexerDocumentoId.strip();
        if (docId != null && (docId.length() > 512 || CONTROL.matcher(docId).matches())) throw no("CAMPO_INVALIDO");

        Integer severidad = nivel == null ? null : Math.min(100, Math.round(nivel * 100f / 15f)); // escala 0-100 de reglas hasta nivel 15; una regla propia de nivel 16 se recorta a 100 (nunca fuera de rango)
        String titulo = recortar("Wazuh regla " + reglaId + (descRegla == null ? "" : ": " + descRegla), NormalizadorSenal.MAX_TITULO);
        StringBuilder d = new StringBuilder();
        d.append("Regla Wazuh: ").append(reglaId).append(nivel == null ? "" : " (nivel " + nivel + ")").append('\n');
        d.append("Agente: ").append(agenteId).append(agenteNombre == null ? "" : " (" + agenteNombre + ")");
        if (amenaza != null) d.append('\n').append("Amenaza Windows Defender: ").append(amenaza);
        if (scaResultado != null) d.append('\n').append("Resultado SCA: ").append(scaResultado);
        if (fimEvento != null) d.append('\n').append("FIM: ").append(fimEvento).append(fimClave == null ? "" : " " + fimClave);
        if (eventoWin != null) d.append('\n').append("Evento Windows: ").append(eventoWin).append(canal == null ? "" : " / " + canal);
        String detalle = detalle(a, severidadDefender, scaResultado, fimEvento, cuentaHash, tipoLogon);
        String hash = NormalizadorSenal.hash(alertaId, titulo, fecha, detalle + "\n" + d);
        return new Alerta(alertaId, reglaId, nivel == null ? null : Math.min(nivel, 15), agenteId, // shortcut: la columna senales_wazuh.wazuh_rule_level admite 0-15; el 16 se guarda como 15 y el nivel real queda en la descripcion; ampliar el CHECK exige migracion autorizada
                 agenteNombre, eventoWin, canal, amenaza, ip, docId, fecha, titulo, d.toString(),
                severidad, detalle, hash);
    }

    /** Subconjunto tecnico acotado. Nunca full_log ni data completa; los textos pasan por las mismas reglas de caracteres. */
    private static String detalle(JsonNode a, String severidadDefender, String scaResultado, String fimEvento, String cuentaHash, String tipoLogon) {
        ObjectNode o = JSON.createObjectNode();
        ArrayNode grupos = o.putArray("grupos");
        JsonNode g = a.path("rule").get("groups");
        if (g != null && g.isArray()) {
            List<String> vistos = new ArrayList<>();
            for (JsonNode x : g) {
                if (vistos.size() >= MAX_GRUPOS) break;
                String s = texto(x, 64, "CAMPO_INVALIDO");
                if (s != null) vistos.add(s);
            }
            vistos.forEach(grupos::add);
        }
        String decoder = texto(a.path("decoder").get("name"), 100, "CAMPO_INVALIDO");
        String location = texto(a.get("location"), 250, "CAMPO_INVALIDO");
        String manager = texto(a.path("manager").get("name"), 200, "CAMPO_INVALIDO");
        if (decoder != null) o.put("decoder", decoder);
        if (location != null) o.put("location", location);
        if (manager != null) o.put("manager", manager);
        if (severidadDefender != null) o.put("defenderSeveridad", severidadDefender);
        String deteccionId = idDeteccion(a.path("data").path("win").path("eventdata"));
        if (deteccionId != null) o.put("detectionId", deteccionId); // une 1116 (deteccion) y 1117 (accion) de UN mismo hallazgo de Defender
        if (scaResultado != null) o.put("scaResultado", scaResultado);
        if (fimEvento != null) o.put("fimEvento", fimEvento);
        if (cuentaHash != null) o.put("cuentaHash", cuentaHash);
        if (tipoLogon != null) o.put("tipoLogon", tipoLogon);
        return o.toString();
    }

    /** Detection ID de Defender (GUID); Wazuh lo expone como detectionID. Cualquier otro formato se ignora. */
    static String idDeteccion(JsonNode ev) {
        JsonNode n = ev.has("detectionID") ? ev.get("detectionID") : ev.get("detectionId");
        if (n == null || !n.isString()) return null;
        String v = n.asString().strip().replaceAll("^[{]|[}]$", "").toLowerCase(Locale.ROOT);
        return v.matches("[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}") ? v : null;
    }

    /** Huella SHA-256 truncada (16 hex) del nombre de cuenta en minusculas: sirve para agrupar «la misma cuenta» sin conservar el nombre. «-» y vacios no son cuenta. */
    static String huellaCuenta(JsonNode n) {
        if (n == null || !n.isString()) return null;
        String c = n.asString().strip().toLowerCase(Locale.ROOT);
        if (c.isEmpty() || c.equals("-") || c.length() > 256 || CONTROL.matcher(c).matches()) return null;
        try {
            byte[] h = java.security.MessageDigest.getInstance("SHA-256").digest(c.getBytes(java.nio.charset.StandardCharsets.UTF_8));
            return java.util.HexFormat.of().formatHex(h, 0, 8);
        } catch (java.security.NoSuchAlgorithmException e) {
            return null; // no ocurre: SHA-256 es obligatorio en toda JVM
        }
    }

    /** Tipo de inicio de sesion de Windows (0-13) como texto o numero; cualquier otra cosa se ignora. */
    static String vocabularioLogon(JsonNode n) {
        if (n == null || n.isNull()) return null;
        String s = n.isString() ? n.asString().strip() : n.isIntegralNumber() ? Long.toString(n.asLong()) : null;
        return s != null && s.matches("\\d{1,2}") && Integer.parseInt(s) <= 13 ? s : null;
    }

    /** Valor de un vocabulario CERRADO (sin distinguir mayusculas): cualquier otro texto se ignora y no se guarda. */
    private static String vocabulario(JsonNode n, String... permitidos) {
        if (n == null || !n.isString()) return null;
        String v = n.asString().strip().toLowerCase(Locale.ROOT);
        for (String p : permitidos) if (p.equals(v)) return p;
        return null;
    }

    /** Recorta por puntos de codigo (no parte un par sustituto) para respetar VARCHAR(max). */
    static String recortar(String s, int max) {
        return s.codePointCount(0, s.length()) <= max ? s : s.substring(0, s.offsetByCodePoints(0, max));
    }

    private static String texto(JsonNode n, int max, String codigo) {
        if (n == null || n.isNull() || n.isMissingNode()) return null;
        // solo texto: un numero perderia ceros a la izquierda ("001" -> 1) o precision (1731248525.10 == 1731248525.1) y fusionaria ids distintos
        if (!n.isString()) throw no(codigo);
        String s = n.asString().strip();
        if (s.isEmpty()) return null;
        if (s.length() > max || CONTROL.matcher(s).matches()) throw no(codigo);
        return s;
    }

    /** Solo literales IPv4/IPv6 (sin resolver nombres). Un srcip invalido no tumba la alerta: se descarta el campo. */
    private static String ip(JsonNode n) {
        if (n == null || !n.isString()) return null;
        String s = n.asString().strip();
        if (IPV4.matcher(s).matches()) return s;
        if (s.contains(":") && IPV6.matcher(s).matches()) {
            try {
                java.net.InetAddress.getByName(s); // con ':' solo se interpreta como literal IPv6 (no hay consulta DNS)
                return s;
            } catch (java.net.UnknownHostException e) {
                return null;
            }
        }
        return null;
    }

    private static Instant fecha(JsonNode n, Clock reloj) {
        if (n == null || !n.isString()) throw no("FECHA_INVALIDA");
        Instant f;
        try {
            f = OffsetDateTime.parse(n.asString().strip(), FECHA_WAZUH).toInstant();
        } catch (DateTimeParseException e) {
            try {
                f = Instant.parse(n.asString().strip());
            } catch (DateTimeParseException e2) {
                throw no("FECHA_INVALIDA");
            }
        }
        if (f.isBefore(NormalizadorSenal.FECHA_MINIMA) || f.isAfter(reloj.instant().plus(NormalizadorSenal.FUTURO_TOLERADO))) throw no("FECHA_INVALIDA");
        return f;
    }
}
