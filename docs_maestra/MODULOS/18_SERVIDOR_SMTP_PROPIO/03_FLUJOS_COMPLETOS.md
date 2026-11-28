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
>
> **Nota del 2026-11-25 (F2, `730c414`):** esta sección describe F1 y se conserva. Desde F2, DATA abre un borrador antes del `354`, `Aceptacion.aceptar` y `Resultado` ya no existen, y con `--directorio-cola` hay comunicación **[FS]**. Los flujos vigentes de DATA están en §7; sin `--directorio-cola`, el resultado sigue siendo el `451` de §6.1.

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

## 7. Flujos IMPLEMENTADOS en F2: cola durable (2026-11-25, commit local `730c414`)

> **IMPLEMENTADO y PROBADO EN WINDOWS; PENDIENTE DE VALIDACIÓN UBUNTU.** Solo con `--directorio-cola`. Comunicación **[SMTP]** en *loopback* y **[FS]** en el directorio de la cola; sigue sin haber [HTTP], [SQL] ni [DNS]. Detalle, garantías y pruebas: `13_IMPLEMENTACION_F2_COLA_DURABLE.md`; métodos: `ARCHIVOS/07_COLA.md`.

### 7.1 DATA con cola

```mermaid
sequenceDiagram
  participant C as Cliente
  participant SE as SesionSmtp
  participant Q as ColaDurable
  participant B as BorradorDurable
  participant LD as LectorDatos
  participant FS as Sistema de archivos
  C->>SE: DATA
  SE->>Q: abrir con Sobre, c-n e IP
  Q->>Q: cuotas y reserva del id, synchronized
  Q->>FS: espacioUtil y crear tmp/id.eml
  Q-->>SE: Borrador
  SE-->>C: 354
  C->>SE: contenido y CRLF.CRLF
  SE->>LD: leer con borrador.salida
  LD->>B: escribe cada línea sin dot-stuffing y actualiza la SHA-256
  LD-->>SE: Mensaje sin defecto
  SE->>B: confirmar con octetos y sha256
  B->>FS: fsync del contenido, estado en tmp con fsync
  B->>FS: rename a mensajes y fsync de mensajes
  B->>FS: rename a estado, punto de aceptación, y fsync de estado
  B-->>SE: 250 2.0.0 OK queued as id
  SE-->>C: 250 2.0.0 OK queued as id
  SE->>B: close, libera la reserva
```

Pasos:
1. **[SMTP]** `DATA` en CON_DESTINATARIOS.
2. **[INT]** `SesionSmtp.data` → `ColaDurable.abrir(Sobre, sesion, ip)`: comprueba que la cola no esté cerrada, el número de mensajes, la cuota de octetos con reserva y el espacio libre; reserva un identificador nuevo.
3. **[FS]** `SistemaArchivos.crear(tmp/<id>.eml)` con `CREATE_NEW` y 0600.
4. **[SMTP]** `354`.
5. **[INT]** + **[FS]** `LectorDatos.leer(…, borrador.salida())` escribe por *streaming* y calcula la huella.
6. **[INT]** Sin defecto, `SesionSmtp.confiar` → `BorradorDurable.confirmar`.
7. **[FS]** Orden de compromiso: `fsync` del contenido; estado escrito y sincronizado en `tmp/`; `rename` del contenido a `mensajes/` y `fsync` del directorio; `rename` del estado a `estado/` (**punto de aceptación**) y `fsync` del directorio.
8. **[SMTP]** `250 2.0.0 OK queued as <id>`. Registro: `… respuesta=250 cola=<id>`.
9. **[INT]** `borrador.close()` libera la reserva.

Respuestas alternativas:

| Momento | Causa | Respuesta | Qué queda en disco |
|---|---|---|---|
| Al DATA | Cola llena o sin espacio | `452 4.3.1 Insufficient system storage` | Nada |
| Al DATA | Falla la apertura (por ejemplo, `crear`) o la cola está cerrada | `451 4.3.0 Temporary failure accepting message, try again later` | Nada |
| Tras el contenido | Tamaño, CR o LF suelto, línea larga, 8 bits o NUL | `552 5.3.4` o `550 5.6.0` | Nada (`close` → `deshacer`) |
| Tras el contenido | El disco falla al escribir (`FALLO_DESTINO`) | `451 4.3.0` | Nada |
| Tras el contenido | Falla cualquier paso del compromiso | `451 4.3.0` | Nada (`deshacer`) |
| Durante el contenido | El cliente se desconecta | Ninguna | Nada |
| Tras el compromiso | El `250` no llega al cliente | — | Un par válido: duplicado posible si reintenta |

### 7.2 Recuperación al arrancar

```mermaid
flowchart TD
  P["Principal.main con directorio de cola"] --> A["ColaDurable.abrir"]
  A --> E{"¿Subdirectorio enlazado o archivo en su lugar?"}
  E -- sí --> X3["IOException, código de salida 3"]
  E -- no --> L{"¿tryLock de cola.lock concedido?"}
  L -- no --> X3
  L -- sí --> R["recuperar"]
  R --> T["Borrar tmp"]
  T --> V["Verificar cada estado: forma, tamaño y SHA-256"]
  V --> CO["Incoherentes a corruptos"]
  V --> OK["Coherentes: aceptados y octetos"]
  CO --> H["Contenidos sin estado a huerfanos"]
  OK --> H
  H --> S["fsync de los 5 directorios y registro de la recuperación"]
  S --> SRV["ServidorSmtp.iniciar en 127.0.0.1"]
```

1. **[INT]** `Principal.main` llama a `ColaDurable.abrir(directorio, Limites, SistemaArchivos.REAL)` **antes** de abrir el puerto: ningún cliente se atiende con la cola sin recuperar.
2. **[FS]** Crea la estructura si falta (0700), rechaza los subdirectorios enlazados y toma el cerrojo de `cola.lock`.
3. **[FS]** `recuperar`: borra `tmp/`, verifica cada par, aparta los incoherentes a `corruptos/` y los contenidos sin estado a `huerfanos/`, y sincroniza los directorios.
4. **[INT]** Registra `cola: recuperacion validos=… temporales_borrados=… corruptos=… huerfanos=… ignorados=…` y los avisos.
5. Si algo falla, «No se pudo abrir la cola» y código de salida 3; el puerto no llega a abrirse.

### 7.3 Cola llena

1. **[SMTP]** `DATA`.
2. **[INT]** `ColaDurable.abrir` lanza `Aceptacion.SinEspacio` con un motivo fijo («maximo de mensajes en cola», «cuota de octetos de la cola» o «espacio libre insuficiente en el disco»).
3. **[INT]** `SesionSmtp.data` registra «DATA sin espacio en la cola: `<motivo>`» y reinicia la transacción.
4. **[SMTP]** `452 4.3.1 Insufficient system storage`, **sin** `354`. La sesión sigue en LISTO: el cliente puede enviar `NOOP`, `QUIT` u otra transacción (`F2-LIM-01`).

### 7.4 Diagrama integral F0–F2 (provisional)

