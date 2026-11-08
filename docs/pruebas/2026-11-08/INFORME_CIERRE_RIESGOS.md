# Informe de cierre — módulo de riesgos (RF-07, RF-08) y corrección de sesiones

Fecha: 2026-11-08 · Commits del módulo: `57b96b0` (implementación) y `7dfb4be` (documentación). Las correcciones de cierre descritas aquí están **sin commit** (árbol de trabajo); su hash se registrará al commitear.
Base de integración: `Incidesec_test` (única base de pruebas). Nunca `incidesec_dev`.
Guía del módulo: `docs/arquitectura/GUIA_COMPLETA_MODULO_RIESGOS.md`. Informe previo a las correcciones: `docs/pruebas/2026-11-08/INFORME_MODULO_RIESGOS.md` (superado en sus cifras).

---

## 1. Resumen

| Concepto | Estado |
|---|---|
| Implementado | Sí: 6 endpoints `/api/riesgos`, acceso JDBC, auditoría `RIESGO_EVALUADO`, historial inmutable por trigger, listado por nivel con `REPEATABLE_READ`. |
| Probado (automatizado) | Sí: `RiesgoServiceTest` 13/13, `RiesgosIT` 19/19 (suite completa), suite completa de integración 125/0 y unitarias 151/0 tras las correcciones. |
| Validado | **No.** Faltan: ejecutar y registrar la colección Postman `8d`, HTTP real del módulo, modelo real cargado (SQL preparado, no ejecutado), permisos `RIESGOS_*` asignados por bootstrap y umbrales aprobados. |
| Corrección de sesiones (`InactividadRealIT`) | Causa identificada y corregida. Probada con prueba de regresión determinista y ejecuciones de la suite. |

---

## 2. Comandos y resultados (2026-11-08, ejecutados por `pruebas-incidesec`)

| Comando (desde `backend/`) | Resultado | Fichero de evidencia |
|---|---|---|
| `mvn -B -ntp test` | **151** ejecutadas, 0 fallos, 0 errores, 0 omitidas | `docs/pruebas/2026-11-08/reportes/cierre-riesgos/consola/unit-mvn-test.txt` |
| `mvn -B -ntp verify -Pintegracion` (suite completa, `Incidesec_test`) | **125** ejecutadas, 0 fallos, 0 errores, 0 omitidas | `docs/pruebas/2026-11-08/reportes/cierre-riesgos/consola/integracion-completa.txt` |
| `InactividadRealIT` repetida 3 veces aislada | 3/3 correctas | `docs/pruebas/2026-11-08/reportes/cierre-riesgos/consola/InactividadRealIT-rep1.txt`, `-rep2.txt`, `-rep3.txt` |

Comando exacto de las tres repeticiones aisladas: POR VERIFICAR (los ficheros de consola existen; el comando no consta en los hechos).

Desglose de la suite completa de integración (consola, `Tests run` por clase, todas con 0 fallos y 0 errores):

| Clase | Ejecutadas |
|---|---|
| `RiesgosIT` | 19 |
| `IncidentesIT` | 16 |
| `AdminIT` | 16 |
| `AuditoriaBootstrapIT` | 9 |
| `AuthIT` | 22 |
| `FuerzaBrutaIT` | 6 |
| `MfaDisponibilidadIT` | 4 |
| `PoliticaPrivilegiosIT` | 13 |
| `RolesAuditoriaIT` | 12 |
| `SesionesIT` | 6 |
| `BackendApplicationIT` | 1 |
| `InactividadRealIT` | 1 |
| **Total** | **125** |

Unitarias relevantes del cierre: `RiesgoServiceTest` 13, `EmisorSesionTest` 1 (regresión), `PermisosCatalogoTest` 1.

Reportes antiguos: `docs/pruebas/2026-11-08/reportes/riesgos/` contiene `RiesgoServiceTest` (13) y `RiesgosIT` (**15**) de la ejecución **anterior** a las correcciones, y un `failsafe-summary.xml` de esa misma época. No usar esas cifras como vigentes.

No se ha hecho una búsqueda de tokens o contraseñas en los ficheros de `cierre-riesgos/`: POR VERIFICAR antes de versionarlos.

---

## 3. Causa y corrección de `InactividadRealIT`

