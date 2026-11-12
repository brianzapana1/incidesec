# Guía de prueba manual: MFA TOTP de laboratorio (Windows PowerShell)

Estado: **PREPARADA, NO EJECUTADA**. Preparada el 2026-11-10 sobre los cambios sin commit posteriores a `372bab0`. Ningún paso de esta guía está ejecutado ni validado. Los resultados se anotan en `docs/pruebas/plantillas/EVIDENCIA_MFA_3_6.md`, no en esta guía.

**Nota (2026-11-12):** TOTP viene habilitado en `iniciar.cmd lab` sin `-Totp` (`-Totp` es un alias; `-SinTotp` lo apaga). La habilitación real es por organización: `totp_permitido` es FALSE por defecto; `lab-brian-a.example` lo permite y `lab-brian-b.example` no tiene fila de política (su ADMIN lo activa en `/seguridad`). Un E2E automatizado de MFA TOTP en Chromium pasó 4/4 el 2026-11-12 (`frontend/e2e/mfa-totp.spec.ts`, cuenta de prueba). Ese E2E no sustituye la prueba manual con teléfono físico, que sigue NO EJECUTADA (`GUIA_PRUEBA_QR_TOTP_CON_TELEFONO.md`).

Procedimientos a los que esta guía se remite (no se repiten aquí):
- Habilitación de TOTP en la base y reversión: `docs/arquitectura/PROCEDIMIENTO_HABILITAR_TOTP_LABORATORIO.md` (§4 respaldo y comandos, §5 verificación, §6 reversión, §7 autorización).
- Permisos `FUENTES_*` y `SENALES_*`: `docs/arquitectura/PROCEDIMIENTO_CONCEDER_PERMISOS_FUENTES.md`.
- Arranque general: `docs/arquitectura/GUIA_ARRANQUE_LOCAL.md`.

---

## 0. Reglas de la prueba

1. **Base de datos:** solo `Incidesec_test`. Nunca `incidesec_dev`.
2. **Secretos:** esta guía no pide ni muestra contraseñas, semillas, claves, códigos TOTP ni códigos de recuperación. Use sus propias credenciales. No copie en capturas ni en documentos la clave manual, la URI `otpauth`, los códigos de recuperación, la frase de paso de la copia ni los valores de `mfa-*.key`.
3. **Qué NO se activa:** `mfaObligatorio` (política por organización) y el OTP por correo. Este procedimiento no los toca.
4. **Clave AES:** si se pierde `mfa-totp.key`, los factores TOTP ya inscritos dejan de poder verificarse. La recuperación es restablecer el factor (administrador) o restaurar una copia.
5. **Vía preferida para habilitar TOTP:** la pantalla «Gestión de seguridad» (`/seguridad`, pestaña MFA) como ADMIN de `lab-brian-a.example` (§4.1). Es escritura por la aplicación y queda auditada. **No requiere SQL.** No marque `mfaObligatorio`.
6. **Vía alternativa (SQL):** `backend/sql/propuestas/habilitar_totp_laboratorio.sql` solo con autorización expresa del usuario y respaldo previo (§2.2).

---

## 1. Precondiciones

| # | Condición | Cómo se comprueba | Estado |
|---|---|---|---|
| P1 | Respaldo verificable de `Incidesec_test`, fuera del repositorio y de OneDrive | `PROCEDIMIENTO_HABILITAR_TOTP_LABORATORIO.md` §4 | [ ] |
| P2 | Solo si se usa la vía alternativa: autorización expresa para ejecutar `backend/sql/propuestas/habilitar_totp_laboratorio.sql` | `PROCEDIMIENTO_HABILITAR_TOTP_LABORATORIO.md` §7 | [ ] |
| P3 | (Opcional) Estado de la política de `lab-brian-a.example` antes de la prueba: `totp_permitido = false`, `mfa_obligatorio = false` | Consulta de solo lectura de §5 del procedimiento | [ ] |
| P4 | El ADMIN de `lab-brian-a.example` tiene `SEGURIDAD_LEER` y `SEGURIDAD_CONFIGURAR` | Verificado por SELECT de solo lectura el 2026-11-10 (O03). Comprobación en la app: entrar en `/seguridad` sin 403 | [ ] |
| P5 | Claves MFA creadas una sola vez y cargadas por el script (ver §3) | `.\scripts\mfa-lab.ps1 Estado` | [ ] |
| P6 | Node/pnpm instalados y dependencias del frontend (`pnpm install`, una vez) | `pnpm -v` | [ ] |

