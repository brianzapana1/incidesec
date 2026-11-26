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

## 6. Hallazgos de la documentación A–J de F5–F7 (2026-11-25, lectura de `a3fcdb7`)

> **Origen:** lectura del código por el documentador al escribir `ARCHIVOS/10` a `15`. **Ninguno se ha corregido** (el documentador no modifica código) y **ninguno se ha reproducido con una prueba**: todos quedan como **POR_VERIFICAR** con la prueba indicada. No sustituyen a la matriz de la revisión previa (`17_REVISION_FOCALIZADA_PREVIA_F5_F7.md` §3) ni a los H-F5-* de `18_IMPLEMENTACION_F5_INTEGRACION.md` §8.

| Id | Severidad | Área | Evidencia (ruta y método, `a3fcdb7`) | Descripción | Prueba que lo confirmaría | Documento |
|---|---|---|---|---|---|---|
| **H-DOC-F5F7-01** | **ALTA** | seguridad (evidencia de autenticación) y disponibilidad (F6) | `autenticacion/Dkim.una` (86–131 antes de la validación de la línea 132); `Autenticador.evaluar` (64–66); `Autenticador.cabecera` (99–103); `entrega/EntregaMaildir.copia` (213) | `d=`/`s=` de una firma DKIM inválida llegan sin validar al estado; `cabecera` vuelve a partirlos por comas y espacios. (a) `s=x pass` con `a=rsa-sha1` → la copia muestra `dkim=pass` siendo PERMERROR. (b) `d=x,y` → `ArrayIndexOutOfBoundsException` en `copia`, que aborta `EntregaMaildir.ejecutar` en cada vuelta: los mensajes con id posterior no se entregan | firmar en `PruebasF7` con `s=x pass` y con `d=x,y`, autenticación y `--buzones` activos | `ARCHIVOS/11_ENTREGA.md` §3, `ARCHIVOS/12_AUTENTICACION.md` §3.5 y §5.3 |
| H-DOC-F5F7-02 | MEDIA | seguridad (RFC 8601 §5) | `EntregaMaildir.neutralizar` (238) | En Java, `$` multilínea no casa entre `\r` y `\n`: la rama `\r$` es inalcanzable; un `Authentication-Results: <servidor>` seguido de un salto plegado o de un comentario no se renombra | AR falso `Authentication-Results: smtp.lab.invalid\r\n\t; dkim=pass` en `F7-POL-01` | `ARCHIVOS/11_ENTREGA.md` §1.8 |
| H-DOC-F5F7-03 | MEDIA | disponibilidad (hilo de integración) | `integracion/ClienteIncideSec.enviar` (144–164) | El `timeout` de `HttpRequest` cubre hasta la respuesta, no la lectura del cuerpo con `ofInputStream`/`readNBytes`; un servidor que gotea el cuerpo bloquea órdenes, políticas, entrega local e ingesta | `Simulado` que envía cabeceras y luego 1 octeto cada pocos segundos | `ARCHIVOS/10_INTEGRACION.md` §2.9 |
| H-DOC-F5F7-04 | BAJA | estrictitud JSON | `integracion/Json.cadena` (130–140) | `\u` admite signo (`Integer.parseInt`); sustitutos sueltos admitidos | `Json.leer("\"\\u-001\"")` debe lanzar | `ARCHIVOS/10_INTEGRACION.md` §1.6 |
| H-DOC-F5F7-05 | MEDIA | análisis de adjuntos (lo que F6 entregaría) | `analisis/AnalizadorMensaje.nombreArchivo` (3 argumentos, 329–346) | Solo se revisa el primer nombre (`filename*N`, `filename*`, `filename`, luego `name`); nombres distintos no se marcan: `filename="a.pdf"` + `name="a.exe"` pasa | parte con `filename="a.pdf"` y `name="a.exe"` en `PruebasPoliticas` | `ARCHIVOS/08_ANALISIS.md` §4.1 |
| H-DOC-F5F7-06 | BAJA | operación (guion) | `smtp/scripts/validar-f5-f7-ubuntu.sh` líneas 132, 142, 171 | Matan con el PID sin `propio`, aunque `21_VALIDACION_UBUNTU_F5_F7.md` §3 afirma que se comprueba `/proc/<pid>/cmdline` «antes de matarlo» (solo `limpiar` lo hace) | revisión del guion | `ARCHIVOS/15_GUIONES_F5_F7.md` §1.13 |
| H-DOC-F5F7-07 | BAJA | secreto de laboratorio | `validar-f5-f7-ubuntu.sh` 84–86; `PruebasF7.almacen` | `keytool -storepass <valor>` expone la contraseña en la línea de órdenes mientras se ejecuta; `-storepass:env` lo evitaría (POR_VERIFICAR en el JDK) | `ps`/`/proc` durante el paso 4 | `ARCHIVOS/15_GUIONES_F5_F7.md` §1.8 | **CORREGIDO 2026-11-25** (`-storepass:env`; doc 17 §7.1).
| H-DOC-F5F7-08 | INFORMATIVO | pruebas | `PruebasF5.lista` (431–433) | Método sin llamadores | — | `ARCHIVOS/14_PRUEBAS_F5_F7.md` §2.0 |
| H-DOC-F5F7-09 | BAJA | crecimiento | `Outbox.pendientes/confirmar`, `EntregaMaildir.ejecutar` | Marcadores y rechazos confirmados nunca se purgan; cada vuelta lee todos los estados (O(n) cada 10 s) | carga con muchos mensajes | `ARCHIVOS/10_INTEGRACION.md` §3.5 |
| H-DOC-F5F7-10 | BAJA (solo `Jndi`, no validado) | disponibilidad (DATA) | `ResolutorDns.Jndi`, `Spf.coincide` | Sin presupuesto total de tiempo para SPF/DKIM/DMARC dentro de DATA (3 s por consulta, decenas de consultas posibles) | DNS de laboratorio lento en Ubuntu | `ARCHIVOS/12_AUTENTICACION.md` §1.5 | **CORREGIDO 2026-11-25** (`ResolutorDns.conPresupuesto`, REV3-01; doc 17 §7.1).
| H-DOC-F5F7-11 | BAJA | disponibilidad del propio remitente | `Dkim.etiquetas`, `Autenticador.evaluar`, `Metadatos` (`VALOR_ATRIBUTO` ≤ 8192) | `d=`/`s=` largos y plegados pueden superar 8192 caracteres en `autenticacion.dkim.firmas` → `451` para ese mensaje | firma con `d=` plegado de más de 8192 caracteres | `ARCHIVOS/12_AUTENTICACION.md` §5.2 |
| H-DOC-F5F7-12 | INFORMATIVO | trazabilidad | `ClienteIncideSec.AGENTE` | `User-Agent` `IncideSec-SMTP/0.5` frente a `VERSION` `0.7.0-F7` | — | `ARCHIVOS/10_INTEGRACION.md` §2.0 |
| H-DOC-F5F7-13 | INFORMATIVO | conformidad SPF | `Spf.valor` (413) | `%{r}` admitido fuera de `exp` (el comentario dice «solo en exp») | — | `ARCHIVOS/12_AUTENTICACION.md` §2.12 |
| H-DOC-F5F7-14 | BAJA | operación (discrepancia con F4) | `arranque/Principal.abrirCola` (185) y `main` (98–104) | Una política local inválida sale con **3** («No se pudo abrir la cola: IOException: politica invalida: …»); en F4 era **2** con «Politica invalida: …» (`ARCHIVOS/01_ARRANQUE.md` §2.2) | arranque con una política inválida | `ARCHIVOS/01_ARRANQUE.md` §4.3 |

