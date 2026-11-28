# 07. Gateway SMTP (opción A: Postfix + Rspamd + adaptador IncideSec)

Actualizado el 2026-11-16 (segunda parte) sobre `b4d23ed` (rama `feat/gateway-smtp-control`): retención y liberación desde IncideSec (H-13, D-GW-06, §16), credenciales técnicas por función (H-14, D-GW-07, §16) y ALTO-1 resuelto. Antes, el mismo día: H-12 resuelto (D-GW-04) y políticas de correo desde IncideSec (D-GW-05). Verificado contra el código; el código manda y los documentos de `docs/` son antecedente. Cifras de pruebas: `docs/estado/ESTADO_ACTUAL.md` §0.S5.

## 1. Propósito

Explicar cómo IncideSec se entera de lo que hizo un servidor de correo de entrada (gateway) y lo convierte en señales trazables, sin decidir sobre el correo. Se distinguen cinco cosas que suelen confundirse:

| Concepto | Quién lo hace | Dónde queda |
|---|---|---|
| Recepción SMTP (aceptar o no la conexión y el mensaje) | Postfix | Registro de Postfix |
| Validación SPF/DKIM/DMARC | Rspamd (módulos propios) | JSON de `metadata_exporter`, símbolos `R_SPF_*`, `R_DKIM_*`, `DMARC_*` |
| Análisis de contenido (puntuación, símbolos) | Rspamd | `puntuacionRspamd`, `simbolosRspamd` |
| Acción PROPUESTA por el filtro | Rspamd (`action`: `add header`, `reject`, ...) | campo `accionRspamd` |
| Acción EFECTIVA ejecutada | Postfix (`milter-reject`, `milter-hold`, `hold`, `sent`...) | campo `accionSmtp` (+ `codigoRespuestaSmtp`, `estadoRelay`) |

Regla central del código: **la acción efectiva nunca se deduce de la propuesta** (`CorreoNormalizador`: "la accion SMTP efectiva NUNCA se deduce de la propuesta de Rspamd: si no llega, queda DESCONOCIDA").

Resultados posibles de un mensaje: entrega (`ENTREGAR`), entrega con advertencia (`ADVERTIR`), rechazo (`RECHAZAR`, 5xx), diferimiento (`DIFERIR`, 4xx), retención HOLD (`RETENER`), descarte (`DESCARTAR`) y desconocida (`DESCONOCIDA`). La liberación autorizada de un retenido **no existe en el código** (ver sección 12).

## 2. Arquitectura

```mermaid
flowchart TB
  R[MTA remitente] -->|SMTP 25| PF[Postfix]
  PF -->|milter| RS[Rspamd]
  RS -->|metadata_exporter JSON a 127.0.0.1:8765| AD1[adaptador: escuchar]
  PF -->|registro mail.log por stdin| AD2[adaptador: postfix]
  AD1 --> SP[(spool en disco: pendientes/ rechazados/)]
  AD2 --> SP
  SP --> AD3[adaptador: enviar, temporizador cada minuto]
  AD3 -->|HTTPS, X-Incidesec-Api-Key| IC[IngestaController POST /api/ingesta/correo]
  IC --> CI[CorreoIngestaService]
  CI --> CN[CorreoNormalizador]
  CI --> DB[(senales + senales_correo + adjuntos_correo)]
  PF --> BZ[Buzones / servidor de correo]
```

El adaptador corre dentro del gateway; IncideSec no abre puertos hacia el gateway y no ejecuta órdenes en él.

## 3. Estructura de carpetas

```
gateway/
  README.md                         límites conocidos y estado
  adaptador/incidesec_adaptador.py  652 líneas, solo biblioteca estándar (Python 3.11+)
  adaptador/test_adaptador.py       33 pruebas (21 de la parte 1, 7 de políticas y 5 de órdenes)
  scripts/incidesec-postsuper       envoltorio root de `postsuper -H|-h` (H-13); sudoers solo para este archivo
backend/src/main/java/com/incidesec/backend/integraciones/
  web/IngestaController.java        POST /api/ingesta/correo
  web/GatewayPoliticasController.java, GatewayOrdenesController.java   canal del gateway (claves POLITICAS y ORDENES)
  web/OrdenCorreoController.java    /api/correo (retenidos, órdenes, liberar, retener, aprobar, rechazar)
  web/dto/CorreoDtos.java           EventoCorreo, LoteCorreoRequest
  web/dto/OrdenesCorreoDtos.java    órdenes y retenidos
  servicio/CorreoIngestaService.java, CorreoNormalizador.java, AutenticadorColector.java,
           IngestaService.java, VerificacionGatewayService.java, ClaveApi.java, LimitadorColector.java,
           OrdenCorreoService.java (máquina de estados de órdenes), CredencialFuenteService.java (ámbito por función)
  repositorio/CorreoRepositorio.java, IngestaRepositorio.java, CredencialFuenteRepositorio.java, OrdenCorreoRepositorio.java
  config/ColectorSecurityConfig.java  cadena de seguridad propia de /api/ingesta/**; autoridad COLECTOR_<ámbito>
deploy/staging/  docker-compose.yml, Caddyfile, Dockerfiles (backend e IA) y scripts de BD: NO contiene Postfix ni Rspamd
docs/arquitectura/DECISION_GATEWAY_SMTP_A_B_C.md, docs/integraciones/PROCEDIMIENTO_GATEWAY_SMTP_AZURE.md
```

No existen `main.cf`, `master.cf` ni configuración de Rspamd versionados (el procedimiento de Azure solo describe valores a fijar a mano).

## 4. Archivos relevantes y responsabilidades

| Archivo | Responsabilidad |
|---|---|
| `incidesec_adaptador.py` | Traducir Postfix y Rspamd al contrato de ingesta; cola en disco; envío con reintentos e idempotencia. No decide nada sobre el correo. |
| `IngestaController` | Recibir el lote y entregarlo con el contexto de la credencial. No lleva organización en ningún DTO. |
| `AutenticadorColector` | Validar `X-Incidesec-Api-Key`; única productora de `ContextoFuente` (organización y fuente salen de la fila de la credencial). |
| `CorreoNormalizador` | Validar y normalizar cada evento; construir la identidad; reglas de coherencia. Sin BD. |
| `CorreoIngestaService` | Insertar señal + extensión de correo + adjuntos en una transacción; correlación ENTREGA↔FILTRADO; detectar `CONFLICTO_IDENTIDAD`. |
| `IngestaService.procesarLote` | Idempotencia de lote, ingesta parcial, auditoría `INGESTA_REGISTRADA`. |
| `VerificacionGatewayService` | Asistente de solo lectura (`POST /api/integraciones/fuentes/{id}/correo/verificar`): configuración de la fuente CORREO, MX, credencial, recepción de eventos. |
| `OrdenCorreoService` | Órdenes de retención o liberación (H-13, V8): solicitar, aprobar por OTRA persona, rechazar, tomar (la credencial del gateway), cerrar (EJECUTADA o FALLIDA). Cada paso queda en la auditoría de la señal. |
| `CredencialFuenteService` | Claves por función (H-14): `exigirPermisoDeAmbito` al crear y al rotar; una clave vigente por función en fuentes CORREO (409 `GATEWAY_YA_REGISTRADO`). |
| `incidesec-postsuper` (`gateway/scripts/`) | Único privilegio del adaptador: valida la cola (6 a 20 alfanuméricos) y ejecuta `postsuper -H` o `-h` sobre ella. Rechaza `ALL`, `-`, `;` y comodines. |