**Permisos verificados:** por SELECT de solo lectura en `Incidesec_test` (2026-11-10), los ADMIN de `lab-brian-a.example` y `lab-brian-b.example` tienen `SEGURIDAD_LEER` y `SEGURIDAD_CONFIGURAR` (O03). Esto cierra la discrepancia que existía entre `ESTADO_ACTUAL.md` y el encargo.

**Organización B (`lab-brian-b.example`):** no tiene fila de política. Sin fila, `totp_permitido` rige con su valor por defecto (`false`). La prueba de esta guía se hace en A. B solo se usa para el aislamiento (M-18 a M-20). Si se quisiera TOTP también en B, su administrador lo activaría en `/seguridad`, que crea la fila al guardar; no se hace en esta prueba.

---

## 2. Pasos previos (en orden)

### 2.1 Detener el servidor de laboratorio actual

En la terminal donde está corriendo `.\scripts\iniciar.cmd lab`, pulse **Ctrl+C**.

Comprobación (PowerShell, solo lectura):

```powershell
Get-NetTCPConnection -LocalPort 8080 -State Listen -ErrorAction SilentlyContinue
```

| Resultado esperado | Resultado obtenido |
|---|---|
| Ninguna salida (el puerto 8080 está libre) | |

Nota: el código de salida de Ctrl+C en `lab` está marcado POR VERIFICAR en `GUIA_ARRANQUE_LOCAL.md` §3.14.

### 2.2 Vía alternativa por SQL (solo con autorización y respaldo)

Esta sección **no es necesaria** si se usa la vía preferida (§4.1, pantalla `/seguridad`). Solo si el estudiante decide no usarla:

Ejecute §4 (respaldo) y §5 (verificación) de `PROCEDIMIENTO_HABILITAR_TOTP_LABORATORIO.md`, con el servidor detenido, y después la ejecución del SQL indicada en §4 de ese procedimiento.

Resultado esperado de la ejecución (según el procedimiento): aviso (`NOTICE`) de que `lab-brian-b.example` se omite por no tener fila; solo la política de A pasa a `totp_permitido = true`; `COMMIT`.

| Resultado esperado | Resultado obtenido |
|---|---|
| Una única fila de política cambia (A); B omitida; `COMMIT` | |

Si algo falla, la transacción hace `ROLLBACK` y no cambia nada. No reintente sin revisar el mensaje. Si se usa esta vía, anótelo en la plantilla de evidencia (§0).

---

## 3. Claves MFA del laboratorio

```powershell
Set-Location "<repo>\backend"
.\scripts\mfa-lab.ps1 Estado
```

Resultado esperado: dos líneas, `INCIDESEC_MFA_SECRET` e `INCIDESEC_MFA_TOTP_KEY`, con `existe` y una huella corta (nunca el valor).

- Si ambas dicen `NO existe`: la primera vez, `.\scripts\mfa-lab.ps1 Cargar` las crea una sola vez y las guarda cifradas con DPAPI en `%LOCALAPPDATA%\IncideSec`. `Cargar` usa un mutex del sistema (`Local\IncideSecMfaLab`) para que dos arranques simultáneos no generen dos pares distintos.
- Si solo existe una: el script aborta (`Solo existe una de las dos claves`). **No** las regenere. Consulte §8.

| Resultado esperado | Resultado obtenido |
|---|---|
| Dos claves `existe` con huella; sin valores en pantalla | |

---

## 4. Arrancar el backend con TOTP

```powershell
Set-Location "<repo>\backend"
.\scripts\iniciar.cmd lab
```

Resultado esperado en la consola:
- `== 2a. MFA TOTP de laboratorio`
- `claves MFA cargadas SOLO en este proceso; nada se imprime`
- `TOTP habilitado en esta ejecucion del servidor ...`
- Al final, el mensaje `DISPONIBLE` del lanzador (solo se anuncia tras confirmar HTTP).

