# 18 — Estrategia de despliegue dual: laptop Ubuntu y Azure

> **ESTADO: PROPUESTA — NO IMPLEMENTADO** (2026-11-24).
>
> - Nada de este documento se ejecutó.
> - No se tocaron Azure, la VM, el NSG, DNS, Cloudflare ni el MX.
> - No se instaló software, no se creó ninguna cuenta y no se envió correo.
> - Cada paso que cambie infraestructura requiere la autorización expresa del estudiante.
> - Las cifras de costos y las configuraciones de Azure marcadas **POR VERIFICAR** no se conocen todavía.
>
> Documentos relacionados (no se repiten aquí):
> - Requisitos y niveles N1 a N4: `01_REQUISITOS_Y_ALCANCE.md`.
> - Alternativas de lenguaje, cola y buzones: `02_ALTERNATIVAS_ARQUITECTONICAS.md` y `07_PROPUESTA_DECISIONES_DP_SMTP.md` (DP-SMTP-04 y DP-SMTP-06).
> - Normas y controles: `04_PROTOCOLOS_Y_SEGURIDAD.md`.
> - Estado real de F1: `10_IMPLEMENTACION_F1.md`.
> - Gateway histórico de Azure: `../14_GATEWAY_SMTP_LINUX/`.
> - Plan pedagógico F0–F9 vigente (v2.0, ChatGPT): `../../ARQUITECTURA/INCIDESEC_PLAN_MAESTRO_SMTP_PROPIO_UBUNTU_F0_F9_2026-11-21_v2.md`. La v1 (2026-11-20) queda sin versionar en `Ubuntu/`.

## 1. Objetivo de cada laboratorio

| | Escenario A — laptop Ubuntu | Escenario B — Azure |
|---|---|---|
| Para qué | Desarrollar, probar y demostrar el servidor propio de forma reproducible | Recibir correo **auténtico** de Internet (por ejemplo, desde Gmail) en un dominio real |
| Qué demuestra | El protocolo, la máquina de estados, los límites, la cola, las políticas, la integración con IncideSec y la trazabilidad | Lo anterior **más** la resolución MX pública, la conexión desde un MTA real y la verificación de autenticación de origen (SPF, DKIM, DMARC) |
| Qué NO demuestra | Entregabilidad pública ni autenticación de origen real | Producción: no hay alta disponibilidad, monitorización ni soporte |
| Equipo | HP Victus, Ubuntu Desktop 24.04.5, hostname `victus` | VM `vm-incidesec-smtp`, Ubuntu 24.04.5 (dato de `ESTADO_ACTUAL.md` §0.S5) |
| Red | `127.0.0.1` (F1 a F8); la LAN solo por túnel SSH | IP pública de la VM; puerto 25 abierto solo tras aprobación |
| Software actual | Servidor propio F1 (por validar en Ubuntu) | Postfix 3.8.6 y Rspamd 4.3.0, **histórico, se conserva** |
| Nivel (`01`) | N1 y N2 | N3 opcional (F9) |

## 2. Qué demuestra cada tipo de mensaje

Estos ocho casos **no** son equivalentes. La tabla sirve para no presentar uno como si fuera otro ante el panel.

| # | Caso | Quién abre la conexión TCP | ¿Se resolvió un MX público? | ¿Se autentica el origen? | Qué demuestra | Qué NO demuestra |
|---|---|---|---|---|---|---|
| 1 | Python `smtplib` contra `127.0.0.1:2525` | Un script en la misma máquina | No | No | Conversación SMTP real sobre TCP, códigos, estados, límites | Recepción desde Internet; identidad del remitente |
| 2 | Thunderbird contra el servidor de laboratorio | Un cliente de correo (MUA) configurado a mano | No | No (salvo AUTH, que F1 no tiene) | Interoperabilidad con un cliente real | Que un MTA de Internet entregue al servidor |
| 3 | Mensaje con `From: alguien@gmail.com` enviado desde el laboratorio | El laboratorio | No | **No**: `From:` es texto libre que escribe el cliente | Que el sistema registra lo que se declara | **Nada** sobre Gmail. Presentarlo como correo de Gmail sería falsificación |
| 4 | Mensaje enviado desde la infraestructura real de Gmail | Un servidor de Google | Sí (lo resuelve Google) | Sí, **si** se verifica SPF, DKIM y DMARC | Origen real de un proveedor público | Que el sistema esté listo para producción |
| 5 | Mensaje recibido por Azure tras resolver el MX público | El MTA remitente | Sí | Depende de F7 | Que el DNS y la red pública funcionan hasta el servidor | Que el mensaje llegó a un buzón |
| 6 | Mensaje entregado a un buzón | El servidor propio, hacia Maildir o Dovecot | — | — | Que el mensaje quedó disponible para su destinatario (F6) | Que fue leído |
| 7 | Mensaje retenido (HOLD) y liberado | — | — | — | La política de IncideSec y la trazabilidad de la orden (F4, F5, F8) | Que la política sea correcta para todo correo real |
| 8 | Remitente autenticado con controles verificables | — | — | Sí: SPF `pass` para la IP real del cliente, firma DKIM válida y alineada, DMARC `pass` | Que el dominio del remitente autorizó ese envío | Que el contenido sea inofensivo |