## 5. El adaptador línea a línea (partes relevantes)

Numeración de `gateway/adaptador/incidesec_adaptador.py`.

- **L1-19** docstring: tres subcomandos (`postfix`, `escuchar`, `enviar`) y la declaración de estado: PROBADO con muestras sintéticas, NO VALIDADO con Postfix ni Rspamd reales.
- **L35-38** constantes: `MAX_LOTE = 100` (igual a `IngestaDtos.MAX_EVENTOS`), tope de 10 000 colas recordadas en memoria, espera máxima 3600 s, y `ESPERA_FILTRADO_S = 3600` (cuánto se reintenta una ENTREGA cuyo FILTRADO no llegó).
- **L43-70 `sanear`**: repite las reglas de `CorreoNormalizador` (topes de longitud, sin caracteres Cc/Cf/Zl/Zp, direcciones válidas, `accionRspamd` en minúsculas con patrón, puntuación numérica |p| ≤ 1000). Un campo inválido se recorta u omite para no perder el evento entero por contenido hostil del remitente.
- **L75-92 cola en disco**: `_escribir` escribe en `.tmp`, `fsync` y `os.replace` (atómico). `encolar` crea un archivo por evento `pendientes/<time_ns>-<sha256[:16]>.json`; el nombre ordena por llegada y su prefijo de 20 dígitos es la hora de encolado.
- **L95-109** `_apartar` mueve a `rechazados/` con un `.motivo`; `_reintentar_luego` renombra a `<base>.rN.json`: **nombre nuevo = clave de idempotencia nueva**, para que IncideSec reevalúe el evento.
- **L112-117** `_SinRedireccion`: la clave del colector nunca sigue una redirección (prueba `test_la_clave_no_sigue_una_redireccion`).
- **L120-208 `enviar`**: lee `estado.json` (fallos, próximo intento). Si `ahora < proximo` devuelve `EN_ESPERA`. Agrupa hasta 100 archivos. La clave de idempotencia del lote es `"gw-" + sha256(nombres de archivos)[:40]`, cumple `[A-Za-z0-9_.:-]{1,180}` del servidor y es estable en reintentos del mismo lote. Cabeceras: `Content-Type: application/json` y `X-Incidesec-Api-Key`. Manejo de respuestas:
  - HTTP 400/413 con más de un evento: reenvía uno a uno; 400/413/422 con uno: aparta (`HTTP_<código>`).
  - 3xx/401/403/429/5xx y errores de red: no se pierde nada, se reintenta con espera `min(60·2^(fallos-1), 3600)` s.
  - Respuesta `repetida` con `fallidos`: el servidor no dice cuál se rechazó; se reenvía uno a uno.
  - Resultado `RECHAZADA` por evento: si el motivo es `SIN_FILTRADO_PREVIO` y el evento tiene menos de una hora, se reintenta (el FILTRADO de Rspamd puede llegar después); si no, se aparta.
  - Un evento solo sale de la cola con 2xx o rechazo definitivo.
- **L213-221** expresiones de Postfix: línea de registro (ISO o syslog tradicional), `to=<..> relay=.. dsn=.. status=..`, y `milter-reject|milter-hold|hold` **ancladas al final** (`; from=<..> to=<..> proto=.. helo=<..>`) para que un asunto con `; from=<` no suplante remitente o destinatario (corrección de `b2f90e8`).
- **L234-288 `TraductorPostfix`**: memoriza `message-id` y `from` por identificador de cola; `removed` olvida la cola; `NOQUEUE` se ignora (límite conocido: los rechazos previos a la cola no se informan).
  - ENTREGA: `sent`→`ENTREGADO` con `accionSmtp=ENTREGAR`; `deferred`→`PENDIENTE`; `bounced`/`expired`→`FALLIDO` (sin acción: no se afirma lo que el registro no dice).
  - FILTRADO efectivo: `milter-reject` con clase 5.x.x→`RECHAZAR`, 4.x.x→`DIFERIR`, sin clase no se supone ninguna; `milter-hold`/`hold`→`RETENER`. El texto de `hold: header ...` (contenido) no se copia.
  - No emite código SMTP numérico (no figura en estas líneas).
- **L306-347 `traducir_rspamd`**: un evento FILTRADO por destinatario; sin `qid` no se informa. Mapea símbolos a SPF/DKIM/DMARC. `accionRspamd` = lo que Rspamd propuso; **`accionSmtp` queda ausente (DESCONOCIDA)**.
- **L350-372 `crear_receptor`**: HTTP solo en `127.0.0.1`, sin autenticación, máximo 1 MB, 204/400/503; sin log por petición (contendría correos).
- **L377-399 `main`**: `enviar` exige `INCIDESEC_URL` con `https://` y `INCIDESEC_CLAVE_COLECTOR` por entorno; código de salida 1 si hay error distinto de `EN_ESPERA`.

Pruebas (`test_adaptador.py`, 21): `EnvioTest` (10: entrega, sin red, error de servidor/credencial, rechazo parcial, división 400/413, lotes de 100 y archivo ilegible, respuesta repetida, fallo de lectura, ENTREGA sin FILTRADO previo, no seguir redirecciones), `PostfixTest` (7) y `RspamdTest` (3, más una prueba adicional de saneado de contenido hostil). Usan un servidor local en `127.0.0.1`. No hay ninguna prueba de la colisión descrita en la sección 9.

## 6. Conexión con `POST /api/ingesta/correo`

1. `ColectorSecurityConfig` (`@Order(1)`, `securityMatcher("/api/ingesta/**")`, CSRF desactivado, sesión STATELESS): cadena aparte de la de usuarios; la autenticación de máquina no usa cookies.
2. `AutenticadorColector.autenticar`: analiza la cabecera `X-Incidesec-Api-Key` (`ClaveApi.CABECERA`), busca la credencial vigente por identificador público, compara huellas en tiempo constante (también con huella ficticia si no existe), límite por IP de fallos y por credencial (429), y responde un único `401 CLAVE_API_INVALIDA`. Los fallos con credencial conocida se auditan como máximo una vez por minuto (`COLECTOR_AUTENTICACION_FALLIDA`).
3. `IngestaController.correo` pasa `colector.contexto()` (organización + fuente salidos de la credencial, nunca del cuerpo) y el `LoteCorreoRequest` (`idempotenciaClave` ≤ 180, `eventos` 1..`MAX_EVENTOS`).
4. `IngestaService.procesarLote` con tipo esperado `CORREO`: relee la fuente con `FOR SHARE`, activa y de ese tipo; si no, `403 FUENTE_NO_AUTORIZADA` (mensaje único). Idempotencia de lote por `ejecuciones_ingesta`; si la clave ya existe devuelve el resultado guardado con `repetida=true`. Cada evento se acepta o rechaza por separado (estado `COMPLETADA`/`PARCIAL`/`FALLIDA`). Un error inesperado revierte todo el lote. Audita `INGESTA_REGISTRADA`.
5. Respuesta `IngestaResponse`: `resultados[i].resultado` = `REGISTRADA`, `DUPLICADA` o `RECHAZADA` (+ `motivo` fijo).

### Identidad y deduplicación del evento

`CorreoNormalizador` (línea 119-120):