| Resultado esperado | Resultado obtenido |
|---|---|
| Arranque sin errores y mensaje `DISPONIBLE`; TOTP habilitado en esta ejecución del servidor | |

Notas:
- `-Totp` solo funciona en modo `lab`. Si la configuración activa TOTP y el perfil no es `test`, el arranque **falla** (`GuardiaTotpLaboratorio`).
- Al detener el servidor (Ctrl+C), el script retira de su entorno `INCIDESEC_MFA_SECRET` e `INCIDESEC_MFA_TOTP_KEY` (bloque `finally`). Con `-SinTotp` esas dos variables se eliminan del entorno del arranque y el TOTP queda apagado.
- El arranque no activa `mfaObligatorio` ni el correo.

### 4.1 Habilitar TOTP en la política de A (vía preferida, sin SQL)

Requisito: el servidor debe estar arrancado con `iniciar.cmd lab` (desde el 2026-11-12 TOTP viene habilitado; `-Totp` ya no hace falta, §4). Sin ello, la casilla TOTP no aparece activa, porque la pantalla solo ofrece los métodos que el backend declara disponibles.

1. Entre como ADMIN de `lab-brian-a.example` y abra `/seguridad`, pestaña **MFA**.
2. Marque **TOTP permitido** (no marque «MFA obligatorio»).
3. Guarde. Si la pantalla pide la contraseña actual, introdúzcala (la política se cambia con reautenticación).
4. Compruebe que aparece confirmación de guardado y que, al recargar, la casilla sigue marcada.

Esto escribe `politicas_autenticacion.totp_permitido` por la aplicación, con auditoría. No requiere SQL ni respaldo previo.

| ID | Resultado esperado | Resultado obtenido |
|---|---|---|
| M-00 | TOTP permitido guardado en A; `mfaObligatorio` sin marcar | |

---

## 5. Arrancar el frontend

En una segunda terminal:

```powershell
Set-Location "<repo>\frontend"
pnpm dev
```

Resultado esperado: Vite en `http://localhost:5173`. El puerto está fijado (`strictPort: true`): si está ocupado, `pnpm dev` falla y no cambia a otro. El proxy reenvía `/api` a `http://localhost:8080`. Abra `http://localhost:5173/login` en el navegador.

| Resultado esperado | Resultado obtenido |
|---|---|
| Página de inicio de sesión sin errores de red en la consola | |

---

## 6. Flujo de prueba manual

Use siempre la cuenta de **su** organización de laboratorio (`lab-brian-a.example` salvo que se indique). Los pasos se ejecutan en orden. Si un paso falla, anótelo y consulte §8 antes de seguir.

### 6.1 Inscripción y primer acceso

| ID | Acción | Resultado esperado | Resultado obtenido |
|---|---|---|---|
| M-01 | Iniciar sesión con organización `lab-brian-a.example`, su correo y su contraseña | Entra a la aplicación. Como aún no tiene factor, no se pide código | |
| M-02 | Abrir la ruta `/cuenta/seguridad` (en el menú, la pantalla de seguridad de su cuenta; POR VERIFICAR la etiqueta exacta), sección «Verificación en dos pasos» | Se muestra el estado real de los factores y la opción de inscribir TOTP | |
| M-03 | Pulsar inscribir TOTP y escribir **su** contraseña | Aparece la clave manual y la URI `otpauth`. No hay QR en la interfaz: la clave manual basta. Introduzca la clave en su aplicación autenticadora (fuera de este documento) | |
| M-04 | Escribir el código de 6 dígitos que muestra su aplicación y confirmar | Respuesta correcta y aparecen **10 códigos de recuperación, una sola vez**. Guárdelos en su gestor personal, sin capturarlos | |
| M-05 | Cerrar sesión | Vuelve a la pantalla de inicio de sesión | |

### 6.2 Acceso con contraseña y segundo factor

| ID | Acción | Resultado esperado | Resultado obtenido |
|---|---|---|---|
| M-06 | Iniciar sesión con organización, correo y contraseña | Aparece el paso de segundo factor (código de la aplicación) | |
| M-07 | Escribir el código TOTP vigente | Entra a la aplicación | |
| M-08 | Cerrar sesión. Volver a iniciar sesión y escribir **el mismo código** de M-07 dentro de los 30 s | Rechazo. La respuesta es `MFA_INVALIDO` (401) con el mensaje genérico «Código inválido o vencido.» | |
| M-09 | Esperar al siguiente código de su aplicación y escribir un código **erróneo** (por ejemplo, `000000` si no coincide) | Rechazo `MFA_INVALIDO` (401). No entra | |

