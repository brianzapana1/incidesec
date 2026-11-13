package com.incidesec.backend.ia.web;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Set;
import java.util.Map;
import java.util.UUID;
import java.util.function.Supplier;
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
import com.incidesec.backend.seguridad.seguridad.SesionAutenticador;
import com.incidesec.backend.seguridad.seguridad.SesionCookies;
import com.incidesec.backend.seguridad.seguridad.UsuarioAutenticado;
import com.incidesec.backend.seguridad.web.ApiException;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import tools.jackson.databind.ObjectMapper;

/**
 * Asistente conversacional (LLM + RAG). Exige IA_USAR e INCIDENTES_LEER; los demas permisos (riesgos, evidencias, senales) solo amplian lo
 * que se recupera. Las conversaciones son privadas de su autor. Ningun endpoint recibe organizacionId ni usuarioId.
 */
@RestController
@RequestMapping("/api/ia")
public class ChatController {

    private final ChatService servicio;
    private final SesionAutenticador autenticador;
    private final SesionCookies cookies;
    private final ObjectMapper json;

    public ChatController(ChatService servicio, SesionAutenticador autenticador, SesionCookies cookies, ObjectMapper json) {
        this.servicio = servicio;
        this.autenticador = autenticador;
        this.cookies = cookies;
        this.json = json;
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
        return servicio.preguntar(actor, id, req.pregunta(), req.idioma(), permisos(auth), req.pagina());
    }

    /**
     * Respuesta EN VIVO (D-IA-33): POST autenticado con CSRF (mismos filtros que cualquier POST), cuerpo NDJSON con eventos
     * {"tipo":"fragmento","texto"}, y al final {"tipo":"fin","respuesta":Respuesta} (texto verificado y guardado) o {"tipo":"error",...}.
     * Un error antes del primer fragmento responde con el estado HTTP normal. Si el cliente corta la conexion (Detener), el proveedor deja
     * de generar y no se guarda nada. La sesion y los permisos se revalidan con la misma logica del filtro de autenticacion.
     */
    @PostMapping("/conversaciones/{id}/mensajes/flujo")
    @PreAuthorize("hasAuthority('PERM_IA_USAR') and hasAuthority('PERM_INCIDENTES_LEER')")
    public void preguntarEnVivo(@AuthenticationPrincipal UsuarioAutenticado actor, Authentication auth, @PathVariable UUID id,
            @Valid @RequestBody ChatDtos.PreguntaRequest req, HttpServletRequest pedido, HttpServletResponse res) throws IOException {
        // mismo origen del token que uso el filtro de autenticacion (cookie o, solo en laboratorio, Bearer)
        String cabecera = pedido.getHeader("Authorization");
        String token = Boolean.TRUE.equals(pedido.getAttribute(SesionCookies.ATTR_VIA_COOKIE)) || cabecera == null || cabecera.length() < 8
                ? cookies.leer(pedido).orElse(null) : cabecera.substring(7).trim();
        Supplier<Set<String>> vigentes = () -> token == null ? null : autenticador.autenticar(token)
                .filter(a -> a.getPrincipal() instanceof UsuarioAutenticado u && u.sesionId().equals(actor.sesionId()))
                .map(ChatController::permisos).orElse(null);
        boolean[] abierto = { false };
        try {
            ChatDtos.Respuesta r = servicio.preguntarEnVivo(actor, id, req.pregunta(), req.idioma(), permisos(auth), vigentes,
                    texto -> evento(res, abierto, Map.of("tipo", "fragmento", "texto", texto)), () -> evento(res, abierto, Map.of("tipo", "latido")), req.pagina());
            evento(res, abierto, Map.of("tipo", "fin", "respuesta", r));
        } catch (ApiException e) {
            if (!abierto[0]) throw e; // nada enviado: respuesta de error HTTP normal
            evento(res, abierto, Map.of("tipo", "error", "codigo", e.getCodigo(), "mensaje", e.getMessage()));
        } catch (UncheckedIOException e) {
            // el cliente cerro la conexion (Detener, cambio de pagina, red): no hay a quien responder y no se guardo nada
        }
    }

    /** Una linea NDJSON por evento, enviada de inmediato (sin acumular en el servidor ni en un proxy que respete X-Accel-Buffering). */
    private void evento(HttpServletResponse res, boolean[] abierto, Map<String, Object> e) {
        try {
            if (!abierto[0]) {
                res.setStatus(200);
                res.setContentType("application/x-ndjson");
                res.setCharacterEncoding(StandardCharsets.UTF_8.name());
                res.setHeader("Cache-Control", "no-cache, no-transform");
                res.setHeader("X-Accel-Buffering", "no");
                abierto[0] = true;
            }
            res.getOutputStream().write(json.writeValueAsBytes(e));
            res.getOutputStream().write('\n');
            res.flushBuffer();
        } catch (IOException x) {
            throw new UncheckedIOException(x);
        }
    }

    @PostMapping("/conversaciones/{id}/cerrar")
    @PreAuthorize("hasAuthority('PERM_IA_USAR') and hasAuthority('PERM_INCIDENTES_LEER')")
    public ChatDtos.Conversacion cerrar(@AuthenticationPrincipal UsuarioAutenticado actor, @PathVariable UUID id) {
        return servicio.cerrar(actor, id);
    }
}
