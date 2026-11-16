# Procedimiento: gateway SMTP de laboratorio en Azure (opción A)

Fecha: 2026-11-15. Estado: **PREPARADO, NO EJECUTADO.** Nada de este documento se aplicó: no se creó la VM, no se instaló software, no se tocó DNS ni Cloudflare y no se envió correo. Cada paso que cambia infraestructura lo ejecuta el estudiante, con autorización expresa.

Arquitectura y alternativas: `docs/arquitectura/DECISION_GATEWAY_SMTP_A_B_C.md` (opción A: Postfix + Rspamd + adaptador IncideSec). Código del adaptador: `gateway/`.

Lo marcado **[VERIFICAR]** es comportamiento esperado de Postfix o Rspamd que debe comprobarse con la versión instalada antes de afirmarlo.

## 1. Reglas

- VM nueva e independiente de la VM de Wazuh. No se entra a la VM de Wazuh.
- Ningún secreto en archivos versionados, capturas ni historial de consola.
- Solo el subdominio `incidesec.mayecy.com`. Los registros de `mayecy.com`, `www` y `admin` no se tocan.
- Solo correo sintético entre cuentas del laboratorio. Ningún destinatario externo.
- IncideSec no tiene SSH ni credenciales del gateway, y el gateway no ejecuta órdenes de IncideSec (D-GW-01 vigente; D-GW-02 sigue siendo propuesta).

## 2. Quién decide qué

| Mecanismo | Uso en este laboratorio | Motivo |
|---|---|---|
| Milter (Rspamd, `smtpd_milters`) | **Sí: decisión crítica** | Ve cabeceras y cuerpo y responde antes de que Postfix acepte el mensaje: entregar, rechazar (5xx), diferir (4xx) o retener (cola `hold`) |
| Restricciones de `smtpd` (`reject_unauth_destination`) | Sí | Anti open relay y control de destinatarios, antes de DATA |
| Servicio de políticas (`check_policy_service`) | No | Solo ve el sobre: no sirve para políticas de contenido |
| Filtro de contenido después de la cola | No | El mensaje ya fue aceptado: un rechazo tardío genera rebotes |
| Cola `hold` de Postfix | Sí | Retención real. Liberar (`postsuper -H`) o borrar (`postsuper -d`) lo hace el operador en el gateway |
| Adaptador IncideSec | Sí, **fuera** de la sesión SMTP | Informa lo ocurrido; nunca alarga ni bloquea la sesión |
| Nexo (IA) | Nunca en la sesión SMTP | Trabaja sobre eventos ya registrados |

Instalar Rspamd no da cuarentena ni liberación por sí solo: la retención depende de que una regla de Rspamd responda `quarantine` y de que Postfix la convierta en `HOLD` **[VERIFICAR]**; la liberación es una operación de Postfix.

## 3. Comportamiento ante fallos

| Situación | Resultado |
|---|---|
| IncideSec no responde | El correo sigue fluyendo. Los eventos esperan en `/var/spool/incidesec-adaptador/pendientes` y se reenvían con espera creciente (1 min a 60 min) |
| Rspamd no responde | `milter_default_action = tempfail`: Postfix responde 4xx y el remitente reintenta. Nunca se entrega sin inspección |
| El adaptador se detiene | El correo no se ve afectado. Al volver, `postfix` continúa desde el final del registro (se pierden los eventos de ese intervalo: limitación conocida) |
| Lote repetido | Misma clave de idempotencia: IncideSec no duplica |

## 4. Azure (manual, en el Portal)

1. Grupo de recursos nuevo y VM Ubuntu Server 24.04 LTS, tamaño pequeño (1 a 2 vCPU, 2 GB o más), IP pública estática, disco de 30 GB. Autenticación por clave SSH.
2. NSG de la VM, reglas de entrada:

   | Prioridad | Puerto | Origen | Motivo |
   |---|---|---|---|
   | 100 | 22/TCP | Solo la IP pública del estudiante | Administración |
   | 110 | 25/TCP | Internet | Recepción SMTP. **Abrir solo en el paso 9**, con autorización |
   | — | 143, 993, 587, 11332 a 11334, 8765 | Ninguna regla | IMAP solo por túnel SSH; Rspamd y el adaptador solo en loopback |

