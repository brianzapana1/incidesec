package com.incidesec.backend.seguridad.web.dto;

import java.util.List;
import java.util.UUID;

import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/** DTO de la API. Nunca exponen entidades ni password_hash. */
public final class Dtos {

    /** PostgreSQL no admite U+0000 en texto: se rechaza con 400 en lugar de provocar un 500. */
    static final String SIN_NUL = "[^\u0000]*";

    private Dtos() {
    }

    /** Se identifica la organizacion por dominio o por UUID: exactamente uno. */
    public record LoginRequest(
            @Size(max = 255) @Pattern(regexp = SIN_NUL) String dominio,
            UUID organizacionId,
            @NotBlank @Size(max = 320) @Pattern(regexp = SIN_NUL) String correo,
            @NotBlank @Size(max = 128) @Pattern(regexp = SIN_NUL) String password) {

        @AssertTrue(message = "Indique dominio u organizacionId, exactamente uno")
        public boolean isIdentificadorUnico() {
            return (dominio != null && !dominio.isBlank()) ^ (organizacionId != null);
        }

        /** Nunca imprime la contrasena (logs, excepciones, depuracion). */
        @Override
        public String toString() {
            return "LoginRequest[dominio=" + dominio + ", organizacionId=" + organizacionId + ", correo=" + correo + ", password=***]";
        }
    }

    /** accessToken es null por defecto (la sesion viaja en una cookie HttpOnly). Con segundo factor pendiente: mfaRequerido=true y desafioId. */
    /** correoLocal: el codigo quedo en una captura SMTP local de laboratorio (Mailpit) y NO llegara a un buzon externo. */
    public record LoginResponse(String accessToken, String tokenType, long expiresIn, boolean mfaRequerido, UUID desafioId, String metodoMfa,
            boolean correoLocal) {
        /** token null = sesion solo por cookie HttpOnly (el valor por defecto); no nulo solo en modo laboratorio. */
        public static LoginResponse completo(String token, long expiresIn) {
            return new LoginResponse(token, token == null ? null : "Bearer", expiresIn, false, null, null, false);
        }

        public LoginResponse conToken(String token) {
            return new LoginResponse(token, "Bearer", expiresIn, mfaRequerido, desafioId, metodoMfa, correoLocal);
        }

        public static LoginResponse requiereMfa(UUID desafioId, String metodo) {
            return requiereMfa(desafioId, metodo, false);
        }

        public static LoginResponse requiereMfa(UUID desafioId, String metodo, boolean correoLocal) {
            return new LoginResponse(null, null, 0, true, desafioId, metodo, correoLocal);
        }

        @Override
        public String toString() {
            return "LoginResponse[accessToken=***, tokenType=" + tokenType + ", expiresIn=" + expiresIn + ", mfaRequerido=" + mfaRequerido + "]";
        }
    }

    /** Con la contrasena vencida o el cambio obligatorio: cambioPasswordRequerido=true y permisos=[]. passwordVenceEn es null si no rota. */
    public record PerfilResponse(UUID usuarioId, UUID organizacionId, String organizacion, String correo,
            String nombre, List<String> roles, List<String> permisos, boolean cambioPasswordRequerido,
            java.time.Instant passwordVenceEn, boolean mfaInscripcionRequerida, boolean primerAcceso) {
    }

    public record CambioPasswordRequest(
            @NotBlank @Size(max = 128) @Pattern(regexp = SIN_NUL) String passwordActual,
            @NotBlank @Size(max = 128) @Pattern(regexp = SIN_NUL) String passwordNueva) {

        @Override
        public String toString() {
            return "CambioPasswordRequest[passwordActual=***, passwordNueva=***]";
        }
    }

    /** Reemplazo completo de la politica de la organizacion del actor (nunca recibe organizacionId). */
    public record ActualizarPoliticaRequest(
            @NotNull Boolean rotacionHabilitada,
            @NotNull @jakarta.validation.constraints.Min(1) @jakarta.validation.constraints.Max(3650) Integer rotacionIntervaloValor,
            @NotNull @Pattern(regexp = "DIAS|MESES|ANIOS") String rotacionIntervaloUnidad,
            @NotNull @jakarta.validation.constraints.Min(15) @jakarta.validation.constraints.Max(128) Integer longitudMinima,
            @NotNull Boolean exigirMayusculas,
            @NotNull Boolean exigirMinusculas,
            @NotNull Boolean exigirNumeros,
            @NotNull Boolean exigirSimbolos,
            @NotNull Boolean bloquearReutilizacion,
            @NotNull @jakarta.validation.constraints.Min(1) @jakarta.validation.constraints.Max(10) Integer historialCantidad,
            @NotNull Boolean mfaObligatorio,
            @NotNull Boolean totpPermitido,
            @NotNull Boolean correoOtpPermitido,
            @NotBlank @Size(max = 128) @Pattern(regexp = SIN_NUL) String passwordActual,
            /** Confirmacion reforzada: obligatoria (true) si la rotacion queda activa con un intervalo menor de 30 dias. */
            Boolean confirmarRotacionCorta) {

        @Override
        public String toString() {
            return "ActualizarPoliticaRequest[passwordActual=***]";
        }
    }

    /** Reautenticacion reciente del operador en operaciones sensibles. */
    public record ReautenticacionRequest(@NotBlank @Size(max = 128) @Pattern(regexp = SIN_NUL) String passwordActual) {

        @Override
        public String toString() {
            return "ReautenticacionRequest[passwordActual=***]";
        }
    }

    public record MetodosMfaDisponibles(boolean totp, boolean correo) {
    }

