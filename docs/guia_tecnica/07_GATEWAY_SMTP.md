# 07. Gateway SMTP (opción A: Postfix + Rspamd + adaptador IncideSec)

Verificado contra el código el 2026-11-16 (HEAD `e1ba3a9`). El código manda; los documentos de `docs/` son antecedente.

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
  adaptador/incidesec_adaptador.py  403 líneas, solo biblioteca estándar (Python 3.11+)
  adaptador/test_adaptador.py       330 líneas, 21 pruebas
backend/src/main/java/com/incidesec/backend/integraciones/
  web/IngestaController.java        POST /api/ingesta/correo
  web/dto/CorreoDtos.java           EventoCorreo, LoteCorreoRequest
  servicio/CorreoIngestaService.java, CorreoNormalizador.java, AutenticadorColector.java,
           IngestaService.java, VerificacionGatewayService.java, ClaveApi.java, LimitadorColector.java
  repositorio/CorreoRepositorio.java, IngestaRepositorio.java, CredencialFuenteRepositorio.java
  config/ColectorSecurityConfig.java  cadena de seguridad propia de /api/ingesta/**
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

`senales` (fuente_tipo `CORREO`, estado inicial PENDIENTE: una señal no es un incidente), `senales_correo` (PK `(organizacion_id, senal_id)`, CHECK de acciones y códigos), `adjuntos_correo` (solo metadatos; `ruta_privada` NULL), `ejecuciones_ingesta`, `eventos_auditoria`. `politicas_correo` y `despliegues_politica_correo` existen en V1 pero **ningún código Java las usa** (0 referencias).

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

## 9. PENDIENTE CRÍTICO: colisión entre propuesta de Rspamd y acción efectiva de Postfix

**Estado verificado: SIGUE ABIERTO. El commit `b2f90e8` no lo corrigió.** Evidencia:

- `CorreoNormalizador` mantiene la identidad `cola|huella(destinatario)|fase|segundo`; no incluye origen (Rspamd vs Postfix) ni tipo (propuesta vs acción).
- El adaptador emite ambos hechos con la misma fase `FILTRADO`: `traducir_rspamd` (propuesta, `accionSmtp` ausente) y `TraductorPostfix` para `milter-reject`/`milter-hold`/`hold` (acción efectiva). Si coinciden cola, destinatario y segundo, tienen el mismo `identificadorExterno` y distinto `hash_origen` (acción y payload difieren).
- `CorreoIngestaService` responde entonces `RECHAZADA/CONFLICTO_IDENTIDAD` para el segundo en llegar; el adaptador lo aparta a `rechazados/` y no lo reintenta.
- `gateway/README.md` (fila "Colisión de identidad (abierto)"), `HANDOFF_FABLE_52_INCIDESEC.md` §9.3 ("Límite abierto (ALTO, sin confirmar en laboratorio)") y `PLAN_TRABAJO_PENDIENTE.md` (paso 4: "Resolver la colisión de identidad del gateway") coinciden: pendiente.
- Las pruebas existentes (`CorreoIngestaIT:194`) solo prueban que el mismo identificador con otro contenido da `CONFLICTO_IDENTIDAD`; no hay prueba del escenario real propuesta+efectiva en el adaptador.

Consecuencias posibles: si la propuesta llega primero, se pierde el registro de la acción final (retención o rechazo efectivo) y la señal solo dice `DESCONOCIDA`; el orden inverso pierde la propuesta, con menos impacto. Además, sin el `RECHAZAR` registrado, `verificarCorrelacion` no podría detectar `CONTRADICE_FILTRADO`. No está medido en laboratorio si ocurre en la práctica (el procedimiento de Azure pide revisar `rechazados/` en sus pruebas 4 y 6, no ejecutadas).

Opciones documentadas (decisión pendiente): (a) unir ambos hechos en un solo evento dentro del adaptador; (b) distinguir en la identidad del servidor propuesta y acción efectiva (cambio en `CorreoNormalizador`, con efecto sobre datos ya guardados). **El gateway no puede declararse validado mientras esto siga abierto y sin prueba de laboratorio.**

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

## 12. Opciones B y C (experimentales) y comparación

- **B: Postfix + motor de decisión propio en Java 21** como filtro después de cola con reinyección; Rspamd se conserva. Solo debería retener o marcar, no rechazar (riesgo de backscatter). Estado: DISEÑADO, sin código.
- **C: servidor SMTP propio** (Java o Python): hay que construir cola, reintentos y entrega; riesgo alto de pérdida de mensajes y de open relay. Estado: INVESTIGACIÓN, sin código.
- **Retención y liberación (parte 2 del adaptador, D-GW-02):** DISEÑADA, sin código: no hay API de retenidos, pantalla, ni permiso `CORREO_LIBERAR`. La liberación sería con `postsuper -H` en el gateway, ejecutada localmente por el adaptador que **tira** órdenes de IncideSec (IncideSec no tiene shell remota).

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
| Adaptador, parte 1 (informar eventos) | Sí | Sí, 21 pruebas sintéticas (`python -m unittest -v test_adaptador`, desde `gateway/adaptador`) | **No**: sin Postfix ni Rspamd reales |
| Colisión propuesta/efectiva | Defecto abierto | Sin prueba | — |
| Instalación en VM Azure | — | **NO EJECUTADA** | — |
| Políticas, publicación a Rspamd, retenidos, liberación | No (solo tablas V1 sin uso) | — | — |

En esta redacción no se ejecutaron las pruebas; las cifras son las declaradas en `gateway/README.md` y verificadas por conteo (21 `def test` en el archivo).

## 14. Limitaciones

Formatos de registro de Postfix y de `metadata_exporter` no comprobados con versiones reales; ENTREGA exige FILTRADO previo (sin `metadata_exporter` las entregas se reintentan una hora y se apartan como `SIN_FILTRADO_PREVIO`); una sola instancia de `enviar`; sin código SMTP numérico en los eventos de Postfix; sin cabecera de configuración versionada del gateway.

## 15. Próximos pasos

1. Decidir y corregir la colisión (adaptador o normalizador) con prueba específica.
2. Ejecutar el procedimiento de Azure y las 10 pruebas de laboratorio; revisar `rechazados/`.
3. Validar formatos reales de Postfix/Rspamd.
4. Aprobar D-GW-02 antes de cualquier parte 2 (políticas y liberación autorizada con RBAC y auditoría).
5. Evaluar B y C solo tras la prueba comparativa; no en producción antes.

Enlaces: `02_backend/` (módulos integraciones y señales), `06_WAZUH.md`, `05_BASE_DE_DATOS.md`.
