# Multiempresa sobre Wazuh: pertenencia de agentes, aislamiento y conectividad

Fecha: 2026-11-13. Estado: **IMPLEMENTADO y PROBADO con simulador** (controles de IncideSec, commits `9120e93` y `7791907`). **DISEÑADO, no ejecutado** (Wazuh, Azure, certificados y usuarios de servicio). La VM de Azure está apagada a propósito; ninguna afirmación de este documento sobre Wazuh real está validada.

Escenario del laboratorio: un Wazuh 4.14.10 compartido (Azure, `100.90.235.64`), con dos equipos que representan dos empresas:

| Agente | Equipo | Organización de IncideSec |
|---|---|---|
| `001` | BRIANPC (Windows 11 Pro) | Laboratorio A (`lab-brian-a.example`) |
| `002` | BRIAN (Windows 11 Home) | Laboratorio B (`lab-brian-b.example`) |

Ambos agentes están en el grupo `incidesec-lab-windows`. Un grupo de Wazuh es **configuración de recolección**, no una frontera entre empresas.

> **Nota (2026-11-13, consolidación final):** la modalidad DEDICADA exige además la **confirmación del operador** (`uuid-org@host:puerto=*` en `INCIDESEC_WAZUH_ASIGNACIONES`); la verificación sola no basta (auditoría A-1 y A-3; D-WZ-11). Los estados, los endpoints `…/wazuh/verificar` y la lista cerrada de operaciones (D-WZ-10) están en `docs/arquitectura/CONSOLIDACION_FINAL_ARQUITECTURA_Y_ESQUEMA.md` §4 y en `docs/arquitectura/GUIA_COMPLETA_MODULO_INTEGRACIONES.md` §26. Este documento conserva el análisis de A1 y la conectividad.

## 1. Hallazgo A1 y corrección

**Antes:** la pertenencia de un agente era «un registro APROBADO en `agentes_wazuh` de la organización». El único índice único era `(fuente_id, wazuh_agent_id)`, y el id lo escribía el ADMIN de la organización. Si dos organizaciones apuntaban sus fuentes al mismo Wazuh, el ADMIN de B podía solicitar y aprobar el `001` de A. Con una credencial de Indexer propia, B recibía las alertas de BRIANPC.

**Ahora** (sin DDL ni migraciones):

1. **Identidad del agente = (instancia Wazuh, id del agente).**
   - La instancia es el `host:puerto` normalizado del endpoint del Indexer: minúsculas, sin punto final y 443 por defecto (`AsignacionesWazuh.instancia`).
   - Dos instalaciones distintas pueden repetir `001`.
   - Cambiar la forma de la URL (mayúsculas, punto final, ruta) no cambia la instancia.
   - Usar un alias (otra IP u otro nombre) da otra instancia sin asignaciones, que además debe figurar en `INCIDESEC_SALIENTES_CONFIABLES` para que el sondeo conecte.
2. **Asignación administrativa por el operador de la plataforma.**
   - Se configura en `INCIDESEC_WAZUH_ASIGNACIONES`, con el formato `uuid-org@host:puerto=001|002,…`.
   - Nunca la decide un ADMIN de empresa.
   - Al arrancar, una configuración en la que un agente de una instancia va a dos organizaciones aborta el arranque.
   - Sustituye provisionalmente a una tabla de asignaciones del SUPERADMIN (V6, no autorizada), que es su lugar natural (§5).
3. **Se exige en dos puntos.**
   - **Al solicitar y al aprobar** (`AgenteService.exigirAsignado`):
     - Error 409 `AGENTE_NO_ASIGNADO`, genérico: no revela si el agente existe ni a quién pertenece.
     - El rechazo se audita (`AGENTE_NO_ASIGNADO_RECHAZADO`) con responsable, en una transacción propia.
     - Una fuente sin endpoint no tiene instancia: se puede registrar, pero no da acceso a datos.
   - **En cada sondeo** (`WazuhPullService`), que es el control definitivo:
     - Solo se consulta e importa lo que esté APROBADO en la organización **y** asignado por el operador para esa instancia.
     - Un registro aprobado heredado o insertado por SQL, sin asignación, no importa nada.
     - La auditoría lo registra como `SIN_ASIGNAR:n`.
     - Además se conserva la comprobación por alerta, porque el filtro del Indexer no es una frontera de confianza.
4. **Concurrencia.**
   - `pg_advisory_xact_lock(hashtextextended('agente-wazuh:instancia#id'))` serializa solicitudes y aprobaciones de una misma identidad hasta el commit.
   - Así, una misma identidad no queda vigente en dos fuentes de la organización.
   - Prueba de mutación: sin el bloqueo, la prueba de aprobaciones simultáneas falla 3 de 3 veces.
5. **Revocación.** Un agente revocado deja de importarse desde el sondeo siguiente.

