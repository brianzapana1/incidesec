package com.incidesec.backend.seguridad.servicio;

import java.time.DateTimeException;
import java.time.Instant;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import com.incidesec.backend.organizaciones.repositorio.ConfiguracionOrganizacionRepository;
import com.incidesec.backend.seguridad.config.SeguridadProperties;
import com.incidesec.backend.seguridad.entidad.PoliticaAutenticacion;
import com.incidesec.backend.seguridad.entidad.Usuario;
import com.incidesec.backend.seguridad.mfa.FactorMfa;
import com.incidesec.backend.seguridad.mfa.FactorMfaRepositorio;
import com.incidesec.backend.seguridad.mfa.MfaDisponibilidad;
import com.incidesec.backend.seguridad.repositorio.OrganizacionRepository;
import com.incidesec.backend.seguridad.repositorio.PoliticaAutenticacionRepository;
import com.incidesec.backend.seguridad.repositorio.UsuarioRepository;
import com.incidesec.backend.seguridad.seguridad.UsuarioAutenticado;
import com.incidesec.backend.seguridad.web.ApiException;
import com.incidesec.backend.seguridad.web.dto.Dtos.ActualizarPoliticaRequest;
import com.incidesec.backend.seguridad.web.dto.Dtos.MetodosMfaDisponibles;
import com.incidesec.backend.seguridad.web.dto.Dtos.PoliticaAutenticacionResponse;

/**
 * Politica de autenticacion de la organizacion del ACTOR (la organizacion sale siempre del principal). Sin fila en BD
 * rige la politica por defecto virtual, que no bloquea a nadie. Los controles minimos (12 caracteres, 72 bytes,
 * contrasenas triviales) no dependen de esta politica y no se pueden desactivar.
 */
@Service
public class PoliticaAutenticacionService {

    static final ZoneId ZONA_POR_DEFECTO = ZoneId.of("America/La_Paz");

    /** Estado de la contrasena de un usuario: cambioRequerido = cambio obligatorio o vencida; venceEn = null si no rota. */
    public record EstadoPassword(boolean cambioRequerido, Instant venceEn) {
    }

    private final PoliticaAutenticacionRepository politicas;
    private final ConfiguracionOrganizacionRepository configuraciones;
    private final UsuarioRepository usuarios;
    private final OrganizacionRepository organizaciones;
    private final PasswordEncoder encoder;
    private final AuditoriaService auditoria;
    private final LimitadorLogin limitador;
    private final int maxIntentosReautenticacion;
    private final TransactionTemplate tx;
    /** UNICA fuente de disponibilidad de metodos de segundo factor (la misma que usa MfaService). */
    private final MfaDisponibilidad disponibilidad;
    private final FactorMfaRepositorio factores;

    public PoliticaAutenticacionService(PoliticaAutenticacionRepository politicas, ConfiguracionOrganizacionRepository configuraciones,
            UsuarioRepository usuarios, OrganizacionRepository organizaciones, PasswordEncoder encoder, AuditoriaService auditoria,
            LimitadorLogin limitador, SeguridadProperties props, PlatformTransactionManager tm, MfaDisponibilidad disponibilidad,
            FactorMfaRepositorio factores) {
        this.factores = factores;
        this.politicas = politicas;
        this.configuraciones = configuraciones;
        this.usuarios = usuarios;
        this.organizaciones = organizaciones;
        this.encoder = encoder;
        this.auditoria = auditoria;
        this.limitador = limitador;
        this.maxIntentosReautenticacion = props.login().maxIntentosCuenta();
        this.tx = new TransactionTemplate(tm);
        this.disponibilidad = disponibilidad;
    }

    /** Politica vigente de la organizacion (la por defecto virtual si no hay fila). No inserta nada. */
    public PoliticaAutenticacion efectiva(UUID organizacionId) {
        return politicas.findById(organizacionId).orElseGet(() -> PoliticaAutenticacion.porDefecto(organizacionId));
    }

    @Transactional(readOnly = true)
    public PoliticaAutenticacionResponse obtener(UsuarioAutenticado actor) {
        UUID org = actor.organizacionId();
        Optional<PoliticaAutenticacion> fila = politicas.findById(org);
        return respuesta(org, fila.orElseGet(() -> PoliticaAutenticacion.porDefecto(org)), fila.isPresent());
    }

    /**
     * Reemplazo de la politica. La reautenticacion va ANTES de la transaccion: su fallo se audita en una transaccion
     * propia sin competir con el bloqueo de la organizacion.
     */
    public PoliticaAutenticacionResponse actualizar(UsuarioAutenticado actor, ActualizarPoliticaRequest req) {
        reautenticar(actor, req.passwordActual(), "POLITICA_AUTENTICACION");
        return tx.execute(s -> aplicar(actor, req));
    }

