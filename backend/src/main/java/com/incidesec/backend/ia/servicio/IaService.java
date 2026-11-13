package com.incidesec.backend.ia.servicio;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.LinkedHashMap;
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
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import com.incidesec.backend.ia.repositorio.IaRepositorio;
import com.incidesec.backend.ia.repositorio.IaRepositorio.Incidente;
import com.incidesec.backend.ia.repositorio.IaRepositorio.Modelo;
import com.incidesec.backend.ia.repositorio.IaRepositorio.Resultado;
import com.incidesec.backend.ia.servicio.ClienteIa.Respuesta;
import com.incidesec.backend.ia.web.dto.IaDtos.AsistenteRespuesta;
import com.incidesec.backend.ia.web.dto.IaDtos.DecisionRequest;
import com.incidesec.backend.ia.web.dto.IaDtos.EstadoIa;
import com.incidesec.backend.ia.web.dto.IaDtos.Sugerencia;
import com.incidesec.backend.seguridad.Permisos;
import com.incidesec.backend.seguridad.seguridad.UsuarioAutenticado;
import com.incidesec.backend.seguridad.servicio.AuditoriaService;
import com.incidesec.backend.seguridad.web.ApiException;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.ObjectNode;

/**
 * Asistencia de IA (D-IA-12). Spring decide cuanto es seguridad: organizacion (de la sesion), permisos, que registros se envian, que se
 * guarda y quien decide. Python solo calcula sobre lo recibido. Reglas:
 * - Nada de lo que devuelve la IA cambia un incidente: la propuesta se guarda inmutable en resultados_ia (decision PENDIENTE) y una persona
 *   la acepta, modifica o rechaza con motivo. La abstencion se guarda como NO_APLICA (no hay propuesta que decidir).
 * - El clasificador solo se usa si el modelo de la organizacion esta VALIDADO en modelos_ia (decision humana) o si el laboratorio lo permite
 *   explicitamente (incidesec.ia.clasificacion.permitir-no-validado); la respuesta siempre declara estado del modelo y datos de ensayo.
 * - La llamada a Python ocurre FUERA de transacciones (no retiene conexiones). Las respuestas se validan: un id que Spring no envio se rechaza.
 * - La auditoria guarda codigos y conteos, nunca textos de incidentes, motivos ni consultas.
 */
@Service
public class IaService {

    static final String CLASIFICADOR = "clasificador-incidentes";
    static final Set<String> CATEGORIAS = Set.of("PHISHING", "MALWARE", "ACCESO_NO_AUTORIZADO", "USO_INDEBIDO_DE_DATOS", "VULNERABILIDAD_CONFIGURACION",
            "EVENTO_BENIGNO");
    static final Set<String> ESTADOS_HUMANOS = Set.of("EVIDENCIA_INSUFICIENTE", "FUERA_DE_ALCANCE");
    static final int MAX_TEXTO = 20_000;
    static final int MAX_CANDIDATOS = 200;
    static final int MAX_ACCIONES = 11;
    static final int MAX_EVIDENCIAS = 21;
    static final int MAX_SENALES = 50;
    static final int MAX_SALIDA_MODIFICADA = 8_000;
    static final int K_SIMILARES = 5;
    private static final JsonMapper JSON = JsonMapper.builder().build();
    private static final Logger log = LoggerFactory.getLogger(IaService.class);

    private final IaRepositorio repo;
    private final ClienteIa ia;
    private final AuditoriaService auditoria;
    private final TransactionTemplate tx;
    private final TransactionTemplate lectura;
    private final boolean permitirNoValidado;

    public IaService(IaRepositorio repo, ClienteIa ia, AuditoriaService auditoria, PlatformTransactionManager tm, Environment env,
            @Value("${incidesec.ia.clasificacion.permitir-no-validado:false}") boolean permitirNoValidado) {
        // Igual que GuardiaTotpLaboratorio: usar un modelo no validado solo se admite en laboratorio (perfil "test"); fuera, el arranque falla.
        if (permitirNoValidado && !env.acceptsProfiles(Profiles.of("test"))) {
            throw new IllegalStateException("incidesec.ia.clasificacion.permitir-no-validado solo se admite en laboratorio (perfil 'test').");
        }
        this.repo = repo;
        this.ia = ia;
        this.auditoria = auditoria;
        this.tx = new TransactionTemplate(tm);
        this.lectura = new TransactionTemplate(tm);
        this.lectura.setReadOnly(true);
        this.permitirNoValidado = permitirNoValidado;
    }

