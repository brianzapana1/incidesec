# 18 — Protocolos y seguridad

> **ESTADO: DISEÑO / PROPUESTA — NO IMPLEMENTADO.** Las referencias normativas se citaron de memoria técnica el 2026-11-19 y **deben contrastarse** con el texto oficial en <https://www.rfc-editor.org> antes de implementar. Cuando una cifra o una obligación no está segura, aparece como **POR VERIFICAR**.

## 1. Normas aplicables

**Obligatoriedad.** Las palabras DEBE (MUST), DEBERÍA (SHOULD) y PUEDE (MAY) siguen RFC 2119 y RFC 8174.
- **Núcleo:** sin estas normas, el servidor no es conforme.
- **Extensión:** opcional, pero se anuncia y se usa ampliamente.
- **Análisis:** no es un requisito del protocolo SMTP.

| Norma | Tema | Tipo para el servidor propio | Notas |
|---|---|---|---|
| RFC 5321 | SMTP | **Núcleo** | Comandos, respuestas, límites (§4.5.3), tiempos de espera (§4.5.3.2), reintentos (§4.5.4), `Received:` (§4.4), `postmaster` (§4.5.1), responsabilidad tras el `250` (§6.1). EMAILCORE prepara una revisión («5321bis»): **POR VERIFICAR** si ya está publicada. |
| RFC 5322 | Formato del mensaje | **Núcleo** | Cabeceras, *folding*, líneas ≤ 998 + CRLF. Revisión «5322bis»: **POR VERIFICAR**. |
| RFC 2045–2049 | MIME | **Núcleo** para analizar | Se usa una biblioteca, no un parser propio |
| RFC 2047 / RFC 2231 | Cabeceras no ASCII y parámetros | Núcleo para analizar | Nombres de adjuntos codificados |
| RFC 5598 | Arquitectura (MUA, MSA, MTA, MDA) | Referencia | Informativo |
| RFC 1870 | `SIZE` | Extensión (recomendada) | Rechazo temprano por tamaño |
| RFC 6152 | `8BITMIME` | Extensión | Si se anuncia, se debe aceptar contenido de 8 bits |
| RFC 2920 | `PIPELINING` | Extensión | Si se anuncia, hay que procesar comandos encadenados en un solo paquete |
| RFC 2034 / RFC 3463 | Códigos ampliados `X.Y.Z` | Extensión | Mejores diagnósticos |
| RFC 3207 | STARTTLS | Extensión (exigida en N2+) | Tras TLS, la sesión se reinicia |
| RFC 8446 / RFC 9325 (BCP 195) | TLS 1.3 / recomendaciones de TLS | Núcleo de seguridad si hay TLS | Desactivar versiones obsoletas |
| RFC 8461 / RFC 8460 / RFC 7672 | MTA-STS / TLS-RPT / DANE | Opcional (N3+) | Para **exigir** TLS en la recepción pública |
| RFC 6531 / RFC 6532 | SMTPUTF8 (direcciones internacionales) | Opcional | Si no se anuncia, se rechazan direcciones UTF-8 con un 5xx correcto |
| RFC 3461 / RFC 3464 | DSN (avisos de entrega) | Opcional; necesaria si se generan rebotes | En N1 y N2 no se rebota hacia Internet |
| RFC 7208 | SPF | **Análisis** | Límite de 10 consultas DNS por evaluación (§4.6.4) |
| RFC 6376 / RFC 8463 | DKIM / DKIM con Ed25519 | **Análisis** | Verificación con biblioteca |
| RFC 7489 | DMARC | **Análisis** (RFC informativa) | Revisión «DMARCbis»: **POR VERIFICAR** número y estado |
| RFC 8601 | `Authentication-Results:` | Opcional | Cabecera estándar para comunicar SPF, DKIM y DMARC al MDA |
| RFC 8617 | ARC | Opcional (experimental) | No se propone |
| RFC 2033 | LMTP | Si se elige Dovecot o la entrega LMTP | Respuesta por destinatario |
| RFC 9051 / RFC 3501 | IMAP4rev2 / rev1 | Solo si se implementa IMAP (desaconsejado) | — |
| RFC 1939 | POP3 | No se propone | — |
| RFC 4954 / RFC 4422 / RFC 4616 | SMTP AUTH, SASL, PLAIN | No para la recepción; solo si hubiera un MSA | Fuera del alcance propuesto |
| RFC 6409 / RFC 8314 | *Submission* (587) / TLS implícito (465) | Fuera del alcance | — |
| RFC 7505 | MX nulo | Referencia | Un dominio que no recibe correo |
| RFC 2505 (BCP 30) | Recomendaciones antispam para MTA | Referencia | Antirrelay |

