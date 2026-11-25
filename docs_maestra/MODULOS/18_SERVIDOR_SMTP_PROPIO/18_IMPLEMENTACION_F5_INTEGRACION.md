# 18 — F5: integración autenticada con IncideSec

> **ESTADO (2026-11-25):** **IMPLEMENTADO** y **PROBADO EN WINDOWS** (`mvn -B -ntp verify`: 154 correctas, 0 fallos, 1 omitida; JAR `incidesec-smtp-0.5.0-F5.jar`: 9/9 escenarios F2–F4 y arranque con integración contra un backend caído). Las pruebas F5 usan un **backend SIMULADO** (`com.sun.net.httpserver` del JDK): **NO** hay todavía prueba extremo a extremo contra el backend Spring Boot real (queda como condición de F8, §9). **PENDIENTE DE UBUNTU.** Backend y frontend **sin cambios**.
> Explicación de cada clase y método con la plantilla A–J: `ARCHIVOS/10_INTEGRACION.md` (se completa aparte).

## 1. Qué resuelve F5

Hasta F4 el servidor recibía, analizaba y decidía, pero IncideSec no se enteraba. F5 cierra el ciclo **evento → caso/política → orden → resultado**:

1. Cada mensaje aceptado (o rechazado por política) se **informa** a IncideSec como evento de correo (señal).
2. Las **políticas** se administran en IncideSec (pantalla `/correo/politicas`) y el servidor las descarga, valida y aplica.
3. Las **órdenes** LIBERAR o RETENER que IncideSec autoriza (con sus permisos, doble aprobación o liberación directa y auditoría) las ejecuta el servidor sobre su cola.
4. El **contenido** de un mensaje se puede consultar bajo demanda desde IncideSec, sin guardarlo en PostgreSQL.

**No** convierte el backend en microservicios: el servidor SMTP es un proceso aparte (ya lo era) que usa la API del colector existente, igual que el adaptador Python del gateway de Azure.

## 2. Matriz de compatibilidad con el contrato real

Fuente: código del backend leído el 2026-11-25 (`integraciones/web/*Controller.java`, `web/dto/*.java`, `config/ColectorSecurityConfig.java`, `servicio/CorreoNormalizador.java`) y adaptador `gateway/adaptador/incidesec_adaptador.py`.

| Endpoint (base `…/api/ingesta/correo`) | Método | Controlador.método | DTO | Ámbito de la clave | Uso por el SMTP propio | Compatible | Adaptación |
|---|---|---|---|---|---|---|---|
| `` (raíz) | POST | `IngestaController.correo` | `LoteCorreoRequest{idempotenciaClave, eventos[1..100] EventoCorreo}` → `IngestaResponse` | INGESTA | `Integracion.ingesta` / `enviarLote` | Sí | Procedencia en `motivoTecnico` y `referenciaLog`; campos de Rspamd vacíos (§4) |
| `/politicas` | GET | `GatewayPoliticasController.pendientes` | `PendientesGateway{despliegues[{id,tipo,politicaId,config,hash}]}` | POLITICAS | `Integracion.politicas` | Sí | Traducción (§5) |
| `/politicas/{id}/resultado` | POST | `GatewayPoliticasController.resultado` | `ResultadoGatewayRequest{estado,hashAplicado,referencia,error}` | POLITICAS | idem | Sí | Lee `estado` de la respuesta (NUEVO-11) |
| `/ordenes` | GET | `GatewayOrdenesController.pendientes` | `PendientesOrdenes{ordenes[{id,tipo,smtpQueueId,destinatario}]}` | ORDENES | `Integracion.ordenes` | Sí | — |
| `/ordenes/{id}/resultado` | POST | `GatewayOrdenesController.resultado` | `ResultadoOrdenRequest{estado,codigo}` | ORDENES | idem | Sí | Códigos del adaptador Python |
| `/ordenes/contenido` | GET | `ContenidoCorreoController.pendientes` | `PendientesContenido{solicitudes[{id,smtpQueueId,destinatario}]}` | ORDENES | `Integracion.contenido` | Sí | — |
| `/ordenes/contenido/{id}` | POST | `ContenidoCorreoController.resultado` | `ResultadoContenidoRequest{estado,codigo,contenido: ContenidoMensaje}` | ORDENES | `Integracion.contenidoDe` + `ExtractorContenido` | Sí | Construye el JSON (no hay subida de EML) |

