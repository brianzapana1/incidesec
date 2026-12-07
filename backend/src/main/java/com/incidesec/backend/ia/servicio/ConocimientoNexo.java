package com.incidesec.backend.ia.servicio;

import java.util.Map;

/**
 * Conocimiento institucional VERSIONADO de las secciones de IncideSec que Nexo explica (modalidad contextual). Describe solo lo que el producto hace hoy; lo pendiente
 * se declara como pendiente. El modelo NO conoce la plataforma por si mismo: todo lo que dice de una seccion sale de aqui y de los datos autorizados que el servidor
 * reconstruye. Al cambiar una funcionalidad se actualiza este archivo (y su prueba). VERSION identifica el contenido en la auditoria.
 */
public final class ConocimientoNexo {

    public static final String VERSION = "2026-12-07b";

    /** Tema -> permiso adicional a IA_USAR para explicarlo (null = ninguno). */
    public record Tema(String permiso, boolean recurso, String texto) {
    }

    private static final String AUTENTICACION = """
            SPF comprueba si la IP que envio el mensaje esta autorizada por el dominio de la identidad SMTP evaluada (MAIL FROM/HELO). \
            DKIM verifica una firma criptografica del mensaje asociada a un dominio. \
            DMARC compara el dominio del remitente visible (From) con el dominio autenticado por SPF o por DKIM: basta que UNO de los dos pase Y quede alineado; no se exige que pasen ambos. \
            Resultados: PASS (la comprobacion paso), FAIL/SOFTFAIL (fallo, SOFTFAIL es un fallo suave), NEUTRAL (el dominio no afirma nada), NONE (no hay politica o firma que evaluar, o no se pudo evaluar: NO es PASS y tampoco prueba fraude), \
            TEMPERROR (error temporal de DNS u otro, puede reintentarse) y PERMERROR (error permanente de configuracion del dominio). \
            Un PASS no garantiza que el correo no sea phishing (un atacante puede autenticar su propio dominio) y un NONE o FAIL no demuestra por si solo que sea malicioso.""";

    private static final String CORREO_TECNICO = """
            Detalle tecnico de un correo que paso por el servidor SMTP de IncideSec. Campos: \
            Cola (identificador interno del mensaje en la cola del servidor SMTP, sirve para rastrearlo en los registros); \
            Sesion SMTP (identificador de la conexion que lo entrego); \
            Remitente (direccion del sobre MAIL FROM; puede diferir del From visible); Destinatario (RCPT TO); \
            Asunto y Message-ID (cabeceras del mensaje; «No disponible» significa que NO se guardaron en este registro, no que el correo original no los tuviera); \
            Accion SMTP (decision del servidor: ENTREGAR, ADVERTIR, RETENER, RECHAZAR, DIFERIR o DESCARTAR; DESCONOCIDA si no se registro); \
            Estado de relay (NO_APLICA, PENDIENTE, ENTREGADO o FALLIDO: el resultado del reenvio al buzon final; una orden aprobada o una respuesta SMTP 250 NO prueban por si solas entrega fisica al buzon); \
            Codigo SMTP (respuesta numerica dada al remitente: 2xx aceptado, 4xx temporal, 5xx rechazo permanente); \
            Motivo tecnico y Referencia de log (explicacion y lugar del registro del servidor donde se puede verificar); \
            Fecha (cuando el servidor registro el evento; se muestra en hora local); \
            SPF, DKIM y DMARC (ver autenticacion); Motor (version del servidor SMTP de IncideSec que proceso el mensaje); \
            Indicadores (simbolos tecnicos que el motor anota; p. ej. ISC_SIN_DATE significa que el mensaje llego sin cabecera Date, un dato de higiene que por si solo no demuestra maldad). \
            Un campo vacio o «No disponible» no demuestra ausencia en el mensaje original. \
            SECUENCIA TEMPORAL: la evaluacion del motor (categoria, veredicto, explicacion) es una FOTO del momento en que se decidio; despues pueden existir revision humana, ordenes de liberacion o retencion y la entrega final. \
            Una evaluacion antigua de incertidumbre puede coexistir con un estado de relay ENTREGADO si hubo una liberacion posterior: explica la secuencia (evaluacion inicial, retencion o incertidumbre, revision, orden, liberacion, entrega) \
            usando las fechas y ordenes de los datos, y no digas que el mensaje «no fue entregado» si el estado de relay actual es ENTREGADO.""";

