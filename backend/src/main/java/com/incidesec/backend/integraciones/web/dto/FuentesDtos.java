package com.incidesec.backend.integraciones.web.dto;

import java.time.Instant;
import java.util.UUID;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import tools.jackson.databind.JsonNode;

/** DTO de fuentes de integracion. La referencia al secreto NO se devuelve: solo si existe. */
public final class FuentesDtos {

    private FuentesDtos() {
    }

    public record CrearFuenteRequest(
            @NotBlank @Size(max = 15) String tipo,
            @NotBlank @Size(max = 100) String clave,
            @NotBlank @Size(max = 160) String nombre,
            @NotBlank @Size(max = 10) String modo,
            @Size(max = 500) String endpointPublico,
            JsonNode configuracion,
            @Size(max = 250) String referenciaSecreto,
            Integer intervaloSegundos) {
    }

    /** tipo y clave no cambian despues de crear la fuente (identidad estable para la deduplicacion). */
    public record ActualizarFuenteRequest(
            @NotBlank @Size(max = 160) String nombre,
            @NotBlank @Size(max = 10) String modo,
            @Size(max = 500) String endpointPublico,
            @NotNull JsonNode configuracion,
            @Size(max = 250) String referenciaSecreto,
            Integer intervaloSegundos) {
    }

    /**
     * Ajustes de la consulta automatica de una fuente WAZUH PULL (sin tocar credenciales, confirmacion ni cursor): intervalo 30..86400 s e incidentes
     * automaticos por alta sospecha; severidadMinima (0..100) opcional. El responsable del incidente automatico es quien activa la opcion.
     */
    public record AjustesSondeoRequest(@NotNull Integer intervaloSegundos, @NotNull Boolean incidentesAutomaticos, @jakarta.validation.constraints.Min(0) @jakarta.validation.constraints.Max(100) Integer severidadMinima) {
    }

    /**
     * ultimoSondeoAt / ultimoSondeoOk: ultimo intento de consulta a Wazuh (manual o automatico) y si termino bien; null si nunca se consulto.
     * credencialIndexerRegistrada (solo WAZUH; null en otros tipos): hay una credencial de servicio del Indexer cifrada y activa (V7); distinta de la referencia externa del operador.
     */
    public record FuenteResponse(UUID id, String tipo, String clave, String nombre, String modo, String endpointPublico,
            JsonNode configuracion, boolean tieneReferenciaSecreto, boolean activa, Integer intervaloSegundos,
            Instant creadaAt, Instant updatedAt, Instant ultimoSondeoAt, Boolean ultimoSondeoOk, Boolean credencialIndexerRegistrada) {
    }

    /** Resultado de un sondeo PULL de Wazuh: conteos, si quedan paginas y el estado de la sincronizacion de agentes. Sin cursores ni datos. */
    public record SondeoResponse(int paginas, int recibidas, int registradas, int duplicadas, int rechazadas, boolean hayMas, String agentes,
            int agentesActualizados, int recuperadas) {
    }

    /** Registro o rotacion de una credencial de servicio (V7). El secreto nunca se devuelve ni aparece en toString. */
    public record CredencialSalienteRequest(@NotBlank @Size(max = 10) String proposito, @NotBlank @Size(max = 128) String usuario,
            @NotBlank @Size(max = 1024) String secreto, @NotBlank @Size(max = 200) String passwordActual) {
        @Override
        public String toString() {
            return "CredencialSalienteRequest[proposito=" + proposito + ", usuario=" + usuario + ", secreto=***, passwordActual=***]";
        }
    }

    public record ReautenticacionRequest(@NotBlank @Size(max = 200) String passwordActual) {
        @Override
        public String toString() {
            return "ReautenticacionRequest[***]";
        }
    }

    /** Capacidades del servidor: si el cliente PULL de Wazuh esta habilitado (INCIDESEC_WAZUH_PULL_HABILITADO). */
    public record CapacidadesResponse(boolean wazuhPullHabilitado) {
    }
}
