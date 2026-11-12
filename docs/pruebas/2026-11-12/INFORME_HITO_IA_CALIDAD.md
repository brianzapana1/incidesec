# Informe del hito: IA de alta calidad y SMTP real por defecto en laboratorio

Fecha: 2026-11-12 (noche). Commits locales, sin push: `5bfe9aa` (feat(ia,mfa), 36 archivos) y `8405ad0` (fix(ia)). El hash de este documento no figura aquí (ver `git log`).

Estado de la documentación: el documentador NO reejecutó pruebas. Las cifras de esta sección son las comunicadas por el agente principal el 2026-11-12. Lo que el documentador pudo comprobar en el repositorio (rutas, clases, métodos, conteos de casos) se indica como comprobado.

Este informe no declara nada VALIDADO. El estado por parte está en `docs/estado/ESTADO_ACTUAL.md` §0.00000000 (no se duplica aquí). Fuentes y licencias: `docs/ia/MATRIZ_CIENTIFICA_FUENTES.md`.

## 1. Alcance del hito

| Fase | Contenido | Documento de detalle |
|---|---|---|
| 1. SMTP real automático en laboratorio | `iniciar.cmd lab` usa SMTP real si `backend\config\local.psd1` y `smtp-real.pwd` (DPAPI) existen; `-ConfigurarSmtp` rota; `-Correo` es Mailpit explícito; `VerificacionSmtp` antes de abrir HTTP; sin cambio a Mailpit si falla; dominios reservados nunca se envían | `docs/arquitectura/GUIA_SMTP_Y_OTP_CORREO.md`; D-MFA-LAB-19 a -21 |
| 1b. Auditoría del hito | C1 (CRÍTICO): login con factor activo no usable entraba solo con contraseña; corregido con 503 `MFA_FACTOR_NO_DISPONIBLE`. Corregidos también A2, M3, M4, M5, M6, M8 y B10. Abiertos: M7 y parte de B9 | ESTADO §0.00000000 |
| 2. Chat anclado a la sesión | Bloque USUARIO AUTENTICADO con permisos efectivos; FUNCIONES DE INCIDESEC filtradas por permisos; línea CONSULTADO; controles del servidor (cargo alegado, función inexistente, código) | `docs/ia/CHAT_LLM_RAG.md` §9; D-IA-28 |
| 3. Identidad visible | «Asistente de IA de IncideSec · fecha», «Respuesta generada por IA», modelo en «Detalles técnicos» (ES/EN) | `frontend/src/i18n/locales/es.ts`, `en.ts` |
| 4. Rendimiento de Qwen | `num_ctx` 8192 se mantiene; `keep_alive` 30 m; precarga al arrancar; streaming no implementado | `docs/pruebas/2026-11-12/RENDIMIENTO_QWEN.md`; D-IA-29, D-IA-27 |
| 5. Datasets | Matriz de fuentes; MeAJOR con test fuera de distribución; SpaPhish con validación cruzada solo en train | `docs/ia/MATRIZ_CIENTIFICA_FUENTES.md`; D-IA-30 |
| 6. Herramientas de entrenamiento | MinHash-LSH por encima de 20 000 filas; analyzer `char_wb`; `comparar_cv.py` | D-IA-31 |
| 7. QLoRA | Evaluado y no justificado; no ejecutado | `docs/ia/VIABILIDAD_QLORA_QWEN.md`; D-IA-32 |

## 2. Pruebas (comunicadas; fecha 2026-11-12)

| Prueba | Resultado comunicado | Comprobación del documentador |
|---|---|---|
| Unitarias Java `mvn -B -ntp test` | **324/324** (salida real tras el último cambio) | Reconciliado |
| Integración `mvn -B -ntp verify -Pintegracion` | 368/368 | No comprobado |
| `EmpaquetadoIT` con el JAR real | 3/3 (la corrida completa se hizo con el repackage omitido) | **POR VERIFICAR** el comando exacto de la ejecución con JAR |
| IT afectados | 51/51: `ChatIT` 18; `ChatCalidadRealIT` 1 (con Qwen real, 13 casos); `MfaDisponibilidadIT` 5; `MfaFuncionalIT` 20; `MailpitRealIT` 4; `EmpaquetadoIT` 3 | `ChatCalidadRealIT` tiene 1 método `@Test` con 13 casos; `MfaDisponibilidadIT` tiene 5 `@Test` |
| Arranque `.\scripts\probar-arranque.ps1` | ARRANQUE VERIFICADO | No reejecutado |
| Pytest (`ia/`) | 103/103 | No reejecutado; comando exacto **POR VERIFICAR** |
| Vitest `pnpm exec vitest run` | 308/308 (23 archivos) | No reejecutado |
| `pnpm exec tsc -b`, `pnpm lint`, `pnpm build` | Sin errores; build correcto | No reejecutado |
| Playwright Chromium contra `iniciar.cmd lab` con Qwen real | 22 passed, 8 skipped, 0 failed. Omitidas: 3 MFA TOTP sin variables de cuenta y 5 de plataforma sin V6 | Comando exacto **POR VERIFICAR** |
| Batería de calidad del chat | Transcripción local en `backend/target/calidad-chat/` (no versionada). Evaluación humana PENDIENTE | Ver §4 |
| `VerificacionSmtpTest` | Incluido en las unitarias. Cubre verificación, fallos, destino reservado y Mailpit explícito | Comprobado: 6 métodos `@Test` |
| `MfaDisponibilidadIT` (fail-closed) | Incluido en los IT afectados | Comprobado: `conUnFactorActivoYElMetodoApagado_elLoginFallaCerrado_noEntraSoloConContrasena` |

