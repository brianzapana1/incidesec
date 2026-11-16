package com.incidesec.backend.notificaciones.web;

import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import com.incidesec.backend.notificaciones.servicio.NotificacionService;
import com.incidesec.backend.notificaciones.web.dto.NotificacionDtos.Conteo;
import com.incidesec.backend.notificaciones.web.dto.NotificacionDtos.Notificacion;
import com.incidesec.backend.seguridad.seguridad.UsuarioAutenticado;
import com.incidesec.backend.seguridad.web.dto.Dtos.PaginaResponse;

/**
 * Notificaciones internas del usuario autenticado. No exigen un permiso propio: cada quien lee solo las suyas (organizacion y usuario de
 * la sesion), y el servicio oculta las que enlazan a algo que sus permisos actuales ya no dejan ver. Ningun endpoint recibe
 * organizacionId ni usuarioId. La autenticacion la exige SecurityConfig (toda ruta /api salvo las publicas).
 */
@RestController
@RequestMapping("/api/notificaciones")
public class NotificacionController {

    private final NotificacionService servicio;

    public NotificacionController(NotificacionService servicio) {
        this.servicio = servicio;
    }

    private static Set<String> permisos(Authentication auth) {
        return auth.getAuthorities().stream().map(a -> a.getAuthority()).filter(a -> a.startsWith("PERM_")).map(a -> a.substring(5))
                .collect(Collectors.toUnmodifiableSet());
    }

    @GetMapping
    public PaginaResponse<Notificacion> listar(@AuthenticationPrincipal UsuarioAutenticado actor, Authentication auth,
            @RequestParam(defaultValue = "false") boolean soloNoLeidas, @RequestParam(required = false) Integer pagina,
            @RequestParam(required = false) Integer tamano) {
        return servicio.listar(actor, permisos(auth), soloNoLeidas, pagina, tamano);
    }

    @GetMapping("/conteo")
    public Conteo conteo(@AuthenticationPrincipal UsuarioAutenticado actor, Authentication auth) {
        return servicio.conteo(actor, permisos(auth));
    }

    @PostMapping("/{id}/leer")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void leer(@AuthenticationPrincipal UsuarioAutenticado actor, Authentication auth, @PathVariable UUID id) {
        servicio.leer(actor, permisos(auth), id);
    }

    @PostMapping("/leer-todas")
    public Conteo leerTodas(@AuthenticationPrincipal UsuarioAutenticado actor, Authentication auth) {
        return servicio.leerTodas(actor, permisos(auth));
    }
}
