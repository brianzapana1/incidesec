# Diseño mínimo (2026-11-26): acceso de plataforma separado y Wazuh local

Estado: **DISEÑO; nada implementado ni instalado.** Decisiones: D-ACCESO-01 y D-WAZUH-LOCAL-01 (`docs/estado/DECISIONES_TECNICAS.md`). No se modifica Cloudflare, Caddy, DNS, MX, Tunnel ni Access, ni se instala Wazuh.

## 1. `app.mayecy.com` solo para SUPERADMIN

**Lo que el código ya separa (comprobado):** la sesión de plataforma es distinta de la de empresa. `PlataformaSesionFilter` usa una cookie propia (HttpOnly, SameSite=Strict) **solo** para `/api/plataforma/**` con la autoridad `PLATAFORMA_SUPERADMIN`; los usuarios de organización entran por `/api/auth/**` con su cookie de sesión. El frontend ya tiene la ruta `/plataforma` aparte (`app/routes.tsx`). `incidesec.plataforma.habilitada` (por defecto `false`) y `incidesec.plataforma.url-publica` (la URL de los enlaces es configurada, nunca el `Host` recibido) ya existen.

**Lo que falta, en tres capas (ocultar elementos del frontend no cuenta):**
1. **Borde (Cloudflare Access):** una aplicación Access para `app.mayecy.com` con política que admita solo la identidad del propietario/SUPERADMIN (IdP + MFA del IdP). Sin política «bypass». El resto de hosts no cambia.
2. **Enrutado del host (Caddy):** en el host `app.mayecy.com` reenviar solo `/api/plataforma/**` y los activos del frontend; devolver 404 para `/api/auth/**`, `/api/ingesta/**`, `/api/correo/**`, `/api/integraciones/**`, etc. El gateway histórico (`gateway-api.mayecy.com`) y el SMTP no se tocan. Caddy debe poner `X-Forwarded-Host` y no aceptar el que venga del cliente.
3. **Backend (defensa propia, a implementar):** propiedad `incidesec.acceso.hosts-plataforma` (lista) y un filtro que, si el host de entrada (solo de un proxy de confianza: `server.forward-headers-strategy=native` ya existe en el perfil `staging`) está en esa lista, (a) responde 403 `ACCESO_SOLO_PLATAFORMA` a cualquier ruta distinta de `/api/plataforma/**`, y (b) en sentido inverso, 404 a `/api/plataforma/**` desde el host local. Así, aunque Caddy se configure mal, un usuario de empresa no obtiene sesión útil en `app`. **MFA:** TOTP obligatorio para el SUPERADMIN (`PlataformaService` ya gestiona un segundo factor, p. ej. `PLATAFORMA_MFA_YA_ACTIVO`; NO verificado que sea obligatorio ni que no pueda desactivarse) y el limitador de intentos de plataforma (H-PLA-04, pendiente) antes de abrir el host.
4. **Prueba (cuando exista):** desde `app` — login empresa → 403/404; `/api/auth/me` → 404; SUPERADMIN → `/api/plataforma/**` 200; desde local — `/api/plataforma/**` → 404; cookie de plataforma no vale en `/api/**` de empresa y viceversa.

Esfuerzo estimado de la capa 3: un filtro + una propiedad + pruebas IT; sin cambios de esquema.

## 2. Wazuh local (Manager + Indexer + Dashboard) en Ubuntu Victus

**Alcance:** estudio y procedimiento. **No** instalar, no eliminar la VM Azure, no reasignar agentes 001/002 en la VM histórica, no contratar nada. Tailscale: opcional (el laboratorio local usa la LAN `192.168.18.0/24`).

**Dimensionamiento (verificar contra la documentación oficial de Wazuh vigente antes de instalar; NO verificado hoy):** instalación todo-en-uno (assistant `wazuh-install.sh -a`) para 1–25 agentes: del orden de 4 vCPU, 8 GB de RAM y 50 GB de disco libres. Medir primero en el Victus (Ubuntu): `lscpu | grep -E 'Model name|^CPU\(s\)'; free -h; df -h /; ss -ltn`. Convivencia con el SMTP Java: el SMTP escucha en loopback (2525/2526/2530; consumo no medido); el riesgo es RAM/disco (el Indexer usa JVM y crece con los índices) y que las suites `mvn verify` coincidan con Wazuh: no ejecutarlas a la vez que una prueba de carga.

**Puertos (documentación Wazuh; verificar):** 1514/tcp (eventos de agentes), 1515/tcp (registro), 55000/tcp (API), 9200/tcp (Indexer), 443/tcp (Dashboard). Solo LAN: `ufw allow from 192.168.18.0/24 to any port …`; nada hacia Internet; no abrir 9200/55000 públicamente (restricción vigente).

**Agente Windows existente (4.14.10):** el agente informa a un solo manager. Para moverlo: (1) respaldo previo, con PowerShell elevado, de `ossec.conf` y `client.keys` del directorio `C:\Program Files (x86)\ossec-agent\` a una carpeta fuera del repositorio; (2) en el nuevo manager registrar el agente (`manage_agents` o enrolamiento 1515) y poner la IP LAN del Victus en `<address>`; (3) reiniciar `WazuhSvc`; (4) **reversión**: restaurar ambos archivos y reiniciar. La versión del manager debe ser ≥ la del agente (4.14.10). Esto cambia a qué manager responde el agente: hasta tener autorización no se hace, y el agente de la VM histórica deja de recibir ese agente.

**Conexión de IncideSec (ya implementada: fuente WAZUH PULL):** Indexer `:9200` y API `:55000` por LAN, **TLS siempre verificado**: el certificado debe incluir como SAN el nombre o la IP usada (en Azure el fallo fue `TLS_NOMBRE_NO_COINCIDE`); permitir el destino con `INCIDESEC_SALIENTES_CONFIABLES=<nombre>:<puerto>=<IP LAN>` (protección SSRF); credenciales V7 de mínimo privilegio (usuario del Indexer de solo lectura sobre `wazuh-alerts-*`, usuario de la API solo lectura de agentes), cifradas con DPAPI; nunca el administrador global. Fuentes PULL por organización; vínculo de agentes aprobado por organización (DLS por `agent.id`); sin unir 001/002 a otra organización sin decisión. Referencias: `docs/despliegue/PROCEDIMIENTO_WAZUH_REAL_AZURE.md`, `docs/arquitectura/MULTIEMPRESA_WAZUH.md`.

**Validación (eventos seguros):** inicio de sesión Windows y estado de Defender permitido; sin malware real. Flujo esperado: alerta → señal → sospecha → notificación → **confirmación humana** → incidente. Pruebas: `Consultar ahora` y segundo sondeo sin duplicar; agente no aprobado no genera señal; organización B no ve A; credencial inválida; caída y recuperación del Indexer.

**Sin Docker ni VM adicional:** el instalador oficial instala paquetes nativos en Ubuntu. Si el hardware no alcanza, la alternativa es mantener la VM de Azure (no se crea otra sin autorización).

## 3. Pendiente de decisión
Aprobar la capa 3 (filtro por host) y el orden: primero el filtro y el limitador H-PLA-04, luego Caddy/Access (lo harán el estudiante y ChatGPT), por último abrir `app.mayecy.com`. Para Wazuh local: ejecutar las mediciones del Victus y decidir si se instala.
