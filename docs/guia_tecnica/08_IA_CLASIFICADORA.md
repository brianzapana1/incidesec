# 08. IA clasificadora de incidentes (TF-IDF + LinearSVC)

Documento técnico y didáctico. Fecha de redacción: 2026-11-16. Verificado contra el código de `ia/`, `backend/src/main/java/com/incidesec/backend/ia/` y `frontend/src/features/ia/`. **El código y las pruebas mandan; los documentos de `docs/ia/` son antecedente.** Este documento **no ejecutó** entrenamientos, scripts de BD ni descargas: todo dato numérico proviene de un archivo real que se cita.

> **Aviso de alcance, leer primero**
> - Este documento trata del **clasificador supervisado** (scikit-learn: TF-IDF + LinearSVC) y de su integración. **No** es Rspamd (filtro de correo del gateway) **ni** el modelo de lenguaje de Nexo (Qwen en Ollama). Nexo se documenta en [`09_NEXO.md`](09_NEXO.md).
> - **El clasificador multiclase de IncideSec (taxonomía v2) NO está entrenado.** No existe ninguna etiqueta humana de IncideSec (`docs/ia/ESTADO_IA.md`, `ia/datos/anotacion/manifiesto_anotacion.json`: «Fichas vacías»). Nada está VALIDADO.
> - Sí existen **dos modelos exploratorios entrenados** con etiquetas **de la fuente** (no de IncideSec), ambos en estado `BORRADOR`, guardados fuera del repositorio (§9 y §10). No son el clasificador del producto.

## Índice

1. Propósito
2. Arquitectura
3. Estructura de carpetas
4. Archivos relevantes (formato por archivo)
5. Responsabilidades
6. Flujo entre clases (Mermaid)
7. Flujo de datos
8. Teoría: aprendizaje supervisado, TF-IDF, LinearSVC, métricas
9. Datos: investigados, descargados, etiquetados, entrenados, evaluados
10. Evaluación: qué resultados existen realmente
11. Dependencias
12. Validaciones
13. Seguridad
14. Persistencia
15. Pruebas
16. Reproducción de experimentos (comandos reales)
17. Estado real
18. Limitaciones
19. Qué falta para declarar el modelo validado
20. Próximos pasos
21. Discrepancias código/documentos

Enlaces a otros documentos (en vez de repetirlos): backend [`02_backend/`](02_backend/) · seguridad [`04_SEGURIDAD.md`](04_SEGURIDAD.md) · base de datos [`05_BASE_DE_DATOS.md`](05_BASE_DE_DATOS.md) · [`../ia/ESTADO_IA.md`](../ia/ESTADO_IA.md) · [`../ia/INTEGRACION_SPRING_PYTHON.md`](../ia/INTEGRACION_SPRING_PYTHON.md) · [`../arquitectura/GUIA_COMPLETA_MODULO_IA.md`](../arquitectura/GUIA_COMPLETA_MODULO_IA.md) · [`../ia/FUENTES_Y_CORPUS.md`](../ia/FUENTES_Y_CORPUS.md) · [`../ia/MANIFIESTOS_FUENTES.md`](../ia/MANIFIESTOS_FUENTES.md) · [`../ia/TAXONOMIA_RECOMENDADA_V2.md`](../ia/TAXONOMIA_RECOMENDADA_V2.md) · [`../ia/GUIA_ETIQUETADO.md`](../ia/GUIA_ETIQUETADO.md) · [`../ia/PROTOCOLO_DATASET_Y_EVALUACION.md`](../ia/PROTOCOLO_DATASET_Y_EVALUACION.md) · [`../ia/AUDITORIA_CIENTIFICA_IA.md`](../ia/AUDITORIA_CIENTIFICA_IA.md) · [`../ia/EXPERIMENTO_SPAPHISH_BINARIO.md`](../ia/EXPERIMENTO_SPAPHISH_BINARIO.md).
(Los archivos `02_backend/*.md`, `04_SEGURIDAD.md` y `05_BASE_DE_DATOS.md` los redactan otros encargos de esta misma guía; las rutas son las previstas.)

---

## 1. Propósito

### Problema que resuelve
Una MYPE o PYME registra un incidente (título + descripción en texto libre). Quien lo atiende debe decidir de qué **tipo** es (phishing, malware, acceso no autorizado, etc.). El clasificador **propone** una categoría con una medida de separación (margen) o **se abstiene** si no está seguro; **una persona decide** (aceptar, modificar, rechazar). El sistema nunca cambia el incidente por sí solo.

### Lo que el clasificador es
- Un **modelo supervisado de texto** (aprendizaje a partir de ejemplos con etiqueta) con la tubería `TfidfVectorizer` → `LinearSVC` (`ia/incidesec_ia/entrenar.py`).
- Se aplica **solo a incidentes** (texto `título + "\n\n" + descripción`, recortado a 20 000 caracteres): `IaService.clasificar`.

### Lo que NO es
| Componente | Qué es | Dónde |
|---|---|---|
| **Rspamd** | Filtro antispam del gateway de correo (Postfix). Sus acciones/puntajes se guardan como metadatos de una señal de correo (`accionRspamd`, SPF, DKIM, DMARC). No es aprendizaje de IncideSec. | módulo `senales` / `integraciones`; ver [`02_backend/`](02_backend/) |
| **Nexo** | Asistente conversacional con LLM generativo (`qwen2.5:7b-instruct` vía Ollama) y recuperación estructurada. **No** es un clasificador supervisado. | [`09_NEXO.md`](09_NEXO.md) |
| **`asistente-reglas`** | Respuestas por reglas e intenciones cerradas (Python `asistente.py`, `POST /api/ia/asistente`); no generativo. Su nombre se parece a «asistente» pero es otro mecanismo. | §4 |
| **Similares / resumen** | Coseno TF-IDF entre incidentes de la misma organización (`recuperar.py`) y resumen extractivo (`resumir.py`). No clasifican. | §4 |

### ¿Está entrenado? Respuesta corta
| Modelo | ¿Existe entrenado? | Etiquetas | Estado |
|---|---|---|---|
| Clasificador multiclase IncideSec (taxonomía v2, 6 categorías) | **NO** | no hay etiquetas humanas | no existe |
| Modelo binario SpaPhish `spaphish-exploratorio-0` | **Sí** (2026-11-11) | de los autores de SpaPhish | `BORRADOR`, exploratorio |
| Modelo binario MeAJOR `meajor-exploratorio-0` | **Sí** | de la fuente (spam TREC agregado) | `BORRADOR`, exploratorio |
| Modelos de ensayo sintético (`SINTETICO_PRUEBA`) | solo para probar la lógica | inventadas por el autor | sin validez |

---

## 2. Arquitectura

Monolito modular con un **servicio auxiliar** de Python (decisión D-IA-12; alternativas descartadas en [`../ia/INTEGRACION_SPRING_PYTHON.md`](../ia/INTEGRACION_SPRING_PYTHON.md) §1):

- **Spring Boot (`com.incidesec.backend.ia`)**: autentica (cookie de sesión + CSRF), toma la organización **de la sesión**, autoriza (`IA_USAR`, `IA_DECIDIR`, `INCIDENTES_LEER`), lee PostgreSQL, valida la respuesta, guarda la propuesta inmutable y la decisión humana, audita.
- **Python (`ia/servicio/app.py`, FastAPI, solo 127.0.0.1)**: calcula sobre lo recibido. Sin acceso a PostgreSQL, sin credenciales de BD, sin noción de organización o usuario, sin estado entre llamadas, sin acciones.
- **Frontend (`features/ia`)**: `IaPanel` en el detalle del incidente; solo se monta con `IA_USAR`.

Capas del pipeline científico (offline, `ia/incidesec_ia/`): `esquema` → `importar` → `limpieza` → `particion` → `entrenar` → `evaluar` → `experimento` (orquesta y sella el test) → `graficas`. El servicio de inferencia solo reutiliza `entrenar.cargar_modelo`, `evaluar.margenes/aportes`, `recuperar`, `resumir`, `asistente`.

