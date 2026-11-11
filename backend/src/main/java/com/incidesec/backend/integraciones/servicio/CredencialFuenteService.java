package com.incidesec.backend.integraciones.servicio;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.incidesec.backend.integraciones.repositorio.CredencialFuenteRepositorio;
import com.incidesec.backend.integraciones.repositorio.CredencialFuenteRepositorio.Fila;
import com.incidesec.backend.integraciones.repositorio.FuenteRepositorio;
import com.incidesec.backend.integraciones.web.dto.CredencialesDtos.CredencialCreada;
import com.incidesec.backend.integraciones.web.dto.CredencialesDtos.CredencialResponse;
import com.incidesec.backend.seguridad.seguridad.UsuarioAutenticado;
import com.incidesec.backend.seguridad.servicio.AuditoriaService;
import com.incidesec.backend.seguridad.servicio.PoliticaAutenticacionService;
import com.incidesec.backend.seguridad.web.ApiException;

/**
 * Administracion de las claves de API de los colectores (D-C2-01). La organizacion sale siempre del principal; una fuente o credencial
 * ajena es 404. Crear, rotar y revocar exigen reautenticacion y se auditan (sin secretos: solo ids y el identificador publico).
 * La clave completa se devuelve UNA sola vez; en la base solo queda su huella SHA-256. Maximo {@value #MAX_VIGENTES} credenciales
 * vigentes por fuente (la segunda existe para la rotacion con solapamiento). Solo fuentes en modo PUSH tienen credencial de entrada:
 * una fuente PULL (p. ej. Wazuh) es IncideSec quien llama, no el colector.
 */
@Service
public class CredencialFuenteService {

    public static final int MAX_VIGENTES = 2;
    private static final String ENTIDAD = "credencial_fuente";
    private static final String AVISO = "Guarde esta clave ahora: no se volvera a mostrar y IncideSec solo conserva su huella.";

    private final CredencialFuenteRepositorio repo;
    private final FuenteRepositorio fuentes;
    private final AuditoriaService auditoria;
    private final PoliticaAutenticacionService politicas;
    private final Clock reloj;

    @Autowired
    public CredencialFuenteService(CredencialFuenteRepositorio repo, FuenteRepositorio fuentes, AuditoriaService auditoria,
            PoliticaAutenticacionService politicas) {
        this(repo, fuentes, auditoria, politicas, Clock.systemUTC());
    }

    CredencialFuenteService(CredencialFuenteRepositorio repo, FuenteRepositorio fuentes, AuditoriaService auditoria,
            PoliticaAutenticacionService politicas, Clock reloj) {
        this.repo = repo;
        this.fuentes = fuentes;
        this.auditoria = auditoria;
        this.politicas = politicas;
        this.reloj = reloj;
    }

    @Transactional(readOnly = true)
    public List<CredencialResponse> listar(UsuarioAutenticado actor, UUID fuenteId) {
        UUID org = actor.organizacionId();
        fuentes.porId(org, fuenteId).orElseThrow(() -> ApiException.noEncontrado("Fuente"));
        Instant ahora = reloj.instant();
        return repo.listar(org, fuenteId).stream().map(f -> aRespuesta(f, ahora)).toList();
    }

    @Transactional
    public CredencialCreada crear(UsuarioAutenticado actor, UUID fuenteId, String passwordActual, Integer expiraEnDias) {
        politicas.reautenticar(actor, passwordActual, "CREAR_CREDENCIAL_FUENTE");
        UUID org = actor.organizacionId();
        exigirFuentePush(org, fuenteId);
        if (repo.contarVigentes(org, fuenteId) >= MAX_VIGENTES) throw limite();
        CredencialCreada c = emitir(org, fuenteId, actor.usuarioId(), expiraEnDias);
        auditoria.registrarDetalle(org, actor.usuarioId(), "CREDENCIAL_FUENTE_CREADA", ENTIDAD, c.id(),
                Map.of("fuenteId", fuenteId.toString(), "identificadorPublico", c.identificadorPublico(), "expiraAt", String.valueOf(c.expiraAt())));
        return c;
    }