> **Provisional:** resume lo que existe a `730c414`. F0 es la preparación en Ubuntu (`08_FASE_F0_Y_PRIMER_HITO.md`), sin código propio. Se rehará cuando F3 cambie el recorrido.
>
> **Sustituido el 2026-11-25 por el diagrama integral F0–F4 de §10** (con clases y métodos reales de `c7b27fc`). Se conserva como historia.

```mermaid
flowchart LR
  subgraph F0["F0, preparación"]
    U["Ubuntu, JDK 21 y Maven, declarados por el estudiante"]
  end
  subgraph F1["F1, protocolo"]
    SRV["ServidorSmtp, 127.0.0.1 y cupos"]
    SES["SesionSmtp, máquina de estados"]
    LL["LectorLineas, CRLF estricto"]
    POL["PoliticaDestinatarios, antirrelay"]
    LD["LectorDatos, dot-stuffing, límites y defectos"]
  end
  subgraph F2["F2, cola durable"]
    ACE["Aceptacion, abrir, Borrador y confirmar"]
    COLA["ColaDurable, cuotas, compromiso y recuperación"]
    FS[("tmp, mensajes, estado, corruptos y huerfanos")]
  end
  C["Cliente SMTP de laboratorio"] -- "TCP loopback" --> SRV
  U -. "compila y ejecuta, pendiente para F2" .-> SRV
  SRV --> SES
  SES --> LL
  SES --> POL
  SES --> LD
  SES --> ACE
  LD -- "streaming" --> ACE
  ACE -- "sin directorio de cola" --> F1R["451, modo F1"]
  ACE -- "con directorio de cola" --> COLA
  COLA --> FS
  COLA -- "solo tras el compromiso" --> OK250["250 queued as id"]
```

### 7.5 Qué cambia respecto a la propuesta, en F2

| Conexión propuesta | En F2 |
|---|---|
| C-07, DATA y recepción | Implementada por *streaming* a `tmp/<id>.eml`, con SHA-256 incremental |
| C-08, análisis | **No** (F4) |
| C-09, respuesta final y aceptación | **Implementada**: `250 2.0.0 OK queued as <id>` solo tras el compromiso; 451 ante cualquier fallo; 452 sin sitio. Sin cabecera `Received` (decisión F2 pendiente de revisión, `13` §12 d) |
| C-10 a C-15 | **No** (F5 y F6) |
| §3, estados del mensaje | Solo `ACEPTADO`, con la entrega `PENDIENTE` por destinatario |

## 8. Flujos IMPLEMENTADOS en F3: controles de abuso (2026-11-25, commit local `2081c45`)

> **IMPLEMENTADO y PROBADO EN WINDOWS; PENDIENTE DE VALIDACIÓN UBUNTU.** Solo **[SMTP]** e **[INT]**; no añade [FS], [HTTP], [SQL] ni [DNS]. Amenazas, límites y pruebas: `14_IMPLEMENTACION_F3_ABUSO.md`; métodos: `ARCHIVOS/02_RED.md` §1.3 a §1.5c y `ARCHIVOS/04_SESION.md` §2.3, §2.6 y §2.8.

### 8.1 Admisión de una conexión con cupo global y por IP

```mermaid
sequenceDiagram
  participant C as Cliente
  participant A as ServidorSmtp.aceptarConexiones
  participant S as Semaphore cupos
  participant M as porIp
  participant H as Hilo virtual atender
  C->>A: conexion TCP a 127.0.0.1
  A->>S: tryAcquire
  alt sin cupo global
    A-->>C: 421 4.7.0 Too many connections, try again later
  else hay cupo global
    A->>M: entrarIp con compute
    alt la IP ya tiene maxConexionesPorIp
      A->>S: release
      A-->>C: 421 4.7.0 Too many connections from your address
    else admitida
      A->>H: execute atender
      H-->>C: 220 banner
      Note over H: al terminar, salirIp y release en finally
    end
  end
```

Pasos:
1. **[SMTP]** Conexión TCP en *loopback*.
2. **[INT]** `cupos.tryAcquire()`; sin cupo, `rechazar(socket, DEMASIADAS_CONEXIONES, …)`.
3. **[INT]** `entrarIp(ip)` con `ConcurrentHashMap.compute`; si la IP está en el tope, `cupos.release()` y `rechazar(socket, DEMASIADAS_POR_IP, …)`.
4. **[INT]** Hilo virtual con `atender`; al terminar, `salirIp` (borra la entrada a 0) y `cupos.release()`.

### 8.2 Límites dentro de la sesión

| Momento | Control | Respuesta | Método |
|---|---|---|---|
| Cada línea de comando, antes de procesarla | `++comandos > maxComandosSesion` | `421 4.7.0 Too many commands, closing connection` y cierre | `SesionSmtp.atender` |
| `MAIL` en LISTO | `transacciones >= maxMensajesSesion` | `421 4.7.0 Too many messages in this session, closing connection` y cierre | `SesionSmtp.mail` |
| `DATA` aceptado, antes del `354` | `transacciones++` | — | `SesionSmtp.data` |
| Cualquier momento | `RuntimeException` inesperada | `421 4.3.0 Internal error, closing connection` | `SesionSmtp.atender` |
| Sin cambios desde F1/F2 | Errores, tiempo de lectura, duración, tamaño, cuotas | `421 4.7.0`, `421 4.4.2`, `552 5.3.4`, `452 4.3.1` | `atender`, `LectorDatos`, `ColaDurable.abrir` |

### 8.3 Qué cambia respecto a la propuesta, en F3

| Conexión propuesta | En F3 |
|---|---|
| C-02, conexión y saludo | Límite por IP **implementado** (concurrencia, no tasa) |
| C-05 a C-07 | Topes de comandos y mensajes por sesión **implementados** |
| C-08 a C-15 | Sin cambios (F4 en adelante) |

## 9. Flujos IMPLEMENTADOS en F4: análisis y políticas (2026-11-25, commit local `c7b27fc`)

> **IMPLEMENTADO y PROBADO EN WINDOWS; PENDIENTE DE VALIDACIÓN UBUNTU.** Comunicación **[INT]** y **[FS]** (lectura de `tmp/<id>.eml` y del archivo de política); sigue sin [HTTP], [SQL] ni [DNS]: el análisis **no** hace conexiones de red. Diseño, D-SMTP-F4-01 y pruebas: `15_IMPLEMENTACION_F4_ANALISIS_Y_POLITICAS.md`; métodos: `ARCHIVOS/08_ANALISIS.md`, `ARCHIVOS/09_POLITICAS.md` y `ARCHIVOS/07_COLA.md` §5.2a, §5.2b, §5.4a y §6.3.

### 9.1 Arranque con política

1. **[INT]** `Principal.main` → `Configuracion.desdeArgumentos`: `--politicas` sin `--directorio-cola` → salida 2.
2. **[FS]** `ClasificadorPoliticas.politicaDe(ruta)` → `Politica.cargar`: archivo regular sin enlaces, ≤ 256 KiB, `Properties.load` y `Politica.desde` (esquema cerrado). Error → «Politica invalida: …» y salida 2. Sin `--politicas`, `Politica.PREDETERMINADA`.
3. **[INT]** Registro `politica version=… sha256=… reglas=… predeterminada=…` y un aviso por cada `PRIORIDAD_IGUAL`.
4. **[FS]** `ColaDurable.abrir(…, new ClasificadorPoliticas(politica))` con la recuperación de F2.
5. **[INT]** `ServidorSmtp.iniciar`.

