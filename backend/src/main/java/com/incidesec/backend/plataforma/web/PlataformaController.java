package com.incidesec.backend.plataforma.web;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import com.incidesec.backend.plataforma.repositorio.PlataformaRepositorio.Admin;
import com.incidesec.backend.plataforma.repositorio.PlataformaRepositorio.OrganizacionResumen;
import com.incidesec.backend.plataforma.servicio.InvitacionService;
import com.incidesec.backend.plataforma.servicio.PlataformaService;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * API de PLATAFORMA (SUPERADMIN) y activacion publica de invitaciones. Solo existe con incidesec.plataforma.habilitada=true (V6 aplicada).
 * Nada de aqui lee contenido empresarial: organizaciones, estados y conteos. /api/invitaciones/* es publico pero limitado y con Origin.
 */
@RestController
@ConditionalOnProperty(prefix = "incidesec.plataforma", name = "habilitada", havingValue = "true")
public class PlataformaController {

    public record Credenciales(@NotBlank @Email @Size(max = 320) String correo, @NotBlank @Size(max = 128) String password,
            @Pattern(regexp = "\\d{6}") String codigo) {
        @Override
        public String toString() {
            return "Credenciales[correo=" + correo + ", password=***, codigo=***]";
        }
    }

    public record Confirmacion(@NotBlank @Email @Size(max = 320) String correo, @NotBlank @Size(max = 128) String password,
            @NotBlank @Size(max = 128) String nuevaPassword, @NotBlank @Pattern(regexp = "\\d{6}") String codigo) {
        @Override
        public String toString() {
            return "Confirmacion[correo=" + correo + ", password=***, nuevaPassword=***, codigo=***]";
        }
    }

    public record NuevaOrganizacion(@NotBlank @Size(max = 160) String nombre, @NotBlank @Size(max = 255) String dominio,
            @NotBlank @Email @Size(max = 320) String correoAdmin, @Size(max = 160) String nombreAdmin) {
    }

    public record Token(@NotBlank @Size(max = 64) String token) {
        @Override
        public String toString() {
            return "Token[***]";
        }
    }

    public record Activacion(@NotBlank @Size(max = 64) String token, @NotBlank @Size(max = 128) String password) {
        @Override
        public String toString() {
            return "Activacion[token=***, password=***]";
        }
    }

    private final PlataformaService plataforma;
    private final InvitacionService invitaciones;
    private final PlataformaSesionFilter filtro;

    public PlataformaController(PlataformaService plataforma, InvitacionService invitaciones, PlataformaSesionFilter filtro) {
        this.plataforma = plataforma;
        this.invitaciones = invitaciones;
        this.filtro = filtro;
    }

    // ---------------------------------------------------------------------------------------------- autenticacion

    @PostMapping("/api/plataforma/auth/inscribir")
    public PlataformaService.Inscripcion inscribir(@Valid @RequestBody Credenciales c, HttpServletRequest req) {
        return plataforma.inscribir(c.correo(), c.password(), req.getRemoteAddr());
    }

    @PostMapping("/api/plataforma/auth/confirmar")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void confirmar(@Valid @RequestBody Confirmacion c, HttpServletRequest req) {
        plataforma.confirmar(c.correo(), c.password(), c.nuevaPassword(), c.codigo(), req.getRemoteAddr());
    }

    @PostMapping("/api/plataforma/auth/login")
    public ResponseEntity<Map<String, String>> login(@Valid @RequestBody Credenciales c, HttpServletRequest req) {
        String token = plataforma.iniciarSesion(c.correo(), c.password(), c.codigo(), req.getRemoteAddr());
        return ResponseEntity.ok().header(HttpHeaders.SET_COOKIE, filtro.cookie(token, plataforma.segundosSesion()).toString()).body(Map.of("estado", "ACTIVA"));
    }

    @GetMapping("/api/plataforma/auth/yo")
    public Map<String, String> yo(@AuthenticationPrincipal Admin a) {
        return Map.of("correo", a.correo(), "nombre", a.nombre());
    }

    @PostMapping("/api/plataforma/auth/logout")
    public ResponseEntity<Void> logout(@AuthenticationPrincipal Admin a, HttpServletRequest req) {
        plataforma.cerrarSesion(a, (String) req.getAttribute(PlataformaSesionFilter.ATTR_TOKEN));
        return ResponseEntity.noContent().header(HttpHeaders.SET_COOKIE, filtro.cookie(null, 0).toString()).build();
    }

    // --------------------------------------------------------------------------------------------- organizaciones

    @GetMapping("/api/plataforma/organizaciones")
    public List<OrganizacionResumen> organizaciones() {
        return plataforma.organizaciones();
    }

    @PostMapping("/api/plataforma/organizaciones")
    @ResponseStatus(HttpStatus.CREATED)
    public PlataformaService.Creada crear(@AuthenticationPrincipal Admin a, @Valid @RequestBody NuevaOrganizacion n) {
        return plataforma.crearOrganizacion(a, n.nombre(), n.dominio(), n.correoAdmin(), n.nombreAdmin());
    }

    @PostMapping("/api/plataforma/organizaciones/{id}/reenviar-invitacion")
    public Map<String, Boolean> reenviar(@AuthenticationPrincipal Admin a, @PathVariable UUID id) {
        return Map.of("invitacionEnviada", plataforma.reenviarInvitacion(a, id));
    }

    /** Concede al ADMIN de la organizacion los permisos empresariales nuevos del catalogo; devuelve solo los codigos agregados (sin contenido). */
    @PostMapping("/api/plataforma/organizaciones/{id}/sincronizar-permisos")
    public Map<String, List<String>> sincronizarPermisos(@AuthenticationPrincipal Admin a, @PathVariable UUID id) {
        return Map.of("agregados", plataforma.sincronizarPermisos(a, id));
    }

    @PostMapping("/api/plataforma/organizaciones/{id}/suspender")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void suspender(@AuthenticationPrincipal Admin a, @PathVariable UUID id) {
        plataforma.fijarEstado(a, id, false);
    }

    @PostMapping("/api/plataforma/organizaciones/{id}/reactivar")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void reactivar(@AuthenticationPrincipal Admin a, @PathVariable UUID id) {
        plataforma.fijarEstado(a, id, true);
    }

    // ------------------------------------------------------------------------------------- invitaciones (publico)

    @PostMapping("/api/invitaciones/validar")
    public InvitacionService.Datos validar(@Valid @RequestBody Token t, HttpServletRequest req) {
        return invitaciones.validar(t.token(), req.getRemoteAddr());
    }

    @PostMapping("/api/invitaciones/aceptar")
    public InvitacionService.Datos aceptar(@Valid @RequestBody Activacion t, HttpServletRequest req) {
        return invitaciones.aceptar(t.token(), t.password(), req.getRemoteAddr());
    }
}
