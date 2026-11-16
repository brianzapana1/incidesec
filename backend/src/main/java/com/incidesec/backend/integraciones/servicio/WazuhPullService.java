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
 * Cliente PULL de Wazuh: a pedido de un ADMIN con FUENTES_GESTIONAR ("Consultar ahora") y, desde 2026-11-14, automatico segun el intervalo de la fuente (sondearProgramadas).
 * Alertas: Wazuh Indexer, POST {endpoint}/{indice}/_search filtrado por los agent.id APROBADOS de la fuente, orden (timestamp, id) y
 * search_after, incremental desde el cursor guardado en ejecuciones_ingesta; un barrido aparte relee el solape (alertas indexadas tarde). Agentes: Wazuh Manager API (opcional, configuracion "managerUrl"): solo actualiza el estado de conexion de
 * agentes YA APROBADOS en IncideSec. Reglas:
 * - La organizacion es la de la sesion y la fuente; nunca sale de la alerta. Solo se acepta la alerta de un agente APROBADO para ESA fuente.
 * - Una alerta es una SENAL PENDIENTE: no crea incidentes y su nivel Wazuh no es el riesgo P x I.
 * - Credenciales: referencia "env:INCIDESEC_WAZUH_CRED_*" a una variable del OPERADOR con JSON {organizacion, destino, usuario, password}.
 *   La credencial solo se usa si coincide la organizacion y el destino host:puerto (un ADMIN no puede mandarla a otro servidor ni usar la
 *   de otra empresa). Nunca se registra ni se devuelve.
 * - Destino validado por DestinoSaliente (https, puertos, sin IP interna salvo recurso confiable administrado) y conexion a la IP fijada.
 * - Idempotente: la identidad de la senal es (clave de fuente, id de alerta) con indice unico; repetir un sondeo no duplica. El cursor se
 *   guarda despues de cada pagina de avance: si algo falla entre ambos pasos, la pagina se vuelve a leer y la deduplicacion la absorbe.
 */
public class WazuhPullService {

    public record Resultado(int paginas, int recibidas, int registradas, int duplicadas, int rechazadas, boolean hayMas, String agentes,
            int agentesActualizados, int recuperadas) {
    }

    /** Credenciales SALIENTES registradas desde la interfaz (V7). NINGUNO = solo la referencia del operador. */
    public interface AlmacenCredenciales {
        AlmacenCredenciales NINGUNO = (org, f, proposito) -> Optional.empty();

        Optional<Credencial> buscar(UUID org, Fila f, String proposito);

        /** true si la fuente tiene (o tuvo) credenciales V7 de ese proposito: entonces la referencia del operador no se usa. */
        default boolean gestiona(UUID org, Fila f, String proposito) {
            return false;
        }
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
    static final int MAX_HORAS_RECUPERACION = 72;
    // shortcut: la recuperacion relee desde el inicio de su ventana; mas de 5000 alertas en ella no se completan repitiendo, partir la ventana entonces.
    static final int MAX_PAGINAS_RECUPERACION = 50;
    /** Ids ya vistos que se excluyen en el barrido de solape (index.max_terms_count de OpenSearch es 65536 por defecto). */
    static final int MAX_EXCLUIDOS = 10_000;
    /** Tiempo maximo de un sondeo (ocupa un hilo HTTP); al agotarse se detiene entre paginas y responde hayMas=true. */
    static final long PRESUPUESTO_MS = 120_000;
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
    private final VinculacionWazuh vinculacion;
    private final AlmacenCredenciales almacen;

    public WazuhPullService(boolean habilitado, FuenteRepositorio fuentes, IngestaRepositorio repo, IngestaService ingesta, AgenteRepositorio agentes,
            AuditoriaService auditoria, DestinoSaliente destinos, ClienteHttpsFijado http, UnaryOperator<String> entorno, Clock reloj,
            VinculacionWazuh vinculacion, AlmacenCredenciales almacen) {
        this.vinculacion = vinculacion;
        this.almacen = almacen;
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
        return sondear(actor, fuenteId, null);
    }

