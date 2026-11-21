# Nivel 2: servidor de buzones independiente y destinos SMTP empresariales

Fecha: 2026-11-16. Estado: **DISEÑO Y PLAN, NO EJECUTADO.** No se instaló nada, no se tocó Azure, DNS, Cloudflare ni PostgreSQL, no se desplegó el adaptador y no se hizo ninguna operación privilegiada. Nada de lo que sigue está validado. Lo marcado **[VERIFICAR]** es comportamiento esperado que debe comprobarse en la VM.

Prioridad que no cambia: cerrar SMTP-06 (Nivel 1: Lua actual en Azure, caso negativo, restauración) y después validar el adaptador real. El Nivel 2 empieza solo cuando eso esté registrado. Opción A del gateway intacta: Postfix + Rspamd + Lua + adaptador + Spring Boot + React.

## 1. Qué existe hoy (auditoría del repositorio)

| Capacidad | Hay | Evidencia | Falta |
|---|---|---|---|
| Dominio de una organización | Un solo campo `organizaciones.dominio` (único entre organizaciones vigentes) | `docs/sql/…47_Tablas_DESDE_CERO.sql` líneas 62-70; `PlataformaService.crearOrganizacion` (valida formato, 409 si duplicado) | Más de un dominio por organización; la tabla no lo permite |
| Verificar el dominio (TXT) | Tabla `verificaciones_dominio` (estados PENDIENTE/VERIFICADO/VENCIDO/REVOCADO, huella del token) | SQL línea 1509 | **Ningún código del backend ni del frontend la usa** (búsqueda sin resultados en `backend/src/main` y `frontend/src`): no hay emisión del token, comprobación DNS ni pantalla |
| Fuente SMTP asociada a organización | Sí: una fuente `CORREO` por organización, con clave por ámbito (INGESTA, POLITICAS, ORDENES) | `credenciales_fuente.ambito` (V8), D-GW-07 | Un gateway = una fuente = una organización. La organización de un evento sale de la clave del colector, no del dominio del destinatario |
| Rutas o destinos SMTP | **No existe** ninguna tabla, campo ni pantalla de destino/ruta/relay | Búsqueda de `transport_maps`, `relayhost`, `relay` en Java/TS/Py: solo menciones de documentación y `estado_relay` | Todo: en IncideSec no se configura adónde se entrega el correo |
| Políticas por dominio y destinatario | Sí: condiciones `dominiosDestino`, `remitentes`, SPF/DKIM/DMARC, símbolos, adjuntos | `PoliticaCorreoValidador`, `PoliticasCorreoDialog.tsx` | **No se obliga a que `dominiosDestino` pertenezca a la organización** y una política sin `dominiosDestino` (solo remitentes o puntuación) se aplica a todo el correo que atraviesa el gateway |
| Retención, liberación, entrega | Sí: órdenes RETENER/LIBERAR con cuatro ojos, `estado_relay` (`ENTREGADO`, `PENDIENTE`, `FALLIDO`) por la línea `relay=…, status=…` de Postfix | `OrdenCorreoService`, adaptador (`_ENTREGA`, `_RELAY`) | `status=sent` con `relay=10.x:25` prueba que el **destino aceptó**, no que haya llegado al buzón (eso lo ve el servidor de buzones) |
| Adaptador y Postfix | Sí: `enviar`, `postfix`, `escuchar`, `politicas`, `ordenes`; lee el registro de Postfix, no toca su configuración | `gateway/adaptador/` | Nada que configure `transport_maps` ni TLS saliente; es administración del gateway |
| UI de integraciones | Fuentes y políticas de correo, correo retenido (cancelar); sin destinos ni dominios | `features/fuentes`, `features/correo` | Pantalla de destinos y de verificación de dominio |
| Aislamiento y auditoría | Organización efectiva siempre de la sesión; 404 entre organizaciones; auditoría de órdenes | Pruebas de integración de H-13 | Aislamiento **dentro de un gateway compartido** por dos organizaciones: no existe |

