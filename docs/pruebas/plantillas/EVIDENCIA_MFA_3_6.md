# Plantilla de evidencia: MFA TOTP de laboratorio (apartados 3.6 y 3.8)

Uso: registrar aquí el resultado de cada paso de `docs/pruebas/GUIA_PRUEBA_MFA_LABORATORIO.md` (IDs M-00 a M-29). **Todo está en blanco.** No registre como ejecutado lo que no lo esté. Estado de partida: **PREPARADO, NO EJECUTADO**.

Valores permitidos de «Resultado obtenido»: `CUMPLE`, `NO CUMPLE`, `NO EJECUTADO`, `NO APLICA`. Si no cumple, describa el síntoma en una frase, sin datos sensibles.

---

## 0. Datos generales de la sesión de prueba

| Campo | Valor |
|---|---|
| Fecha de ejecución (AAAA-MM-DD) | |
| Commit del código probado (`git rev-parse --short HEAD` y cambios sin commit: sí/no) | |
| Entorno (equipo, Windows, navegador y versión, Node y pnpm) | |
| Base de datos (debe ser `Incidesec_test`) | |
| Respaldo previo verificado (sí/no; SHA-256 registrado en el procedimiento, no aquí) | |
| Vía de habilitación de TOTP en A: pantalla `/seguridad` (preferida) o SQL alternativo (si SQL: autorización, respaldo y fecha) | |
| Organización de prueba (`lab-brian-a.example` / `lab-brian-b.example`) | |
| Ejecutor (nombre del estudiante) | |
| Revisor (si lo hay) | |

---

## 1. Aviso sobre capturas y datos sensibles

- **Oculte antes de guardar cualquier captura:** la clave manual TOTP, la URI `otpauth`, cualquier código QR, los 10 códigos de recuperación, los códigos de la aplicación autenticadora, las contraseñas, las frases de paso, las cookies y los valores de las variables de entorno.
- **Nombre sugerido de captura:** `MFA-<ID>-<AAAAMMDD>-<resultado>.png`, por ejemplo `MFA-M-07-20261110-CUMPLE.png`.
- **Dónde guardarla:** fuera del repositorio y de OneDrive. No se suben capturas al repositorio.
- **Sin capturas:** anote «sin captura» y el motivo.

---

## 2. Índice de pasos

Requisito: `3.6` y `3.8` según la indicación del estudiante (apartados del documento académico; redacción no contrastada). Identificadores RF: ver `docs/academico/MATRIZ_TRAZABILIDAD.md`.

