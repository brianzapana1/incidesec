# Adaptador del gateway y módulo Lua de Rspamd: guía didáctica

**Estado de esta guía (2026-11-16).** Código IMPLEMENTADO en `gateway/`. Lo que está PROBADO es lo que dice la tabla de la sección 9; el resto está NO PROBADO o NO VALIDADO. Ningún componente de esta guía se ha validado en Ubuntu con Postfix y Rspamd reales.

**Relación con otros documentos.** La decisión de arquitectura está en `docs/arquitectura/DECISION_GATEWAY_SMTP_A_B_C.md`. El detalle de órdenes está en `docs/aprendizaje/gateway/ORDENES_DE_CORREO.md`. El procedimiento manual de Lua y HOLD está en `docs/integraciones/PRUEBA_MANUAL_LUA_HOLD_UBUNTU.md`; esta guía no lo repite.

---

## 1. Objetivo

El gateway de correo (Postfix y Rspamd) decide por sí mismo qué hace con cada mensaje. IncideSec no interviene en esa decisión. Lo que hace el adaptador es **informar** a IncideSec de lo que ya pasó, **recibir** políticas publicadas desde IncideSec y **ejecutar** órdenes aprobadas de retención o liberación, siempre sobre un único mensaje y comprobando antes el estado real.

## 2. Problema

Tres cosas deben ser ciertas al mismo tiempo:

- Ningún mensaje se pierde si IncideSec no responde: los eventos esperan en disco.
- Ningún comando privilegiado puede usarse para algo distinto de lo previsto.
- Lo que IncideSec registra como «aplicado» o «ejecutado» debe ser verdad.

El adaptador resuelve esto con cola en disco, idempotencia, huella de configuración y un único envoltorio privilegiado.

## 3. Idea general

```
Postfix (registro)  ──postfix──>  cola en disco  ──enviar──>  POST /api/ingesta/correo  ──>  IncideSec
Rspamd (metadata)   ──escuchar──>  cola en disco  ──┘

IncideSec  ──GET /politicas──>  sincronizar  ──escribe──>  politicas.json  ──lee──>  Rspamd (módulo Lua)
                                    └──rspamadm configtest y reload──> Rspamd
                                    └──POST /politicas/{id}/resultado──> IncideSec

IncideSec  ──GET /ordenes──>  ejecutar_ordenes  ──estado_cola (postqueue -j)──> Postfix
                                    └──sudo incidesec-postsuper──> postsuper ──> Postfix
                                    └──POST /ordenes/{id}/resultado──> IncideSec
```

---

## 4. Archivos y componentes reales

| Archivo | Qué es |
|---|---|
| `gateway/adaptador/incidesec_adaptador.py` | Programa de biblioteca estándar (Python 3.11 o superior). Subcomandos: `postfix`, `escuchar`, `enviar`, `politicas`, `ordenes`. |
| `gateway/adaptador/test_adaptador.py` | Pruebas unitarias del adaptador. No se instala en el gateway. |
| `gateway/rspamd/incidesec_politicas.lua` | Módulo Lua que aplica las políticas en Rspamd. |
| `gateway/scripts/incidesec-postsuper` | Envoltorio de root: el único comando privilegiado. |
| `gateway/simulacion/ciclo_simulado.py` | Ciclo simulado (Postfix y Rspamd simulados) que importa el adaptador real. Solo laboratorio. |
| `backend/.../GatewayAdaptadorSimulacionIT.java` | Prueba de integración que ejecuta el ciclo simulado contra el backend real. |

---

## 5. Funciones del adaptador, con su papel

### 5.1 Entrada de eventos

| Función | Qué hace | Validaciones |
|---|---|---|
| `TraductorPostfix` (clase, línea 239) | Lee líneas del registro de Postfix y genera eventos ENTREGA (`sent`, `deferred`, `bounced`) y FILTRADO con la acción efectiva (`milter-reject`, `milter-hold`, `hold`). | Expresiones regulares fijas. Una línea que no encaja se cuenta como no procesada. |
| `leer_postfix(flujo, spool)` (línea 296) | Lee la entrada estándar del subcomando `postfix` y encola los eventos. | Devuelve el número de líneas no procesadas. |
| `traducir_rspamd(d)` (línea 321) | Convierte el JSON de `metadata_exporter` en eventos FILTRADO con puntuación, símbolos y la acción **propuesta**. | La acción propuesta de Rspamd nunca se toma como acción SMTP. |
| `crear_receptor(spool, puerto)` (línea 355) | Servidor HTTP en `127.0.0.1` que recibe el JSON de Rspamd (`escuchar`). | Solo escucha en loopback. No autentica (límite conocido). |
| `sanear(e)` (línea 58) | Quita caracteres de control y de formato y limita la longitud de cada campo. | Evita que un remitente provoque el descarte del evento. |
| `encolar(spool, evento)` (línea 90) | Escribe el evento como archivo en la cola. | Escritura atómica (`_escribir`). |