Conclusión de la auditoría: la parte de **tránsito y control** (retener, liberar, políticas, evidencias) existe; la parte de **destinos y dominios** no existe en IncideSec. Para el laboratorio de Nivel 2 se puede cerrar sin tocar código (§8, opción 1).

## 2. Arquitectura del laboratorio Nivel 2

```
 remitente sintetico (swaks)
        |  SMTP (loopback en Nivel 1; 25 publico solo cuando se decida)
        v
 +--------------------- VM GATEWAY (mx1 / vm-incidesec-smtp) ---------------------+
 |  Postfix: relay_domains + transport_maps -> smtp:[IP_PRIVADA_BUZONES]:25       |
 |     |  Milter 127.0.0.1:11332                                                  |
 |     v                                                                          |
 |  Rspamd + Lua INCIDESEC_POLITICA  -- RETENER -> quarantine -> cola hold        |
 |  Adaptador Python --(HTTPS)--> IncideSec (Spring Boot) <-- React               |
 +------------------------------------------|------------------------------------+
                                            | SMTP privado, red privada de Azure,
                                            | STARTTLS con huella fijada, solo desde la IP del gateway
                                            v
 +--------------------- VM BUZONES (separada) --------------------------------+
 |  Postfix receptor (mydestination = dominio del laboratorio, sin relay)      |
 |     | LMTP (socket)                                                         |
 |     v                                                                       |
 |  Dovecot: buzones virtuales (Maildir) --> IMAP (solo red privada/tunel SSH) |
 |  Roundcube (opcional) detras de HTTPS, solo por tunel SSH en el laboratorio |
 +-----------------------------------------------------------------------------+
```

Flujo de un correo retenido y liberado: llega al gateway → Rspamd/Lua → `quarantine` → Postfix `hold` (nada sale hacia buzones) → orden de liberación autorizada por otra persona → `postsuper -H` → cola activa → `smtp` hacia la VM de buzones → `status=sent` (el destino aceptó) → el adaptador informa `ENTREGADO` → comprobación en Dovecot/IMAP de que el mensaje existe. Un correo no retenido sigue el mismo camino sin el `hold`.

### 2.1 Por qué una VM separada

- Aislamiento: un fallo o compromiso del servicio de buzones no da acceso al Rspamd, al adaptador ni a las credenciales del gateway; el gateway no guarda correo de usuarios.
- Es la forma real de despliegue (el gateway delante de un destino que no controla): prueba el `relay=…` verdadero, TLS, reintentos y destino caído, cosas que el buzón local de `azureuser` no puede probar.
- Cuesta una VM más y una red privada que configurar.

### 2.2 Recursos mínimos (estimaciones de laboratorio, NO medidas; verificar con `free -m` en la VM)

| Componente | Memoria aproximada en reposo | Observación |
|---|---|---|
| Postfix + Dovecot (pocos buzones) | 150 a 300 MB | Cabe en 1 GB con swap pequeño |
| Roundcube (PHP + nginx/apache + SQLite) | +250 a 400 MB | Recomendable 2 GB |
| Disco | 8 a 16 GB suficientes (Maildir de prueba) | El SO de la VM ya ocupa la mayor parte |

VM propuesta: serie B de uso general, **1 vCPU y 1 GB** sin Roundcube; **2 GB** con él. La región y la disponibilidad por tamaño dependen de la suscripción Azure for Students **[VERIFICAR en el portal]**. El costo se calcula en la calculadora de precios de Azure y contra el crédito disponible; no se afirma una cifra aquí. Apagar la VM (desasignarla) cuando no se use corta el cómputo; el disco sigue costando.

### 2.3 Alternativas

