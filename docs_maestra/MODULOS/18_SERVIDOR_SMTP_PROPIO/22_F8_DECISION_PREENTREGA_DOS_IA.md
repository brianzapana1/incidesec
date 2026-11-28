# 22 — F8: decisión preentrega obligatoria con las dos IA (diseño y contrato v1)

> **ESTADO (2026-11-25):** PROPUESTO → en implementación. Este documento es el **contrato** que siguen el servidor SMTP propio (`smtp/`), el backend (`backend/`), el servicio Python (`ia/`) y el frontend. Decisión: **D-CORREO-IA-01** (`docs/estado/DECISIONES_TECNICAS.md`). Cambia el alcance anterior de la IA (que solo **asistía**) **únicamente para el correo**; Wazuh sigue con confirmación humana.

> **ACTUALIZACIÓN D-IA-ARQ-01 (2026-11-28; código en `ab8864b` y en el árbol sin confirmar):** el motor por defecto del backend es **`motor-correo-v2`**: **IA 1 (TF-IDF + LinearSVC) es la única clasificación que decide** y **Nexo solo explica la decisión después, de forma asíncrona** (§11). El texto de este documento (§1, §5.2, §5.5, §6, §8.4 y §10) describe el contrato **v1** (consenso de las dos IA), que se **conserva** para trazabilidad y se elige con `incidesec.correo.evaluacion.motor=v1`; cada punto afectado lleva su nota. El requisito «ambas IA deben coincidir» está sustituido por D-IA-ARQ-01.

## 1. Requisito

> **Nota v2:** con `motor-correo-v2` (por defecto) la decisión depende solo de IA 1; Nexo no entra en el motor. Lo que sigue es el requisito original (v1).

Todo correo que el servidor propio acepta pasa por **las dos IA** (clasificador TF-IDF + LinearSVC y Nexo con Qwen local) antes de que se permita entregarlo. La decisión la toma **código determinista** del backend (motor `motor-correo-v1`), no un modelo. Ningún mensaje sin decisión válida se entrega. Spam, phishing e indicios de malware **no** se pueden liberar por ninguna vía ordinaria.

## 2. Momento de aceptación: por qué no se decide antes del 250

Se evaluaron dos opciones:

| Opción | Ventaja | Problema |
|---|---|---|
| A. Veredicto **síncrono** antes del `250` | Un rechazo `550` llega al remitente en la misma sesión | Nexo con Qwen local tarda de segundos a más de un minuto; el backend o el túnel pueden estar caídos. Mantener la sesión SMTP abierta tanto consume conexiones (F3), y con el backend caído habría que responder `451` a **todo** el correo. Un fallo de la IA se convertiría en pérdida de disponibilidad |
| B. Aceptación **durable** en `PENDIENTE_EVALUACION`, no entregable hasta un veredicto autenticado | El `250` sigue dependiendo solo de lo local (F2–F4). Un backend caído no pierde ni entrega nada; el correo espera | El remitente no recibe un `550` por la IA. **No** se genera rebote (sin *backscatter*): el bloqueo es una cuarentena |

**Decisión: B**, combinada con lo que ya existía antes del `250`:
- Antes del `250` siguen las decisiones **técnicas** locales de F3–F4 (abuso, antirrelay, smuggling, política `ISC_*` con `RECHAZAR` → `550` y `DIFERIR` → `451`). Esas no necesitan IA.
- Después del `250` **nunca** se responde `550` (esa sesión ya terminó) ni se envía un rebote. Un mensaje aceptado **nunca se borra**: queda en un estado no entregable con su evidencia.

## 3. Estados del mensaje en el servidor SMTP

Con `--evaluacion-obligatoria`, todo lo que la política acepta (ENTREGAR, ADVERTIR o RETENER) entra en `PENDIENTE_EVALUACION`. La acción de la política se conserva en `decision.accion`.

```mermaid
stateDiagram-v2
    [*] --> PENDIENTE_EVALUACION: 250 (persistido)
    PENDIENTE_EVALUACION --> PENDIENTE_ENTREGA: veredicto ENTREGAR
    PENDIENTE_EVALUACION --> RETENIDO: veredicto RETENER_LIBERABLE
    PENDIENTE_EVALUACION --> BLOQUEADO: veredicto RETENER_NO_LIBERABLE o BLOQUEAR
    RETENIDO --> LIBERADO: orden LIBERAR (DOBLE o DIRECTA)
    PENDIENTE_ENTREGA --> ENTREGADO
    LIBERADO --> ENTREGADO
    PENDIENTE_ENTREGA --> ENTREGA_FALLIDA
    BLOQUEADO --> [*]: se conserva (sin entrega, sin liberación)
```

