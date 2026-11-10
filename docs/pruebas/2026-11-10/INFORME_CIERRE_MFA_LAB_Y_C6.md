# Informe de cierre: MFA TOTP de laboratorio, ajustes de C5 y frontend C6

Fecha: 2026-11-10. Commit base: `372bab0` (C5, bandeja y gestión de señales). **Todos los cambios de este informe están SIN COMMIT** al redactar; el hash se registrará al commitear.

Naturaleza de las cifras: las ejecuciones de Maven, Vitest, `tsc`, `eslint`, `pnpm build` y las pruebas de scripts las **comunicó el agente principal** el 2026-11-10. El documentador **no reejecutó nada** (lo tiene prohibido) y no tiene el registro de salida. Lo que no está comunicado figura como POR VERIFICAR.

Regla de estados: DISEÑADO · IMPLEMENTADO · PROBADO (ejecución real citada) · VALIDADO (además, criterio académico o entorno real confirmado por el estudiante).

---

## 1. Resumen

| Bloque | Estado | Nota |
|---|---|---|
| MFA TOTP de laboratorio (`-Totp`, `mfa-lab.ps1`, SMTP endurecido) | IMPLEMENTADO y PROBADO automatizado; **NO VALIDADO** | Habilitado solo por ejecución. Incluye guardia de perfil (`GuardiaTotpLaboratorio`), copia V2 y mutex. TOTP en la política de A NO habilitado aún: vía preferida `/seguridad` en la prueba manual |
| Habilitación de TOTP permitido en la política de A: vía preferida `/seguridad` (sin SQL). Alternativa `habilitar_totp_laboratorio.sql` (DISEÑADO y PROBADO solo en bases temporales) | Vía preferida: pendiente de la prueba manual (M-00). Permisos verificados por SELECT | **NO ejecutado** el SQL sobre `Incidesec_test` |
| Prueba manual del MFA (guía de 29 pasos) | DISEÑADO | **NO EJECUTADA**; registro vacío en la plantilla |
| Ajustes de C5 (`SENALES_LEER_CONTENIDO`, camelCase, desasociación; M2 y M3 cerrados) | IMPLEMENTADO y PROBADO por HTTP simulado (`SenalesIT` 13) | **NO VALIDADO** |
| Frontend C6 de señales y fuentes | IMPLEMENTADO y PROBADO con API simulada | **NO VALIDADO**; sin navegador, sin E2E |
| Colección Postman (`8i` 29 peticiones; 212 en total) | IMPLEMENTADA | **NO ejecutada**; validación JSON POR VERIFICAR |
| Concesión de permisos y procedimientos SQL | DISEÑADO (SQL preparado) | **NO ejecutados** |

---

## 2. Pruebas comunicadas (no reejecutadas por el documentador)

| Prueba | Comando o tipo | Resultado comunicado | Fecha | Estado |
|---|---|---|---|---|
| Regresión de integración | `mvn test-compile surefire:test failsafe:integration-test failsafe:verify -Pintegracion -Dit.test='!EmpaquetadoIT'` contra `Incidesec_test` | **292 pruebas, 0 fallos** | 2026-11-10 (hora no comunicada) | PROBADO. POR VERIFICAR fecha exacta |
| `EmpaquetadoIT` | Failsafe | **NO EJECUTADA**: un servidor de laboratorio mantiene bloqueado el JAR | — | NO EJECUTADA |
| `MfaFuncionalIT` | Integración | **18 de 18** | 2026-11-10 | PROBADO |
| `ConfiguracionMfaSeguraTest` | Unitaria | **3 de 3** | 2026-11-10 | PROBADO |
| `GuardiaTotpLaboratorioTest` | Unitaria | **2 de 2** (el arranque falla con TOTP fuera del perfil `test`) | 2026-11-10 | PROBADO |
| Copia V2 y mutex de `mfa-lab.ps1` | Windows PowerShell 5.1.26100, directorio temporal | Exportar e importar; frase incorrecta y copia alterada rechazadas; restauración idéntica; 4 cargas simultáneas dan un solo par | 2026-11-10 | PROBADO (sin fichero versionado) |
| Colección Postman | `node` (`JSON.parse`) | JSON válido: 20 carpetas, 212 peticiones; `8i` con 29 | 2026-11-10 | PROBADO (comunicado por el agente principal) |
| `SenalesIT` | Integración (MockMvc) | **13** (11 de C5 + lectura general sin contenido + desasociar) | 2026-11-10 | PROBADO |
| `PermisosCatalogoTest`, `SeguridadPoliticaIT` (modificados) | Unitaria e integración | Incluidas en la regresión; cifra individual POR VERIFICAR | 2026-11-10 | POR VERIFICAR |
| Scripts `mfa-lab.ps1` | Pruebas manuales en un directorio temporal | Claves estables entre ejecuciones; 32 bytes; distintas; no impresas ni en claro; rechazo de rutas de OneDrive; inconsistencia de una sola clave; `Olvidar` exige `-Confirmo` | 2026-11-10 | PROBADO (sin fichero versionado) |
| Arranque del JAR con TOTP habilitado | `probar-arranque.ps1` con variables de sesión aleatorias | **ARRANQUE VERIFICADO** | 2026-11-10 | PROBADO |
| Arranque tras los ajustes de C5 y C6, y tras los últimos cambios (guardia, retirada de claves, copia V2) | `probar-arranque.ps1` | NO repetido: el JAR está bloqueado por el servidor de laboratorio del usuario y el script usaría un JAR anterior | — | POR VERIFICAR |
| Frontend | `pnpm test` (Vitest jsdom, API simulada) | **264 pruebas, todas pasan** (249 previas + 15 nuevas) | 2026-11-10 | PROBADO con API simulada |
| Frontend | `pnpm exec tsc -b`, `pnpm lint`, `pnpm build` | Sin errores | 2026-11-10 | PROBADO |

