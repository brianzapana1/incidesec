package com.incidesec.backend.seguridad.mfa;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

/**
 * Persistencia del desafio. Las operaciones de estado son ATOMICAS (una sentencia condicional) para que
 * peticiones concurrentes no puedan reutilizar un codigo ni superar el maximo de intentos.
 */
public interface DesafioRepositorio {

    /** Preferencia por organizacion: configuracion_organizacion.preferencias->>'mfa_correo' = 'true'. */
    boolean mfaHabilitado(UUID organizacionId);

    void crear(Desafio d);

    Optional<Desafio> buscar(UUID id);

    /** Invalida los desafios vivos del usuario (un desafio nuevo anula los anteriores). */
    void invalidarPendientes(UUID organizacionId, UUID usuarioId, Instant ahora);

    void invalidar(UUID id, Instant ahora);

    /**
     * Cuenta un intento SOLO si el desafio sigue vivo (no consumido, no invalidado, no vencido) y quedan intentos.
     * @return intentos acumulados tras contar, o -1 si no se pudo contar.
     */
    int registrarIntento(UUID id, Instant ahora);

    /** Marca el desafio como usado. true solo para UNA llamada, aunque haya concurrencia. */
    boolean consumir(UUID id, Instant ahora);

    /**
     * Sustituye el codigo si: sigue sin usar ni invalidar, quedan reenvios y el ultimo envio es anterior a
     * {@code enviadoAntesDe}. Los intentos NO se reinician (el tope de intentos vale para todo el desafio, reenvios incluidos) y un desafio vencido no se revive. true si se sustituyo.
     */
    boolean reemplazarCodigo(UUID id, String nuevoHash, Instant nuevaExpiracion, Instant ahora, int maxReenvios,
            Instant enviadoAntesDe);
}