3. Azure for Students: el **puerto 25 saliente está bloqueado**; el entrante depende solo del NSG **[VERIFICAR]** con `nc -vz <ip-publica> 25` desde fuera. Consecuencia: el piloto entrega en local (Dovecot) y no reenvía a otros servidores. Un envío saliente futuro usaría un relay autenticado por 587.
4. Cortafuegos del sistema: `sudo ufw default deny incoming; sudo ufw allow from <ip-estudiante> to any port 22 proto tcp; sudo ufw enable`. El 25 se añade en el paso 9.

## 5. Instalación en la VM

```bash
sudo apt update && sudo apt install -y postfix rspamd redis-server dovecot-imapd dovecot-lmtpd swaks
```

En el asistente de Postfix: «Internet Site», nombre `gw.incidesec.mayecy.com`.

### 5.1 Postfix (`/etc/postfix/main.cf`, valores a fijar)

```ini
myhostname = gw.incidesec.mayecy.com
mydestination = localhost
virtual_mailbox_domains = incidesec.mayecy.com
virtual_transport = lmtp:unix:private/dovecot-lmtp
mynetworks = 127.0.0.0/8 [::1]/128
smtpd_relay_restrictions = permit_mynetworks, reject_unauth_destination
smtpd_recipient_restrictions = reject_unverified_recipient
smtpd_milters = inet:127.0.0.1:11332
non_smtpd_milters = $smtpd_milters
milter_protocol = 6
milter_default_action = tempfail
smtpd_tls_security_level = may
message_size_limit = 10485760
```

`reject_unauth_destination` es lo que impide el open relay: el gateway solo acepta correo para `incidesec.mayecy.com`. `reject_unverified_recipient` rechaza en la sesión los destinatarios que Dovecot no conoce **[VERIFICAR]**.

Las cadenas de prueba de Rspamd (GTUBE para rechazo y su variante para `add header`) se toman de la documentación de la versión instalada **[VERIFICAR]**.

### 5.2 Rspamd

`/etc/rspamd/local.d/worker-proxy.inc`:

```ini
milter = yes;
bind_socket = "127.0.0.1:11332";
upstream "local" { default = yes; self_scan = yes; }
```

`/etc/rspamd/local.d/actions.conf` (umbrales de laboratorio):

```ini
reject = 15;
add_header = 6;
greylist = null;
```

`/etc/rspamd/local.d/force_actions.conf` (retención del caso crítico de laboratorio) **[VERIFICAR]**:

```ini
rules {
  INCIDESEC_RETENER {
    action = "quarantine";
    expression = "DMARC_POLICY_REJECT & (R_SPF_FAIL | R_DKIM_REJECT)";
  }
}
```

`/etc/rspamd/local.d/metadata_exporter.conf` (envía metadatos al adaptador, solo loopback) **[VERIFICAR]**:

```ini
rules {
  INCIDESEC {
    backend = "http";
    url = "http://127.0.0.1:8765/";
    selector = "default";
    formatter = "json";
  }
}
```

### 5.3 Dovecot (solo laboratorio)

Dos buzones virtuales (`luis@incidesec.mayecy.com`, `eva@incidesec.mayecy.com`) con contraseñas generadas en la VM, LMTP en `private/dovecot-lmtp` e IMAP solo en loopback (se consulta por túnel SSH). Dovecot existe para comprobar la entrega real; **no** es un requisito de una empresa que ya usa Microsoft 365 o Google Workspace.

### 5.4 Adaptador IncideSec

