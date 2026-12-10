package com.incidesec.backend.riesgos.web;

import java.util.List;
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

import com.incidesec.backend.riesgos.servicio.PropuestaRiesgoNexoService;
import com.incidesec.backend.riesgos.servicio.RedaccionInformeNexoService;
import com.incidesec.backend.riesgos.web.dto.RegistroRiesgoDtos.RedaccionNexoRequest;
import com.incidesec.backend.riesgos.web.dto.RegistroRiesgoDtos.RedaccionNexoResponse;
import com.incidesec.backend.riesgos.servicio.RegistroRiesgoService;
import com.incidesec.backend.riesgos.web.dto.RegistroRiesgoDtos.ControlEstadoRequest;
import com.incidesec.backend.riesgos.web.dto.RegistroRiesgoDtos.ControlRequest;
import com.incidesec.backend.riesgos.web.dto.RegistroRiesgoDtos.ControlResponse;
import com.incidesec.backend.riesgos.web.dto.RegistroRiesgoDtos.CrearRequest;
import com.incidesec.backend.riesgos.web.dto.RegistroRiesgoDtos.DetalleResponse;
import com.incidesec.backend.riesgos.web.dto.RegistroRiesgoDtos.EvidenciaResponse;
import com.incidesec.backend.riesgos.web.dto.RegistroRiesgoDtos.InformeResponse;
import com.incidesec.backend.riesgos.web.dto.RegistroRiesgoDtos.PropuestaNexoRequest;
import com.incidesec.backend.riesgos.web.dto.RegistroRiesgoDtos.PropuestaNexoResponse;
import com.incidesec.backend.riesgos.web.dto.RegistroRiesgoDtos.ResponsableResponse;
import com.incidesec.backend.riesgos.web.dto.RegistroRiesgoDtos.MotivoRequest;
import com.incidesec.backend.riesgos.web.dto.RegistroRiesgoDtos.RiesgoResponse;
import com.incidesec.backend.riesgos.web.dto.RegistroRiesgoDtos.ValorRequest;
import com.incidesec.backend.seguridad.seguridad.UsuarioAutenticado;
import com.incidesec.backend.seguridad.web.dto.Dtos.PaginaResponse;

import jakarta.validation.Valid;

/**
 * Registro persistente de riesgos (V13). Leer: RIESGOS_LEER. Escribir (proponer, aprobar con otra persona, controles, residual, objetivo, vincular incidentes): RIESGOS_EVALUAR.
 * (Permisos dedicados RIESGOS_REGISTRO_* quedan propuestos en V13; hoy se reutilizan los existentes para no tocar datos de permisos.)
 */
@RestController
@RequestMapping("/api/riesgos/registro")
public class RegistroRiesgoController {

    private final RegistroRiesgoService servicio;
    private final PropuestaRiesgoNexoService nexo;
    private final com.incidesec.backend.riesgos.servicio.EvaluacionIncidenteNexoService evaluacionNexo;
    private final RedaccionInformeNexoService redaccion;

    public RegistroRiesgoController(RegistroRiesgoService servicio, PropuestaRiesgoNexoService nexo, RedaccionInformeNexoService redaccion,
            com.incidesec.backend.riesgos.servicio.EvaluacionIncidenteNexoService evaluacionNexo) {
        this.servicio = servicio;
        this.nexo = nexo;
        this.evaluacionNexo = evaluacionNexo;
        this.redaccion = redaccion;
    }

