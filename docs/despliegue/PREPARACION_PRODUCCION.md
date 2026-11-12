# Preparación de staging y producción (2026-11-12)

Estado: **DISEÑADO. Nada publicado.** No se contrató ningún servicio, no se modificó DNS y no se abrió ningún túnel.
Complementa, sin repetir: `DIAGNOSTICO_DESPLIEGUE.md` (bloqueantes B1–B15 y ensayo del 2026-11-11), `GUIA_STAGING_PRIVADO.md` (puesta en marcha), `MFA_STAGING.md` y `GUIA_EVALUADORES.md`.

## 1. Lista de comprobación del staging privado
| Requisito | Estado | Dónde |
|---|---|---|
| Base independiente `incidesec_staging` (nunca `incidesec_dev` ni `Incidesec_test`) | Preparado y ensayado en el portátil (2026-11-11) | `deploy/staging/preparar-bd.sh`, B1 |
| Rol de BD con privilegios mínimos (`incidesec_app`) | Preparado y ensayado | B5 |
| Solo datos ficticios; cuentas de evaluador | Diseño; **cuentas no creadas** | `GUIA_STAGING_PRIVADO.md` §4, B13 |
| HTTPS en un solo origen (Caddy, Let's Encrypt) | Preparado; **no ejecutado** (no hay VPS ni dominio) | `deploy/staging/Caddyfile`, B12 |
| Cookie `__Host-` Secure/HttpOnly/SameSite=Strict, CSRF, `Origin` | Ensayado con el perfil `staging` en el portátil | B2, B7 |
| CSP, HSTS, `Referrer-Policy`, `X-Frame-Options` | En Caddy; `Referrer-Policy` también en el backend desde 2026-11-12 | `Caddyfile`, `SecurityConfig` |
| CORS = origen público | Variable `INCIDESEC_CORS_ORIGINS` | B7 |
| Secretos fuera del repositorio | `.env` con permisos 600, generado en el servidor | B4 |
| Respaldos | `deploy/staging/respaldo.sh`; **restauración no probada en un servidor** | B11 |
| Monitoreo | **Pendiente**: solo registros de Caddy y del backend (sin cabeceras sensibles). Falta alerta de caída y de espacio en disco | — |
| SMTP real (OTP por correo e invitaciones) | **Bloqueado**: requiere proveedor y credenciales del estudiante | `GUIA_SMTP_Y_OTP_CORREO.md` §3.1, B8 |
| Verificación de enlaces de invitación | Implementado detrás de V6; **V6 no aplicada** | `PROPUESTA_SUPERADMIN_PLATAFORMA.md` §8 |
| MFA TOTP | Apagado en staging: `GuardiaTotpLaboratorio` solo lo permite con el perfil `test` (decisión pendiente) | B3, `MFA_STAGING.md` |
| Límites del LLM | En código: 2 consultas concurrentes, 20 preguntas por usuario cada 10 min, 12 000 caracteres de contexto, 700 tokens, 120 s | `application.properties` (`incidesec.llm.*`) |
| Ollama nunca expuesto | El cliente solo acepta loopback salvo `incidesec.llm.permitir-remoto=true` | `ProveedorLlm` |

## 2. Opciones para el LLM en staging
El modelo validado en el laboratorio es `qwen2.5:7b-instruct` en Ollama, en el portátil del estudiante. Las cifras de costo y latencia **no se midieron**: se indican como «por verificar».

| Opción | Cómo funciona | Ventajas | Riesgos y límites |
|---|---|---|---|
| **A. VPS sin LLM** | `INCIDESEC_LLM_HABILITADO=false`. El asistente responde `LLM_DESHABILITADO`; el resto del sistema funciona | Lo más simple y barato. Ningún dato sale del VPS. Nada que exponer | El tribunal no ve el asistente en vivo en staging |
| **B. VPS + LLM en el portátil** | Ollama sigue en `127.0.0.1` del portátil. Un canal privado (WireGuard o Tailscale) lo une al VPS. El backend del VPS usa la IP privada con `permitir-remoto=true` | Reutiliza el modelo ya validado. Sin costo de GPU | El portátil debe estar encendido durante la evaluación. Los datos ficticios viajan al portátil. Hay que restringir el canal al puerto 11434 y solo desde el VPS. Latencia por verificar |
| **C. VPS con GPU** | Ollama en el mismo VPS, ligado a `127.0.0.1` | Asistente siempre disponible; nada sale del servidor | Costo mensual alto (por verificar). Más superficie que administrar |
| **D. Proveedor externo (API compatible con OpenAI)** | `INCIDESEC_LLM_URL` del proveedor, `INCIDESEC_LLM_API_KEY`, `permitir-remoto=true` | Sin hardware propio | Los datos de incidentes salen a un tercero. Exige términos de tratamiento de datos y autorización expresa. No aceptable con datos reales de una PYME sin esa revisión. Requiere validar que el modelo respete citas y redacción |

**Recomendación:** opción **A** para el staging del tribunal, y una demostración del asistente en el portátil (laboratorio). La opción **B** solo si el tribunal pide el asistente en vivo en staging, con canal privado y el portátil disponible. Las opciones C y D requieren decisión de costo y de privacidad del estudiante.

En todas las opciones: Ollama nunca escucha en una interfaz pública, el LLM no ejecuta SQL ni decide qué datos ve (lo decide Spring por organización y permisos), y las respuestas no citan referencias que no existan.

## 3. Bloqueantes y pendientes registrados (no se ocultan)
| # | Pendiente | Tipo |
|---|---|---|
| P1 | VPS, dominio, certificado y correos de los evaluadores | Decisión y gestión del estudiante |
| P2 | Cuentas de evaluador | Se crean tras el bootstrap de staging |
| P3 | SMTP real (OTP por correo e invitaciones) | Credenciales del estudiante |
| P4 | Aplicar V6 (SUPERADMIN) en `Incidesec_test` y después en staging | Aprobación específica + respaldo verificable |
| P5 | TOTP fuera del laboratorio (staging) | Decisión: reemplazar `GuardiaTotpLaboratorio` con su prueba |
| P6 | Matriz de riesgo 5×5 sin modelo aprobado por la organización | Los modelos no aprobados no se presentan como aprobados |
| P7 | IA multiclase sin etiquetas humanas | Sin modelo validado, la clasificación queda NO DISPONIBLE |
| P8 | n8n | Solo diseño; nunca decide sobre seguridad |
| P9 | Postfix/Rspamd | Pendiente; el SMTP saliente de OTP no es ese gateway |
| P10 | Wazuh real | Cliente PULL probado solo contra un simulador; Wazuh no está instalado |
| P11 | Usabilidad con personas | Cuestionario listo en `GUIA_EVALUADORES.md`; sin participantes todavía |
| P12 | Monitoreo y prueba de restauración del respaldo | Pendiente en el servidor |
