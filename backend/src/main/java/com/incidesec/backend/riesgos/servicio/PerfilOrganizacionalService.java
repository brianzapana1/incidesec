package com.incidesec.backend.riesgos.servicio;

import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.incidesec.backend.integraciones.servicio.CifradoCredenciales;
import com.incidesec.backend.riesgos.perfil.BancoPerfil;
import com.incidesec.backend.riesgos.repositorio.PerfilOrganizacionalRepositorio;
import com.incidesec.backend.riesgos.repositorio.PerfilOrganizacionalRepositorio.Meta;
import com.incidesec.backend.riesgos.web.dto.PerfilDtos.PerfilRequest;
import com.incidesec.backend.riesgos.web.dto.PerfilOrganizacionalDtos.ContenidoResponse;
import com.incidesec.backend.riesgos.web.dto.PerfilOrganizacionalDtos.EstadoResponse;
import com.incidesec.backend.riesgos.web.dto.PerfilOrganizacionalDtos.MetaResponse;
import com.incidesec.backend.seguridad.seguridad.UsuarioAutenticado;
import com.incidesec.backend.seguridad.repositorio.UsuarioRepository;
import com.incidesec.backend.seguridad.servicio.AuditoriaService;
import com.incidesec.backend.seguridad.web.ApiException;

import tools.jackson.core.JacksonException;
import tools.jackson.databind.json.JsonMapper;

/**
 * Cuestionario organizacional PERSISTENTE y PRIVADO (V12). Reglas que este servicio impone (el controlador solo exige el permiso):
 * <ul>
 *   <li>La organizacion sale SIEMPRE de la sesion ({@link UsuarioAutenticado}); ningun metodo recibe una organizacion del cliente. El SUPERADMIN de la plataforma no
 *       tiene organizacion ni este permiso: no hay ruta, permiso ni mecanismo para que lea respuestas.</li>
 *   <li>Respuestas, recorrido exacto (ids de variante) y textos libres se guardan JUNTOS cifrados con AES-256-GCM de {@link CifradoCredenciales} (la clave maestra de
 *       credenciales ya existente; sin criptografia propia ni clave junto a los datos), ligados por AAD a organizacion, fila y version. Sin clave disponible se responde
 *       503 y NO se guarda nada en claro.</li>
 *   <li>La auditoria registra accion, version y banco; jamas respuestas ni textos libres.</li>
 *   <li>Consentimiento informado versionado antes de empezar. Un borrador (EN_CURSO) se guarda y reanuda; al finalizar el perfil anterior pasa a REEMPLAZADO y se conserva.</li>
 *   <li>{@link #exigirFinalizado} es la precondicion de las evaluaciones de riesgo: un borrador o una explicacion de Nexo no equivalen a un perfil finalizado.</li>
 * </ul>
 */
@Service
public class PerfilOrganizacionalService {

    /** Version del aviso de consentimiento que se muestra antes de empezar; cambiar el texto obliga a subir esta version. */
    public static final String VERSION_CONSENTIMIENTO = "consentimiento-perfil-v1";
    static final String PROPOSITO = "PERFIL_RIESGO";
    private static final JsonMapper JSON = JsonMapper.builder().build();

    private final PerfilOrganizacionalRepositorio repo;
    private final PerfilRiesgoService banco;
    private final CifradoCredenciales cifrado;
    private final AuditoriaService auditoria;
    private final UsuarioRepository usuarios;
    private final boolean exigir;

    public PerfilOrganizacionalService(PerfilOrganizacionalRepositorio repo, PerfilRiesgoService banco, CifradoCredenciales cifrado, AuditoriaService auditoria,
            UsuarioRepository usuarios, @Value("${incidesec.riesgos.perfil-organizacional.exigir:true}") boolean exigir) {
        this.repo = repo;
        this.banco = banco;
        this.cifrado = cifrado;
        this.auditoria = auditoria;
        this.usuarios = usuarios;
        this.exigir = exigir;
    }

    private static ApiException conflicto(String codigo, String mensaje) {
        return new ApiException(HttpStatus.CONFLICT, codigo, mensaje);
    }

