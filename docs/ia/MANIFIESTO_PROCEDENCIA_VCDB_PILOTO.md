# Manifiesto de procedencia del piloto VCDB

Secciones 3.8 (construccion y dataset) y 3.6 (experimentos). Version legible del manifiesto maquina `ia/datos/vcdb_piloto/manifiesto_vcdb_piloto.json` (este si se versiona; contiene hashes y conteos, no textos).

> **Alcance honesto.** Es un **piloto de procedimiento** con datos PUBLICOS **internacionales**, mayoritariamente de EE. UU. No representa a las MYPES/PYMES bolivianas, no esta en espanol y su tarea (clasificar el incidente descrito en una noticia/reporte) **no es** la de IncideSec (clasificar alertas Wazuh y correos recibidos) ni equivale al antispam de Rspamd. Sin etiquetas humanas aprobadas **no se entrena ni se reportan metricas**.

## Fuente y version
| Campo | Valor |
|---|---|
| Fuente | VERIS Community Database (VCDB), repositorio `vz-risk/VCDB` |
| URL | `https://github.com/vz-risk/VCDB.git` |
| Commit fijado (HEAD de `master` al descargar) | `f6f98c00f66ab35f5b49977a5852ce94a5bb31d1` (fecha del commit 2026-09-30T12:43:20-04:00; sin tag en ese commit) |
| Metodo | `git clone --depth 1` |
| Fecha/hora de obtencion (UTC) | 2026-11-10T07:06:33Z (hora de creacion del clon) |
| Ubicacion de los datos crudos | `%LOCALAPPDATA%\IncideSec\datos-ia\vcdb\repo` (fuera del repo y fuera de OneDrive) + `obtencion.json` |
| Licencia | **CC BY-SA 4.0**, verificada en `LICENSE.txt` del repositorio (SHA-256 `5f29667fd9a73473e00b36d4d3db3560adc4f3434ab5d1be390d105d37c37d3d`; el titulo del texto es "Creative Commons Attribution-ShareAlike 4.0 International Public License") |
| Estructura usada | `data/json/validated/*.json` (10 596 JSON, esquema VERIS 1.x; `README` de `data/json` explica que `validated` pasa las validaciones de VCDB). No se usaron `submitted/` ni `overridden/`. |
| Campos leidos | `incident_id`, `summary`, `action`, `plus.analyst_notes`, `timeline.incident.year`, `victim.{victim_id,country,industry}`, `security_incident`, `schema_version` |

Advertencia de muestreo del propio proyecto VCDB: la mayoria de los casos se eligen al azar, pero se **seleccionan a proposito incidentes de salud (`phidbr`) y prioritarios**; ademas de ello, 10 casos `validated` estan codificados con apoyo de IA ("Encoded by AI" en `plus.analyst_notes`), que aqui se excluyen.

## Criterios de inclusion/exclusion (en `vcdb_piloto.py`, orden fijo)
1. `summary` presente y no vacio. 2. Longitud entre 200 y 2500 caracteres. 3. Sin "Encoded by AI". 4. Ingles verificable por **heuristica** (>= 97 % de letras ASCII y >= 25 % de tokens son palabras funcionales del ingles; no es deteccion de idioma verificada por persona). 5. Sin datos personales evidentes (regex: correo, telefono, SSN, secuencias de 13-19 digitos, IPv4, persona con titulo `Dr/Mr/Mrs/Ms/Miss + Nombre`, caracter de sustitucion U+FFFD). 6. Sin duplicado exacto (texto normalizado NFKC + casefold + espacios, `limpieza.normalizar`). 7. Muestreo estratificado **round-robin** entre estratos de accion VERIS (Hacking, Malware, Social, Misuse, Error, Physical, Environmental, Unknown y "Multiple" si hay varias acciones) con barajado por **semilla 42**, hasta 200. El estrato se usa solo para cobertura; **no es etiqueta**.

Resultado del filtrado (sobre 10 596 JSON): `longitud_fuera_de_rango` 6 000; `sin_summary` 520; `no_ingles_verificable` 274; `pii_evidente` 173; `duplicado_exacto` 71; `codificado_por_ia` 10; candidatos 3 548 -> piloto **200**.

## El piloto
| Archivo (en `ia/datos/vcdb_piloto/`, NO versionados) | SHA-256 |
|---|---|
| `vcdb_piloto.jsonl` | `f038afa23e294d857415af1cbed23f27c865ab4f76c4891e0331c61efe35cce9` |
| `vcdb_piloto.csv` | `f54e57719b665dcba192bee79a04fa907549351423357d545578d87fda1ed848` |
| `veris_referencia.csv` | `2c0771db12dd342510b75192c7d6ede3929745f3680376338062bfbb8af48ad1` |

