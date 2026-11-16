package com.incidesec.backend.integraciones.servicio;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.incidesec.backend.integraciones.repositorio.FuenteRepositorio;
import com.incidesec.backend.integraciones.repositorio.PoliticaCorreoRepositorio;
import com.incidesec.backend.integraciones.repositorio.PoliticaCorreoRepositorio.Despliegue;
import com.incidesec.backend.integraciones.repositorio.PoliticaCorreoRepositorio.Politica;
import com.incidesec.backend.integraciones.servicio.IngestaService.ContextoFuente;
import com.incidesec.backend.integraciones.web.dto.PoliticasCorreoDtos.ActualizarPoliticaRequest;
import com.incidesec.backend.integraciones.web.dto.PoliticasCorreoDtos.CrearPoliticaRequest;
import com.incidesec.backend.integraciones.web.dto.PoliticasCorreoDtos.DespliegueGateway;
import com.incidesec.backend.integraciones.web.dto.PoliticasCorreoDtos.DespliegueResponse;
import com.incidesec.backend.integraciones.web.dto.PoliticasCorreoDtos.PendientesGateway;
import com.incidesec.backend.integraciones.web.dto.PoliticasCorreoDtos.PoliticaResponse;
import com.incidesec.backend.integraciones.web.dto.PoliticasCorreoDtos.ResultadoGatewayRequest;
import com.incidesec.backend.seguridad.seguridad.UsuarioAutenticado;
import com.incidesec.backend.seguridad.servicio.AuditoriaService;
import com.incidesec.backend.seguridad.web.ApiException;

import tools.jackson.databind.json.JsonMapper;

/**
 * Politicas de correo administradas desde IncideSec (D-GW-05). IncideSec es la fuente de verdad de las reglas de la organizacion; el
 * gateway las TIRA con la clave de su fuente CORREO, comprueba la huella, las instala y confirma el resultado real. Sin confirmacion nada
 * figura como aplicado. IncideSec nunca abre conexiones hacia el gateway.
 *
 * Ciclo: BORRADOR -(publicar)-> PENDIENTE -(gateway CONFIRMADO)-> APLICADA | -(FALLIDO)-> ERROR; desactivar crea un despliegue DESACTIVAR
 * (o pasa directo a INACTIVA si el gateway nunca la aplico). Un despliegue en curso bloquea nuevas ediciones de esa politica.
 * Las politicas solo actuan sobre correo ya recibido por el gateway (Rspamd): no tocan las restricciones de relay de Postfix.
 */
@Service
public class PoliticaCorreoService {

    private static final String ENTIDAD = "politica_correo";
    static final int MAX_ACTIVAS = 100;
    private static final JsonMapper JSON = JsonMapper.builder().build();
    private static final java.util.regex.Pattern DIRECCION = java.util.regex.Pattern.compile("[^\\s<>\"',;()]+@[^\\s<>\"',;()]+");

    private final PoliticaCorreoRepositorio repo;
    private final FuenteRepositorio fuentes;
    private final AuditoriaService auditoria;

    public PoliticaCorreoService(PoliticaCorreoRepositorio repo, FuenteRepositorio fuentes, AuditoriaService auditoria) {
        this.repo = repo;
        this.fuentes = fuentes;
        this.auditoria = auditoria;
    }

    /** Fuente CORREO de la organizacion de la sesion; cualquier otra es 404. */
    private void fuenteCorreo(UUID org, UUID fuenteId) {
        fuentes.porId(org, fuenteId).filter(f -> f.tipo().equals("CORREO")).orElseThrow(() -> ApiException.noEncontrado("Fuente"));
    }

    private Politica politica(UUID org, UUID fuenteId, UUID id) {
        return repo.porId(org, fuenteId, id).orElseThrow(() -> ApiException.noEncontrado("Politica"));
    }

    private Politica bloqueadaSinDespliegue(UUID org, UUID fuenteId, UUID id) {
        fuenteCorreo(org, fuenteId);
        politica(org, fuenteId, id);
        repo.bloquear(org, id);
        if (repo.hayEnCurso(org, id)) {
            throw new ApiException(HttpStatus.CONFLICT, "DESPLIEGUE_EN_CURSO", "Hay una publicacion o desactivacion pendiente de confirmar por el gateway.");
        }
        return politica(org, fuenteId, id);
    }

    @Transactional(readOnly = true)
    public List<PoliticaResponse> listar(UsuarioAutenticado actor, UUID fuenteId) {
        fuenteCorreo(actor.organizacionId(), fuenteId);
        return repo.listar(actor.organizacionId(), fuenteId).stream().map(PoliticaCorreoService::respuesta).toList();
    }

