package com.incidesec.backend.seguridad.mfa;

import java.time.Duration;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

/**
 * Persistencia del desafio sobre el esquema V36. Las operaciones de estado son ATOMICAS (una sentencia condicional) para que
 * peticiones concurrentes no puedan reutilizar un codigo ni superar el maximo de intentos.
 */
public interface DesafioRepositorio {

    void crear(Desafio d);

    Optional<Desafio> buscar(UUID id);

    /** Invalida los desafios vivos del usuario con esa finalidad (un desafio nuevo anula los anteriores). */
    void invalidarPendientes(UUID organizacionId, UUID usuarioId, String finalidad, Instant ahora);

    /** Invalida todos los desafios vivos del usuario (revocacion o restablecimiento de factores). */
    void invalidarTodos(UUID organizacionId, UUID usuarioId, Instant ahora);

    void invalidar(UUID id, Instant ahora);

    /**
     * Cuenta un intento SOLO si el desafio sigue vivo (no consumido, no invalidado, no vencido) y quedan intentos.
     * @return intentos acumulados tras contar, o -1 si no se pudo contar.
     */
    int registrarIntento(UUID id, Instant ahora);

    /** Marca el desafio como usado. true solo para UNA llamada, aunque haya concurrencia. */
    boolean consumir(UUID id, Instant ahora);

    /**
     * Sustituye el codigo si: sigue sin usar ni invalidar, no vencio, quedan reenvios y el ultimo envio es anterior a
     * {@code enviadoAntesDe}. Como V36 no guarda enviado_at, el ultimo envio es expira_at - vigencia, y la condicion es
     * {@code expira_at <= enviadoAntesDe + vigencia}. Los intentos NO se reinician y un desafio vencido no se revive.
     */
    boolean reemplazarCodigo(UUID id, String nuevoHash, Instant nuevaExpiracion, Instant ahora, Instant enviadoAntesDe,
            Duration vigencia);
}
