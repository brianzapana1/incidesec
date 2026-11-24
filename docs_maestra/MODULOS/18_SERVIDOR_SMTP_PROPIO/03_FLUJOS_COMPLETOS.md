# 18 — Flujos completos (PROPUESTOS)

> **Actualización del 2026-11-20:** la fase **F1** (recepción local sin persistencia) está **IMPLEMENTADA y PROBADA EN WINDOWS**. Su flujo real, con clases y métodos existentes, está en **§6**. Las secciones §1 a §5 siguen siendo **propuesta**. En particular, el `250` tras DATA y todo lo posterior a C-07 **no** existen en F1.
>
> **ESTADO: DISEÑO / PROPUESTA — NO IMPLEMENTADO (§1 a §5).** Este documento describe **cómo funcionaría** el servidor propio. No hay clases, métodos ni archivos reales del servidor: los nombres de componentes son **provisionales**. Los únicos elementos reales son los del backend de IncideSec, citados con ruta. Ningún diagrama de este documento es evidencia de implementación. El flujo real del gateway existente está en `../14_GATEWAY_SMTP_LINUX/03_FLUJOS_COMPLETOS.md` y **no se mezcla** con este.

## 0. Tipos de comunicación

| Marca | Tipo | Ejemplo |
|---|---|---|
| **[SMTP]** | Comandos y respuestas del protocolo sobre TCP, entre el MTA remitente y el servidor | `RCPT TO:<ana@empresa.test>` → `250 2.1.5 OK` |
| **[INT]** | Llamada interna dentro del daemon propuesto (entre componentes del mismo proceso) | sesión → validador de destinatarios |
| **[FS]** | Operación sobre el sistema de archivos de la cola | `write` + `fsync` + `rename` |
| **[HTTP]** | Petición HTTPS entre el daemon y el backend de IncideSec (contrato **existente**) | `POST /api/ingesta/correo` |
| **[SQL]** | Consulta del **backend** a PostgreSQL. El daemon **nunca** ejecuta SQL contra la base de IncideSec. | `INSERT … ON CONFLICT DO NOTHING` en `senales` |
| **[DNS]** | Consulta DNS | MX, TXT (SPF), TXT de DKIM y `_dmarc` |

## 1. Flujo general

El orden propuesto por el estudiante se ajusta en un punto, que el análisis técnico justifica:
- la **validación de destinatarios** ocurre **antes** de recibir el contenido (en `RCPT TO`);
- el **análisis** ocurre **después** de recibirlo pero **antes** del `250`, para poder rechazar sin rebote;
- el mensaje se guarda **antes** de aplicar RETENER o ENTREGAR.

```mermaid
sequenceDiagram
  autonumber
  participant R as MTA remitente
  participant DNS as DNS
  participant S as Sesión SMTP (propuesta)
  participant V as Validador destinatarios
  participant A as Recepción DATA
  participant P as Análisis + políticas (caché)
  participant Q as Cola (FS)
  participant E as Entrega
  participant I as Worker integración
  participant B as Backend IncideSec
  participant DB as PostgreSQL
  R->>DNS: [DNS] MX empresa.test
  DNS-->>R: mx.empresa.test
  R->>S: [SMTP] conexión TCP
  S-->>R: 220 mx.empresa.test ESMTP
  R->>S: EHLO remitente.test
  S-->>R: 250-… SIZE, STARTTLS, 8BITMIME, ENHANCEDSTATUSCODES, PIPELINING
  R->>S: MAIL FROM:x@remitente.test SIZE=12345
  S-->>R: 250 2.1.0 OK (o 552 si supera el tamaño)
  R->>S: RCPT TO:ana@empresa.test
  S->>V: [INT] ¿dominio y buzón aceptados?
  V-->>S: sí, organización = O1
  S-->>R: 250 2.1.5 OK (o 550 5.1.1 / 550 5.7.1 si es relay)
  R->>S: DATA
  S-->>R: 354
  R->>A: contenido … CRLF.CRLF
  A->>Q: [FS] tmp/id + fsync
  A->>P: [INT] cabeceras, MIME, SPF/DKIM/DMARC, políticas
  P->>DNS: [DNS] TXT SPF, DKIM, _dmarc
  P-->>A: decisión (ENTREGAR, ADVERTIR, RETENER, RECHAZAR o DIFERIR)
  alt RECHAZAR o DIFERIR
    A->>Q: [FS] borrar tmp/id (no se acepta)
    A-->>R: 550 5.7.1 / 451 4.7.1
  else ENTREGAR, ADVERTIR o RETENER
    A->>Q: [FS] rename tmp/id → cola/id + estado + fsync dir
    A-->>R: 250 2.0.0 OK queued as id
  end
  Q->>I: [INT] evento FILTRADO pendiente (outbox)
  I->>B: [HTTP] POST /api/ingesta/correo
  B->>DB: [SQL] insertar señal si nueva
  B-->>I: 200 {resultados: REGISTRADA o DUPLICADA}
  opt ENTREGAR o ADVERTIR
    Q->>E: [INT] entregar id
    E-->>Q: entregado, o fallo temporal (reintento)
    Q->>I: evento ENTREGA → [HTTP] POST /api/ingesta/correo
  end
```