### 9.2 Final de DATA con análisis y decisión

Secuencia completa en `15_IMPLEMENTACION_F4_ANALISIS_Y_POLITICAS.md` §9.2. Resumen:
1. **[FS]** `BorradorDurable.confirmar`: `flush`, comprobación de tamaño, `fsync` y cierre de `tmp/<id>.eml`.
2. **[INT]** + **[FS]** `ClasificadorPoliticas.clasificar(tmp/<id>.eml, sobre)` → `Files.readAllBytes` → `AnalizadorMensaje.analizar` → `Politica.evaluar`.
3. RECHAZAR o DIFERIR → `deshacer()` y **[SMTP]** `550 5.7.1 Message rejected by policy` o `451 4.7.1 Message deferred by policy, try again later`; nada queda en disco.
4. ENTREGAR, ADVERTIR o RETENER → `Metadatos` con `PENDIENTE_ENTREGA` o `RETENIDO` y los atributos `analisis.*` y `decision.*`, compromiso de F2 y **[SMTP]** `250 2.0.0 OK queued as <id>`.
5. `RuntimeException` en el análisis o la evaluación → fallo cerrado: `RETENIDO`, `decision.regla=ERROR_ANALISIS`, `250`.

| Momento | Causa | Respuesta | Qué queda en disco |
|---|---|---|---|
| Arranque | Política inválida | Ninguna: el proceso sale con 2 | Nada (la cola ni se abre) |
| Tras el contenido | RECHAZAR | `550 5.7.1 Message rejected by policy` | Nada |
| Tras el contenido | DIFERIR | `451 4.7.1 Message deferred by policy, try again later` | Nada |
| Tras el contenido | ENTREGAR o ADVERTIR | `250 … queued as <id>` | Par válido con `estado=PENDIENTE_ENTREGA` |
| Tras el contenido | RETENER o fallo cerrado | `250 … queued as <id>` | Par válido con `estado=RETENIDO` |
| Tras el contenido | Falla la lectura de `tmp/` o un atributo no es válido | `451 4.3.0` | Nada (`deshacer`) |

### 9.3 Qué cambia respecto a la propuesta, en F4

| Conexión propuesta | En F4 |
|---|---|
| C-08, análisis y políticas | **Implementado** el análisis local (cabeceras, MIME, adjuntos, enlaces) y la política de laboratorio. **No** SPF, DKIM ni DMARC (F7), ni DNS |
| C-09, respuesta final | `250`, `550 5.7.1` o `451 4.7.1` según la política, antes del `250` |
| C-14, sincronización de políticas | **No**: política local de laboratorio; la sincronización con IncideSec es F5 |
| §3, estados del mensaje | `ACEPTADO` (sin clasificador), `PENDIENTE_ENTREGA` y `RETENIDO`. Ningún estado de entrega (F6) |
| C-10 a C-13 y C-15 | **No** (F5 y F6) |

## 10. Diagrama integral F0–F4 de la implementación real (2026-11-25, `c7b27fc`)

> Sustituye al provisional de §7.4. Clases y métodos reales de `c7b27fc`. F0 no tiene código: es la preparación en Ubuntu. **PROBADO EN WINDOWS; PENDIENTE DE VALIDACIÓN UBUNTU** de F2 a F4.

```mermaid
flowchart TD
  subgraph F0["F0, preparacion en Ubuntu, sin codigo"]
    UB["JDK 21, Maven, Python 3 y Git, declarados por el estudiante"]
  end
  subgraph ARR["Arranque, Principal.main"]
    CFG["Configuracion.desdeArgumentos, 17 componentes"]
    POLDE["ClasificadorPoliticas.politicaDe y Politica.cargar"]
    ABR["ColaDurable.abrir con Clasificador"]
    REC["ColaDurable.recuperar, verificar y apartar"]
    INI["ServidorSmtp.iniciar en 127.0.0.1"]
  end
  subgraph RED["F1 y F3, red"]
    ACC["ServidorSmtp.aceptarConexiones"]
    CUP{"cupos.tryAcquire y entrarIp"}
    ATE["ServidorSmtp.atender en hilo virtual"]
  end
  subgraph SES["F1 y F3, sesion"]
    SAT["SesionSmtp.atender, tope de comandos y error interno"]
    LL["LectorLineas.leer, CRLF estricto"]
    PRO["SesionSmtp.procesar, saludar, mail con tope de mensajes, rcpt"]
    PD["PoliticaDestinatarios.evaluar, antirrelay"]
    DAT["SesionSmtp.data, transacciones mas 1"]
  end
  subgraph REC2["F2, recepcion durable"]
    QAB["ColaDurable.abrir Sobre, cuotas y reserva"]
    LD["LectorDatos.leer a borrador.salida, streaming y SHA-256"]
    CONF["BorradorDurable.confirmar, fsync de tmp id.eml"]
  end
  subgraph F4["F4, analisis y politica"]
    CLA["ClasificadorPoliticas.clasificar"]
    ANA["AnalizadorMensaje.analizar, cabeceras, MIME, adjuntos y enlaces"]
    EVA["Politica.evaluar, primera regla por prioridad o predeterminada"]
  end
  subgraph FS["SistemaArchivos.REAL, directorio de la cola"]
    TMP[("tmp")]
    MSJ[("mensajes")]
    EST[("estado con PENDIENTE_ENTREGA o RETENIDO")]
    APA[("corruptos y huerfanos")]
  end
  C["Cliente SMTP de laboratorio"] -- "TCP loopback" --> ACC
  UB -. "compila y ejecuta, pendiente F2 a F4" .-> CFG
  CFG --> POLDE --> ABR --> REC --> INI
  REC -- "incoherentes" --> APA
  INI --> ACC --> CUP
  CUP -- "sin cupo" --> R421["421 4.7.0"]
  CUP -- "admitida" --> ATE --> SAT
  SAT --> LL --> PRO
  PRO --> PD
  PRO --> DAT
  SAT -- "abuso o RuntimeException" --> R421B["421 4.7.0 o 4.3.0"]
  DAT --> QAB
  QAB -- "sin espacio" --> R452["452 4.3.1"]
  QAB -- "354" --> LD
  LD --> TMP
  LD -- "defecto" --> R55X["550 5.6.0 o 552"]
  LD -- "sin defecto" --> CONF
  CONF --> CLA
  CLA -- "readAllBytes" --> TMP
  CLA --> ANA --> EVA
  EVA -- "RECHAZAR o DIFERIR, deshacer" --> RPOL["550 5.7.1 o 451 4.7.1"]
  EVA -- "ENTREGAR, ADVERTIR o RETENER" --> CONF2["Metadatos con atributos, mover y fsync de directorios"]
  CONF2 --> MSJ
  CONF2 --> EST
  CONF2 --> R250["250 2.0.0 OK queued as id"]
```