    /** Reautenticacion reciente por contrasena para operaciones sensibles (403, nunca 401; limitada por usuario). */
    public void reautenticar(UsuarioAutenticado actor, String password, String contexto) {
        String clave = "reauth:" + actor.usuarioId();
        long espera = limitador.reservar(clave, maxIntentosReautenticacion);
        if (espera > 0) {
            throw new ApiException(HttpStatus.TOO_MANY_REQUESTS, "DEMASIADOS_INTENTOS", "Demasiados intentos. Intente de nuevo mas tarde.", espera);
        }
        boolean ok;
        try {
            ok = usuarios.findByIdAndOrganizacionIdAndDeletedAtIsNull(actor.usuarioId(), actor.organizacionId())
                    .filter(Usuario::estaVigente).map(u -> encoder.matches(password, u.getPasswordHash())).orElse(false);
        } catch (IllegalArgumentException e) {
            ok = false;
        }
        if (!ok) {
            auditoria.registrar(actor.organizacionId(), actor.usuarioId(), "REAUTENTICACION_FALLIDA", "usuario", actor.usuarioId(),
                    contexto);
            // 403 y nunca 401: un 401 haria cerrar la sesion al frontend por una clave mal escrita.
            throw new ApiException(HttpStatus.FORBIDDEN, "REAUTENTICACION_REQUERIDA", "Confirme su contrasena actual para continuar.");
        }
        limitador.reiniciar(clave);
    }

    private PoliticaAutenticacionResponse aplicar(UsuarioAutenticado actor, ActualizarPoliticaRequest req) {
        UUID org = actor.organizacionId();
        organizaciones.bloquear(org);
        validarLimites(req);
        validarMfa(req);
        Optional<PoliticaAutenticacion> fila = politicas.findById(org);
        boolean nueva = fila.isEmpty();
        PoliticaAutenticacion p = fila.orElseGet(() -> new PoliticaAutenticacion(org));
        // No se retira un metodo mientras existan factores ACTIVO de ese tipo en la organizacion (el mensaje no lista usuarios).
        if ((p.isTotpPermitido() && !req.totpPermitido() && factores.contarActivosPorTipo(org, FactorMfa.TOTP) > 0)
                || (p.isCorreoOtpPermitido() && !req.correoOtpPermitido() && factores.contarActivosPorTipo(org, FactorMfa.CORREO) > 0)) {
            throw new ApiException(HttpStatus.CONFLICT, "METODO_MFA_EN_USO",
                    "No se puede retirar un metodo de segundo factor que la organizacion tiene en uso.");
        }
        Instant ahora = Instant.now();

        List<String> agregados = new ArrayList<>();
        List<String> retirados = new ArrayList<>();
        if (nueva) {
            agregados.add("personalizada:true");
            retirados.add("personalizada:false");
        }
        // La transicion false -> true fija la fecha de activacion; si ya estaba activa NO cambia; al apagar se borra.
        Instant activada = !req.rotacionHabilitada() ? null : p.isRotacionHabilitada() ? p.getRotacionActivadaAt() : ahora;
        diff("rotacionHabilitada", p.isRotacionHabilitada(), req.rotacionHabilitada(), agregados, retirados);
        diff("rotacionIntervaloValor", p.getRotacionIntervaloValor(), req.rotacionIntervaloValor(), agregados, retirados);
        diff("rotacionIntervaloUnidad", p.getRotacionIntervaloUnidad(), req.rotacionIntervaloUnidad(), agregados, retirados);
        diff("longitudMinima", p.getLongitudMinima(), req.longitudMinima(), agregados, retirados);
        diff("exigirMayusculas", p.isExigirMayusculas(), req.exigirMayusculas(), agregados, retirados);
        diff("exigirMinusculas", p.isExigirMinusculas(), req.exigirMinusculas(), agregados, retirados);
        diff("exigirNumeros", p.isExigirNumeros(), req.exigirNumeros(), agregados, retirados);
        diff("exigirSimbolos", p.isExigirSimbolos(), req.exigirSimbolos(), agregados, retirados);
        diff("bloquearReutilizacion", p.isBloquearReutilizacion(), req.bloquearReutilizacion(), agregados, retirados);
        diff("historialCantidad", p.getHistorialCantidad(), req.historialCantidad(), agregados, retirados);
        diff("mfaObligatorio", p.isMfaObligatorio(), req.mfaObligatorio(), agregados, retirados);
        diff("totpPermitido", p.isTotpPermitido(), req.totpPermitido(), agregados, retirados);
        diff("correoOtpPermitido", p.isCorreoOtpPermitido(), req.correoOtpPermitido(), agregados, retirados);
        if (agregados.isEmpty()) {
            return respuesta(org, p, true); // sin cambios: ni escritura ni auditoria
        }

        p.setRotacionHabilitada(req.rotacionHabilitada());
        p.setRotacionActivadaAt(activada);
        p.setRotacionIntervaloValor(req.rotacionIntervaloValor());
        p.setRotacionIntervaloUnidad(req.rotacionIntervaloUnidad());
        p.setLongitudMinima(req.longitudMinima());
        p.setExigirMayusculas(req.exigirMayusculas());
        p.setExigirMinusculas(req.exigirMinusculas());
        p.setExigirNumeros(req.exigirNumeros());
        p.setExigirSimbolos(req.exigirSimbolos());
        p.setBloquearReutilizacion(req.bloquearReutilizacion());
        p.setHistorialCantidad(req.historialCantidad());
        p.setMfaObligatorio(req.mfaObligatorio());
        p.setTotpPermitido(req.totpPermitido());
        p.setCorreoOtpPermitido(req.correoOtpPermitido());
        p.setActualizadaPor(actor.usuarioId());
        p.setUpdatedAt(ahora);
        p = politicas.saveAndFlush(p);
        auditoria.registrarCambio(org, actor.usuarioId(), "POLITICA_AUTENTICACION_ACTUALIZADA", "politica_autenticacion", org,
                "politica", agregados, retirados);
        return respuesta(org, p, true);
    }

