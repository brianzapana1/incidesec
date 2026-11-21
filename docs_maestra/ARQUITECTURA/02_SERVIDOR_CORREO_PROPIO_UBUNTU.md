# Servidor de correo propio en Ubuntu (entorno B): análisis y arquitectura candidata

> **ESTADO: DISEÑO / PROPUESTA — NO IMPLEMENTADO.** No hay código, servicio, paquete ni configuración de este servidor. Ubuntu **todavía no está instalado** en la laptop (al 2026-11-19). Nada de este documento es evidencia de funcionamiento. Las decisiones marcadas **DECISIÓN PENDIENTE** corresponden al estudiante.

Fecha: 2026-11-19. Rama `feat/gateway-smtp-control`, HEAD `2fd509b`. Documento rector: el bloque `../MODULOS/18_SERVIDOR_SMTP_PROPIO/` desarrolla los requisitos, las alternativas, los flujos, los protocolos, el plan de validación y la defensa.

## 0. Separación de entornos (regla de lectura)

| | Entorno A — gateway existente en Azure | Entorno B — servidor propio en la laptop |
|---|---|---|
| Estado | **Implementado**, con validaciones reales parciales (ver `../MODULOS/14_GATEWAY_SMTP_LINUX/04_VALIDACION_GATEWAY_EXISTENTE.md`) | **Propuesta**, sin código |
| Recepción SMTP | Postfix 3.8.6 (herramienta externa) | Componente propio (por decidir) |
| Análisis | Rspamd 4.3.0 + módulo Lua `gateway/rspamd/incidesec_politicas.lua` | Motor propio (por decidir) |
| Retención | Cola `hold` de Postfix (`postsuper -h/-H` mediante `gateway/scripts/incidesec-postsuper`) | Cola propia (por decidir) |
| Puente con IncideSec | `gateway/adaptador/incidesec_adaptador.py` | Por decidir; puede reutilizar el **contrato HTTP** del backend (§5) |
| Buzones | Entrega local de Postfix (`/var/mail/azureuser`, observado en SMTP-06A); Dovecot solo diseñado (`docs/arquitectura/NIVEL2_BUZONES_Y_DESTINOS_SMTP.md`) | Dovecot **sin decidir**, u otra opción (§4.3) |
| Hardware | VM de Azure for Students | HP Victus 15-fa0xxx, i7 12.ª gen., 16 GB RAM, RTX 3050 Ti, SSD KIOXIA 512 GB |
| SO | Ubuntu en la VM (versión en `docs/integraciones/PROCEDIMIENTO_GATEWAY_SMTP_AZURE.md`) | Ubuntu Desktop 24.04 LTS **previsto, no instalado** |

Reglas:
- El entorno A **no se modifica, no se elimina y no se declara reemplazado**. Su código sigue en `gateway/` y su documentación en `../MODULOS/14_GATEWAY_SMTP_LINUX/`.
- Ninguna capacidad del entorno A se atribuye al B. Por ejemplo, «la retención HOLD funciona» es cierto **solo** para Postfix en Azure (`8CB93406F8`).
- No se cambian DNS, MX, Azure, Cloudflare ni rutas SMTP actuales.
- En el entorno B **no se usarán Postfix ni Rspamd**. Tampoco se presupone que se reutilicen el adaptador Python o el Lua existentes.

## 1. Fundamentos (explicación desde cero)

Cada concepto incluye qué es y **dónde aparece en nuestro caso**.

### 1.1 Red y transporte

| Concepto | Qué es | En IncideSec |
|---|---|---|
| **TCP** | Protocolo de transporte orientado a conexión: entrega bytes en orden y sin pérdida entre dos extremos (IP:puerto). No conoce «mensajes». | SMTP viaja sobre TCP. El servidor propio leerá un **flujo de bytes** y tendrá que cortar líneas terminadas en CRLF. |
| **Socket** | Extremo de una conexión TCP visto por el programa: el sistema operativo entrega un descriptor con el que se lee y se escribe. Un socket «de escucha» acepta conexiones nuevas en un puerto. | El *listener* abre un socket de escucha en el puerto 25 (o uno de laboratorio, por ejemplo 2525) y crea un socket por cliente. |
| **Daemon** | Proceso de larga duración sin terminal, gestionado por el sistema (en Ubuntu, **systemd**). Arranca con el equipo, se reinicia si cae y registra en el *journal*. | El servidor propio sería un daemon con su unidad systemd, como hoy lo son `incidesec-ingesta-*.service` en Azure. |
| **Puerto 25 privilegiado** | En Linux, los puertos < 1024 solo los abre root o un proceso con `CAP_NET_BIND_SERVICE`. | El servidor **no** debe correr como root: se usaría la capacidad, una activación por socket de systemd o un puerto alto con redirección. **DECISIÓN PENDIENTE.** |