Lectura:
- **Arranque:** la política se carga y valida **antes** de abrir la cola; la cola se recupera **antes** de abrir el puerto.
- **Red:** el cupo global y el cupo por IP se comprueban en el hilo aceptador, antes de crear el hilo de la sesión.
- **Sesión:** los topes de F3 cortan con `421`; el antirrelay de F1 sigue igual.
- **Recepción:** la reserva va antes del `354`; el contenido va por *streaming* a `tmp/`.
- **F4:** la decisión se toma con el contenido ya sincronizado y antes del punto de aceptación; un rechazo no deja rastro.
- **Disco:** `estado/` es la fuente de verdad del estado de cada mensaje aceptado; la recuperación aparta lo incoherente y nunca lo borra.

## 11. Flujos IMPLEMENTADOS en F5: integración con IncideSec (2026-11-25, `fc258fb`; código leído en `a3fcdb7`)

> **IMPLEMENTADO y PROBADO EN WINDOWS con un backend SIMULADO; PENDIENTE DE VALIDACIÓN UBUNTU; SIN prueba contra el backend Spring Boot real (F8).** Diagramas de contrato y de recuperación: `18_IMPLEMENTACION_F5_INTEGRACION.md` §3 y §5 (no se repiten). Aquí, el recorrido con los métodos reales. Detalle A–J: `ARCHIVOS/10_INTEGRACION.md`.

### 11.1 Vuelta del hilo `smtp-integracion` (`Integracion.ciclo`)

```mermaid
sequenceDiagram
  participant H as Integracion.iniciar (hilo smtp-integracion)
  participant C as Integracion.canal
  participant CL as ClienteIncideSec
  participant O as Ordenes.tratar
  participant P as PoliticasRemotas.tratar
  participant E as EntregaMaildir.ejecutar
  participant OB as Outbox
  participant API as Backend /api/ingesta/correo
  loop cada intervaloMs
    H->>C: ORDENES (si tiene clave ORDENES y no esta en espera)
    C->>CL: get /ordenes
    CL->>API: GET con X-Incidesec-Api-Key ORDENES
    API-->>CL: ordenes
    C->>O: tratar(orden) y guardar ordenes/id
    C->>CL: post /ordenes/id/resultado
    H->>C: CONTENIDO
    C->>CL: get /ordenes/contenido y post /ordenes/contenido/id con contenidoDe
    H->>C: POLITICAS (si tiene clave POLITICAS)
    C->>CL: get /politicas
    C->>P: tratar(despliegue) y guardar resultados/id
    C->>CL: post /politicas/id/resultado
    H->>C: ENTREGA (si hay --buzones)
    C->>E: ejecutar
    H->>C: INGESTA (si tiene clave INGESTA)
    C->>OB: pendientes(100)
    C->>CL: post lote con idempotenciaClave
    alt 2xx
      C->>OB: confirmar o descartar por unidad
    else 400 o 413 con varias unidades
      C->>CL: un post por unidad
    else otro fallo
      C-->>C: fallos mas 1, proximo = ahora + espera con dispersion o Retry-After
    end
  end
```

### 11.2 Rechazo por política convertido en evento

```mermaid
flowchart LR
  D["SesionSmtp.data"] --> CF["BorradorDurable.confirmar"]
  CF --> CL["ClasificadorPoliticas.clasificar con ipCliente"]
  CL -- "RECHAZAR o DIFERIR" --> DH["deshacer: nada queda en mensajes ni estado"]
  DH --> OBS["ObservadorRechazos.rechazado = Outbox.rechazado"]
  OBS --> RZ[("outbox/rechazos/rid.properties, estado RECHAZADO o DIFERIDO")]
  DH --> R["550 5.7.1 o 451 4.7.1 al cliente, sin cambios aunque falle el evento"]
  RZ --> PEN["Outbox.pendientes: unidad R rid con smtpSesionId"]
  PEN --> ENV["Integracion.enviarLote"] --> CONF["Outbox.confirmar: mover a outbox/enviados/R rid.properties"]
```

### 11.3 Qué cambia respecto a la propuesta, en F5
- C-10 (informe a IncideSec): **implementado** con outbox derivado del estado (D-SMTP-F5-01), no con una tabla aparte.
- C-12/C-13 (órdenes): implementadas con comparar-y-cambiar (`ColaDurable.cambiarEstado`) e idempotencia local (`ordenes/<id>`).
- C-14 (políticas): caché durable `politicas-incidesec/` y traducción explícita; una condición no evaluable da FALLIDO.
- C-15 (contenido bajo demanda): `Integracion.contenidoDe` + `ExtractorContenido`, solo texto, lista blanca de cabeceras, SHA-256 verificado.

## 12. Flujos IMPLEMENTADOS en F6: entrega Maildir (2026-11-25, `7baa204`; código leído en `a3fcdb7`)

> **IMPLEMENTADO y PROBADO EN WINDOWS; PENDIENTE DE VALIDACIÓN UBUNTU.** Estados y liberación → entrega: `19_IMPLEMENTACION_F6_ENTREGA.md` §2 y §2.1. Detalle A–J: `ARCHIVOS/11_ENTREGA.md`.

```mermaid
flowchart TD
  EJ["EntregaMaildir.ejecutar"] --> IDS["ColaDurable.identificadores, orden alfabetico"]
  IDS --> LE["ColaDurable.leer"]
  LE --> ES{"PENDIENTE_ENTREGA o LIBERADO y toca"}
  ES -- "no" --> SIG["siguiente id"]
  ES -- "si" --> EN["EntregaMaildir.entregar"]
  EN --> INT{"tamano y SHA-256 del original coinciden"}
  INT -- "no" --> FI["entrega.n.estado FALLIDO INTEGRIDAD_FALLIDA, original conservado"]
  INT -- "si" --> BZ{"buzon con new existe"}
  BZ -- "no" --> FB["FALLIDO BUZON_INEXISTENTE"]
  BZ -- "si" --> CP["copia: Return-Path, Received, CabecerasExtra.para, X-IncideSec-Cola, neutralizar"]
  CP --> YA{"yaEntregado en new o cur"}
  YA -- "si" --> OK["ENTREGADO, sin duplicar"]
  YA -- "no" --> PUB["publicar: tmp, fsync, mover a new, fsync de new"]
  PUB -- "IOException" --> TE["temporal: entrega.intentos y entrega.siguiente = 30 s x 2 elevado a n"]
  PUB --> OK
  FI --> UNA["una sola ColaDurable.cambiarEstado con todos los entrega.n"]
  FB --> UNA
  OK --> UNA
  TE --> UNA
  UNA --> FIN{"quedan pendientes"}
  FIN -- "no y algun FALLIDO" --> EF["ENTREGA_FALLIDA"]
  FIN -- "no y ninguno" --> ED["ENTREGADO"]
  FIN -- "si" --> MISMO["mismo estado, reintento posterior; a los 8 intentos FALLIDO REINTENTOS_AGOTADOS"]
  ED --> OBE["Outbox.pendientes: unidad id.E con eventos ENTREGA"]
  EF --> OBE
```