    // ---------------------------------------------------------------------------------------------------------------- estado

    public EstadoIa estado() {
        if (!ia.habilitada()) return new EstadoIa(false, false, false, "IA_DESHABILITADA", null, null, false, permitirNoValidado, Map.of());
        try {
            Respuesta r = ia.get("/v1/estado");
            if (r.estado() != 200) return new EstadoIa(true, false, false, "IA_NO_DISPONIBLE", null, null, false, permitirNoValidado, Map.of());
            JsonNode c = r.cuerpo().path("clasificador");
            Map<String, String> mec = new LinkedHashMap<>();
            r.cuerpo().path("mecanismos").properties().forEach(e -> mec.put(e.getKey(), e.getValue().path("version").asString("")));
            boolean disp = c.path("disponible").asBoolean(false);
            return new EstadoIa(true, true, disp, disp ? null : c.path("motivo").asString("SIN_MODELO"), texto(c, "version_modelo"),
                    texto(c, "version_taxonomia"), c.path("datos_ensayo").asBoolean(false), permitirNoValidado, mec);
        } catch (ApiException e) {
            return new EstadoIa(true, false, false, e.getCodigo(), null, null, false, permitirNoValidado, Map.of());
        }
    }

    // ---------------------------------------------------------------------------------------------------------- clasificacion

    public Sugerencia clasificar(UsuarioAutenticado actor, UUID incidenteId) {
        UUID org = actor.organizacionId();
        Incidente inc = incidente(org, incidenteId);
        ObjectNode cuerpo = JSON.createObjectNode().put("texto", recortar(inc.titulo() + "\n\n" + inc.descripcion(), MAX_TEXTO));
        Respuesta r = ia.post("/v1/clasificar", cuerpo);
        if (r.estado() == 503 && "MODELO_NO_DISPONIBLE".equals(r.cuerpo().path("codigo").asString(""))) {
            throw new ApiException(HttpStatus.SERVICE_UNAVAILABLE, "MODELO_NO_DISPONIBLE",
                    "La clasificacion no esta disponible: no hay un modelo entrenado y cargado.");
        }
        exigir(r, 200);
        JsonNode b = r.cuerpo(), m = b.path("modelo");
        String categoria = b.path("categoria").isString() ? b.path("categoria").asString() : null;
        boolean abstencion = b.path("abstencion").asBoolean(false);
        String version = texto(m, "version_modelo"), sha = texto(m, "sha256_modelo");
        if (!b.path("abstencion").isBoolean() || !b.path("margen").isNumber() || version == null || version.length() > 50 || sha == null
                || !sha.matches("[0-9a-f]{64}") || (categoria != null && !CATEGORIAS.contains(categoria)) || abstencion != (categoria == null)) {
            throw invalida("clasificacion");
        }
        boolean ensayo = m.path("datos_ensayo").asBoolean(false);
        ObjectNode params = JSON.createObjectNode().put("version_taxonomia", texto(m, "version_taxonomia")).put("umbral_abstencion", b.path("umbral").asDouble())
                .put("datos_ensayo", ensayo).put("sha256_dataset", texto(m, "sha256_dataset"));
        Modelo modelo = tx.execute(s -> repo.asegurarModelo(org, CLASIFICADOR, version, "CLASIFICACION", "TfidfVectorizer+LinearSVC", params.toString(), sha));
        if (!sha.equalsIgnoreCase(modelo.sha256())) {
            throw new ApiException(HttpStatus.SERVICE_UNAVAILABLE, "MODELO_INCONSISTENTE",
                    "El modelo cargado no coincide con el registrado para esta version: no se usa.");
        }
        // Solo el modelo VALIDADO y ACTIVO de la organizacion (una version validada pero sustituida ya no se usa).
        if (!("VALIDADO".equals(modelo.estado()) && modelo.activo()) && !permitirNoValidado) {
            throw new ApiException(HttpStatus.SERVICE_UNAVAILABLE, "MODELO_NO_VALIDADO",
                    "El modelo de clasificacion no esta validado para esta organizacion: no se muestran predicciones.");
        }
        Optional<IaRepositorio.Categoria> cat = categoria == null ? Optional.empty() : lectura.execute(s -> repo.categoriaPorCodigo(org, categoria));
        ObjectNode salida = JSON.createObjectNode();
        salida.put("categoriaCanonica", categoria).put("abstencion", abstencion).put("margen", b.path("margen").asDouble())
                .put("umbral", b.path("umbral").asDouble()).put("metodo", "margen top1-top2 de LinearSVC (distancia, no probabilidad)")
                .put("aplicable", cat.isPresent()).put("categoriaId", cat.map(c -> c.id().toString()).orElse(null))
                .put("categoriaNombre", cat.map(IaRepositorio.Categoria::nombre).orElse(null)).put("estadoModelo", modelo.estado())
                .put("datosEnsayo", ensayo).put("versionTaxonomia", texto(m, "version_taxonomia"));
        // Aportes de terminos al margen (explicacion lineal exacta, calculada por Python): solo n-gramas del propio texto; un formato
        // inesperado se descarta (no invalida la clasificacion) para que nunca se muestre una explicacion no verificada.
        var aportes = salida.putArray("aportes");
        JsonNode a = b.path("aportes");
        if (a.isArray() && a.size() <= 10 && a.valueStream().allMatch(x -> x.path("termino").isString() && x.path("termino").asString().length() <= 80
                && x.path("sentido").isString() && x.path("sentido").asString().matches("[+-]"))) {
            a.forEach(x -> aportes.addObject().put("termino", x.path("termino").asString()).put("sentido", x.path("sentido").asString()));
        }
        return guardar(actor, modelo, CLASIFICADOR, version, inc, "CLASIFICACION", salida, refIncidente(inc), cuerpo, abstencion ? "NO_APLICA" : "PENDIENTE");
    }

