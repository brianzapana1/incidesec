# IncideSec y su asistente de IA en la nube: alternativas, costos y GO/NO-GO

Fecha: 2026-11-12. Estado: **DISEÑADO**. No se contrató ningún servicio, no se configuró DNS, no se abrió ningún túnel y no se publicó nada.

Complementa `GUIA_STAGING_PRIVADO.md` (Hito P), que sigue vigente para el backend, el frontend y PostgreSQL. Aquí se añade lo que faltaba: el modelo de lenguaje (Qwen) y la respuesta en vivo.

## 1. Qué hay que alojar

| Componente | Recursos medidos o declarados | Exposición |
|---|---|---|
| Frontend React (estático) y Caddy (HTTPS, único origen) | Mínimos | Único punto público (443) |
| Backend Spring Boot (JAR) | 2 vCPU y 4 GB según `GUIA_STAGING_PRIVADO.md` §2 | Solo red interna |
| PostgreSQL (`incidesec_staging`, base nueva) | 30 GB de disco con evidencias y respaldos | Sin puerto público |
| Servicio de IA Python (clasificador) | Ligero (CPU) | 127.0.0.1 con token |
| Ollama con `qwen2.5:7b-instruct` Q4_K_M | **≈ 6,1–6,3 GB de VRAM** medidos (`nvidia-smi`, RTX 3060 Ti 8 GB) y 4,7 GB de disco; 73–77 tokens/s de salida (`docs/pruebas/2026-11-12/RENDIMIENTO_QWEN.md`) | **Nunca público**. El backend exige loopback salvo `permitir-remoto=true` con https y autorización |
| SMTP saliente (OTP) | Cuenta existente (`-ConfigurarSmtp`) | Saliente |

**Capacidad:** una respuesta de unos 300 tokens tarda unos 4 s en generarse con una GPU de esta clase. El backend permite 2 generaciones simultáneas (`incidesec.llm.max-concurrentes=2`); por encima responde `LLM_OCUPADO` (503) y 20 preguntas por usuario cada 10 min. Para evaluadores (menos de 5 personas a la vez) basta una GPU de 8 GB o más. Esto es una **estimación**: no se midió carga concurrente con el modelo real.

## 2. Alternativas y costo mensual

Los precios son de fuentes de terceros consultadas el 2026-11-12 y **no se confirmaron en las páginas oficiales**. Hetzner cambió precios el 15-06-2026 y las fuentes no coinciden. Verifique antes de contratar. Precios sin impuestos.

| | A. VPS + Qwen en el portátil | B. Servidor con GPU propio | C. VPS + inferencia externa |
|---|---|---|---|
| Dónde corre Qwen | Portátil del estudiante (RTX 3060 Ti) | Servidor dedicado con GPU (todo en una máquina) | API de un tercero (p. ej. OpenRouter) |
| Enlace backend → LLM | Túnel SSH inverso hacia `127.0.0.1:11434` del VPS (sin puerto público) | Loopback en la misma máquina (código sin cambios) | HTTPS a internet con clave de API (`permitir-remoto=true`) |
| Costo mensual de cómputo | VPS de 4 vCPU y 8 GB: ≈ **48 USD** (DigitalOcean Basic) [1]. Hetzner CPX31 EE. UU.: ≈ 73,49 USD [2] (UE: dato no confiable tras el cambio de precios) | Hetzner GEX44 (RTX 4000 SFF Ada, 20 GB): **184 €/mes + 79 € de alta** según la mayoría de las fuentes; otra fuente indica ≈ 234 € [3][4]. GPU por horas: RunPod RTX 4090 Secure Cloud ≈ **0,89 USD/h** (≈ 650 USD si encendida 24/7) [5] | VPS como en A + ≈ 0,10 USD por millón de tokens de entrada y 0,20 por millón de salida para Qwen2.5-7B en OpenRouter [6]. Con unos 4 500 tokens de entrada y 400 de salida por pregunta: ≈ 0,0005 USD por pregunta (≈ 0,5 USD por cada 1 000) |
| Disponibilidad | Solo mientras el portátil está encendido y conectado | 24/7 | 24/7, sujeta al proveedor |
| Privacidad | Los datos no salen de equipos del estudiante | Los datos quedan en el servidor contratado | **Los datos de incidentes salen a un tercero**: retención, jurisdicción y subproveedores variables. Exige autorización escrita de cada organización y contrato |
| Riesgos | Latencia y caídas del túnel; el portátil pasa a ser infraestructura | Costo fijo; administración del servidor | Dependencia del proveedor; incumple hoy D-IA-20 (solo local) |

