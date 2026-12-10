package com.incidesec.backend.integraciones.servicio;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.env.Environment;
import org.springframework.core.env.Profiles;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import com.incidesec.backend.notificaciones.servicio.EventosNotificacion;
import com.incidesec.backend.ia.servicio.ClienteIa;
import com.incidesec.backend.incidentes.servicio.IncidenteService;
import com.incidesec.backend.incidentes.web.dto.IncidenteDtos.CrearIncidenteRequest;
import com.incidesec.backend.senales.repositorio.RelevanciaSql;
import com.incidesec.backend.senales.repositorio.SenalRepositorio;
import com.incidesec.backend.seguridad.seguridad.UsuarioAutenticado;
import com.incidesec.backend.seguridad.servicio.AuditoriaService;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Creacion AUTOMATICA de incidentes desde senales de Wazuh: senal normalizada y deduplicada -> criterio determinista de severidad -> clasificacion de IA1 (TF-IDF + LinearSVC)
 * -> incidente en estado NUEVO, SIN responsable y pendiente de revision humana. La IA propone; una persona confirma, descarta como falso positivo, asigna, evalua el riesgo y cierra.
 * <ul>
 *   <li>Solo actua con la fuente WAZUH de la organizacion configurada con {@code incidentesAutomaticos=true} y un {@code incidentesCreadoPor} (usuario ACTIVO); apagado por defecto.</li>
 *   <li>Una senal que no cumple (severidad baja, abstencion, sin categoria util) NO se toca: sigue PENDIENTE para revision humana y queda anotada (auditoria) para no reevaluarla.</li>
 *   <li>Sin IA, sin modelo o con fallo transitorio no se crea nada ni se anota: se reintenta en el siguiente ciclo.</li>
 *   <li>Un modelo no validado (BORRADOR) solo se admite en laboratorio (perfil «test») y con permitir-no-validado=true; el incidente lo declara.</li>
 *   <li>Deduplicacion: una senal ya asociada o ya evaluada no se vuelve a procesar; una alerta del mismo agente y regla con un incidente abierto de las ultimas 24 h se AGRUPA en ese incidente.</li>
 *   <li>Trazabilidad en la descripcion y la auditoria: fuente, agente, regla, nivel, id de alerta, senal, modelo y version, categoria, margen y umbral. Nunca cierra, descarta, contiene ni evalua riesgo.</li>
 *   <li>Tres autenticaciones fallidas NO prueban un acceso exitoso: el texto del incidente lo dice y no afirma compromiso.</li>
 * </ul>
 */
@Service
public class IncidenteAutomaticoWazuh {
    private EventosNotificacion eventos;

    /** Opcional: sin el bean (pruebas unitarias) no se emiten avisos. */
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    void setEventos(EventosNotificacion eventos) {
        this.eventos = eventos;
    }


    private static final Logger LOG = LoggerFactory.getLogger(IncidenteAutomaticoWazuh.class);
    private static final JsonMapper JSON = JsonMapper.builder().build();
    static final String CRITERIO = "wazuh-incidente-automatico-1";
    /** Criterio comun de ALTA sospecha: el mismo que muestra la bandeja (RelevanciaSql.SEVERIDAD_ALTA_SOSPECHA = nivel Wazuh >= 11). */
    static final int SEVERIDAD_MINIMA_POR_DEFECTO = RelevanciaSql.SEVERIDAD_ALTA_SOSPECHA;
    private static final Set<String> CATEGORIAS = Set.of("PHISHING", "MALWARE", "ACCESO_NO_AUTORIZADO", "USO_INDEBIDO_DE_DATOS", "VULNERABILIDAD_CONFIGURACION");
    private static final int MAX_TEXTO = 4000;

    public record Resultado(UUID senalId, String estado, String motivo, UUID incidenteId) {
    }

    record Candidata(UUID org, UUID senal, String titulo, String descripcion, Integer severidad, String alertaId, String reglaId, Integer nivel, String agenteId, String agente,
            String cfg, String eventoWindows, String amenazaDefender, java.time.Instant fechaEvento, String cuentaHash, String ipOrigen, String deteccionId) {
    }