**Regla de defensa.** Los casos 1, 2, 3, 6 y 7 se demuestran en Ubuntu. Los casos 4, 5 y 8 exigen el escenario B con MX público. Para el caso 8 hace falta además la **IP real del cliente** (ver §4.2).

## 3. Arquitectura común: el mismo código Java, configuraciones distintas

El mismo JAR (`incidesec-smtp-<versión>.jar`) se compila desde el mismo commit de `main`. Solo cambian los parámetros.

| Parámetro | Ubuntu (laboratorio) | Azure (público, a partir de F9) |
|---|---|---|
| Dirección de escucha | `127.0.0.1` (fija en F1) | IP de la interfaz pública de la VM. **Requiere un cambio de código aprobado:** F1 no permite otra dirección |
| Puerto | 2525 | 25 |
| Dominios de destinatarios | Reservados (`lab.invalid`, `*.test`) | `incidesec.mayecy.com` (propuesta, §5). **Requiere un cambio de código aprobado:** `Configuracion` solo admite dominios reservados |
| Usuario del sistema | El del estudiante | Usuario de servicio sin shell (`incidesec-smtp`) |
| Arranque | Terminal | Unidad systemd |
| Cola | `~/incidesec-smtp/cola` (F2, por decidir) | `/var/spool/incidesec-smtp` (por decidir) |
| Registros | Archivo en la carpeta de evidencias | journald, con rotación del sistema |
| TLS | Sin TLS (solo *loopback*) | STARTTLS con certificado público (F7) |
| IncideSec | `localhost:8080` o el túnel de laboratorio | URL HTTPS del backend con credencial técnica (F5) |

**Consecuencia:** desplegar F1 tal cual en Azure no sirve. F1 responde `451` a todo DATA válido; un remitente real reintentaría y acabaría devolviendo el mensaje. Antes de exponerlo hacen falta, como mínimo, F2 (cola durable), F3 (antirrelay y límites por IP), F7 (STARTTLS y verificación de SPF, DKIM y DMARC) y los dos cambios de código marcados en la tabla.

```mermaid
flowchart LR
  subgraph GIT["GitHub privado (main)"]
    SRC["smtp/ (un solo código)"]
  end
  SRC -- "git clone + mvn package" --> JA["JAR en Ubuntu"]
  SRC -- "git clone + mvn package<br>(o copia del JAR verificada por SHA-256)" --> JB["JAR en Azure"]
  subgraph UB["Escenario A: laptop Ubuntu"]
    CLI["smtplib / Thunderbird"] -- "TCP 127.0.0.1:2525" --> JA
  end
  subgraph AZ["Escenario B: VM de Azure"]
    MTA["MTA de Internet<br>(p. ej. Gmail)"] -- "MX → A → TCP :25" --> JB
  end
  JA -- "HTTPS (F5)" --> INC["IncideSec backend<br>(monolito modular)"]
  JB -- "HTTPS (F5)" --> INC
```

## 4. Alternativas para el escenario B

### 4.1 Alternativa 1 — El mismo servidor Java en Azure (preferida por el estudiante)

```mermaid
flowchart LR
  G["Gmail"] -- "1. consulta MX de incidesec.mayecy.com" --> DNS["Cloudflare DNS<br>(DNS-only)"]
  G -- "2. TCP :25 a la IP pública" --> NSG["NSG de Azure"]
  NSG --> UFW["ufw en la VM"]
  UFW --> J["incidesec-smtp (Java 21)<br>usuario sin privilegios"]
  J -- "fsync" --> Q["Cola en disco"]
  J -- "HTTPS" --> I["IncideSec"]
```

