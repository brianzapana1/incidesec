package com.incidesec.backend.seguridad.web;

import java.util.ArrayList;
import java.util.List;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.env.Environment;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Capacidades externas segun la CONFIGURACION del despliegue (sin llamadas de red, sin secretos, sin rutas ni URLs): permite a la interfaz decir la verdad
 * cuando el despliegue cloud no tiene IA, Nexo, correo o Wazuh conectados, en vez de mostrar acciones que no pueden funcionar. Requiere sesion (cualquier usuario).
 * El estado EN VIVO del servicio de IA sigue en /api/ia/estado. «NO_CONFIGURADO» no significa fallo: significa que este despliegue no lo incluye.
 */
@RestController
@RequestMapping("/api/capacidades")
public class CapacidadesController {

    public record Capacidad(String codigo, String estado) {
    }

    public record CapacidadesResponse(String entorno, List<Capacidad> capacidades) {
    }

    private final Environment env;
    private final boolean ia, llm, evaluacionCorreo, wazuhPull, notificacionesCorreo, totp, otpCorreo, almacenEfimero;
    private final boolean evidenciasConfiguradas;
    private final String smtpHost;

    public CapacidadesController(Environment env, @Value("${incidesec.ia.habilitada:false}") boolean ia, @Value("${incidesec.llm.habilitado:false}") boolean llm,
            @Value("${incidesec.correo.evaluacion.habilitada:false}") boolean evaluacionCorreo,
            @Value("${incidesec.integraciones.wazuh.pull-habilitado:false}") boolean wazuhPull,
            @Value("${incidesec.notificaciones.correo:false}") boolean notificacionesCorreo, @Value("${incidesec.seguridad.mfa.totp-disponible:false}") boolean totp,
            @Value("${incidesec.seguridad.mfa.correo-disponible:false}") boolean otpCorreo, @Value("${incidesec.evidencias.efimero:false}") boolean almacenEfimero,
            @Value("${incidesec.evidencias.directorio:}") String evidenciasDir, @Value("${spring.mail.host:}") String smtpHost) {
        this.env = env;
        this.ia = ia;
        this.llm = llm;
        this.evaluacionCorreo = evaluacionCorreo;
        this.wazuhPull = wazuhPull;
        this.notificacionesCorreo = notificacionesCorreo;
        this.totp = totp;
        this.otpCorreo = otpCorreo;
        this.almacenEfimero = almacenEfimero;
        this.evidenciasConfiguradas = !evidenciasDir.isBlank();
        this.smtpHost = smtpHost;
    }

    private static String estado(boolean activa) {
        return activa ? "CONFIGURADO" : "NO_CONFIGURADO";
    }

    @GetMapping
    public CapacidadesResponse capacidades() {
        List<Capacidad> c = new ArrayList<>();
        c.add(new Capacidad("IA_CLASIFICACION", estado(ia)));
        c.add(new Capacidad("NEXO_ASISTENTE", estado(llm)));
        c.add(new Capacidad("EVALUACION_CORREO", estado(evaluacionCorreo)));
        c.add(new Capacidad("WAZUH_PULL", estado(wazuhPull)));
        c.add(new Capacidad("NOTIFICACIONES_CORREO", estado(notificacionesCorreo && !smtpHost.isBlank())));
        c.add(new Capacidad("MFA_TOTP", estado(totp)));
        c.add(new Capacidad("MFA_CORREO", estado(otpCorreo && !smtpHost.isBlank())));
        c.add(new Capacidad("ALMACEN_EVIDENCIAS", !evidenciasConfiguradas ? "NO_CONFIGURADO" : almacenEfimero ? "EFIMERO" : "CONFIGURADO"));
        String entorno = env.acceptsProfiles(org.springframework.core.env.Profiles.of("cloud")) ? "CLOUD" : env.acceptsProfiles(org.springframework.core.env.Profiles.of("test")) ? "LABORATORIO" : "LOCAL";
        return new CapacidadesResponse(entorno, List.copyOf(c));
    }
}