    /** Evidencia tecnica solida que no depende de IA 1 (criterio {@value #CRITERIO_TECNICO}). categoria: de las 5 de la taxonomia; codigo: motivo explicable. */
    record Evidencia(String categoria, String codigo, String texto) {
    }

    static final String CRITERIO_TECNICO = "wazuh-evidencia-tecnica-1";
    /** Reglas de Wazuh que YA agregan varios fallos de autenticacion (laboratorio: 60204). */
    static final Set<String> REGLAS_CORRELACION_AUTH = Set.of("60204");

    /** Estado de Defender segun el evento de Windows: 1116 deteccion, 1117 accion ejecutada por el antivirus; otro evento no se interpreta. */
    static String estadoDefender(String evento) {
        if ("1116".equals(evento)) return "deteccion (aun sin accion informada)";
        if ("1117".equals(evento)) return "accion ejecutada por el antivirus";
        return "evento de Defender " + (evento == null ? "sin identificador" : evento) + " (estado posterior no interpretado)";
    }
    /** Fallos de inicio de sesion (4625) del mismo agente en la ventana: umbral de INCIDENTE (el de senal relevante es menor: RelevanciaSql.FALLOS_RELEVANTES). */
    static final int FALLOS_INCIDENTE = 5;

    /**
     * Determinista y sin red: Defender con nombre de amenaza, o {@value #FALLOS_INCIDENTE}+ fallos de autenticacion del mismo agente en la ventana. Un inicio de sesion
     * exitoso, un escaneo de Defender o un cambio de registro NO son evidencia; la severidad alta por si sola tampoco (la interpreta IA 1 como antes).
     */
    static Optional<Evidencia> evidenciaTecnica(String reglaId, String eventoWindows, String amenazaDefender, int fallosEnVentana, String agente) {
        if (esReglaDeCumplimiento(reglaId)) return Optional.empty();
        if (amenazaDefender != null && !amenazaDefender.isBlank()) {
            return Optional.of(new Evidencia("MALWARE", "DEFENDER_DETECCION", "Windows Defender informo la amenaza \"" + amenazaDefender + "\" en el agente " + nz(agente) + " (" + estadoDefender(eventoWindows) + ")"
                    + ". Una deteccion no prueba por si sola que la amenaza se ejecutara ni que siga activa; las alertas de la misma amenaza se agrupan en este incidente en vez de crear otros."));
        }
        // Regla de correlacion de Wazuh (60204: multiples fallos de inicio de sesion): es la MISMA evidencia que los 4625 que la componen; crea/agrupa el mismo incidente (misma clave)
        // y nunca se suma a ellos. Su nivel solo la hace visible como senal relevante.
        if (REGLAS_CORRELACION_AUTH.contains(reglaId == null ? "" : reglaId.trim())) {
            return Optional.of(new Evidencia("ACCESO_NO_AUTORIZADO", "FALLOS_AUTENTICACION_REPETIDOS", "Wazuh correlaciono multiples fallos de inicio de sesion del agente " + nz(agente)
                    + " (regla " + reglaId + "). Los fallos repetidos no prueban un acceso exitoso ni un ataque: revise cuenta, origen y si hubo un inicio exitoso posterior."));
        }
        boolean fallo = "4625".equals(eventoWindows) || "60122".equals(reglaId);
        if (fallo && fallosEnVentana >= FALLOS_INCIDENTE) {
            return Optional.of(new Evidencia("ACCESO_NO_AUTORIZADO", "FALLOS_AUTENTICACION_REPETIDOS", fallosEnVentana + " fallos de inicio de sesion (evento 4625) del agente " + nz(agente)
                    + " en " + RelevanciaSql.VENTANA_MIN + " minutos. Los fallos repetidos no prueban un acceso exitoso ni un ataque: pueden ser contrasenas olvidadas o un servicio mal configurado; revise cuenta, origen y si hubo un inicio exitoso posterior."));
        }
        return Optional.empty();
    }