**Ventajas**
- No depende de que la laptop esté encendida ni de la conexión doméstica.
- El servidor ve la **IP real** del cliente: SPF, límites por IP y registros son correctos.
- Es reproducible: mismo commit, misma versión de Java, mismo procedimiento de arranque.
- La VM ya existe, con IP pública y experiencia previa del gateway.

**Desventajas y riesgos**
- Postfix y el servidor Java no pueden escuchar a la vez en el puerto 25 de la misma IP. Hay que elegir uno, o usar una segunda VM o una segunda IP (§8).
- Exponer código propio a Internet exige F2, F3 y F7 completos. Un error de antirrelay convierte la VM en *open relay*.
- El crédito y el ciclo de vida de Azure for Students son limitados (**POR VERIFICAR**).

**Permisos Linux propuestos** (DP-SMTP-06, sin aprobar):
- Usuario `incidesec-smtp` sin shell ni contraseña, dueño solo de la cola y del directorio de registros.
- Puerto 25 sin root mediante `AmbientCapabilities=CAP_NET_BIND_SERVICE` en la unidad systemd.
  - Alternativa: escuchar en 2525 y redirigir 25 → 2525 con nftables.
- Endurecimiento de systemd: `NoNewPrivileges=yes`, `ProtectSystem=strict`, `ProtectHome=yes`, `PrivateTmp=yes`, `ReadWritePaths=` solo para la cola, `MemoryMax=` y `LimitNOFILE=`.
- Java instalado desde el paquete `openjdk-21-jre-headless` de Ubuntu, con actualizaciones de seguridad.

**Certificados (F7):**
- Certificado público para el nombre del MX (por ejemplo, `mx1.incidesec.mayecy.com`).
- Con Let's Encrypt, el desafío DNS-01 en Cloudflare no exige abrir el puerto 80. Requiere un token de API de Cloudflare limitado a la zona: es un secreto y **nunca** se versiona.
- El desafío HTTP-01 exige abrir temporalmente el puerto 80.
- La herramienta (certbot u otra) y su forma de entregar la clave al proceso Java están **POR DECIDIR**.

**Despliegue del mismo artefacto:**
1. En la VM: `git clone` del repositorio privado y `git checkout <commit aprobado>`.
2. `mvn -B -ntp clean package` y el ejecutor de pruebas (`10` §7).
3. Comparar el SHA-256 del JAR con el de Ubuntu si se compila en ambos lados. Maven no garantiza un JAR idéntico byte a byte (fechas en el manifiesto); lo que se compara de forma fiable es el commit.
4. Copiar el JAR a `/opt/incidesec-smtp/` y arrancar la unidad systemd.

### 4.2 Alternativa 2 — Azure como punto de entrada y túnel hasta Ubuntu

```mermaid
flowchart LR
  G["Gmail"] -- "TCP :25" --> AZ["VM Azure<br>(reenviador)"]
  AZ -- "túnel (SSH -R o WireGuard)" --> L["Laptop Ubuntu<br>incidesec-smtp"]
```

| Variante | Cómo | Problema principal |
|---|---|---|
| Túnel inverso SSH (`ssh -R 25:127.0.0.1:2525` desde la laptop) | La laptop abre la conexión hacia Azure; sshd de Azure escucha en 25 y reenvía | El servidor Java ve **todas** las conexiones desde `127.0.0.1`. Se pierde la IP del cliente: SPF no se puede evaluar, el límite por IP deja de tener sentido y los registros mienten. Además, `sshd` necesitaría `GatewayPorts` y escuchar en un puerto privilegiado |
| WireGuard + DNAT en Azure | Azure reenvía el TCP por la VPN sin cambiar el origen | Conserva la IP, pero exige enrutar la respuesta de vuelta por el túnel (enrutamiento por política). Instala una herramienta nueva (WireGuard) en dos equipos |
| Proxy TCP con PROXY protocol (por ejemplo, HAProxy) | El proxy añade la IP real al inicio de la conexión | Herramienta nueva y código Java adicional para leer el encabezado PROXY |

**Ventajas:** el código corre en la laptop, donde se desarrolla y se observa.