    /** Emite una clave nueva y deja la anterior valida solo durante el solapamiento (0 = se revoca de inmediato). */
    @Transactional
    public CredencialCreada rotar(UsuarioAutenticado actor, UUID fuenteId, UUID credencialId, String passwordActual, Integer solapamientoHoras,
            Integer expiraEnDias) {
        politicas.reautenticar(actor, passwordActual, "ROTAR_CREDENCIAL_FUENTE");
        UUID org = actor.organizacionId();
        exigirFuentePush(org, fuenteId);
        Fila anterior = repo.bloquear(org, fuenteId, credencialId).orElseThrow(() -> ApiException.noEncontrado("Credencial"));
        Instant ahora = reloj.instant();
        if (!vigente(anterior, ahora)) throw new ApiException(HttpStatus.CONFLICT, "ESTADO_INVALIDO", "Solo se rota una credencial vigente.");
        if (repo.contarVigentes(org, fuenteId) >= MAX_VIGENTES) throw limite();
        int horas = solapamientoHoras == null ? 24 : solapamientoHoras;
        CredencialCreada nueva = emitir(org, fuenteId, actor.usuarioId(), expiraEnDias);
        if (horas == 0) repo.revocar(org, anterior.id(), actor.usuarioId());
        else repo.acotarExpiracion(org, anterior.id(), ahora.plus(Duration.ofHours(horas)));
        auditoria.registrarDetalle(org, actor.usuarioId(), "CREDENCIAL_FUENTE_ROTADA", ENTIDAD, nueva.id(),
                Map.of("fuenteId", fuenteId.toString(), "anterior", anterior.id().toString(), "solapamientoHoras", String.valueOf(horas),
                        "identificadorPublico", nueva.identificadorPublico()));
        return nueva;
    }

    @Transactional
    public CredencialResponse revocar(UsuarioAutenticado actor, UUID fuenteId, UUID credencialId, String passwordActual) {
        politicas.reautenticar(actor, passwordActual, "REVOCAR_CREDENCIAL_FUENTE");
        UUID org = actor.organizacionId();
        fuentes.porId(org, fuenteId).orElseThrow(() -> ApiException.noEncontrado("Fuente"));
        Fila c = repo.bloquear(org, fuenteId, credencialId).orElseThrow(() -> ApiException.noEncontrado("Credencial"));
        if (!"ACTIVA".equals(c.estado())) throw new ApiException(HttpStatus.CONFLICT, "ESTADO_INVALIDO", "La credencial ya esta revocada.");
        repo.revocar(org, c.id(), actor.usuarioId());
        auditoria.registrarDetalle(org, actor.usuarioId(), "CREDENCIAL_FUENTE_REVOCADA", ENTIDAD, c.id(),
                Map.of("fuenteId", fuenteId.toString(), "identificadorPublico", c.identificadorPublico()));
        return repo.bloquear(org, fuenteId, credencialId).map(f -> aRespuesta(f, reloj.instant())).orElseThrow();
    }

    private CredencialCreada emitir(UUID org, UUID fuenteId, UUID usuario, Integer expiraEnDias) {
        Instant expira = expiraEnDias == null ? null : reloj.instant().plus(Duration.ofDays(expiraEnDias));
        ClaveApi.Generada k = ClaveApi.generar();
        UUID id = repo.insertar(org, fuenteId, k.identificadorPublico(), k.huella(), usuario, expira);
        return new CredencialCreada(id, fuenteId, k.identificadorPublico(), k.completa(), expira, AVISO);
    }

    private void exigirFuentePush(UUID org, UUID fuenteId) {
        var f = fuentes.bloquear(org, fuenteId).orElseThrow(() -> ApiException.noEncontrado("Fuente"));
        if (!"PUSH".equals(f.modo())) {
            throw new ApiException(HttpStatus.CONFLICT, "FUENTE_NO_PUSH", "Solo las fuentes en modo PUSH usan una clave de API de entrada.");
        }
    }

    private static ApiException limite() {
        return new ApiException(HttpStatus.CONFLICT, "LIMITE_CREDENCIALES", "La fuente ya tiene " + MAX_VIGENTES + " credenciales vigentes: revoque una antes de crear otra.");
    }

    private static boolean vigente(Fila f, Instant ahora) {
        return "ACTIVA".equals(f.estado()) && (f.expiraAt() == null || f.expiraAt().isAfter(ahora));
    }

    private static CredencialResponse aRespuesta(Fila f, Instant ahora) {
        return new CredencialResponse(f.id(), f.fuenteId(), f.identificadorPublico(), f.estado(), vigente(f, ahora), f.creadaAt(), f.creadaPor(),
                f.expiraAt(), f.revocadaAt(), f.revocadaPor(), f.ultimoUsoAt());
    }
}
