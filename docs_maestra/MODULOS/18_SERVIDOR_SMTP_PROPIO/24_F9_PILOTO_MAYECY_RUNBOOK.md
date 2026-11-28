# 24 — F9: piloto de recepción pública bajo `mayecy.com` (preparación, GO/NO-GO, runbook y rollback)

> **ESTADO (2026-11-25): PREPARACIÓN EN CURSO. F9 pública = NO-GO.** Ningún registro DNS, puerto, VM, firewall, Cloudflare ni Azure se ha modificado. Todo lo que figura abajo como "propuesto" necesita una aprobación **concreta** del propietario (registro por registro, con costos) **después** de cerrar F8 con evidencia real.

## 1. Inventario actual de `mayecy.com` (consulta DNS pública de solo lectura, 2026-11-25, `Resolve-DnsName -DnsOnly`)

| Nombre | Tipo | Valor observado | TTL | Lectura |
|---|---|---|---|---|
| `mayecy.com` | NS | `arch.ns.cloudflare.com`, `elma.ns.cloudflare.com` | 86400 | la zona la sirve Cloudflare |
| `mayecy.com` | A / AAAA | `104.21.90.66`, `172.67.196.14` / `2606:4700:…` | 300 | direcciones de Cloudflare (registro con proxy) |
| `mayecy.com` | MX | `10 mx1.mayecy.com` | 300 | **ya hay MX en el dominio raíz** |
| `mx1.mayecy.com` | A | `57.156.57.102` | 300 | sin proxy: muy probablemente la VM Azure del gateway histórico Postfix/Rspamd (**no comprobado**: no se sondeó el puerto 25) |
| `mayecy.com` | TXT | `google-site-verification=…` | 3600 | **no hay SPF** (`v=spf1`) |
| `_dmarc.mayecy.com` | TXT | no existe | — | **no hay DMARC** |
| `app`, `admin`, `gateway-api` `.mayecy.com` | A/AAAA | IP de Cloudflare | 300 | servicios web existentes tras el proxy de Cloudflare |
| `incidesec.mayecy.com` | todos | **no existe** (NXDOMAIN) | — | el subdominio candidato está libre |

Consecuencias:
- El correo de `@mayecy.com` va hoy a `mx1.mayecy.com`. **No se toca**: redirigir el dominio raíz rompería el gateway histórico y cualquier buzón existente.
- Un proxy HTTP de Cloudflare **no** transporta SMTP. El MX del piloto debe apuntar a un nombre **DNS-only** (nube gris) con una IP que acepte TCP 25 entrante.

## 2. Topología propuesta (para aprobar)

Se separan dos ideas que suelen confundirse:
- El **dominio del destinatario** es lo que va después de la `@`. Para el piloto: `incidesec.mayecy.com`, con buzones como `piloto@incidesec.mayecy.com`.
- El **nombre del servidor MX** es la máquina que recibe por TCP 25. Para el piloto: `mx-incidesec.mayecy.com`.

```mermaid
flowchart LR
    R[Remitente controlado en Internet] -->|consulta MX incidesec.mayecy.com| DNS[(Cloudflare DNS)]
    DNS -->|10 mx-incidesec.mayecy.com, DNS-only| R
    R -->|TCP 25 + STARTTLS| VM[VM aislada: SMTP propio JAR 0.8.x como usuario sin root]
    VM -->|HTTPS + Access / túnel privado| B[Backend IncideSec]
    B --> PG[(PostgreSQL)]
    B --> IA1[FastAPI TF-IDF+LinearSVC]
    B --> IA2[Ollama Qwen]
    VM -->|veredicto ENTREGAR| MD[(Maildir local en la VM)]
    subgraph Intacto
      MX1[mx1.mayecy.com Postfix/Rspamd] --- W[Wazuh privado]
    end
```

### 2.1 Registros DNS propuestos (NO aplicados)