    // ----------------------------------------------------------------------------------------------------------- similares

    public Sugerencia similares(UsuarioAutenticado actor, UUID incidenteId) {
        UUID org = actor.organizacionId();
        Incidente inc = incidente(org, incidenteId);
        List<IaRepositorio.Candidato> cands = lectura.execute(s -> repo.candidatos(org, incidenteId, MAX_CANDIDATOS));
        ObjectNode cuerpo = JSON.createObjectNode();
        cuerpo.set("consulta", campos(inc.titulo(), inc.descripcion(), inc.categoriaCodigo()));
        ArrayNode docs = cuerpo.putArray("documentos");
        Map<String, IaRepositorio.Candidato> porId = new LinkedHashMap<>();
        for (IaRepositorio.Candidato c : cands) {
            porId.put(c.id().toString(), c);
            docs.addObject().put("id", c.id().toString()).set("campos", campos(c.titulo(), c.descripcion(), c.categoria()));
        }
        cuerpo.put("k", K_SIMILARES);
        ArrayNode resultados = JSON.createArrayNode();
        String version;
        double umbral;
        if (cands.isEmpty()) { // sin antecedentes en la organizacion: no hay nada que comparar
            JsonNode s = ia.get("/v1/estado").cuerpo().path("mecanismos").path("similares");
            version = texto(s, "version");
            umbral = s.path("umbral_por_defecto").asDouble();
        } else {
            Respuesta r = ia.post("/v1/similares", cuerpo);
            exigir(r, 200);
            version = texto(r.cuerpo(), "version_mecanismo");
            umbral = r.cuerpo().path("umbral").asDouble();
            for (JsonNode x : r.cuerpo().path("resultados")) {
                IaRepositorio.Candidato c = porId.get(x.path("id").asString(""));
                double sim = x.path("similitud").asDouble(-1);
                if (c == null || sim < 0 || sim > 1.000001) throw invalida("similares"); // un id que Spring no envio nunca se acepta
                resultados.addObject().put("incidenteId", c.id().toString()).put("codigo", c.codigo()).put("titulo", c.titulo())
                        .put("estado", c.estado()).put("similitud", sim);
            }
        }
        if (version == null) throw invalida("similares");
        ObjectNode salida = JSON.createObjectNode();
        salida.set("resultados", resultados);
        salida.put("umbral", umbral).put("umbralValidado", false).put("sinAntecedentes", resultados.isEmpty()).put("candidatosEvaluados", cands.size())
                .put("nota", "Similitud lexica entre textos de la misma organizacion: no implica que los incidentes sean equivalentes.");
        ArrayNode refs = refIncidente(inc);
        resultados.forEach(x -> refs.addObject().put("tipo", "incidente").put("id", x.path("incidenteId").asString()).put("codigo", x.path("codigo").asString()));
        Modelo modelo = registrar(org, "similares-coseno", version, "RECUPERACION", "TfidfVectorizer + coseno (lexico)",
                JSON.createObjectNode().put("k", K_SIMILARES).put("umbral", umbral).put("max_candidatos", MAX_CANDIDATOS));
        return guardar(actor, modelo, "similares-coseno", version, inc, "RECUPERACION", salida, refs, cuerpo, "PENDIENTE");
    }