    @Transactional
    public PoliticaResponse crear(UsuarioAutenticado actor, UUID fuenteId, CrearPoliticaRequest req) {
        UUID org = actor.organizacionId();
        fuenteCorreo(org, fuenteId);
        String codigo = PoliticaCorreoValidador.codigo(req.codigo());
        String accion = PoliticaCorreoValidador.accion(req.accion());
        var cond = PoliticaCorreoValidador.condiciones(req.condiciones());
        PoliticaCorreoValidador.coherente(accion, cond);
        UUID id;
        try {
            id = repo.insertar(org, fuenteId, codigo, PoliticaCorreoValidador.nombre(req.nombre()), PoliticaCorreoValidador.descripcion(req.descripcion()),
                    PoliticaCorreoValidador.prioridad(req.prioridad()), cond.toString(), accion, actor.usuarioId());
        } catch (DuplicateKeyException e) {
            throw new ApiException(HttpStatus.CONFLICT, "POLITICA_DUPLICADA", "Ya existe una politica con ese codigo en esta fuente.");
        }
        auditoria.registrarAtomico(org, actor.usuarioId(), "CORREO_POLITICA_CREADA", ENTIDAD, id, "CODIGO:" + codigo);
        return respuesta(politica(org, fuenteId, id));
    }

    @Transactional
    public PoliticaResponse actualizar(UsuarioAutenticado actor, UUID fuenteId, UUID id, ActualizarPoliticaRequest req) {
        UUID org = actor.organizacionId();
        Politica p = bloqueadaSinDespliegue(org, fuenteId, id);
        String accion = PoliticaCorreoValidador.accion(req.accion());
        var cond = PoliticaCorreoValidador.condiciones(req.condiciones());
        PoliticaCorreoValidador.coherente(accion, cond);
        repo.actualizar(org, id, PoliticaCorreoValidador.nombre(req.nombre()), PoliticaCorreoValidador.descripcion(req.descripcion()),
                PoliticaCorreoValidador.prioridad(req.prioridad()), cond.toString(), accion);
        auditoria.registrarAtomico(org, actor.usuarioId(), "CORREO_POLITICA_ACTUALIZADA", ENTIDAD, id, "CODIGO:" + p.codigo() + ",VERSION:" + (p.version() + 1));
        return respuesta(politica(org, fuenteId, id));
    }

    @Transactional
    public PoliticaResponse publicar(UsuarioAutenticado actor, UUID fuenteId, UUID id) {
        UUID org = actor.organizacionId();
        Politica p = bloqueadaSinDespliegue(org, fuenteId, id);
        // el gateway evalua todas las politicas activas en cada mensaje: tope fijo
        if (!p.activaDeseada() && repo.contarActivas(org, fuenteId) >= MAX_ACTIVAS) {
            throw new ApiException(HttpStatus.CONFLICT, "DEMASIADAS_POLITICAS", "La fuente alcanzo el maximo de " + MAX_ACTIVAS + " politicas activas.");
        }
        String config = PoliticaCorreoValidador.configuracion(id, p.codigo(), p.version(), p.prioridad(), p.accion(), true, PoliticaCorreoValidador.leer(p.condiciones()));
        String hash = sha256(config);
        UUID d = repo.solicitar(org, id, actor.usuarioId(), "PUBLICAR", config, p.hash(), hash);
        repo.fijarEstado(org, id, "PENDIENTE", true, hash, false);
        auditoria.registrarAtomico(org, actor.usuarioId(), "CORREO_POLITICA_PUBLICACION_SOLICITADA", ENTIDAD, id, "DESPLIEGUE:" + d + ",VERSION:" + p.version());
        return respuesta(politica(org, fuenteId, id));
    }

    @Transactional
    public PoliticaResponse desactivar(UsuarioAutenticado actor, UUID fuenteId, UUID id) {
        UUID org = actor.organizacionId();
        Politica p = bloqueadaSinDespliegue(org, fuenteId, id);
        if (p.versionVigente() == null) { // el gateway no la aplica: no hay nada que retirar alli
            repo.fijarEstado(org, id, "INACTIVA", false, null, false);
            auditoria.registrarAtomico(org, actor.usuarioId(), "CORREO_POLITICA_DESACTIVADA", ENTIDAD, id, "CODIGO:" + p.codigo());
        } else {
            String config = PoliticaCorreoValidador.configuracion(id, p.codigo(), p.version(), p.prioridad(), p.accion(), false, PoliticaCorreoValidador.leer(p.condiciones()));
            UUID d = repo.solicitar(org, id, actor.usuarioId(), "DESACTIVAR", config, p.hash(), sha256(config));
            repo.fijarEstado(org, id, "PENDIENTE", false, null, false);
            auditoria.registrarAtomico(org, actor.usuarioId(), "CORREO_POLITICA_DESACTIVACION_SOLICITADA", ENTIDAD, id, "DESPLIEGUE:" + d);
        }
        return respuesta(politica(org, fuenteId, id));
    }

