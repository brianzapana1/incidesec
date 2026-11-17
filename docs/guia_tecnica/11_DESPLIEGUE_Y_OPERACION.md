# 11. Despliegue y operación

> Verificado el 2026-11-16 contra `deploy/staging/`, `backend/scripts/`, `.github/workflows/ci.yml` y `docs/despliegue/MATRIZ_GO_NOGO_PRODUCCION.md`. Las cifras de pruebas son las **registradas** en esa matriz (2026-11-15); en esta tarea documental no se re-ejecutaron.

## 1. Propósito

Explicar cómo se arranca IncideSec hoy (laboratorio local), cómo está preparado el staging privado, qué hace el CI y qué falta para producción. Veredicto vigente de la matriz: **NO-GO para producción** (6 requisitos bloqueantes).

## 2. Entornos

| Entorno | Base de datos | Cómo se arranca | Estado |
|---|---|---|---|
| Desarrollo (`dev`) | `incidesec_dev` | `backend\scripts\iniciar.cmd dev` | Solo arranque/lectura; no se escribe en ella |
| Laboratorio (`lab`) | `Incidesec_test` | `backend\scripts\iniciar.cmd lab [-Bootstrap] [-Correo] [-SinTotp] [-SinLlm]` | Operativo; TOTP habilitado y LLM si Ollama local tiene el modelo |
| Pruebas | `Incidesec_test` | `mvn -B -ntp verify -Pintegracion` | Guardas `GuardiaBdPruebas` y `PerfilTestGuard` |
| Staging privado | `incidesec_staging` (base nueva) | `deploy/staging/docker-compose.yml` | **Preparado, nunca ejecutado en un servidor**. Desde el 2026-11-16 su base se crea con la carpeta final de 48 tablas |
| Demo para tutores desde el PC | `incidesec_staging` (base nueva, creada por `preparar-bd.ps1`) | `deploy/demo-windows/iniciar-demo.ps1` (perfil `staging` en 127.0.0.1, Caddy, Cloudflare Tunnel y Access) | **Preparada, NO publicada**: Caddy, `cloudflared`, Access y DNS sin ejecutar (2026-11-16, D-DEP-07) |
| Producción | no existe | — | NO-GO |

## 3. Arranque local

```mermaid
flowchart TD
    A["iniciar.cmd dev|lab"] --> B["iniciar.ps1<br/>carga secretos DPAPI de %LOCALAPPDATA%\IncideSec"]
    B --> C{"modo"}
    C -->|dev| D["apunta a incidesec_dev"]
    C -->|lab| E["iniciar-laboratorio.ps1<br/>Incidesec_test + JAR ejecutable (jar.ps1)"]
    E --> F["confirma HTTP antes de anunciar DISPONIBLE"]
```

- `iniciar.ps1` guarda secretos cifrados con DPAPI fuera del repositorio y nunca ejecuta bootstrap sin `-Bootstrap` explícito.
- `probar-arranque.ps1 [-Puerto 18080]` arranca el JAR y exige HTTP 401 de IncideSec, proceso vivo y sin errores de inicio; código 0 = verificado. `BUILD SUCCESS` o la existencia del JAR **no** prueban que arranque.
- `mfa-lab.ps1` gestiona las claves MFA de laboratorio (DPAPI; no imprime valores).
- Guía completa: [`docs/arquitectura/GUIA_ARRANQUE_LOCAL.md`](../arquitectura/GUIA_ARRANQUE_LOCAL.md).

## 4. Staging privado (`deploy/staging/`)

Archivos reales: `docker-compose.yml`, `Caddyfile`, `backend.Dockerfile`, `ia.Dockerfile`, `.env.ejemplo`, `preparar-bd.sh`, `respaldo.sh`.

```mermaid
flowchart TD
    N[Navegador] -->|HTTPS 443| W["web: Caddy 2.8<br/>sirve frontend compilado"]
    W -->|"/api/* (red interna)"| B["backend: Spring Boot<br/>perfil staging"]
    B --> D[("db: PostgreSQL 18.3<br/>incidesec_staging<br/>sin puertos publicados")]
    B --> I["ia: FastAPI<br/>sin puertos publicados"]
```

