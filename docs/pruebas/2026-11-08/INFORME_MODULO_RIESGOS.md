# Informe de pruebas — módulo de riesgos (RF-07 y RF-08)

Fecha: 2026-11-08 · Commit de referencia: `34c9c48` (HEAD al redactar). El código del módulo (`backend/src/main/java/com/incidesec/backend/riesgos/`, `backend/src/test/java/com/incidesec/backend/riesgos/`) **no está commiteado**. Base de integración: `Incidesec_test`. Nunca `incidesec_dev`.

Guía del módulo: `docs/arquitectura/GUIA_COMPLETA_MODULO_RIESGOS.md`.

> **Estado: superado en sus cifras.** Este informe describe el estado previo a las correcciones del cierre (2026-11-08). Los resultados vigentes (unitarias 151, integración 125, `RiesgosIT` 19, causa de `InactividadRealIT`) están en `docs/pruebas/2026-11-08/INFORME_CIERRE_RIESGOS.md`.

---

## 1. Resumen

| Concepto | Estado |
|---|---|
| Implementado | Sí: 6 endpoints `/api/riesgos`, modelo JDBC, auditoría, historial inmutable por trigger. |
| Probado (automatizado) | Sí: 13 unitarias de `RiesgoServiceTest` y 15 de integración de `RiesgosIT`, ejecutadas el 2026-11-08 con resultado favorable. |
| Validado | **No.** Falta ejecutar la colección Postman `8d`, hacer HTTP real con el servidor, y aprobar los umbrales del modelo. |
| Suite completa de integración tras las correcciones de auditoría | **No ejecutada** (pendiente). |

## 2. Alcance del informe

- Endpoints `/api/riesgos`: modelo, matriz, evaluar, evaluación vigente, historial, incidentes por nivel.
- Reglas: modelo vigente (incluida la ambigüedad), matriz de 25 celdas, nivel leído de la BD, `R = P × I` contrastado, justificación obligatoria, bloqueo del incidente, auditoría `RIESGO_EVALUADO`, aislamiento por organización, historial inmutable.
- No incluido: pruebas de carga, de concurrencia con hilos, de usabilidad ni de HTTP real.

## 3. Comandos y resultados (2026-11-08)

| Comando (desde `backend/`) | Resultado registrado | Fuente |
|---|---|---|
| `mvn -B -ntp test` | **149** ejecutadas, 0 fallos, 0 errores (136 anteriores + 13 de `RiesgoServiceTest`) | Cifras comunicadas por Claude principal; el resultado de `RiesgoServiceTest` no tiene fichero guardado (ver §9) |
| Ejecución dirigida de `RiesgosIT` contra `Incidesec_test` (comando exacto POR VERIFICAR) | `RiesgosIT`: **15/15** pasan | Cifra comunicada; sin fichero guardado |
| Ejecución dirigida de `IncidentesIT` | **16/16** pasan | `docs/pruebas/2026-11-08/reportes/com.incidesec.backend.incidentes.IncidentesIT.txt` (`Tests run: 16, Failures: 0, Errors: 0, Skipped: 0`) |
| `mvn -B -ntp verify -Pintegracion` (suite completa de integración, **antes** de las correcciones de auditoría) | **118** ejecutadas, **1 fallo** preexistente (ver §5) | Cifra comunicada; sin fichero guardado |

Los datos de `RiesgoServiceTest` (13) y `RiesgosIT` (15) se contaron también en el código (`@Test`).

## 4. Casos verificados por las pruebas automatizadas

### 4.1 Unitarias (`RiesgoServiceTest`, 13)

`usaPuntuacionPxIYElNivelDeLaCeldaDelModelo`, `limitesUnoYCincoSonValidos`, `incidenteInexistenteOAjenoDa404SinEscribir`, `sinModeloVigenteDa409`, `celdaFaltanteDa409ModeloIncompleto`, `matrizConMenosDe25CeldasDa409`, `masDeUnModeloVigenteDa409Ambiguo`, `justificacionSoloConControlesDa400SinEscribir`, `matrizCompletaDevuelve25Celdas`, `celdaConValorIncoherenteSeRechaza`, `historialYVigenteExigenIncidenteDeLaOrganizacion`, `vigenteSinEvaluacionDa404NoEvaluado`, `filtroDeNivelYPaginacionInvalidosDan400`.

### 4.2 Integración (`RiesgosIT`, 15)