Pruebas: `MultiempresaWazuhIT` (5) y `AsignacionesWazuhTest` (2). Detalle en `docs/pruebas/2026-11-13/INFORME_HITO_MULTIEMPRESA.md`.

**Límite que IncideSec no puede resolver por sí solo:** si la credencial de Indexer de una organización puede leer todo el índice, quien tenga esa credencial (el operador o un atacante que la robe) puede consultar Wazuh directamente fuera de IncideSec. La defensa en Wazuh es la §2.A.

## 2. Arquitecturas multiempresa

### A. Un Wazuh compartido por varias organizaciones

| Control | Diseño | Estado |
|---|---|---|
| Usuario de Indexer por organización | `incidesec_lector_<org>`, solo `read` sobre `wazuh-alerts-4.x-*` | DISEÑADO |
| Seguridad a nivel de documento (DLS) | En el rol de cada organización: `"dls": "{\"terms\": {\"agent.id\": [\"001\"]}}"`. `agent.id` es `keyword` en `wazuh-template.json` v4.14.0 (confirmado en la plantilla) | DISEÑADO. **POR VERIFICAR en el índice real** (la plantilla dinámica o un índice antiguo podrían tener otro tipo) |
| Que el rol no herede más | Comprobar con `GET _plugins/_security/authinfo` (y `account`), autenticado como el usuario de servicio, que los roles efectivos son **solo** `incidesec_lector_<org>`: ni `all_access`, ni `kibana_user`, ni `readall`, ni `backend_roles` que mapeen a otros | DISEÑADO |
| Prueba de DLS | Con el usuario de A: `_search` sobre `agent.id: 002` devuelve 0 aciertos; `_count` total = solo los de 001; `_mget` o `GET _doc/<id de B>` no devuelve el documento | DISEÑADO |
| Manager API | Usuario por organización con política `agent:read` sobre `agent:id:<sus agentes>` | DISEÑADO |
| Asignación en IncideSec | `INCIDESEC_WAZUH_ASIGNACIONES` (§1) | IMPLEMENTADO y PROBADO con simulador |
| Credencial ligada | `INCIDESEC_WAZUH_CRED_<ORG>` con `{organizacion, destino}`: otra organización no la usa | IMPLEMENTADO y PROBADO con simulador |
| Revocación | Retirar el agente de `INCIDESEC_WAZUH_ASIGNACIONES` y de la DLS del rol, revocar en IncideSec y rotar la contraseña del usuario de servicio | DISEÑADO |
| Etiquetas de agente | Las `labels` del `ossec.conf` local las controla quien administra el equipo: no prueban pertenencia. Las del `agent.conf` de un grupo las controla el Manager: son útiles para operar, pero no sustituyen la asignación ni la DLS | Análisis |
| Dashboard | Los tenants del Dashboard separan objetos guardados (visualizaciones), **no** documentos. Un usuario de Dashboard con permisos amplios ve todo. Para empresas que entren al Dashboard: usuarios con la misma DLS | Análisis |
| Riesgo de administración compartida | El administrador de Wazuh ve todas las alertas, y un error en la DLS expone a todos | Riesgo residual |

### B. Una instalación Wazuh por organización

| Criterio | Evaluación |
|---|---|
| Aislamiento | Máximo: otro Indexer, otra CA y otras credenciales. Un error de configuración afecta a una sola empresa |
| Seguridad | Sin DLS que mantener. La identidad de la instancia ya separa los agentes |
| Operación | N instalaciones que actualizar, respaldar y vigilar |
| Costo | La guía de inicio rápido de Wazuh indica 4 vCPU y 8 GiB para una instalación todo en uno pequeña. Es el tamaño de la VM actual, que ya consume créditos. Multiplicarlo por organización no es viable en el laboratorio |
| Escalabilidad | Lineal en costo. Una PYME con 10 a 50 equipos cabe en una instalación pequeña |
| Compatibilidad con IncideSec | Total: cada fuente apunta a su instancia y `AsignacionesWazuh` las distingue (prueba `dosInstalacionesWazuhPuedenRepetirElIdDeAgenteSinConfundirse`) |
| MYPES y PYMES | Adecuada cuando la empresa tiene o contrata su propio Wazuh o un proveedor lo administra para ella |

### Recomendación

- **Producción:** preferente **B**, una instalación por organización o una gestionada por el proveedor para cada cliente. Para un proveedor que atiende a varias PYMES en un Wazuh compartido, **A** solo con DLS por organización verificada, usuarios de servicio por organización, asignación por el operador y auditoría.
- **Laboratorio académico:** **A** (una VM). El aislamiento se demuestra en IncideSec con pruebas automatizadas; queda pendiente demostrarlo también en Wazuh mediante la DLS (cuando la VM se encienda, con autorización).

## 3. Conectividad del backend con el Indexer (VM apagada; nada ejecutado)

