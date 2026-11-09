package com.incidesec.backend.seguridad.servicio;

import java.time.Duration;
import java.time.Instant;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.incidesec.backend.seguridad.config.SeguridadProperties;
import com.incidesec.backend.seguridad.entidad.Sesion;
import com.incidesec.backend.seguridad.repositorio.SesionRepository;

/**
 * Expiracion de sesiones. Inactividad = ventana DESLIZANTE sobre sesiones.expira_at (sin columna nueva):
 * cada uso empuja expira_at a ahora+inactividad sin superar nunca el techo absoluto (creada_at + ttl).
 * Precision: la renovacion se hace cuando queda menos de la mitad de la ventana (maximo ~2 escrituras por ventana),
 * asi una sesion sin uso deja de valer entre 50% y 100% de la ventana configurada.
 */
@Service
public class SesionService {

    private final SesionRepository sesiones;
    private final Duration inactividad;
    private final Duration retencion;
    private final Duration ttl;

    public SesionService(SesionRepository sesiones, SeguridadProperties props) {
        this.sesiones = sesiones;
        this.inactividad = Duration.ofSeconds(props.sesion().inactividadSegundos());
        this.retencion = Duration.ofDays(props.sesion().retencionDias());
        this.ttl = Duration.ofMinutes(props.sesion().ttlMinutos());
    }

    /** Techo absoluto de una sesion creada en `creada`: nunca se supera, ni siquiera con actividad continua. */
    public Instant techoAbsoluto(Instant creada) {
        return creada.plus(ttl);
    }

    public long ttlSegundos() {
        return ttl.toSeconds();
    }

    /** Token nuevo de una sesion existente y segundos de vida restantes hasta el techo absoluto (para Max-Age). */
    public record TokenRotado(String token, long maxAgeSegundos) {
    }

    /**
     * Rota el identificador de la MISMA sesion tras un evento sensible: valor aleatorio nuevo y UPDATE atomico de token_hash;
     * el valor anterior deja de servir en cuanto confirma la sentencia. Vacio si la sesion ya no esta activa.
     */
    @Transactional
    public java.util.Optional<TokenRotado> rotar(UUID sesionId, UUID organizacionId, Instant ahora) {
        Sesion s = sesiones.findById(sesionId).filter(x -> x.getOrganizacionId().equals(organizacionId) && x.estaActiva(ahora)).orElse(null);
        if (s == null) return java.util.Optional.empty();
        String nuevo = TokenService.generar();
        if (sesiones.rotar(sesionId, organizacionId, s.getTokenHash(), TokenService.hash(nuevo)) == 0) return java.util.Optional.empty();
        long vida = Math.max(0, Duration.between(ahora, techoAbsoluto(s.getCreadaAt())).toSeconds());
        return java.util.Optional.of(new TokenRotado(nuevo, vida));
    }

    /** Expiracion de una sesion recien creada: ahora + inactividad, sin pasar del techo absoluto. */
    public Instant expiracionInicial(Instant ahora, Instant techoAbsoluto) {
        Instant porInactividad = ahora.plus(inactividad);
        return porInactividad.isBefore(techoAbsoluto) ? porInactividad : techoAbsoluto;
    }

    /** Empuja la expiracion si ya paso la mitad de la ventana. Nunca supera el techo ni reactiva una sesion revocada. */
    @Transactional
    public void renovarSiHaceFalta(Sesion s, UUID organizacionId, Instant techoAbsoluto, Instant ahora) {
        if (Duration.between(ahora, s.getExpiraAt()).compareTo(inactividad.dividedBy(2)) >= 0) return;
        Instant nueva = expiracionInicial(ahora, techoAbsoluto);
        if (nueva.isAfter(s.getExpiraAt())) {
            sesiones.extender(s.getId(), organizacionId, nueva);
        }
    }

    @Transactional
    public int revocar(UUID sesionId, UUID organizacionId, Instant ahora) {
        return sesiones.revocar(sesionId, organizacionId, ahora);
    }

    @Transactional
    public int revocarTodas(UUID usuarioId, UUID organizacionId, Instant ahora) {
        return sesiones.revocarTodasDe(usuarioId, organizacionId, ahora);
    }

    @Transactional
    public int revocarOtras(UUID usuarioId, UUID organizacionId, UUID sesionActual, Instant ahora) {
        return sesiones.revocarOtrasDe(usuarioId, organizacionId, sesionActual, ahora);
    }

    /**
     * Elimina SOLO sesiones ya vencidas o revocadas hace mas que la retencion. La auditoria
     * (eventos_auditoria) no se toca: conserva la trazabilidad de cada sesion.
     */
    @Transactional
    public int limpiarVencidas(Instant ahora) {
        return sesiones.eliminarVencidasAntesDe(ahora.minus(retencion));
    }
}
