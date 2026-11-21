# IncideSec — Esquema Académico 1.0 (47 tablas): línea base congelada

**Fecha:** 2026-11-13 · **Estado:** DECLARADA (§8) · **Base física de referencia:** `Incidesec_test` (PostgreSQL 18.3, localhost) · **Java:** 21.0.9 · **Spring Boot:** 4.1.2 (`ddl-auto=validate`, Flyway apagado)

**Adenda 2026-11-16 (§9):** por cambio aprobado por el usuario, V8 añade `ordenes_correo` y `credenciales_fuente.ambito`; el catálogo vigente de `Incidesec_test` es de **48 tablas**. **Adenda 2026-11-18 (§9, V9 liberación directa):** el catálogo vigente de `Incidesec_test` es de 569 columnas, 31 triggers, 12 funciones y 37 permisos. Las cifras de 47 de este documento se conservan como línea base histórica.

Este documento fija el modelo de datos que se documentará en la versión académica. Todos los valores provienen del catálogo físico (no son estimaciones). Detalle de la ejecución, evidencias y pruebas: `docs/pruebas/2026-11-13/INFORME_HITO_CIERRE_BD.md`.

## 1. Composición

| Bloque | Tablas | Script | SHA-256 | Estado en `Incidesec_test` |
|---|---:|---|---|---|
| V1 consolidado (forma final de V36) + V2 | 39 | `backend/src/main/resources/db/migration/V1__esquema_integrado_39_tablas.sql` | ver cabecera del SQL de 41 | aplicado (historia previa; ver D-DB-02) |
| V4 `credenciales_fuente` | 1 | `backend/sql/propuestas/V4__credenciales_fuente.sql` | `acfd4968…dca2` | aplicada 2026-11-10 (estrategia C) |
| V5 `agentes_wazuh` | 1 | `backend/sql/propuestas/V5__agentes_wazuh.sql` | `16f7b177…a79f` | aplicada 2026-11-10 (estrategia C) |
| **V6** plano de plataforma (SUPERADMIN) | 5 | `backend/sql/propuestas/V6__plataforma_superadmin_PROPUESTA.sql` | `255731fddd5368c74afd042c30e4e6edf9d2ca7369440e6b53d77f8e47a33738` | **aplicada 2026-11-13** |
| **V7** `credenciales_salientes_fuente` | 1 | `backend/sql/propuestas/V7__credenciales_salientes_fuente_PROPUESTA.sql` | `aaeeeb192e559aca3d4d45b66eb8f6f9ed4f6e0b9464550cbde1f854f694bb59` | **aplicada 2026-11-13** |

V6 y V7 se aplicaron juntas, en **una sola transacción**, con `backend/scripts/aplicar-v6-v7.ps1 Aplicar` (los archivos se ejecutaron sin su `BEGIN/COMMIT` propio; transacción ejecutada `v6v7-aplicar.sql` SHA-256 `7720ea09…486e`). Los nombres de archivo conservan el sufijo `_PROPUESTA` y su cabecera histórica para no alterar el contenido aplicado (mismo criterio que V4/V5); su estado vigente es el de esta tabla. **V3** (`politicas_longitud_minima_15`) sigue **sin aplicar** en `Incidesec_test` (decisión Q9, D-DB-44).

## 2. Catálogo físico final

| Indicador | Antes (41) | Después (47) |
|---|---:|---:|
| Tablas | 41 | **47** |
| Columnas | 484 | **547** |
| Claves foráneas | 102 | **115** |
| Restricciones UNIQUE | 30 | 32 |
| Restricciones CHECK | 188 | 215 |
| Índices | 127 | **144** |
| Triggers | 24 | **29** |
| Funciones (`public`) | 8 | 11 |

Restricciones no validadas: 0. Índices inválidos: 0. `flyway_schema_history`: no existe. Un solo rol (`postgres`) es propietario de todas las tablas (laboratorio; ver riesgo R-3 del informe).