[1] [DigitalOcean Droplets Pricing (2026)](https://cloudpricecheck-com.pages.dev/digitalocean/droplets-pricing), [DigitalOcean Pricing 2026](https://diyai.io/ai-tools/hosting/digitalocean-pricing/) · [2] [Hetzner Cloud Review 2026 (Better Stack)](https://betterstack.com/community/guides/web-servers/hetzner-cloud-review/), [Hetzner Pricing Breakdown 2026](https://deployhandbook.com/pricing/hetzner) · [3] [Hetzner GEX44 a 184 €/mes (bex.co)](https://bex.co/blog/2026/07/13/hetzner-gex44-gpu-pricing-break-even), [Hetzner Cloud for AI Projects 2026 (DEV)](https://dev.to/jangwook_kim_e31e7291ad98/hetzner-cloud-for-ai-projects-complete-gpu-server-setup-cost-breakdown-2026-58i4) · [4] [GPU VPS in 2026 (VPSDEX)](https://vpsdex.com/en/activity/gpu-vps-24gb-cost-comparison-2026/), [GEX44 (looking.house)](https://looking.house/companies/hetzner-com/dedicated-servers/gex44-nvidia-rtx-4000) · [5] [RunPod RTX 4090](https://www.runpod.io/gpu-models/rtx-4090), [RunPod sube Secure Cloud (oct. 2026)](https://www.usagepricing.com/blueprint/activity/runpod-2026-10-15-secure-cloud-second-hike) · [6] [OpenRouter: Qwen2.5 7B Instruct](https://openrouter.ai/compare/qwen/qwen-2.5-7b-instruct/qwen/qwen3.7-max), [Qwen2.5 7B Instruct API Pricing](https://pricepertoken.com/pricing-page/model/qwen-qwen-2.5-7b-instruct). Para A con red privada en vez de túnel SSH: Tailscale Personal es gratis hasta 6 usuarios, pero **solo para uso no comercial**; el plan Standard cuesta 8 USD por usuario al mes [7] ([Tailscale: planes gratuitos](https://tailscale.com/docs/account/manage-plans/free-plans-discounts.md)).

## 3. Recomendación

- **Para la evaluación de los tutores (ventana corta): A**, con el portátil encendido solo durante las sesiones y túnel SSH inverso (`ssh -N -R 127.0.0.1:11434:127.0.0.1:11434 <vps>`, con `autossh` para reconectar). Ollama sigue escuchando solo en loopback en ambos extremos y el código no cambia. Costo: el VPS.
- **Para una organización real: B**, en una sola máquina con GPU (backend, PostgreSQL, Python y Ollama en loopback). Es la opción más simple de asegurar. La opción por horas sirve solo para pruebas: no guarda datos de forma permanente.
- **C solo con autorización expresa** de cada organización. El adaptador ya habla el protocolo OpenAI-compatible con clave (`ProveedorLlm`).

**Bloqueo conocido de A con Docker Compose:** dentro del contenedor del backend, `127.0.0.1` no es el host. El túnel debe terminar en el espacio de red del contenedor del backend (un contenedor auxiliar con `network_mode: service:backend`) o el backend debe correr fuera de Docker con systemd. Está pendiente de diseño detallado y de ensayo. **No** se resuelve abriendo Ollama a la red.

## 4. Respuesta en vivo detrás del proxy

- El backend envía `Content-Type: application/x-ndjson`, `Cache-Control: no-cache, no-transform` y `X-Accel-Buffering: no`, sin `Content-Length`, y vacía el búfer en cada fragmento. Nginx respeta `X-Accel-Buffering: no` salvo que `proxy_ignore_headers` lo excluya ([nginx X-Accel](https://www.Nginx.com/resources/wiki/start/topics/examples/x-accel/), [ngx_http_proxy_module](https://docs.w3cub.com/nginx/http/ngx_http_proxy_module)).
- `deploy/staging/Caddyfile` (2026-11-12): `reverse_proxy` con `flush_interval -1` y compresión limitada a tipos conocidos, para que la respuesta en vivo no se comprima. **PREPARADO, NO ENSAYADO**: en este equipo no hay Caddy ni Docker.
- Cloudflare Tunnel: no se probó si acumula `application/x-ndjson`.
- **Prueba obligatoria antes de publicar:** en un navegador por HTTPS real, el primer fragmento debe aparecer antes del final (DevTools → Network: la respuesta crece). Una prueba en localhost no sirve.

## 5. Seguridad del staging (lo que se suma a `GUIA_STAGING_PRIVADO.md` §6)
- Ollama nunca con `OLLAMA_HOST=0.0.0.0` ni puerto publicado; el túnel solo a loopback.
- Base `incidesec_staging` nueva y solo datos `[DEMO]`: nunca `Incidesec_test` ni `incidesec_dev`.
- Límites de IA vigentes (2 simultáneas; 20 preguntas cada 10 min por usuario). Para más evaluadores, el límite por organización sigue pendiente (M4).
- Cuentas individuales con MFA y sin roles de administración; desactivarlas al terminar.
- Los secretos solo en el `.env` del VPS (`chmod 600`), nunca en el repositorio.

## 6. GO / NO-GO (2026-11-12): **NO-GO para publicar**

| Requisito | Estado |
|---|---|
| Asistente empresarial, respuesta en vivo y aislamiento en el laboratorio | IMPLEMENTADO y PROBADO (ver `docs/pruebas/2026-11-12/`) |
| VPS, dominio y certificado | NO contratado |
| Compose con enlace privado al LLM (bloqueo §3) | NO diseñado en detalle ni ensayado |
| Caddy con la respuesta en vivo por HTTPS real | PREPARADO, NO ENSAYADO |
| Datos DEMO y cuentas de evaluador | Diseñados, no creados |
| Respaldo y restauración en el VPS | Scripts preparados, no ensayados en el VPS |

**Para pasar a GO:**
1. Autorización expresa del estudiante para contratar el VPS (y, con B, el servidor con GPU).
2. Seguir `GUIA_STAGING_PRIVADO.md` §3.
3. Resolver y ensayar el enlace privado al LLM.
4. Comprobar `https://<dominio>/api/auth/me` → 401, login con MFA, aislamiento A/B y el primer fragmento del asistente por HTTPS.
5. Ejecutar la lista de comprobación del §6 de la guía.