Autenticación común: cabecera `X-Incidesec-Api-Key: isc_<identificador>.<secreto>`; opcional `CF-Access-Client-Id`/`CF-Access-Client-Secret` (Cloudflare Access, mismas variables que el adaptador Python). El backend exige `Content-Length` (lo pone `BodyPublishers.ofByteArray`), cuerpo ≤ 2 MiB y 120 peticiones/min **por credencial**: con tres credenciales (una por ámbito) y una vuelta cada 10 s se usan 6–12/min por credencial.

Identificador de cola: 20 caracteres `[0-9A-Z]` (`IdCola`), dentro de `[A-Za-z0-9]{6,20}` de órdenes y de `[A-Za-z0-9._-]{1,160}` de eventos.

## 3. Arquitectura

```mermaid
flowchart LR
    C[Cliente SMTP] -->|DATA| S[SesionSmtp]
    S --> CD[ColaDurable.confirmar]
    CD -->|clasificar| CP[ClasificadorPoliticas]
    CP -->|actual()| PR[PoliticasRemotas]
    CD -->|estado/<id>.properties| E[(estado/)]
    CD -->|rechazo| OB[Outbox.rechazado]
    OB --> R[(outbox/rechazos/)]
    subgraph Hilo smtp-integracion
      I[Integracion.ciclo] --> O1[ordenes]
      I --> O2[contenido]
      I --> O3[politicas]
      I --> O4[ingesta]
    end
    O1 -->|Ordenes.tratar| CE[ColaDurable.cambiarEstado]
    O3 -->|PoliticasRemotas.tratar| PR
    O4 -->|Outbox.pendientes| E
    O4 --> R
    I <-->|HTTPS/JSON ClienteIncideSec| API[(Backend IncideSec /api/ingesta/correo)]
    API --> PG[(PostgreSQL)]
```

Archivos nuevos (paquete `com.incidesec.smtp.integracion` salvo indicación):

| Archivo | Responsabilidad |
|---|---|
| `Json.java` | JSON estricto (RFC 8259) sin dependencias: lectura acotada y escritura con escapes |
| `ClienteIncideSec.java` | `java.net.http.HttpClient`: HTTPS (o HTTP solo a loopback literal), sin redirecciones, respuesta ≤ 1 MiB, tiempo máximo, una clave por ámbito |
| `Outbox.java` | eventos derivados del estado + marcadores `outbox/enviados/`; rechazos en `outbox/rechazos/` |
| `PoliticasRemotas.java` | despliegues → traducción → validación → caché `politicas-incidesec/` → activación atómica |
| `Ordenes.java` | LIBERAR/RETENER con comparar-y-cambiar y resultado guardado en `ordenes/` |
| `Integracion.java` | hilo único `smtp-integracion`, backoff por canal, `Retry-After` |
| `analisis/ExtractorContenido.java` | contenido bajo demanda (cabeceras en lista blanca, texto, HTML como texto, URLs sin abrir, adjuntos descritos) |
| `arranque/Opciones.java` | opciones F5–F7 separadas de `Configuracion` |

Cambios en archivos existentes: `cola/EstadoMensaje` (LIBERADO, ENTREGADO, ENTREGA_FALLIDA, RECHAZADO, DIFERIDO), `cola/Metadatos` (espacios `orden.`, `entrega.`, `autenticacion.`; `entrega(n)`; `con`), `cola/ColaDurable` (`identificadores`, `leer`, `contenido`, `cambiarEstado`, `observarRechazos`), `cola/SistemaArchivos.reemplazar`, `politicas/ClasificadorPoliticas` (proveedor de política y `decision.politica.origen`), `politicas/Politica.evaluable`, `arranque/Principal` (versión y cableado).

## 4. Decisiones nuevas

