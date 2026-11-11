# Informe técnico: aplicación de V4 y V5 en `Incidesec_test` (estrategia C, D-DB-41)

Fecha: 2026-11-10 (20:32 a 20:36, hora local -04). Autorización: mensaje "HITO D" del estudiante (solo V4 y V5, solo `Incidesec_test`, estrategia C). **Estado: APLICADO y PROBADO en la base de laboratorio. No es una aplicación en producción ni en `incidesec_dev`.**

## 1. Qué se aplicó y qué no
| Elemento | Resultado |
|---|---|
| V4 `credenciales_fuente` | Aplicada (12 columnas, 4 FK, 3 índices, 0 triggers) |
| V5 `agentes_wazuh` | Aplicada (19 columnas, 6 FK, 6 índices, 3 triggers, 2 funciones) |
| V3 (longitud mínima 15) | **No aplicada**: 819 de 1032 filas de `politicas_autenticacion` siguen con longitud < 15; el CHECK sigue `12..128` |
| Flyway | Apagado; no existe `flyway_schema_history`; sin baseline, migrate, repair ni clean |
| `incidesec_dev` | No modificada (34 tablas, sin las dos tablas nuevas; solo se leyó el catálogo) |
| V36 / SQL desde cero | No ejecutados |
| Permisos, roles, bootstrap | No ejecutados |

## 2. Verificación previa (solo lectura)
- SHA-256 de V4 `acfd496826239f93520140e70c2b68606ba4e435104b48e3564660919a47dca2` y de V5 `16f7b177b0fceffba99af1fa8b1b86fd560d75c04d9e82da4dd64a2f5561a79f`: coinciden con `INFORME_DB_V4_V5_ADOPCION.md`. No se cambió una línea del SQL.
- Base `Incidesec_test`, PostgreSQL 18.3: 39 tablas / 453 columnas / 92 FK / 118 índices / 21 triggers; `to_regclass` nulo para ambas tablas y para `flyway_schema_history`; sin funciones, índices, triggers ni restricciones con nombres de V4/V5.
- Sin backend ni procesos de pruebas escribiendo: 0 conexiones activas (3 conexiones inactivas de pgAdmin, sin transacciones abiertas).
- Discrepancia D1 de agentes (transiciones): **resuelta por el trigger real** `fn_proteger_agente_wazuh`: `SOLICITADO → APROBADO|RECHAZADO`, `APROBADO → REVOCADO`; `RECHAZADO` y `REVOCADO` son terminales; la aprobación registrada y la identidad aprobada no cambian; `DELETE` prohibido. Respaldo en pruebas: `AgentesWazuhMigracionIT` (8) y `AgentesIT` (6), ambas ejecutadas hoy contra el esquema real/temporal, y las pruebas SQL de la sección 4.

## 3. Respaldo y ensayo
- Respaldo `pg_dump -Fc` nuevo: `%LOCALAPPDATA%\IncideSec\respaldos\20261110_203242_preV4V5\Incidesec_test_completo.dump` (fuera de OneDrive y del repositorio; contiene hashes de contraseña, no copiar). 12 555 487 bytes, SHA-256 `7d5e3f9fb43f1acc696e374ae33cad7d3f34e8223265d005a87cb1814d40a7f1`; `pg_restore --list` código 0, 334 líneas, 39 `TABLE DATA`. Conteos de filas por tabla guardados en `filas_ANTES.txt` (p. ej. `usuarios` 17 430, `organizaciones` 14 041, `eventos_auditoria` 43 988, `rol_permisos` 90 361, `permisos` 29, `sesiones` 15 535, `fuentes_integracion` 890, `politicas_autenticacion` 1 032, `activos` 0).
- Restauración en base temporal `incidesec_ensayo_*` (`pg_restore --exit-on-error --no-owner`): código 0, 39/453/92/118/21, filas idénticas al respaldo.
- Ensayos sobre la copia, con el script real `backend/sql/propuestas/aplicar_v4_v5_estrategia_c.psql`:
  1. Base declarada distinta (`incidesec_dev`): aborta, sin cambios.
  2. Base declarada `Incidesec_test` estando conectado a otra: aborta, sin cambios.
  3. V5 falla (división por cero) después de V4: rollback completo; `credenciales_fuente` no existe; 39/453/92/118/21.
  4. Aplicación correcta: 41/484/102/127/24 en 0,14 s; filas preexistentes idénticas; V3 sin aplicar.
  5. Segunda aplicación: `ERROR: credenciales_fuente ya existe: V4 ya aplicada`; catálogo sin cambios.
  6. Transiciones (en transacción con ROLLBACK): `SOLICITADO→REVOCADO`, `APROBADO→SOLICITADO`, cambio de identidad aprobada, `REVOCADO→APROBADO` y `DELETE` rechazados; `SOLICITADO→APROBADO` y `APROBADO→REVOCADO` permitidos.
