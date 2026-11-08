# ESTADO_ACTUAL — IncideSec

Actualizado: 2026-11-08 (reconstruido leyendo el repositorio; se añadieron los módulos de incidentes y de riesgos, con pruebas ejecutadas hoy, ver §5).
Entrega prioritaria: Etapa 3, jueves 2026-11-12 (pruebas unitarias, integración, regresión y usabilidad).

Regla de lectura: "VALIDADO" solo aparece donde hay un informe con una ejecución real citada. "PROBADO" significa pruebas automatizadas ejecutadas con cifras citadas. Los números de seguridad son los del informe del 2026-11-07; los de incidentes se ejecutaron el 2026-11-08 (§5).

## 1. Objetivo
Sistema web de registro, evaluación de riesgo y seguimiento trazable de incidentes tecnológicos de seguridad para MYPES y PYMES bolivianas (proyecto de grado, Ingeniería de Sistemas).

## 2. Arquitectura real (lo que existe en el repositorio)
- Backend: Java 21, Spring Boot 4.1.2, Spring Security + OAuth2 Resource Server (JWT HS256), JPA/Hibernate, PostgreSQL (driver JDBC), Bean Validation, spring-boot-starter-mail. Monolito modular en capas, paquete raíz `com.incidesec.backend.seguridad`.
- Frontend: `frontend/` (React + TypeScript + Vite + pnpm). Solo plantilla inicial (`App.tsx`, `main.tsx`, estilos): **no hay pantallas de IncideSec**.
- IA (Python/FastAPI), Postfix/Rspamd/Wazuh: **no existen en el repositorio** (solo planificados en `CLAUDE.md`).
- Base de datos: esquema integrado de 34 tablas (`docs/IncideSec_Esquema_Completo_34_Tablas.sql`).

## 3. Estructura principal
```
CLAUDE.md                         reglas permanentes (breve)
backend/pom.xml                   dependencias, Surefire (unitarias) y perfil -Pintegracion (Failsafe)
backend/src/main/java/.../seguridad/{config,entidad,repositorio,seguridad,servicio,mfa,web,web/dto}
backend/src/main/resources/       application.properties y application-test.properties
backend/src/main/java/.../incidentes/{entidad,repositorio,servicio,web,web/dto}   módulo de incidentes
backend/src/test/java/            33 archivos de prueba (20 *Test, 11 *IT) + 2 auxiliares (GuardiaBdPruebas, IntegracionBase); incluye 3 de incidentes y 2 de riesgos (`RiesgoServiceTest`, `RiesgosIT`)
backend/scripts/iniciar.cmd|ps1           arranque cotidiano `dev|lab` (dev -> incidesec_dev, lab -> Incidesec_test; secretos DPAPI; sin bootstrap por defecto)
backend/scripts/iniciar-laboratorio.ps1   arranque de laboratorio contra Incidesec_test (lo reutiliza iniciar.ps1)
backend/config/local.example.psd1         plantilla de configuración no sensible (local.psd1 está ignorado por Git)
backend/sql/                      V35 (MFA), rollback y privilegios mínimos: PREPARADOS, no aplicados
backend/tools/VerificarEsquema.java        verificación JDBC de solo lectura
backend/postman/                  colección (98 peticiones en 12 carpetas) y entorno sin secretos
docs/{estado,arquitectura,pruebas}/        documentación viva
frontend/                         plantilla Vite
```

## 4. Módulos y estado
Leyenda: DISEÑADO · IMPLEMENTADO · PROBADO · VALIDADO · PENDIENTE.