Nota: la API no distingue entre código erróneo, reutilizado o vencido. Todos responden `MFA_INVALIDO` (401); el motivo interno solo se audita.

### 6.3 Código de recuperación de un solo uso

| ID | Acción | Resultado esperado | Resultado obtenido |
|---|---|---|---|
| M-10 | Iniciar sesión con contraseña y elegir la opción de código de recuperación. Escribir **uno** de los 10 códigos guardados | Entra a la aplicación | |
| M-11 | Cerrar sesión. Iniciar sesión otra vez y escribir **el mismo** código de recuperación | Rechazo `MFA_INVALIDO` (401) | |

### 6.4 Código vencido y desafío vencido

| ID | Acción | Resultado esperado | Resultado obtenido |
|---|---|---|---|
| M-12 | Iniciar sesión con contraseña, dejar el paso de código abierto **más de 10 minutos** (`incidesec.mfa.ttl-minutos=10` en `application.properties`; POR VERIFICAR que ese valor aplica al desafío de inicio de sesión TOTP) y luego escribir un código TOTP | Rechazo `MFA_INVALIDO` (401). Hay que iniciar sesión otra vez | |

Para un código TOTP vencido sin esperar 10 minutos: no es posible con su aplicación de forma fiable. La cobertura de código vencido está en `MfaFuncionalIT` (automatizada); en esta prueba manual se registra solo el desafío vencido.

### 6.5 Revocar y regenerar con reautenticación

| ID | Acción | Resultado esperado | Resultado obtenido |
|---|---|---|---|
| M-13 | En `/cuenta/seguridad`, intentar regenerar los códigos de recuperación con una contraseña **incorrecta** | Rechazo `REAUTENTICACION_REQUERIDA` (403). No cambia nada | |
| M-14 | Regenerar con su contraseña **correcta** | Aparecen 10 códigos nuevos (una sola vez). Los anteriores dejan de valer: comprobar con uno de los antiguos → rechazo | |
| M-15 | Revocar el factor TOTP con su contraseña correcta | Respuesta 204 y el factor deja de estar activo. Un nuevo login ya no pide código TOTP (si no quedan factores y la política no lo exige) | |

### 6.6 Restablecimiento por administrador

Requiere un segundo administrador de la **misma** organización con `USUARIOS_EDITAR` y `SEGURIDAD_CONFIGURAR`, y un usuario objetivo con TOTP inscrito (puede ser el mismo de §6.1 creado para esto).

| ID | Acción | Resultado esperado | Resultado obtenido |
|---|---|---|---|
| M-16 | Como administrador, en **Usuarios**, abrir el usuario objetivo y pulsar **Restablecer MFA**, escribiendo la contraseña del administrador | El usuario objetivo queda sin factor. La pantalla no muestra ningún secreto | |
| M-17 | Intentar restablecer el MFA de **uno mismo** | Rechazo `AUTO_OPERACION` (409) o equivalente | |

### 6.7 Aislamiento entre organizaciones

| ID | Acción | Resultado esperado | Resultado obtenido |
|---|---|---|---|
| M-18 | Iniciar sesión como usuario de `lab-brian-b.example` (sin política de TOTP) | Entra sin pedir código, porque TOTP no está permitido en B | |
| M-19 | En **Usuarios**, comprobar que no aparecen usuarios de `lab-brian-a.example` | La lista solo muestra usuarios de B | |
| M-20 | En B, intentar inscribir TOTP desde **Mi cuenta** | No se ofrece la inscripción o responde error (`MFA_NO_DISPONIBLE` o similar). POR VERIFICAR el código exacto | |

### 6.8 Cookies, CSRF y Origin (DevTools)

Abra DevTools (F12) con la aplicación en `http://localhost:5173`.