| Estado | ¿Se entrega? | ¿LIBERAR? | ¿RETENER? |
|---|---|---|---|
| `PENDIENTE_EVALUACION` | No | No (`NO_EN_HOLD`) | No (`NO_APLICABLE`): evitaría el veredicto |
| `RETENIDO` (= retenido **liberable**) | No | Sí | — |
| `BLOQUEADO` (= retenido **no liberable**; categoría en `evaluacion.categoria`) | No | No (`NO_LIBERABLE`) | No (`NO_APLICABLE`) |

`BLOQUEADO` agrupa los dos casos que pide el requisito: `RETENER_NO_LIBERABLE` (spam) y `BLOQUEAR` (phishing, indicio de malware). La diferencia queda en el atributo `evaluacion.veredicto`.

## 4. Flujo extremo a extremo

```mermaid
sequenceDiagram
    participant C as Cliente SMTP
    participant S as SMTP propio (Java)
    participant B as Backend IncideSec
    participant DB as PostgreSQL (Incidesec_test)
    participant P as FastAPI (TF-IDF+LinearSVC)
    participant Q as Ollama / Qwen (Nexo)
    C->>S: DATA
    S->>S: F2 persistir + F4 analisis ISC_* + F7 SPF/DKIM/DMARC
    S-->>C: 250 (PENDIENTE_EVALUACION)
    S->>B: POST /api/ingesta/correo (evento FILTRADO, INGESTA)
    B->>DB: senales + senales_correo
    S->>B: POST /api/ingesta/correo/evaluaciones (entrada minima, INGESTA)
    B->>DB: evaluaciones_correo (PENDIENTE)
    loop EvaluacionCorreoProgramado
        B->>P: POST /v1/clasificar-correo
        B->>Q: evaluador de correo (JSON estricto, sin herramientas)
        B->>B: motor-correo-v1 (determinista)
        B->>DB: veredicto + motivos + versiones; incidente si corresponde
    end
    S->>B: GET /api/ingesta/correo/ordenes/veredictos (ORDENES)
    S->>S: comprueba sha256 y estado; comparar-y-cambiar
    S->>B: POST /ordenes/veredictos/{id}/resultado
    S->>S: F6 entrega Maildir solo si PENDIENTE_ENTREGA o LIBERADO
```

La señal la crea el evento FILTRADO de F5, sin cambios. La evaluación se enlaza con la señal por `(organizacion, fuente, smtp_queue_id)`. El motor **no** decide mientras no exista la señal, así que todo correo decidido queda trazado como señal.

## 5. Contrato HTTP v1

Autenticación, límites y cabeceras: iguales que en F5 (doc 18 §2). Las rutas nuevas encajan en la configuración de seguridad existente (`ColectorSecurityConfig`): `/api/ingesta/correo/evaluaciones` exige el ámbito **INGESTA** y `/api/ingesta/correo/ordenes/veredictos/**` exige **ORDENES**. No se crean ámbitos nuevos.

### 5.1 `POST /api/ingesta/correo/evaluaciones` (INGESTA)

```json
{
  "smtpQueueId": "0123456789ABCDEFGHIJ",
  "sha256": "<64 hex del original aceptado>",
  "remitente": "a@b.test",
  "destinatarios": ["x@lab.invalid"],
  "asunto": "...",
  "texto": "texto plano extraido (HTML sin etiquetas), <= 20000 caracteres",
  "urls": ["http://... como TEXTO, nunca se abren"],
  "adjuntos": [{"nombre": "f.pdf", "tipo": "application/pdf", "tamano": 1234}],  // sha256 opcional; el SMTP v1 no lo envía
  "autenticacion": {"spf": "PASS", "dkim": "NONE", "dmarc": "FAIL"},
  "indicadores": ["ISC_URL", "ISC_REPLY_TO_DISTINTO"],
  "accionPolitica": "ENTREGAR",
  "versionPolitica": "<politicaId o 'local'>",
  "truncado": false,
  "fechaAceptacion": "2026-11-25T12:00:00Z"
}
```

