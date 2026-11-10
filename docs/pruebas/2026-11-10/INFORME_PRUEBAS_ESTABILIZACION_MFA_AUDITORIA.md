# Informe de pruebas: estabilización de MFA, auditoría, inicio y correo (2026-11-10)

**Fecha:** 2026-11-10. **Entorno:** Windows 11 Pro, Java 21, PostgreSQL 18.3, base de pruebas `Incidesec_test` (única base escrita), Maven, Node y pnpm, Python 3.12.10, Mailpit v1.33.1 local (solo durante la prueba de correo; detenido al terminar).

**Quién ejecutó:** el agente principal ejecutó los comandos de este informe y comunicó los resultados. El documentador (`documentador-incidesec`) **no reejecutó** ninguna suite, no accedió a PostgreSQL y no arrancó el backend. Solo comprobó el JSON de la colección Postman con un parser (ver §6).

**Leyenda:** D = diseñado · I = implementado · P = probado con ejecución citada · V = validado (además, criterio académico o entorno real).

---

## 1. Alcance del bloque

Commits locales (sin push), del más antiguo al más reciente:

| Commit | Finalidad |
|---|---|
| `3acaee5` | `backend/scripts/entorno-pruebas.ps1`: carga `INCIDESEC_TEST_DB_*` en la sesión, fuerza `Incidesec_test` y usa DPAPI. |
| `d0b3c4b` | `METODO_MFA_EN_USO` traducido ES/EN. Prueba que exige traducción de todo código de error. La regla de negocio 409 no cambia. |
| `54c0e2a` | QR TOTP local con `qrcode.react` (SVG), emisor y cuenta, instrucciones ES/EN, sin red externa ni almacenamiento, descarte al cancelar. |
| `acdd358` | Tras un logout voluntario, el siguiente login entra a `/` (flag `cierreVoluntario`). |
| `7d48928` | Auditoría con identidad legible del actor (`actorTipo`, `actorNombre`, `actorCorreo`, `actorEstado`), un único `LEFT JOIN` por organización y actor, `actor_id` conservado, sin modificar registros históricos. |
| `cb0d249` | Bienvenida omitible en el primer acceso. `primerAcceso` se deriva de un único `LOGIN_EXITOSO` en `eventos_auditoria`, sin DDL. |
| `930e197` | OTP por correo con Mailpit local (loopback, sin relay, STARTTLS), SMTP real configurable (587 STARTTLS o 465 SSL), guardia `GuardiaSmtpRelajado` solo en localhost. |
| `6e3ae92` | Documentación de IA: taxonomía v2 de dos ejes (propuesta, no aprobada), ficha de anotación, fuentes y corpus, metodología de la observación 5. |
| `5be998d` | Resumen de decisión V4/V5 en `INFORME_DB_V4_V5_ADOPCION.md`. Nada aplicado en BD. |
| `70e5137` | Guía para probar el QR con teléfono real y prueba Postman de identidad legible en auditoría. |
| `5b24833` | Corrección de un defecto de prueba en `AgenteServiceTest` (la reautenticación se cuenta en ambos intentos de revocar). Defecto de la prueba, no del servicio. |

---

## 2. Resultados de backend

### 2.1 Unitarias