- La base temporal se eliminó.

## 4. Aplicación real
Antes de escribir se comprobó que las filas de `Incidesec_test` eran idénticas a las del respaldo y que no había conexiones activas. Comando (la contraseña viaja en `PGPASSWORD`, nunca en un archivo):

```
psql -h localhost -U <usuario> -d Incidesec_test -X -v base=Incidesec_test ^
  -v v4=backend/sql/propuestas/V4__credenciales_fuente.sql -v v5=backend/sql/propuestas/V5__agentes_wazuh.sql ^
  -f backend/sql/propuestas/aplicar_v4_v5_estrategia_c.psql
```
Resultado: `BEGIN … COMMIT`, una sola transacción, duración **0,295 s**, código 0; las guardas internas confirmaron 39/453/92/118/21 antes y 41/484/102/127/24 después, tablas nuevas vacías y filas preexistentes iguales. Bitácora sin secretos: `…\respaldos\20261110_203242_preV4V5\aplicacion_V4_V5.log`.

Catálogo real posterior (consulta independiente): **41 tablas / 484 columnas / 102 FK / 127 índices / 24 triggers**; `credenciales_fuente` y `agentes_wazuh` con 0 filas; funciones `fn_proteger_agente_wazuh` y `fn_validar_agente_wazuh`; triggers `trg_agentes_wazuh_updated`, `trg_proteger_agente_wazuh`, `trg_validar_agente_wazuh`; la prueba de transiciones sobre la base real (con ROLLBACK) repitió los resultados de la sección 3.6 y dejó `agentes_wazuh` en 0 filas; todas las filas preexistentes coinciden con `filas_ANTES.txt`.

## 5. Pruebas del backend de agentes (contra la tabla real)
`AgentesIT` se reescribió (antes esperaba 503 por tabla ausente): 6 pruebas, 0 fallos — 401/403 por permiso, ciclo solicitar→aprobar→revocar con reautenticación y auditoría (sin contraseña en `antes/despues`), rechazo, validación de entradas, fuente no WAZUH, duplicado vigente (mismo id técnico en otra fuente permitido), aislamiento entre organizaciones (404 y FK compuesta), y 4 aprobaciones concurrentes con exactamente un éxito. El 503 `AGENTES_NO_DISPONIBLE` se conserva donde corresponde (tabla ausente) en `AgenteServiceTest`. `AgentesWazuhMigracionIT`: 8/8. Las pruebas dejan filas de laboratorio en `agentes_wazuh` (16 tras dos ejecuciones; el trigger prohíbe `DELETE` y la suite nunca borra datos, igual que el resto de tablas): las tablas nacieron vacías y así quedaron al aplicar. Esto NO sustituye la regresión completa (§ final del hito).

## 6. Pendiente
- Concesión de permisos `FUENTES_*`, `SENALES_*`, `AGENTES_*` a los ADMIN de laboratorio A y B: preparar y probar en restauración temporal; **no ejecutada**.
- Rol `incidesec_app` con privilegios mínimos: plan pendiente; no creado.
- Adopción de Flyway: sigue pendiente; con la estrategia C, hacer `baseline 5` marcaría V1–V4 como `BELOW_BASELINE` y **V3 no se aplicaría nunca** salvo ejecución manual (ver `INFORME_DB_V4_V5_ADOPCION.md` §4).