    /**
     * Las respuestas son del ADMINISTRADOR de la organizacion: ORGANIZACION_CONFIGURAR puede otorgarse a roles personalizados, por eso el servicio exige ademas el rol ADMIN vigente
     * de la organizacion de la sesion (consultado en BD en cada llamada, no copiado de la sesion).
     */
    private void exigirAdministrador(UsuarioAutenticado actor) {
        if (usuarios.rolesDe(actor.organizacionId(), actor.usuarioId()).stream().noneMatch("ADMIN"::equalsIgnoreCase)) {
            throw new ApiException(HttpStatus.FORBIDDEN, "SOLO_ADMINISTRADOR", "Solo el administrador de la organizacion puede acceder al cuestionario organizacional.");
        }
    }

    private void exigirDisponible() {
        if (!repo.existeTabla()) {
            throw new ApiException(HttpStatus.SERVICE_UNAVAILABLE, "PERFIL_NO_DISPONIBLE", "El cuestionario organizacional aun no esta habilitado en esta base de datos.");
        }
        if (!cifrado.disponible()) {
            throw new ApiException(HttpStatus.SERVICE_UNAVAILABLE, "CIFRADO_NO_DISPONIBLE", "No hay clave de cifrado configurada: no se guarda ninguna respuesta.");
        }
    }

    // ------------------------------------------------------------------------------------------------------------------------ estado (sin respuestas)

    /** Estado y precondicion de la organizacion de la sesion. No revela ninguna respuesta. */
    @Transactional(readOnly = true)
    public EstadoResponse estado(UsuarioAutenticado actor) {
        if (!repo.existeTabla()) {
            return new EstadoResponse(false, false, false, null, null, null, false, null, BancoPerfil.VERSION, false, VERSION_CONSENTIMIENTO);
        }
        UUID org = actor.organizacionId();
        Optional<Meta> v = repo.vigente(org);
        Optional<Meta> b = repo.borrador(org, false);
        return new EstadoResponse(true, exigir, v.isPresent(), v.map(Meta::versionPerfil).orElse(null), v.map(Meta::versionBanco).orElse(null), v.map(Meta::finalizadoAt).orElse(null),
                b.isPresent(), b.map(Meta::versionPerfil).orElse(null), BancoPerfil.VERSION, v.map(m -> !BancoPerfil.VERSION.equals(m.versionBanco())).orElse(false), VERSION_CONSENTIMIENTO);
    }

    /**
     * Precondicion de las evaluaciones de riesgo. Entra en vigor cuando la tabla existe (V12 aplicada) y {@code exigir} no se apago expresamente: sin tabla no se puede
     * completar el cuestionario y bloquear dejaria la funcion sin salida. Con tabla, sin perfil FINALIZADO -> 409 (comprobado aqui, no solo en la interfaz).
     */
    @Transactional(readOnly = true)
    public void exigirFinalizado(UUID organizacionId) {
        if (!exigir) {
            return;
        }
        if (!repo.existeTabla()) { // una instalacion operativa sin la tabla del cuestionario NO omite el requisito en silencio
            throw new ApiException(HttpStatus.SERVICE_UNAVAILABLE, "PERFIL_ORGANIZACIONAL_NO_DISPONIBLE", "El cuestionario organizacional no esta disponible en esta base de datos; no se pueden registrar valoraciones.");
        }
        if (repo.vigente(organizacionId).isEmpty()) {
            throw conflicto("PERFIL_ORGANIZACIONAL_REQUERIDO", "Complete el cuestionario organizacional para habilitar la evaluacion de riesgos.");
        }
    }

    /** Version del perfil vigente de la organizacion (para que una evaluacion identifique el contexto usado), o null si no hay. */
    @Transactional(readOnly = true)
    public Integer versionVigente(UUID organizacionId) {
        return repo.existeTabla() ? repo.vigente(organizacionId).map(Meta::versionPerfil).orElse(null) : null;
    }

    // ------------------------------------------------------------------------------------------------------------------------ ciclo de vida

