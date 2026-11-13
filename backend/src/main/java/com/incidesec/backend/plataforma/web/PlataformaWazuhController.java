package com.incidesec.backend.plataforma.web;

import java.util.List;
import java.util.UUID;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import com.incidesec.backend.integraciones.repositorio.FuenteRepositorio.Dedicada;
import com.incidesec.backend.plataforma.repositorio.PlataformaRepositorio.Admin;
import com.incidesec.backend.plataforma.servicio.PlataformaWazuhService;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;

/** SUPERADMIN: confirmar o retirar la propiedad de instalaciones Wazuh dedicadas (sesion de plataforma, CSRF propio, V6). */
@RestController
@ConditionalOnProperty(prefix = "incidesec.plataforma", name = "habilitada", havingValue = "true")
public class PlataformaWazuhController {

    public record ConfirmarDedicada(@NotBlank @Pattern(regexp = "[a-z0-9.-]{1,253}:\\d{1,5}") String instancia,
            @NotBlank @Pattern(regexp = "[A-Za-z0-9_-]{1,64}") String clusterUuid) {
    }

    private final PlataformaWazuhService servicio;

    public PlataformaWazuhController(PlataformaWazuhService servicio) {
        this.servicio = servicio;
    }

    @GetMapping("/api/plataforma/wazuh/dedicadas")
    public List<Dedicada> dedicadas() {
        return servicio.dedicadas();
    }

    @PostMapping("/api/plataforma/wazuh/fuentes/{id}/confirmar")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void confirmar(@AuthenticationPrincipal Admin a, @PathVariable UUID id, @Valid @RequestBody ConfirmarDedicada c) {
        servicio.confirmar(a, id, c.instancia(), c.clusterUuid());
    }

    @PostMapping("/api/plataforma/wazuh/fuentes/{id}/descartar-acceso")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void descartarAcceso(@AuthenticationPrincipal Admin a, @PathVariable UUID id) {
        servicio.descartarAcceso(a, id);
    }

    @PostMapping("/api/plataforma/wazuh/fuentes/{id}/retirar")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void retirar(@AuthenticationPrincipal Admin a, @PathVariable UUID id) {
        servicio.retirar(a, id);
    }
}
