# Informe especial: expiración y cancelación de órdenes de correo (H-13)

Fecha: 2026-11-16. Ejecutado por Sonnet 5.5 en la rama `feat/gateway-smtp-control`. Base de la sesión: commit `e2e6f84`. Estado: cambios de código y de documentación SIN COMMIT al redactar; el commit lo decide el agente principal tras revisión y pruebas. No hay push.

**Lectura de estado (regla del proyecto):** IMPLEMENTADO y PROBADO en backend con `Incidesec_test`. NO VALIDADO con Postfix ni Rspamd reales, ni en Ubuntu. La parte de frontend no está implementada. Las fases B a F del encargo no se iniciaron.

---

## 1. Resumen en una página

Al revisar cómo viven las órdenes de retención y liberación de correo (H-13), encontré un defecto de diseño: el estado `CANCELADA` existía en la base de datos (V8), pero ningún código lo usaba. Eso tenía dos consecuencias graves para la seguridad del proceso:

1. Una orden abierta que nadie cerraba bloqueaba para siempre el índice único `ux_ordenes_correo_abierta`. Una nueva solicitud sobre el mismo correo daba 409 `ORDEN_EN_CURSO` sin salida.
2. Una aprobación antigua podía ejecutarse horas después de que alguien la diera, porque el gateway la tomaba en cualquier momento.

Lo que cambié:

- Plazos: SOLICITADA vence a las 24 horas; APROBADA sin tomar, a los 60 minutos de su decisión. EN_PROCESO no expira nunca (corrección posterior tras auditoría, §15). Las órdenes vencidas pasan a `CANCELADA` con resultado `EXPIRADA`.
- Cancelación manual de una SOLICITADA o APROBADA, por endpoint nuevo.
- Expiración aplicada en la misma transacción que la acción que la necesita, y en la toma del gateway, para que una aprobación vencida nunca llegue a ejecutarse.
- Una prueba de integración nueva, dos acciones de auditoría nuevas (`CORREO_ORDEN_EXPIRADA` y `CORREO_ORDEN_CANCELADA`) y una petición de Postman.
- Sin cambio de esquema.

Lo que NO está resuelto: una orden EN_PROCESO atascada (por ejemplo, la credencial que la tomó queda revocada) no tiene salida automática y no se puede cancelar (409 `ORDEN_NO_CANCELABLE`). Queda como tarea para Opus (`docs/estado/HANDOFF_OPUS.md`, tarea 3). Hallazgos de auditoría abiertos: 4, 6, 7, 8 y 9 (tarea 5).

---

## 2. Qué encontré

### 2.1 El defecto de la base de datos y del código

La migración V8 (`backend/sql/propuestas/V8__control_gateway_correo.sql`) define el CHECK de estado con siete valores: SOLICITADA, APROBADA, EN_PROCESO, EJECUTADA, FALLIDA, RECHAZADA y CANCELADA. El código no escribía CANCELADA en ningún punto. La única aparición en el servicio era el filtro de `listar` (`OrdenCorreoService`, línea 150), que admitía el valor para consultar, pero nada lo producía.

Consecuencias verificadas en el código:

- `ux_ordenes_correo_abierta` (índice único parcial sobre `(organizacion_id, senal_id, tipo)` con `WHERE estado IN ('SOLICITADA','APROBADA','EN_PROCESO')`) impide dos órdenes abiertas del mismo tipo para el mismo mensaje. Si la primera nunca se cierra, cada nueva solicitud choca con 409 `ORDEN_EN_CURSO`. El mensaje queda bloqueado para siempre desde la interfaz.
- `OrdenCorreoService.pendientes` tomaba las APROBADA sin mirar su antigüedad. Una aprobación de hace días podía ejecutarse hoy, sobre un mensaje que quizá ya había sido entregado por otra vía o que ya no era el mismo.

### 2.2 Lo que encontré al auditar el gateway (solo lectura, sin Ubuntu)

Revisé el código del gateway sin ejecutarlo. Resultados:

| Archivo | Lo que comprobé | Resultado |
|---|---|---|
| `gateway/scripts/incidesec-postsuper` | Exactamente 2 argumentos; cola con `[0-9A-Za-z]{6,20}`; solo `liberar` (`postsuper -H`) o `retener` (`postsuper -h`) con `exec`; rechaza `ALL`, `-` y comodines. | Correcto en lectura. La regla de sudoers debe limitarse a ese archivo. |
| `gateway/adaptador/incidesec_adaptador.py`, función `ejecutar_ordenes` | Valida id UUID y cola; comprueba el estado real con `postqueue -j`; LIBERAR exige cola en hold; RETENER exige que no esté en hold; exige que el destinatario coincida; guarda el resultado en `ordenes-resueltas.json` antes de confirmar. | Correcto en lectura. `EJECUTADA` no significa entregada. |
| Credenciales (H-14) | Ámbitos INGESTA, POLITICAS y ORDENES separados; las confirmaciones se auditan con la credencial en el detalle y actor nulo. | Correcto en lectura. |
| `gateway/rspamd/incidesec_politicas.lua` | `RETENER` llama a `task:set_pre_result("quarantine", nil, "incidesec")` desde un postfiltro. | NO VALIDADO. Cuatro puntos marcados `[VERIFICAR]` en su cabecera: carga automática de `lua.local.d`, que `set_pre_result` fije la acción desde un postfiltro, que `quarantine` llegue a Postfix como HOLD, y la forma de `get_from`. |
| Identidad de la cola | Postfix reutiliza los identificadores de cola. | La identidad se ancla a (organización, fuente, cola, destinatario, fecha). |

Menor: `ordenes-resueltas.json` nunca se poda; crece con cada orden.

---

## 3. Qué estaba mal, en el flujo anterior

Flujo anterior de una liberación:

```
SOLICITADA ──aprobar──> APROBADA ──gateway toma──> EN_PROCESO ──resultado──> EJECUTADA | FALLIDA
     |                                                  |
     └── nadie actúa: queda SOLICITADA para siempre     └── nadie confirma: queda EN_PROCESO para siempre
```

Problemas, en orden de gravedad:

1. APROBADA sin límite de edad: el gateway puede ejecutar una aprobación de hace días.
2. SOLICITADA sin límite de edad: bloquea la misma señal para siempre (409 `ORDEN_EN_CURSO`).
3. EN_PROCESO sin límite de edad: si la confirmación se pierde, bloquea para siempre (la corrección posterior tampoco lo resuelve; ver §15).
4. CANCELADA no tenía ninguna vía de entrada en el código.

---

## 4. Qué cambié

### 4.1 Archivos de código modificados

| Archivo | Cambio |
|---|---|
| `backend/src/main/java/com/incidesec/backend/integraciones/repositorio/OrdenCorreoRepositorio.java` | Nuevo record `Expirada(id, senalId, tipo)`. Nuevo método `expirar(org, fuenteId, senalId, horas, minutosAprobada)`: un `UPDATE … RETURNING` que pasa a CANCELADA con `resultado_codigo = 'EXPIRADA'` y `finalizada_at = now()`. Nuevo método `cancelar(org, id, motivo)`: `UPDATE` a CANCELADA con `resultado_codigo = 'CANCELADA'`; no toca `decidida_por`. |
| `backend/src/main/java/com/incidesec/backend/integraciones/servicio/OrdenCorreoService.java` | Constantes `HORAS = 24` y `MINUTOS_APROBADA = 60`. Método privado `expirar(org, fuenteId, senalId)` que audita `CORREO_ORDEN_EXPIRADA` sin actor. Método público `@Transactional cancelar(actor, permisos, ordenId, motivo)`: separación de funciones por tipo (403 `ACCESO_DENEGADO`); solo SOLICITADA o APROBADA (409 `ORDEN_NO_CANCELABLE`); audita `CORREO_ORDEN_CANCELADA` con el motivo, sin escribir `motivo_decision`. `expirar` ya no toca EN_PROCESO (ver §15). Llamadas a `expirar` en `solicitarLiberacion`, `retener`, `decidir` y `pendientes`. |
| `backend/src/main/java/com/incidesec/backend/integraciones/web/OrdenCorreoController.java` | Nuevo endpoint `POST /api/correo/ordenes/{id}/cancelar` con `@PreAuthorize` de cualquiera de `CORREO_RETENER`, `CORREO_LIBERAR_SOLICITAR` o `CORREO_LIBERAR_APROBAR`. Cuerpo `MotivoOrdenRequest` (`{motivo}`, obligatorio). |
| `backend/src/test/java/com/incidesec/backend/integraciones/OrdenesCorreoIT.java` | Nueva prueba `ordenesVencidasSeCancelanYLasPendientesSePuedenCancelar`. |
| `backend/postman/IncideSec.postman_collection.json` | Nueva petición "Cancelar orden aun no tomada…" dentro de la carpeta `8s` (ahora 7 peticiones). Usa la variable manual `ordenCorreoCancelarId`. Tiene un script que acepta 200, 403 o 409. Fuera del flujo del runner. |

Sin cambio de esquema: V8 ya admite CANCELADA y EXPIRADA como código (`resultado_codigo` admite `[A-Za-z0-9_.:/ -]`).

### 4.2 Por qué la expiración está donde está

La expiración no usa `@Scheduled`. Se aplica dentro de las operaciones que la necesitan, en la misma transacción:

- `solicitarLiberacion` y `retener`: antes de comprobar si hay una orden abierta, para que una vieja no bloquee la nueva.
- `decidir`: antes de aprobar, para que no se apruebe una solicitud ya vencida.
- `pendientes` (la toma del gateway): antes de tomar, para que una APROBADA vencida nunca llegue al gateway.

La última es la protección que importa para la seguridad. La cadena es: el gateway pide órdenes, el servicio vence las viejas, y solo después toma las vigentes, todo dentro de una transacción.

Ventaja: no hay un proceso de fondo que pueda fallar sin que nadie lo note. Desventaja: si nadie toca la señal ni el gateway consulta, la orden vencida sigue apareciendo con su estado guardado en los listados (ver sección 9).

---

## 5. Flujo nuevo, en diagrama de estados

```
crear (retener) ──> APROBADA ──(60 min sin tomar)──────────────┐
                      |                                          v
                      |── pendientes (gateway) ──> EN_PROCESO ──(no expira nunca)
                      |                              |
                      |                              ├── resultado EJECUTADA
                      |                              └── resultado FALLIDA
crear (liberar) ──> SOLICITADA ──(24 h)──> CANCELADA/EXPIRADA
                      |── aprobar (otra persona) ──> APROBADA
                      |── rechazar ──> RECHAZADA
SOLICITADA o APROBADA ──(cancelar, usuario con permiso del tipo)──> CANCELADA (resultado CANCELADA)
```

Cada flecha se explica en `docs/aprendizaje/gateway/ORDENES_DE_CORREO.md` §5.1.

---

## 6. Tabla de estados y quién los produce

| Estado | Lo produce | Puede pasar a | Código de resultado |
|---|---|---|---|
| SOLICITADA | `solicitarLiberacion` | APROBADA, RECHAZADA, CANCELADA (manual o expiración de 24 h) | — |
| APROBADA | `retener` (directo) o `decidir` (aprobación) | EN_PROCESO (`pendientes`), CANCELADA (manual o expiración de 60 min) | — |
| EN_PROCESO | `pendientes` (toma del gateway) | EJECUTADA, FALLIDA (no expira; cancelar da 409) | — |
| EJECUTADA | `resultado` del gateway | — | `LIBERADA` o `RETENIDA` |
| FALLIDA | `resultado` del gateway | — | `NO_EN_COLA`, `MENSAJE_DISTINTO`, `NO_EN_HOLD`, etc. |
| RECHAZADA | `decidir` (rechazo) | — | — |
| CANCELADA | `cancelar` (manual) | — | `CANCELADA` |
| CANCELADA | `expirar` (automática) | — | `EXPIRADA` |

