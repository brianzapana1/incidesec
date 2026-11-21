---
name: doc-sync-incidesec
description: Sincroniza de forma incremental docs_maestra/ con un cambio REAL de código de IncideSec. Actualiza solo las secciones (método, flujo, dependencia, índice de cobertura) afectadas por el diff; nunca regenera documentos completos. Usar después de modificar código o contratos técnicos (Java, TypeScript, Python, Lua, SQL, configuración), antes de dar la tarea por terminada, o cuando el usuario invoque /doc-sync-incidesec.
argument-hint: "[rango git | ruta | vacío = cambios sin confirmar]"
---

# doc-sync-incidesec: sincronización incremental de `docs_maestra/`

Mantiene la documentación maestra fiel al código **sin reescribirla**. Cada ejecución toca el mínimo de Markdown necesario y explica qué tocó.

## Alcance de escritura (obligatorio)

- **Solo** se escribe en `docs_maestra/**/*.md`.
- Nunca se modifica código, configuración, SQL, migraciones, bases de datos, servicios ni infraestructura.
- Sin commits, sin `push` y sin ejecutar pruebas que escriban en PostgreSQL.
- Nunca se copian secretos (`.env`, claves, tokens o contraseñas) a la documentación.

## Entrada

`$ARGUMENTS` puede ser:
- vacío: cambios sin confirmar, `git diff HEAD` más los archivos sin seguimiento relevantes;
- un rango git (`HEAD~1..HEAD`, `<hash>`);
- una ruta de archivo;
- **evidencia de una operación de infraestructura** pegada por el usuario: comandos y salidas de Ubuntu, de la VM o de systemd (ver «Infraestructura y bitácoras»).

## Destinos por tipo de cambio (desde el 2026-11-19)

| Cambio | Documento que se actualiza (solo la sección afectada) |
|---|---|
| Método, clase o función del backend, el frontend, la IA o el adaptador | `MODULOS/<NN>/ARCHIVOS/*` + `06_INDICE_METODOS_Y_COBERTURA.md` |
| Conexión entre componentes (llamada, endpoint, SQL, mensaje SMTP) | El **único** `MODULOS/<NN>/03_FLUJOS_COMPLETOS.md` del bloque. No se crean Markdown nuevos por cada relación. |
| Diagrama | El diagrama Mermaid del flujo afectado, sin rehacer los demás |
| Contrato (DTO, endpoint, código de error) | El flujo y el archivo del bloque; en el bloque 18, si cambia el contrato que reutilizaría el servidor propio, `ARQUITECTURA/02_SERVIDOR_CORREO_PROPIO_UBUNTU.md` §5 |
| Gateway existente de Azure (`gateway/`) | `MODULOS/14_GATEWAY_SMTP_LINUX/` (inventario, flujos o validación) |
| Servidor SMTP propio (cuando exista código) | `MODULOS/18_SERVIDOR_SMTP_PROPIO/`: crea `06_INDICE_METODOS_Y_COBERTURA.md` y `ARCHIVOS/`; cambia el estado «PROPUESTA» por «IMPLEMENTADO» solo en las piezas con código |
| Operación en la laptop Ubuntu | `MODULOS/15_INFRAESTRUCTURA/LINUX_LAPTOP/`: una entrada en `01_BITACORA_INSTALACION.md`, la ficha del comando en `02`, los servicios en `03` y las pruebas en `04` |

## Procedimiento

1. **Detectar el cambio real** con git en solo lectura: `git status --short`, `git diff --stat <rango>` y `git diff <rango> -- <archivo>`.
   - Ignorar los archivos de `docs_maestra/`: son la salida, no la entrada.
   - Si el diff de un archivo solo cambia espacios, formato, imports reordenados o comentarios sin cambio de comportamiento, **no** se actualiza su explicación. Basta con anotarlo en el informe.

2. **Identificar los elementos tocados.** Por cada hunk, localizar el tipo y el método contenedor: nombre, firma y rango de líneas nuevo. Clasificar:
   - método **modificado**: cambia el cuerpo, la firma, las anotaciones o las excepciones;
   - método **nuevo**;
   - método **eliminado** o **renombrado** (buscar la firma antigua en el diff);
   - método **movido** (aparece eliminado en un archivo y añadido en otro con el mismo cuerpo).

3. **Localizar su documentación** con búsquedas focalizadas, sin leer módulos enteros:
   - `docs_maestra/MODULOS/<NN_MODULO>/06_INDICE_METODOS_Y_COBERTURA.md`: la fila del elemento da el documento;
   - `grep -rn "<Clase>.<metodo>\|<metodo>(" docs_maestra/`;
   - si el índice del módulo no existe todavía, ir a `docs_maestra/MODULOS/00_INDICE_MODULOS.md` y a `docs_maestra/01_INVENTARIO_COMPLETO.md`.

4. **Comparar el código nuevo con la explicación existente.** Leer solo la sección del método (con `Read` y `offset`/`limit`) y el método en el código.