```
identificadorExterno = ("q:"+cola | "s:"+sesion) + "|" + sha256(destinatario en minúsculas)[0:32] (o "*") + "|" + fase + "|" + epochSecond(fechaEvento)
```

`senales` tiene el índice único `ux_senales_externas (organizacion_id, fuente_tipo, fuente_clave, identificador_externo)`. `CorreoIngestaService` inserta con `insertarSiNueva` (`ON CONFLICT DO NOTHING`). Si ya existía, compara `hash_origen`: igual → `DUPLICADA` (idempotente); distinto → `RECHAZADA` con `CONFLICTO_IDENTIDAD` (nunca sobrescribe la señal original). El hash cubre identidad, título, segundo, payload y descripción (acción, código, relay, SPF/DKIM/DMARC, motivo).

### Reglas de coherencia (`CorreoNormalizador`)

Fase `FILTRADO|ENTREGA`; `ENTREGA` exige cola; fecha entre `FECHA_MINIMA` y el futuro tolerado; `RECHAZAR`/`DESCARTAR`/`RETENER` solo con relay `NO_APLICA`; `ENTREGADO` solo con `ENTREGAR|ADVERTIR` y fase `ENTREGA`; código 200-599 coherente (`RECHAZAR`≥500, `DIFERIR` 4xx, resto <300); máximo 100 símbolos y 20 adjuntos; direcciones de correo dentro de `motivoTecnico`/`referenciaLog` se reemplazan por `[direccion]`; el título no lleva el asunto. Todo rechazo lleva un código fijo (`FASE_INVALIDA`, `RELAY_INCONSISTENTE`, ...) y nunca devuelve el dato recibido.

### Correlación

`verificarCorrelacion` (solo para ENTREGA): sin FILTRADO previo de la misma cola y destinatario → `SIN_FILTRADO_PREVIO`; si algún FILTRADO previo es `RECHAZAR` o `DESCARTAR` → `CONTRADICE_FILTRADO`. `RETENER` sí puede terminar en entrega (liberación futura).

### Persistencia

`senales` (fuente_tipo `CORREO`, estado inicial PENDIENTE: una señal no es un incidente), `senales_correo` (PK `(organizacion_id, senal_id)`, CHECK de acciones y códigos), `adjuntos_correo` (solo metadatos; `ruta_privada` NULL), `ejecuciones_ingesta`, `eventos_auditoria`. `politicas_correo` y `despliegues_politica_correo` existen en V1 y las usa `PoliticaCorreoRepositorio` desde D-GW-05 (2026-11-16), sin cambio de esquema. [HISTÓRICO 2026-11-14: «ningún código Java las usa».]

## 7. Flujo entre clases

```mermaid
flowchart TB
  A[adaptador enviar] --> B[IngestaController.correo]
  B --> C[AutenticadorColector]
  C --> D[CorreoIngestaService.ingerir]
  D --> E[IngestaService.procesarLote]
  E --> F[CorreoNormalizador.normalizar]
  E --> G[CorreoRepositorio.accionesFiltrado]
  E --> H[IngestaRepositorio.insertarSiNueva]
  H --> I[CorreoRepositorio.insertarExtension y insertarAdjunto]
  E --> J[AuditoriaService.registrarAtomico]
```

## 8. Flujo de datos

Mensaje → Postfix (línea de registro) y Rspamd (JSON) → eventos saneados → archivos en `pendientes/` → lote ≤ 100 → HTTPS → normalización → `senales` + `senales_correo` → (futuro) revisión, asociación a incidente y correlación con otras señales (módulo señales, ver `02_backend/`). Solo metadatos: nunca el cuerpo ni el contenido de adjuntos.

## 9. Colisión entre propuesta de Rspamd y acción efectiva de Postfix (H-12: RESUELTA en el servidor, D-GW-04)

**Estado (2026-11-16): RESUELTO en el servidor, commit `7dadfd9`.** `CorreoNormalizador` añade `|P` a la identidad de un FILTRADO sin acción efectiva, y `CorreoRepositorio.accionesFiltrado` contrasta la ENTREGA solo con el último FILTRADO de la cola y destinatario (ventana de 5 min). Probado con datos sintéticos (`CorreoNormalizadorTest`, `CorreoIngestaIT`); **NO VALIDADO** con Postfix y Rspamd reales. Dos acciones efectivas distintas con la misma identidad siguen dando `CONFLICTO_IDENTIDAD`. El texto siguiente es el diagnóstico del 2026-11-15, antes de la corrección, y se conserva como historial.

Evidencia del diagnóstico (HISTÓRICA):

- `CorreoNormalizador` mantiene la identidad `cola|huella(destinatario)|fase|segundo`; no incluye origen (Rspamd vs Postfix) ni tipo (propuesta vs acción).
- El adaptador emite ambos hechos con la misma fase `FILTRADO`: `traducir_rspamd` (propuesta, `accionSmtp` ausente) y `TraductorPostfix` para `milter-reject`/`milter-hold`/`hold` (acción efectiva). Si coinciden cola, destinatario y segundo, tienen el mismo `identificadorExterno` y distinto `hash_origen` (acción y payload difieren).
- `CorreoIngestaService` responde entonces `RECHAZADA/CONFLICTO_IDENTIDAD` para el segundo en llegar; el adaptador lo aparta a `rechazados/` y no lo reintenta.
- `gateway/README.md` (fila "Colisión de identidad (abierto)"), `HANDOFF_FABLE_52_INCIDESEC.md` §9.3 ("Límite abierto (ALTO, sin confirmar en laboratorio)") y `PLAN_TRABAJO_PENDIENTE.md` (paso 4: "Resolver la colisión de identidad del gateway") coinciden: pendiente.
- Las pruebas existentes (`CorreoIngestaIT:194`) solo prueban que el mismo identificador con otro contenido da `CONFLICTO_IDENTIDAD`; no hay prueba del escenario real propuesta+efectiva en el adaptador.

Consecuencias posibles: si la propuesta llega primero, se pierde el registro de la acción final (retención o rechazo efectivo) y la señal solo dice `DESCONOCIDA`; el orden inverso pierde la propuesta, con menos impacto. Además, sin el `RECHAZAR` registrado, `verificarCorrelacion` no podría detectar `CONTRADICE_FILTRADO`. No está medido en laboratorio si ocurre en la práctica (el procedimiento de Azure pide revisar `rechazados/` en sus pruebas 4 y 6, no ejecutadas).

Opciones documentadas (2026-11-15): (a) unir ambos hechos en un solo evento dentro del adaptador; (b) distinguir en la identidad del servidor propuesta y acción efectiva (cambio en `CorreoNormalizador`, con efecto sobre datos ya guardados). **Elegida (b), D-GW-04, el 2026-11-16.** [HISTÓRICO: «el gateway no puede declararse validado mientras esto siga abierto» sigue siendo válido para la validación con Postfix y Rspamd reales.]

## 10. Dependencias

Python 3.11+ (estándar), Postfix, Rspamd con `metadata_exporter` (formato JSON), systemd (temporizador de `enviar`), HTTPS hacia IncideSec. Backend: Spring Boot, JDBC (`CorreoRepositorio`, `IngestaRepositorio`), Jackson.

## 11. Validaciones y seguridad