    // ------------------------------------------------------------------------------------------------------------- resumen

    public Sugerencia resumen(UsuarioAutenticado actor, UUID incidenteId, Set<String> permisos) {
        UUID org = actor.organizacionId();
        Incidente inc = incidente(org, incidenteId);
        ObjectNode contexto = contextoIncidente(org, inc, permisos);
        ObjectNode cuerpo = JSON.createObjectNode();
        cuerpo.set("contexto", contexto);
        Respuesta r = ia.post("/v1/resumen", cuerpo);
        exigir(r, 200);
        JsonNode b = r.cuerpo();
        String version = texto(b, "version_mecanismo");
        if (version == null || b.path("generativo").asBoolean(true)) throw invalida("resumen");
        validarResumen(b, contexto);
        ObjectNode salida = ((ObjectNode) b.deepCopy());
        salida.remove("version_contrato");
        salida.set("permisosContexto", JSON.valueToTree(permisosDeContexto(contexto)));
        ArrayNode refs = refIncidente(inc);
        b.path("evidencias_consultadas").forEach(e -> refs.addObject().put("tipo", "evidencia").put("id", e.path("id").asString()));
        Modelo modelo = registrar(org, "resumen-estructurado", version, "RESUMEN", "Extractivo estructurado determinista (no generativo)", JSON.createObjectNode());
        return guardar(actor, modelo, "resumen-estructurado", version, inc, "RESUMEN", salida, refs, cuerpo, "PENDIENTE");
    }

    private static final Set<String> FUENTES_HECHO = Set.of("incidente.codigo", "incidente.titulo", "incidente.categoria", "incidente.abierto_at",
            "incidente.cerrado_at", "incidente.descripcion", "riesgo.nivel");

    /** El resumen solo puede citar lo que Spring envio: cada hecho debe ser literal de su campo, y cada evidencia y accion deben existir. */
    static void validarResumen(JsonNode b, JsonNode contexto) {
        if (!b.path("hechos").isArray() || !b.path("evidencias_consultadas").isArray() || !b.path("acciones_registradas").isArray()) {
            throw invalida("resumen");
        }
        for (JsonNode h : b.path("hechos")) {
            String fuente = h.path("fuente").asString(""), texto = h.path("texto").asString("");
            if (!FUENTES_HECHO.contains(fuente) || texto.isEmpty()) throw invalida("resumen");
            String[] p = fuente.split("\\.", 2);
            if (!contexto.path(p[0]).path(p[1]).asString("").contains(texto)) throw invalida("resumen");
        }
        Set<String> evidencias = new HashSet<>();
        contexto.path("evidencias").forEach(e -> evidencias.add(e.path("id").asString()));
        for (JsonNode e : b.path("evidencias_consultadas")) if (!evidencias.contains(e.path("id").asString(""))) throw invalida("resumen");
        List<String> detalles = contexto.path("acciones").valueStream().map(a -> a.path("detalle").asString("")).toList();
        for (JsonNode a : b.path("acciones_registradas")) {
            String t = a.path("texto").asString("");
            if (!t.isEmpty() && detalles.stream().noneMatch(d -> d.contains(t))) throw invalida("resumen");
        }
        JsonNode est = b.path("estado_actual");
        if (!est.isNull() && !est.isMissingNode() && !est.path("texto").asString("").equals(contexto.path("incidente").path("estado").asString(""))) {
            throw invalida("resumen");
        }
    }