| # | Nombre | Tipo | Valor | TTL | Proxy | Depende de | Riesgo | Rollback |
|---|---|---|---|---|---|---|---|---|
| D1 | `mx-incidesec.mayecy.com` | A | `<IP pública estática de la VM del piloto — POR OBTENER>` | 300 | **DNS-only** | VM y NSG aprobados | exponer la IP de la VM | borrar el registro |
| D2 | `incidesec.mayecy.com` | MX | `10 mx-incidesec.mayecy.com` | 300 | n/a | D1 y validación F8 | correo real hacia el piloto | borrar el MX: los remitentes reintentan o rebotan, y nada cae en otro sitio |
| D3 | `incidesec.mayecy.com` | TXT | `v=spf1 -all` | 300 | n/a | — | ninguno (el piloto **no envía**) | borrar |
| D4 | `_dmarc.incidesec.mayecy.com` | TXT | `v=DMARC1; p=reject` (sin `rua`: los informes RFC 9990/9991 están fuera de alcance) | 300 | n/a | D3 | ninguno | borrar |
| D5 | PTR de la IP de D1 | PTR | `mx-incidesec.mayecy.com` | — | — | proveedor de la IP | lo configura Azure, no Cloudflare | quitarlo |

- TTL corto (300 s) para que el rollback se propague rápido.
- **No** se crea un MX en `mayecy.com` ni se modifican `mx1`, `app`, `admin` ni `gateway-api`.
- La IP de ejemplo no existe: el valor se obtiene de la VM aprobada.

### 2.2 VM, red y certificado (para aprobar)

- **VM:** una VM **existente o candidata, aislada** del gateway histórico y de Wazuh. Si se reutiliza la de `mx1`, el puerto 25 ya lo ocupa Postfix y **dos MTA no pueden usar el mismo puerto**; entonces haría falta otra IP. Conviene una VM o IP aparte. Costo: lo informa Azure for Students antes de crearla. **No se crea nada sin aprobación.**
- **NSG/firewall:** solo **TCP 25 entrante** hacia la VM. SSH solo desde la IP de administración. La salida TCP 25 no hace falta (el piloto no envía correo). Las restricciones de Azure sobre el TCP 25 **saliente** dependen de la suscripción (Microsoft Learn) y no dicen nada del entrante: hay que verificar que el NSG permite el entrante.
- **Puerto 25 sin root:**
  - el JAR escucha en `2525` como usuario `incidesec-smtp`;
  - el kernel redirige con nftables: `nft add rule ip nat prerouting tcp dport 25 redirect to :2525`, en una tabla `nat` propia y documentada;
  - alternativa: un socket de systemd.
  - No se usa `setcap` sobre el binario `java`, porque afectaría a todos los programas Java del sistema.
- **TLS:** certificado de una CA pública para `mx-incidesec.mayecy.com`, emitido solo con aprobación (por ejemplo, ACME con validación DNS en Cloudflare). Clave en PKCS12 0600 y contraseña en la variable `INCIDESEC_SMTP_TLS_CLAVE` del servicio, nunca en Git. STARTTLS oportunista: sin MTA-STS ni DANE no hay protección frente a la degradación (doc 20 §7).

## 3. Cambios de código necesarios (estado)

| Necesidad | Estado |
|---|---|
| Evaluación obligatoria con las dos IA (desde 2026-11-28, D-IA-ARQ-01: decide IA 1 y Nexo solo explica; doc 22 §11) | IMPLEMENTADO (F8) |
| Presupuesto DNS total por mensaje | IMPLEMENTADO (`2709d22`) |
| Resolutor DNS real (`--dns-sistema`) | IMPLEMENTADO, **NO VALIDADO**: requiere su prueba controlada antes del GO |
| **Perfil público**: escucha en una dirección explícita (hoy siempre 127.0.0.1) y destinatarios de un dominio piloto explícito (hoy solo dominios reservados), exigiendo TLS, evaluación obligatoria, DNS del sistema y límites | **PENDIENTE** (siguiente hito de código F9; doc 22 de diseño) |
| Antirrelay | IMPLEMENTADO (F1): solo los destinatarios configurados; sin relay ni autenticación saliente |

## 4. GO/NO-GO (se firma por escrito antes de cualquier cambio público)

| Puerta | Evidencia exigida | Estado 2026-11-25 |
|---|---|---|
| Ubuntu F2–F7 | `validar-f2-f4-ubuntu.sh` y `validar-f5-f7-ubuntu.sh` con salida 0 y evidencias | **NO** (sin ejecutar) |
| F8 real | `validar-f8-real.sh` con salida 0 y `verificar-f8.ps1` correlacionado | **NO** (V10 sin aplicar) |
| Eficacia de las IA | modelo de correo VALIDADO con criterios acordados; la etapa de spam sirve para español | **NO** (BORRADOR; spam en español no detectado) |
| Seguridad y aislamiento | pruebas de dos organizaciones, liberación prohibida y prompt injection | parcial (unitarias) |
| DNS/TLS | resolutor real probado con presupuesto; certificado público | **NO** |
| Backup y rollback | respaldo de la cola y de la BD, rollback DNS ensayado | **NO** |
| Costo y permiso | VM/IP/certificado aprobados con costo | **NO** |
| Correo existente intacto | `mx1`, `app`, `admin` y `gateway-api` sin cambios | sí (no se tocó nada) |

