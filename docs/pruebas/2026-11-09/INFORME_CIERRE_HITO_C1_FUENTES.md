# Informe de cierre del hito C1: fuentes de integración

Fecha: 2026-11-09 · Base de git: `36c9a1b` · Commit de C1: **pendiente** (su hash se registrará al commitear; no se escribe aquí) · Estado: **IMPLEMENTADO y PROBADO (automatizado)**; **NO VALIDADO** (sin Postman ejecutada, sin navegador, sin criterio académico confirmado).

## 1. Alcance
Configuración de las fuentes autorizadas de señales por organización (`CORREO`, `WAZUH`, `API`): alta, consulta, listado con filtros, actualización de fuentes inactivas, activación y desactivación. Sin recepción ni consulta de señales. **C2 a C5: no implementados.** Sin cambios de esquema ni de dependencias.

## 2. Archivos
**Código nuevo** (`backend/src/main/java/com/incidesec/backend/integraciones/`):
- `web/FuenteController.java`
- `web/dto/FuentesDtos.java`
- `servicio/FuenteService.java`
- `servicio/FuenteValidador.java`
- `repositorio/FuenteRepositorio.java`

**Pruebas nuevas** (`backend/src/test/java/com/incidesec/backend/integraciones/`):
- `FuenteValidadorTest.java` (unitaria, 7 pruebas)
- `FuentesIT.java` (integración, 7 pruebas)

**Código modificado:**
- `backend/src/main/java/com/incidesec/backend/seguridad/Permisos.java`: `FUENTES_LEER` y `FUENTES_GESTIONAR`; catálogo de 20 a 22.
- `backend/src/test/java/com/incidesec/backend/seguridad/PermisosCatalogoTest.java`: cifra 20 → 22.
- `backend/src/test/java/com/incidesec/backend/seguridad/SeguridadPoliticaIT.java`: catálogo 20 → 22; ADMIN sin permisos de seguridad 18 → 20; `/api/admin/permisos` 20 → 22.

**Documentación y colección** (este hito):
- `docs/arquitectura/GUIA_COMPLETA_MODULO_INTEGRACIONES.md` (nueva, según la plantilla).
- `backend/postman/IncideSec.postman_collection.json`: carpeta `8h. Integraciones - fuentes` (17 peticiones) antes de `9. Logout`; variables vacías `fuenteId`, `fuenteClave` y `fuenteIncompletaId`. Solo se añadieron líneas (34 inserciones, 0 borrados).
- `backend/postman/README.md`: recuento 183 peticiones en 19 carpetas.
- `docs/pruebas/GUIA_POSTMAN_WINDOWS.md`: §4.10 nueva y filas de §5.1.
- `docs/estado/ESTADO_ACTUAL.md`, `docs/estado/DECISIONES_TECNICAS.md` (D116 a D121), `docs/estado/PLAN_TRABAJO_PENDIENTE.md`, `docs/academico/MATRIZ_TRAZABILIDAD.md`.
- Corrección de cifras de catálogo: `docs/arquitectura/GUIA_COMPLETA_RBAC_PERMISOS.md`, `docs/arquitectura/GUIA_COMPLETA_MODULO_SEGURIDAD.md` (una línea), `docs/arquitectura/GUIA_COMPLETA_MODULO_RIESGOS.md` (una línea).
- Este informe.

No se modificaron: `docs/academico/REFERENCIA_ACADEMICA_INCIDESEC.md`, el documento Word, `CLAUDE.md` (no hay regla permanente nueva), ni la plantilla.

## 3. Endpoints
Base `/api/integraciones/fuentes`. La organización sale de la sesión. Sin token: 401. Sin permiso: 403.

| Método y ruta | Permiso | Respuestas |
|---|---|---|
| `GET /` (filtros `tipo`, `activa`) | `FUENTES_LEER` | 200; 400 `FUENTE_INVALIDA` |
| `GET /{id}` | `FUENTES_LEER` | 200; 404 `NO_ENCONTRADO` |
| `POST /` | `FUENTES_GESTIONAR` | 201; 400 `FUENTE_INVALIDA`; 409 `FUENTE_DUPLICADA` |
| `PUT /{id}` | `FUENTES_GESTIONAR` | 200; 400; 404; 409 `FUENTE_ACTIVA` |
| `POST /{id}/activar` | `FUENTES_GESTIONAR` | 200; 404; 409 `FUENTE_INCOMPLETA` con `motivos[]` |
| `POST /{id}/desactivar` | `FUENTES_GESTIONAR` | 200; 404 |

