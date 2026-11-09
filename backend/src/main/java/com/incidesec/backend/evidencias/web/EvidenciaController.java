package com.incidesec.backend.evidencias.web;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.UUID;

import org.springframework.http.CacheControl;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import com.incidesec.backend.evidencias.servicio.EvidenciaService;
import com.incidesec.backend.evidencias.servicio.EvidenciaService.Archivo;
import com.incidesec.backend.evidencias.servicio.EvidenciaValidador;
import com.incidesec.backend.evidencias.web.dto.EvidenciaDtos.CambiarEstadoRequest;
import com.incidesec.backend.evidencias.web.dto.EvidenciaDtos.EvidenciaResponse;
import com.incidesec.backend.seguridad.seguridad.UsuarioAutenticado;
import com.incidesec.backend.seguridad.web.ApiException;

import jakarta.validation.Valid;

/** Evidencias de un incidente. Lectura: EVIDENCIAS_LEER. Alta y cambio de estado: EVIDENCIAS_GESTIONAR. */
@RestController
@RequestMapping("/api/incidentes/{incidenteId}/evidencias")
public class EvidenciaController {

    private final EvidenciaService servicio;

    public EvidenciaController(EvidenciaService servicio) {
        this.servicio = servicio;
    }

    @PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAuthority('PERM_EVIDENCIAS_GESTIONAR')")
    public EvidenciaResponse registrar(@AuthenticationPrincipal UsuarioAutenticado actor, @PathVariable UUID incidenteId,
            @RequestPart("archivo") MultipartFile archivo) {
        if (archivo.getSize() > EvidenciaValidador.MAX_BYTES) {
            throw new ApiException(HttpStatus.CONTENT_TOO_LARGE, "ARCHIVO_DEMASIADO_GRANDE",
                    "La evidencia supera el tamano maximo permitido (" + (EvidenciaValidador.MAX_BYTES / (1024 * 1024)) + " MB).");
        }
        try {
            return servicio.registrar(actor, incidenteId, archivo.getBytes(), archivo.getOriginalFilename());
        } catch (IOException e) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "ARCHIVO_INVALIDO", "No se pudo leer el archivo.");
        }
    }

    @GetMapping
    @PreAuthorize("hasAuthority('PERM_EVIDENCIAS_LEER')")
    public List<EvidenciaResponse> listar(@AuthenticationPrincipal UsuarioAutenticado actor, @PathVariable UUID incidenteId) {
        return servicio.listar(actor, incidenteId);
    }

    @GetMapping("/{id}")
    @PreAuthorize("hasAuthority('PERM_EVIDENCIAS_LEER')")
    public EvidenciaResponse obtener(@AuthenticationPrincipal UsuarioAutenticado actor, @PathVariable UUID incidenteId, @PathVariable UUID id) {
        return servicio.obtener(actor, incidenteId, id);
    }

    /** Siempre como descarga (octet-stream + attachment + nosniff + CSP sandbox): nada se interpreta ni se ejecuta en el navegador. */
    @GetMapping("/{id}/archivo")
    @PreAuthorize("hasAuthority('PERM_EVIDENCIAS_LEER')")
    public ResponseEntity<byte[]> descargar(@AuthenticationPrincipal UsuarioAutenticado actor, @PathVariable UUID incidenteId,
            @PathVariable UUID id) {
        Archivo a = servicio.descargar(actor, incidenteId, id);
        return ResponseEntity.ok()
                .contentType(MediaType.APPLICATION_OCTET_STREAM)
                .header("Content-Security-Policy", "default-src 'none'; sandbox")
                .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment().filename(a.nombre(), StandardCharsets.UTF_8).build().toString())
                .header("X-Evidencia-Sha256", a.sha256())
                .eTag("\"" + a.sha256() + "\"")
                .cacheControl(CacheControl.noStore())
                .body(a.bytes());
    }

    @PatchMapping("/{id}/estado")
    @PreAuthorize("hasAuthority('PERM_EVIDENCIAS_GESTIONAR')")
    public EvidenciaResponse cambiarEstado(@AuthenticationPrincipal UsuarioAutenticado actor, @PathVariable UUID incidenteId,
            @PathVariable UUID id, @Valid @RequestBody CambiarEstadoRequest req) {
        return servicio.cambiarEstado(actor, incidenteId, id, req.estado(), req.retencionHasta());
    }
}