Validación (400 `ENTRADA_INVALIDA` si falla):
- `smtpQueueId` `^[0-9A-Za-z]{6,20}$`; `sha256` `^[0-9a-f]{64}$`.
- `asunto` ≤ 998; `texto` ≤ 20 000; `urls` ≤ 50, cada una ≤ 2048; `adjuntos` ≤ 50; `destinatarios` 1..100.
- `indicadores` ≤ 64 con `^ISC_[A-Z_]{1,60}$`; `autenticacion.*` `^[A-Z]{2,12}$`.
- `accionPolitica` ∈ {ENTREGAR, ADVERTIR, RETENER}.

Respuestas:
- `202 {"id": "<uuid>", "estado": "PENDIENTE"}`.
- Repetición con el mismo `sha256`: `200` con la misma fila (idempotente).
- Mismo `smtpQueueId` con otro `sha256`: `409 CONFLICTO_IDENTIDAD`.

### 5.2 `GET /api/ingesta/correo/ordenes/veredictos` (ORDENES)

```json
{"veredictos": [{"id": "<uuid>", "smtpQueueId": "...", "sha256": "...", "veredicto": "ENTREGAR",
  "categoria": "LEGITIMO", "motivos": ["AMBAS_IA_LEGITIMO"], "versionMotor": "motor-correo-v1"}]}
```

Entrega, como mucho, 50 veredictos `PENDIENTE` de la fuente de la credencial. Los marca `EN_PROCESO` para esa credencial, igual que `OrdenCorreoService.pendientes`.

> **Nota v2:** con `motor-correo-v2`, `versionMotor` vale `motor-correo-v2` y los motivos son `IA1_PHISHING`, `IA1_SPAM` o `IA1_LEGITIMO` (más `POLITICA_RETENER`, `DMARC_FAIL` o `TECNICO_ADJUNTO_PELIGROSO`); el ejemplo anterior es de v1 (`AMBAS_IA_LEGITIMO`). El contrato JSON no cambia.

### 5.3 `POST /api/ingesta/correo/ordenes/veredictos/{id}/resultado` (ORDENES)

- Cuerpo: `{"estado": "APLICADO" | "FALLIDO", "codigo": "APLICADO" | "NO_EN_COLA" | "HASH_DISTINTO" | "ESTADO_NO_EVALUABLE" | "VEREDICTO_INVALIDO"}`.
- Solo lo puede confirmar la credencial que tomó el veredicto (`GATEWAY_DISTINTO`).
- Repetir el mismo resultado es idempotente; uno distinto devuelve `409`.

### 5.6 `GET /api/ingesta/correo/ordenes/evaluaciones/estado?cola=<id>[&cola=<id>…]` (ORDENES; nuevo, D-IA-ARQ-01, sin confirmar)

- Implementación: `GatewayOrdenesController.estados` → `EvaluacionCorreoService.estados` → `EvaluacionCorreoRepositorio.estadosPorCola`. Solo lectura, ámbito ORDENES (mismo que `/veredictos`: no amplía permisos); la organización y la fuente salen de la clave.
- Entrada: de 1 a 50 parámetros `cola`, cada uno `[0-9A-Z]{20}`. Sin colas, más de 50 o un identificador inválido: `400 SOLICITUD_INVALIDA`.
- Respuesta `200`: `{"evaluaciones": [{"cola": "...", "estado": "...", "veredicto": "..."|null}]}`, una entrada por cola distinta y en el orden pedido. `estado` es el de la evaluación (`PENDIENTE`, `EN_PROCESO`, `DECIDIDA`, `INCIERTA`) o **`SIN_EVALUACION`** si la cola no existe para esa fuente. **Sin texto, sin categoría y sin motivos.**
- Para qué sirve: distinguir `INCIERTA` (terminal, el mensaje no se entrega) de una evaluación que aún no terminó. El SMTP no puede hacerlo: en ambos casos la cola sigue en `PENDIENTE_EVALUACION`.
- Un backend anterior a este endpoint no lo tiene: `validar-f8-real.sh` lo detecta (no responde 200) y vuelve a la condición antigua (§11.6).

### 5.4 `POST /v1/clasificar-correo` (FastAPI, solo 127.0.0.1, `X-Incidesec-Ia-Token`)