| Opción | Ventaja | Límite |
|---|---|---|
| **A. VM Azure separada (recomendada)** | Prueba red, TLS y destino caído como en producción | Una VM más; consume crédito |
| B. Dovecot en la misma VM del gateway (lo que describía `PROCEDIMIENTO_GATEWAY_SMTP_AZURE.md`) | Cero costo extra | No prueba el salto de red, el TLS saliente ni el aislamiento; el destino y el gateway comparten fallos |
| C. Todo local (dos VM Ubuntu en Hyper-V/VirtualBox en Windows) | Gratis, repetible, sin Azure | El gateway real en Azure no lo alcanza; solo valida el diseño, no la VM real. Solo para pruebas de destino caído, TLS inválido y bucles, que son destructivas |
| D. Receptor SMTP controlado (solo recibe y registra) | Mínimo | No prueba buzones ni IMAP |

Recomendación: **A** para la demostración y **C** para las pruebas de fallo agresivas (TLS inválido, bucle, destino caído) sin gastar crédito ni arriesgar la VM real.

## 3. Soporte de proveedores (diseño, no implementado)

La entrega se define por **dominio → siguiente salto**. En Postfix es una línea de `transport_maps` por dominio autorizado; **nunca** se resuelve el MX público de ese dominio, porque apuntaría al propio gateway (bucle). El siguiente salto va entre corchetes (`[host]`), que desactiva la búsqueda MX.

| Destino | Siguiente salto | TLS y control de origen | Restricciones y riesgos |
|---|---|---|---|
| **Servidor SMTP propio** (VM de buzones) | `smtp:[IP_PRIVADA]:25` | STARTTLS con certificado propio: nivel `fingerprint` (huella del certificado) en el laboratorio; `verify` con CA en producción. El receptor acepta solo la IP del gateway (`mynetworks`/firewall) | Es el único destino ensayable sin terceros |
| **Microsoft 365 / Exchange Online** | `smtp:[<dominio-con-guiones>.mail.protection.outlook.com]:25` (el nombre exacto lo da el inquilino) | TLS verificado (`verify`, certificado público). Exchange exige un **conector de entrada** que identifique al gateway por IP o certificado; sin él rechaza o trata como spam | Requiere puerto 25 saliente hacia Internet: **Azure for Students lo bloquea** (documentado en `PROCEDIMIENTO_GATEWAY_SMTP_AZURE.md`, **[VERIFICAR]** con `nc -vz`). Hay que impedir el bypass: el MX del cliente debe apuntar al gateway y el inquilino debe aceptar solo la IP del gateway |
| **Google Workspace / Gmail** | `smtp:[aspmx.l.google.com]:25` o el host que indique la consola del cliente | TLS verificado. En la consola de Google se configura «puerta de enlace de correo entrante» con la IP del gateway y se restringe lo demás | Mismo bloqueo del 25 saliente; Google puede diferir o marcar como spam si faltan SPF/PTR del gateway |

Ninguno de los dos proveedores externos se declara soportado. **No hay ensayo real**; mientras no exista, el estado es «diseñado».

Controles comunes en el gateway:

- `reject_unauth_destination` conservado; `relay_domains` contiene **solo** los dominios verificados de las organizaciones; el resto se rechaza con 554 (anti open relay).
- Verificación de destinatarios antes de DATA: `relay_recipient_maps` (lista conocida del cliente) o `reject_unverified_recipient` hacia el destino **[VERIFICAR]**. Sin esto, el gateway acepta correo para buzones inexistentes y luego genera rebotes (backscatter).
- Cuenta/autenticación hacia el destino: ninguna en la VM propia; en proveedores, por IP/conector (no se guardan contraseñas de buzones en el gateway).
- Prevención de bucles: `[host]` sin MX; el destino con `mydestination` propio y **sin** relé hacia el gateway; `hopcount_limit` por defecto de Postfix (50) como último freno.
- Multiorganización: ver §7 (riesgo real de este nivel).

## 4. Mayecy como organización de laboratorio (sin tocar DNS ni la web)

