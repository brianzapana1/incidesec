package com.incidesec.backend.integraciones.servicio;

import java.util.List;
import java.util.UUID;

import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.incidesec.backend.integraciones.repositorio.FuenteRepositorio;
import com.incidesec.backend.integraciones.repositorio.FuenteRepositorio.Fila;
import com.incidesec.backend.integraciones.web.dto.FuentesDtos.ActualizarFuenteRequest;
import com.incidesec.backend.integraciones.web.dto.FuentesDtos.CrearFuenteRequest;
import com.incidesec.backend.integraciones.web.dto.FuentesDtos.FuenteResponse;
import com.incidesec.backend.seguridad.seguridad.UsuarioAutenticado;
import com.incidesec.backend.seguridad.servicio.AuditoriaService;
import com.incidesec.backend.seguridad.web.ApiException;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Fuentes autorizadas de senales (CORREO, WAZUH, API). La organizacion sale siempre del principal; una fuente ajena es 404.
 * Nunca se guardan credenciales: solo una referencia a un gestor de secretos, que la API no devuelve. Toda fuente nace
 * inactiva y solo se activa si su configuracion esta completa. Cada cambio se audita en la misma transaccion.
 */
@Service
public class FuenteService {

    private static final JsonMapper JSON = JsonMapper.builder().build();
    private static final String ENTIDAD = "fuente_integracion";

    private final FuenteRepositorio repo;
    private final AuditoriaService auditoria;
    private final com.incidesec.backend.integraciones.repositorio.CredencialSalienteRepositorio credenciales; // V7; null en pruebas unitarias

    public FuenteService(FuenteRepositorio repo, AuditoriaService auditoria) {
        this(repo, auditoria, null);
    }

    @org.springframework.beans.factory.annotation.Autowired
    public FuenteService(FuenteRepositorio repo, AuditoriaService auditoria,
            com.incidesec.backend.integraciones.repositorio.CredencialSalienteRepositorio credenciales) {
        this.repo = repo;
        this.auditoria = auditoria;
        this.credenciales = credenciales;
    }

    @Transactional(readOnly = true)
    public List<FuenteResponse> listar(UsuarioAutenticado actor, String tipo, Boolean activa) {
        String t = tipo == null || tipo.isBlank() ? null : FuenteValidador.tipo(tipo);
        return repo.listar(actor.organizacionId(), t, activa).stream().map(f -> aRespuesta(actor.organizacionId(), f)).toList();
    }

    @Transactional(readOnly = true)
    public FuenteResponse obtener(UsuarioAutenticado actor, UUID id) {
        return repo.porId(actor.organizacionId(), id).map(f -> aRespuesta(actor.organizacionId(), f)).orElseThrow(() -> ApiException.noEncontrado("Fuente"));
    }

    @Transactional
    public FuenteResponse crear(UsuarioAutenticado actor, CrearFuenteRequest req) {
        UUID org = actor.organizacionId();
        String tipo = FuenteValidador.tipo(req.tipo());
        String clave = FuenteValidador.clave(req.clave());
        String modo = FuenteValidador.modo(tipo, req.modo());
        String cfg = configuracion(tipo, req.configuracion());
        String nombre = FuenteValidador.nombre(req.nombre());
        String endpoint = FuenteValidador.endpoint(req.endpointPublico());
        String referencia = FuenteValidador.referenciaSecreto(req.referenciaSecreto());
        // Solo al crear: una fuente PULL sin intervalo nace con una hora. Al actualizar no se aplica (pisaria el valor explicito guardado).
        Integer intervalo = FuenteValidador.intervalo(modo, req.intervaloSegundos() == null && modo.equals("PULL") ? Integer.valueOf(3600) : req.intervaloSegundos());
        UUID id;
        try {
            id = repo.insertar(org, tipo, clave, nombre, modo, endpoint, cfg, referencia, intervalo);
        } catch (DuplicateKeyException e) {
            throw new ApiException(HttpStatus.CONFLICT, "FUENTE_DUPLICADA", "Ya existe una fuente de ese tipo con esa clave.");
        }
        auditoria.registrarAtomico(org, actor.usuarioId(), "FUENTE_CREADA", ENTIDAD, id, "TIPO:" + tipo + ",CLAVE:" + clave);
        return aRespuesta(org, repo.porId(org, id).orElseThrow());
    }