### 1.2 DNS

| Concepto | Qué es | En IncideSec |
|---|---|---|
| **DNS** | Sistema distribuido que traduce nombres en datos (direcciones, servidores de correo, texto). | El remitente consulta el DNS del dominio destino para saber adónde conectarse. |
| **Registro MX** | Indica qué host recibe el correo de un dominio, con una preferencia numérica (menor = preferido). Si no hay MX, RFC 5321 §5.1 usa el registro A/AAAA del dominio («MX implícito»). | Hoy el MX del dominio de pruebas está **pendiente** (`ESTADO_ACTUAL.md`: «MX de `mayecy.com`; `mx1` sin registro A»). Para el entorno B **no se cambia el MX** sin aprobación. |
| **PTR (DNS inverso)** | Traduce una IP en un nombre. Muchos receptores rechazan o penalizan servidores **emisores** sin PTR coherente. | Afecta a la **entrega saliente** del servidor propio, no a la recepción. En una red doméstica el PTR lo controla el ISP. |

### 1.3 Arquitectura del correo (RFC 5598)

| Rol | Qué hace | Ejemplo |
|---|---|---|
| **MUA** (Mail User Agent) | Programa con el que la persona lee y escribe correo. | Thunderbird, Outlook, la web de Gmail. |
| **MSA** (Mail Submission Agent) | Recibe el correo **que envía** un usuario autenticado (puerto 587 con STARTTLS o 465 con TLS implícito). | El servidor SMTP de un proveedor al que se conecta Thunderbird. |
| **MTA** (Mail Transfer Agent) | Recibe correo de otros servidores, lo **encola** y lo **reenvía** (relay) hacia el siguiente salto, con reintentos. | Postfix en el entorno A. |
| **MDA** (Mail Delivery Agent) | Deposita el mensaje en el buzón final. | La entrega local de Postfix a `/var/mail/…`; el LDA o LMTP de Dovecot. |
| **Servidor de buzones** | Guarda los buzones y los ofrece por IMAP o POP3. | Dovecot (candidato **sin decidir**). |
| **Gateway SMTP** | MTA situado **delante** del servidor de buzones de una organización: recibe de Internet, filtra y reenvía hacia dentro. | El entorno A es un gateway: Postfix + Rspamd delante de la entrega. |
| **Relay** | Que un MTA acepte un mensaje para un dominio que **no es suyo** y lo reenvíe. Es legítimo solo para clientes autorizados (usuarios autenticados o redes internas). | Un gateway hace relay **hacia dentro** solo para los dominios que protege. |
| **Open relay** | MTA que reenvía correo de **cualquiera hacia cualquiera**. Lo usan los spammers y acaba en listas negras. | Riesgo principal de un servidor propio (§6). |

### 1.4 SMTP

- **Qué es.** *Simple Mail Transfer Protocol* (RFC 5321). Protocolo de texto, de comandos y respuestas, sobre TCP.
- **Sesión.** El cliente conecta, el servidor saluda con `220`, y el cliente envía comandos de una línea (`EHLO`, `MAIL FROM`, `RCPT TO`, `DATA`, `QUIT`…). Cada comando recibe una **respuesta** con un código de 3 cifras.
- **Sobre y contenido.** El **sobre** (*envelope*) son `MAIL FROM` (remitente de retorno) y `RCPT TO` (destinatarios). El **contenido** es lo que va tras `DATA`: cabeceras y cuerpo (RFC 5322). El `From:` visible puede ser distinto del `MAIL FROM`: esa diferencia es la base de la suplantación y la razón de DMARC.
- **Fin del contenido.** Una línea con solo un punto: `<CRLF>.<CRLF>`. Si el cuerpo contiene una línea que empieza por `.`, el emisor la duplica (*dot-stuffing*, RFC 5321 §4.5.2) y el receptor la quita.

Códigos de respuesta (RFC 5321 §4.2):

| Clase | Significado | Qué hace el remitente | Ejemplo |
|---|---|---|---|
| **2xx** | Éxito. `250` tras `DATA` significa que el servidor **asume la responsabilidad** del mensaje (§6.1): ya no puede perderlo. | Continúa o termina | `250 2.0.0 OK queued as …` |
| **3xx** | Intermedio: se espera más información. | Envía lo pedido | `354 End data with <CR><LF>.<CR><LF>` |
| **4xx** | Fallo **temporal**. | Reintenta más tarde (entrega diferida) | `451 4.3.0 Try again later` |
| **5xx** | Fallo **permanente**. | No reintenta; genera un rebote al remitente | `550 5.1.1 User unknown` |

