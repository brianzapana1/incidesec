package com.incidesec.backend.seguridad.web;

import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import com.incidesec.backend.seguridad.seguridad.SesionCookies;
import com.incidesec.backend.seguridad.seguridad.UsuarioAutenticado;
import com.incidesec.backend.seguridad.servicio.AuthService;
import com.incidesec.backend.seguridad.servicio.CambioPasswordService;
import com.incidesec.backend.seguridad.web.dto.Dtos.CambioPasswordRequest;
import com.incidesec.backend.seguridad.web.dto.Dtos.LoginRequest;
import com.incidesec.backend.seguridad.web.dto.Dtos.LoginResponse;
import com.incidesec.backend.seguridad.web.dto.Dtos.PerfilResponse;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;

@RestController
@RequestMapping("/api/auth")
public class AuthController {

    private final AuthService auth;

    private final CambioPasswordService cambioPassword;
    private final SesionCookies cookies;

    public AuthController(AuthService auth, CambioPasswordService cambioPassword, SesionCookies cookies) {
        this.auth = auth;
        this.cambioPassword = cambioPassword;
        this.cookies = cookies;
    }

    /** Sin permiso especifico: cualquier usuario autenticado, incluida una sesion con la contrasena vencida. Rota la cookie. */
    @PostMapping("/password")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void cambiarPassword(@AuthenticationPrincipal UsuarioAutenticado p, @Valid @RequestBody CambioPasswordRequest req) {
        cambioPassword.cambiar(p, req);
    }

    /**
     * La IP es solo getRemoteAddr(): X-Forwarded-For se ignora hasta que exista un proxy de confianza configurado.
     * La sesion sale en Set-Cookie; el cuerpo solo lleva accessToken en modo laboratorio (ver SesionCookies.responder).
     */
    @PostMapping("/login")
    public LoginResponse login(@Valid @RequestBody LoginRequest req, HttpServletRequest http, HttpServletResponse res,
            @RequestHeader(value = SesionCookies.CABECERA_MODO, required = false) String modo) {
        return cookies.responder(res, auth.login(req, http.getRemoteAddr()), modo);
    }

    @GetMapping("/me")
    public PerfilResponse me(@AuthenticationPrincipal UsuarioAutenticado p, Authentication autenticacion) {
        // Con CAMBIO_PASSWORD_PENDIENTE no hay autoridades PERM_: permisos = [].
        var permisos = autenticacion.getAuthorities().stream().map(GrantedAuthority::getAuthority)
                .filter(a -> a.startsWith("PERM_")).map(a -> a.substring("PERM_".length())).sorted().toList();
        return auth.perfil(p, permisos);
    }

    @PostMapping("/logout")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void logout(@AuthenticationPrincipal UsuarioAutenticado p, HttpServletResponse res) {
        auth.logout(p);
        cookies.borrar(res);
    }
}
