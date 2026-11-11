# Preparación de la integración Wazuh y Postfix/Rspamd (Hito P, fase P5)

Estado (2026-11-11): **DISEÑADO**. Lo que ya existe en el backend:
- fuentes de integración;
- normalizadores de Wazuh y de correo;
- colector PUSH `/api/ingesta/{eventos,correo}` con clave de API;
- agentes Wazuh aprobados por organización (V5).

**No existe** el cliente PULL de Wazuh, y no se ha recibido ninguna alerta ni correo real. Nada de esta guía atribuye al sistema eventos que aún no se generaron.

## 1. Wazuh (en el portátil del estudiante)
1. **Instalar:** Wazuh Manager + Indexer + Dashboard (instalación «all-in-one» oficial, versión 4.x). Registrar la versión exacta y el SHA-256 del instalador.
2. **Registrar el agente Windows:** instalarlo en el equipo Windows con el nombre del grupo. Anotar el `agent.id` que asigna el Manager.
3. **Windows Defender:** en `ossec.conf` del agente, añadir el canal `Microsoft-Windows-Windows Defender/Operational` a `<localfile>` (formato `eventchannel`). Generar el evento con el **archivo de prueba EICAR** (cadena inofensiva estándar) en una carpeta aislada. Nunca usar malware real.
4. **Mecanismo de consulta:** IncideSec consultará el **Indexer** (API de búsqueda sobre `wazuh-alerts-*`), y no el Manager:
   - usuario de **solo lectura** creado para IncideSec, con permiso solo sobre ese índice;
   - TLS con el certificado de la CA del Indexer;
   - consulta por intervalo de tiempo con un cursor (`@timestamp` + `id`).
5. **Vincular en IncideSec:**
   - fuente WAZUH en modo PULL (`/integraciones/fuentes`), con una referencia de secreto que apunte al gestor de secretos y no a la contraseña;
   - solicitud del agente con su `agent.id` y aprobación (`AGENTES_APROBAR`).
6. **Ingreso de la señal:**
   - el cliente PULL lee la alerta y la pasa por `WazuhNormalizador`;
   - solo se aceptan agentes **aprobados** de esa organización (`AgenteRepositorio.agenteAprobado`, ya implementado);
   - se crea la señal con `hash_origen` (idempotencia) y procedencia (índice, `id` del documento, `rule.id`).
7. **Idempotencia y procedencia:** reprocesar el mismo intervalo **no** debe duplicar señales (misma huella de origen). Se verifica contando las señales antes y después.
8. **Evidencia de punta a punta:**
   - captura del evento en Windows (sin datos personales);
   - JSON de la alerta en el Indexer;
   - la señal en la bandeja de IncideSec con su procedencia;
   - el incidente asociado y el registro de auditoría.

   Se guardan con la fecha y las versiones.

### Antes de cualquier conexión real del cliente PULL (requisitos de seguridad)
| Riesgo | Control obligatorio |
|---|---|
| SSRF | URL del Indexer validada: esquema `https`, host en una lista permitida de la fuente, sin redirecciones a otros hosts, y resolución DNS comprobada contra rangos privados no autorizados |
| TLS | Verificación de certificado activa (CA configurada); sin «aceptar todo» |
| Autenticación | Usuario de solo lectura; secreto en el gestor; nunca en `configuracion` ni en los registros |
| Redirecciones | Desactivadas |
| Límites | Tiempo de espera, tamaño máximo de respuesta, número máximo de documentos por consulta y frecuencia mínima entre consultas |
| Datos | Solo los campos que usa el normalizador; `full_log` acotado |

**Viabilidad hoy.** El cliente PULL puede implementarse y probarse con un **servidor HTTP simulado** (como `StubIa` en las pruebas de IA) que devuelva el formato de la API de búsqueda del Indexer. Las alertas de ejemplo del corpus **AIT-ADS**, que son simuladas y CC BY 4.0, sirven como carga de prueba del normalizador. Queda **pendiente**: no se implementó en este hito por prioridad y presupuesto.

## 2. Postfix/Rspamd → colector de correo
1. Postfix recibe el correo del dominio de laboratorio. Rspamd (milter) analiza y decide: aceptar, marcar, rechazar o reescribir.
2. Un script local del gateway envía **metadatos** por `POST /api/ingesta/correo` con la clave de API de la fuente CORREO. La clave se crea en IncideSec y se muestra una sola vez. Los metadatos son: `Message-ID`, remitente, destinatario, asunto, resultados SPF/DKIM/DMARC, puntuación, símbolos de Rspamd, acción SMTP y nombres de adjuntos.
3. Distinguir en la señal tres cosas que no deben confundirse:
   - **Resultado del filtro:** puntuación y símbolos de Rspamd.
   - **Decisión SMTP efectiva:** código y acción de Postfix.
   - **Registro de IncideSec:** la señal, su estado y su revisión humana.
4. Pruebas: correos de laboratorio redactados (phishing simulado con dominios `.invalid` y uno legítimo), sin direcciones reales de terceros.

## 3. Qué entregar como evidencia (para 3.6)
Versiones instaladas, configuración sin secretos, conteo de señales por fuente, prueba de idempotencia, una señal de Wazuh y una de correo con su procedencia completa, y el registro de auditoría.