```bash
sudo useradd --system --home /var/spool/incidesec-adaptador --shell /usr/sbin/nologin incidesec-adaptador
sudo usermod -aG adm incidesec-adaptador              # lectura de /var/log/mail.log
sudo install -d -o incidesec-adaptador -m 750 /var/spool/incidesec-adaptador
sudo install -D -m 755 gateway/adaptador/incidesec_adaptador.py /opt/incidesec-adaptador/incidesec_adaptador.py
sudo install -m 600 -o incidesec-adaptador /dev/null /etc/incidesec-adaptador.env
sudoedit /etc/incidesec-adaptador.env                 # INCIDESEC_URL=https://<host>/api/ingesta/correo  e  INCIDESEC_CLAVE_COLECTOR=<clave>
```

La clave se crea en IncideSec (Integraciones, fuente de tipo CORREO, generar clave) y se muestra una sola vez. Se escribe directamente en ese archivo, nunca en la línea de órdenes.

Unidades de systemd (`/etc/systemd/system/`), todas con `User=incidesec-adaptador`, `NoNewPrivileges=yes`, `ProtectSystem=strict` y `ReadWritePaths=/var/spool/incidesec-adaptador`:

| Unidad | `ExecStart` |
|---|---|
| `incidesec-adaptador-postfix.service` | `/bin/sh -c 'tail -F -n0 /var/log/mail.log \| /usr/bin/python3 /opt/incidesec-adaptador/incidesec_adaptador.py postfix'` |
| `incidesec-adaptador-rspamd.service` | `/usr/bin/python3 /opt/incidesec-adaptador/incidesec_adaptador.py escuchar` |
| `incidesec-adaptador-enviar.service` (`Type=oneshot`, `EnvironmentFile=/etc/incidesec-adaptador.env`) | `/usr/bin/python3 /opt/incidesec-adaptador/incidesec_adaptador.py enviar` |
| `incidesec-adaptador-enviar.timer` | `OnBootSec=1min`, `OnUnitActiveSec=1min` |

### 5.5 Conexión del gateway con IncideSec

El adaptador solo acepta `https://`. En el laboratorio IncideSec corre en el portátil; opciones:

- Tailscale en la VM del gateway y `tailscale serve` en el portátil (HTTPS con certificado válido hacia `localhost:8080`). Tailscale es una herramienta **de este laboratorio**, no un requisito del producto.
- El staging con Caddy (`deploy/staging/`), cuando exista.

La conexión siempre la inicia el gateway. IncideSec nunca abre conexiones hacia el gateway.

## 6. Pruebas de laboratorio (todas NO EJECUTADAS)

Se envían con `swaks` desde la propia VM (pruebas 1 a 8, sin abrir el puerto 25) y se comprueban en `/var/log/mail.log`, en el buzón y en IncideSec (Señales, tipo CORREO).

| N.º | Prueba | Cómo | Resultado esperado |
|---|---|---|---|
| 1 | SMTP local | `swaks --server 127.0.0.1 --to luis@incidesec.mayecy.com --from prueba@remitente.invalid` | 250; `postconf -n` muestra el milter; un destino ajeno al dominio recibe 554 (sin open relay) |
| 2 | Mensaje legítimo | Texto neutro | Entregado al buzón; eventos FILTRADO (propuesta `no action`) y ENTREGA `ENTREGADO` en IncideSec |
| 3 | Mensaje sospechoso | Cuerpo con la cadena GTUBE de marcado o puntuación entre 6 y 15 | Entregado con cabecera de aviso; evento con `accionRspamd = add header` |
| 4 | Mensaje crítico retenido | Mensaje que cumpla `INCIDESEC_RETENER` | 250 al remitente, mensaje en `postqueue -p` con `!`, **no** llega al buzón; evento FILTRADO `RETENER` sin estado de entrega |
| 5 | Liberación autorizada | `sudo postsuper -H <id>` por el operador | El mensaje llega al buzón; evento ENTREGA `ENTREGADO` con el mismo identificador de cola |
| 6 | Rechazo | Cadena GTUBE completa | 5xx en la sesión; evento FILTRADO `RECHAZAR`; nada en el buzón |
| 7 | Diferimiento | `sudo systemctl stop rspamd` y enviar | 4xx (`tempfail`); al reiniciar Rspamd el reenvío se acepta |
| 8 | Deduplicación | Reenviar a mano el mismo lote (`enviar` dos veces tras restaurar los archivos) | IncideSec informa duplicados, sin señales nuevas |
| 9 | Reintento de eventos | Clave del colector inválida en el archivo de entorno, enviar correo, restaurar la clave | La cola crece, `enviar` informa `HTTP_401`; al restaurar se vacía y los eventos aparecen |
| 10 | Sin conectividad con IncideSec | Detener IncideSec o cortar la red, enviar correo | El correo se entrega igual; los eventos esperan en la cola y llegan al volver la conexión |

