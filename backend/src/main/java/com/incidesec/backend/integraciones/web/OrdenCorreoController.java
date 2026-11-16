package com.incidesec.backend.integraciones.web;

import java.util.List;
import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import com.incidesec.backend.integraciones.servicio.OrdenCorreoService;
import com.incidesec.backend.integraciones.web.dto.OrdenesCorreoDtos.DecisionRequest;
import com.incidesec.backend.integraciones.web.dto.OrdenesCorreoDtos.MotivoOrdenRequest;
import com.incidesec.backend.integraciones.web.dto.OrdenesCorreoDtos.OrdenResponse;
import com.incidesec.backend.integraciones.web.dto.OrdenesCorreoDtos.ReconciliarRequest;
import com.incidesec.backend.integraciones.web.dto.OrdenesCorreoDtos.RetenidoResponse;
import com.incidesec.backend.seguridad.seguridad.UsuarioAutenticado;

import jakarta.validation.Valid;

/**
 * Correos retenidos y ordenes de retencion/liberacion (sesion web). Ver: SENALES_LEER (remitente, destinatario y asunto con
 * SENALES_LEER_CONTENIDO); retener: CORREO_RETENER; pedir liberacion: CORREO_LIBERAR_SOLICITAR; aprobar o rechazar: CORREO_LIBERAR_APROBAR.
 * FUENTES_GESTIONAR no concede ninguna de estas operaciones.
 */
@RestController
@RequestMapping("/api/correo")
public class OrdenCorreoController {

    private final OrdenCorreoService servicio;

    public OrdenCorreoController(OrdenCorreoService servicio) {
        this.servicio = servicio;
    }

    @GetMapping("/retenidos")
    @PreAuthorize("hasAuthority('PERM_SENALES_LEER')")
    public List<RetenidoResponse> retenidos(@AuthenticationPrincipal UsuarioAutenticado actor, Authentication auth) {
        return servicio.retenidos(actor, auth.getAuthorities().stream().anyMatch(a -> a.getAuthority().equals("PERM_SENALES_LEER_CONTENIDO")));
    }

    @GetMapping("/ordenes")
    @PreAuthorize("hasAuthority('PERM_SENALES_LEER')")
    public List<OrdenResponse> ordenes(@AuthenticationPrincipal UsuarioAutenticado actor, @RequestParam(required = false) UUID senalId,
            @RequestParam(required = false) String estado) {
        return senalId != null ? servicio.deSenal(actor, senalId) : servicio.listar(actor, estado);
    }

    @PostMapping("/senales/{senalId}/liberar")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAuthority('PERM_CORREO_LIBERAR_SOLICITAR')")
    public OrdenResponse liberar(@AuthenticationPrincipal UsuarioAutenticado actor, @PathVariable UUID senalId, @Valid @RequestBody MotivoOrdenRequest req) {
        return servicio.solicitarLiberacion(actor, senalId, req.motivo());
    }

    @PostMapping("/senales/{senalId}/retener")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAuthority('PERM_CORREO_RETENER')")
    public OrdenResponse retener(@AuthenticationPrincipal UsuarioAutenticado actor, @PathVariable UUID senalId, @Valid @RequestBody MotivoOrdenRequest req) {
        return servicio.retener(actor, senalId, req.motivo());
    }

    @PostMapping("/ordenes/{id}/aprobar")
    @PreAuthorize("hasAuthority('PERM_CORREO_LIBERAR_APROBAR')")
    public OrdenResponse aprobar(@AuthenticationPrincipal UsuarioAutenticado actor, @PathVariable UUID id, @Valid @RequestBody(required = false) DecisionRequest req) {
        return servicio.decidir(actor, id, true, req == null ? null : req.motivo());
    }

    @PostMapping("/ordenes/{id}/cancelar")
    @PreAuthorize("hasAnyAuthority('PERM_CORREO_RETENER', 'PERM_CORREO_LIBERAR_SOLICITAR', 'PERM_CORREO_LIBERAR_APROBAR')")
    public OrdenResponse cancelar(@AuthenticationPrincipal UsuarioAutenticado actor, Authentication auth, @PathVariable UUID id,
            @Valid @RequestBody MotivoOrdenRequest req) {
        return servicio.cancelar(actor, auth.getAuthorities().stream().map(a -> a.getAuthority()).collect(java.util.stream.Collectors.toSet()), id, req.motivo());
    }

    @PostMapping("/ordenes/{id}/reconciliar")
    @PreAuthorize("hasAuthority('PERM_CORREO_LIBERAR_APROBAR')")
    public OrdenResponse reconciliar(@AuthenticationPrincipal UsuarioAutenticado actor, @PathVariable UUID id, @Valid @RequestBody ReconciliarRequest req) {
        return servicio.reconciliar(actor, id, req.resultado(), req.motivo());
    }

    @PostMapping("/ordenes/{id}/rechazar")
    @PreAuthorize("hasAuthority('PERM_CORREO_LIBERAR_APROBAR')")
    public OrdenResponse rechazar(@AuthenticationPrincipal UsuarioAutenticado actor, @PathVariable UUID id, @Valid @RequestBody DecisionRequest req) {
        return servicio.decidir(actor, id, false, req.motivo());
    }
}