- Comando: `mvn -B -ntp test` (desde `backend\`).
- Resultado: **288 pruebas, 0 fallos**.
- Nota: antes de este resultado hubo un fallo, corregido en `5b24833` (defecto de `AgenteServiceTest`).

### 2.2 Integración

- Comando: `mvn -B -ntp verify -Pintegracion`, contra `Incidesec_test`. La conexión se comprobó: base efectiva `Incidesec_test`, transacciones de solo lectura de la comprobación.
- Resultado: **306 pruebas, 0 fallos, 0 omitidas, BUILD SUCCESS**.
- Pruebas citadas por el agente principal:
  - `EmpaquetadoIT` 3/3 (JAR ejecutable).
  - `MailpitRealIT` 4/4 (con Mailpit local activo; se omite si Mailpit no está activo).
  - `MfaSmtpCaidoIT` 1/1.
  - `RolesAuditoriaIT` 13/13.
  - `AuthIT` 23/23.

### 2.3 Arranque real

- Comando: `backend\scripts\probar-arranque.ps1` (puerto de prueba 18080).
- Resultado: **ARRANQUE VERIFICADO**. Código de salida 0; HTTP 401 de IncideSec en 4 endpoints; proceso vivo; sin `APPLICATION FAILED` al iniciar.
- Este resultado cubre lo que en la continuidad anterior figuraba como NO EJECUTADO (`EmpaquetadoIT` y arranque tras los últimos cambios).

---

## 3. Resultados de frontend

Comandos desde `frontend\`:

| Comando | Resultado |
|---|---|
| `pnpm exec tsc -b` | Sin errores. |
| `pnpm lint` | Sin problemas. |
| `pnpm test` (Vitest) | **274/274 pruebas en 18 archivos**. API simulada (`fetch` simulado); sin navegador. |
| `pnpm build` | Correcto. |

---

## 4. Postman

- `backend/postman/IncideSec.postman_collection.json`: **222 peticiones en 21 carpetas**. El cambio del bloque (`70e5137`) añade una prueba de script a «Consultar auditoria (paginada)», sin peticiones nuevas.
- **No ejecutada** en Postman ni en Newman.
- Una colección importada antes debe reemplazarse en Postman.
- El campo `primerAcceso` de `GET /api/auth/me` no tiene aserción en la colección (POR VERIFICAR si se añade).

---

## 5. Lo NO ejecutado y NO validado

| Elemento | Estado |
|---|---|
| Playwright E2E con backend de laboratorio (flujo MFA real, `e2e/mfa-totp.spec.ts`) | NO EJECUTADO en este bloque. Requiere backend de laboratorio con TOTP y credenciales del estudiante. |
| Escaneo del QR con teléfono real | NO EJECUTADO. Lo hace el estudiante: `docs/pruebas/GUIA_PRUEBA_QR_TOTP_CON_TELEFONO.md`. |
| OTP por correo hacia un buzón externo real | NO VALIDADO. Solo se probó con Mailpit local. |
| SMTP real del estudiante (587 STARTTLS o 465 SSL) | NO VERIFICADO. |
| Anti-enumeración del login con OTP por correo | NO VERIFICADA específicamente. |
| Prueba manual de MFA en navegador (`docs/pruebas/GUIA_PRUEBA_MFA_LABORATORIO.md`) | NO EJECUTADA. |
| Prueba específica de `primerAcceso` en backend | POR VERIFICAR (no citada). |
| Prueba específica de la identidad legible de auditoría en backend | POR VERIFICAR (no citada; `RolesAuditoriaIT` 13/13 está en la regresión, pero no se afirma que pruebe la identidad). |
| Postman y Newman | NO EJECUTADOS. |
| Rendimiento, carga y usabilidad con usuarios | NO EJECUTADOS. Evidencia faltante exigida por Taller II. No se declara ninguna ejecución. |
| Instantánea inmutable de la identidad del actor (D-AUD-02) | PROPUESTA NO APLICADA. Requiere decisión sobre privacidad, retención y migración. |
| Alternativa `usuarios.bienvenida_vista_at` (D-INI-01) | PROPUESTA NO APLICADA. |
| IA: taxonomía v2 | DISEÑADA, NO aprobada. Sin etiquetas, sin modelo entrenado, sin métricas. |
| V4 y V5 | NO aplicadas en ninguna base. Decisión de estrategia A o C pendiente. Sin V5, el módulo de agentes responde 503 `AGENTES_NO_DISPONIBLE`. |

---

## 6. Verificaciones documentales realizadas por el documentador

- Lectura y comprobación de existencia de clases y métodos citados: `AuditoriaConsultaService` (`LEFT JOIN usuarios` y clasificación de `actorTipo` y `actorEstado`), `Dtos.PerfilResponse` (campo `primerAcceso`), `Dtos.AuditoriaResponse`, `AuthService` (`contarInicios(...) <= 1`), `UsuarioRepository.contarInicios`, `EmisorSesion` (auditoría de `LOGIN_EXITOSO`), `GuardiaSmtpRelajado` y `GuardiaSmtpRelajadoTest`, `MailpitRealIT`, `MfaSmtpCaidoIT`, `application.properties` (STARTTLS obligatorio), `QrOtpauth.tsx` (`QRCodeSVG`), `frontend/src/features/shell/bienvenida.test.tsx`.
- JSON de la colección Postman: comprobado con `JSON.parse` (Node) en modo lectura. Resultado: válido, 222 peticiones, 21 carpetas. Ninguna petición se ejecutó.

---

## 7. Discrepancias y pendientes registrados

1. `CLAUDE.md`: se corrigieron las menciones de JWT en la arquitectura (`seguridad`, `config`), en el comando de pruebas y en la lista de secretos. Sigue pendiente: la línea «Último informe de pruebas» cita `docs/pruebas/2026-11-07/...`. Es una regla permanente; la decisión es del usuario (POR VERIFICAR).
2. `backend/postman/README.md` y las guías que decían «JSON.parse POR VERIFICAR» quedan actualizadas con la comprobación de §6, sin ejecución de peticiones.
3. Pendiente de decisión del estudiante: D-AUD-02 (instantánea del actor), taxonomía v2 (D-IA-10), V4/V5 y la prueba de SMTP real en buzón privado.
4. `frontend/eslint.config.js` y `frontend/vite.config.ts` tenían cambios sin commit en bloques anteriores; no se revisó su diff en este bloque (POR VERIFICAR).
5. Hash del commit de esta documentación: pendiente. Se registra tras commitear.

---

## 8. Archivos documentales de este bloque

`docs/estado/ESTADO_ACTUAL.md`, `docs/estado/PLAN_TRABAJO_PENDIENTE.md`, `docs/estado/DECISIONES_TECNICAS.md` (D-INI-01, D-AUD-01, D-AUD-02, D-MFA-LAB-14, D-MFA-LAB-15, D-IA-10), `docs/estado/CONTINUIDAD_FINAL_INCIDESEC.md`, `docs/academico/MATRIZ_TRAZABILIDAD.md`, `docs/arquitectura/GUIA_COMPLETA_MODULO_SEGURIDAD.md`, `docs/pruebas/GUIA_POSTMAN_WINDOWS.md` (§4.13), `backend/postman/README.md`, `CLAUDE.md` (solo JWT) y este informe.

## Aclaración (agente principal)
- `primerAcceso`: cubierto por `AuthIT.perfilIndicaPrimerAccesoSoloEnElPrimerLoginCompletado` (backend) y `bienvenida.test.tsx` (4 casos, frontend).
- Identidad de auditoría: cubierta por `RolesAuditoriaIT.auditoriaResuelveIdentidadLegibleDelActorSinCruzarOrganizacionesNiInventarDatos` (activo, inactivo, eliminado, sistema, integración y otra organización) y por 2 pruebas de `admin.test.tsx`.
