# Informe de cierre: preparación de C4 (Wazuh)

Fecha: 2026-11-10. Último commit: `cd6d4e6` (C3, adaptador de señales de correo). **Esta preparación no tiene commit al redactar**; su hash se registrará al commitear. Estado: **IMPLEMENTADO y PROBADO a nivel unitario; NO VALIDADO.**

Este informe no reejecuta ninguna prueba. Las cifras son las comunicadas por el agente principal. Lo que no se comunicó se marca POR VERIFICAR.

## 1. Alcance

Preparación de C4 sin conexión a Wazuh:
- `WazuhNormalizador` (`backend/src/main/java/com/incidesec/backend/integraciones/servicio/WazuhNormalizador.java`): convierte una alerta del Wazuh Indexer (`_source` más `_id`) en los campos de `senales` y `senales_wazuh`. Es puro: sin red ni BD.
- `DestinoSaliente` (`.../servicio/DestinoSaliente.java`): valida un destino antes de cualquier petición saliente (anti-SSRF). Todavía no hay cliente HTTP.
- Documento de análisis `docs/md_desactualizados/arquitectura/ANALISIS_AGENTES_WAZUH.md` (propuesta de la tabla `agentes_wazuh`, no creada).

**No incluye:** cliente HTTP, persistencia de señales Wazuh, endpoint, autenticación, conexión a ningún Wazuh, migración alguna, ni cambios en Postman (no hay endpoint nuevo).

## 2. Archivos

Código (nuevos, sin seguimiento en git al redactar):
- `backend/src/main/java/com/incidesec/backend/integraciones/servicio/WazuhNormalizador.java`
- `backend/src/main/java/com/incidesec/backend/integraciones/servicio/DestinoSaliente.java`
- `backend/src/test/java/com/incidesec/backend/integraciones/WazuhNormalizadorTest.java` (13 anotaciones `@Test`)
- `backend/src/test/java/com/incidesec/backend/integraciones/DestinoSalienteTest.java` (9 anotaciones `@Test`)

Documentación (esta sesión del documentador):
- `docs/estado/ESTADO_ACTUAL.md` (encabezado, §3, §4, §5, §9, §10, §11)
- `docs/estado/DECISIONES_TECNICAS.md` (filas D-C4-01 a D-C4-06, añadidas tras D-C3-07)
- `docs/estado/PLAN_TRABAJO_PENDIENTE.md` (encabezado, filas C3, C4 y C5, Wazuh en §3 y §6)
- `docs/arquitectura/GUIA_COMPLETA_MODULO_INTEGRACIONES.md` (encabezado, §1, §14.14, §18 y nueva §19)
- `docs/academico/MATRIZ_TRAZABILIDAD.md` (fila «Alertas de Wazuh»)
- `docs/pruebas/2026-11-10/INFORME_CIERRE_PREPARACION_C4_WAZUH.md` (este archivo)

No se tocó: código Java, SQL, Postman, `REFERENCIA_ACADEMICA_INCIDESEC.md`, Word, diagramas, `CLAUDE.md`.

## 3. Pruebas (comunicadas; no reejecutadas)

| Prueba | Resultado comunicado | Estado |
|---|---|---|
| `WazuhNormalizadorTest` | 13 `@Test` | Unitaria; ejecución individual no comunicada |
| `DestinoSalienteTest` | 9 `@Test` | Unitaria; ejecución individual no comunicada |
| `mvn -B -ntp verify -Pintegracion` contra `Incidesec_test` | 274 pruebas, 0 fallos, BUILD SUCCESS, tras las correcciones de la auditoría | Fecha y hora POR VERIFICAR. Sin ITs nuevos de C4 (la cifra coincide con la de C3) |
| `mvn -B -ntp test` (total) | No comunicado | POR VERIFICAR |
| `backend\scripts\probar-arranque.ps1` | No comunicado | **POR VERIFICAR** (requisito de cierre si cambia el backend) |

Las pruebas unitarias usan documentos de alerta sintéticos y un resolutor DNS simulado. **No validan ninguna alerta real de Wazuh ni una resolución DNS real.** El hallazgo real de las pruebas fue que los hosts numéricos no canónicos (`0177.0.0.1`, `0x7f.1`, `2130706433`, `127.1`) se leen de forma distinta según la pila; por eso se rechazan.

