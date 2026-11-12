package com.incidesec.backend.integraciones.servicio;

import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.Base64;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.UnaryOperator;

import org.springframework.http.HttpStatus;

import com.incidesec.backend.agentes.repositorio.AgenteRepositorio;
import com.incidesec.backend.agentes.web.dto.AgenteDtos.AgenteResponse;
import com.incidesec.backend.integraciones.repositorio.FuenteRepositorio;
import com.incidesec.backend.integraciones.repositorio.FuenteRepositorio.Fila;
import com.incidesec.backend.integraciones.repositorio.IngestaRepositorio;
import com.incidesec.backend.integraciones.servicio.ClienteHttpsFijado.Fallo;
import com.incidesec.backend.integraciones.servicio.ClienteHttpsFijado.Respuesta;
import com.incidesec.backend.integraciones.servicio.DestinoSaliente.Rechazado;
import com.incidesec.backend.integraciones.servicio.DestinoSaliente.Validado;
import com.incidesec.backend.integraciones.servicio.IngestaService.ContextoFuente;
import com.incidesec.backend.integraciones.servicio.NormalizadorSenal.Rechazo;
import com.incidesec.backend.integraciones.servicio.WazuhNormalizador.Alerta;
import com.incidesec.backend.integraciones.web.dto.IngestaDtos;
import com.incidesec.backend.integraciones.web.dto.IngestaDtos.IngestaResponse;
import com.incidesec.backend.seguridad.servicio.AuditoriaService;
import com.incidesec.backend.seguridad.seguridad.UsuarioAutenticado;
import com.incidesec.backend.seguridad.web.ApiException;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.ObjectNode;

/**
 * Cliente PULL de Wazuh, ejecutado a pedido de un ADMIN con FUENTES_GESTIONAR (no hay sondeo automatico).
 * Alertas: Wazuh Indexer, POST {endpoint}/{indice}/_search, orden (timestamp, id) y search_after, incremental desde el cursor guardado en
 * ejecuciones_ingesta. Agentes: Wazuh Manager API (opcional, configuracion "managerUrl"): solo actualiza el estado de conexion de
 * agentes YA APROBADOS en IncideSec. Reglas:
 * - La organizacion es la de la sesion y la fuente; nunca sale de la alerta. Solo se acepta la alerta de un agente APROBADO para ESA fuente.
 * - Una alerta es una SENAL PENDIENTE: no crea incidentes y su nivel Wazuh no es el riesgo P x I.
 * - Credenciales: referencia "env:INCIDESEC_WAZUH_CRED_*" a una variable del OPERADOR con JSON {organizacion, destino, usuario, password}.
 *   La credencial solo se usa si coincide la organizacion y el destino host:puerto (un ADMIN no puede mandarla a otro servidor ni usar la
 *   de otra empresa). Nunca se registra ni se devuelve.
 * - Destino validado por DestinoSaliente (https, puertos, sin IP interna salvo recurso confiable administrado) y conexion a la IP fijada.
 * - Idempotente: la identidad de la senal es (clave de fuente, id de alerta) con indice unico; repetir un sondeo no duplica. El cursor se
 *   guarda despues de cada pagina: si algo falla entre ambos pasos, la pagina se vuelve a leer y la deduplicacion la absorbe.
 */
public class WazuhPullService {

    public record Resultado(int paginas, int recibidas, int registradas, int duplicadas, int rechazadas, boolean hayMas, String agentes,
            int agentesActualizados) {
    }

    record Credencial(String usuario, String password) {
        @Override
        public String toString() {
            return "Credencial[***]";
        }
    }

    static final int TAMANO_PAGINA = IngestaDtos.MAX_EVENTOS;
    static final int MAX_PAGINAS = 10;
    static final long VENTANA_INICIAL_HORAS = 24;
    /** Margen para alertas indexadas con retraso: cada sondeo vuelve a leer los 10 min previos al cursor. */
    static final long SOLAPE_SEGUNDOS = 600;
    static final int LOTE_AGENTES = 100;
    private final java.util.Set<UUID> enCurso = java.util.concurrent.ConcurrentHashMap.newKeySet();
    private static final JsonMapper JSON = JsonMapper.builder().build();

