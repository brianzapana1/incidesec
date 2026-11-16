# Guía de validación manual del gateway SMTP (opción A) y preparación de Cloudflare

Fecha: 2026-11-16. Estado: **PREPARADA, NO EJECUTADA.** Todo lo que sigue lo ejecuta el estudiante en `vm-incidesec-smtp` y en Cloudflare. Claude no tiene acceso a Azure, a la clave SSH ni a Cloudflare.

Punto de partida comprobado por el estudiante (SMTP-01 a SMTP-05, aprobadas): Postfix 3.8.6, Rspamd 4.3.0, Redis, Swaks; `inet_interfaces = loopback-only`; `smtpd_milters = inet:127.0.0.1:11332`; `milter_default_action = tempfail`; `header_checks` vacío; Tailscale instalado e inactivo.

Código que se instala: `gateway/adaptador/incidesec_adaptador.py` (Python 3, solo biblioteca estándar) y `gateway/rspamd/incidesec_politicas.lua` (NO PROBADO). Decisiones: D-GW-04 (identidad de eventos) y D-GW-05 (políticas).

---

## 0. Requisito previo que no depende del gateway

El adaptador habla con IncideSec **solo por HTTPS** (`INCIDESEC_URL` debe empezar por `https://`). Hoy el backend corre en el portátil y **no está publicado**. Sin una URL HTTPS alcanzable desde la VM, los pasos 4 a 6 no se pueden ejecutar. Publicar el backend (túnel, proxy o servidor) es una decisión pendiente (H-11) y queda fuera de esta guía. No se usa Tailscale como requisito.

## 1. Instalar el adaptador en Ubuntu

```bash
sudo useradd --system --home /var/lib/incidesec-adaptador --shell /usr/sbin/nologin incidesec-adaptador
sudo install -d -o incidesec-adaptador -g incidesec-adaptador -m 0750 /opt/incidesec /var/spool/incidesec-adaptador /var/lib/incidesec-adaptador
sudo install -o root -g root -m 0755 incidesec_adaptador.py /opt/incidesec/
python3 --version   # 3.11 o superior
```

Copiar el archivo con `scp` desde el repositorio (rama `feat/gateway-smtp-control`). Comprobar el hash antes y después de copiar (`sha256sum`).

Lectura del registro de Postfix: el usuario del servicio debe poder leer el journal de Postfix (`sudo usermod -aG systemd-journal incidesec-adaptador`) o `/var/log/mail.log` (grupo `adm`). [VERIFICAR] cuál de los dos usa esta VM.

Lectura del registro de Rspamd (desde la fase SMTP-06A, 2026-11-16): el subcomando `politicas` comprueba la carga del módulo Lua en `/var/log/rspamd/rspamd.log` (`--registro-rspamd`, por defecto). El usuario del adaptador necesita permiso de lectura sobre ese archivo; en Ubuntu normalmente es el grupo `adm` (`sudo usermod -aG adm incidesec-adaptador`), [VERIFICAR] en esta VM. Sin esa lectura, la política se confirma FALLIDO (`CARGA_NO_VERIFICABLE`) y no como aplicada. Cadena vacía en `--registro-rspamd` desactiva la comprobación: NO recomendado.

Recarga de Rspamd: el adaptador ejecuta `sudo -n systemctl reload rspamd`. Si tras la recarga el módulo no vuelve a cargar el archivo, la comprobación de carga falla. Reinicio frente a recarga: pregunta abierta (`docs/estado/HANDOFF_OPUS.md` tarea 2 y riesgo (d)); no se cambia sin prueba en la VM.

## 2. Configurar sin exponer secretos

1. En IncideSec (navegador, `lab`): Integraciones › Fuentes › nueva fuente **CORREO** (modo PUSH), con `dominio = incidesec.mayecy.com` y `gatewayHost = mx1.incidesec.mayecy.com`. Activarla.
2. Crear las **tres** claves de **esa** fuente (H-14, `POST /api/integraciones/fuentes/{id}/credenciales` con `ambito`; Postman 8j). Cada una se muestra una sola vez:
   - `INGESTA` (eventos), con `FUENTES_GESTIONAR`;
   - `POLITICAS` (tirar y confirmar políticas), además con `CORREO_POLITICAS_PUBLICAR`;
   - `ORDENES` (tirar y confirmar órdenes de retener o liberar), además con `CORREO_LIBERAR_APROBAR`.
   Una fuente CORREO admite **un solo gateway**: una segunda clave vigente de la misma función responde `409 GATEWAY_YA_REGISTRADO` (para cambiarla, rotar).
