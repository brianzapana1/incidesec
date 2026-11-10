package com.incidesec.backend.seguridad.servicio;

import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.incidesec.backend.seguridad.config.SeguridadProperties;
import com.incidesec.backend.seguridad.entidad.Organizacion;
import com.incidesec.backend.seguridad.entidad.Usuario;
import com.incidesec.backend.seguridad.mfa.MfaService;
import com.incidesec.backend.seguridad.repositorio.OrganizacionRepository;
import com.incidesec.backend.seguridad.repositorio.UsuarioRepository;
import com.incidesec.backend.seguridad.seguridad.UsuarioAutenticado;
import com.incidesec.backend.seguridad.servicio.LimitadorLogin.Cupo;
import com.incidesec.backend.seguridad.web.ApiException;
import com.incidesec.backend.seguridad.web.dto.Dtos.LoginRequest;
import com.incidesec.backend.seguridad.web.dto.Dtos.PerfilResponse;

@Service
public class AuthService {

    private static final Logger log = LoggerFactory.getLogger(AuthService.class);

    private final OrganizacionRepository organizaciones;
    private final UsuarioRepository usuarios;
    private final SesionService sesiones;
    private final PasswordEncoder encoder;
    private final EmisorSesion emisor;
    private final AuditoriaService auditoria;
    private final LimitadorLogin limitador;
    private final MfaService mfa;
    private final SeguridadProperties.Login limites;
    private final PoliticaAutenticacionService politicas;
    /** Hash valido de una clave aleatoria: iguala el tiempo de respuesta cuando el usuario no existe. */
    private final String hashFicticio;

    public AuthService(OrganizacionRepository organizaciones, UsuarioRepository usuarios, SesionService sesiones,
            PasswordEncoder encoder, EmisorSesion emisor, AuditoriaService auditoria, LimitadorLogin limitador,
            MfaService mfa, SeguridadProperties props, PoliticaAutenticacionService politicas) {
        this.politicas = politicas;
        this.organizaciones = organizaciones;
        this.usuarios = usuarios;
        this.sesiones = sesiones;
        this.encoder = encoder;
        this.emisor = emisor;
        this.auditoria = auditoria;
        this.limitador = limitador;
        this.mfa = mfa;
        this.limites = props.login();
        this.hashFicticio = encoder.encode(UUID.randomUUID().toString());
    }

    /** Sin @Transactional a proposito: el camino de fallo no debe depender de una transaccion que pueda revertirse. */
    public ResultadoLogin login(LoginRequest req, String ip) {
        boolean porDominio = req.dominio() != null && !req.dominio().isBlank();
        String correo = req.correo().trim().toLowerCase(Locale.ROOT);

        Organizacion org = (porDominio
                ? organizaciones.buscarPorDominio(req.dominio().trim().toLowerCase(Locale.ROOT))
                : organizaciones.findByIdAndDeletedAtIsNull(req.organizacionId())).orElse(null);

        // Los contadores usan la organizacion RESUELTA: entrar por dominio o por UUID comparte el mismo contador.
        String orgClave = org != null ? "org:" + org.getId()
                : "x:" + (porDominio ? req.dominio().trim().toLowerCase(Locale.ROOT) : req.organizacionId());
        String claveIpOrg = "i:" + TokenService.hash(ip + "|" + orgClave);
        String claveCuentaIp = "ci:" + TokenService.hash(orgClave + "|" + correo + "|" + ip);
        String claveCuenta = "c:" + TokenService.hash(orgClave + "|" + correo);

        // Tres cupos reservados de forma atomica ANTES del costoso BCrypt (sin carreras entre peticiones concurrentes):
        //  - IP + organizacion: una IP no puede bloquear a otras organizaciones ni a otros origenes.
        //  - cuenta + IP: 5 fallos desde un origen no impiden entrar a la persona desde otro origen.
        //  - cuenta global: tope contra ataques distribuidos desde muchas IP.
        // Un intento bloqueado no consume cupo; un login correcto devuelve los cupos.
        long espera = limitador.reservarTodos(List.of(
                new Cupo(claveIpOrg, limites.maxIntentosIp()),
                new Cupo(claveCuentaIp, limites.maxIntentosCuenta()),
                new Cupo(claveCuenta, limites.maxIntentosCuentaGlobal())));
        if (espera > 0) {
            throw new ApiException(HttpStatus.TOO_MANY_REQUESTS, "DEMASIADOS_INTENTOS",
                    "Demasiados intentos. Intente de nuevo mas tarde.", espera);
        }

        Usuario usuario = org == null ? null : usuarios.buscarPorCorreo(org.getId(), correo).orElse(null);

        // Siempre se hace una comparacion BCrypt, exista o no el usuario.
        boolean claveOk;
        try {
            claveOk = encoder.matches(req.password(), usuario != null ? usuario.getPasswordHash() : hashFicticio);
        } catch (IllegalArgumentException e) {
            claveOk = false;
        }

        String motivo = null;
        if (org == null || !org.estaVigente()) motivo = "ORG_NO_DISPONIBLE";
        else if (usuario == null) motivo = "USUARIO_INEXISTENTE";
        else if (!claveOk) motivo = "CLAVE_INCORRECTA";
        else if (!usuario.estaVigente()) motivo = "USUARIO_INACTIVO";

        if (motivo != null) {
            auditarFallo(org, usuario, motivo);
            throw ApiException.credencialesInvalidas();
        }

        limitador.reiniciar(claveCuentaIp);
        limitador.reiniciar(claveCuenta);
        limitador.liberar(claveIpOrg);
        // Con un factor usable NO se emite sesion: solo un desafio. Si la politica exige MFA y no hay factor, la sesion que se
        // emite queda restringida a inscribirlo (la autoridad la decide SesionAutenticador en cada peticion).
        return mfa.iniciarLogin(org, usuario).map(ResultadoLogin::sinSesion).orElseGet(() -> emisor.emitir(org, usuario));
    }

