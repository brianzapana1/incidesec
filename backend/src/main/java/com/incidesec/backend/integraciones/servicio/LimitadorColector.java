package com.incidesec.backend.integraciones.servicio;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * Limite de peticiones de colectores en ventana fija de un minuto, con reserva atomica. Dos cupos independientes:
 * (1) por credencial valida (peticiones por minuto) y (2) por IP de origen para intentos FALLIDOS de autenticacion.
 * Limitaciones documentadas: el estado vive en la memoria de UNA instancia (se pierde al reiniciar y no se comparte entre
 * instancias; con N instancias el limite efectivo es N veces mayor) y la IP es la del socket (detras de un proxy hay que
 * configurar la cabecera de reenvio de confianza, no implementado). El tamano del mapa esta acotado.
 */
@Component
public class LimitadorColector {

    private record Ventana(int usados, Instant inicio) {
    }

    private static final Duration VENTANA = Duration.ofMinutes(1);
    private static final int MAX_CLAVES = 20_000;

    private final Map<String, Ventana> ventanas = new ConcurrentHashMap<>();
    private final Clock reloj;
    private final int maxPorCredencial;
    private final int maxFallosPorIp;

    @Autowired
    public LimitadorColector(@Value("${incidesec.colector.max-peticiones-minuto:120}") int maxPorCredencial,
            @Value("${incidesec.colector.max-fallos-ip-minuto:20}") int maxFallosPorIp) {
        this(maxPorCredencial, maxFallosPorIp, Clock.systemUTC());
    }

    public LimitadorColector(int maxPorCredencial, int maxFallosPorIp, Clock reloj) {
        this.maxPorCredencial = maxPorCredencial;
        this.maxFallosPorIp = maxFallosPorIp;
        this.reloj = reloj;
    }

    /** Cupo de una credencial valida. Devuelve 0 si se concede o los segundos de espera. */
    public long reservarCredencial(String credencialId) {
        return reservar("c:" + credencialId, maxPorCredencial, true);
    }

    /** Consume un fallo de autenticacion de esa IP; devuelve 0 si aun hay cupo. */
    public long registrarFalloIp(String ip) {
        return reservar("i:" + ip, maxFallosPorIp, false);
    }

    /** True si la IP ya agoto sus fallos (no consume cupo). */
    public long esperaPorIp(String ip) {
        Ventana v = ventanas.get("i:" + ip);
        Instant ahora = reloj.instant();
        if (v == null || !v.inicio().plus(VENTANA).isAfter(ahora) || v.usados() < maxFallosPorIp) return 0;
        return Math.max(1, Duration.between(ahora, v.inicio().plus(VENTANA)).toSeconds());
    }

    /** Un solo evento de auditoria por credencial y minuto para intentos fallidos con una credencial conocida. */
    public boolean permiteAuditarFallo(String credencialId) {
        return reservar("a:" + credencialId, 1, true) == 0;
    }

    private long reservar(String clave, int maximo, boolean cerrarSiLleno) {
        Instant ahora = reloj.instant();
        if (ventanas.size() >= MAX_CLAVES && !ventanas.containsKey(clave)) {
            ventanas.entrySet().removeIf(e -> !e.getValue().inicio().plus(VENTANA).isAfter(ahora));
            if (ventanas.size() >= MAX_CLAVES) return cerrarSiLleno ? 60 : 0; // lleno de ventanas vigentes: credenciales y auditoria fallan cerrado (429); el cupo por IP no bloquea a nadie
        }
        long[] espera = new long[1];
        ventanas.compute(clave, (k, v) -> {
            if (v == null || !v.inicio().plus(VENTANA).isAfter(ahora)) return new Ventana(1, ahora);
            if (v.usados() >= maximo) {
                espera[0] = Math.max(1, Duration.between(ahora, v.inicio().plus(VENTANA)).toSeconds());
                return v;
            }
            return new Ventana(v.usados() + 1, v.inicio());
        });
        return espera[0];
    }
}