- Petición: `{"asunto": str, "texto": str, "urls": [str]}`.
- Respuesta: `{"categoria": "LEGITIMO|SPAM|PHISHING", "abstencion": bool, "margenes": {...}, "umbrales": {...}, "modelos": [{"version_modelo", "sha256_modelo", "estado", "version_taxonomia"}], "version_cascada": "correo-cascada-v1"}`.
- Sin modelos cargados: `503`.
- El margen de LinearSVC **no** es una probabilidad: no se muestra como porcentaje.

### 5.5 Evaluador de correo de Nexo (backend → Ollama, sin herramientas)

> **Nota v2:** `EvaluadorCorreoLlm.evaluar` (esta sección) solo lo usa `motor-correo-v1`. Con v2 Nexo no clasifica: `EvaluadorCorreoLlm.explicar` redacta la explicación de una decisión ya tomada (§11.4).

- **Instrucciones** versionadas en `backend/src/main/resources/ia/evaluador-correo-v1.txt`.
- **Entrada:** los campos de 5.1 en un bloque delimitado, declarados como **datos no confiables**, más el resultado del clasificador y los `ISC_*` con su procedencia.
- **Salida exigida** (JSON exacto, sin claves extra): `{"categoria": "LEGITIMO|SPAM|PHISHING|MALWARE_INDICIO|INCIERTO", "indicadores": [{"tipo": "URL|REMITENTE|ADJUNTO|TEXTO|AUTENTICACION", "cita": "<= 200"}], "explicacion": "<= 400"}`.

Validación en Java:
- Las claves y los valores enumerados deben ser exactos.
- Cada `cita` debe ser una subcadena literal de la entrada (*grounding*); si no lo es, se descarta.
- Una categoría distinta de LEGITIMO o INCIERTO **sin** ningún indicador citado se trata como `INCIERTO`.
- Una salida que no se puede analizar es un **error** y se reintenta; nunca se interpreta.

## 6. Motor `motor-correo-v1` (determinista, por prioridad)

> **Desde 2026-11-28 (D-IA-ARQ-01) el motor por defecto es `motor-correo-v2` (§11.2).** `MotorCorreo` (v1) está intacto y se usa solo con `incidesec.correo.evaluacion.motor=v1`; sus evaluaciones previas no se reinterpretan ni se modifican.

Entradas: T (indicadores `ISC_*`, autenticación, `accionPolitica`, `truncado`), C (clasificador) y L (Nexo).

| # | Condición | Resultado | Motivo |
|---|---|---|---|
| 1 | T contiene `ISC_ADJUNTO_EJECUTABLE`, `ISC_ADJUNTO_MACROS` o `ISC_DOBLE_EXTENSION` | **BLOQUEAR**, categoría `MALWARE_INDICIO` (indicio, no malware confirmado: no se ejecuta ni se analiza el archivo) | `TECNICO_ADJUNTO_PELIGROSO` |
| 2 | Falta C o L, error, *timeout* o salida fuera de esquema | 5 reintentos tras el primer fallo (6 intentos en total; esperas de 1, 2, 4, 8 y 16 min); al agotarse, **INCIERTA** sin veredicto | `IA_NO_DISPONIBLE` / `SALIDA_INVALIDA` |
| 3 | C viene de un modelo no `VALIDADO`, y no se permite explícitamente (`incidesec.correo.evaluacion.permitir-modelo-no-validado`, solo perfiles `lab`/`test`) | **INCIERTA** | `MODELO_NO_VALIDADO` |
| 4 | T con análisis incompleto (`ISC_CABECERA_MALFORMADA`, `ISC_MIME_MALFORMADO`, `ISC_LIMITE_ANALISIS`, `ISC_ERROR_ANALISIS`) o `truncado` | **INCIERTA** | `ENTRADA_INCOMPLETA` |
| 5 | C se abstiene o L = INCIERTO | **INCIERTA** | `ABSTENCION` |
| 6 | C ≠ L | **INCIERTA** | `DESACUERDO` |
| 7 | C = L = PHISHING | **BLOQUEAR** (PHISHING) | `AMBAS_IA_PHISHING` |
| 8 | C = L = SPAM | **RETENER_NO_LIBERABLE** (SPAM) | `AMBAS_IA_SPAM` |
| 9 | C = L = LEGITIMO y (`accionPolitica` = RETENER o DMARC = FAIL) | **RETENER_LIBERABLE** | `POLITICA_RETENER` / `DMARC_FAIL` |
| 10 | C = L = LEGITIMO | **ENTREGAR** (con ADVERTIR se mantiene la cabecera de advertencia) | `AMBAS_IA_LEGITIMO` |

