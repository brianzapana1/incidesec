# 14_GATEWAY_SMTP_LINUX — Mapa del módulo (entorno A: gateway existente en Azure)

> **Implementación existente e histórica: se conserva.** Este bloque documenta el gateway **que existe**: Postfix + Rspamd + módulo Lua + adaptador Python + systemd, en una VM Ubuntu de Azure. **No** se elimina, no se modifica y no se considera reemplazado por la propuesta de servidor propio (`../18_SERVIDOR_SMTP_PROPIO/`, **NO IMPLEMENTADO**). Fecha: 2026-11-19, HEAD `2fd509b`. Lectura de código y documentos; **no se tocó la VM**.

## 1. Qué es

Un **gateway SMTP**: un MTA situado delante de la entrega final, que recibe correo, lo analiza, aplica las políticas que la organización publica en IncideSec, retiene o deja pasar e informa a IncideSec de cada hecho como **señal**.

- **Lo hacen herramientas externas:** la recepción y la entrega (Postfix) y el análisis (Rspamd).
- **Es código del proyecto:**
  - el módulo Lua que aplica las políticas de IncideSec dentro de Rspamd;
  - el adaptador que informa, sincroniza y ejecuta órdenes;
  - los envoltorios privilegiados y los instaladores.

Decisión de arquitectura: opción A de `docs/arquitectura/DECISION_GATEWAY_SMTP_A_B_C.md`.

## 2. Límites

| Dentro del bloque | Fuera del bloque |
|---|---|
| `gateway/` completo (adaptador, Lua, configuración de Rspamd, scripts, simulación) | El backend que recibe los eventos (`integraciones`: bloque 07, pendiente) |
| La configuración de Postfix y Rspamd en la VM, que **no está versionada** (`docs/guia_tecnica/07_GATEWAY_SMTP.md` §3: «No existen `main.cf`, `master.cf` ni configuración de Rspamd versionados») | DNS, Cloudflare y Azure (bloque 15) |
| Las unidades systemd creadas por los instaladores | El frontend de correo retenido y de políticas (bloque 12) |

## 3. Componentes

```mermaid
flowchart LR
  subgraph VM["VM Ubuntu en Azure (entorno A, EXISTENTE)"]
    PF["Postfix 3.8.6<br/>(externo)"]
    RS["Rspamd 4.3.0<br/>(externo)"]
    LUA["incidesec_politicas.lua<br/>(propio)"]
    AD["incidesec_adaptador.py<br/>(propio)"]
    PS["incidesec-postsuper<br/>incidesec-postcat (propios)"]
    SD["unidades systemd<br/>(creadas por instaladores propios)"]
    MB["/var/mail/azureuser<br/>(entrega local de Postfix)"]
  end
  R[Remitente] -- "SMTP 25" --> PF
  PF -- "milter 127.0.0.1:11332" --> RS
  RS --> LUA
  RS -- "metadata_exporter HTTP 127.0.0.1:8765" --> AD
  PF -- "mail.log" --> AD
  AD -- "sudo -n (solo envoltorios)" --> PS --> PF
  PF --> MB
  AD -- "HTTPS: X-Incidesec-Api-Key (+ Cloudflare Access opcional)" --> INC["IncideSec /api/ingesta/correo/**"]
  SD -.gestiona.-> AD
```

- **Versiones:** Postfix 3.8.6 y Rspamd 4.3.0 instalados en la VM (`docs/guia_tecnica/07_GATEWAY_SMTP.md` §13).
- **Redis:** participa **solo** si la instalación de Rspamd lo usa (habitual para estadísticas y caché). El repositorio **no** contiene configuración de Redis, así que su presencia y su papel en la VM están **POR VERIFICAR** con `systemctl status redis-server` (solo lectura).
- **Dovecot:** **no** forma parte del entorno A actual. La entrega observada es local en mbox (`/var/mail/azureuser`, `INFORME_SMTP06A_HOLD_REAL.md`). Dovecot aparece solo en el diseño del nivel 2 (`docs/arquitectura/NIVEL2_BUZONES_Y_DESTINOS_SMTP.md`, **sin ejecutar**).

## 4. Documentos del bloque

| Documento | Contenido |
|---|---|
| `01_INVENTARIO_Y_RESPONSABILIDADES.md` | Cada archivo de `gateway/` y cada pieza instalada en la VM, con su responsabilidad y su estado |
| `02_MAPA_DE_DEPENDENCIAS.md` | Conexiones entre Postfix, Rspamd, Lua, el adaptador, sudo, systemd y el backend |
| `03_FLUJOS_COMPLETOS.md` | **Documento central de flujos** del bloque: recepción, decisión, ingesta, políticas, órdenes y contenido |
| `04_VALIDACION_GATEWAY_EXISTENTE.md` | Qué está validado en Azure, qué solo probado y qué no; con evidencia citada |
| `05_PLAN_EVIDENCIAS_LIBERACION_REAL.md` | Procedimiento **de observación** (solo lectura) con cinco niveles de evidencia: operación registrada, salida de HOLD, intento de entrega, entrega aceptada y presencia en el buzón |

**Documentación previa que este bloque organiza sin sustituirla:**
- `gateway/README.md`;
- `docs/guia_tecnica/07_GATEWAY_SMTP.md`;
- `docs/aprendizaje/gateway/FLUJO_POSTFIX_MILTER_RSPAMD_LUA.md`, `ADAPTADOR_Y_MODULO_LUA.md` y `ORDENES_DE_CORREO.md`;
- `docs/integraciones/` y `docs/pruebas/2026-11-1[6-8]/`.

**Pendiente (lotes futuros):** el documento por método del adaptador (`ARCHIVOS/`) y su índice `06_INDICE_METODOS_Y_COBERTURA.md`. `incidesec_adaptador.py` tiene 1145 líneas y unas 60 funciones (§5).

## 5. Cobertura actual

| Elemento | Estado documental en `docs_maestra` |
|---|---|
| Mapa, inventario, dependencias, flujos y validación | Creado (este lote) |
| Adaptador Python por función (A–J) | **Pendiente**. Hoy hay una descripción por función en `docs/aprendizaje/gateway/ADAPTADOR_Y_MODULO_LUA.md`. |
| Lua por función (A–J) | **Pendiente**. Hay una tabla de funciones en `FLUJO_POSTFIX_MILTER_RSPAMD_LUA.md` §4.1, con números de línea anteriores a cambios posteriores. |
| Scripts de shell y unidades systemd (directiva por directiva) | **Pendiente** |