    private final boolean habilitado;
    private final FuenteRepositorio fuentes;
    private final IngestaRepositorio repo;
    private final IngestaService ingesta;
    private final AgenteRepositorio agentes;
    private final AuditoriaService auditoria;
    private final DestinoSaliente destinos;
    private final ClienteHttpsFijado http;
    private final UnaryOperator<String> entorno;
    private final Clock reloj;

    public WazuhPullService(boolean habilitado, FuenteRepositorio fuentes, IngestaRepositorio repo, IngestaService ingesta, AgenteRepositorio agentes,
            AuditoriaService auditoria, DestinoSaliente destinos, ClienteHttpsFijado http, UnaryOperator<String> entorno, Clock reloj) {
        this.habilitado = habilitado;
        this.fuentes = fuentes;
        this.repo = repo;
        this.ingesta = ingesta;
        this.agentes = agentes;
        this.auditoria = auditoria;
        this.destinos = destinos;
        this.http = http;
        this.entorno = entorno;
        this.reloj = reloj;
    }

    public Resultado sondear(UsuarioAutenticado actor, UUID fuenteId) {
        if (!habilitado) throw new ApiException(HttpStatus.SERVICE_UNAVAILABLE, "WAZUH_PULL_DESHABILITADO", "El cliente PULL de Wazuh no esta habilitado en este servidor.");
        // shortcut: exclusion en memoria (monolito de una instancia); con varias replicas usar pg_advisory_lock por fuente.
        if (!enCurso.add(fuenteId)) throw new ApiException(HttpStatus.CONFLICT, "SONDEO_EN_CURSO", "Ya hay un sondeo en curso para esta fuente.");
        try {
            return sondearUnico(actor, fuenteId);
        } finally {
            enCurso.remove(fuenteId);
        }
    }

    private Resultado sondearUnico(UsuarioAutenticado actor, UUID fuenteId) {
        UUID org = actor.organizacionId();
        Fila f = fuentes.porId(org, fuenteId).orElseThrow(() -> ApiException.noEncontrado("Fuente"));
        if (!f.tipo().equals("WAZUH") || !f.modo().equals("PULL") || !f.activa() || f.endpointPublico() == null) {
            throw new ApiException(HttpStatus.CONFLICT, "FUENTE_NO_SONDEABLE", "Solo se sondea una fuente WAZUH en modo PULL, activa y con endpoint.");
        }
        JsonNode cfg = leer(f.configuracion());
        String indice = cfg.path("indice").asString("wazuh-alerts-*");
        if (!indice.matches("[a-z0-9][a-z0-9*_.-]{0,99}")) throw new ApiException(HttpStatus.CONFLICT, "FUENTE_NO_SONDEABLE", "Indice no valido.");
        Validado indexer = destino(org, f, f.endpointPublico());
        Credencial cred = credencial(org, f, f.referenciaSecreto(), indexer);

        // Un cursor ilegible se descarta (vuelve a la ventana inicial; la deduplicacion absorbe lo repetido).
        String cursor = repo.ultimoCursor(org, f.id()).filter(c -> c.matches("\\d{1,19}\\|.+")).orElse(null);
        int paginas = 0, recibidas = 0, registradas = 0, duplicadas = 0, rechazadas = 0;
        boolean ultimaLlena = false;
        try {
            while (paginas < MAX_PAGINAS) {
                List<Hit> hits = buscar(indexer, indice, cred, cursor, paginas == 0);
                ultimaLlena = hits.size() == TAMANO_PAGINA;
                if (hits.isEmpty()) break;
                paginas++;
                String inicio = cursor;
                cursor = hits.get(hits.size() - 1).cursor();
                IngestaResponse r = ingesta.procesarLote(new ContextoFuente(org, f.id()), "WAZUH", null, hits, (h, fuente) -> guardar(org, fuente, h));
                repo.fijarCursor(org, r.ejecucionId(), inicio, cursor);
                recibidas += r.recibidos();
                registradas += r.registrados();
                duplicadas += r.duplicados();
                rechazadas += r.fallidos();
                if (!ultimaLlena) break;
            }
        } catch (Fallo e) {
            throw fallido(org, actor, f, "INDEXER:" + e.codigo() + ",PAGINAS:" + paginas);
        } catch (ApiException e) {
            throw e;
        } catch (RuntimeException e) { // error de BD u otro inesperado: el lote se revirtio y el cursor quedo en la ultima pagina correcta
            throw fallido(org, actor, f, "INDEXER:PROCESADO_ERROR,PAGINAS:" + paginas);
        }
        boolean hayMas = paginas == MAX_PAGINAS && ultimaLlena;
        String estadoAgentes = "NO_CONFIGURADO";
        int actualizados = 0;
        String manager = cfg.path("managerUrl").asString(null);
        if (manager != null) {
            try {
                Validado m = destino(org, f, manager);
                actualizados = sincronizarAgentes(org, f, m, credencial(org, f, cfg.path("managerReferencia").asString(null), m));
                estadoAgentes = actualizados < 0 ? "SIN_AGENTES" : "ACTUALIZADO";
                actualizados = Math.max(0, actualizados);
            } catch (Fallo e) {
                estadoAgentes = "FALLIDO";
                auditoria.registrar(org, actor.usuarioId(), "WAZUH_SONDEO_FALLIDO", "fuente_integracion", f.id(), "MANAGER:" + e.codigo());
            } catch (ApiException e) {
                estadoAgentes = "FALLIDO";
                auditoria.registrar(org, actor.usuarioId(), "WAZUH_SONDEO_FALLIDO", "fuente_integracion", f.id(), "MANAGER:" + e.getCodigo());
            }
        }
        auditoria.registrar(org, actor.usuarioId(), "WAZUH_SONDEO", "fuente_integracion", f.id(), "PAGINAS:" + paginas + ",NUEVAS:" + registradas
                + ",DUPLICADAS:" + duplicadas + ",RECHAZADAS:" + rechazadas + ",AGENTES:" + estadoAgentes);
        return new Resultado(paginas, recibidas, registradas, duplicadas, rechazadas, hayMas, estadoAgentes, actualizados);
    }