## 2. Conexiones, una por una

Formato:
1. **Origen**;
2. **Destino**;
3. **Datos enviados**;
4. **Motivo**;
5. **Respuesta**;
6. **Después**;
7. **Errores**;
8. **Resultado**.

### C-01. El remitente localiza el servidor [DNS]

1. MTA remitente.
2. DNS del dominio destino.
3. Consulta MX de `empresa.test`.
4. Saber a qué host conectarse.
5. Lista de MX con preferencias, o ninguno, en cuyo caso se usa el A/AAAA (RFC 5321 §5.1).
6. Conecta al de menor preferencia.
7. Sin respuesta DNS: el remitente reintenta más tarde.
8. Dirección IP del servidor.

**En N1 y N2 no hay DNS:** el cliente de prueba se conecta directamente a `127.0.0.1:<puerto>`.

### C-02. Conexión y saludo [SMTP]

1. MTA remitente.
2. Listener TCP propuesto.
3. SYN TCP.
4. Abrir la sesión.
5. Si hay capacidad: `220 <nombre> ESMTP`. Si supera el límite global o por IP: `421 4.7.0 Too many connections` y cierre.
6. La sesión pasa al estado SALUDO (`ARQUITECTURA/02` §3.3).
7. Un cliente que habla antes del saludo (*early talker*) puede marcarse como sospechoso (opcional).
8. Socket por sesión.

### C-03. EHLO y extensiones [SMTP]

1. Remitente.
2. Sesión.
3. `EHLO <dominio>`.
4. Identificarse y conocer las extensiones.
5. `250-` en varias líneas: `SIZE <máx>`, `8BITMIME`, `PIPELINING`, `ENHANCEDSTATUSCODES` y `STARTTLS` (si no está ya en TLS).
6. Estado LISTO.
7. Argumento ausente: `501`.
8. Capacidades negociadas.

### C-04. STARTTLS (opcional en N1, exigido en N2) [SMTP]

1. Remitente.
2. Sesión.
3. `STARTTLS`.
4. Cifrar el canal.
5. `220 2.0.0 Ready to start TLS`. Después, el *handshake* TLS.
6. **Se vacía el búfer de entrada y se reinicia el estado.** El cliente debe repetir `EHLO`. Es la defensa contra la inyección STARTTLS.
7. Fallo del *handshake*: se cierra la conexión. Si ya está en TLS: `503`.
8. Sesión cifrada. Se registran el protocolo y la suite, nunca las claves.

### C-05. MAIL FROM [SMTP]

1. Remitente.
2. Sesión y parser.
3. `MAIL FROM:<ruta-inversa> [SIZE=n] [BODY=8BITMIME]`.
4. Declarar el remitente del sobre.
5. `250 2.1.0`. Con `SIZE` mayor que el máximo: `552 5.3.4`. Con sintaxis inválida: `501 5.1.7`. Si falta EHLO: `503 5.5.1`.
6. Estado TRANSACCION. Se guarda la ruta inversa; `<>` está permitida, porque es la de los rebotes.
7. Más de 256 caracteres de ruta (RFC 5321 §4.5.3.1.3): `501`.
8. Remitente del sobre registrado en memoria.

