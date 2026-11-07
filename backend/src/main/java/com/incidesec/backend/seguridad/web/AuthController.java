package com.incidesec.backend.seguridad.web;

import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import com.incidesec.backend.seguridad.seguridad.UsuarioAutenticado;
import com.incidesec.backend.seguridad.servicio.AuthService;
import com.incidesec.backend.seguridad.web.dto.Dtos.LoginRequest;
import com.incidesec.backend.seguridad.web.dto.Dtos.LoginResponse;
import com.incidesec.backend.seguridad.web.dto.Dtos.PerfilResponse;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;

@RestController
@RequestMapping("/api/auth")
public class AuthController {

    private final AuthService auth;

    public AuthController(AuthService auth) {
        this.auth = auth;
    }

    /** La IP es solo getRemoteAddr(): X-Forwarded-For se ignora hasta que exista un proxy de confianza configurado. */
    @PostMapping("/login")
    public LoginResponse login(@Valid @RequestBody LoginRequest req, HttpServletRequest http) {
        return auth.login(req, http.getRemoteAddr());
    }

    @GetMapping("/me")
    public PerfilResponse me(@AuthenticationPrincipal UsuarioAutenticado p, Authentication autenticacion) {
        var permisos = autenticacion.getAuthorities().stream().map(GrantedAuthority::getAuthority)
                .map(a -> a.substring("PERM_".length())).sorted().toList();
        return auth.perfil(p, permisos);
    }

    @PostMapping("/logout")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void logout(@AuthenticationPrincipal UsuarioAutenticado p) {
        auth.logout(p);
    }
}
