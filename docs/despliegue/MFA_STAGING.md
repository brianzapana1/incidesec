# MFA en staging

> **Actualización 2026-11-16: IMPLEMENTADO** (D-SEC-MFA-STAGING). `GuardiaTotpLaboratorio` admite TOTP con el perfil `staging` solo si se cumplen tres condiciones: `incidesec.seguridad.mfa.totp-autorizado-staging=true` (`INCIDESEC_MFA_TOTP_AUTORIZADO_STAGING`), cookie `Secure` y `modo-local=false`. Además, el arranque falla si `test` y `staging` están activos a la vez. Probado: `GuardiaTotpLaboratorioTest` y arranque `staging` en base temporal. NO VALIDADO con teléfono sobre la URL pública. Uso: `deploy/demo-windows/iniciar-demo.ps1`. El resto de este documento es el diseño original del 2026-11-12.

Fecha: 2026-11-12. **Estado: DISEÑADO.**
- En el laboratorio, TOTP queda habilitado por defecto con `iniciar.cmd lab` y lo protege `GuardiaTotpLaboratorio`, que solo lo admite con el perfil `test`.
- En staging (perfil `staging`) **TOTP sigue bloqueado**: la guarda hace fallar el arranque si se activa.
- Habilitarlo en staging exige un cambio de código aprobado, porque se trata de un servidor accesible desde fuera.

## Por qué no se reutiliza el laboratorio
- Las claves del laboratorio (`INCIDESEC_MFA_SECRET`, `INCIDESEC_MFA_TOTP_KEY`) están protegidas con DPAPI y ligadas a la cuenta de Windows del estudiante. **Nunca** se copian a un servidor.
- El perfil `test` relaja controles propios del laboratorio (Bearer, SMTP local), así que no se usa en staging.

## Diseño propuesto para staging
| Aspecto | Decisión |
|---|---|
| Habilitación | Propiedad explícita nueva `incidesec.seguridad.mfa.totp-autorizado-staging=true`. Solo vale con el perfil `staging`, cookie `Secure` y `modo-local=false`; la guarda la exige junto a `totp-disponible=true`. Requiere aprobación y cambio de `GuardiaTotpLaboratorio` |
| Claves | Generadas **en el VPS** (`openssl rand -base64 32`, dos valores distintos) y guardadas en `deploy/staging/.env` (modo 600, fuera de Git). Copia de respaldo cifrada con frase de paso, guardada fuera del servidor. **Nunca se regeneran**: perder `INCIDESEC_MFA_TOTP_KEY` invalida todos los factores |
| Continuidad | Usar `incidesec.seguridad.mfa.dominios-continuidad` con el dominio de la organización demo: si la clave no corresponde a los factores inscritos, el arranque aborta sin tocar nada |
| Transporte | Solo HTTPS (Caddy), cookie `__Host-` con `Secure`, HSTS. El QR se genera en el navegador; el secreto nunca viaja por correo |
| Política | `mfaObligatorio` sigue en **false** hasta completar la prueba con teléfonos reales. Cada organización decide `totpPermitido` |
| Recuperación | Códigos de un solo uso y restablecimiento por un administrador con `USUARIOS_EDITAR` + `SEGURIDAD_CONFIGURAR`, que exige reautenticación y queda auditado. Para el administrador de la organización demo, el SUPERADMIN futuro (ver `PROPUESTA_SUPERADMIN_PLATAFORMA.md`) |
| OTP por correo | Solo con un SMTP real autorizado (STARTTLS 587 o SMTPS 465, autenticación, verificación de identidad del servidor) y un remitente del dominio con SPF/DKIM. Mailpit **no** se usa en staging |

## Pasos previos a activarlo (lista de comprobación)
1. Aprobar y aplicar el cambio de la guarda, con pruebas: no se habilita sin `staging` + `Secure` + la propiedad explícita.
2. Generar las claves en el VPS y probar la restauración de su copia.
3. Reproducir con el laboratorio el E2E `mfa-totp.spec.ts` contra la URL HTTPS de staging, con una cuenta de prueba.
4. Hacer la prueba manual con teléfono (Google o Microsoft Authenticator): inscripción, login, código incorrecto, recuperación.
5. Solo después, decidir por organización si se activa `mfaObligatorio`.