Los códigos ampliados `X.Y.Z` (por ejemplo `5.1.1`) son de RFC 3463, anunciados con la extensión `ENHANCEDSTATUSCODES` (RFC 2034).

- **Entrega diferida.** Si el siguiente salto responde 4xx o no contesta, el MTA guarda el mensaje y reintenta. RFC 5321 §4.5.4.1 recomienda esperar al menos 30 minutos entre intentos y abandonar tras 4 o 5 días.
- **Rebote (bounce).** Aviso de no entrega (DSN, RFC 3461 y 3464) que se envía al `MAIL FROM` con remitente nulo `<>`. Si el `MAIL FROM` era falso, el rebote llega a un inocente: es el **backscatter**. Por eso conviene **rechazar durante la sesión** (5xx) en vez de aceptar y rebotar después.

### 1.5 TLS y STARTTLS

| Concepto | Qué es | En IncideSec |
|---|---|---|
| **TLS** | Protocolo que cifra y autentica un canal TCP (TLS 1.2 y 1.3; RFC 8446 para 1.3). El servidor presenta un certificado X.509. | El backend ya usa HTTPS. El servidor SMTP propio necesitaría su propio certificado. |
| **STARTTLS** | Extensión de SMTP (RFC 3207): la conexión empieza en claro en el puerto 25 y, tras `EHLO`, el cliente envía `STARTTLS`. Ambos negocian TLS **sobre el mismo socket** y la sesión SMTP **se reinicia** (se olvida todo lo dicho antes y el cliente repite `EHLO`). | Entre servidores, STARTTLS es **oportunista**: si falla, muchos emisores entregan en claro. MTA-STS (RFC 8461) y DANE (RFC 7672) permiten exigir TLS. |
| **TLS implícito** | TLS desde el primer byte (puerto 465 para envío, RFC 8314). | Solo para envío autenticado (MSA), no para recepción entre servidores. |

Riesgo clásico: la **inyección de comandos STARTTLS** (CVE-2011-0411 y familia). Un atacante envía `STARTTLS\r\nRCPT TO:…` en el mismo paquete. Si el servidor no **descarta su búfer** al cambiar a TLS, ejecuta comandos en claro como si fueran cifrados. El servidor propio debe vaciar el búfer de entrada al pasar a TLS (§6).

### 1.6 Autenticación del remitente

| Mecanismo | Qué comprueba | Norma |
|---|---|---|
| **SPF** | Si la IP que conecta está autorizada por el dominio del `MAIL FROM` (o del `HELO`) a enviar su correo. Resultados: `pass`, `fail`, `softfail`, `neutral`, `none`, `temperror` y `permerror`. | RFC 7208 |
| **DKIM** | Firma criptográfica de cabeceras y cuerpo con la clave del dominio firmante (`d=`), publicada en DNS. Sobrevive a los reenvíos si el contenido no cambia. | RFC 6376 (Ed25519: RFC 8463) |
| **DMARC** | Política del dominio del `From:` **visible**: exige que SPF o DKIM pasen **y estén alineados** con ese dominio, e indica qué hacer si no (`none`, `quarantine`, `reject`). | RFC 7489 (informativo). Existe una revisión del IETF («DMARCbis»): **POR VERIFICAR** su número de RFC y su estado en la fecha de implementación. |
| **SMTP AUTH** | Usuario y contraseña (u otro mecanismo SASL) para **enviar** como usuario. No se usa entre servidores que reciben correo de Internet. | RFC 4954 (SASL: RFC 4422; PLAIN: RFC 4616) |

En el entorno A, SPF, DKIM y DMARC los calcula **Rspamd**. En el entorno B habría que implementarlos o usar bibliotecas (§4.3). DKIM y DMARC son **análisis**, no requisitos para recibir: RFC 5321 no los exige.

### 1.7 Formato del mensaje y acceso a buzones