    /** Permisos sin los cuales una parte de lo guardado no debe mostrarse a quien lo lea despues (A1 de la auditoria). */
    private static List<String> permisosDeContexto(JsonNode contexto) {
        List<String> p = new java.util.ArrayList<>();
        if (contexto.has("incidente")) p.add(Permisos.INCIDENTES_LEER);
        if (contexto.has("evidencias")) p.add(Permisos.EVIDENCIAS_LEER);
        if (contexto.has("riesgo")) p.add(Permisos.RIESGOS_LEER);
        if (contexto.has("senales") || contexto.has("senales_pendientes")) p.add(Permisos.SENALES_LEER);
        return p;
    }

    /**
     * Lo guardado se sirve segun los permisos de QUIEN LEE, no de quien lo pidio: sin EVIDENCIAS_LEER no ve evidencias, sin RIESGOS_LEER
     * no ve el riesgo, sin SENALES_LEER no ve senales. Una respuesta del asistente con contexto que el lector no puede ver se oculta entera.
     */
    static Sugerencia redactar(Sugerencia s, Set<String> permisos) {
        List<String> faltan = s.salida().path("permisosContexto").valueStream().map(v -> v.asString("")).filter(p -> !permisos.contains(p)).toList();
        if (faltan.isEmpty()) return s;
        ObjectNode o = (ObjectNode) s.salida().deepCopy();
        ArrayNode refs = JSON.createArrayNode();
        if ("RESPUESTA_CHAT".equals(s.tipo())) {
            o.putNull("texto");
            o.putArray("advertencias");
        } else {
            Set<String> reglasOcultas = new HashSet<>();
            if (faltan.contains(Permisos.EVIDENCIAS_LEER)) {
                o.putArray("evidencias_consultadas");
                reglasOcultas.add("SIN_EVIDENCIAS");
            }
            if (faltan.contains(Permisos.RIESGOS_LEER)) {
                o.set("hechos", filtrar(o.path("hechos"), h -> !h.path("fuente").asString("").startsWith("riesgo.")));
                reglasOcultas.add("SIN_EVALUACION_RIESGO");
            }
            if (faltan.contains(Permisos.SENALES_LEER)) reglasOcultas.add("SENALES_PENDIENTES");
            o.set("incertidumbres", filtrar(o.path("incertidumbres"), x -> !reglasOcultas.contains(x.path("regla").asString(""))));
            for (JsonNode r : s.referencias()) {
                String tipo = r.path("tipo").asString("");
                if (!("evidencia".equals(tipo) && faltan.contains(Permisos.EVIDENCIAS_LEER))) refs.add(r);
            }
        }
        o.set("seccionesOcultas", JSON.valueToTree(faltan));
        return new Sugerencia(s.id(), s.tipo(), s.incidenteId(), s.modeloCodigo(), s.versionModelo(), s.estadoModelo(), o, refs, s.decision(),
                s.solicitadoPor(), s.creadaAt(), s.decisionPor(), s.decisionAt(), s.justificacion(), s.salidaModificada());
    }

    private static ArrayNode filtrar(JsonNode arr, java.util.function.Predicate<JsonNode> conservar) {
        ArrayNode a = JSON.createArrayNode();
        arr.forEach(x -> {
            if (conservar.test(x)) a.add(x);
        });
        return a;
    }

    // ----------------------------------------------------------------------------------------------------------- asistente

