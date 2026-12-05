# Escenarios de IncideSec

Un solo código y repositorio, tres modos de uso. Cada carpeta contiene accesos directos que **solo delegan** en los scripts existentes (`iniciar-local.*`, `backend/scripts/*.ps1`, `smtp/scripts/lab/operar-smtp.sh`...): no hay lógica duplicada y los accesos históricos de la raíz siguen funcionando.

| Carpeta | Para qué | Estado |
|---|---|---|
| [`01-local/`](01-local/README.md) | Laboratorio local integral Windows + Ubuntu (React, backend, IA, SMTP Java, Wazuh). **Prioridad** | Scripts listos; la prueba física Windows↔Ubuntu sigue pendiente |
| [`02-azure/`](02-azure/README.md) | Recepción pública con SMTP Java en Azure | **EN PAUSA** (servicios Azure apagados por decisión del propietario) |
| [`03-demo-academica/`](03-demo-academica/README.md) | Demostración web para evaluadores (GitHub + Render + Neon) | Solo documentación; **nada desplegado** |

Configuración privada (host/usuario de Ubuntu, claves, truststores) vive **fuera de Git**: `%LOCALAPPDATA%\IncideSec\` en Windows y `~/.config/incidesec/` en Ubuntu.

Guía completa de operación: [`../deploy/GUIA_OPERACION_LABORATORIO_LOCAL.md`](../deploy/GUIA_OPERACION_LABORATORIO_LOCAL.md).