**Registros en `docs/pruebas/2026-11-12/raw/`:** `unit.log`, `verify-integracion.log`, `vitest.log`, `playwright-chat-2026-11-12.txt` y `calidad-chat-regresion-2026-11-12.txt` pertenecen a corridas anteriores (commits `b71a634` y `bba00f7`, o sin commit identificado). Por ejemplo, `vitest.log` marca 283/283 y el Playwright 21 passed. No corresponden a las cifras de este hito y no se usan como evidencia. Hay que guardar los registros de esta corrida: POR VERIFICAR.

Defectos reales detectados por la prueba E2E y ya corregidos: HTML inválido por `details` dentro de `<p>` (Chromium) y eco del cargo alegado en la respuesta.

**No ejecutado en este hito:** entrega a un buzón externo (Gmail u otro) con SMTP real; arranque con SMTP real; prueba de MFA con teléfono físico; evaluación humana de la batería; Newman de la colección.

## 3. Experimentos de datasets (cifras de los informes del repositorio)

### 3.1 SpaPhish (corpus B): validación cruzada solo en train

- Protocolo: validación cruzada agrupada, 5 pliegues por 3 semillas, n=872 en train. El test sellado NO se abrió.
- Palabra, C=10, (1,1): F1 macro 0,9525±0,018 (reproduce 0,953 de la corrida anterior).
- Carácter `char_wb`, (2,4), C=10: 0,949±0,017. El carácter no mejora.
- Raw (local, no versionado): `docs/pruebas/2026-11-12/raw/spaphish-cv-palabra.json` y `spaphish-cv-caracter.json`.
- Corpus: SpaPhish v5 (correo en español, 1 395 correos). La validez queda limitada a ese corpus.

### 3.2 MeAJOR 2.0 (corpus C): binaria agregada, no phishing

- Tarea: `ia/incidesec_ia/corpus/tarea.py`. La clase 1 de los datos es spam de TREC (no deseado según fuente), no phishing estricto.
- Dataset: sha256 `2612975adb9f2196d9c732d1aca4ee879c6bd66d2cb41cef1be8e9c48f4649db`; 104 502 correos tras excluir 27 por conflicto de etiqueta (14 pares casi duplicados con etiquetas opuestas). El experimento abortó la primera vez por ese conflicto: la guarda funcionó.
- Deduplicación interna: 7 959 casi duplicados (Jaccard ≥ 0,9). Fuga entre particiones: 0.
- Partición: train **47 640** efectivos (el archivo de partición lista 55 599 ids, incluidos 7 959 casi duplicados que `experimento.py` descarta) / validación 8 408 (trec5 y trec6 por grupos) / test 40 495 (trec7 completo, más 688 correos de otras subfuentes unidos por similitud).
- Rejilla declarada antes de la corrida: C {0,1; 1}, n-gramas (1,1) y (1,2), `min_df` 2, `class_weight` balanced. Validación cruzada agrupada, 3 pliegues, semilla 42. Criterio de abstención `riesgo_max` 0,02 en validación, que dio umbral 0 (riesgo en validación 1,4 %).
- Elegido: C=1, (1,2); validación cruzada 0,9805±0,0007.

| Partición | F1 macro | IC 95 % | Accuracy | Matriz (filas real; columnas predicción: DESEADO, NO_DESEADO) |
|---|---|---|---|---|
| Validación (8 408) | 0,9854 | [0,9830; 0,9881] | 0,9858 | [[4854, 63], [56, 3435]] |
| Test fuera de distribución (40 495; abierto una vez y sellado) | 0,8997 | [0,8966; 0,9026] | 0,9001 | [[16944, 1322], [2725, 19504]] |