**Desventajas:**
- Depende de la laptop encendida, de la Wi-Fi doméstica y del túnel.
- Si el túnel cae, Azure rechaza o no responde. El remitente reintenta (no se pierde el correo, pero se retrasa).
- Añade una superficie nueva: el túnel y su clave.
- Complica la explicación ante el panel.

**Evaluación:** más compleja y frágil que la alternativa 1, y con el riesgo de perder la IP de origen. **No se recomienda** como camino principal.

### 4.3 Alternativa 3 — Mantener Postfix/Rspamd hasta validar el reemplazo

- Es el estado actual. Se conserva como **evidencia histórica** (`../14_GATEWAY_SMTP_LINUX/04_VALIDACION_GATEWAY_EXISTENTE.md`): HOLD validado en Azure con la cola `8CB93406F8`.
- **Hecho importante:** según `ESTADO_ACTUAL.md` y los informes del 2026-11-16 a 18, Postfix en Azure está en **loopback-only**, no hay MX publicado y `mx1` no tiene registro A. **La recepción desde Gmail nunca se validó**, ni siquiera con Postfix.
- Por eso no hay hoy correo real que se pueda perder al cambiar de receptor. Esto reduce el riesgo de la migración, pero también significa que el caso 4 de §2 está pendiente para ambos receptores.

### 4.4 Criterios de selección y recomendación

| Criterio | Alt. 1 (Java en Azure) | Alt. 2 (túnel) | Alt. 3 (Postfix) |
|---|---|---|---|
| Reproducibilidad | Alta | Baja | Alta (ya instalado) |
| Dependencia de la laptop y la red doméstica | Ninguna | Total | Ninguna |
| IP real del cliente | Sí | Solo con WireGuard o PROXY | Sí |
| Herramientas nuevas | Ninguna (Java ya decidido) | WireGuard o HAProxy | Ninguna |
| Demuestra desarrollo propio | Sí | Sí | No |
| Complejidad de reversión | Baja (§8) | Media | — |

**Recomendación:** alternativa 1, solo **después** de que F2, F3 y F7 estén validados en Ubuntu. Hasta entonces se mantiene la alternativa 3, sin tocar Postfix.

## 5. Dominio `mayecy.com`

### 5.1 Hechos conocidos y por verificar

| Dato | Estado |
|---|---|
| Subdominio elegido para el gateway | `incidesec.mayecy.com` (`docs/integraciones/PROCEDIMIENTO_GATEWAY_SMTP_AZURE.md` §1). Los registros de `mayecy.com`, `www` y `admin` no se tocan |
| MX de `incidesec.mayecy.com` | **No publicado** |
| Registro A de `mx1` | **No existe** |
| MX actuales de `mayecy.com` (dominio raíz) | **POR VERIFICAR** con `dig +short MX mayecy.com` (solo lectura) |
| Proveedor DNS | Cloudflare |

### 5.2 Propuesta (sin aplicar)

1. **Un único punto público de recepción.** El MX de `incidesec.mayecy.com` apunta a un solo host (`mx1.incidesec.mayecy.com`), con su registro A hacia la IP pública de la VM.
   - No se publican dos MX hacia la laptop y hacia Azure con los mismos buzones. Los MX con distinta preferencia son de **respaldo**, no de reparto por laboratorio. Si se publican dos, el remitente puede entregar en cualquiera.
2. **Subdominio aislado, no el dominio raíz.** Así el correo real de `mayecy.com` (si existe) y el sitio web no se ven afectados.
3. **El laboratorio Ubuntu no recibe correo público.** Sigue con dominios reservados.
   - Si se quiere un nombre realista en Ubuntu, `lab.incidesec.mayecy.com` podría publicar un *null MX* (`MX 0 .`, RFC 7505), que declara que ese nombre no recibe correo. Es un cambio DNS y requiere aprobación.
   - Usar `prueba@mayecy.com` en Ubuntu exige además cambiar `Configuracion` (hallazgo H-F1-02 de `10`).
4. **Cloudflare en modo DNS-only** (nube gris) para `mx1`. El proxy de Cloudflare solo transporta HTTP(S): un registro proxied no recibe SMTP, y Cloudflare no permite que un MX apunte a un registro proxied.
5. **Diferenciar organizaciones:** por buzón o por subdominio (`<org>.incidesec.mayecy.com`). Queda **POR DECIDIR** en F3 y F5, usando el mapeo de destinatarios a fuentes de `09_COMPATIBILIDAD_CONTRATOS_INCIDESEC.md`. La organización efectiva nunca la decide el contenido del mensaje.