    /** Una fuente activa no se edita: se desactiva primero (evita cambiar el origen de una ingesta en curso). */
    @Transactional
    public FuenteResponse actualizar(UsuarioAutenticado actor, UUID id, ActualizarFuenteRequest req) {
        UUID org = actor.organizacionId();
        Fila f = repo.bloquear(org, id).orElseThrow(() -> ApiException.noEncontrado("Fuente"));
        if (f.activa()) throw new ApiException(HttpStatus.CONFLICT, "FUENTE_ACTIVA", "Desactive la fuente antes de modificarla.");
        String modo = FuenteValidador.modo(f.tipo(), req.modo());
        repo.actualizar(org, id, FuenteValidador.nombre(req.nombre()), modo, FuenteValidador.endpoint(req.endpointPublico()),
                configuracion(f.tipo(), req.configuracion()),
                // la API no devuelve la referencia: omitirla conserva la actual (no hay que reescribirla en cada edicion)
                java.util.Optional.ofNullable(FuenteValidador.referenciaSecreto(req.referenciaSecreto())).orElse(f.referenciaSecreto()),
                FuenteValidador.intervalo(modo, req.intervaloSegundos()));
        auditoria.registrarAtomico(org, actor.usuarioId(), "FUENTE_ACTUALIZADA", ENTIDAD, id, "TIPO:" + f.tipo() + ",CLAVE:" + f.clave());
        return aRespuesta(org, repo.porId(org, id).orElseThrow());
    }

    /**
     * Ajusta la consulta automatica de una fuente WAZUH PULL (activa o no) sin pasar por la edicion completa, que descartaria la confirmacion de propiedad y la
     * verificacion. Activar los incidentes automaticos fija como responsable a quien lo activa (usuario ACTIVO de la organizacion); desactivarlos conserva la clave.
     */
    @Transactional
    public FuenteResponse ajustarSondeo(UsuarioAutenticado actor, UUID id, com.incidesec.backend.integraciones.web.dto.FuentesDtos.AjustesSondeoRequest req) {
        UUID org = actor.organizacionId();
        Fila f = repo.bloquear(org, id).orElseThrow(() -> ApiException.noEncontrado("Fuente"));
        if (!f.tipo().equals("WAZUH") || !f.modo().equals("PULL")) {
            throw new ApiException(HttpStatus.CONFLICT, "FUENTE_NO_SONDEABLE", "Solo una fuente WAZUH en modo PULL tiene consulta automatica.");
        }
        int intervalo = FuenteValidador.intervalo("PULL", req.intervaloSegundos());
        var parcial = JSON.createObjectNode().put("incidentesAutomaticos", req.incidentesAutomaticos());
        if (req.incidentesAutomaticos()) {
            if (actor.usuarioId() == null) throw new ApiException(HttpStatus.FORBIDDEN, "SIN_USUARIO", "Los incidentes automaticos exigen un usuario responsable.");
            parcial.put("incidentesCreadoPor", actor.usuarioId().toString());
        }
        if (req.severidadMinima() != null) parcial.put("incidentesSeveridadMinima", req.severidadMinima().toString());
        FuenteValidador.configuracion("WAZUH", parcial, JSON.writeValueAsString(parcial));
        repo.ajustarSondeo(org, id, intervalo, JSON.writeValueAsString(parcial));
        auditoria.registrarAtomico(org, actor.usuarioId(), "FUENTE_SONDEO_AJUSTADO", ENTIDAD, id,
                "INTERVALO:" + intervalo + ",INCIDENTES_AUTOMATICOS:" + (req.incidentesAutomaticos() ? "SI" : "NO"));
        return aRespuesta(org, repo.porId(org, id).orElseThrow());
    }