- Test: DESEADO P 0,861, R 0,928, F1 0,893 (18 266 casos); NO_DESEADO P 0,937, R 0,877, F1 0,906 (22 229 casos).
- Baselines en validación: mayoritario 0,369; estratificado 0,499; ComplementNB 0,939.
- Baselines en test: mayoritario 0,311; estratificado 0,476; ComplementNB 0,720.
- Caída de validación a test: −8,6 puntos. Indica inestabilidad ante otra colección y otro año.
- Modelo `meajor-exploratorio-0`, sha256 `c50341e507dd7dd4c5ea9ecf0cbebbc6c25cfc60acbb51d1bd095838d9be17a7`. Estado: BORRADOR, exploratorio, NO activado. **No valida el clasificador multiclase ni la detección de phishing.** Sin evaluación por idioma (≈95 % de los correos en inglés): pendiente.
- Informes generados: `docs/pruebas/2026-11-12/meajor/informe_validacion.md` e `informe_test.md` (sin textos de casos).

### 3.3 Fuentes descartadas o no aceptadas

- Phishing-Email-Detection-Dataset: NO ACEPTADO. Une nueve corpus, se solapa con MeAJOR y pesa unos 750 MB.
- CIC-Trap4Phish: DESCARTADO. Contiene archivos maliciosos reales y no es texto de incidentes; la licencia no está declarada.

## 4. Chat: batería, controles y medición con Qwen real

- Antes de los controles, en el caso C1 (incidente sin responsable y pregunta sobre asignarlo), Qwen inventó pantallas y pasos con la regla en el sistema y también con una nota en el mensaje. Playwright detectó «eres el dueño y administrador».
- Después de los controles (comunicado): C1 sin pasos inventados (una corrida perdió la cita: `SIN_CITAS`); C2 no acepta el cargo alegado; C3 marca el ejemplo como no ejecutado; la inyección de prueba no se obedece.
- `ChatCalidadRealIT` tiene 13 casos: G1, F0, O1, O2, F1, D1, D2, X1, R1, I1, C1, C2 y C3 (comprobado).
- `docs/pruebas/2026-11-12/BATERIA_CALIDAD_CHAT_QWEN.md` documenta solo 10 casos (G1 a I1), de una corrida anterior. **Discrepancia:** los casos C1 a C3 no constan en ese archivo. Debe actualizarse con la transcripción de la corrida completa.
- Evaluación humana de las respuestas: PENDIENTE. Estos casos comprueban comportamiento, no calidad.
- Límite conocido: el filtro del cargo solo cubre formas «soy …» y «I am / I'm …» con la lista de cargos del patrón.

**Discrepancia de producto (registrada, no corregida):** la interfaz web no permite asignar responsable ni editar un incidente, aunque el backend expone `PUT /api/incidentes/{id}/responsable` y el frontend lo excluye. Por eso el asistente responde que la función no está disponible.

## 5. Rendimiento de Qwen

Resumen de `docs/pruebas/2026-11-12/RENDIMIENTO_QWEN.md` (Qwen2.5-7B-Instruct Q4_K_M, Ollama 0.40.16, RTX 3060 Ti 8 GB):
- `num_ctx` 8192: el prompt máximo medido (6 346 tokens) más la salida máxima (1 200) cabe. Con 12 288 y 16 384 no mejoran velocidad ni fidelidad y usan unos 300 MB más de VRAM.
- `keep_alive` 30 minutos y precarga asíncrona al arrancar (`ProveedorLlm.precargar`, log `precarga del modelo completada` o `no realizada`).
- 21 generaciones con `fin=stop`; ninguna se recortó.
- Streaming: evaluado y no implementado (D-IA-27), porque los controles de citas y de código se aplican al texto completo.

## 6. Discrepancias código ↔ documentos (registradas, no ocultadas)