- Una excepción no comprobada dentro de `entregar` o `copia` (cabecera extra con salto, o la de H-DOC-F5F7-01 en `a3fcdb7`) **ya no sale de `ejecutar`** desde `08c129c`: se captura por mensaje, se registra `entrega: error inesperado con <id> (<clase>); se reintentara` y la vuelta sigue con el siguiente. El mensaje problemático se reintenta en cada vuelta (H-F8-04). Una `IOException` (lectura del original o `cambiarEstado`) sí corta la vuelta (`04_PROTOCOLOS_Y_SEGURIDAD.md` §6 y §7).
- **F8:** el rombo `PENDIENTE_ENTREGA o LIBERADO y toca` es lo que mantiene fuera de la entrega a `PENDIENTE_EVALUACION`, `BLOQUEADO` y `RETENIDO` (§15).
- C-11 (entrega local): implementada solo como Maildir de laboratorio; sin LMTP, IMAP ni siguiente salto.

## 13. Flujos IMPLEMENTADOS en F7: STARTTLS y autenticación del remitente (2026-11-25, `a3fcdb7`)

> **IMPLEMENTADO y PROBADO EN WINDOWS con certificado y DNS de laboratorio; `ResolutorDns.Jndi` NO VALIDADO; PENDIENTE DE VALIDACIÓN UBUNTU.** Secuencia y estados de STARTTLS, árbol DMARC: `20_IMPLEMENTACION_F7_TLS_AUTENTICACION.md` §3 y §4. Detalle A–J: `ARCHIVOS/12_AUTENTICACION.md` y `ARCHIVOS/13_TLS_Y_SESION_F7.md`.

### 13.1 Decisión de un mensaje con autenticación

```mermaid
sequenceDiagram
  participant S as SesionSmtp.data
  participant B as BorradorDurable.confirmar
  participant K as ClasificadorPoliticas.clasificar
  participant A as Autenticador.evaluar
  participant SPF as Spf.evaluar y evaluarHelo
  participant DK as Dkim.verificar
  participant DM as Dmarc.evaluar
  participant DNS as ResolutorDns Zona o Jndi
  participant P as Politica.evaluar con resultados
  S->>B: confirmar(octetos, sha256) con Sobre.tls
  B->>K: clasificar(tmp/id.eml, sobre, ipCliente)
  K->>K: politica = fuente.get(), una vez
  K->>A: evaluar(datos, ip, MAIL FROM, HELO)
  A->>SPF: check_host con la IP del socket
  SPF->>DNS: txt, direcciones, mx, ptr
  A->>DK: verificar firmas sobre el original
  DK->>DNS: txt de s._domainkey.d
  A->>DM: evaluar(froms, spf si MAIL FROM no vacio, dominios DKIM PASS)
  DM->>DNS: tree walk de _dmarc, existe para np
  A-->>K: autenticacion.spf, dkim, dmarc y detalle
  K->>P: evaluar(analisis, sobre, spf dkim dmarc)
  P-->>K: Decision, sin resultado una condicion no se cumple
  K->>K: suelo SUELO_ANALISIS_INCOMPLETO si ENTREGAR o ADVERTIR con analisis incompleto
  alt RECHAZAR o DIFERIR
    K-->>B: 550 5.7.1 o 451 4.7.1
  else ENTREGAR, ADVERTIR o RETENER
    K-->>B: estado y atributos
    B->>B: anade autenticacion.tls si Sobre.tls no vacio, fsync y rename
    B-->>S: 250 queued as id
  end
```

### 13.2 Qué cambia respecto a la propuesta, en F7
- C-04 (STARTTLS): implementado con JSSE, TLS 1.2/1.3, oportunista u obligatorio (`530`), rechazo de texto tras STARTTLS (`554`).
- C-08 (análisis con DNS): SPF, DKIM y DMARC propios **antes** de decidir; el DNS es de laboratorio.
- La copia entregada añade `with ESMTPS` y un `Authentication-Results` propio. El defecto H-DOC-F5F7-01 en su campo `dkim=` está **corregido** desde `08c129c` (`Autenticador.ficha` y `FICHA`).
- Desde `2709d22` todo el DNS de un mensaje (SPF del MAIL FROM, SPF del HELO, DKIM y DMARC) comparte un presupuesto de 15 s y 150 consultas (`ResolutorDns.conPresupuesto`): agotado, cada consulta es `Temporal` y el resultado es `TEMPERROR`, nunca `PASS` (`ARCHIVOS/12_AUTENTICACION.md` §1.6).

## 14. Diagrama integral F0–F7 de la implementación real (2026-11-25, `a3fcdb7`)

> Sustituye como vista general al de §10 (que se conserva como estado de F4). Clases y métodos reales de `a3fcdb7`. F0 no tiene código. **PROBADO EN WINDOWS; PENDIENTE DE VALIDACIÓN UBUNTU** de F2 a F7; F5 solo con backend simulado.

