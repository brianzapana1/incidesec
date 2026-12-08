package com.incidesec.backend.notificaciones.servicio;

import java.util.Map;
import java.util.Set;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import com.incidesec.backend.notificaciones.repositorio.NotificacionRepositorio;
import com.incidesec.backend.seguridad.Permisos;

/**
 * Avisos internos de eventos operativos (correo retenido, incidentes, solicitudes de liberacion). Un aviso solo lleva el subtipo, la prioridad y un enlace
 * interno: nunca el asunto, el cuerpo ni datos de la alerta. Se emite DESPUES de confirmar la transaccion del hecho (si el hecho se revierte no hay aviso) y un
 * fallo aqui nunca interrumpe el flujo principal: se registra y se sigue. Destinatarios por permiso en la misma organizacion (no se avisa a todos los usuarios);
 * idempotente por clave de evento. El correo de aviso (CorreoAvisos) toma estas filas cuando esta habilitado.
 */
@Component
public class EventosNotificacion {

    private static final Logger log = LoggerFactory.getLogger(EventosNotificacion.class);

    public static final String CORREO_RETENIDO = "CORREO_RETENIDO";
    public static final String INCIDENTE_REGISTRADO = "INCIDENTE_REGISTRADO";
    public static final String INCIDENTE_AUTOMATICO = "INCIDENTE_AUTOMATICO";
    public static final String INCIDENTE_ASIGNADO = "INCIDENTE_ASIGNADO";
    public static final String SOLICITUD_LIBERACION = "SOLICITUD_LIBERACION";
    public static final String LIBERACION_DECIDIDA = "LIBERACION_DECIDIDA";

    private static final tools.jackson.databind.json.JsonMapper JSON_DATOS = tools.jackson.databind.json.JsonMapper.builder().build();
    private final NotificacionRepositorio repo;
    /**
     * Transaccion PROPIA (REQUIRES_NEW) para el INSERT del aviso. En afterCommit el recurso JDBC del hecho sigue enlazado: sin esto el INSERT corria en la transaccion ya
     * confirmada y solo se persistia de rebote al restablecer el autocommit (el comportamiento documentado de Spring, no una garantia). Opcional: sin el (pruebas unitarias) se usa el repositorio directo.
     */
    private org.springframework.transaction.support.TransactionTemplate propia;

