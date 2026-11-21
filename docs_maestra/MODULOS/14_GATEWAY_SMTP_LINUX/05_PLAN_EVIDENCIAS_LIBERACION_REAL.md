# 14 — Plan de observación de la liberación real (entorno A, Azure)

> **ESTADO: PROCEDIMIENTO DE OBSERVACIÓN — NO EJECUTADO.** Este plan **solo observa**:
> - no libera, no retiene, no crea órdenes y no reinicia servicios;
> - no cambia la configuración ni toca DNS o Cloudflare.
>
> La liberación la decide y la ejecuta el estudiante con el procedimiento ya existente, `docs/pruebas/2026-11-18/PROCEDIMIENTO_LIBERACION_DIRECTA_Y_ACTIVACION_ORDENES.md`, y solo con autorización expresa. Este documento define **qué registrar** antes, durante y después, para que cada afirmación tenga evidencia.

## 1. Cinco niveles de evidencia (no equivalentes)

| Nivel | Afirmación | Evidencia mínima obligatoria | Fuente | Qué **no** demuestra |
|---|---|---|---|---|
| **E1. Operación registrada** | IncideSec registró la orden y su ciclo | Fila de `ordenes_correo` con `tipo='LIBERAR'`, `estado='EJECUTADA'`, `tomada_at`, `tomada_por_credencial`, `resultado_codigo`, `finalizada_at` y `decidida_por` (distinto de `solicitada_por`, o `aprobacion='DIRECTA'` con V9), más su auditoría en `eventos_auditoria` | Base de staging (solo `SELECT`) | Que Postfix haya hecho algo |
| **E2. Mensaje liberado de HOLD** | El mensaje salió de la cola `hold` | `postqueue -j` **antes**, con `queue_name: "hold"`, y **después**, ya sin `hold` (otra cola o ausente). Línea del envoltorio o del adaptador en el journal de `incidesec-ordenes.service` con la cola, y `resultado_codigo` coherente. | VM (solo lectura) | Que se intentara entregar |
| **E3. Intento de entrega** | Postfix intentó entregarlo | Línea de `mail.log` posterior a la liberación, con la **misma cola**, del agente de entrega (`postfix/local`, `postfix/smtp` o `postfix/lmtp`) y `status=` | `/var/log/mail.log` (solo lectura) | Que el destino lo aceptara |
| **E4. Entrega aceptada** | El destino aceptó el mensaje | La misma línea con `status=sent` (el `dsn=2.x.x` y el `relay=` se registran). En IncideSec, evento ENTREGA y `OrdenResponse.entrega = "ENTREGADO"`. | `mail.log` + API (`GET /api/correo/ordenes`) | Que la persona lo vea en su buzón |
| **E5. Mensaje visible en el buzón** | El mensaje está en el buzón del destinatario | Con buzón local mbox (`/var/mail/<usuario>`): `grep -c -F '<Message-ID>' /var/mail/<usuario>` igual a 1, buscando **solo** la cabecera `Message-ID`, sin mostrar el cuerpo. Con un cliente de correo: captura del mensaje en la bandeja con el asunto de la prueba. | VM o cliente | — |

**Regla:**
- cada nivel se declara **solo** con su evidencia;
- la evidencia de un nivel no demuestra el siguiente;
- un `status=deferred` es E3 sin E4;
- un `status=bounced` es E3 con **fallo**.

## 2. Preparación (antes de liberar)

Lo ejecuta el estudiante, **solo lectura**. Cada paso se registra con la fecha UTC.

| # | Comando u operación | Registrar | Motivo |
|---|---|---|---|
| P1 | `date -u +%FT%TZ` | La hora de inicio | Correlación temporal |
| P2 | `postqueue -j \| python3 -c 'import sys,json; [print(m["queue_id"], m["queue_name"], [r["address"] for r in m.get("recipients",[])]) for m in map(json.loads, sys.stdin)]'` | Las colas en `hold` y sus destinatarios. **No** se muestra el remitente ni el asunto. | Identificar la cola objetivo. Los campos `queue_id`, `queue_name` y `recipients[].address` son los que ya usa el adaptador (`estado_cola` y `_resolver_orden`, `incidesec_adaptador.py:779–866`). |
| P3 | Anotar la cola objetivo (por ejemplo, `F3B74405E5`) y el Message-ID, desde IncideSec, «Correo retenido» | Cola y Message-ID | Identidad del mensaje |
| P4 | `sudo grep -F '<COLA>' /var/log/mail.log` | Las líneas previas de esa cola: `milter-hold` y otras | Línea base. Postfix **reutiliza** identificadores de cola: comprobar que las líneas son de este mensaje (hora y Message-ID). |
| P5 | `wc -c /var/log/mail.log` | El tamaño del registro | Para leer solo lo nuevo después (`tail -c +N`) |
| P6 | `systemctl is-enabled incidesec-ordenes.timer; systemctl is-active incidesec-ordenes.timer` | El estado del servicio de órdenes | Saber si las órdenes se ejecutarán solas |
| P7 | `SELECT id, tipo, estado, smtp_queue_id, solicitada_at FROM ordenes_correo WHERE smtp_queue_id = '<COLA>' ORDER BY solicitada_at;` (en staging, solo lectura) | Las órdenes previas | Saber si hay órdenes abiertas o canceladas |
| P8 | Si el buzón es local: `sudo grep -c -F '<Message-ID>' /var/mail/<usuario>` | Debe ser 0 | Demostrar que **no** estaba entregado |