    @Transactional
    public FuenteResponse activar(UsuarioAutenticado actor, UUID id) {
        UUID org = actor.organizacionId();
        Fila f = repo.bloquear(org, id).orElseThrow(() -> ApiException.noEncontrado("Fuente"));
        if (!f.activa()) {
            List<String> faltan = new java.util.ArrayList<>(FuenteValidador.faltantesParaActivar(f.modo(), f.endpointPublico(), f.referenciaSecreto(), f.intervaloSegundos()));
            // Una fuente Wazuh con su credencial de servicio del Indexer registrada desde la interfaz (V7) no necesita referencia del operador.
            if (f.tipo().equals("WAZUH") && credenciales != null && credenciales.disponible() && credenciales.activa(org, id, "INDEXER").isPresent()) {
                faltan.remove("referenciaSecreto");
            }
            if (!faltan.isEmpty()) {
                throw new ApiException(HttpStatus.CONFLICT, "FUENTE_INCOMPLETA", "Faltan datos para activar la fuente.").conMotivos(faltan);
            }
            repo.fijarActiva(org, id, true);
            auditoria.registrarAtomico(org, actor.usuarioId(), "FUENTE_ACTIVADA", ENTIDAD, id, "TIPO:" + f.tipo() + ",CLAVE:" + f.clave());
        }
        return aRespuesta(org, repo.porId(org, id).orElseThrow());
    }

    @Transactional
    public FuenteResponse desactivar(UsuarioAutenticado actor, UUID id) {
        UUID org = actor.organizacionId();
        Fila f = repo.bloquear(org, id).orElseThrow(() -> ApiException.noEncontrado("Fuente"));
        if (f.activa()) {
            repo.fijarActiva(org, id, false);
            // 6B (auditoria 2026-11-13, A1): desactivar NO borra la prueba de acceso. Si la borrara, otra organizacion confirmada sobre la misma
            // instancia recuperaria en silencio la modalidad dedicada aunque esta siga teniendo credenciales (instancia compartida). La
            // prueba solo la descarta el SUPERADMIN, de forma explicita y auditada (PlataformaWazuhService.descartarAcceso).
            auditoria.registrarAtomico(org, actor.usuarioId(), "FUENTE_DESACTIVADA", ENTIDAD, id, "TIPO:" + f.tipo() + ",CLAVE:" + f.clave());
        }
        return aRespuesta(org, repo.porId(org, id).orElseThrow());
    }

    private static String configuracion(String tipo, JsonNode n) {
        // verificacion la escribe solo el servidor (VerificacionWazuhService): lo que mande el cliente se descarta, y editar la fuente
        // borra la prueba anterior (hay que volver a verificar).
        if (n instanceof tools.jackson.databind.node.ObjectNode o) {
            n = o.deepCopy();
            ((tools.jackson.databind.node.ObjectNode) n).remove(java.util.List.of("verificacion", "confirmacion"));
        }
        String s = n == null || n.isNull() ? "{}" : JSON.writeValueAsString(n);
        FuenteValidador.configuracion(tipo, n, s);
        return s;
    }

    private FuenteResponse aRespuesta(UUID org, Fila f) {
        JsonNode cfg = JSON.readTree(f.configuracion());
        // la organizacion ve que su instalacion esta confirmada y cuando, pero no que administrador de plataforma lo hizo (auditoria A4)
        if (cfg.path("confirmacion") instanceof tools.jackson.databind.node.ObjectNode c) c.remove("confirmadaPor");
        // shortcut: una consulta por fuente Wazuh (N+1); una organizacion tiene pocas fuentes. Unir en repo.listar si crecen.
        var sondeo = f.tipo().equals("WAZUH") ? repo.ultimoSondeo(org, f.id()).orElse(null) : null;
        return new FuenteResponse(f.id(), f.tipo(), f.clave(), f.nombre(), f.modo(), f.endpointPublico(), cfg,
                f.referenciaSecreto() != null, f.activa(), f.intervaloSegundos(), f.creadaAt(), f.updatedAt(),
                sondeo == null ? null : sondeo.cuando(), sondeo == null ? null : sondeo.ok(),
                f.tipo().equals("WAZUH") && credenciales != null && credenciales.disponible() ? Boolean.valueOf(credenciales.activa(org, f.id(), "INDEXER").isPresent()) : null);
    }
}
