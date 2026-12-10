package com.incidesec.backend.riesgos.web.dto;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * Registro persistente de riesgos (V13: riesgos_registro, controles_riesgo, riesgo_incidente). La organizacion y el usuario salen de la sesion, nunca del cuerpo.
 * El valor (P x I) y el nivel los calcula el backend con la matriz del modelo vigente; el cliente solo envia probabilidad e impacto (1 a 5).
 */
public final class RegistroRiesgoDtos {

    private RegistroRiesgoDtos() {
    }

    public record CrearRequest(@NotBlank @Size(max = 200) String titulo, @NotBlank @Size(max = 2000) String amenaza, @NotBlank @Size(max = 2000) String vulnerabilidad,
            @NotBlank @Size(max = 2000) String consecuencia, @Min(1) @Max(5) int probabilidad, @Min(1) @Max(5) int impacto, @Size(max = 2000) String justificacion, UUID categoriaId, Boolean sugeridoPorNexo) {
    }

    // ---- S98: propuesta de Nexo, selectores e informe consolidado ----
    public record PropuestaNexoRequest(@jakarta.validation.constraints.NotNull UUID incidenteId, boolean autorizo, @Pattern(regexp = "es|en") String idioma) {
    }

    /** Redaccion de UN apartado del informe gerencial por Nexo (propuesta efimera). seccion: antecedentes, resumen, alcance, objetivos, conclusiones, recomendaciones, descripcion, analisis o solucion. */
    public record RedaccionNexoRequest(@jakarta.validation.constraints.NotNull @jakarta.validation.constraints.Size(min = 1, max = 12) List<UUID> incidenteIds, @jakarta.validation.constraints.NotBlank String seccion,
            boolean autorizo, @Pattern(regexp = "es|en") String idioma) {
    }

    public record RedaccionNexoResponse(String texto, String modelo, String aviso) {
    }

    public record ControlSugerido(String descripcion, String tipo) {
    }

    /** Sugerencia efimera de Nexo (no se guarda): la persona la revisa y la registra; el valor y el nivel los calcula el servidor. */
    public record PropuestaNexoResponse(String titulo, String amenaza, String vulnerabilidad, String consecuencia, int probabilidad, int impacto, String justificacion,
            List<ControlSugerido> controles, String modelo, String aviso) {
    }

    /** Sugerencia efimera de Nexo para la evaluacion de UN incidente. probabilidad/impacto nulos = Nexo no tiene evidencia suficiente; faltantes dice que reunir. No guarda nada ni calcula valor ni nivel. */
    public record EvaluacionNexoResponse(Integer probabilidad, Integer impacto, String justificacion, List<String> faltantes, String modelo, String aviso) {
    }

    /** Revision de la justificacion escrita por una persona. P e I vienen de la persona y Nexo no los cambia. */
    public record RevisionJustificacionRequest(@jakarta.validation.constraints.NotNull UUID incidenteId, @jakarta.validation.constraints.Min(1) @jakarta.validation.constraints.Max(5) int probabilidad,
            @jakarta.validation.constraints.Min(1) @jakarta.validation.constraints.Max(5) int impacto, @jakarta.validation.constraints.NotBlank @jakarta.validation.constraints.Size(max = 4000) String justificacion,
            boolean autorizo, @Pattern(regexp = "es|en") String idioma) {
    }

    /** veredicto: COHERENTE, INSUFICIENTE o CONTRADICTORIA. propuesta: redaccion alternativa opcional que la persona decide usar. */
    public record RevisionJustificacionResponse(String veredicto, List<String> faltantes, List<String> contradicciones, String propuesta, String modelo, String aviso) {
    }

    public record ResponsableResponse(UUID id, String nombre, String correo) {
    }

    public record EvidenciaResponse(UUID id, String nombre, String estado, Instant creadaAt, UUID incidenteId, String incidenteCodigo) {
    }

    public record IncidenteResumen(UUID id, String codigo, String titulo, String estado) {
    }

    public record ControlInforme(ControlResponse control, String responsable, String verificadoPorNombre, String evidencia) {
    }

    public record EventoHistorial(Instant at, String accion, String actor, String detalle) {
    }

    /** Informe consolidado: incidentes, valoracion inherente/residual/objetivo, controles con responsable y evidencia, aprobacion e historial. */
    public record InformeResponse(RiesgoResponse riesgo, String creadoPorNombre, String aprobadoPorNombre, List<IncidenteResumen> incidentes, List<ControlInforme> controles,
            List<EvidenciaResponse> evidencias, List<EventoHistorial> historial, Instant generadoAt) {
    }

    /** Probabilidad e impacto para el riesgo RESIDUAL u OBJETIVO. */
    public record ValorRequest(@Min(1) @Max(5) int probabilidad, @Min(1) @Max(5) int impacto) {
    }

    public record MotivoRequest(@Size(max = 500) String motivo) {
    }

    public record ControlRequest(@NotBlank @Size(max = 1000) String descripcion, @NotBlank @Pattern(regexp = "PREVENTIVO|DETECTIVO|CORRECTIVO") String tipo, UUID responsableId,
            LocalDate fechaObjetivo) {
    }

    public record ControlEstadoRequest(@NotBlank @Pattern(regexp = "RECOMENDADO|PLANIFICADO|EN_CURSO|IMPLEMENTADO|VERIFICADO|RECHAZADO") String estado, UUID responsableId,
            LocalDate fechaObjetivo, UUID evidenciaId) {
    }

    /** probabilidad, impacto, valor y nivel de una valoracion (inherente, residual u objetivo); null si no existe. */
    public record Valor(int probabilidad, int impacto, int valor, String nivel) {
    }

    public record ControlResponse(UUID id, String codigo, String descripcion, String tipo, String estado, UUID responsableId, LocalDate fechaObjetivo, Instant implementadoAt,
            Instant verificadoAt, UUID verificadoPor, UUID evidenciaId, String origen, Instant creadoAt) {
    }

    public record RiesgoResponse(UUID id, String codigo, String titulo, String amenaza, String vulnerabilidad, String consecuencia, UUID categoriaId, UUID modeloRiesgoId,
            Valor inherente, Valor residual, Valor objetivo, String origen, String estado, String justificacion, Instant creadoAt, UUID creadoPor, Instant aprobadoAt, UUID aprobadoPor,
            int controles, int controlesVerificados) {
    }

    public record DetalleResponse(RiesgoResponse riesgo, List<ControlResponse> controles, List<UUID> incidentes) {
    }
}
