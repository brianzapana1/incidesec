package com.incidesec.backend.notificaciones.servicio;

import java.util.Arrays;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import com.incidesec.backend.notificaciones.repositorio.NotificacionRepositorio;
import com.incidesec.backend.notificaciones.repositorio.NotificacionRepositorio.Correo;
import com.incidesec.backend.notificaciones.repositorio.NotificacionRepositorio.Destinatario;
import com.incidesec.backend.seguridad.Permisos;
import com.incidesec.backend.seguridad.config.SeguridadProperties;
import com.incidesec.backend.seguridad.mfa.MfaMailer;
import com.incidesec.backend.seguridad.mfa.SmtpMfaMailer;
import com.incidesec.backend.seguridad.servicio.AuditoriaService;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Aviso urgente por correo. APAGADO por defecto (INCIDESEC_NOTIFICACIONES_CORREO=true lo enciende; exige el SMTP saliente del OTP).
 * Cola persistente sobre la tabla notificaciones (filas canal EMAIL): por cada aviso interno SENAL_RELEVANTE sin leer con prioridad en
 * correo-prioridades nace una fila EMAIL (idempotente) y este componente la envia con reintentos (espera doble por intento, tope 60 min,
 * hasta max_intentos). Entrega "al menos una vez": si el proceso cae entre el envio y el registro, el correo puede repetirse.
 *
 * El mensaje NO lleva titulo ni contenido de la alerta (vienen de una fuente externa y el correo sale de la organizacion): solo la
 * prioridad y un enlace que exige iniciar sesion. Destinatario, permiso y senal se comprueban de nuevo al enviar. Sin transaccion propia
 * a proposito: no se mantiene una transaccion abierta mientras se habla con el SMTP.
 * shortcut: sin preferencias por usuario (el esquema no tiene donde guardarlas); el idioma es el de la organizacion.
 */
@Component
@ConditionalOnProperty(name = "incidesec.notificaciones.correo", havingValue = "true")
public class CorreoAvisos {

    private static final Logger log = LoggerFactory.getLogger(CorreoAvisos.class);
    private static final JsonMapper JSON = JsonMapper.builder().build();
    private static final Pattern ENLACE = Pattern.compile("/(senales|incidentes)/[0-9a-f]{8}(-[0-9a-f]{4}){3}-[0-9a-f]{12}|/correo/retenidos(\\?(senal|orden)=[0-9a-f]{8}(-[0-9a-f]{4}){3}-[0-9a-f]{12})?");
    /** Avisos de eventos que tambien salen por correo (subtipos de EventosNotificacion). No lleva INCIDENTE_REGISTRADO: quien lo registra ya lo sabe. */
    static final Set<String> EVENTOS_POR_CORREO = Set.of("CORREO_RETENIDO", "INCIDENTE_AUTOMATICO", "SOLICITUD_LIBERACION", "LIBERACION_DECIDIDA", "INCIDENTE_ASIGNADO");
    private static final Map<String, String[]> TEXTO_EVENTO = Map.of(
            "CORREO_RETENIDO", new String[] { "un correo quedo retenido y requiere revision", "an email was held and needs review" },
            "INCIDENTE_AUTOMATICO", new String[] { "se creo un incidente automatico pendiente de confirmacion humana", "an automatic incident was created and awaits human confirmation" },
            "SOLICITUD_LIBERACION", new String[] { "hay una solicitud de liberacion de correo pendiente de su decision", "there is an email release request waiting for your decision" },
            "LIBERACION_DECIDIDA", new String[] { "se resolvio su solicitud de liberacion de correo", "your email release request was resolved" },
            "INCIDENTE_ASIGNADO", new String[] { "se le asigno un incidente", "an incident was assigned to you" });
    private static final Pattern URL_PUBLICA = Pattern.compile("https://[A-Za-z0-9.-]+(:\\d{1,5})?|http://(localhost|127\\.0\\.0\\.1)(:\\d{1,5})?");
    private static final Map<String, String> PRIORIDAD_EN = Map.of("CRITICA", "CRITICAL", "ALTA", "HIGH", "MEDIA", "MEDIUM");
    static final int LOTE = 20;

    private final NotificacionRepositorio repo;
    private final AuditoriaService auditoria;
    private final JavaMailSender sender;
    private final String remitente;
    private final String urlPublica;
    private final boolean capturaLocal;
    private final Set<String> prioridades;
    private final int horas;
    private final String instancia = "correo-" + UUID.randomUUID();

    @Autowired
    CorreoAvisos(NotificacionRepositorio repo, AuditoriaService auditoria, ObjectProvider<JavaMailSender> sender, MfaMailer mfa, SeguridadProperties props,
            @Value("${incidesec.plataforma.url-publica:}") String urlPublica, @Value("${incidesec.notificaciones.correo-prioridades:CRITICA}") String prioridades,
            @Value("${incidesec.notificaciones.ventana-horas:24}") int horas) {
        this(repo, auditoria, sender.getIfAvailable(), props.mfa().remitente(), urlPublica, mfa.capturaLocal(), prioridades, horas);
    }

