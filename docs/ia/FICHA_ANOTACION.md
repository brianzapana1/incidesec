# Ficha de anotación (lista para usar)

Cada evaluador completa **una fila por caso** en su propio archivo `ia/datos/anotaciones_<evaluador>.csv` (ignorado por Git). Etiquetan **sin ver** al otro evaluador ni `veris_referencia.csv`. Antes de empezar, ambos etiquetan por separado los casos C1–C9 de `TAXONOMIA_RECOMENDADA_V2.md` y comparan (calibración); se anota la fecha y los ajustes de criterio.

## Columnas

| Columna | Valores | Regla |
|---|---|---|
| `id` | id del caso del piloto | Tal cual aparece en `vcdb_piloto.csv`. |
| `evaluador` | `A` o `B` | Un código fijo por persona; no se publica el nombre. |
| `etiqueta` | `PHISHING`, `MALWARE`, `ACCESO_NO_AUTORIZADO`, `USO_INDEBIDO_DE_DATOS`, `VULNERABILIDAD_CONFIGURACION`, `EVENTO_BENIGNO` o vacío | Vacío solo si `estado` ≠ `CATEGORIA_CONOCIDA`. |
| `estado` | `CATEGORIA_CONOCIDA`, `EVIDENCIA_INSUFICIENTE`, `FUERA_DE_ALCANCE` | `ABSTENCION` **no** se anota: la produce el modelo. |
| `confianza` | `ALTA`, `MEDIA`, `BAJA` | ALTA = el texto lo dice; MEDIA = se infiere con una frase; BAJA = suposición. |
| `comentario` | una frase | **Obligatorio** si `BAJA`, si hay varias acciones (cadena, p. ej. `phishing -> malware`) o si `estado` ≠ `CATEGORIA_CONOCIDA`; copiar la frase del texto que decide. Texto cortado: `TEXTO_INSUFICIENTE`. |
| `fecha` | `AAAA-MM-DD` | Día de la anotación. |

## Procedimiento resumido

1. Leer solo la columna `texto`. No buscar el incidente en internet. No traducir ni corregir el texto.
2. Una etiqueta por caso: la más específica que el texto sustente (ver `GUIA_ETIQUETADO.md` para el criterio de cadenas).
3. Casos del mismo grupo de escenario se etiquetan **cada uno por su texto**, sin copiar al vecino.
4. Terminadas las dos anotaciones: `python -m incidesec_ia.acuerdo` calcula el acuerdo (kappa de Cohen) y lista los desacuerdos; se resuelven según `PROTOCOLO_DESACUERDOS.md` (reunión de consenso, o tercer evaluador). La etiqueta final y el motivo se registran; **las anotaciones originales no se editan**.
5. Solo con etiquetas finales aprobadas se congela la `version_dataset`.

## Cabecera CSV

```
id,evaluador,etiqueta,estado,confianza,comentario,fecha
```

> La plantilla vigente `ia/datos/plantilla_anotaciones.csv` no tiene la columna `estado`; hasta que el estudiante apruebe la v2, agréguela al copiar la plantilla (cambio no hecho aquí para no alterar código/pruebas sin decisión).
