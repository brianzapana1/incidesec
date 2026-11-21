# 14 — Inventario y responsabilidades (gateway existente)

Recuento de líneas con `wc -l` el 2026-11-19 (HEAD `2fd509b`).

## 1. Archivos del repositorio (`gateway/`)

| Archivo | Líneas | Responsabilidad | ¿Va a la VM? | Estado |
|---|---|---|---|---|
| `adaptador/incidesec_adaptador.py` | 1145 | Puente entre el gateway e IncideSec. Órdenes de línea de comandos (`main`, línea 1094): `postfix`, `escuchar`, `enviar`, `politicas` y `ordenes`. Cola en disco, saneado, idempotencia, sincronización de políticas, ejecución de órdenes y contenido bajo demanda. | Sí | Implementado; probado con datos sintéticos |
| `adaptador/test_adaptador.py` | 1057 | Pruebas `unittest`. Último registro: 69 OK y 8 omitidas en Windows (`ESTADO_ACTUAL.md` §0.S19). | No | Probado (sintético) |
| `rspamd/incidesec_politicas.lua` | 180 | Postfiltro `INCIDESEC_POLITICA`: lee `politicas.json`, evalúa por prioridad y fija la acción con `set_pre_result` | Sí | HOLD validado en Azure con una versión anterior; la versión corregida está **sin validar** (§0.S13) |
| `rspamd/test_incidesec_politicas.lua` | 268 | Prueba de escritorio con dobles | No | **No ejecutada** en Windows (sin intérprete Lua) |
| `rspamd/local.d/actions.conf` | 7 | Registra la acción `quarantine` (`no_threshold`). Requisito: sin ella, `unknown action quarantine` y el correo se entrega (`EE6694054B`). | Sí | Aplicada en Azure (SMTP-06A) |
| `rspamd/local.d/metadata_exporter.conf` | 13 | Rspamd envía los metadatos de cada mensaje (sin cuerpo) a `http://127.0.0.1:8765/` en JSON | Sí | Formato real del JSON **por comprobar** (§0.S18) |
| `scripts/incidesec-postsuper` | 18 | **Único** envoltorio root para retener y liberar: valida la cola (6 a 20 alfanuméricos) y ejecuta `postsuper -H` (liberar) o `-h` (retener) | Sí (`/usr/local/sbin`, 0755) | Probado con `sh`; instalación en la VM por `instalar-ordenes.sh`, **no ejecutada** |
| `scripts/incidesec-postcat` | 16 | Envoltorio de solo lectura: `postcat -q <cola>` con la salida limitada | Sí | Igual |
| `scripts/instalar-politicas.sh` | 119 | Usuario `incidesec-adaptador`, `/var/lib/incidesec-adaptador` (2750, grupo `_rspamd`), sudoers solo para `systemctl reload rspamd`, `incidesec-politicas.service` y `.timer` (30 s) | Se ejecuta en la VM | Ver `04` §2 |
| `scripts/instalar-ingesta.sh` | 167 | `incidesec-ingesta-postfix.service`, `incidesec-ingesta-rspamd.service`, `incidesec-ingesta-enviar.service` y `.timer` (30 s); crea `metadata_exporter.conf` solo si no existe | Se ejecuta en la VM | Ver `04` §2 |
| `scripts/instalar-ordenes.sh` | 139 | Envoltorios, `/etc/sudoers.d/incidesec-ordenes` (solo los dos envoltorios), `incidesec-ordenes.service` y `.timer` (10 s). **No** activa el temporizador. | Se ejecuta en la VM | **No ejecutado** (§0.S19) |
| `scripts/activar-ordenes.sh` | 69 | Habilita `incidesec-ordenes.timer` de forma permanente; `--intervalo` 3–60 s mediante un *drop-in* | Se ejecuta en la VM | Solo `bash -n` (§0.S20) |
| `scripts/comprobar-permisos-servicio.sh` | 39 | Comprueba los permisos del servicio en Linux | Se ejecuta en la VM | Ver `04` |
| `scripts/empaquetar-pruebas-linux.ps1` | 36 | En Windows: prepara una carpeta plana con LF y `SHA256SUMS` para copiar a la VM | No (se ejecuta en Windows) | Implementado |
| `simulacion/ciclo_simulado.py` | 75 | Ejecuta el adaptador real contra el backend con Postfix y Rspamd simulados | No | Probado (`GatewayAdaptadorSimulacionIT` 1/1) |
| `README.md` | 109 | Estado, límites y procedimientos | No | — |