## 2. Límites y reglas normativas que el código debe respetar

### 2.1 Tamaños (RFC 5321 §4.5.3.1)

Estos son **mínimos que el servidor debe aceptar**. Los máximos configurables pueden ser mayores.

| Elemento | Mínimo exigido |
|---|---|
| Parte local de la dirección | 64 octetos |
| Dominio | 255 octetos |
| Ruta (`<…>`) | 256 octetos |
| Línea de comando (incluido CRLF) | 512 octetos |
| Línea de respuesta | 512 octetos |
| Línea de texto (incluido CRLF) | 1000 octetos |
| Destinatarios por mensaje | 100 |

### 2.2 Tiempos de espera del servidor (RFC 5321 §4.5.3.2)

La norma recomienda al servidor esperar **al menos 5 minutos** a cada comando, y **10 minutos** tras el fin de `DATA` a que el cliente reciba la respuesta. Los tiempos menores, para defenderse del abuso, son una decisión de configuración que hay que justificar (**POR VERIFICAR** cada cifra en el texto).

### 2.3 Fin de datos y SMTP smuggling

- RFC 5321 §2.3.8 y §4.1.1.4: el fin de datos es `CRLF.CRLF`, y en SMTP las líneas terminan en CRLF. **No se deben** emitir CR ni LF sueltos.
- **SMTP smuggling** (publicado en diciembre de 2023): si emisor y receptor interpretan de forma distinta secuencias como `LF.LF` o `CR.CR`, un atacante puede «colar» un segundo mensaje dentro del primero, con otro remitente.
- Regla propuesta: aceptar como fin **solo** `CRLF.CRLF`, y **rechazar** el mensaje si contiene un LF o un CR sueltos (`550 5.6.0` o similar, **POR VERIFICAR** el código más adecuado). Es la opción más estricta; la alternativa, normalizar, es más compatible pero más arriesgada.

### 2.4 Otras obligaciones

- Aceptar `postmaster@<dominio>` (RFC 5321 §4.5.1).
- Añadir `Received:` al aceptar (§4.4).
- El `250` final implica responsabilidad (§6.1).
- Las respuestas multilínea usan `250-` en todas las líneas salvo la última, que usa `250 `.
- `VRFY` puede responder `252` sin revelar si existe el buzón (§3.5.3), para evitar la enumeración.

## 3. Persistencia, atomicidad e idempotencia

### 3.1 Garantía buscada

**Al menos una vez, sin pérdida.**
- Un mensaje con `250` nunca se pierde.
- Puede duplicarse solo si el servidor cae después de guardar y antes de que el remitente reciba el `250`.

**«Exactamente una vez» no es alcanzable** en SMTP: el remitente no sabe si el `250` se envió.

### 3.2 Secuencia atómica propuesta

| Paso | Operación | Si cae aquí |
|---|---|---|
| 1 | Escribir `tmp/<id>` en streaming | Temporal huérfano. Al arrancar se borra. Sin `250`, así que el remitente reintenta. |
| 2 | `fsync(tmp/<id>)` | Igual |
| 3 | Analizar y decidir | Igual |
| 4 | Escribir el estado inicial (`estado/<id>.json` en `tmp/` y `fsync`) | Igual |
| 5 | `rename` del mensaje y del estado a `cola/` + `fsync(cola/)` | **Punto de compromiso.** Antes: no existe. Después: existe. |
| 6 | Enviar `250` | Si cae antes de enviarlo: el mensaje existe y el remitente reintenta, así que hay un **duplicado** posible |
| 7 | Añadir el evento al *outbox* | Si cae: al arrancar, todo mensaje de `cola/` sin evento FILTRADO enviado se reencola (recuperación) |

### 3.3 Identidad y duplicados

- **Identificador propio** `<id>`: único en el tiempo, sin reutilización, de **20 caracteres alfanuméricos** (por ejemplo, 12 bytes de `SecureRandom` en Base32). Un ULID o un UUID **no** caben en `[0-9A-Za-z]{6,20}`, que exigen las órdenes y el contenido (`09` §1.3; corregido el 2026-11-19). Mejora el caso de Postfix, que **reutiliza** identificadores de cola (`CorreoNormalizador.java:32`).
- **Detección de duplicados del remitente:** el mismo `Message-ID` + la misma huella del cuerpo + el mismo destinatario en una ventana de tiempo indican un reintento probable. **Se registra, no se descarta**: descartar podría perder un mensaje legítimo que repite el `Message-ID`. **DECISIÓN PENDIENTE.**
- **Hacia IncideSec:** la idempotencia ya existe en el backend:
  - por lote: `idempotenciaClave` en `ejecuciones_ingesta`;
  - por evento: `identificadorExterno = cola|sha256(destinatario)|fase|segundo` y `ON CONFLICT DO NOTHING` (`docs/guia_tecnica/07_GATEWAY_SMTP.md` §6).
  Un reenvío del mismo evento da `DUPLICADA`.