Notas:
- La regla 1 se aplica aunque las IA fallen: una evidencia técnica de bloqueo **no** la rebaja ninguna respuesta del LLM. Las dos IA se consultan igualmente, para la traza.
- **INCIERTA** no produce veredicto. El mensaje sigue en `PENDIENTE_EVALUACION` en el SMTP: no se entrega, no se libera y no se borra. Una reevaluación futura (otra versión del motor o de los modelos) es la única salida; queda **pendiente** de implementar con permiso propio.
- El LLM nunca decide solo: solo hay veredicto cuando **las dos** IA coinciden, o por la regla técnica 1.

## 7. Incidente automático (`criterio-incidente-correo-v1`)

Se crea un incidente automáticamente **solo** con veredicto BLOQUEAR (PHISHING o MALWARE_INDICIO) y cuando la fuente lo tiene configurado en `fuentes_integracion.configuracion_no_secreta`:

```json
{"evaluacionObligatoria": true, "incidentesAutomaticos": true,
 "incidentesCreadoPor": "<uuid de un usuario ACTIVO de la organización>",
 "incidentesCategoriaPhishing": "<uuid categorias_incidente>", "incidentesCategoriaMalware": "<uuid>"}
```

Las claves son **planas**, de texto o booleanas, porque `FuenteValidador` solo admite valores escalares sin anidar. Así se configuran con la API de fuentes y desde React como el resto, sin SQL a mano. Se corrigió el 2026-11-25, al integrar el backend: la primera versión del contrato usaba un objeto anidado.

- `incidentes.creado_por` es obligatorio. Responde la persona que la organización designó al configurar la fuente, no un usuario ficticio. Sin configuración válida no se crea el incidente y se registra el motivo `SIN_RESPONSABLE_AUTOMATICO`.
- Deduplicación: un incidente como máximo por evaluación (`evaluaciones_correo.incidente_id`, único). La señal se asocia con `incidente_senal` (motivo «asociación automática criterio-incidente-correo-v1») y pasa a `ASOCIADA`.
- Spam **no** crea incidente. La evaluación de riesgo P × I (matriz 5×5) **no** es automática: la sigue haciendo una persona. El margen del clasificador no es una probabilidad de riesgo.
- No se agrupan campañas: queda pendiente justificado.

## 8. Invariantes (en los dos lados, no solo en la interfaz)

1. **SMTP:** solo entrega `PENDIENTE_ENTREGA` o `LIBERADO`. Un veredicto solo se aplica sobre `PENDIENTE_EVALUACION` y con el mismo `sha256` que el original. LIBERAR solo actúa sobre `RETENIDO`. RETENER no actúa sobre `PENDIENTE_EVALUACION` ni sobre `BLOQUEADO`.
2. **Backend:** si la fuente tiene `evaluacionObligatoria = true`, o existe una evaluación para esa cola, `OrdenCorreoService` rechaza LIBERAR (en solicitar, en la vía DIRECTA y al aprobar) salvo que el veredicto sea `RETENER_LIBERABLE`. Responde `409` con `EVALUACION_PENDIENTE` o `NO_LIBERABLE`.
3. **Repetición:** el veredicto va ligado a `(fuente, smtpQueueId, sha256)` y tiene un `id` único. El comparar-y-cambiar desde `PENDIENTE_EVALUACION` hace que repetirlo no tenga efecto.
4. **Privacidad:**
   - El texto del correo solo vive en `evaluaciones_correo.entrada` mientras está pendiente; al decidir se borran `texto` y `urls` y quedan el hash y los metadatos.
   - **Con `motor-correo-v2` (desde 2026-11-28)** `texto` y `urls` **se conservan tras decidir** hasta que Nexo genere la explicación o venza el plazo de 60 min, y entonces se eliminan (§11.3). El veredicto no depende de ese texto. Con v1 se borran al decidir, como arriba.
   - No se registra el cuerpo en los logs.
   - El LLM no recibe datos de otra organización ni tiene herramientas.

## 9. Esquema: V10 (propuesta revisable)

