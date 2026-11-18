# Liberación directa y activación permanente del servicio de ÓRDENES (2026-11-18)

Estado: **IMPLEMENTADO y PROBADO en `Incidesec_test` y con simuladores. NO aplicado en `incidesec_staging` (la demo) ni validado en el gateway real.** No se liberó ningún mensaje real ni se tocó Postfix.

## 1. Qué hace ahora el producto
En «Correo retenido», quien tiene el permiso **`CORREO_LIBERAR_DIRECTO`** pulsa **Liberar correo**, escribe el motivo y confirma. Si la organización está en modo **DIRECTA**:
1. El backend valida sesión, permiso, organización, fuente, Queue ID y que el mensaje siga retenido y sin liberar/entregar.
2. Crea la orden **ya aprobada** (`aprobacion = DIRECTA`, `decidida_por = solicitada_por`) y audita `CORREO_LIBERACION_DIRECTA` con autor y hora. No hay segunda aprobación ni estado «Aprobada, esperando…» que exija intervención.
3. El gateway (servicio de ÓRDENES) la toma, comprueba en `postqueue -j` que esa cola está en `hold` y que el destinatario coincide, ejecuta **solo** `incidesec-postsuper liberar <esa cola>` y devuelve el resultado.
4. React se refresca sola cada 4 s: **Liberando correo… → Liberado de HOLD → Entregado al buzón** (solo si Postfix registra `status=sent`), o **Diferido / Entrega fallida**, o un error real. «Liberado de HOLD» nunca se presenta como entregado.
5. Si pasado un minuto el gateway no la tomó (apagado o servicio inactivo) la pantalla dice: «La liberación aún no se completó: el gateway no ha tomado la orden. El correo sigue retenido…». No se finge nada; a los 60 min el backend cancela esa orden (no se ejecuta tarde).

Modo **DOBLE** (por defecto, otras organizaciones): sin cambios. Quien solo tiene `CORREO_LIBERAR_SOLICITAR` (o `DIRECTO` con la organización en DOBLE) crea una orden `SOLICITADA` que aprueba OTRA persona.

### Reglas del modo DIRECTA (qué se conservó y qué se añadió)
| Regla | Efecto |
|---|---|
| Política por organización (`configuracion_organizacion.liberacion_correo`) | `DOBLE` por defecto; sin fila = DOBLE. Cambiarla exige `CORREO_POLITICAS_PUBLICAR` y queda auditado (`CORREO_LIBERACION_POLITICA_CAMBIADA`, antes/después). |
| Permiso separado `CORREO_LIBERAR_DIRECTO` | Ni `SOLICITAR` ni `APROBAR` lo conceden. V9 **no lo asigna a ningún rol**: se concede desde React → Roles. |
| Tope de puntuación de Rspamd (`liberacion_directa_max_puntuacion`, opcional) | Por encima del tope **siempre** doble aprobación (alto riesgo). Con tope y sin puntaje conocido: falla cerrado (doble). El puntaje es el de ESA señal o el evento de Rspamd de la misma cola y destinatario **dentro de 1 hora** de la retención (Postfix reutiliza colas: un evento antiguo no vale); la lista y la decisión usan la misma regla. Sin tope: cualquier puntaje. En DIRECTA el tope se decide siempre de forma explícita (`maxPuntuacion` o `sinTope: true`); un campo ausente nunca borra el tope (400); en DOBLE un tope ausente conserva el anterior. |
| Base de datos | Los CHECK permiten «misma persona» **solo** si la fila declara `DIRECTA` y nace aprobada con fecha de decisión. Una orden DOBLE autoaprobada sigue siendo imposible (probado). |
| No se debilitó | `decidir()` sigue exigiendo otra persona; `OrdenesCorreoIT` (cuatro ojos) pasa sin cambios. |