| Módulo | Estado | Evidencia |
|---|---|---|
| Autenticación (login, perfil, logout) | VALIDADO | informe final §7, 23/23 llamadas HTTP reales |
| Sesiones revocables, inactividad 30 min, techo 8 h | VALIDADO | `SesionesIT`, `InactividadRealIT` |
| Usuarios, roles, permisos (RF-02) | VALIDADO | `AdminIT`, `RolesAuditoriaIT`, `PoliticaPrivilegiosIT` |
| Aislamiento por organización | VALIDADO | `AdminIT`, `PoliticaPrivilegiosIT`, HTTP real |
| Auditoría append-only + consulta | VALIDADO | `RolesAuditoriaIT`, `AuditoriaBootstrapIT` |
| Bootstrap controlado (solo `Incidesec_test`) | VALIDADO | `BootstrapRunnerTest`, `AuditoriaBootstrapIT`, script |
| Protección contra fuerza bruta (una instancia) | VALIDADO | `FuerzaBrutaIT`, `LimitadorLoginTest` |
| MFA por correo | IMPLEMENTADO, no validado en BD | ver §7 |
| Privilegios mínimos PostgreSQL / anti-TRUNCATE | DISEÑADO (SQL preparado) | `backend/sql/privilegios_minimos_aplicacion.sql` |
| Colección Postman | IMPLEMENTADA, no ejecutada | ver §8 |
| Incidentes (registro, estados, responsable, historial) | IMPLEMENTADO y PROBADO (no VALIDADO: sin Postman ni HTTP real del módulo) | `IncidentesIT` (16), `IncidenteServiceTest` (16), `EstadoIncidenteTest` (3); guía `docs/arquitectura/GUIA_COMPLETA_MODULO_INCIDENTES.md` |
| Evidencias de incidentes, eliminación lógica, filtros avanzados | PENDIENTE | tablas `evidencias` y `activos` existen en el esquema; sin código |
| Evaluación de riesgo y matriz 5x5 (RF-07, RF-08): modelo, evaluación, vigente, historial, incidentes por nivel | IMPLEMENTADO y PROBADO (automatizado). **No VALIDADO**: Postman `8d` sin ejecutar, umbrales no aprobados, sin modelo cargado | `RiesgoServiceTest` (13), `RiesgosIT` (15), 2026-11-08; guía `docs/arquitectura/GUIA_COMPLETA_MODULO_RIESGOS.md`; informe `docs/pruebas/2026-11-08/INFORME_MODULO_RIESGOS.md` |
| Correo (Postfix/Rspamd), Wazuh, IA, reportes, frontend funcional | PENDIENTE | — |

## 5. Pruebas
Ejecutadas el 2026-11-08 (incluyen el módulo de incidentes):
- Unitarias (`mvn -B -ntp test`): **136** ejecutadas, 0 fallos, 0 errores, 0 omitidas (antes 117; +19: `IncidenteServiceTest` 16, `EstadoIncidenteTest` 3).
- Integración (`mvn -B -ntp verify -Pintegracion`, contra `Incidesec_test`): **106** ejecutadas, 0 fallos, 0 errores, 0 omitidas (antes 90; +16 de `IncidentesIT`).
- Incidentes: sin HTTP real ni Postman todavía; no hay informe guardado en `docs/pruebas/2026-11-08/` al redactar esta línea.
- Riesgos (2026-11-08, sin commit): unitarias `mvn -B -ntp test` = **149** (0 fallos; incluye `RiesgoServiceTest` 13); integración dirigida `RiesgosIT` **15/15** pasan contra `Incidesec_test`.
- Suite completa de integración ejecutada **antes** de las correcciones de auditoría: **118** ejecutadas, **1 fallo preexistente** `InactividadRealIT.sinUsoLaSesionVenceYConUsoSeMantieneViva` (401 en lugar de 200 a 1,3 s con ventana de 2 s; reproducido en worktree de `34c9c48` sin riesgos; causa no determinada). **No se ha reejecutado tras las correcciones.** 118 no cuadra con 106 + 15 = 121: POR VERIFICAR. La cifra de 106 de esta sección queda superada.
- Detalle: `docs/pruebas/2026-11-08/INFORME_MODULO_RIESGOS.md`. Los reportes de `RiesgoServiceTest` y `RiesgosIT` no están guardados en `reportes/`.

Seguridad (informe `docs/pruebas/2026-11-07/INFORME_CIERRE_FINAL_SEGURIDAD.md`, commit `49b4ed8`, sin cambios):
- Unitarias 117, integración 90, 0 fallos. Dos pasadas completas seguidas (regresión). HTTP real: 23/23 (`docs/pruebas/2026-11-07/evidencias/http_real.txt`).
- Reportes: `docs/pruebas/2026-11-07/reportes/` (seguridad) y `docs/pruebas/2026-11-08/reportes/` (136 unitarias + 106 integración, incluye incidentes).
- Pendiente: pruebas de usabilidad (no hay frontend) y reejecución antes del 2026-11-12 si cambia código.

