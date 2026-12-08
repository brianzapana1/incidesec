package com.incidesec.backend.integraciones.servicio;

import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.core.env.Environment;
import org.springframework.core.env.Profiles;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import com.incidesec.backend.notificaciones.servicio.EventosNotificacion;
import com.incidesec.backend.ia.servicio.ClasificacionCorreo;
import com.incidesec.backend.ia.servicio.ClienteIa;
import com.incidesec.backend.ia.servicio.ErrorEvaluacionIa;
import com.incidesec.backend.ia.servicio.EvaluadorCorreoLlm;
import com.incidesec.backend.ia.servicio.EvaluadorCorreoLlm.EvaluacionLlm;
import com.incidesec.backend.incidentes.servicio.IncidenteService;
import com.incidesec.backend.incidentes.web.dto.IncidenteDtos.CrearIncidenteRequest;
import com.incidesec.backend.integraciones.repositorio.EvaluacionCorreoRepositorio;
import com.incidesec.backend.integraciones.repositorio.EvaluacionCorreoRepositorio.Trabajo;
import com.incidesec.backend.integraciones.repositorio.FuenteRepositorio;
import com.incidesec.backend.senales.repositorio.SenalRepositorio;
import com.incidesec.backend.seguridad.seguridad.UsuarioAutenticado;
import com.incidesec.backend.seguridad.servicio.AuditoriaService;

import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ObjectNode;

/**
 * Evaluacion preentrega obligatoria del correo con las dos IA (F8, doc 22). Cada {@code intervalo-ms} reclama UNA evaluacion PENDIENTE vencida
 * (FOR UPDATE SKIP LOCKED: sin doble proceso entre instancias; un reclamo cuyo arrendamiento vence se retoma), consulta al clasificador y al LLM
 * FUERA de transacciones, aplica el motor determinista y cierra la evaluacion (DECIDIDA con veredicto, o INCIERTA). Concurrencia acotada: una a la vez.
 *
 * Reglas: sin senal en la base (la crea el evento FILTRADO de F5) no se decide: se pospone {@code senal-espera-s} sin gastar intentos y, pasados
 * {@code senal-espera-max-min} desde la recepcion, queda INCIERTA (SENAL_AUSENTE). Fallo de una IA: reintentos tras 1, 2, 4, 8 y 16 min (como maximo 5
 * reintentos, 6 intentos en total); al agotarse, INCIERTA (IA_NO_DISPONIBLE o SALIDA_INVALIDA). Al cerrar se eliminan texto y urls de la entrada.
 * Incidente automatico (criterio-incidente-correo-v1): solo con BLOQUEAR y fuente configurada; sin responsable valido no se crea y se anota el motivo.
 * Apagado por defecto (incidesec.correo.evaluacion.habilitada=false). Nunca registra el cuerpo del correo ni la respuesta de las IA. No escribe en
 * incidesec_dev. permitir-modelo-no-validado solo se admite con el perfil lab o test; fuera, el arranque falla (como IaService).
 */
@Component
@ConditionalOnProperty(name = "incidesec.correo.evaluacion.habilitada", havingValue = "true")
public class EvaluacionCorreoProgramado {
    private EventosNotificacion eventos;

    /** Opcional: sin el bean (pruebas unitarias) no se emiten avisos. */
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    void setEventos(EventosNotificacion eventos) {
        this.eventos = eventos;
    }


    private static final Logger LOG = LoggerFactory.getLogger(EvaluacionCorreoProgramado.class);
    private static final JsonMapper JSON = JsonMapper.builder().build();
    static final int MAX_REINTENTOS = 5;
    static final String CRITERIO_INCIDENTE = "criterio-incidente-correo-v1";

