# Gateway de correo: adaptador IncideSec (opción A)

Componente que corre **dentro del gateway** (Postfix + Rspamd), no en el servidor de IncideSec. Decisión de arquitectura: `docs/arquitectura/DECISION_GATEWAY_SMTP_A_B_C.md`. Procedimiento de laboratorio: `docs/integraciones/PROCEDIMIENTO_GATEWAY_SMTP_AZURE.md`.

## Qué hace hoy (parte 1 del adaptador)

`adaptador/incidesec_adaptador.py` informa a IncideSec lo que el gateway **ya hizo**, por `POST /api/ingesta/correo` con la clave de la fuente CORREO:

| Orden | Entrada | Produce |
|---|---|---|
| `postfix` | Líneas del registro de Postfix (entrada estándar) | Eventos ENTREGA (`sent`, `deferred`, `bounced`) y FILTRADO con la acción efectiva (`milter-reject`, `milter-hold`, `hold`) |
| `escuchar` | JSON de `metadata_exporter` de Rspamd en `127.0.0.1` | Eventos FILTRADO con puntuación, símbolos, SPF/DKIM/DMARC y la acción **propuesta** |
| `enviar` | Cola en disco | Lotes de hasta 100 eventos, con idempotencia, espera creciente y sin pérdida si IncideSec no responde |

Reglas que cumple: solo metadatos; la acción SMTP nunca se deduce de la propuesta de Rspamd; no inventa códigos SMTP; la clave llega por variable de entorno; solo acepta `https://`; envía `User-Agent: IncideSec-Gateway/1.0` (el de urllib por defecto recibe 403 error 1010 de Cloudflare).

## Políticas administradas desde IncideSec (parte 2, D-GW-05, 2026-11-16)

| Orden | Qué hace |
|---|---|
| `politicas` | `GET {INCIDESEC_URL}/politicas` con la clave de la fuente CORREO; por cada despliegue comprueba la huella SHA-256 y el esquema cerrado, escribe `--politicas` (por defecto `/var/lib/incidesec-adaptador/politicas.json`) de forma atómica, ejecuta `rspamadm configtest` y `sudo -n systemctl reload rspamd`, y confirma `CONFIRMADO` o `FALLIDO` en `POST {INCIDESEC_URL}/politicas/{id}/resultado`. Si algo falla restaura el archivo anterior |

- Las dos órdenes están fijas en `ORDENES_APLICAR`: nada que llegue de la API se ejecuta. El servicio no corre como root; la recarga necesita una regla de sudoers limitada a `systemctl reload rspamd`.
- `rspamd/incidesec_politicas.lua` lee el archivo y, al final del análisis, aplica la primera política que coincide (orden de prioridad): ENTREGAR `no action`, ADVERTIR `add header`, RETENER `quarantine`, RECHAZAR `reject`, DIFERIR `soft reject`. Deja el símbolo `INCIDESEC_POLITICA` con `codigo:version`. **NO PROBADO**: sin Lua ni Rspamd en el equipo de desarrollo; los puntos `[VERIFICAR]` están en la cabecera del archivo (en especial, que `quarantine` llegue a Postfix como cola hold).
- `rspamd/local.d/actions.conf` registra la acción `quarantine` en Rspamd (`no_threshold`, sin umbral). **Es requisito**: sin ella `set_pre_result` falla con `unknown action quarantine` y el correo se entrega. Se despliega sin sobrescribir un `actions.conf` existente; el HOLD real se validó en Azure el 2026-11-16 (`8CB93406F8`) con una versión anterior del Lua. Detalle: `docs/pruebas/2026-11-16/INFORME_SMTP06A_HOLD_REAL.md`.
- Si IncideSec no responde, Rspamd sigue con las políticas instaladas. Las políticas no tocan `smtpd_relay_restrictions`: no pueden abrir un relay.
- La huella protege la integridad del texto; la autenticidad la dan TLS y la clave del colector (no hay firma propia).
- Permisos (2026-11-17, sin commit): `politicas.json` se escribe con modo 0640 y grupo `_rspamd`, y el adaptador comprueba que Rspamd lo lee antes de recargar. Instalación inicial de la política automática: `gateway/scripts/instalar-politicas.sh` (solo políticas; NO EJECUTADO en Ubuntu). Procedimiento: `docs/pruebas/2026-11-17/PROCEDIMIENTO_SINCRONIZACION_AUTOMATICA_POLITICAS.md`.
- Ingesta (2026-11-17, sin commit): `postfix --archivo` sigue el registro de Postfix con posición persistente (`<spool>/postfix.pos`). Instalación `gateway/scripts/instalar-ingesta.sh` NO EJECUTADA en Ubuntu. Procedimiento: `docs/pruebas/2026-11-17/PROCEDIMIENTO_INGESTA_CORREO_RETENIDO.md`.