- Columnas del esquema (`esquema.py`): `id_ejemplo` (`VCDB-<nombre del archivo>`), `texto` (resumen **original en ingles, sin traducir**, `texto_traducido=NO`), `etiqueta` (**vacia**), `fuente=REPORTE_PUBLICO`, `tipo_ejemplo=PUBLICO`, `procedencia`, `grupo_escenario`. Extras: `incident_id`, `url_origen` (URL al archivo en el commit fijado), `commit`, `fecha_obtencion_utc`, `sha256_json` (de cada archivo fuente usado), `archivo_json`, `idioma`.
- Los `sha256_json` de los 200 archivos fuente estan en el manifiesto JSON.
- `incident_id` se repite en algunos archivos distintos de VCDB (1 repeticion en el piloto), por eso `id_ejemplo` usa el nombre de archivo.
- Reproducibilidad: el mismo clon + semilla 42 produjeron el mismo SHA-256 en dos corridas (comprobado). Comando: `python -m incidesec_ia.vcdb_piloto construir --repo <clon> --obtencion <obtencion.json> --salida ia/datos/vcdb_piloto`.
- Composicion: estratos 24-25 casos cada uno (Environmental solo 5: se agoto); 24 `Multiple`. Anios 2004-2025 con pico 2013 (44), 2012 (23) y 2014 (23). Pais de la victima: US 143 de 200. Sector NAICS: 92 (administracion publica) 59, 62 (salud) 41, 61 (educacion) 19, 51 17, 52 15, 54 13.

## Casos vinculados y duplicados (grupos de escenario)
`grupo_escenario` declarado = misma victima normalizada (`V:<victima>`) o el propio `incident_id`; `limpieza.agrupar_relacionados` (Jaccard de tokens >= 0.6, union-find) une ademas los casos muy parecidos. Resultado: 177 grupos efectivos; **3 con mas de un caso**: 22 casos de *United States Department of Veterans Affairs* (plantilla de reporte repetida), 2 de *Wells Fargo & Company* y 2 (Jeju Bank / YTN, mismo incidente por similitud de texto). Duplicados exactos ya se excluyeron (71). Casi-duplicados no se eliminan: se agrupan para que no crucen particiones.

## Particion sin fuga (PROVISIONAL)
`particionar` asigna **grupos completos** a train/val/test (70/15/15, semilla 42) con `particion.dividir`. Como aun no hay etiquetas, estratifica por el estrato VERIS (proxy). Resultado: train 139 / val 33 / test 28; `verificar_fuga`: 0 grupos en varias particiones, 0 textos duplicados entre particiones (archivo `particiones_provisionales.json`). **Debe rehacerse con las etiquetas humanas aprobadas** y comprobar `clases_ausentes`; con ~28 casos de test algunas clases tendran soporte minimo.

## Sesgos y limites
- **Geografico/cultural**: 72 % US; leyes (HIPAA, notificacion de brechas) condicionan que se reporte. **Idioma**: solo ingles; IncideSec opera en espanol (jerga, mezcla ES/EN). **Sectorial**: salud y administracion publica sobrerrepresentadas (muestreo de VCDB y por que hay obligacion legal de notificar). **Temporal**: 2012-2014 dominan; amenazas actuales (ransomware doble extorsion, MFA fatigue) casi ausentes. **Supervivencia**: solo incidentes que se hicieron publicos o fueron notificados.
- **Estilo**: resumenes de prensa/analista, no correos reales ni alertas Wazuh. Un clasificador entrenado aqui no se puede declarar util para IncideSec.
- **Muestreo estratificado**: el piloto no conserva la distribucion de VCDB; no inferir frecuencias de incidentes.
- **Etiqueta VERIS != etiqueta IncideSec** (ver `COMPARACION_VERIS_INCIDESEC.md`). `EVENTO_BENIGNO` no existe en VCDB.
- **Clasificar incidentes != antispam**: Rspamd filtra spam; IncideSec clasifica incidentes de seguridad de una organizacion. No usar este piloto para medir spam.

## Privacidad y anonimizacion
Datos ya publicos, pero se aplica minimizacion: filtros de la seccion anterior (correo, telefono, SSN, digitos largos, IP, persona con titulo). **Riesgos residuales** que la regex no detecta: nombres de personas sin titulo, nombres de organizaciones victima (publicos), direcciones. Antes de compartir fuera del equipo, una persona debe revisar muestralmente. No se agregan datos de ninguna organizacion real ni de Bolivia. Los datos crudos y el piloto permanecen fuera de git.

## Obligaciones de la licencia CC BY-SA 4.0 y decision de versionado
- **Atribucion**: citar *VERIS Community Database (VCDB), Verizon / vz-risk, https://github.com/vz-risk/VCDB, commit f6f98c0, CC BY-SA 4.0*, enlazar la licencia e **indicar los cambios** (filtrado, muestreo, seleccion de columnas; texto sin modificar).
- **Compartir igual**: el piloto (seleccion/derivado) que se distribuya debe quedar bajo CC BY-SA 4.0 o compatible. Es un material adaptado; al publicarlo hay que conservar esa licencia.
- **Decision (por defecto, reversible por el estudiante)**: **NO versionar** el piloto ni los datos crudos (`ia/.gitignore`). Se versionan solo scripts, documentos y `manifiesto_vcdb_piloto.json`, que no contiene texto de VCDB y permite reconstruir el piloto identico. Asi el repositorio de IncideSec no hereda la obligacion de compartir igual por accidente.
- **POR VERIFICAR (consulta legal/tutor, no resuelto aqui)**: si un modelo entrenado con estos datos es "material adaptado" sujeto a Compartir igual; y que los `summary` provienen de articulos de terceros, cuyos derechos pueden no cubrirse con la licencia de VCDB. Mientras tanto no se publican textos ni modelos derivados.

## Pendiente (acciones del estudiante)
Etiquetado independiente por dos evaluadores (`GUIA_ETIQUETADO.md`), calculo de kappa y resolucion (`PROTOCOLO_DESACUERDOS.md`), decision sobre clase `FUERA_DE_ALCANCE`, repeticion de la particion con etiquetas aprobadas.