`backend/sql/propuestas/V10__evaluaciones_correo.sql` (+ ROLLBACK) crea **una** tabla, `evaluaciones_correo`:
- Es aditiva y no toca datos existentes.
- Se ensaya con `aplicar-sql.ps1` (ROLLBACK) y solo se aplica con `-Aplicar` y autorización.
- Las categorías y la configuración de fuente usan `configuracion_no_secreta`, sin columnas nuevas.
- No crea permisos nuevos:
  - ver la evaluación exige `SENALES_LEER`;
  - recibir y entregar veredictos, las credenciales INGESTA y ORDENES de la fuente.

## 10. Qué NO cubre v1

- Reevaluación manual con permiso propio.
- Agrupación por campaña.
- Calibración de márgenes como probabilidades.
- Validación humana de las categorías de correo.
- Evaluación de eficacia de Nexo con casos etiquetados por personas.

Todo eso está en `docs/estado/PLAN_TRABAJO_PENDIENTE.md`. Con los modelos actuales (exploratorios, estado BORRADOR) el motor, en un perfil distinto de laboratorio, deja **todo** en INCIERTA (regla 3): no se entrega ningún correo hasta que haya un modelo VALIDADO. Esa es la conducta de fallo cerrado esperada, no un defecto.

## 11. `motor-correo-v2`: IA 1 decide y Nexo solo explica (D-IA-ARQ-01, 2026-11-28)

> **Estado:** IMPLEMENTADO en el backend (`ab8864b`, más `estados` en el árbol sin confirmar). **PROBADO** solo con unitarias del autor (`MotorCorreoV2Test`, `EvaluacionCorreoV2Test`, `EvaluadorCorreoLlmTest`; backend 443/443 en `ab8864b`; la prueba de `estados` es posterior y no consta su ejecución). **NO EJECUTADOS:** `EvaluacionCorreoV2IT` (integración, escribe en `Incidesec_test` durante F8), el arranque real, la corrida F8 con v2 y el caso de Nexo ocupado real. **NO VALIDADO** con los componentes reales. Los modelos de IA 1 siguen en **BORRADOR**.

### 11.1 Qué cambia frente a v1

| Aspecto | v1 | v2 (por defecto) |
|---|---|---|
| Quién decide | consenso de IA 1 y Nexo | **solo IA 1** (TF-IDF + LinearSVC); el motor determinista la aplica con la política y las reglas técnicas |
| Papel de Nexo | clasifica y puede provocar `INCIERTA` (`DESACUERDO`) | **solo explica**, después y aparte; no puede vetar, cambiar ni provocar `INCIERTA` |
| Si Ollama está ocupado o caído | reintentos y, al agotarse, `INCIERTA` | la decisión **no cambia**; la explicación queda `PENDIENTE` |
| Texto del correo | se borra al decidir | se conserva hasta explicar o vencer (60 min) |
| Parámetro | `incidesec.correo.evaluacion.motor=v1` | `incidesec.correo.evaluacion.motor=v2` (valor por defecto); otro valor: `IllegalArgumentException` al construir `EvaluacionCorreoProgramado` |

Sin cambios de esquema: la explicación vive en `evaluaciones_correo.resultado_llm` (JSONB). Con v2 `llm.categoria` es nulo (Nexo no clasifica).

### 11.2 `MotorCorreoV2.evaluar(Entrada)` (función pura: sin BD, sin red, sin azar)

`MotorCorreoV2` (`integraciones/servicio/MotorCorreoV2.java`, `VERSION = "motor-correo-v2"`) reutiliza `MotorCorreo.Resultado`, `Tipo`, `Clasificador`, `ADJUNTO_PELIGROSO` y `ANALISIS_INCOMPLETO`. `Entrada(indicadores, dmarc, accionPolitica, truncado, clasificador, falloClasificador, permitirModeloNoValidado)`. Falla cerrado; se detiene en la primera regla que aplica:

| # | Condición | Resultado | Motivo |
|---|---|---|---|
| 1 | `ISC_ADJUNTO_EJECUTABLE`, `ISC_ADJUNTO_MACROS` o `ISC_DOBLE_EXTENSION` | **BLOQUEAR**, `MALWARE_INDICIO` (ni IA 1 ni su fallo lo rebajan) | `TECNICO_ADJUNTO_PELIGROSO` |
| 2 | IA 1 sin respuesta o con fallo | `REINTENTAR` (§11.3) | `IA_NO_DISPONIBLE` o `SALIDA_INVALIDA` |
| 3 | modelo no `VALIDADO` y sin permiso explícito de laboratorio | **INCIERTA** | `MODELO_NO_VALIDADO` |
| 4 | `truncado` o indicador de análisis incompleto | **INCIERTA** | `ENTRADA_INCOMPLETA` |
| 5 | IA 1 se abstiene o no da categoría | **INCIERTA** | `ABSTENCION` |
| 6a | `PHISHING` | **BLOQUEAR** | `IA1_PHISHING` |
| 6b | `SPAM` | **RETENER_NO_LIBERABLE** | `IA1_SPAM` |
| 6c | `LEGITIMO` con `accionPolitica = RETENER` o `dmarc = FAIL` | **RETENER_LIBERABLE** | `POLITICA_RETENER` y/o `DMARC_FAIL` |
| 6d | `LEGITIMO` | **ENTREGAR** | `IA1_LEGITIMO` |
| 6e | categoría fuera del contrato | **INCIERTA** | `SALIDA_INVALIDA` |

`INCIERTA` no produce veredicto (igual que en v1, §6): el mensaje sigue en `PENDIENTE_EVALUACION` en el SMTP y no se entrega. `permitirModeloNoValidado` (`incidesec.correo.evaluacion.permitir-modelo-no-validado`, variable `INCIDESEC_CORREO_EVALUACION_PERMITIR_NO_VALIDADO`) solo se admite con perfil `lab` o `test`: en otro perfil el constructor de `EvaluacionCorreoProgramado` lanza `IllegalStateException`. Esto vale también para v1.

### 11.3 `EvaluacionCorreoProgramado.procesarV2` y el cierre con la explicación pendiente

1. `procesarSiguiente` reclama una evaluación y, si `motorV2`, delega en `procesarV2`. Se consulta **solo IA 1** (`clasificador.clasificarCorreo`); Nexo no se invoca aquí.
2. IA 1 ocupada (`OCUPADA`): se reprograma a 20 s **sin gastar intentos**, como máximo 30 min desde la creación; pasado ese plazo cuenta como `NO_DISPONIBLE`.
3. `MotorCorreoV2.evaluar`. Si devuelve `REINTENTAR`: con más de `MAX_REINTENTOS` (5) fallos, cierra `INCIERTA` con los motivos del motor; si no, reprograma con espera `60 << (fallos − 1)` s (1, 2, 4, 8, 16 min).
4. Si no, `cerrar(…, version = motor-correo-v2, explicacionPendiente = true)`: `resultado_llm = {"explicacion_estado":"PENDIENTE"}` y `EvaluacionCorreoRepositorio.cerrar(…, conservarTexto = true)` **no** elimina `texto` ni `urls` de `entrada` (con `false`, que usa v1, sí). Se audita `CORREO_EVALUACION_DECIDIDA` o `_INCIERTA` con `motor = motor-correo-v2`. Con `BLOQUEAR` se crea el incidente automático si la fuente lo configura (§7), y su descripción cita el motor efectivo.
5. El trigger de V10 (`fn_proteger_veredicto_correo`) impide cambiar `veredicto` y `categoria` de una evaluación con veredicto ya decidido. Para una `INCIERTA` (veredicto nulo) ese trigger no protege la categoría: la garantía es que `guardarExplicacion` y `reprogramarExplicacion` solo escriben `resultado_llm`, `entrada` y `proximo_intento_at`.

### 11.4 Explicación asíncrona de Nexo