    private final EvaluacionCorreoRepositorio repo;
    private final ClienteIa clasificador;
    private final EvaluadorCorreoLlm llm;
    private final AuditoriaService auditoria;
    private final TransactionTemplate tx;
    private final IncidenteService incidentes;
    private final FuenteRepositorio fuentes;
    private final SenalRepositorio senales;
    private final JdbcTemplate jdbc;
    private final boolean permitirNoValidado;
    /** Politica explicita del operador (por defecto apagada): entregar un correo que IA 1 no pudo clasificar solo si su sospecha es NORMAL y la clase candidata es LEGITIMO. */
    private final boolean entregarIncertidumbreBaja;
    /** Requiere V14 aplicada en la base: ver MotorCorreoV2.evaluar. Por defecto apagado. */
    @Value("${incidesec.correo.evaluacion.retencion-por-politica-decide:false}")
    private boolean decidirRetencionPorPolitica;
    /** Piloto controlado (por defecto apagado): un modelo no validado que dice PHISHING/SPAM sin evidencia tecnica solo retiene de forma preventiva y liberable (ver MotorCorreoV2.Entrada). */
    @Value("${incidesec.correo.evaluacion.piloto-controlado:false}")
    private boolean pilotoControlado;
    private final int esperaSenalSegundos;
    private final int esperaSenalMaxMinutos;
    private final int arrendamientoSegundos;
    /** motor-correo-v2 (por defecto): IA 1 decide y Nexo solo explica despues. v1 (consenso de las dos IA) se conserva para trazabilidad y regresion. */
    private final boolean motorV2;
    private final java.util.concurrent.atomic.AtomicBoolean explicando = new java.util.concurrent.atomic.AtomicBoolean(false);
    private final java.util.concurrent.ExecutorService hiloExplicaciones = java.util.concurrent.Executors.newSingleThreadExecutor(r -> {
        Thread h = new Thread(r, "explicacion-correo");
        h.setDaemon(true);
        return h;
    });
    /** Plazo maximo para que Nexo explique: pasado, la explicacion vence y se elimina el texto (minimizacion). La decision operativa no depende de ella. */
    private static final long EXPLICACION_MAX_S = 60 * 60L;

    public EvaluacionCorreoProgramado(EvaluacionCorreoRepositorio repo, ClienteIa clasificador, EvaluadorCorreoLlm llm, AuditoriaService auditoria,
            PlatformTransactionManager tm, IncidenteService incidentes, FuenteRepositorio fuentes, SenalRepositorio senales, JdbcTemplate jdbc, Environment env,
            @Value("${incidesec.correo.evaluacion.permitir-modelo-no-validado:false}") boolean permitirNoValidado,
            @Value("${incidesec.correo.evaluacion.senal-espera-s:30}") int esperaSenalSegundos,
            @Value("${incidesec.correo.evaluacion.senal-espera-max-min:60}") int esperaSenalMaxMinutos,
            @Value("${incidesec.correo.evaluacion.arrendamiento-s:600}") int arrendamientoSegundos,
            @Value("${incidesec.correo.evaluacion.motor:v2}") String motor,
            @Value("${incidesec.correo.evaluacion.entregar-incertidumbre-baja:false}") boolean entregarIncertidumbreBaja) {
        if (!"v1".equals(motor) && !"v2".equals(motor)) throw new IllegalArgumentException("incidesec.correo.evaluacion.motor debe ser v1 o v2");
        this.motorV2 = "v2".equals(motor);
        if (permitirNoValidado && !env.acceptsProfiles(Profiles.of("lab", "test"))) {
            throw new IllegalStateException("incidesec.correo.evaluacion.permitir-modelo-no-validado solo se admite en laboratorio (perfil 'lab' o 'test').");
        }
        if (esperaSenalSegundos < 1 || esperaSenalMaxMinutos < 1 || arrendamientoSegundos < 60) throw new IllegalArgumentException("Plazos de evaluacion de correo no validos");
        this.repo = repo;
        this.clasificador = clasificador;
        this.llm = llm;
        this.auditoria = auditoria;
        this.tx = new TransactionTemplate(tm);
        this.incidentes = incidentes;
        this.fuentes = fuentes;
        this.senales = senales;
        this.jdbc = jdbc;
        this.permitirNoValidado = permitirNoValidado;
        this.entregarIncertidumbreBaja = entregarIncertidumbreBaja;
        this.esperaSenalSegundos = esperaSenalSegundos;
        this.esperaSenalMaxMinutos = esperaSenalMaxMinutos;
        this.arrendamientoSegundos = arrendamientoSegundos;
        // Construir este bean NO basta: las tareas @Scheduled solo corren si el planificador esta encendido (el perfil 'test' lo apaga: F8, 2026-11-27).
        boolean planificador = env.getProperty("incidesec.planificador.habilitado", Boolean.class, true);
        if (planificador) {
            LOG.info("Evaluacion de correo HABILITADA y planificador ENCENDIDO (modelos no validados permitidos={}; espera de senal {} s, maximo {} min; arrendamiento {} s)",
                    permitirNoValidado, esperaSenalSegundos, esperaSenalMaxMinutos, arrendamientoSegundos);
        } else {
            LOG.warn("Evaluacion de correo habilitada pero el planificador esta APAGADO (incidesec.planificador.habilitado=false, p. ej. perfil 'test'): "
                    + "NINGUN correo se evaluara. Arranque con INCIDESEC_PLANIFICADOR_HABILITADO=true.");
        }
    }