**Comunicado al coordinador:** H-DOC-F5F7-01 (seguridad e integridad de la evidencia mostrada, y disponibilidad de la entrega), H-DOC-F5F7-02 y H-DOC-F5F7-05 (seguridad) y H-DOC-F5F7-03 (disponibilidad).

> **Actualización del coordinador (2026-11-25):** H-DOC-F5F7-01, 02, 03, 04, 05, 06, 12 y 14 quedaron CORREGIDOS con pruebas REV2-01 a 05 (ver `17_REVISION_FOCALIZADA_PREVIA_F5_F7.md` §7). Los demás siguen como se describen arriba.

> **Actualización del documentador (2026-11-26, A–J actualizados a `8f3c21a`):** estado verificado contra el código actual, **sin ejecutar pruebas** (las cifras de pruebas son las del coordinador).
> - **H-DOC-F5F7-01, 02, 03, 04, 06, 12, 14:** corregidos en `08c129c`; **-07 y -10** en `2709d22` (`-storepass:env`; `ResolutorDns.conPresupuesto`). Las fichas `ARCHIVOS/10`, `11`, `12`, `15` y `01` describen ya el código corregido.
> - **H-DOC-F5F7-05: corregido solo en parte.** `AnalizadorMensaje.hoja` compara `filename` con `name` (`REV2-03`), pero un `filename` distinto de `filename*` **dentro de `Content-Disposition`** sigue sin marcarse (`ARCHIVOS/08_ANALISIS.md` §4.1).
> - **H-DOC-F5F7-04:** corregido lo del signo en el escape unicode de JSON; los sustitutos sueltos siguen admitidos.
> - **H-DOC-F5F7-11:** mitigado por `Autenticador.ficha` (≤ 100 caracteres) y `Dkim.MAX_FIRMAS = 5`; sin prueba dedicada.
> - **H-DOC-F5F7-08, 09 y 13:** sin cambios.