Datos dados: dominio `mayecy.com` (web en Cloudflare Pages, sin MX), subdominio reservado `incidesec.mayecy.com`, host previsto del gateway `mx1.incidesec.mayecy.com`.

Discrepancia a resolver: `PROCEDIMIENTO_GATEWAY_SMTP_AZURE.md` nombra al gateway `gw.incidesec.mayecy.com`. Usar **un solo nombre**; propongo `mx1.incidesec.mayecy.com` (el que se indica ahora) y actualizar ese documento cuando se confirme. **Decisión pendiente.**

Dar de alta la organización (sin código nuevo, por la interfaz de plataforma que ya existe):

1. Crear la organización «Mayecy (laboratorio)» con `dominio = incidesec.mayecy.com`. **Decisión pendiente:** si el campo único debe ser `mayecy.com` o el subdominio de correo; el modelo guarda un solo dominio. Para el laboratorio recomiendo el subdominio de correo, porque es el que se verifica y al que llega el correo.
2. Crear la fuente `CORREO` de la organización y sus tres claves (INGESTA, POLITICAS, ORDENES) en la plataforma (los valores se muestran una vez; guardarlos solo como variables de sesión o en el archivo de credenciales del adaptador, nunca en Git).
3. **Verificación del dominio.** Hoy no existe el flujo (tabla sin uso). Para el laboratorio: verificación **manual documentada**: el estudiante crea en Cloudflare **un solo registro TXT nuevo** `_incidesec.incidesec.mayecy.com` con un valor aleatorio generado por él, comprueba con `dig TXT _incidesec.incidesec.mayecy.com +short` y anota la evidencia. No modifica ningún CNAME de la web ni ningún registro de `mayecy.com`, `www` o `admin`. Un TXT nuevo en un nombre nuevo no afecta a la web. Cuando se construya el flujo, usará `verificaciones_dominio` (ya existe).
4. Registrar el destino de buzones: en el laboratorio, **fuera de IncideSec** (archivo de transporte del gateway, §6). Registrar el hecho en la documentación del laboratorio.
5. **Publicar el MX no forma parte de este nivel** y se decide aparte, con aprobación, después de la prueba de relay con tráfico interno. Hasta entonces, las pruebas son internas (`swaks` desde el gateway), sin Internet.

## 5. Inventario de herramientas

| Herramienta | Dónde | Para qué | Alternativa descartada |
|---|---|---|---|
| Postfix (3.8.6 ya presente) | Gateway y buzones | MTA; en buzones, receptor final | — |
| Rspamd 4.3.0 + Lua | Gateway | Análisis y política | — |
| Dovecot | Buzones | Almacenamiento Maildir, LMTP, IMAP | mailcow: pila Docker con 6 o más contenedores y varios GB de RAM; no se justifica para un laboratorio de pocos buzones |
| Roundcube (opcional) | Buzones | Webmail para la demostración | Solo IMAP con `swaks`/cliente si falta RAM |
| `swaks` | Gateway | Enviar correos de prueba | — |
| `openssl s_client -starttls smtp`, `nc` | Gateway/buzones | Probar TLS y puerto | — |
| `postqueue`, `postcat`, `postsuper` | Gateway | Cola y retención (con ID verificado) | — |
| `doveadm`, `journalctl` | Buzones | Ver buzones y entrega | — |
| NSG de Azure y `ufw` | Ambas | Solo la IP privada del gateway al 25 de buzones | — |

## 6. Plan de instalación para el estudiante (NO ejecutado; cada paso lo hace el estudiante, con aprobación)

Condición previa: Nivel 1 cerrado (Lua actual validado, caso negativo y estado final registrados).

**Fase 0 · decisiones y respaldo (sin cambios).** Confirmar nombre del host (`mx1`), dominio de la organización, tamaño de VM y región. Respaldar la configuración del gateway: `sudo cp -a /etc/postfix /root/postfix-antes-nivel2-$(date +%F)` y `sudo postconf -n | sudo tee /root/postconf-antes-nivel2.txt`.