    public EventosNotificacion(NotificacionRepositorio repo) {
        this.repo = repo;
    }

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    void setTransacciones(org.springframework.transaction.PlatformTransactionManager tm) {
        var t = new org.springframework.transaction.support.TransactionTemplate(tm);
        t.setPropagationBehavior(org.springframework.transaction.TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        this.propia = t;
    }

    /** Correo que queda retenido (o incierto): avisa a quien puede solicitar o aprobar su liberacion. */
    public void correoRetenido(UUID org, UUID evaluacion, boolean altaSospecha) {
        correoRetenido(org, evaluacion, null, altaSospecha);
    }

    /** Con la senal, el enlace lleva a la fila exacta del mensaje (la pantalla la localiza por identificador y la resalta). */
    public void correoRetenido(UUID org, UUID evaluacion, UUID senal, boolean altaSospecha) {
        correoRetenido(org, evaluacion, senal, altaSospecha, null, null);
    }

    /** clasificacion: lo que IA 1 predijo (PHISHING, SPAM, LEGITIMO) o ABSTIENE; motivo: INTERNO_NO_VERIFICABLE, POLITICA_RETENER... Solo es una sospecha para revision humana. */
    public void correoRetenido(UUID org, UUID evaluacion, UUID senal, boolean altaSospecha, String clasificacion, String motivo) {
        emitir(org, CORREO_RETENIDO, altaSospecha ? "ALTA" : "MEDIA", senal == null ? "/correo/retenidos" : "/correo/retenidos?senal=" + senal, Permisos.CORREO_LIBERAR_SOLICITAR,
                Set.of(Permisos.CORREO_LIBERAR_SOLICITAR), "CR:" + evaluacion, null, null, () -> {
                    Map<String, String> d = new java.util.LinkedHashMap<>();
                    poner(d, "clasificacion", clasificacion);
                    poner(d, "motivo", motivo);
                    return d;
                });
    }

    /** Incidente registrado a mano: avisa a quien asigna incidentes (responsables), no a quien lo registro. */
    public void incidenteRegistrado(UUID org, UUID incidente, UUID autor) {
        emitir(org, INCIDENTE_REGISTRADO, "MEDIA", "/incidentes/" + incidente, Permisos.INCIDENTES_LEER, Set.of(Permisos.INCIDENTES_LEER, Permisos.INCIDENTES_ASIGNAR),
                "IR:" + incidente, null, autor, () -> datosIncidente(org, incidente));
    }

    /** Incidente creado por el sistema (correo bloqueado o Wazuh): pendiente de confirmacion humana. */
    public void incidenteAutomatico(UUID org, UUID incidente) {
        incidenteAutomatico(org, incidente, null, null, null);
    }

    /**
     * Con datos reales y autorizados: motivo (FALLOS_AUTENTICACION_REPETIDOS, DEFENDER_DETECCION o IA), equipo supervisado y, si lo hay, la amenaza que informo el antivirus. Los textos los construyen
     * plantillas deterministas de la interfaz (sin Nexo); nunca se inventa un dato ausente.
     */
    public void incidenteAutomatico(UUID org, UUID incidente, String motivo, String equipo, String amenaza) {
        emitir(org, INCIDENTE_AUTOMATICO, "ALTA", "/incidentes/" + incidente, Permisos.INCIDENTES_LEER, Set.of(Permisos.INCIDENTES_LEER, Permisos.INCIDENTES_ASIGNAR),
                "IA:" + incidente, null, null, () -> {
                    Map<String, String> d = datosIncidente(org, incidente);
                    poner(d, "motivo", motivo);
                    poner(d, "equipo", equipo);
                    poner(d, "amenaza", amenaza);
                    return d;
                });
    }

    public void incidenteAsignado(UUID org, UUID incidente, UUID responsable, UUID quienAsigna) {
        emitir(org, INCIDENTE_ASIGNADO, "MEDIA", "/incidentes/" + incidente, Permisos.INCIDENTES_LEER, Set.of(Permisos.INCIDENTES_LEER), "AS:" + incidente + ":" + responsable,
                responsable, quienAsigna, () -> datosIncidente(org, incidente));
    }

    /** Solicitud de liberacion de un correo retenido: avisa a quien puede aprobarla (no al solicitante). */
    public void solicitudLiberacion(UUID org, UUID orden, UUID solicitante) {
        emitir(org, SOLICITUD_LIBERACION, "ALTA", "/correo/retenidos?orden=" + orden, Permisos.CORREO_LIBERAR_APROBAR, Set.of(Permisos.CORREO_LIBERAR_APROBAR), "SL:" + orden, null, solicitante);
    }

    /** Aprobacion o rechazo de una solicitud: avisa a quien la pidio. */
    public void liberacionDecidida(UUID org, UUID orden, UUID solicitante, UUID quienDecide, boolean aprobada) {
        emitir(org, LIBERACION_DECIDIDA, "MEDIA", "/correo/retenidos?orden=" + orden, Permisos.CORREO_LIBERAR_SOLICITAR, Set.of(Permisos.CORREO_LIBERAR_SOLICITAR),
                "LD:" + orden + ":" + (aprobada ? "A" : "R"), solicitante, quienDecide, () -> {
                    Map<String, String> d = new java.util.LinkedHashMap<>();
                    d.put("aprobada", Boolean.toString(aprobada));
                    return d;
                });
    }

    private void emitir(UUID org, String subtipo, String prioridad, String enlace, String permisoVer, Set<String> destino, String clave, UUID solo, UUID excluir) {
        emitir(org, subtipo, prioridad, enlace, permisoVer, destino, clave, solo, excluir, null);
    }

    /** Datos descriptivos NO sensibles: valores cortos y de caracteres seguros (en parte vienen de fuentes externas); jamas contenido de correo ni de la alerta. */
    private static void poner(Map<String, String> d, String clave, String valor) {
        if (valor == null) return;
        String v = valor.strip();
        if (!v.isEmpty() && v.length() <= 80 && v.matches("[\\p{L}\\p{N} ._:/-]+")) d.put(clave, v);
    }

    private Map<String, String> datosIncidente(UUID org, UUID incidente) {
        Map<String, String> d = new java.util.LinkedHashMap<>();
        poner(d, "codigo", repo.codigoIncidente(org, incidente));
        return d;
    }

    private void emitir(UUID org, String subtipo, String prioridad, String enlace, String permisoVer, Set<String> destino, String clave, UUID solo, UUID excluir,
            java.util.function.Supplier<Map<String, String>> datos) {
        Runnable r = () -> {
            try {
                String jsonFinal = null;
                if (datos != null) {
                    try { // los datos descriptivos son un extra: si fallan, el aviso sale generico (nunca se pierde)
                        Map<String, String> d = datos.get();
                        if (d != null && !d.isEmpty()) jsonFinal = JSON_DATOS.writeValueAsString(d);
                    } catch (RuntimeException e) {
                        log.warn("notificaciones: datos descriptivos no disponibles para {} ({})", subtipo, e.getClass().getSimpleName());
                    }
                }
                final String jsonFinal2 = jsonFinal;
                Integer hechos = propia == null ? null : propia.execute(st -> repo.emitirEvento(org, subtipo, prioridad, enlace, permisoVer, destino, clave, solo, excluir, jsonFinal2));
                int n = hechos != null ? hechos : propia == null ? repo.emitirEvento(org, subtipo, prioridad, enlace, permisoVer, destino, clave, solo, excluir, jsonFinal) : 0;
                if (n > 0) log.info("notificaciones: {} avisos {}", n, subtipo);
            } catch (RuntimeException e) {
                log.warn("notificaciones: no se pudo emitir el aviso {} ({})", subtipo, e.getClass().getSimpleName());
            }
        };
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    r.run();
                }
            });
        } else {
            r.run();
        }
    }
}