    /**
     * Evita que un ataque masivo llene eventos_auditoria (append-only, no purgable) sin perder trazabilidad:
     * hasta maxAuditoriaFallos filas LOGIN_FALLIDO por organizacion y ventana; despues se escribe UN evento de
     * resumen por ventana y el resto solo queda en el contador del limitador.
     */
    private void auditarFallo(Organizacion org, Usuario usuario, String motivo) {
        if (org == null) {
            // organizacion_id es NOT NULL en eventos_auditoria: sin organizacion solo cabe un log tecnico minimo.
            log.warn("LOGIN_FALLIDO sin organizacion resoluble correlacion={}", UUID.randomUUID());
            return;
        }
        UUID actor = usuario == null ? null : usuario.getId();
        if (limitador.reservar("aud:" + org.getId(), limites.maxAuditoriaFallos()) == 0) {
            auditoria.registrar(org.getId(), actor, "LOGIN_FALLIDO", "usuario", actor, motivo);
        } else if (limitador.reservar("audres:" + org.getId(), 1) == 0) {
            auditoria.registrar(org.getId(), null, "LOGIN_FALLIDO_LIMITADO", "organizacion", org.getId(), "LIMITE_AUDITORIA_ALCANZADO");
        }
    }

    /** Primero se REVOCA (transaccion propia y definitiva); la auditoria va despues y su fallo no revierte el logout. */
    public void logout(UsuarioAutenticado p) {
        sesiones.revocar(p.sesionId(), p.organizacionId(), Instant.now());
        auditoria.registrar(p.organizacionId(), p.usuarioId(), "LOGOUT", "sesion", p.sesionId(), null);
    }

    @Transactional(readOnly = true)
    public PerfilResponse perfil(UsuarioAutenticado p, List<String> permisos) {
        String nombreOrg = organizaciones.findByIdAndDeletedAtIsNull(p.organizacionId()).map(Organizacion::getNombre).orElse("");
        var usuario = usuarios.findByIdAndOrganizacionIdAndDeletedAtIsNull(p.usuarioId(), p.organizacionId());
        var estado = usuario.map(u -> politicas.estadoPassword(u, Instant.now()))
                .orElse(new PoliticaAutenticacionService.EstadoPassword(false, null));
        boolean mfaPendiente = !estado.cambioRequerido() && usuario.map(mfa::inscripcionRequerida).orElse(false);
        return new PerfilResponse(p.usuarioId(), p.organizacionId(), nombreOrg, p.correo(), p.nombre(),
                usuarios.rolesDe(p.organizacionId(), p.usuarioId()), permisos, estado.cambioRequerido(), estado.venceEn(), mfaPendiente,
                usuarios.contarInicios(p.organizacionId(), p.usuarioId()) <= 1); // primer acceso: la sesion actual es el unico LOGIN_EXITOSO
    }
}
