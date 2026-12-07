package com.incidesec.backend.integraciones.web;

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

import com.incidesec.backend.integraciones.repositorio.CredencialSalienteRepositorio.Metadatos;
import com.incidesec.backend.integraciones.servicio.CredencialSalienteService;
import com.incidesec.backend.integraciones.servicio.FuenteService;
import com.incidesec.backend.integraciones.web.dto.FuentesDtos.CredencialSalienteRequest;
import com.incidesec.backend.integraciones.web.dto.FuentesDtos.ReautenticacionRequest;
import com.incidesec.backend.integraciones.servicio.VerificacionGatewayService;
import com.incidesec.backend.integraciones.servicio.VerificacionWazuhService;
import com.incidesec.backend.integraciones.servicio.WazuhPullService;
import com.incidesec.backend.integraciones.web.dto.FuentesDtos.ActualizarFuenteRequest;
import com.incidesec.backend.integraciones.web.dto.FuentesDtos.CapacidadesResponse;
import com.incidesec.backend.integraciones.web.dto.FuentesDtos.CrearFuenteRequest;
import com.incidesec.backend.integraciones.web.dto.FuentesDtos.FuenteResponse;
import com.incidesec.backend.integraciones.web.dto.FuentesDtos.SondeoResponse;
import com.incidesec.backend.seguridad.seguridad.UsuarioAutenticado;

import jakarta.validation.Valid;

/** Fuentes de integracion. Lectura: FUENTES_LEER; escritura: FUENTES_GESTIONAR. Ningun endpoint recibe organizacionId. */
@RestController
@RequestMapping("/api/integraciones/fuentes")
public class FuenteController {

    private final FuenteService servicio;
    private final WazuhPullService wazuh;
    private final VerificacionWazuhService verificacionWazuh;
    private final VerificacionGatewayService verificacionGateway;
    private final CredencialSalienteService credenciales;

    public FuenteController(FuenteService servicio, WazuhPullService wazuh, VerificacionWazuhService verificacionWazuh,
            VerificacionGatewayService verificacionGateway, CredencialSalienteService credenciales) {
        this.credenciales = credenciales;
        this.servicio = servicio;
        this.wazuh = wazuh;
        this.verificacionWazuh = verificacionWazuh;
        this.verificacionGateway = verificacionGateway;
    }

    @GetMapping
    @PreAuthorize("hasAuthority('PERM_FUENTES_LEER')")
    public List<FuenteResponse> listar(@AuthenticationPrincipal UsuarioAutenticado actor,
            @RequestParam(required = false) String tipo, @RequestParam(required = false) Boolean activa) {
        return servicio.listar(actor, tipo, activa);
    }

    /** Que puede hacer este servidor (sin datos de fuentes): la interfaz no ofrece el sondeo si la bandera esta apagada. */
    @GetMapping("/capacidades")
    @PreAuthorize("hasAuthority('PERM_FUENTES_LEER')")
    public CapacidadesResponse capacidades() {
        return new CapacidadesResponse(wazuh.habilitado());
    }