    public AsistenteRespuesta asistente(UsuarioAutenticado actor, String consulta, UUID incidenteId, Set<String> permisos) {
        UUID org = actor.organizacionId();
        ObjectNode contexto = JSON.createObjectNode();
        Incidente inc = null;
        // Sin INCIDENTES_LEER el incidente no se consulta (ni se revela si existe).
        if (incidenteId != null && permisos.contains(Permisos.INCIDENTES_LEER)) {
            inc = incidente(org, incidenteId);
            contexto = contextoIncidente(org, inc, permisos);
        }
        Set<String> senales = new HashSet<>();
        if (permisos.contains(Permisos.SENALES_LEER)) {
            ArrayNode arr = contexto.putArray("senales_pendientes");
            for (IaRepositorio.SenalPendiente s : lectura.execute(t -> repo.senalesPendientes(org, MAX_SENALES))) {
                senales.add(s.id().toString());
                arr.addObject().put("id", s.id().toString()).put("fuente_tipo", s.fuenteTipo()).put("severidad_tecnica", s.severidad())
                        .put("recibida_at", s.recibidaAt().toString());
            }
        }
        ObjectNode cuerpo = JSON.createObjectNode().put("consulta", consulta);
        cuerpo.set("contexto", contexto);
        Respuesta r = ia.post("/v1/asistente", cuerpo);
        exigir(r, 200);
        JsonNode b = r.cuerpo();
        String version = texto(b, "version_mecanismo");
        if (version == null || !b.path("texto").isString() || b.path("ejecuta_acciones").asBoolean(true) || b.path("generativo").asBoolean(true)) {
            throw invalida("asistente");
        }
        Set<String> evidencias = new HashSet<>();
        contexto.path("evidencias").forEach(e -> evidencias.add(e.path("id").asString()));
        List<String> referencias = new java.util.ArrayList<>();
        for (JsonNode x : b.path("referencias")) {
            String ref = x.asString("");
            if (ref.startsWith("senal:") && !senales.contains(ref.substring(6))) throw invalida("asistente");
            if (ref.startsWith("evidencia:") && !evidencias.contains(ref.substring(10))) throw invalida("asistente");
            if (ref.startsWith("incidente:") && (inc == null || !ref.substring(10).equals(inc.codigo()))) throw invalida("asistente");
            boolean conocida = ref.startsWith("senal:") || ref.startsWith("evidencia:") || ref.startsWith("incidente:")
                    || (inc != null && (FUENTES_HECHO.contains(ref) || ref.equals("incidente.estado")));
            if (!conocida) throw invalida("asistente"); // nada de referencias que Spring no pueda comprobar
            referencias.add(ref);
        }
        List<String> advertencias = b.path("advertencias").valueStream().map(v -> v.asString("")).toList();
        ObjectNode salida = JSON.createObjectNode().put("consulta", consulta).put("intencion", texto(b, "intencion")).put("texto", b.path("texto").asString())
                .put("hayDatos", b.path("hay_datos").asBoolean(false)).put("rechazada", b.path("rechazada").asBoolean(false));
        salida.set("advertencias", JSON.valueToTree(advertencias));
        salida.set("permisosContexto", JSON.valueToTree(permisosDeContexto(contexto)));
        ArrayNode refs = JSON.valueToTree(referencias);
        Modelo modelo = registrar(org, "asistente-reglas", version, "ASISTENTE", "Reglas e intenciones cerradas (no generativo)", JSON.createObjectNode());
        Sugerencia s = guardar(actor, modelo, "asistente-reglas", version, inc, "RESPUESTA_CHAT", salida, refs, cuerpo, "NO_APLICA");
        return new AsistenteRespuesta(s.id(), texto(b, "intencion"), b.path("texto").asString(), b.path("hay_datos").asBoolean(false),
                b.path("rechazada").asBoolean(false), referencias, advertencias, version);
    }

    // ------------------------------------------------------------------------------------------------ consulta y decision

    public List<Sugerencia> deIncidente(UsuarioAutenticado actor, UUID incidenteId, Set<String> permisos) {
        UUID org = actor.organizacionId();
        return lectura.execute(s -> {
            if (repo.incidente(org, incidenteId).isEmpty()) throw ApiException.noEncontrado("Incidente");
            return repo.deIncidente(org, incidenteId, 50).stream().map(r -> redactar(dto(r), permisos)).toList();
        });
    }

