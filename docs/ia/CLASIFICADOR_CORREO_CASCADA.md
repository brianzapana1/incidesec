# Clasificador de correo `correo-cascada-v1`

> **Nota 2026-11-28 (D-IA-ARQ-01):** este documento describe el motor `motor-correo-v1`, donde IA 1 y Nexo debian coincidir. Desde `motor-correo-v2` IA 1 es la ÚNICA clasificación que decide y Nexo solo explica después; la abstención de IA 1 deja INCIERTA y Nexo no puede vetar ni provocar INCIERTA. Se conserva como historia de v1.

Fecha: 2026-11-25. Estado: **IMPLEMENTADO y PROBADO (lógica, con modelos sintéticos)**; calibración **ejecutada con los artefactos reales**; **NO VALIDADO**. Los dos modelos siguen en estado `BORRADOR`. Código: `ia/incidesec_ia/correo.py`, `ia/servicio/app.py` (`POST /v1/clasificar-correo`), `ia/tests/test_correo.py`. Contrato: `docs_maestra/MODULOS/18_SERVIDOR_SMTP_PROPIO/22_F8_DECISION_PREENTREGA_DOS_IA.md` §5.4.

> **Hallazgo principal de la calibración y su corrección (D-CORREO-IA-02):** el modelo de spam se entrenó con correo mayormente en inglés (TREC). Sobre el test de SpaPhish (español) marca como positivo (no deseado) el 97 % de los correos, **incluidos 95 de 97 legítimos**; la cascada original enviaba 94 de 97 legítimos españoles a `SPAM` y solo 1 a `LEGITIMO`. Por eso la cascada lleva una **puerta de idioma**: si el texto no se detecta como inglés, la etapa `SPAM` **no se aplica** (§4). Con la puerta, 69 de 97 legítimos españoles salen `LEGITIMO` y ninguno `SPAM`. **Precio: el spam en español NO lo detecta esta IA** (solo 2 de 89 phishing del test pasan por `SPAM`, porque 3 estaban en inglés). Solo Nexo y las reglas técnicas `ISC_*` pueden señalarlo; el motor exige que las dos IA coincidan, así que un desacuerdo queda `INCIERTA` y sin entregar. Detalle en §5 y §7.

## 1. Propósito
Dar al motor `motor-correo-v1` (spec §6) la señal "C": una categoría `LEGITIMO | SPAM | PHISHING` o una abstención, con los márgenes y umbrales usados, para cruzarla con el evaluador de Nexo (L). Solo sugiere: nunca bloquea por sí sola (el motor exige acuerdo C = L). No cubre malware: los indicios de malware salen de las reglas técnicas `ISC_*`.

## 2. Por qué una cascada y no un modelo único de tres clases
Ya existen dos modelos binarios entrenados y evaluados, cada uno en su corpus:

| Modelo | Corpus | Etiquetas | Idioma |
|---|---|---|---|
| phishing | SpaPhish v5 (1 395 correos) | `LEGITIMO_SEGUN_FUENTE` / `PHISHING_SEGUN_FUENTE` | español |
| spam | MeAJOR v2 (TREC 5/6/7, 96 543 correos en train/val/test) | `DESEADO_SEGUN_FUENTE` / `NO_DESEADO_SEGUN_FUENTE` | mayormente inglés |

Mezclar ambos corpus en un solo modelo multiclase dejaría que el modelo aprenda **el corpus o el idioma como atajo para la clase**: casi todo el phishing es español y casi todo el spam es inglés, así que "palabras en español" ≈ phishing y "palabras en inglés" ≈ spam, sin haber aprendido nada del ataque. Con una cascada cada modelo solo decide la pregunta para la que tiene datos (¿phishing o no?, ¿no deseado o no?), se calibra en su propio corpus y el atajo no puede aparecer **entre clases**. No se reentrena nada: la cascada reutiliza los modelos existentes. Límite: la cascada no elimina el atajo **dentro** de cada modelo ni el problema inverso, que se ve en §5 (cada modelo ignora todo lo que no se parece a su corpus).

