package com.incidesec.backend.riesgos.web;

import java.util.List;

import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.incidesec.backend.riesgos.servicio.PerfilOrganizacionalService;
import com.incidesec.backend.riesgos.web.dto.PerfilDtos.PerfilRequest;
import com.incidesec.backend.riesgos.web.dto.PerfilOrganizacionalDtos.ContenidoResponse;
import com.incidesec.backend.riesgos.web.dto.PerfilOrganizacionalDtos.EstadoResponse;
import com.incidesec.backend.riesgos.web.dto.PerfilOrganizacionalDtos.IniciarRequest;
import com.incidesec.backend.riesgos.web.dto.PerfilOrganizacionalDtos.MetaResponse;
import com.incidesec.backend.seguridad.seguridad.UsuarioAutenticado;

import jakarta.validation.Valid;

/**
 * Cuestionario organizacional persistente y PRIVADO. El estado (sin respuestas) lo ve quien opera riesgos; las respuestas, el borrador, la finalizacion y el
 * historico exigen ORGANIZACION_CONFIGURAR (el administrador de la organizacion): ningun otro rol, y la plataforma (SUPERADMIN) no tiene organizacion ni este permiso.
 * La organizacion sale de la sesion; no hay parametro de organizacion ni de identificador de perfil en la URL.
 */
@RestController
@RequestMapping("/api/riesgos/perfil-organizacional")
public class PerfilOrganizacionalController {

    private static final String ADMIN = "hasAuthority('PERM_ORGANIZACION_CONFIGURAR')";

    private final PerfilOrganizacionalService servicio;

    public PerfilOrganizacionalController(PerfilOrganizacionalService servicio) {
        this.servicio = servicio;
    }

    /** Sin respuestas: solo si hay perfil vigente, borrador, versiones y si se exige. */
    @GetMapping("/estado")
    @PreAuthorize("hasAnyAuthority('PERM_RIESGOS_LEER', 'PERM_RIESGOS_EVALUAR', 'PERM_ORGANIZACION_CONFIGURAR')")
    public EstadoResponse estado(@AuthenticationPrincipal UsuarioAutenticado actor) {
        return servicio.estado(actor);
    }

    @PostMapping("/iniciar")
    @PreAuthorize(ADMIN)
    public MetaResponse iniciar(@AuthenticationPrincipal UsuarioAutenticado actor, @Valid @RequestBody IniciarRequest req) {
        return servicio.iniciar(actor, req.acepto(), req.versionConsentimiento());
    }

    @GetMapping("/borrador")
    @PreAuthorize(ADMIN)
    public ResponseEntity<ContenidoResponse> borrador(@AuthenticationPrincipal UsuarioAutenticado actor) {
        return privado(servicio.leerBorrador(actor));
    }

    @PutMapping("/borrador")
    @PreAuthorize(ADMIN)
    public MetaResponse guardar(@AuthenticationPrincipal UsuarioAutenticado actor, @Valid @RequestBody PerfilRequest req) {
        return servicio.guardarBorrador(actor, req);
    }

    @PostMapping("/finalizar")
    @PreAuthorize(ADMIN)
    public MetaResponse finalizar(@AuthenticationPrincipal UsuarioAutenticado actor, @Valid @RequestBody PerfilRequest req) {
        return servicio.finalizar(actor, req);
    }

    @GetMapping("/vigente")
    @PreAuthorize(ADMIN)
    public ResponseEntity<ContenidoResponse> vigente(@AuthenticationPrincipal UsuarioAutenticado actor) {
        return privado(servicio.leerVigente(actor));
    }

    @GetMapping("/historial")
    @PreAuthorize(ADMIN)
    public List<MetaResponse> historial(@AuthenticationPrincipal UsuarioAutenticado actor) {
        return servicio.historial(actor);
    }

    /** Las respuestas no se guardan en caches del navegador ni de intermediarios. */
    private static ResponseEntity<ContenidoResponse> privado(ContenidoResponse c) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).header("Pragma", "no-cache").body(c);
    }
}
