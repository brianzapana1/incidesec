package com.incidesec.backend.ia.servicio;

/**
 * Fallo de una de las dos IA al evaluar un correo (F8). {@code motivo} es el codigo que usa el motor: IA_NO_DISPONIBLE (error, tiempo agotado,
 * servicio apagado u ocupado) o SALIDA_INVALIDA (respuesta fuera de esquema). El mensaje nunca lleva texto del correo.
 */
public class ErrorEvaluacionIa extends RuntimeException {

    public static final String NO_DISPONIBLE = "IA_NO_DISPONIBLE";
    public static final String SALIDA_INVALIDA = "SALIDA_INVALIDA";
    /** El modelo o el servicio de IA atiende otras consultas (p. ej. el asistente): se espera sin gastar intentos (acotado por EvaluacionCorreoProgramado). */
    public static final String OCUPADA = "IA_OCUPADA";

    private final String motivo;

    public ErrorEvaluacionIa(String motivo) {
        super(motivo);
        this.motivo = motivo;
    }

    public String motivo() {
        return motivo;
    }
}
