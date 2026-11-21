package com.incidesec.backend.seguridad;

import java.util.Map;

/** Catalogo inicial de permisos (codigo -> descripcion). Las autoridades de Spring llevan el prefijo PERM_. */
public final class Permisos {

    public static final String USUARIOS_LEER = "USUARIOS_LEER";
    public static final String USUARIOS_CREAR = "USUARIOS_CREAR";
    public static final String USUARIOS_EDITAR = "USUARIOS_EDITAR";
    public static final String ROLES_LEER = "ROLES_LEER";
    public static final String ROLES_ASIGNAR = "ROLES_ASIGNAR";
    public static final String ROLES_GESTIONAR = "ROLES_GESTIONAR";
    public static final String AUDITORIA_LEER = "AUDITORIA_LEER";

    // Modulo de incidentes
    public static final String INCIDENTES_LEER = "INCIDENTES_LEER";
    public static final String INCIDENTES_CREAR = "INCIDENTES_CREAR";
    public static final String INCIDENTES_EDITAR = "INCIDENTES_EDITAR";
    public static final String INCIDENTES_CAMBIAR_ESTADO = "INCIDENTES_CAMBIAR_ESTADO";
    public static final String INCIDENTES_ASIGNAR = "INCIDENTES_ASIGNAR";
    public static final String INCIDENTES_SEGUIMIENTO = "INCIDENTES_SEGUIMIENTO";

    // Modulo de riesgos
    public static final String RIESGOS_LEER = "RIESGOS_LEER";
    public static final String RIESGOS_EVALUAR = "RIESGOS_EVALUAR";

    // Modulo de organizacion: leer la propia configuracion NO exige permiso (cualquier usuario autenticado de la organizacion)
    public static final String ORGANIZACION_CONFIGURAR = "ORGANIZACION_CONFIGURAR";

    // Modulo de evidencias (archivos de un incidente)
    public static final String EVIDENCIAS_LEER = "EVIDENCIAS_LEER";
    public static final String EVIDENCIAS_GESTIONAR = "EVIDENCIAS_GESTIONAR";

    // Seguridad de autenticacion (politica de contrasenas). NO se concede a ningun rol existente.
    public static final String SEGURIDAD_LEER = "SEGURIDAD_LEER";
    public static final String SEGURIDAD_CONFIGURAR = "SEGURIDAD_CONFIGURAR";

    // Integraciones: fuentes autorizadas de senales (CORREO, WAZUH, API)
    public static final String FUENTES_LEER = "FUENTES_LEER";
    public static final String FUENTES_GESTIONAR = "FUENTES_GESTIONAR";

    // Senales tecnicas: bandeja, revision y asociacion con incidentes (una senal NO es un incidente)
    public static final String SENALES_LEER = "SENALES_LEER";
    public static final String SENALES_REVISAR = "SENALES_REVISAR";
    public static final String SENALES_ASOCIAR = "SENALES_ASOCIAR";
    /** Contenido sensible de una senal: remitente, destinatario, asunto, payload original, nombres de adjuntos y detalle tecnico completo. */
    public static final String SENALES_LEER_CONTENIDO = "SENALES_LEER_CONTENIDO";

    // Agentes Wazuh por organizacion (requiere la migracion V5): consultar, solicitar vinculacion y aprobar/rechazar/revocar
    public static final String AGENTES_LEER = "AGENTES_LEER";
    public static final String AGENTES_SOLICITAR = "AGENTES_SOLICITAR";
    public static final String AGENTES_APROBAR = "AGENTES_APROBAR";

    // Asistencia de IA (D-IA-12): solicitar sugerencias/consultas y decidir sobre ellas. La IA sugiere; la decision es humana.
    public static final String IA_USAR = "IA_USAR";
    public static final String IA_DECIDIR = "IA_DECIDIR";

    // Gateway de correo (V8; D-GW-05, H-13). Independientes de FUENTES_GESTIONAR: gestionar fuentes no da poder sobre el correo.
    public static final String CORREO_POLITICAS_GESTIONAR = "CORREO_POLITICAS_GESTIONAR";
    public static final String CORREO_POLITICAS_PUBLICAR = "CORREO_POLITICAS_PUBLICAR";
    public static final String CORREO_RETENER = "CORREO_RETENER";
    public static final String CORREO_LIBERAR_SOLICITAR = "CORREO_LIBERAR_SOLICITAR";
    /** Aprobar una liberacion pedida por OTRA persona (cuatro ojos; la base lo impone con un CHECK). */
    public static final String CORREO_LIBERAR_APROBAR = "CORREO_LIBERAR_APROBAR";
    /** Liberar sin segunda aprobacion SOLO si la organizacion eligio el modo DIRECTA (V9; ni SOLICITAR ni APROBAR lo conceden). */
    public static final String CORREO_LIBERAR_DIRECTO = "CORREO_LIBERAR_DIRECTO";