- Doble saneado (adaptador y normalizador); rechazos con código fijo.
- Clave solo por variable de entorno; solo `https://`; sin redirecciones.
- La organización sale de la credencial; recurso/fuente ajena → mensaje único.
- Receptor local sin autenticación: cualquier proceso local puede encolar (gateway dedicado).
- Cola y `rechazados/` guardan remitente, destinatario y asunto en claro y no se depuran solos (directorio 0750, vigilancia de disco).
- Reinicio de `postfix` pierde Message-ID y remitente recordados.
- Los rechazos previos a la cola (`NOQUEUE`) no se informan.
- Claves por función (D-GW-07, H-14; 2026-11-16): INGESTA, POLITICAS y ORDENES son claves distintas con autoridades distintas. Una clave de eventos ya no confirma políticas (ALTO-1 resuelto). Crear y rotar POLITICAS exige `CORREO_POLITICAS_PUBLICAR`; ORDENES, `CORREO_LIBERAR_APROBAR`.
- Órdenes (D-GW-06, H-13): el adaptador comprueba con `postqueue -j` el estado real del mensaje antes de ejecutar; LIBERAR exige cola hold; RETENER exige cola sin retener; si IncideSec informa el destinatario, debe figurar en el mensaje. Un registro local (`ordenes-resueltas.json`) impide repetir `postsuper` si la confirmación se pierde.
- Políticas (D-GW-05): la huella SHA-256 protege la integridad del texto; la autenticidad la dan TLS y la clave. El adaptador escribe el archivo de forma atómica y restaura el anterior si falla. `incidesec_politicas.lua` ante un archivo ilegible lanza `error()`: NO PROBADO.

## 12. Opciones B y C (experimentales) y comparación

- **B: Postfix + motor de decisión propio en Java 21** como filtro después de cola con reinyección; Rspamd se conserva. Solo debería retener o marcar, no rechazar (riesgo de backscatter). Estado: DISEÑADO, sin código.
- **C: servidor SMTP propio** (Java o Python): hay que construir cola, reintentos y entrega; riesgo alto de pérdida de mensajes y de open relay. Estado: INVESTIGACIÓN, sin código.
- **Políticas (parte 2 del adaptador, D-GW-05; 2026-11-16):** IMPLEMENTADAS y PROBADAS en backend y con adaptador sintético; Lua NO PROBADO. El adaptador **tira** la política y las órdenes fijas (`ORDENES_APLICAR`); nada de la API se ejecuta. Endpoints en `docs/pruebas/GUIA_POSTMAN_WINDOWS.md` §4.24.
- **Retención y liberación (H-13, D-GW-06; 2026-11-16): IMPLEMENTADA y PROBADA en backend, adaptador sintético y envoltorio; NO VALIDADA con Postfix ni Rspamd reales.** Tabla `ordenes_correo` (V8, aplicada en `Incidesec_test`). Ver §16. La liberación manual (`postsuper -H` a mano) deja de ser la vía prevista, pero el procedimiento manual sigue sirviendo como respaldo.

| Herramienta | ¿Necesaria? | Motivo | Laboratorio IncideSec | MYPE/PYME real |
|---|---|---|---|---|
| IncideSec | Obligatoria | Es el producto: registro, riesgo, correlación, seguimiento | Portátil del estudiante (`Incidesec_test`) | Servidor propio, VPS o nube con PostgreSQL |
| Postfix | Solo para la integración de correo | Recepción, colas, retención y entrega | VM de Azure (preparada, no instalada) | Gateway de la empresa, delante de su servidor o proveedor de correo |
| Rspamd | Solo para la integración de correo | SPF/DKIM/DMARC y puntuación | Misma VM | Mismo gateway |
| Adaptador IncideSec | Solo para la integración de correo | Informa eventos a IncideSec | Misma VM | Mismo gateway |
| Ubuntu | Opcional | Cualquier Linux con Postfix y Rspamd sirve | Ubuntu 24.04 | La distribución que administre la empresa |
| Dovecot | Opcional | Buzón de prueba | Sí | No, si ya usa Microsoft 365, Google Workspace u otro |
| VPS/VM en la nube | Opcional | IP pública para el gateway | Azure for Students | VPS, nube o servidor propio |
| Cloudflare | Opcional | DNS del dominio | Solo registros del subdominio | El proveedor DNS existente |
| Wazuh | Opcional | Fuente de señales de equipos, independiente del correo | VM aparte (ver `06_WAZUH.md`) | Propio, compartido o ninguno |
| Nginx / Tailscale | Propias del laboratorio | Acceso privado | Sí | No son requisitos del producto |

## 13. Pruebas y estado real

| Parte | Implementado | Probado | Validado |
|---|---|---|---|
| Ingesta `/api/ingesta/correo` y normalizador | Sí | Sí (`CorreoNormalizadorTest`, `CorreoIngestaIT`) | No con tráfico real |
| Asistente de verificación del gateway | Sí | Sí, con DNS simulado | No |
| Adaptador, partes 1, 2 y 3 (informar eventos; políticas; órdenes) | Sí | Sí con datos sintéticos (`python -m unittest -v test_adaptador`, desde `gateway/adaptador`): **33/33** (2026-11-16, segunda parte; 28/28 antes, sin las 5 pruebas de `OrdenesTest`) | **No**: sin Postfix ni Rspamd reales |
| Órdenes de retención y liberación (H-13, D-GW-06) | Sí (backend, adaptador `ordenes`, envoltorio, `RetenidosPage`) | Sí: `OrdenesCorreoIT` 3/3; `OrdenesTest` 5/5; envoltorio probado con `sh`; `vitest` 331/331 | **No**: sin Postfix ni Rspamd reales; EJECUTADA no se ha visto como entrega |
| Claves por función (H-14, D-GW-07) y permisos de correo (D-SEC-CORREO) | Sí | Sí en backend: `PoliticasCorreoIT` 4/4, `OrdenesCorreoIT` 3/3, `PermisosCatalogoTest`, `SeguridadPoliticaIT` 12/12 | No |
| Colisión propuesta/efectiva (H-12, D-GW-04) | Sí (`CorreoNormalizador`, `CorreoRepositorio`) | Sí, sintética (`CorreoNormalizadorTest`, `CorreoIngestaIT` 12/12, 2026-11-16) | No con Postfix y Rspamd reales |
| Políticas de correo desde IncideSec (D-GW-05) | Sí (backend, endpoints, adaptador `politicas`, Lua, pantalla) | Sí en backend (`PoliticaCorreoValidadorTest`, `PoliticasCorreoIT` 3/3, `ColectorIngestaIT` 11/11) y adaptador sintético; **Lua NO PROBADO**; pantalla NO EJECUTADA en navegador | No |
| Validación manual sin IncideSec (Azure, SMTP-01 a SMTP-05) | Postfix 3.8.6 y Rspamd 4.3.0 instalados | Manual, reportada por el estudiante; no automatizada | Parcial (gateway sin IncideSec); sin adaptador en la VM |
| Guía de validación con IncideSec (GW-01 a GW-13) | Documento (`docs/integraciones/GUIA_VALIDACION_MANUAL_GATEWAY_SMTP.md`) | **NO EJECUTADA** | — |
| Retenidos y liberación (H-13) | Sí (ver la fila anterior) | Sí, ver fila anterior | No |
| Lua `gateway/rspamd/incidesec_politicas.lua` (cola `quarantine` a HOLD) | Sí (archivo) | **NO PROBADO** (sin Lua ni Rspamd en el equipo) | No |