Auditoría del 2026-11-16 (`auditor-incidesec`, solo lectura): 0 CRÍTICO, 5 ALTO, 8 MEDIO, 5 BAJO. Corregidos con prueba: confirmar sin recargar tras una caída (ALTO-3), lista blanca ENTREGAR por remitente del sobre sin DMARC PASS (ALTO-4), política que abarca todo el correo con solo `puntuacionMinima <= 0` (ALTO-5), decimales en la forma canónica, tope de 100 políticas activas, tipos en `validar_despliegue`, archivo local no objeto, texto libre en el error del gateway, caracteres invisibles en remitentes, Lua silencioso ante un archivo ilegible y orden no determinista de símbolos. **Estado al 2026-11-16 (segunda parte): ALTO-1 y MEDIO-13 resueltos; ALTO-2 mitigado; MEDIO-6, MEDIO-7 y BAJO-17 siguen abiertos.**

| Límite | Consecuencia | Qué hacer |
|---|---|---|
| [RESUELTO 2026-11-16, H-14, D-GW-07] ALTO-1: la clave del colector que envía eventos también confirmaba políticas | Antes, una clave robada podía marcar APLICADA sin instalar, o FALLIDO | Ahora cada clave tiene una sola función: INGESTA, POLITICAS u ORDENES (`CORREO_POLITICAS_PUBLICAR` y `CORREO_LIBERAR_APROBAR` para crearlas o rotarlas) |
| [MITIGADO 2026-11-16, D-GW-07] ALTO-2: varios gateways en la misma fuente | El primer resultado gana; el otro recibe 409 (el adaptador lo informa como `DESPLIEGUE_CERRADO`). Ahora una fuente CORREO admite una clave vigente por función (409 `GATEWAY_YA_REGISTRADO`) | POR VERIFICAR si la auditoría lo considera cerrado |
| MEDIO-6: despliegue atascado | Si el gateway no confirma nunca, la política queda PENDIENTE y no se puede editar | Cancelación o expiración (pendiente de diseño: cancelar sin saber si el gateway ya instaló crea divergencia) |
| MEDIO-7: `hashConfiguracion` es la huella **deseada** | En ERROR muestra una huella que el gateway no aplica | La versión aplicada es `versionVigente` |
| [RESUELTO 2026-11-16, D-SEC-CORREO] MEDIO-13: publicar usaba FUENTES_GESTIONAR | Quien gestionaba fuentes podía abrir o bloquear todo el correo | Permiso propio `CORREO_POLITICAS_PUBLICAR`; los borradores exigen `CORREO_POLITICAS_GESTIONAR` |
| BAJO-17: la confirmación se audita sin la credencial que la hizo | Menos trazabilidad del gateway | Pasar `credencialId` al servicio |

## Órdenes de retención y liberación (parte 3, H-13 y D-GW-06, 2026-11-16)

| Orden | Qué hace |
|---|---|
| `ordenes` | `GET {INCIDESEC_URL}/ordenes` con la clave de ámbito ORDENES de la fuente CORREO (`INCIDESEC_CLAVE_ORDENES`). Por cada orden: comprueba el estado REAL del mensaje con `postqueue -j` (LIBERAR exige cola hold; RETENER exige cola sin retener; si IncideSec informó el destinatario, debe figurar en el mensaje), ejecuta `sudo -n /usr/local/sbin/incidesec-postsuper liberar|retener <cola>` y confirma `EJECUTADA` o `FALLIDA` en `POST {INCIDESEC_URL}/ordenes/{id}/resultado` |

- El único privilegio es el envoltorio `gateway/scripts/incidesec-postsuper` (instalar como root en `/usr/local/sbin/incidesec-postsuper`, 0755). Sudoers debe autorizar SOLO ese archivo; nunca `postsuper` directamente. El envoltorio valida la cola (6 a 20 alfanuméricos) y rechaza `ALL`, `-`, `;` y comodines.
- El resultado se guarda en `ordenes-resueltas.json` antes de confirmarlo: si la confirmación se pierde, la siguiente vuelta solo reconfirma y no repite `postsuper`. Un archivo local ilegible no ejecuta nada.
- `EJECUTADA` = Postfix aceptó la orden. **No es entrega**: la entrega la demuestra el registro de Postfix posterior (`status=sent`), que informa `postfix`.
- Las tres claves son distintas: `INCIDESEC_CLAVE_COLECTOR` (eventos), `INCIDESEC_CLAVE_POLITICAS` (políticas) e `INCIDESEC_CLAVE_ORDENES` (órdenes). Cada una solo sirve a su función (H-14, D-GW-07).
- Acceso por Cloudflare Access (opcional, 2026-11-17, sin commit; D-GW-13): `INCIDESEC_CF_ACCESS_CLIENT_ID` e `INCIDESEC_CF_ACCESS_CLIENT_SECRET` se usan juntas como `CF-Access-Client-Id` y `CF-Access-Client-Secret` en las tres órdenes; sin ellas no se envía ninguna. Nunca se imprimen. **NO VALIDADO** contra Cloudflare real.
- Estado: IMPLEMENTADO y PROBADO con datos sintéticos (`OrdenesTest` 5/5) y `OrdenesCorreoIT` 3/3 en backend. **NO VALIDADO**: sin `postsuper`, Postfix ni Rspamd reales; el envoltorio está probado con `sh`, no instalado en la VM.

