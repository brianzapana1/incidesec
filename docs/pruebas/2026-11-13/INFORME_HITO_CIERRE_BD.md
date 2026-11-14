# Informe — Hito de cierre definitivo de la base de datos (V6+V7 en `Incidesec_test`) — 2026-11-13

Autorización expresa del estudiante (2026-11-13): aplicar V6 y V7 **solo** en `Incidesec_test`, con respaldo verificable y guardas. No se tocó `incidesec_dev` ni otra base permanente; no se creó SUPERADMIN real ni organizaciones reales; Azure, Wazuh real, Cloudflare, DNS y el gateway no se tocaron; sin push.

Estados: **EJECUTADA-APROBADA**, **EJECUTADA-FALLIDA**, **OMITIDA**, **NO EJECUTADA**. Nada de lo indicado como simulador corresponde a una integración real.

## 1. Resultado

| Criterio | Estado |
|---|---|
| Respaldo previo probado (restauración verificada) | Cumplido (§4) |
| V6 y V7 aplicadas en `Incidesec_test` | Cumplido (§5) |
| Catálogo físico = esquema aprobado (47/547/115/144/29) | Cumplido (§6) |
| Integridad relacional (FK validadas, índices válidos, datos previos intactos) | Cumplido (§5, §6) |
| Cifrado de credenciales | Cumplido (§7) |
| SUPERADMIN: persistencia y autorización | Cumplido con corrección de auditoría A1 (§8, §11) |
| Controles multiempresa conservados | Cumplido (§9) |
| Regresión posterior | Cumplido tras corregir la saturación de conexiones de la IT nueva (§10) |
| Arranque sin errores de esquema | Cumplido (§10) |
| Línea base reproducible y documentación | Cumplido (`docs/arquitectura/ESQUEMA_ACADEMICO_1_0.md`) |

**Declaración:** ver §14.

## 2. Estado inicial

- Repositorio: rama `main`, último commit `43076b1`; cadena local `d38d8f0`, `e8323aa`, `7ee366f`, `5eced53`, `a47d9e2`, `43076b1` verificada; árbol limpio (solo `.postman/`, `postman/` e `INCIDESEC_SEGURIDAD_MIGRACION_Y_DICCIONARIO/` sin seguimiento, que no se agregan).
- Base: `current_database()=Incidesec_test`, usuario `postgres`, `localhost:5432` (::1), PostgreSQL 18.3, no en recuperación, sin otras sesiones, esquema único `public`. Bases del servidor: `GestionInventarios_Mayecy`, `Incidesec_test`, `incidesec_dev`, `postgres`, plantillas (ninguna se tocó salvo `Incidesec_test` y las temporales).
- Catálogo previo: 41 tablas, 484 columnas, 102 FK, 30 UNIQUE, 188 CHECK, 127 índices, 24 triggers, 8 funciones (coincide con el inventario reportado). Ningún objeto de V6/V7, sin `flyway_schema_history`, 0 restricciones sin validar, 0 índices inválidos. Funciones requeridas (`fn_actualizar_updated_at`, `fn_impedir_modificacion_historial`) y UNIQUE compuestas (`uq_usuarios_organizacion_id`, `uq_fuentes_integracion_tenant_id`) presentes.

## 3. Procedimiento y guardas

`backend/scripts/aplicar-v6-v7.ps1` (nuevo) con tres acciones secuenciales: `Respaldar`, `Ensayar` (transacción completa con ROLLBACK) y `Aplicar` (COMMIT). Guardas: URL exacta `localhost:5432/Incidesec_test`, `current_database()` sensible a mayúsculas, sin otras sesiones, estado previo exacto, ningún objeto V6/V7 (si ya están aplicadas no se repiten: comprobado, responde «YA ESTAN APLICADAS»), respaldo fuera del repositorio con SHA-256 y antigüedad ≤ 120 min, datos sin cambios desde el respaldo (huella), bloqueo consultivo `pg_try_advisory_xact_lock`, `lock_timeout` 10 s, pre y postcondiciones dentro de la transacción. Contraseña solo en `PGPASSWORD` del proceso (DPAPI vía `entorno-pruebas.ps1`), nunca impresa.