### C-06. RCPT TO y antirrelay [SMTP] + [INT]

1. Remitente.
2. Sesión → validador [INT].
3. `RCPT TO:<buzon@dominio>`.
4. Saber si se acepta ese destinatario.
5. Validador: dominio en la lista de dominios protegidos **y** buzón existente (o comodín de dominio, si se decide así). Devuelve la organización.
6. Aceptado: `250 2.1.5`. Se acumula, hasta el máximo de destinatarios.
7. Dominio ajeno: `550 5.7.1 Relaying denied`. Buzón inexistente: `550 5.1.1`. Demasiados: `452 4.5.3`.
8. Lista de destinatarios con su organización. **Un mensaje con destinatarios de dos organizaciones** se divide en una copia lógica por organización. **DECISIÓN PENDIENTE**: alternativamente, se acepta solo la primera organización y se responde `452` al resto, para que el remitente lo reenvíe aparte.

### C-07. DATA y recepción [SMTP] + [FS]

1. Remitente.
2. Recepción.
3. `DATA`, `354` y después el contenido línea a línea.
4. Transferir cabeceras y cuerpo.
5. — (la respuesta llega en C-09).
6. Lectura en streaming:
   - se quita el punto inicial duplicado;
   - se cuenta el tamaño;
   - se escribe en `tmp/<id>`;
   - al llegar `CRLF.CRLF`, se hace `fsync`.
7. Algunos errores:
   - tamaño excedido: se sigue leyendo hasta el final sin guardar y se responde `552`;
   - línea de más de 1000 octetos: `500` o rechazo;
   - LF o CR suelto: se aplica la regla anti-*smuggling* (`04` §2.3);
   - tiempo de espera: `421` y se borra el temporal.
8. Archivo temporal completo y en disco. **Todavía no hay `250`.**

### C-08. Análisis y políticas [INT] + [DNS]

1. Recepción.
2. Analizador y motor de políticas.
3. Ruta del temporal, sobre, IP y HELO.
4. Decidir.
5. Pasos:
   - **(a)** MIME con biblioteca: Message-ID, From, Subject, partes y adjuntos (tipo, tamaño y SHA-256);
   - **(b)** SPF (IP + MAIL FROM), DKIM (firmas) y DMARC (alineación con From) [DNS];
   - **(c)** puntuación del motor propio;
   - **(d)** políticas de la organización, leídas de la **caché local** descargada en C-14 y en orden de prioridad, igual que el Lua actual;
   - **(e)** la primera que coincide fija la acción.
6. Decisión con el código y la versión de la política.
7. Un error al analizar o una caché ilegible aplican la regla de fallo de DP-SMTP-07. Con fallo cerrado: `451 4.3.0` y se borra el temporal; el remitente reintenta.
8. Acción y metadatos del análisis.

### C-09. Respuesta final y aceptación [SMTP] + [FS]

1. Recepción.
2. Remitente y cola.
3. Según la decisión:
   - **RECHAZAR:** se borra el temporal y se responde `550 5.7.1`;
   - **DIFERIR:** se borra el temporal y se responde `451 4.7.1`;
   - **ENTREGAR, ADVERTIR o RETENER:**
     1. si es ADVERTIR, se añade la cabecera;
     2. se añade `Received:`;
     3. `rename tmp/<id> → cola/<id>`;
     4. se escribe el estado (`PENDIENTE_ENTREGA` o `RETENIDO`) y se encola el evento en el *outbox*;
     5. `fsync` del directorio;
     6. se responde `250 2.0.0 OK queued as <id>`.
4. Asumir la responsabilidad solo con el mensaje en disco.
5. —
6. Estado LISTO: admite otro `MAIL` o `QUIT`.
7. Una caída **antes** del `rename` no deja mensaje aceptado: el remitente no recibió `250` y reintenta. Una caída **entre** el `fsync` y el envío del `250`: el mensaje está guardado, el remitente reintenta y llega un **duplicado** (aceptable, `04` §3).
8. Mensaje en la cola con identificador propio `<id>`. Debe cumplir `[0-9A-Za-z]{6,20}` para que las órdenes y el contenido funcionen (`OrdenCorreoService.java:44`, `ContenidoCorreoService.java:44` y el CHECK de `ordenes_correo`). La ingesta admite más (`ID_SMTP`, 1–160), pero no basta. Se propone un identificador de 20 caracteres (`09` §2). *Corregido el 2026-11-19.*