    private ApiException fallido(UUID org, UsuarioAutenticado actor, Fila f, String motivo) {
        auditoria.registrar(org, actor.usuarioId(), "WAZUH_SONDEO_FALLIDO", "fuente_integracion", f.id(), motivo);
        return new ApiException(HttpStatus.BAD_GATEWAY, "WAZUH_NO_DISPONIBLE", "No se pudo consultar Wazuh. Revise el endpoint, el certificado y la credencial.");
    }

    record Hit(String documentoId, JsonNode fuente, String cursor) {
    }

    private boolean guardar(UUID org, Fila fuente, Hit h) {
        Alerta a = WazuhNormalizador.normalizar(h.fuente(), h.documentoId(), reloj);
        // Mapeo autorizado: solo un agente APROBADO de esta fuente atribuye la alerta a la organizacion (nombre, IP o grupo no cuentan).
        if (a.agenteId() == null || !agentes.agenteAprobado(org, fuente.id(), a.agenteId())) throw new Rechazo("AGENTE_NO_APROBADO");
        Optional<UUID> id = repo.insertarSiNueva(org, "WAZUH", fuente.clave(), a.alertaId(), a.titulo(), a.descripcion(), a.fechaEvento(),
                a.severidadTecnica(), a.hashOrigen(), a.detalleJson());
        if (id.isEmpty()) {
            String guardada = repo.hashExistente(org, "WAZUH", fuente.clave(), a.alertaId()).orElse(null);
            if (guardada != null && !guardada.equals(a.hashOrigen())) throw new Rechazo("CONFLICTO_IDENTIDAD");
            return false;
        }
        repo.insertarWazuh(org, id.get(), fuente.id(), a.alertaId(), a.reglaId(), a.nivel(), a.agenteId(), a.agenteNombre(), a.eventoWindowsId(),
                a.canalWindows(), a.amenazaDefender(), a.ipOrigen(), a.indexerDocumentoId(), a.detalleJson());
        return true;
    }