- **Órdenes:** el registro local de órdenes resueltas se escribe **antes** de confirmar, como `ordenes-resueltas.json` en el entorno A. Así, una confirmación perdida no repite la liberación.

### 3.4 Consistencia entre la cola y PostgreSQL

- **No hay transacción distribuida.** La cola local es la fuente de verdad del **estado del mensaje**; PostgreSQL es la fuente de verdad de las **decisiones humanas** (órdenes y auditoría).
- La convergencia se obtiene por el *outbox* (eventos pendientes con reintento) y por las órdenes de tipo *pull* con confirmación.
- **Divergencias posibles y su tratamiento:**
  - orden EJECUTADA sin confirmar: el backend la marca `atascada` a los 30 minutos y una persona la reconcilia (`POST /api/correo/ordenes/{id}/reconciliar`, ya existente);
  - mensaje borrado localmente con la señal viva en IncideSec: la orden devuelve `FALLIDA`.

### 3.5 Recuperación al arrancar

1. Borrar `tmp/*` (nunca aceptados).
2. Recorrer `cola/`:
   - estado `PENDIENTE_ENTREGA` o `DIFERIDO`: reprogramar la entrega;
   - estado `RETENIDO`: no tocar.
3. Reenviar el *outbox* pendiente.
4. Reprocesar las órdenes cuya confirmación se perdió, a partir del registro local.
5. Registrar un resumen de la recuperación en el journal, solo con cifras.

## 4. Controles de seguridad

| Área | Control propuesto |
|---|---|
| **Relay** | Solo los dominios y buzones configurados; nunca un relay saliente sin autenticación; prueba obligatoria con dominios ajenos y con trucos de sintaxis (`user%otro@dominio`, rutas de origen `@a,@b:user@c`, comillas) |
| **Inyección de comandos** | El parser solo acepta la gramática de RFC 5321 §4.1.2. Ningún dato SMTP se pasa a un shell ni a una ruta de archivo: el `<id>` lo genera el servidor, nunca el cliente. |
| **Inyección de cabeceras** | No se copian datos del sobre a las cabeceras sin escapar. `Received:` se construye con valores saneados. |
| **STARTTLS** | Búfer vaciado y estado reiniciado; `STARTTLS` dos veces da `503` |
| **Tamaño** | `SIZE` anunciado. Se corta al superar el máximo, sin cargar el mensaje en memoria (streaming). |
| **Conexiones** | Máximo global y por IP; tiempos de espera; cierre tras N errores; límite de comandos por sesión |
| **Contenido malicioso** | No se ejecuta ni se abre nada; el análisis MIME tiene límites de profundidad y de tamaño por parte; el HTML nunca se renderiza en el servidor; el visor de IncideSec ya sanea (`lib/htmlSeguro.ts`, `iframe sandbox=""`) |
| **Organizaciones** | La organización se deduce del dominio destinatario y se informa con la clave **de esa organización**. Una clave nunca puede informar a otra organización (`AutenticadorColector` lo impone). |
| **Autorización** | Las órdenes solo llegan de IncideSec, que exige `CORREO_*` y aprobación por otra persona (o DIRECTA, V9). El servidor no tiene API de liberación propia expuesta a la red. |
| **Registros** | Sin cuerpo, sin asunto (es dato personal) y sin secretos. Las direcciones solo si hacen falta, o con huella. Los registros van al journal con rotación. |
| **Secretos** | Claves INGESTA, POLITICAS y ORDENES en un `EnvironmentFile` 0600 propiedad de root, leído por systemd. La clave privada TLS en 0600. Nunca en el repositorio. |
| **Privilegios** | Usuario sin shell. Puerto 25 por `CAP_NET_BIND_SERVICE`, activación por socket o puerto alto (DP-SMTP-06). Endurecimiento de systemd (18/02 §5). |
| **TLS** | TLS 1.2 como mínimo y preferencia por 1.3; certificado de laboratorio (autofirmado o de una CA de laboratorio) en N1 y N2; certificado público en N3 |
| **Dependencias** | Versiones fijadas, revisión de avisos de seguridad y licencia comprobada **antes** de aprobar |

## 5. Qué no se puede prometer

- Que el servidor sea **más seguro que Postfix**: no hay base para afirmarlo.
- Interoperabilidad con «todos» los MTA: solo con los probados.
- Entregabilidad saliente hacia Internet desde la laptop.
- Que las pruebas de laboratorio demuestren resistencia a ataques reales sin una auditoría independiente.