    /** capturaLocal: el SMTP es Mailpit de laboratorio; solo entonces se envia a dominios reservados para pruebas (.example, .test). */
    public CorreoAvisos(NotificacionRepositorio repo, AuditoriaService auditoria, JavaMailSender sender, String remitente, String urlPublica, boolean capturaLocal,
            String prioridades, int horas) {
        if (sender == null) throw new IllegalStateException("incidesec.notificaciones.correo=true exige el SMTP saliente (SPRING_MAIL_HOST).");
        repo.prohibirBaseDeDesarrollo();
        String dominio = remitente == null ? "" : remitente.substring(remitente.lastIndexOf('@') + 1);
        // Con un SMTP real, el remitente de ejemplo (noreply@incidesec.local) haria que cada aviso agotara sus intentos rechazado.
        if (!capturaLocal && (SmtpMfaMailer.reservado(dominio) || dominio.endsWith(".local"))) {
            throw new IllegalStateException("incidesec.notificaciones.correo=true exige un remitente real (INCIDESEC_MFA_REMITENTE).");
        }
        String url = urlPublica == null ? "" : urlPublica.trim().replaceAll("/+$", "");
        // Como en la plataforma: la URL de los enlaces se configura, nunca se deriva de la cabecera Host.
        if (!url.isEmpty() && !URL_PUBLICA.matcher(url).matches()) throw new IllegalStateException("incidesec.plataforma.url-publica debe ser https://host (o http://localhost).");
        this.prioridades = Arrays.stream(prioridades.split(",")).map(String::trim).filter(p -> !p.isEmpty()).collect(Collectors.toUnmodifiableSet());
        if (this.prioridades.isEmpty() || !PRIORIDAD_EN.keySet().containsAll(this.prioridades)) {
            throw new IllegalStateException("incidesec.notificaciones.correo-prioridades admite CRITICA, ALTA y MEDIA.");
        }
        this.repo = repo;
        this.auditoria = auditoria;
        this.sender = sender;
        this.remitente = remitente;
        this.urlPublica = url;
        this.capturaLocal = capturaLocal;
        this.horas = Math.max(1, Math.min(horas, 168));
    }

    @Scheduled(initialDelayString = "${incidesec.notificaciones.revision-ms:60000}", fixedDelayString = "${incidesec.notificaciones.revision-ms:60000}")
    void ciclo() {
        try {
            encolar();
            int n = despachar();
            if (n > 0) log.info("notificaciones: {} correos de aviso aceptados por el SMTP", n);
        } catch (RuntimeException e) {
            log.warn("notificaciones: el ciclo de correo fallo ({}); se reintenta en el siguiente", e.getClass().getSimpleName());
        }
    }

    public int encolar() {
        return repo.encolarCorreos(prioridades, horas) + repo.encolarCorreosEventos(EVENTOS_POR_CORREO, horas);
    }

    /** Envia un lote. Devuelve cuantos acepto el SMTP (aceptado no es entregado al buzon). */
    public int despachar() {
        int enviados = 0;
        for (Correo c : repo.tomarCorreos(instancia, LOTE)) {
            try {
                if (enviar(c)) enviados++;
            } catch (RuntimeException e) {
                // Un fallo en una fila no deja sin atender el resto del lote ya tomado; la fila se reintenta como cualquier otro fallo.
                log.warn("notificaciones: fallo interno al procesar un correo de aviso ({})", e.getClass().getSimpleName());
                repo.cerrarCorreo(c.id(), instancia, "FALLIDA", "ERROR_INTERNO", espera(c));
            }
        }
        return enviados;
    }

    private static int espera(Correo c) {
        return Math.min(60, 1 << Math.min(c.intentos(), 6));
    }

    private boolean enviar(Correo c) {
        JsonNode d = JSON.readTree(c.contenido());
        String prioridad = d.path("prioridad").asString("");
        // Los mismos permisos que exigio la regla al crear el aviso: quien deja de revisar senales deja de recibir "revise la senal".
        String subtipo = d.path("subtipo").asString("");
        boolean evento = EVENTOS_POR_CORREO.contains(subtipo);
        Optional<Destinatario> dest = evento
                ? repo.destinatarioEvento(c.org(), c.usuario(), Set.of(d.path("permiso").asString("")))
                : uuid(d.path("senalId").asString(""))
                        .flatMap(senal -> repo.destinatario(c.org(), c.usuario(), Stream.of(d.path("permiso").asString(""), Permisos.SENALES_REVISAR).collect(Collectors.toSet()), senal));
        if (dest.isEmpty() || !PRIORIDAD_EN.containsKey(prioridad)) {
            cerrar(c, "CANCELADA", "YA_NO_CORRESPONDE", 0); // usuario u organizacion inactivos, permiso retirado o senal ya atendida
            return false;
        }
        String correo = dest.get().correo();
        if (!capturaLocal && SmtpMfaMailer.reservado(correo.substring(correo.lastIndexOf('@') + 1))) {
            cerrar(c, "CANCELADA", "SMTP_DESTINO_RESERVADO", 0); // cuentas de prueba: por un SMTP real solo generarian rebotes
            return false;
        }
        String enlace = d.path("enlace").asString("");
        try {
            String link = ENLACE.matcher(enlace).matches() ? enlace : null;
            sender.send(evento ? mensajeEvento(correo, dest.get().idioma(), subtipo, link) : mensaje(correo, dest.get().idioma(), prioridad, link));
        } catch (RuntimeException e) {
            // Nunca el texto del servidor SMTP: podria traer direcciones. Solo un codigo estable.
            cerrar(c, "FALLIDA", SmtpMfaMailer.clasificar(e), espera(c));
            return false;
        }
        cerrar(c, "ENVIADA", null, 0);
        return true;
    }