    /**
     * Primera pagina del sondeo: rango desde (cursor - SOLAPE) o la ventana inicial, para recoger alertas indexadas tarde con un timestamp
     * ya superado por el cursor (la deduplicacion descarta lo repetido). Paginas siguientes: search_after exacto sobre (timestamp, id).
     */
    private List<Hit> buscar(Validado indexer, String indice, Credencial cred, String cursor, boolean primera) {
        ObjectNode q = JSON.createObjectNode();
        q.put("size", TAMANO_PAGINA);
        q.putObject("_source").putArray("excludes").add("full_log");
        ArrayNode orden = q.putArray("sort");
        orden.addObject().putObject("timestamp").put("order", "asc");
        orden.addObject().putObject("id").put("order", "asc");
        int i = cursor == null ? -1 : cursor.indexOf('|');
        if (primera) {
            Instant desde = cursor == null ? Instant.now(reloj).minusSeconds(VENTANA_INICIAL_HORAS * 3600)
                    : Instant.ofEpochMilli(Long.parseLong(cursor.substring(0, i))).minusSeconds(SOLAPE_SEGUNDOS);
            q.putObject("query").putObject("range").putObject("timestamp").put("gte", desde.toString());
        } else {
            q.putArray("search_after").add(Long.parseLong(cursor.substring(0, i))).add(cursor.substring(i + 1));
        }
        Respuesta r = http.enviar(indexer, "POST", base(indexer) + "/" + indice + "/_search", Map.of("Authorization", basic(cred)),
                JSON.writeValueAsBytes(q));
        if (r.estado() != 200) throw new Fallo("HTTP_" + r.estado());
        JsonNode hits = leerRemoto(r).path("hits").path("hits");
        if (!hits.isArray() || hits.size() > TAMANO_PAGINA) throw new Fallo("RESPUESTA_INVALIDA");
        List<Hit> salida = new ArrayList<>();
        for (JsonNode h : hits) {
            JsonNode s = h.path("sort");
            if (!s.isArray() || s.size() != 2 || !s.get(0).isIntegralNumber() || !s.get(1).isString()) throw new Fallo("RESPUESTA_INVALIDA");
            String c = s.get(0).asLong() + "|" + s.get(1).asString();
            if (c.length() > 512 || c.chars().anyMatch(ch -> ch < 0x20)) throw new Fallo("RESPUESTA_INVALIDA");
            String doc = h.path("_id").isString() ? WazuhNormalizador.recortar(h.get("_id").asString(), 512) : null;
            salida.add(new Hit(doc, h.path("_source"), c));
        }
        return salida;
    }

    /** Wazuh Manager API: token con la credencial y estado de los agentes APROBADOS de la fuente (solo esos ids, en lotes). -1 = sin aprobados. */
    private int sincronizarAgentes(UUID org, Fila f, Validado m, Credencial cred) {
        Map<String, UUID> aprobados = new HashMap<>();
        for (int pag = 0; ; pag++) {
            List<AgenteResponse> l = agentes.listar(org, "APROBADO", f.id(), pag, 500);
            l.forEach(a -> aprobados.put(a.wazuhAgentId(), a.id()));
            if (l.size() < 500) break;
        }
        if (aprobados.isEmpty()) return -1;
        Respuesta t = http.enviar(m, "POST", base(m) + "/security/user/authenticate", Map.of("Authorization", basic(cred)), null);
        if (t.estado() != 200) throw new Fallo("HTTP_" + t.estado());
        String token = leerRemoto(t).path("data").path("token").asString("");
        if (!token.matches("[A-Za-z0-9._-]{10,4096}")) throw new Fallo("RESPUESTA_INVALIDA");
        List<String> ids = new ArrayList<>(aprobados.keySet()); // validados por el CHECK de agentes_wazuh: [A-Za-z0-9._-]
        int n = 0;
        for (int desde = 0; desde < ids.size(); desde += LOTE_AGENTES) {
            String lista = String.join(",", ids.subList(desde, Math.min(ids.size(), desde + LOTE_AGENTES)));
            Respuesta r = http.enviar(m, "GET", base(m) + "/agents?select=id,status,lastKeepAlive&limit=" + LOTE_AGENTES + "&agents_list=" + lista,
                    Map.of("Authorization", "Bearer " + token), null);
            if (r.estado() != 200) throw new Fallo("HTTP_" + r.estado());
            n += registrarEstados(org, aprobados, r);
        }
        return n;
    }