## 3. Datos y modelos exactos
| Elemento | Valor |
|---|---|
| Modelo phishing | `spaphish-exploratorio-0`, SHA-256 `f6f76c84372d07a88bf5763a86c82ca9873d1d3a3033d954d233c72eed64adb5`, `BORRADOR` |
| Dataset SpaPhish | `dataset_tarea.csv`, SHA-256 `02eced132fac90d4e99cc022ebf29471b2b0f63e8c41b7ea1892fc7566996887`; train 872 · val 188 · test 186 |
| Modelo spam | `meajor-exploratorio-0`, SHA-256 `c50341e507dd7dd4c5ea9ecf0cbebbc6c25cfc60acbb51d1bd095838d9be17a7`, `BORRADOR` |
| Dataset MeAJOR | `dataset_tarea.csv`, SHA-256 `2612975adb9f2196d9c732d1aca4ee879c6bd66d2cb41cef1be8e9c48f4649db`; train 47 640 · val 8 408 · test 40 495 (test = `trec7` completo, otro año) |
| `umbrales_correo.json` | SHA-256 `06933b918a8a5c6602cd39b10f873d005751f54ecdc6d0d29059eb114ecff571` (regenerado al añadir la puerta de idioma; mismos umbrales que el primer archivo, SHA `55f3176c…` — solo cambian la fecha y el commit registrados; commit de código `40d5977`, con cambios sin confirmar: `correo.py` aún sin commit) |
| Entorno | Python 3.12.10, scikit-learn 1.5.2; semilla de los modelos 42; la calibración es determinista |