### 5.3 SPF, DKIM y DMARC

Son dos cosas distintas:

| | Qué es | Para qué sirve aquí | Fase |
|---|---|---|---|
| **Verificar** los registros del **remitente** | El servidor consulta el SPF, la firma DKIM y el DMARC del dominio que envía (por ejemplo, `gmail.com`) | Caso 8 de §2: saber si el mensaje de Gmail es auténtico | F7 |
| **Publicar** registros **propios** para `incidesec.mayecy.com` | `v=spf1 -all` (este subdominio no envía) y `_dmarc` con `p=reject` | Que nadie pueda falsificar remitentes `@incidesec.mayecy.com` ante otros servidores | F9, con aprobación |

DKIM propio solo hace falta si el servidor **envía** correo, y Azure for Students bloquea el puerto 25 saliente (`PROCEDIMIENTO_GATEWAY_SMTP_AZURE.md` §4.3). La recepción no se ve afectada por ese bloqueo.

### 5.4 Reversión DNS

- Antes de cambiar nada: exportar la zona de Cloudflare y anotar el TTL.
- Bajar el TTL de los registros nuevos (por ejemplo, 300 s) antes de la prueba.
- Revertir consiste en borrar el MX y el A de `mx1`. El correo en tránsito hacia ese MX queda en la cola del remitente y se devuelve con el tiempo: avisar de que la prueba usa solo cuentas del estudiante.

## 6. Datos de Azure que faltan (verificación solo lectura, la hace el estudiante)

Ningún agente ejecuta esto. El estudiante lo corre y entrega la salida literal.

| Pregunta | Comando de solo lectura | Dónde |
|---|---|---|
| Qué escucha en el 25 | `sudo ss -ltnp 'sport = :25'` | VM |
| Configuración efectiva de Postfix | `postconf -n` | VM |
| Estado de los servicios | `systemctl is-active postfix rspamd redis-server` | VM |
| Reglas de `ufw` | `sudo ufw status verbose` | VM |
| Reglas del NSG | Portal → VM → *Networking*, o `az network nsg rule list -g <grupo> --nsg-name <nsg> -o table` | Portal o Azure CLI |
| Bloqueo del 25 saliente | Documentación de la suscripción; `nc -vz -w 5 smtp.gmail.com 25` desde la VM (solo intento de conexión, sin enviar correo) | VM |
| Alcance del 25 entrante | `nc -vz -w 5 <ip-pública> 25` desde fuera de Azure (solo si el NSG ya lo permite; no abrirlo para esta prueba) | Equipo externo |
| MX y A actuales | `dig +short MX mayecy.com`, `dig +short MX incidesec.mayecy.com`, `dig +short A mx1.incidesec.mayecy.com` | Cualquier equipo |
| Tamaño, disco y crédito | Portal → VM → *Overview*; *Cost Management* | Portal |
| Versión de Java en la VM | `java -version` (puede no estar instalado) | VM |

## 7. Seguridad: amenazas, controles y fase

TLS oportunista (STARTTLS) **no** protege frente a un atacante activo que elimine la oferta STARTTLS (*stripping*): cifra frente a quien solo escucha. TLS protege el **salto** entre dos servidores; no es cifrado de extremo a extremo, y cada servidor ve el mensaje en claro.

