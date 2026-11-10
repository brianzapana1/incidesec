# Taxonomia de etiquetas — PROPUESTA (no aprobada)

Estado: **propuesta para decision del estudiante/tutor**. No es el catalogo del sistema.

## Contraste con el catalogo real
- `categorias_incidente` (V1): columnas `id, organizacion_id, codigo (<=60), nombre (<=120), deleted_at`; unica por (organizacion, lower(codigo)) vigente. **Es un catalogo por organizacion.**
- `V1`, `V2` y `V3` **no insertan filas** en `categorias_incidente` (busqueda de INSERT sin resultados). No se consulto ninguna BD. Por tanto no existe un catalogo global verificable en el repositorio y cualquier lista aqui es una propuesta. Si `Incidesec_test` o una organizacion tienen categorias cargadas por el bootstrap o a mano, hay que revisarlas antes de fijar la taxonomia: POR VERIFICAR.
- Consecuencia: la etiqueta del modelo es una cadena propia; su correspondencia con `categorias_incidente.codigo` debe resolverla Spring por organizacion (tabla de mapeo o convencion de codigos). El esquema actual no tiene esa tabla: decision pendiente (no se inventa).

## Etiquetas propuestas (`ia/incidesec_ia/esquema.py: ETIQUETAS_PROPUESTAS`)
| Etiqueta | Fuente tipica | Criterio de etiquetado (resumen) |
|---|---|---|
| PHISHING | CORREO | Mensaje que suplanta una identidad u organizacion para obtener credenciales, pagos o datos (enlaces o adjuntos enganosos). |
| MALWARE | WAZUH (Defender) / CORREO | Deteccion o ejecucion de codigo malicioso: troyano, ransomware, macro maliciosa, spyware. |
| ACCESO_NO_AUTORIZADO | WAZUH | Intentos o exitos de acceso indebido: fuerza bruta, login anomalo, escalada de privilegios, acceso a recurso sin permiso. |
| VULNERABILIDAD_CONFIGURACION | WAZUH | Hallazgo de configuracion insegura o software vulnerable sin evidencia de explotacion. |
| USO_INDEBIDO_DE_DATOS | CORREO / WAZUH | Exfiltracion o envio indebido de informacion por una persona o proceso legitimo. |
| EVENTO_BENIGNO | ambas | Evento revisado y sin riesgo (falso positivo documentado). |
| DESCONOCIDA | ambas | **Abstencion**: informacion insuficiente o ambigua; ademas es lo que el modelo devuelve cuando el margen < umbral. |

Las categorias reflejan el alcance del proyecto (correo recibido via Postfix/Rspamd y alertas Wazuh/Defender; "no es antispam ni antivirus propio"). El spam puro queda fuera de alcance salvo que el tutor lo incluya.

## Reglas de etiquetado
1. Una etiqueta por ejemplo, la mas especifica que la evidencia del texto sustente. Si dos son igual de plausibles, `DESCONOCIDA`.
2. Etiquetar solo con el contenido del ejemplo, no con lo que paso despues.
3. Dos personas etiquetan una muestra; registrar acuerdo (kappa de Cohen) y resolver discrepancias antes de congelar el dataset. Sin esa doble etiqueta no hay validez de etiquetas: se declara como limitacion.
4. `DESCONOCIDA` debe estar presente en train/val/test para evaluar la abstencion; no se usa como "otras".
5. Cualquier cambio de taxonomia crea una nueva `version_dataset`.