- **D-SMTP-F5-01 — Outbox derivado del estado.** El evento de un mensaje aceptado no se escribe aparte: se calcula del `estado/<id>.properties`, y lo único persistente es el marcador «ya recibido por IncideSec». Elimina la ventana entre aceptar y encolar (lo que el patrón *transactional outbox* resuelve en bases de datos con una sola transacción). Alternativa descartada: escribir `outbox/<id>.evt` en `confirmar()`; añadía un `fsync` y un caso de caída entre dos archivos que habría que reconciliar igualmente.
- **D-SMTP-F5-02 — Traducción explícita de políticas (H-INT-18).** `simbolos` solo con valores `ISC_*` (indicadores propios); `puntuacionMinima` no evaluable (escala de Rspamd); `spf`/`dkim`/`dmarc` no evaluables hasta F7. Una condición no evaluable da despliegue **FALLIDO** con código fijo, nunca se ignora. Sin cambios en el backend.
- **D-SMTP-F5-03 — Procedencia sin suplantar a Rspamd.** `accionRspamd`, `puntuacionRspamd` y `simbolosRspamd` nunca se rellenan. `motivoTecnico` = `motor=incidesec-smtp/<versión>; procedencia=analisis propio ISC (no Rspamd); politica.origen=…; politica.version=…; politica.sha256=<16>; regla=…; puntuacionIsc=…; indicadores=…`; `referenciaLog` = `incidesec-smtp:<id>`. Se recomienda una **fuente CORREO propia** para el servidor propio (la clave identifica la fuente y la organización).
- **D-SMTP-F5-04 — Un solo hilo de integración.** Órdenes, contenido, políticas, (entrega F6) e ingesta se atienden por turnos: no hay carrera entre RETENER y la entrega del mismo mensaje.
- **D-SMTP-F5-05 — HTTP solo hacia loopback literal.** Para el backend de laboratorio en la misma máquina (`http://127.0.0.1:8080`); cualquier otro destino exige HTTPS con validación de certificado y nombre del JDK. `localhost` no vale (depende del resolutor).
- **`--politicas` y `--incidesec-url` son excluyentes** (una sola fuente de verdad).

## 5. Flujos

### 5.1 SMTP → persistencia → outbox → API → backend → PostgreSQL

```mermaid
sequenceDiagram
    participant Cl as Cliente SMTP
    participant Se as SesionSmtp.data
    participant Co as ColaDurable.confirmar
    participant In as Integracion.ingesta
    participant Ou as Outbox
    participant API as POST /api/ingesta/correo
    Cl->>Se: DATA ... .
    Se->>Co: confirmar(octetos, sha256)
    Co->>Co: fsync contenido y estado; rename; fsync dir
    Co-->>Se: 250 queued as ID
    Se-->>Cl: 250 2.0.0 OK queued as ID
    Note over In: vuelta del hilo (cada 10 s)
    In->>Ou: pendientes(100)
    Ou->>Ou: estado sin outbox/enviados/ID.F
    Ou-->>In: eventos FILTRADO por destinatario
    In->>API: lote {idempotenciaClave, eventos}
    API-->>In: 200 resultados REGISTRADA/DUPLICADA
    In->>Ou: confirmar → outbox/enviados/ID.F
```

Si `POST` falla (red, 5xx, 429) no se marca nada y se reintenta con espera exponencial (como mucho 5 min). Si se pierde la respuesta 200, el reenvío lleva la misma identidad y el backend responde DUPLICADA. Un evento RECHAZADA (validación o `CONFLICTO_IDENTIDAD`) o un 400 aislado se aparta a `outbox/descartados/` con el motivo para no reintentar en bucle.

### 5.2 Frontend → políticas → backend → gateway

```mermaid
sequenceDiagram
    participant U as Usuario (frontend /correo/politicas)
    participant B as Backend PoliticaCorreoService
    participant I as Integracion.politicas
    participant P as PoliticasRemotas.tratar
    U->>B: publicar política
    B-->>B: despliegue SOLICITADO (config canónica + SHA-256)
    I->>B: GET /politicas
    B-->>I: despliegues (pasa a EN_PROCESO)
    I->>P: tratar(despliegue)
    P->>P: hash == SHA-256(config)? traducir y validar el CONJUNTO
    P->>P: escribir caché (fsync + rename) y activar (AtomicReference)
    P->>P: guardar resultado en resultados/<id>
    I->>B: POST /politicas/{id}/resultado {CONFIRMADO, hashAplicado}
    B-->>U: política APLICADA (o ERROR con el código)
```

### 5.3 Usuario autorizado → orden → gateway → liberación

