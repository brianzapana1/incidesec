# Taxonomía técnica recomendada (v2) — PARA DECISIÓN ACADÉMICA

Estado (2026-11-10): **DISEÑADO, no aprobado.** Sustituye en la discusión a la lista plana de `TAXONOMIA_PROPUESTA.md` (que se conserva como v1). No existe ninguna etiqueta humana, ningún modelo entrenado ni métrica. El entrenamiento definitivo queda bloqueado hasta que el estudiante/tutor aprueben esta taxonomía y las etiquetas (ver `PROTOCOLO_DESACUERDOS.md`).

## 1. Por qué cambiar la v1

La v1 usa `DESCONOCIDA` para tres cosas distintas: (a) el texto no alcanza para decidir, (b) el evento no pertenece al alcance de IncideSec y (c) el modelo no está seguro. Mezclarlas impide medir cada fenómeno y contamina el cálculo de abstención. La v2 las separa en **dos ejes**.

## 2. Dos ejes (no una lista plana)

**Eje A — Tipo de incidente (lo que el modelo clasifica).** Cinco categorías de dominio más una de no-incidente, derivadas del alcance del proyecto (correo vía Postfix/Rspamd y alertas Wazuh/Defender) y de las acciones observadas en el piloto VCDB; ninguna se inventó a partir de datos inexistentes:

| Código | Definición operativa (criterio de etiquetado) | Fuente típica |
|---|---|---|
| `PHISHING` | Mensaje engañoso (correo, enlace, adjunto) que suplanta una identidad para obtener credenciales, pagos o datos. | correo |
| `MALWARE` | Detección o ejecución de código malicioso (ransomware, troyano, spyware, macro). | Wazuh / correo |
| `ACCESO_NO_AUTORIZADO` | Acceso o intento de acceso indebido (fuerza bruta, credenciales robadas, escalada, acceso sin permiso). | Wazuh |
| `USO_INDEBIDO_DE_DATOS` | Persona o proceso **legítimo** envía, publica o usa datos indebidamente (error o intención). | correo / Wazuh |
| `VULNERABILIDAD_CONFIGURACION` | Debilidad o configuración insegura **sin** evidencia de explotación. | Wazuh |
| `EVENTO_BENIGNO` | Revisado y sin riesgo (falso positivo documentado). | ambas |

**Eje B — Estado de la decisión (lo que describe el caso, no el tipo de incidente).** Valores mutuamente excluyentes y **no son categorías de `categorias_incidente`**:

| Valor | Quién lo asigna | Significado | Cómo se mide |
|---|---|---|---|
| `CATEGORIA_CONOCIDA` | humano/modelo | El texto sustenta una categoría del eje A. | Precisión/recall/F1 por clase. |
| `EVIDENCIA_INSUFICIENTE` | humano | El texto es ambiguo, está cortado o empata entre categorías; **otra persona con más datos podría decidir**. | Proporción por corpus; sirve para evaluar la abstención del modelo. |
| `FUERA_DE_ALCANCE` | humano | Es un incidente real pero ajeno al sistema (robo físico, incendio, desastre natural). | Se cuenta aparte; **no** entra a train del clasificador. |
| `ABSTENCION` | **solo el modelo** | El margen top1-top2 < umbral: el sistema no propone categoría. | Cobertura y riesgo por umbral (`evaluar.py`). Una abstención no es un error de etiqueta. |

Reglas: los humanos etiquetan con `eje A` + `eje B` (si `CATEGORIA_CONOCIDA` va el código; en los otros dos valores el código queda vacío). La abstención **nunca** se etiqueta a mano; el modelo la produce y se compara con `EVIDENCIA_INSUFICIENTE` para ver si se abstiene cuando corresponde. `DESCONOCIDA` deja de usarse como etiqueta de entrenamiento (queda solo para leer datos de la v1).

Hasta que se apruebe, la hoja de anotación (`FICHA_ANOTACION.md`) ya admite los dos ejes y es compatible con la plantilla CSV actual (`etiqueta` = código del eje A; `estado` y `comentario` nuevos).

## 3. Correspondencia con `categorias_incidente` (por organización)

Hechos del esquema real (V1): `categorias_incidente(id, organizacion_id, codigo ≤60, nombre ≤120, deleted_at)`, única por (organización, lower(codigo)) vigente; **V1–V3 no insertan filas**. Por tanto **no existe un catálogo global**: el modelo produce un **código canónico** y Spring Boot debe resolverlo por organización.