## 2. V9 (esquema): qué modifica, compatibilidad, reversa, respaldos
- Archivo: `backend/sql/propuestas/V9__liberacion_directa.sql` (+ `_ROLLBACK.sql`). Aditiva, una transacción, no cambia ni borra filas: +2 columnas en `configuracion_organizacion`, +1 en `ordenes_correo` (`aprobacion`), 2 CHECK sustituidos por 3, +1 fila en `permisos`, +1 trigger `BEFORE UPDATE` (la aprobación, quién pidió y quién decidió no se reescriben por UPDATE) y el CHECK de DIRECTA solo admite estados posteriores a la aprobación. Tablas 48→48; columnas 566→569; triggers 30→31; funciones 11→12.
- **En `Incidesec_test` (hecho):** respaldo `pg_dump -Fc` verificado → ensayo (ROLLBACK) → aplicada → **reversa probada** (volvió a 566) → **reaplicada** (569). La primera aplicación destapó un defecto propio (`aprobacion VARCHAR(6)` no cabía `'DIRECTA'`): corregido a `VARCHAR(8)` y la migración ahora lo comprueba al terminar.
- **Compatibilidad:** el JAR anterior sigue funcionando con V9 aplicada (las columnas nuevas tienen defecto). El JAR nuevo **exige** V9 (consulta `aprobacion`). Orden correcto: V9 primero, backend después.
- **Reversa:** `V9__liberacion_directa_ROLLBACK.sql` (a mano con `psql`; falla a propósito si ya existe una orden `DIRECTA`, porque perdería su evidencia → en ese caso, restaurar el respaldo). La fila del permiso no se borra si algún rol la tiene.
- **Staging (NO aplicado):** `deploy/demo-windows/aplicar-v9-staging.ps1` (ensayo por defecto, `-Aplicar` confirma): pide la contraseña de `postgres` oculta, exige `current_database() = incidesec_staging`, hace respaldo fuera del repo + `pg_restore --list`, ensaya con ROLLBACK, aplica y muestra antes/después. `incidesec_app` ya tiene privilegios de tabla completos, las columnas nuevas quedan cubiertas. `preparar-bd.ps1` (reconstrucción de staging) y `reconstruir-bd.ps1` ya incluyen V9.

### Auditoría independiente (solo lectura) y qué se hizo
| Hallazgo | Acción |
|---|---|
| Alta: tope calculado con `max()` de todo el historial de la cola | **Corregido** (puntaje propio o evento de Rspamd ≤1 h; falla cerrado) + prueba de cola reutilizada |
| Alta: PUT sin `maxPuntuacion` borraba el tope en silencio | **Corregido** (`sinTope` explícito; 400 si falta) + pruebas de límites y de conservación |
| Media: evidencia de la orden reescribible por UPDATE | **Corregido** (trigger en V9) + prueba |
| Media: lista y decisión con reglas de puntaje distintas | **Corregido** (misma regla) |
| Media: auditoría sin política, tope, puntaje ni cola | **Corregido** (`CORREO_LIBERACION_DIRECTA` los registra) |
| Baja: CHECK DIRECTA admitía estados SOLICITADA/RECHAZADA | **Corregido** |
| Alta: el ADMIN recibe `CORREO_LIBERAR_DIRECTO` por bootstrap/organización nueva y ya tiene `CORREO_POLITICAS_PUBLICAR` → una sola persona puede activar DIRECTA y liberar | **DECISIÓN SUYA, no cambiada**: es exactamente el caso pedido (administrador con permiso explícito). Si prefiere separar funciones, hay que excluir el permiso del ADMIN y darlo a otro rol. |
| Media: `V9` quita 2 CHECK con `EXECUTE` dentro de `DO` (el guardián textual de `aplicar-sql.ps1` no lo ve) | Aviso explícito: es DDL sobre 2 CHECK que se recrean en la misma transacción; su aprobación de V9 lo cubre. |
| Baja: la reconciliación manual puede marcar EJECUTADA sin evidencia; ventana de carrera entrega/liberación | Sin cambio (preexistentes, auditadas, sin doble ejecución). |
| Baja: lectura del tope con `SENALES_LEER` | Sin cambio (informativo, misma organización). |

## 3. Órdenes antiguas (comprobación de solo lectura en `incidesec_staging`, 2026-11-18)
| Cola | Tipo | Estado | Código |
|---|---|---|---|
| F3B74405E5 | LIBERAR | CANCELADA | CANCELADA (cancelada a mano 20:07, 2026-11-17) |
| F3B74405E5 | LIBERAR | CANCELADA | EXPIRADA (aprobada 20:32, sin tomar en 60 min, cancelada 21:33) |

**No queda ninguna orden APROBADA, SOLICITADA ni EN_PROCESO.** Activar el temporizador no ejecutará nada histórico. `F3B74405E5` y `8CB93406F8` siguen retenidos: ninguna prueba los tocó. Se liberarán solo cuando usted pulse «Liberar correo» sobre cada uno. (Staging aún no tiene V9: la consulta no pudo y no debía cambiar nada.)