Tablas nuevas: `administradores_plataforma`, `sesiones_plataforma`, `eventos_plataforma`, `verificaciones_dominio`, `invitaciones_admin` (V6) y `credenciales_salientes_fuente` (V7). Nacieron vacías; las 41 tablas existentes conservan filas y huella md5 idénticas al respaldo previo.

## 3. Referencia reproducible (instalación limpia)

`docs/sql/IncideSec_Esquema_Academico_1_0_47_Tablas_DESDE_CERO.sql` (SHA-256 `21c7f7f30454ef1032c3cfbc1d9e0d219e1960b4d26f9854f29c863ea7012ca4` (2026-11-14; **no reverificado**; el anterior, `9b1c89d2…5c25`, correspondía a la versión sin corregir) del contenido con finales de línea LF, como se guarda en Git; una copia de trabajo con CRLF da otro hash). **Corrección del 2026-11-14:** el `BEGIN;` estaba pegado al comentario de cabecera y el script corría sin transacción (un fallo dejaba objetos a medias). Se corrigió en el SQL sin cambiar el DDL. **No se ha vuelto a ejecutar** (requiere base temporal y autorización), así que el SHA nuevo y el comportamiento transaccional corregido no están reverificados. Contenido: concatena **sin editar el DDL** el SQL de 41 tablas, V6 y V7 en una transacción, con guardas (rechaza `Incidesec_test`/`incidesec_dev` y bases con tablas) y comprobación final 47/547/115/144/29.

Verificación (2026-11-13, bases temporales eliminadas por OID):
- Instalado en una base nueva, su `pg_dump --schema-only` es **idéntico, en orden** (3667 líneas), al de la ruta 41 → V6 → V7.
- Frente a `Incidesec_test` tras la migración: 6 líneas distintas, **todas de V3** (`longitud_minima` DEFAULT 12 vs 15, CHECK 12..128 vs 15..128, `rotacion_intervalo_valor` DEFAULT 90 vs 30). Además el orden físico de 2 columnas de `usuarios` difiere (no afecta al comportamiento).
- Reinstalarlo sobre una base con tablas: rechazado.

Uso: `psql -X -v ON_ERROR_STOP=1 -d <base_nueva_vacia> -f docs/sql/IncideSec_Esquema_Academico_1_0_47_Tablas_DESDE_CERO.sql`.

## 4. Documentación derivada

- Diccionario de datos (47 tablas, generado del catálogo): `docs/academico/esquema_1_0/DICCIONARIO_DATOS_47_TABLAS.md`.
- DER editable (PlantUML): `docs/academico/esquema_1_0/der/IncideSec_DER_Completo_47.puml` (47 entidades con PK/FK y 115 relaciones, agrupadas por dominio) y seis vistas por dominio con todas las columnas (`IncideSec_DER_1_…` a `IncideSec_DER_6_…`). No se renderizaron en este equipo (PlantUML no está instalado).
- Evidencias de la aplicación: `docs/pruebas/2026-11-13/aplicacion-v6-v7/`.

## 5. Respaldo previo y recuperación

- Respaldo: `%LOCALAPPDATA%\IncideSec\respaldos\Incidesec_test_20261113_215544_antes_V6V7.dump` (formato personalizado `-Fc -Z 6`, 27 481 418 bytes, SHA-256 `4f57450c0b8d386aa2c9c47bd32591f2e3189722f3235d78db358f20c498602d`, pg_dump 18.3, 41 bloques TABLE DATA). Fuera del repositorio y no versionado.
- Restauración **verificada** en la base temporal `incidesec_restaura_rhg02ysn`: catálogo idéntico y huella de datos (filas y md5 por tabla) idéntica en las 41 tablas; la temporal se eliminó.
- Recuperación ante un defecto de V6/V7 con datos ya cargados: **no** usar los ROLLBACK destructivos sobre datos persistentes. Procedimiento: detener el backend; comprobar el SHA-256 del respaldo; restaurarlo en una base NUEVA (`createdb` + `pg_restore --exit-on-error --single-transaction`); validar catálogo y huella; solo entonces, con autorización expresa, sustituir `Incidesec_test` (renombrar la actual, nunca borrarla primero). Los datos escritos después del respaldo se pierden en esa base restaurada y deben evaluarse antes.