| Amenaza | Control | Fase | Estado |
|---|---|---|---|
| *Open relay* | Lista explícita de buzones y dominios; 550 5.7.1 para cualquier otro | F1 (laboratorio), F3 (dominios reales) | F1 implementado y probado en Windows |
| Destinatarios no autorizados o enumeración | 550 5.1.1; VRFY devuelve 252; EXPN 502; límite de errores | F1, F3 | F1 implementado |
| SMTP *smuggling* | CRLF estricto; LF o CR sueltos rechazan el mensaje entero | F1 | Implementado y probado (U-DAT-04, I-DAT-03) |
| Denegación de servicio por conexiones | Límite global (421); límite por IP | F1 (global), F3 (por IP) | Global implementado; por IP pendiente (L-03) |
| *Slowloris* | Tiempo de lectura y duración máxima de sesión | F1 | Implementado |
| Consumo de memoria | Tamaño máximo; tope de 32 MiB para conexiones × tamaño; *streaming* a disco | F1 (límites), F2 (*streaming*) | Límites implementados (H-F1-06, 2026-11-24); el mensaje sigue en memoria (L-02) |
| Agotamiento de disco | Cuota de la cola, `MemoryMax`/espacio mínimo libre, 452 4.3.1 si falta espacio | F2 | Pendiente |
| Pérdida de mensajes | `250` solo tras escribir y hacer `fsync`; nunca antes | F1 (nunca 250), F2 (cola) | F1 nunca responde 250 |
| Duplicación y reintentos | Identificador único por mensaje; idempotencia hacia IncideSec; deduplicar destinatarios | F1 (destinatarios), F2, F5 | Destinatarios: corregido el 2026-11-24 (H-F1-01, `6a1b793`); el resto pendiente |
| Remitentes falsificados | Verificación SPF, DKIM y DMARC; nunca confiar en `From:` | F7 | Pendiente |
| MIME malicioso | Límites de profundidad y número de partes; sin ejecutar ni abrir adjuntos; huellas | F4 | Pendiente |
| *Directory traversal* | Nombres de archivo generados por el servidor; nunca derivados de direcciones o nombres de adjuntos | F2, F6 | Pendiente |
| Fuga entre organizaciones | Organización decidida por la configuración del destinatario, no por el cliente | F3, F5 | Pendiente |
| Exposición de credenciales | Variables de entorno o archivos con permisos 600 fuera del repositorio; nunca en registros | F5 | Pendiente |
| Suplantación de IncideSec | HTTPS con verificación de certificado; credencial técnica por fuente | F5 | Pendiente |
| MITM y STARTTLS *stripping* | STARTTLS con certificado público; en IMAP, solo TLS implícito o túnel SSH | F7 | Pendiente |
| Errores de certificados | Renovación automática con alerta; prueba de caducidad | F7, F9 | Pendiente |
| Compromiso de SSH | Solo claves, sin contraseña ni root; `ufw` limitado a la IP del administrador | F0 (laptop), F9 (VM) | En la laptop: SSH escuchando y conexión declarada; claves y endurecimiento **no verificados** |
| Exposición de puertos públicos | NSG y `ufw` con lo mínimo; 25 solo en F9 | F9 | Pendiente |
| Recuperación ante fallos | Recuperar la cola al arrancar; `Restart=on-failure` en systemd | F2, F9 | Pendiente |

## 8. Secuencia de migración propuesta (escenario B)

Cada paso requiere aprobación y deja evidencia.

1. **Requisitos previos:** F2, F3 y F7 validados en Ubuntu con evidencia; decisión aprobada sobre los cambios de `Configuracion` (dirección y dominios).
2. **Respaldo de la VM:** instantánea del disco en Azure (*snapshot*) y copia de `/etc/postfix`, `/etc/rspamd` y del adaptador. Verificar que la instantánea existe antes de seguir.
3. **Instalación lado a lado:** el servidor Java escucha en `127.0.0.1:2525` de la VM, sin tocar Postfix. Repetir las pruebas de Ubuntu en la VM.
4. **Cambio de receptor:** `systemctl stop postfix` y `systemctl disable postfix` (sin desinstalar); arrancar `incidesec-smtp` en el 25.
5. **Publicar DNS:** A de `mx1` y MX de `incidesec.mayecy.com`, con TTL bajo.
6. **Prueba real:** un correo desde la cuenta de Gmail del estudiante hacia un buzón de `incidesec.mayecy.com`.
7. **Observación:** registros, cola, evento en IncideSec y, si aplica, la entrega (F6).

**Plan de reversión** (vuelve al estado anterior en minutos):
```bash
sudo systemctl stop incidesec-smtp
sudo systemctl start postfix
sudo ss -ltnp 'sport = :25'     # debe mostrar master (Postfix)
```
Si el problema es del DNS: borrar el MX y el A de `mx1`. Si la VM queda inestable: restaurar la instantánea del paso 2.

**Caída del servidor Java:** sin escucha en el 25, el remitente recibe un rechazo de conexión y reintenta durante días. No se pierde correo que no se haya aceptado. Lo ya aceptado vive en la cola durable (F2) y se recupera al arrancar.