## Fase A (2026-11-16): plazos, barrido, reconciliación, cerrojo y simulación

| Mecanismo | Qué hace | Estado |
|---|---|---|
| Plazos | SOLICITADA 24 h; APROBADA sin tomar 60 min; EN_PROCESO atascada a 30 min (solo alerta). Propiedades `incidesec.correo.ordenes.horas-solicitada`, `minutos-aprobada` y `minutos-atascada` | PROBADO en backend |
| Barrido | Cada 60 s, IncideSec cancela las vencidas y alerta una vez cada EN_PROCESO atascada (`CORREO_ORDEN_ATASCADA`). Es de IncideSec, no del gateway | PROBADO en backend; NO observado en un servidor real |
| Reconciliación | Una persona con `CORREO_LIBERAR_APROBAR` cierra una EN_PROCESO atascada con EJECUTADA o FALLIDA y un motivo (`POST /api/correo/ordenes/{id}/reconciliar`). No ejecuta nada en Postfix | PROBADO en backend; sin interfaz |
| Cerrojo | `tomar_cerrojo` (`flock` en `spool/ordenes.lock`): una sola vuelta de `ordenes` a la vez | En Ubuntu NO PROBADO; en Windows no hay cerrojo |
| Simulación | `gateway/simulacion/ciclo_simulado.py` ejecuta el adaptador real contra el backend, con Postfix y Rspamd simulados. No se instala en el gateway | PROBADO (`GatewayAdaptadorSimulacionIT` 1/1); NO VALIDADO |

**Archivos que van a la VM de Ubuntu:** `gateway/rspamd/incidesec_politicas.lua`, `gateway/adaptador/incidesec_adaptador.py` y `gateway/scripts/incidesec-postsuper`. No se instalan `gateway/simulacion/` ni `gateway/adaptador/test_adaptador.py`.

Procedimiento manual de Lua y HOLD, con su reversión: `docs/integraciones/PRUEBA_MANUAL_LUA_HOLD_UBUNTU.md` (v2, SMTP-06A; NO EJECUTADO). Recorrido completo de un mensaje (Postfix, milter, Rspamd, Lua, HOLD): `docs/aprendizaje/gateway/FLUJO_POSTFIX_MILTER_RSPAMD_LUA.md`.

**Verificación de la carga de políticas (D-GW-10, sin commit).** Tras `configtest` y recarga, `politicas` confirma `CONFIRMADO` solo si la última línea `incidesec: N politicas cargadas: codigo:version,…` de `/var/log/rspamd/rspamd.log` coincide con las políticas esperadas. Si no, restaura el archivo anterior y confirma `FALLIDO` (`CARGA_DISTINTA` o `CARGA_NO_VERIFICABLE`). Requisito de instalación: el usuario del adaptador debe poder leer ese registro (en Ubuntu normalmente el grupo `adm`; [VERIFICAR] en la VM). `--registro-rspamd ""` desactiva la comprobación (NO recomendado). Pregunta abierta: si `reload` no vuelve a cargar el módulo Lua, hace falta decidir entre `restart` y mantener `reload` (`docs/estado/HANDOFF_OPUS.md` tarea 2).

**Pruebas de esta parte.** `gateway/adaptador/test_adaptador.py`: 41 pruebas en OK y 3 omitidas en Windows (cifra del agente principal). Las 3 omitidas (`CerrojoTest`, dos de `DosProcesosTest`) necesitan `fcntl` y `fork` y no se han ejecutado en Linux. Procedimiento de Linux: `docs/pruebas/2026-11-16/PROCEDIMIENTO_PRUEBAS_LINUX_ADAPTADOR.md` (NO EJECUTADO). La prueba de escritorio del Lua, `gateway/rspamd/test_incidesec_politicas.lua`, NO se ha ejecutado (no hay intérprete Lua en el equipo). Descripción de las funciones del adaptador y del módulo Lua: `docs/aprendizaje/gateway/ADAPTADOR_Y_MODULO_LUA.md`.