---

## 3. Estructura de carpetas

```
ia/
  README.md, pyproject.toml, requirements*.txt        # entorno y comandos (versiones exactas)
  incidesec_ia/
    esquema.py          # columnas, taxonomía v1 y v2, validación del dataset
    importar.py         # lectura de CSV/JSONL, SHA-256 de archivos
    limpieza.py         # normalización, deduplicación (exacta y MinHash-LSH), grupos de escenarios
    particion.py        # train/val/test por grupos, verificación de fuga
    entrenar.py         # pipeline TF-IDF+LinearSVC, baselines, guardar/cargar modelo
    evaluar.py          # métricas, margen, aportes, abstención, bootstrap, errores
    experimento.py      # ejecutar / abrir-test (test sellado)
    graficas.py         # SVG de matriz de confusión y cobertura-riesgo
    ensayo_sintetico.py # datos sintéticos SOLO para demostrar el pipeline
    sugerencia.py       # modelo en memoria: propuesta inmutable + decisión humana
    acuerdo.py, anotacion.py, vcdb_piloto.py   # anotación humana y piloto VCDB
    recuperar.py, resumir.py, asistente.py     # similares, resumen, asistente por reglas
    corpus/             # importadores: descarga, spaphish, meajor, eurepoc, ait_ads, vcdb_ampliado, cruce, tarea
  servicio/app.py       # FastAPI contrato v1
  datos/                # README, ejemplo_sintetico_prueba.csv, plantilla_anotaciones.csv, manifiestos/, anotacion/, vcdb_piloto/
  tests/                # pytest
backend/src/main/java/com/incidesec/backend/ia/
  web/ (IaController, ChatController, dto/)   servicio/ (IaService, ClienteIa, ChatService, ProveedorLlm, Redactor, Pantalla, GuiasIntegracion)
  repositorio/ (IaRepositorio, ChatRepositorio)   config/ (LimiteCuerpoIaConfig)
frontend/src/features/ia/   # api, components (IaPanel...), hooks, pages, types.ts
```
Datos pesados, corridas y modelos **no** se versionan: viven en `%LOCALAPPDATA%\IncideSec\datos-ia\` (corpus y experimentos) y `%LOCALAPPDATA%\IncideSec\ia-ensayos\` (ensayos). Se comprobó su existencia el 2026-11-16 (solo listado de directorios).

---

## 4. Archivos relevantes (formato por clase/archivo)

### 4.1 `ia/incidesec_ia/esquema.py`
- **Archivo:** `ia/incidesec_ia/esquema.py`
- **Responsabilidad:** define el contrato del dataset y las dos taxonomías.
- **Métodos relevantes:** `validar_filas` (v1), `validar_filas_v2`, `exigir_valido(_v2)`, `etiqueta_combinada`.
- **Entradas:** lista de diccionarios (filas). Columnas v1: `id_ejemplo, texto, etiqueta, fuente, tipo_ejemplo, procedencia, grupo_escenario`; v2 agrega `estado, corpus`.
- **Salidas:** lista de errores (vacía = válido); los mensajes **nunca incluyen el texto** del ejemplo.
- **Validaciones:** `id_ejemplo` único; `fuente` ∈ {CORREO, WAZUH, REPORTE_PUBLICO}; `tipo_ejemplo` ∈ {SINTETICO, PUBLICO, REAL_AUTORIZADO, SINTETICO_PRUEBA, SIMULADO_LABORATORIO}; `SINTETICO_PRUEBA` y corpus `ENSAYO` siempre juntos y solo con `permitir_prueba`; en v2, `etiqueta` solo con `estado = CATEGORIA_CONOCIDA` y vacía en los otros estados.
- **Seguridad:** no filtra texto en errores.
- **Persistencia:** ninguna.
- **Dependencias:** ninguna externa.
- **Pruebas:** `ia/tests/test_esquema_importar.py`.
- **Estado:** IMPLEMENTADO y PROBADO (lógica); taxonomía v2 **no aprobada** (`VERSION_TAXONOMIA = "v2-PROPUESTA-no-aprobada"`).

### 4.2 `limpieza.py`
- **Responsabilidad:** normalizar, deduplicar y agrupar escenarios relacionados.
- **Métodos:** `normalizar` (NFKC + `casefold` + espacios), `jaccard`, `deduplicar(filas, umbral=0.9, etiqueta=...)`, `agrupar_relacionados(filas, umbral=0.6)` (union-find), `_firmas`/`_claves_banda` (MinHash-LSH: 128 permutaciones, 32 bandas × 4 filas, semilla 42, CRC32 de cada token).
- **Entradas:** filas del dataset. **Salidas:** filas únicas + informe `{exactos, casi_duplicados, conflictos_etiqueta}`; mapa `id_ejemplo -> grupo`.
- **Validaciones:** hasta `LIMITE_EXACTO = 20 000` filas compara **todos los pares**; encima usa LSH solo como filtro de candidatos y **verifica Jaccard exacto** (el propio código advierte que puede omitir algún par límite).
- **Persistencia:** ninguna. **Dependencias:** `numpy`, `zlib`.
- **Pruebas:** `ia/tests/test_limpieza_particion.py`.
- **Estado:** IMPLEMENTADO y PROBADO (lógica).

### 4.3 `particion.py`
- **Responsabilidad:** partición train/val/test **por grupo** (un grupo completo va a una sola partición), estratificada de forma voraz por déficit de clase, determinista por semilla.
- **Métodos:** `dividir(filas, grupos, semilla=42, fracciones=(0.7, 0.15, 0.15), etiqueta=...)`, `verificar_fuga`, `clases_ausentes`.
- **Validaciones:** las fracciones deben sumar 1; `verificar_fuga` devuelve grupos en varias particiones y textos normalizados duplicados entre particiones (el experimento **aborta** si alguno no es vacío/0).
- **Pruebas:** `test_limpieza_particion.py`. **Estado:** IMPLEMENTADO y PROBADO (lógica).

### 4.4 `entrenar.py`
- **Responsabilidad:** construir, guardar y cargar el clasificador y sus líneas base.
- **Métodos:** `construir_pipeline(semilla, parametros)`, `entrenar`, `baseline_mayoritario`, `baseline_estratificado`, `baseline_complement_nb`, `BaselinePalabrasClave`, `guardar`, `cargar_modelo`, `versiones_librerias`.
- **Entradas:** filas de train, semilla, hiperparámetros. **Salidas:** `Pipeline`; carpeta con `modelo.joblib`, `particiones.json`, `manifiesto_modelo.json`.
- **Validaciones:** exige ≥ 2 clases en train; `cargar_modelo` **verifica el SHA-256** del `.joblib` contra el manifiesto antes de cargar.
- **Seguridad:** `joblib` usa *pickle*: solo modelos propios. El manifiesto declara `estado: "BORRADOR"` y **nunca** `VALIDADO` desde código.
- **Dependencias:** `scikit-learn 1.5.2`, `numpy 2.1.3`, `scipy 1.14.1`, `joblib 1.4.2` (`ia/requirements.txt`).
- **Pruebas:** `ia/tests/test_modelo.py`. **Estado:** IMPLEMENTADO y PROBADO (lógica y con datos reales exploratorios, §10).

### 4.5 `evaluar.py`
- **Responsabilidad:** métricas y clasificación selectiva (con abstención). Nunca incluye textos de casos.
- **Métodos:** `metricas`, `margenes`, `aportes`, `con_abstencion`, `cobertura_riesgo`, `umbrales_candidatos`, `elegir_umbral`, `selectiva`, `tasa_abstencion`, `bootstrap_ic`, `errores`, `distribucion`.
- **Reglas de código:** el promedio macro usa el **conjunto fijo de clases aprobadas**; una predicción fuera de ese conjunto (p. ej. `ABSTENCION`) cuenta como error; el margen de LinearSVC **no es una probabilidad calibrada**.
- **Pruebas:** `test_modelo.py`. **Estado:** IMPLEMENTADO y PROBADO (lógica).

### 4.6 `experimento.py`
- **Responsabilidad:** orquestar un experimento reproducible y **sellar** el test.
- **Métodos:** `ejecutar(config, salida, permitir_prueba, sellos)`, `seleccionar_hiperparametros`, `evaluar_particion`, `abrir_test(corrida, sellos)`, `entorno`, `a_markdown`, `_limitaciones`.
- **Entradas:** JSON de configuración (dataset con su SHA-256, semillas, rejilla, criterio de abstención, `categorias` opcionales, `particiones` fijas opcionales). **Salidas:** `config_congelada.json`, `entorno_pip_freeze.txt`, `modelo/`, `informe_validacion.{json,md}`, SVG; luego `informe_test.{json,md}` y un sello.
- **Validaciones/aborts (`Abortado`):** SHA-256 del dataset distinto del declarado; dataset mezcla ensayo con datos reales; conflictos de etiqueta entre duplicados; fuga entre particiones; train con < 2 categorías; test ya abierto para esa versión de dataset; configuración o dataset modificados tras entrenar.
- **Persistencia:** archivos fuera del repo (sellos por SHA-256 de dataset, creados con modo `'x'`).
- **Pruebas:** `ia/tests/test_experimento.py` (solo con ensayo `SINTETICO_PRUEBA`). **Estado:** IMPLEMENTADO; EJECUTADO con datos reales solo en los dos experimentos binarios exploratorios.

### 4.7 `ia/servicio/app.py` (FastAPI, contrato v1)
- **Responsabilidad:** exponer inferencia por HTTP local.
- **Métodos/rutas:** `create_app`, `_cargar`, `GET /v1/estado`, `POST /v1/clasificar`, `/v1/similares`, `/v1/resumen`, `/v1/asistente`.
- **Entradas:** `ClasificarIn{texto 1..20000}`; todos los modelos Pydantic con `extra="forbid"` (un `organizacion_id` enviado da 422).
- **Salidas de `/v1/clasificar`:** `categoria` (o `null`), `abstencion`, `margen` (6 decimales), `umbral`, `modelo` (versión, SHA-256, estado, taxonomía…), `aportes` (solo `termino` y `sentido +/-`, **sin valores numéricos**; vacío si hay abstención).
- **Validaciones:** token obligatorio `X-Incidesec-Ia-Token` comparado con `hmac.compare_digest` (sin token configurado → 401 `TOKEN_NO_CONFIGURADO`); `Content-Length` obligatorio (411) y máximo 5 MiB (413); 422 sin eco de la entrada; 500 genérico.
- **Si no hay modelo:** `_cargar` **nunca lanza**; deja el clasificador `NO DISPONIBLE` con motivo `SIN_MODELO`, `MODELO_INVALIDO` (pickle corrupto o hash distinto), `MODELO_ENSAYO_NO_PERMITIDO` (manifiesto `datos_ensayo` sin `INCIDESEC_IA_PERMITIR_MODELO_ENSAYO=1`) o `MANIFIESTO_INCOMPLETO` (sin `version_taxonomia` o `umbral_abstencion`). `POST /v1/clasificar` responde 503 `MODELO_NO_DISPONIBLE`; las demás rutas siguen funcionando.
- **Dependencias:** `fastapi 0.115.5`, `uvicorn 0.32.1`, `httpx 0.27.2` (`ia/requirements-servicio.txt`; opcionales).
- **Pruebas:** `ia/tests/test_servicio.py`; `IaPythonRealIT` con uvicorn real. **Estado:** IMPLEMENTADO y PROBADO.

### 4.8 `ia/incidesec_ia/sugerencia.py`
- **Responsabilidad:** modelo en memoria de «propuesta original inmutable + decisión humana separada» (refleja `resultados_ia`).
- **Métodos:** `PropuestaOriginal.crear`, `Sugerencia.decidir`.
- **Validaciones:** `decision ∈ {ACEPTADA, MODIFICADA, RECHAZADA}`; usuario obligatorio; la decisión no puede ser anterior a la propuesta; `MODIFICADA` y `RECHAZADA` exigen motivo; solo `MODIFICADA` lleva `salida_modificada`; no se resuelve dos veces. Devuelve una **nueva** `Sugerencia` (el original no cambia).
- **Persistencia:** ninguna (el equivalente real es Spring + `resultados_ia`). **Estado:** IMPLEMENTADO y PROBADO (`test_asistente_sugerencia.py`).

### 4.9 `backend/.../ia/servicio/ClienteIa.java`
- **Responsabilidad:** cliente HTTP del servicio Python.
- **Métodos:** `get`, `post`, `habilitada`, `esLoopback`.
- **Validaciones de arranque (fail-closed):** con `incidesec.ia.habilitada=true`, la URL debe ser loopback y el token no vacío; si no, `IllegalStateException`.
- **Límites:** `timeout-ms` 5000 (conexión y lectura), respuesta ≤ 2 MiB, semáforo de `max-concurrentes` (4) con espera de 2 s → 503 `IA_OCUPADA` (`Retry-After 5`), sin redirecciones.
- **Errores:** IA apagada → 503 `IA_DESHABILITADA`; servicio caído/lento/JSON inválido → 503 `IA_NO_DISPONIBLE`. Nunca registra cuerpos.
- **Pruebas:** `IaServiceTest`, `IaIT`, `IaPythonRealIT`. **Estado:** IMPLEMENTADO y PROBADO.

### 4.10 `backend/.../ia/servicio/IaService.java`
- **Responsabilidad:** decide la seguridad y la persistencia de cada sugerencia.
- **Métodos:** `estado`, `clasificar`, `similares`, `resumen`, `asistente`, `deIncidente`, `decidir`, `validarDecision`, `redactar` (según permisos del lector), `validarResumen`.
- **Entradas:** `UsuarioAutenticado actor` (organización y usuario salen de la sesión), id del incidente, permisos.
- **Salidas:** `Sugerencia` (DTO) con `salida` JSON.
- **Validaciones de `clasificar`:** incidente existe en **la organización de la sesión** (si no: 404 y no se envía nada a Python); respuesta: `abstencion` booleana, `margen` numérico, versión ≤ 50 caracteres, SHA-256 de 64 hex, categoría ∈ taxonomía v2 (`CATEGORIAS`) y coherencia `abstencion == (categoria == null)`; si no, 502 `IA_RESPUESTA_INVALIDA` sin guardar nada. `MODELO_INCONSISTENTE` si el SHA-256 difiere del ya registrado para esa versión. **`MODELO_NO_VALIDADO` (503)** salvo que el modelo registrado esté `VALIDADO` **y** `activo`, o que la propiedad de laboratorio `incidesec.ia.clasificacion.permitir-no-validado` esté activa (solo con perfil `test`; en otro perfil el arranque falla).
- **Seguridad:** la llamada a Python ocurre **fuera de transacciones**; la auditoría guarda códigos y conteos, nunca textos de incidentes, motivos ni consultas.
- **Persistencia:** `modelos_ia` (`asegurarModelo`), `resultados_ia` (`insertarResultado`, `decidir`), auditoría (`AuditoriaService`).
- **Pruebas:** `IaIT` (13 `@Test`), `IaServiceTest` (3).
- **Estado:** IMPLEMENTADO y PROBADO con doble y con Python real; **no hay modelo validado**.

### 4.11 `IaController.java` y `IaRepositorio.java`
- **Rutas (`IaController`, todas bajo `/api`):** `GET /ia/estado` (`IA_USAR`); `POST /incidentes/{id}/ia/clasificacion|similares|resumen` (201; `IA_USAR` + `INCIDENTES_LEER`); `GET /incidentes/{id}/ia/sugerencias`; `POST /ia/sugerencias/{id}/decision` (`IA_DECIDIR` + `INCIDENTES_LEER`); `POST /ia/asistente` (`IA_USAR`, asistente por reglas).
- **Seguridad:** `@PreAuthorize` en cada método; ningún endpoint recibe `organizacionId`; `LimiteCuerpoIaConfig` limita el cuerpo a 64 KiB (413/411).
- **`IaRepositorio`:** SQL fijo con la organización en cada consulta (incidente, candidatos, acciones, evidencias, riesgo, señales, modelo, resultado).
- **Estado:** IMPLEMENTADO y PROBADO (`IaIT.rbacPorFuncion`, aislamiento entre organizaciones).

### 4.12 Frontend `features/ia`
- **Archivos:** `components/IaPanel.tsx`, `hooks/useIa.ts`, `api/iaApi.ts`, `types.ts` (`CATEGORIAS_V2`, `ESTADOS_HUMANOS`).
- **Comportamiento:** el panel se monta solo con `IA_USAR`; con IA deshabilitada lo dice y no ofrece acciones; con clasificador `NO DISPONIBLE` deshabilita el botón y no inventa predicción; muestra la propuesta original con aviso de ensayo y margen «que no es probabilidad»; rechazar exige motivo; modificar envía la categoría v2 elegida.
- **Pruebas:** `frontend/src/features/ia/ia.test.tsx` (9 casos `it`). **Estado:** IMPLEMENTADO y PROBADO con API simulada; **sin prueba en navegador** (`ESTADO_IA.md`).

---

## 5. Responsabilidades (resumen)

| Capa | Decide | No decide |
|---|---|---|
| Python | cálculo (margen, categoría, abstención, aportes, coseno) | organización, permisos, qué se guarda, quién decide |
| `ClienteIa` | transporte seguro y acotado | contenido |
| `IaService` | permisos, datos enviados, validación de respuesta, persistencia, auditoría | la categoría (no puede aplicarla al incidente) |
| Persona (`IA_DECIDIR`) | aceptar / modificar / rechazar | — |

Aceptar una sugerencia **no cambia el incidente**: aplicar la categoría sigue siendo una edición normal que exige `INCIDENTES_EDITAR` (`INTEGRACION_SPRING_PYTHON.md` §5).

---

## 6. Flujo entre clases (Mermaid, vertical)

### 6.1 Entrenamiento y evaluación (offline)
```mermaid
flowchart TD
  A[config.json con SHA-256 del dataset] --> B[experimento.ejecutar]
  B --> C[importar.leer_filas / sha256_archivo]
  C --> D[esquema.exigir_valido_v2]
  D --> E[limpieza.deduplicar]
  E --> F[limpieza.agrupar_relacionados]
  F --> G[particion.dividir o particion fija]
  G --> H[particion.verificar_fuga]
  H -->|fuga| X[Abortado]
  H --> I[experimento.seleccionar_hiperparametros<br/>StratifiedGroupKFold solo en train]
  I --> J[entrenar.construir_pipeline TF-IDF + LinearSVC]
  J --> K[evaluar.margenes + elegir_umbral solo en validacion]
  K --> L[entrenar.guardar: modelo.joblib + manifiesto BORRADOR]
  L --> M[informe_validacion.json/md + graficas]
  M --> N[experimento.abrir_test UNA sola vez + sello]
  N --> O[informe_test.json/md]