3. En la VM, archivo de entorno solo para el servicio:

```bash
sudo install -o root -g incidesec-adaptador -m 0640 /dev/null /etc/incidesec-adaptador.env
sudo nano /etc/incidesec-adaptador.env
#   INCIDESEC_URL=https://<host-publico>/api/ingesta/correo
#   INCIDESEC_CLAVE_COLECTOR=<clave INGESTA>
#   INCIDESEC_CLAVE_POLITICAS=<clave POLITICAS>
#   INCIDESEC_CLAVE_ORDENES=<clave ORDENES>
# (pegar a mano; nunca en el historial, capturas ni documentos)
```

No escribir la clave con `echo` (queda en el historial). No copiarla en el repositorio ni en documentos.

4. Privilegios mínimos: la recarga de Rspamd y el envoltorio de `postsuper` (`gateway/scripts/incidesec-postsuper`, que solo acepta `liberar|retener <cola>` y rechaza `ALL`). Nunca autorizar `postsuper` directamente.

```bash
sudo install -o root -g root -m 0755 incidesec-postsuper /usr/local/sbin/incidesec-postsuper
sudo tee /etc/sudoers.d/incidesec-adaptador >/dev/null <<'EOF'
incidesec-adaptador ALL=(root) NOPASSWD: /usr/bin/systemctl reload rspamd
incidesec-adaptador ALL=(root) NOPASSWD: /usr/local/sbin/incidesec-postsuper
EOF
sudo chmod 0440 /etc/sudoers.d/incidesec-adaptador && sudo visudo -cf /etc/sudoers.d/incidesec-adaptador
sudo -u incidesec-adaptador sudo -n /usr/local/sbin/incidesec-postsuper liberar ALL; echo $?   # debe ser 65
```

5. Unidades systemd (plantilla; ajustar rutas):

| Unidad | Orden | Tipo |
|---|---|---|
| `incidesec-postfix.service` | `journalctl -fu postfix -o short-iso \| python3 /opt/incidesec/incidesec_adaptador.py postfix` [VERIFICAR la unidad de Postfix: `postfix@-`] | continuo |
| `incidesec-escuchar.service` | `python3 /opt/incidesec/incidesec_adaptador.py escuchar --puerto 8765` | continuo |
| `incidesec-enviar.timer` | `... incidesec_adaptador.py enviar` cada minuto, `EnvironmentFile=/etc/incidesec-adaptador.env` | temporizador |
| `incidesec-politicas.timer` | `... incidesec_adaptador.py politicas` cada minuto, mismo `EnvironmentFile` | temporizador |
| `incidesec-ordenes.timer` | `... incidesec_adaptador.py ordenes` cada minuto, mismo `EnvironmentFile` (usa `postqueue -j` y el envoltorio) | temporizador |

Todas con `User=incidesec-adaptador`, `ProtectSystem=strict`, `ReadWritePaths=/var/spool/incidesec-adaptador /var/lib/incidesec-adaptador` y `NoNewPrivileges=yes`, salvo la de políticas, que no puede llevar `NoNewPrivileges` porque usa `sudo` para la recarga.

6. Rspamd: `metadata_exporter` hacia `http://127.0.0.1:8765/` con `formatter = "json"` (ver `docs/integraciones/PROCEDIMIENTO_GATEWAY_SMTP_AZURE.md`), y el módulo de políticas:

```bash
sudo install -o root -g root -m 0644 incidesec_politicas.lua /etc/rspamd/lua.local.d/   # [VERIFICAR] que 4.3 cargue este directorio
sudo rspamadm configtest && sudo systemctl reload rspamd
```

El usuario de Rspamd (`_rspamd`) debe poder leer `/var/lib/incidesec-adaptador/politicas.json`: `sudo setfacl -m u:_rspamd:r` sobre el archivo y `x` sobre el directorio [VERIFICAR].

## 3. Pruebas locales previas (sin IncideSec)

| Id | Prueba | Resultado esperado |
|---|---|---|
| GW-01 | Reenviar las pruebas SMTP-02 y SMTP-03 con los servicios del adaptador en marcha | Archivos nuevos en `/var/spool/incidesec-adaptador/pendientes/` (FILTRADO de Rspamd y de Postfix) |
| GW-02 | Repetir SMTP-04 (HOLD por `header_checks` temporal) | Dos archivos del mismo `queue_id`: propuesta (`accionRspamd`, sin `accionSmtp`) y efectiva (`accionSmtp = RETENER`) |
| GW-03 | `sudo -u incidesec-adaptador sudo -n systemctl reload rspamd` | Código 0; `sudo -n systemctl restart rspamd` debe **fallar** |

