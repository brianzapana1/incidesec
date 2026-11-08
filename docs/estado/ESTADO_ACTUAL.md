# ESTADO_ACTUAL — IncideSec

Actualizado: 2026-11-08 (reconstruido leyendo el repositorio; no se ejecutaron pruebas, PostgreSQL ni bootstrap para escribirlo).
Entrega prioritaria: Etapa 3, jueves 2026-11-12 (pruebas unitarias, integración, regresión y usabilidad).

Regla de lectura: "VALIDADO" solo aparece donde hay un informe con una ejecución real citada. Los números de pruebas son los del informe del 2026-11-07; **no se reejecutaron hoy**.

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
backend/src/test/java/            27 clases de prueba (17 *Test, 10 *IT) + 3 auxiliares (PropsTest, GuardiaBdPruebas, IntegracionBase)
backend/scripts/iniciar-laboratorio.ps1   arranque de laboratorio contra Incidesec_test
backend/sql/                      V35 (MFA), rollback y privilegios mínimos: PREPARADOS, no aplicados
backend/tools/VerificarEsquema.java        verificación JDBC de solo lectura
backend/postman/                  colección (54 peticiones) y entorno sin secretos
docs/{estado,arquitectura,pruebas}/        documentación viva
frontend/                         plantilla Vite
```

## 4. Módulos y estado
Leyenda: DISEÑADO · IMPLEMENTADO · VALIDADO · PENDIENTE.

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
| Incidentes (registro y seguimiento) | PENDIENTE (siguiente módulo) | tablas `incidentes`, `activos`, `evidencias` ya existen en el esquema |
| Evaluación de riesgo, correo (Postfix/Rspamd), Wazuh, IA, frontend funcional | PENDIENTE | — |

## 5. Pruebas (según `docs/pruebas/2026-11-07/INFORME_CIERRE_FINAL_SEGURIDAD.md`, commit `49b4ed8`)
- Unitarias (`mvn -B -ntp test`): 117 ejecutadas, 0 fallos, 0 errores, 0 omitidas.
- Integración (`mvn -B -ntp verify -Pintegracion`, contra `Incidesec_test`): 90 ejecutadas, 0 fallos, 0 omitidas.
- Dos pasadas completas seguidas (regresión) con el mismo resultado. HTTP real: 23/23 (`docs/pruebas/2026-11-07/evidencias/http_real.txt`).
- Reportes: `docs/pruebas/2026-11-07/reportes/`.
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
- Colección `backend/postman/IncideSec.postman_collection.json`: 54 peticiones en 9 carpetas (contadas hoy en el JSON). Entorno `IncideSec_local.postman_environment.json` sin secretos.
- Estado: **no ejecutada** en Postman/Newman según el informe. `postman/` y `.postman/` en la raíz del repositorio son carpetas creadas por la app Postman (solo workspace y globals vacíos), sin seguimiento de Git; no contienen la colección.
- Guía: `docs/pruebas/GUIA_POSTMAN_WINDOWS.md` (actualizada el 2026-11-08).

## 9. Git
- Rama `main`. Último commit: `7cf29a4` (docs: informe de cierre). Commit del módulo: `49b4ed8`. Base: `fb45bb3`. Sin push registrado.
- Sin seguimiento: `.postman/`, `postman/`; y los documentos nuevos de esta sesión (`docs/estado`, `docs/arquitectura`).

## 10. Limitaciones y bloqueos
- Limitador de intentos en memoria (una instancia); detrás de proxy hay que configurar `X-Forwarded-For` de confianza.
- `TRUNCATE` sobre auditoría no cubierto hasta aplicar el SQL de privilegios mínimos.
- Inactividad con precisión de media ventana (no existe `ultimo_uso`).
- El documento académico (textos de RF-01, RF-02, RNF-01, RNF-02, RNF-04) **no está en el repositorio**: la correspondencia con requisitos sigue el plan, verificar redacción antes de entregar.
- Riesgos residuales completos: informe final §10.

## 11. Próximo objetivo concreto
1. Antes del 2026-11-12: decidir si se aprueba V35 en `Incidesec_test` (cierra la validación del MFA) y ejecutar la colección en Postman guardando evidencias en `docs/pruebas/<fecha>/postman/`.
2. Iniciar el módulo de **Incidentes** (entidades sobre `incidentes`, `activos`, `evidencias`; permisos `INCIDENTES_*` nuevos; auditoría y aislamiento reutilizados), con guía según `docs/arquitectura/PLANTILLA_GUIA_MODULO.md`. Revisar antes el SQL definitivo de esas tablas.

## 12. Documentos de referencia
- `CLAUDE.md`, `docs/estado/DECISIONES_TECNICAS.md`
- `docs/arquitectura/GUIA_COMPLETA_MODULO_SEGURIDAD.md`, `docs/arquitectura/PLANTILLA_GUIA_MODULO.md`
- `docs/pruebas/2026-11-07/INFORME_CIERRE_FINAL_SEGURIDAD.md` (vigente); `INFORME_CIERRE_SEGURIDAD.md` e `INFORME_MODULO_SEGURIDAD.md` (historial)
- `docs/pruebas/GUIA_POSTMAN_WINDOWS.md`
- `backend/README.md` (variables, API, estructura), `backend/sql/README.md`, `backend/postman/README.md`
- `docs/IncideSec_Esquema_Completo_34_Tablas.sql`