```mermaid
flowchart TD
  subgraph F0["F0, preparacion en Ubuntu, sin codigo"]
    UB["JDK 21, Maven, Python 3 y Git"]
  end
  subgraph ARR["Arranque, Principal.main"]
    OPC["Opciones.separar y desdeArgumentos; Configuracion.desdeArgumentos"]
    CLI["ClienteIncideSec con claves del entorno"]
    TLS["ContextoTls.cargar, clave en INCIDESEC_SMTP_TLS_CLAVE"]
    AUT["ResolutorDns.Zona.cargar o Jndi; new Autenticador"]
    AC["Principal.abrirCola: PoliticasRemotas o politicaDe; ColaDurable.abrir con ClasificadorPoliticas"]
    REC["ColaDurable.recuperar, apartarSilencioso"]
    OBX["new Outbox y cola.observarRechazos"]
    ENT["new EntregaMaildir con Autenticador.cabecera"]
    INTG["new Integracion e iniciar"]
    INI["new ServidorSmtp con tls y tlsObligatorio; iniciar en 127.0.0.1"]
  end
  subgraph RED["F1 y F3, red"]
    ACC["ServidorSmtp.aceptarConexiones, pausa si accept falla"]
    CUP{"cupos y entrarIp"}
    ATE["ServidorSmtp.atender"]
  end
  subgraph SES["F1, F3 y F7, sesion"]
    SAT["SesionSmtp.atender"]
    PRO["procesar, saludar con STARTTLS, mail con 530, rcpt"]
    STT["SesionSmtp.starttls: pendientes, 220, SSLSocket, handshake"]
    DAT["SesionSmtp.data con Sobre.tls"]
  end
  subgraph REC2["F2, recepcion durable"]
    QAB["ColaDurable.abrir Sobre, espacio para todas las recepciones"]
    LD["LectorDatos.leer a borrador.salida"]
    CONF["BorradorDurable.confirmar"]
  end
  subgraph DEC["F4 y F7, decision"]
    CLA["ClasificadorPoliticas.clasificar con ipCliente"]
    AU2["Autenticador.evaluar: Spf, Dkim, Dmarc"]
    ANA["AnalizadorMensaje.analizar"]
    EVA["Politica.evaluar con autenticacion y suelo"]
  end
  subgraph FS["Directorio de la cola"]
    MSJ[("mensajes")]
    EST[("estado: PENDIENTE_ENTREGA, RETENIDO, LIBERADO, ENTREGADO, ENTREGA_FALLIDA")]
    OUT[("outbox: enviados, rechazos, descartados")]
    POL[("politicas-incidesec y resultados")]
    ORD[("ordenes")]
  end
  subgraph HIL["F5 y F6, hilo smtp-integracion"]
    CIC["Integracion.ciclo"]
    ORDN["ordenes: Ordenes.tratar y cambiarEstado"]
    CONT["contenido: contenidoDe y ExtractorContenido"]
    POLS["politicas: PoliticasRemotas.tratar"]
    ENTR["ENTREGA: EntregaMaildir.ejecutar"]
    ING["ingesta: Outbox.pendientes y enviarLote"]
  end
  BZN[("buzones Maildir: tmp, new, cur")]
  VIS["VisorBuzon.listar, solo lectura"]
  API["Backend IncideSec /api/ingesta/correo, simulado en las pruebas"]
  C["Cliente SMTP de laboratorio"] -- "TCP loopback" --> ACC
  UB -. "compila y ejecuta, pendiente" .-> OPC
  OPC --> CLI --> TLS --> AUT --> AC --> REC --> OBX --> ENT --> INTG --> INI
  INI --> ACC --> CUP
  CUP -- "sin cupo" --> R421["421 4.7.0"]
  CUP -- "admitida" --> ATE --> SAT --> PRO
  PRO -- "STARTTLS" --> STT
  STT -- "texto tras STARTTLS" --> R554["554 y cierre"]
  STT -- "handshake fallido" --> CER["cierre sin respuesta en claro"]
  STT -- "ok, repetir EHLO" --> PRO
  PRO --> DAT --> QAB
  QAB -- "sin espacio" --> R452["452 4.3.1"]
  QAB -- "354" --> LD --> CONF --> CLA
  CLA --> AU2
  CLA --> ANA --> EVA
  EVA -- "RECHAZAR o DIFERIR" --> OUT
  EVA -- "RECHAZAR o DIFERIR" --> RPOL["550 5.7.1 o 451 4.7.1"]
  EVA -- "ENTREGAR, ADVERTIR o RETENER" --> MSJ
  EVA -- "ENTREGAR, ADVERTIR o RETENER" --> EST
  EST --> R250["250 2.0.0 OK queued as id"]
  INTG --> CIC
  CIC --> ORDN --> EST
  ORDN --> ORD
  CIC --> CONT --> MSJ
  CIC --> POLS --> POL
  CIC --> ENTR --> BZN
  ENTR --> EST
  CIC --> ING --> OUT
  ORDN <--> API
  CONT <--> API
  POLS <--> API
  ING <--> API
  BZN --> VIS
```

Lectura:
- **Arranque:** TLS y DNS se cargan antes de abrir la cola; con IncideSec, la política sale de la caché `politicas-incidesec/`; con una política local inválida el proceso sale con **2** desde `08c129c` (en `a3fcdb7` salía con 3: H-DOC-F5F7-14).
- **Sesión:** STARTTLS reinicia el estado; con `--tls-obligatorio`, `MAIL` sin TLS recibe `530`.
- **Decisión:** autenticación propia, análisis, política con condiciones `spf/dkim/dmarc` y suelo de análisis incompleto, todo **antes** del punto de aceptación.
- **Después del `250`:** nada se hace en la sesión; el hilo de integración ejecuta órdenes, entrega, políticas e ingesta por turnos y de forma durable.
- **Lo no validado:** Ubuntu (F2–F7), backend real (F8), DNS real (`Jndi`).

## 15. Flujos IMPLEMENTADOS en F8: evaluación preentrega obligatoria (2026-11-25, `767a315`; código leído en `8f3c21a`)

> **IMPLEMENTADO y PROBADO EN WINDOWS con un backend SIMULADO (`F8-EVA-01` a `05`); NO VALIDADO con el backend, FastAPI y Ollama REALES; PENDIENTE DE VALIDACIÓN UBUNTU.** Diseño y contrato: `22_F8_DECISION_PREENTREGA_DOS_IA.md`; validación real prevista: `23_F8_VALIDACION_REAL.md`. Detalle A–J: `ARCHIVOS/16_EVALUACION_F8_Y_PERFIL_F9.md`. Solo con `--evaluacion-obligatoria=true` (que exige `--incidesec-url` y las claves INGESTA y ORDENES); sin ella, el flujo es el de F7.

### 15.1 Máquina de estados del mensaje aceptado

```mermaid
stateDiagram-v2
  [*] --> PENDIENTE_EVALUACION: 250 durable - Evaluaciones.obligatoria convierte ENTREGAR, ADVERTIR y RETENER
  PENDIENTE_EVALUACION --> PENDIENTE_ENTREGA: veredicto ENTREGAR y categoria LEGITIMO
  PENDIENTE_EVALUACION --> RETENIDO: veredicto RETENER_LIBERABLE y LEGITIMO
  PENDIENTE_EVALUACION --> BLOQUEADO: RETENER_NO_LIBERABLE y SPAM
  PENDIENTE_EVALUACION --> BLOQUEADO: BLOQUEAR y PHISHING o MALWARE_INDICIO
  PENDIENTE_EVALUACION --> PENDIENTE_EVALUACION: sin veredicto, INCIERTA, backend caido o veredicto invalido
  PENDIENTE_ENTREGA --> ENTREGADO: EntregaMaildir.entregar
  PENDIENTE_ENTREGA --> ENTREGA_FALLIDA: algun destinatario falla de forma permanente
  RETENIDO --> LIBERADO: orden LIBERAR de IncideSec
  LIBERADO --> ENTREGADO: EntregaMaildir.entregar
  BLOQUEADO --> BLOQUEADO: LIBERAR da NO_LIBERABLE y RETENER da NO_APLICABLE
  ENTREGADO --> [*]
  ENTREGA_FALLIDA --> [*]
```

> Diagrama escrito a mano a partir de `Evaluaciones.pendiente/resolver`, `Ordenes.resolver` y `EntregaMaildir.ejecutar`. **No se verificó su renderizado.**

Reglas de la máquina (todas comprobadas en el código):
- Solo `PENDIENTE_EVALUACION` admite un veredicto, con `cambiarEstado(q, {PENDIENTE_EVALUACION}, destino, …)` (comparar-y-cambiar).
- `EntregaMaildir.ejecutar` solo entrega `PENDIENTE_ENTREGA` y `LIBERADO`.
- `Ordenes.resolver`: LIBERAR solo actúa sobre `RETENIDO` (`BLOQUEADO` → `NO_LIBERABLE`; el resto `NO_EN_HOLD`); RETENER no actúa sobre `PENDIENTE_EVALUACION` ni `BLOQUEADO` (`NO_APLICABLE`).
- Después del `250` **nunca** se responde `550` ni se envía un rebote: el bloqueo es una cuarentena que conserva el original.

### 15.2 Canales y secuencia (un solo hilo `smtp-integracion`)