| Concepto | Qué es |
|---|---|
| **Cabeceras** (RFC 5322) | Líneas `Nombre: valor` hasta la primera línea vacía: `From`, `To`, `Subject`, `Date`, `Message-ID`, `Received`… Una cabecera puede continuar en la línea siguiente si empieza por espacio (*folding*). |
| **Cuerpo** | Lo que sigue a la línea vacía. Líneas de 998 caracteres como máximo más CRLF (RFC 5322 §2.1.1). |
| **MIME** (RFC 2045 a 2049) | Estructura del cuerpo en partes (`multipart/mixed`, `multipart/alternative`), tipos (`text/plain`, `text/html`, `application/pdf`), juegos de caracteres y codificaciones (`base64`, `quoted-printable`). Los adjuntos son partes MIME. Las cabeceras no ASCII usan *encoded-words* (RFC 2047). |
| **`Received:`** | Cabecera de traza que **cada** servidor que acepta el mensaje debe añadir al principio (RFC 5321 §4.4). El servidor propio está obligado a hacerlo. |
| **IMAP** | Protocolo para **consultar** un buzón que permanece en el servidor: carpetas, marcas y búsqueda (IMAP4rev2, RFC 9051; rev1, RFC 3501). |
| **POP3** | Protocolo para **descargar** el buzón al cliente (RFC 1939). |
| **LMTP** | Variante de SMTP para la entrega **local** final (RFC 2033): sin cola propia, con una respuesta **por destinatario** tras `DATA`. Es como un MTA entrega a Dovecot. |

## 2. ¿Qué significa «servidor de correo propio»? Viabilidad

### 2.1 Receptor SMTP frente a servidor de correo completo

| Capacidad | Receptor SMTP mínimo | MTA completo | Servidor de correo completo |
|---|---|---|---|
| Aceptar sesiones SMTP y guardar mensajes | Sí | Sí | Sí |
| Cola persistente, reintentos, rebotes | No | Sí | Sí |
| Entrega saliente hacia otros MX (DNS MX, TLS cliente, reputación) | No | Sí | Sí |
| Envío autenticado de usuarios (MSA, SMTP AUTH) | No | Opcional | Sí |
| Buzones, IMAP o POP3 | No | No | Sí |
| Antispam y antivirus | No | Opcional | Habitual |

**Conclusión técnica.** Escribir un **receptor** SMTP correcto para un alcance controlado es abordable en un proyecto universitario. Escribir un **MTA completo** con entrega saliente fiable, rebotes correctos, reputación e interoperabilidad es un trabajo de años en los productos existentes. Escribir además **IMAP** es otro proyecto de magnitud similar: IMAP es un protocolo con estado y muy extenso. No se afirma que un desarrollo propio vaya a ser más seguro ni más completo que Postfix: Postfix tiene décadas de endurecimiento y auditoría pública.

### 2.2 Factores de viabilidad

| Factor | Análisis |
|---|---|
| **Complejidad de SMTP** | El núcleo (EHLO, MAIL, RCPT, DATA, RSET, NOOP, QUIT, VRFY con 252) es pequeño. La dificultad está en los **bordes**: CRLF estrictos, líneas largas, *dot-stuffing*, *pipelining*, límites, tiempos de espera, STARTTLS, el *SMTP smuggling* (§6) y la responsabilidad del `250`. |
| **Mínimo para demostrar** | Recepción en un puerto de laboratorio, validación de destinatarios, almacenamiento atómico, análisis básico, retención, liberación autorizada, entrega local y trazabilidad en IncideSec. |
| **Uso empresarial** | Recepción pública en el puerto 25, TLS con certificado público, SPF, DKIM y DMARC, límites y protección contra abuso, alta disponibilidad, monitorización, copias, rotación de registros, actualizaciones de seguridad y soporte. |
| **Entregabilidad** | Solo afecta si el servidor **envía** a Internet. Requiere una IP con buena reputación, PTR, SPF y DKIM propios. Desde una red doméstica suele ser **inviable**: muchos ISP bloquean el puerto 25 y las IP residenciales están en listas negras. **POR VERIFICAR** con el ISP del estudiante. |
| **Recepción externa desde la laptop** | Requiere una IP pública alcanzable en el puerto 25, un MX apuntando a ella y que el ISP no filtre el 25 **entrante**. Una laptop tras NAT doméstico con IP dinámica no cumple esto sin un reenvío de puertos o un servicio intermedio. Cloudflare Tunnel está pensado para HTTP: su uso con SMTP **no** se ha verificado y no debe presuponerse (**POR VERIFICAR** en la documentación oficial). |
| **Mantenimiento** | Un servidor expuesto exige parches, vigilancia de abusos y respuesta a incidentes. Un código propio no recibe avisos de seguridad de una comunidad. |
| **Compatibilidad con clientes** | Los MTA remitentes son muy variados. Hay que aceptar lo que RFC 5321 permite y rechazar con códigos correctos lo que no. |
| **Pérdida y duplicación** | El `250` tras `DATA` obliga a tener el mensaje en almacenamiento estable **antes** de responder. Si el servidor cae entre guardar y responder, el remitente reintenta y llega un **duplicado** (es aceptable: «al menos una vez»). Responder `250` antes de guardar puede **perder** el mensaje (no es aceptable). |
| **Riesgo académico** | Prometer «un servidor de correo» y entregar un receptor de laboratorio. Mitigación: declarar los niveles de §4 y defender solo el nivel alcanzado y validado. |
| **Tiempo relativo** | Orden de esfuerzo estimado, no medido: receptor de laboratorio (bajo-medio) < cola, retención y liberación (medio) < entrega LMTP/Maildir (medio) < TLS, SPF, DKIM y DMARC con bibliotecas (medio) < recepción pública endurecida (alto) < entrega saliente con reputación (muy alto) < IMAP propio (muy alto). |
| **Reutilización de IncideSec** | Alta en el **canal con el backend**: el contrato de `/api/ingesta/correo`, las órdenes y las políticas ya existe y está probado (§5). Baja en el gateway: el adaptador y el Lua dependen de Postfix y de Rspamd. |

