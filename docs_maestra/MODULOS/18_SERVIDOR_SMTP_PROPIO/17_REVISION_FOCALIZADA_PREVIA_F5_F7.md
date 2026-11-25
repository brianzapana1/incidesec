# 17 — Revisión focalizada previa a F5, F6 y F7

> **ESTADO (2026-11-25):** revisión **REALIZADA** (lectura del código por el subagente `auditor-incidesec`, solo lectura; decisión y correcciones del agente principal). Correcciones **IMPLEMENTADAS** y **PROBADAS EN WINDOWS** (`mvn -B -ntp verify`: 138 correctas, 0 fallos, 1 omitida). **PENDIENTE DE UBUNTU.** La validación Ubuntu de F2–F4 (doc 16) sigue en curso sobre `0e7a6e4`; esta revisión no la sustituye.

## 1. Para qué sirve esta revisión

Antes de conectar el servidor con IncideSec (F5), de entregar correo a buzones (F6) y de añadir TLS y autenticación de remitentes (F7), había que comprobar que las fases ya hechas (F2 cola, F3 abuso, F4 análisis) no tenían defectos que esas fases fueran a **propagar**. El ejemplo más claro: F6 entregará al buzón todo mensaje que la política deje en `PENDIENTE_ENTREGA`. Si el análisis de F4 no ve un adjunto ejecutable, F6 lo entregaría.

**Hallazgo bloqueante** (definición sencilla): un defecto que impide empezar una fase sin heredar el riesgo. **Definición técnica:** una condición cuyo impacto en la fase siguiente es inaceptable y cuya corrección no puede posponerse sin invalidar las garantías de esa fase.

## 2. Clasificación

- **BLOQUEANTE:** se corrigió antes de la fase afectada.
- **CORREGIR EN ESTE BLOQUE:** corregido aquí aunque no bloquee.
- **PENDIENTE JUSTIFICADO:** queda registrado con su motivo.
- **DESCARTADO CON EVIDENCIA:** se comprobó que no es un defecto.

## 3. Matriz de hallazgos