    @Transactional(readOnly = true)
    public List<DespliegueResponse> despliegues(UsuarioAutenticado actor, UUID fuenteId, UUID id) {
        UUID org = actor.organizacionId();
        fuenteCorreo(org, fuenteId);
        politica(org, fuenteId, id);
        return repo.despliegues(org, id).stream().map(d -> new DespliegueResponse(d.id(), d.tipo(), d.estado(),
                JSON.readTree(d.config()).path("version").asInt(), d.hashNueva(), d.hashAnterior(), d.solicitadoPor(), d.solicitadaAt(),
                d.finalizadaAt(), d.error())).toList();
    }

    // ---------------------------------------------------------------- gateway (clave del colector)

    private void fuenteGateway(ContextoFuente ctx) {
        fuentes.compartir(ctx.organizacionId(), ctx.fuenteId()).filter(f -> f.activa() && f.tipo().equals("CORREO"))
                .orElseThrow(() -> new ApiException(HttpStatus.FORBIDDEN, "FUENTE_NO_AUTORIZADA", "Fuente no autorizada."));
    }

    @Transactional
    public PendientesGateway pendientes(ContextoFuente ctx) {
        fuenteGateway(ctx);
        return new PendientesGateway(repo.pendientesDeFuente(ctx.organizacionId(), ctx.fuenteId()).stream()
                .map(d -> new DespliegueGateway(d.id(), d.tipo(), d.politicaId(), PoliticaCorreoValidador.canonica(d.config()), d.hashNueva())).toList());
    }

    /**
     * Idempotente: repetir el mismo resultado sobre un despliegue ya cerrado no cambia nada; un resultado distinto es 409. Un CONFIRMADO con
     * una huella distinta de la publicada se registra como FALLIDO (el gateway instalo otra cosa).
     */
    @Transactional
    public DespliegueResponse resultado(ContextoFuente ctx, UUID despliegueId, ResultadoGatewayRequest req) {
        fuenteGateway(ctx);
        UUID org = ctx.organizacionId();
        Despliegue d = repo.despliegueDeFuente(org, ctx.fuenteId(), despliegueId).orElseThrow(() -> ApiException.noEncontrado("Despliegue"));
        String estado = req.estado();
        String error = req.error() == null || req.error().isBlank() ? null : DIRECCION.matcher(req.error().strip()).replaceAll("[direccion]");
        if (estado.equals("CONFIRMADO") && !d.hashNueva().equals(req.hashAplicado())) {
            estado = "FALLIDO";
            error = "HASH_DISTINTO";
        }
        if (!Set.of("SOLICITADO", "EN_PROCESO").contains(d.estado())) {
            if (d.estado().equals(estado)) return respuesta(d);
            throw new ApiException(HttpStatus.CONFLICT, "DESPLIEGUE_CERRADO", "El despliegue ya tiene un resultado distinto.");
        }
        repo.bloquear(org, d.politicaId());
        var respuesta = JSON.createObjectNode().put("estado", estado);
        if (req.hashAplicado() != null) respuesta.put("hashAplicado", req.hashAplicado());
        repo.finalizar(org, d.id(), estado, respuesta.toString(), req.referencia(), error);
        boolean publicar = d.tipo().equals("PUBLICAR");
        if (estado.equals("CONFIRMADO")) repo.fijarEstado(org, d.politicaId(), publicar ? "APLICADA" : "INACTIVA", publicar, null, publicar);
        else repo.fijarEstado(org, d.politicaId(), "ERROR", publicar, null, false);
        auditoria.registrarAtomico(org, null, estado.equals("CONFIRMADO") ? "CORREO_POLITICA_CONFIRMADA" : "CORREO_POLITICA_FALLIDA", ENTIDAD,
                d.politicaId(), "DESPLIEGUE:" + d.id() + ",TIPO:" + d.tipo());
        return respuesta(repo.despliegueDeFuente(org, ctx.fuenteId(), despliegueId).orElseThrow());
    }

    private static DespliegueResponse respuesta(Despliegue d) {
        return new DespliegueResponse(d.id(), d.tipo(), d.estado(), JSON.readTree(d.config()).path("version").asInt(), d.hashNueva(), d.hashAnterior(),
                d.solicitadoPor(), d.solicitadaAt(), d.finalizadaAt(), d.error());
    }

    private static PoliticaResponse respuesta(Politica p) {
        return new PoliticaResponse(p.id(), p.fuenteId(), p.codigo(), p.nombre(), p.descripcion(), p.prioridad(), PoliticaCorreoValidador.leer(p.condiciones()),
                p.accion(), p.activaDeseada(), p.estado(), p.version(), p.hash(), p.aplicadaConfirmadaAt(), p.versionVigente(), p.updatedAt());
    }

    static String sha256(String s) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(s.getBytes(StandardCharsets.UTF_8)));
        } catch (java.security.NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