    @GetMapping("/{id}")
    @PreAuthorize("hasAuthority('PERM_FUENTES_LEER')")
    public FuenteResponse obtener(@AuthenticationPrincipal UsuarioAutenticado actor, @PathVariable UUID id) {
        return servicio.obtener(actor, id);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAuthority('PERM_FUENTES_GESTIONAR')")
    public FuenteResponse crear(@AuthenticationPrincipal UsuarioAutenticado actor, @Valid @RequestBody CrearFuenteRequest req) {
        return servicio.crear(actor, req);
    }

    @PutMapping("/{id}")
    @PreAuthorize("hasAuthority('PERM_FUENTES_GESTIONAR')")
    public FuenteResponse actualizar(@AuthenticationPrincipal UsuarioAutenticado actor, @PathVariable UUID id,
            @Valid @RequestBody ActualizarFuenteRequest req) {
        return servicio.actualizar(actor, id, req);
    }

    /** Intervalo del sondeo automatico e incidentes automaticos de una fuente Wazuh, tambien con la fuente ACTIVA y sin perder confirmacion ni credenciales. */
    @org.springframework.web.bind.annotation.PatchMapping("/{id}/sondeo")
    @PreAuthorize("hasAuthority('PERM_FUENTES_GESTIONAR')")
    public FuenteResponse ajustarSondeo(@AuthenticationPrincipal UsuarioAutenticado actor, @PathVariable UUID id,
            @Valid @RequestBody com.incidesec.backend.integraciones.web.dto.FuentesDtos.AjustesSondeoRequest req) {
        return servicio.ajustarSondeo(actor, id, req);
    }

    @PostMapping("/{id}/activar")
    @PreAuthorize("hasAuthority('PERM_FUENTES_GESTIONAR')")
    public FuenteResponse activar(@AuthenticationPrincipal UsuarioAutenticado actor, @PathVariable UUID id) {
        return servicio.activar(actor, id);
    }

    @PostMapping("/{id}/desactivar")
    @PreAuthorize("hasAuthority('PERM_FUENTES_GESTIONAR')")
    public FuenteResponse desactivar(@AuthenticationPrincipal UsuarioAutenticado actor, @PathVariable UUID id) {
        return servicio.desactivar(actor, id);
    }

    /** Sondeo PULL a pedido (Wazuh Indexer y, si se configuro, estado de agentes en el Manager). Crea senales PENDIENTES, nunca incidentes. */
    @PostMapping("/{id}/sondear")
    @PreAuthorize("hasAuthority('PERM_FUENTES_GESTIONAR')")
    public SondeoResponse sondear(@AuthenticationPrincipal UsuarioAutenticado actor, @PathVariable UUID id,
            @RequestParam(required = false) Integer recuperarHoras) {
        var r = wazuh.sondear(actor, id, recuperarHoras);
        return new SondeoResponse(r.paginas(), r.recibidas(), r.registradas(), r.duplicadas(), r.rechazadas(), r.hayMas(), r.agentes(),
                r.agentesActualizados(), r.recuperadas());
    }

    /**
     * Asistente Wazuh: verificacion de SOLO LECTURA (TLS, autenticacion, permisos, identidad de la instalacion y agentes visibles) y
     * registro de la prueba de acceso. No descarga alertas ni modifica Wazuh.
     */
    @PostMapping("/{id}/wazuh/verificar")
    @PreAuthorize("hasAuthority('PERM_FUENTES_GESTIONAR')")
    public VerificacionWazuhService.Resultado verificarWazuh(@AuthenticationPrincipal UsuarioAutenticado actor, @PathVariable UUID id) {
        return verificacionWazuh.verificar(actor, id);
    }

    /** Credenciales de servicio de la fuente (V7): solo metadatos, nunca el secreto. */
    @GetMapping("/{id}/credenciales-salientes")
    @PreAuthorize("hasAuthority('PERM_FUENTES_LEER')")
    public List<Metadatos> credenciales(@AuthenticationPrincipal UsuarioAutenticado actor, @PathVariable UUID id) {
        return credenciales.listar(actor, id);
    }

    /** Registra o rota (reemplaza) la credencial de servicio de un proposito (INDEXER o MANAGER). Exige reautenticacion. */
    @PostMapping("/{id}/credenciales-salientes")
    @PreAuthorize("hasAuthority('PERM_FUENTES_GESTIONAR')")
    public List<Metadatos> registrarCredencial(@AuthenticationPrincipal UsuarioAutenticado actor, @PathVariable UUID id,
            @Valid @RequestBody CredencialSalienteRequest req) {
        return credenciales.registrar(actor, id, req.proposito(), req.usuario(), req.secreto().toCharArray(), req.passwordActual());
    }

    @PostMapping("/{id}/credenciales-salientes/{proposito}/revocar")
    @PreAuthorize("hasAuthority('PERM_FUENTES_GESTIONAR')")
    public List<Metadatos> revocarCredencial(@AuthenticationPrincipal UsuarioAutenticado actor, @PathVariable UUID id, @PathVariable String proposito,
            @Valid @RequestBody ReautenticacionRequest req) {
        return credenciales.revocar(actor, id, proposito, req.passwordActual());
    }

    /** Asistente del gateway de correo: DNS/MX (consulta), credencial del colector, fuente activa y eventos recibidos. Solo lectura. */
    @PostMapping("/{id}/correo/verificar")
    @PreAuthorize("hasAuthority('PERM_FUENTES_GESTIONAR')")
    public VerificacionGatewayService.Resultado verificarGateway(@AuthenticationPrincipal UsuarioAutenticado actor, @PathVariable UUID id) {
        return verificacionGateway.verificar(actor, id);
    }
}