### C-10. Informe a IncideSec [HTTP] + [SQL]

1. Worker de integración.
2. `POST /api/ingesta/correo` (`integraciones/web/IngestaController.java:43`). **Existe y está probado** (`CorreoIngestaIT`).
3. Lote `LoteCorreoRequest` (`idempotenciaClave` ≤ 180 y hasta 100 eventos), cabecera `X-Incidesec-Api-Key` (clave INGESTA) y evento FILTRADO con `smtpQueueId = <id>`, destinatario, acción efectiva y resultados SPF, DKIM y DMARC.
4. Trazabilidad.
5. Backend:
   - `AutenticadorColector` valida la clave y obtiene la organización de la credencial, nunca del cuerpo;
   - `IngestaService.procesarLote` y `CorreoNormalizador` [SQL] `INSERT … ON CONFLICT DO NOTHING` en `senales` y `senales_correo`.
   Respuesta por evento: `REGISTRADA`, `DUPLICADA` o `RECHAZADA` con un motivo fijo.
6. El *outbox* marca el evento como enviado.
7. Errores:
   - 401, 403, 429, 5xx o error de red: reintento con espera creciente, sin perder nada;
   - `RECHAZADA`: se aparta con su motivo, como hace hoy el adaptador.
8. Señal en IncideSec, estado PENDIENTE. **Una señal no es un incidente.**

### C-11. Entrega local o al siguiente salto [INT] + [SMTP/LMTP]

1. Worker de entrega.
2. Destino según DP-SMTP-04: Dovecot por LMTP, Maildir o servidor de buzones por SMTP.
3. El mensaje de la cola.
4. Entrega final.
5. LMTP responde **una línea por destinatario**. SMTP responde 2xx, 4xx o 5xx.
6. Si es 2xx: estado `ENTREGADO` y evento ENTREGA (`ENTREGADO`).
7. Errores:
   - 4xx: `DIFERIDO`, con reintento y espera creciente;
   - 5xx o plazo vencido: `FALLIDO`; **no** se rebota hacia Internet en N1 y N2, solo se registra y se informa.
8. Evento ENTREGA a IncideSec (C-10). `OrdenCorreoRepositorio.entregaDespues` del backend ya calcula la entrega para una LIBERAR.

### C-12. Orden de liberación [HTTP] + [INT]

1. Una persona en IncideSec: `POST /api/correo/senales/{senalId}/liberar` (`OrdenCorreoController.java:60`). La aprueba otra persona (`…/ordenes/{id}/aprobar`) o se libera directamente en modo DIRECTA (V9).
2. Worker de integración: `GET /api/ingesta/correo/ordenes` (`GatewayOrdenesController.java:33`) con la clave ORDENES.
3. Orden `{id, tipo LIBERAR, cola <id>, destinatario}`.
4. Ejecutar la liberación autorizada.
5. El worker:
   1. comprueba el **estado real**: el mensaje existe, está `RETENIDO` y el destinatario coincide;
   2. **antes** de ejecutar, registra la orden en `ordenes-resueltas` local (idempotencia);
   3. cambia `RETENIDO → PENDIENTE_ENTREGA` de forma atómica;
   4. confirma en `POST …/ordenes/{id}/resultado` con `EJECUTADA` o `FALLIDA`.
6. C-11 entrega. `EJECUTADA` **no es entrega**: la entrega la confirma el evento ENTREGA, la misma regla del entorno A.
7. Si el mensaje no existe o no está retenido: `FALLIDA` con motivo. Si se pierde la confirmación: la vuelta siguiente reconfirma sin repetir la liberación.
8. Mensaje liberado y trazado en IncideSec (`ordenes_correo` y `eventos_auditoria`).

### C-13. Orden de retención [HTTP] + [INT]

Es igual que C-12, con `PENDIENTE_ENTREGA` o `DIFERIDO → RETENIDO`. Si ya está `ENTREGADO`, la orden resulta `FALLIDA` (`YA_ENTREGADO`).