    private final JdbcTemplate jdbc;
    private final ClienteIa ia;
    private final IncidenteService incidentes;
    private final SenalRepositorio senales;
    private final AuditoriaService auditoria;
    private final TransactionTemplate tx;
    private final boolean habilitado;
    private final boolean permitirNoValidado;
    private final int lote;

    public IncidenteAutomaticoWazuh(JdbcTemplate jdbc, ClienteIa ia, IncidenteService incidentes, SenalRepositorio senales, AuditoriaService auditoria, PlatformTransactionManager tm,
            Environment env, @Value("${incidesec.wazuh.incidentes-automaticos.habilitado:false}") boolean habilitado,
            @Value("${incidesec.wazuh.incidentes-automaticos.permitir-no-validado:false}") boolean permitirNoValidado,
            @Value("${incidesec.wazuh.incidentes-automaticos.lote:20}") int lote) {
        if (permitirNoValidado && !env.acceptsProfiles(Profiles.of("test"))) {
            throw new IllegalStateException("incidesec.wazuh.incidentes-automaticos.permitir-no-validado solo se admite en laboratorio (perfil 'test').");
        }
        this.jdbc = jdbc;
        this.ia = ia;
        this.incidentes = incidentes;
        this.senales = senales;
        this.auditoria = auditoria;
        this.tx = new TransactionTemplate(tm);
        this.habilitado = habilitado;
        this.permitirNoValidado = permitirNoValidado;
        this.lote = Math.max(1, Math.min(lote, 200));
    }

    @Scheduled(fixedDelayString = "${incidesec.wazuh.incidentes-automaticos.intervalo-ms:60000}", initialDelayString = "${incidesec.wazuh.incidentes-automaticos.intervalo-ms:60000}")
    void ciclo() {
        if (!habilitado) return; // sin IA solo se evalua la via de evidencia tecnica (determinista)
        try {
            procesarLote().forEach(r -> LOG.info("incidente automatico wazuh: senal {} -> {} {}", r.senalId(), r.estado(), r.motivo() == null ? "" : r.motivo()));
        } catch (RuntimeException e) {
            LOG.warn("incidente automatico wazuh: el ciclo fallo ({})", e.getClass().getSimpleName());
        }
    }