## 4. Respaldo y restauración

| Dato | Valor |
|---|---|
| Archivo | `%LOCALAPPDATA%\IncideSec\respaldos\Incidesec_test_20261113_215544_antes_V6V7.dump` (fuera del repositorio; no se sobrescribió ningún respaldo anterior) |
| Formato | personalizado (`pg_dump -Fc -Z 6`), pg_dump 18.3 |
| Tamaño / SHA-256 | 27 481 418 bytes / `4f57450c0b8d386aa2c9c47bd32591f2e3189722f3235d78db358f20c498602d` (también en `.sha256`) |
| Estructura | `pg_restore --list`: 347 entradas, 41 bloques TABLE DATA |
| Consistencia | huella de datos (filas y md5 por tabla) idéntica antes y después del volcado |
| Restauración | **EJECUTADA-APROBADA** en `incidesec_restaura_rhg02ysn` (`pg_restore --exit-on-error --single-transaction`): catálogo y huella de las 41 tablas idénticos; base temporal eliminada por OID |

Recuperación: `docs/arquitectura/ESQUEMA_ACADEMICO_1_0.md` §5 (restaurar en base nueva, validar, sustituir solo con autorización; nunca ROLLBACK destructivo sobre datos persistentes).

## 5. Aplicación de V6 y V7

1. **Ensayo** sobre `Incidesec_test` (V6+V7 en una transacción con ROLLBACK): **EJECUTADA-APROBADA**; catálogo y huella sin cambios.
2. **Aplicación** (COMMIT) a las 21:56:51 −04:00: **EJECUTADA-APROBADA**. Postcondiciones internas: 47/547/115/144/29, tablas nuevas vacías, conteo de filas de las 41 tablas igual, 0 restricciones sin validar, 0 índices inválidos.
3. Comprobación posterior al COMMIT: el script la abortó por un **defecto del propio script** (en PowerShell `$nuevas` y `$NUEVAS` son la misma variable; la lista SQL pisó la de nombres). Los datos no estaban afectados; se repitió a mano con el mismo criterio frente a la huella del respaldo: 0 tablas con cambios, 6 tablas nuevas `|0|-`. Script corregido (`$sqlNuevas`).
4. Reintento de `Aplicar`: «YA ESTAN APLICADAS: no se repiten» (guarda verificada).

SHA-256: V6 `255731fd…3738`, V7 `aaeeeb19…bb59`, transacción ejecutada `7720ea09…486e`. Evidencias: `docs/pruebas/2026-11-13/aplicacion-v6-v7/`.

## 6. Catálogo físico final

47 tablas, 547 columnas, 115 FK, 32 UNIQUE, 215 CHECK, 144 índices, 29 triggers, 11 funciones. FK nuevas: 13; triggers nuevos: `trg_administradores_plataforma_updated`, `trg_proteger_ultimo_superadmin`, `trg_proteger_eventos_plataforma`, `trg_proteger_credencial_saliente`, `trg_validar_credencial_saliente`. Sin `flyway_schema_history`. Reproducibilidad: `pg_dump --schema-only` de una instalación limpia desde `docs/sql/IncideSec_Esquema_Academico_1_0_47_Tablas_DESDE_CERO.sql` idéntico en orden al de la ruta 41→V6→V7; frente a `Incidesec_test`, solo las 6 líneas de V3 (no aplicada, decisión Q9).

## 7. Cifrado de credenciales (V7)

