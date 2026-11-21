# 14 — Mapa de dependencias (gateway existente)

Rutas del adaptador: `gateway/adaptador/incidesec_adaptador.py`. Rutas del backend: relativas a `backend/src/main/java/com/incidesec/backend/`.

## 1. Dependencias del adaptador

| Orden del adaptador | Lee de | Escribe en | Llama a | Privilegio |
|---|---|---|---|---|
| `postfix` (`seguir_registro`, línea 395; `TraductorPostfix`, línea 325) | `/var/log/mail.log` (posición en `postfix.pos`) o la entrada estándar | `pendientes/*.json` (`encolar`, línea 158) | — | Grupo de lectura del registro (`SupplementaryGroups`, `instalar-ingesta.sh:45`) |
| `escuchar` (`crear_receptor`, línea 538) | HTTP en `127.0.0.1:8765` desde `metadata_exporter` | `pendientes/*.json` (`traducir_rspamd`, línea 502) | — | Ninguno |
| `enviar` (línea 211) | `pendientes/`, `estado.json` | `rechazados/` y `estado.json` | `POST {INCIDESEC_URL}` = `/api/ingesta/correo` (`integraciones/web/IngestaController.java:43`) | Clave INGESTA |
| `politicas` (`sincronizar`, línea 669) | `GET /api/ingesta/correo/politicas` (`GatewayPoliticasController.java:37`) | `/var/lib/incidesec-adaptador/politicas.json` (0640, grupo `_rspamd`) | `rspamadm configtest`, `sudo -n systemctl reload rspamd` (`ORDENES_APLICAR`, línea 570); `rspamadm configdump actions` (`COMANDO_ACCIONES`, línea 642); lee `/var/log/rspamd/rspamd.log` (`comprobar_carga`, línea 625); `POST …/politicas/{id}/resultado` | Clave POLITICAS + sudoers de una sola orden |
| `ordenes` (`ejecutar_ordenes`, línea 794; `_resolver_orden`, línea 850; `estado_cola`, línea 779) | `GET /api/ingesta/correo/ordenes` (`GatewayOrdenesController.java:33`); `postqueue -j` | `ordenes-resueltas.json`; cerrojo `ordenes.lock` (`tomar_cerrojo`, línea 877) | `sudo -n /usr/local/sbin/incidesec-postsuper liberar\|retener <cola>`; `POST …/ordenes/{id}/resultado` | Clave ORDENES + sudoers solo para los envoltorios |
| `ordenes` (contenido: `ejecutar_contenido`, línea 1052; `_resolver_contenido`, línea 1016; `analizar_mensaje`, línea 964) | `GET /api/ingesta/correo/ordenes/contenido` (`ContenidoCorreoController.java:51`) | — | `sudo -n /usr/local/sbin/incidesec-postcat <cola>`; `POST …/ordenes/contenido/{id}` | Clave ORDENES |

Todas las peticiones HTTPS:
- llevan `User-Agent: IncideSec-Gateway/1.0` (`_UA`, línea 193);
- no siguen redirecciones (`_SinRedireccion`, línea 185);
- añaden `CF-Access-Client-Id` y `CF-Access-Client-Secret` si existen las dos variables (`cabeceras_acceso`, línea 196).

## 2. Dependencias del módulo Lua

| Elemento | Dependencia |
|---|---|
| `cargar()` (línea 46) | `/var/lib/incidesec-adaptador/politicas.json` (lo escribe el adaptador) |
| `cumple(task, c)` (línea 103) | API de tarea de Rspamd: `has_symbol`, `get_recipients("smtp")`, `get_parts` y huella SHA-256 (`FLUJO_POSTFIX_MILTER_RSPAMD_LUA.md` §4.3) |
| `rspamd_config:register_symbol` (línea 144) | Etapa *postfilter* de Rspamd |
| `set_pre_result` con `quarantine` | `rspamd/local.d/actions.conf` (acción registrada) |
| Línea de carga `incidesec: N politicas cargadas: …` | La lee el adaptador (`cargadas_segun_registro`, línea 601) |

## 3. Dependencias de systemd (creadas por los instaladores)

| Unidad | Tipo | Ejecuta | Dependencia de orden | Intervalo |
|---|---|---|---|---|
| `incidesec-ingesta-postfix.service` | Continuo | `python3 -I … postfix --archivo /var/log/mail.log --desde-inicio` | `After=postfix.service` | — |
| `incidesec-ingesta-rspamd.service` | Continuo | `python3 -I … escuchar` | `Before=rspamd.service` | — |
| `incidesec-ingesta-enviar.service` + `.timer` | `oneshot` | `… enviar` | `After=network-online.target` | 30 s desde que termina la vuelta anterior (`OnUnitInactiveSec=30s`) |
| `incidesec-politicas.service` + `.timer` | `oneshot` | `… politicas` | `After=network-online.target rspamd.service` | 30 s (`OnUnitInactiveSec`) |
| `incidesec-ordenes.service` + `.timer` | `oneshot` | `… ordenes` | `After=network-online.target postfix.service` | 10 s, o el que fije `activar-ordenes.sh --intervalo` (3–60) |

`OnUnitInactiveSec` mide desde el fin de la ejecución anterior. Por eso **no hay dos vueltas solapadas** de la misma unidad. El cerrojo `flock` refuerza esa garantía para `ordenes` y `politicas`.

## 4. Dependencias del backend (lado IncideSec)

| Endpoint | Controlador | Autoridad | Servicio |
|---|---|---|---|
| `POST /api/ingesta/correo` | `integraciones/web/IngestaController.java:43` | `COLECTOR_INGESTA` | `CorreoIngestaService`, `IngestaService.procesarLote` y `CorreoNormalizador` |
| `GET` y `POST /api/ingesta/correo/politicas[/{id}/resultado]` | `GatewayPoliticasController.java:28` | `COLECTOR_POLITICAS` | `PoliticaCorreoService` |
| `GET` y `POST /api/ingesta/correo/ordenes[/{id}/resultado]` | `GatewayOrdenesController.java:24` | `COLECTOR_ORDENES` | `OrdenCorreoService` |
| `GET` y `POST /api/ingesta/correo/ordenes/contenido[/{id}]` | `ContenidoCorreoController.java:51–56` | `COLECTOR_ORDENES` | `ContenidoCorreoService` |

La cadena de seguridad propia de `/api/ingesta/**` es `ColectorSecurityConfig`: `@Order(1)`, sin CSRF y STATELESS (`docs/guia_tecnica/07_GATEWAY_SMTP.md` §6). Las autoridades salen de `credenciales_fuente.ambito` (V8, D-GW-07). La autoridad se forma como `"COLECTOR_" + principal.ambito()` (`integraciones/config/ColectorSecurityConfig.java:52`). Las constantes son `COLECTOR_INGESTA`, `COLECTOR_POLITICAS` y `COLECTOR_ORDENES` (líneas 40–43). Verificado el 2026-11-19.

## 5. Lo que el gateway NO hace

- IncideSec **no** abre conexiones hacia el gateway: el adaptador **tira** (`DECISION_GATEWAY_SMTP_A_B_C.md` §4.3).
- El adaptador **no** ejecuta órdenes recibidas de la API: solo las fijas (`ORDENES_APLICAR`) y los dos envoltorios.
- Las políticas **no** tocan `smtpd_relay_restrictions`, así que no pueden abrir un relay (`gateway/README.md`).
