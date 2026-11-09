package com.incidesec.backend.seguridad.servicio;

import com.incidesec.backend.seguridad.web.dto.Dtos.LoginResponse;

/** Resultado interno de login/verificacion MFA. token solo existe con sesion emitida (nunca con un desafio MFA pendiente). */
public record ResultadoLogin(LoginResponse respuesta, String token, long maxAgeSegundos) {

    public static ResultadoLogin sinSesion(LoginResponse respuesta) {
        return new ResultadoLogin(respuesta, null, 0);
    }

    @Override
    public String toString() {
        return "ResultadoLogin[respuesta=" + respuesta + ", token=***]";
    }
}