| Hallazgo | Evidencia (ruta y método) | Impacto | Clasificación | Corrección realizada | Prueba |
|---|---|---|---|---|---|
| NUEVO-01 | `analisis/AnalizadorMensaje.separar`: una línea sin `:` hacía `break` | Content-Type posterior no leído; adjunto invisible; ENTREGAR | BLOQUEANTE F6 | Marca `ISC_CABECERA_MALFORMADA` y sigue leyendo; suelo de retención | REV-MIM-01 |
| NUEVO-02 | `AnalizadorMensaje.hoja` y `parte`: desde 50 adjuntos o 100 partes no se revisaban extensiones | adjunto 51 `.exe` sin indicador | BLOQUEANTE F6 | La extensión se revisa siempre; `ISC_LIMITE_ANALISIS` activa el suelo | REV-MIM-02 |
| NUEVO-03 | `AnalizadorMensaje.parte` (boundary ausente o > 70) y `Politica.PREDETERMINADA` = ENTREGAR | cuerpo sin analizar entregable | BLOQUEANTE F6 | **Suelo no configurable** en `ClasificadorPoliticas.clasificar`: con `ISC_CABECERA_MALFORMADA`, `ISC_MIME_MALFORMADO`, `ISC_LIMITE_ANALISIS` o `ISC_ERROR_ANALISIS`, ENTREGAR/ADVERTIR pasan a RETENER con regla `SUELO_ANALISIS_INCOMPLETO` | REV-MIM-03 |
| H-F4-01 | `AnalizadorMensaje.nombreArchivo`: sin RFC 2047 | `=?UTF-8?B?…exe?=` no se detectaba | CORREGIR | `palabrasCodificadas` (B y Q; charset desconocido = malformado) | REV-EXT-01 |
| H-F4-02 | idem: sin continuaciones RFC 2231 | `filename*0`/`*1` evadían | CORREGIR | `continuaciones` | REV-EXT-01 |
| H-F4-03 | `AnalizadorMensaje.parte`: `message/rfc822` era hoja | adjunto dentro de un correo adjunto invisible | CORREGIR | se analiza por dentro (profundidad + 1); con base64 = malformado (RFC 2046 §5.2.1) | REV-MIM-04 |
| H-F4-04 | `AnalizadorMensaje.revisarExtensiones` | `factura.exe.` y `factura.exe:flujo` evadían | CORREGIR | quita puntos/blancos finales y revisa lo anterior a `:` | REV-EXT-01 |
| NUEVO-04 | `AnalizadorMensaje.parametros` (`putIfAbsent`) y cabeceras duplicadas | cada cliente puede ver un nombre distinto | CORREGIR | parámetro o cabecera MIME repetidos marcan `ISC_MIME_MALFORMADO` | REV-MIM-05 |
| H-F4-07 | `Politica.Decision.comoAtributos`: `decision.coincidentes` sin tope | > 8192 caracteres: estado ilegible, 451 permanente | CORREGIR | 20 códigos + `decision.coincidentes.total` | REV-POL-01 |
| NUEVO-05 | `cola/ColaDurable.abrir`: espacio libre medido para una sola recepción | N recepciones simultáneas violan `minLibre` | CORREGIR | se exige `minLibre + (enCurso+1)·maxOctetosMensaje`, dentro del bloque sincronizado | suite F2 (regresión) |
| NUEVO-06 | `ColaDurable.recuperar`: una `IOException` al borrar o apartar abortaba el arranque; `Principal` no capturaba `RuntimeException` | servidor que no arranca por un archivo | CORREGIR | aviso y conteo como «ignorado» por entrada; `Principal` sale con 3 también ante `RuntimeException` | suite F2 |
| NUEVO-07 | `ColaDurable.BorradorDurable.deshacer` dependía de indicadores | estado sin contenido si `mover` lanzaba tras renombrar | CORREGIR | borra las rutas finales si existen (el id es exclusivo del borrador) | suite F2 |
| NUEVO-08 | `red/ServidorSmtp.atender` registraba IP:puerto | dato personal en el registro | CORREGIR | se registra solo el id de conexión | F3-LOG |
| NUEVO-09 | `ServidorSmtp.aceptarConexiones`: `accept()` fallido sin pausa | bucle apretado ante EMFILE | CORREGIR | pausa de 100 ms | — (no reproducible sin agotar descriptores) |
| NUEVO-15 | backend: `GET /api/ingesta/correo/politicas` solo da despliegues pendientes | un gateway sin estado no reconstruye las reglas | MITIGADO en F5 | caché local durable (doc 18); la reconstrucción tras pérdida total queda PENDIENTE (mismo límite que el adaptador Python) | F5 |
| NUEVO-16 | `ColaDurable` sin transición de estado | no hay liberación ni entrega | BLOQUEANTE F5/F6 | se resuelve en F5 (`cambiarEstado`) | F5 |
| H-INT-18 | backend `PoliticaCorreoValidador` (sin `indicadores`; con `simbolos`, `spf`, `dkim`, `dmarc`) frente a `Politica` | formatos incompatibles | BLOQUEANTE F5 | decisión D-SMTP-F5-02 (doc 18) | F5 |
| NUEVO-10, 11, 12, 13, 14 | backend (despliegues sin caducidad; CONFIRMADO con hash distinto responde 200; excepción de BD revierte el lote; `referenciaLog` validada antes de sustituir direcciones; revocar ORDENES deja órdenes EN_PROCESO) | operación | PENDIENTE JUSTIFICADO | sin cambios en el backend (no son imprescindibles para F5); NUEVO-11 se mitiga en el cliente SMTP leyendo el `estado` de la respuesta | — |
| H-INT-16 | V9 en `incidesec_staging` sin verificar | liberación directa | PENDIENTE (entorno) | no se toca staging | — |
| H-F4-05, 06, 08, 09, 10; H-F3-01, 03, 04 | ver docs 14 y 15 | bajos | PENDIENTE JUSTIFICADO | — | — |
| Limpieza que destruye un aceptado | `BorradorDurable.close` deshace solo si `!confirmado`; `confirmado` se fija antes del 250 | — | DESCARTADO CON EVIDENCIA | — | F2-FAL-* |
| Consistencia dependiente del *shutdown hook* | `Principal` solo cierra; `recuperar()` no depende de él | — | DESCARTADO CON EVIDENCIA | — | F2-PRO-01 |
| POR_VERIFICAR | cerrar un segundo canal de `cola.lock` en la misma JVM puede soltar el cerrojo POSIX del proceso | exclusión entre instancias en la misma JVM | PENDIENTE DE UBUNTU | — | — |