```mermaid
sequenceDiagram
    participant U as Usuario con permisos
    participant B as Backend OrdenCorreoService
    participant I as Integracion.ordenes
    participant O as Ordenes.tratar
    participant C as ColaDurable.cambiarEstado
    U->>B: liberar señal (doble aprobación o liberación directa)
    B-->>B: orden APROBADA (auditoría)
    I->>B: GET /ordenes (clave ORDENES de esta fuente)
    B-->>I: orden {id, LIBERAR, smtpQueueId, destinatario}
    I->>O: tratar
    O->>O: ¿existe? ¿destinatario coincide? ¿RETENIDO?
    O->>C: RETENIDO → LIBERADO (comparar y cambiar, fsync)
    O->>O: guardar ordenes/<id> = EJECUTADA LIBERADA
    I->>B: POST /ordenes/{id}/resultado
```

**Liberado no es entregado:** el mensaje pasa a LIBERADO; la entrega es F6.

### 5.4 Recuperación tras interrupciones

| Interrupción | Qué queda en disco | Qué pasa al volver |
|---|---|---|
| Tras el 250, antes de informar | `estado/<id>` sin marcador | el evento sale en la vuelta siguiente |
| Tras el POST, antes del marcador | igual | reenvío; el backend responde DUPLICADA |
| En `cambiarEstado` antes del rename | estado anterior + `tmp/<id>.cambio` | el temporal se borra; la orden se reintenta |
| Tras `cambiarEstado`, antes de `ordenes/<id>` | estado nuevo con `orden.liberar.id` | `tratar` reconoce que ya se ejecutó (EJECUTADA) |
| Tras `ordenes/<id>`, antes del POST | resultado guardado | se reconfirma sin reejecutar |
| Política escrita, resultado sin guardar | caché nueva | despliegue repetido → mismo hash → se confirma |
| Caché de políticas manipulada | archivo ilegible | **no arranca** (código 3): aplicar el resto podría ser más permisivo |

## 6. Seguridad

- Destino fijo del operador; nunca derivado de un correo. Sin redirecciones (`Redirect.NEVER`). HTTPS con la validación estándar del JDK (`SSLContext` por defecto; `javax.net.ssl.trustStore` si se necesita una CA de laboratorio, sin código de «confiar en todo»).
- Claves solo por variables de entorno `INCIDESEC_SMTP_CLAVE_INGESTA`, `_POLITICAS`, `_ORDENES`; se validan por forma y nunca se escriben en el registro (comprobado en el humo del JAR: 0 líneas con la clave).
- Respuestas ≤ 1 MiB; JSON estricto (claves repetidas, anidamiento > 32, control sin escapar → error).
- Órdenes y contenido: solo mensajes de ESTA cola, con id válido y destinatario coincidente; el contenido se verifica contra su SHA-256 antes de mostrarse; nunca se abren enlaces ni se ejecutan adjuntos; la lista de cabeceras es blanca (sin `Received`).
- Aislamiento multiorganización: lo garantiza el backend con la clave (organización y fuente salen de la credencial). El servidor no envía organización ni fuente.

## 7. Pruebas (todas en Windows, backend simulado)

| Prueba | Qué comprueba |
|---|---|
| F5-JSON-01 | ida y vuelta; rechazo de claves repetidas, texto sobrante, control, anidamiento, ceros a la izquierda |
| F5-CLI-01 | HTTPS / HTTP solo loopback literal; sin usuario ni consulta; clave por forma sin filtrarla en el error |
| F5-CLI-02 | no sigue redirecciones; respuesta > 1 MiB; tiempo de espera; ruta con `..` rechazada; la clave solo en su cabecera |
| F5-OUT-01 | eventos FILTRADO sin campos de Rspamd, `motivoTecnico` con procedencia; confirmado no se reenvía, también tras reinicio |
| F5-OUT-02 | backend 503: nada se marca, la recepción sigue, backoff; al volver se envía |
| F5-OUT-03 | RECHAZADA y 400: descarte por unidad; 400 de lote se parte |
| F5-OUT-04 | RECHAZAR por política: evento durable 550 sin cola ni contenido |
| F5-POL-01 | PUBLICAR: traducción `ISC_*`, persistencia, confirmación idempotente, reinicio |
| F5-POL-02 | símbolos de Rspamd, `puntuacionMinima`, `spf`, condición desconocida y hash: FALLIDO; la vigente no cambia |
| F5-POL-03 | DESACTIVAR; caché manipulada impide arrancar |
| F5-POL-04 | ciclo completo GET→POST CONFIRMADO; el mensaje siguiente se decide con la nueva |
| F5-ORD-01 | LIBERAR/RETENER: estado real, repetición, otro mensaje, inexistente, inválida; caída simulada entre cambio y registro |
| F5-ORD-02 | ciclo completo; 409 no provoca reejecución |
| F5-CON-01 | lista blanca, texto, HTML, URLs, adjuntos; inexistente, otro destinatario, integridad |
| F5-CFG-01 | opciones y exclusiones |
| F5-COL-01 | `cambiarEstado`: comparar y cambiar, contenido intacto, atributo ajeno rechazado, reinicio |