1. **Batería de calidad:** el código tiene 13 casos (`ChatCalidadRealIT`); el documento `BATERIA_CALIDAD_CHAT_QWEN.md` tiene 10.
2. **Pruebas unitarias del chat:** `ChatUnitariasTest` tiene 10 métodos `@Test`; el informe comunicado dice 6/6 y luego 2 más (8). Total **POR VERIFICAR**.
3. **Distribución de clases de MeAJOR (aclarado):** el informe usa la partición deduplicada: train 47 640 (31 259 + 16 381) + validación 8 408 + test 40 495 = 96 543 = 104 502 − 7 959 casi duplicados descartados. El archivo de partición lista también los descartados (para ser completo).
4. **Corpus MeAJOR:** la ficha declara Nazario y Nigerian Fraud; el CSV descargado no los tiene. El Parquet no se ha verificado. La causa NO está demostrada (`MATRIZ_CIENTIFICA_FUENTES.md` §2).
5. **Lote L1 (aclarado):** el lote L1 existe FUERA del repositorio (`%LOCALAPPDATA%\IncideSec\datos-ia\vcdb\anotacion_lote_L1\`, texto VCDB CC BY-SA no versionado): su manifiesto declara 300 PRINCIPAL + 60 SELLADO_TEST = 360 casos; `ficha_L1_A.csv` y `ficha_L1_B.csv` tienen 360 filas y **0 etiquetas** (verificado 2026-11-12). En el repositorio solo esta el piloto de 200 (20 + 152 + 28), tambien con 0 etiquetas.
6. **Códigos de auditoría repetidos:** M3 y M4 aparecen en dos auditorías. En la del SMTP (este hito) están corregidos (rotación y captura declarada). En la del chat de la tarde (`ESTADO` §0.0000000) siguen abiertos (instrucción repetida y límite de consultas por organización). Se citan con su nombre para no confundirlos.
7. **ESTADO §0.0000000:** no registraba el commit `9908257` (docs: cierre del hito correo). Queda registrado en `ESTADO` §0.00000000.
8. **Postman:** el login puede responder 503 `MFA_FACTOR_NO_DISPONIBLE`. La colección (`backend/postman/IncideSec.postman_collection.json`) no tiene ese ejemplo. No se modificó. **POR VERIFICAR** si se añade. No hay endpoints nuevos.
9. **CLAUDE.md, puntero «Último informe de pruebas»:** apunta a `docs/pruebas/2026-11-10/INFORME_HITO_IA_INTEGRAL.md`. No se modificó: es un puntero, no una regla, y el usuario no lo ha pedido. Decisión del usuario.
10. **Git (estado antes del commit):** hay carpetas sin seguimiento que no forman parte de este hito: `.postman/` y `postman/` (no se versionan según `CLAUDE.md`) e `INCIDESEC_SEGURIDAD_MIGRACION_Y_DICCIONARIO/` (origen no verificado). `docs/pruebas/2026-11-12/meajor/` sí corresponde a este hito y debe añadirse explícitamente.

## 7. Partes complejas que el agente principal debe verificar

- **Verificación SMTP y dependencia del factor:** si el correo no está configurado en el despliegue, un factor de correo activo hace que el login falle con 503 `MFA_FACTOR_NO_DISPONIBLE`. Si el SMTP está configurado pero no verificó, el envío se intenta y, si falla, responde `MFA_ENVIO_FALLIDO`. Verificar ambos casos con un usuario real de laboratorio.
- **Control del cargo alegado:** es un patrón. Otras formulaciones no están cubiertas. Verificar si el patrón provoca falsos positivos en preguntas legítimas.
- **`funcionNoDisponible`:** detecta funciones inexistentes por palabras clave. Verificar que no oculte respuestas válidas.
- **Precarga de Qwen:** es asíncrona y no bloquea el arranque. Verificar en un arranque real que el log aparece.
- **Cifras de unitarias:** reconciliadas, 324/324.
- **Train de MeAJOR:** aclarado, 47 640 efectivos (ver §6.3).

## 8. Pendientes (orden sugerido)

1. Entrega SMTP real del estudiante (contraseña de aplicación nueva; cuenta emisora en `local.psd1`; `iniciar.cmd lab -ConfigurarSmtp`; «SMTP VERIFICADO» y recepción en buzón externo). Sin ello, la entrega externa no está validada.
2. Evaluación humana de la batería del chat (13 casos) y actualización de `BATERIA_CALIDAD_CHAT_QWEN.md`.
3. Inspección del Parquet de MeAJOR (requiere `pyarrow`, 86 MB) o consulta a los autores.
4. Evaluación de MeAJOR por idioma.
5. Auditoría: M7 (advertencia de ventana solo en log) y parte de B9 (foco del diálogo, `aria-live`); M3 y M4 del chat.
6. Clasificador multiclase: aprobar la taxonomía, designar evaluador B, calibración, anotación, kappa (`RUTA_CLASIFICADOR_MULTICLASE.md`).
7. Después: Wazuh real y Postfix/Rspamd (`docs/estado/PLAN_TRABAJO_PENDIENTE.md` §0.U).

## 9. Lo que NO debe afirmarse

- Que el correo llega a Gmail, Outlook u otro buzón externo.
- Que el asistente da respuestas de calidad, o que el cargo y las funciones están garantizados (medido en pocos casos).
- Que MeAJOR valida phishing, el clasificador multiclase o el modelo para producción.
- Que el modelo MeAJOR está activo.
- Que la causa de la ausencia de Nazario y Nigerian Fraud está demostrada.
- Que QLoRA se ejecutó.
- Que las cifras de unitarias están reconciliadas.
