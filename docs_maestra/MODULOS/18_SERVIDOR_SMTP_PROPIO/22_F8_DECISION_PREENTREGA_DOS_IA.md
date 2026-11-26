# 22 — F8: decisión preentrega obligatoria con las dos IA (diseño y contrato v1)

> **ESTADO (2026-11-25):** PROPUESTO → en implementación. Este documento es el **contrato** que siguen el servidor SMTP propio (`smtp/`), el backend (`backend/`), el servicio Python (`ia/`) y el frontend. Decisión: **D-CORREO-IA-01** (`docs/estado/DECISIONES_TECNICAS.md`). Cambia el alcance anterior de la IA (que solo **asistía**) **únicamente para el correo**; Wazuh sigue con confirmación humana.

## 1. Requisito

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

### 5.3 `POST /api/ingesta/correo/ordenes/veredictos/{id}/resultado` (ORDENES)

- Cuerpo: `{"estado": "APLICADO" | "FALLIDO", "codigo": "APLICADO" | "NO_EN_COLA" | "HASH_DISTINTO" | "ESTADO_NO_EVALUABLE" | "VEREDICTO_INVALIDO"}`.
- Solo lo puede confirmar la credencial que tomó el veredicto (`GATEWAY_DISTINTO`).
- Repetir el mismo resultado es idempotente; uno distinto devuelve `409`.

### 5.4 `POST /v1/clasificar-correo` (FastAPI, solo 127.0.0.1, `X-Incidesec-Ia-Token`)

- Petición: `{"asunto": str, "texto": str, "urls": [str]}`.
- Respuesta: `{"categoria": "LEGITIMO|SPAM|PHISHING", "abstencion": bool, "margenes": {...}, "umbrales": {...}, "modelos": [{"version_modelo", "sha256_modelo", "estado", "version_taxonomia"}], "version_cascada": "correo-cascada-v1"}`.
- Sin modelos cargados: `503`.
- El margen de LinearSVC **no** es una probabilidad: no se muestra como porcentaje.

### 5.5 Evaluador de correo de Nexo (backend → Ollama, sin herramientas)

- **Instrucciones** versionadas en `backend/src/main/resources/ia/evaluador-correo-v1.txt`.
- **Entrada:** los campos de 5.1 en un bloque delimitado, declarados como **datos no confiables**, más el resultado del clasificador y los `ISC_*` con su procedencia.
- **Salida exigida** (JSON exacto, sin claves extra): `{"categoria": "LEGITIMO|SPAM|PHISHING|MALWARE_INDICIO|INCIERTO", "indicadores": [{"tipo": "URL|REMITENTE|ADJUNTO|TEXTO|AUTENTICACION", "cita": "<= 200"}], "explicacion": "<= 400"}`.

Validación en Java:
- Las claves y los valores enumerados deben ser exactos.
- Cada `cita` debe ser una subcadena literal de la entrada (*grounding*); si no lo es, se descarta.
- Una categoría distinta de LEGITIMO o INCIERTO **sin** ningún indicador citado se trata como `INCIERTO`.
- Una salida que no se puede analizar es un **error** y se reintenta; nunca se interpreta.

## 6. Motor `motor-correo-v1` (determinista, por prioridad)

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