| Requisito | Evidencia | Estado |
|---|---|---|
| AES-256-GCM, nonce de 96 bits único, etiqueta | `CifradoCredencialesTest` (5) | EJECUTADA-APROBADA |
| AAD organización/fuente/propósito/destino/versión: no se intercambia entre empresas ni se usa el Indexer de A contra otro servidor | `CifradoCredencialesTest`, `CredencialesSalientesIT.otraOrganizacionNoVeNiUsaLaCredencial` (Incidesec_test, V7 real) | EJECUTADA-APROBADA |
| Rotación (una sola ACTIVA, también con 4 registros concurrentes) y revocación inmediata | `CredencialesSalientesIT` (registra/rota/revoca; concurrencia) | EJECUTADA-APROBADA |
| Sin secretos en respuestas HTTP, auditoría ni base (solo cifrado) | `CredencialesSalientesIT` | EJECUTADA-APROBADA |
| Recuperación tras reinicio (otra instancia, misma clave) y fallo con otra clave | `CredencialesSalientesIT`, `CifradoCredencialesTest` | EJECUTADA-APROBADA (reinicio simulado en el mismo proceso) |
| Sin clave maestra: 503 y sin recaída en la referencia del operador, también tras revocar (auditoría M1, corregida) | `CredencialesSalientesIT.sinClaveMaestraFallaDeFormaSegura`, `CifradoCredencialesTest` A5 | ver §10 |
| Historial inmutable (no DELETE, no reactivar) y fuente solo WAZUH | `CredencialesSalientesIT`, `PrecongelacionBdTemporalIT` | EJECUTADA-APROBADA |
| JWT del Manager no persistidos | revisión de código (auditoría) | revisado |
| Entradas manipuladas (propósito, usuario con `:`, control, >1024, sin reautenticación, fuente CORREO, UUID ajeno) | `CredencialesSalientesIT.permisosYEntradasManipuladas` | EJECUTADA-APROBADA |

## 8. Clave maestra y SUPERADMIN

- Clave maestra: no existe una persistente en el laboratorio. `iniciar.cmd lab` la carga solo si existe `%LOCALAPPDATA%\IncideSec\credenciales-salientes.key` (DPAPI). **Paso manual pendiente** del estudiante: `ESQUEMA_ACADEMICO_1_0.md` §6. Linux: archivo de secreto (`INCIDESEC_CREDENCIALES_CLAVE_ARCHIVO`).
- SUPERADMIN: no se creó ninguno en `Incidesec_test` (0 filas en las tablas de V6). El plano sigue apagado por defecto (`incidesec.plataforma.habilitada=false`; `AuthIT` lo comprueba). Persistencia y autorización probadas en base desechable de 47 tablas (`PlataformaBdTemporalIT`, `PrecongelacionBdTemporalIT`): bootstrap→TOTP→contraseña nueva→sesión, códigos no reutilizables, último SUPERADMIN protegido, eventos solo inserción, confirmación/retiro/descarte de instalaciones dedicadas auditados, sin transferencias silenciosas.

## 9. Aislamiento multiempresa

Incluido en la integración completa (§10): `MultiempresaWazuhIT`, `VerificacionWazuhIT`, `WazuhPullIT`, `AgentesIT`, `FuentesIT`, `CredencialesSalientesIT` (A/B: 404 en fuente ajena, cifrado copiado no descifra, FK compuesta impide asociar a fuente ajena), concurrencia de rotación. Wazuh: **simulador** (sin consultas reales).

## 10. Pruebas (después de aplicar V6+V7)