Regresión: las 138 anteriores siguen pasando (total 154/154, 1 omitida). Humo del JAR: `escenarios_f2_f4.py` 9/9; arranque con `--incidesec-url=http://127.0.0.1:9/…`: 250 a un mensaje y `canal INGESTA fallo (ConnectException); reintento en 1 s … 3 s`. SHA-256 del JAR en Windows: `5b351d1a8e0a0a92ad0c4247c2db7aff0d4d4d065403361261fd1388d76e82a2`.

## 8. Hallazgos y límites de F5

- **H-F5-01 (PENDIENTE):** la caché local es la única copia del conjunto vigente; si se pierde, el servidor arranca sin reglas (ENTREGAR + suelo). El backend no ofrece «leer el conjunto vigente» (NUEVO-15). Mitigación: volver a publicar desde la interfaz.
- **H-F5-02 (PENDIENTE):** el estado de reintento de cada canal vive en memoria; tras reiniciar se reintenta enseguida. No pierde nada.
- **H-F5-03 (INFORMATIVO):** los eventos no llevan `asunto` ni `messageId` (no se guardan en el estado: dato personal y contenido).
- **H-F5-04 (PENDIENTE):** pruebas solo con backend simulado.
- El *shutdown hook* solo interrumpe el hilo; ninguna garantía depende de él.

## 9. Condiciones para F8 (no ejecutadas)

1. Backend en `Incidesec_test` con una fuente CORREO propia y tres credenciales (INGESTA, POLITICAS, ORDENES) creadas desde la interfaz.
2. SMTP propio con `--incidesec-url=http://127.0.0.1:8080/api/ingesta/correo` y las variables de entorno.
3. Comprobar: señal creada, política publicada y APLICADA, orden LIBERAR EJECUTADA, contenido visible. V9 debe existir en la base usada (H-INT-16). No usar staging ni `incidesec_dev`.

## 10. Explicación oral (≈ 1 minuto)

«En F5 conectamos el servidor con IncideSec usando la misma API que ya usaba el gateway de Azure. Cada mensaje aceptado se convierte en una señal; lo importante es que no guardamos el evento aparte: el propio archivo de estado del mensaje es el pendiente, y solo anotamos cuando IncideSec confirma. Por eso un corte después del 250 no pierde el evento. Las políticas se escriben en la interfaz, el servidor comprueba su huella, las traduce a su formato y, si no sabe evaluar una condición, informa el fallo en vez de ignorarla. Las órdenes de liberación las autoriza IncideSec; el servidor solo comprueba que el mensaje existe y está retenido, y cambia su estado de forma atómica.»

## 11. Preguntas de defensa

1. **¿Por qué el estado es el outbox?** Porque así aceptar el mensaje y tener su evento pendiente son el mismo `fsync`. No hay un segundo archivo que pueda faltar.
2. **¿Puede IncideSec recibir un evento dos veces?** Sí (al menos una vez). La identidad del evento (cola, destinatario, fase, segundo) es estable y el backend lo cuenta como DUPLICADA.
3. **¿Por qué no se reutiliza `puntuacionRspamd` para la puntuación ISC?** Porque tienen escalas y significados distintos; una regla «puntuación ≥ 5» escrita pensando en Rspamd daría decisiones erróneas con la ISC.
4. **¿Qué pasa si IncideSec está caído una hora?** El correo se sigue recibiendo y decidiendo con la última política confirmada; los eventos esperan en disco; el hilo reintenta con espera creciente hasta 5 min.
5. **¿Liberar es entregar?** No. Liberar cambia RETENIDO a LIBERADO; la entrega (F6) es otro hecho, con su propio evento ENTREGA.

**Errores a evitar:** decir que hay integración extremo a extremo probada (solo simulada); decir «exactamente una vez»; presentar `ISC_*` como resultados de Rspamd.