```

### 6.2 Inferencia y supervisión humana (en línea)
```mermaid
flowchart TD
  U[IaPanel.tsx] --> C[IaController.clasificar]
  C --> S[IaService.clasificar]
  S --> R1[IaRepositorio.incidente org de la sesion]
  S --> CI[ClienteIa.post /v1/clasificar]
  CI --> P[servicio.app.clasificar]
  P --> L{clasificador disponible?}
  L -->|no| E503[503 MODELO_NO_DISPONIBLE]
  L -->|si| M[evaluar.margenes + aportes]
  M --> S
  S --> V[validar respuesta y categoria v2]
  V --> G[IaRepositorio.asegurarModelo en modelos_ia]
  G --> H{VALIDADO y activo?}
  H -->|no| E2[503 MODELO_NO_VALIDADO]
  H -->|si| W[IaRepositorio.insertarResultado PENDIENTE o NO_APLICA]
  W --> A[AuditoriaService IA_SUGERENCIA_SOLICITADA]
  U --> D[IaController.decidir]
  D --> SD[IaService.decidir FOR UPDATE]
  SD --> RD[IaRepositorio.decidir + auditoria IA_SUGERENCIA_DECIDIDA]
```

---

## 7. Flujo de datos

### 7.1 Entrenamiento
1. Dataset CSV/JSONL v2 con SHA-256 declarado en la configuración.
2. Validación de esquema → deduplicación (Jaccard ≥ 0,9; conflictos de etiqueta abortan) → agrupación de casos relacionados (Jaccard ≥ 0,6 + `grupo_escenario`).
3. Partición por grupos (o partición fija previa).
4. **Solo casos `CATEGORIA_CONOCIDA` entran al entrenamiento.** `EVIDENCIA_INSUFICIENTE` y `FUERA_DE_ALCANCE` sirven para medir la abstención (docstring de `experimento.py`).
5. Selección de hiperparámetros por validación cruzada agrupada **dentro de train**.
6. Entrenamiento final con `semillas[0]`; umbral de abstención elegido **solo en validación** con un criterio declarado antes.
7. Informe de validación; luego, una sola apertura del test.

### 7.2 Inferencia
1. El usuario pulsa «clasificar» en el detalle del incidente.
2. Spring lee título + descripción de **su** organización, los recorta a 20 000 caracteres y envía `{texto}`.
3. Python devuelve `categoria` / `abstencion`, `margen`, `umbral`, `aportes`.
4. Spring valida, comprueba el estado del modelo en `modelos_ia`, guarda la propuesta inmutable (`PENDIENTE`; si hay abstención, `NO_APLICA`) y audita.
5. Una persona con `IA_DECIDIR` acepta/modifica/rechaza.

### 7.3 Señales Wazuh y correo (SMTP)
- **El clasificador no se aplica a señales.** `IaService.clasificar` opera solo sobre un `Incidente`; `ChatService.senalEnPantalla` declara textualmente «las senales no se clasifican automaticamente en esta version».
- Lo único que relaciona la IA con señales: (a) el asistente por reglas recibe `senales_pendientes` (id, fuente, severidad técnica, fecha) si el usuario tiene `SENALES_LEER` (`IaService.asistente`); (b) el resumen incluye conteos de señales con `SENALES_LEER`; (c) Nexo (otro componente) lee señales autorizadas ([`09_NEXO.md`](09_NEXO.md)).
- Rspamd: sus acciones se almacenan como metadatos de la señal; no alimentan el clasificador.
- El corpus público AIT-ADS (alertas Wazuh **simuladas**, corpus D) **no tiene tarea definida** ni modelo entrenado (`ESTADO_IA.md`, `corpus/` en `ia/`).

---

## 8. Teoría necesaria

### 8.1 Aprendizaje supervisado
Se dispone de ejemplos `(texto, etiqueta)` anotados por personas. Un algoritmo ajusta parámetros para que, dado un texto nuevo, prediga su etiqueta. Se necesita: (1) etiquetas fiables, (2) separar los datos en **entrenamiento** (ajusta), **validación** (elige hiperparámetros y umbral) y **test** (mide una sola vez, como estimación honesta), (3) evitar **fuga**: que información del test influya en el ajuste. En IncideSec la falta de etiquetas humanas es, hoy, el bloqueo de todo el clasificador multiclase.

### 8.2 TF-IDF (representación del texto)
Convierte cada texto en un vector de pesos por término (palabra o n-grama):
- **TF** (frecuencia del término en el documento). Con `sublinear_tf=True` se usa `1 + ln(tf)` (atenúa repeticiones).
- **IDF** (rareza del término en el corpus). `scikit-learn` usa por defecto `idf = ln((1 + n) / (1 + df)) + 1` (suavizado), de modo que términos frecuentes en todos los textos pesan poco.
- Peso = TF × IDF; cada vector se normaliza a longitud 1 (norma L2).

Configuración real (`entrenar._tfidf`): `ngram_range` (por defecto (1, 2)), `min_df` (1), `sublinear_tf=True`, `lowercase=True`, `strip_accents="unicode"`, `analyzer` ("word", o "char_wb" con n-gramas de caracter), `max_features` opcional.

Nota: `limpieza.normalizar` (NFKC + casefold) se usa para **deduplicar y agrupar**, no para el vectorizador; éste hace su propia normalización (minúsculas y quitar tildes).

### 8.3 LinearSVC (clasificador)
Máquina de vectores de soporte lineal de `scikit-learn`: aprende un hiperplano por clase (esquema **uno contra el resto** en multiclase) que maximiza el margen entre clases, con pérdida *hinge* al cuadrado y penalización L2; `C` regula el compromiso entre margen ancho y errores de entrenamiento (C grande = menos tolerancia al error). Su `decision_function` entrega, por clase, la **distancia con signo** al hiperplano; **no es una probabilidad**.

Por qué se eligió: `DISENO_COMPONENTE_IA.md` §(clasificación) lo fija como diseño («TfidfVectorizer + LinearSVC, baselines») y `AUDITORIA_CIENTIFICA_IA.md` §10 documenta que el margen top1−top2 es el criterio habitual de abstención para SVM sin calibrar (calibrar con Platt/isotónica necesitaría un conjunto separado que hoy no existe). Los documentos **no** presentan una comparación empírica entre algoritmos. Razones que se desprenden del código (interpretación de esta guía, no cita de los docs): entrena en segundos, es explicable de forma exacta (`evaluar.aportes`), es reproducible con semilla y no exige GPU. No se comparó con otros modelos sobre datos de IncideSec porque no existen; solo con líneas base (mayoritario, azar estratificado, ComplementNB).

### 8.4 Margen, abstención y «cobertura-riesgo»
- **Margen top1-top2** (`evaluar.margenes`): diferencia entre las dos puntuaciones más altas (binario: `2·|score|`).
- **Abstención** (`con_abstencion`, servicio): si `margen < umbral`, no se propone categoría.
- **Cobertura** = fracción que no se abstiene; **riesgo** = tasa de error dentro de lo cubierto.
- El umbral se elige **solo en validación** (`elegir_umbral`) con `riesgo_max` o `cobertura_min`; sin criterio, umbral 0 (sin abstención).

### 8.5 Métricas (definiciones; TP/FP/FN por clase)
- **Precisión** = TP / (TP + FP): de lo que el modelo llama clase X, cuánto es X.
- **Recall (exhaustividad)** = TP / (TP + FN): de lo que es X, cuánto detecta.
- **F1** = 2·P·R / (P + R).
- **F1 macro** = promedio simple de F1 por clase (cada clase pesa igual); **F1 weighted** pondera por soporte; **accuracy** = aciertos / total.
- **Matriz de confusión**: filas = clase real, columnas = predicción; la diagonal son aciertos.
- **Intervalo bootstrap 95 %** (`bootstrap_ic`): remuestreo de casos (1000 por defecto, semilla 42) para F1 macro y accuracy.

Código real (`evaluar.metricas`): usa `precision_recall_fscore_support(..., labels=etiquetas, zero_division=0)`, `confusion_matrix(..., labels=etiquetas)` y devuelve `por_clase`, `matriz_confusion` y `matriz_normalizada_por_fila`.

---

## 9. Datos: investigado vs descargado vs etiquetado vs entrenado vs evaluado

Fuente: `docs/ia/MANIFIESTOS_FUENTES.md`, `docs/ia/FUENTES_Y_CORPUS.md`, `ia/datos/manifiestos/*.json`, `docs/ia/ESTADO_IA.md`. Licencias y organizaciones **solo las documentadas** allí.

| Fuente | Autor / organización (documentado) | Licencia (manifiesto) | Descargada e importada | Etiquetas IncideSec | Entrenado | Evaluado |
|---|---|---|---|---|---|---|
| VCDB (VERIS Community DB, commit `f6f98c00…`) | VERIS Community (vz-risk, Verizon) | CC BY-SA 4.0 | Sí: 3 548 de 10 596 importados; piloto de 200 | **Ninguna** (fichas vacías) | No | No |
| SpaPhish v5 | Bustio-Martínez et al. (11 autores; Mendeley Data) | CC BY 4.0 | Sí: 1 395 (731 phishing, 664 legítimo) | etiquetas **de los autores** | Sí, binario exploratorio | Sí (test abierto una vez) |
| MeAJOR 2.0 | Cardoso, Vitorino, Mendes, Maia, Praça | CC BY 4.0 | Sí: 104 529 de 108 685 (solo `trec5/6/7`) | etiqueta agregada de la fuente (spam/fraude/phishing) | Sí, binario exploratorio | Sí (test = trec7, 40 495 casos) |
| EuRepoC 1.3.2 | Zettl-Schabath, Bund, Müller et al. | **CC BY-NC 4.0 (solo no comercial)** | Sí: 3 410 de 3 414 | no (metadato `incident_type`) | No | No |
| AIT-ADS | Landauer, Skopik, Wurzenberger (AIT) | CC BY 4.0 | Sí: muestra de 50 245 de 2 600 263 líneas Wazuh (**simulado**) | no | No | No |
| Phishing-Email-Detection-Dataset (Alhuzali et al.) | — | CC BY 4.0 (Zenodo) | **NO descargado** (rechazado tras evaluación documental) | — | No | No |
| MITRE ATT&CK, datasets CIC | — | términos de uso (POR VERIFICAR/atribución) | **NO descargados**; no son corpus de texto etiquetado | — | No | No |
| Laboratorio propio IncideSec (corpus E) | propio | — | **No existe** | — | No | No |

Convención de letras (desde IA-DATA): A = incidentes públicos (VCDB, EuRepoC); B = SpaPhish; C = MeAJOR; D = AIT-ADS; E = laboratorio propio; ENSAYO = sintético de prueba de lógica.

### Datos propios y sintéticos
- **Propios/reales de organizaciones:** no existen. Los datos `REAL_AUTORIZADO` exigirían autorización escrita y anonimización (`FUENTES_Y_CORPUS.md` §4); no hay ninguno.
- **Sintéticos de ensayo:** `ia/datos/ejemplo_sintetico_prueba.csv` (todos `SINTETICO_PRUEBA`, procedencia `fixture-manual-solo-pruebas-de-logica`) y `ia/incidesec_ia/ensayo_sintetico.py`. **Sus cifras no son resultados** (el propio `experimento.py` imprime `AVISO_ENSAYO`). El código rechaza mezclar ensayo con datos reales.

### Anonimización y minimización (según manifiestos)
- MeAJOR: no se copian remitentes, destinatarios, dominios ni URLs. SpaPhish: no se copian URLs ni nombres de adjuntos, solo conteos; no se descargó `SpaPhish_html_report.zip`; no se abrió ningún enlace ni adjunto. VCDB: se excluyeron 173 casos por PII entre otros filtros.
- Ningún texto pasa a un servicio externo para etiquetarse o traducirse (`FUENTES_Y_CORPUS.md` §4).

### Etiquetado y taxonomía
**v1** (`esquema.ETIQUETAS_PROPUESTAS`, 7 valores): PHISHING, MALWARE, ACCESO_NO_AUTORIZADO, VULNERABILIDAD_CONFIGURACION, USO_INDEBIDO_DE_DATOS, EVENTO_BENIGNO y **DESCONOCIDA** (mezclaba «no alcanza el texto», «fuera de alcance» y «el modelo no está seguro»).

**v2** (`esquema.py`; `VERSION_TAXONOMIA = "v2-PROPUESTA-no-aprobada"`), dos ejes:
- **Eje A** (lo que clasifica el modelo): las 6 categorías `CATEGORIAS_V2`.
- **Eje B** (estado): `CATEGORIA_CONOCIDA`, `EVIDENCIA_INSUFICIENTE`, `FUERA_DE_ALCANCE` (asignados por humanos). `ABSTENCION` la produce **solo el modelo** y nunca es etiqueta de entrenamiento.
- Spring replica las 6 categorías v2 en `IaService.CATEGORIAS` y los 2 estados humanos en `ESTADOS_HUMANOS`.
- Mapeo con `categorias_incidente` por organización: **no implementado como catálogo global**; Spring busca la categoría por código canónico en la organización de la sesión (`IaRepositorio.categoriaPorCodigo`) y, si no existe, la salida lleva `aplicable=false` (`INFORME_DECISION_TAXONOMIA_V2.md` §4).

Proceso de etiquetado diseñado (no ejecutado): dos evaluadores independientes, piloto VCDB de 200 casos (20 calibración, 152 principal, 28 sellado de test; `manifiesto_anotacion.json`), kappa (`acuerdo.py`) y adjudicación (`anotacion.py`). **Estado: fichas vacías, sin etiquetas humanas, sin kappa, sin adjudicación.** La taxonomía v2 **no está aprobada**; `GUIA_ETIQUETADO.md` conserva el vocabulario v1 (`DESCONOCIDA`) mientras las fichas usan v2 (ver §21).

---

## 10. Evaluación: resultados que existen realmente

### 10.1 Qué se mide (código)
`evaluar_particion` (en `experimento.py`) informa, sobre casos `CATEGORIA_CONOCIDA`: métricas sin abstención, clasificación selectiva (cobertura, riesgo, métricas de cubiertos), bootstrap, errores (pares más confundidos y ids con margen alto, sin textos), líneas base (mayoritario, estratificado al azar, TF-IDF+ComplementNB, palabras clave opcional), métricas por corpus, y tasa de abstención frente a los juicios humanos `EVIDENCIA_INSUFICIENTE`/`FUERA_DE_ALCANCE`.

### 10.2 Resultados reales (solo exploratorios, etiquetas de la fuente)
Ninguno valida la taxonomía IncideSec.

**SpaPhish (binario phishing / legítimo; EJECUTADO; NO VALIDADO)**. Fuente: `docs/ia/EXPERIMENTO_SPAPHISH_BINARIO.md` y `…\datos-ia\experimentos\spaphish\corrida_1\informe_test.md` (verificado: F1 macro 0.9240, accuracy 0.9247, n = 186).
- Dataset `dataset_tarea.csv` 1 395 filas, SHA-256 `02eced132fac…6887`; tras quitar 149 casi duplicados: train 872 · val 188 · test 186.
- Hiperparámetros elegidos (`manifiesto_modelo.json`): `C=10`, unigramas, `min_df=2`, `class_weight="balanced"`, `sublinear_tf=True`, `max_iter=10000`, semilla 42; rejilla de 24 combinaciones con `StratifiedGroupKFold` (5 pliegues × 3 semillas) solo dentro de train.
- Test F1 macro **0,924** (IC 95 % 0,887–0,957); accuracy 0,925; baseline ComplementNB 0,875; estratificado 0,491; mayoritario 0,343. Phishing: recall 0,865 (77 de 89), precisión 0,975. Matriz del test: legítimo 95/2, phishing 12/77.
- Error dominante: **12 de 89 phishing no detectados**. Sin abstención (umbral 0,0, criterio declarado).

**MeAJOR (binario deseado / no deseado; EJECUTADO; NO VALIDADO)**. Fuente: `…\experimentos\meajor\corrida_1\informe_test.md` y `config.json` (leídos). Esta corrida **no figura en `ESTADO_IA.md`** (su informe de hito es `docs/pruebas/2026-11-12/INFORME_HITO_IA_CALIDAD.md`, no analizado aquí).
- Test **fuera de distribución** (subfuente `trec7` completa; train/val de `trec5/6`), 40 495 casos; criterio de abstención `riesgo_max=0.02` (umbral resultante 0,000: no hubo abstención).
- F1 macro 0,8997 (IC 95 % 0,8966–0,9026), accuracy 0,9001; baselines: ComplementNB 0,7195, estratificado 0,4761, mayoritario 0,3109. Matriz: [[16944, 1322], [2725, 19504]].
- La clase positiva es **spam TREC agregado**, no phishing estricto; **no** debe presentarse como detector de phishing.

### 10.3 Qué NO existe
- Ninguna métrica del clasificador multiclase IncideSec (sin etiquetas).
- Ninguna evaluación de abstención frente a juicios humanos reales.
- Ningún juicio humano de relevancia para similares, ni rúbrica del resumen (`ESTADO_IA.md`).
- Ninguna medición sobre correos o alertas de MYPES bolivianas.

---

## 11. Dependencias

| Capa | Dependencia | Versión (fuente) |
|---|---|---|
| Python | scikit-learn, numpy, scipy, joblib | 1.5.2, 2.1.3, 1.14.1, 1.4.2 (`ia/requirements.txt`) |
| Python (pruebas) | pytest | 8.3.4 (`requirements-dev.txt`) |
| Python (servicio) | fastapi, uvicorn, httpx | 0.115.5, 0.32.1, 0.27.2 (`requirements-servicio.txt`) |
| Intérprete | Python 3.12 (`pyproject.toml`: `>=3.12`); venv en `%LOCALAPPDATA%\IncideSec\venv-ia` | 3.12.10 (manifiesto de modelo) |
| Backend | Spring `RestClient`, JDK `HttpClient`, Jackson (`tools.jackson`) | — |
| BD | PostgreSQL: `modelos_ia`, `resultados_ia` | [`05_BASE_DE_DATOS.md`](05_BASE_DE_DATOS.md) |

---

## 12. Validaciones (resumen por capa)

- **Dataset:** esquema, duplicados, conflictos de etiqueta, hash del archivo, mezcla ensayo/real, fuga.
- **Experimento:** sello de test único; configuración y dataset inmutables tras entrenar (hashes).
- **Servicio:** token, tamaño, `extra=forbid`, longitudes, errores sin eco.
- **Spring:** categoría v2, SHA-256 hexadecimal, versión ≤ 50 caracteres, coherencia abstención/categoría, aportes (≤ 10, término ≤ 80 caracteres, sentido `+`/`-`; un formato inesperado se **descarta** sin invalidar la clasificación).
- **Decisión:** `validarDecision`: `MODIFICADA`/`RECHAZADA` exigen motivo; solo `MODIFICADA` lleva `salidaModificada`; para clasificación solo una `categoriaCanonica` v2 **o** un `estado` en {EVIDENCIA_INSUFICIENTE, FUERA_DE_ALCANCE}; tamaño ≤ 8 000.

### Cómo se evita la fuga entre particiones (en el código)
1. Deduplicación **antes** de partir (`deduplicar`): un texto repetido no puede caer en dos particiones.
2. **Agrupación** de casos relacionados (`agrupar_relacionados`): mismo `grupo_escenario` declarado o Jaccard ≥ 0,6 → un grupo.
3. `dividir` asigna el **grupo completo** a una partición.
4. `verificar_fuga` comprueba grupos en varias particiones y textos normalizados duplicados; si hay, `Abortado("fuga entre particiones")`.
5. Hiperparámetros: validación cruzada `StratifiedGroupKFold` agrupada **solo dentro de train**; el TF-IDF se ajusta dentro de cada pipeline (no se ajusta sobre todos los datos).
6. Umbral: se elige solo en validación; en `abrir_test` **no se recalcula**.
7. Test: se abre **una vez** por versión de dataset (sello `x`); es evidencia de procedimiento, **no una garantía criptográfica**.

---

## 13. Seguridad

- **Aislamiento entre organizaciones:** la organización sale de la sesión; incidente ajeno → 404 y nada se envía a Python; `IaRepositorio` filtra por organización; `modelos_ia` es por organización. Ver [`04_SEGURIDAD.md`](04_SEGURIDAD.md).
- **Permisos:** `IA_USAR` (solicitar), `IA_DECIDIR` (decidir) + `INCIDENTES_LEER`. Lo guardado se sirve **según los permisos de quien lee** (`IaService.redactar`, `permisosContexto`).
- **Python en loopback con token compartido**; cuerpo acotado; la respuesta se valida y un id/categoría que Spring no espera se rechaza.
- **Pickle:** `joblib.load` ejecuta código de un archivo malicioso; se mitiga con verificación de SHA-256 del manifiesto antes de cargar y con la regla «solo modelos propios». Riesgo aceptado M2: el hash se compara con el manifiesto de la misma carpeta.
- **Explicabilidad acotada:** la API devuelve solo término y sentido, sin pesos (auditoría MEDIO-3).
- **Auditoría:** `IA_SUGERENCIA_SOLICITADA` / `IA_SUGERENCIA_DECIDIDA` con códigos y conteos; nunca textos, motivos ni consultas.
- Secretos: `INCIDESEC_IA_TOKEN`, `INCIDESEC_IA_MODELO_DIR` solo por variables de entorno de la sesión; no se versionan.

---

## 14. Persistencia

Sin DDL nuevo (V1, ver [`05_BASE_DE_DATOS.md`](05_BASE_DE_DATOS.md)):
- **`modelos_ia`** (por organización): `codigo`, `version_modelo`, `tipo`, `algoritmo`, `parametros` (JSONB), `sha256`, `estado ∈ {BORRADOR, VALIDADO, RETIRADO}`, `activo`. Spring registra el modelo como `BORRADOR`; **ningún endpoint lo marca `VALIDADO`**: es una decisión humana sobre la BD (verificable en `IaController`, que no la expone).
- **`resultados_ia`**: `salida` (JSONB), `referencias`, `hash_contexto` (SHA-256 de lo enviado), `confianza`/`metodo_confianza` (**no se usan para el margen**, porque no es probabilidad), `decision ∈ {PENDIENTE, ACEPTADA, MODIFICADA, RECHAZADA, NO_APLICA}`, `decision_por`, `decision_at`, `justificacion_decision`, `salida_modificada`. La propuesta original es inmutable por el trigger `fn_controlar_resolucion_ia` (según `INTEGRACION_SPRING_PYTHON.md` §5; no se reejecutó).
- **Abstención:** `salida.abstencion=true`, `categoriaCanonica=null`, `decision=NO_APLICA` (decisión E-12, sin DDL).
- **Artefactos del modelo (versionado):** carpeta `modelo/` con `modelo.joblib`, `manifiesto_modelo.json` (versión, algoritmo, semilla, parámetros, `sha256_dataset`, `sha256_modelo`, librerías, `creado_utc`, `estado`, taxonomía, etiquetas, umbral, criterio, `commit_codigo`, `sha256_pip_freeze`, `origen_particion`, `metrica_confianza`) y `particiones.json`; más `config_congelada.json` y `entorno_pip_freeze.txt` en la corrida. **No se versionan en Git** (`ia/.gitignore`).

### Carga para inferencia
`servicio/app.py` lee `INCIDESEC_IA_MODELO_DIR`, llama a `entrenar.cargar_modelo` (verifica hash) y publica `GET /v1/estado`. Spring consulta ese estado en `IaService.estado()` (disponibilidad real, sin inventar). Sin variable → `SIN_MODELO`.

### Si el modelo no está disponible
- Python: 503 `MODELO_NO_DISPONIBLE` (motivo en `clasificador.motivo`).
- Spring: 503 `MODELO_NO_DISPONIBLE` con mensaje «no hay un modelo entrenado y cargado»; servicio caído → 503 `IA_NO_DISPONIBLE`; IA apagada → 503 `IA_DESHABILITADA` (y `GET /api/ia/estado` responde 200 con `habilitada=false`).
- Interfaz: botón deshabilitado y texto «NO DISPONIBLE»; **nunca** una predicción inventada. El resto de IncideSec funciona igual.

### Observación derivada del código (no probada)
Si se apuntara el servicio a un modelo exploratorio binario (p. ej. SpaPhish), `_cargar` lo aceptaría (su manifiesto trae `version_taxonomia` y `umbral_abstencion`), pero `IaService.clasificar` rechazaría etiquetas como `PHISHING_SEGUN_FUENTE` (fuera de `CATEGORIAS`) con 502 `IA_RESPUESTA_INVALIDA`, y además `MODELO_NO_VALIDADO` por estar en `BORRADOR`. Esta cadena se deduce de leer el código; no se ejecutó.

---

## 15. Pruebas

Conteos por lectura de código (`@Test`/`def test`/`it(`), **no** son resultados de ejecución; los resultados ejecutados son los que informan los documentos citados, que **no se reejecutaron** para este documento.

| Prueba | Alcance | Conteo en código | Resultado informado |
|---|---|---|---|
| `ia/tests/*.py` (pytest) | esquema, limpieza, partición, modelo, experimento (solo ensayo), servicio (contrato v1), recuperar, resumir, asistente, sugerencia, corpus, anotación, acuerdo | 101 funciones `test` | 101 passed (IA-DATA); 105/105 en la corrida final del hito Nexo (`ESTADO_IA.md`) |
| `IaIT` | RBAC, aislamiento, modelo no validado, abstención, servicio caído/lento/malformado/500/ids ajenos, inmutabilidad, decisiones concurrentes (1 gana), auditoría sin textos | 13 | 13/13 (2026-11-10) |
| `IaPythonRealIT` | uvicorn real, token, modelo de ensayo entrenado en la prueba, caída del proceso | 6 | informado 5/5 (ver §21) |
| `IaServiceTest` | arranque, sin token no arranca, loopback | 3 | 3/3 |
| `ia.test.tsx` | panel de IA con API simulada | 9 | 9 |

Pruebas científicas (evaluación con datos reales): solo los dos experimentos binarios exploratorios de §10. **No hay evaluación del clasificador de IncideSec.**

---

## 16. Reproducción de experimentos (comandos reales)

Desde `ia/` en PowerShell (`ia/README.md`). Estos comandos **no se ejecutaron** al redactar.

```powershell
# entorno
py -3.12 -m venv "$env:LOCALAPPDATA\IncideSec\venv-ia"
& "$env:LOCALAPPDATA\IncideSec\venv-ia\Scripts\python.exe" -m pip install -r requirements-servicio.txt
& "$env:LOCALAPPDATA\IncideSec\venv-ia\Scripts\python.exe" -m pytest -q

# experimento (taxonomía v2 o tarea con categorías declaradas)
python -m incidesec_ia.experimento ejecutar   --config <cfg.json> --salida <corrida>
python -m incidesec_ia.experimento abrir-test --corrida <corrida>      # UNA vez por versión de dataset

# demostración del pipeline con datos SINTÉTICOS (sus cifras no son resultados)
python -m incidesec_ia.ensayo_sintetico --salida "$env:LOCALAPPDATA\IncideSec\ia-ensayos\datos"
python -m incidesec_ia.experimento ejecutar --config "$env:LOCALAPPDATA\IncideSec\ia-ensayos\datos\config_ensayo.json" --salida "$env:LOCALAPPDATA\IncideSec\ia-ensayos\corrida" --permitir-prueba --sellos "$env:LOCALAPPDATA\IncideSec\ia-ensayos\sellos"

# corpus públicos (solo URLs oficiales; verifica md5/sha256 publicados)
python -m incidesec_ia.corpus.descarga spaphish|meajor|eurepoc|ait_ads
python -m incidesec_ia.corpus.spaphish ; python -m incidesec_ia.corpus.meajor ; python -m incidesec_ia.corpus.eurepoc
python -m incidesec_ia.corpus.ait_ads --muestra 50000 --semilla 42
python -m incidesec_ia.corpus.vcdb_ampliado ; python -m incidesec_ia.corpus.cruce
python -m incidesec_ia.corpus.tarea spaphish

# anotación humana del piloto
python -m incidesec_ia.anotacion validar --ficha datos\anotacion\ficha_A.csv --evaluador A --permitir-vacias
python -m incidesec_ia.anotacion acuerdo --ficha-a datos\anotacion\ficha_A.csv --ficha-b datos\anotacion\ficha_B.csv

# servicio auxiliar (solo 127.0.0.1)
$env:INCIDESEC_IA_TOKEN = "<secreto de sesión>"
$env:INCIDESEC_IA_MODELO_DIR = "<corrida>\modelo"      # opcional; sin él: NO DISPONIBLE
python -m uvicorn servicio.app:app --host 127.0.0.1 --port 8090
```
Backend con IA habilitada (laboratorio): `INCIDESEC_IA_HABILITADA=true`, mismo `INCIDESEC_IA_TOKEN`, y solo en laboratorio `INCIDESEC_IA_PERMITIR_NO_VALIDADO=true` (`INTEGRACION_SPRING_PYTHON.md` §7). Un modelo de ensayo solo se carga con `INCIDESEC_IA_PERMITIR_MODELO_ENSAYO=1`.

Para reproducir SpaPhish exactamente: dataset SHA-256 `02eced13…6887`, semilla 42, `commit_codigo` registrado `4102d78` con cambios sin confirmar (código confirmado después en `746d18f`), según `EXPERIMENTO_SPAPHISH_BINARIO.md` §4.

---

## 17. Estado real

| Elemento | Diseñado | Implementado | Probado | Validado |
|---|---|---|---|---|
| Pipeline (esquema, limpieza, partición, entrenar, evaluar, experimento) | Sí | Sí | Sí (lógica) | No |
| Servicio FastAPI + `ClienteIa` + `IaService` + panel | Sí | Sí | Sí (doble y Python real; Vitest) | No |
| Supervisión humana (propuesta inmutable + decisión) | Sí | Sí | Sí | No |
| Experimentos binarios exploratorios (SpaPhish, MeAJOR) | Sí | Sí | **Ejecutados** con datos reales | No |
| **Clasificador multiclase IncideSec** | Sí | pipeline sí | **No entrenado** | **No** |
| Anotación humana (kappa, adjudicación) | Sí | código sí | solo con datos sintéticos | No |
| Prueba en navegador del panel de IA | — | — | **No ejecutada** | No |

---

## 18. Limitaciones

- No hay etiquetas humanas ni taxonomía aprobada: el clasificador del producto **no existe como modelo**.
- Ningún corpus procede de organizaciones bolivianas; los resultados describen el corpus, no a las MYPES. Sesgos: VCDB solo incidentes divulgados (72 % EE. UU., en inglés, casi sin eventos benignos); MeAJOR correo histórico 2005–2007; SpaPhish pequeño y anonimizado.
- Tarea de VCDB (clasificar un incidente ya analizado) distinta de la de IncideSec (alertas y correos al inicio).
- `EVENTO_BENIGNO` casi no tiene soporte en los corpus públicos; con 6 clases y pocos ejemplos en español, alguna clase podría fusionarse.
- El margen no es probabilidad; el umbral y el valor `UMBRAL_PROVISIONAL = 0.10` de similares **no están validados** (`umbral_validado: false`).
- El test sellado es procedimiento, no garantía criptográfica.
- La explicación por términos es un indicio lineal, no prueba causal.
- SpaPhish: sin análisis de rasgos superficiales; IC amplios (test de 186 casos).
- Riesgos aceptados de la auditoría (decisiones pendientes del estudiante): M2 (hash contra el manifiesto de su carpeta), B5 (timeout por lectura), B6 (quien pide puede decidir si tiene `IA_DECIDIR`), B8, B9 (sin retención de `resultados_ia`), B1 (el ADMIN de bootstrap recibe `IA_USAR` e `IA_DECIDIR`).
- Licencias: compartir un derivado de VCDB (CC BY-SA) o usar EuRepoC (CC BY-NC) en un producto comercial son decisiones pendientes.

---

## 19. Qué falta para declarar el modelo validado

1. **Aprobar la taxonomía v2** (6 categorías + 3 estados) y fijar `version_dataset` (informe de decisión §6).
2. **Etiquetas humanas** de dos evaluadores independientes sobre el piloto VCDB (y el lote L1), con calibración, kappa y adjudicación (`PROTOCOLO_DESACUERDOS.md`).
3. Datos **representativos**: sintéticos rotulados en español y/o `REAL_AUTORIZADO` con autorización escrita y anonimización (corpus E, hoy inexistente).
4. Entrenar con la configuración y el criterio de abstención declarados antes, partición sin fuga y **test sellado abierto una vez** sobre etiquetas aprobadas.
5. Informe con métricas por clase, IC, errores y abstención frente a juicios humanos; decisión humana de marcar `modelos_ia.estado = 'VALIDADO'` y `activo = true` (hoy ningún endpoint lo hace).
6. Contraste con baselines y análisis de rasgos superficiales.
7. Decisión sobre licencias (VCDB CC BY-SA; EuRepoC CC BY-NC) y sobre los riesgos aceptados de la auditoría.
8. Prueba de usabilidad / navegador del panel.

---

## 19b. Etiquetado humano, comparación cascada/multiclase y hojas de revisores (2026-11-28)
- `ia/datos/propio/preparar_corpus_etiquetado.py`: arma `corpus.csv` (semilla sintética propia + muestra de SpaPhish es y MeAJOR en, ids opacos, sin la etiqueta de la fuente) y `mapa_origen.csv` privado.
- `ia/datos/propio/hojas_revisores.py`: `dividir` (una hoja por revisor, orden distinto) y `combinar` (entrada de `unir_etiquetas_humanas.py`; sin dos etiquetas no entra la fila; no inventa etiquetas).
- `ia/incidesec_ia/comparar_cascada_multiclase.py`: compara `correo-cascada-v1` y el multiclase propio sobre la MISMA partición y con las MISMAS métricas (abstención = no entrega, errores peligrosos, desglose por idioma, bootstrap pareado). `val` por defecto; `test` exige `--permitir-test`. Probado con datos sintéticos de vocabulario inventado (`ia/tests/test_comparar_cascada_multiclase.py`, 4 pruebas): demuestra la mecánica, no la calidad. Procedimiento: `docs/ia/PROCEDIMIENTO_ETIQUETADO_Y_ENTRENAMIENTO_IA1.md`. No hay etiquetas humanas ni métricas propias todavía.
## 20. Próximos pasos

1. Etiquetado humano del piloto y cálculo de kappa (`anotacion.py`, `acuerdo.py`).
2. Decisión del estudiante sobre taxonomía y segundo evaluador.
3. Generar y etiquetar corpus E (laboratorio) para `ACCESO_NO_AUTORIZADO`, `VULNERABILIDAD_CONFIGURACION` y `EVENTO_BENIGNO`.
4. Primer experimento v2 siguiendo `GUIA_PRIMER_EXPERIMENTO.md`.
5. Juicios de relevancia humanos para similares y rúbrica para el resumen.

---

## 21. Discrepancias código / documentos

1. `ia/README.md` y `ESTADO_IA.md` (cabecera) dicen «no existe modelo entrenado»; en disco existen **dos modelos exploratorios** `BORRADOR` (SpaPhish y MeAJOR) fuera del repo. Es coherente con «no hay modelo del clasificador IncideSec», pero la formulación es incompleta. El experimento MeAJOR (F1 macro 0,8997) no aparece en `ESTADO_IA.md`.
2. `ESTADO_IA.md` reporta `IaPythonRealIT` 5/5; el código tiene 6 métodos `@Test`. (Pudo agregarse una prueba tras el informe; no se reejecutó.)
3. `GUIA_ETIQUETADO.md` usa la taxonomía v1 (`DESCONOCIDA`) mientras `ficha_A.csv` y `esquema.py` ya usan v2 (`estado`). Pendiente de unificar al aprobar la v2.
4. `ia/README.md` (cabecera) está fechado 2026-11-10 y no refleja los hitos posteriores.
5. `GUIA_COMPLETA_MODULO_IA.md` y este documento deben mantenerse coherentes con `ESTADO_ACTUAL.md` (no se leyó `ESTADO_ACTUAL.md` completo para este encargo).

### Lo no verificado en este encargo
No se ejecutó ninguna prueba, entrenamiento ni comando; no se verificó el trigger `fn_controlar_resolucion_ia` ni el contenido de `INFORME_HITO_IA_CALIDAD.md`; no se leyeron `corpus/*.py`, `anotacion.py`, `acuerdo.py`, `vcdb_piloto.py` ni `ensayo_sintetico.py` en detalle (descritos por README/ESTADO_IA).
