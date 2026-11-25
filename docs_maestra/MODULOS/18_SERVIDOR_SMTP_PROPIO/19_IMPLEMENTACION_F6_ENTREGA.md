# 19 — F6: entrega local de laboratorio (Maildir) y visualización

> **ESTADO (2026-11-25):** **IMPLEMENTADO** y **PROBADO EN WINDOWS** (`mvn -B -ntp verify`: 163 correctas, 0 fallos, 1 omitida; JAR `incidesec-smtp-0.6.0-F6.jar`: un mensaje a dos destinatarios entregado en sus dos buzones, leído con `VisorBuzon`, estado `ENTREGADO`). **PENDIENTE DE UBUNTU** (la durabilidad del renombrado en `new/` depende del `fsync` de directorio, que Windows no hace). Sin Postfix, Rspamd, Dovecot ni IMAP.

## 1. Alternativa elegida (D-SMTP-F6-01)

| Opción | Necesita | Decisión |
|---|---|---|
| **Maildir local escrito por el propio servidor (Java 21)** | nada nuevo | **ELEGIDA**: autorizada, sin dependencias, verificable archivo a archivo |
| LMTP hacia Dovecot | instalar Dovecot | no autorizado |
| Reenvío SMTP a un servidor de prueba | otro MTA | fuera de alcance; un reenvío no prueba la lectura |
| Visor dentro de IncideSec | cambios en backend/frontend | innecesario para F6; el contenido bajo demanda de F5 ya cubre la consulta desde IncideSec |

**Maildir** (definición sencilla): una carpeta por buzón donde cada correo es un archivo. **Técnica:** formato de almacén de correo con subdirectorios `tmp/`, `new/` y `cur/`; el escritor crea el archivo en `tmp/` y lo **renombra** a `new/`, así ningún lector ve un archivo a medias y no hacen falta cerrojos. Aquí el servidor actúa de **MDA** (agente de entrega); un **MUA** (cliente de correo) o el visor leen. Esto **no** es IMAP, POP3 ni webmail.

## 2. Diseño

```mermaid
stateDiagram-v2
    [*] --> PENDIENTE_ENTREGA: política ENTREGAR/ADVERTIR
    [*] --> RETENIDO: RETENER o suelo de análisis
    RETENIDO --> LIBERADO: orden LIBERAR (F5)
    PENDIENTE_ENTREGA --> RETENIDO: orden RETENER (F5)
    LIBERADO --> RETENIDO: orden RETENER (F5)
    PENDIENTE_ENTREGA --> ENTREGADO: todos los destinatarios con copia
    LIBERADO --> ENTREGADO
    PENDIENTE_ENTREGA --> ENTREGA_FALLIDA: algún destinatario FALLIDO
    LIBERADO --> ENTREGA_FALLIDA
    PENDIENTE_ENTREGA --> PENDIENTE_ENTREGA: fallo temporal (reintento con espera)
```

- `entrega/EntregaMaildir.ejecutar()` corre en el hilo `smtp-integracion` (paso `ENTREGA`, entre órdenes e ingesta: D-SMTP-F5-04).
- Por destinatario `n`: `entrega.<n>.estado` = PENDIENTE | ENTREGADO | FALLIDO (+ `entrega.<n>.sha256` de la copia, `entrega.<n>.motivo`). `destinatario.<n>.entrega` del estado refleja el mismo valor (ya no siempre PENDIENTE).
- Nombre determinista `<id>.<n>.incidesec`. Si existe en `new/` o en `cur/` (con cualquier sufijo de banderas), ya se entregó: **no se duplica**.
- Publicación: `tmp/<nombre>` con `CREATE_NEW` → `fsync` → `rename` a `new/` (nunca sobrescribe) → `fsync` de `new/` → una sola transición de estado (`ColaDurable.cambiarEstado`).
- Fallo temporal (disco, permisos): `entrega.intentos` y `entrega.siguiente` (espera de 30 s × 2ⁿ); a los 8 intentos, FALLIDO `REINTENTOS_AGOTADOS`. Fallo permanente: buzón inexistente o **integridad** (el original no coincide con su SHA-256: no se entrega y no se borra).
- Buzones: `--buzones=<raíz>`; uno por dirección de `--destinatarios`, creado al arrancar con permisos 0700; una dirección con forma no apta como directorio (empieza por punto, `..`, `/`) impide arrancar. Sin enlaces simbólicos.

### 2.1 Liberación → entrega → evidencia

```mermaid
sequenceDiagram
    participant O as Ordenes.tratar (F5)
    participant C as ColaDurable
    participant E as EntregaMaildir.entregar
    participant B as Buzón (tmp/ → new/)
    participant X as Outbox (evento ENTREGA)
    O->>C: cambiarEstado RETENIDO → LIBERADO
    E->>C: leer + contenido; ¿SHA-256 = el aceptado?
    E->>B: tmp/<id>.<n>.incidesec, fsync, rename a new/, fsync
    E->>C: cambiarEstado LIBERADO → ENTREGADO (entrega.<n>.*)
    X->>C: ¿ENTREGADO y FILTRADO ya informado?
    X-->>X: eventos fase ENTREGA, estadoRelay ENTREGADO/FALLIDO
```

## 3. Cabeceras y evidencia (revisión normativa)

