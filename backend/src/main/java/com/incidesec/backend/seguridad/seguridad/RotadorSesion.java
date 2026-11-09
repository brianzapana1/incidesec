package com.incidesec.backend.seguridad.seguridad;

import java.time.Instant;

import org.springframework.stereotype.Component;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import com.incidesec.backend.seguridad.servicio.SesionService;

/**
 * Rota el identificador de la sesion actual tras un evento sensible y publica las cookies nuevas en la respuesta en curso.
 * Solo actua si la peticion se autentico por COOKIE: el modo laboratorio (Bearer) conserva su token, que no tiene cookie donde
 * recibir el nuevo. Los servicios lo invocan al FINAL de la operacion; no hay logica HTTP en los controladores.
 */
@Component
public class RotadorSesion {

    private final SesionService sesiones;
    private final SesionCookies cookies;

    public RotadorSesion(SesionService sesiones, SesionCookies cookies) {
        this.sesiones = sesiones;
        this.cookies = cookies;
    }

    public void rotar(UsuarioAutenticado p) {
        if (!(RequestContextHolder.getRequestAttributes() instanceof ServletRequestAttributes a) || a.getResponse() == null) return;
        if (!Boolean.TRUE.equals(a.getRequest().getAttribute(SesionCookies.ATTR_VIA_COOKIE))) return;
        sesiones.rotar(p.sesionId(), p.organizacionId(), Instant.now())
                .ifPresent(t -> cookies.emitir(a.getResponse(), t.token(), t.maxAgeSegundos()));
    }
}