Las cifras de Maven de 2026-11-16 están comprobadas en `backend/target/surefire-reports` y `failsafe-reports`. Las del adaptador: 28/28 con `-v`.

## 14. Limitaciones

EJECUTADA (orden de Postfix aceptada) no es entrega: la entrega solo la confirma un evento ENTREGA posterior; las órdenes APROBADAS no tienen expiración ni cancelación (decisión pendiente); la retención y la aprobación no caducan; `quarantine` como HOLD sin probar; Postfix y Rspamd reales sin probar. Formatos de registro de Postfix y de `metadata_exporter` no comprobados con versiones reales; ENTREGA exige FILTRADO previo (sin `metadata_exporter` las entregas se reintentan una hora y se apartan como `SIN_FILTRADO_PREVIO`); una sola instancia de `enviar`; sin código SMTP numérico en los eventos de Postfix; sin cabecera de configuración versionada del gateway.

## 15. Próximos pasos

1. [HECHO 2026-11-16, D-GW-04] Colisión corregida en el servidor. Pendiente: validarla con Postfix y Rspamd reales.
2. Instalar el adaptador en la VM y ejecutar GW-01 a GW-13 (`docs/integraciones/GUIA_VALIDACION_MANUAL_GATEWAY_SMTP.md`); revisar `rechazados/`.
3. Validar formatos reales de Postfix/Rspamd.
4. [HECHO 2026-11-16, D-GW-05 y D-GW-06] Políticas y retención o liberación desde IncideSec implementadas. Pendiente: probarlas con Rspamd y Postfix reales (§13).
5. [HECHO 2026-11-16, D-GW-07] ALTO-1 resuelto (claves por función). ALTO-2 mitigado: una clave vigente por función (POR VERIFICAR si basta para la auditoría). Pendientes: MEDIO-6 (despliegue atascado) y BAJO-17 (auditoría de la confirmación sin credencial).
6. Evaluar B y C solo tras la prueba comparativa; no en producción antes.

## 16. Órdenes de retención y liberación (H-13) y claves por función (H-14), 2026-11-16

**Estado: IMPLEMENTADO y PROBADO con pruebas de backend, adaptador sintético y envoltorio; NO VALIDADO con Postfix ni Rspamd reales.** Decisiones D-GW-06 y D-GW-07; base de datos V8 (`ordenes_correo`, `credenciales_fuente.ambito`), D-DB-54.

Flujo extremo a extremo:

1. Un usuario con `SENALES_LEER` ve `/correo/retenidos` (`GET /api/correo/retenidos`). El remitente y el asunto solo aparecen con `SENALES_LEER_CONTENIDO`.
2. Pide la retención (`POST /api/correo/senales/{senalId}/retener`, `CORREO_RETENER`; nace APROBADA) o la liberación (`POST /api/correo/senales/{senalId}/liberar`, `CORREO_LIBERAR_SOLICITAR`; nace SOLICITADA). Una sola orden abierta por mensaje y tipo (índice único parcial; 409 `ORDEN_EN_CURSO`). Otros códigos de conflicto: `YA_LIBERADO`, `MENSAJE_NO_RETENIDO`, `MENSAJE_NO_RETENIBLE`, `MENSAJE_SIN_COLA`, `YA_ENTREGADO`, `ORDEN_NO_PENDIENTE`.
3. Liberar exige que otra persona de la organización la apruebe (`POST /api/correo/ordenes/{id}/aprobar`, `CORREO_LIBERAR_APROBAR`; 409 `MISMO_SOLICITANTE` si es la misma) o la rechace.
4. El adaptador del gateway, con la clave de ámbito ORDENES de la fuente CORREO, tira las órdenes aprobadas (`GET /api/ingesta/correo/ordenes`). Cada orden la toma una credencial (EN_PROCESO).
5. El adaptador (`ordenes`) comprueba el estado real del mensaje con `postqueue -j`; ejecuta `incidesec-postsuper liberar|retener <cola>` solo si el estado real coincide (LIBERAR exige cola hold; RETENER, cola sin retener) y, si IncideSec informó el destinatario, figura en el mensaje; guarda el resultado en `ordenes-resueltas.json`; y lo confirma (`POST /api/ingesta/correo/ordenes/{id}/resultado`). Solo la credencial que tomó la orden puede cerrarla (409 `GATEWAY_DISTINTO`).
6. EJECUTADA significa que Postfix aceptó la orden. La entrega del mensaje la confirma únicamente un evento ENTREGA posterior (`entregaConfirmada`).

Claves por función (H-14): `INCIDESEC_CLAVE_COLECTOR` (INGESTA: eventos), `INCIDESEC_CLAVE_POLITICAS` (POLITICAS: descargar y confirmar políticas) e `INCIDESEC_CLAVE_ORDENES` (ORDENES: tirar y confirmar órdenes). Cada una solo sirve a su función (`ColectorSecurityConfig`). Crear o rotar POLITICAS exige `CORREO_POLITICAS_PUBLICAR`; crear o rotar ORDENES exige `CORREO_LIBERAR_APROBAR`. Una fuente CORREO admite una clave vigente por función.

Límites y pruebas: `OrdenesCorreoIT` 3/3; `OrdenesTest` 5/5 (adaptador, sintético); `PoliticasCorreoIT` 4/4; envoltorio probado con `sh`. NO EJECUTADO: Rspamd y Postfix reales, la VM, navegador y Postman `8s`. Pendientes: MEDIO-6 y BAJO-17 (`gateway/README.md`). La expiración de órdenes quedó resuelta (ver el párrafo siguiente).

Expiración y cancelación (D-GW-08, 2026-11-16; IMPLEMENTADO y PROBADO por `OrdenesCorreoIT` 4/4; NO VALIDADO con Postfix ni Rspamd reales). Plazos: SOLICITADA 24 h; APROBADA sin tomar 60 min desde su decisión; EN_PROCESO no expira. `OrdenCorreoService.expirar` pasa las vencidas a CANCELADA con resultado `EXPIRADA`; se invoca desde `solicitarLiberacion`, `retener`, `decidir` y `pendientes`, y además desde el barrido programado de 60 s (`OrdenesCorreoProgramado`; ver el párrafo de la fase A). Una APROBADA vencida no llega al gateway porque `pendientes` expira antes de tomar, en la misma transacción. `POST /api/correo/ordenes/{id}/cancelar` cancela una SOLICITADA o APROBADA (409 `ORDEN_NO_CANCELABLE` en otro caso). Límites: los listados muestran el estado guardado hasta que se toca la señal o el gateway consulta; una EN_PROCESO no expira: si la credencial que la tomó queda revocada o la confirmación no llega, queda atascada sin salida automática (pendiente de decisión). `cancelar` exige separación de funciones por tipo (403 `ACCESO_DENEGADO`), no sobrescribe `motivo_decision`, y aprobar revalida la entrega (409 `YA_ENTREGADO`). Hallazgos de auditoría: 4 y 7 corregidos, 6 y 9 mitigados, 8 aceptado (`docs/pruebas/2026-11-16/INFORME_FASE_A_GATEWAY_LOCAL.md` §2). Botón de cancelar en el frontend: IMPLEMENTADO (`0123aa3`). Reconciliar sin interfaz (NO IMPLEMENTADO).