## 3. Durante (lo hace el estudiante en IncideSec)

1. Solicitud de liberación y aprobación por otra persona (o modo DIRECTA, si V9 está aplicada en staging; hoy **no lo está**, §0.S20). Registrar la hora, el id de la orden y quién solicita y quién aprueba, por rol y sin datos personales.
2. Esperar a que el servicio de órdenes la tome (intervalo de su temporizador) o, si está deshabilitado, aplicar el procedimiento existente, **con autorización**.

## 4. Después: observación

| # | Comando u operación | Nivel | Esperado si sale bien |
|---|---|---|---|
| D1 | `journalctl -u incidesec-ordenes.service --since '<hora P1>' --no-pager` | E1 y E2 | JSON de la vuelta con la orden y `error: null` |
| D2 | `postqueue -j \| …` (igual que P2) | E2 | La cola ya no aparece en `hold` |
| D3 | `sudo tail -c +<P5+1> /var/log/mail.log \| grep -F '<COLA>'` | E3 y E4 | Una línea con `status=sent` (o `deferred` o `bounced`) |
| D4 | `sudo grep -c -F '<Message-ID>' /var/mail/<usuario>` | E5 | 1 |
| D5 | `SELECT estado, resultado_codigo, tomada_at, finalizada_at, aprobacion FROM ordenes_correo WHERE id = '<ORDEN>';` (`aprobacion` solo existe con V9) | E1 | `EJECUTADA` |
| D6 | `SELECT accion, entidad, creado_at FROM eventos_auditoria WHERE entidad_id = '<ORDEN>' ORDER BY creado_at;` (columnas de V1, `eventos_auditoria`; los nombres exactos de las acciones de auditoría de las órdenes están **POR VERIFICAR** en `OrdenCorreoService`) | E1 | Solicitud, aprobación, toma y cierre |
| D7 | `GET /api/correo/ordenes` (React o Postman) | E4 | `entrega: "ENTREGADO"` |
| D8 | Captura de «Correo retenido» con la fase «Liberado» o «Entregado» | E1–E4 (presentación) | — |

## 5. Registro de la evidencia

Se guarda en `docs/pruebas/<fecha>/INFORME_LIBERACION_REAL_AZURE.md`, que **no** existe todavía:
- la tabla de §1 con el nivel alcanzado y su evidencia;
- las salidas literales de P1 a P8 y de D1 a D8.

**Antes de guardar se redacta:**
- las direcciones de correo de personas reales, sustituidas por `[direccion]`;
- las claves y los tokens;
- las IP públicas, si no hacen falta;
- el contenido de los mensajes.

**Después de guardar:**
- se actualiza `04_VALIDACION_GATEWAY_EXISTENTE.md` §2 (filas «Ejecución real de una orden» y «Entrega a un buzón») y §3 (discrepancia);
- se actualiza `docs/estado/ESTADO_ACTUAL.md` con el nivel **exacto** alcanzado (por ejemplo: «liberación real VALIDADA hasta E4; E5 NO ejecutado»).

## 6. Casos y cómo se registran

| Observación | Conclusión que **sí** se puede escribir |
|---|---|
| Orden `EJECUTADA`, pero el mensaje sigue en `hold` | «E1 sí, E2 no». Es una incoherencia que hay que investigar; **no** se declara liberado. |
| Sale de `hold` y queda `status=deferred` | «Liberado (E2), intento de entrega (E3) diferido; no entregado» |
| `status=sent` sin rastro en el buzón | «Entrega aceptada por el agente (E4); visibilidad en el buzón (E5) no demostrada» |
| Orden `FALLIDA` con `NO_EN_HOLD` | «El adaptador comprobó que el mensaje no estaba en hold; no se ejecutó» |
| La orden vence (CANCELADA o EXPIRADA) | «Sin ejecución» |