    /** Evalua hasta {@code lote} senales PENDIENTES de las fuentes con la automatizacion encendida, las mas antiguas primero. Visible para pruebas. */
    public List<Resultado> procesarLote() {
        List<Candidata> c = jdbc.query("""
                SELECT * FROM (SELECT DISTINCT ON (s.id) s.organizacion_id, s.id, s.titulo, s.descripcion, s.severidad_tecnica, w.wazuh_alert_id, w.wazuh_rule_id, w.wazuh_rule_level,
                       w.wazuh_agent_id, w.wazuh_agent_name, f.configuracion_no_secreta::text, s.recibida_at, w.windows_event_id, w.defender_amenaza, s.fecha_evento, w.detalle_tecnico->>'cuentaHash', host(w.ip_origen), w.detalle_tecnico->>'detectionId'
                  FROM senales s
                  JOIN senales_wazuh w ON w.organizacion_id = s.organizacion_id AND w.senal_id = s.id
                  JOIN fuentes_integracion f ON f.organizacion_id = s.organizacion_id AND f.tipo = 'WAZUH' AND f.activa AND f.deleted_at IS NULL AND (w.fuente_id IS NULL OR f.id = w.fuente_id)
                 WHERE s.fuente_tipo = 'WAZUH' AND s.deleted_at IS NULL AND s.estado = 'PENDIENTE' AND s.recibida_at > now() - interval '7 days'
                   AND f.configuracion_no_secreta ->> 'incidentesAutomaticos' = 'true'
                   AND NOT EXISTS (SELECT 1 FROM incidente_senal x WHERE x.organizacion_id = s.organizacion_id AND x.senal_id = s.id)
                   AND NOT EXISTS (SELECT 1 FROM eventos_auditoria a WHERE a.organizacion_id = s.organizacion_id AND a.entidad = 'senal' AND a.entidad_id = s.id
                                      AND a.accion = 'WAZUH_AUTOMATIZACION_EVALUADA')
                 ORDER BY s.id, f.creada_at) q ORDER BY q.recibida_at, q.severidad_tecnica DESC NULLS LAST LIMIT ?
                """, (rs, n) -> new Candidata(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class), rs.getString(3), rs.getString(4), (Integer) rs.getObject(5), rs.getString(6), rs.getString(7),
                        (Integer) rs.getObject(8), rs.getString(9), rs.getString(10), rs.getString(11), rs.getString(13), rs.getString(14),
                        rs.getObject(15, java.time.OffsetDateTime.class).toInstant(), rs.getString(16), rs.getString(17), rs.getString(18)), lote);
        List<Resultado> r = new ArrayList<>();
        for (Candidata x : c) {
            procesar(x).ifPresent(r::add);
        }
        return r;
    }

    /** Reglas del modulo SCA de Wazuh (CIS benchmarks): ids 19000 a 19999. */
    static boolean esReglaDeCumplimiento(String reglaId) {
        try {
            int id = Integer.parseInt(reglaId == null ? "" : reglaId.trim());
            return id >= 19000 && id <= 19999;
        } catch (NumberFormatException e) {
            return false;
        }
    }

    private Optional<Resultado> procesar(Candidata c) {
        JsonNode cfg = leer(c.cfg());
        int minima = entero(cfg.path("incidentesSeveridadMinima"), SEVERIDAD_MINIMA_POR_DEFECTO);
        // Reglas SCA/CIS de Wazuh (ids 19000-19999) son comprobaciones de CUMPLIMIENTO, no incidentes: nunca se automatizan, ni aunque la severidad fuera alta ni aunque el modelo
        // opine otra cosa (medido: el clasificador VCDB las etiqueta con confianza como USO_INDEBIDO_DE_DATOS, que es una categoria equivocada).
        if (esReglaDeCumplimiento(c.reglaId())) return Optional.of(omitir(c, "EVENTO_DE_CUMPLIMIENTO"));
        UUID responsable = uuid(cfg.path("incidentesCreadoPor"));
        boolean responsableValido = responsable != null && usuarioActivo(c.org(), responsable);
        // via 1 (evidencia tecnica solida, sin depender de IA 1): una abstencion NO la anula; la severidad por si sola no la sustituye
        boolean posibleFallo = "4625".equals(c.eventoWindows()) || "60122".equals(c.reglaId());
        int fallos = posibleFallo ? fallosAutenticacion(c) : 0;
        // Evento tardio o fuera de orden: aunque su ventana propia no alcance 5, pertenece al episodio ya creado si cae a <= 10 min de una de sus senales.
        if (posibleFallo && fallos < FALLOS_INCIDENTE && !abiertoPara(c, claveFallos(c), Modo.EPISODIO).isEmpty()) fallos = FALLOS_INCIDENTE;
        var tecnica = evidenciaTecnica(c.reglaId(), c.eventoWindows(), c.amenazaDefender(), fallos, c.agente());
        if (tecnica.isPresent()) {
            if (!responsableValido) return Optional.of(omitir(c, "SIN_RESPONSABLE_AUTOMATICO"));
            Evidencia ev = tecnica.get();
            boolean defender = "DEFENDER_DETECCION".equals(ev.codigo());
            boolean conId = defender && c.deteccionId() != null;
            // Fallos: un episodio por agente (separado por >10 min). Defender con Detection ID: UN hallazgo (1116 + 1117 comparten ID) y otro ID es otro incidente; sin ID: amenaza + agente + tiempo.
            String claveT = defender ? "wazuh|" + nz(c.agenteId()) + "|DEFENDER_DETECCION|" + nz(c.amenazaDefender()) + (conId ? "|" + c.deteccionId() : "") : claveFallos(c);
            Modo modo = conId ? Modo.CLAVE_UNICA : Modo.EPISODIO;
            try {
                return Optional.of(tx.execute(s -> crearOAgrupar(c, responsable, ev.categoria(), claveT, descripcionTecnica(c, ev, "Clave de agrupacion: " + claveT),
                        Map.of("criterio", CRITERIO_TECNICO, "codigo", ev.codigo(), "relevancia", RelevanciaSql.VERSION), "FALLOS_AUTENTICACION_REPETIDOS".equals(ev.codigo()), modo)));
            } catch (RuntimeException e) {
                LOG.error("incidente automatico wazuh: senal {} no procesada ({})", c.senal(), e.getClass().getSimpleName());
                return Optional.empty();
            }
        }
        if (!ia.habilitada()) return Optional.empty(); // la via por IA 1 espera al servicio; no se anota
        if (c.severidad() == null || c.severidad() < minima) return Optional.of(omitir(c, "SEVERIDAD_INSUFICIENTE"));
        if (!responsableValido) return Optional.of(omitir(c, "SIN_RESPONSABLE_AUTOMATICO"));

        JsonNode b;
        try {
            var r = ia.post("/v1/clasificar", JSON.createObjectNode().put("texto", recortar(textoEvidencia(c), MAX_TEXTO)));
            if (r.estado() != 200) return Optional.empty(); // sin modelo, sin servicio o error transitorio: no se anota, se reintenta
            b = r.cuerpo();
        } catch (RuntimeException e) {
            return Optional.empty();
        }
        JsonNode m = b.path("modelo");
        String categoria = b.path("categoria").isString() ? b.path("categoria").asString() : null;
        boolean abstencion = b.path("abstencion").asBoolean(true);
        String version = m.path("version_modelo").asString(null);
        String sha = m.path("sha256_modelo").asString(null);
        if (!b.path("margen").isNumber() || version == null || sha == null || !sha.matches("[0-9a-f]{64}") || version.length() > 50) return Optional.empty(); // respuesta malformada: no se usa
        boolean validado = "VALIDADO".equals(m.path("estado").asString(""));
        if (!validado && !permitirNoValidado) return Optional.empty(); // un modelo no validado nunca crea incidentes fuera del laboratorio autorizado
        if (abstencion || categoria == null || !CATEGORIAS.contains(categoria)) return Optional.of(omitir(c, "ABSTENCION_O_SIN_CATEGORIA"));

        double margen = b.path("margen").asDouble();
        double umbral = b.path("umbral").asDouble();
        String clave = "wazuh|" + nz(c.agenteId()) + "|" + nz(c.reglaId());
        try {
            return Optional.of(tx.execute(s -> crearOAgrupar(c, responsable, categoria, clave, descripcion(c, categoria, margen, umbral, version, sha, validado, "Clave de agrupacion: " + clave),
                    Map.of("categoriaIa", categoria, "modelo", version, "margen", Double.toString(margen), "modeloValidado", Boolean.toString(validado)), false, Modo.VENTANA_24H)));
        } catch (RuntimeException e) {
            LOG.error("incidente automatico wazuh: senal {} no procesada ({})", c.senal(), e.getClass().getSimpleName());
            return Optional.empty();
        }
    }

    private int fallosAutenticacion(Candidata c) {
        Integer n = jdbc.queryForObject("SELECT count(*) FROM senales_wazuh w JOIN senales s ON s.organizacion_id = w.organizacion_id AND s.id = w.senal_id WHERE w.organizacion_id = ?"
                + " AND w.wazuh_agent_id IS NOT DISTINCT FROM ? AND " + RelevanciaSql.FALLO_AUTH.formatted("w", "w") + " AND s.deleted_at IS NULL AND s.fecha_evento BETWEEN ? AND ?"
                + " AND w.detalle_tecnico->>'cuentaHash' IS NOT DISTINCT FROM ? AND (?::text IS NOT NULL OR host(w.ip_origen) IS NOT DISTINCT FROM ?)",
                Integer.class, c.org(), c.agenteId(), java.sql.Timestamp.from(c.fechaEvento().minusSeconds(RelevanciaSql.VENTANA_MIN * 60L)), java.sql.Timestamp.from(c.fechaEvento()),
                c.cuentaHash(), c.cuentaHash(), c.ipOrigen());
        return n == null ? 0 : n;
    }

    /** Senales de fallo de autenticacion PENDIENTES del mismo agente en la ventana que aun no estan en ningun incidente (se agrupan en el incidente de la correlacion). */
    private List<UUID> fallosPendientes(Candidata c) {
        return jdbc.queryForList("SELECT s.id FROM senales_wazuh w JOIN senales s ON s.organizacion_id = w.organizacion_id AND s.id = w.senal_id WHERE w.organizacion_id = ?"
                + " AND w.wazuh_agent_id IS NOT DISTINCT FROM ? AND " + RelevanciaSql.FALLO_AUTH.formatted("w", "w") + " AND s.deleted_at IS NULL AND s.estado = 'PENDIENTE' AND s.id <> ?"
                + " AND s.fecha_evento BETWEEN ? AND ? AND NOT EXISTS (SELECT 1 FROM incidente_senal x WHERE x.organizacion_id = s.organizacion_id AND x.senal_id = s.id)"
                + " AND w.detalle_tecnico->>'cuentaHash' IS NOT DISTINCT FROM ? AND (?::text IS NOT NULL OR host(w.ip_origen) IS NOT DISTINCT FROM ?) ORDER BY s.fecha_evento LIMIT 20",
                UUID.class, c.org(), c.agenteId(), c.senal(), java.sql.Timestamp.from(c.fechaEvento().minusSeconds(RelevanciaSql.VENTANA_MIN * 60L)), java.sql.Timestamp.from(c.fechaEvento()),
                c.cuentaHash(), c.cuentaHash(), c.ipOrigen());
    }

    static String descripcionTecnica(Candidata c, Evidencia ev, String marca) {
        return "Incidente creado AUTOMATICAMENTE (" + CRITERIO_TECNICO + ") a partir de evidencia tecnica de Wazuh. Esta PENDIENTE DE REVISION HUMANA: no esta confirmado.\n"
                + "No se cierra, no se descarta como falso positivo, no se ejecuta contencion ni se evalua el riesgo automaticamente; eso lo decide una persona.\n\n"
                + "Criterio: " + ev.codigo() + ". " + ev.texto() + "\n\n"
                + "Evidencia (no se copian datos personales):\n- Regla Wazuh: " + nz(c.reglaId()) + " (nivel " + (c.nivel() == null ? "-" : c.nivel()) + "), severidad tecnica " + c.severidad() + "\n"
                + "- Evento Windows: " + nz(c.eventoWindows()) + "\n- Agente: " + nz(c.agente()) + " (id " + nz(c.agenteId()) + ")\n- Alerta: " + nz(c.alertaId()) + "\n- Senal: " + c.senal() + "\n"
                + "- Criterio de relevancia: " + RelevanciaSql.VERSION + ". La puntuacion de sospecha no es una probabilidad de ataque ni el riesgo de la organizacion.\n\n" + marca;
    }

    /** Como se decide que un incidente abierto ya cubre una senal: por ventana de 24 h (IA), por episodio (<= 10 min de una senal ya asociada; tiempo del EVENTO) o por clave unica (Detection ID). */
    enum Modo { VENTANA_24H, EPISODIO, CLAVE_UNICA }

    static String claveFallos(Candidata c) {
        return "wazuh|" + nz(c.agenteId()) + "|FALLOS_AUTENTICACION_REPETIDOS";
    }

    private List<UUID> abiertoPara(Candidata c, String clave, Modo modo) {
        String marca = "Clave de agrupacion: " + clave;
        String base = "SELECT i.id FROM incidentes i WHERE i.organizacion_id = ? AND i.deleted_at IS NULL AND i.estado NOT IN ('CERRADO', 'FALSO_POSITIVO') AND position(? in i.descripcion) > 0";
        if (modo == Modo.CLAVE_UNICA) return jdbc.queryForList(base + " ORDER BY i.abierto_at LIMIT 1", UUID.class, c.org(), marca);
        if (modo == Modo.VENTANA_24H) return jdbc.queryForList(base + " AND i.abierto_at > now() - interval '24 hours' ORDER BY i.abierto_at LIMIT 1", UUID.class, c.org(), marca);
        long ms = RelevanciaSql.VENTANA_MIN * 60_000L;
        return jdbc.queryForList(base + " AND EXISTS (SELECT 1 FROM incidente_senal x JOIN senales s ON s.organizacion_id = x.organizacion_id AND s.id = x.senal_id"
                + " WHERE x.organizacion_id = i.organizacion_id AND x.incidente_id = i.id AND s.fecha_evento BETWEEN ? AND ?) ORDER BY i.abierto_at DESC LIMIT 1", UUID.class, c.org(), marca,
                java.sql.Timestamp.from(c.fechaEvento().minusMillis(ms)), java.sql.Timestamp.from(c.fechaEvento().plusMillis(ms)));
    }

    private Resultado crearOAgrupar(Candidata c, UUID responsable, String categoria, String clave, String texto, Map<String, String> extraAuditoria, boolean agruparFallos, Modo modo) {
        UUID org = c.org();
        String marca = "Clave de agrupacion: " + clave;
        // Serializa a quienes correlacionan la misma clave: dos ciclos concurrentes no crean dos incidentes para un mismo episodio.
        jdbc.query("SELECT pg_advisory_xact_lock(hashtext(?))", (org.springframework.jdbc.core.ResultSetExtractor<Object>) rs -> null, org + "|" + marca);
        List<UUID> abierto = abiertoPara(c, clave, modo);
        String motivoAsociacion = "asociacion automatica " + CRITERIO;
        UUID id;
        String estado;
        if (!abierto.isEmpty()) {
            id = abierto.get(0);
            estado = "AGRUPADO";
        } else {
            UUID cat = jdbc.queryForList("SELECT id FROM categorias_incidente WHERE organizacion_id = ? AND codigo = ? AND deleted_at IS NULL", UUID.class, org, categoria).stream().findFirst().orElse(null);
            String titulo = "Alerta Wazuh: " + recortar(c.titulo() == null ? "regla " + nz(c.reglaId()) : c.titulo(), 200);
            id = incidentes.crear(new UsuarioAutenticado(responsable, org, null, null, null), new CrearIncidenteRequest(titulo, texto, cat, null)).id();
            estado = "CREADO";
            if (eventos != null) {
                String motivoAviso = extraAuditoria.getOrDefault("codigo", "IA"); // FALLOS_AUTENTICACION_REPETIDOS, DEFENDER_DETECCION o IA
                eventos.incidenteAutomatico(org, id, motivoAviso, c.agente(), "DEFENDER_DETECCION".equals(motivoAviso) ? c.amenazaDefender() : null);
            }
        }
        senales.asociar(org, id, c.senal(), responsable, motivoAsociacion);
        senales.cambiarEstado(org, c.senal(), "ASOCIADA");
        if (agruparFallos) {
            for (UUID otra : fallosPendientes(c)) { // los fallos previos de la misma correlacion entran al mismo incidente (no uno por alerta)
                senales.asociar(org, id, otra, responsable, motivoAsociacion);
                senales.cambiarEstado(org, otra, "ASOCIADA");
                auditoria.registrarDetalle(org, responsable, "SENAL_ASOCIADA", "senal", otra, Map.of("incidenteId", id.toString(), "motivo", motivoAsociacion));
            }
        }
        auditoria.registrarDetalle(org, responsable, "SENAL_ASOCIADA", "senal", c.senal(), Map.of("incidenteId", id.toString(), "motivo", motivoAsociacion));
        auditoria.registrarDetalle(org, responsable, "SENAL_ASOCIADA", "incidente", id, Map.of("senalId", c.senal().toString(), "motivo", motivoAsociacion));
        Map<String, String> det = new java.util.LinkedHashMap<>(Map.of("incidenteId", id.toString(), "resultado", estado, "regla", nz(c.reglaId()), "agente", nz(c.agenteId()), "categoria", categoria));
        det.putAll(extraAuditoria);
        auditoria.registrarDetalle(org, null, "WAZUH_INCIDENTE_AUTOMATICO", "senal", c.senal(), det);
        auditoria.registrarDetalle(org, null, "WAZUH_AUTOMATIZACION_EVALUADA", "senal", c.senal(), Map.of("resultado", estado, "incidenteId", id.toString()));
        return new Resultado(c.senal(), estado, null, id);
    }

    private Resultado omitir(Candidata c, String motivo) {
        auditoria.registrarDetalle(c.org(), null, "WAZUH_AUTOMATIZACION_EVALUADA", "senal", c.senal(), Map.of("resultado", "OMITIDA", "motivo", motivo));
        return new Resultado(c.senal(), "OMITIDA", motivo, null);
    }

    static String textoEvidencia(Candidata c) {
        StringBuilder t = new StringBuilder();
        if (c.titulo() != null) t.append(c.titulo()).append("\n\n");
        if (c.descripcion() != null) t.append(c.descripcion());
        return t.toString();
    }

    static String descripcion(Candidata c, String categoria, double margen, double umbral, String version, String sha, boolean validado, String marca) {
        return "Incidente creado AUTOMATICAMENTE (" + CRITERIO + ") a partir de una alerta de Wazuh. Esta PENDIENTE DE REVISION HUMANA: no esta confirmado.\n"
                + "La IA no lo cierra, no lo descarta como falso positivo, no ejecuta contencion ni evalua el riesgo; eso lo decide una persona.\n\n"
                + "Evidencia (no se copian datos personales):\n- Regla Wazuh: " + nz(c.reglaId()) + " (nivel " + (c.nivel() == null ? "-" : c.nivel()) + "), severidad tecnica " + c.severidad() + "\n"
                + "- Agente: " + nz(c.agente()) + " (id " + nz(c.agenteId()) + ")\n- Alerta: " + nz(c.alertaId()) + "\n- Senal: " + c.senal() + "\n\n"
                + "Clasificacion de IA1 (TF-IDF + LinearSVC): categoria sugerida " + categoria + ", margen " + String.format(java.util.Locale.ROOT, "%.3f", margen) + " (umbral " + String.format(java.util.Locale.ROOT, "%.3f", umbral)
                + ", no es una probabilidad). Modelo " + version + " (sha256 " + sha.substring(0, 12) + "), estado " + (validado ? "VALIDADO" : "BORRADOR: experimental, solo laboratorio") + ".\n"
                + "Una alerta de intentos fallidos de autenticacion no demuestra un acceso exitoso: revise la evidencia antes de confirmar.\n\n" + marca;
    }

    private boolean usuarioActivo(UUID org, UUID usuario) {
        return Boolean.TRUE.equals(jdbc.queryForObject("SELECT EXISTS (SELECT 1 FROM usuarios WHERE organizacion_id = ? AND id = ? AND activo AND deleted_at IS NULL)", Boolean.class, org, usuario));
    }

    private static String recortar(String s, int max) {
        return s.length() <= max ? s : s.substring(0, max);
    }

    private static String nz(String s) {
        return s == null ? "-" : s;
    }

    private static JsonNode leer(String json) {
        try {
            return json == null ? JSON.createObjectNode() : JSON.readTree(json);
        } catch (RuntimeException e) {
            return JSON.createObjectNode();
        }
    }

    private static UUID uuid(JsonNode n) {
        try {
            return n.isString() ? UUID.fromString(n.asString()) : null;
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    private static int entero(JsonNode n, int defecto) {
        try {
            return n.isString() ? Math.max(0, Math.min(100, Integer.parseInt(n.asString().trim()))) : defecto;
        } catch (NumberFormatException e) {
            return defecto;
        }
    }
}