## 4. Auditoría estática

Corregidos en la preparación: ALTO (la excepción de recursos confiables relajaba todas las direcciones; ahora solo RFC1918 y ULA), nivel entero exacto, ids solo texto, título VARCHAR(250) (se trunca por puntos de código), prefijos IPv6 e IPv4, puerto vacío, punto final, plazo DNS de 3 s, surrogates e IPv4 con ceros a la izquierda.

Pendientes: ver §6.

## 5. Estado por nivel

- **DISEÑADO:** D-C4-01 a D-C4-06; `agentes_wazuh` (propuesta, sin DDL).
- **IMPLEMENTADO:** `WazuhNormalizador`, `DestinoSaliente` (sin uso en código de producción).
- **PROBADO:** unitario, con documentos sintéticos y resolutor simulado (cifras de §3).
- **VALIDADO:** ninguno. No hay Wazuh, Indexer ni DNS reales.

## 6. Discrepancias código ↔ documentos y pendientes

1. **CERRADA (2026-11-10):** `DestinoSaliente.admitidaParaConfiable` (rama IPv4) admitía CGNAT (100.64/10), `192.0.2.0/24`, `198.18.0.0/15`, `192.88.99.0/24` y otros rangos, contra la política escrita. Corregida: ahora un recurso confiable IPv4 es solo RFC1918 (`isSiteLocalAddress`) o una dirección pública; con pruebas para 100.64.0.9, 192.0.2.5, 198.18.0.1 y 192.88.99.2 (rechazadas) y 172.16.0.1 (admitida) y 172.32.0.1 (pública, admitida). Regresión: `mvn -B -ntp verify -Pintegracion` 274 pruebas, 0 fallos; `probar-arranque.ps1` ARRANQUE VERIFICADO tras la corrección.
2. `FuenteValidador.endpoint` acepta `http` y hosts internos y **no usa** `DestinoSaliente` (confirmado: ningún archivo de `backend/src/main` referencia `DestinoSaliente` ni `WazuhNormalizador`). D119 sigue vigente.
3. El documento de C3 y la guía decían «sin commit»; `git log` muestra `cd6d4e6`. Corregido. `ESTADO_ACTUAL` §9 decía último commit `70d8cff`; corregido a `cd6d4e6`.
4. `location` y `manager` del detalle técnico se guardan sin redactar (pendiente de lista blanca).
5. Detección de Defender por `providerName` declarado: no verificada contra un Wazuh real.
6. `indexerDocumentoId`, documentado como opcional, rechaza la alerta si no es válido (`CAMPO_INVALIDO`). Coherente con el código; se anota.
7. Decisión pendiente del estudiante: `agentes_wazuh` (V5). Sin ella, el PULL desde un Manager compartido no atribuye organización.
8. `DestinoSaliente.resolutorSistema`: el DNS real no está probado (POR VERIFICAR). Al expirar el plazo, la tarea no se interrumpe, solo se cancela su resultado.
9. La validación de `DestinoSaliente` no es protección: sin cliente que conecte a la IP validada, el TOCTOU (DNS rebinding) sigue abierto hasta que exista ese cliente.

## 7. Siguientes pasos

1. Verificar los Markdown y registrar el hash del commit de la preparación de C4.
2. Ejecutar `backend\scripts\probar-arranque.ps1` (sin ejecutar; POR VERIFICAR).
3. Corregir o decidir la discrepancia 6.1 antes de cualquier cliente HTTP.
4. Cerrar el SSRF: activación PULL por `DestinoSaliente`; cliente con IP fijada, sin redirecciones, TLS con verificación, límite de tamaño y pruebas con servidor local simulado (D-C4-06).
5. Decisión del estudiante sobre `agentes_wazuh` (D-C4-05).
6. Instalación de un Wazuh de laboratorio para validar (no existe todavía).

## 8. Límites de este informe

- No se reejecutó ninguna prueba ni se consultó ninguna base.
- No se leyó ninguna alerta real ni ningún Wazuh.
- Las cifras de §3 provienen del agente principal y se citan con su fecha; no se han contrastado con un registro de ejecución.
