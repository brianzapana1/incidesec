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

import com.incidesec.backend.ia.servicio.ChatService;
import com.incidesec.backend.ia.web.dto.ChatDtos;
import com.incidesec.backend.seguridad.seguridad.UsuarioAutenticado;

import jakarta.validation.Valid;

/**
 * Asistente conversacional (LLM + RAG). Exige IA_USAR e INCIDENTES_LEER; los demas permisos (riesgos, evidencias, senales) solo amplian lo
 * que se recupera. Las conversaciones son privadas de su autor. Ningun endpoint recibe organizacionId ni usuarioId.
 */
@RestController
@RequestMapping("/api/ia")
public class ChatController {

    private final ChatService servicio;

    public ChatController(ChatService servicio) {
        this.servicio = servicio;
    }

    private static Set<String> permisos(Authentication auth) {
        return auth.getAuthorities().stream().map(a -> a.getAuthority()).filter(a -> a.startsWith("PERM_")).map(a -> a.substring(5))
                .collect(Collectors.toUnmodifiableSet());
    }

    @GetMapping("/chat/estado")
    @PreAuthorize("hasAuthority('PERM_IA_USAR')")
    public ChatDtos.EstadoChat estado() {
        return servicio.estado();
    }

    @GetMapping("/conversaciones")
    @PreAuthorize("hasAuthority('PERM_IA_USAR') and hasAuthority('PERM_INCIDENTES_LEER')")
    public List<ChatDtos.Conversacion> listar(@AuthenticationPrincipal UsuarioAutenticado actor) {
        return servicio.listar(actor);
    }

    @PostMapping("/conversaciones")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAuthority('PERM_IA_USAR') and hasAuthority('PERM_INCIDENTES_LEER')")
    public ChatDtos.Conversacion crear(@AuthenticationPrincipal UsuarioAutenticado actor, @Valid @RequestBody ChatDtos.CrearConversacionRequest req) {
        return servicio.crear(actor, req.titulo(), req.incidenteId());
    }

    @GetMapping("/conversaciones/{id}/mensajes")
    @PreAuthorize("hasAuthority('PERM_IA_USAR') and hasAuthority('PERM_INCIDENTES_LEER')")
    public List<ChatDtos.Mensaje> mensajes(@AuthenticationPrincipal UsuarioAutenticado actor, Authentication auth, @PathVariable UUID id) {
        return servicio.mensajes(actor, id, permisos(auth));
    }

    @PostMapping("/conversaciones/{id}/mensajes")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAuthority('PERM_IA_USAR') and hasAuthority('PERM_INCIDENTES_LEER')")
    public ChatDtos.Respuesta preguntar(@AuthenticationPrincipal UsuarioAutenticado actor, Authentication auth, @PathVariable UUID id,
            @Valid @RequestBody ChatDtos.PreguntaRequest req) {
        return servicio.preguntar(actor, id, req.pregunta(), req.idioma(), permisos(auth));
    }

    @PostMapping("/conversaciones/{id}/cerrar")
    @PreAuthorize("hasAuthority('PERM_IA_USAR') and hasAuthority('PERM_INCIDENTES_LEER')")
    public ChatDtos.Conversacion cerrar(@AuthenticationPrincipal UsuarioAutenticado actor, @PathVariable UUID id) {
        return servicio.cerrar(actor, id);
    }
}