La respuesta no incluye `referenciaSecreto`; incluye `tieneReferenciaSecreto`. Auditoría: `FUENTE_CREADA`, `FUENTE_ACTUALIZADA`, `FUENTE_ACTIVADA` y `FUENTE_DESACTIVADA` (entidad `fuente_integracion`).

## 4. Reglas de negocio (decisiones D116 a D121)
- `CORREO` solo `PUSH`; `WAZUH` solo `PULL`; `API` ambos.
- `PULL` exige `intervaloSegundos` entre 30 y 86400; `PUSH` no admite intervalo.
- Configuración no secreta: máximo 8192 bytes UTF-8 y profundidad 5; se rechazan claves con apariencia de secreto y URL con credenciales.
- `endpointPublico`: solo `http` o `https`, sin credenciales, consulta ni fragmento.
- `referenciaSecreto`: solo un identificador (`[A-Za-z0-9_./:-]`, máximo 250). El valor del secreto nunca se guarda.
- Toda fuente nace inactiva. Activar exige la referencia y, si es PULL, endpoint e intervalo. Una fuente activa no se edita.
- Sin `DELETE`, sin borrado lógico y sin paginación en C1.

## 5. Resultados de pruebas (comunicados por el agente principal; el documentador no los reejecutó)

| Comando / verificación | Resultado | Fecha |
|---|---|---|
| `mvn -B -ntp test` (unitarias) | OK. Incluye `FuenteValidadorTest` (7). Cifra total no comunicada | 2026-11-09 |
| `mvn -B -ntp verify -Pintegracion` contra `Incidesec_test` | **248 pruebas, 0 fallos.** Incluye `FuentesIT` 7/7, `EmpaquetadoIT` 3/3 y `FlywayMigracionesIT` 5/5 | 2026-11-09 |
| `backend\scripts\probar-arranque.ps1 -Puerto 18080` | **ARRANQUE VERIFICADO**: proceso vivo, HTTP 401 en los endpoints sondeados. `/api/integraciones/fuentes` no estaba entre ellos | 2026-11-09 |
| Postman `8h` | **NO EJECUTADA** (colección preparada) | — |
| Navegador / E2E | **NO EJECUTADO** (C1 no tiene interfaz) | — |

La suite de integración no incluye pruebas de red salientes, paginación, concurrencia de actualización o activación, ni auditoría antes y después.

## 6. Auditoría (`auditor-incidesec`, lectura estática)
- Sin hallazgos de aislamiento entre organizaciones, autorización, inyección SQL, secretos ni condiciones de carrera.
- Corregidos durante el hito (según el agente principal): pruebas desactualizadas, regex con DOTALL y términos en español, tamaño en bytes UTF-8, validaciones fuera del `try`, y pruebas adicionales (`activa=`, asignación masiva).
- **Pendientes registrados:**
  1. SSRF por `endpointPublico`: acepta `localhost`, IP privadas, `169.254.169.254` y `http` sin cifrar; no resuelve DNS ni controla redirecciones. Bajo en C1; **Medio cuando C4 haga la petición**. Antes de C4: resolver el host al conectar, rechazar loopback, link-local y privadas, no seguir redirecciones, timeouts y `https` fuera de pruebas.
  2. Auditoría sin valores antes y después.
  3. Sin límite de tamaño de cuerpo específico para `/api/integraciones/**`.
  4. Secretos como valor de cadena (no como clave ni URL) no detectados: limitación de diseño.
  5. Sin prueba unitaria de `FuenteService`.
  6. Invariantes (activa exige referencia; PUSH sin intervalo; intervalo máximo; modo por tipo) solo en la aplicación. El esquema solo tiene CHECK de `tipo`, `modo`, intervalo mínimo 30 y otras restricciones básicas. Añadir CHECK requiere migración aprobada.
  7. Operativo: `FUENTES_*` solo llegan a los ADMIN al ejecutar el bootstrap. No se ejecutó bootstrap en ninguna base.

