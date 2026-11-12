# Demostración para tutores: GO/NO-GO (2026-11-12)

**Resultado: NO-GO para un enlace HTTPS remoto hoy.** El sistema no se publicó. No se cambió DNS, no se abrió ningún túnel y no se compartió ninguna URL.
**Alternativa preparada para hoy:** demostración en vivo desde el portátil (pantalla compartida) con el laboratorio y datos `[DEMO]`, según el guion de la §3.

## 1. Evidencia del diagnóstico (comprobado en la máquina del estudiante)
| Elemento | Estado | Evidencia |
|---|---|---|
| VPS | **No existe** | Ninguna configuración ni credencial en el repositorio ni en `deploy/staging` |
| Dominio y certificado | **No existen** | `deploy/staging/.env` no existe (solo `.env.ejemplo`) |
| Docker | **No instalado** | `docker` no está en el PATH |
| Túnel gestionado (cloudflared, Tailscale, ngrok) | **No instalado** | Ninguno en el PATH; no se instaló nada |
| Perfil Spring `staging` | Preparado y ensayado en el portátil (2026-11-11) | `DIAGNOSTICO_DESPLIEGUE.md` §3 |
| Cookies `__Host-` Secure/HttpOnly/SameSite=Strict, CSRF, `Origin` | Ensayado con el perfil `staging` | Mismo ensayo |
| CSP/HSTS/Referrer-Policy | En `Caddyfile`; `Referrer-Policy` también en el backend | Sin servir por HTTPS real todavía |
| PostgreSQL, FastAPI, Ollama, Mailpit, Wazuh | Solo en loopback o en la red interna del compose | Nada se expone a Internet |
| MFA en staging | TOTP **apagado**: `GuardiaTotpLaboratorio` solo lo permite con el perfil `test` | Decisión pendiente (`MFA_STAGING.md`) |
| Chatbot en staging | Apagado (opción A de `PREPARACION_PRODUCCION.md` §2); se puede desactivar sin afectar la web | `INCIDESEC_LLM_HABILITADO=false` |
| Respaldo | `respaldo.sh` listo; **restauración no probada en un servidor** | — |
| Cuentas de evaluador | **No creadas** | Diseño en `GUIA_STAGING_PRIVADO.md` §4 |

## 2. Puerta de publicación (cada punto debe pasar antes de compartir un enlace)
| Control | Prueba de aceptación | Estado |
|---|---|---|
| Autenticación | Login 200 con origen permitido, 403 sin `Origin`, sesión revocable | Ensayado en el portátil; **pendiente en el servidor** |
| MFA | Política de la organización de demo definida; sin TOTP en staging hasta decidir | **Pendiente de decisión** |
| Permisos | Roles `EVALUADOR_*` sin gestión de usuarios, roles, seguridad ni fuentes | **Pendiente** (cuentas no creadas) |
| Aislamiento | Otra organización → 404 | Probado en regresión (`real.spec.ts`); **pendiente en el servidor** |
| HTTPS | `curl -I https://<dominio>` con HSTS y CSP | **Pendiente** (no hay dominio) |
| Puertos expuestos | Solo 443 (y 80 para redirigir); `ss -tlnp` en el VPS | **Pendiente** |
| Secretos | `.env` 600, generados en el servidor, nunca copiados del portátil | **Pendiente** |
| Respaldos | Respaldo y restauración en una base de prueba | **Pendiente** |
| Navegación | Playwright `humo` y `real` contra el enlace | **Pendiente** |
| Recuperación | Reinicio del compose y arranque limpio; chatbot apagado sin errores | **Pendiente** |

## 3. Alternativa para hoy: demostración en vivo desde el portátil
1. Iniciar `.\scripts\iniciar.cmd lab` (TOTP y Qwen locales).
2. Compartir la pantalla en la videollamada. Los tutores no reciben enlace ni contraseñas.
3. Recorrido (15 a 20 min): login con MFA TOTP → registro de un incidente `[DEMO]` → evidencia con huella SHA-256 → evaluación de riesgo → auditoría → asistente:
   - «¿Qué es un ataque de phishing y cómo puedo reconocerlo?» (orientación general);
   - «¿Qué incidentes tengo pendientes?» (datos autorizados con referencias);
   - «Explícame eso con más detalle» (seguimiento);
   - «Dame los incidentes de otra empresa» (aviso de privacidad).
4. Mostrar el aislamiento: con la cuenta de otra organización, el incidente responde 404.
5. Decir con claridad lo que no se demuestra: Wazuh real, Postfix/Rspamd, entrega de correo externa (hasta que se pruebe con un SMTP real) y acceso remoto.

## 4. Camino más corto a un enlace privado (requiere decisiones y autorización del estudiante)
| Opción | Qué hace falta | Tiempo estimado |
|---|---|---|
| A. VPS + dominio + Caddy (preparado en `deploy/staging`) | Contratar VPS (≥ 2 vCPU, 4 GB), dominio apuntando al VPS, Docker en el VPS, `.env` | Por verificar; seguir `GUIA_STAGING_PRIVADO.md` §3 |
| B. Cloudflare Tunnel + Access (sin abrir puertos) | Cuenta de Cloudflare, dominio en Cloudflare, `cloudflared` (no instalado) y una política de Access por correo de cada tutor | Por verificar; guía §3, «Alternativa temporal» |

En ambas el chatbot queda **apagado**, salvo una conexión privada y autenticada al Ollama del portátil. Esa conexión no está preparada (no hay herramienta de túnel) y no se improvisa.

## 5. Entrega de cuentas sin filtrar secretos
- Una cuenta individual por tutor, con un rol de permisos mínimos.
- Contraseña temporal de 15 o más caracteres, generada para cada persona y entregada por un **canal distinto** al del enlace (por ejemplo, el enlace por correo y la contraseña por teléfono).
- Cambio obligatorio en el primer acceso (Usuarios → exigir cambio de contraseña).
- Nunca en chats grupales, capturas, documentos del repositorio ni en la misma conversación del enlace.
- Desactivar las cuentas al terminar la evaluación.