**Fase 1 · VM de buzones (Azure).** Crear la VM Ubuntu Server 24.04 en la **misma red virtual** que el gateway, **sin IP pública** si es posible (acceso por el gateway como salto SSH o por Azure Bastion si el crédito lo permite; si no, IP pública con NSG que solo permita SSH desde la IP del estudiante). NSG: entrada 25/TCP solo desde la IP privada del gateway; 143/993 solo desde la IP privada del gateway y del estudiante por túnel. **[VERIFICAR]** `nc -vz <ip-privada-buzones> 25` desde el gateway (el tráfico interno de la red virtual no debe estar afectado por el bloqueo del 25 saliente a Internet).

**Fase 2 · Postfix + Dovecot en buzones.**
- `sudo apt update && sudo apt install -y postfix dovecot-imapd dovecot-lmtpd` (Postfix «Internet Site», `myhostname = buzones.incidesec.mayecy.com`, nombre interno solo en `/etc/hosts` o DNS privado; **no** se publica en DNS).
- Postfix: `mydestination = localhost`, `virtual_mailbox_domains = incidesec.mayecy.com`, `virtual_transport = lmtp:unix:private/dovecot-lmtp`, `inet_interfaces = <ip-privada>, 127.0.0.1`, `mynetworks = 127.0.0.0/8` y `smtpd_relay_restrictions = permit_mynetworks, reject_unauth_destination`, `smtpd_client_restrictions = check_client_access hash:/etc/postfix/solo_gateway, reject` (solo la IP del gateway), `smtpd_tls_security_level = may`, certificado autofirmado generado en la VM. **No se envía correo hacia fuera desde esta VM** (`relayhost` vacío y sin 25 saliente permitido en el NSG).
- Dovecot: buzones virtuales `luis@…` y `eva@…` en Maildir, contraseñas generadas en la VM (nunca en Git), IMAP solo con TLS y accesible solo por la red privada o por túnel.
- Huella del certificado para el gateway: `openssl x509 -in /etc/ssl/certs/<cert>.pem -noout -fingerprint -sha256`.

**Fase 3 · el gateway entrega a buzones (cambia Postfix: solo después de aprobación).**

```
# /etc/postfix/main.cf  (anadir; respaldo hecho en la Fase 0)
relay_domains = incidesec.mayecy.com
transport_maps = hash:/etc/postfix/transport
relay_recipient_maps = hash:/etc/postfix/relay_recipients
smtp_tls_security_level = may
smtp_tls_policy_maps = hash:/etc/postfix/tls_policy
smtp_tls_fingerprint_digest = sha256

# /etc/postfix/transport
incidesec.mayecy.com   smtp:[IP_PRIVADA_BUZONES]:25

# /etc/postfix/relay_recipients
luis@incidesec.mayecy.com   OK
eva@incidesec.mayecy.com    OK

# /etc/postfix/tls_policy
[IP_PRIVADA_BUZONES]:25   fingerprint   match=HUELLA_SHA256_DEL_CERTIFICADO
```

Después: `sudo postmap /etc/postfix/transport /etc/postfix/relay_recipients /etc/postfix/tls_policy`, `sudo postfix check`, `sudo systemctl reload postfix`. No se toca `inet_interfaces` (sigue loopback), `smtpd_milters` ni `milter_default_action`. El correo del buzón local de `azureuser` sigue entregándose igual (`mydestination = localhost`).

**Fase 4 · IMAP/Webmail.** Comprobar el buzón: `doveadm mailbox status -u luis@incidesec.mayecy.com messages INBOX` o un cliente IMAP por túnel SSH. Roundcube, si se instala: solo detrás de HTTPS y accesible por túnel SSH, nunca abierto a Internet en este laboratorio.

**Fase 5 · pruebas** (§8). **Fase 6 · rollback** (§9).

