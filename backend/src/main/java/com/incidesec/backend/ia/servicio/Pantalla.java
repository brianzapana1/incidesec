package com.incidesec.backend.ia.servicio;

import java.util.Map;
import java.util.Set;

import com.incidesec.backend.seguridad.Permisos;

/**
 * Pantallas REALES del frontend (rutas de app/routes.tsx) que la interfaz puede informar al asistente. El cliente solo envia el TIPO
 * (y, a lo sumo, un id y filtros); la descripcion la escribe el servidor desde este catalogo y nunca autoriza nada: los datos de la
 * pantalla se vuelven a consultar con la organizacion y los permisos de la sesion. Tipo desconocido = se ignora.
 * El texto en espanol lleva tildes: tambien es la respuesta del servidor a "¿en que pagina estoy?" (ChatService.UBICACION).
 */
record Pantalla(String permiso, String es, String en, boolean conDatos) {

    static final Map<String, Pantalla> CATALOGO = Map.ofEntries(
            Map.entry("INICIO", new Pantalla(null, "Inicio: bienvenida y accesos a los módulos.", "Home: welcome and access to the modules.", false)),
            Map.entry("INCIDENTES", new Pantalla(Permisos.INCIDENTES_LEER, "Bandeja de incidentes: lista de 20 por página, filtrable por estado; desde aquí se abre el detalle.",
                    "Incident inbox: list of 20 per page, filterable by status; incidents are opened from here.", true)),
            Map.entry("INCIDENTE", new Pantalla(Permisos.INCIDENTES_LEER, "Detalle de un incidente: datos, acciones de seguimiento, riesgo, evidencias, señales asociadas y asistencia de IA, según permisos.",
                    "Incident detail: data, follow-up actions, risk, evidence, linked signals and AI assistance, depending on permissions.", true)),
            Map.entry("NUEVO_INCIDENTE", new Pantalla(Permisos.INCIDENTES_CREAR, "Formulario para registrar un incidente.", "Form to register an incident.", false)),
            Map.entry("SENALES", new Pantalla(Permisos.SENALES_LEER, "Bandeja de señales recibidas (correo, Wazuh u otras fuentes); una señal no es un incidente confirmado.",
                    "Inbox of received signals (email, Wazuh or other sources); a signal is not a confirmed incident.", true)),
            Map.entry("SENAL", new Pantalla(Permisos.SENALES_LEER, "Detalle de una señal: revisión y asociación a un incidente, según permisos.",
                    "Signal detail: review and linking to an incident, depending on permissions.", true)),
            Map.entry("FUENTES", new Pantalla(Permisos.FUENTES_LEER, "Fuentes de integración de la organización.", "The organization's integration sources.", false)),
            Map.entry("AGENTES", new Pantalla(Permisos.AGENTES_LEER, "Agentes de monitoreo registrados y sus solicitudes.", "Registered monitoring agents and their requests.", false)),
            Map.entry("RIESGOS", new Pantalla(Permisos.RIESGOS_LEER, "Riesgos: incidentes por nivel de riesgo vigente, filtrables por nivel.",
                    "Risks: incidents by current risk level, filterable by level.", true)),
            Map.entry("ASISTENTE", new Pantalla(Permisos.IA_USAR, "Pantalla de Nexo con el historial de conversaciones del usuario.", "Nexo screen with the user's conversation history.", false)),
            Map.entry("USUARIOS", new Pantalla(Permisos.USUARIOS_LEER, "Administración de usuarios de la organización.", "Administration of the organization's users.", false)),
            Map.entry("ROLES", new Pantalla(Permisos.ROLES_LEER, "Administración de roles y permisos.", "Administration of roles and permissions.", false)),
            Map.entry("ORGANIZACION", new Pantalla(null, "Datos e identidad visual de la organización.", "Organization data and visual identity.", false)),
            Map.entry("AUDITORIA", new Pantalla(Permisos.AUDITORIA_LEER, "Registro de auditoría de la organización.", "The organization's audit log.", false)),
            Map.entry("SEGURIDAD", new Pantalla(Permisos.SEGURIDAD_LEER, "Políticas de seguridad de la organización (contraseñas, MFA, sesiones).",
                    "Organization security policies (passwords, MFA, sessions).", false)),
            Map.entry("NOTIFICACIONES", new Pantalla(null, "Notificaciones: avisos propios de la campana; un aviso no es un incidente confirmado.",
                    "Notifications: your own alerts from the bell; an alert is not a confirmed incident.", true)),
            Map.entry("CUENTA", new Pantalla(null, "Seguridad de la propia cuenta (contraseña y segundo factor).", "Own account security (password and second factor).", false)));

    /** Pantalla valida para este usuario, o null (tipo desconocido o sin el permiso de esa pantalla). */
    static Pantalla de(String tipo, Set<String> permisos) {
        Pantalla p = tipo == null ? null : CATALOGO.get(tipo);
        return p == null || (p.permiso() != null && !permisos.contains(p.permiso())) ? null : p;
    }

    String texto(boolean ingles) {
        return ingles ? en : es;
    }
}