Propuesta (no implementada, decisión pendiente):
1. Convención: cada organización crea categorías cuyo `codigo` coincida con el código canónico (`PHISHING`, `MALWARE`, …); el bootstrap/administración las siembra con una acción explícita y auditada (no una migración oculta).
2. Spring consulta `categorias_incidente` de **la organización de la sesión** (`WHERE organizacion_id = :org AND lower(codigo)=lower(:canonico) AND deleted_at IS NULL`); si no existe → la sugerencia se devuelve **sin categoría aplicable** (nunca crea una ni usa la de otra organización).
3. Alternativa si se necesitan nombres propios por organización: tabla de mapeo `(organizacion_id, codigo_canonico, categoria_id)`. Requiere DDL → propuesta aparte, **no aplicar** sin autorización.
4. El eje B no se persiste como categoría. `ABSTENCION` y `EVIDENCIA_INSUFICIENTE` se muestran como "sin sugerencia"; la discrepancia con la persistencia de abstención en BD sigue registrada en `ESTADO_IA.md`.

## 4. Ejemplos de capacitación (AJENOS al piloto evaluado)

Son **ilustrativos, inventados por el autor del documento** para calibrar a los evaluadores; no provienen del piloto VCDB ni de datos reales y no deben usarse para entrenar ni evaluar. Los evaluadores etiquetan primero estos y luego comparan en conjunto (calibración).

| # | Texto ilustrativo | Eje A | Eje B | Justificación |
|---|---|---|---|---|
| C1 | "Recibimos un correo que decía ser del banco pidiendo confirmar la clave en un enlace; una persona de contabilidad ingresó sus datos." | `PHISHING` | `CATEGORIA_CONOCIDA` | Suplantación + captura de credenciales explícitas. |
| C2 | "El antivirus bloqueó un archivo adjunto que intentó cifrar documentos de la carpeta compartida." | `MALWARE` | `CATEGORIA_CONOCIDA` | Código malicioso con efecto (cifrado). |
| C3 | "El sistema registró 300 intentos fallidos de inicio de sesión al servidor desde una misma dirección en 5 minutos." | `ACCESO_NO_AUTORIZADO` | `CATEGORIA_CONOCIDA` | Intentos de acceso indebido (fuerza bruta). |
| C4 | "Una empleada envió por error la planilla de sueldos a toda la lista de clientes." | `USO_INDEBIDO_DE_DATOS` | `CATEGORIA_CONOCIDA` | Persona legítima, divulgación indebida. |
| C5 | "El escaneo mostró que el servicio de archivos usa una versión con falla conocida; no hay señales de que se haya explotado." | `VULNERABILIDAD_CONFIGURACION` | `CATEGORIA_CONOCIDA` | Debilidad sin explotación. |
| C6 | "La alerta de 'archivo sospechoso' correspondía al instalador legítimo de contabilidad, verificado con el proveedor." | `EVENTO_BENIGNO` | `CATEGORIA_CONOCIDA` | Falso positivo documentado. |
| C7 | "Se filtraron datos de clientes." (sin más) | — | `EVIDENCIA_INSUFICIENTE` | No dice cómo; no sustenta una categoría. |
| C8 | "Un incendio en la bodega destruyó los servidores y los papeles." | — | `FUERA_DE_ALCANCE` | Incidente físico ajeno al sistema. |
| C9 | "Llegó un correo con un adjunto de una factura; al abrirlo se instaló un programa que robó contraseñas." | `PHISHING` (comentario: `phishing -> malware`) | `CATEGORIA_CONOCIDA` | Cadena; regla del vector de entrada de `GUIA_ETIQUETADO.md`; la otra etiqueta plausible va en el comentario. |

## 5. Riesgos y límites

- Cinco/seis clases con pocos ejemplos por clase en español pueden no sostener un modelo estable: el corpus decide si alguna clase se fusiona (decisión basada en soporte real, no antes).
- `EVENTO_BENIGNO` casi no existe en VCDB (solo incidentes): su soporte deberá venir de los corpus B y E (`FUENTES_Y_CORPUS.md`; E es el laboratorio, antes llamado «C»).
- Cualquier cambio de taxonomía crea una nueva `version_dataset`.
