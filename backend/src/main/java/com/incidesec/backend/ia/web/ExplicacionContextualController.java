package com.incidesec.backend.ia.web;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.Set;
import java.util.function.Supplier;
import java.util.stream.Collectors;

import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.incidesec.backend.ia.servicio.ExplicacionContextualService;
import com.incidesec.backend.ia.web.dto.ContextualDtos;
import com.incidesec.backend.seguridad.seguridad.SesionAutenticador;
import com.incidesec.backend.seguridad.seguridad.SesionCookies;
import com.incidesec.backend.seguridad.seguridad.UsuarioAutenticado;
import com.incidesec.backend.seguridad.web.ApiException;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import tools.jackson.databind.ObjectMapper;

/**
 * Nexo contextual: una solicitud, una explicacion en NDJSON ({"tipo":"inicio"}, {"tipo":"fragmento","texto"}, {"tipo":"fin","texto","modelo"} o {"tipo":"error"}).
 * Sin conversaciones ni historial. Mismas defensas que el chat en vivo: sesion y CSRF del filtro comun, revalidacion cada 2 s y corte si el cliente se desconecta.
 */
@RestController
@RequestMapping("/api/ia/contexto")
public class ExplicacionContextualController {

    private final ExplicacionContextualService servicio;
    private final SesionAutenticador autenticador;
    private final SesionCookies cookies;
    private final ObjectMapper json;

    public ExplicacionContextualController(ExplicacionContextualService servicio, SesionAutenticador autenticador, SesionCookies cookies, ObjectMapper json) {
        this.servicio = servicio;
        this.autenticador = autenticador;
        this.cookies = cookies;
        this.json = json;
    }

    private static Set<String> permisos(Authentication auth) {
        return auth.getAuthorities().stream().map(a -> a.getAuthority()).filter(a -> a.startsWith("PERM_")).map(a -> a.substring(5)).collect(Collectors.toUnmodifiableSet());
    }

    @PostMapping("/explicar")
    @PreAuthorize("hasAuthority('PERM_IA_USAR')")
    public void explicar(@AuthenticationPrincipal UsuarioAutenticado actor, Authentication auth, @Valid @RequestBody ContextualDtos.ExplicarRequest req,
            HttpServletRequest pedido, HttpServletResponse res) throws IOException {
        String cabecera = pedido.getHeader("Authorization");
        String token = Boolean.TRUE.equals(pedido.getAttribute(SesionCookies.ATTR_VIA_COOKIE)) || cabecera == null || cabecera.length() < 8
                ? cookies.leer(pedido).orElse(null) : cabecera.substring(7).trim();
        Supplier<Set<String>> vigentes = () -> token == null ? null : autenticador.autenticar(token)
                .filter(a -> a.getPrincipal() instanceof UsuarioAutenticado u && u.sesionId().equals(actor.sesionId())).map(ExplicacionContextualController::permisos).orElse(null);
        boolean[] abierto = { false };
        try {
            var r = servicio.explicar(actor, permisos(auth), req, vigentes, texto -> evento(res, abierto, Map.of("tipo", "fragmento", "texto", texto)),
                    () -> evento(res, abierto, Map.of("tipo", "latido")));
            evento(res, abierto, Map.of("tipo", "fin", "texto", r.texto(), "modelo", r.modelo() == null ? "" : r.modelo(), "solicitud", r.solicitud().toString()));
        } catch (ApiException e) {
            if (!abierto[0]) throw e; // nada enviado: error HTTP normal
            evento(res, abierto, Map.of("tipo", "error", "codigo", e.getCodigo(), "mensaje", e.getMessage()));
        } catch (UncheckedIOException e) {
            // el cliente cerro el popover: no hay a quien responder; el servicio ya audito la cancelacion
        }
    }

    /** El navegador va a mostrar una explicacion guardada en su cache de sesion: revalida permisos y recurso y audita la reutilizacion, sin ejecutar el modelo. */
    @PostMapping("/reutilizada")
    @PreAuthorize("hasAuthority('PERM_IA_USAR')")
    public org.springframework.http.ResponseEntity<Void> reutilizada(@AuthenticationPrincipal UsuarioAutenticado actor, Authentication auth, @Valid @RequestBody ContextualDtos.ExplicarRequest req) {
        servicio.reutilizar(actor, permisos(auth), req);
        return org.springframework.http.ResponseEntity.noContent().build();
    }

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
}