Tablas que intervienen: `ordenes_correo` (V8), `senales_correo` y `senales` (lectura y comprobaciones), `eventos_auditoria` (auditoría de cada paso), `credenciales_fuente` (la clave ORDENES tiene `ambito = 'ORDENES'`).

---

## 7. Cómo se prueba

### 7.1 Pruebas automatizadas

Pruebas del backend contra `Incidesec_test` (nunca `incidesec_dev`):

- `OrdenesCorreoIT` (4 pruebas): liberación con cuatro ojos y entrega confirmada; rechazo y reglas del mensaje; **vencimiento y cancelación (la de esta sesión)**; permisos, aislamiento entre organizaciones y rotación de clave.
- Pruebas unitarias del backend: 376 de 376.

Adaptador: `python -m unittest test_adaptador` (en `gateway/adaptador`), 33 de 33 según `ESTADO_ACTUAL.md` §0.S6. No se reejecutó en esta sesión porque el adaptador no cambió.

Envoltorio `gateway/scripts/incidesec-postsuper`: probado con `sh` según el relevo previo. Sin detalle de casos.

### 7.2 Qué prueba la prueba nueva

`ordenesVencidasSeCancelanYLasPendientesSePuedenCancelar`:

1. Crea una solicitud de liberación y la envejece 25 horas. Una segunda solicitud sobre el mismo mensaje debe dar 201, no 409. La primera debe quedar `CANCELADA` con `EXPIRADA`, y debe existir un evento de auditoría `CORREO_ORDEN_EXPIRADA`.
2. Cancelación manual: un lector sin permiso recibe 403; cancelar una orden RETENER sin `CORREO_RETENER` (o una LIBERAR sin permiso de liberación) da 403 `ACCESO_DENEGADO`; quien tiene permiso recibe 200 `CANCELADA`; cancelar otra vez recibe 409 `ORDEN_NO_CANCELABLE`; aprobar una cancelada recibe 409.
3. Una APROBADA de retención envejecida 2 horas no llega al gateway (`GET` devuelve lista vacía) y queda `CANCELADA`.
4. Una EN_PROCESO envejecida 25 horas sigue EN_PROCESO; su resultado EJECUTADA se acepta (200); cancelarla da 409 `ORDEN_NO_CANCELABLE`.
5. Aprobar una liberación cuando el gateway ya informó la entrega da 409 `YA_ENTREGADO`.

Estas pruebas se añadieron o corrigieron tras la auditoría (§15). Cifra reportada por el agente principal: `OrdenesCorreoIT` 4/4 contra `Incidesec_test`.

### 7.3 Comandos

- Build aislado (para no pisar el JAR de un backend en marcha): `-Dincidesec.build.dir=<ruta>` (D-BUILD-01).
- Prueba de arranque: `backend\scripts\probar-arranque.ps1 -Jar` con el build aislado.
- El comando exacto que se usó para `OrdenesCorreoIT` no consta en el encargo. POR VERIFICAR con el agente principal.

---

## 8. Evidencia

Cifras reportadas por el agente principal (no reejecutadas por el documentador en esta redacción):

| Prueba | Resultado | Fecha |
|---|---|---|
| `OrdenesCorreoIT` | 4/4 | 2026-11-16 |
| Unitarias del backend (`mvn -B -ntp test`) | 376/376 | 2026-11-16 |
| `probar-arranque.ps1 -Jar` (build aislado) | ARRANQUE VERIFICADO: HTTP 401 de IncideSec en 4 rutas, proceso vivo, sin errores al iniciar | 2026-11-16 |

Lo que NO consta como ejecutado en esta sesión: la suite completa de integración (`mvn -B -ntp verify -Pintegracion`), el frontend, el adaptador Python (sin cambios), la petición nueva de Postman, Rspamd, Postfix y cualquier prueba en Ubuntu.

Sobre la auditoría y las pruebas de agentes: el encargo no indica que se hayan ejecutado `pruebas-incidesec` ni `auditor-incidesec` para este hito. Las reglas del proyecto los exigen antes de declarar el hito cerrado. POR VERIFICAR por el agente principal.

---

## 9. Límites conocidos

1. **Expiración perezosa.** `GET /api/correo/ordenes` y `GET /api/correo/retenidos` muestran el estado guardado. Una orden vencida aparece como SOLICITADA o APROBADA hasta que alguien toque la señal o el gateway consulte. La protección no depende de esto: el gateway nunca recibe una APROBADA vencida.
2. **EN_PROCESO atascada.** No expira. Si la credencial que la tomó queda revocada o el resultado no llega, la orden queda EN_PROCESO sin salida automática y bloquea el mismo tipo para ese correo. Ver `HANDOFF_OPUS.md`, tarea 3.
3. **Multi-instancia.** No hay pruebas de concurrencia entre instancias del backend. Ver `HANDOFF_OPUS.md`, tarea 4.
4. **`ordenes-resueltas.json` nunca se poda.** Menor.
5. **Lua `quarantine`** (retención automática de políticas): NO VALIDADO. Es un camino distinto de la retención por orden.
6. **Plazos sin confirmación del usuario.** 24 horas (SOLICITADA) y 60 minutos (APROBADA sin tomar) son decisión técnica de este hito. POR VERIFICAR su confirmación (D-GW-08).
7. **Hallazgos abiertos de la auditoría** (4, 6, 7, 8 y 9; §15). Ver `HANDOFF_OPUS.md`, tarea 5.

---

## 10. Qué no se probó