Fase A (2026-11-16; commits `fa96036`, `29a5a40`, `3138f62` y `0123aa3`; IMPLEMENTADO y PROBADO en backend; NO VALIDADO con Postfix ni Rspamd). Las guardas de `decidir`, `finalizar`, `cancelar`, `reconciliar` y `tomar` filtran el estado en la sentencia y el servicio lanza 409 si no cambia exactamente una fila. `expirar` usa `FOR UPDATE SKIP LOCKED`. `EXPIRADA` no es un estado SQL: es CANCELADA con `resultado_codigo = 'EXPIRADA'`. El barrido de 60 s (`OrdenesCorreoProgramado`, apagable con `incidesec.correo.ordenes.barrido=false`) alerta una vez cada EN_PROCESO sin confirmar a los 30 min (`CORREO_ORDEN_ATASCADA`) y nunca la cancela ni la reejecuta. `POST /api/correo/ordenes/{id}/reconciliar` (`CORREO_LIBERAR_APROBAR`; `resultado` EJECUTADA o FALLIDA y `motivo`) cierra la orden con `RECONCILIADA_MANUAL` y auditoría con actor, sin ejecutar nada en Postfix. El adaptador usa `tomar_cerrojo` (`flock` en `spool/ordenes.lock`) y se ha probado en simulación (`gateway/simulacion/ciclo_simulado.py`, `GatewayAdaptadorSimulacionIT` 1/1). El módulo Lua usa `set_pre_result` en forma de tabla; su validación en Rspamd sigue pendiente (SMTP-06). Procedimiento manual: `docs/integraciones/PRUEBA_MANUAL_LUA_HOLD_UBUNTU.md` (NO EJECUTADO). Detalle y cifras: `docs/pruebas/2026-11-16/INFORME_FASE_A_GATEWAY_LOCAL.md`. NO PROBADO: el cerrojo en Ubuntu, el barrido en un servidor real, la reconciliación desde la interfaz (no existe), y cancelar o reconciliar desde otra organización (404).

Preparación de SMTP-06A (2026-11-16, sin commit; D-GW-10): el adaptador confirma una política como `CONFIRMADO` solo si el registro de Rspamd (`/var/log/rspamd/rspamd.log`) prueba que el módulo Lua cargó exactamente las políticas esperadas, con sus versiones; si no, restaura el archivo anterior y confirma `FALLIDO` (`CARGA_DISTINTA` o `CARGA_NO_VERIFICABLE`). El módulo Lua valida cada política al cargar, omite las activas inválidas con aviso y evalúa cada política con `pcall`. Qué está confirmado, qué no y el flujo completo: `docs/aprendizaje/gateway/FLUJO_POSTFIX_MILTER_RSPAMD_LUA.md`. Prueba manual en la VM (NO EJECUTADA): `docs/integraciones/PRUEBA_MANUAL_LUA_HOLD_UBUNTU.md` (v2). Lo no confirmado: carga automática de `lua.local.d`, `set_pre_result` desde postfiltro, `quarantine` como HOLD y el efecto de `reload` sobre el módulo.

## 17. Políticas de correo: simulador, conflictos, sincronización y corrección del Lua (2026-11-17, sin commit)

**Estado: IMPLEMENTADO y PROBADO AUTOMÁTICAMENTE en backend y adaptador; el Lua corregido NO VALIDADO en Rspamd. Decisión D-GW-12.** Detalle y cifras en `docs/estado/ESTADO_ACTUAL.md` §0.S13.

- **Lua (`gateway/rspamd/incidesec_politicas.lua`, línea 16):** el cierre del comentario largo pasa de `]]]` a `]]`. El `]` sobrante causaba `unexpected symbol near ']'` en `rspamadm configtest` en la VM de Azure (defecto introducido en `47f228f`). Procedimiento de prueba en Ubuntu: `docs/pruebas/2026-11-17/PROCEDIMIENTO_CORRECCION_LUA_UBUNTU.md`. `LuaSintaxisTest` (`gateway/adaptador/test_adaptador.py`) solo comprueba el texto; no sustituye a `rspamadm configtest`. La cabecera del Lua sigue citando la validación en Azure de la versión anterior.
- **Simulador (`PoliticaCorreoSimulador`, sin BD):** evalúa un mensaje contra las políticas: cumple, coincidentes, primera (la que gana) y conflictos (`SOMBREADA`, `REDUNDANTE`, `PRIORIDAD_IGUAL`).
- **Servicio (`PoliticaCorreoService`):** `simular`, `conflictos` y `sincronizacion` (`NO_APLICADA`, `PENDIENTE`, `ERROR`, `SINCRONIZADA`, `DESINCRONIZADA`); el campo `sincronizacion` viaja en `PoliticaResponse`. La simulación siempre responde tipo `SIMULACION` y `aplicadaEnGateway=false`.
- **Endpoints:** `POST /api/integraciones/fuentes/{id}/politicas-correo/simular` (`CORREO_POLITICAS_GESTIONAR`) y `GET /api/integraciones/fuentes/{id}/politicas-correo/conflictos` (`FUENTES_LEER`). Controlador: `PoliticaCorreoController`.
- **Paridad Java-Lua:** `backend/src/test/resources/politicas/casos-paridad.json` (11 casos). Los evalúa `PoliticaCorreoSimuladorTest` (Java) y deben dar lo mismo con el Lua en Ubuntu. Esa comparación Lua NO EJECUTADA.
- **Adaptador (`incidesec_adaptador.py`, `politica_aplicada()`):** lee las opciones del símbolo `INCIDESEC_POLITICA` (`codigo:version` y `ACCION_SOLICITADA`, `FALLO_APLICAR` o `FALLO_APLICAR_DIFERIDO`) y las envía en `motivoTecnico` como `POLITICA codigo:version ESTADO` del evento FILTRADO. No prueba que el mensaje quedara retenido: la retención efectiva la informa Postfix (`milter-hold`).
- **Service Token de Cloudflare Access (2026-11-17, sin commit; D-GW-13):** `enviar`, `politicas` y `ordenes` añaden `CF-Access-Client-Id` y `CF-Access-Client-Secret` si se definen `INCIDESEC_CF_ACCESS_CLIENT_ID` e `INCIDESEC_CF_ACCESS_CLIENT_SECRET` (las dos o ninguna; forma `[A-Za-z0-9._-]{8,256}`; si no, `main` sale con código 2). La clave técnica `X-Incidesec-Api-Key` no cambia. **NO VALIDADO** contra Cloudflare real; `AccesoCloudflareTest` 4/4 con datos sintéticos. Guía: `docs/pruebas/2026-11-17/CLOUDFLARE_ACCESS_SERVICE_TOKEN_GATEWAY.md`.
- **Frontend:** `/correo/politicas` con `PoliticasCorreoPanel` (el diálogo `PoliticasCorreoDialog` lo envuelve), `SimuladorPoliticas`, conflictos y estado de sincronización.
- **Permisos y sincronización automática (2026-11-17, sin commit; S17):** `_escribir` deja `politicas.json` con modo 0640 y grupo `_rspamd`; `lectura_rspamd` verifica antes de recargar que Rspamd lo lee y que otros no lo escriben, y si falla marca `FALLIDO` y restaura. `sincronizar_exclusivo` usa el cerrojo `politicas.lock`. `gateway/scripts/instalar-politicas.sh` instala el servicio y el temporizador de 30 s solo para políticas (NO EJECUTADO en Ubuntu). Pruebas sintéticas: `test_adaptador` 55 OK, 8 omitidas en Windows (`PermisosPoliticasTest`, solo POSIX, no ejecutadas).
- **Ingesta del registro de Postfix (2026-11-17, sin commit; S18):** `postfix --archivo` sigue el registro con posición persistente en `<spool>/postfix.pos` (entrega al menos una vez); `GET /api/correo/retenidos` añade fuente, motivo técnico de milter-hold y política aplicada. Instalación `gateway/scripts/instalar-ingesta.sh`: NO EJECUTADA en Ubuntu. Detalle: `docs/estado/ESTADO_ACTUAL.md` §0.S18.