## 7. Riesgos y decisiones pendientes

1. **Gateway compartido por dos organizaciones: NO soportado hoy.** Una política de una organización con solo `remitentes` o `puntuacionMinima` se aplica a todo el correo del gateway, incluido el de otra organización; el adaptador usa una sola clave de colector. Para el laboratorio: **un gateway por organización** o, si se quieren dos organizaciones en el mismo gateway, exigir que toda política lleve `dominiosDestino` incluido en los dominios verificados de su organización y que el adaptador atribuya los eventos por dominio del destinatario (cambio de backend y de adaptador; **decisión de Opus/proyecto**, no se implementó).
2. **Un solo dominio por organización** en el modelo actual; varias empresas con varios dominios requieren cambiar el esquema (V9, con aprobación; no se hace aquí).
3. **Sin entidad «destino»** en IncideSec: las rutas viven en archivos de Postfix administrados a mano. Si se quiere administrar desde IncideSec habrá que decidir si IncideSec publica rutas como hoy publica políticas (mismo patrón de tirar, validar y confirmar) y qué se valida (solo hosts de una lista aprobada, nunca el MX público).
4. **Bloqueo del 25 saliente de Azure for Students**: impide ensayar Microsoft 365 y Google reales desde esa VM. Alternativas: suscripción sin ese bloqueo, o un relé autenticado por 587 **[VERIFICAR cada proveedor]**, que cambia el diseño.
5. `status=sent` prueba que el destino aceptó, no que el correo llegó al buzón (§1).
6. TLS: huella fijada es válida para el laboratorio; en producción debe ser certificado verificable con CA. Rotar el certificado de buzones obliga a actualizar la huella en el gateway.
7. Hostname del gateway sin decidir (`mx1` o `gw`).
8. Publicar el MX es una decisión aparte con riesgo (puerto 25 entrante, spam real) y no forma parte de este nivel.
9. Todo lo de §3 sobre proveedores es diseño sin ensayo.

## 8. Plan de pruebas (en el laboratorio, correo sintético; ninguna prueba es de producción)

Cada prueba se ejecuta con el estudiante, anotando salida y ID de cola. Estado inicial de todas: **NO EJECUTADA**. Los envíos son con `swaks --server 127.0.0.1:25 --from <remitente>@lab.invalid --to <destino> --header "Subject: NIVEL2-<caso>-<hora>"`.

| # | Escenario | Preparación | Esperado | Dónde se comprueba |
|---|---|---|---|---|
| N2-01 | Entrega correcta | Fases 1 a 3 hechas, sin política | 250 en el gateway; `relay=<ip>…status=sent`; el mensaje está en el buzón de Dovecot | Registro Postfix gateway; `doveadm` |
| N2-02 | Retenido y no entregado | Política RETENER activa con remitente de prueba | `milter-hold`, cola `hold`, **ausente** del buzón; no hay conexión del gateway al destino para ese ID | `postqueue -j`, `doveadm` |
| N2-03 | Liberación | Orden de liberación aprobada (o `postsuper -H` con ID verificado en el laboratorio) | Sale de `hold`, `status=sent`, llega al buzón | Ídem |
| N2-04 | Destinatario inexistente | `--to nadie@incidesec.mayecy.com` | Rechazo 550 en la sesión (no se acepta y rebota) | `swaks` |
| N2-05 | Gateway sin conexión al destino | Parar Postfix en buzones (o regla del NSG de prueba) | `status=deferred` (4xx), el correo permanece en la cola activa; el adaptador informa `PENDIENTE` | Cola y registro |
| N2-06 | Reintento SMTP | Restablecer el destino de N2-05 | Se entrega solo en el siguiente reintento (se puede acelerar con `postqueue -f` sobre el ID) | Cola |
| N2-07 | Bucle | **Solo en laboratorio local (C)**: destino que apunta de vuelta al gateway | Postfix detecta `mail forwarding loop` o `hopcount_limit`; no se entrega en ciclo | Registro |
| N2-08 | Certificado TLS inválido | Cambiar la huella en `tls_policy` por una falsa | `status=deferred`, mensaje de fallo de verificación; no se entrega en claro | Registro |
| N2-09 | Varios destinatarios | `--to luis@…,eva@…,nadie@…` | Los válidos se aceptan; el inexistente se rechaza en el sobre; con RETENER, **el mensaje completo** queda retenido (la acción es por mensaje) | Cola |
| N2-10 | Dos organizaciones | Segunda organización de prueba con otro dominio | Cada una ve solo sus señales (404 entre organizaciones); **y** una política con solo `remitentes` de la organización A afecta al correo de B (riesgo §7.1): registrar como hallazgo | API/IU y Lua |
| N2-11 | Destino no autorizado | `--to x@otro-dominio.invalid` | 554 `Relay access denied` | `swaks` |
| N2-12 | Caída del backend IncideSec | Cortar la salida HTTPS del adaptador (apagar el backend local) | El correo sigue su curso con las políticas ya instaladas; el adaptador conserva sus eventos en cola y los reenvía al volver; no se pierden | Spool del adaptador |
| N2-13 | Proveedores reales (Microsoft 365, Google) | Solo si se obtiene un entorno sin el bloqueo del 25 saliente y un inquilino de prueba | **Sin ensayo no hay soporte** | — |