    /**
     * Limites aprobados (M3). Rotacion activa: entre 7 dias y 3 anios segun la unidad (DIAS 7..1095, MESES 1..36, ANIOS 1..3);
     * por debajo de 30 dias exige confirmacion reforzada (confirmarRotacionCorta=true). El minimo de longitud (15) lo impone el DTO.
     */
    private void validarLimites(ActualizarPoliticaRequest req) {
        if (!req.rotacionHabilitada()) return;
        int v = req.rotacionIntervaloValor();
        int max = switch (req.rotacionIntervaloUnidad()) { case "DIAS" -> 1095; case "MESES" -> 36; default -> 3; };
        int min = "DIAS".equals(req.rotacionIntervaloUnidad()) ? 7 : 1;
        if (v < min || v > max) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "ROTACION_FUERA_DE_LIMITES",
                    "El intervalo de renovacion debe estar entre 7 dias y 3 anios.");
        }
        if ("DIAS".equals(req.rotacionIntervaloUnidad()) && v < 30 && !Boolean.TRUE.equals(req.confirmarRotacionCorta())) {
            throw new ApiException(HttpStatus.CONFLICT, "CONFIRMACION_REQUERIDA",
                    "Un intervalo menor de 30 dias exige confirmacion reforzada.");
        }
    }

    /** MFA obligatorio exige un metodo operativo; un metodo solo se permite si esta disponible en el despliegue. */
    private void validarMfa(ActualizarPoliticaRequest req) {
        if (req.mfaObligatorio() && !disponibilidad.totp() && !disponibilidad.correo()) {
            throw new ApiException(HttpStatus.CONFLICT, "MFA_NO_DISPONIBLE", "El segundo factor aun no esta disponible en este despliegue.");
        }
        if ((req.totpPermitido() && !disponibilidad.totp()) || (req.correoOtpPermitido() && !disponibilidad.correo())) {
            throw new ApiException(HttpStatus.CONFLICT, "METODO_MFA_NO_DISPONIBLE", "El metodo de segundo factor indicado no esta disponible.");
        }
        if (req.mfaObligatorio() && !req.totpPermitido() && !req.correoOtpPermitido()) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "MFA_SIN_METODO", "Para exigir segundo factor permita al menos un metodo.");
        }
    }

    private static void diff(String campo, Object antes, Object despues, List<String> agregados, List<String> retirados) {
        if (!String.valueOf(antes).equals(String.valueOf(despues))) {
            retirados.add(campo + ":" + antes);
            agregados.add(campo + ":" + despues);
        }
    }

    /** Estado de la contrasena segun la politica VIGENTE ahora (se evalua por peticion: un token antiguo no elude el vencimiento). */
    public EstadoPassword estadoPassword(Usuario u, Instant ahora) {
        PoliticaAutenticacion p = efectiva(u.getOrganizacionId());
        Optional<Instant> venc = p.isRotacionHabilitada()
                ? PoliticaVencimiento.vencimiento(p, u.getPasswordCambiadaAt(), zonaDe(u.getOrganizacionId()))
                : Optional.empty();
        boolean vencida = venc.filter(v -> PoliticaVencimiento.vencida(v, ahora)).isPresent();
        return new EstadoPassword(u.isCambioPasswordObligatorio() || vencida, venc.orElse(null));
    }

    ZoneId zonaDe(UUID organizacionId) {
        try {
            return configuraciones.findById(organizacionId).map(c -> ZoneId.of(c.getZonaHoraria())).orElse(ZONA_POR_DEFECTO);
        } catch (DateTimeException e) {
            return ZONA_POR_DEFECTO;
        }
    }

    private PoliticaAutenticacionResponse respuesta(UUID org, PoliticaAutenticacion p, boolean personalizada) {
        return new PoliticaAutenticacionResponse(p.isRotacionHabilitada(), p.getRotacionIntervaloValor(), p.getRotacionIntervaloUnidad(),
                p.getRotacionActivadaAt(), p.getLongitudMinima(), p.isExigirMayusculas(), p.isExigirMinusculas(), p.isExigirNumeros(),
                p.isExigirSimbolos(), p.isBloquearReutilizacion(), p.getHistorialCantidad(), p.isMfaObligatorio(), p.isTotpPermitido(),
                p.isCorreoOtpPermitido(), personalizada, new MetodosMfaDisponibles(disponibilidad.totp(), disponibilidad.correo()),
                usuarios.contarActivos(org), usuarios.contarActivosSinFechaDeCambio(org), personalizada ? p.getUpdatedAt() : null);
    }
}
