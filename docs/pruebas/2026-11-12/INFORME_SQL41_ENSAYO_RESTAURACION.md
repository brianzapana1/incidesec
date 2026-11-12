# Informe: ensayo de instalación limpia del esquema de 41 tablas

- **Fecha:** 2026-11-11.
- **Autorización:** el estudiante autorizó una base NUEVA `incidesec_restore_tmp`, con verificación previa, aborto si existía y eliminación al terminar.
- **Servidor:** PostgreSQL 18.3 local (`localhost:5432`, usuario de laboratorio).

## 1. Archivo de instalación
- **Ruta:** `docs/sql/IncideSec_Esquema_Integrado_41_Tablas_DESDE_CERO.sql`. 1.464 líneas, SHA-256 `275ac5fd6774f84bdea0fc62e835c90b4f8801d71eb086cb8e21e49e2852ceab`. **No se modificó.**
- **Construcción:** se generó el 2026-11-10 concatenando las fuentes auténticas. Los SHA-256 declarados en su cabecera se **recalcularon hoy y coinciden**:

| Fuente | Contenido | SHA-256 (coincide) |
|---|---|---|
| `DB definitivo.sql` (`Taller de grado II/BASE DE DATOS/DEFINITIVO/`) | Original del estudiante: 39 tablas / 453 columnas / 92 FK / 118 índices / 19 triggers | `35c95121…efc14b` |
| `backend/src/main/resources/db/migration/V1__esquema_integrado_39_tablas.sql` | Derivado de `DB definitivo.sql` (forma final de V36) | `a3413c08…a162a` |
| `…/V2__triggers_historial_y_politicas.sql` | `trg_proteger_historial_contrasenas` y `trg_politicas_autenticacion_updated` (reutilizan `fn_impedir_modificacion_historial` y `fn_actualizar_updated_at`) | `2bff131f…8be3` |
| `backend/sql/propuestas/V4__credenciales_fuente.sql` | Tabla 40 (12 columnas, 4 FK, 3 índices, sin triggers) | `acfd4968…dca2` |
| `backend/sql/propuestas/V5__agentes_wazuh.sql` | Tabla 41 (19 columnas, 6 FK, 6 índices). Triggers: `trg_agentes_wazuh_updated`, `trg_validar_agente_wazuh` y `trg_proteger_agente_wazuh`. Funciones: `fn_validar_agente_wazuh` y `fn_proteger_agente_wazuh` | `16f7b177…a79f` |

**Total:** 19 + 2 + 3 = **24 triggers** y **8 funciones**.

**Guardas del archivo:**
- rechaza ejecutarse sobre `Incidesec_test` o `incidesec_dev`;
- aborta si `public` ya tiene tablas;
- revierte todo si el catálogo final no es 41/484/102/127/24.

## 2. Ensayo (`backend/scripts/ensayo-sql41.ps1`)
| Paso | Resultado real |
|---|---|
| Precondiciones | Usuario y puerto verificados; `incidesec_restore_tmp` **no existía**. OID de las bases permanentes antes: `Incidesec_test:19856`, `incidesec_dev:18578` |
| Instalación limpia | Código 0, alrededor de 1 s. `NOTICE: … 39 tablas, 453 columnas, 92 FK, 118 indices, 19 triggers` (bloque V1) y `NOTICE: IncideSec 41 tablas validado: 41 tablas, 484 columnas, 102 FK, 127 indices, 24 triggers.` |
| Reinstalación sobre la misma base | Bloqueada (código 3): `instalacion bloqueada. public ya contiene 41 tabla(s)` |
| Catálogo frente a `Incidesec_test` (en solo lectura: `default_transaction_read_only=on`) | 1.330 líneas en cada lado: columnas con tipo, nulidad y valor por defecto; 682 restricciones; 127 índices; 24 triggers; 8 funciones (`md5` del cuerpo); 4 comentarios; extensiones. **6 diferencias**, todas de V3 (§3) |
| Pruebas funcionales de triggers (`docs/sql/verificacion/pruebas_triggers_SOLO_BASE_TEMPORAL.sql`, en una transacción con ROLLBACK) | **20/20 OK** (§4) |
| Limpieza | `incidesec_restore_tmp` eliminada tras comprobar que su OID era el creado. Queda 0. Las bases permanentes conservan sus OID (`19856`, `18578`) |

