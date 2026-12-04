package com.incidesec.backend.dashboard.web;

import java.time.LocalDate;
import java.util.Set;
import java.util.stream.Collectors;

import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.incidesec.backend.dashboard.servicio.DashboardService;
import com.incidesec.backend.dashboard.web.dto.DashboardDtos.Resumen;
import com.incidesec.backend.seguridad.seguridad.UsuarioAutenticado;

/** Resumen de Inicio de la organizacion de la sesion (nunca recibe una organizacion). Cada seccion se autoriza dentro del servicio con los permisos del usuario. */
@RestController
@RequestMapping("/api/dashboard")
public class DashboardController {

    private final DashboardService servicio;

    public DashboardController(DashboardService servicio) {
        this.servicio = servicio;
    }

    @GetMapping("/resumen")
    @PreAuthorize("isAuthenticated()")
    public ResponseEntity<Resumen> resumen(@AuthenticationPrincipal UsuarioAutenticado actor, Authentication auth, @RequestParam(required = false) String periodo,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate desde,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate hasta) {
        Set<String> permisos = auth.getAuthorities().stream().map(a -> a.getAuthority()).collect(Collectors.toSet());
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(servicio.resumen(actor, permisos, periodo, desde, hasta));
    }
}
