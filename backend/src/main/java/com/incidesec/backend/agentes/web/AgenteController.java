package com.incidesec.backend.agentes.web;

import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import com.incidesec.backend.agentes.servicio.AgenteService;
import com.incidesec.backend.agentes.web.dto.AgenteDtos.ActivoRequest;
import com.incidesec.backend.agentes.web.dto.AgenteDtos.AgenteResponse;
import com.incidesec.backend.agentes.web.dto.AgenteDtos.AprobarRequest;
import com.incidesec.backend.agentes.web.dto.AgenteDtos.RechazarRequest;
import com.incidesec.backend.agentes.web.dto.AgenteDtos.RevocarRequest;
import com.incidesec.backend.agentes.web.dto.AgenteDtos.SolicitarRequest;
import com.incidesec.backend.seguridad.seguridad.UsuarioAutenticado;
import com.incidesec.backend.seguridad.web.dto.Dtos.PaginaResponse;

import jakarta.validation.Valid;

/** Agentes Wazuh. Lectura: AGENTES_LEER; solicitar y asociar activo: AGENTES_SOLICITAR; aprobar, rechazar y revocar: AGENTES_APROBAR. */
@RestController
@RequestMapping("/api/integraciones/agentes-wazuh")
public class AgenteController {

    private final AgenteService servicio;

    public AgenteController(AgenteService servicio) {
        this.servicio = servicio;
    }

    @GetMapping
    @PreAuthorize("hasAuthority('PERM_AGENTES_LEER')")
    public PaginaResponse<AgenteResponse> listar(@AuthenticationPrincipal UsuarioAutenticado actor, @RequestParam(required = false) String estado,
            @RequestParam(required = false) UUID fuenteId, @RequestParam(required = false) Integer pagina, @RequestParam(required = false) Integer tamano) {
        return servicio.listar(actor, estado, fuenteId, pagina, tamano);
    }

    @GetMapping("/{id}")
    @PreAuthorize("hasAuthority('PERM_AGENTES_LEER')")
    public AgenteResponse obtener(@AuthenticationPrincipal UsuarioAutenticado actor, @PathVariable UUID id) {
        return servicio.obtener(actor, id);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAuthority('PERM_AGENTES_SOLICITAR')")
    public AgenteResponse solicitar(@AuthenticationPrincipal UsuarioAutenticado actor, @Valid @RequestBody SolicitarRequest req) {
        return servicio.solicitar(actor, req);
    }

    @PutMapping("/{id}/activo")
    @PreAuthorize("hasAuthority('PERM_AGENTES_SOLICITAR')")
    public AgenteResponse activo(@AuthenticationPrincipal UsuarioAutenticado actor, @PathVariable UUID id, @RequestBody ActivoRequest req) {
        return servicio.fijarActivo(actor, id, req.activoId());
    }

    @PostMapping("/{id}/aprobar")
    @PreAuthorize("hasAuthority('PERM_AGENTES_APROBAR')")
    public AgenteResponse aprobar(@AuthenticationPrincipal UsuarioAutenticado actor, @PathVariable UUID id, @Valid @RequestBody AprobarRequest req) {
        return servicio.aprobar(actor, id, req.passwordActual(), req.wazuhAgentId());
    }

    @PostMapping("/{id}/rechazar")
    @PreAuthorize("hasAuthority('PERM_AGENTES_APROBAR')")
    public AgenteResponse rechazar(@AuthenticationPrincipal UsuarioAutenticado actor, @PathVariable UUID id, @Valid @RequestBody RechazarRequest req) {
        return servicio.rechazar(actor, id, req.motivo());
    }

    @PostMapping("/{id}/revocar")
    @PreAuthorize("hasAuthority('PERM_AGENTES_APROBAR')")
    public AgenteResponse revocar(@AuthenticationPrincipal UsuarioAutenticado actor, @PathVariable UUID id, @Valid @RequestBody RevocarRequest req) {
        return servicio.revocar(actor, id, req.passwordActual(), req.motivo());
    }
}
