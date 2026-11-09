package com.incidesec.backend.seguridad.web;

import org.springframework.http.HttpStatus;

/** Error de negocio con codigo estable y mensaje seguro (sin detalles internos). */
public class ApiException extends RuntimeException {

    private final HttpStatus estado;
    private final String codigo;
    private final Long reintentarEnSegundos;

    public ApiException(HttpStatus estado, String codigo, String mensaje) {
        this(estado, codigo, mensaje, null);
    }

    public ApiException(HttpStatus estado, String codigo, String mensaje, Long reintentarEnSegundos) {
        super(mensaje);
        this.estado = estado;
        this.codigo = codigo;
        this.reintentarEnSegundos = reintentarEnSegundos;
    }

    private java.util.List<String> motivos;

    public ApiException conMotivos(java.util.List<String> motivos) {
        this.motivos = motivos;
        return this;
    }

    public java.util.List<String> getMotivos() { return motivos; }

    public HttpStatus getEstado() { return estado; }
    public String getCodigo() { return codigo; }
    public Long getReintentarEnSegundos() { return reintentarEnSegundos; }

    public static ApiException credencialesInvalidas() {
        return new ApiException(HttpStatus.UNAUTHORIZED, "CREDENCIALES_INVALIDAS", "Credenciales invalidas.");
    }

    public static ApiException noEncontrado(String que) {
        return new ApiException(HttpStatus.NOT_FOUND, "NO_ENCONTRADO", que + " no encontrado.");
    }
}