**Recuento del documentador (estático, sin ejecutar):** `senales.test.tsx` contiene **10** `it(` (el mensaje comunicado decía 9); `fuentes.test.tsx` contiene **5**. Total nuevo: 15, que coincide con la cifra comunicada de 15 nuevas. Corregido en la documentación.

---

## 3. Qué no se ha probado

- Habilitación de TOTP en A por `/seguridad` (vía preferida, prueba manual M-00): no ejecutada.
- Ejecución de `habilitar_totp_laboratorio.sql` sobre `Incidesec_test` (alternativa; no autorizada; requiere respaldo).
- Prueba manual del MFA con usuarios reales (`docs/pruebas/GUIA_PRUEBA_MFA_LABORATORIO.md`): **NO EJECUTADA**.
- Navegador, E2E y contraste de la interfaz de C6.
- Peticiones de Postman (`8h`, `8i` y `8f`): ninguna ejecutada.
- `EmpaquetadoIT` y arranque del JAR tras C5 y C6 (POR VERIFICAR).
- OTP por correo: entrega real no verificada; apagado.
- Concesión de `SENALES_LEER_CONTENIDO` y `FUENTES_*` en bases.

---

## 4. Archivos del bloque (sin commit)

Código y SQL (modificados por el agente principal, no tocados por el documentador):
- `backend/scripts/mfa-lab.ps1` (nuevo; copia V2 y mutex), `backend/scripts/iniciar.ps1` (`-Totp`; retirada de claves al detener; sin `-Totp` se eliminan también las claves del entorno).
- `backend/src/main/java/.../seguridad/mfa/GuardiaTotpLaboratorio.java` (nuevo) y `backend/src/test/java/.../seguridad/mfa/GuardiaTotpLaboratorioTest.java` (nuevo, 2 pruebas).
- `frontend/src/i18n/locales/{es,en}.ts`: claves de campos técnicos añadidas.
- `backend/src/main/resources/application.properties` (SMTP endurecido).
- `backend/src/main/java/.../seguridad/Permisos.java`, `senales/**` (`SenalRepositorio`, `SenalService`, `SenalController`), `integraciones/servicio/FuenteService.java`.
- `backend/src/test/java/.../seguridad/{MfaFuncionalIT,PermisosCatalogoTest,SeguridadPoliticaIT,ConfiguracionMfaSeguraTest}.java`, `senales/SenalesIT.java`.
- `backend/sql/propuestas/habilitar_totp_laboratorio.sql` (nuevo), `conceder_permisos_fuentes.sql` (modificado).
- `frontend/src/app/routes.tsx`, `frontend/src/features/shell/navigation.ts`, `frontend/src/i18n/locales/{es,en}.ts`, `frontend/src/features/admin/admin.test.tsx`, `frontend/src/features/senales/**`, `frontend/src/features/fuentes/**` (nuevos).