- **Return-Path** (RFC 5321 §4.4): la entrega final lo añade con la ruta inversa de MAIL FROM (`<>` si estaba vacía).
- **Received** (RFC 5321 §4.4: el servidor que recibe un mensaje para entregarlo DEBE añadir la traza al principio del contenido). **Estrategia:** el original aceptado se guarda **sin modificar** en `mensajes/<id>.eml` como evidencia (su SHA-256 está en el estado); la traza se antepone en la **copia que se entrega**, que es el contenido que sale del servidor. La traza lleva la fecha de la **aceptación**, el HELO, la IP, el id de cola y el destinatario. Así se cumple la obligación sobre lo entregado sin alterar la evidencia. Discrepancia con F2 resuelta (doc 13 §12: «Received pendiente de F6»).
- **Advertencia** (ADVERTIR): `X-IncideSec-Advertencia: politica=<regla>` en la copia; el original no cambia (I6).
- **Relación copia–original:** `X-IncideSec-Cola: <id>; sha256-original=<huella>`; `entrega.<n>.sha256` guarda la huella de la copia.
- **Authentication-Results** (RFC 8601): lo añade F7 en la copia, con resultados propios.
- **Inyección de cabeceras:** el HELO se sanea a `[A-Za-z0-9.:[]-]` (los demás campos ya se validaron al aceptar y ninguno admite CR/LF); una cabecera extra con salto de línea es un error de programación y detiene la entrega de ese mensaje.
- **DKIM:** añadir cabeceras ARRIBA no altera las firmadas ni el cuerpo; un verificador posterior sigue validando la firma original (las de traza no se suelen firmar).

## 4. Lectura: `entrega/VisorBuzon`

`java -cp incidesec-smtp-0.6.0-F6.jar com.incidesec.smtp.entrega.VisorBuzon <raíz-buzones> <dirección>` lista `new/` y `cur/` con el SHA-256 del archivo, el id de cola, la huella del original y el asunto sin controles. Solo lee.

## 5. Pruebas

| Prueba | Qué comprueba |
|---|---|
| F6-ENT-01 | copia en `new/` con Return-Path y Received exactos; original intacto al final; `mensajes/` sin cambios; ENTREGADO; visor |
| F6-ENT-02 | RETENIDO no se entrega; LIBERADO aún no entregado; tras la vuelta, ENTREGADO |
| F6-ENT-03 | dos destinatarios: uno sin buzón → FALLIDO; el otro ENTREGADO; ENTREGA_FALLIDA; estado por destinatario |
| F6-ENT-04 | copia ya presente en `new/` o en `cur/` (con banderas) → no se duplica |
| F6-ENT-05 | fallo temporal inyectado: intentos y espera; no reintenta antes de tiempo; luego entrega |
| F6-ENT-06 | contenido alterado → FALLIDO INTEGRIDAD_FALLIDA; evidencia conservada |
| F6-ENT-07 | HELO saneado, `Return-Path: <>`, ADVERTIR marcado, cabecera con salto rechazada, buzón con nombre no apto |
| F6-OUT-01 | eventos ENTREGA solo tras FILTRADO; ENTREGADO y FALLIDO por destinatario |
| F6-REC-01 | reinicio: ENTREGADO persiste; no se reentrega aunque el usuario borre la copia |

Hallazgo de la propia prueba: en Windows `:` no es válido en nombres de archivo, así que el sufijo de banderas Maildir `:2,S` solo existe en POSIX; la búsqueda por prefijo funciona con cualquier sufijo.

## 6. Límites

- Es una entrega de **laboratorio** a archivos de la misma máquina: sin cuotas por buzón, sin IMAP, sin webmail. Un archivo en `new/` prueba la entrega en ese destino, no la lectura por una persona.
- La recuperación del orden «copia publicada → estado» se basa en el nombre determinista; si un usuario borra la copia **antes** de que se anote el estado, se volvería a crear (comportamiento correcto: aún no constaba como entregada).
- Sin envío a Gmail ni Outlook; sin destinos externos.

## 7. Explicación oral (≈ 1 minuto)

«F6 deja el correo en un buzón. Elegimos Maildir escrito por el propio servidor: cada correo es un archivo que se escribe en una carpeta temporal y se renombra a la de nuevos, así nadie ve uno a medias. Cada destinatario tiene su propio estado, y el mensaje solo pasa a entregado cuando todos tienen su copia. Como el nombre del archivo es fijo, si el proceso cae justo después de dejar la copia, al volver la encuentra y no la duplica. La copia lleva Return-Path y Received como pide la norma, y el original queda intacto con su huella como evidencia.»

## 8. Preguntas de defensa

1. **¿Por qué no se modifica el original para añadir Received?** Porque es la evidencia con su SHA-256; la norma exige la traza en lo que se entrega, y la copia la lleva.
2. **¿Cómo se evita marcar entregados a todos si solo uno recibió copia?** Estado por destinatario; el estado del mensaje se calcula a partir de todos.
3. **¿Qué pasa si se corta la luz tras el rename a `new/`?** En Linux, el `fsync` de `new/` hace durable el nombre; si el corte llega antes, el archivo sigue en `tmp/` y se rehace. La prueba de corte real queda pendiente (Ubuntu).
4. **¿Un buzón Maildir es un servidor de correo?** No: es almacenamiento. Leerlo desde otro equipo exigiría IMAP (no autorizado).

**Errores a evitar:** «LIBERADO = entregado»; «Maildir = IMAP»; «la copia es la evidencia» (la evidencia es el original).