Pruebas reales (2026-11-17): `mvn test` 385 OK; `PoliticasCorreoIT` 5/5 contra `Incidesec_test`; `PoliticaCorreoSimuladorTest` 8/8; `test_adaptador.py` 44 OK y 3 omitidas en Windows; `tsc` y `lint` limpios; `pnpm test` 339 OK + 1 nueva (`fuentes.test.tsx` 18/18).

NO EJECUTADO: Lua en Rspamd y `rspamadm configtest`; comparación de paridad en Ubuntu; `EmpaquetadoIT`; `probar-arranque.ps1`; `iniciar-demo.ps1` (solo análisis de sintaxis); Newman; pruebas en Ubuntu o Azure.

Pendiente: validar el Lua corregido en Ubuntu/Azure (`configtest`, `reload`, caso negativo); Dovecot y Nivel 2 (diseño en `docs/arquitectura/NIVEL2_BUZONES_Y_DESTINOS_SMTP.md`, sin ejecutar); MX de `mayecy.com`; registro A de `mx1` ausente.

Enlaces: `02_backend/` (módulos integraciones y señales), `06_WAZUH.md`, `05_BASE_DE_DATOS.md`, `docs/estado/ESTADO_ACTUAL.md` §0.S6 y §0.S13, `docs/academico/MATRIZ_TRAZABILIDAD.md`.

## 18. Visor de contenido, estados de liberación e instalador de ÓRDENES (2026-11-17, sin commit)

**Estado: IMPLEMENTADO y PROBADO en backend (`ContenidoCorreoIT` 3/3, `OrdenesCorreoIT` 9/9 contra `Incidesec_test`), adaptador sintético (69 OK y 8 omitidas en Windows) y frontend (vitest 365/365). NO VALIDADO con Postfix ni Rspamd reales. `instalar-ordenes.sh` NO EJECUTADO en Ubuntu.** Decisiones D-GW-14 y D-GW-15. Cifras y pendientes: `docs/estado/ESTADO_ACTUAL.md` §0.S19. Procedimiento: `docs/pruebas/2026-11-17/PROCEDIMIENTO_ORDENES_LIBERACION_Y_CONTENIDO.md`.

- **Contenido bajo demanda (D-GW-14):** `POST /api/correo/senales/{senalId}/contenido` (202; `SENALES_LEER_CONTENIDO`) → el gateway lo toma con `GET /api/ingesta/correo/ordenes/contenido` (clave ORDENES) → `incidesec-postcat` ejecuta `postcat -q` (salida ≤ 2 MiB) → `POST /api/ingesta/correo/ordenes/contenido/{id}` → la persona lo lee con `GET /api/correo/contenido/{id}`. Vive solo en memoria del backend (90 s la solicitud, 5 min el resultado); solo lo lee quien lo pidió. La auditoría (`CORREO_CONTENIDO_SOLICITADO`, `_ENTREGADO` o `_FALLIDO`, `_CONSULTADO`) no contiene el texto (probado en `ContenidoCorreoIT`).
- **Clases:** `integraciones/servicio/ContenidoCorreoService` (`solicitar`, `consultar`, `pendientes`, `resultado`); `integraciones/web/ContenidoCorreoController`; `integraciones/web/dto/ContenidoCorreoDtos` (límites: 200 000 caracteres de texto, 400 000 de HTML, 200 URLs, 50 adjuntos solo con metadatos).
- **Adaptador (`incidesec_adaptador.py`):** `analizar_mensaje` interpreta la salida de la cola; `cuerpo_de_postcat` extrae lo que hay entre `*** MESSAGE CONTENTS` y `*** HEADER EXTRACTED` (**formato real de `postcat -q` NO VALIDADO**: si no se reconoce, el visor responde «formato desconocido»); `_resolver_contenido` comprueba que la cola exista y que el destinatario coincida; `ejecutar_contenido` hace la llamada. La orden `ordenes` atiende también contenido. Cabeceras solo de lista blanca.
- **Estados de entrega:** `OrdenResponse.entrega` vale `ENTREGADO` (`status=sent`), `DIFERIDO` (`status=deferred`), `FALLIDO` (bounced o expired) o `null` (aún no informado). Lo calcula `OrdenCorreoRepositorio.entregaDespues` solo sobre una LIBERAR EJECUTADA, con el último evento de entrega de la cola y destinatario. `EJECUTADA` sigue sin significar entrega. `atascada` marca una EN_PROCESO sin confirmar a los 30 min.
- **Scripts (`gateway/scripts/`):**
  - `incidesec-postcat`: envoltorio root de solo lectura (`postcat -q <cola>`); sudoers solo para este archivo.
  - `instalar-ordenes.sh`: instala los envoltorios, un sudoers propio y la unidad `incidesec-ordenes.service` con `incidesec-ordenes.timer` cada 10 s. **Instala y verifica, no activa.** Sus verificaciones usan colas inválidas a propósito y comprueban que el usuario no puede ejecutar `postsuper` ni `postcat` directamente. Reversa al final del script.
  - `empaquetar-pruebas-linux.ps1`: carpeta plana con LF y `SHA256SUMS` (en la VM, `sha256sum -c SHA256SUMS`); incluye los scripts de órdenes.
  - `instalar-ingesta.sh`: corregido; acepta la ruta del adaptador y rechaza uno antiguo.
- **Liberación directa:** SUPERADA por §19 (2026-11-18): implementada, con V9 aplicada en `Incidesec_test`.
- **Límites:** una instancia del backend; un reinicio pierde las consultas en curso; el visor no se ha visto con un correo real; la orden aprobada de `F3B74405E5` no se ha ejecutado.

## 19. Liberación directa (V9) y activación permanente de ÓRDENES (2026-11-18, sin commit)

**Estado: IMPLEMENTADO y PROBADO en backend (`LiberacionDirectaIT` 8 pruebas; integración completa 445/0 fallos en `Incidesec_test`; unitarias 387/0) y en frontend (vitest 371/371). NO VALIDADO con Postfix, Rspamd ni la VM. `activar-ordenes.sh` solo con `bash -n`. V9 NO aplicada en `incidesec_staging`.** Esta sección sustituye la mención de la liberación directa de §18. Decisiones: D-GW-15 (confirmada por el usuario el 2026-11-18), D-GW-16, D-GW-17 y D-DB-57.