**Síntoma (2026-11-08, suite completa de 118):** `InactividadRealIT.sinUsoLaSesionVenceYConUsoSeMantieneViva` devolvía 401 en lugar de 200 a 1,3 s, con ventana de inactividad de 2 s.

**Causa raíz:** `TokenService.emitir` trunca el instante de emisión a segundos (`Instant.now().truncatedTo(ChronoUnit.SECONDS)`). `EmisorSesion.emitir` calculaba la expiración inicial de la sesión desde ese valor truncado (`sesionService.expiracionInicial(...)` con `emitidoAt`). La ventana de inactividad quedaba recortada hasta 1 s según la fracción de segundo del login. Con una ventana de 2 s la prueba fallaba de forma dependiente del reloj. En producción (1800 s) el efecto es menor de 1 s.

**Corrección:** `EmisorSesion.emitir` usa `Instant.now()` (línea 38: `sesionService.expiracionInicial(Instant.now(), token.expiraAt())`). El techo absoluto (`exp` del JWT) no cambia: `SesionService.expiracionInicial` devuelve el mínimo entre `ahora + inactividad` y el techo. Decisión D38 en `docs/estado/DECISIONES_TECNICAS.md`.

**Evidencia:**
- Regresión determinista `EmisorSesionTest` (1 test): falla sin la corrección y pasa con ella. Verificado con `git stash`. Limitación: la aserción solo comprueba la cota inferior (`expira_at >= instante real + inactividad`), y discrimina cuando la fracción de segundo del instante no es cero; con fracción exactamente cero el test pasaría también sin la corrección.
- La lógica de ventana deslizante ya tenía pruebas deterministas con fechas fijas en `SesionServiceTest`.
- `InactividadRealIT` sigue usando tiempo real (ventana de 2 s y esperas de 1,3 s). No se aumentaron los tiempos ni se usó reloj inyectable (habría exigido tocar varias clases). Queda sensibilidad residual en máquinas muy lentas (retraso > 0,7 s).
- Cuatro ejecuciones correctas de `InactividadRealIT` (3 aisladas y 1 en la suite completa) no prueban por sí solas que el defecto esté eliminado; la evidencia determinante es `EmisorSesionTest`.

---

## 4. Cambios de código del cierre (resumen)

| Cambio | Dónde | Efecto | Prueba |
|---|---|---|---|
| Expiración inicial desde `Instant.now()` | `seguridad/servicio/EmisorSesion.java` | Corrige la ventana recortada | `EmisorSesionTest` |
| `spring.jackson.deserialization.accept-float-as-int=false` | `backend/src/main/resources/application.properties` | Decimal en campo entero → 400 (antes se truncaba: `2.5` → `2`). Efecto global: también `1.0` en campo entero → 400. Único DTO con campos numéricos de entrada: `EvaluarRequest` | `RiesgosIT.cuerposYParametrosMalformadosDan400` (decimal 2.5 → 400; el test comprueba el estado HTTP, no el código de error) |
| `REPEATABLE_READ` en `historial` y `porNivel` | `riesgos/servicio/RiesgoService.java` | Lista y total salen de la misma instantánea | Sin prueba de concurrencia |
| Pruebas nuevas en `RiesgosIT` (15 → 19) | `riesgos/RiesgosIT.java` | Tipos erróneos, JSON mal formado, UUID mal formado, nivel en minúsculas (`nivel=alto` → 400), paginación inválida, incidente eliminado (404 y excluido de `porNivel`), paginación del historial, incidente sin evaluación fuera de `porNivel` | `RiesgosIT` 19/19 |
| Catálogo de permisos | `PermisosCatalogoTest` | `CATALOGO` incluye `RIESGOS_LEER` y `RIESGOS_EVALUAR` | `PermisosCatalogoTest` 1/1 |
| Colección Postman | `backend/postman/IncideSec.postman_collection.json` | Carpeta `8d` con 18 peticiones (se añadió "Probabilidad decimal 2.5 (400)"); 99 peticiones en 12 carpetas | Estructura leída; **no ejecutada** |

---

## 5. Hallazgos por severidad y esfuerzo

La severidad y el esfuerzo se toman de la clasificación de la fase 6. Donde la clasificación no la indica, se marca "no consta". El esfuerzo es una estimación del documentador, no un dato medido.