## 7. Discrepancias código ↔ documentos (detectadas por el documentador)
1. **Catálogo de permisos.** Los documentos decían 18. El código ya tenía 20 antes de C1 (`SEGURIDAD_LEER` y `SEGURIDAD_CONFIGURAR` ya estaban en `Permisos.java`) y tiene 22 con C1 (`Map.entry` cuenta 22). Corregido en ESTADO §4, en la guía RBAC (§4 y notas), en la guía de seguridad (una línea), en la guía de riesgos (una línea) y en la guía de Postman (§4.10 y una línea). **Sin corregir (historial de hitos o decisiones):** `DECISIONES_TECNICAS` D57 y D75; `GUIA_COMPLETA_MODULO_EVIDENCIAS` línea 260 («catálogo de 18 entradas»); `GUIA_COMPLETA_MODULO_ORGANIZACION` línea 150; `GUIA_COMPLETA_FRONTEND` línea 204 («PERM (18 códigos exactos)»: POR VERIFICAR, porque `permisos.ts` contiene `SEGURIDAD_*` y no `FUENTES_*`); informes de hitos anteriores (`INFORME_RBAC_PERMISOS_Y_RIESGOS_UI.md`) y `PROCEDIMIENTO_RESPALDO_Y_PERMISOS_LABORATORIO.md` (cifras de ADMIN de 18, válidas en su momento).
2. **Historial de commits.** ESTADO §9 decía que M8 y Flyway estaban sin commit. `git log` muestra `c8f47cd` (M8), `7bcdeff` (Flyway) y `36c9a1b` (documentación). Corregido. Último commit: `36c9a1b`.
3. **Número de tablas.** `V1__esquema_integrado_39_tablas.sql` lleva «39» en el nombre; `CLAUDE.md` y D2 dicen 34. Discrepancia previa, ya registrada en ESTADO §10 (auditor A2). No se modificó.
4. **Interfaz.** `frontend/src/i18n/locales/es.ts` y `en.ts` no tienen etiquetas para `FUENTES_*`. Se muestra el código del permiso. C1 no toca el frontend.
5. **Pruebas de integración.** `FuentesIT` no declara `@Tag` en su clase; hereda la etiqueta `integration` de `IntegracionBase`, donde sí está. Se ejecutó dentro de `verify -Pintegracion` (POR VERIFICAR en el informe de Surefire/Failsafe).
6. **Postman.** La colección y `ESTADO` dicen que la carpeta necesita permisos que el ADMIN de laboratorio hoy no tiene. Documentado como precondición.

## 8. Partes técnicas que el agente principal debe verificar
- **JSON de la colección no validado con parser.** El documentador no puede ejecutar herramientas fuera de `git` de solo lectura. Se revisó el balance de llaves a mano. Validar con `JSON.parse` o Newman antes de importar.
- **Regex de claves secretas.** `CLAVE_SECRETA` busca subcadenas (`clave`, `sesion`, `token`, etc.) en cualquier posición de la clave. Puede rechazar nombres legítimos como `sesionesMaximas` o `claveAcceso`. Es un comportamiento deliberado, pero conviene confirmarlo.
- **Código de error de validación de DTO** en `POST /api/integraciones/fuentes` (400 por `@Valid`): depende de `GlobalExceptionHandler`. No se comprobó en una prueba específica de C1.
- **Creación concurrente** (`creacionConcurrenteConLaMismaClaveSoloCreaUna`): depende de que el índice único se traduzca a `DuplicateKeyException`. Pasó en la ejecución comunicada.
- **Activar una fuente ya activa** responde 200 sin auditoría nueva (decisión implícita en el código; no está en D116 a D121).

## 9. Límites del documentador en este hito
- No se modificó código Java, Python, TypeScript ni SQL. No se ejecutaron Maven, Postman, Newman ni scripts. No se tocó PostgreSQL. No se hizo commit.
- No se escribieron contraseñas, tokens ni secretos. Las referencias de ejemplo (`lab/wazuh/api`) son identificadores.
- Este informe se escribió porque CLAUDE.md exige un informe en `docs/pruebas/<fecha>/` para cada hito. Sus cifras proceden de lo comunicado; no se han reejecutado.

## 10. Siguiente paso
1. Validar el JSON de la colección con un parser y revisar los Markdown afectados.
2. Commit de C1 (código, pruebas, auditoría y documentación verificados), sin `.postman/`, `postman/` ni `INCIDESEC_SEGURIDAD_MIGRACION_Y_DICCIONARIO/`. Registrar el hash.
3. Decidir si se autoriza el bootstrap en `Incidesec_test` para `FUENTES_*` y ejecutar la carpeta `8h` en Postman.
4. Confirmar el alcance de C2 en `docs/estado/PLAN_TRABAJO_PENDIENTE.md` §3 (no está descrito en la documentación existente).
5. Decidir la protección SSRF antes de C4.
