package com.incidesec.backend.seguridad.web;

import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import com.incidesec.backend.seguridad.mfa.MfaService;
import com.incidesec.backend.seguridad.seguridad.SesionCookies;
import com.incidesec.backend.seguridad.seguridad.UsuarioAutenticado;
import com.incidesec.backend.seguridad.web.dto.Dtos.CodigosRecuperacionResponse;
import com.incidesec.backend.seguridad.web.dto.Dtos.ConfirmarCorreoRequest;
import com.incidesec.backend.seguridad.web.dto.Dtos.ConfirmarTotpRequest;
import com.incidesec.backend.seguridad.web.dto.Dtos.FactorMfaResponse;
import com.incidesec.backend.seguridad.web.dto.Dtos.InscripcionCorreoResponse;
import com.incidesec.backend.seguridad.web.dto.Dtos.InscripcionTotpResponse;
import com.incidesec.backend.seguridad.web.dto.Dtos.LoginResponse;
import com.incidesec.backend.seguridad.web.dto.Dtos.MfaEstadoResponse;
import com.incidesec.backend.seguridad.web.dto.Dtos.OperacionMfaRequest;
import com.incidesec.backend.seguridad.web.dto.Dtos.ReautenticacionRequest;
import com.incidesec.backend.seguridad.web.dto.Dtos.RevocarFactorRequest;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;

/**
 * Siempre cargado. /verificar y /reenviar son publicos (se autentican con el desafio y el codigo); el resto exige sesion.
 * Sin logica aqui: todo vive en MfaService. Con el metodo no disponible en el despliegue responde 409 MFA_NO_DISPONIBLE.
 */
@RestController
@RequestMapping("/api/auth/mfa")
public class MfaController {

    /** codigo: 6 digitos (TOTP o correo) o codigo de recuperacion XXXXX-XXXXX. */
    public record VerificarRequest(@NotNull UUID desafioId, @NotNull @Pattern(regexp = "\\d{6}|[A-Za-z2-7]{5}-?[A-Za-z2-7]{5}") String codigo) {
        @Override
        public String toString() {
            return "VerificarRequest[desafioId=" + desafioId + ", codigo=***]";
        }
    }

    public record ReenviarRequest(@NotNull UUID desafioId) {
    }

    private final MfaService mfa;
    private final SesionCookies cookies;

    public MfaController(MfaService mfa, SesionCookies cookies) {
        this.mfa = mfa;
        this.cookies = cookies;
    }

    /** Hasta aqui no existia ninguna cookie de sesion: se emite SOLO tras superar el segundo factor. */
    @PostMapping("/verificar")
    public LoginResponse verificar(@Valid @RequestBody VerificarRequest req, HttpServletRequest http, HttpServletResponse res,
            @org.springframework.web.bind.annotation.RequestHeader(value = SesionCookies.CABECERA_MODO, required = false) String modo) {
        return cookies.responder(res, mfa.verificar(req.desafioId(), req.codigo(), http.getRemoteAddr()), modo);
    }

    @PostMapping("/reenviar")
    @ResponseStatus(HttpStatus.ACCEPTED)
    public void reenviar(@Valid @RequestBody ReenviarRequest req, HttpServletRequest http) {
        mfa.reenviar(req.desafioId(), http.getRemoteAddr());
    }

    @GetMapping("/factores")
    public MfaEstadoResponse factores(@AuthenticationPrincipal UsuarioAutenticado p) {
        return mfa.estado(p);
    }

    @PostMapping("/totp/inscribir")
    public InscripcionTotpResponse inscribirTotp(@AuthenticationPrincipal UsuarioAutenticado p, @Valid @RequestBody ReautenticacionRequest req) {
        return mfa.inscribirTotp(p, req.passwordActual());
    }

    @PostMapping("/totp/confirmar")
    public CodigosRecuperacionResponse confirmarTotp(@AuthenticationPrincipal UsuarioAutenticado p, @Valid @RequestBody ConfirmarTotpRequest req) {
        return mfa.confirmarTotp(p, req.factorId(), req.codigo());
    }

    @PostMapping("/correo/inscribir")
    public InscripcionCorreoResponse inscribirCorreo(@AuthenticationPrincipal UsuarioAutenticado p, @Valid @RequestBody ReautenticacionRequest req) {
        return mfa.inscribirCorreo(p, req.passwordActual());
    }

    @PostMapping("/correo/confirmar")
    public FactorMfaResponse confirmarCorreo(@AuthenticationPrincipal UsuarioAutenticado p, @Valid @RequestBody ConfirmarCorreoRequest req) {
        return mfa.confirmarCorreo(p, req.desafioId(), req.codigo());
    }

    @PostMapping("/codigos-recuperacion/regenerar")
    public CodigosRecuperacionResponse regenerar(@AuthenticationPrincipal UsuarioAutenticado p, @Valid @RequestBody OperacionMfaRequest req) {
        return mfa.regenerarCodigos(p, req.passwordActual(), req.codigo());
    }

    @PostMapping("/factores/{id}/revocar")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void revocar(@AuthenticationPrincipal UsuarioAutenticado p, @PathVariable UUID id, @Valid @RequestBody RevocarFactorRequest req) {
        mfa.revocar(p, id, req.passwordActual(), req.codigo());
    }
}