## 6. PostgreSQL y migraciones
- `incidesec_dev`: desarrollo, **solo lectura para pruebas**. El informe declara 0 filas de identidad/auditoría escritas. `Incidesec_test` (mayúscula inicial): única base donde se escribe (pruebas, laboratorio, bootstrap).
- Esquema vigente según el informe: 34 tablas / 394 columnas / 80 FK. **No verificado de nuevo hoy** (verificarlo exige conectarse a PostgreSQL).
- Migraciones: ninguna aplicada. `backend/sql/V35__desafios_verificacion.sql` (tabla `desafios_verificacion`, 35 tablas / 406 columnas) está preparada y **no aplicada** según el informe; necesita aprobación y respaldo verificable.
- El código usa `spring.jpa.hibernate.ddl-auto=validate`: nunca crea ni altera tablas.

## 7. MFA
- Código desarrollado: `seguridad/mfa/*` + `MfaController`. Apagado por defecto (`incidesec.mfa.enabled=false`, variable `INCIDESEC_MFA_ENABLED`).
- Probado: lógica con repositorio en memoria (`MfaServiceTest` 22), SMTP con GreenMail local (`SmtpMfaMailerTest` 2), disponibilidad y "falla cerrado" (`MfaDisponibilidadIT` 4).
- NO probado: SQL de `JdbcDesafioRepositorio` contra PostgreSQL (falta la tabla), entrega a un buzón real.
- Para activarlo: aprobar V35 en `Incidesec_test`, definir `INCIDESEC_MFA_SECRET` y SMTP, escribir y ejecutar los IT contra la tabla real.

## 8. Postman
- Colección `backend/postman/IncideSec.postman_collection.json`: **98 peticiones en 12 carpetas** (54 de seguridad + 27 de incidentes: carpetas `8b` y `8c` + 17 de riesgos: carpeta `8d`; contadas en el JSON). Entorno `IncideSec_local.postman_environment.json` sin secretos.
- Precondición de `8b` y `8c`: los ADMIN ya creados no tienen permisos `INCIDENTES_*` hasta repetir el bootstrap (`iniciar-laboratorio.ps1 -Bootstrap`). Sin eso, esas peticiones dan 403. **Pendiente de autorización; no ejecutado.**
- Estado: **no ejecutada** en Postman/Newman. `postman/` y `.postman/` en la raíz del repositorio son carpetas creadas por la app Postman (solo workspace y globals vacíos), sin seguimiento de Git; no contienen la colección.
- Guía: `docs/pruebas/GUIA_POSTMAN_WINDOWS.md` (actualizada el 2026-11-08; §5.1 registra pruebas por origen de evidencia).
- Pruebas manuales: el usuario informó (2026-11-08) haber probado el módulo de incidentes con Postman, **sin aportar resultados ni capturas**. No hay evidencia en el repositorio, por lo que no se declara aprobado; el apartado §5.1 de la guía queda preparado para registrarlas. El estado sigue siendo PROBADO (automatizado), no VALIDADO.
- Los JSON de ejemplo de `8b`/`8c` se contrastaron con `IncidenteDtos` (coinciden). El BOM inicial de los dos JSON de `backend/postman/` se eliminó. Una colección ya importada en Postman debe reimportarse para ver los cambios.
- Arranque: `.\scripts\iniciar.cmd dev|lab` (ver `docs/arquitectura/GUIA_ARRANQUE_LOCAL.md`). Verificado con `-SoloVerificar` en solo lectura: `lab` -> `base=Incidesec_test`, `dev` -> `base=incidesec_dev` (corregido tras detectar que `dev` apuntaba antes a `Incidesec_test`). `dev` arranca sin escribir, pero login/POST escriben en `incidesec_dev`: usar `lab` para pruebas. El arranque completo no se ejecutó.

## 9. Git
- Rama `main`. Commits: `d1d7fa3` (módulo de incidentes, agente documentador y guía), `68a389e` (docs de continuidad), `49b4ed8` (módulo de seguridad), `fb45bb3` (base). El commit del arranque simplificado es el siguiente en `git log` (consultar con `git log --oneline -3`; no se cita aquí su hash para evitar referencias circulares). Sin push registrado. Módulo de riesgos y documentación del 2026-11-08: sin commit al redactar (árbol de trabajo); el hash se registrará al commitear.
- Sin seguimiento a propósito: `.postman/` y `postman/` (carpetas creadas por la app Postman).
- Agente `.claude/agents/documentador-incidesec.md`: frontmatter válido (`name`, `description`, `model: haiku`, `effort: medium`, `tools`), listado como disponible por Claude Code tras reiniciar la sesión. Su invocación por nombre se comprueba al abrir una sesión nueva; en esta sesión la documentación la actualizó directamente Claude principal.

