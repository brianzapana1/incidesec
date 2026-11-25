package com.incidesec.smtp.recepcion;

import java.io.IOException;
import java.io.OutputStream;

/**
 * Punto donde un mensaje validado se confía (o no) a un almacenamiento durable.
 * Desde F2 el contenido se escribe por <em>streaming</em> mientras se lee DATA, sin guardarlo entero en memoria:
 * la sesión pide un {@link Borrador} antes del {@code 354}, escribe en {@link Borrador#salida()} y, si el mensaje es
 * válido, llama a {@link Borrador#confirmar}. Solo una {@link Respuesta} que empieza por {@code 250} indica aceptación.
 */
@FunctionalInterface
public interface Aceptacion {

    /**
     * @param linea  respuesta SMTP completa al final de DATA (sin CR LF)
     * @param idCola identificador del mensaje aceptado; {@code null} si no se aceptó
     */
    record Respuesta(String linea, String idCola) {
    }

    /** No hay sitio para un mensaje más (cuota de la cola o espacio libre mínimo): la sesión responde {@code 452}. */
    final class SinEspacio extends IOException {
        private static final long serialVersionUID = 1L;

        public SinEspacio(String motivo) {
            super(motivo);
        }
    }

    /** Mensaje en recepción. Cerrarlo sin confirmarlo, o tras un fallo, lo descarta por completo. */
    interface Borrador extends AutoCloseable {

        /** Destino del contenido ya sin dot-stuffing, con CR LF en cada línea. */
        OutputStream salida();

        /**
         * Hace durable el mensaje y devuelve la respuesta final. Solo se llama si el contenido no tuvo defectos.
         *
         * @param octetos tamaño del contenido escrito
         * @param sha256  huella calculada mientras se escribía
         * @throws IOException si no se pudo garantizar la durabilidad; la sesión responde {@code 451}
         */
        Respuesta confirmar(long octetos, String sha256) throws IOException;

        /** Descarta lo no confirmado. No lanza excepciones y se puede llamar varias veces. */
        @Override
        void close();
    }

    /**
     * Reserva espacio y abre un borrador para una transacción.
     *
     * @param sobre     remitente y destinatarios aceptados
     * @param sesion    identificador interno de la conexión ({@code c<n>})
     * @param ipCliente dirección del cliente
     * @throws SinEspacio  si la cola está llena
     * @throws IOException ante cualquier otro fallo; la sesión responde {@code 451}
     */
    Borrador abrir(Sobre sobre, String sesion, String ipCliente) throws IOException;

    /** Respuesta de F1 sin cola durable: el mensaje validado se descarta. */
    String RESPUESTA_F1 = "451 4.3.0 Message validated but not stored: no durable queue in F1, try again later";

    /** Comportamiento F1, conservado si no se configura {@code --directorio-cola}: descarta el contenido y responde 451. */
    Aceptacion SIN_PERSISTENCIA_F1 = (sobre, sesion, ip) -> new Borrador() {
        @Override
        public OutputStream salida() {
            return OutputStream.nullOutputStream();
        }

        @Override
        public Respuesta confirmar(long octetos, String sha256) {
            return new Respuesta(RESPUESTA_F1, null);
        }

        @Override
        public void close() {
        }
    };
}
