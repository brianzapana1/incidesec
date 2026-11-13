# Despliegue gratuito para la demostración privada: opciones verificadas y GO/NO-GO

Fecha: 2026-11-12 (noche). Estado: **DISEÑADO**. No se creó ninguna cuenta, túnel, dominio ni servicio; no se ingresó ninguna tarjeta. Complementa `NUBE_INCIDESEC_LLM_GO_NOGO.md` (alternativas de pago) y `GUIA_STAGING_PRIVADO.md`.

**Equipo de referencia: el PC de escritorio** (Windows, 32 GB de RAM, RTX 3060 Ti de 8 GB, Ollama + `qwen2.5:7b-instruct` local). No es la laptop. Wazuh no está instalado en ninguno de los dos.

## 1. Restricciones del código actual que deciden la arquitectura
| Restricción (verificada en el código o en documentos previos) | Consecuencia |
|---|---|
| Sesión en cookie `__Host-`, `SameSite=Strict`, verificación de `Origin` y CSRF de doble envío (`DIAGNOSTICO_DESPLIEGUE.md` B7) | Frontend y `/api` deben compartir **un solo origen HTTPS**. Un frontend en Cloudflare Pages y una API en otro dominio rompen el login, salvo que un proxy del mismo origen reenvíe `/api` |
| El LLM solo se usa por loopback, salvo `permitir-remoto=true` con https y autorización (`ProveedorLlm`) | Qwen en el PC solo se usa sin cambios si el backend corre en el mismo PC |
| Ollama no tiene autenticación propia | Nunca se expone a internet |
| Evidencias en almacenamiento privado en disco (`EvidenciaAlmacen`) | Un disco efímero (planes gratuitos sin volumen) las pierde |
| OTP por correo con SMTP (`-ConfigurarSmtp`) | Un host que bloquee 465/587 deja sin OTP por correo; TOTP sigue funcionando |
| Secretos con DPAPI de Windows (`%LOCALAPPDATA%\IncideSec`) | Solo descifran en ese usuario y equipo: un host Linux exige secretos nuevos |
| Respuesta en vivo NDJSON sin `Content-Length` (D-IA-33) | El túnel o proxy no debe acumular la respuesta |

## 2. Opciones evaluadas (fuentes consultadas el 2026-11-12; verifique antes de usar)
| Servicio | Gratis | Limitaciones relevantes para IncideSec | Veredicto |
|---|---|---|---|
| **Render Free** (backend) | Sí | Bloquea la salida a los puertos 25, 465 y 587: sin SMTP [R1]. Se suspende por inactividad (arranque en frío de un JAR de Spring). Sin disco persistente: evidencias perdidas | **NO-GO** para el backend actual |
| **Koyeb Free** | Sí, con dudas | 512 MB y 0,1 vCPU, se apaga a la hora sin tráfico, sin volúmenes; desde febrero de 2026 pediría tarjeta [K1] | **NO-GO** (memoria y disco) |
| **Oracle Cloud Always Free** | Sí | Ampere A1 recortado a 2 OCPU y 12 GB desde el 15-06-2026; capacidad escasa («out of capacity») [O1] | Posible para backend y PostgreSQL, pero sin GPU (Qwen solo por CPU, lento) y con riesgo de no conseguir capacidad. **Alternativa, no recomendada** |
| **Neon Free** (PostgreSQL) | Sí | 1 GB por proyecto, cómputo suspendido a los 5 min sin uso y cupo mensual de horas [N1] | Válido para la base de una demo |
| **Supabase Free** | Sí | 500 MB; el proyecto se pausa tras una semana sin uso y se reanuda a mano [N2] | Válido con cuidado |
| **Cloudflare Pages** (frontend) | Sí | 500 compilaciones al mes, sin tope de ancho de banda declarado [C1]. Otro origen distinto de la API (ver §1) | Solo con proxy `/api` del mismo origen; **no necesario** con la opción recomendada |
| **Cloudflare Quick Tunnel** (`trycloudflare.com`) | Sí | **No admite SSE** según la documentación; sin garantía de disponibilidad; máximo 200 peticiones en curso [T1]. La respuesta en vivo es NDJSON (no SSE): **no probado** | **NO-GO** |
| **Cloudflare Tunnel con nombre** | El túnel sí; **requiere un dominio** en Cloudflare (el registro del dominio tiene costo) [T2] | Admite streaming según las comparativas; Access gratuito hasta 50 usuarios para restringir a los evaluadores | GO si el estudiante ya tiene o compra un dominio |
| **Tailscale Funnel** | Sí (Personal: solo uso no comercial; una evaluación académica encaja) | HTTPS en `<tailnet>.ts.net`, puertos 443/8443/10000, ancho de banda limitado y no publicado, en beta; streaming **no documentado** [F1][F2] | **GO condicionado** a probar la respuesta en vivo |