- Un único origen HTTPS: Caddy sirve el frontend y reenvía `/api`. Cabeceras en el `Caddyfile`: HSTS, `X-Content-Type-Options`, `X-Frame-Options: DENY`, CSP restrictiva, `Referrer-Policy`, sin cabecera `Server`; límite de cuerpo de 12 MB en `/api`; sin compresión ni búfer para el NDJSON del asistente.
- PostgreSQL e IA no publican puertos (red `interna`); registros con rotación (10 MB × 5).
- Secretos: `.env` junto al compose (de `.env.ejemplo`, nunca versionado); SMTP solo si existe `.env.smtp`.
- `preparar-bd.sh` crea la base y los roles (rol de aplicación `incidesec_app` de privilegios mínimos) con 01 y 02 de `docs/sql/BASE DE DATOS FINAL 48 TABLAS/` (48 tablas, 36 permisos; **sin ensayar en servidor**; pasa la contraseña por argumentos: hallazgo abierto); `BootstrapRunner` solo acepta `Incidesec_test` o `incidesec_staging`.
- Demo para tutores desde el PC (`deploy/demo-windows/`, D-DEP-07): `preparar-bd.ps1` (base y rol `incidesec_app` con contraseña aleatoria en DPAPI, falla si 05 da FALLA), `iniciar-demo.ps1` (perfil `staging` en 127.0.0.1, TOTP autorizado con D-SEC-MFA-STAGING, `internal-proxies` solo loopback), `Caddyfile` (127.0.0.1:8088, mismas cabeceras que staging) y `cloudflared-config.yml.ejemplo`. Procedimiento y hosting evaluado: `deploy/demo-windows/README.md`. Access es solo perímetro: el backend no valida `Cf-Access-Jwt-Assertion` (hallazgo abierto 4).
- `respaldo.sh`: volcado, SHA-256, `pg_restore --list`, 14 copias. Verificado solo el listado de un respaldo de `Incidesec_test`.
- Procedimiento: [`GUIA_STAGING_PRIVADO.md`](../despliegue/GUIA_STAGING_PRIVADO.md); preparación: [`PREPARACION_PRODUCCION.md`](../despliegue/PREPARACION_PRODUCCION.md).

## 5. Integración continua

`.github/workflows/ci.yml` define tres trabajos: `backend` (`mvn -B -ntp test` y `package` con Java 21), `frontend` (`tsc -b`, `lint`, `test`, `build`, `pnpm audit` informativo con Node 24 y pnpm 11.3.0) y `gateway` (pruebas sintéticas del adaptador). **Preparado, no ejecutado**: el repositorio no tiene remoto. Las pruebas `*IT` exigen `Incidesec_test` y no corren en CI. Hay además `.gitleaks.toml` para detección de secretos.

## 6. Evidencia de pruebas registrada (2026-11-15, según la matriz Go/No-Go)

| Prueba | Resultado registrado |
|---|---|
| Unitarias backend | 368/368 |
| Integración (`Incidesec_test`) | 416/416 |
| Arranque real del JAR | ARRANQUE VERIFICADO (HTTP 401) |
| Frontend (`tsc -b`, lint, vitest) | 0 errores; 324/324 |
| Adaptador del gateway | 21/21 sintéticas |
| **No ejecutado** | navegador manual, Playwright (parcial), Newman, Docker Compose, CI, correo real, cualquier prueba en servidor |

Estas cifras cambian con cada sesión: la fuente viva es `docs/estado/ESTADO_ACTUAL.md`.

## 7. Seguridad operativa

Variables de entorno de sesión para secretos (BD, `INCIDESEC_MFA_SECRET`, SMTP, clave V7); `X-Forwarded-*` solo desde la red interna en `staging`; cookie `__Host-` exige HTTPS. Detalle: [04_SEGURIDAD](04_SEGURIDAD.md).

## 8. Estado real, limitaciones y próximos pasos

Bloqueantes registrados (matriz, filas 2b, 5, 6, 13, 14, 16): base de producción inexistente, HTTPS/servidor sin ensayar, segundo factor apagado fuera del laboratorio, respaldo sin restauración probada ni copia externa, sin observabilidad, integración Wazuh real sin E2E. Estado del 2026-11-16 (demo y SQL, sin ejecución en servidor): reconstrucción desde cero de la carpeta final de 48 tablas verificada en base desechable; demo para tutores NO publicada (falta Caddy, `cloudflared`, Access y DNS, decisión del estudiante); datos de demo de 3 empresas PENDIENTES; `reconstruir-bd.ps1` no falla ante diferencias de catálogo (sin lista permitida). Detalle: `docs/pruebas/2026-11-16/INFORME_DEMO_TUTORES_Y_SQL_FINAL.md`. Pendientes: retención de datos, límites de frecuencia por instancia (en memoria), procedimiento de recuperación sin ensayar, remoto para CI. Criterio de cierre: cada fila de la matriz con evidencia en un servidor real.