    /** Semantica de los campos de un registro de correo (S91): evita que el modelo mezcle estados distintos o lea NONE como «no se hizo». */
    private static final String SEMANTICA_CAMPOS = """
            SEMANTICA DE CAMPOS (no los confundas):             Estado de la senal (PENDIENTE, REVISADA, ASOCIADA, DESCARTADA, FALSO_POSITIVO) es el estado de REVISION HUMANA en IncideSec; PENDIENTE solo dice que nadie la reviso: NO dice que no se tomara ninguna accion sobre el correo.             Accion SMTP es lo que el servidor SMTP YA hizo con el mensaje (ENTREGAR, ADVERTIR, RETENER, RECHAZAR, DIFERIR, DESCARTAR); puede coexistir con una senal PENDIENTE.             Estado de relay es el seguimiento de la entrega al buzon: NO_APLICA significa que no hay entrega o reenvio que seguir en ese evento (por ejemplo un mensaje retenido o un evento anterior a la entrega); no es un error.             Codigo SMTP 250 significa que el servidor ACEPTO el mensaje; no prueba que llegara al buzon (un mensaje retenido tambien se acepta con 250).             Fase FILTRADO es el evento en que el servidor evaluo el mensaje y decidio la accion, antes de la entrega fisica; ENTREGA es un evento posterior.             Origen GATEWAY_CORREO indica que el registro lo envio el servidor SMTP propio de IncideSec (no hay Rspamd ni otro filtro externo: no menciones Rspamd).             SPF, DKIM y DMARC con NONE: no hay resultado verificable (sin politica o firma que evaluar, o no se pudo evaluar); NO afirmes que la comprobacion «no se realizo» y no lo leas como PASS ni FAIL.             Adjuntos es la cantidad de adjuntos detectados; Simbolos es la cantidad de indicadores tecnicos anotados por el motor; 0 no garantiza que el mensaje sea seguro.             Severidad tecnica es la escala 0 a 100 de la fuente; no es riesgo empresarial, ni probabilidad, ni clasificacion de IA; vacia significa que la fuente no la informo.             Huella de origen es un valor hexadecimal de 64 caracteres que IncideSec usa para detectar registros repetidos; no prueba por si sola la autenticidad del mensaje.             Identificador externo es el identificador que la fuente asigno al evento (en un correo, el de la cola); sirve para rastrearlo hasta el registro original.             Fecha del evento es cuando ocurrio el hecho en la fuente; Recibida es cuando IncideSec lo registro.             Datos originales es el registro tal como lo envio la fuente a IncideSec (no el correo completo); los demas campos de la pantalla se extraen o normalizan a partir de el. No afirmes que «nunca se modifico nada».""";

