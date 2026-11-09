package com.incidesec.backend.seguridad.web;


import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ResponseEntity;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.context.request.WebRequest;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler;

/** Respuestas de error uniformes y sin detalles internos (sin stack traces, SQL ni valores recibidos). */
@RestControllerAdvice
public class GlobalExceptionHandler extends ResponseEntityExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);

    @ExceptionHandler(ApiException.class)
    ResponseEntity<ApiError> negocio(ApiException e) {
        var r = ResponseEntity.status(e.getEstado());
        if (e.getReintentarEnSegundos() != null) r = r.header(HttpHeaders.RETRY_AFTER, e.getReintentarEnSegundos().toString());
        return r.body(ApiError.de(e.getCodigo(), e.getMessage(), e.getMotivos()));
    }

    /** Archivo mayor que el limite multipart del contenedor: 413 con codigo estable (el tope funcional lo valida cada controlador). */
    @Override
    protected ResponseEntity<Object> handleMaxUploadSizeExceededException(org.springframework.web.multipart.MaxUploadSizeExceededException e,
            HttpHeaders headers, HttpStatusCode status, WebRequest request) {
        return new ResponseEntity<>(ApiError.de("ARCHIVO_DEMASIADO_GRANDE", "El archivo supera el tamano maximo permitido."), headers,
                HttpStatus.CONTENT_TOO_LARGE);
    }

    @ExceptionHandler(AccessDeniedException.class)
    ResponseEntity<ApiError> denegado(AccessDeniedException e) {
        return ResponseEntity.status(HttpStatus.FORBIDDEN)
                .body(ApiError.de("ACCESO_DENEGADO", "No tiene permiso para esta operacion."));
    }

    @ExceptionHandler(MethodArgumentTypeMismatchException.class)
    ResponseEntity<ApiError> tipoInvalido(MethodArgumentTypeMismatchException e) {
        return ResponseEntity.badRequest().body(ApiError.de("SOLICITUD_INVALIDA", "Parametro invalido: " + e.getName()));
    }

    @ExceptionHandler({ ObjectOptimisticLockingFailureException.class, DataIntegrityViolationException.class })
    ResponseEntity<ApiError> conflicto(Exception e) {
        return ResponseEntity.status(HttpStatus.CONFLICT)
                .body(ApiError.de("CONFLICTO", "La operacion entra en conflicto con el estado actual de los datos."));
    }

    @ExceptionHandler(Exception.class)
    ResponseEntity<ApiError> inesperado(Exception e) {
        ApiError error = ApiError.de("ERROR_INTERNO", "Error interno.");
        // Sin mensaje ni traza completa: pueden contener valores de la peticion (correo, claves) o fragmentos de SQL.
        StackTraceElement donde = e.getStackTrace().length > 0 ? e.getStackTrace()[0] : null;
        log.error("Error no controlado correlacion={} tipo={} en={}", error.correlacion(), e.getClass().getName(), donde);
        return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(error);
    }

    /** Solo nombres de campo: nunca el valor rechazado (podria ser una contrasena). */
    @Override
    protected ResponseEntity<Object> handleMethodArgumentNotValid(MethodArgumentNotValidException e, HttpHeaders headers,
            HttpStatusCode status, WebRequest request) {
        var campos = e.getBindingResult().getFieldErrors().stream().map(f -> f.getField()).distinct().toList();
        var globales = e.getBindingResult().getGlobalErrors().stream().map(g -> g.getDefaultMessage()).toList();
        String detalle = "Solicitud invalida." + (campos.isEmpty() ? "" : " Campos: " + String.join(", ", campos) + ".")
                + (globales.isEmpty() ? "" : " " + String.join(" ", globales));
        return ResponseEntity.badRequest().body(ApiError.de("VALIDACION_FALLIDA", detalle));
    }

    /** Excepciones estandar de MVC (JSON ilegible, metodo no permitido, 404...) con el mismo formato. */
    @Override
    protected ResponseEntity<Object> handleExceptionInternal(Exception e, Object body, HttpHeaders headers,
            HttpStatusCode status, WebRequest request) {
        String codigo = status.value() == 404 ? "NO_ENCONTRADO" : "SOLICITUD_INVALIDA";
        return new ResponseEntity<>(ApiError.de(codigo, status.value() == 404 ? "Recurso no encontrado." : "Solicitud invalida."),
                headers, status);
    }
}