Datos del diagnóstico de solo lectura del estudiante:
- `wazuh-indexer` y `wazuh-manager` están activos.
- Manager en `0.0.0.0:55000` y `[::]:55000`.
- Indexer solo en `127.0.0.1:9200`, con `network.host: "127.0.0.1"`.
- UFW inactivo.
- NSG de Azure **sin verificar**.

No se afirma que el Manager esté expuesto a Internet: depende del NSG.

| Alternativa | Cómo | Ventajas | Riesgos | Decisión |
|---|---|---|---|---|
| **1a. Proxy Nginx en la VM** | Nginx escucha solo en `100.90.235.64:9200`; el Indexer sigue en loopback. TLS hacia IncideSec con un certificado `wazuh.incidesec.internal` firmado por la CA de Wazuh. Solo `GET` exacto a `/` (identificación: `cluster_uuid` y versión, que la verificación de conexión exige) y `POST` a `^/wazuh-alerts-4\.x-[^/]*/_search$` (lo demás, 403; corregido el 2026-11-13: sin `GET /` la verificación falla). `allow 100.105.247.111; deny all;` Hacia el Indexer: `proxy_ssl_verify on`, `proxy_ssl_trusted_certificate root-ca.pem`, `proxy_ssl_server_name on` y `proxy_ssl_name` igual al nombre del certificado del Indexer. La autenticación Basic pasa al Indexer, que aplica la DLS del usuario | No cambia `opensearch.yml`, el transporte ni Filebeat. Lista blanca de rutas. Rollback: detener Nginx | Un servicio nuevo. **POR VERIFICAR:** si el certificado del Indexer solo tiene SAN `IP:127.0.0.1`, comprobar que la verificación de Nginx valida esa IP; si no, emitir para el Indexer un SAN de nombre (requiere reiniciar el Indexer) | **Seleccionada**, condicionada a esa verificación |
| 1b. Tailscale Serve | `tailscale serve` hacia `https://127.0.0.1:9200` | Sin cortafuegos que tocar | Para un backend HTTPS con certificado privado exige `https+insecure://`, que **no verifica** el certificado del Indexer. Descartada por la regla de no aceptar certificados sin verificar | Descartada |
| 2. Acceso directo restringido | `http.host: ["127.0.0.1", "100.90.235.64"]` manteniendo `transport.host: 127.0.0.1` (no `network.host: 0.0.0.0`), certificado HTTP con SAN del nombre, UFW `allow in on tailscale0 to any port 9200` y NSG sin 9200 | Sin servicio nuevo | Reinicio del Indexer. Si `tailscale0` no existe al arrancar, el bind falla (hace falta dependencia de systemd). Cambia el certificado de la capa HTTP que usan Dashboard y Filebeat | Alternativa si 1a no valida |

Comprobaciones previas obligatorias, todas de lectura:
- NSG: reglas de entrada para 22, 443, 9200 y 55000.
- `ss -tlnp`.
- `opensearch.yml`: `http.*`, `transport.*` y `plugins.security.ssl.*`.
- SAN y CA de `indexer.pem` y `root-ca.pem`.
- `filebeat test output`.
- `systemctl status wazuh-dashboard`.
- `agent_control -l`.
- `tailscale status`.

Comandos en `docs/despliegue/PROCEDIMIENTO_WAZUH_REAL_AZURE.md` §A. Respaldo: copiar `opensearch.yml`, `api.yaml` y los certificados antes de tocar nada. Rollback: restaurarlos y reiniciar el servicio.

## 4. Credenciales de servicio

- **Una por organización y servicio:** Indexer `incidesec_lector_<org>` y Manager `incidesec_api_<org>`. Nunca el `admin` del Indexer ni `wazuh-wui`.
- **En BRIANPC**, variables de la sesión:
  - `INCIDESEC_WAZUH_CRED_<ORG>`: JSON `{organizacion, destino, usuario, password}`.
  - Contraseña tecleada en un aviso oculto. Nunca en el repositorio ni visible para el frontend.
  - El mecanismo DPAPI de `iniciar.ps1` cubre las contraseñas de BD y MFA. **No** cubre todavía estas variables: pendiente de extenderlo.
- **Rotación:** cambiar la contraseña en Wazuh, actualizar la variable y reiniciar el backend.
- **Revocación:** borrar el usuario interno o quitarle el rol.
- **Recuperación:** recrear el usuario con el procedimiento B3.

## 5. Futuro SUPERADMIN (V6)

La asignación agente → organización en un Wazuh compartido es una decisión de plataforma, no de una empresa. Con V6 autorizada, debería vivir en una tabla administrada por el SUPERADMIN, con auditoría de alta, cambio y baja, y reemplazar a `INCIDESEC_WAZUH_ASIGNACIONES`. La corrección actual **no depende** de V6.
