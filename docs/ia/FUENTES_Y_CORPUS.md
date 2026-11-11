# Fuentes públicas y corpus de IncideSec (procedencia, licencia y límites)

Estado (2026-11-10): **DISEÑADO**. Solo el piloto VCDB existe (200 casos, sin etiquetas). Las demás fuentes **no se descargaron** ni se evaluaron con datos; lo que sigue es una evaluación documental. Las licencias marcadas **POR VERIFICAR** deben confirmarse en la página oficial de la versión exacta antes de usar el dato. Nada de aquí permite afirmar representatividad de MYPES/PYMES bolivianas.

## 1. Comparación de fuentes

| Fuente | Qué es | Idioma | Licencia (lo comprobado) | Encaje con IncideSec | Sesgos / límites |
|---|---|---|---|---|---|
| **VCDB** (VERIS Community Database, `vz-risk/VCDB`, commit `f6f98c00…`) | Incidentes públicos codificados en VERIS con resumen narrativo. | Inglés | **CC BY-SA 4.0** (verificada el 2026-11-10; atribución y compartir igual). Detalle en `MANIFIESTO_PROCEDENCIA_VCDB_PILOTO.md`. | **Corpus A**: narrativas de incidentes para el clasificador por texto (tipos de acción VERIS ↔ categorías, `COMPARACION_VERIS_INCIDESEC.md`). | Solo incidentes **divulgados** (sesgo de reporte hacia sector público y salud de EE. UU.); casi sin eventos benignos; en inglés; el resumen es del recopilador, no un registro técnico. |
| **SpaPhish** (Mendeley Data / TU Delft; 1 395 correos en español, anotaciones técnicas y psicológicas) | Correos de phishing y legítimos anonimizados. | Español | Un artículo de *Data in Brief* la declara **CC BY 4.0**; la ficha de Mendeley/TU Delft consultada no la mostraba: **confirmar en la ficha de la versión usada** (hay varias versiones). | **Corpus B**: único candidato en español para `PHISHING` vs. correo legítimo. | Tamaño pequeño; origen y fechas de los correos limitan la validez (jerga, país); anonimizado (se pierden señales como remitente real); no cubre otras categorías. Un modelo entrenado aquí **no** demuestra detección en correo boliviano. |
| **EuRepoC** (European Repository of Cyber Incidents, *Global Dataset*) | Incidentes cibernéticos con enfoque político/estratégico (atribución, actores estatales, impacto). | Inglés (metadatos estructurados) | Cambió a **CC BY-NC 4.0** el 2025-04-02 según su sitio; versiones anteriores CC BY 4.0. **Verificar por versión.** NC: no usar si el sistema se comercializa. | Contexto para describir incidentes de gran escala; **poco útil** como corpus de entrenamiento (no son narrativas de incidentes de organizaciones pequeñas). | Sesgo hacia incidentes mediáticos/geopolíticos; estructura distinta (campos, no texto libre). |
| **MITRE ATT&CK** | Base de conocimiento de tácticas y técnicas. | Inglés | Términos de uso de MITRE (licencia libre con atribución): **POR VERIFICAR** en `attack.mitre.org/resources/terms-of-use`. | **No es un corpus etiquetado**: sirve como vocabulario para nombrar técnicas y apoyar la guía de etiquetado y las alertas Wazuh (que ya referencian técnicas). | Describe comportamientos de adversarios, no incidentes; no se usa como etiqueta de entrenamiento sin decisión. |
| **Datasets CIC** (Canadian Institute for Cybersecurity, p. ej. CIC-IDS, CIC-Bell-DNS…) | Capturas de **tráfico de red** y flujos etiquetados. | n/a (numérico) | Uso académico con citación; condiciones exactas **POR VERIFICAR** por dataset. | **No aplican** al clasificador de texto; solo serían relevantes si en el futuro se modelan flujos de red. | Datos de laboratorio, otro tipo de señal; no mezclar con texto. |

**No mezclar etiquetas incompatibles:** VCDB usa categorías VERIS (acciones, activos, atributos), SpaPhish usa phishing/legítimo con patrones psicológicos y las demás no son de texto. Ninguna se convierte automáticamente a la taxonomía v2: cada correspondencia candidata se **registra y decide por humanos** (`COMPARACION_VERIS_INCIDESEC.md`). Sin software malicioso: los corpus contienen descripciones de texto; no se descarga ni ejecuta malware.

## 2. Corpus del proyecto