    @GetMapping
    @PreAuthorize("hasAuthority('PERM_RIESGOS_LEER')")
    public PaginaResponse<RiesgoResponse> listar(@AuthenticationPrincipal UsuarioAutenticado actor, @RequestParam(required = false) String estado, @RequestParam(required = false) Integer pagina,
            @RequestParam(required = false) Integer tamano) {
        return servicio.listar(actor, estado, pagina, tamano);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAuthority('PERM_RIESGOS_EVALUAR')")
    public RiesgoResponse crear(@AuthenticationPrincipal UsuarioAutenticado actor, @Valid @RequestBody CrearRequest req) {
        return servicio.crear(actor, req);
    }

    @GetMapping("/{id}")
    @PreAuthorize("hasAuthority('PERM_RIESGOS_LEER')")
    public DetalleResponse detalle(@AuthenticationPrincipal UsuarioAutenticado actor, @PathVariable UUID id) {
        return servicio.detalle(actor, id);
    }

    @PostMapping("/{id}/aprobar")
    @PreAuthorize("hasAuthority('PERM_RIESGOS_EVALUAR')")
    public RiesgoResponse aprobar(@AuthenticationPrincipal UsuarioAutenticado actor, @PathVariable UUID id, @Valid @RequestBody(required = false) MotivoRequest req) {
        return servicio.decidir(actor, id, true, req == null ? null : req.motivo());
    }

    @PostMapping("/{id}/rechazar")
    @PreAuthorize("hasAuthority('PERM_RIESGOS_EVALUAR')")
    public RiesgoResponse rechazar(@AuthenticationPrincipal UsuarioAutenticado actor, @PathVariable UUID id, @Valid @RequestBody(required = false) MotivoRequest req) {
        return servicio.decidir(actor, id, false, req == null ? null : req.motivo());
    }

    @PutMapping("/{id}/residual")
    @PreAuthorize("hasAuthority('PERM_RIESGOS_EVALUAR')")
    public RiesgoResponse residual(@AuthenticationPrincipal UsuarioAutenticado actor, @PathVariable UUID id, @Valid @RequestBody ValorRequest req) {
        return servicio.fijarValoracion(actor, id, true, req);
    }

    @PutMapping("/{id}/objetivo")
    @PreAuthorize("hasAuthority('PERM_RIESGOS_EVALUAR')")
    public RiesgoResponse objetivo(@AuthenticationPrincipal UsuarioAutenticado actor, @PathVariable UUID id, @Valid @RequestBody ValorRequest req) {
        return servicio.fijarValoracion(actor, id, false, req);
    }

    @PostMapping("/{id}/controles")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAuthority('PERM_RIESGOS_EVALUAR')")
    public ControlResponse crearControl(@AuthenticationPrincipal UsuarioAutenticado actor, @PathVariable UUID id, @Valid @RequestBody ControlRequest req) {
        return servicio.crearControl(actor, id, req);
    }

    @PutMapping("/{id}/controles/{controlId}/estado")
    @PreAuthorize("hasAuthority('PERM_RIESGOS_EVALUAR')")
    public ControlResponse estadoControl(@AuthenticationPrincipal UsuarioAutenticado actor, @PathVariable UUID id, @PathVariable UUID controlId, @Valid @RequestBody ControlEstadoRequest req) {
        return servicio.cambiarEstadoControl(actor, id, controlId, req);
    }

    @PostMapping("/{id}/incidentes/{incidenteId}")
    @PreAuthorize("hasAuthority('PERM_RIESGOS_EVALUAR')")
    public List<UUID> vincular(@AuthenticationPrincipal UsuarioAutenticado actor, @PathVariable UUID id, @PathVariable UUID incidenteId) {
        return servicio.vincularIncidente(actor, id, incidenteId);
    }

    @GetMapping("/responsables")
    @PreAuthorize("hasAuthority('PERM_RIESGOS_LEER')")
    public List<ResponsableResponse> responsables(@AuthenticationPrincipal UsuarioAutenticado actor, @RequestParam(required = false) String q) {
        return servicio.responsables(actor, q);
    }

    @GetMapping("/{id}/evidencias")
    @PreAuthorize("hasAuthority('PERM_RIESGOS_LEER') and hasAuthority('PERM_EVIDENCIAS_LEER')")
    public List<EvidenciaResponse> evidencias(@AuthenticationPrincipal UsuarioAutenticado actor, @PathVariable UUID id) {
        return servicio.evidencias(actor, id);
    }

    @GetMapping("/{id}/informe")
    @PreAuthorize("hasAuthority('PERM_RIESGOS_LEER')")
    public InformeResponse informe(@AuthenticationPrincipal UsuarioAutenticado actor, @PathVariable UUID id) {
        return servicio.informe(actor, id);
    }

    /** Sugerencia de Nexo (no se guarda). Exige permiso de IA y de lectura del incidente ademas de RIESGOS_EVALUAR. */
    @PostMapping("/propuesta-nexo")
    @PreAuthorize("hasAuthority('PERM_RIESGOS_EVALUAR') and hasAuthority('PERM_IA_USAR') and hasAuthority('PERM_INCIDENTES_LEER')")
    public PropuestaNexoResponse propuestaNexo(@AuthenticationPrincipal UsuarioAutenticado actor, @Valid @RequestBody PropuestaNexoRequest req) {
        return nexo.proponer(actor, req);
    }

    /** Sugerencia de Nexo para la evaluacion de UN incidente (no se guarda; puede declarar datos insuficientes). Mismos permisos que la propuesta de riesgo. */
    @PostMapping("/evaluacion-nexo")
    @PreAuthorize("hasAuthority('PERM_RIESGOS_EVALUAR') and hasAuthority('PERM_IA_USAR') and hasAuthority('PERM_INCIDENTES_LEER')")
    public com.incidesec.backend.riesgos.web.dto.RegistroRiesgoDtos.EvaluacionNexoResponse evaluacionNexo(@AuthenticationPrincipal UsuarioAutenticado actor, @Valid @RequestBody PropuestaNexoRequest req) {
        return evaluacionNexo.sugerir(actor, req);
    }

    /** Revision por Nexo de la justificacion escrita por la persona (no cambia P, I ni el texto). */
    @PostMapping("/revision-justificacion-nexo")
    @PreAuthorize("hasAuthority('PERM_RIESGOS_EVALUAR') and hasAuthority('PERM_IA_USAR') and hasAuthority('PERM_INCIDENTES_LEER')")
    public com.incidesec.backend.riesgos.web.dto.RegistroRiesgoDtos.RevisionJustificacionResponse revisionJustificacion(@AuthenticationPrincipal UsuarioAutenticado actor,
            @Valid @RequestBody com.incidesec.backend.riesgos.web.dto.RegistroRiesgoDtos.RevisionJustificacionRequest req) {
        return evaluacionNexo.revisar(actor, req);
    }

    /** Propuesta de Nexo para un apartado del informe gerencial (no se guarda ni modifica nada). Exige lectura de riesgos e incidentes y permiso de IA. */
    @PostMapping("/redaccion-nexo")
    @PreAuthorize("hasAuthority('PERM_RIESGOS_LEER') and hasAuthority('PERM_IA_USAR') and hasAuthority('PERM_INCIDENTES_LEER')")
    public RedaccionNexoResponse redaccionNexo(@AuthenticationPrincipal UsuarioAutenticado actor, @Valid @RequestBody RedaccionNexoRequest req) {
        return redaccion.proponer(actor, req);
    }
}