## 9. Costos

| Concepto | Estado |
|---|---|
| VM y disco de `vm-incidesec-smtp` | **POR VERIFICAR** en *Cost Management* |
| IP pública estática | **POR VERIFICAR** |
| Instantánea de disco | **POR VERIFICAR** |
| Dominio `mayecy.com` | Ya existe; renovación **POR VERIFICAR** |
| Cloudflare DNS | Plan actual del dominio **POR VERIFICAR** |
| Let's Encrypt | Sin costo |

No se contrata ningún servicio sin aprobación.

## 10. Entrega y buzones: Maildir o Dovecot (decisión de F6)

Amplía DP-SMTP-04 (`07` §4), que sigue **pendiente de aprobación**.

### 10.1 Conceptos

| Término | Qué es | Puerto o forma |
|---|---|---|
| **Maildir** | Formato de buzón en disco: un archivo por mensaje en `tmp/`, `new/` y `cur/`. Se escribe en `tmp/` y se mueve a `new/`, lo que es atómico | Archivos, sin red |
| **LMTP** (RFC 2033) | Variante de SMTP para entregar al servidor de buzones. Responde **por destinatario** tras DATA y no tiene cola propia | Socket UNIX o TCP local (por ejemplo, 24) |
| **IMAP** (RFC 9051) | Protocolo con el que un cliente (Thunderbird) **lee** los buzones en el servidor | 143 (STARTTLS) o 993 (TLS implícito) |
| **Dovecot** | Servidor IMAP y LMTP de terceros. Ubuntu 24.04 trae 2.3.21 | Paquetes `dovecot-core`, `dovecot-lmtpd`, `dovecot-imapd` |

### 10.2 Comparación

| Aspecto | Opción A — Maildir propio + visualización controlada | Opción B — Java → LMTP → Dovecot → IMAP → Thunderbird |
|---|---|---|
| Qué desarrollamos | La escritura atómica en Maildir y la verificación por huella | Un cliente LMTP en Java (pocos comandos, parecido al servidor ya escrito) |
| Qué aporta un tercero | Nada | Dovecot: buzones, usuarios, índices, IMAP |
| Usuarios de buzón | Directorios por buzón; dueño un único usuario de sistema | `passwd-file` de Dovecot con usuarios virtuales y contraseñas con hash; un usuario de sistema `vmail` |
| Permisos | Directorios `700`, archivos `600`, dueño el servicio | Igual en el almacén; Dovecot accede como `vmail` |
| Acceso | Solo el visor de IncideSec (D-GW-14) o la consola | IMAP solo por túnel SSH en laboratorio; IMAPS 993 con certificado si se expone |
| Qué viaja | Nada por red | LMTP local: sobre y mensaje en claro (local). IMAP: credenciales y mensajes, protegidos solo por TLS o el túnel |
| Cómo se demuestra la entrega | Archivo en `new/` cuya SHA-256 coincide con la registrada al recibir | Respuesta LMTP `250` por destinatario + el mensaje aparece en la bandeja |
| Cómo se valida la lectura | El visor muestra el contenido; el archivo pasa a `cur/` si se marca | Thunderbird lo abre; Dovecot lo mueve a `cur/` y marca `\Seen` |
| Recuperación | El mensaje sigue en la cola hasta que el archivo existe en `new/` | El mensaje sigue en la cola hasta el `250` de LMTP |
| Si falla la entrega | Reintento desde la cola; tras N intentos, a un estado de error visible en IncideSec | LMTP `4xx`: reintento; `5xx`: error permanente por destinatario |
| Dependencia nueva | Ninguna | Dovecot (instalación, configuración, actualizaciones de seguridad) |
| Licencia | Propia | **POR VERIFICAR** en `/usr/share/doc/dovecot-core/copyright` |
| Sin Postfix ni Rspamd | Sí | Sí: Dovecot no necesita Postfix si el servidor Java le entrega por LMTP |

**Variante intermedia:** el servidor Java escribe Maildir (opción A) y Dovecot solo sirve IMAP sobre ese mismo Maildir, sin LMTP. Reduce el código, pero Dovecot y el servidor Java comparten el directorio y sus permisos.

### 10.3 Desarrollar IMAP propio