    private int registrarEstados(UUID org, Map<String, UUID> aprobados, Respuesta r) {
        int n = 0;
        for (JsonNode a : leerRemoto(r).path("data").path("affected_items")) {
            UUID id = aprobados.get(a.path("id").asString(""));
            if (id == null) continue; // un agente no aprobado no se registra
            Instant visto = fecha(a.path("lastKeepAlive").asString(null));
            String estado = switch (a.path("status").asString("")) {
                case "active" -> visto == null ? "DESCONOCIDO" : "CONECTADO";
                case "disconnected" -> visto == null ? "DESCONOCIDO" : "DESCONECTADO";
                case "never_connected" -> "NUNCA_CONECTADO";
                default -> "DESCONOCIDO";
            };
            agentes.registrarConexion(org, id, estado, estado.equals("CONECTADO") || estado.equals("DESCONECTADO") ? visto : null);
            n++;
        }
        return n;
    }

    private static Instant fecha(String s) {
        if (s == null) return null;
        try {
            return OffsetDateTime.parse(s).toInstant();
        } catch (DateTimeParseException e) {
            return null;
        }
    }

    private Validado destino(UUID org, Fila f, String url) {
        try {
            return destinos.validar(url);
        } catch (Rechazado r) {
            auditoria.registrar(org, null, "WAZUH_DESTINO_RECHAZADO", "fuente_integracion", f.id(), "CODIGO:" + r.codigo());
            throw new ApiException(HttpStatus.CONFLICT, "DESTINO_NO_PERMITIDO", "El destino configurado no esta permitido para conexiones salientes.");
        }
    }

    /** Credencial del operador ligada a organizacion y destino. Cualquier discrepancia da el mismo error (no revela cual fue). */
    Credencial credencial(UUID org, Fila f, String referencia, Validado destino) {
        ApiException no = new ApiException(HttpStatus.CONFLICT, "CREDENCIAL_NO_DISPONIBLE", "La credencial de la fuente no esta disponible para este destino.");
        String valor = referencia != null && referencia.matches("env:INCIDESEC_WAZUH_CRED_[A-Z0-9_]{1,60}") ? entorno.apply(referencia.substring(4)) : null;
        JsonNode c;
        try {
            c = JSON.readTree(valor == null ? "{}" : valor);
        } catch (RuntimeException e) {
            c = JSON.createObjectNode();
        }
        String esperado = destino.uri().getHost().toLowerCase(java.util.Locale.ROOT) + ":" + destino.puerto();
        if (!org.toString().equals(c.path("organizacion").asString("")) || !esperado.equals(c.path("destino").asString("").toLowerCase(java.util.Locale.ROOT))
                || c.path("usuario").asString("").isEmpty() || c.path("password").asString("").isEmpty() || c.path("usuario").asString().contains(":")) {
            auditoria.registrar(org, null, "WAZUH_CREDENCIAL_RECHAZADA", "fuente_integracion", f.id(), "REFERENCIA_NO_LIGADA");
            throw no;
        }
        return new Credencial(c.get("usuario").asString(), c.get("password").asString());
    }

    private static String basic(Credencial c) {
        return "Basic " + Base64.getEncoder().encodeToString((c.usuario() + ":" + c.password()).getBytes(StandardCharsets.UTF_8));
    }

    private static String base(Validado d) {
        String p = d.uri().getRawPath();
        return p == null || p.equals("/") ? "" : (p.endsWith("/") ? p.substring(0, p.length() - 1) : p);
    }

    private static JsonNode leer(String json) {
        try {
            JsonNode n = JSON.readTree(json == null ? "{}" : json);
            if (!n.isObject()) throw new IllegalArgumentException();
            return n;
        } catch (RuntimeException e) {
            throw new ApiException(HttpStatus.CONFLICT, "FUENTE_NO_SONDEABLE", "La configuracion de la fuente no es valida.");
        }
    }

    private static JsonNode leerRemoto(Respuesta r) {
        try {
            return JSON.readTree(r.cuerpo());
        } catch (RuntimeException e) {
            throw new Fallo("RESPUESTA_INVALIDA");
        }
    }
}