- Postfix real, Rspamd real, la VM del gateway, Ubuntu.
- El frontend: no hay botón de cancelar. Una orden solo se puede cancelar con la API o con Postman.
- La petición nueva de Postman (no se ejecutó con Postman ni Newman).
- La suite completa de integración.
- Concurrencia entre dos instancias del backend.
- Una salida para una EN_PROCESO atascada (no existe; decisión pendiente).

No debe afirmarse que: el gateway está validado; que EJECUTADA equivale a entregado; que la expiración avisa en tiempo real; que una EN_PROCESO se cancela o se recupera sola (no expira); que `quarantine` llega como HOLD.

---

## 11. Qué debe hacer el usuario

1. **Confirmar los plazos** (24 horas para SOLICITADA; 60 minutos para APROBADA sin tomar; las EN_PROCESO no expiran). Si no los acepta, se cambian las constantes `HORAS` y `MINUTOS_APROBADA` en `OrdenCorreoService` y se actualiza D-GW-08.
2. **Reimportar la colección de Postman** en la aplicación. Una colección importada antes de este cambio no tiene la petición de cancelar. Después, fijar `ordenCorreoCancelarId` y ejecutar la petición nueva.
3. **Decidir si el botón de cancelar entra en el frontend**. Hoy no existe.
4. **En la VM del gateway (cuando toque):** instalar el adaptador y el envoltorio, comprobar los cuatro puntos `[VERIFICAR]` de `incidesec_politicas.lua`, y probar la liberación real sobre un mensaje de prueba. Hasta entonces, nada de esto es VALIDADO.
5. **Revisar los procesos del backend.** Según `ESTADO_ACTUAL.md` §0.S6, hay backends en marcha desde `target\` que deben reiniciarse con el JAR aislado. No verificado en esta sesión.
6. **Decidir el commit.** La regla permanente del proyecto exige un commit local por hito revisado y probado. El documentador no lo hace. Lo decide el agente principal cuando estén las pruebas de agentes y la auditoría (sección 8).

---

## 12. Discrepancias código y documentos (para el agente principal)

1. **Número de pruebas de `OrdenesCorreoIT`.** `DECISIONES_TECNICAS.md` D-GW-06, `ESTADO_ACTUAL.md` §0.S6 y `docs/guia_tecnica/07_GATEWAY_SMTP.md` §16 dicen 3/3. Ahora son 4/4. Los textos históricos no se reescribieron; el dato nuevo está en D-GW-08, en `ESTADO_ACTUAL.md` §0.S7, en `07` (nuevo párrafo) y en `ORDENES_DE_CORREO.md`.
2. **Descripción de `8s` en Postman.** `GUIA_POSTMAN_WINDOWS.md` §4.25 dice que la descripción de `8s` no cita `CORREO_RETENER`. El archivo actual sí la cita. Marcado POR VERIFICAR en la guía.
3. **Cabecera de `8s`.** La guía decía 6 peticiones; ahora son 7. Corregido.
4. **Descripción de `8r`.** `ESTADO_ACTUAL.md` §0.S6 indica que cita `FUENTES_GESTIONAR`. El archivo ya dice `CORREO_POLITICAS_PUBLICAR`. No verifiqué si la guía `4.24` lo refleja. POR VERIFICAR.
5. **`gateway/README.md`.** No menciona la expiración ni la cancelación. No lo edité porque no estaba en el encargo.
6. **Javadoc de `OrdenCorreoService` y `OrdenCorreoController`.** No mencionan cancelación ni expiración. No modifico código (regla del documentador).
7. **`docs/guia_tecnica/12_INVENTARIO_MARKDOWN.md`.** No lista los cuatro documentos nuevos (`docs/aprendizaje/*`, `INFORME_ESPECIAL_…`, `HANDOFF_OPUS.md`). No lo edité porque no estaba en el encargo. Pendiente.
8. **`docs/guia_tecnica/13_COBERTURA_Y_ACTUALIZACION.md`.** La fila del gateway ya menciona H-13; no se cambió.
9. **`docs/academico/MATRIZ_TRAZABILIDAD.md`.** Las reglas del proyecto exigen actualizarla en un hito funcional. No se tocó (no estaba en el encargo). Pendiente.
10. **`docs/estado/PLAN_TRABAJO_PENDIENTE.md` y `docs/estado/HANDOFF_FABLE_52_INCIDESEC.md` §12.** No se actualizaron. `ESTADO_ACTUAL.md` §0.S7 manda sobre ellos en este punto. Pendiente.
11. **Expiración perezosa frente a una lectura natural.** Un lector puede pensar que `GET /api/correo/ordenes` ya muestra las órdenes vencidas como CANCELADA. No es así hasta que se tocan. Documentado en el §9.

---

## 13. Archivos tocados

Código: ninguno. Ver sección 4.1 para los archivos de código del hito, que ya estaban modificados antes de esta documentación.

Documentación, creada por este encargo:

- `docs/estado/INFORME_ESPECIAL_SONNET_GATEWAY_2026-11-16.md` (este archivo).
- `docs/estado/HANDOFF_OPUS.md`.
- `docs/aprendizaje/00_GUIA_DE_LECTURA.md`.
- `docs/aprendizaje/gateway/ORDENES_DE_CORREO.md`.

Documentación, actualizada de forma localizada:

- `docs/estado/ESTADO_ACTUAL.md`: encabezado de §0 (una línea), nuevo bloque §0.S7, y marca `[SUPERADO por §0.S7]` en un pendiente de §0.S6.
- `docs/estado/DECISIONES_TECNICAS.md`: nueva fila D-GW-08 tras D-GW-07.
- `docs/guia_tecnica/07_GATEWAY_SMTP.md`: pendiente de §16 actualizado y nuevo párrafo sobre expiración y cancelación.
- `docs/pruebas/GUIA_POSTMAN_WINDOWS.md`: título de §4.25 (7 peticiones), corrección del pendiente de `8s` y nueva viñeta de cancelar.

No se tocaron: `CLAUDE.md`, `backend/postman/*` (salvo lo ya modificado por el agente principal), código Java, código Python, SQL, PostgreSQL, `.postman/`, `postman/`, ni la carpeta sin seguimiento `INCIDESEC_SEGURIDAD_MIGRACION_Y_DICCIONARIO/`.

---

## 14. Fases B a F del encargo: NO INICIADAS

Estas fases no se empezaron en esta sesión y no hay nada que documentar de ellas:

- SQL y regresión.
- Nexo.
- TF-IDF y LinearSVC.
- Wazuh hacia sospecha.
- Matriz de trazabilidad.

Ver también la tarea 1 de `HANDOFF_OPUS.md` (validación de la matriz 5x5), que es de la fase F.

---

## 15. Corrección posterior tras la auditoría del hito

Origen: corrección pedida por el agente principal tras la auditoría `auditor-incidesec` (solo lectura, 9 hallazgos del hito). Cifra de prueba reportada por el agente principal: `OrdenesCorreoIT` 4/4 contra `Incidesec_test` tras la corrección. Esta sección manda sobre las secciones anteriores en los puntos que contradice.

**Cambios de código incluidos en la corrección:**

1. **EN_PROCESO no expira nunca.** `OrdenCorreoRepositorio.expirar` solo vence SOLICITADA (24 h) y APROBADA sin tomar (60 min). Desaparece el límite de EN_PROCESO con 409 `ORDEN_CERRADA` por expiración. Prueba: una EN_PROCESO con `tomada_at` de hace 25 h sigue EN_PROCESO; su resultado EJECUTADA se acepta (200); cancelarla da 409 `ORDEN_NO_CANCELABLE`.
2. **Separación de funciones al cancelar.** `OrdenCorreoService.cancelar(actor, permisos, ordenId, motivo)`; el controlador pasa las autoridades. Una orden RETENER exige `CORREO_RETENER`; una LIBERAR exige `CORREO_LIBERAR_SOLICITAR` o `CORREO_LIBERAR_APROBAR`. Si no, 403 `ACCESO_DENEGADO`.
3. **Aprobar revalida la entrega.** `decidir` con aprobación comprueba `repo.entregado` desde `solicitada_at` menos 120 s; si el gateway ya informó ENTREGA, 409 `YA_ENTREGADO`.
4. **Cancelar no sobrescribe `motivo_decision`.** El motivo de cancelación queda solo en la auditoría (`CORREO_ORDEN_CANCELADA`).

**Pruebas nuevas o corregidas (`OrdenesCorreoIT`):** EN_PROCESO de 25 h, 403 por tipo y `YA_ENTREGADO` al aprobar (ver §7.2). No cubren concurrencia ni cancelar desde otra organización (404): siguen sin probarse.

**Hallazgos de auditoría abiertos (documentados, no corregidos):**

- **4.** `UPDATE` de cancelar y de expirar sin guarda de estado en la sentencia ni comprobación del número de filas.
- **6.** La expiración se revierte si la transacción falla con 409. Los listados muestran el estado vencido hasta la siguiente escritura sobre la señal.
- **7.** La auditoría `CORREO_ORDEN_EXPIRADA` lleva actor nulo aunque la dispare la petición de un usuario.
- **8.** `cancelar` no expira las órdenes vencidas antes de validar su estado.
- **9.** Orden de bloqueo no determinista entre `expirar` y `tomar`: riesgo teórico de deadlock (SQLSTATE 40P01).

**Estado tras la corrección:** IMPLEMENTADO y PROBADO por `OrdenesCorreoIT` 4/4 (cifra reportada). La cifra de unitarias 376/376 es previa a la corrección: POR VERIFICAR tras ella. NO VALIDADO con Postfix ni Rspamd reales. Frontend y Postman: sin cambios de la corrección en su estado (botón no implementado; petición de cancelar sin ejecutar).

**Documentos actualizados por la corrección:** `docs/estado/HANDOFF_OPUS.md` (tareas 3 y 5), `docs/aprendizaje/gateway/ORDENES_DE_CORREO.md`, `docs/estado/ESTADO_ACTUAL.md` §0.S7, `docs/estado/DECISIONES_TECNICAS.md` D-GW-08, `docs/guia_tecnica/07_GATEWAY_SMTP.md` §16, `docs/pruebas/GUIA_POSTMAN_WINDOWS.md` §4.25 y este informe.

---

## 16. Resultados de la Fase A del gateway (cierre local, 2026-11-16)

**Commits locales** (sin push; los hace el agente principal): `fa96036` (auditoría: expiración y cancelación), `29a5a40` (backend: guardas, barrido, reconciliación), `3138f62` (simulación, cerrojo, Lua y procedimiento) y `0123aa3` (frontend: cancelar).

**Estado:** PROBADO en local con `Incidesec_test` y build aislado. NO VALIDADO con Postfix, Rspamd ni Ubuntu. Detalle y comandos: `docs/pruebas/2026-11-16/INFORME_FASE_A_GATEWAY_LOCAL.md`.

### 16.1 Hallazgos de la auditoría y estado definitivo

| # | Severidad | Causa | Archivo o método | Riesgo | Solución | Prueba | Resultado |
|---|---|---|---|---|---|---|---|
| 1, 2, 3, 5 | — | Corregidos en `fa96036` | — | — | — | `OrdenesCorreoIT` | CORREGIDOS |
| 4 | MEDIO-BAJO | `UPDATE` sin guarda de estado ni comprobación de filas | `OrdenCorreoRepositorio`; `OrdenCorreoService` (409 si `!= 1`) | Un cambio concurrente se pisaba en silencio | Guarda en la sentencia y comprobación en el servicio (`29a5a40`) | Indirecta (concurrencia); sin prueba que fuerce 0 filas | CORREGIDO |
| 6 | BAJO | Expiración en la transacción de una petición que luego da 409 se revierte; listados con estado vencido | `OrdenCorreoService.expirar` | Orden vencida viva hasta la siguiente escritura | Barrido independiente cada 60 s (`OrdenesCorreoProgramado`) | `barridoCancelaVencidasAlertaAtascadasUnaVezYReconciliaSinEjecutar` | MITIGADO; el camino en línea sigue revirtiéndose; barrido NO observado en servidor real |
| 7 | BAJO | Auditoría de expiración sin actor aunque la dispare una persona | `OrdenCorreoService.expirar(…, actorId)` | Trazabilidad incompleta | Actor registrado en expiraciones de usuario; nulo por diseño en barrido y sondeo | Sin prueba específica del actor | CORREGIDO para usuario |
| 8 | BAJO | `cancelar` no expira antes de validar | `OrdenCorreoService.cancelar` | Resultado `CANCELADA` en vez de `EXPIRADA` en una vencida cancelada a mano | Aceptado (casi inalcanzable con el barrido) | No aplica | ACEPTADO |
| 9 | BAJO | Orden de bloqueo no determinista entre `expirar` y `tomar` (interbloqueo 40P01 teórico) | `OrdenCorreoRepositorio.expirar` | Interbloqueo | `FOR UPDATE SKIP LOCKED` en `expirar` | Sin prueba específica | MITIGADO; orden entre `tomar` y `decidir` no analizado a fondo |

### 16.2 Concurrencia, reconciliación y barrido

- Concurrencia (`OrdenesCorreoIT.concurrenciaDosAprobadoresCancelarContraAprobarYDosSondeosDelGateway`): dos aprobadores a la vez dan `[200, 409]` y una sola auditoría; cancelar contra aprobar no da 5xx; dos sondeos del gateway dan 200 y la orden se toma una vez; resultados EJECUTADA y FALLIDA simultáneos dan uno 200 y otro 409.
- Barrido y reconciliación (`OrdenesCorreoIT.barridoCancelaVencidasAlertaAtascadasUnaVezYReconciliaSinEjecutar`): vencida cancelada como EXPIRADA con actor nulo; atascada nunca cancelada; una sola alerta tras dos barridos; reconciliar da 403 sin permiso, 400 con resultado inválido, 409 si no está atascada o ya se reconcilió; el resultado tardío del gateway da 409.
- Autoaprobación prohibida: probada (CHECK en la base y servicio).
- NO probado: zonas horarias distintas (razonado, no probado); cancelar o reconciliar desde otra organización (404); la guarda de 0 filas forzada.

### 16.3 Simulación adaptador-backend

`gateway/simulacion/ciclo_simulado.py` importa el adaptador real; Postfix y Rspamd se simulan con un archivo JSON. `GatewayAdaptadorSimulacionIT` 1/1 con 8 escenarios: ingesta correlacionada por cola; claves separadas (403 con la equivocada y el evento queda en cola); política publicada y APLICADA con huella verificada; liberación con cuatro ojos y `postsuper` simulado una sola vez; EJECUTADA no equivale a entregada; backend caído y reintento; cancelada antes de tomar (0 ejecutadas); aprobación vencida no se ejecuta; cola reutilizada con otro destinatario da `MENSAJE_DISTINTO`. NO integra ni valida el gateway de Azure.

### 16.4 Pruebas (cifras del agente principal; el documentador no las reejecutó)

| Prueba | Resultado |
|---|---|
| Unitarias del backend | 376/376 |
| Integración completa | 429/429 (`EmpaquetadoIT` 3/3; `OrdenesCorreoIT` 6/6; `GatewayAdaptadorSimulacionIT` 1/1) |
| Arranque del JAR | ARRANQUE VERIFICADO (perfil `test`) |
| Frontend | `tsc` 0 errores; `lint` 0; `vitest` 339/339 (+8); `build` correcto |
| Adaptador Python | 34 pruebas, 1 omitida (cerrojo `fcntl`, no corre en Windows) |

Incidencia: la primera corrida completa falló 2 pruebas de `SesionHttpRealIT` por `53300 too_many_connections`; se fijó `maximum-pool-size=4` en `application-test.properties` y la segunda corrida pasó. La causa exacta no se investigó a fondo.

### 16.5 Qué no se probó (NO EJECUTADO o NO VALIDADO)

- Postfix, Rspamd, Ubuntu y la VM de Azure.
- Lua: `set_pre_result` en Rspamd real, la carga de `lua.local.d`, `quarantine` como HOLD. El cuerpo en C de `lua_task_set_pre_result` no se pudo leer (SMTP-06).
- El cerrojo `fcntl` en Ubuntu.
- El barrido programado en un servidor real.
- Reconciliación desde la interfaz (no existe) y la petición de reconciliar en Postman.
- Zonas horarias distintas; cancelar o reconciliar desde otra organización (404); la guarda de 0 filas forzada.

### 16.6 Qué debe hacer el usuario

1. Confirmar los plazos: SOLICITADA 24 h, APROBADA sin tomar 60 min, EN_PROCESO atascada 30 min para alerta (D-GW-08 y D-GW-09).
2. Decidir cómo se expone la reconciliación en la interfaz (`docs/estado/HANDOFF_OPUS.md`, tarea 6).
3. Reimportar la colección de Postman: incluye `ordenCorreoCancelarId` y `ordenCorreoReconciliarId`. Una colección importada antes no las tiene.
4. Nada que decidir sobre el barrido en las pruebas de integración: resuelto por código (ver §16.8, punto 1).
5. Ubuntu, cuando toque: seguir `docs/integraciones/PRUEBA_MANUAL_LUA_HOLD_UBUNTU.md`.

### 16.7 Instalación y reversión (resumen)

- Archivos para Ubuntu: `gateway/rspamd/incidesec_politicas.lua`, `gateway/adaptador/incidesec_adaptador.py` y `gateway/scripts/incidesec-postsuper`. No se instalan `gateway/simulacion/` ni `gateway/adaptador/test_adaptador.py`.
- Reversión: el procedimiento completo está en `docs/integraciones/PRUEBA_MANUAL_LUA_HOLD_UBUNTU.md` §9 (copias de seguridad en §5). No se repite aquí.

### 16.8 Discrepancias encontradas

1. Discrepancia RESUELTA (verificada leyendo el código): `OrdenesCorreoProgramado` no se ejecuta en las pruebas de integración. El programador (`@EnableScheduling`) solo se activa con `Planificador` o con `LimpiezaSesionesJob`, y ninguna de sus condiciones se cumple en el perfil `test`. Las pruebas llaman a `barrer()` directamente. El barrido programado sigue NO OBSERVADO en un servidor real.
2. `gateway/README.md` y `07_GATEWAY_SMTP.md` §16 decían «sin expiración» y «no hay tarea programada»; corregidos.
3. `OrdenResponse.atascada` existe en la API y no en `frontend/src/features/correo/types.ts`.
4. La petición de cancelar en Postman sigue diciendo «las vencidas se cancelan solas como EXPIRADA»: ahora solo SOLICITADA y APROBADA.
5. El barrido hace una consulta `SELECT current_database()` también con `incidesec_dev`, aunque no barre allí.

---

## 17. Preparación de SMTP-06A y correcciones locales del gateway (2026-11-16; SIN COMMIT)

**Alcance.** Preparar la prueba manual de Lua y HOLD en la VM (SMTP-06A) y cerrar en código lo que se podía cerrar sin la VM. **Nada de esta sección se ha ejecutado en Ubuntu, en la VM ni con Rspamd real.** La prueba de la VM NO está iniciada; SMTP-06 NO está aprobada.

### 17.1 Cambios (en el árbol de trabajo, sin commit)

| Archivo | Cambio | Estado |
|---|---|---|
| `gateway/rspamd/incidesec_politicas.lua` | Validación de cada política al cargar; lectura que distingue «no existe» de otro error; línea de carga con las versiones cargadas; `pcall` por política en el callback; versión con `%d`; hook de prueba `INCIDESEC_RUTA_POLITICAS`. | Código escrito; **sin ejecutar** |
| `gateway/rspamd/test_incidesec_politicas.lua` (nuevo) | Prueba de escritorio con dobles. | **NO EJECUTADA** (sin intérprete Lua) |
| `gateway/adaptador/incidesec_adaptador.py` | `cargadas_segun_registro`, `esperadas`, `comprobar_carga`; `sincronizar` confirma solo tras la prueba de carga (también en la confirmación perdida); `--registro-rspamd` (por defecto `/var/log/rspamd/rspamd.log`); `ejecutar_ordenes_exclusivo` usado por `main`. | Código escrito; probado en Windows |
| `gateway/adaptador/test_adaptador.py` | 4 pruebas de verificación de carga y lectura del registro; `DosProcesosTest` (2) y `CerrojoTest` (1) para POSIX. | 41 OK y 3 omitidas en Windows (cifra del agente principal) |
| `backend/src/test/java/.../OrdenesCorreoIT.java` | 8 pruebas (antes 6): guardas con 0 filas; estrés de bloqueos; actor; 404 de otra organización. Solo pruebas, sin cambio de producción. | 8/8 (cifra del agente principal) |
| `backend/src/test/java/.../OrdenesCorreoBarridoProgramadoIT.java` (nuevo) | Contexto de Spring con el planificador activo y `barrido-ms=500`; el barrido programado cancela la vencida como EXPIRADA con actor nulo, sin llamar a `barrer()`. | 1/1 (cifra del agente principal) |
| `docs/integraciones/PRUEBA_MANUAL_LUA_HOLD_UBUNTU.md` | Reescrita (v2) con los problemas encontrados. | Procedimiento NO EJECUTADO |
| `docs/pruebas/2026-11-16/PROCEDIMIENTO_PRUEBAS_LINUX_ADAPTADOR.md` (nuevo) | Cómo ejecutar en Ubuntu el adaptador, el cerrojo, `DosProcesosTest` y la prueba Lua, sin tocar Postfix. | NO EJECUTADO |

**Cifras de la suite completa de integración:** pendientes; las envía el agente principal. No se han inventado.

### 17.2 Qué cambia en la confirmación de políticas

Antes: tras `configtest` y `reload` sin error, el adaptador confirmaba `CONFIRMADO`. Eso no prueba que el módulo Lua leyera el archivo nuevo.

Ahora: el módulo escribe en el registro de Rspamd una línea `incidesec: N politicas cargadas: codigo:version,…`. El adaptador busca la **última** línea de ese tipo y solo confirma `CONFIRMADO` si coincide exactamente con las políticas esperadas, con sus versiones. Si no, restaura el archivo anterior y confirma `FALLIDO` con `CARGA_DISTINTA` (otra carga) o `CARGA_NO_VERIFICABLE` (no hay línea o no se puede leer el registro). Código: `gateway/adaptador/incidesec_adaptador.py`, funciones `cargadas_segun_registro` (línea 418), `comprobar_carga` (línea 442) y `sincronizar` (línea 469). Decisión: D-GW-10.

### 17.3 Qué cambia en el módulo Lua

- Validación al cargar (`valida`, línea 44): una política activa inválida se omite con `warnx`; una inactiva se omite sin aviso.
- Lectura (`cargar`, línea 50): «archivo ausente» es normal; otro error de lectura (por ejemplo, permisos) se registra con `errx`.
- Callback (línea 148): cada política se evalúa con `pcall`. Un error no impide evaluar las demás; el error queda en el registro (fallo abierto para esa política).
- Forma de tabla de `set_pre_result` (ya estaba desde el commit anterior): `{ action, message, module }`.

### 17.4 Documentación oficial de Rspamd consultada (2026-11-16)

**Confirmado en la documentación:** el registro por defecto es `/var/log/rspamd/rspamd.log`; `rspamadm configtest` puede imprimir «syntax OK» después de errores, así que hay que leer toda la salida; `systemctl reload rspamd` existe; el worker `rspamd_proxy` puede correr en modo milter en `localhost:11332` (Postfix lo usa con `smtpd_milters`); en el orden de etapas, los postfiltros se ejecutan después de los filtros normales y los composites; `quarantine` debe ser soportado por el MTA y, según el MTA, puede hacerse vía HOLD, con `message` nil; la firma de `set_pre_result` y la forma de tabla desde la versión 2.6.

**No confirmado (no se afirma como hecho):** la carga automática de `/etc/rspamd/lua.local.d/*.lua` (solo aparece como ruta de ejemplo); que `set_pre_result` funcione desde un postfiltro (más allá de `force_actions.lua`, que lo llama desde símbolos postfilter); que `reload` vuelva a ejecutar el Lua; `rspamadm control reload`; un comando para listar los símbolos registrados; el mapeo exacto de `quarantine` a `SMFIR_QUARANTINE`; la cadena exacta del registro de Postfix para un HOLD de milter; el cuerpo en C de `lua_task_set_pre_result`.

Las URLs `/developers/`, `/rspamadm` y `/tutorials/integration_with_postfix` dieron 403 o 404 en la consulta. Las válidas son `/administration/rspamadm/` y `/tutorials/integration`.

### 17.5 Estado de los hallazgos de la auditoría (cierre)

| # | Estado | Prueba |
|---|---|---|
| 4 | CORREGIDO. Ahora con prueba específica: el repositorio devuelve 0 filas en estados no válidos | `OrdenesCorreoIT.lasGuardasDeEstadoDevuelvenCeroFilasCuandoLaOrdenYaCambio` |
| 6 | MITIGADO por el barrido de 60 s. Probado en contexto de Spring; NO observado en servidor real | `OrdenesCorreoBarridoProgramadoIT` y `OrdenesCorreoIT.barridoCancelaVencidas…` |
| 7 | CORREGIDO. Actor registrado en BD | `OrdenesCorreoIT` (actor de la expiración por persona) |
| 8 | ACEPTADO sin cambio | No aplica |
| 9 | MITIGADO con `SKIP LOCKED`. Estrés sin errores (12 iteraciones × 4 tareas). **No es prueba formal**; el orden de bloqueos tomar frente a decidir no está analizado formalmente | `OrdenesCorreoIT.estresDeBloqueosTomarExpirarCancelarYAprobarNoDanErrores`; análisis pendiente de Opus (HANDOFF tarea 7, f) |

Reconciliación entre organizaciones: 404 probado para reconciliar, cancelar y aprobar.

### 17.6 Discrepancia (a) del barrido: RESUELTA

`@Scheduled` solo se ejecuta si hay `@EnableScheduling`. En el repositorio, `@EnableScheduling` aparece solo en `Planificador` (condicionado a `incidesec.planificador.habilitado`, falso en `test`) y en `LimpiezaSesionesJob` (condicionado a `incidesec.sesion.limpieza-activa=true`, no definido en el perfil de pruebas). Por tanto, `OrdenesCorreoProgramado` no se ejecuta en las pruebas de integración. Lo verificado es el código; el barrido programado en un servidor real sigue NO OBSERVADO.

### 17.7 Riesgos residuales para Opus

Registrados en `docs/estado/HANDOFF_OPUS.md` tarea 7 con rutas: (a) ENTREGAR como `no action` y el requisito de DMARC PASS; (b) acción por mensaje y un gateway por fuente; (c) fallo abierto por política; (d) reinicio o recarga sin resolver; (e) lectura del registro de Rspamd; (f) orden de bloqueos sin análisis formal; (g) concurrencia entre instancias; (h) zonas horarias no probadas; (i) barrido no observado en servidor real.

### 17.8 Qué debe hacer el usuario

1. Confirmar que puede acceder a la VM para SMTP-06A (procedimiento v2, con respaldo y reversión).
2. Tras la primera prueba en la VM, decidir reinicio frente a recarga (`HANDOFF_OPUS.md` tarea 2).
3. Decidir el riesgo (a): ENTREGAR como `no action`.
4. Reimportar la colección de Postman si no lo hizo (`ordenCorreoCancelarId`, `ordenCorreoReconciliarId`).
5. Dar permiso de lectura del registro de Rspamda al usuario del adaptador (en Ubuntu, normalmente el grupo `adm`; [VERIFICAR] en la VM). Ver `docs/integraciones/GUIA_VALIDACION_MANUAL_GATEWAY_SMTP.md` §1.

### 17.9 Lo que NO debe afirmarse

Que SMTP-06 esté aprobada; que el módulo Lua funcione en Rspamd; que la carga automática de `lua.local.d` funcione; que `quarantine` llegue como HOLD; que el adaptador esté validado en Ubuntu; que el barrido se ejecute en un servidor real.

### 17.10 Discrepancias encontradas en este hito

1. `docs/integraciones/GUIA_VALIDACION_MANUAL_GATEWAY_SMTP.md` indicaba `journalctl -u rspamd` para comprobar la carga. La fuente que usa el adaptador es `/var/log/rspamd/rspamd.log`. **Corregido** en esa guía.
2. La prueba Lua de escritorio no se ha ejecutado (no hay intérprete). Queda NO EJECUTADA.
3. Según el agente principal, la v1 de `PRUEBA_MANUAL_LUA_HOLD_UBUNTU.md` tenía problemas de buzón, registro, usuario de la VM y respaldo, que la v2 corrige. La v2 es la vigente (el documentador no comparó ambas versiones).