### C-14. Sincronización de políticas [HTTP] + [FS]

1. Worker de integración.
2. `GET /api/ingesta/correo/politicas` con la clave POLITICAS.
3. Despliegues con su huella SHA-256.
4. Tener la caché local que usa C-08.
5. Despliegues pendientes.
6. El worker:
   1. comprueba la huella y el esquema;
   2. escribe la caché de forma atómica;
   3. **recarga en memoria** (sin `reload` de otro producto);
   4. confirma con `POST …/politicas/{id}/resultado`, `CONFIRMADO` o `FALLIDO`.
7. Si falla, mantiene la caché anterior y confirma `FALLIDO`.
8. Las políticas vigentes, con su versión en cada decisión.

### C-15. Contenido bajo demanda [HTTP]

1. IncideSec (`POST /api/correo/senales/{senalId}/contenido`).
2. El worker lo tira de `GET /api/ingesta/correo/ordenes/contenido` y responde con `POST …/contenido/{id}`.
3. Texto analizado y saneado, con un tamaño máximo.
4. Que una persona autorizada vea un retenido sin descargarlo.
5. El backend lo guarda **solo en memoria** (D-GW-14).
6. —
7. Si el mensaje ya no está: se responde con un error de código fijo.
8. Visor seguro en React (`VisorCorreoDialog`).

## 3. Estados del mensaje en la cola (propuesta)

```mermaid
stateDiagram-v2
  [*] --> RECIBIENDO: DATA
  RECIBIENDO --> [*]: RECHAZAR / DIFERIR / error (nunca se aceptó)
  RECIBIENDO --> RETENIDO: 250 + política RETENER
  RECIBIENDO --> PENDIENTE_ENTREGA: 250 + ENTREGAR o ADVERTIR
  RETENIDO --> PENDIENTE_ENTREGA: orden LIBERAR autorizada
  PENDIENTE_ENTREGA --> RETENIDO: orden RETENER
  PENDIENTE_ENTREGA --> ENTREGADO: 2xx del destino
  PENDIENTE_ENTREGA --> DIFERIDO: 4xx o sin conexión
  DIFERIDO --> PENDIENTE_ENTREGA: vence la espera
  DIFERIDO --> RETENIDO: orden RETENER
  DIFERIDO --> FALLIDO: 5xx o plazo máximo
  ENTREGADO --> [*]
  FALLIDO --> [*]
```

- El estado vive **por destinatario**: un mensaje con dos destinatarios puede quedar `ENTREGADO` para uno y `DIFERIDO` para el otro.
- La expiración de los `RETENIDO` (por ejemplo, borrarlos a los N días) es una **DECISIÓN PENDIENTE**. Hoy el entorno A no expira los retenidos.

## 4. Relación con los módulos de IncideSec

| Módulo del backend | Relación | ¿Cambia algo? |
|---|---|---|
| `integraciones` | Recibe eventos, sirve órdenes, políticas y contenido | No (opción A de 18/02 §6) |
| `senales` | Las señales de correo aparecen en la bandeja | No |
| `seguridad` | Claves técnicas por función (`COLECTOR_<ámbito>`) y auditoría; RBAC de los permisos `CORREO_*` | No |
| `organizaciones` | El dominio destinatario determina la organización (en el servidor); la fuente CORREO pertenece a una organización (en el backend) | La correspondencia dominio → fuente se configura en el servidor: **DECISIÓN PENDIENTE** sobre dónde se guarda |
| `incidentes`, `riesgos`, `ia` | Sin relación directa: una señal se asocia a un incidente desde la bandeja | No |

## 5. Explicación oral (borrador para la defensa)

> «El servidor propuesto recibe una conexión SMTP. Valida cada destinatario **antes** de aceptar el contenido, para no ser un relay abierto. Recibe el mensaje en un archivo temporal y lo analiza: MIME, SPF, DKIM, DMARC y las políticas que la organización publicó en IncideSec. Si la política rechaza, responde 5xx en la misma sesión y no genera rebotes. Si acepta, primero guarda el mensaje en disco y solo después responde 250, porque ese 250 significa que asumimos la responsabilidad. Un mensaje retenido no se entrega hasta que IncideSec emite una orden aprobada. El servidor tira esa orden por HTTPS, comprueba el estado real y la ejecuta una sola vez. Cada paso queda trazado en IncideSec. **Esto es un diseño: lo implementado y validado hoy es el gateway con Postfix y Rspamd en Azure.**»