## 4. Ingesta real hacia IncideSec

| Id | Prueba | Resultado esperado |
|---|---|---|
| GW-04 | `sudo systemctl start incidesec-enviar.service` | `{"registrados": N, ... "error": null}`; la cola `pendientes/` vacía |
| GW-05 | En IncideSec, Señales › filtro CORREO | Una señal por evento; para el mensaje de GW-02, **dos** señales (propuesta `DESCONOCIDA` y `RETENER`), ninguna `CONFLICTO_IDENTIDAD` en `rechazados/` (D-GW-04) |
| GW-06 | GTUBE (SMTP-03) | Señal `RECHAZAR` con motivo `milter-reject`, sin asunto ni cuerpo almacenados |
| GW-07 | Detener el backend, enviar 3 mensajes, volver a arrancarlo | Los eventos esperan en `pendientes/` y llegan al reanudar, sin duplicados |
| GW-08 | Verificar conexión del gateway (Integraciones › Fuentes) | Estado derivado coherente con los eventos recibidos |

## 5. Políticas reales desde la interfaz

| Id | Prueba | Resultado esperado |
|---|---|---|
| GW-09 | Crear la política «RETENER si símbolo GTUBE» y publicarla | Estado «Pendiente de confirmar por el gateway» |
| GW-10 | `systemctl start incidesec-politicas.service` | `politicas.json` con la política; `rspamadm configtest` y recarga correctas; en IncideSec, «Aplicada (confirmada)» y «en el gateway: versión 1» |
| GW-11 | Enviar GTUBE | Rspamd fija `quarantine` por la política (símbolo `INCIDESEC_POLITICA` con `codigo:1`); Postfix registra `milter-hold`; `postqueue -j` muestra `"queue_name": "hold"`. **[VERIFICAR]**: si Postfix no retiene, el punto «quarantine por milter» del Lua es falso y la acción RETENER no debe presentarse como validada |
| GW-12 | Romper a propósito el módulo (permiso de lectura retirado) y publicar otra versión | El adaptador informa FALLIDO, la política queda «Error en el gateway» y Rspamd conserva la versión anterior |
| GW-13 | Desactivar la política | Despliegue DESACTIVAR confirmado; GTUBE vuelve a rechazarse por la regla propia de Rspamd |

## 6. Retención y liberación desde la interfaz (H-13, V8) — prueba de extremo a extremo

Implementado y probado con dobles (`OrdenesCorreoIT`, adaptador). **NO VALIDADO** con Postfix real: estas pruebas lo validan. No cambiar `milter_default_action = tempfail` (solo gobierna el fallo del milter).

Comprobar primero que Rspamd cargó el módulo: `grep 'incidesec: .* politicas cargadas' /var/log/rspamd/rspamd.log` (la ruta del registro es la que usa el adaptador; `journalctl -u rspamd` NO se usa como fuente de verdad). Si no aparece, el directorio `lua.local.d` no se carga en esta versión: añadir `dofile("/etc/rspamd/lua.local.d/incidesec_politicas.lua")` en `/etc/rspamd/rspamd.local.lua`, `rspamadm configtest` y recargar. Procedimiento completo y reversible: `docs/integraciones/PRUEBA_MANUAL_LUA_HOLD_UBUNTU.md` (v2, SMTP-06A; NO EJECUTADO).

| Id | Paso | Resultado esperado (los tres hechos se anotan por separado) |
|---|---|---|
| GW-14 | En IncideSec, política «RETENER si símbolo GTUBE» (CORREO_POLITICAS_GESTIONAR) y publicarla (CORREO_POLITICAS_PUBLICAR) | «Pendiente de confirmar por el gateway» |
| GW-15 | `systemctl start incidesec-politicas.service` | IncideSec: «Aplicada (confirmada)», versión 1 en el gateway |
| GW-16 | Enviar GTUBE con Swaks desde localhost | **Propuesta Rspamd**: símbolo `INCIDESEC_POLITICA` `codigo:1` en el registro. **Política**: RETENER v1. **Acción efectiva**: Postfix registra `milter-hold`, `postqueue -j` muestra `"queue_name": "hold"`. Si Postfix no retiene, anotar FALLO: `quarantine` por milter no produce HOLD en esta configuración |
| GW-17 | `incidesec-enviar.service` | En Correo retenido aparece el mensaje con su cola |
| GW-18 | Usuario A (CORREO_LIBERAR_SOLICITAR) pide liberar; usuario B (CORREO_LIBERAR_APROBAR) aprueba; A no puede aprobar su propia solicitud | Orden «Aprobada (espera al gateway)» |
| GW-19 | `incidesec-ordenes.service` | Registro de Postfix `released from hold`; IncideSec «Ejecutada en Postfix» con resultado `LIBERADA`; **todavía no** «entrega confirmada» |
| GW-20 | Esperar la entrega y `incidesec-enviar.service` | Postfix `status=sent`; IncideSec «Entrega confirmada por el gateway» |
| GW-21 | Repetir la liberación | `409 YA_LIBERADO`; el adaptador no vuelve a llamar a `postsuper` (`ordenes-resueltas.json`) |

