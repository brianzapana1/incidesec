package com.incidesec.backend.seguridad.servicio;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;

import org.springframework.stereotype.Component;

import com.incidesec.backend.seguridad.config.SeguridadProperties;

/**
 * Limite de intentos por clave en ventana fija. Cada intento reserva su cupo de forma atomica antes de comprobar la
 * clave, asi ninguna cantidad de peticiones concurrentes supera el maximo.
 *
 * Limitaciones de despliegue (documentadas, no ocultas):
 *  - El estado vive en la memoria de UNA instancia: se pierde al reiniciar y NO se comparte entre instancias
 *    (con N instancias el limite efectivo es N veces mayor). Para varias instancias hace falta un almacen compartido
 *    (BD/Redis); no se implementa aqui por no existir esa infraestructura.
 *  - Tope de memoria: maxClaves. Al llenarse se purgan ventanas vencidas y, si sigue lleno, se descarta la de MENOS
 *    intentos (nunca una ya cercana al bloqueo), de modo que inundar con claves nuevas no borra los contadores utiles.
 */
@Component
public class LimitadorLogin {

    /** Una clave y su maximo de intentos por ventana. */
    public record Cupo(String clave, int maximo) {
    }

    private record Ventana(int intentos, Instant inicio) {
    }

    private final Map<String, Ventana> ventanas = new ConcurrentHashMap<>();
    private final Duration duracion;
    private final int maxClaves;

    public LimitadorLogin(SeguridadProperties props) {
        this.duracion = Duration.ofMinutes(props.login().ventanaMinutos());
        this.maxClaves = props.login().maxClaves();
    }

    /**
     * Reserva atomicamente un intento. Devuelve 0 si se concede (el cupo queda consumido) o los segundos de espera
     * si la clave ya alcanzo el maximo (no consume cupo).
     */
    public long reservar(String clave, int maximo) {
        Instant ahora = Instant.now();
        if (ventanas.size() >= maxClaves && !ventanas.containsKey(clave)) {
            hacerHueco(ahora);
        }
        AtomicLong espera = new AtomicLong();
        ventanas.compute(clave, (k, v) -> {
            if (v == null || !v.inicio().plus(duracion).isAfter(ahora)) {
                return new Ventana(1, ahora);
            }
            if (v.intentos() >= maximo) {
                espera.set(Math.max(1, Duration.between(ahora, v.inicio().plus(duracion)).toSeconds()));
                return v;
            }
            return new Ventana(v.intentos() + 1, v.inicio());
        });
        return espera.get();
    }

    /**
     * Reserva todos los cupos o ninguno: si alguno esta agotado, devuelve lo ya reservado y la espera de ese.
     * Un intento bloqueado no consume cupo en ninguna clave.
     */
    public long reservarTodos(List<Cupo> cupos) {
        List<String> reservadas = new ArrayList<>();
        for (Cupo c : cupos) {
            long espera = reservar(c.clave(), c.maximo());
            if (espera > 0) {
                reservadas.forEach(this::liberar);
                return espera;
            }
            reservadas.add(c.clave());
        }
        return 0;
    }

    /** Devuelve un cupo reservado (login correcto): nunca baja de cero. */
    public void liberar(String clave) {
        ventanas.computeIfPresent(clave, (k, v) -> v.intentos() <= 1 ? null : new Ventana(v.intentos() - 1, v.inicio()));
    }

    public void reiniciar(String clave) {
        ventanas.remove(clave);
    }

    int tamano() {
        return ventanas.size();
    }

    private void hacerHueco(Instant ahora) {
        ventanas.entrySet().removeIf(e -> !e.getValue().inicio().plus(duracion).isAfter(ahora));
        if (ventanas.size() >= maxClaves) {
            ventanas.entrySet().stream()
                    .min(Comparator.<Map.Entry<String, Ventana>>comparingInt(e -> e.getValue().intentos())
                            .thenComparing(e -> e.getValue().inicio()))
                    .ifPresent(e -> ventanas.remove(e.getKey()));
        }
    }
}