    private static final Map<String, Tema> TEMAS = Map.ofEntries(
            Map.entry("procedencia", new Tema("SENALES_LEER", true, """
                    Procedencia de una senal: quien envio el dato a IncideSec (origen: correo, Wazuh, API o registro manual), la fuente configurada y los momentos del evento y de su recepcion. \
                    Solo dice de donde viene el dato; no dice si es peligroso.
""" + SEMANTICA_CAMPOS)),
            Map.entry("wazuhTecnico", new Tema("SENALES_LEER", true, """
                    Detalle tecnico de una alerta de Wazuh: regla que se activo (id y nivel 0 a 15 en reglas estandar; el nivel mide la importancia que Wazuh da a la regla y NO es probabilidad de ataque), \
                    agente (equipo que reporto), evento de Windows con su canal y, si existe, amenaza informada por Microsoft Defender. IncideSec normaliza el nivel a una severidad de 0 a 100 (nivel x 100 / 15). \
                    La alta sospecha se define por reglas explicables: severidad >= 70 (nivel >= 11), amenaza de Defender, regla de correlacion de fallos o 5 o mas fallos de acceso del mismo equipo y cuenta u origen en 10 minutos.""")),
            Map.entry("datosOriginales", new Tema("SENALES_LEER", true, """
                    Datos originales: el registro tal como llego de la fuente, sin interpretar. Es evidencia tecnica y no se modifica. Puede tener campos poco legibles; la explicacion traduce su significado pero no lo reemplaza.
""" + SEMANTICA_CAMPOS)),
            Map.entry("interpretacion", new Tema("SENALES_LEER", true, """
                    Interpretacion de seguridad: combina la severidad normalizada y reglas de IncideSec para estimar que tan sospechosa es la senal. Ayuda a priorizar; una persona decide si se asocia a un incidente.""")),
            Map.entry("autenticacionCorreo", new Tema("SENALES_LEER", true, AUTENTICACION)),
            Map.entry("correoTecnico", new Tema("SENALES_LEER", true, CORREO_TECNICO + "\n" + AUTENTICACION + "\n" + SEMANTICA_CAMPOS)),
            Map.entry("clasificacion", new Tema("SENALES_LEER", true, """
                    Clasificacion y sospecha. En el correo, la IA 1 (clasificador estadistico propio, no Nexo) propone una categoria con un margen y puede ABSTENERSE si no esta segura; el motor de IncideSec valida y aplica la decision. \
                    Nexo solo explica; no decide. La sospecha (informativa, sospechosa, alta) sale de reglas explicables. Ninguna es probabilidad: son apoyos para decidir.""")),
            Map.entry("incidentes", new Tema("INCIDENTES_LEER", true, """
                    Incidentes: un incidente es un caso de seguridad que una persona sigue hasta cerrarlo. Una senal no es un incidente. IncideSec puede crear uno automaticamente cuando hay alta sospecha (si la fuente lo tiene habilitado), \
                    pero queda pendiente de confirmacion humana y no equivale a un ataque confirmado. Asociar una senal a un incidente exige permisos de seguimiento.""")),
            Map.entry("historial", new Tema(null, true, """
                    Historial: lista cronologica de lo que ocurrio con el registro (quien lo reviso, asocio, cambio de estado, y cuando). Reconstruye decisiones; no se puede editar.""")),
            Map.entry("evidencias", new Tema("EVIDENCIAS_LEER", false, """
                    Evidencias: archivos y registros que respaldan un incidente, guardados de forma privada con su huella (hash) para comprobar que no cambiaron. Respaldan un hecho; no demuestran por si solas la causa.""")),
            Map.entry("senales", new Tema("SENALES_LEER", false, """
                    Senales: hechos tecnicos recibidos de una fuente (alertas de Wazuh o correos). Todas las alertas Wazuh autorizadas son visibles; el filtro de trafico rutinario aplica solo al correo. \
                    Columnas: origen, titulo, severidad, nivel de sospecha (informativa, sospechosa, alta), estado y fecha del evento. Una senal pendiente aun no fue revisada y no es un incidente confirmado.""")),
            Map.entry("incidentesLista", new Tema("INCIDENTES_LEER", false, """
                    Bandeja de incidentes de la organizacion, siete por pagina, con busqueda por titulo o codigo. Un incidente automatico aparece como NUEVO y espera revision humana.""")),
            Map.entry("correoRetenido", new Tema(null, false, """
                    Correo retenido: mensaje que el servidor SMTP acepto pero NO entrego todavia, por una politica de la organizacion o por sospecha del motor. Se puede revisar y, si es liberable, liberar. \
                    Retener no significa que sea malicioso ni crea un incidente por si solo. Los no liberables (spam o phishing confirmado por el motor, adjunto peligroso) no se pueden liberar desde la interfaz.""")),
            Map.entry("liberaciones", new Tema(null, false, """
                    Liberaciones: una liberacion entrega al buzon un correo retenido. La hace directamente quien tenga ese permiso, o se solicita y la aprueba otra persona segun la politica de la organizacion. \
                    Orden aprobada, orden ejecutada por el servidor SMTP y entrega confirmada son pasos distintos: solo el ultimo prueba que el mensaje llego.""")),
            Map.entry("politicas", new Tema("FUENTES_LEER", false, """
                    Politicas de correo: reglas de la organizacion que dicen que hacer con ciertos mensajes. Acciones: PERMITIR (entregar), RETENER (aceptar sin entregar hasta que alguien lo revise), ADVERTIR (entregar marcando el mensaje) y BLOQUEAR (rechazar). \
                    Condiciones: remitentes, dominios, resultado DMARC, tipo de adjunto, etc. Se evaluan por prioridad y gana la primera que coincide. Un borrador no es una politica publicada: solo la politica PUBLICADA se aplica. \
                    Casilla «Utilizar la evaluacion de inteligencia artificial»: la politica se aplica ademas segun el resultado de la IA 1 despues de clasificar el correo. Hoy esta disponible para RETENER (retiene cuando la IA 1 lo clasifica como legitimo pero con sospecha media o alta) \
                    y para PERMITIR (entrega un correo normal de remitentes elegidos con DMARC PASS cuando la IA 1 se abstiene y su candidata es legitimo). Para ADVERTIR y BLOQUEAR la evaluacion con IA TODAVIA NO esta disponible (pendiente de ampliar el esquema). \
                    Si no se marca, la politica solo usa sus condiciones fijas. Los controles obligatorios siguen activos siempre: una politica con IA nunca ablanda un bloqueo, un spam o phishing detectado ni un adjunto peligroso. \
                    Retener no es crear un incidente. La liberacion posterior depende de permisos y de la politica de liberacion de la organizacion.""")),
            Map.entry("wazuhAuto", new Tema("FUENTES_LEER", false, """
                    Consulta automatica de Wazuh: IncideSec consulta el Indexer de Wazuh por su cuenta. El servidor revisa cada 2 minutos que fuentes ya cumplieron su intervalo (configurable, p. ej. 60 s). \
                    La primera consulta mira 24 horas atras; despues usa un cursor con solapamiento de 10 minutos y deduplica. Opcion «Crear incidentes automaticamente cuando exista alta sospecha»: solo con alta sospecha, \
                    y el incidente queda pendiente de confirmacion humana. No hay severidad manual en la configuracion ordinaria.""")),
            Map.entry("agentes", new Tema("AGENTES_LEER", false, """
                    Agentes Wazuh: un agente es el programa instalado en un equipo que envia sus eventos a Wazuh. Solo se importan alertas de agentes aprobados para la organizacion. Solicitar un agente no lo aprueba: lo aprueba otra persona con ese permiso.""")),
            Map.entry("conexiones", new Tema("FUENTES_LEER", false, """
                    Conexiones: fuentes de datos configuradas (servidor de correo SMTP y Wazuh). Las credenciales se guardan cifradas y no se vuelven a mostrar. Una fuente inactiva no recibe ni consulta datos.""")),
            Map.entry("riesgos", new Tema("RIESGOS_LEER", false, """
                    Riesgos: el riesgo combina cuan probable es un evento y cuanto dano causaria. El backend calcula el valor oficial como probabilidad por impacto; las propuestas de Nexo son editables y requieren validacion humana. \
                    Los modelos de riesgo no aprobados no se presentan como aprobados.""")),
            Map.entry("matriz", new Tema("RIESGOS_LEER", false, """
                    Matriz de riesgo 5x5: cruza probabilidad (1 a 5) e impacto (1 a 5); cada celda tiene un nivel segun el modelo vigente. Ayuda a priorizar; no sustituye el analisis de los controles aplicados.""")),
            Map.entry("auditoria", new Tema("AUDITORIA_LEER", false, """
                    Auditoria: registro de solo lectura de las acciones importantes (inicios de sesion, cambios de configuracion, decisiones, uso de Nexo). Dice quien hizo que y cuando; no guarda secretos ni textos de conversaciones.""")),
            Map.entry("seguridad", new Tema("SEGURIDAD_LEER", false, """
                    Gestion de seguridad: politicas de contrasenas, sesiones y segundo factor de la organizacion. Cambiarlas afecta a todos los usuarios.""")));

    private ConocimientoNexo() {
    }

    public static Tema tema(String clave) {
        return clave == null ? null : TEMAS.get(clave);
    }
}
