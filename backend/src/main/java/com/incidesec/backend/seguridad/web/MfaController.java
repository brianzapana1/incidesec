package com.incidesec.backend.seguridad.web;

import java.util.UUID;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import com.incidesec.backend.seguridad.mfa.MfaService;
import com.incidesec.backend.seguridad.web.dto.Dtos.LoginResponse;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;

/** Existe solo con incidesec.mfa.enabled=true. Publicos: se autentican con el desafio y el codigo recibido por correo. */
@RestController
@RequestMapping("/api/auth/mfa")
@ConditionalOnProperty(prefix = "incidesec.mfa", name = "enabled", havingValue = "true")
public class MfaController {

    public record VerificarRequest(@NotNull UUID desafioId, @NotNull @Pattern(regexp = "\\d{6}") String codigo) {
        @Override
        public String toString() {
            return "VerificarRequest[desafioId=" + desafioId + ", codigo=***]";
        }
    }

    public record ReenviarRequest(@NotNull UUID desafioId) {
    }

    private final MfaService mfa;

    public MfaController(MfaService mfa) {
        this.mfa = mfa;
    }

    @PostMapping("/verificar")
    public LoginResponse verificar(@Valid @RequestBody VerificarRequest req, HttpServletRequest http) {
        return mfa.verificar(req.desafioId(), req.codigo(), http.getRemoteAddr());
    }

    @PostMapping("/reenviar")
    @ResponseStatus(HttpStatus.ACCEPTED)
    public void reenviar(@Valid @RequestBody ReenviarRequest req, HttpServletRequest http) {
        mfa.reenviar(req.desafioId(), http.getRemoteAddr());
    }
}
