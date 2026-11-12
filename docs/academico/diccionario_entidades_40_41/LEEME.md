# Diccionario de datos: entidades 40 y 41 (definitivo)

## Archivos
| Archivo | Contenido |
|---|---|
| `IncideSec_Diccionario_Entidades_40_41.docx` | 3.5.1.1.40 `credenciales_fuente` (Tabla 83) y 3.5.1.1.41 `agentes_wazuh` (Tabla 84). Cada entidad incluye descripción, relaciones principales, tabla «Atributo / Tipo de dato / Descripción y uso», referencias FK declaradas y restricciones y triggers |
| `IncideSec_Diccionario_Entidades_40_41.xlsx` | Una hoja por entidad, con el mismo contenido |
| `IncideSec_Diccionario_Entidades_40_41.zip` | Los dos archivos anteriores |
| `contenido.json` | Fuente única del texto. Los nombres, tipos y FK son los de V4/V5 y del catálogo real de `Incidesec_test`, leído el 2026-11-11 en solo lectura |
| `generar.py` | Regenera los tres archivos: `python -I generar.py <carpeta_salida> "<ruta>\Documento Taller II.docx"` (lee el documento académico sin modificarlo) |

## Verificación (2026-11-11)
- **Contenido:**
  - 12 atributos en `credenciales_fuente` y 19 en `agentes_wazuh` (aserción del generador y conteo en Excel);
  - mismo orden y tipos que `pg_attribute` en `Incidesec_test`;
  - 4 y 6 FK, idénticas a `pg_constraint`.
- **Apertura en Microsoft Word (COM, solo lectura):**
  - 2 tablas de 13 y 20 filas (encabezado más atributos), 3 columnas, Arial 12 y bordes;
  - títulos `Título 5` numerados 3.5.1.1.40 y 3.5.1.1.41;
  - leyendas `Descripción` con los campos `SEQ` en 83 y 84 tras actualizar los campos;
  - exportación a PDF de 7 páginas revisada visualmente.
- **Apertura en Microsoft Excel:** 2 hojas; A1 = «Tabla 83 credenciales_fuente» / «Tabla 84 agentes_wazuh»; exportación a PDF revisada.

## Formato (igual que la Entidad 39 / Tabla 82 del documento académico)
- **Título:** estilo `Título 5` del documento.
- **Párrafos:** Arial 12, interlineado 1,5, sangría izquierda de 1,78 cm y texto justificado.
- **Leyenda:** estilo `Descripción`, «Tabla» y su número en negrita, centrada.
- **Tabla:** centrada, de ancho fijo (3,70 / 3,54 / 5,00 cm), bordes simples negros y fila de encabezado repetida en negrita.
- **Nota de FK:** Arial 9, centrada.

## Cómo incorporarlo al documento académico
1. Abra el `.docx` y copie desde «Entidad 40» hasta el final.
2. Péguelo en `Documento Taller II.docx` justo después de la nota de FK de la Tabla 82 y antes de «3.5.1.2».
3. Use «Mantener solo texto con formato de destino» o «Usar estilos de destino». Los estilos se llaman igual que en el documento.
4. Seleccione todo (Ctrl+E) y pulse F9 para actualizar los campos y el índice de tablas.
5. La primera leyenda tiene el modificador `\r 83`, que fija el número tras la Tabla 82. Si más adelante inserta tablas antes de esta, elimine ese modificador: clic derecho → Editar campo.

La redacción describe el modelo integrado y versionado. No menciona «bases V1 y V2» separadas.