## 3. Arquitectura candidata

### 3.1 Componentes que necesitaría una implementación propia

| # | Componente | Responsabilidad | Mínimo para el laboratorio | Proceso |
|---|---|---|---|---|
| 1 | Listener TCP | Aceptar conexiones, aplicar límites por IP y globales, entregar cada socket a una sesión | Sí | Núcleo |
| 2 | Servidor SMTP (sesión) | Saludo, lectura de líneas, respuestas, tiempos de espera | Sí | Núcleo |
| 3 | Máquina de estados SMTP | Permitir solo las transiciones válidas (§3.3) | Sí | Núcleo |
| 4 | Parser de comandos | Analizar `MAIL FROM:<…> [parámetros]` y `RCPT TO:<…>` con la gramática de RFC 5321 §4.1 | Sí | Núcleo |
| 5 | Validación de destinatarios | Aceptar solo los dominios y buzones configurados; si no, `550` (antirrelay) | Sí | Núcleo |
| 6 | Recepción y almacenamiento temporal | Leer `DATA` en streaming hasta `CRLF.CRLF`, quitar el *dot-stuffing*, imponer el tamaño máximo, escribir en un archivo temporal y confirmar en disco | Sí | Núcleo |
| 7 | Parser de contenido y MIME | Extraer cabeceras, `Message-ID`, asunto, partes y adjuntos (solo metadatos y huellas) | Sí | Núcleo o aislado |
| 8 | Autenticación del remitente | SPF, DKIM y DMARC | Nivel 2 o 3 | Núcleo |
| 9 | Motor de políticas | Aplicar las políticas publicadas desde IncideSec (ENTREGAR, ADVERTIR, RETENER, RECHAZAR, DIFERIR) | Sí | Núcleo |
| 10 | Motor de análisis | Puntuación y señales (reglas, listas, opcionalmente el clasificador de IA existente) | Básico | Núcleo; la IA sería una llamada externa |
| 11 | Cola persistente | Estados del mensaje y por destinatario, con transiciones atómicas | Sí | Núcleo |
| 12 | Retención | Estado `RETENIDO` sin intentos de entrega | Sí | Núcleo |
| 13 | Liberación | Transición `RETENIDO → PENDIENTE_ENTREGA` solo por orden autorizada | Sí | Núcleo |
| 14 | Servicio de entrega | LMTP, Maildir o reenvío SMTP al siguiente salto, con reintentos | Sí (local) | Núcleo (worker) |
| 15 | Integración con el backend | Eventos, órdenes, políticas y contenido por HTTPS | Sí | Núcleo (worker) |
| 16 | Auditoría | Rastro inmutable de decisiones y órdenes. Hoy vive en IncideSec (`eventos_auditoria`); el servidor solo registra localmente | Sí | IncideSec + registro local |
| 17 | Logs | Registro estructurado sin contenido del mensaje ni secretos | Sí | Núcleo (journal) |
| 18 | API de administración | Estado de la cola y salud, **solo en loopback** | Opcional | Núcleo |
| 19 | Consulta de buzones | IMAP/POP3 o visor | Solo si se decide (§4.3) | **Separado** |
| 20 | Recuperación y reintento | Al arrancar, recorrer la cola, reanudar estados intermedios y limpiar temporales | Sí | Núcleo |

### 3.2 Un proceso modular, no microservicios

