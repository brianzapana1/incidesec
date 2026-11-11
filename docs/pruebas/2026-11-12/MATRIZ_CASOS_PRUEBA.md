# Matriz de casos de prueba — Etapa 3, sección 3.6

Fecha: 2026-11-12, preparada el 2026-11-11. Columna **Estado**:
- **EJECUTADO**: corrida real con resultado registrado en `RESUMEN_RESULTADOS.md`.
- **PENDIENTE**: no ejecutado.

Cada caso remite a la clase y al método de prueba existentes en el repositorio.

## 1. Unitarias
Una prueba unitaria aísla una clase. Las dependencias (repositorios, reloj, correo) se sustituyen con Mockito o con objetos en memoria, de modo que no hay PostgreSQL, servidor HTTP ni red. Por eso son rápidas, deterministas y señalan con precisión qué regla falló.

| ID | Componente | Prueba (clase › método) | Qué verifica | Estado |
|---|---|---|---|---|
| U-01 | Autenticación | `AuthServiceTest › claveIncorrectaDa401GenericoYAudita` | Una contraseña incorrecta devuelve un error genérico (no revela si el usuario existe) y queda auditada | EJECUTADO |
| U-02 | Autenticación | `AuthServiceTest › usuarioInexistenteHaceIgualLaComparacionBcryptConHashFicticio` | Mismo costo de tiempo para un usuario inexistente (anti-enumeración) | EJECUTADO |
| U-03 | Fuerza bruta | `LimitadorLoginTest › elTopeGlobalDeLaCuentaFrenaUnAtaqueDistribuidoDesdeMuchasIp` | Límite de intentos por cuenta aunque el ataque venga de muchas IP | EJECUTADO |
| U-04 | CSRF/Origin | `ProteccionCsrfTest › sinOriginNiRefererSeRechaza` | Una petición que modifica sin `Origin` ni `Referer` se rechaza | EJECUTADO |
| U-05 | Riesgo | `RiesgoServiceTest › usaPuntuacionPxIYElNivelDeLaCeldaDelModelo` | Puntuación = probabilidad × impacto; el nivel sale de la celda del modelo 5×5 | EJECUTADO |
| U-06 | Riesgo | `RiesgoServiceTest › sinModeloVigenteDa409` | Sin modelo vigente no se inventa un nivel: 409 | EJECUTADO |
| U-07 | Incidentes | `EstadoIncidenteTest › transicionesProhibidasYNingunEstadoPasaASiMismo` | Ciclo de vida: transiciones no permitidas rechazadas | EJECUTADO |
| U-08 | MFA | `TotpTest › vectoresRfc6238Sha1` | El TOTP coincide con los vectores oficiales del RFC 6238 | EJECUTADO |
| U-09 | MFA | `TotpTest › unPasoYaUsadoNoSeAceptaDeNuevoSoloUnoEstrictamenteMayor` | Un código TOTP no se puede reutilizar | EJECUTADO |
| U-10 | IA | `IaServiceTest › clienteSoloLoopbackYDeshabilitadoPorDefecto` | El cliente de IA solo habla con 127.0.0.1 y nace apagado | EJECUTADO |
| U-11 | IA | `IaServiceTest › decisionExigeMotivoYSalidaSegunElTipo` | Supervisión humana: rechazar o modificar exige motivo | EJECUTADO |
| U-12 | Bootstrap | `BootstrapRunnerTest › staging_seAceptaSoloConSuNombreExacto` | El bootstrap solo escribe en `Incidesec_test` o `incidesec_staging` | EJECUTADO |
| U-13 | Frontend | `src/features/auth/auth.test.tsx`, `rbac.test.tsx` (Vitest) | Formulario de login, mensajes de error y menú según permisos | EJECUTADO |
| U-14 | Frontend | `src/features/mfa/mfa.test.tsx` | Asistente TOTP: códigos de recuperación mostrados una vez y nunca persistidos | EJECUTADO |
| U-15 | Frontend | `src/features/ia/ia.test.tsx` | El panel de IA no presenta un modelo no aprobado como aprobado | EJECUTADO |
| U-16 | IA (Python) | `ia/tests` (pytest) | Pipeline, contrato v1, token obligatorio, modelo corrupto marcado NO DISPONIBLE | EJECUTADO |

## 2. Integración
Una prueba de integración levanta el contexto real de Spring Boot: seguridad, controladores, servicios, JPA y la base PostgreSQL `Incidesec_test`. Prueba que las capas funcionan juntas. `GuardiaBdPruebas` aborta si la base no es exactamente `Incidesec_test`. Cada prueba crea sus propias organizaciones `it-*.example`. **Todas usan datos sintéticos**: ninguna conecta con Postfix, Rspamd ni Wazuh.