Documentación y colección (del documentador):
- `docs/pruebas/GUIA_PRUEBA_MFA_LABORATORIO.md` (nuevo).
- `docs/pruebas/plantillas/EVIDENCIA_MFA_3_6.md` (nuevo).
- `docs/pruebas/2026-11-10/INFORME_CIERRE_MFA_LAB_Y_C6.md` (este informe, nuevo).
- `docs/pruebas/GUIA_POSTMAN_WINDOWS.md` (§4.8 y §4.11).
- `docs/arquitectura/GUIA_FRONTEND_SENALES_FUENTES.md` (nuevo).
- `docs/arquitectura/GUIA_COMPLETA_MODULO_SENALES.md`, `GUIA_COMPLETA_FRONTEND.md` (nota), `GUIA_ARRANQUE_LOCAL.md` (§2.3).
- `docs/estado/ESTADO_ACTUAL.md`, `DECISIONES_TECNICAS.md`, `PLAN_TRABAJO_PENDIENTE.md`.
- `docs/academico/MATRIZ_TRAZABILIDAD.md`.
- `backend/postman/IncideSec.postman_collection.json` (`8i` a 29 peticiones; variable `accessTokenSinContenido`; detalle con camelCase) y `backend/postman/README.md`.

Fuera de Git (no se commitean): `.postman/`, `postman/`, `INCIDESEC_SEGURIDAD_MIGRACION_Y_DICCIONARIO/`.

No se modificó: `CLAUDE.md`, `docs/academico/REFERENCIA_ACADEMICA_INCIDESEC.md`, documentos Word ni diagramas.

---

## 5. Decisiones registradas

- D-MFA-LAB-01 a D-MFA-LAB-06: TOTP de laboratorio por ejecución; claves DPAPI generadas una vez; copia con frase de paso; pérdida de la clave AES; habilitación por script con guardas; SMTP seguro sin OTP activo.
- D-C5-10 (`SENALES_LEER_CONTENIDO` y proyección camelCase, cierra M2) y D-C5-11 (desasociación con motivo, cierra M3).
- D-C1-01 (actualizar una fuente sin referencia conserva la actual; POR VERIFICAR con prueba).
- D-V5-06 (doble control para agentes Wazuh: política opcional futura, no obligatoria).
- D-MFA-LAB-07 (vía preferida `/seguridad`, sin SQL), D-MFA-LAB-08 (copia V2; supera el formato de D-MFA-LAB-03), D-MFA-LAB-09 (mutex de `Cargar`), D-MFA-LAB-10 (claves fuera del entorno del servidor), D-MFA-LAB-11 (TOTP solo con perfil `test`).
- D-C5-12 (desasociar deja la señal en `PENDIENTE`; corrige la primera redacción de D-C5-11) y D-C5-13 (sin el permiso de contenido se ocultan descripción e identificador externo; `q` solo busca en el título).
- D-C6-01 a D-C6-05 (frontend sin endpoints inventados, contenido como texto, errores sin falso éxito, sin secretos ni storage de datos, filtros en la URL y pruebas con API simulada).

---

## 6. Discrepancias código, documentos y encargo

1. **Permiso `SEGURIDAD_CONFIGURAR`.** `ESTADO_ACTUAL.md` §4 registra O03 ejecutado el 2026-11-09 (permiso concedido al ADMIN de A y B). El encargo indica que ningún rol lo tiene. **CERRADA (2026-11-10):** un SELECT de solo lectura en `Incidesec_test` confirma que los ADMIN de A y B tienen `SEGURIDAD_LEER` y `SEGURIDAD_CONFIGURAR`. La vía preferida para habilitar TOTP es `/seguridad` (D-MFA-LAB-07); el SQL queda como alternativa.
2. **Inscripción TOTP sin QR.** El encargo mencionaba QR o secreto. La interfaz muestra la clave manual y la URI `otpauth`; no hay código QR (`AsistenteInscripcion.tsx`). La guía lo indica así.
3. **Recuento de `senales.test.tsx`.** Comunicado 9; el archivo tiene 10 `it(`. Corregido en la documentación.
4. **Vigencia del desafío TOTP.** `incidesec.mfa.ttl-minutos=10` figura en `application.properties`. No se ha confirmado que sea el TTL del desafío de inicio de sesión TOTP. **POR VERIFICAR** (la guía M-12 lo marca).
5. **Botón «Desasociar» con incidente final.** La interfaz lo muestra si el usuario tiene permisos; el servidor responde 409 `INCIDENTE_FINAL`. Es un comportamiento aceptado y documentado, no un fallo de seguridad.
6. **Procedimiento de concesión.** `permisos` tiene **26** filas hoy en `Incidesec_test` (las pruebas de integración insertan los permisos faltantes del catálogo). No asumir 25: verificar por SELECT antes de ejecutar.
7. **Orden de desasociar en Postman.** Las peticiones de desasociar van después del listado desde el incidente, que exige la asociación.
8. **Colección Postman.** `JSON.parse` no ejecutado por el documentador (la restricción de Bash del documentador solo permite git de lectura). **Resuelta:** validado con `node` por el agente principal (comunicado 2026-11-10: 20 carpetas, 212 peticiones).
9. **Ajuste de `FuenteService`** (D-C1-01): sin prueba específica citada.
10. **`EmpaquetadoIT` y arranque** tras C5 y C6: no ejecutados; el JAR está bloqueado por un servidor `lab` en marcha.
11. **Estado tras desasociar.** La primera redacción de los documentos decía `REVISADA`. El código deja `PENDIENTE` (D-C5-12). Corregido en guías, estado, plan, matriz y decisiones.
12. **Nombre de variable en un hallazgo.** El auditor citó `INCIDESEC_TEST_TOTP_KEY`; la variable real es `INCIDESEC_MFA_TOTP_KEY`. El hallazgo queda POR VERIFICAR en su formulación.