| Id | Hallazgo | Severidad | Esfuerzo (estimado) | Estado | Acción pendiente |
|---|---|---|---|---|---|
| (a) | `TRUNCATE` sobre `evaluaciones_riesgo` no lo cubre el trigger | MEDIA | Bajo | **Pendiente**: `backend/sql/riesgos/R06_proteger_evaluaciones_truncate_PROPUESTA.sql` preparado, no ejecutado | Aprobación y respaldo. Los privilegios mínimos (`backend/sql/privilegios_minimos_aplicacion.sql`) tampoco están aplicados |
| (b) | Idempotencia: un doble envío crea dos evaluaciones | MEDIA | Medio | **Pendiente de decisión de producto** (aceptado como riesgo residual en la guía) | Recomendación: cabecera `Idempotency-Key` opcional con ventana de deduplicación, o confirmación en el frontend |
| (c) | Se permite evaluar incidentes `CERRADO` o `FALSO_POSITIVO` | No consta | Bajo (estimación: comprobación de estado en `bloquearIncidente` y 409) | **Propuesta no implementada**. Preferencia preliminar del usuario: conservar evaluaciones históricas y exigir reapertura antes de una nueva evaluación (implicaría 409 `INCIDENTE_CERRADO` en `POST .../evaluaciones`) | Aprobación explícita |
| (d) | Coherencia entre lista y total en consultas paginadas | No consta | — | **Corregido**: `REPEATABLE_READ` (D40). Sin prueba de concurrencia | — |
| (e) | `RiesgoRepositorio` y `RiesgoService` importan DTO de `web/dto` | BAJA | Medio | No corregido. `IncidenteService` hace lo mismo con sus DTO | Decidir si se separa la capa |
| (f) | JSON mal formado y tipos inválidos en la entrada | No consta | — | **Verificado** con pruebas (400). **Corregido** el decimal (D39) | Confirmar el código de error del decimal (POR VERIFICAR) |
| (g) | Incidentes eliminados lógicamente | No consta | — | **Verificado** con prueba: 404 y excluidos de `porNivel` | — |
| H1 | `BootstrapRunner` compara con `incidesec.bootstrap.bd-permitida`, configurable (`INCIDESEC_BOOTSTRAP_BD_PERMITIDA`) | ALTO | Medio (estimación) | **No modificado**. Intencional para producción futura (`docs/arquitectura/GUIA_ARRANQUE_LOCAL.md` §3.13), pero permite escribir en otra base si se configura mal. `iniciar-laboratorio.ps1` no la define | Decidir: constante `Incidesec_test` como en `PerfilTestGuard`, o mantener configurable |
| M1 | `iniciar-laboratorio.ps1` usa `-notmatch` (no distingue mayúsculas); `VerificarEsquema.java` usa `equals` | Menor | Bajo | Abierto | Igualar a `equals` |
| M2 | `SeguridadProperties` no valida `ttl` ni inactividad > 0 | Menor | Bajo | Abierto | Validación en la propiedad |
| M3 | `EmisorSesionTest` solo comprueba la cota inferior | Menor | Bajo | Abierto (limitación documentada en §3) | Añadir cota superior si se decide |
| M4 | Fixture de `RiesgosIT` con prioridad fija | Menor | Bajo | Abierto | — |
| M5 | Sin pruebas de concurrencia (`FOR UPDATE`, `REPEATABLE_READ`) | Menor | Medio (estimación) | Abierto | Pruebas con hilos reales |

Hallazgos del auditor (numeración de `GUIA_COMPLETA_MODULO_RIESGOS.md` §14) que no aparecen arriba:

| # | Estado |
|---|---|
| 1 Permiso doble en `porNivel` | Corregido (`RIESGOS_LEER` y `INCIDENTES_LEER`) |
| 2 Concurrencia en evaluaciones | Corregido en código (`FOR UPDATE`, `clock_timestamp()`); sin prueba de carrera |
| 3 Modelo ambiguo | Corregido (`MODELO_AMBIGUO`) |
| 4 Bootstrap y permisos `RIESGOS_*` | Pendiente de autorización (ver `backend/sql/riesgos/README.md` §B) |
| 8 Justificación solo de controles | Corregido (`trim()` y 400) |
| 9 Código de incoherencia | Corregido (`MODELO_INCOHERENTE`) |
| 11 Idempotencia | Ver (b) |
| 12 Estados finales | Ver (c) |
| 13 Entidad de auditoría `evaluacion_riesgo` sin modelo ni versión | Pendiente (nombre de entidad a decidir) |
| 14 Capas | Ver (e) |
| 16 `JSON.readTree` sin captura | Pendiente: un criterio JSON corrupto podría dar 500. Revisar si (f) lo cubre (POR VERIFICAR) |