## 6. Flujo IMPLEMENTADO en F1 (2026-11-20; actualizado el 2026-11-24, `6a1b793`)

> **IMPLEMENTADO y PROBADO EN WINDOWS; NO VALIDADO EN UBUNTU.** Las clases y los métodos de esta sección existen en `smtp/src/main/java/com/incidesec/smtp/`; su explicación por método está en `ARCHIVOS/01` a `05`. Solo hay comunicación **[SMTP]** sobre TCP en *loopback*: no hay [HTTP], [SQL], [DNS] ni [FS].

### 6.1 Recorrido: cliente → TCP → listener → sesión → parser → máquina de estados → respuesta

```mermaid
sequenceDiagram
  participant C as Cliente de pruebas
  participant S as ServidorSmtp
  participant SE as SesionSmtp
  participant L as LectorLineas
  participant P as Comando y RutaSmtp
  participant D as PoliticaDestinatarios
  participant LD as LectorDatos
  participant A as Aceptacion F1
  C->>S: conexión TCP a 127.0.0.1:2525
  S->>S: cupos.tryAcquire (sin cupo: 421 y cierre)
  S->>SE: hilo virtual, atender()
  SE-->>C: 220 smtp.lab.invalid ESMTP
  C->>SE: EHLO cliente.test
  SE->>L: leer(512)
  L-->>SE: Linea (contenido, excedida, finInvalido)
  SE->>P: Comando.analizar
  SE-->>C: 250 SIZE y ENHANCEDSTATUSCODES (estado LISTO)
  C->>SE: MAIL FROM
  SE->>P: RutaSmtp.analizar con FROM
  SE-->>C: 250 2.1.0 (estado TRANSACCION)
  C->>SE: RCPT TO buzon@lab.invalid
  SE->>P: RutaSmtp.analizar con TO
  SE->>D: evaluar
  D-->>SE: PERMITIDO, BUZON_DESCONOCIDO o RELAY_DENEGADO
  SE->>D: buzonCanonico (solo si PERMITIDO)
  D-->>SE: identidad canónica; un repetido no se añade
  SE-->>C: 250 2.1.5, 452 4.5.3, 550 5.1.1 o 550 5.7.1
  C->>SE: DATA
  SE-->>C: 354 (estado DATOS)
  C->>SE: líneas del mensaje y CRLF.CRLF
  SE->>LD: leer(lector, max)
  LD->>L: leer(1000) en bucle
  LD-->>SE: Mensaje (contenido, octetos, sha256, defecto)
  SE->>A: aceptar(Sobre, contenido) solo sin defecto
  A-->>SE: NO_DURABLE
  SE-->>C: 451 4.3.0 (o 552 o 550 5.6.0 según el defecto, incluido el octeto de 8 bits), estado LISTO
  C->>SE: QUIT
  SE-->>C: 221 2.0.0 Bye (estado CERRADA)
  S->>S: finally, cerrar socket y liberar cupo
```

**Explicación paso a paso:**
1. **TCP.** `ServidorSmtp.iniciar` abrió un `ServerSocket` atado a 127.0.0.1, así que una conexión desde otra máquina no llega. El hilo `smtp-aceptador` recibe la conexión en `aceptarConexiones`. Con `tryAcquire` reserva un cupo **antes** de crear el hilo; si no hay cupo, responde `421 4.7.0` y cierra.
2. **Sesión.** Cada conexión tiene su hilo virtual y su `SesionSmtp`. `atender` crea el `LectorLineas` con el plazo de la sesión y una `Espera` que, antes de **cada** lectura, fija en el socket el menor entre el tiempo de lectura y lo que le queda a la sesión (H-F1-05, desde el 2026-11-24). Luego envía el banner `220`. El estado pasa a **SALUDO**.
3. **Lectura y análisis.** Cada vuelta del bucle:
   - `LectorLineas.leer(512)` corta **solo** en CR LF;
   - `procesar` rechaza la línea larga (`500 5.5.6`) y la que trae un CR o un LF suelto (`500 5.5.2`);
   - `Comando.analizar` separa el verbo, en mayúsculas, del argumento y rechaza los caracteres de control;
   - `RutaSmtp.analizar` valida `<local@dominio>` en MAIL y RCPT.