    /** fixedDelay: nunca se solapa consigo mismo en esta instancia (concurrencia 1). */
    @Scheduled(initialDelayString = "${incidesec.correo.evaluacion.intervalo-ms:5000}", fixedDelayString = "${incidesec.correo.evaluacion.intervalo-ms:5000}")
    void tic() {
        try {
            if ("incidesec_dev".equals(jdbc.queryForObject("SELECT current_database()", String.class))) return;
            procesarSiguiente();
            lanzarExplicacion();
        } catch (RuntimeException e) {
            LOG.error("Evaluacion de correo fallida: {}", e.getClass().getSimpleName()); // sin mensaje: puede traer datos
        }
    }

    /** La explicacion de Nexo va en su propio hilo: un Ollama lento u ocupado nunca retrasa las decisiones operativas (ni sus veredictos). */
    private void lanzarExplicacion() {
        if (!motorV2 || !explicando.compareAndSet(false, true)) return;
        hiloExplicaciones.execute(() -> {
            try {
                explicarSiguiente();
            } catch (RuntimeException e) {
                LOG.error("Explicacion de correo fallida: {}", e.getClass().getSimpleName()); // sin mensaje: puede traer datos
            } finally {
                explicando.set(false);
            }
        });
    }

    /**
     * Genera la explicacion de UNA decision ya cerrada. No puede cambiar veredicto, categoria ni gateway (solo escribe resultado_llm y elimina el texto, y el
     * trigger de V10 protege el veredicto). Si Nexo esta ocupado o falla, la explicacion queda PENDIENTE y se reintenta (20 s ocupado, 60 s error) hasta el plazo;
     * vencido, se marca VENCIDA y se elimina el texto. true si reclamo alguna (para pruebas).
     */
    public boolean explicarSiguiente() {
        Optional<EvaluacionCorreoRepositorio.Explicable> reclamada = tx.execute(s -> repo.reclamarExplicacion(180));
        if (reclamada == null || reclamada.isEmpty()) return false;
        EvaluacionCorreoRepositorio.Explicable x = reclamada.get();
        if (x.decididaAt() != null && x.decididaAt().plusSeconds(EXPLICACION_MAX_S).isBefore(java.time.Instant.now())) {
            tx.executeWithoutResult(s -> repo.guardarExplicacion(x.organizacionId(), x.id(), JSON.createObjectNode().put("explicacion_estado", "VENCIDA").toString()));
            LOG.warn("Explicacion de correo {} vencida sin generarse (Nexo no disponible durante el plazo); se elimina el texto", x.id());
            return true;
        }
        try {
            JsonNode entrada = JSON.readTree(x.entrada());
            JsonNode clas = x.resultadoClasificador() == null ? null : JSON.readTree(x.resultadoClasificador());
            String ia1 = clas == null || clas.path("abstencion").asBoolean(false) ? null : clas.path("categoria").asString(null);
            java.util.List<String> motivos = new java.util.ArrayList<>();
            JSON.readTree(x.motivos() == null ? "[]" : x.motivos()).forEach(m -> motivos.add(m.asString("")));
            EvaluadorCorreoLlm.Explicacion e = llm.explicar(entrada, new EvaluadorCorreoLlm.Decision(x.estado(), x.categoria(), x.veredicto(), motivos, ia1));
            ObjectNode o = JSON.createObjectNode().put("explicacion_estado", "GENERADA").put("explicacion", e.explicacion()).put("modelo", e.modelo())
                    .put("version_instrucciones", EvaluadorCorreoLlm.VERSION_EXPLICADOR).put("generada_at", java.time.Instant.now().toString());
            var recs = o.putArray("recomendaciones");
            e.recomendaciones().forEach(recs::add);
            Integer n = tx.execute(s -> {
                int filas = repo.guardarExplicacion(x.organizacionId(), x.id(), o.toString());
                if (filas == 1) {
                    auditoria.registrarDetalle(x.organizacionId(), null, "CORREO_EXPLICACION_GENERADA", "evaluacion_correo", x.id(),
                            Map.of("cola", x.smtpQueueId(), "modelo", String.valueOf(e.modelo()), "instrucciones", EvaluadorCorreoLlm.VERSION_EXPLICADOR));
                }
                return filas;
            });
            if (n == null || n != 1) LOG.warn("Explicacion de correo {}: ya estaba resuelta por otra instancia", x.id());
        } catch (RuntimeException ex) { // incluye JacksonException (Jackson 3)
            boolean ocupada = ex instanceof ErrorEvaluacionIa ei && ErrorEvaluacionIa.OCUPADA.equals(ei.motivo());
            tx.executeWithoutResult(s -> repo.reprogramarExplicacion(x.organizacionId(), x.id(), ocupada ? 20 : 60));
            LOG.info("Explicacion de correo {} pendiente de reintento ({})", x.id(), ocupada ? "modelo ocupado" : ex.getClass().getSimpleName());
        }
        return true;
    }