| ID | Acción | Resultado esperado | Resultado obtenido |
|---|---|---|---|
| M-21 | Pestaña **Application → Cookies → http://localhost:5173** | Existe la cookie de sesión `incidesec_sid` (modo local, sin `Secure`). Marcada **HttpOnly** y `SameSite=Strict` | |
| M-22 | En la consola, escribir `document.cookie` | La cookie de sesión **no** aparece (HttpOnly) | |
| M-23 | Pestañas **Application → Local Storage** y **Session Storage** | Solo preferencias de interfaz (idioma, tema, barra lateral). No hay tokens, contraseñas ni códigos | |
| M-24 | Pestaña **Network**, cerrar sesión (petición POST) y revisar la petición | La petición lleva la cabecera `X-XSRF-TOKEN`. La respuesta de login no incluye `accessToken` en el cuerpo | |
| M-25 | Cerrar sesión y volver a cargar `/` | Vuelve al inicio de sesión (la sesión dejó de ser válida) | |

La comprobación de `Origin` no permitido (403 `ORIGEN_NO_PERMITIDO`) se hace con Postman; ver `docs/pruebas/GUIA_POSTMAN_WINDOWS.md` §4.9. No se repite aquí.

### 6.9 Copia de respaldo de las claves

No requiere el servidor. Desde `backend`:

```powershell
Set-Location "<repo>\backend"
.\scripts\mfa-lab.ps1 Exportar -Ruta "D:\respaldos_incidesec\mfa\mfa-claves.bkp"
```

El script pide una frase de paso dos veces (mínimo 14 caracteres). La copia tiene formato `INCIDESEC-MFA-BACKUP-V2`: cifrada y autenticada (PBKDF2-HMAC-SHA256, 600 000 iteraciones). Si la frase es incorrecta o la copia está alterada, `Importar` lo rechaza antes de descifrar y no cambia nada. **No escriba la frase en ningún archivo ni en ningún comando.** La ruta debe ser absoluta, con unidad, fuera del repositorio y fuera de OneDrive; el script lo rechaza si no.

| ID | Resultado esperado | Resultado obtenido |
|---|---|---|
| M-26 | `copia cifrada escrita en ...` (formato V2). Sin la frase, la copia no se puede recuperar. Guárdela aparte | |

### 6.10 Restauración (opcional; cambia las claves del equipo)

`Importar` reemplaza las claves actuales. Solo haga esta prueba si acepta el efecto. Anote la huella antes y después con `Estado`.

```powershell
.\scripts\mfa-lab.ps1 Estado
.\scripts\mfa-lab.ps1 Importar -Ruta "D:\respaldos_incidesec\mfa\mfa-claves.bkp" -Confirmo
.\scripts\mfa-lab.ps1 Estado
```

| ID | Resultado esperado | Resultado obtenido |
|---|---|---|
| M-27 | Las huellas después de `Importar` coinciden con las de la copia. Si las claves eran las mismas, no cambia nada para los factores inscritos | |

### 6.11 Efectos de perder la clave (solo se documenta; no se ejecuta)

**No ejecute `Olvidar -Confirmo` en esta prueba salvo decisión expresa.** El efecto esperado, según el script:
- Sin `mfa-totp.key`, los secretos TOTP cifrados quedan ilegibles: los factores inscritos no se pueden verificar.
- El script no regenera claves para no mezclar secretos antiguos y nuevos.
- Recuperación: un administrador restablece el factor (§6.6) o se restaura una copia (§6.10).
- `iniciar.ps1 -OlvidarSecretos` **no** borra las claves MFA. Se borran solo con `mfa-lab.ps1 Olvidar -Confirmo`.

| ID | Resultado esperado | Resultado obtenido |
|---|---|---|
| M-28 | Lectura del procedimiento. Sin ejecución | |

### 6.12 Reversión al final

Para volver el laboratorio al estado anterior, vía preferida: desmarcar **TOTP permitido** en `/seguridad` (pestaña MFA) como ADMIN de A y guardar. Vía alternativa, si se habilitó por SQL: el SQL de reversión de `PROCEDIMIENTO_HABILITAR_TOTP_LABORATORIO.md` §6 (con autorización y respaldo). Revertir no borra los factores TOTP que los usuarios hayan inscrito mientras estuvo habilitado.

Después, reinicie con `.\scripts\iniciar.cmd lab` y compruebe que el inicio de sesión ya no pide código TOTP. Esto depende de la política revertida: el arranque no cambia `totp_permitido`.