5. **Actualizar solo el apartado afectado:**
   - Un `if` o una rama nueva: añadir en «D. Ejecución» la condición, su motivo y su consecuencia. Añadir el escenario a «G» y a «F» si cambia la salida.
   - Un parámetro nuevo o modificado: «A», «C» y los llamadores afectados («E»).
   - Una excepción o un código HTTP nuevo: «F» y, si aplica, la tabla de respuestas del flujo.
   - Un método nuevo: crear su sección con la plantilla A–J en el documento del archivo y añadir la fila al índice de cobertura (`EXPLICADO_COMPLETO` o `INVENTARIADO` si no se explica en esta pasada).
   - Un método eliminado: marcar su sección como `> **Eliminado el <fecha> (<hash o "sin confirmar">).**` y conservar el texto si tiene valor histórico. Quitar las referencias vivas en los flujos y los mapas. Marcar la fila del índice como `ELIMINADO`.
   - Un método renombrado o movido: actualizar el título, la firma y la ruta. Dejar una línea «Antes: `<firma o ruta anterior>`» para la trazabilidad.
   - Corregir los números de línea citados **solo** en las secciones del archivo modificado. Las líneas son referencias aproximadas: no se rehacen en todo el documento por un desplazamiento.

6. **Comprobar el impacto transversal, solo si el comportamiento cambió.** Consultar en el módulo:
   - `02_MAPA_DE_DEPENDENCIAS.md`, si cambian las llamadas entre clases o los parámetros;
   - `03_FLUJOS_COMPLETOS.md`, si cambian los pasos, las respuestas HTTP, el SQL o las cookies;
   - `05_PREGUNTAS_DE_DEFENSA.md`, si alguna respuesta deja de ser cierta;
   - `docs_maestra/ARQUITECTURA/01_AUDITORIA_Y_PLAN_DE_MEJORA.md`, si el cambio corrige o crea un hallazgo.

   Para una clase compartida entre módulos (por ejemplo `ApiException`, `UsuarioAutenticado` o `AuditoriaService`), usar `grep` de la clase sobre `docs_maestra/MODULOS/` y actualizar solo los documentos que describen el comportamiento que cambió.

7. **Verificar:**
   - que las rutas y las firmas citadas en lo editado existan (`Grep`/`Glob`);
   - que no queden referencias a métodos eliminados en las secciones vivas;
   - que el estado del índice sea coherente (un archivo no es `EXPLICADO_COMPLETO` si tiene una fila pendiente).

8. **Informar** en el chat, brevemente:
   - los elementos de código detectados;
   - por cada Markdown, la ruta y las secciones modificadas;
   - lo que no se actualizó y por qué (solo formato o sin documentación previa);
   - las coberturas pendientes registradas.

## Infraestructura y bitácoras

- Se registra **solo** la evidencia que aporta el usuario: los comandos exactos y las salidas literales. Lo que falta se escribe «NO REGISTRADO»; nunca se completa con lo que «debería» haber salido.
- Cada entrada usa la plantilla íntegra de `LINUX_LAPTOP/01_BITACORA_INSTALACION.md`. Cada comando nuevo recibe su ficha de 17 puntos en `02_COMANDOS_EXPLICADOS.md`, y si ya tiene ficha, solo se añade «Efectos observados».
- Si una salida contiene secretos, **no se registra**: se pide al usuario que la redacte con `[REDACTADO]`.
- Un servicio instalado se añade a `03_SERVICIOS_Y_CONFIGURACION.md` §1, y una propuesta de software aprobada se marca en §3 con su fecha.
- No se mezcla el entorno A (Azure, bloque 14) con el B (laptop, bloques 15/LINUX_LAPTOP y 18).

## Transiciones de estado (sin falsificar el historial)

- **PROPUESTA → IMPLEMENTADO → PROBADO → VALIDADO:** cada paso exige evidencia citada (código, informe de pruebas o evidencia real).
- **Funcionalidad obsoleta o reemplazada:** se marca `> **Obsoleto desde <fecha> (<motivo o decisión>).**`, se conserva el texto y se añade la referencia al reemplazo. El entorno A **no** se marca obsoleto por la existencia del B mientras no haya una decisión aprobada y una validación del B.
- **Diseño descartado:** `DESCARTADO (<fecha>, <decisión>)`, sin borrar el análisis.

## Prohibiciones

- No regenerar ni reformatear documentos completos.
- No cambiar fechas, títulos, diagramas ni tablas no afectados.
- No hacer cambios cosméticos.
- No inventar comportamiento: si no se puede comprobar en el código, escribir `POR_VERIFICAR`.
- No declarar una prueba «ejecutada» o una validación «real» sin evidencia. Distinguir entre prueba existente, prueba ejecutada en esta tarea y validación en infraestructura real.
- No modificar los documentos de `docs/estado/` (son responsabilidad del agente `documentador-incidesec`).

## Delegación opcional

Para diffs grandes, se puede delegar en el subagente `documentador-incremental-incidesec` (`.claude/agents/documentador-incremental-incidesec.md`), pasándole el rango git y la lista de archivos.

## Límites reales

- La skill **no** se ejecuta sola: la invoca el usuario (`/doc-sync-incidesec`) o Claude cuando la regla de `CLAUDE.md` aplica.
- No hay un hook instalado. Si Claude olvida invocarla, la documentación puede quedar desfasada hasta la siguiente ejecución.
- Las líneas citadas pueden desplazarse con ediciones ajenas: la referencia estable es el nombre del método.