## 6. Clave maestra de credenciales salientes (V7)

- El backend la lee de `INCIDESEC_CREDENCIALES_CLAVE` (base64 de 32 bytes) o de `INCIDESEC_CREDENCIALES_CLAVE_ARCHIVO`. Nunca está en la base ni en el repositorio. Sin clave: el registro responde 503 `CREDENCIALES_SALIENTES_NO_DISPONIBLE`, las credenciales guardadas no se descifran y no hay recaída en referencias del operador si la fuente tiene credenciales V7. Una clave inválida aborta el arranque.
- **Laboratorio (Windows):** `iniciar.cmd lab` carga la clave **solo si existe** `%LOCALAPPDATA%\IncideSec\credenciales-salientes.key` (DPAPI). **Paso manual pendiente** (una sola vez, decide el estudiante; no imprime el valor):
  ```powershell
  $b = New-Object byte[] 32; [Security.Cryptography.RandomNumberGenerator]::Create().GetBytes($b)
  ConvertTo-SecureString ([Convert]::ToBase64String($b)) -AsPlainText -Force | ConvertFrom-SecureString | Set-Content "$env:LOCALAPPDATA\IncideSec\credenciales-salientes.key"
  [Array]::Clear($b, 0, 32)
  ```
  DPAPI solo la descifra ese usuario en ese equipo; `-OlvidarSecretos` no la borra. Si se pierde, las credenciales registradas dejan de descifrarse (fallo seguro) y deben registrarse otra vez desde la interfaz.
- **Servidor Linux (piloto):** archivo de secreto con permisos `0400` del usuario del servicio (systemd `LoadCredential=` o Docker secrets) referido por `INCIDESEC_CREDENCIALES_CLAVE_ARCHIVO`; copia de respaldo de la clave fuera de la base (gestor de secretos o medio fuera de línea), separada de los respaldos de PostgreSQL.
- **Rotación:** clave nueva en la variable vigente y la anterior en `INCIDESEC_CREDENCIALES_CLAVES_ANTERIORES`; `CredencialSalienteService.recifrarPendientes()` re-cifra las activas. Hoy no tiene endpoint ni tarea que la invoque (pendiente operativo, ver informe).

## 7. Control de cambios a partir de la línea base

Cualquier modificación del esquema 1.0 exige una de estas causas, documentada en `docs/estado/DECISIONES_TECNICAS.md`: vulnerabilidad crítica, defecto de integridad, error de diseño comprobado o requisito académico obligatorio ya aprobado. Procedimiento: propuesta en `backend/sql/propuestas/` con ROLLBACK y guardas, ensayo en base temporal, respaldo verificado, aplicación transaccional con pre/postcondiciones y regeneración de diccionario y DER. Nuevas tablas solo por excepción formal. Los cambios cosméticos no justifican una versión nueva. La decisión pendiente sobre V3 (Q9) no altera tablas ni conteos.

## 8. Declaración

**Declarada el 2026-11-13: INCIDESEC — ESQUEMA ACADÉMICO 1.0 — 47 TABLAS.** Respaldo previo restaurable, V6+V7 aplicadas en una transacción, catálogo 47/547/115/144/29, regresión posterior aprobada (unitarias 363/363, integración 406/406, temporales 8/8, frontend 319/319, E2E 4/4 + 10/10, arranque verificado) y hallazgo ALTO de la auditoría corregido. Detalle: `docs/pruebas/2026-11-13/INFORME_HITO_CIERRE_BD.md`. No equivale a «listo para producción».

## 9. Adenda: V8 (2026-11-16; H-13 y H-14, aprobadas por el usuario)