## 3. Arquitectura recomendada a $0 (sin cambiar la arquitectura del código)
**Todo en el PC de escritorio, publicado por un túnel saliente:**

```
Navegador del evaluador --HTTPS--> Tailscale Funnel (o túnel Cloudflare con dominio) --> PC de escritorio:
   Caddy (único origen: SPA + /api, sin compresión de NDJSON, flush_interval -1)
   ├── Spring Boot (perfil staging) → PostgreSQL local, base NUEVA incidesec_staging (nunca Incidesec_test ni incidesec_dev)
   ├── Servicio Python de IA (127.0.0.1)
   └── Ollama + Qwen (127.0.0.1, nunca expuesto)
   SMTP saliente desde el PC (Gmail con -ConfigurarSmtp); TOTP como segundo factor principal
```

**Por qué esta opción:**
- Respeta el origen único, el LLM por loopback, las evidencias en disco persistente, el SMTP y los secretos DPAPI (mismo equipo y usuario).
- No requiere cambios de código: solo configuración de staging.
- Costo: $0 con Tailscale Funnel; el dominio si se usa Cloudflare.

**Limitaciones que el estudiante debe aceptar:**
- **El PC debe estar encendido, conectado y con la sesión de Windows iniciada durante todas las pruebas** de los tutores. Si se apaga, IncideSec no responde.
- Ancho de banda y latencia dependen de la conexión de la casa y del relevo del túnel.
- El PC pasa a ser servidor: actualizaciones, firewall y antivirus deben revisarse. Se recomienda una cuenta de Windows dedicada.
- Datos de demostración `[DEMO]` solamente; cuentas individuales con MFA y sin roles de administración (`GUIA_STAGING_PRIVADO.md` §4).

**Variante con base en la nube** (si se quiere desacoplar la base del PC): Neon Free para `incidesec_staging`. Las evidencias siguen en el disco del PC. No aporta disponibilidad: el backend y Qwen siguen en el PC.

## 4. GO/NO-GO de la demostración privada (2026-11-12)
| Requisito | Estado |
|---|---|
| Origen único con Caddy en Windows | PREPARADO (`deploy/staging/Caddyfile`); falta la variante para Windows sin Docker; NO ENSAYADO |
| Base `incidesec_staging` nueva y datos DEMO | Diseñado (`GUIA_STAGING_PRIVADO.md`); NO creado |
| Túnel (Funnel o Cloudflare con dominio) | NO creado (requiere autorización) |
| Respuesta en vivo a través del túnel por HTTPS real | **NO PROBADA**: obligatoria antes de enviar el enlace |
| SMTP desde el PC | Configurado en el laboratorio; la entrega a un buzón externo sigue NO EJECUTADA (`ESTADO_ACTUAL.md`) |
| Cuentas de evaluadores con MFA | Diseñadas; NO creadas |

**Veredicto: NO-GO hoy; GO** cuando el estudiante autorice crear el túnel y la base de staging y se ejecuten:
1. Login con MFA por la URL pública.
2. Aislamiento entre las organizaciones A y B.
3. El primer fragmento de Nexo visible antes del final, en un navegador real y por HTTPS.
4. Detener una respuesta.
5. Una evidencia subida y leída.

## Fuentes
- [R1] [Render: Deploy for Free](https://render.com/docs/free)
- [K1] [Koyeb free tier (freetier.co)](https://freetier.co/directory/products/koyeb), [State of Free Hosting 2026](https://snapdeploy.dev/state-of-free-hosting)
- [O1] [InfoQ: Oracle reduce a la mitad Ampere A1](https://www.infoq.com/news/2026/07/oracle-cloud-free-tier-limits/), [terminalbytes: 2 OCPU/12 GB](https://terminalbytes.com/oracle-cloud-free-tier-changes-2026/)
- [N1] [Neon: límites del plan Free](https://neon.com/faqs/free-plan-limits-and-quotas)
- [N2] [Supabase vs Neon 2026](https://www.draxlr.com/blogs/supabase-vs-neon/)
- [C1] [Cloudflare Pages: límites](https://developers.cloudflare.com/pages/platform/limits/index.md)
- [T1] [Quick Tunnels (documentación de Cloudflare, copia)](https://cloudflare-docs.justalittlebyte.ovh/cloudflare-one/connections/connect-networks/do-more-with-tunnels/trycloudflare/), [trycloudflare: guía](https://stackharbor.com/en/knowledge-base/cf-quick-tunnel-trycloudflare-guide/)
- [T2] [Guía de Cloudflare Tunnel (flaviocopes)](https://flaviocopes.com/cloudflare-tunnel/), [Cloudflare Tunnel 2026](https://tech-insider.org/cloudflare-tunnel-setup-2026-homelab/)
- [F1] [Tailscale Funnel (documentación)](https://tailscale.com/docs/features/tailscale-funnel)
- [F2] [Tailscale Funnel: puertos y límites](https://www.ssdnodes.com/learn/tailscale-funnel-limits-and-ports)