## 4. Configuración inicial (una sola vez; después no se entra a Ubuntu)
Pasos marcados **[AUTORIZACIÓN]** cambian la demo y no se ejecutaron.
1. **[AUTORIZACIÓN]** En Windows: `.\deploy\demo-windows\aplicar-v9-staging.ps1` (ensayo) y, si todo está bien, `... -Aplicar`.
2. Reiniciar el backend: `.\deploy\demo-windows\iniciar-demo.ps1` (JAR nuevo; `mvn -B -ntp -DskipTests package` antes si hace falta).
3. **[AUTORIZACIÓN]** Conceder el permiso al rol ADMIN de su organización. React **no puede**: ADMIN es inmutable por la API y rige un techo de privilegios (nadie da un permiso que no tiene), así que se usa un script acotado a 1 rol de 1 organización, idempotente, con auditoría (`CONCESION_PERMISO_LIBERAR_DIRECTO`), ensayado con ROLLBACK en `Incidesec_test` (1 fila concedida, nada cambió):
   `psql -h localhost -U postgres -d incidesec_staging -X -v ON_ERROR_STOP=1 -v base_esperada=incidesec_staging -v dominio=<dominio con el que inicia sesión> -f backend\sql\propuestas\conceder_liberar_directo_admin.sql`
   Después cierre sesión y entre de nuevo. (Una organización NUEVA creada por la plataforma ya recibe todo el catálogo en su ADMIN.) Para dar el permiso a otro rol, un ADMIN ya lo tiene y puede asignarlo desde React → Roles.
4. React → Correo retenido → **Cambiar modo** → «Liberación directa». Tope de puntuación recomendado: el que usted considere «alto riesgo» (vacío = sin tope).
5. Windows: `.\gateway\scripts\empaquetar-pruebas-linux.ps1`; `scp $env:TEMP\incidesec-pruebas-gateway.tgz azureuser@57.156.57.102:~/`.
6. VM: `rm -rf ~/incidesec-stage && mkdir -p ~/incidesec-stage && tar -xzf ~/incidesec-pruebas-gateway.tgz -C ~/incidesec-stage && cd ~/incidesec-stage && sha256sum -c SHA256SUMS`
7. VM (**habilita de forma permanente**; arranca solo tras reiniciar la VM): `sudo bash activar-ordenes.sh --intervalo 5`. Comprueba lo instalado, fija el intervalo con un drop-in, ejecuta `systemctl enable --now incidesec-ordenes.timer` y muestra la primera vuelta real (`"error": null`).
8. Prueba real controlada (decisión suya, mensaje real): en React, Liberar correo sobre `F3B74405E5` → debe pasar por «Liberando correo…» → «Liberado de HOLD» → «Entregado al buzón» y aparecer en Thunderbird.
Detener: `sudo systemctl disable --now incidesec-ordenes.timer`. Revertir el modo: Cambiar modo → «Doble aprobación».

## 5. Latencia
- Tiempo hasta que el gateway toma la orden ≈ mitad del intervalo en promedio (con 5 s, ~2,5 s; peor caso 5 s) + una llamada HTTPS (~0,2–0,5 s a través de Cloudflare) + `postsuper` (ms). **Sin medir en real.**
- Reducción segura con lo ya instalado: `--intervalo 3` a `5`. Cada vuelta hace 2 llamadas (órdenes y consultas de contenido); el backend admite 120/min por credencial: con 5 s son 24/min; el mínimo permitido (3 s) son 40/min.
- Opciones descartadas por ahora (requieren más código o componentes): *long-polling* en el backend + adaptador (reduce a <1 s, ~40 líneas en cada lado y tiempos de espera en Cloudflare), o webhook hacia la VM (abre un puerto: prohibido).

## 6. Lo que NO se probó en el servidor real
`activar-ordenes.sh` (solo `bash -n`), `instalar-ordenes.sh` ya ejecutado por usted pero sin su salida revisada aquí, la ejecución de una orden real, la entrega real al buzón, la latencia, el formato de `postcat -q` (visor), V9 en `incidesec_staging`, el reinicio de la VM con el temporizador habilitado. Todo lo anterior se valida con los pasos 1–8.

## 7. Riesgos y límites
- Con DIRECTA, **una sola persona con el permiso** puede liberar un retenido: se mitiga con el tope de puntuación, el permiso separado, la auditoría con autor y la política cambiable en un clic. Es una decisión de negocio de su organización.
- Si alguien comprometiera `incidesec-adaptador`, podría liberar cualquier mensaje retenido de ese gateway (único privilegio root: los dos envoltorios con sudoers). Sin shell ni red más allá de HTTPS.
- `DIRECTA` conserva el plazo de 60 min: si el gateway estuvo caído, la orden se cancela y hay que volver a pulsar Liberar.
- Las órdenes DIRECTA hacen que `V9_ROLLBACK` falle: para volver atrás con ellas, restaurar el respaldo.
