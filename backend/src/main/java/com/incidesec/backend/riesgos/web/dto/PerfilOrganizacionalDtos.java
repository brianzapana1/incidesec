package com.incidesec.backend.riesgos.web.dto;

import java.time.Instant;

import com.incidesec.backend.riesgos.web.dto.PerfilDtos.PerfilRequest;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * Contrato del cuestionario organizacional PERSISTENTE y privado (V12). El estado y el historico solo llevan metadatos: jamas respuestas ni textos libres.
 * Las respuestas solo las devuelven {@code /borrador} y {@code /vigente} a administradores autorizados de la propia organizacion, con {@code Cache-Control: no-store}.
 */
public final class PerfilOrganizacionalDtos {

    private PerfilOrganizacionalDtos() {
    }

    /** acepto debe ser true y versionConsentimiento debe ser la vigente: se registra quien acepto, cuando y que version leyo. */
    public record IniciarRequest(boolean acepto, @NotBlank @Size(max = 40) String versionConsentimiento) {
    }

    /** Estado SIN respuestas. disponible=false: la base aun no tiene la tabla (V12 sin aplicar) y no se exige el cuestionario. */
    public record EstadoResponse(boolean disponible, boolean exigido, boolean finalizado, Integer versionVigente, String versionBancoVigente, Instant finalizadoAt, boolean hayBorrador,
            Integer versionBorrador, String versionBancoActual, boolean bancoDesactualizado, String versionConsentimientoActual) {
    }

    public record MetaResponse(int versionPerfil, String versionBanco, String estado, String versionConsentimiento, Instant consentimientoAt, Instant creadoAt, Instant actualizadoAt,
            Instant finalizadoAt, Instant reemplazadoAt, boolean conContenido) {
    }

    /** Solo para administradores autorizados de la propia organizacion. */
    public record ContenidoResponse(MetaResponse meta, PerfilRequest respuestas) {
    }
}