**Decisión vigente: NO-GO.**

## 5. Runbook (solo después del GO; en orden)

1. Respaldo de la configuración DNS actual: exportar la zona desde Cloudflare y guardarla fuera del repositorio.
2. VM:
   - crear el usuario `incidesec-smtp` (sin shell de login);
   - directorios `/var/lib/incidesec-smtp/{cola,buzones}` en modo `0700` y con ese dueño;
   - el JAR, con la huella SHA-256 verificada contra la de F8.
3. Unidad systemd:
   - `User=incidesec-smtp`, `NoNewPrivileges=yes`, `ProtectSystem=strict`, `ReadWritePaths=/var/lib/incidesec-smtp`;
   - `Restart=on-failure`;
   - `EnvironmentFile` 0600 fuera del repositorio con las claves y `INCIDESEC_SMTP_TLS_CLAVE`.
4. Redirección nftables 25 → 2525 y NSG con el TCP 25 entrante.
5. DNS: D1, D3, D4 y, al final, D2 (el MX). Comprobar con `dig +short MX incidesec.mayecy.com @arch.ns.cloudflare.com`:
   - `dig` es el cliente DNS;
   - `+short` muestra solo el valor;
   - `@servidor` pregunta directamente al autoritativo, sin caché.
6. Prueba con **una** cuenta controlada por el estudiante: un mensaje benigno, uno de phishing sintético sin enlaces reales y un spam sintético. Nunca malware real ni envíos masivos.
7. Evidencia: registro sanitizado, estados de la cola, `verificar-f8.ps1`, visor del Maildir y cabeceras `Received` y `Authentication-Results`.

**Rollback (en este orden):** borrar D2 → esperar el TTL (300 s) → detener el servicio → retirar la regla nftables y el NSG → conservar la cola como evidencia y no borrarla. El gateway `mx1` sigue igual todo el tiempo.

## 6. Escenarios de destino final (arquitectura, no contratados)

El Maildir de la VM es un destino **real y local**: no es un buzón corporativo, no hay IMAP ni webmail. Si el piloto exigiera entregar en Google Workspace, Microsoft 365 o un servidor propio, haría falta reenvío saliente autenticado. Eso queda fuera del alcance: tiene costo, reputación de IP y restricciones del TCP 25 saliente en Azure, y se presentaría como una propuesta aparte con su costo.

## 7. Cómo explicarlo en voz alta (1 minuto)

«Para recibir correo de Internet hay que publicar un MX. No tocamos el MX que ya tiene mayecy.com. Proponemos un subdominio nuevo, incidesec.mayecy.com, cuyo MX apunta a una máquina aparte, sin el proxy de Cloudflare, porque ese proxy no transporta SMTP. Todo está escrito registro por registro con su rollback, pero hoy la decisión es NO-GO: falta validar en Ubuntu, falta la prueba real de F8 y el clasificador no está validado. Un piloto público no sustituye esas pruebas.»

## 8. Preguntas de defensa

1. **¿Por qué no usan el dominio raíz?** Porque `mayecy.com` ya tiene un MX en servicio. Cambiarlo es un experimento sobre correo real, y el plan maestro lo prohíbe.
2. **¿Cloudflare no protege el servidor?** El proxy de Cloudflare es para HTTP. Para SMTP el registro tiene que ser DNS-only, y la protección la dan el NSG, los límites de F3, el antirrelay y TLS.
3. **¿Si Azure bloquea el puerto 25?** La restricción documentada afecta al tráfico **saliente**. El piloto solo recibe; el entrante se comprueba en el NSG.
4. **¿Qué pasa con un correo de phishing real?** Lo acepta y lo bloquea en cuarentena (`BLOQUEADO`): no se entrega ni se reenvía, y no se abre ningún enlace ni adjunto.

**Errores a evitar:** decir que F9 está desplegada; presentar IP o registros propuestos como existentes; afirmar que el Maildir es un buzón corporativo.