**Propuesta (no decidida).** Un **único daemon** `incidesec-smtp`, modular por dentro (paquetes por responsabilidad, como el backend), con hilos o tareas para la sesión SMTP, la entrega y la integración. Motivos:
- la cola, la retención y la entrega comparten el mismo estado: separarlas en procesos exigiría un protocolo interno y más fallos parciales;
- un solo despliegue es más fácil de probar y defender.

**Aislamiento recomendado, por seguridad y no por estética:**
- el daemon corre con un **usuario propio sin shell** y no como root;
- la consulta de buzones, si existe, va **aparte**;
- el análisis de contenido no confiable (MIME y HTML) puede ir en un subproceso con límites de memoria y tiempo. Esta separación es **opcional** y se decide en `../MODULOS/18_SERVIDOR_SMTP_PROPIO/02_ALTERNATIVAS_ARQUITECTONICAS.md` §5.

**Relación con el backend.** IncideSec sigue siendo un **monolito modular** (un JAR, 11 paquetes). El servidor SMTP es un **sistema externo** que habla con él por HTTPS, igual que hoy el adaptador del entorno A. Que exista otro proceso no convierte el backend en microservicios. El servidor SMTP **no** se mete dentro del JAR: tendría otro ciclo de vida, expondría el puerto 25 al proceso que tiene la base de datos y haría que un fallo de SMTP afectara a la web.

```mermaid
flowchart LR
  subgraph B["Entorno B: laptop Ubuntu (PROPUESTA)"]
    L[Listener TCP] --> S[Sesión SMTP + máquina de estados]
    S --> V[Validación de destinatarios]
    S --> A[Recepción DATA a archivo temporal]
    A --> P[Parser MIME + análisis + políticas]
    P --> Q[(Cola persistente)]
    Q --> E[Entrega: LMTP, Maildir o SMTP]
    Q <--> I[Worker de integración]
  end
  I -- "HTTPS: eventos, órdenes, políticas, contenido" --> BE["Backend IncideSec (monolito modular)"]
  BE --> DB[(PostgreSQL)]
  E --> MB["Buzón (opción por decidir)"]
```

### 3.3 Máquina de estados SMTP (núcleo)

```mermaid
stateDiagram-v2
  [*] --> SALUDO: conexión aceptada / 220
  SALUDO --> LISTO: EHLO o HELO / 250
  LISTO --> LISTO: STARTTLS / 220, búfer vaciado y estado reiniciado (exige nuevo EHLO)
  LISTO --> TRANSACCION: MAIL FROM válido / 250
  TRANSACCION --> CON_DESTINATARIOS: RCPT TO aceptado / 250
  TRANSACCION --> TRANSACCION: RCPT TO rechazado / 550
  CON_DESTINATARIOS --> CON_DESTINATARIOS: otro RCPT TO / 250 o 550
  CON_DESTINATARIOS --> DATOS: DATA / 354
  DATOS --> LISTO: CRLF.CRLF y mensaje guardado / 250 (o 4xx/5xx)
  TRANSACCION --> LISTO: RSET / 250
  CON_DESTINATARIOS --> LISTO: RSET / 250
  LISTO --> [*]: QUIT / 221
```

- Un comando fuera de orden recibe `503 5.5.1 Bad sequence of commands`.
- Una sintaxis incorrecta recibe `501`; un comando desconocido, `500` o `502`.
- `DATA` sin ningún `RCPT` aceptado recibe `554` (o `503`).
- Varios errores seguidos o un tiempo de espera vencido cierran la conexión con `421`.

### 3.4 Dónde se decide: durante la sesión o después de la cola

| Momento | Ventaja | Inconveniente |
|---|---|---|
| **Durante la sesión (antes del `250`)** | Se puede rechazar con 5xx sin generar rebotes (no hay backscatter). Así funciona hoy el entorno A (milter). | El análisis alarga la sesión. Si el motor falla hay que decidir entre 4xx (fallo cerrado) y aceptar (fallo abierto). |
| **Después de la cola** | Sesión corta; se puede analizar con más calma. | Ya no se puede rechazar: solo retener, entregar o descartar. Rechazar después obligaría a rebotar. |

**Recomendación técnica (DECISIÓN PENDIENTE):**
- validar destinatarios, tamaño y sintaxis durante la sesión;
- aplicar las políticas con un **archivo de políticas en caché local**, como hace hoy el Lua, y **sin** llamar al backend dentro de la sesión SMTP; así una caída de IncideSec no bloquea el correo;
- RECHAZAR y DIFERIR se aplican tras `DATA`, antes del `250`; RETENER y ENTREGAR se aplican después de guardar.