No es razonable en el alcance del proyecto. RFC 9051 define un protocolo con estado, identificadores UID persistentes, banderas, búsqueda, `BODYSTRUCTURE` (análisis MIME completo), comandos concurrentes e IDLE. Un subconjunto que Thunderbird acepte sin errores es mucho más grande que todo el servidor SMTP de F1, y su seguridad (autenticación, aislamiento entre buzones) sería otra superficie de ataque propia.

### 10.4 Recomendación inicial

1. F6 con la **opción A**: demuestra la entrega sin dependencias y encaja con el visor existente.
2. La **opción B** como extensión opcional de la demostración, solo si el estudiante la aprueba, para enseñar el mensaje en Thunderbird.
3. No instalar Dovecot ni otras herramientas (Mailpit incluida) sin aprobación.

## 11. Pruebas y evidencias por escenario

| Id | Escenario | Qué prueba | Evidencia mínima |
|---|---|---|---|
| UB-F1-01 | Ubuntu | Compilación y 68 pruebas (`mvn verify` y ejecutor directo) | Salida literal de `mvn` y del ejecutor, con el commit |
| UB-F1-02 | Ubuntu | Escucha solo en `127.0.0.1:2525` | `ss -ltnp` |
| UB-F1-03 | Ubuntu | Conversación `smtplib`: 250 en EHLO, 550 5.7.1, 550 5.1.1, 451 tras DATA | Transcripción con `set_debuglevel(1)` y registro del servidor |
| UB-F1-04 | Ubuntu | *Smuggling* con LF suelto por socket directo | Respuesta 550 5.6.0 |
| UB-F1-05 | Ubuntu | Parada limpia y puerto liberado | «servidor detenido» y `ss` vacío |
| UB-F1-06 | Windows → Ubuntu | Conversación por túnel SSH sin exponer el 2525 a la LAN | `ss` en Ubuntu (sigue en 127.0.0.1) y transcripción en Windows |
| AZ-F9-01 | Azure | MX y A públicos correctos | `dig` desde dos redes distintas |
| AZ-F9-02 | Azure | Correo desde Gmail aceptado con `250` tras `fsync` | Registro del servidor, cola y cabeceras `Received:` |
| AZ-F9-03 | Azure | SPF, DKIM y DMARC del mensaje de Gmail | Resultado registrado por el servidor |
| AZ-F9-04 | Azure | Antirrelay desde Internet | 550 5.7.1 a un destinatario externo |
| AZ-F9-05 | Azure | Reversión a Postfix | `ss` con `master` en el 25 |

Procedimiento detallado de UB-F1-01 a 06: `10_IMPLEMENTACION_F1.md` §7.

## 12. Preguntas de defensa

1. **¿Por qué el mismo código en dos equipos y no dos versiones?** Para que lo validado en Ubuntu sea lo que se expone en Azure. Solo cambia la configuración, y el commit lo identifica.
2. **¿Una prueba con `smtplib` demuestra que recibe correo de Gmail?** No. Demuestra el protocolo y las políticas. La recepción pública se demuestra solo con el MX publicado y un envío real (casos 4 y 5 de §2).
3. **¿Por qué no usar el túnel hacia la laptop?** Porque depende de la red doméstica y, con SSH inverso, el servidor pierde la IP del cliente, que SPF necesita.
4. **¿Por qué el servidor no responde 250 en F1?** Porque 250 significa que el servidor asume la responsabilidad de entregar el mensaje. Sin cola durable eso sería falso; 451 hace que el remitente reintente.
5. **¿STARTTLS impide un ataque de intermediario?** No del todo: un atacante activo puede eliminar la oferta. Protege frente a la escucha pasiva. MTA-STS o DANE reducirían el riesgo, y quedan fuera del alcance.
6. **¿TLS cifra el correo de extremo a extremo?** No. Cifra cada salto; cada servidor ve el mensaje en claro.
7. **¿Por qué un subdominio?** Para no afectar el correo ni el sitio de `mayecy.com`, y poder revertir borrando dos registros.
8. **¿Por qué no se eliminó Postfix?** Porque es la evidencia histórica (HOLD validado) y el plan de reversión.
9. **¿Qué pasa si el servidor Java cae?** El remitente reintenta; nada aceptado se pierde porque solo se acepta tras `fsync` (F2).
10. **¿Por qué no desarrollar IMAP?** Por tamaño y riesgo (§10.3); Dovecot es una herramienta externa y así se presenta.