Los tests de ambos corpus **ya se abrieron una vez** (sellos en `experimentos\sellos`). Todos los archivos reales viven fuera del repositorio, en `%LOCALAPPDATA%\IncideSec\datos-ia\experimentos\` (informes de calibración en `correo_cascada_v1\`).

## 4. Cómo decide la cascada
1. **Texto** (igual que en el entrenamiento): `asunto.strip()` y `texto.strip()` unidos por `"\n\n"` (`correo.unir`). El modelo de spam recibe además URLs y correos sustituidos por `<URL>` / `<CORREO>` (así se preprocesó MeAJOR); el de phishing recibe el texto tal cual (SpaPhish conserva las URLs). **La lista `urls` de la petición se valida pero no se añade al texto**: ningún modelo se entrenó con una lista de URLs aparte; añadirla cambiaría la entrada respecto del entrenamiento.
2. **Margen**: `decision_function` firmado de cada LinearSVC (positivo = PHISHING / NO_DESEADO). **No es una probabilidad** y nunca se muestra como porcentaje.
3. **Idioma** (`correo.detectar_idioma`, D-CORREO-IA-02): detector determinista y sin dependencias por razón de palabras vacías (listas pequeñas ES y EN; gana el idioma con al menos el doble de coincidencias y hay ≥ 4 en total; si no, `indeterminado`). Es un atajo (`shortcut:` en el código): solo distingue es/en y falla con textos muy cortos, mezclados, sin palabras vacías o en otros idiomas. Solo el resultado `en` aplica la etapa SPAM; `es` e `indeterminado` no.
4. **Orden con idioma `en`**: margen_phishing ≥ θ_phishing → `PHISHING`; si no, margen_spam ≥ θ_spam → `SPAM`; si no, margen_phishing ≤ −θ_leg_phishing **y** margen_spam ≤ −θ_leg_spam → `LEGITIMO`; si no, **abstención** (`categoria = null`, `abstencion = true`). Un umbral `null` (ningún valor cumple el criterio) desactiva esa decisión.
5. **Orden con idioma `es` o `indeterminado`** (etapa SPAM `NO_APLICABLE_IDIOMA`): margen_phishing ≥ θ_phishing → `PHISHING`; si no, margen_phishing ≤ −θ_leg_phishing → `LEGITIMO` (solo el modelo de phishing); si no, abstención. Los márgenes de los dos modelos se siguen informando; el de spam no interviene. Los umbrales no cambian.
6. **Carga segura**: cada modelo se carga solo tras verificar el SHA-256 del manifiesto (`entrenar.cargar_modelo`; `joblib` usa pickle), se exige el orden de clases esperado, y los umbrales solo se aceptan si su `sha256_modelo` coincide con el modelo cargado.

## 5. Método de calibración y resultados reales
**Método (solo validación de cada corpus; el test no interviene):**
- θ_phishing y θ_spam: el **menor** umbral ≥ 0 cuya decisión positiva tenga **precisión ≥ 0,98** en validación (máxima cobertura sujeta a eso). Solo se consideran como umbrales los márgenes observados; los empates se incluyen enteros.
- θ_leg_phishing y θ_leg_spam: el menor umbral ≥ 0 tal que, entre los correos con margen ≤ −θ, la **tasa de phishing / no deseado sea ≤ 0,02**. Se mide por modelo: no existe ningún corpus con las tres clases, así que la tasa conjunta de la cascada no se puede medir.
- Los márgenes por debajo de 0 nunca emiten una decisión positiva (θ ≥ 0).

**Umbrales elegidos** (margen firmado):

| θ_phishing | θ_spam | θ_leg_phishing | θ_leg_spam |
|---|---|---|---|
| 0,1961 | 0,00066 | 0,6648 | 0,00618 |

θ_spam y θ_leg_spam están casi en cero: en validación (misma época que train) el criterio se cumple prácticamente en la frontera de decisión del propio modelo.

**Validación (donde se eligieron):**

| Modelo | n | Decisión positiva: decididos / cobertura / precisión / recall | Legítimo seguro: decididos / cobertura / tasa de positivos | Abstención |
|---|---|---|---|---|
| phishing | 188 | 63 / 0,335 / 0,984 / 0,689 | 77 / 0,410 / 0,013 | 48 (0,255) |
| spam | 8 408 | 3 498 / 0,416 / 0,982 / 0,984 | 4 910 / 0,584 / 0,011 | 0 |

Matrices (real × decisión): phishing val = positivos 62 / 1 / 27 y negativos 1 / 76 / 21 (POSITIVA / LEGÍTIMA_SEGURA / ABSTENCIÓN); spam val = positivos 3 435 / 56 / 0 y negativos 63 / 4 854 / 0.

**Test: segunda mirada a un test ya abierto, umbrales fijos (no es un test sellado nuevo; no se ajustó nada con él):**

| Modelo | n | Decisión positiva: decididos / cobertura / precisión / recall | Legítimo seguro: decididos / cobertura / tasa de positivos | Abstención |
|---|---|---|---|---|
| phishing | 186 | 64 / 0,344 / 0,984 / 0,708 | 70 / 0,376 / 0,014 | 52 (0,280) |
| spam | 40 495 | 20 814 / 0,514 / **0,937** / 0,877 | 19 607 / 0,484 / **0,137** | 74 (0,002) |

Matrices: phishing test = positivos 63 / 1 / 25 y negativos 1 / 69 / 27; spam test = positivos 19 495 / 2 691 / 43 y negativos 1 319 / 16 916 / 31.

Lectura: el criterio de phishing se sostiene en test (precisión 0,984; legítimos erróneamente "seguros" 1,4 %). El de spam **no** se sostiene: el test es de otro año (`trec7`) y la precisión baja a 0,937 y la tasa de no deseado entre los "seguros" sube de 0,011 a 0,137. Un umbral elegido en la misma época de train/validación no transfiere a otra época.

**Fuera de distribución (cruce de corpus, test):**

| Cruce | Decisión positiva | Legítimo seguro | Abstención |
|---|---|---|---|
| phishing sobre test MeAJOR (n 40 495; la etiqueta positiva es "no deseado", no phishing) | 874 (2,2 %): 656 de etiqueta no deseada y 218 de deseada | 299 (0,7 %) | 39 322 (97,1 %) |
| spam sobre test SpaPhish (n 186; la etiqueta positiva es phishing) | **181 (97,3 %)**: 86 phishing y **95 legítimos** | 5 (2,7 %) | 0 |

El modelo de phishing, fuera de su corpus, **se abstiene** casi siempre (comportamiento deseable). El de spam, fuera de su idioma, **no se abstiene y decide casi todo como no deseado**.

**Cascada completa en cada test, SIN puerta de idioma (versión original, solo referencia):**

| Test | PHISHING | SPAM | LEGITIMO | ABSTENCIÓN | Cobertura |
|---|---|---|---|---|---|
| SpaPhish (186): etiqueta phishing (89) | 63 | 24 | 1 | 1 | 0,99 |
| SpaPhish: etiqueta legítimo (97) | 1 | **94** | 1 | 1 | |
| MeAJOR (40 495): no deseado (22 229) | 656 | 18 924 | 4 | 2 645 | 0,53 |
| MeAJOR: deseado (18 266) | 218 | 1 314 | 229 | 16 505 | |

**Cascada completa CON puerta de idioma (versión vigente; umbrales idénticos; se evaluó el test completo de MeAJOR, no una muestra):**

| Test | PHISHING | SPAM | LEGITIMO | ABSTENCIÓN | Cobertura |
|---|---|---|---|---|---|
| SpaPhish (186): etiqueta phishing (89) | 63 | 2 | 1 | 23 | 0,73 en total |
| SpaPhish: etiqueta legítimo (97) | 1 | **0** | **69** | 27 | |
| MeAJOR (40 495): no deseado (22 229) | 656 | 17 377 | 23 | 4 173 | 0,49 en total |
| MeAJOR: deseado (18 266) | 218 | 1 251 | 242 | 16 555 | |

Idioma detectado: SpaPhish 177 `es`, 3 `en`, 6 `indeterminado` (de 186); MeAJOR 257 `es`, 38 183 `en` (94,3 %), 2 055 `indeterminado` (de 40 495). Es decir, el detector acierta en el grueso de ambos corpus y se equivoca en una minoría (p. ej. 25 correos "deseados" de MeAJOR detectados como español y 343 como indeterminado).

Lectura:
- **SpaPhish:** las decisiones PHISHING no cambian (64; precisión 0,984). Los legítimos españoles ya no se mandan a `SPAM` (94 → 0) y 69 llegan a `LEGITIMO`; de 70 decisiones `LEGITIMO`, 69 son legítimos de verdad (1 phishing, 1,4 %). Del phishing, 63 de 89 siguen en PHISHING, 1 se declara `LEGITIMO` y 23 se abstienen; solo 2 pasan por `SPAM` (los 3 detectados como inglés).
- **MeAJOR:** de los 22 229 no deseados, 17 377 (78 %) siguen como `SPAM` (antes 18 924: se pierden los que se detectaron como no ingleses); los deseados marcados `SPAM` son 1 251 (6,8 %; antes 1 314). La cobertura baja de 0,53 a 0,49. **Efecto secundario:** en el 6 % de MeAJOR no detectado como inglés, la decisión `LEGITIMO` la toma solo el modelo de phishing, que ahí está fuera de distribución: 23 de las 265 decisiones `LEGITIMO` (8,7 %) son de correo no deseado (antes 4 de 233, 1,7 %). El detector no es perfecto y no se midió su exactitud contra etiquetas de idioma.

Comprobación con dos textos inventados (no del corpus) a través del endpoint real, hecha antes de la puerta: un aviso de "verifique su cuenta" sale `PHISHING` (margen phishing 0,84) y un mensaje normal de reunión en español salía `SPAM` (margen spam 0,49); con la puerta, ese mensaje en español pasa a `NO_APLICABLE_IDIOMA` y ya no puede ser `SPAM` (el resultado concreto no se repitió con el servicio real).

**Latencia y memoria** (equipo de desarrollo Intel64 Family 6 Model 165, Python 3.12.10, un hilo): 388 mensajes de validación (muestra fija, semilla 42) con `clasificar()` completo, tras calentamiento: **mediana 0,98 ms, p95 2,02 ms, máximo 6,30 ms** (medido antes de la puerta; repetido con ella: mediana 1,08 ms, p95 2,46 ms, máximo 7,24 ms) (sin HTTP ni cola). Archivos: modelo phishing 204 237 bytes, modelo spam 18 395 341 bytes. Memoria al cargar medida con `tracemalloc` (aproximación): 0,88 MB y 67,8 MB respectivamente. No se midió el RSS del proceso del servicio.

## 6. Falsos positivos y falsos negativos (qué cuesta cada error)
- **Legítimo bloqueado (falso positivo).** Se acerca al peor caso para una MYPE: pierde un correo legítimo. En el test de SpaPhish, 1 legítimo de 97 sale `PHISHING` (0,014 de las decisiones PHISHING); con la puerta de idioma ninguno sale `SPAM` (sin ella eran 94 de 97). En MeAJOR (inglés), 1 251 de 18 266 deseados (6,8 %) salen `SPAM`. El motor (spec §6) no bloquea ni retiene solo por esta señal: exige que Nexo coincida, y `SPAM` es `RETENER_NO_LIBERABLE`, no borrado; aun así el mensaje no se entrega.
- **Phishing no detectado (falso negativo).** Es el error más costoso para la seguridad. En test, 25 de 89 phishing quedan en abstención del modelo de phishing y 1 se declara "legítimo seguro"; en la cascada con puerta, 23 terminan en abstención, 2 en `SPAM` y 1 en `LEGITIMO` (sin puerta, 24 pasaban por `SPAM`: eran phishing en español etiquetado como no deseado por un modelo que no entiende español, no una detección fiable). Recall de la decisión PHISHING: 0,708 (el modelo sin abstención llegaba a 0,865: fijar precisión ≥ 0,98 baja la cobertura).
- **Abstención** no es un error pero tampoco una respuesta: en el test de SpaPhish el modelo de phishing se abstiene en el 28 %; el motor deja esos casos `INCIERTA`, sin veredicto.
- Elegir el umbral por precisión protege contra el falso positivo a costa del recall; para endurecer contra el falso negativo habría que bajar θ y aceptar más falsos positivos. La decisión de ese equilibrio es de negocio, no del modelo.

## 7. Limitaciones
- **Etiquetas de la fuente, no humanas.** "Phishing" y "no deseado" son las etiquetas de los autores (MeAJOR agrega spam, fraude y phishing sin distinguirlos). Ninguna etiqueta fue revisada por IncideSec.
- **Sin correo boliviano.** Ningún corpus contiene correo de MYPES bolivianas ni de su jerga, bancos o proveedores.
- **División de idioma ES/EN y puerta de idioma (D-CORREO-IA-02).** Phishing = español; spam = inglés. El modelo de spam clasificaba casi todo el español como no deseado. Con la puerta, la etapa SPAM solo se aplica a texto detectado como inglés. **Consecuencia explícita: el spam en español NO es detectado por la IA 1** (la cascada). Solo Nexo (IA 2) y las reglas técnicas `ISC_*` pueden señalarlo; como el motor exige que las dos IA coincidan, si Nexo dice SPAM y la cascada se abstiene o dice LEGITIMO hay desacuerdo y el mensaje queda `INCIERTA`, sin entregar. Una detección propia de spam en español requeriría un corpus y modelo de spam en español (no existe en este repositorio).
- **Detector de idioma de juguete.** Razón de palabras vacías ES/EN (`shortcut:`): falla con textos cortos, mezclados o en otros idiomas; esos casos (`indeterminado`) se tratan como no ingleses. Su exactitud no se midió contra etiquetas de idioma. En el test de MeAJOR, 2 312 correos (5,7 %) no se detectaron como inglés y en ellos `LEGITIMO` depende solo del modelo de phishing (fuera de distribución).
- **Sin clase malware.** La cascada no detecta malware; los indicios (`ISC_ADJUNTO_EJECUTABLE`, `ISC_ADJUNTO_MACROS`, `ISC_DOBLE_EXTENSION`) vienen de reglas técnicas y se aplican antes (spec §6, regla 1).
- **Test mirado por segunda vez.** Los números de test no son un test sellado nuevo. Se informan para comprobar que el criterio sostiene fuera de validación; no se eligió ni se cambió nada con ellos. Una evaluación válida exigiría un conjunto nuevo, no usado, preferiblemente con correo real etiquetado por personas.
- **Validación pequeña para phishing:** 188 correos (90 phishing); una decisión más o menos cambia mucho la precisión. Los umbrales de phishing salen de 63 decisiones.
- **Umbrales elegidos en una sola época** (spam): no transfieren a otro año (§5).
- **Margen ≠ probabilidad.** No hay calibración probabilística; no se muestran porcentajes.
- **Modelos BORRADOR.** El motor (regla 3) hace `INCIERTA` con `MODELO_NO_VALIDADO` salvo que un perfil de laboratorio lo permita explícitamente.
- Las URLs de la petición no influyen en el resultado (§4). El idioma, la longitud y el formato de los correos de producción pueden diferir de los corpus.

## 8. Servicio (`POST /v1/clasificar-correo`)
- Variables de entorno: `INCIDESEC_IA_MODELO_PHISHING_DIR` y `INCIDESEC_IA_MODELO_SPAM_DIR` (directorios `…\corrida_1\modelo`) e `INCIDESEC_IA_UMBRALES_CORREO` (ruta a `umbrales_correo.json`). Las tres son necesarias; misma protección que el resto de rutas (127.0.0.1, `X-Incidesec-Ia-Token`).
- Petición: `{"asunto": str ≤ 998, "texto": str ≤ 20 000, "urls": [str ≤ 2 048] ≤ 50}`; campos extra, límites superados o asunto y texto ambos vacíos → `422 SOLICITUD_INVALIDA`.
- Respuesta: `categoria` (`LEGITIMO | SPAM | PHISHING | null`), `abstencion`, `margenes {phishing, spam}`, `umbrales {phishing, spam, legitimo_phishing, legitimo_spam}`, `modelos [{version_modelo, sha256_modelo, estado, version_taxonomia}]` (el estado sale del manifiesto: `BORRADOR`), `version_cascada`, más dos campos **aditivos** (D-CORREO-IA-02): `idioma` (`es | en | indeterminado`) y `etapa_spam` (`APLICADA | NO_APLICABLE_IDIOMA`). El resto del contrato §5.4 no cambia; `version_cascada` sigue siendo `correo-cascada-v1`.
- Sin modelos, con modelos alterados, umbrales de otros modelos o modelo de ensayo no permitido: `503 MODELO_NO_DISPONIBLE` (el resto del servicio sigue). No registra textos. `/v1/estado` y los demás endpoints no cambian.

## 9. Cómo reproducirlo (PowerShell, desde `ia/`)
```powershell
$py = "$env:LOCALAPPDATA\IncideSec\venv-ia\Scripts\python.exe"
$e  = "$env:LOCALAPPDATA\IncideSec\datos-ia\experimentos"
& $py -m pytest -q                                   # 142 passed (37 son de test_correo.py, modelos sintéticos)
& $py -m incidesec_ia.correo calibrar --spaphish "$e\spaphish" --meajor "$e\meajor" --salida "$e\correo_cascada_v1"
# genera umbrales_correo.json, informe_calibracion.json e informe_calibracion.md (la salida debe estar fuera del repositorio)
$env:INCIDESEC_IA_TOKEN = "<secreto de sesión>"
$env:INCIDESEC_IA_MODELO_PHISHING_DIR = "$e\spaphish\corrida_1\modelo"
$env:INCIDESEC_IA_MODELO_SPAM_DIR     = "$e\meajor\corrida_1\modelo"
$env:INCIDESEC_IA_UMBRALES_CORREO     = "$e\correo_cascada_v1\umbrales_correo.json"
& $py -m uvicorn servicio.app:app --host 127.0.0.1 --port 8090
```
La calibración tarda ~30 s. Aborta si el SHA-256 de un dataset no coincide con el del manifiesto de su modelo, si el modelo fue alterado o si la salida está dentro del repositorio. Latencia y memoria dependen del equipo.

## 10. Cómo explicarlo en voz alta (1 minuto)
"El clasificador de correo son dos modelos binarios en cascada. Primero uno de phishing, entrenado con correos en español: si está suficientemente seguro, decide PHISHING. Si no, otro de spam, entrenado sobre todo con correo en inglés: si está seguro, decide SPAM. Solo si los dos están claramente del lado legítimo decide LEGITIMO; en cualquier otro caso se abstiene y lo decide una persona. Como el de spam no entiende español, una puerta de idioma lo apaga cuando el texto no es inglés: en español decide solo el modelo de phishing, y el spam en español no lo detecta esta IA, solo Nexo y las reglas técnicas. Usé dos modelos y no uno mezclado porque los corpus son de idiomas distintos y un modelo único aprendería el idioma en vez del ataque. Los umbrales se eligieron solo con la validación, pidiendo 98 % de precisión. En phishing se sostuvo en test: 98 % de precisión con 71 % de recall. En spam no: bajó a 94 % porque el test es de otro año. Los márgenes no son probabilidades, las etiquetas son de las fuentes y no de personas, los modelos son borrador, y por eso esta señal solo cuenta si Nexo coincide, nunca decide sola."

## 11. Preguntas difíciles de defensa
1. **¿Por qué no entrenaron un único modelo multiclase con todo?** Porque phishing y spam vienen de corpus distintos en idioma y época; un modelo único puede separar las clases por "es español" o "es inglés" y las métricas se verían bien sin que detecte nada. La cascada lo evita entre clases; no lo elimina dentro de cada modelo, y no lo hemos analizado por rasgos (pendiente).
2. **Si el test ya estaba abierto, ¿qué valor tienen esas cifras?** Ninguno como prueba final. Los umbrales se fijaron solo con validación y el test se usó para comprobar sin ajustar nada; por eso lo llamamos segunda mirada. Para afirmar un desempeño haría falta un conjunto nuevo y, idealmente, correo real etiquetado por personas.
3. **¿Cuántos correos legítimos bloquearía?** No es medible con la cascada completa: ningún corpus tiene las tres clases. Lo medido en el test de SpaPhish: la decisión PHISHING erra a 1,6 % (1 legítimo de 64) y, con la puerta de idioma, 0 de 97 legítimos salen `SPAM` (sin puerta eran 94). En inglés (MeAJOR), 6,8 % de los deseados salen `SPAM`. La tasa conjunta sobre correo real no se mide. Además el motor exige C = L, así que ningún bloqueo depende solo de esta IA.
4. **¿El margen es la probabilidad de que sea phishing?** No. Es la distancia al hiperplano de un SVM lineal; no está calibrado. Se usa solo para comparar con umbrales elegidos en validación y no se muestra como porcentaje.
5. **¿Por qué el umbral de spam funciona en validación y falla en test?** Validación comparte época y fuentes con train (TREC 5 y 6); el test es TREC 7, otro año. El umbral en validación quedó casi en la frontera (0,0007), sin margen de seguridad frente al cambio de distribución. Habría que calibrar con datos más recientes o más variados, o exigir un umbral mayor aceptando menos cobertura.