---

## 7. Partes que el agente principal debe verificar

1. Ejecutar `git diff --check` y revisar los 18 archivos de código y los nuevos.
2. JSON de Postman: validado con `node` (comunicado). No reejecutado por el documentador.
3. Discrepancia de `SEGURIDAD_CONFIGURAR` (§6.1): cerrada por SELECT de solo lectura (comunicado).
4. Revisar `FuenteService.actualizar` y su efecto sobre la referencia al secreto (D-C1-01).
5. Confirmar que `PermisosCatalogoTest` y `SeguridadPoliticaIT` pasan con el catálogo de 26 permisos (cifra individual no comunicada).
6. Reejecutar la regresión si el hito se cierra (la comunicada es de 292 con `EmpaquetadoIT` excluida).
7. Antes de la versión de demostración: detener el servidor `lab`, ejecutar `EmpaquetadoIT` y `backend\scripts\probar-arranque.ps1` (obligatorio por `CLAUDE.md` cuando cambia el backend y su configuración).
8. El commit debe cubrir el código, el SQL propuesto (sin ejecutar), la documentación y las pruebas, sin `.postman/`, `postman/` ni `INCIDESEC_SEGURIDAD_MIGRACION_Y_DICCIONARIO/`.

---

## 7b. Hallazgos de auditoría ABIERTOS (2026-11-10)

Registrados sin corregir. Ninguno está resuelto en esta documentación.

| # | Hallazgo | Estado | Decisión o acción |
|---|---|---|---|
| H1 | Canario de la clave TOTP al arrancar: cambiar `INCIDESEC_MFA_TOTP_KEY` invalida los TOTP inscritos (401) y solo deja un log. El auditor citó `INCIDESEC_TEST_TOTP_KEY` (nombre inexistente) | Abierto. POR VERIFICAR la formulación | Decidir un canario o una verificación al arrancar |
| H2 | `MfaService.confirmarTotp` responde 500 si el secreto pendiente es ilegible | Abierto | Corregir a un error controlado |
| H3 | Autorización de vincular y desvincular señales: `SENALES_ASOCIAR` + `INCIDENTES_LEER`. El auditor sugiere `INCIDENTES_EDITAR` o `SEGUIMIENTO` | Abierto | Decisión del estudiante |
| H4 | El hash del destinatario ya no se muestra sin contenido | Abierto (cambio de comportamiento) | Decisión pendiente |
| H5 | Accesibilidad: botones repetidos sin nombre de fila y foco no devuelto al cerrar diálogos | Abierto. No verificado en navegador | Revisión en navegador |
| H6 | Aviso de éxito que persiste tras un fallo posterior (C6) | Abierto | Limpiar el aviso al fallar |
| H7 | `FUENTE_INCOMPLETA` no lista los motivos en la interfaz | Abierto | Mostrar `motivos` |
| H8 | Faltan pruebas de interfaz de desasociar y de edición de fuente | Abierto | Añadir pruebas |
| H9 | STARTTLS: sin SMTPS en 465; la verificación de identidad sobre STARTTLS no está comprobada | Abierto | Probar con un SMTP de prueba autorizado |

## 8. Estado para declarar

- MFA de laboratorio: **IMPLEMENTADO y PROBADO automatizado**. **NO VALIDADO.** No se activa `mfaObligatorio` ni el OTP por correo.
- C5 con ajustes: **IMPLEMENTADO y PROBADO por HTTP simulado**. **NO VALIDADO.**
- C6 frontend: **IMPLEMENTADO y PROBADO con API simulada**. **NO VALIDADO.**
- Ninguna prueba manual ni de Postman está ejecutada. Ningún SQL nuevo está ejecutado.