| Prueba | Resultado | Estado |
|---|---|---|
| Unitarias backend (`mvn -B -ntp test`), código final | 363/363 | EJECUTADA-APROBADA |
| Integración completa, 1.ª corrida (agente `pruebas-incidesec`) | 406 casos, 2 errores en `SesionHttpRealIT`: PostgreSQL 53300 `too_many_connections` (la IT nueva creaba un contexto Spring y un pool más) | EJECUTADA-FALLIDA |
| Corrección | `@DirtiesContext(AFTER_CLASS)` en `CredencialesSalientesIT` (sin relajar límites ni aserciones) | — |
| Integración completa oficial (`mvn -B -ntp verify -Pintegracion`) | **406/406**, 0 omitidas; incluye `EmpaquetadoIT` 3/3, `CredencialesSalientesIT` 5/5, `SesionHttpRealIT` 2/2, `ChatEnVivoRealIT` 1/1, `MultiempresaWazuhIT`, `VerificacionWazuhIT`, `WazuhPullIT`, `AgentesIT`, `FuentesIT`, `AuthIT`, MFA, sesiones, RBAC, incidentes, riesgos, evidencias, señales, ingesta, IA | EJECUTADA-APROBADA |
| `PrecongelacionBdTemporalIT` + `PlataformaBdTemporalIT` (base limpia 41+V6+V7, eliminada por OID) | 8/8 (2 + 6, incluida la prueba nueva de A1) | EJECUTADA-APROBADA |
| Arranque real (`probar-arranque.ps1 -Puerto 18080`) con el JAR del código final | ARRANQUE VERIFICADO: HTTP 401 en 4 rutas, `ddl-auto=validate` sin errores de esquema, proceso detenido | EJECUTADA-APROBADA |
| Frontend: `tsc -b`, `lint`, `vitest`, `build` | 0 errores; 319/319 (23 archivos); build correcto | EJECUTADA-APROBADA |
| E2E `humo.spec.ts` (Chromium, sin backend) | 4/4 | EJECUTADA-APROBADA |
| E2E `real.spec.ts` (Chromium contra el backend de laboratorio en `Incidesec_test`, cuentas de SemillaE2E) | 10/10 (login, sesión HttpOnly, incidente, evidencia SHA-256, señales, IA sin servicio, auditoría, 404 entre organizaciones, permisos mínimos, móvil, logout) | EJECUTADA-APROBADA |
| E2E `plataforma.spec.ts` | requiere crear por bootstrap un SUPERADMIN persistente e imborrable en `Incidesec_test` (fuera de la autorización) | NO EJECUTADA |
| E2E `asistente.spec.ts`, `mfa-totp.spec.ts` | requieren configuración específica (LLM de laboratorio, cuenta sin MFA por entorno); cubiertos por `ChatEnVivoRealIT` y las IT de MFA | NO EJECUTADA |
| Newman | no está instalado (no se instalan herramientas nuevas) | NO EJECUTADA |
| Catálogo final tras toda la regresión | 47/547/115/144/29 | EJECUTADA-APROBADA |