```mermaid
sequenceDiagram
  participant H as Integracion.ciclo
  participant Q as ColaDurable
  participant EV as Evaluaciones
  participant B as Backend IncideSec
  participant IA as Dos IA del backend
  participant EM as EntregaMaildir
  H->>B: canal ORDENES: GET /ordenes
  H->>B: canal VEREDICTOS: GET /ordenes/veredictos
  B-->>H: veredictos con id, smtpQueueId, sha256, veredicto, categoria
  H->>EV: aplicar(veredicto)
  EV->>Q: leer, comparar sha256, cambiarEstado desde PENDIENTE_EVALUACION
  EV->>EV: guardar veredictos/id antes de confirmar
  H->>B: POST /ordenes/veredictos/id/resultado, 409 = ya cerrado
  H->>B: canal CONTENIDO y POLITICAS
  H->>EM: canal ENTREGA: solo PENDIENTE_ENTREGA o LIBERADO
  H->>B: canal INGESTA: eventos FILTRADO y ENTREGA
  H->>EV: canal EVALUACION: pendientesDeEnvio(20)
  EV->>Q: leer, contenido, verificar sha256
  EV-->>H: entrada minima por mensaje
  H->>B: POST /evaluaciones con clave INGESTA
  B->>IA: clasificador y Nexo, motor determinista
  B-->>H: 202 o 200, o 400 o 409 sin remedio
  H->>EV: enviada(id): marcador evaluaciones/id
```

Lectura del orden (código de `Integracion.ciclo`): ORDENES → **VEREDICTOS** → CONTENIDO → POLITICAS → ENTREGA → INGESTA → **EVALUACION**. Un veredicto aplicado cambia el estado **antes** de la entrega de esa misma vuelta; la entrada de un mensaje nuevo sale **después** del evento FILTRADO que la precede. Cada canal tiene su propio *backoff* (hasta 5 min): un fallo de EVALUACION no frena la entrega de lo ya aprobado.

### 15.3 Fallos y «no se entrega» (fallo cerrado)

| Situación | Qué hace el servidor | Estado final del mensaje | Evidencia |
|---|---|---|---|
| Backend o red caídos | los canales fallan y reintentan con *backoff*; la recepción SMTP sigue | `PENDIENTE_EVALUACION` | `F5-OUT-02`, `canal` |
| `POST /evaluaciones` → `400` o `409` | `LOG.severe`; marcador `evaluaciones/<id>` = `HTTP_<n>`; no reintenta | `PENDIENTE_EVALUACION` (revisión manual) | `Integracion.evaluacion`; sin prueba |
| Original ausente o con huella distinta | `entrada` devuelve vacío y registra `severe`; no se evalúa | `PENDIENTE_EVALUACION` | `Evaluaciones.entrada`; sin prueba |
| Veredicto incoherente (`ENTREGAR`+`PHISHING`) | `FALLIDO VEREDICTO_INVALIDO` | no cambia | `F8-EVA-02` |
| Veredicto con otro `sha256` | `FALLIDO HASH_DISTINTO` | no cambia | `F8-EVA-02` |
| Veredicto sobre un mensaje ya decidido | `FALLIDO ESTADO_NO_EVALUABLE` (o `APLICADO` si es el mismo id) | no cambia | `F8-EVA-02` |
| IA que se abstiene (`INCIERTA` del lado IncideSec) | el backend no genera un veredicto aplicable; no llega ninguno | `PENDIENTE_EVALUACION` | doc 22; POR_VERIFICAR con backend real |
| Confirmación del resultado perdida | siguiente vuelta: `aplicar` devuelve el resultado guardado y repite el `POST` | el ya decidido | `Evaluaciones.aplicar` |
| Cola llena por pendientes acumulados | `452 4.3.1` a todo DATA nuevo | — | `SesionSmtp` línea 271; H-F8-01 |

**Qué no existe:** caducidad o alarma de un pendiente (H-F8-01) y reconciliación local entre `decision.accion = RETENER` y un veredicto `ENTREGAR` (H-F8-07).

### 15.4 Qué cambia respecto a la propuesta y a F7
- La decisión de la IA ocurre **después** del `250` (alternativa B del doc 22 §2); antes sigue habiendo solo decisiones locales (abuso, antirrelay, política `ISC_*`).
- Nada de F7 cambia en la recepción: `ClasificadorPoliticas` se envuelve, no se modifica.

## 16. Flujo IMPLEMENTADO en F9: guarda del perfil público (2026-11-25, `8f3c21a`)

> **IMPLEMENTADO como configuración y guarda; PROBADO EN WINDOWS solo sobre objetos (`F9-PUB-01`, no abre sockets); piloto REAL = NO-GO** (`24_F9_PILOTO_MAYECY_RUNBOOK.md`). Detalle A–J: `ARCHIVOS/01_ARRANQUE.md` §1.0c, §1.4a y §4.5; `ARCHIVOS/02_RED.md` §1.2.

```mermaid
flowchart TD
  A["Principal.main: Opciones y Configuracion ya validadas"] --> G["exigirPerfilPublico(config, opciones)"]
  G --> L{"config.escucha es null o isLoopbackAddress"}
  L -- "si" --> OK0["sin cambios: escucha en 127.0.0.1 como F0 a F8"]
  L -- "no, IP concreta" --> R{"cola durable Y almacenTls Y evaluacionObligatoria Y dnsSistema Y dominiosPiloto no vacio"}
  R -- "falta alguno" --> X["IllegalArgumentException: Configuracion invalida, salida 2"]
  R -- "todos presentes" --> OK1["continua el arranque"]
  OK1 --> S["ServidorSmtp.iniciar: ServerSocket atado a config.escucha"]
  CFG["Configuracion: rechaza 0.0.0.0 y ::, dominio piloto entero sin comodin, destinatario solo de dominio reservado o piloto exacto"] --> A
```

Lectura:
- Por defecto **nada cambia**. La guarda solo actúa con una escucha que no es de loopback.
- **Lo que la guarda NO comprueba:** que `--tls-obligatorio=true` esté activo (solo exige el almacén: H-F8-03), `--buzones`, ni el puerto.
- `F9-PUB-01` comprueba la configuración y la guarda, no que el servidor escuche en esa IP.

## 17. Diagrama integral F0–F9 de la implementación real (2026-11-26, `8f3c21a`)

> Sustituye como vista general al de §14 (que se conserva como estado de F7). El color/clase de cada bloque indica su **estado de evidencia**: `impl` = IMPLEMENTADO (código existente), `win` = PROBADO EN WINDOWS (pruebas automáticas del coordinador, 189 correctas y 1 omitida de 190), `ubu` = PENDIENTE DE VALIDACIÓN UBUNTU, `nogo` = NO-GO. Una fase puede llevar varias. **No se verificó el renderizado de este diagrama.**