    public Sugerencia decidir(UsuarioAutenticado actor, UUID resultadoId, DecisionRequest req, Set<String> permisos) {
        UUID org = actor.organizacionId();
        String motivo = req.motivo() == null ? null : req.motivo().trim();
        return tx.execute(s -> {
            Resultado r = repo.resultado(org, resultadoId, true).orElseThrow(() -> ApiException.noEncontrado("Sugerencia"));
            if (r.incidenteId() != null && repo.incidente(org, r.incidenteId()).isEmpty()) throw ApiException.noEncontrado("Sugerencia");
            if (!"PENDIENTE".equals(r.decision())) {
                throw new ApiException(HttpStatus.CONFLICT, "SUGERENCIA_YA_RESUELTA", "La sugerencia ya fue resuelta o no admite decision.");
            }
            String modificada = validarDecision(req, motivo, r.tipo());
            if (repo.decidir(org, resultadoId, req.decision(), actor.usuarioId(), motivo == null || motivo.isEmpty() ? null : motivo, modificada) != 1) {
                throw new ApiException(HttpStatus.CONFLICT, "SUGERENCIA_YA_RESUELTA", "La sugerencia ya fue resuelta.");
            }
            auditoria.registrarDetalle(org, actor.usuarioId(), "IA_SUGERENCIA_DECIDIDA", "resultados_ia", resultadoId, Map.of("decision", req.decision(),
                    "tipo", r.tipo(), "modelo", r.modeloCodigo() + ":" + r.versionModelo(), "caracteresMotivo", String.valueOf(motivo == null ? 0 : motivo.length())));
            return redactar(dto(repo.resultado(org, resultadoId, false).orElseThrow()), permisos);
        });
    }

    static String validarDecision(DecisionRequest req, String motivo, String tipo) {
        String d = req.decision();
        boolean conMotivo = motivo != null && !motivo.isEmpty();
        if (("MODIFICADA".equals(d) || "RECHAZADA".equals(d)) && !conMotivo) throw decisionInvalida("MODIFICADA y RECHAZADA exigen motivo.");
        if ("MODIFICADA".equals(d) == (req.salidaModificada() == null)) throw decisionInvalida("Solo MODIFICADA lleva salidaModificada, y la exige.");
        if (req.salidaModificada() == null) return null;
        if ("CLASIFICACION".equals(tipo)) {
            Map<String, Object> m = req.salidaModificada();
            boolean ok = m.size() == 1 && ((m.get("categoriaCanonica") instanceof String c && CATEGORIAS.contains(c))
                    || (m.get("estado") instanceof String e && ESTADOS_HUMANOS.contains(e)));
            if (!ok) throw decisionInvalida("Para una clasificacion indique categoriaCanonica (taxonomia v2) o estado (EVIDENCIA_INSUFICIENTE, FUERA_DE_ALCANCE).");
        }
        String json = JSON.writeValueAsString(req.salidaModificada());
        if (json.length() > MAX_SALIDA_MODIFICADA) throw decisionInvalida("salidaModificada demasiado grande.");
        return json;
    }

    // ------------------------------------------------------------------------------------------------------------ auxiliares

    private Incidente incidente(UUID org, UUID id) {
        return lectura.execute(s -> repo.incidente(org, id)).orElseThrow(() -> ApiException.noEncontrado("Incidente"));
    }

    /** Contexto del incidente solo con lo que los permisos del usuario dejan ver (sin permiso: la clave no se envia y Python la declara desconocida). */
    private ObjectNode contextoIncidente(UUID org, Incidente inc, Set<String> permisos) {
        return lectura.execute(s -> {
            ObjectNode c = JSON.createObjectNode();
            c.putObject("incidente").put("codigo", inc.codigo()).put("titulo", inc.titulo()).put("descripcion", recortar(inc.descripcion(), MAX_TEXTO))
                    .put("estado", inc.estado()).put("categoria", inc.categoriaNombre()).put("abierto_at", str(inc.abiertoAt()))
                    .put("cerrado_at", str(inc.cerradoAt())).put("responsable_asignado", inc.responsableAsignado());
            ArrayNode acc = c.putArray("acciones");
            repo.acciones(org, inc.id(), MAX_ACCIONES).forEach(a -> acc.addObject().put("tipo", a.accion()).put("detalle", recortar(a.detalle(), 2000))
                    .put("fecha", str(a.creadaAt())));
            if (permisos.contains(Permisos.EVIDENCIAS_LEER)) {
                ArrayNode ev = c.putArray("evidencias");
                repo.evidencias(org, inc.id(), MAX_EVIDENCIAS).forEach(e -> ev.addObject().put("id", e.id().toString()).put("nombre", e.nombre())
                        .put("estado", e.estado()).put("fecha", str(e.creadaAt())));
            }
            if (permisos.contains(Permisos.RIESGOS_LEER)) {
                Optional<IaRepositorio.Riesgo> r = repo.riesgoVigente(org, inc.id());
                if (r.isPresent()) c.putObject("riesgo").put("nivel", r.get().nivel()).put("fecha", str(r.get().evaluadaAt()));
                else c.putNull("riesgo");
            }
            if (permisos.contains(Permisos.SENALES_LEER)) {
                IaRepositorio.SenalesIncidente si = repo.senalesIncidente(org, inc.id());
                c.putObject("senales").put("total", si.total()).put("pendientes", si.pendientes());
            }
            return c;
        });
    }