**Estado:** APLICADA en `Incidesec_test` el 2026-11-16 con `backend/scripts/aplicar-sql.ps1` (ensayo con ROLLBACK, respaldo verificado `%LOCALAPPDATA%\IncideSec\respaldos\Incidesec_test_20261116_040952_antes_V8.dump`, SHA-256 `A01A50102EBA5D5F4765130961A8A9134365DB32358E3E4FC591A945D7591D9A`). Script: `backend/sql/propuestas/V8__control_gateway_correo.sql` (una transacción) y `_ROLLBACK`. Decisión: D-DB-54. Control de cambios (§7): requisito académico aprobado por el usuario y cambio aditivo.

| Bloque | Tablas | Cambio |
|---|---:|---|
| V8 | +1 | `ordenes_correo` (órdenes de retención o liberación de UN correo retenido); `credenciales_fuente.ambito` (INGESTA, POLITICAS, ORDENES) con valor por defecto `INGESTA` para las claves existentes; 5 permisos de correo |
| V9 | +0 tablas (+3 columnas) | `configuracion_organizacion.liberacion_correo` (DOBLE|DIRECTA, defecto DOBLE) y `liberacion_directa_max_puntuacion` (NUMERIC(6,2)); `ordenes_correo.aprobacion` (DOBLE|DIRECTA, defecto DOBLE); 3 CHECK en lugar de 2; trigger `trg_proteger_evidencia_ordenes_correo`; 1 función; permiso `CORREO_LIBERAR_DIRECTO` sin rol asignado |

**Catálogo tras V8 (48 tablas):** 48 tablas, 566 columnas, 121 FK, 150 índices, 30 triggers y 11 funciones (cifras del informe de aplicación; coinciden con el catálogo de la base de reconstrucción de `reconstruir-bd.ps1`). El detalle de columnas, restricciones e índices está en la adenda V8 de `docs/academico/esquema_1_0/DICCIONARIO_DATOS_47_TABLAS.md`.

Reglas de `ordenes_correo` (verificadas en el DDL de V8): liberar exige una aprobación de otra persona (`decidida_por <> solicitada_por`; liberar sin decidir solo en estados SOLICITADA o CANCELADA); a lo sumo una orden abierta por mensaje y tipo (índice único parcial); EN_PROCESO, EJECUTADA y FALLIDA exigen credencial que la tomó; EJECUTADA no es entrega; las filas no se borran (trigger `fn_impedir_modificacion_historial`).

**Instalación nueva:** `docs/sql/IncideSec_Esquema_Academico_1_0_47_Tablas_DESDE_CERO.sql` y después V8 (48 tablas). Procedimiento: `docs/arquitectura/GUIA_BASE_DATOS_RECONSTRUCCION.md` y `backend/scripts/reconstruir-bd.ps1` (verificado el 2026-11-16 en una base desechable).

**Catálogo tras V9 (48 tablas):** en `Incidesec_test` (2026-11-18): 48 tablas, 569 columnas, 31 triggers, 12 funciones y 37 permisos. La reconstrucción desde cero con V9 verificó además 121 FK y 150 índices (`reconstruir-bd.ps1 -SinJar`); los FK e índices de `Incidesec_test` tras V9 no se midieron por separado (POR VERIFICAR).

**Reglas añadidas por V9 (verificadas en el DDL):** `aprobacion = 'DIRECTA'` solo en LIBERAR y en estados APROBADA, EN_PROCESO, EJECUTADA, FALLIDA o CANCELADA, con `decidida_por = solicitada_por` y `decidida_at` no nulo; DOBLE sigue exigiendo otra persona; `aprobacion`, `solicitada_por` y `decidida_por` no se reescriben por UPDATE (trigger). Reversa: `V9__liberacion_directa_ROLLBACK.sql`, que falla si existen órdenes DIRECTA (restaurar el respaldo). Decisiones D-GW-15 a D-GW-17 y D-DB-57.

**Lo que NO cambia:** la línea base de 47 (§1 a §8); `ddl-auto=validate`; Flyway apagado; V3 sigue sin aplicar en `Incidesec_test`. El DER de `docs/academico/esquema_1_0/der/` (47 entidades) NO se ha regenerado (pendiente).
