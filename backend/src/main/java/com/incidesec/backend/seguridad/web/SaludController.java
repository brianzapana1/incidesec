package com.incidesec.backend.seguridad.web;

import java.util.Map;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Sonda de vida para el proveedor de hosting (health check). Publica a proposito y MINIMA: no toca la base de datos (una base gratuita que se suspende no
 * debe despertarse con cada sonda), no informa version, configuracion ni capacidades. Las capacidades reales (IA, correo, Wazuh) las informa
 * /api/capacidades, que exige sesion.
 */
@RestController
@RequestMapping("/api/salud")
public class SaludController {

    @GetMapping
    public Map<String, String> salud() {
        return Map.of("estado", "UP");
    }
}