## Qué no hace

- No decide sobre el correo ni participa en la sesión SMTP: la decisión es de Rspamd (milter) y Postfix.
- No decide sobre el correo ni borra mensajes: solo ejecuta las órdenes APROBADAS de IncideSec, una por mensaje, tras comprobar el estado real de la cola. Las órdenes vencidas las expira IncideSec (SOLICITADA 24 h; APROBADA sin tomar 60 min); las EN_PROCESO atascadas se alertan y se reconcilian a mano (sección siguiente).
- No informa los rechazos previos a la cola (`NOQUEUE`), que no tienen identificador.

## Límites conocidos (auditoría del 2026-11-15)

| Límite | Consecuencia | Qué hacer |
|---|---|---|
| **Colisión de identidad (CORREGIDO 2026-11-16, D-GW-04).** La propuesta de Rspamd y la acción efectiva de Postfix son dos eventos FILTRADO del mismo mensaje y suelen caer en el mismo segundo (SMTP-04: `no action` y HOLD) | Antes el segundo se rechazaba con `CONFLICTO_IDENTIDAD`. Ahora `CorreoNormalizador` añade `\|P` a la identidad del FILTRADO sin acción efectiva: ambos se registran, en cualquier orden, y el reintento sigue deduplicando | Sin cambio en el adaptador. Pendiente validar con Postfix y Rspamd reales |
| Identificador de cola reutilizado | Una ENTREGA solo se contrasta con el último FILTRADO de esa cola y destinatario (ventana de 5 min), no con el rechazo de un mensaje antiguo con la misma cola | Probado en `CorreoIngestaIT` |
| Una ENTREGA exige un FILTRADO previo de la misma cola y destinatario | Sin `metadata_exporter` en marcha, las entregas se reintentan una hora y después se apartan (`SIN_FILTRADO_PREVIO`) | Vigilar `rechazados/` |
| Una sola instancia de `enviar` | Dos ejecuciones simultáneas reenviarían los mismos archivos (IncideSec los deduplica) | Lanzarlo solo desde la unidad de systemd, que no se solapa |
| El receptor de `escuchar` no autentica | Cualquier proceso local puede encolar eventos FILTRADO | Gateway en una máquina dedicada, sin usuarios ajenos |
| La cola y `rechazados/` guardan remitente, destinatario y asunto en claro y no se depuran solos | Datos personales en disco; el disco puede llenarse si IncideSec no responde durante días | Directorio `0750` del usuario del servicio; alerta por número de pendientes y depuración periódica de `rechazados/` |
| Reinicio del proceso `postfix` | Se pierden el Message-ID y el remitente recordados de los mensajes en curso (el evento se envía sin ellos) y las líneas escritas mientras estuvo detenido | Aceptado en el laboratorio |

Cada campo se sanea antes de encolar (sin caracteres de control ni de formato, con tope de longitud) para que un remitente no pueda provocar que IncideSec descarte el evento de su propio mensaje.

## Estado

| Parte | Estado |
|---|---|
| Cola, envío, reintentos, idempotencia | PROBADO con pruebas sintéticas |
| Traducción del registro de Postfix y del JSON de Rspamd | PROBADO con muestras sintéticas; **NO VALIDADO** con Postfix ni Rspamd reales |
| Órdenes de retención y liberación (parte 3, fase A) | IMPLEMENTADO y PROBADO con datos sintéticos y simulación (`OrdenesTest` 5/5; `OrdenesCorreoIT` 6/6; `GatewayAdaptadorSimulacionIT` 1/1; envoltorio con `sh`); **NO VALIDADO** con Postfix ni Rspamd reales |
| Lua `rspamd/incidesec_politicas.lua` | **NO PROBADO** en Rspamd real (sin Lua ni Rspamd en el equipo). `set_pre_result` en forma de tabla desde `3138f62`; validación al cargar, `pcall` por política y línea de carga (sin commit, SMTP-06A); prueba de escritorio NO EJECUTADA; `quarantine` a HOLD por verificar (SMTP-06A) |
| Instalación en una VM | NO EJECUTADA |

## Pruebas

```bash
cd gateway/adaptador && python -m unittest -v test_adaptador
```

41 pruebas en OK y 3 omitidas en Windows (`fcntl` y `fork`; cifra del agente principal, SMTP-06A; en la fase A eran 34 con 1 omitida), sin dependencias (Python 3.11 o superior); la red se limita a `127.0.0.1`. Usa dominios `.invalid` y `.test` y direcciones IP de documentación.