    /** Codigo de segundo factor: 6 digitos (TOTP/correo) o codigo de recuperacion XXXXX-XXXXX (guion opcional). */
    static final String CODIGO_MFA = "\\d{6}|[A-Za-z2-7]{5}-?[A-Za-z2-7]{5}";

    /** Respuesta UNICA de la inscripcion TOTP: el secreto y la URI no se vuelven a mostrar. */
    public record InscripcionTotpResponse(UUID factorId, String secreto, String otpauthUri) {
        @Override
        public String toString() {
            return "InscripcionTotpResponse[factorId=" + factorId + ", secreto=***, otpauthUri=***]";
        }
    }

    public record ConfirmarTotpRequest(@NotNull UUID factorId, @NotBlank @Pattern(regexp = "\\d{6}") String codigo) {
        @Override
        public String toString() {
            return "ConfirmarTotpRequest[factorId=" + factorId + ", codigo=***]";
        }
    }

    /** Se entregan UNA sola vez; en BD solo queda su hash. */
    public record CodigosRecuperacionResponse(List<String> codigosRecuperacion) {
        @Override
        public String toString() {
            return "CodigosRecuperacionResponse[codigosRecuperacion=***]";
        }
    }

    public record InscripcionCorreoResponse(UUID factorId, UUID desafioId, boolean correoLocal) {
    }

    public record ConfirmarCorreoRequest(@NotNull UUID desafioId, @NotBlank @Pattern(regexp = "\\d{6}") String codigo) {
        @Override
        public String toString() {
            return "ConfirmarCorreoRequest[desafioId=" + desafioId + ", codigo=***]";
        }
    }

    /** Reautenticacion por contrasena MAS un codigo TOTP o de recuperacion vigente. */
    public record OperacionMfaRequest(@NotBlank @Size(max = 128) @Pattern(regexp = SIN_NUL) String passwordActual,
            @NotBlank @Pattern(regexp = CODIGO_MFA) String codigo) {
        @Override
        public String toString() {
            return "OperacionMfaRequest[passwordActual=***, codigo=***]";
        }
    }

    /** codigo es obligatorio si el usuario tiene un TOTP activo (y el factor a revocar no es un pendiente). */
    public record RevocarFactorRequest(@NotBlank @Size(max = 128) @Pattern(regexp = SIN_NUL) String passwordActual,
            @Pattern(regexp = CODIGO_MFA) String codigo) {
        @Override
        public String toString() {
            return "RevocarFactorRequest[passwordActual=***, codigo=***]";
        }
    }

    public record FactorMfaResponse(UUID id, String tipo, String estado, java.time.Instant creadoAt, java.time.Instant confirmadoAt,
            java.time.Instant ultimoUsoAt) {
    }

    /** Estado MFA del propio usuario, sin secretos. disponibles = del despliegue; permitidos = de la politica de la organizacion. */
    public record MfaEstadoResponse(boolean mfaObligatorio, MetodosMfaDisponibles disponibles, MetodosMfaDisponibles permitidos,
            List<FactorMfaResponse> factores, int codigosRecuperacionDisponibles) {
    }

    public record PoliticaAutenticacionResponse(boolean rotacionHabilitada, int rotacionIntervaloValor, String rotacionIntervaloUnidad,
            java.time.Instant rotacionActivadaAt, int longitudMinima, boolean exigirMayusculas, boolean exigirMinusculas,
            boolean exigirNumeros, boolean exigirSimbolos, boolean bloquearReutilizacion, int historialCantidad,
            boolean mfaObligatorio, boolean totpPermitido, boolean correoOtpPermitido, boolean personalizada,
            MetodosMfaDisponibles metodosDisponibles, long usuariosActivos, long usuariosSinFechaDeCambio,
            java.time.Instant actualizadaAt) {
    }

    public record UsuarioResponse(UUID id, String correo, String nombre, boolean activo, List<String> roles) {
    }

    public record CrearUsuarioRequest(
            @NotBlank @Email @Size(max = 320) @Pattern(regexp = SIN_NUL) String correo,
            @NotBlank @Size(max = 160) @Pattern(regexp = SIN_NUL) String nombre,
            @NotBlank @Size(max = 128) @Pattern(regexp = SIN_NUL) String password,
            @Size(max = 8) List<@NotNull UUID> rolIds) {

        @Override
        public String toString() {
            return "CrearUsuarioRequest[correo=" + correo + ", nombre=" + nombre + ", password=***, rolIds=" + rolIds + "]";
        }
    }

    public record EstadoRequest(@NotNull Boolean activo) {
    }

    public record AsignarRolesRequest(@NotNull @Size(max = 8) List<@NotNull UUID> rolIds) {
    }

    public record RolResponse(UUID id, String codigo, String nombre, List<String> permisos) {
    }

    public record CrearRolRequest(
            @NotBlank @Pattern(regexp = "[A-Za-z][A-Za-z0-9_]{1,59}") String codigo,
            @NotBlank @Size(max = 100) @Pattern(regexp = SIN_NUL) String nombre,
            @Size(max = 50) List<@NotBlank @Size(max = 100) String> permisos) {
    }

    public record ActualizarRolRequest(@NotBlank @Size(max = 100) @Pattern(regexp = SIN_NUL) String nombre) {
    }

    public record PermisosRolRequest(@NotNull @Size(max = 50) List<@NotBlank @Size(max = 100) String> permisos) {
    }

    public record PermisoResponse(String codigo, String descripcion) {
    }

    public record AuditoriaResponse(UUID id, UUID actorId, String accion, String entidad, UUID entidadId, String detalle,
            java.time.Instant creadoAt, UUID correlacionId, String actorTipo, String actorNombre, String actorCorreo,
            String actorEstado) {
    }

    public record PaginaResponse<T>(List<T> contenido, int pagina, int tamano, long total) {
    }
}