    /**
     * Empieza o reanuda. Si ya hay un borrador se devuelve tal cual (la persona retoma lo que tenia). Si no, exige el consentimiento VIGENTE y crea la version
     * siguiente: asi se «vuelve a realizar» el cuestionario sin tocar el perfil finalizado hasta que el nuevo se finalice.
     */
    @Transactional
    public MetaResponse iniciar(UsuarioAutenticado actor, boolean acepto, String versionConsentimiento) {
        exigirAdministrador(actor);
        exigirDisponible();
        UUID org = actor.organizacionId();
        Optional<Meta> existente = repo.borrador(org, true);
        if (existente.isPresent()) {
            return meta(existente.get());
        }
        if (!acepto || !VERSION_CONSENTIMIENTO.equals(versionConsentimiento)) {
            throw conflicto("CONSENTIMIENTO_REQUERIDO", "Para empezar debe aceptar el aviso de consentimiento vigente.");
        }
        try {
            int version = repo.siguienteVersion(org);
            UUID id = repo.crearBorrador(org, version, BancoPerfil.VERSION, VERSION_CONSENTIMIENTO, actor.usuarioId());
            auditoria.registrarDetalle(org, actor.usuarioId(), "PERFIL_RIESGO_INICIADO", "perfil_riesgo", id,
                    Map.of("version", Integer.toString(version), "banco", BancoPerfil.VERSION, "consentimiento", VERSION_CONSENTIMIENTO));
            return meta(repo.borrador(org, false).orElseThrow());
        } catch (DuplicateKeyException e) { // otra sesion de la misma organizacion creo el borrador a la vez: se reanuda ese
            return meta(repo.borrador(org, false).orElseThrow(() -> conflicto("PERFIL_EN_CONFLICTO", "Reintente: el cuestionario cambio mientras se iniciaba.")));
        }
    }

    /** Guarda el borrador. Valida cada respuesta contra el banco (codigos, variantes, textos), sin exigir que este completo. */
    @Transactional
    public MetaResponse guardarBorrador(UsuarioAutenticado actor, PerfilRequest req) {
        exigirAdministrador(actor);
        exigirDisponible();
        UUID org = actor.organizacionId();
        Meta b = repo.borrador(org, true).orElseThrow(() -> conflicto("SIN_BORRADOR", "No hay un cuestionario en curso: inicielo primero."));
        banco.recorrido(req); // lanza si alguna respuesta no pertenece al banco
        var c = cifrarContenido(org, b, req);
        if (repo.guardarBorrador(org, b.id(), c.datos(), c.version(), BancoPerfil.VERSION, actor.usuarioId()) != 1) {
            throw conflicto("PERFIL_EN_CONFLICTO", "El borrador cambio de estado: recargue.");
        }
        auditoria.registrarDetalle(org, actor.usuarioId(), "PERFIL_RIESGO_BORRADOR_GUARDADO", "perfil_riesgo", b.id(),
                Map.of("version", Integer.toString(b.versionPerfil()), "banco", BancoPerfil.VERSION));
        return meta(repo.borrador(org, false).orElseThrow());
    }

    /**
     * Finaliza: exige el recorrido COMPLETO (PERFIL_INCOMPLETO si falta algo). En una sola transaccion el perfil vigente pasa a REEMPLAZADO (se conserva) y el borrador a
     * FINALIZADO. Una explicacion de Nexo no finaliza nada.
     */
    @Transactional
    public MetaResponse finalizar(UsuarioAutenticado actor, PerfilRequest req) {
        exigirAdministrador(actor);
        exigirDisponible();
        UUID org = actor.organizacionId();
        Meta b = repo.borrador(org, true).orElseThrow(() -> conflicto("SIN_BORRADOR", "No hay un cuestionario en curso: inicielo primero."));
        banco.resumen(req); // PERFIL_INCOMPLETO si el recorrido no esta completo o tiene respuestas por rehacer
        var c = cifrarContenido(org, b, req);
        int reemplazados = repo.reemplazarVigente(org);
        if (repo.finalizar(org, b.id(), c.datos(), c.version(), BancoPerfil.VERSION, actor.usuarioId()) != 1) {
            throw conflicto("PERFIL_EN_CONFLICTO", "El borrador cambio de estado: recargue.");
        }
        auditoria.registrarDetalle(org, actor.usuarioId(), "PERFIL_RIESGO_FINALIZADO", "perfil_riesgo", b.id(),
                Map.of("version", Integer.toString(b.versionPerfil()), "banco", BancoPerfil.VERSION, "reemplazados", Integer.toString(reemplazados)));
        return meta(repo.vigente(org).orElseThrow());
    }

    // ------------------------------------------------------------------------------------------------------------------------ lectura de respuestas

    @Transactional
    public ContenidoResponse leerBorrador(UsuarioAutenticado actor) {
        exigirAdministrador(actor);
        exigirDisponible();
        return leer(actor, repo.borrador(actor.organizacionId(), false), "borrador");
    }