    /** recuperarHoras (1..72, opcional): ademas del solape, vuelve a leer esas horas previas al cursor (alertas tardias o de un agente aprobado despues). */
    public Resultado sondear(UsuarioAutenticado actor, UUID fuenteId, Integer recuperarHoras) {
        if (!habilitado) throw new ApiException(HttpStatus.SERVICE_UNAVAILABLE, "WAZUH_PULL_DESHABILITADO", "El cliente PULL de Wazuh no esta habilitado en este servidor.");
        if (recuperarHoras != null && (recuperarHoras < 1 || recuperarHoras > MAX_HORAS_RECUPERACION)) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "PARAMETRO_INVALIDO", "recuperarHoras debe estar entre 1 y " + MAX_HORAS_RECUPERACION + ".");
        }
        // shortcut: exclusion en memoria (monolito de una instancia); con varias replicas usar pg_advisory_lock por fuente.
        if (!enCurso.add(fuenteId)) throw new ApiException(HttpStatus.CONFLICT, "SONDEO_EN_CURSO", "Ya hay un sondeo en curso para esta fuente.");
        try {
            return sondearUnico(actor, fuenteId, recuperarHoras);
        } finally {
            enCurso.remove(fuenteId);
        }
    }

    /**
     * Sondeo AUTOMATICO (lo invoca SondeoWazuhProgramado): cada fuente vencida segun su intervalo se sondea con el mismo codigo que
     * "Consultar ahora" (cursor, solape, deduplicacion, agentes aprobados y autorizados, auditoria) y como actor el sistema (actor_id NULL).
     * Tras fallos seguidos la espera se duplica (tope 24 h o el intervalo si es mayor). Una fuente sin agentes autorizados no se toca: ni red
     * ni auditoria. Una fuente que falla no detiene las demas. Devuelve cuantas se sondearon con exito.
     */
    public int sondearProgramadas() {
        if (!habilitado) return 0;
        Instant ahora = Instant.now(reloj);
        int n = 0;
        for (FuenteRepositorio.Programable p : fuentes.wazuhProgramables()) {
            if (!vencida(p, ahora)) continue;
            try {
                Fila f = fuentes.porId(p.organizacionId(), p.fuenteId()).orElse(null);
                if (f == null || vinculacion.autorizados(p.organizacionId(), f, aprobados(p.organizacionId(), f).keySet()).isEmpty()) continue;
                sondear(new UsuarioAutenticado(null, p.organizacionId(), null, null, "SONDEO_PROGRAMADO"), p.fuenteId(), null);
                n++;
            } catch (RuntimeException e) { // el fallo de red/credencial ya quedo auditado; SONDEO_EN_CURSO = hay uno manual en marcha
                org.slf4j.LoggerFactory.getLogger(WazuhPullService.class).warn("sondeo programado fuente={} omitido: {}", p.fuenteId(),
                        e instanceof ApiException a ? a.getCodigo() : e.getClass().getSimpleName());
            }
        }
        return n;
    }

    static boolean vencida(FuenteRepositorio.Programable p, Instant ahora) {
        if (p.ultimoIntento() == null) return true;
        long espera = Math.min((long) p.intervaloSegundos() << Math.min(p.fallosSeguidos(), 6), Math.max(p.intervaloSegundos(), 86_400L));
        return !ahora.isBefore(p.ultimoIntento().plusSeconds(espera));
    }

    /** Un paso de la verificacion: OK, FALLO u OMITIDO, con un codigo cerrado (nunca el texto remoto). */
    public record Paso(String paso, String estado, String codigo) {
    }

    /** Agente visible con la credencial de la fuente (datos informativos de Wazuh; no identifican la organizacion). */
    public record AgenteVisible(String id, String nombre, String sistemaOperativo, String estado) {
    }

    public record Inspeccion(List<Paso> pasos, String instancia, String clusterUuid, String versionIndexer, String versionManager,
            List<AgenteVisible> agentes) {
    }

    static final int MAX_AGENTES_VISIBLES = 500;
    private static final byte[] BUSQUEDA_VACIA = "{\"size\":0,\"track_total_hits\":false}".getBytes(StandardCharsets.UTF_8);
    private static final java.util.regex.Pattern NO_IMPRIMIBLE = java.util.regex.Pattern.compile("[\\p{Cc}\\p{Cf}\\p{Zl}\\p{Zp}]");

    /**
     * Verificacion de SOLO LECTURA de una fuente WAZUH (asistente "Conectar servidor"): destino permitido, TLS verificado, autenticacion
     * y permiso de busqueda en el Indexer, identidad de la instalacion (cluster_uuid y version), autenticacion en el Manager y agentes
     * visibles. No descarga alertas ni escribe nada en Wazuh. Cada paso falla de forma independiente con un codigo cerrado.
     */
    public Inspeccion inspeccionar(UsuarioAutenticado actor, UUID fuenteId) {
        if (!habilitado) throw new ApiException(HttpStatus.SERVICE_UNAVAILABLE, "WAZUH_PULL_DESHABILITADO", "El cliente PULL de Wazuh no esta habilitado en este servidor.");
        UUID org = actor.organizacionId();
        Fila f = fuentes.porId(org, fuenteId).orElseThrow(() -> ApiException.noEncontrado("Fuente"));
        if (!f.tipo().equals("WAZUH") || f.endpointPublico() == null) {
            throw new ApiException(HttpStatus.CONFLICT, "FUENTE_NO_VERIFICABLE", "Solo se verifica una fuente WAZUH con endpoint del Indexer.");
        }
        JsonNode cfg = leer(f.configuracion());
        String indice = cfg.path("indice").asString("wazuh-alerts-*");
        List<Paso> pasos = new ArrayList<>();
        String cluster = null, versionIx = null, versionMg = null;
        List<AgenteVisible> visibles = new ArrayList<>();

        Validado ix = paso(pasos, "INDEXER_DESTINO", () -> destino(org, actor, f, f.endpointPublico()));
        Credencial c = ix == null ? omitir(pasos, "INDEXER_CREDENCIAL") : paso(pasos, "INDEXER_CREDENCIAL", () -> credencial(org, actor, f, "INDEXER", f.referenciaSecreto(), ix));
        JsonNode info = c == null ? omitir(pasos, "INDEXER_AUTENTICACION") : paso(pasos, "INDEXER_AUTENTICACION", () -> {
            Respuesta r = enviar(ix, "GET", "/", Map.of("Authorization", basic(c)), null);
            if (r.estado() != 200) throw new Fallo("HTTP_" + r.estado());
            return leerRemoto(r);
        });
        if (info != null) {
            cluster = token(info.path("cluster_uuid").asString(""), "[A-Za-z0-9_-]{1,64}");
            versionIx = token(info.path("version").path("number").asString(""), "[0-9A-Za-z.+-]{1,40}");
            if (cluster == null) { // sin identidad de la instalacion no hay verificacion
                pasos.set(pasos.size() - 1, new Paso("INDEXER_AUTENTICACION", "FALLO", "RESPUESTA_INVALIDA"));
                info = null;
            }
        }
        if (info == null || !indice.matches(OperacionesWazuh.INDICE)) omitir(pasos, "INDEXER_LECTURA");
        else paso(pasos, "INDEXER_LECTURA", () -> {
            Respuesta r = enviar(ix, "POST", "/" + indice + "/_search", Map.of("Authorization", basic(c)), BUSQUEDA_VACIA);
            if (r.estado() != 200) throw new Fallo(r.estado() == 403 ? "SIN_PERMISO_LECTURA" : "HTTP_" + r.estado());
            return Boolean.TRUE;
        });

        String manager = cfg.path("managerUrl").asString(null);
        if (manager == null) {
            pasos.add(new Paso("MANAGER", "OMITIDO", "NO_CONFIGURADO"));
        } else {
            Validado m = paso(pasos, "MANAGER_DESTINO", () -> destino(org, actor, f, manager));
            Credencial cm = m == null ? omitir(pasos, "MANAGER_CREDENCIAL")
                    : paso(pasos, "MANAGER_CREDENCIAL", () -> credencial(org, actor, f, "MANAGER", cfg.path("managerReferencia").asString(null), m));
            String jwt = cm == null ? omitir(pasos, "MANAGER_AUTENTICACION") : paso(pasos, "MANAGER_AUTENTICACION", () -> {
                Respuesta t = enviar(m, "POST", "/security/user/authenticate", Map.of("Authorization", basic(cm)), null);
                if (t.estado() != 200) throw new Fallo("HTTP_" + t.estado());
                String tk = leerRemoto(t).path("data").path("token").asString("");
                if (!tk.matches("[A-Za-z0-9._-]{10,4096}")) throw new Fallo("RESPUESTA_INVALIDA");
                return tk;
            });
            if (jwt == null) {
                omitir(pasos, "MANAGER_INFO");
                omitir(pasos, "MANAGER_AGENTES");
            } else {
                JsonNode raiz = paso(pasos, "MANAGER_INFO", () -> {
                    Respuesta r = enviar(m, "GET", "/", Map.of("Authorization", "Bearer " + jwt), null);
                    if (r.estado() != 200) throw new Fallo("HTTP_" + r.estado());
                    return leerRemoto(r);
                });
                if (raiz != null) versionMg = token(raiz.path("data").path("api_version").asString(""), "[0-9A-Za-z.+-]{1,40}");
                JsonNode lista = paso(pasos, "MANAGER_AGENTES", () -> {
                    Respuesta r = enviar(m, "GET", "/agents?select=id,name,os.name,os.version,status&limit=" + MAX_AGENTES_VISIBLES,
                            Map.of("Authorization", "Bearer " + jwt), null);
                    if (r.estado() != 200) throw new Fallo(r.estado() == 403 ? "SIN_PERMISO_LECTURA" : "HTTP_" + r.estado());
                    return leerRemoto(r).path("data").path("affected_items");
                });
                if (lista != null && lista.isArray()) {
                    for (JsonNode a : lista) {
                        String id = token(a.path("id").asString(""), "[A-Za-z0-9._-]{1,100}");
                        if (id == null || id.equals("000") || visibles.size() >= MAX_AGENTES_VISIBLES) continue; // 000 es el propio Manager
                        String so = ((texto(a.path("os").path("name")) == null ? "" : texto(a.path("os").path("name"))) + " "
                                + (texto(a.path("os").path("version")) == null ? "" : texto(a.path("os").path("version")))).strip();
                        visibles.add(new AgenteVisible(id, texto(a.path("name")), so.isEmpty() ? null : so, texto(a.path("status"))));
                    }
                }
            }
        }
        return new Inspeccion(List.copyOf(pasos), AsignacionesWazuh.instancia(f.endpointPublico()), cluster, versionIx, versionMg,
                List.copyOf(visibles));
    }

    private static <T> T paso(List<Paso> pasos, String nombre, java.util.function.Supplier<T> accion) {
        try {
            T r = accion.get();
            pasos.add(new Paso(nombre, "OK", null));
            return r;
        } catch (Fallo e) {
            pasos.add(new Paso(nombre, "FALLO", e.codigo()));
        } catch (ApiException e) {
            pasos.add(new Paso(nombre, "FALLO", e.getCodigo()));
        }
        return null;
    }

    private static <T> T omitir(List<Paso> pasos, String nombre) {
        pasos.add(new Paso(nombre, "OMITIDO", null));
        return null;
    }

    private static String token(String v, String patron) {
        return v != null && v.matches(patron) ? v : null;
    }

    /** Texto informativo remoto: sin caracteres de control ni de formato y con longitud acotada. */
    private static String texto(JsonNode n) {
        if (n == null || !n.isString()) return null;
        String s = NO_IMPRIMIBLE.matcher(n.asString()).replaceAll(" ").strip();
        return s.isEmpty() ? null : WazuhNormalizador.recortar(s, 200);
    }

    public boolean habilitado() {
        return habilitado;
    }

    /** Conteos acumulados de un sondeo. recuperadas = senales NUEVAS halladas al releer el solape o la ventana de recuperacion. */
    private static final class Conteo {
        int paginas, recibidas, registradas, duplicadas, rechazadas, recuperadas;
        long limite;
    }

    private Resultado sondearUnico(UsuarioAutenticado actor, UUID fuenteId, Integer recuperarHoras) {
        UUID org = actor.organizacionId();
        Fila f = fuentes.porId(org, fuenteId).orElseThrow(() -> ApiException.noEncontrado("Fuente"));
        if (!f.tipo().equals("WAZUH") || !f.modo().equals("PULL") || !f.activa() || f.endpointPublico() == null) {
            throw new ApiException(HttpStatus.CONFLICT, "FUENTE_NO_SONDEABLE", "Solo se sondea una fuente WAZUH en modo PULL, activa y con endpoint.");
        }
        JsonNode cfg = leer(f.configuracion());
        String indice = cfg.path("indice").asString("wazuh-alerts-*");
        if (!indice.matches(OperacionesWazuh.INDICE)) throw new ApiException(HttpStatus.CONFLICT, "FUENTE_NO_SONDEABLE", "Indice no valido.");
        Validado indexer = destino(org, actor, f, f.endpointPublico());
        Credencial cred = credencial(org, actor, f, "INDEXER", f.referenciaSecreto(), indexer);
        Map<String, UUID> aprobados = aprobados(org, f);
        // A1: ademas de APROBADO en la organizacion, el agente de ESTA instancia debe estar asignado por el operador a ESTA organizacion,
        // o la instancia ser DEDICADA y verificada por ella sin que otra organizacion haya demostrado acceso (VinculacionWazuh).
        int sinAsignar = aprobados.size();
        aprobados.keySet().retainAll(vinculacion.autorizados(org, f, aprobados.keySet()));
        sinAsignar -= aprobados.size();

        // Un cursor ilegible se descarta (vuelve a la ventana inicial; la deduplicacion absorbe lo repetido).
        String cursor = repo.ultimoCursor(org, f.id()).filter(c -> c.matches("\\d{1,19}\\|.+")).orElse(null);
        Conteo k = new Conteo();
        k.limite = System.currentTimeMillis() + PRESUPUESTO_MS;
        boolean hayMas = false;
        if (!aprobados.isEmpty()) { // sin agentes aprobados no se descarga ninguna alerta (minimizacion)
            List<String> ids = aprobados.keySet().stream().sorted().toList();
            long margen = recuperarHoras == null ? 0 : recuperarHoras * 3_600_000L;
            try {
                // 1) Solape o recuperacion: [cursor - max(10 min, recuperarHoras), cursor]. Relee alertas indexadas tarde con un timestamp
                //    ya superado; NO mueve el cursor (antes el solape lo hacia retroceder y con mas de 1000 alertas se estancaba).
                //    Excluye los id ya registrados en la ventana: solo vuelve lo que falta, no se relee siempre lo mismo.
                if (cursor != null) {
                    long c = Long.parseLong(cursor.substring(0, cursor.indexOf('|')));
                    long desde = c - Math.max(SOLAPE_SEGUNDOS * 1000, margen);
                    List<String> vistas = repo.identificadoresEnVentana(org, "WAZUH", f.clave(), Instant.ofEpochMilli(desde),
                            Instant.ofEpochMilli(c).plusNanos(999_999), MAX_EXCLUIDOS); // el sort del Indexer trunca a ms: cubrir todo ese ms
                    // shortcut: con mas de MAX_EXCLUIDOS ya vistas no se excluye nada y el barrido relee siempre las primeras paginas de la ventana
                    // (lo posterior de ESA ventana no se alcanza; hayMas=true). Lab: ~1000 alertas/dia. Con mas volumen, cursor propio de recuperacion.
                    hayMas |= barrer(org, f, indexer, indice, cred, ids, vistas.size() > MAX_EXCLUIDOS ? List.of() : vistas, desde, c, null,
                            recuperarHoras == null ? MAX_PAGINAS : MAX_PAGINAS_RECUPERACION, false, k);
                }
                // 2) Avance: search_after exacto desde el cursor (o la ventana inicial); el cursor solo avanza.
                Long desde = cursor != null ? null : Instant.now(reloj).toEpochMilli() - Math.max(VENTANA_INICIAL_HORAS * 3_600_000L, margen);
                hayMas |= barrer(org, f, indexer, indice, cred, ids, List.of(), desde, null, cursor, MAX_PAGINAS, true, k);
            } catch (Fallo e) {
                throw fallido(org, actor, f, "INDEXER:" + e.codigo() + ",PAGINAS:" + k.paginas);
            } catch (ApiException e) {
                throw e;
            } catch (RuntimeException e) { // error de BD u otro inesperado: el lote se revirtio y el cursor quedo en la ultima pagina correcta
                throw fallido(org, actor, f, "INDEXER:PROCESADO_ERROR,PAGINAS:" + k.paginas);
            }
        }
        String estadoAgentes = "NO_CONFIGURADO";
        int actualizados = 0;
        String manager = cfg.path("managerUrl").asString(null);
        if (manager != null) {
            try {
                Validado m = destino(org, actor, f, manager);
                actualizados = sincronizarAgentes(m, credencial(org, actor, f, "MANAGER", cfg.path("managerReferencia").asString(null), m), org, aprobados);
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
        auditoria.registrar(org, actor.usuarioId(), "WAZUH_SONDEO", "fuente_integracion", f.id(), "PAGINAS:" + k.paginas + ",NUEVAS:" + k.registradas
                + ",RECUPERADAS:" + k.recuperadas + ",DUPLICADAS:" + k.duplicadas + ",RECHAZADAS:" + k.rechazadas + ",APROBADOS:" + aprobados.size() + ",SIN_ASIGNAR:" + sinAsignar
                + ",HAY_MAS:" + (hayMas ? "SI" : "NO") + (recuperarHoras == null ? "" : ",RECUPERAR_HORAS:" + recuperarHoras) + ",AGENTES:" + estadoAgentes);
        return new Resultado(k.paginas, k.recibidas, k.registradas, k.duplicadas, k.rechazadas, hayMas, estadoAgentes, actualizados, k.recuperadas);
    }

    /**
     * Lee paginas de [gte, lte] (extremos opcionales) despues de `despues`, hasta maxPaginas. Con `avanza` guarda el cursor de cada
     * pagina procesada; si no, la ejecucion queda sin cursor y no lo mueve. Devuelve true si se agoto el limite con la ultima pagina
     * llena (puede quedar algo: el sondeo NO esta completo y hay que repetirlo).
     */
    private boolean barrer(UUID org, Fila f, Validado indexer, String indice, Credencial cred, List<String> agentesIds, List<String> excluir,
            Long gte, Long lte, String despues, int maxPaginas, boolean avanza, Conteo k) {
        for (int p = 0; p < maxPaginas; p++) {
            if (System.currentTimeMillis() > k.limite) return true; // presupuesto agotado: lo pendiente queda para el siguiente sondeo
            List<Hit> hits = buscar(indexer, indice, cred, agentesIds, excluir, gte, lte, despues);
            if (hits.isEmpty()) return false;
            k.paginas++;
            String inicio = despues;
            despues = hits.get(hits.size() - 1).cursor();
            IngestaResponse r = ingesta.procesarLote(new ContextoFuente(org, f.id()), "WAZUH", null, hits, (h, fuente) -> guardar(org, fuente, h, agentesIds));
            if (avanza) repo.fijarCursor(org, r.ejecucionId(), inicio, despues);
            k.recibidas += r.recibidos();
            k.registradas += r.registrados();
            k.duplicadas += r.duplicados();
            k.rechazadas += r.fallidos();
            if (!avanza) k.recuperadas += r.registrados();
            if (hits.size() < TAMANO_PAGINA) return false;
        }
        return true;
    }

    private ApiException fallido(UUID org, UsuarioAutenticado actor, Fila f, String motivo) {
        auditoria.registrar(org, actor.usuarioId(), "WAZUH_SONDEO_FALLIDO", "fuente_integracion", f.id(), motivo);
        return new ApiException(HttpStatus.BAD_GATEWAY, "WAZUH_NO_DISPONIBLE", "No se pudo consultar Wazuh. Revise el endpoint, el certificado y la credencial.");
    }

    record Hit(String documentoId, JsonNode fuente, String cursor) {
    }

    private boolean guardar(UUID org, Fila fuente, Hit h, List<String> aprobados) {
        Alerta a = WazuhNormalizador.normalizar(h.fuente(), h.documentoId(), reloj);
        // Mapeo autorizado: solo un agente APROBADO de esta fuente atribuye la alerta a la organizacion (nombre, IP o grupo no cuentan).
        // Se comprueba aunque la consulta ya filtre por agent.id: el filtro del Indexer no es una frontera de confianza. La lista es la
        // leida de la BD al iniciar este sondeo (una revocacion concurrente rige desde el sondeo siguiente).
        if (a.agenteId() == null || !aprobados.contains(a.agenteId())) throw new Rechazo("AGENTE_NO_APROBADO");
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

    /** wazuh_agent_id -> id interno de los agentes APROBADOS de la fuente. */
    private Map<String, UUID> aprobados(UUID org, Fila f) {
        Map<String, UUID> m = new HashMap<>();
        for (int pag = 0; ; pag++) {
            List<AgenteResponse> l = agentes.listar(org, "APROBADO", f.id(), pag, 500);
            l.forEach(a -> m.put(a.wazuhAgentId(), a.id()));
            if (l.size() < 500) return m;
        }
    }

    /**
     * Una pagina del Indexer (contrato de wazuh-template.json 4.14: `timestamp` es date "date_optional_time||epoch_millis", `id` y
     * `agent.id` son keyword). Filtro: solo agentes aprobados de la fuente y rango opcional en epoch_millis; orden (timestamp, id)
     * ascendente y search_after exacto sobre ese par.
     */
    private List<Hit> buscar(Validado indexer, String indice, Credencial cred, List<String> agentesIds, List<String> excluir, Long gte, Long lte,
            String despues) {
        ObjectNode q = JSON.createObjectNode();
        q.put("size", TAMANO_PAGINA);
        q.put("track_total_hits", false);
        q.putObject("_source").putArray("excludes").add("full_log");
        ArrayNode orden = q.putArray("sort");
        orden.addObject().putObject("timestamp").put("order", "asc");
        orden.addObject().putObject("id").put("order", "asc");
        ObjectNode bool = q.putObject("query").putObject("bool");
        ArrayNode filtro = bool.putArray("filter");
        if (!excluir.isEmpty()) {
            ArrayNode no = bool.putArray("must_not").addObject().putObject("terms").putArray("id");
            excluir.forEach(no::add);
        }
        filtro.addObject().putObject("exists").put("field", "id");
        filtro.addObject().putObject("exists").put("field", "timestamp");
        ArrayNode terms = filtro.addObject().putObject("terms").putArray("agent.id");
        agentesIds.forEach(terms::add);
        if (gte != null || lte != null) {
            ObjectNode r = filtro.addObject().putObject("range").putObject("timestamp");
            if (gte != null) r.put("gte", gte);
            if (lte != null) r.put("lte", lte);
            r.put("format", "epoch_millis");
        }
        if (despues != null) {
            int i = despues.indexOf('|');
            q.putArray("search_after").add(Long.parseLong(despues.substring(0, i))).add(despues.substring(i + 1));
        }
        Respuesta r = enviar(indexer, "POST", "/" + indice + "/_search", Map.of("Authorization", basic(cred)),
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
    private int sincronizarAgentes(Validado m, Credencial cred, UUID org, Map<String, UUID> aprobados) {
        if (aprobados.isEmpty()) return -1;
        Respuesta t = enviar(m, "POST", "/security/user/authenticate", Map.of("Authorization", basic(cred)), null);
        if (t.estado() != 200) throw new Fallo("HTTP_" + t.estado());
        String token = leerRemoto(t).path("data").path("token").asString("");
        if (!token.matches("[A-Za-z0-9._-]{10,4096}")) throw new Fallo("RESPUESTA_INVALIDA");
        List<String> ids = new ArrayList<>(aprobados.keySet()); // validados por el CHECK de agentes_wazuh: [A-Za-z0-9._-]
        int n = 0;
        for (int desde = 0; desde < ids.size(); desde += LOTE_AGENTES) {
            String lista = String.join(",", ids.subList(desde, Math.min(ids.size(), desde + LOTE_AGENTES)));
            Respuesta r = enviar(m, "GET", "/agents?select=id,status,lastKeepAlive&limit=" + LOTE_AGENTES + "&agents_list=" + lista,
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

    private Validado destino(UUID org, UsuarioAutenticado actor, Fila f, String url) {
        try {
            return destinos.validar(url);
        } catch (Rechazado r) {
            auditoria.registrar(org, actor.usuarioId(), "WAZUH_DESTINO_RECHAZADO", "fuente_integracion", f.id(), "CODIGO:" + r.codigo());
            throw new ApiException(HttpStatus.CONFLICT, "DESTINO_NO_PERMITIDO", "El destino configurado no esta permitido para conexiones salientes.");
        }
    }

    /**
     * Credencial de la fuente para ese proposito: primero la registrada desde la interfaz (V7, cifrada y ligada a organizacion, fuente,
     * proposito y destino); si no hay, la referencia del operador ligada a organizacion y destino. Cualquier discrepancia da el mismo
     * error (no revela cual fue).
     */
    Credencial credencial(UUID org, UsuarioAutenticado actor, Fila f, String proposito, String referencia, Validado destino) {
        Optional<Credencial> registrada = almacen.buscar(org, f, proposito);
        if (registrada.isPresent()) return registrada.get();
        // revocada o ilegible: NO se vuelve a la referencia del operador (revocar debe cortar el acceso; auditoria A5)
        if (almacen.gestiona(org, f, proposito)) {
            auditoria.registrar(org, actor.usuarioId(), "WAZUH_CREDENCIAL_RECHAZADA", "fuente_integracion", f.id(), "CREDENCIAL_SALIENTE_NO_VIGENTE");
            throw new ApiException(HttpStatus.CONFLICT, "CREDENCIAL_NO_DISPONIBLE", "La credencial de la fuente no esta disponible para este destino.");
        }
        ApiException no = new ApiException(HttpStatus.CONFLICT, "CREDENCIAL_NO_DISPONIBLE", "La credencial de la fuente no esta disponible para este destino.");
        String valor = referencia != null && referencia.matches("env:INCIDESEC_WAZUH_CRED_[A-Z0-9_]{1,60}") ? entorno.apply(referencia.substring(4)) : null;
        JsonNode c;
        try {
            c = JSON.readTree(valor == null ? "{}" : valor);
        } catch (RuntimeException e) {
            c = JSON.createObjectNode();
        }
        String host = destino.uri().getHost().toLowerCase(java.util.Locale.ROOT);
        String esperado = (host.endsWith(".") ? host.substring(0, host.length() - 1) : host) + ":" + destino.puerto();
        if (!org.toString().equals(c.path("organizacion").asString("")) || !esperado.equals(c.path("destino").asString("").toLowerCase(java.util.Locale.ROOT))
                || c.path("usuario").asString("").isEmpty() || c.path("password").asString("").isEmpty() || c.path("usuario").asString().contains(":")) {
            auditoria.registrar(org, actor.usuarioId(), "WAZUH_CREDENCIAL_RECHAZADA", "fuente_integracion", f.id(), "REFERENCIA_NO_LIGADA");
            throw no;
        }
        return new Credencial(c.get("usuario").asString(), c.get("password").asString());
    }

    /** Toda llamada a Wazuh pasa por aqui: solo operaciones de la lista de solo lectura (OperacionesWazuh). */
    private Respuesta enviar(Validado d, String metodo, String ruta, Map<String, String> cabeceras, byte[] cuerpo) {
        OperacionesWazuh.exigir(metodo, ruta);
        return http.enviar(d, metodo, base(d) + ruta, cabeceras, cuerpo);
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