    private Modelo registrar(UUID org, String codigo, String version, String tipo, String algoritmo, ObjectNode parametros) {
        return tx.execute(s -> repo.asegurarModelo(org, codigo, version, tipo, algoritmo, parametros.toString(), null));
    }

    private Sugerencia guardar(UsuarioAutenticado actor, Modelo modelo, String codigo, String version, Incidente inc, String tipo, ObjectNode salida,
            ArrayNode refs, ObjectNode enviado, String decisionInicial) {
        UUID org = actor.organizacionId();
        return tx.execute(s -> {
            Resultado r = repo.insertarResultado(org, modelo.id(), inc == null ? null : inc.id(), actor.usuarioId(), tipo, salida.toString(), refs.toString(),
                    sha256(enviado.toString()), decisionInicial);
            auditoria.registrarDetalle(org, actor.usuarioId(), "IA_SUGERENCIA_SOLICITADA", "resultados_ia", r.id(),
                    Map.of("tipo", tipo, "modelo", codigo + ":" + version, "decisionInicial", decisionInicial));
            return dto(r);
        });
    }

    static Sugerencia dto(Resultado r) {
        return new Sugerencia(r.id(), r.tipo(), r.incidenteId(), r.modeloCodigo(), r.versionModelo(), r.estadoModelo(), JSON.readTree(r.salida()),
                JSON.readTree(r.referencias()), r.decision(), r.solicitadoPor(), r.creadaAt(), r.decisionPor(), r.decisionAt(), r.justificacion(),
                r.salidaModificada() == null ? null : JSON.readTree(r.salidaModificada()));
    }

    private static ArrayNode refIncidente(Incidente inc) {
        ArrayNode a = JSON.createArrayNode();
        if (inc != null) a.addObject().put("tipo", "incidente").put("id", inc.id().toString()).put("codigo", inc.codigo());
        return a;
    }

    private static ObjectNode campos(String titulo, String descripcion, String categoria) {
        return JSON.createObjectNode().put("titulo", titulo).put("descripcion", recortar(descripcion, 4000)).put("categoria", categoria);
    }

    private static void exigir(Respuesta r, int esperado) {
        if (r.estado() != esperado) {
            log.warn("respuesta inesperada del servicio de IA: estado {}", r.estado());
            throw invalida("estado " + r.estado());
        }
    }

    private static ApiException invalida(String contexto) {
        log.warn("respuesta de IA rechazada ({})", contexto);
        return new ApiException(HttpStatus.BAD_GATEWAY, "IA_RESPUESTA_INVALIDA", "El servicio de IA devolvio una respuesta no valida; no se guardo nada.");
    }

    private static ApiException decisionInvalida(String m) {
        return new ApiException(HttpStatus.BAD_REQUEST, "DECISION_INVALIDA", m);
    }

    private static String texto(JsonNode n, String campo) {
        JsonNode v = n.path(campo);
        return v.isString() && !v.asString().isBlank() ? v.asString() : null;
    }

    private static String str(Object o) {
        return o == null ? null : o.toString();
    }

    static String recortar(String t, int max) {
        return t == null ? null : (t.length() <= max ? t : t.substring(0, max));
    }

    static String sha256(String t) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(t.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