Nota de trazabilidad: la corrida oficial de 406 se hizo antes de una corrección de una línea en `PlataformaRepositorio.adminDeSesion` (faltaba `created_at` en su `SELECT`, detectada por `PlataformaBdTemporalIT`). Ese código solo se usa con la plataforma habilitada; después de la corrección se volvieron a ejecutar unitarias (363/363), las temporales (8/8) y el arranque (verificado). Logs: `%TEMP%\incidesec-v6v7-test\`.

## 11. Auditoría de seguridad focalizada

0 CRÍTICO, 1 ALTO, 7 MEDIO, 14 BAJO (agente `auditor-incidesec`, solo lectura).

| Id | Hallazgo | Acción |
|---|---|---|
| A1 (ALTO) | Alta del SUPERADMIN: en `PENDIENTE_MFA` la contraseña temporal bastaba sin límite de tiempo para inscribir un TOTP propio | **Corregido**: ventana de 60 min desde `created_at` (`PlataformaService.VENTANA_ALTA`); vencida = 401 genérico + evento `SUPERADMIN_ALTA_VENCIDA`; solo un nuevo bootstrap del operador la renueva (y solo si no hay ningún ACTIVO): `SUPERADMIN_BOOTSTRAP_RENOVADO`. Prueba nueva en `PlataformaBdTemporalIT`. Recomendación: retirar `INCIDESEC_PLATAFORMA_BOOTSTRAP*` tras el alta |
| M1 | Sin clave maestra, una fuente con credencial V7 revocada recaía en la referencia del operador | **Corregido**: `gestiona` depende solo de la tabla; prueba ajustada y ampliada |
| M6 | Un `Respaldar` fallido dejaba vigente el registro anterior | **Corregido**: el registro se borra al iniciar y liga el SHA de la huella |
| B4 | `Admin` sin `toString` enmascarado | **Corregido** |
| M7 | Igualdad md5 comprobada tras el COMMIT | Documentado en el script; en la ejecución real no hubo otras sesiones y la huella posterior coincidió |
| M2 | Organización suspendida con fuente activa deja a otra dedicada en CONFLICTO sin salida de plataforma | Pendiente (plataforma apagada; no afecta al esquema) |
| M3 | Colisión de `cluster_uuid` entre organizaciones (fallo cerrado, sin exposición) | Pendiente: decisión de diseño (trade-off con el caso proxy A-1) |
| M4 | Cupo global de 50 intentos por correo puede bloquear al SUPERADMIN | Pendiente: documentar recuperación o quitar el cupo global |
| M5 | Intentos fallidos de SUPERADMIN sin evento | Pendiente |
| B1–B15 | Menores (TRUNCATE no bloqueado por triggers, `verificaciones_dominio` sin uso, `recifrarPendientes` sin punto de entrada, sesión de plataforma sin inactividad, respaldo sin cifrar en disco, etc.) | Documentados como riesgos residuales (§12) |

## 12. Riesgos residuales

R-1 Integraciones reales (Wazuh en Azure, gateway SMTP) sin validar: solo simuladores. R-2 Clave maestra V7 sin configurar en el laboratorio (paso manual) y rotación sin punto de entrada operativo (B7). R-3 Rol único `postgres` propietario y usado por la aplicación en laboratorio (sin mínimo privilegio; TRUNCATE posible, B9). R-4 V3 sin aplicar en `Incidesec_test` (Q9). R-5 Respaldos en disco local sin cifrar (B3). R-6 `verificaciones_dominio` reservada sin código (B10). R-7 Hallazgos M2–M5 del plano de plataforma (apagado por defecto). R-8 El E2E de plataforma no se ejecutó (requiere un SUPERADMIN persistente e imborrable en `Incidesec_test`). No se declara «listo para producción».

## 13. Documentación

`docs/arquitectura/ESQUEMA_ACADEMICO_1_0.md` (línea base), `docs/sql/IncideSec_Esquema_Academico_1_0_47_Tablas_DESDE_CERO.sql`, `docs/academico/esquema_1_0/DICCIONARIO_DATOS_47_TABLAS.md` (generado del catálogo), `docs/academico/esquema_1_0/der/*.puml` (completo + 6 dominios; editables, sin renderizar: PlantUML no instalado), evidencias en `docs/pruebas/2026-11-13/aplicacion-v6-v7/`. ESTADO, DECISIONES, PLAN, MATRIZ y Postman: documentador.

## 14. Declaración

Se cumplen los criterios de aceptación del hito (§1). Se declara **INCIDESEC — ESQUEMA ACADÉMICO 1.0 — 47 TABLAS** como línea base del modelo de datos (`docs/arquitectura/ESQUEMA_ACADEMICO_1_0.md`), con dos precisiones registradas: V3 sigue sin aplicar en `Incidesec_test` (no cambia tablas ni conteos; decisión Q9) y la línea base no implica que el producto esté listo para producción (integraciones reales y riesgos de §12 pendientes).

Siguiente hito (piloto Azure, requiere autorización): crear la clave maestra V7 (paso manual, §8); encender la VM; NSG/proxy sin exponer 9200/55000; usuarios de servicio de solo lectura; escenario 1 (una empresa, Wazuh dedicado: verificación + confirmación del SUPERADMIN o asignación `=*`) y escenario 2 (dos empresas sobre Wazuh compartido con asignación por agente); sondeos reales; apagar la VM. Procedimiento: `docs/despliegue/PROCEDIMIENTO_WAZUH_REAL_AZURE.md` §F.