## 7. Hallazgos al documentar F8 y F9 (2026-11-26, lectura de `8f3c21a`)

> **Origen:** lectura del código nuevo (`Evaluaciones`, `Integracion.veredictos/evaluacion`, `Principal.exigirPerfilPublico`, `Configuracion.literal`, los guiones de F8) al escribir `ARCHIVOS/16_EVALUACION_F8_Y_PERFIL_F9.md`. **Ninguno se corrigió** (el documentador no modifica código) y **ninguno se reprodujo con una prueba**: son hallazgos por lectura.

| Id | Severidad | Área | Evidencia (ruta y método) | Descripción | Documento |
|---|---|---|---|---|---|
| **H-F8-01** | **MEDIA** | operación y disponibilidad | `Evaluaciones.pendiente` (103–107); `Integracion.evaluacion` (219–237) | `PENDIENTE_EVALUACION` no caduca ni se purga: backend o IA caídos, `HTTP_400/409` de IncideSec, un original alterado o un veredicto `INCIERTA` lo dejan indefinidamente y consumen cupo de cola; al llenarse, el servidor responde `452 4.3.1`. Es el fallo cerrado buscado, pero sin alarma más que el registro | `ARCHIVOS/16_…` §6 |
| H-F8-02 | BAJA | disponibilidad de la evaluación | `Evaluaciones.pendientesDeEnvio` (112–132) | La ventana de 20 se llena con mensajes cuya entrada nunca puede construirse y deja sin enviar a los demás | `ARCHIVOS/16_…` §2.6 |
| **H-F8-03** | **MEDIA** (para F9) | seguridad del perfil público | `Principal.exigirPerfilPublico` (196–205) | Exige `--tls-almacen` pero no `--tls-obligatorio=true`: STARTTLS opcional, correo en claro posible. `F9-PUB-01` lo permite. **DESCARTADO CON EVIDENCIA (coordinador, 2026-11-26):** RFC 3207 §4 dice que un servidor SMTP referenciado públicamente (MX) MUST NOT exigir STARTTLS para entregar correo local. Exigirlo haría rechazar remitentes legítimos sin TLS; el riesgo queda documentado (STARTTLS oportunista sin MTA-STS/DANE, doc 20 §7) | `ARCHIVOS/01_ARRANQUE.md` §4.5; `ARCHIVOS/16_…` §6 |
| H-F8-04 | BAJA | operación | `EntregaMaildir.ejecutar` (123–127) | Una `RuntimeException` de `entregar` se registra y se reintenta cada vuelta, sin espera ni contador | `ARCHIVOS/11_ENTREGA.md` §3 |
| H-F8-05 | BAJA | disponibilidad | `Integracion.veredictos` (195–217) | Una `IOException` al aplicar un veredicto retiene a los siguientes de la lista | `ARCHIVOS/10_INTEGRACION.md` §6.16 |
| H-F8-06 | BAJA / INFORMATIVO | configuración | `Configuracion.literal` (225–235); `Principal.main` (148) | La expresión de `--escucha` valida solo la forma (admite `999.999.999.999` o `10.0.1`; comportamiento de `getByName` sin probar); el mensaje de error del bind dice siempre `127.0.0.1` | `ARCHIVOS/01_ARRANQUE.md` §1.4a |
| H-F8-07 | INFORMATIVO | defensa en profundidad | `Evaluaciones.resolver` (257–263) | `ENTREGAR`+`LEGITIMO` se aplica sin reconciliar con `decision.accion = RETENER`: la regla vive en el backend | `ARCHIVOS/16_…` §2.11 |
| H-F8-08 | INFORMATIVO | contrato | `Evaluaciones.entrada` (174–185) | No se envía `adjuntos[].sha256` (opcional en el DTO del backend; el ejemplo del doc 22 lo muestra) | `ARCHIVOS/16_…` §2.7 |
| H-F8-09 | INFORMATIVO | privacidad | `Evaluaciones.entrada` | El asunto y hasta 20 000 caracteres de texto de cada mensaje salen hacia el backend (por diseño) | `ARCHIVOS/16_…` §2.7 |
| H-F8-10 | BAJA | guion | `validar-f8-real.sh` 178–181 | El paso 9 (`N2 -ge N1`) no detecta duplicados | `ARCHIVOS/16_…` §5.6 |
| H-F8-11 | INFORMATIVO | guion | `validar-f8-real.sh` 67–70 y 142; `escenarios_f8.py` 41 | `case` demasiado permisivo; `ESPERA_SEGUNDOS=0` aborta por `set -u`; comentario «32 octetos» (son 33) | `ARCHIVOS/16_…` §5 |