| ID | Integración | Prueba | Qué verifica | Estado |
|---|---|---|---|---|
| I-01 | API + BD + seguridad | `AuthIT › loginPorDominioDevuelveTokenYGuardaSoloElHash` | Login real: en la BD solo se guarda el hash del token | EJECUTADO |
| I-02 | HTTP real (Tomcat) | `SesionHttpRealIT › loginEmiteCookiesConAtributosRealesYLaSesionFuncionaSoloConCsrfYOrigen` | Cookie HttpOnly/SameSite real sobre un socket HTTP y CSRF obligatorio | EJECUTADO |
| I-03 | Aislamiento | `EvidenciasIT › unaOrganizacionNoAccedeANiModificaEvidenciasDeOtra` | La organización B recibe 404 sobre los recursos de A | EJECUTADO |
| I-04 | Incidentes | `IncidentesIT › registrarIncidenteDevuelveCodigoEstadoNuevoYGeneraHistorialYAuditoria` | Alta con código `INC-`, historial y auditoría en la BD | EJECUTADO |
| I-05 | Riesgos | `RiesgosIT › modeloYMatrizDevuelven25CeldasConCriteriosYVersion` | Matriz 5×5 completa desde la BD | EJECUTADO |
| I-06 | Evidencias | `EvidenciasIT › registraEvidenciaAsociadaAlIncidenteConHashHistorialYAuditoria` | Archivo privado con SHA-256, historial y auditoría | EJECUTADO |
| I-07 | MFA | `MfaFuncionalIT › loginConTotpNoEmiteSesionAntesYSiDespuesYElMismoCodigoNoSeReutiliza` | Sin el segundo factor no hay sesión; código no reutilizable | EJECUTADO |
| I-08 | Spring ↔ FastAPI (stub) | `IaIT › lectorConMenosPermisosNoVeLoQueVioQuienPidio` | RBAC sobre los resultados de IA guardados | EJECUTADO |
| I-09 | Spring ↔ FastAPI (**proceso Python real**) | `IaPythonRealIT › flujoCompletoConPythonReal`, `asistenteRealResisteInstrucciones`, `caidaDelProcesoPython` | Uvicorn real en 127.0.0.1 con token; modelo de **ensayo sintético** (sus predicciones no significan nada) | EJECUTADO |
| I-10 | Ingesta (simulada) | `ColectorIngestaIT`, `CorreoIngestaIT` | Clave por fuente, normalización e idempotencia con cargas **sintéticas** | EJECUTADO |
| I-11 | Navegador real (E2E) | `frontend/e2e/real.spec.ts` (Playwright + Chromium + backend de laboratorio) | 10 flujos de usuario (ver informe del 2026-11-11) | EJECUTADO 2026-11-11 |
| I-12 | API por colección | Newman, subconjunto (carpetas 1 y 9) | Login, perfil, errores y logout | EJECUTADO 2026-11-11 |
| I-13 | Postfix/Rspamd real | — | Correo real hacia el colector | **PENDIENTE** (no instalado) |
| I-14 | Wazuh real | — | Alerta real de Windows Defender | **PENDIENTE** (no instalado) |

## 3. Regresión
Regresión significa volver a ejecutar las suites completas después de un cambio para comprobar que lo que ya funcionaba sigue funcionando. Cambios recientes que la regresión debe cubrir:
- `3c41393`: perfil staging, `BootstrapRunner`, script de tema fuera de `index.html` y colección Postman;
- la prueba `mfa.test.tsx` estabilizada el 2026-11-11.

| ID | Área | Suite reejecutada después del cambio | Estado |
|---|---|---|---|
| R-01 | Login, sesiones, CSRF, MFA, permisos, incidentes, evidencias, riesgos, IA (backend) | `mvn -B -ntp verify -Pintegracion` (unitarias + integración completas) | ver `RESUMEN_RESULTADOS.md` |
| R-02 | Frontend completo | `pnpm test` (Vitest) | ver `RESUMEN_RESULTADOS.md` |
| R-03 | Tema e idioma tras mover el script (`3c41393`) | `e2e/humo.spec.ts` | EJECUTADO 2026-11-11 (4/4) |
| R-04 | Bootstrap tras aceptar `incidesec_staging` | `BootstrapRunnerTest` (4) dentro de R-01 | ver resumen |
| R-05 | JAR ejecutable y arranque | `EmpaquetadoIT` + `probar-arranque.ps1` | EJECUTADO 2026-11-11 |

## 4. Usabilidad
| ID | Tarea (GUIA_EVALUADORES.md) | Métrica | Estado |
|---|---|---|---|
| S-01..S-10 | Recorrido de 10 tareas | Tiempo por tarea, tarea completada sin ayuda (sí/no), errores observados | **PENDIENTE**: no hay participantes registrados |
| S-11 | Cuestionario SUS (10 ítems) | Puntaje 0–100 por participante y promedio | **PENDIENTE** |

Las pruebas E2E automatizadas **no** son pruebas de usabilidad: comprueban que el sistema funciona, no si a una persona le resulta fácil de usar.