`sinTokenDa401YSinPermisoDa403`, `sinModeloVigenteDa409`, `modeloYMatrizDevuelven25CeldasConCriteriosYVersion`, `modeloIncompletoSeRechazaEnMatrizYEvaluacion`, `consultaPorNivelExigeRiesgosLeerEIncidentesLeer`, `dosModelosVigentesDan409Ambiguo`, `justificacionSoloConControlesDa400`, `modeloNoVigenteNoSeUsa`, `evaluarGuardaPuntuacionNivelEvaluadorJustificacionAuditoriaYVersion`, `elNivelSaleDeLaBDNoDeJava`, `limitesValidosEInvalidos`, `reevaluarConservaElHistorialYLaVigenteEsLaUltima`, `elHistorialNoSePuedeModificarNiBorrar`, `incidenteInexistenteOAjenoDa404`, `consultaPorNivelUsaLaEvaluacionVigenteYAislaOrganizaciones`.

El fixture de modelo de estos tests (`≤4 BAJO, ≤9 MEDIO, ≤16 ALTO, resto CRITICO`) es **de prueba**. No es un criterio aprobado.

## 5. Suite completa de integración y fallo preexistente

- Ejecución completa anterior a las correcciones de auditoría: **118** ejecutadas, **1 fallo**.
- Fallo: `com.incidesec.backend.seguridad.InactividadRealIT.sinUsoLaSesionVenceYConUsoSeMantieneViva`. Devuelve **401** en lugar de **200** a 1,3 s, con ventana de inactividad de 2 s.
- Reproducido en un worktree de `34c9c48` **sin** el módulo de riesgos: el fallo no depende de riesgos.
- Causa raíz: **no determinada**. La prueba depende del tiempo (sensible a la carga de la máquina). Pendiente de análisis.
- Estado del registro previo: `docs/estado/ESTADO_ACTUAL.md` §5 registraba 106 de integración con 0 fallos (antes de riesgos). Ese dato queda superado por esta ejecución.

**Discrepancia de recuento (POR VERIFICAR):** 106 (incidentes y seguridad, ESTADO previo) + 15 (`RiesgosIT`) = **121**, no 118. No se ha identificado qué se excluyó en la ejecución de 118. Hay que repetir la suite completa para tener un número fiable.

**La suite completa no se ha vuelto a ejecutar tras las correcciones de auditoría.** Hasta hacerlo, el resultado de integración del módulo es solo el de las ejecuciones dirigidas.

## 6. Hallazgos del auditor (auditor-incidesec, solo lectura, sin ejecutar pruebas) y su estado

| # | Hallazgo | Estado al cierre de este informe |
|---|---|---|
| 1 | Permiso doble en `porNivel` (faltaba `INCIDENTES_LEER`) | **Corregido**: exige `RIESGOS_LEER` y `INCIDENTES_LEER`. Cubierto por `consultaPorNivelExigeRiesgosLeerEIncidentesLeer` |
| 2 | Concurrencia en evaluaciones | **Corregido en código**: `FOR UPDATE` sobre el incidente y `clock_timestamp()`. **Sin prueba de carrera** |
| 3 | Más de un modelo vigente en la organización | **Corregido**: 409 `MODELO_AMBIGUO`. Cubierto por `masDeUnModeloVigenteDa409Ambiguo` y `dosModelosVigentesDan409Ambiguo` |
| 4 | Bootstrap y permisos `RIESGOS_*` para ADMIN existentes | **Pendiente** de autorización de `iniciar-laboratorio.ps1 -Bootstrap` |
| 5 | `TRUNCATE` no cubierto por el trigger de historial | **Pendiente**: privilegios mínimos sin aplicar |
| 6 | No hay alta de modelos | **Aceptado**: los modelos se cargan por SQL aprobado (pendiente) |
| 8 | Justificación formada solo por controles | **Corregido** (`trim()` y 400). Cubierto por `justificacionSoloConControlesDa400` |
| 9 | Código de error para incoherencia celda/valor | **Corregido**: `MODELO_INCOHERENTE`. Cubierto por `celdaConValorIncoherenteSeRechaza` |
| 10 | Lista y total en dos consultas (READ COMMITTED) | **Aceptado** y registrado |
| 11 | Sin idempotencia: un doble envío crea dos evaluaciones | **Aceptado** y registrado |
| 12 | Se permite evaluar incidentes `CERRADO` o `FALSO_POSITIVO` | **Pendiente**: decisión de producto |
| 13 | Entidad de auditoría `evaluacion_riesgo` y motivo sin modelo ni versión | **Pendiente**: decidir nombre de entidad y si el motivo lleva versión |
| 14 | Repositorio y servicio importan DTO de `web/dto` | **Pendiente** (violación de capas en `CLAUDE.md`) |
| 16 | `JSON.readTree` sin captura | **Pendiente**: un criterio JSON corrupto podría dar 500 |