**Comunicado al coordinador:** H-F8-03 y H-F8-01 (MEDIA).

## 8. Cómo explicarlo en voz alta (seguridad de F8 y F9, ≈ 1 minuto)

«Con F8, la seguridad del correo aceptado descansa en tres ideas: nada se entrega sin un veredicto autenticado de IncideSec, solo cuatro combinaciones de veredicto y categoría son válidas y el spam, el phishing y el malware acaban en una cuarentena que ninguna orden libera, y todo falla cerrado: si el backend cae, el correo espera. Los límites que conozco: un pendiente no caduca, la regla de retener lo que la política retenía depende del backend, y, para F9, el perfil público exige certificado pero no TLS obligatorio. F9 es una guarda de arranque, no un despliegue: el piloto está en NO-GO.»

## 9. Preguntas difíciles (F8 y F9)

1. **¿Qué pasa si el backend devuelve un veredicto falso de `ENTREGAR`?** Si es incoherente (por ejemplo con `PHISHING`), `Evaluaciones.resolver` lo rechaza; si es `ENTREGAR`+`LEGITIMO` se entrega: la decisión es del motor del backend (H-F8-07).
2. **¿Se puede escuchar en Internet por error?** Solo con `--escucha=<IP>` y cinco requisitos; sin ellos el arranque sale con 2. No exige TLS obligatorio (H-F8-03).
3. **¿Qué dato sale del correo hacia IncideSec?** Asunto y texto (≤ 20 000), URL como texto, metadatos de adjuntos, autenticación e indicadores; nunca el contenido de los adjuntos.
4. **¿Hay *backscatter*?** No: después del `250` nunca se rechaza ni se genera rebote; un bloqueo es cuarentena.