### 5.2 Envío a IncideSec

| Función | Qué hace |
|---|---|
| `enviar(spool, url, clave)` (línea 125) | Entrega la cola en lotes de hasta 100 eventos con la clave INGESTA. Con idempotencia: IncideSec deduplica. Si no responde, o responde 3xx, 401, 403, 429 o 5xx, no se pierde nada: el evento sigue en disco y se reintenta. Un rechazo definitivo de IncideSec aparta el evento a `rechazados/` (`_apartar`); un FILTRADO que aún no tiene correlación se reintenta más tarde (`_reintentar_luego`). |
| `_SinRedireccion` (línea 117) | Impide seguir redirecciones HTTP: la clave no viaja a otro destino. |

### 5.3 Políticas

| Función | Qué hace |
|---|---|
| `validar_despliegue(d)` (línea 390) | Comprueba la huella SHA-256 de la configuración y un esquema cerrado (claves exactas, tipos, listas no vacías, código con formato). Si algo no cuadra, lanza `ValueError` con un motivo (`HASH_NO_COINCIDE`, `CONFIG_INVALIDA`). |
| `sincronizar(archivo, url, clave, …)` (línea 425) | Tira los despliegues pendientes, escribe el archivo que lee Rspamd, ejecuta `rspamadm configtest` y `sudo -n systemctl reload rspamd`, y confirma `CONFIRMADO` o `FALLIDO`. Si algo falla, restaura el archivo anterior y vuelve a recargar. |
| `_ejecutar_ordenes(ordenes, ejecutar)` (línea 414) | Ejecuta las órdenes fijas `ORDENES_APLICAR` y devuelve el nombre de la que falla, sin su salida. |
| `ORDENES_APLICAR` (línea 387) | Lista fija: `rspamadm configtest` y `sudo -n systemctl reload rspamd`. Nada de la API se ejecuta. |

### 5.4 Órdenes de retención y liberación

| Función | Qué hace |
|---|---|
| `tomar_cerrojo(archivo)` (línea 616) | `flock` exclusivo no bloqueante sobre `spool/ordenes.lock`. Impide que dos vueltas de `ordenes` ejecuten `postsuper` a la vez. En Windows no hay cerrojo: devuelve `True`. |
| `ejecutar_ordenes(spool, url, clave, …)` (línea 533) | Pide `GET /ordenes`, resuelve cada orden nueva, guarda el resultado en `ordenes-resueltas.json` **antes** de confirmarlo y confirma `POST …/resultado`. Si la confirmación se pierde, la vuelta siguiente solo reconfirma. |
| `estado_cola(cola, ejecutar)` (línea 518) | Ejecuta `postqueue -j` y busca el mensaje por `queue_id`. Devuelve `None` si ya no existe. |
| `_resolver_orden(o, ejecutar)` (línea 589) | Valida tipo y cola; compara estado y destinatario; ejecuta `sudo -n /usr/local/sbin/incidesec-postsuper liberar|retener <cola>`; devuelve `[estado, codigo]`. |

Orden de comprobaciones en `_resolver_orden`:

1. Tipo válido y cola con el patrón `[0-9A-Za-z]{6,20}`. Si no, `ORDEN_INVALIDA`.
2. `postqueue -j` responde. Si falla, `POSTQUEUE_NO_DISPONIBLE`.
3. La cola existe. Si no, `NO_EN_COLA`.
4. Si IncideSec informó el destinatario, debe figurar en el mensaje. Si no, `MENSAJE_DISTINTO`.
5. LIBERAR exige `queue_name = hold` (si no, `NO_EN_HOLD`). RETENER no debe estar ya en hold (si no, `YA_EN_HOLD`).
6. Se ejecuta el envoltorio. Si no es ejecutable, `POSTSUPER_NO_EJECUTABLE`; si devuelve error, `FALLO_POSTSUPER`.
7. Éxito: `EJECUTADA` con código `LIBERADA` o `RETENIDA`.

### 5.5 Línea de órdenes

`main(argv)` (línea 638) lee el subcomando, toma la clave de su variable de entorno (`INCIDESEC_CLAVE_COLECTOR`, `INCIDESEC_CLAVE_POLITICAS` o `INCIDESEC_CLAVE_ORDENES`), exige `INCIDESEC_URL` con `https://` y, solo para `ordenes`, toma el cerrojo. Si otra vuelta lo tiene, imprime `omitida: YA_EN_EJECUCION` y no hace nada.

---

## 6. Módulo Lua (`gateway/rspamd/incidesec_politicas.lua`)

Qué hace: al cargar, lee `/var/lib/incidesec-adaptador/politicas.json` (`RUTA`), descarta las políticas inactivas o con acción desconocida, las ordena por prioridad y deja un símbolo `INCIDESEC_POLITICA` con `codigo:version`.

Puntos clave:

- `cargar()`: si el archivo no existe, no hay políticas; si existe pero no se puede analizar, lanza error a propósito para que `configtest` o la recarga fallen (y el adaptador informe `FALLIDO`).
- `cumple(task, c)`: todas las condiciones presentes deben cumplirse (Y); dentro de una lista basta un valor (O). Condiciones: puntuación mínima, SPF, DKIM, DMARC, símbolos, dominios de destino, remitentes y adjuntos por SHA-256.
- `register_symbol` con `type = "postfilter"`: se evalúa al final del análisis, con puntuación y símbolos ya calculados.
- La acción se aplica con `task:set_pre_result({ action = ACCION[p.accion], message = mensaje, module = "incidesec" })` (línea 129). RETENER usa `quarantine` con `message` nil, como pide la documentación de Rspamd.

**Lo que NO está verificado en la VM:**

1. Que `/etc/rspamd/lua.local.d/` se cargue automáticamente.
2. Que `set_pre_result` fije la acción desde un postfiltro. La documentación lo describe «para prefiltros» y no lo prohíbe en postfiltros. El plugin oficial `force_actions.lua` lo llama desde símbolos `postfilter` con la forma de tabla.
3. Que `quarantine` llegue a Postfix como HOLD (`milter-hold`, `postqueue -j` con `queue_name` `hold`).
4. El cuerpo en C de `lua_task_set_pre_result` no se pudo leer. Queda pendiente (SMTP-06).

Si el punto 2 o 3 falla, la decisión está en `docs/estado/HANDOFF_OPUS.md` tarea 2.

---

## 7. Envoltorio privilegiado (`gateway/scripts/incidesec-postsuper`)

Es el único comando que el adaptador puede ejecutar como root. Recibe exactamente 2 argumentos. Acepta `liberar` (ejecuta `postsuper -H <cola>`) o `retener` (ejecuta `postsuper -h <cola>`). Valida la cola: solo letras y dígitos, entre 6 y 20 caracteres. Rechaza `ALL`, `-`, comodines y cualquier otra cosa. La regla de sudoers autoriza solo este archivo.

---

## 8. Simulación adaptador-backend (`gateway/simulacion/ciclo_simulado.py`)

Qué es: un programa que importa `incidesec_adaptador.py` real y lo hace trabajar contra un backend real. **Postfix y Rspamd se simulan** con un archivo JSON. `postqueue -j`, `sudo incidesec-postsuper` y `rspamadm`/`systemctl reload` se responden desde ese archivo. Las muestras de registro son sintéticas.

Qué prueba: que el código del adaptador y los contratos HTTP con el backend cooperan en 8 escenarios (sección 9 de `INFORME_FASE_A_GATEWAY_LOCAL.md`).

Qué NO prueba: nada sobre Postfix 3.8.6, Rspamd 4.3.0 ni el gateway de Azure.

Lo ejecuta `GatewayAdaptadorSimulacionIT` (1/1): levanta un servidor HTTP local, lanza el script con las claves por variable de entorno y comprueba los resultados.

---

## 9. Pruebas y estado real

| Parte | Prueba | Resultado | Estado |
|---|---|---|---|
| Cola, envío, reintentos, idempotencia | `test_adaptador.py` | PROBADO con muestras sintéticas | PROBADO |
| Traducción Postfix y Rspamd | `test_adaptador.py` | PROBADO con muestras sintéticas | NO VALIDADO con Postfix ni Rspamd reales |
| Políticas (validación, instalación, rollback) | `test_adaptador.py` | PROBADO con muestras sintéticas | NO VALIDADO en la VM |
| Órdenes (resolución y confirmación) | `test_adaptador.py` | PROBADO con muestras sintéticas | NO VALIDADO con `postsuper` real |
| Cerrojo `tomar_cerrojo` | Prueba omitida en Windows | NO PROBADO | NO PROBADO en Ubuntu |
| Ciclo simulado completo | `GatewayAdaptadorSimulacionIT` 1/1 | PROBADO con Postfix y Rspamd simulados | NO VALIDADO |
| Módulo Lua | Ninguna en el entorno de desarrollo | NO PROBADO | NO VALIDADO (SMTP-06) |
| Envoltorio `incidesec-postsuper` | Probado con `sh` (Git Bash en Windows) | PROBADO con `sh` (sin detalle de casos en el relevo) | NO INSTALADO en la VM |

Cifras del adaptador: 34 pruebas, 1 omitida (`python -m unittest test_adaptador` en `gateway/adaptador`). Cifra reportada por el agente principal.

---

## 10. Límites conocidos

- `ordenes-resueltas.json` no se poda: crece con cada orden.
- `crear_receptor` no autentica: cualquier proceso local puede encolar eventos FILTRADO. Mitigación: gateway dedicado.
- En Windows no hay cerrojo: el laboratorio no debe usar varias vueltas en paralelo.
- Una EN_PROCESO atascada no se reintenta sola: IncideSec la alerta y una persona la reconcilia (`docs/aprendizaje/gateway/ORDENES_DE_CORREO.md`).