Las pruebas 8 a 10 ya tienen equivalente automático sintético (`gateway/adaptador/test_adaptador.py`); aquí se repiten con el sistema real.

En las pruebas 4 y 6 hay que revisar además `/var/spool/incidesec-adaptador/rechazados/`: si aparece `CONFLICTO_IDENTIDAD`, la acción efectiva (retención o rechazo) no se registró en IncideSec. Es el límite abierto descrito en `gateway/README.md` y debe resolverse antes de dar la integración por validada.

## 7. Liberación y eliminación de retenidos

En este piloto las hace el operador en el gateway (`postqueue -p`, `postsuper -H`, `postsuper -d`) y quedan registradas en IncideSec como eventos de entrega. La orden desde IncideSec (permiso propuesto `CORREO_LIBERAR`, adaptador en modo consulta, confirmación del resultado) depende de aprobar **D-GW-02** y de decidir dónde se guardan las órdenes. Hasta entonces IncideSec no muestra un botón de liberar.

## 8. Recepción desde Internet (último paso, con autorización)

9. Abrir 25/TCP en el NSG y en `ufw`. Crear en Cloudflare **solo**: registro `A` `gw.incidesec.mayecy.com` hacia la IP de la VM (sin proxy, «DNS only») y registro `MX` de `incidesec.mayecy.com` hacia `gw.incidesec.mayecy.com`. No se modifica ningún otro registro.
10. Comprobar desde fuera: `swaks --to luis@incidesec.mayecy.com --server gw.incidesec.mayecy.com` y un intento de relay hacia otro dominio (debe dar 554).
11. Al terminar el piloto: cerrar el 25 y retirar el MX.

## 9. Laboratorio frente a una MYPE o PYME

| Herramienta | ¿Es necesaria? | Motivo | Laboratorio IncideSec | Implementación MYPE/PYME |
|---|---|---|---|---|
| IncideSec | Obligatoria | Es el producto: registro, riesgo, correlación y seguimiento | Portátil del estudiante (`Incidesec_test`) | Servidor propio, VPS o nube, con PostgreSQL |
| Postfix | Obligatoria solo para la integración de correo | Recepción, colas, retención y entrega | VM de Azure | En el gateway de la empresa, delante de su servidor o proveedor de correo |
| Rspamd | Obligatoria solo para la integración de correo | Inspección, SPF/DKIM/DMARC y puntuación | Misma VM | Mismo gateway |
| Adaptador IncideSec | Obligatoria solo para la integración de correo | Informa los eventos a IncideSec | Misma VM | Mismo gateway |
| Ubuntu | Opcional | Sistema del gateway; sirve cualquier Linux con Postfix y Rspamd | Ubuntu 24.04 | La distribución que la empresa administre |
| Dovecot | Opcional | Buzón para comprobar la entrega | Sí, buzones de prueba | No, si ya usa Microsoft 365, Google Workspace u otro servidor de buzones |
| VPS o VM en la nube | Opcional | Dar IP pública al gateway | Azure for Students | VPS, nube o servidor físico propio |
| Cloudflare | Opcional | DNS del dominio | Solo los registros del subdominio | El proveedor de DNS que ya tenga |
| Wazuh | Opcional | Fuente de señales de equipos; independiente del correo | VM de Azure aparte | Propio, compartido o ninguno |
| Nginx y Tailscale | Propias del laboratorio | Acceso privado a servicios del laboratorio | Sí | No son requisitos del producto |

Azure y un VPS de pago no son requisitos de IncideSec.