Los hallazgos 7 y 15 no figuran en la lista recibida (POR VERIFICAR).

## 7. Postman

- Carpeta `8d. Riesgos - evaluacion y matriz 5x5` en `backend/postman/IncideSec.postman_collection.json`: **17 peticiones**.
- Colección: **98 peticiones** (antes 81), **12 carpetas** (antes 11). Las solicitudes anteriores no se modificaron.
- **No ejecutada** en Postman ni en Newman. Sin evidencia en `docs/pruebas/2026-11-08/postman/`.
- Precondiciones: bootstrap (permisos `RIESGOS_*`), modelo vigente de 25 celdas en la organización A (SQL aprobado, pendiente), y `8b` antes para fijar `incidenteId`.
- Las peticiones de `8d` usan `accessTokenSinPermisos` y `accessTokenB`, igual que `8c`.
- El usuario debe reimportar o sincronizar la colección ya importada en Postman.

## 8. Qué no se probó

- Postman de riesgos (no ejecutada); HTTP real del módulo.
- Concurrencia con hilos reales (la serialización está en código).
- Casos no cubiertos por las pruebas: tipos erróneos (`"abc"`, `2.5`), UUID mal formado, JSON mal formado, nivel en minúsculas (el código responde 400, sin prueba), incidente eliminado (código filtra `deleted_at`, sin prueba), `TRUNCATE`, `ADMIN` que recibe `RIESGOS_*` tras bootstrap.
- Umbrales del nivel: no hay criterio aprobado que contrastar.
- Suite completa de integración tras las correcciones.

## 9. Discrepancias y datos por verificar

1. **Ficheros de reporte ausentes.** `docs/pruebas/2026-11-08/reportes/` contiene 30 ficheros, ninguno de `RiesgoServiceTest` ni de `RiesgosIT`. Las cifras de estos dos no tienen evidencia guardada en el repositorio. Acción: copiar los `surefire-reports` / `failsafe-reports` de la ejecución, sin tokens ni secretos.
2. **Recuento de integración** 118 frente a 121 esperados (ver §5).
3. **Comando exacto** de la ejecución dirigida de `RiesgosIT` no consta; `-Dit.test=RiesgosIT` es la forma habitual de Failsafe, no comprobada aquí.
4. **Estado de ESTADO_ACTUAL** anterior decía "0 fallos" en integración; el fallo de `InactividadRealIT` lo contradice para la ejecución de 118.

## 10. Evidencias

| Evidencia | Ruta | Estado |
|---|---|---|
| Reporte de `IncidentesIT` | `docs/pruebas/2026-11-08/reportes/com.incidesec.backend.incidentes.IncidentesIT.txt` | Existe |
| Reportes de `RiesgoServiceTest` y `RiesgosIT` | `docs/pruebas/2026-11-08/reportes/` | **Faltan** |
| Suite completa (118) | — | **Faltan** |
| Postman `8d` ejecutada | `docs/pruebas/2026-11-08/postman/` | **Falta** |

Ninguna evidencia contiene tokens ni contraseñas.

## Ejecución final tras las correcciones (2026-11-08, Claude principal)
- `mvn -B -ntp test`: **149** ejecutadas, 0 fallos, 0 errores, 0 omitidas (`RiesgoServiceTest` 13).
- `mvn -B -ntp verify -Pintegracion` (suite completa, `Incidesec_test`): **121** ejecutadas, **1 fallo**, 0 errores, 0 omitidas. `RiesgosIT` 15/15 e `IncidentesIT` 16/16 pasan. Único fallo: `InactividadRealIT.sinUsoLaSesionVenceYConUsoSeMantieneViva:28` (`expected:<200> but was:<401>`), preexistente (reproducido en HEAD `34c9c48` sin `riesgos`); causa raíz no determinada. **No se declara la suite en verde.**
- Se resuelve la discrepancia de recuento: 118 = 106 − 0 + 12 (`RiesgosIT` tenía 12 antes de las correcciones); ahora 121 = 106 + 15.
- Reportes guardados en `docs/pruebas/2026-11-08/reportes/riesgos/` (`RiesgoServiceTest`, `RiesgosIT`, `failsafe-summary.xml`; este último de la ejecución completa).