## 4. Los estados de un mensaje, sin confundirlos

| Término | Qué significa en este servidor | Dónde se ve |
|---|---|---|
| Recibido | los octetos de DATA llegaron por el socket | `LectorDatos.leer` |
| Temporal | escrito en `tmp/`; nunca aceptado; se borra al arrancar | `tmp/<id>.eml` |
| Persistido | contenido y estado con `fsync` y renombrados | `mensajes/`, `estado/` |
| Aceptado | publicado `estado/<id>.properties` (punto de aceptación) | `BorradorDurable.confirmar` |
| Respuesta positiva enviada | `250 … queued as <id>` escrito en el socket | `SesionSmtp.data` |
| Respuesta positiva recibida | el cliente la leyó; **el servidor no puede saberlo** | — |
| Procesado | evento informado a IncideSec (F5) | `outbox/` (doc 18) |
| Entregado | copia publicada en el buzón del destinatario (F6) | doc 19 |

Si el `250` se pierde en la red, el cliente reintenta y habrá un **duplicado**, no una pérdida. Esto es *al menos una vez*, no *exactamente una vez*. Una prueba de `kill -9` no equivale a un corte de energía: el corte depende además del disco y de su caché, que el programa no controla.

## 5. Explicación oral (≈ 1 minuto)

«Antes de conectar el servidor con IncideSec revisamos lo ya hecho. El problema serio era que el analizador, ante un mensaje mal formado o demasiado grande, dejaba de mirar y la política por defecto lo dejaba para entrega. Lo corregimos de dos maneras: el analizador ahora sigue leyendo y reconoce más trucos de nombres de adjunto, y añadimos un suelo que nadie puede desactivar: si el análisis quedó incompleto, el mensaje se retiene. También endurecimos la cola: comprueba el espacio para todas las recepciones a la vez y no deja de arrancar por un archivo dañado.»

## 6. Preguntas de defensa

1. **¿Por qué un suelo no configurable y no una regla más de la política?** Porque la política la escribe una persona y puede equivocarse u olvidarla; el suelo protege justo el caso en que el análisis no sabe lo que hay dentro. RECHAZAR y DIFERIR se respetan porque son más estrictos.
2. **¿Retener todo lo malformado no bloquea correo legítimo?** Puede retener alguno; queda aceptado y recuperable por una orden de liberación (F5). Se prefirió un falso positivo recuperable a entregar un ejecutable sin ver.
3. **¿Por qué se descuenta dos veces lo ya escrito en el espacio libre?** Porque saber cuánto ha escrito cada recepción exigiría estado compartido en cada escritura; la sobreestimación es segura (puede dar 452 antes de lo estrictamente necesario, nunca llenar el disco).
4. **¿La revisión prueba que F2–F4 funcionan en Ubuntu?** No. Son pruebas en Windows; la validación Ubuntu (doc 16) sigue pendiente.

**Errores conceptuales a evitar:** decir que los indicadores `ISC_*` son un antivirus; decir que la cola garantiza «exactamente una vez»; confundir aceptado con entregado.