## 4. Decisiones pendientes (resumen)

El análisis detallado de cada alternativa está en `../MODULOS/18_SERVIDOR_SMTP_PROPIO/02_ALTERNATIVAS_ARQUITECTONICAS.md`. **No se elige ninguna en este documento.** La recomendación fundada, con versiones y licencias, está en `../MODULOS/18_SERVIDOR_SMTP_PROPIO/07_PROPUESTA_DECISIONES_DP_SMTP.md` (2026-11-19, pendiente de aprobación).

| ID | Decisión | Opciones | Orientación técnica (no vinculante) |
|---|---|---|---|
| DP-SMTP-01 | Lenguaje | Java 21; Python 3; otra | Java 21 favorece la coherencia con el backend; Python, la rapidez del prototipo. Ver 18/02 §1. |
| DP-SMTP-02 | Protocolo: biblioteca o manual | Biblioteca SMTP de servidor; implementación manual del protocolo; híbrido | Manual el núcleo didáctico **solo** si se acompaña de pruebas de borde exhaustivas. Ver 18/02 §2. |
| DP-SMTP-03 | Almacenamiento de la cola | Sistema de archivos; SQLite; PostgreSQL propio; la base de IncideSec | **No** la base de IncideSec (acoplamiento y riesgo). Ver 18/02 §3. |
| DP-SMTP-04 | Entrega final | Dovecot (LMTP); Maildir propio sin IMAP; reenvío SMTP a un servidor de buzones existente; IMAP propio | IMAP propio desaconsejado por magnitud. Ver 18/02 §4. |
| DP-SMTP-05 | Integración con IncideSec | Reutilizar el contrato actual; ampliar el contrato; contrato nuevo | Reutilizar y ampliar lo mínimo. Ver §5 y 18/02 §6. |
| DP-SMTP-06 | Puerto 25 sin root | `CAP_NET_BIND_SERVICE`; activación por socket de systemd; puerto alto con redirección | Ver 18/04 §4. |
| DP-SMTP-07 | Fallo del motor de políticas | Fallo cerrado (4xx); fallo abierto (aceptar) | El entorno A usa `milter_default_action = tempfail` (fallo cerrado). |
| DP-SMTP-08 | Herramientas de prueba en Ubuntu | Solo biblioteca estándar; clientes de prueba externos | Cualquier herramienta nueva requiere justificación y aprobación (`../MODULOS/15_INFRAESTRUCTURA/LINUX_LAPTOP/03_SERVICIOS_Y_CONFIGURACION.md` §3). |
| DP-SMTP-09 | Nivel objetivo para la defensa | Laboratorio; demostración; recepción externa | Ver `../MODULOS/18_SERVIDOR_SMTP_PROPIO/01_REQUISITOS_Y_ALCANCE.md` §3. |

## 5. Reutilización del contrato del backend (hallazgo verificable)

El backend ya recibe eventos de correo de **cualquier** gateway que presente una clave de la fuente CORREO. El contrato no exige Postfix:

| Endpoint (verificado en el código) | Uso posible desde el servidor propio |
|---|---|
| `POST /api/ingesta/correo` (`integraciones/web/IngestaController.java:43`) | Eventos FILTRADO y ENTREGA. `CorreoNormalizador` acepta como identificador de cola cualquier `[A-Za-z0-9._-]{1,160}` (`ID_SMTP`, `integraciones/servicio/CorreoNormalizador.java:45`). **Corregido el 2026-11-19:** eso solo vale para la ingesta. Las órdenes y el contenido exigen `[0-9A-Za-z]{6,20}`: `OrdenCorreoService.java:44`, `ContenidoCorreoService.java:44` y el CHECK de `ordenes_correo` en V8. Por eso el identificador propio debe tener **20 alfanuméricos**. Detalle en `../MODULOS/18_SERVIDOR_SMTP_PROPIO/09_COMPATIBILIDAD_CONTRATOS_INCIDESEC.md`. |
| `GET /api/ingesta/correo/politicas` y `POST …/{id}/resultado` (`GatewayPoliticasController.java:28–42`) | Descargar las políticas y confirmar su aplicación. |
| `GET /api/ingesta/correo/ordenes` y `POST …/{id}/resultado` (`GatewayOrdenesController.java:24–38`) | Tirar las órdenes LIBERAR y RETENER aprobadas y confirmarlas. |
| `GET /api/ingesta/correo/ordenes/contenido` y `POST …/contenido/{id}` (`ContenidoCorreoController.java:51–56`) | Servir el contenido de un retenido bajo demanda. |