El ensayo se ejecutó cuatro veces el 2026-11-11: dos se interrumpieron por la captura de salida en PowerShell, y en ambas la limpieza eliminó la base temporal; las otras dos fueron completas, la última con el script versionado. En todas, la base temporal se creó nueva y se eliminó.

## 3. Diferencia V3 (registrada, no corregida)
| Atributo de `politicas_autenticacion` | Instalación nueva (= `DB definitivo.sql`, V1) | `Incidesec_test` (V3 **no** aplicada) |
|---|---|---|
| `longitud_minima` DEFAULT | 15 | 12 |
| CHECK `longitud_minima` | 15..128 | 12..128 |
| `rotacion_intervalo_valor` DEFAULT | 30 | 90 |

**Decisión para la instalación nueva:** se usa la forma del original del estudiante (15 / 30). Aplicar V3 en `Incidesec_test` sigue pendiente porque exige respaldo y autorización; la consulta previa encontró 819 filas con longitud menor que 15. Este ensayo no ejecutó V3.

## 4. Pruebas funcionales de triggers (resultado real)
| # | Comprobación | Resultado |
|---|---|---|
| T01–T02 | `trg_proteger_auditoria`: UPDATE y DELETE en `eventos_auditoria` | Rechazados |
| T03–T04 | `trg_proteger_historial_contrasenas` (V2): UPDATE y DELETE | Rechazados |
| T05 | `trg_politicas_autenticacion_updated` (V2) | Renueva `updated_at` |
| T06–T07 | CHECK `longitud_minima ≥ 15`; valores por defecto 15/30 | 12 rechazado; valores por defecto correctos |
| T08 | `trg_validar_agente_wazuh` con una fuente CORREO | Rechazado |
| T09 | Agente de la organización B sobre la fuente de A | Rechazado. Primero actúa el trigger (la fuente no existe en B); la FK compuesta también lo impediría |
| T10, T12 | Alta válida; SOLICITADO → APROBADO; `trg_agentes_wazuh_updated` | Aceptado; `updated_at` renovado |
| T11 | SOLICITADO → REVOCADO | Rechazado (`Transicion no permitida`) |
| T13 | Cambiar el `wazuh_agent_id` de un agente aprobado | Rechazado |
| T14 | DELETE de un agente | Rechazado |
| T15 | Segundo agente vigente con el mismo id en la misma fuente | Rechazado (`ux_agentes_wazuh_vigente`) |
| T16–T19 | `credenciales_fuente`: alta válida; secreto en claro; FK cruzada entre organizaciones; REVOCADA incompleta | Alta aceptada; los otros tres casos rechazados |
| T20 | `trg_org_updated` | Fuerza `updated_at = now()` |

## 5. Qué no prueba este ensayo
- **No restaura datos.** Recuperar las cuentas, incidentes y evidencias existentes exige:
  - un respaldo `pg_dump -Fc` restaurado con `pg_restore` en una base nueva;
  - los archivos privados (evidencias y logotipos);
  - las claves protegidas (`INCIDESEC_MFA_SECRET` y claves DPAPI del laboratorio).

  Un script `CREATE TABLE` solo recrea la estructura. El procedimiento está en `docs/pruebas/PROCEDIMIENTO_RESPALDO_Y_PERMISOS_LABORATORIO.md` y en `deploy/staging/respaldo.sh`.
- No se probó con pgAdmin ni con otros clientes, ni la guarda de nombre ejecutando el archivo contra las bases reales (sería peligroso).

## 6. Veredicto
Para una **instalación nueva**, el archivo queda como **definitivo**:
- su catálogo es idéntico al de `Incidesec_test` salvo las 3 propiedades de V3, documentadas;
- todos los triggers funcionan;
- no contiene datos ni credenciales.