    /** Procesa como maximo una evaluacion. true si reclamo alguna (para vaciar la cola en pruebas). */
    public boolean procesarSiguiente() {
        Optional<Trabajo> reclamada = tx.execute(s -> repo.reclamar(arrendamientoSegundos));
        if (reclamada == null || reclamada.isEmpty()) return false;
        Trabajo t = reclamada.get();
        try {
            procesar(t);
        } catch (RuntimeException e) {
            // un fallo inesperado no consume intentos de las IA: el arrendamiento vence y se reintenta
            LOG.error("Evaluacion de correo {} no completada: {}", t.id(), e.getClass().getSimpleName());
        }
        return true;
    }

    private void procesar(Trabajo t) {
        UUID senal = t.senalId() != null ? t.senalId() : repo.senalDe(t.organizacionId(), t.fuenteId(), t.smtpQueueId()).orElse(null);
        if (senal == null) {
            if (t.creadaAt().plusSeconds(esperaSenalMaxMinutos * 60L).isBefore(java.time.Instant.now())) {
                cerrar(t, null, "INCIERTA", null, null, new MotorCorreo.Resultado(MotorCorreo.Tipo.INCIERTA, "INCIERTO", null, java.util.List.of("SENAL_AUSENTE")), t.intentos());
            } else {
                repo.reprogramar(t.organizacionId(), t.id(), t.intentos(), esperaSenalSegundos);
            }
            return;
        }
        if (t.senalId() == null) tx.executeWithoutResult(s -> repo.enlazarSenal(t.organizacionId(), t.id(), senal));
        JsonNode entrada;
        try {
            entrada = JSON.readTree(t.entrada());
        } catch (JacksonException e) {
            throw new IllegalStateException("entrada ilegible"); // no ocurre: el CHECK exige un objeto
        }
        if (entrada.path("internoAuth").asBoolean(false)) {
            // OTP del propio backend (referencia de un solo uso verificada al recibirlo): se entrega sin clasificar, sin IA 1, sin Nexo y sin conservar el texto (cerrar lo elimina).
            cerrar(t, senal, "DECIDIDA", null, null, new MotorCorreo.Resultado(MotorCorreo.Tipo.DECIDIDA, "LEGITIMO", "ENTREGAR", java.util.List.of("AUTENTICACION_INTERNA")),
                    t.intentos(), "interno-auth-1", false);
            return;
        }
        if (motorV2) {
            procesarV2(t, senal, entrada);
            return;
        }
        // las dos IA se consultan siempre (para la traza), fuera de transaccion
        String fallo = null;
        ClasificacionCorreo c = null;
        EvaluacionLlm l = null;
        try {
            c = clasificador.clasificarCorreo(entrada.path("asunto").asString(""), entrada.path("texto").asString(""), lista(entrada.path("urls")));
        } catch (RuntimeException e) {
            fallo = motivoFallo(e);
        }
        try {
            l = llm.evaluar(entrada, c);
        } catch (RuntimeException e) {
            String m = motivoFallo(e);
            if (fallo == null || m.equals(ErrorEvaluacionIa.NO_DISPONIBLE)) fallo = m; // si una IA no esta disponible, ese es el motivo (no se enmascara con la salida invalida de la otra)
        }
        // Modelo/IA ocupados (p. ej. el asistente conversacional comparte los cupos del LLM): no es un fallo de la evaluacion. Se vuelve a intentar en 20 s sin
        // gastar intentos, como maximo durante 30 min desde la creacion; pasado ese plazo cuenta como IA no disponible (reintentos 1/2/4/8/16 min -> INCIERTA).
        if (ErrorEvaluacionIa.OCUPADA.equals(fallo)) {
            if (t.creadaAt().plusSeconds(ESPERA_MAX_OCUPADA_S).isAfter(java.time.Instant.now())) {
                repo.reprogramar(t.organizacionId(), t.id(), t.intentos(), 20);
                return;
            }
            fallo = ErrorEvaluacionIa.NO_DISPONIBLE;
        }
        Set<String> isc = new HashSet<>(lista(entrada.path("indicadores")));
        MotorCorreo.Resultado r = MotorCorreo.evaluar(new MotorCorreo.Entrada(isc, entrada.path("autenticacion").path("dmarc").asString(null),
                entrada.path("accionPolitica").asString(""), entrada.path("truncado").asBoolean(false),
                c == null ? null : new MotorCorreo.Clasificador(c.categoria(), c.abstencion(), c.validado()), l == null ? null : l.categoria(), fallo,
                permitirNoValidado));
        if (r.tipo() == MotorCorreo.Tipo.REINTENTAR) {
            int fallos = t.intentos() + 1;
            if (fallos > MAX_REINTENTOS) {
                cerrar(t, senal, "INCIERTA", c, l, new MotorCorreo.Resultado(MotorCorreo.Tipo.INCIERTA, "INCIERTO", null, r.motivos()), fallos);
            } else {
                repo.reprogramar(t.organizacionId(), t.id(), fallos, (int) (60L << (fallos - 1))); // 1, 2, 4, 8, 16 min
            }
            return;
        }
        cerrar(t, senal, r.tipo() == MotorCorreo.Tipo.DECIDIDA ? "DECIDIDA" : "INCIERTA", c, l, r, t.intentos());
        if (r.tipo() == MotorCorreo.Tipo.DECIDIDA && "BLOQUEAR".equals(r.veredicto())) crearIncidente(t, senal, r);
    }