```mermaid
flowchart TD
  subgraph F0["F0 preparacion Ubuntu, sin codigo"]
    UB["JDK 21, Maven, Python 3, Git"]
  end
  subgraph ARR["Arranque, Principal.main - F1 a F9"]
    OPC["Opciones y Configuracion: escucha, dominiosPiloto, evaluacion-obligatoria"]
    GUA["F9: exigirPerfilPublico"]
    CFGS["ClienteIncideSec, ContextoTls, Autenticador con presupuesto DNS"]
    AC["abrirCola: politica, ClasificadorPoliticas y F8 Evaluaciones.obligatoria"]
    INTG["Integracion con Ordenes, Evaluaciones y EntregaMaildir"]
    INI["ServidorSmtp.iniciar: 127.0.0.1 o la escucha explicita"]
  end
  subgraph REC["F1 a F4, F7: recepcion y decision"]
    SES["SesionSmtp: STARTTLS, abuso, DATA"]
    DEC["ClasificadorPoliticas: analisis, SPF, DKIM, DMARC, politica"]
    COLA[("F2: cola durable, 250 tras fsync")]
  end
  subgraph EST["Estados de la cola"]
    PEV[("PENDIENTE_EVALUACION")]
    PEN[("PENDIENTE_ENTREGA o LIBERADO")]
    RET[("RETENIDO")]
    BLQ[("BLOQUEADO, cuarentena")]
    ENT2[("ENTREGADO o ENTREGA_FALLIDA")]
  end
  subgraph HIL["F5, F6 y F8: hilo smtp-integracion"]
    VER["VEREDICTOS: Evaluaciones.aplicar"]
    ORD["ORDENES: Ordenes.tratar"]
    ENTR["ENTREGA: EntregaMaildir.ejecutar"]
    ING["INGESTA: Outbox"]
    EVL["EVALUACION: entrada minima"]
  end
  API["Backend IncideSec real: IA 1 y motor determinista (v2; Nexo solo explica)"]
  SIM["Backend SIMULADO de las pruebas"]
  BZN[("Buzones Maildir F6")]
  PUB["F9 piloto mayecy.com: recepcion publica"]
  C["Cliente SMTP"] --> SES
  OPC --> GUA --> CFGS --> AC --> INTG --> INI --> SES
  SES --> DEC --> COLA
  COLA -- "sin evaluacion obligatoria F1 a F7" --> PEN
  COLA -- "con evaluacion obligatoria F8" --> PEV
  EVL -- "POST /evaluaciones" --> API
  API -- "veredictos" --> VER
  VER -- "ENTREGAR y LEGITIMO" --> PEN
  VER -- "RETENER_LIBERABLE" --> RET
  VER -- "SPAM, PHISHING, MALWARE_INDICIO" --> BLQ
  ORD -- "LIBERAR solo sobre RETENIDO" --> PEN
  RET --> ORD
  PEN --> ENTR --> BZN
  ENTR --> ENT2
  PEV --> EVL
  ING --> API
  SIM -. "es lo que usan las pruebas de F5 y F8" .-> INTG
  GUA -. "solo con escucha no loopback" .-> PUB
  class UB,OPC,CFGS,AC,INTG,INI,SES,DEC,COLA,ENTR,BZN,ORD,ING impl
  class OPC,SES,DEC,COLA,ENTR,BZN,ORD,ING,VER,EVL,GUA win
  class COLA,ENTR,BZN,ORD,ING,VER,EVL,SES,DEC,AC ubu
  class API,PUB nogo
  classDef impl fill:#e8f1ff,stroke:#336
  classDef win fill:#e6f6e6,stroke:#363
  classDef ubu fill:#fff6d6,stroke:#963
  classDef nogo fill:#fde4e4,stroke:#933,stroke-dasharray:4 2
```

| Fase | IMPLEMENTADO | PROBADO EN WINDOWS | PENDIENTE UBUNTU | NO-GO / no validado |
|---|---|---|---|---|
| F0 | preparación documentada (sin código) | — | — | — |
| F1 | sí | sí | declarado por el estudiante (UB-F1-01; evidencias sin archivar) | — |
| F2 a F4 | sí | sí | sí (`16_VALIDACION_UBUNTU_F2_F4.md`) | — |
| F5 | sí | solo con backend simulado | sí | backend real |
| F6 | sí | sí | sí (`fsync` de directorios, permisos, enlaces) | — |
| F7 | sí | sí, con DNS de laboratorio | sí (`21_VALIDACION_UBUNTU_F5_F7.md`) | `ResolutorDns.Jndi` (DNS real) |
| F8 | sí | sí, con backend simulado | sí (`validar-f8-real.sh` no ejecutado) | backend, FastAPI y Ollama reales (doc 23) |
| F9 | solo parámetros y guarda de arranque | solo sobre objetos (`F9-PUB-01`) | sí | **piloto público NO-GO** (doc 24) |

Lectura:
- **Arranque:** primero se valida todo (incluida la guarda del perfil público); política local inválida → 2.
- **Aceptación:** igual que F7; con F8, el estado inicial es `PENDIENTE_EVALUACION`.
- **Después del `250`:** el hilo aplica veredictos antes de entregar y solo entrega `PENDIENTE_ENTREGA` o `LIBERADO`; el spam, el phishing y el malware acaban en `BLOQUEADO`.
- **Lo no validado:** Ubuntu (F2–F9), backend real (F5 y F8), DNS real (`Jndi`, F9) y cualquier recepción desde Internet.

## 18. Cómo explicarlo en voz alta (F8 y F9, ≈ 1 minuto)

«Hasta F7 el servidor decidía solo con lo local. En F8 la decisión final es de IncideSec: el servidor acepta con `250` y deja el mensaje en `PENDIENTE_EVALUACION`; un canal manda la entrada mínima a IncideSec y otro trae el veredicto (desde D-IA-ARQ-01, 2026-11-28, decide el clasificador IA 1 con un motor determinista y Nexo solo explica después; antes, las dos IA). Solo `ENTREGAR` con categoría legítima lo deja listo para entregar, y el spam, el phishing o el malware acaban en una cuarentena que nadie libera. Si algo falla, el correo espera: es un fallo cerrado, probado en Windows con un backend simulado y todavía sin el real. F9 añade una guarda: por defecto escucho en loopback, y si alguien pide otra IP el arranque exige cola, certificado, evaluación, DNS del sistema y un dominio piloto exacto. Hoy el piloto público es NO-GO.»

## 19. Preguntas difíciles (F8 y F9)

1. **¿Qué se entrega y qué no, después del `250`?** Solo `PENDIENTE_ENTREGA` y `LIBERADO`; nunca `PENDIENTE_EVALUACION`, `RETENIDO` ni `BLOQUEADO`. `LIBERADO` solo sale de un `RETENIDO` por una orden de IncideSec.
2. **¿Y si IncideSec no responde nunca?** El mensaje queda en `PENDIENTE_EVALUACION`, sin caducidad; la cola se llena y el servidor responde `452` (H-F8-01).
3. **¿Cómo evitas que un veredicto se aplique dos veces o a otro contenido?** Se guarda `veredictos/<id>` antes de confirmar; se compara el `sha256`; solo se parte de `PENDIENTE_EVALUACION` con comparar-y-cambiar.
4. **¿Qué demuestra el diagrama F0–F9 y qué no?** Muestra qué está implementado y con qué evidencia; no es una validación real: Ubuntu, backend real y recepción pública siguen pendientes o NO-GO.
5. **¿Cuántas pruebas hay?** 190 registradas; el coordinador informó 189 correctas y 1 omitida (`F2-RUT-01`) en Windows; ninguna en Ubuntu.