| ID | Objetivo breve | Requisito | Resultado esperado (resumen) | Resultado obtenido | Evidencia (nombre de captura) | Fecha | Ejecutor |
|---|---|---|---|---|---|---|---|
| M-00 | Habilitar TOTP permitido en A desde `/seguridad` (sin `mfaObligatorio`) | 3.6 | Guardado y auditado | | | | |
| M-01 | Login inicial sin factor | 3.6 | Entra sin código | | | | |
| M-02 | Ver factores en Mi cuenta | 3.6 | Opción de inscribir TOTP | | | | |
| M-03 | Inscribir TOTP con contraseña | 3.6 | Clave manual y URI (no se registran) | | | | |
| M-04 | Confirmar TOTP y recibir códigos de recuperación | 3.6 | 10 códigos, una sola vez | | | | |
| M-05 | Cerrar sesión | 3.6 | Vuelve al login | | | | |
| M-06 | Login con contraseña y paso de segundo factor | 3.6 | Pide código | | | | |
| M-07 | Entrar con código TOTP vigente | 3.6 | Entra | | | | |
| M-08 | Código TOTP repetido | 3.6 | Rechazo `MFA_INVALIDO` 401 | | | | |
| M-09 | Código erróneo | 3.6 | Rechazo `MFA_INVALIDO` 401 | | | | |
| M-10 | Entrar con código de recuperación | 3.6 | Entra | | | | |
| M-11 | Código de recuperación repetido | 3.6 | Rechazo `MFA_INVALIDO` 401 | | | | |
| M-12 | Desafío vencido (más de 10 min) | 3.6 | Rechazo `MFA_INVALIDO` 401 | | | | |
| M-13 | Regenerar con contraseña incorrecta | 3.6 | Rechazo `REAUTENTICACION_REQUERIDA` 403 | | | | |
| M-14 | Regenerar con contraseña correcta; códigos antiguos inválidos | 3.6 | 10 códigos nuevos; antiguos rechazados | | | | |
| M-15 | Revocar factor TOTP | 3.6 | 204; el factor deja de estar activo | | | | |
| M-16 | Restablecer MFA por administrador | 3.8 | Factor retirado; sin secretos en pantalla | | | | |
| M-17 | Restablecer MFA de uno mismo | 3.8 | Rechazo `AUTO_OPERACION` 409 (o equivalente) | | | | |
| M-18 | Login de usuario de la organización B | 3.8 | Entra sin código (TOTP no permitido en B) | | | | |
| M-19 | Aislamiento de usuarios entre organizaciones | 3.8 | La lista de B no muestra usuarios de A | | | | |
| M-20 | Inscripción TOTP en B | 3.8 | No se ofrece o error (POR VERIFICAR el código) | | | | |
| M-21 | Cookie de sesión: nombre, HttpOnly, SameSite | 3.8 | `incidesec_sid`, HttpOnly, SameSite=Strict | | | | |
| M-22 | `document.cookie` no muestra la cookie | 3.8 | La cookie no aparece | | | | |
| M-23 | Storage sin datos sensibles | 3.8 | Solo preferencias | | | | |
| M-24 | Cabecera `X-XSRF-TOKEN` en petición POST | 3.8 | Presente; sin `accessToken` en el cuerpo del login | | | | |
| M-25 | Sesión invalidada tras cerrar sesión | 3.8 | Vuelve al login | | | | |
| M-26 | Copia de respaldo cifrada (`Exportar`) | 3.8 | Archivo escrito fuera del repositorio | | | | |
| M-27 | Restauración (`Importar`), opcional | 3.8 | Huellas coinciden con la copia | | | | |
| M-28 | Efectos de perder la clave (solo lectura de la guía) | 3.8 | Procedimiento leído; sin ejecución | | | | |
| M-29 | Reversión de `totp_permitido` | 3.8 | `totp_permitido = false`; login sin código | | | | |

---

## 3. Bloque de detalle por paso (copiar uno por cada ID ejecutado)

```
ID:                       M-__
Requisito:                3.__ (ID por confirmar con el documento académico)
Objetivo:
Precondiciones:           (ver guía §1 y §2; sin secretos)
Datos de entrada:         (tipo de dato: p. ej. «código TOTP vigente», «contraseña correcta»; NUNCA el valor)
Resultado esperado:
Resultado obtenido:      [CUMPLE | NO CUMPLE | NO EJECUTADO | NO APLICA]
Descripción del síntoma (si NO CUMPLE, sin datos sensibles):
Evidencia (nombre de captura o «sin captura» + motivo):
Fecha (AAAA-MM-DD HH:MM):
Commit:
Entorno:
Ejecutor:
```

---

## 4. Resumen de la sesión (completar al terminar)

| Concepto | Cifra |
|---|---|
| Pasos ejecutados | |
| CUMPLE | |
| NO CUMPLE | |
| NO EJECUTADO | |
| NO APLICA | |
| Pasos que requieren decisión del estudiante | |

Estado final que puede declararse: **PROBADO MANUALMENTE POR EL ESTUDIANTE** solo si los pasos están anotados con su resultado. **VALIDADO** solo tras la confirmación del criterio académico por el estudiante. Ninguna de las dos se declara por defecto.

---

## 5. OTP por correo (no ejecutado)

Estado: **preparado, apagado, sin validación.** Para activarlo harían falta, todo a la vez: un servidor SMTP de prueba autorizado; STARTTLS verificado con la configuración de `application.properties` (`starttls.required=true`, `ssl.checkserveridentity=true`); un buzón receptor controlado por el estudiante; y una decisión expresa de activar `incidesec.seguridad.mfa.correo-disponible`. Hasta entonces, no hay evidencia de entrega real. Sin esta sección completada, el OTP por correo no se cuenta en el apartado 3.6.