    /**
     * motor-correo-v2: SOLO IA 1 (TF-IDF + LinearSVC) alimenta la decision; el motor determinista aplica clasificacion, politica y reglas tecnicas. Nexo no se
     * consulta aqui: la explicacion se genera despues, aparte ({@link #explicarSiguiente}), asi que un Ollama ocupado o caido no retrasa ni cambia el veredicto.
     * La decision se cierra con la explicacion PENDIENTE y el texto conservado hasta que se genere o venza el plazo.
     */
    private void procesarV2(Trabajo t, UUID senal, JsonNode entrada) {
        String fallo = null;
        ClasificacionCorreo c = null;
        try {
            c = clasificador.clasificarCorreo(entrada.path("asunto").asString(""), entrada.path("texto").asString(""), lista(entrada.path("urls")));
        } catch (RuntimeException e) {
            fallo = motivoFallo(e);
        }
        if (ErrorEvaluacionIa.OCUPADA.equals(fallo)) { // misma regla que v1: esperar 20 s sin gastar intentos, como maximo 30 min
            if (t.creadaAt().plusSeconds(ESPERA_MAX_OCUPADA_S).isAfter(java.time.Instant.now())) {
                repo.reprogramar(t.organizacionId(), t.id(), t.intentos(), 20);
                return;
            }
            fallo = ErrorEvaluacionIa.NO_DISPONIBLE;
        }
        Set<String> isc = new HashSet<>(lista(entrada.path("indicadores")));
        MotorCorreo.Resultado r = MotorCorreoV2.evaluar(new MotorCorreoV2.Entrada(isc, entrada.path("autenticacion").path("dmarc").asString(null),
                entrada.path("accionPolitica").asString(""), entrada.path("truncado").asBoolean(false),
                c == null ? null : new MotorCorreo.Clasificador(c.categoria(), c.abstencion(), c.validado()), fallo, permitirNoValidado,
                candidata(c), entregarIncertidumbreBaja, entrada.path("remitente").asString(""), reglasIa(t.organizacionId(), t.fuenteId()), pilotoControlado), decidirRetencionPorPolitica);
        if (r.tipo() == MotorCorreo.Tipo.REINTENTAR) {
            int fallos = t.intentos() + 1;
            if (fallos > MAX_REINTENTOS) {
                cerrar(t, senal, "INCIERTA", c, null, new MotorCorreo.Resultado(MotorCorreo.Tipo.INCIERTA, "INCIERTO", null, r.motivos()), fallos, MotorCorreoV2.VERSION, true);
            } else {
                repo.reprogramar(t.organizacionId(), t.id(), fallos, (int) (60L << (fallos - 1))); // 1, 2, 4, 8, 16 min
            }
            return;
        }
        cerrar(t, senal, r.tipo() == MotorCorreo.Tipo.DECIDIDA ? "DECIDIDA" : "INCIERTA", c, null, r, t.intentos(), MotorCorreoV2.VERSION, true);
        if (r.tipo() == MotorCorreo.Tipo.DECIDIDA && "BLOQUEAR".equals(r.veredicto())) crearIncidente(t, senal, r);
    }

