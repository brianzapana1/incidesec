package com.incidesec.backend.ia.servicio;

import java.util.Map;

/**
 * Glosario REVISADO de eventos de Windows que Wazuh suele reportar. Alimenta el contexto de Nexo cuando el usuario mira una alerta: el modelo no inventa que significa un
 * evento, lo toma de aqui. Son explicaciones generales (que describe el evento y que NO prueba), no un diagnostico del equipo. Un evento que no figura aqui no se explica:
 * Nexo debe decir que no tiene una descripcion revisada en vez de suponer.
 */
public final class GlosarioWindows {

    private static final Map<String, String> EVENTOS = Map.ofEntries(
            Map.entry("4624", "inicio de sesion correcto en Windows. Es normal cuando alguien o un servicio abre sesion; por si solo no indica un ataque."),
            Map.entry("4625", "intento de inicio de sesion FALLIDO (usuario o contrasena incorrectos). Un fallo aislado suele ser un error humano; muchos fallos seguidos contra la misma cuenta u origen si merecen revision."),
            Map.entry("4634", "cierre de sesion de una cuenta. Es la contraparte normal del inicio de sesion; no es una amenaza."),
            Map.entry("4672", "a una sesion nueva se le asignaron privilegios especiales (cuentas administrativas o del sistema). Es habitual en el uso normal de equipos con administrador; solo importa si ocurre con una cuenta inesperada."),
            Map.entry("4738", "se modifico una cuenta de usuario local o de dominio. Puede ser mantenimiento normal; es relevante si nadie lo esperaba."),
            Map.entry("4616", "cambio de la hora del sistema. Suele deberse a la sincronizacion horaria; rara vez indica manipulacion."),
            Map.entry("1001", "canal Application: informe de Windows (normalmente Windows Error Reporting) que resume una falla de una aplicacion o del sistema. Es informativo y no demuestra por si solo malware ni intrusion."),
            Map.entry("5007", "Microsoft Defender informo que cambio una configuracion (por ejemplo una opcion o un escaneo programado). No es una deteccion de amenaza."),
            Map.entry("1116", "Microsoft Defender DETECTO un software potencialmente malicioso. Es una deteccion; no prueba que la amenaza se haya ejecutado. El evento 1117 informa la accion tomada."),
            Map.entry("1117", "Microsoft Defender ejecuto una accion sobre una amenaza detectada (por ejemplo cuarentena o eliminacion). Va asociado a una deteccion 1116 previa y no es un segundo incidente."),
            Map.entry("7040", "cambio del tipo de inicio de un servicio de Windows. Puede ser una actualizacion o mantenimiento normal."),
            Map.entry("1102", "se borro el registro de auditoria de seguridad. Es un evento sensible: conviene verificar quien lo hizo."));

    private GlosarioWindows() {
    }

    /** Explicacion revisada del evento, o null si no figura en el glosario. */
    public static String evento(String id) {
        return id == null ? null : EVENTOS.get(id.strip());
    }
}