## 2. Piezas en la VM que no están en el repositorio

| Pieza | Responsabilidad | Fuente de lo que se sabe |
|---|---|---|
| Postfix 3.8.6 (`main.cf`, `master.cf`) | Recepción SMTP en el puerto 25, cola, HOLD y entrega. `smtpd_milters = inet:127.0.0.1:11332`, `non_smtpd_milters = $smtpd_milters`, `milter_default_action = tempfail`. | `docs/integraciones/PROCEDIMIENTO_GATEWAY_SMTP_AZURE.md` (líneas 72–75, citadas en `FLUJO_POSTFIX_MILTER_RSPAMD_LUA.md` §2.1). **La configuración real de la VM no se leyó.** |
| Rspamd 4.3.0 (`rspamd_proxy` en modo milter, módulos SPF, DKIM y DMARC) | Análisis y acción | Documentación oficial consultada el 2026-11-16 y el informe SMTP-06A |
| Redis | Solo si Rspamd lo usa | **POR VERIFICAR** |
| `/etc/incidesec-adaptador.env` | Variables `INCIDESEC_URL`, `INCIDESEC_CLAVE_COLECTOR`, `INCIDESEC_CLAVE_POLITICAS`, `INCIDESEC_CLAVE_ORDENES` y, opcionalmente, `INCIDESEC_CF_ACCESS_CLIENT_ID` y `…_SECRET` | Los instaladores comprueban **por nombre**, sin leer el valor. **Los valores no se documentan.** |
| `/var/spool/incidesec-adaptador/` | `pendientes/`, `rechazados/`, `estado.json`, `postfix.pos`, `ordenes-resueltas.json`, cerrojos | Código del adaptador |
| `/var/lib/incidesec-adaptador/politicas.json` | Políticas activas que lee el Lua (0640, grupo `_rspamd`) | Código y `instalar-politicas.sh` |
| `/var/mail/azureuser` | Buzón local mbox, observado en SMTP-06A | `INFORME_SMTP06A_HOLD_REAL.md` |
| Certificado TLS y DNS del gateway | — | Bloque 15 (pendiente). En `ESTADO_ACTUAL.md`: «MX de `mayecy.com`» pendiente y «`mx1` sin registro A». |

## 3. Responsabilidades por función

| Función | Herramienta externa | Código propio |
|---|---|---|
| Aceptar conexiones SMTP y decidir el relay | Postfix | — |
| SPF, DKIM, DMARC y puntuación | Rspamd | — |
| Aplicar las políticas de la organización | Rspamd (motor) | `incidesec_politicas.lua` |
| Retener (HOLD) | Postfix (`milter-hold`, `postsuper -h`) | Lua (acción `quarantine`) y `incidesec-postsuper retener` |
| Liberar | Postfix (`postsuper -H`) | Adaptador `ordenes` y `incidesec-postsuper liberar` |
| Entregar | Postfix | — |
| Informar a IncideSec | — | Adaptador (`postfix`, `escuchar` y `enviar`) |
| Sincronizar políticas | — | Adaptador `politicas` |
| Ver el contenido de un retenido | Postfix (`postcat`) | Adaptador y `incidesec-postcat` |
| Programar ejecuciones | systemd | Unidades escritas por los instaladores |
