package com.incidesec.backend.organizaciones.web;

import java.io.IOException;

import org.springframework.http.CacheControl;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import com.incidesec.backend.organizaciones.servicio.ConfiguracionOrganizacionService;
import com.incidesec.backend.organizaciones.servicio.ConfiguracionOrganizacionService.Logo;
import com.incidesec.backend.organizaciones.servicio.LogoValidador;
import com.incidesec.backend.organizaciones.web.dto.OrganizacionDtos.ActualizarConfiguracionRequest;
import com.incidesec.backend.organizaciones.web.dto.OrganizacionDtos.ConfiguracionResponse;
import com.incidesec.backend.seguridad.seguridad.UsuarioAutenticado;
import com.incidesec.backend.seguridad.web.ApiException;

import jakarta.validation.Valid;

/**
 * Identidad de la organizacion del usuario autenticado. Lectura: cualquier usuario autenticado de la organizacion.
 * Escritura y logotipo: PERM_ORGANIZACION_CONFIGURAR. Ningun endpoint recibe un organizacionId.
 */
@RestController
@RequestMapping("/api/organizacion")
public class OrganizacionController {

    private final ConfiguracionOrganizacionService servicio;

    public OrganizacionController(ConfiguracionOrganizacionService servicio) {
        this.servicio = servicio;
    }

    @GetMapping("/configuracion")
    public ConfiguracionResponse obtener(@AuthenticationPrincipal UsuarioAutenticado actor) {
        return servicio.obtener(actor);
    }

    @PutMapping("/configuracion")
    @PreAuthorize("hasAuthority('PERM_ORGANIZACION_CONFIGURAR')")
    public ConfiguracionResponse actualizar(@AuthenticationPrincipal UsuarioAutenticado actor, @Valid @RequestBody ActualizarConfiguracionRequest req) {
        return servicio.actualizar(actor, req);
    }

    /** Bytes autorizados: Content-Type fijo de la lista blanca, CSP restrictiva y sin cache compartida (nosniff lo anade Spring Security). */
    @GetMapping("/logo")
    public ResponseEntity<byte[]> logo(@AuthenticationPrincipal UsuarioAutenticado actor) {
        Logo logo = servicio.leerLogo(actor);
        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType(logo.mime()))
                .header("Content-Security-Policy", "default-src 'none'; sandbox")
                .header(HttpHeaders.CONTENT_DISPOSITION, "inline; filename=\"logo\"")
                .eTag("\"" + logo.sha256() + "\"")
                .cacheControl(CacheControl.noCache().cachePrivate())
                .body(logo.bytes());
    }

    @PostMapping(path = "/logo", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @PreAuthorize("hasAuthority('PERM_ORGANIZACION_CONFIGURAR')")
    public ConfiguracionResponse subirLogo(@AuthenticationPrincipal UsuarioAutenticado actor, @RequestPart("archivo") MultipartFile archivo) {
        if (archivo.getSize() > LogoValidador.MAX_BYTES) {
            throw new ApiException(HttpStatus.CONTENT_TOO_LARGE, "ARCHIVO_DEMASIADO_GRANDE",
                    "El logotipo supera el tamano maximo permitido (" + (LogoValidador.MAX_BYTES / 1024) + " KB).");
        }
        try {
            return servicio.subirLogo(actor, archivo.getBytes());
        } catch (IOException e) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "ARCHIVO_INVALIDO", "No se pudo leer el archivo.");
        }
    }

    @DeleteMapping("/logo")
    @PreAuthorize("hasAuthority('PERM_ORGANIZACION_CONFIGURAR')")
    public ConfiguracionResponse quitarLogo(@AuthenticationPrincipal UsuarioAutenticado actor) {
        return servicio.quitarLogo(actor);
    }
}