Fuera de IncideSec, la liberación manual sigue siendo `postsuper -H <cola>` de **un** identificador (SMTP-05); nunca `ALL`.

## 7. Preparar Cloudflare (sin crear el MX todavía)

No tocar los registros existentes de `mayecy.com` (web y otros servicios). Todo se crea bajo `incidesec.mayecy.com`.

| Orden | Registro | Valor | Proxy | Cuándo |
|---|---|---|---|---|
| 1 | `A mx1.incidesec.mayecy.com` | `57.156.57.102` | **DNS only** (nube gris; el proxy de Cloudflare no transporta SMTP) | Ahora |
| 2 | Registro PTR de `57.156.57.102` | `mx1.incidesec.mayecy.com` | — | En Azure (DNS name label / PTR), [VERIFICAR] si Azure for Students lo permite |
| 3 | `TXT incidesec.mayecy.com` (SPF) | `v=spf1 -all` mientras el gateway no envíe correo | — | Antes del MX |
| 4 | `TXT _dmarc.incidesec.mayecy.com` | `v=DMARC1; p=reject; rua=mailto:<buzón del estudiante>` | — | Antes del MX |
| 5 | `MX incidesec.mayecy.com` | `10 mx1.incidesec.mayecy.com` | — | **Solo** cuando se cumpla toda la lista del §8 |

Comprobación tras cada cambio: `dig +short A mx1.incidesec.mayecy.com`, `dig +short MX incidesec.mayecy.com`, `dig +short TXT _dmarc.incidesec.mayecy.com` y el asistente «Verificar conexión» de IncideSec.

## 8. Lista previa a crear el MX y abrir el puerto 25

Cada punto con evidencia (comando y salida, sin secretos):

1. `postconf myhostname` = `mx1.incidesec.mayecy.com` y el saludo SMTP lo anuncia.
2. A sin proxy resuelto (§7 paso 1) y PTR coherente o anotado como no disponible.
3. Certificado TLS para `mx1.incidesec.mayecy.com` (Let's Encrypt por DNS-01 en Cloudflare con un token limitado a la zona, o HTTP-01 abriendo 80 solo durante la emisión); `smtpd_tls_security_level = may`.
4. `inet_interfaces = all` **solo** después de los puntos 5 y 6; NSG de Azure con TCP 25 entrante y nada más nuevo.
5. Destinatarios válidos: `relay_domains = incidesec.mayecy.com` y `relay_recipient_maps` (o `local_recipient_maps`) con la lista cerrada; un destinatario inexistente debe recibir 550.
6. Relay cerrado: `smtpd_relay_restrictions = permit_mynetworks, reject_unauth_destination`, `mynetworks = 127.0.0.0/8 [::1]/128`; prueba desde fuera con `swaks --to alguien@gmail.com --server mx1...` → `554 5.7.1 Relay access denied`.
7. SPF/DKIM/DMARC: Rspamd los evalúa en recepción; validar con un correo externo real que las cabeceras `Authentication-Results` muestran resultados distintos de los de localhost.
8. Ruta de entrega definida: buzón local de laboratorio o relay autorizado. **Azure for Students bloquea TCP 25 saliente**: la entrega a Gmail o Microsoft 365 necesita un relay con autenticación por 587, si el proveedor lo permite. Sin ruta, el correo aceptado queda en la VM.
9. Adaptador en marcha (pasos 4 y 5 aprobados) y `rechazados/` vigilado.
10. Monitoreo mínimo: `postqueue -p` sin crecimiento anómalo, espacio en disco, `journalctl -u rspamd` sin errores.

## 9. Validar con correo externo

Solo después del §8: desde una cuenta propia del estudiante, enviar a una dirección de la lista cerrada. Comprobar recepción, `Authentication-Results`, señal en IncideSec, una política de prueba (GW-09 a GW-11) con tráfico real, y un rechazo de relay desde fuera. Anotar resultados reales en `docs/pruebas/<fecha>/`. Lo no ejecutado se registra como NO EJECUTADO.