    /**
     * Politicas de la fuente asistidas por IA, PUBLICADAS y vigentes (APLICADA y activas): el gateway no las conoce, las aplica este motor. Ordenadas por prioridad.
     * Una fila ilegible se omite (nunca se aplica a medias).
     */
    List<MotorCorreoV2.ReglaIa> reglasIa(UUID org, UUID fuente) {
        List<MotorCorreoV2.ReglaIa> r = new java.util.ArrayList<>();
        jdbc.query("""
                SELECT codigo, prioridad, accion_deseada, condiciones::text FROM politicas_correo
                 WHERE organizacion_id = ? AND fuente_id = ? AND deleted_at IS NULL AND activa_deseada AND estado_aplicacion = 'APLICADA' AND condiciones -> 'sospechaIa' IS NOT NULL
                 ORDER BY prioridad, lower(codigo)
                """, rs -> {
            try {
                JsonNode c = JSON.readTree(rs.getString(4));
                r.add(new MotorCorreoV2.ReglaIa(rs.getString(1), rs.getInt(2), rs.getString(3), conjunto(c.path("sospechaIa")), conjunto(c.path("remitentes")), conjunto(c.path("dmarc"))));
            } catch (RuntimeException e) {
                LOG.warn("Politica de IA {} omitida: condiciones ilegibles", rs.getString(1));
            }
        }, org, fuente);
        return List.copyOf(r);
    }

    private static Set<String> conjunto(JsonNode n) {
        Set<String> s = new HashSet<>();
        n.forEach(x -> s.add(x.asString("")));
        return Set.copyOf(s);
    }

    /** Clase con mayor puntaje del clasificador (candidata cuando se abstiene); null si no hay puntajes. No es una decision ni una probabilidad. */
    static String candidata(ClasificacionCorreo c) {
        if (c == null || c.margenes() == null) return null;
        String mejor = null;
        double v = Double.NEGATIVE_INFINITY;
        for (String k : new String[] { "LEGITIMO", "SPAM", "PHISHING" }) {
            JsonNode x = c.margenes().path("puntaje_" + k.toLowerCase(java.util.Locale.ROOT));
            if (x.isNumber() && x.asDouble() > v) {
                v = x.asDouble();
                mejor = k;
            }
        }
        return mejor;
    }

    /** Cualquier fallo de una IA (tambien uno inesperado) cuenta como intento fallido: nunca deja un reclamo que se repite sin limite. */
    private static String motivoFallo(RuntimeException e) {
        if (e instanceof com.incidesec.backend.seguridad.web.ApiException a && ("IA_OCUPADA".equals(a.getCodigo()) || "LLM_OCUPADO".equals(a.getCodigo()))) {
            return ErrorEvaluacionIa.OCUPADA; // cupos de IA agotados por otras consultas
        }
        return e instanceof ErrorEvaluacionIa ei ? ei.motivo() : ErrorEvaluacionIa.NO_DISPONIBLE;
    }

    private static final long ESPERA_MAX_OCUPADA_S = 30 * 60L;