| ID | Resultado esperado | Resultado obtenido |
|---|---|---|
| M-29 | `totp_permitido = false` en la organización revertida; el login no pide código | |

---

## 7. Cierre

1. Detenga el frontend (Ctrl+C en `pnpm dev`) y el backend (Ctrl+C en `iniciar.cmd lab -Totp`).
2. Registre cada resultado en `docs/pruebas/plantillas/EVIDENCIA_MFA_3_6.md`. Use los IDs M-00 a M-29.
3. Capturas: oculte la clave manual, la URI `otpauth`, los códigos (de la aplicación y de recuperación), las contraseñas y cualquier QR. No suba capturas al repositorio.
4. Si el resultado es correcto, el estado sigue siendo **PROBADO manualmente** por el estudiante. **No es VALIDADO** hasta que el estudiante lo confirme con el criterio académico.

---

## 8. Problemas frecuentes

| Síntoma | Causa probable | Qué hacer |
|---|---|---|
| `Solo existe una de las dos claves` | Falta una de las dos claves en `%LOCALAPPDATA%\IncideSec` | No regenerar. Restaurar con `Importar -Confirmo` (si existe copia) o consultar §6.11 |
| `No se pudo descifrar ... (otro usuario o equipo)` | DPAPI solo descifra con el mismo usuario de Windows y el mismo equipo | Usar la copia de respaldo (§6.10) desde el usuario original |
| `La ruta esta dentro del repositorio` o `... OneDrive` | Ruta de copia no permitida | Usar una carpeta fuera del repositorio y de OneDrive |
| `pnpm dev` no arranca en 5173 | Puerto ocupado (`strictPort`) | Cerrar el proceso que lo ocupa; no cambiar el puerto sin ajustar `CORS` |
| No aparece la inscripción TOTP en M-02 | Arranque con `-SinTotp`, o la política de la organización no permite TOTP, o el ADMIN no ha cargado la política | Comprobar §2.2 y §4 |
| Error 403 al abrir `/seguridad` | Falta `SEGURIDAD_LEER` | Ver P4 |
| El código TOTP «no vale» | Reloj del equipo desincronizado o código ya usado | Esperar al siguiente código; sincronizar la hora de Windows |
| El servidor responde `DEMASIADOS_INTENTOS` (429) | Límite de intentos por usuario, IP o desafío | Esperar el tiempo indicado; no es un fallo del TOTP |
| `MFA_FACTOR_ILEGIBLE` (409) al confirmar la inscripción | El secreto pendiente no se puede descifrar con la clave actual (p. ej. `mfa-totp.key` cambiada) | Repetir la inscripción con un factor nuevo. No hay detalle en la respuesta; el log solo registra el id del factor. Decisión D-MFA-LAB-12 |
| En el log al arrancar: `MFA TOTP: ... factor(es) ... OTRA clave AES` (WARN) | Hay factores vigentes cifrados con una clave distinta de la actual (`DiagnosticoClaveTotp`, D-MFA-LAB-13) | Es solo un aviso: no bloquea, no regenera ni descifra nada. Comprobar que `mfa-lab.ps1 Estado` corresponde a la clave esperada; no regenerar claves |

---

## 9. Límites de esta prueba

- No prueba el OTP por correo (apagado; entrega real no verificada).
- No prueba `mfaObligatorio`.
- No sustituye la prueba automática `MfaFuncionalIT` (18 pruebas, informe 2026-11-10).
- Hallazgos de auditoría abiertos que la prueba no cubre: canario de la clave TOTP al arrancar (cambiar `INCIDESEC_MFA_TOTP_KEY` invalida los TOTP inscritos con 401 y solo deja log; el auditor citó `INCIDESEC_TEST_TOTP_KEY`, nombre que no existe en el código: POR VERIFICAR); `MfaService.confirmarTotp` devuelve 500 si el secreto pendiente es ilegible; STARTTLS sin SMTPS 465 y sin verificación de identidad sobre STARTTLS no comprobada.
- No cubre la ejecución de `EmpaquetadoIT` ni el arranque del JAR con `probar-arranque.ps1` (no ejecutados en esta sesión).
- Las pruebas de interfaz automatizadas de este hito usan API simulada, no el backend real.