- **Qué hace:** con la política DIRECTA de la organización, quien tiene `CORREO_LIBERAR_DIRECTO` crea una orden ya APROBADA (`aprobacion = DIRECTA`, `decidida_por = solicitada_por`) si el correo está retenido, no hay entrega previa y el puntaje está dentro del tope. El gateway la toma y ejecuta solo `incidesec-postsuper liberar <cola>`, tras comprobar que la cola está en `hold` y que el destinatario coincide. En DOBLE (defecto) el flujo no cambia: otra persona aprueba. Flujo completo: `docs/pruebas/2026-11-18/PROCEDIMIENTO_LIBERACION_DIRECTA_Y_ACTIVACION_ORDENES.md` §1.
- **Política:** `configuracion_organizacion.liberacion_correo` (DOBLE|DIRECTA) y `liberacion_directa_max_puntuacion` (`NUMERIC(6,2)`, opcional). `GET /api/correo/liberacion/politica` (`SENALES_LEER`); `PUT /api/correo/liberacion/politica` (`CORREO_POLITICAS_PUBLICAR`; cuerpo `{modo, maxPuntuacion?, sinTope?}`). En DIRECTA el tope se decide siempre (`maxPuntuacion` o `sinTope: true`; si falta, 400). En DOBLE un tope ausente conserva el anterior. Auditoría `CORREO_LIBERACION_POLITICA_CAMBIADA` con antes y después.
- **Tope y puntaje:** el puntaje es el de la misma señal, o el evento de Rspamd de la misma cola y destinatario dentro de 1 h (`OrdenCorreoRepositorio.puntuacion`, `interval '1 hour'`). Con tope y sin puntaje conocido, la liberación cae a DOBLE (falla cerrado). Sin tope, cualquier puntaje.
- **Clases:** `OrdenCorreoService` (`solicitarLiberacion`, `directa`, `politicaLiberacion`, `fijarPolitica`); `OrdenCorreoRepositorio` (`insertarDirecta`, `politica`, `fijarPolitica`, `puntuacion`); `OrdenCorreoController`; `OrdenesCorreoDtos` (`PoliticaLiberacionRequest`, `PoliticaLiberacionResponse`, `OrdenResponse.aprobacion` y `gatewayRetrasado`, `RetenidoResponse.liberacionDirecta`); `Permisos.CORREO_LIBERAR_DIRECTO`. `POST .../liberar` acepta `CORREO_LIBERAR_SOLICITAR` o `CORREO_LIBERAR_DIRECTO`; cancelar acepta también `CORREO_LIBERAR_DIRECTO`.
- **`gatewayRetrasado`:** APROBADA que el gateway no ha tomado tras un minuto (gateway caído o servicio inactivo). Nada se ha liberado en ese caso; la pantalla lo dice.
- **Base (V9):** `ordenes_correo.aprobacion` (DOBLE por defecto); 3 CHECK (`ck_ordenes_correo_cuatro_ojos`, `ck_ordenes_correo_liberar_decidida`, `ck_ordenes_correo_directa`); trigger `trg_proteger_evidencia_ordenes_correo` (BEFORE UPDATE: `aprobacion`, `solicitada_por` y `decidida_por` no se reescriben). Reversa `V9__liberacion_directa_ROLLBACK.sql`, que falla si existen órdenes DIRECTA.
- **Concesión del permiso:** `backend/sql/propuestas/conceder_liberar_directo_admin.sql` (rol ADMIN de UNA organización; idempotente; auditoría `CONCESION_PERMISO_LIBERAR_DIRECTO`). Ensayado con ROLLBACK en `Incidesec_test`; NO ejecutado en staging.
- **Gateway:** `gateway/scripts/activar-ordenes.sh` (NUEVO): comprueba la instalación de `instalar-ordenes.sh` por nombre, fija `--intervalo` (3 a 60 s) con drop-in y ejecuta `systemctl enable --now incidesec-ordenes.timer`. Arranca solo tras reiniciar la VM. Detener: `sudo systemctl disable --now incidesec-ordenes.timer`. `instalar-ordenes.sh` lo usa; `empaquetar-pruebas-linux.ps1` lo incluye. Solo `bash -n`.
- **Latencia:** NO medida. Estimación del procedimiento §5: la mitad del intervalo en promedio, más una llamada HTTPS (a través de Cloudflare), más `postsuper`.
- **Límites:** DIRECTA conserva el plazo de 60 min de APROBADA: si el gateway estuvo caído, la orden se cancela y hay que volver a pulsar «Liberar correo». Una orden DIRECTA impide ejecutar `V9__liberacion_directa_ROLLBACK.sql` (hay que restaurar el respaldo). Una persona con el permiso y la política puede liberar sola (D-GW-17). POR VERIFICAR: en DOBLE, `sinTope: true` conserva el tope (lectura del código; ninguna prueba lo cubre).
- **Pendiente de validación real:** `activar-ordenes.sh` en la VM; V9 en `incidesec_staging`; una orden real y su entrega; formato real de `postcat -q`; reinicio de la VM con el temporizador habilitado; Newman sobre la colección reimportada (`docs/pruebas/GUIA_POSTMAN_WINDOWS.md` §4.25).

## 20. F8: evaluación previa a la entrega, `motor-correo-v2` y consulta de estado (2026-11-28; D-IA-ARQ-01)
- **Flujo:** la cola SMTP deja el mensaje en `PENDIENTE_EVALUACION`; el backend (`EvaluacionCorreoProgramado`) lo evalúa con IA 1 (TF-IDF + LinearSVC), el motor determinista (`MotorCorreoV2`) decide y el gateway toma el veredicto por `GET /api/ingesta/correo/ordenes/veredictos`. Nexo solo explica después, sin cambiar el veredicto. `motor-correo-v1` (consenso de dos IA) se conserva para trazabilidad; el motor se elige con `incidesec.correo.evaluacion.motor` (por defecto `v2`).
- **Falla cerrado:** abstención, modelo no validado (salvo laboratorio: `INCIDESEC_CORREO_EVALUACION_PERMITIR_NO_VALIDADO` solo con perfil `lab` o `test`), entrada incompleta o salida inválida → INCIERTA, sin veredicto y sin entrega. La cola SMTP no distingue INCIERTA de pendiente.
- **Consulta de estado:** `GET /api/ingesta/correo/ordenes/evaluaciones/estado?cola=` (clave ORDENES, hasta 50 colas de la fuente de la clave; devuelve `cola`, `estado`, `veredicto`; `SIN_EVALUACION` si no existe; 400 con id inválido; sin texto). La usa `smtp/scripts/validar-f8-real.sh` (paso 6) para terminar en cuanto todas las evaluaciones son terminales; si el backend no responde 200 vuelve a la espera completa y lo avisa.
- **Pruebas:** `MotorCorreoV2Test`, `EvaluacionCorreoV2Test` (unitarias, ejecutadas: backend 445/445); `EvaluacionCorreoV2IT` (6) y `EvaluacionCorreoIT` (8) ejecutadas contra `Incidesec_test` el 2026-11-28, todas pasan. **Causa del HTTP 500 de la cuarta corrida:** `estados` era `@Transactional(readOnly = true)` pero `fuenteGateway()` lee la fuente con `SELECT … FOR SHARE`, que PostgreSQL rechaza en una transacción de solo lectura (`cannot execute SELECT FOR SHARE in a read-only transaction`, comprobado con psql en sesión de solo lectura); corregido a `@Transactional` y fijado por `EvaluacionCorreoTransaccionTest`. Detalle por método: `docs_maestra/MODULOS/18_SERVIDOR_SMTP_PROPIO/22_F8_DECISION_PREENTREGA_DOS_IA.md` §11.