4. **Máquina de estados.** El `switch` de `procesar` llama a `saludar`, `mail`, `rcpt` o `data`. Cada uno comprueba el estado actual y responde **503** si la secuencia es incorrecta. La tabla completa de transiciones está en `ARCHIVOS/04_SESION.md` §2.1:
   - SALUDO → LISTO con HELO o EHLO;
   - LISTO → TRANSACCION con MAIL;
   - TRANSACCION → CON_DESTINATARIOS con el primer RCPT permitido;
   - CON_DESTINATARIOS → DATOS con DATA.
5. **Antirrelay y destinatarios.** `PoliticaDestinatarios.evaluar` acepta **solo** los buzones de la lista explícita, por defecto de `lab.invalid`. Un dominio ajeno da `550 5.7.1 Relaying denied`.
   - Desde el 2026-11-24 (H-F1-01), `rcpt` pide además `buzonCanonico` y guarda en el `Sobre` la **identidad canónica** (la escritura configurada).
   - Dos escrituras del mismo buzón (`buzon@` y `BUZON@`) dan 250 las dos, pero producen **una** entrada.
   - El límite de destinatarios (`452`) solo cuenta buzones nuevos.
6. **DATA.** `LectorDatos.leer`:
   - lee líneas de hasta 1000 octetos;
   - quita el *dot-stuffing*;
   - termina **solo** en una línea `.` limpia (`CRLF.CRLF`).

   Ante un tamaño excedido, un CR o LF suelto, una línea larga o, desde el 2026-11-24, un octeto ≥ 0x80 (no se anuncia 8BITMIME, H-F1-07), **sigue leyendo** hasta esa terminación sin guardar, y la sesión responde 552 o 550 5.6.0. Así un `\n.\n` escondido nunca parte el mensaje (*smuggling*).
7. **Aceptación.** Sin defecto, `SesionSmtp.confiar` entrega el `Sobre` y el contenido a `Aceptacion`. En F1, `SIN_PERSISTENCIA_F1` devuelve `NO_DURABLE` y la sesión responde **`451 4.3.0`**: el mensaje se validó, pero **no** se acepta, porque no hay cola durable. Solo `DURABLE` (F2) produciría el `250`. La transacción se reinicia (LISTO).
8. **Cierre.**
   - QUIT da `221` y el estado CERRADA.
   - El silencio o el cliente lento dan `421 4.4.2`, como tarde al vencer el plazo de la sesión (`I-TMP-03`).
   - Diez respuestas 5xx dan `421 4.7.0`.
   - El cierre del cliente termina sin respuesta.

   En todos los casos, el `finally` de `ServidorSmtp.atender` cierra el socket y libera el cupo.
9. **Registro.** Solo el id de la conexión, el verbo, el estado, los octetos, la huella SHA-256 y el código de respuesta. **Nunca** las direcciones ni el contenido (`I-LOG-01`).

### 6.2 Qué cambia respecto a la propuesta (C-02 a C-15)

| Conexión propuesta | En F1 |
|---|---|
| C-01, DNS y MX | **No**: el cliente conecta directo a 127.0.0.1 |
| C-02, conexión y saludo | Implementada |
| C-03, EHLO | Implementada: solo anuncia `SIZE` y `ENHANCEDSTATUSCODES` |
| C-04, STARTTLS | **No**: devuelve 502 |
| C-05, MAIL FROM | Implementada, sin SPF |
| C-06, RCPT TO y antirrelay | Implementada con una lista de buzones, sin consultar IncideSec |
| C-07, DATA y recepción | Implementada en memoria, **sin** archivo temporal |
| C-08, análisis | **No** |
| C-09, respuesta final | **Solo 451**; el 250 con cola es F2 |
| C-10 a C-15 | **No** |
