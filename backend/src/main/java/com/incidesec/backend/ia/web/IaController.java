package com.incidesec.backend.ia.web;

import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import com.incidesec.backend.ia.servicio.IaService;
import com.incidesec.backend.ia.web.dto.IaDtos.AsistenteRequest;
import com.incidesec.backend.ia.web.dto.IaDtos.AsistenteRespuesta;
import com.incidesec.backend.ia.web.dto.IaDtos.DecisionRequest;
import com.incidesec.backend.ia.web.dto.IaDtos.EstadoIa;
import com.incidesec.backend.ia.web.dto.IaDtos.Sugerencia;
import com.incidesec.backend.seguridad.seguridad.UsuarioAutenticado;

import jakarta.validation.Valid;

/**
 * Asistencia de IA. Usar: IA_USAR (+ INCIDENTES_LEER si toca un incidente); decidir: IA_DECIDIR + INCIDENTES_LEER. La organizacion sale
 * de la sesion; ningun endpoint recibe organizacionId. Lo que el usuario no puede ver (evidencias, riesgo, senales) no se envia a la IA.
 */
@RestController
@RequestMapping("/api")
public class IaController {

    private final IaService servicio;

    public IaController(IaService servicio) {
        this.servicio = servicio;
    }

    private static Set<String> permisos(Authentication auth) {
        return auth.getAuthorities().stream().map(a -> a.getAuthority()).filter(a -> a.startsWith("PERM_")).map(a -> a.substring(5))
                .collect(Collectors.toUnmodifiableSet());
    }

    @GetMapping("/ia/estado")
    @PreAuthorize("hasAuthority('PERM_IA_USAR')")
    public EstadoIa estado() {
        return servicio.estado();
    }

    @PostMapping("/incidentes/{id}/ia/clasificacion")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAuthority('PERM_IA_USAR') and hasAuthority('PERM_INCIDENTES_LEER')")
    public Sugerencia clasificar(@AuthenticationPrincipal UsuarioAutenticado actor, @PathVariable UUID id) {
        return servicio.clasificar(actor, id);
    }

    @PostMapping("/incidentes/{id}/ia/similares")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAuthority('PERM_IA_USAR') and hasAuthority('PERM_INCIDENTES_LEER')")
    public Sugerencia similares(@AuthenticationPrincipal UsuarioAutenticado actor, @PathVariable UUID id) {
        return servicio.similares(actor, id);
    }

    @PostMapping("/incidentes/{id}/ia/resumen")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAuthority('PERM_IA_USAR') and hasAuthority('PERM_INCIDENTES_LEER')")
    public Sugerencia resumen(@AuthenticationPrincipal UsuarioAutenticado actor, Authentication auth, @PathVariable UUID id) {
        return servicio.resumen(actor, id, permisos(auth));
    }

    @GetMapping("/incidentes/{id}/ia/sugerencias")
    @PreAuthorize("hasAuthority('PERM_IA_USAR') and hasAuthority('PERM_INCIDENTES_LEER')")
    public List<Sugerencia> sugerencias(@AuthenticationPrincipal UsuarioAutenticado actor, Authentication auth, @PathVariable UUID id) {
        return servicio.deIncidente(actor, id, permisos(auth));
    }

    @PostMapping("/ia/sugerencias/{id}/decision")
    @PreAuthorize("hasAuthority('PERM_IA_DECIDIR') and hasAuthority('PERM_INCIDENTES_LEER')")
    public Sugerencia decidir(@AuthenticationPrincipal UsuarioAutenticado actor, Authentication auth, @PathVariable UUID id,
            @Valid @RequestBody DecisionRequest req) {
        return servicio.decidir(actor, id, req, permisos(auth));
    }

    @PostMapping("/ia/asistente")
    @PreAuthorize("hasAuthority('PERM_IA_USAR')")
    public AsistenteRespuesta asistente(@AuthenticationPrincipal UsuarioAutenticado actor, Authentication auth, @Valid @RequestBody AsistenteRequest req) {
        return servicio.asistente(actor, req.consulta(), req.incidenteId(), permisos(auth));
    }
}