    private void cerrar(Correo c, String estado, String codigo, int minutos) {
        repo.cerrarCorreo(c.id(), instancia, estado, codigo, minutos);
        if (estado.equals("FALLIDA")) log.warn("notificaciones: correo de aviso RECHAZADO codigo={} intento={}/{}", codigo, c.intentos(), c.maxIntentos());
        // Se audita el resultado final de cada correo (sin direccion ni contenido), no cada reintento.
        if (estado.equals("FALLIDA") && c.intentos() < c.maxIntentos()) return;
        try {
            auditoria.registrarDetalle(c.org(), null, "NOTIFICACION_CORREO_" + estado, "notificacion", c.id(),
                    codigo == null ? Map.of("intentos", String.valueOf(c.intentos())) : Map.of("intentos", String.valueOf(c.intentos()), "codigo", codigo));
        } catch (RuntimeException e) {
            // El estado de la fila ya quedo guardado: la falta del evento se deja en el registro en vez de abandonar el lote.
            log.error("notificaciones: no se pudo auditar NOTIFICACION_CORREO_{} ({})", estado, e.getClass().getSimpleName());
        }
    }

    /** Aviso de un evento operativo: sin asunto ni cuerpo del correo ni datos de la alerta; solo que algo requiere atencion y un enlace que exige iniciar sesion. */
    private SimpleMailMessage mensajeEvento(String correo, String idioma, String subtipo, String enlace) {
        boolean en = idioma != null && idioma.toLowerCase(Locale.ROOT).startsWith("en");
        String[] t = TEXTO_EVENTO.get(subtipo);
        SimpleMailMessage m = new SimpleMailMessage();
        m.setFrom(remitente);
        m.setTo(correo);
        String donde = enlace == null || urlPublica.isEmpty() ? null : urlPublica + enlace;
        if (en) {
            m.setSubject("IncideSec: notice - " + t[1]);
            m.setText("IncideSec notice: " + t[1] + ".\n\n" + (donde == null ? "Sign in to IncideSec and open the notification bell." : "Open it here (you will be asked to sign in):\n" + donde)
                    + "\n\nThis message does not include the content of any email or alert.");
        } else {
            m.setSubject("IncideSec: aviso - " + t[0]);
            m.setText("Aviso de IncideSec: " + t[0] + ".\n\n" + (donde == null ? "Inicie sesion en IncideSec y abra la campana de notificaciones." : "Abralo aqui (se le pedira iniciar sesion):\n" + donde)
                    + "\n\nEste mensaje no incluye el contenido de ningun correo ni alerta.");
        }
        return m;
    }

    private SimpleMailMessage mensaje(String correo, String idioma, String prioridad, String enlace) {
        boolean en = idioma != null && idioma.toLowerCase(Locale.ROOT).startsWith("en");
        SimpleMailMessage m = new SimpleMailMessage();
        m.setFrom(remitente);
        m.setTo(correo);
        String donde = enlace == null || urlPublica.isEmpty() ? null : urlPublica + enlace;
        if (en) {
            String p = PRIORIDAD_EN.get(prioridad);
            m.setSubject("IncideSec: " + p + " priority signal pending review");
            m.setText("A security signal is pending review in IncideSec.\n\nReview priority: " + p
                    + ". This is the technical priority reported by the source (Wazuh): it is not business risk and it is not a confirmed incident.\n\n"
                    + (donde == null ? "Sign in to IncideSec and open the notification bell." : "Review it here (you will be asked to sign in):\n" + donde)
                    + "\n\nThis message does not include the content of the alert. If you do not review signals in IncideSec, tell your administrator.");
        } else {
            m.setSubject("IncideSec: senal de prioridad " + prioridad + " pendiente de revision");
            m.setText("Hay una senal de seguridad pendiente de revision en IncideSec.\n\nPrioridad de revision: " + prioridad
                    + ". Es la prioridad tecnica que informa la fuente (Wazuh): no es el riesgo para el negocio ni un incidente confirmado.\n\n"
                    + (donde == null ? "Inicie sesion en IncideSec y abra la campana de notificaciones." : "Revisela aqui (se le pedira iniciar sesion):\n" + donde)
                    + "\n\nEste mensaje no incluye el contenido de la alerta. Si usted no revisa senales en IncideSec, avise a su administrador.");
        }
        return m;
    }

    private static Optional<UUID> uuid(String s) {
        try {
            return Optional.of(UUID.fromString(s));
        } catch (IllegalArgumentException e) {
            return Optional.empty();
        }
    }
}