    @Transactional
    public ContenidoResponse leerVigente(UsuarioAutenticado actor) {
        exigirAdministrador(actor);
        exigirDisponible();
        return leer(actor, repo.vigente(actor.organizacionId()), "vigente");
    }

    /** Descifra las respuestas de la organizacion de la sesion y deja constancia de la consulta (quien, cuando, version): nunca el contenido. */
    private ContenidoResponse leer(UsuarioAutenticado actor, Optional<Meta> fila, String cual) {
        UUID org = actor.organizacionId();
        Meta m = fila.orElseThrow(() -> ApiException.noEncontrado("Perfil " + cual));
        PerfilRequest respuestas = null;
        var contenido = repo.contenido(org, m.id());
        if (contenido.isPresent()) {
            try {
                byte[] claro = cifrado.descifrar(org, m.id(), PROPOSITO, Integer.toString(m.versionPerfil()), contenido.get().cifrado(), contenido.get().claveVersion());
                respuestas = JSON.readValue(claro, PerfilRequest.class);
            } catch (CifradoCredenciales.Ilegible | JacksonException e) {
                throw conflicto("PERFIL_ILEGIBLE", "No se pudo descifrar este cuestionario con la clave disponible.");
            }
        }
        auditoria.registrarDetalle(org, actor.usuarioId(), "PERFIL_RIESGO_CONSULTADO", "perfil_riesgo", m.id(), Map.of("version", Integer.toString(m.versionPerfil()), "estado", m.estado()));
        return new ContenidoResponse(meta(m), respuestas);
    }

    /**
     * S98: contexto textual del perfil VIGENTE para la propuesta de Nexo sobre un riesgo: solo enunciados y opciones elegidas del banco (sin textos libres Q05/Q19/Q20),
     * igual que la explicacion del perfil. Vacio si no hay perfil vigente o no se puede descifrar. No sale a la persona ni se audita como consulta de contenido.
     */
    @Transactional(readOnly = true)
    public Optional<String> contextoVigente(UUID org) {
        if (!repo.existeTabla()) return Optional.empty();
        var fila = repo.vigente(org);
        if (fila.isEmpty()) return Optional.empty();
        Meta m = fila.get();
        var contenido = repo.contenido(org, m.id());
        if (contenido.isEmpty()) return Optional.empty();
        try {
            byte[] claro = cifrado.descifrar(org, m.id(), PROPOSITO, Integer.toString(m.versionPerfil()), contenido.get().cifrado(), contenido.get().claveVersion());
            PerfilRequest respuestas = JSON.readValue(claro, PerfilRequest.class);
            var resumen = banco.resumen(respuestas);
            return Optional.of(PerfilNexoService.contexto(resumen.dimensiones().stream().map(d -> new com.incidesec.backend.riesgos.perfil.ResumenPerfil.Dimension(d.dimension(), d.evaluable(), d.declarado())).toList(),
                    PerfilRiesgoService.convertir(respuestas), resumen.orientaciones()));
        } catch (CifradoCredenciales.Ilegible | JacksonException | ApiException e) {
            return Optional.empty();
        }
    }

    /** Historico (vigente, borrador y reemplazados) SOLO con metadatos. */
    @Transactional(readOnly = true)
    public java.util.List<MetaResponse> historial(UsuarioAutenticado actor) {
        exigirAdministrador(actor);
        if (!repo.existeTabla()) {
            return java.util.List.of();
        }
        return repo.historial(actor.organizacionId()).stream().map(PerfilOrganizacionalService::meta).toList();
    }

    // ------------------------------------------------------------------------------------------------------------------------ interno

    private CifradoCredenciales.Cifrado cifrarContenido(UUID org, Meta fila, PerfilRequest req) {
        try {
            return cifrado.cifrar(org, fila.id(), PROPOSITO, Integer.toString(fila.versionPerfil()), JSON.writeValueAsBytes(req));
        } catch (JacksonException e) {
            throw new ApiException(HttpStatus.INTERNAL_SERVER_ERROR, "ERROR_INTERNO", "No se pudo preparar el cuestionario para guardarlo.");
        }
    }

    private static MetaResponse meta(Meta m) {
        return new MetaResponse(m.versionPerfil(), m.versionBanco(), m.estado(), m.versionConsentimiento(), m.consentimientoAt(), m.creadoAt(), m.actualizadoAt(), m.finalizadoAt(),
                m.reemplazadoAt(), m.conContenido());
    }
}