| Corpus | Contenido | Estado | Procedencia / licencia | Uso |
|---|---|---|---|---|
| **A — VCDB narrativas** | 200 casos filtrados de VCDB (`SINTETICO` no; `PUBLICO`). | Existe, **sin etiquetas** (no versionado; SHA-256 en el manifiesto). | CC BY-SA 4.0; compartir un modelo derivado exige decisión con el tutor (POR VERIFICAR). | Etiquetado con dos evaluadores → entrenamiento/validación **cuando** haya etiquetas aprobadas. |
| **B — correos en español** | SpaPhish (público) y, si se obtiene, correos `REAL_AUTORIZADO` de una organización. | **No descargado.** | CC BY 4.0 (confirmar); reales: autorización escrita + anonimización. | `PHISHING` vs. no-phishing; texto en español. |
| **C — señales controladas de IncideSec** | Alertas Wazuh y señales de correo generadas **en laboratorio** (ver §3). | **No existe.** | Propias del proyecto (`SINTETICO`); sin datos reales. | Probar el pipeline sobre el formato real de entrada del sistema y dar soporte a `ACCESO_NO_AUTORIZADO`, `VULNERABILIDAD_CONFIGURACION` y `EVENTO_BENIGNO`. |

## 3. Propuesta de corpus C (laboratorio Wazuh y señales de correo)

Principios: generar en un laboratorio propio (equipo del estudiante), **datos 100 % sintéticos o simulados**, sin credenciales reales, sin muestras de malware (solo cadenas inofensivas tipo EICAR si se necesita disparar un antivirus, y solo en máquina aislada).

1. **Wazuh:** escenarios reproducibles con un agente de prueba — intentos SSH/RDP fallidos repetidos (fuerza bruta), inicio de sesión fuera de horario, creación de usuario administrador, cambio de archivos críticos (FIM), hallazgos SCA/vulnerabilidad sin explotación y un grupo de **eventos benignos** (actualizaciones, tareas programadas). Cada escenario produce varias alertas y recibe un `grupo_escenario`.
2. **Señales de correo:** mensajes de prueba enviados al buzón de laboratorio (Postfix/Rspamd cuando exista; mientras tanto, mensajes redactados) — phishing de credenciales y de facturas (plantillas en español con variantes), correos legítimos de proveedores, spam puro (fuera de alcance, para la marca `FUERA_DE_ALCANCE`).
3. **Registro por ejemplo:** `id_ejemplo, texto (campos relevantes de la señal), fuente (WAZUH|CORREO), tipo_ejemplo=SINTETICO, procedencia (escenario + fecha + versión del script), grupo_escenario`. El guion de generación se versiona; las alertas crudas no (pueden traer IP/hostnames del laboratorio).
4. **Límites a declarar:** autor único (sesgo de redacción), escenarios pocos y repetitivos, sin deriva real; resultados sobre C describen el laboratorio, no una MYPE.

## 4. Privacidad y derechos

- VCDB/SpaPhish: texto público/anonimizado; igualmente se evita publicar el piloto en un repositorio público sin decisión sobre CC BY-SA.
- `REAL_AUTORIZADO`: autorización escrita de la organización, anonimización de personas, dominios, IP y credenciales **antes** de salir de su entorno; registro de quién autorizó y cuándo (columna `procedencia`).
- Ningún texto pasa a un servicio externo para etiquetarse o traducirse.

## 5. Verificación de licencias (2026-11-10, búsqueda web; sigue siendo POR CONFIRMAR en la página de la versión exacta)
| Fuente | Lo que se pudo comprobar | Pendiente |
|---|---|---|
| VCDB | `LICENSE.txt` del clon (CC BY-SA 4.0), SHA-256 coincide con el manifiesto | Decisión sobre compartir derivados (modelo/datos) |
| SpaPhish | [Mendeley Data](https://data.mendeley.com/datasets/hz2d6gz7pc): 1 395 correos, 47 variables, etiqueta binaria (664 legítimos / 731 phishing); el artículo de datos enlaza CC BY 4.0, pero la página consultada **no mostraba el campo de licencia** y las fuentes citan versiones distintas (3, 4 y 5) | Confirmar licencia y número de versión en la ficha antes de descargar |
| MITRE ATT&CK | [Términos de uso](https://attack.mitre.org/resources/legal-and-branding/terms-of-use/): licencia no exclusiva y sin regalías (investigación, desarrollo y uso comercial); exige citar "MITRE ATT&CK®" y prohíbe sugerir respaldo de MITRE | Incluir el aviso de atribución si se usa el vocabulario |
| CIC (p. ej. CIC-IDS2017) | [UNB/CIC](https://www.unb.ca/cic/datasets/ids-2017.html): públicos para investigación y se pide citar el artículo de Ghorbani et al. (ICISSP 2018); el texto completo de la licencia no pudo verificarse | Leer la sección License de cada dataset; no aplican al clasificador de texto |
| EuRepoC | Sin cambios respecto de §1 (CC BY-NC 4.0 desde 2025-04-02 según su sitio) | Verificar por versión |
Nada se descargó en esta verificación.