Los hallazgos 7 y 15 no constan en la lista del auditor (POR VERIFICAR).

---

## 6. Estado de los artefactos de riesgos

- **SQL (`backend/sql/riesgos/`)**: R01 (carga sin activar), R02 (activación), R03 (verificación), R04 (`R04_retirar_modelo_no_usado.sql`, retiro de versión no usada), R05 (permisos), R06 (propuesta anti-`TRUNCATE`) y `README.md`. Todos los que escriben comprueban `current_database() = 'Incidesec_test'`. **Ninguno ejecutado. Ninguno probado contra PostgreSQL** (`psql` no está instalado en el equipo de trabajo). La tabla `configuracion_organizacion` que usa R04 existe en `docs/IncideSec_Esquema_Completo_34_Tablas.sql`.
- **Distribución de niveles de la propuesta** (verificada a mano): BAJO 8, MEDIO 7, ALTO 7, CRÍTICO 3. Alternativa B (CRÍTICO ≥ 15): 6 celdas CRÍTICO, 4 ALTO. **Propuesta no aprobada** (`docs/academico/PROPUESTA_MODELO_RIESGO.md`).
- **Permisos**: `BootstrapService` es idempotente: inserta en `permisos` los códigos del catálogo que faltan y asigna todo el catálogo al rol ADMIN con `ON CONFLICT DO NOTHING` (verificado por lectura del código). Un ADMIN ya existente no recibe `RIESGOS_*` hasta repetir el bootstrap, con autorización explícita. No ejecutado en esta sesión.
- **Postman `8d`**: 18 peticiones. **No ejecutada** en Postman ni en Newman. Sin evidencia en `docs/pruebas/2026-11-08/postman/`. El usuario debe reimportar la colección (Postman no se sincroniza solo). Precondiciones: bootstrap con `RIESGOS_*` y modelo vigente de 25 celdas en la organización A; ejecutar `8b` antes para fijar `incidenteId`.
- **Informe manual del usuario**: el usuario informó de pruebas manuales de incidentes con Postman, sin resultados ni capturas. No se cuentan como evidencia.

---

## 7. Qué no se probó

- Colección Postman de riesgos (`8d`): no ejecutada.
- HTTP real del módulo de riesgos con el servidor arrancado.
- Concurrencia con hilos reales (serialización por `FOR UPDATE` y `REPEATABLE_READ`: código, no prueba).
- Umbrales del nivel: no hay criterio aprobado que contrastar.
- Modelo real cargado en ninguna organización.
- Bootstrap de `RIESGOS_*` sobre `Incidesec_test`.
- SQL de `backend/sql/riesgos/` contra PostgreSQL.
- `TRUNCATE` sobre `evaluaciones_riesgo` (R06 no aplicado).
- Casos de 26 celdas: imposibles por la clave primaria y los `CHECK` de 1 a 5 según el esquema.

---

## 8. Acciones pendientes de aprobación explícita

1. Aprobar umbrales y criterios (`docs/academico/PROPUESTA_MODELO_RIESGO.md`, §6; decidir entre propuesta principal CRÍTICO ≥ 17 y alternativa B CRÍTICO ≥ 15), con calibración entre evaluadores.
2. Autorizar `.\scripts\iniciar.cmd lab -Bootstrap` en `Incidesec_test` para asignar `RIESGOS_*` e `INCIDENTES_*` a los ADMIN.
3. Aprobar la carga del modelo (R01, R03, R02, R05) con respaldo previo de `Incidesec_test` (`backend/sql/README.md`, paso 2).
4. Aprobar R06 (`TRUNCATE`) y los privilegios mínimos.
5. Decidir sobre evaluar incidentes `CERRADO` o `FALSO_POSITIVO` (c).
6. Decidir sobre idempotencia (b).
7. Decidir sobre H1 (`BootstrapRunner`).
8. Reimportar la colección, ejecutar `8d` y guardar resumen en `docs/pruebas/2026-11-08/postman/` sin tokens.
9. Decidir sobre la capa de DTO (e) y la entidad de auditoría (13).