    private static java.util.List<String> lista(JsonNode n) {
        java.util.List<String> l = new java.util.ArrayList<>();
        n.forEach(x -> l.add(x.asString("")));
        return l;
    }

    private void cerrar(Trabajo t, UUID senal, String estado, ClasificacionCorreo c, EvaluacionLlm l, MotorCorreo.Resultado r, int intentos) {
        cerrar(t, senal, estado, c, l, r, intentos, MotorCorreo.VERSION, false);
    }

    /** version: motor que decidio. explicacionPendiente (solo v2): resultado_llm queda {explicacion_estado: PENDIENTE} y el texto se conserva hasta explicar. */
    private void cerrar(Trabajo t, UUID senal, String estado, ClasificacionCorreo c, EvaluacionLlm l, MotorCorreo.Resultado r, int intentos, String version,
            boolean explicacionPendiente) {
        String motivos = JSON.writeValueAsString(r.motivos());
        Boolean validado = c == null ? null : c.validado();
        String llmJson = explicacionPendiente ? "{\"explicacion_estado\":\"PENDIENTE\"}" : l == null ? null : jsonLlm(l);
        Integer n = tx.execute(s -> {
            int filas = repo.cerrar(t.organizacionId(), t.id(), estado, senal, intentos, c == null ? null : jsonClasificador(c), llmJson,
                    r.categoria(), r.veredicto(), motivos, version, validado, explicacionPendiente);
            if (filas == 1) {
                Map<String, String> detalle = new LinkedHashMap<>();
                detalle.put("evaluacion", t.id().toString());
                detalle.put("cola", t.smtpQueueId());
                detalle.put("estado", estado);
                detalle.put("categoria", r.categoria());
                if (r.veredicto() != null) detalle.put("veredicto", r.veredicto());
                detalle.put("motivos", String.join(",", r.motivos()));
                detalle.put("motor", version);
                auditoria.registrarDetalle(t.organizacionId(), null, "DECIDIDA".equals(estado) ? "CORREO_EVALUACION_DECIDIDA" : "CORREO_EVALUACION_INCIERTA",
                        senal == null ? "evaluacion_correo" : "senal", senal == null ? t.id() : senal, detalle);
            }
            return filas;
        });
        if (n == null || n != 1) throw new IllegalStateException("evaluacion ya cerrada por otra instancia");
        if (eventos != null && ("INCIERTA".equals(estado) || (r.veredicto() != null && !"ENTREGAR".equals(r.veredicto())))) {
            eventos.correoRetenido(t.organizacionId(), t.id(), senal, "BLOQUEAR".equals(r.veredicto()) || r.motivos().contains("SOSPECHA_ALTA"));
        }
    }

    /** Sin las dos categorias del clasificador no hay resultados que guardar de mas: solo lo que respondio cada IA, nunca el texto del correo. */
    public static String jsonClasificador(ClasificacionCorreo c) {
        ObjectNode o = JSON.createObjectNode();
        if (c.categoria() != null) o.put("categoria", c.categoria());
        o.put("abstencion", c.abstencion());
        o.set("margenes", c.margenes());
        o.set("umbrales", c.umbrales());
        var m = o.putArray("modelos");
        c.modelos().forEach(x -> m.addObject().put("versionModelo", x.versionModelo()).put("sha256Modelo", x.sha256Modelo()).put("estado", x.estado())
                .put("versionTaxonomia", x.versionTaxonomia()));
        o.put("versionCascada", c.versionCascada());
        o.put("modeloValidado", c.validado());
        if (c.sombra() instanceof ObjectNode original) { // modo sombra: lo que dijo el segundo modelo y si discrepa del principal (ABSTIENE cuenta como una salida distinta)
            ObjectNode s = original.deepCopy();
            s.put("desacuerdo", !(c.categoria() == null ? "ABSTIENE" : c.categoria()).equals(s.path("categoria").asString("ABSTIENE")));
            o.set("sombra", s);
        }
        return o.toString();
    }

    /** Las citas son fragmentos literales (maximo 200 caracteres cada uno) del correo, exigidos por el contrato (doc 22 sec. 5.5); no se guarda el cuerpo. */
    static String jsonLlm(EvaluacionLlm l) {
        ObjectNode o = JSON.createObjectNode().put("categoria", l.categoria()).put("explicacion", l.explicacion()).put("modelo", l.modelo());
        var a = o.putArray("indicadores");
        l.indicadores().forEach(i -> a.addObject().put("tipo", i.tipo()).put("cita", i.cita()));
        return o.toString();
    }

