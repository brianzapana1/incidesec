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
import com.incidesec.backend.integraciones.web.dto.PoliticasCorreoDtos.ConflictoPolitica;
import com.incidesec.backend.integraciones.web.dto.PoliticasCorreoDtos.ReglaCoincidente;
import com.incidesec.backend.integraciones.web.dto.PoliticasCorreoDtos.SimulacionResponse;
import com.incidesec.backend.integraciones.web.dto.PoliticasCorreoDtos.SimularRequest;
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
        if (esIa(p)) {
            // Politica asistida por IA: la evalua IncideSec tras la clasificacion de IA 1 (EvaluacionCorreoProgramado), NO el gateway. No se envia al gateway: sin sus condiciones
            // de IA el Lua la trataria como una regla general. Queda aplicada de inmediato; cualquier edicion la devuelve a BORRADOR hasta publicarla otra vez.
            repo.fijarEstado(org, id, "APLICADA", true, hash, true);
            auditoria.registrarAtomico(org, actor.usuarioId(), "CORREO_POLITICA_IA_PUBLICADA", ENTIDAD, id, "CODIGO:" + p.codigo() + ",VERSION:" + p.version());
            return respuesta(politica(org, fuenteId, id));
        }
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

    // ---------------------------------------------------------------- simulacion y conflictos (solo IncideSec; no toca el gateway)

    static boolean esIa(Politica p) {
        return PoliticaCorreoValidador.usaIa(PoliticaCorreoValidador.leer(p.condiciones()));
    }

    private static PoliticaCorreoSimulador.Regla regla(Politica p) {
        return new PoliticaCorreoSimulador.Regla(p.codigo(), p.prioridad(), p.accion(), PoliticaCorreoValidador.leer(p.condiciones()));
    }

    private static String resultadoAuth(String v) {
        if (v == null || v.isBlank()) return null;
        String r = v.trim().toUpperCase(java.util.Locale.ROOT);
        if (!CorreoNormalizador.RESULTADOS.contains(r)) throw PoliticaCorreoValidador.invalida("Resultado SPF/DKIM/DMARC no valido.");
        return r;
    }

    /**
     * SIMULACION: evalua un mensaje de ejemplo contra las politicas que IncideSec quiere activas (activaDeseada) mas, opcionalmente, una candidata
     * sin guardar. Usa la misma semantica que el Lua. Advierte si alguna activa no esta SINCRONIZADA: entonces el gateway puede decidir distinto.
     */
    @Transactional(readOnly = true)
    public SimulacionResponse simular(UsuarioAutenticado actor, UUID fuenteId, SimularRequest req) {
        UUID org = actor.organizacionId();
        fuenteCorreo(org, fuenteId);
        var m = req.mensaje();
        var msg = new PoliticaCorreoSimulador.Mensaje(m.destinatarios() == null ? List.of() : m.destinatarios(), m.remitente(),
                m.simbolos() == null ? List.of() : m.simbolos(), m.puntuacion(), resultadoAuth(m.spf()), resultadoAuth(m.dkim()), resultadoAuth(m.dmarc()),
                m.adjuntosSha256() == null ? List.of() : m.adjuntosSha256());
        List<String> avisos = new java.util.ArrayList<>();
        var reglas = new java.util.ArrayList<PoliticaCorreoSimulador.Regla>();
        String codigoCandidata = null;
        var c = req.candidata();
        if (c != null) {
            String accion = PoliticaCorreoValidador.accion(c.accion());
            var cond = PoliticaCorreoValidador.condiciones(c.condiciones());
            PoliticaCorreoValidador.coherente(accion, cond);
            if (PoliticaCorreoValidador.usaIa(cond)) throw PoliticaCorreoValidador.invalida("La simulacion no evalua condiciones de IA: dependen de la clasificacion de cada mensaje real.");
            codigoCandidata = c.codigo() == null || c.codigo().isBlank() ? "CANDIDATA" : PoliticaCorreoValidador.codigo(c.codigo());
            reglas.add(new PoliticaCorreoSimulador.Regla(codigoCandidata, PoliticaCorreoValidador.prioridad(c.prioridad()), accion, cond));
        }
        for (Politica p : repo.listar(org, fuenteId)) {
            if (!p.activaDeseada() || p.codigo().equals(codigoCandidata)) continue;
            if (esIa(p)) { // el simulador ignoraria sus condiciones de IA y la daria por coincidente con cualquier mensaje
                avisos.add("POLITICA_IA_NO_SIMULADA:" + p.codigo());
                continue;
            }
            reglas.add(regla(p));
            if (!sincronizacion(p).equals("SINCRONIZADA")) avisos.add("NO_SINCRONIZADA:" + p.codigo());
        }
        String candidata = codigoCandidata;
        var coincidentes = PoliticaCorreoSimulador.coincidentes(reglas, msg).stream()
                .map(r -> new ReglaCoincidente(r.codigo(), r.prioridad(), r.accion(), r.codigo().equals(candidata))).toList();
        var ganadora = coincidentes.stream().findFirst();
        return new SimulacionResponse("SIMULACION", false, ganadora.map(ReglaCoincidente::accion).orElse("SIN_POLITICA"),
                ganadora.map(ReglaCoincidente::codigo).orElse(null), coincidentes, reglas.size(), avisos);
    }

    /** Revision de conflictos entre las politicas vigentes de la fuente y los borradores (todas salvo INACTIVA). */
    @Transactional(readOnly = true)
    public List<ConflictoPolitica> conflictos(UsuarioAutenticado actor, UUID fuenteId) {
        fuenteCorreo(actor.organizacionId(), fuenteId);
        var reglas = repo.listar(actor.organizacionId(), fuenteId).stream().filter(p -> !p.estado().equals("INACTIVA") && !esIa(p)).map(PoliticaCorreoService::regla).toList();
        return PoliticaCorreoSimulador.conflictos(reglas).stream().map(x -> new ConflictoPolitica(x.tipo(), x.codigo(), x.conOtra())).toList();
    }

    /**
     * Comparacion entre lo que IncideSec tiene hoy y lo que el gateway CONFIRMO: PENDIENTE, ERROR, NO_APLICADA (nunca confirmada o retirada),
     * SINCRONIZADA (la version actual es la vigente en el gateway) o DESINCRONIZADA (el gateway aplica otra version, p. ej. tras editar sin publicar).
     */
    static String sincronizacion(Politica p) {
        if (esIa(p)) return p.estado().equals("APLICADA") ? "SINCRONIZADA" : !p.activaDeseada() ? "NO_APLICADA" : "DESINCRONIZADA"; // sin gateway: lo aplicado es lo publicado
        if (p.estado().equals("PENDIENTE") || p.estado().equals("ERROR")) return p.estado();
        if (p.versionVigente() == null || p.estado().equals("INACTIVA")) return "NO_APLICADA";
        return p.estado().equals("APLICADA") && p.versionVigente() == p.version() ? "SINCRONIZADA" : "DESINCRONIZADA";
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
     * Resincronizacion de un gateway con la cache de politicas VACIA (p. ej. un servidor nuevo o con la cola reiniciada): vuelve a solicitar, tal cual, lo que el gateway tuvo
     * confirmado (ultimo despliegue CONFIRMADO de tipo PUBLICAR por politica, con su misma configuracion y huella). No cambia el estado de ninguna politica ni publica ediciones en
     * borrador. Idempotente: una politica con un despliegue en curso no se vuelve a pedir. Devuelve cuantas solicito.
     */
    @Transactional
    public int resincronizar(ContextoFuente ctx) {
        fuenteGateway(ctx);
        UUID org = ctx.organizacionId();
        int n = 0;
        for (Despliegue d : repo.ultimosConfirmados(org, ctx.fuenteId())) {
            if (!d.tipo().equals("PUBLICAR") || d.hashNueva() == null) continue;
            repo.bloquear(org, d.politicaId());
            if (repo.hayEnCurso(org, d.politicaId())) continue;
            UUID nuevo = repo.solicitar(org, d.politicaId(), d.solicitadoPor(), "PUBLICAR", PoliticaCorreoValidador.canonica(d.config()), d.hashNueva(), d.hashNueva());
            auditoria.registrarAtomico(org, null, "CORREO_POLITICA_RESINCRONIZACION_SOLICITADA", ENTIDAD, d.politicaId(), "DESPLIEGUE:" + nuevo);
            n++;
        }
        return n;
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
        if (d.hashNueva().equals(d.hashAnterior())) { // re-aplicacion (resincronizar): no cambia el estado de la politica, que puede tener un borrador mas nuevo
            auditoria.registrarAtomico(org, null, estado.equals("CONFIRMADO") ? "CORREO_POLITICA_RESINCRONIZADA" : "CORREO_POLITICA_RESINCRONIZACION_FALLIDA", ENTIDAD, d.politicaId(), "DESPLIEGUE:" + d.id());
            return respuesta(repo.despliegueDeFuente(org, ctx.fuenteId(), despliegueId).orElseThrow());
        }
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
                p.accion(), p.activaDeseada(), p.estado(), p.version(), p.hash(), p.aplicadaConfirmadaAt(), p.versionVigente(), p.updatedAt(), sincronizacion(p));
    }

    static String sha256(String s) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(s.getBytes(StandardCharsets.UTF_8)));
        } catch (java.security.NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