    public static final Map<String, String> CATALOGO = Map.ofEntries(
            Map.entry(CORREO_POLITICAS_GESTIONAR, "Crear y modificar politicas de correo del gateway (borradores)"),
            Map.entry(CORREO_POLITICAS_PUBLICAR, "Publicar y desactivar politicas de correo en el gateway"),
            Map.entry(CORREO_RETENER, "Ordenar la retencion de un correo en la cola del gateway"),
            Map.entry(CORREO_LIBERAR_SOLICITAR, "Solicitar la liberacion de un correo retenido"),
            Map.entry(CORREO_LIBERAR_APROBAR, "Aprobar o rechazar la liberacion de un correo retenido solicitada por otra persona"),
            Map.entry(CORREO_LIBERAR_DIRECTO, "Liberar un correo retenido sin segunda aprobacion cuando la politica de la organizacion lo permite"),
            Map.entry(IA_USAR, "Solicitar sugerencias de IA (clasificacion, similares, resumen) y usar el asistente sobre datos autorizados"),
            Map.entry(IA_DECIDIR, "Aceptar, modificar o rechazar sugerencias de IA con motivo registrado"),
            Map.entry(USUARIOS_LEER, "Listar usuarios de la organizacion"),
            Map.entry(USUARIOS_CREAR, "Crear usuarios"),
            Map.entry(USUARIOS_EDITAR, "Activar o desactivar usuarios"),
            Map.entry(ROLES_LEER, "Listar roles y sus permisos"),
            Map.entry(ROLES_ASIGNAR, "Asignar roles a usuarios"),
            Map.entry(ROLES_GESTIONAR, "Crear roles y modificar sus permisos"),
            Map.entry(AUDITORIA_LEER, "Consultar eventos de auditoria"),
            Map.entry(INCIDENTES_LEER, "Listar y consultar incidentes de la organizacion"),
            Map.entry(INCIDENTES_CREAR, "Registrar incidentes"),
            Map.entry(INCIDENTES_EDITAR, "Modificar titulo, descripcion, categoria y activo de un incidente"),
            Map.entry(INCIDENTES_CAMBIAR_ESTADO, "Cambiar el estado de un incidente"),
            Map.entry(INCIDENTES_ASIGNAR, "Asignar el responsable de un incidente"),
            Map.entry(INCIDENTES_SEGUIMIENTO, "Registrar acciones de seguimiento en un incidente"),
            Map.entry(RIESGOS_LEER, "Consultar modelo, matriz y evaluaciones de riesgo"),
            Map.entry(RIESGOS_EVALUAR, "Registrar evaluaciones de riesgo de incidentes"),
            Map.entry(EVIDENCIAS_LEER, "Consultar y descargar evidencias de los incidentes"),
            Map.entry(EVIDENCIAS_GESTIONAR, "Registrar evidencias y cambiar su estado de conservacion"),
            Map.entry(ORGANIZACION_CONFIGURAR, "Modificar nombre visible, colores, preferencias y logotipo de la organizacion"),
            Map.entry(SEGURIDAD_LEER, "Consultar la politica de autenticacion de la organizacion"),
            Map.entry(SEGURIDAD_CONFIGURAR, "Modificar la politica de autenticacion de la organizacion"),
            Map.entry(FUENTES_LEER, "Consultar las fuentes de integracion de la organizacion"),
            Map.entry(FUENTES_GESTIONAR, "Registrar, modificar, activar y desactivar fuentes de integracion"),
            Map.entry(SENALES_LEER, "Consultar la bandeja y el detalle tecnico de las senales de la organizacion"),
            Map.entry(SENALES_REVISAR, "Marcar senales como revisadas, descartarlas, marcarlas como falso positivo o reabrirlas"),
            Map.entry(SENALES_ASOCIAR, "Asociar y desasociar senales de incidentes de la organizacion"),
            Map.entry(AGENTES_LEER, "Consultar los agentes Wazuh de la organizacion y su estado de vinculacion"),
            Map.entry(AGENTES_SOLICITAR, "Solicitar la vinculacion de un agente Wazuh y asociarlo a un activo"),
            Map.entry(AGENTES_APROBAR, "Aprobar, rechazar o revocar la vinculacion de agentes Wazuh"),
            Map.entry(SENALES_LEER_CONTENIDO, "Ver el contenido sensible de las senales: remitentes, destinatarios, asuntos, payload y detalle tecnico completo"));

    private Permisos() {
    }
}