    // ------------------------------------------------------------------------------------------------ incidente automatico

    private void crearIncidente(Trabajo t, UUID senal, MotorCorreo.Resultado r) {
        UUID org = t.organizacionId();
        try {
            tx.executeWithoutResult(s -> {
                if (!repo.incidentePendiente(org, t.id())) return; // deduplicacion: un incidente como maximo por evaluacion
                String motivo = null;
                UUID responsable = null, categoria = null;
                JsonNode cfg = fuentes.porId(org, t.fuenteId()).map(f -> leer(f.configuracion())).orElse(JSON.createObjectNode()); // claves planas (FuenteValidador)
                if (!cfg.path("incidentesAutomaticos").asBoolean(false)) {
                    motivo = "INCIDENTES_NO_HABILITADOS";
                } else {
                    responsable = uuid(cfg.path("incidentesCreadoPor"));
                    if (responsable == null || !repo.usuarioActivo(org, responsable)) motivo = "SIN_RESPONSABLE_AUTOMATICO";
                    else {
                        categoria = uuid(cfg.path("MALWARE_INDICIO".equals(r.categoria()) ? "incidentesCategoriaMalware" : "incidentesCategoriaPhishing"));
                        if (categoria == null || !repo.categoriaVigente(org, categoria)) motivo = "SIN_CATEGORIA_VALIDA";
                    }
                }
                if (motivo != null) {
                    repo.motivoIncidente(org, t.id(), motivo);
                    auditoria.registrarDetalle(org, null, "CORREO_INCIDENTE_OMITIDO", "senal", senal, Map.of("evaluacion", t.id().toString(), "motivo", motivo));
                    return;
                }
                String titulo = "MALWARE_INDICIO".equals(r.categoria()) ? "Correo bloqueado: indicio de malware en adjunto" : "Correo bloqueado: phishing";
                String descripcion = "Incidente creado automaticamente por " + CRITERIO_INCIDENTE + " al bloquear un correo antes de su entrega.\n"
                        + "Cola SMTP: " + t.smtpQueueId() + "\nSHA-256 del mensaje: " + t.sha256() + "\nCategoria: " + r.categoria() + "\nMotivos: "
                        + String.join(", ", r.motivos()) + "\nMotor: " + (motorV2 ? MotorCorreoV2.VERSION : MotorCorreo.VERSION) + "\nSenal: " + senal
                        + "\nEl texto del correo no se copia aqui. La evaluacion de riesgo la realiza una persona.";
                UUID id = incidentes.crear(new UsuarioAutenticado(responsable, org, null, null, null), new CrearIncidenteRequest(titulo, descripcion, categoria, null)).id();
                repo.enlazarIncidente(org, t.id(), id);
                String m = "asociacion automatica " + CRITERIO_INCIDENTE;
                senales.asociar(org, id, senal, responsable, m);
                repo.senalAsociada(org, senal);
                auditoria.registrarDetalle(org, responsable, "SENAL_ASOCIADA", "senal", senal, Map.of("incidenteId", id.toString(), "motivo", m));
                auditoria.registrarDetalle(org, responsable, "SENAL_ASOCIADA", "incidente", id, Map.of("senalId", senal.toString(), "motivo", m));
                auditoria.registrarDetalle(org, null, "CORREO_INCIDENTE_AUTOMATICO", "senal", senal, Map.of("evaluacion", t.id().toString(), "incidenteId", id.toString()));
                if (eventos != null) eventos.incidenteAutomatico(org, id);
            });
        } catch (RuntimeException e) {
            LOG.error("Incidente automatico de la evaluacion {} no creado: {}", t.id(), e.getClass().getSimpleName());
            try {
                tx.executeWithoutResult(s -> repo.motivoIncidente(org, t.id(), "ERROR_CREACION"));
            } catch (RuntimeException ignorada) {
                LOG.error("No se pudo anotar el motivo del incidente automatico");
            }
        }
    }

    private static JsonNode leer(String json) {
        try {
            return json == null ? JSON.createObjectNode() : JSON.readTree(json);
        } catch (JacksonException e) {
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
}
