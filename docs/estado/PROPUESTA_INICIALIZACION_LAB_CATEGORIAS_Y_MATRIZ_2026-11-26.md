# Categorías de incidente y matriz de riesgo 5×5 en la organización de laboratorio (2026-11-26)

Estado: **PROPUESTA. No se ejecutó ningún INSERT, UPDATE ni migración.** Solo lecturas sobre `Incidesec_test`. Sin tablas ni permisos nuevos. La primera prueba F8 va **sin incidentes automáticos**.

## 1. Por qué `categorias_incidente` está vacía (comprobado)
- La tabla (BD FINAL, `01_ESQUEMA_COMPLETO.sql`, línea 490) tiene `id`, `organizacion_id`, `codigo`, `nombre`, `deleted_at`: el catálogo es **por organización**; no hay catálogo global.
- **Nada la puebla:** lo dice la cabecera de `backend/sql/reconstruccion/02_DATOS_INICIALES_PROPUESTO.sql` («ningún script ni el bootstrap crea `categorias_incidente`; una instalación nueva queda sin categorías»). El bootstrap crea organización, rol ADMIN, administrador y permisos, no categorías.
- **No hay API ni pantalla** para crearla o listarla: en el backend solo la leen repositorios (`IncidenteRepository`, `IaRepositorio`, `ChatRepositorio`, `EvaluacionCorreoRepositorio.categoriaVigente`) y la valida `FuenteValidador`; el frontend no tiene ninguna referencia. Es el hallazgo H-07 del plan (taxonomía sin aprobar).
- **Datos hoy en `Incidesec_test`:** `lab-brian-a.example` y `lab-brian-b.example`: **0 categorías y 0 modelos de riesgo**. En toda la base hay 49 categorías y 1748 organizaciones con modelo de riesgo, todas de las pruebas de integración (`it-*.example`).

## 2. Taxonomía y plantillas recuperadas
- **Categorías (propuesta, «DISEÑADA, no aprobada», `docs/ia/TAXONOMIA_RECOMENDADA_V2.md`, eje A):** `PHISHING`, `MALWARE`, `ACCESO_NO_AUTORIZADO`, `USO_INDEBIDO_DE_DATOS`, `VULNERABILIDAD_CONFIGURACION`, `EVENTO_BENIGNO` (los nombres exactos están en el script). Convención: el `codigo` de cada organización coincide con el canónico.
- **Matriz 5×5:** `backend/sql/riesgos/R01_cargar_modelo_riesgo_v1_PROPUESTO.sql` (modelo `RIESGO_5X5` v1 y 25 celdas, **sin activarlo**), `R02_activar_modelo_riesgo.sql`, `R03_verificar_modelo_riesgo_SOLO_LECTURA.sql` (esperado: 25 celdas, R = P×I, distribución 8/7/7/3). Base conceptual: `docs/academico/PROPUESTA_MODELO_RIESGO.md`. Sus criterios y umbrales son **juicios de diseño** sin aprobación; el README de `backend/sql/riesgos/` advierte que los scripts no se probaron contra PostgreSQL.

## 3. Mecanismo existente (sin tablas ni permisos nuevos)
| Qué | Script | Efecto | Alcance |
|---|---|---|---|
| Categorías | `backend/sql/reconstruccion/02_DATOS_INICIALES_PROPUESTO.sql` (`-v org_id=<UUID>`) | INSERT de 6 filas en UNA organización; idempotente (omite códigos vigentes); una transacción; rechaza `incidesec_dev` | por organización: no crea categorías globales y respeta el aislamiento |
| Matriz | `R01` → `R03` → `R02` (con `org_id`, `version`) | modelo + 25 celdas; luego activar | por organización; los que escriben abortan si la base no es `Incidesec_test` |

## 4. Procedimiento propuesto para `lab-brian-a.example` (NO ejecutar sin orden)
Orden: respaldo verificable (como V3) → ensayo en transacción con ROLLBACK → aplicar → verificar.
1. UUID de la organización por lectura: `SELECT id, dominio FROM organizaciones WHERE dominio = 'lab-brian-a.example'` (`f8-uuids.ps1` lista usuarios y categorías, no el UUID de la organización).
2. Respaldo `pg_dump -Fc` fuera del repositorio; comprobar que se lee (`pg_restore --list`).
3. **Ensayo** de `02_DATOS_INICIALES_PROPUESTO.sql` envolviendo la ejecución en `BEGIN; … ROLLBACK;` (el script ya trae su `COMMIT`: usar una copia de ensayo o `-1` con `ROLLBACK` manual; **a definir con el propietario** para no modificar el script).
4. Aplicar a `lab-brian-a.example` solamente; verificar con `f8-uuids.ps1` (6 categorías).
5. Matriz: `R01` → `R03` (debe dar 25/25 y 8/7/7/3) → `R02 -v version=1` → `GET /api/riesgos/matriz` (25 celdas).
6. En F8: copiar los UUID de `PHISHING` y `MALWARE` a «Categoría para phishing/malware» de la fuente CORREO, el UUID del responsable activo y marcar «Crear incidente automático».
Datos de laboratorio **rotulados**: «taxonomía propuesta, no aprobada; no es la matriz oficial». No se imponen umbrales académicos como definitivos ni datos reales por SQL.

## 5. Decisiones pendientes del propietario
1. ¿Se siembran las 6 categorías propuestas y el modelo 5×5 v1 en `lab-brian-a.example` (y en `lab-brian-b.example` para la prueba de aislamiento), como datos de laboratorio?
2. ¿Aprobación académica de la taxonomía y de los umbrales, o se sigue rotulándolos como propuesta?
3. ¿Cómo hacer el ensayo con ROLLBACK sin editar el script (copia de ensayo o sesión interactiva)?
4. Hasta entonces: F8 sin incidente automático; el motivo `SIN_CATEGORIA_VALIDA` queda registrado y auditado.