## 9. Rollback

- Postfix del gateway: `sudo cp -a /root/postfix-antes-nivel2-<fecha>/. /etc/postfix/ && sudo postfix check && sudo systemctl reload postfix`; comprobar `postconf -n` contra `/root/postconf-antes-nivel2.txt`.
- Quitar las rutas sin restaurar todo: borrar `relay_domains`, `transport_maps`, `relay_recipient_maps` y `smtp_tls_policy_maps` de `main.cf` y recargar.
- La cola: los mensajes en `hold` o `deferred` se resuelven uno a uno, con el ID verificado (`postqueue -j | grep -F "\"$ID\""`, `postcat -q "$ID"`) antes de `postsuper -H` o `-d`. Nunca `postsuper -d ALL`.
- Buzones: apagar o desasignar la VM; no contiene datos reales.
- DNS: este nivel no cambia DNS salvo el TXT manual de verificación (§4.3), que se borra en Cloudflare si se revierte.

## 10. Reutilizable y faltante real

Reutilizable sin cambios: Postfix + Rspamd + Lua (retención), adaptador (`postfix` ya interpreta `relay=…, status=…`), órdenes y cuatro ojos, políticas, `estado_relay`, auditoría, aislamiento por organización en IncideSec, `verificaciones_dominio` (tabla lista).

Faltante real (ninguno se hace en esta tarea):
1. Entidad y pantalla de destinos/rutas (o decisión de dejarlos fuera de IncideSec).
2. Flujo de verificación de dominio (emitir token, comprobar TXT, estados) sobre la tabla existente.
3. Varios dominios por organización (cambio de esquema).
4. Obligar `dominiosDestino` ⊂ dominios verificados de la organización y atribución por dominio del destinatario para gateways compartidos.
5. Adaptador multiorganización o un adaptador por organización.
6. Confirmación de llegada al buzón (hoy `ENTREGADO` = aceptado por el destino).
7. Pruebas reales con Microsoft 365 y Google Workspace.

## 11. Orden recomendado

1. Cerrar SMTP-06 (Nivel 1) y validar el adaptador real.
2. Decidir nombre del host, dominio de la organización de laboratorio y tamaño de VM.
3. Fases 1 a 3 en laboratorio (opción A), con N2-01 a N2-06 y N2-08 a N2-12.
4. N2-07 (bucle) en laboratorio local.
5. Decidir los faltantes 1, 2 y 4 antes de cualquier segunda organización.