**Acoplamientos semánticos que habría que resolver:**
- los campos `accionRspamd`, `puntuacionRspamd` y `simbolosRspamd` llevan el nombre de Rspamd;
- la liberación directa (V9) compara un tope con el **puntaje de Rspamd** (`ESTADO_ACTUAL.md` §0.S20).

Un motor propio puede rellenar esos campos con su propio análisis, pero eso cambia su significado. **DECISIÓN PENDIENTE:** reutilizarlos y documentar el cambio de significado, o ampliar el contrato con campos neutrales. Esto sería un cambio de código del backend y no se hace en esta fase.

## 6. Controles de seguridad imprescindibles

| Riesgo | Control | Prueba (18/05) |
|---|---|---|
| Open relay | Aceptar `RCPT` solo para dominios y buzones configurados; nunca reenviar a dominios externos sin autenticación | P-RELAY-01 a 03 |
| Inyección STARTTLS | Vaciar el búfer de entrada al negociar TLS y reiniciar el estado | P-TLS-03 |
| SMTP smuggling | Aceptar como fin de datos **solo** `CRLF.CRLF`. Rechazar o normalizar LF o CR sueltos (RFC 5321 §2.3.8 y §4.1.1.4) | P-SMUG-01 |
| Agotamiento de recursos | Límites de conexiones globales y por IP, tiempos de espera (RFC 5321 §4.5.3.2), tamaño máximo (`SIZE`, RFC 1870), destinatarios por mensaje, longitud de línea (§4.5.3.1) | P-LIM-01 a 05 |
| Pérdida de mensajes | `fsync` del archivo y del directorio y transición atómica **antes** de responder `250` | P-PERS-01 a 04 |
| Contenido malicioso | No ejecutar ni abrir adjuntos; analizar con límites; el contenido nunca va a registros; visor seguro en IncideSec (ya existe: `VisorCorreoDialog`, D-GW-14) | P-MIME-03 |
| Aislamiento entre organizaciones | El dominio destinatario decide la organización; la clave de cada fuente solo ve su organización (ya en el backend: `AutenticadorColector`) | P-ORG-01 |
| Secretos | Claves por variable de entorno o `EnvironmentFile` 0600, nunca en el repositorio ni en registros | P-SEC-01 |
| Privilegios | Usuario sin shell, sin root, con endurecimiento de systemd | P-SYS-01 |

## 7. Normas aplicables

Lista con la distinción entre obligatorio y opcional en `../MODULOS/18_SERVIDOR_SMTP_PROPIO/04_PROTOCOLOS_Y_SEGURIDAD.md` §1.

Núcleo:
- RFC 5321 (SMTP), RFC 5322 (formato), RFC 2045 a 2049 (MIME), RFC 3207 (STARTTLS), RFC 1870 (SIZE), RFC 3463 (códigos ampliados);
- RFC 7208 (SPF), RFC 6376 (DKIM), RFC 7489 (DMARC);
- RFC 2033 (LMTP), RFC 9051 (IMAP), RFC 1939 (POP3);
- RFC 5598 (arquitectura).

**POR VERIFICAR antes de implementar:** el grupo IETF EMAILCORE trabaja en revisiones de RFC 5321 y 5322 («5321bis» y «5322bis»), y DMARC tiene una revisión («DMARCbis»). Hay que comprobar en <https://www.rfc-editor.org> si ya tienen número de RFC y qué cambian.

## 8. Orden recomendado (condicionado a decisiones y autorización)

1. Instalar Ubuntu y registrar la bitácora (`../MODULOS/15_INFRAESTRUCTURA/LINUX_LAPTOP/01_BITACORA_INSTALACION.md`).
2. Resolver DP-SMTP-01, 02, 03, 04 y 09.
3. Implementar el **nivel 1**: receptor en loopback, máquina de estados y parser con pruebas de borde, y almacenamiento atómico.
4. Implementar la cola con retención y liberación locales, y la entrega local según DP-SMTP-04.
5. Integrar con IncideSec usando el contrato existente en `Incidesec_test`.
6. Añadir STARTTLS, SPF, DKIM y DMARC; probar los límites y el *smuggling*.
7. Pasar al nivel 2 (demostración reproducible) solo con los criterios de `18/01` §3.
8. Valorar el nivel 3 (recepción externa) solo con IP pública, MX y aprobación. El entorno A sigue siendo el gateway operativo mientras tanto.

Plan con criterios de salida: `../MODULOS/18_SERVIDOR_SMTP_PROPIO/05_PLAN_IMPLEMENTACION_Y_VALIDACION.md`.