## 10. Limitaciones y bloqueos
- Limitador de intentos en memoria (una instancia); detrás de proxy hay que configurar `X-Forwarded-For` de confianza.
- `TRUNCATE` sobre auditoría no cubierto hasta aplicar el SQL de privilegios mínimos.
- Inactividad con precisión de media ventana (no existe `ultimo_uso`).
- Incidentes: `registrarAccion` permite seguimiento sobre incidentes cerrados (edición y asignación sí se bloquean); decisión pendiente de confirmar.
- Incidentes: re-bootstrap pendiente de autorización explícita; sin él, los ADMIN existentes no tienen permisos `INCIDENTES_*`.
- El documento académico (textos de RF-01, RF-02, RNF-01, RNF-02, RNF-04) **no está en el repositorio**: la correspondencia con requisitos sigue el plan, verificar redacción antes de entregar.
- Riesgos (RF-07/RF-08): los umbrales de nivel **no están aprobados** (los tests usan un fixture de prueba); no hay alta de modelos en la API (carga por SQL aprobado, pendiente); evaluar incidentes `CERRADO`/`FALSO_POSITIVO` se permite (decisión pendiente); la evaluación no es idempotente; `ddl-auto=validate` no comprueba las tablas de riesgos (JDBC).
- Riesgos residuales completos: informe final §10.

## 11. Próximo objetivo concreto
0. Nueva sesión: comprobar que `documentador-incidesec` se invoca por nombre; si no, revisar `/agents`.
1. Autorizar el re-bootstrap en Incidesec_test (`.\scripts\iniciar.cmd lab -Bootstrap`) si los ADMIN no tienen `INCIDENTES_*` ni `RIESGOS_*`; decidir si seguimiento y evaluación de riesgo se permiten en incidentes cerrados.
2. Reimportar la colección en Postman, ejecutar `8b`/`8c` y guardar resumen y capturas en `docs/pruebas/2026-11-08/postman/` (sin tokens); rellenar la tabla de `GUIA_POSTMAN_WINDOWS.md` §5.1. Esto convierte el módulo de incidentes en VALIDADO.
3. Antes del 2026-11-12: decidir si se aprueba V35 en `Incidesec_test` (cierra la validación del MFA).
4. Siguiente módulo: evidencias de incidentes (tabla `evidencias`, revisar SQL definitivo antes), con guía según `docs/arquitectura/PLANTILLA_GUIA_MODULO.md`.
5. Riesgos: aprobar criterios y umbrales con fundamentación (sin esto no hay VALIDADO); definir el SQL aprobado de carga del modelo; ejecutar `8d` en Postman (precondición: bootstrap y modelo vigente); repetir la suite completa de integración e investigar `InactividadRealIT`; registrar el hash del commit del módulo.

## 12. Documentos de referencia
- `CLAUDE.md`, `docs/estado/DECISIONES_TECNICAS.md`
- `docs/arquitectura/GUIA_ARRANQUE_LOCAL.md` (arranque, Maven/Spring, secretos, VPS)
- `docs/arquitectura/GUIA_COMPLETA_MODULO_SEGURIDAD.md`, `docs/arquitectura/GUIA_COMPLETA_MODULO_INCIDENTES.md`, `docs/arquitectura/GUIA_COMPLETA_MODULO_RIESGOS.md`, `docs/arquitectura/PLANTILLA_GUIA_MODULO.md`
- `docs/academico/MATRIZ_TRAZABILIDAD.md` (requisitos, estado por ID y pendientes)
- `docs/pruebas/2026-11-08/INFORME_MODULO_RIESGOS.md`
- `docs/pruebas/2026-11-07/INFORME_CIERRE_FINAL_SEGURIDAD.md` (vigente); `INFORME_CIERRE_SEGURIDAD.md` e `INFORME_MODULO_SEGURIDAD.md` (historial)
- `docs/pruebas/GUIA_POSTMAN_WINDOWS.md`
- `backend/README.md` (variables, API, estructura), `backend/sql/README.md`, `backend/postman/README.md`
- `docs/IncideSec_Esquema_Completo_34_Tablas.sql`

## Actualización final del hito riesgos (2026-11-08)
Ejecución final tras correcciones: unitarias 149/0 fallos; integración completa 121 ejecutadas, 1 fallo (`InactividadRealIT`, preexistente, causa no determinada, revisar antes del 2026-11-12); `RiesgosIT` 15/15. Esto reemplaza las cifras de 118 de la sección anterior. Detalle: `docs/pruebas/2026-11-08/INFORME_MODULO_RIESGOS.md`.