- **Quién la lanza:** el tick planificado (`intervalo-ms`, 5 s por defecto) llama a `lanzarExplicacion` tras `procesarSiguiente`. Solo con v2 y con un `AtomicBoolean` (`explicando`) que evita solapes; corre en un hilo propio, demonio, `explicacion-correo`, de modo que un Ollama lento no retrasa decisiones. Con la base `incidesec_dev` no hace nada.
- **`explicarSiguiente()`** (público, para pruebas; devuelve si reclamó alguna): `EvaluacionCorreoRepositorio.reclamarExplicacion(180)` toma, con `FOR UPDATE SKIP LOCKED`, una evaluación `DECIDIDA` o `INCIERTA` con `resultado_llm.explicacion_estado = 'PENDIENTE'` y `proximo_intento_at` vencido, y le pone un arrendamiento de 180 s en `proximo_intento_at`.
  1. **Plazo:** si `decidida_at` + 60 min (`EXPLICACION_MAX_S`) ya pasó, guarda `{"explicacion_estado":"VENCIDA"}` y **elimina el texto y las URLs**.
  2. Si no, `EvaluadorCorreoLlm.explicar(entrada, Decision(estado, categoria, veredicto, motivos, ia1Categoria))`; `ia1Categoria` es nulo si IA 1 se abstuvo o no hubo clasificación.
  3. Éxito: `guardarExplicacion` escribe `{"explicacion_estado":"GENERADA","explicacion","recomendaciones":[…],"modelo","version_instrucciones":"explicador-correo-v1","generada_at"}`, elimina `texto` y `urls`, y solo actúa si sigue `PENDIENTE` (no pisa una explicación de otra instancia). Se audita `CORREO_EXPLICACION_GENERADA` (cola, modelo, instrucciones; sin texto).
  4. Fallo (cualquier `RuntimeException`, incluidos errores de Jackson): `reprogramarExplicacion` a **20 s si Nexo está ocupado** (`OCUPADA`) o **60 s** en otro error; queda `PENDIENTE` hasta el plazo.
- **`EvaluadorCorreoLlm.explicar`:** carga `ia/explicador-correo-v1.txt` (recurso del classpath), arma el prompt con la decisión como hechos (`contextoDecision`: estado, categoría, acción, motivos, indicadores `ISC_*`, acción de la política, categoría de IA 1) y el correo como datos no confiables entre marcas con un *nonce* aleatorio. Mapea `LLM_RESPUESTA_INVALIDA` a `SALIDA_INVALIDA`, `LLM_OCUPADO` a `OCUPADA` y lo demás a `NO_DISPONIBLE` (`ErrorEvaluacionIa`). No devuelve categoría ni veredicto.
- **`validarExplicacion`** (estática, comprobable sin LLM): quita una cerca de código; exige un objeto JSON con **exactamente** `explicacion` y `recomendaciones`; `explicacion` texto no vacío de ≤ 600 caracteres; `recomendaciones` arreglo de 0 a 3 textos no vacíos de ≤ 200; sin caracteres de control (salvo salto de línea y tabulador). Cualquier otra forma: `SALIDA_INVALIDA`.
- **Lectura:** `GET /api/correo/senales/{senalId}/evaluacion` (sesión, `SENALES_LEER`) devuelve `llm.explicacionEstado` (`PENDIENTE`, `GENERADA` o `VENCIDA`) y `llm.recomendaciones` (lista, vacía si no hay) además de `explicacion` y `modelo`. En React, `EvaluacionCorreoPanel` muestra la explicación de Nexo y sus recomendaciones si está `GENERADA`, y un aviso de estado si `PENDIENTE` o `VENCIDA`; usa `mail.eval.noteV1` para las evaluaciones con `versionMotor = motor-correo-v1` y nombres de motivo `IA1_*` (textos en `es.ts` y `en.ts`).

### 11.5 Falla cerrado (resumen)

Abstención, modelo no validado, entrada incompleta o salida inválida de IA 1: `INCIERTA` (nunca ENTREGAR). IA 1 no disponible: reintentos y luego `INCIERTA`. Adjunto peligroso: `BLOQUEAR` siempre. Nexo ocupado, caído o con salida inválida: **solo** afecta a la explicación.

### 11.6 Guion `smtp/scripts/validar-f8-real.sh` (paso 6, sin confirmar)

El paso 6 termina cuando todas las evaluaciones son terminales, no solo cuando el SMTP sale de `PENDIENTE_EVALUACION`: consulta `GET /ordenes/evaluaciones/estado` (§5.6, con la clave ORDENES) y guarda `estados_backend.tsv`. `INCIERTA` es terminal; `DECIDIDA` espera a que el SMTP aplique el veredicto; `PENDIENTE`, `EN_PROCESO` o sin evaluación cuentan como no terminadas. Si el backend no responde 200 (versión anterior), avisa y **vuelve a la condición antigua** (ninguna cola en `PENDIENTE_EVALUACION`), sin distinguir `INCIERTA` de pendiente. Si al agotar la espera quedan evaluaciones sin terminar, registra `6-espera FALLO`. Las `INCIERTAS` se informan, no se cuentan como aprobadas. **NO EJECUTADO** con el backend real.
