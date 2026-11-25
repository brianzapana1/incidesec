# 07_INTEGRACIONES — Mapa del módulo

> **Estado documental (2026-11-24):** bloque creado sobre el código de `main` en `198693f`. El paquete no cambia desde `2fd509b` (2026-11-18).
> - El inventario se verificó con `javap -p` sobre `backend/target/classes`: ninguna clase compilada es anterior al último cambio de su fuente.
> - **Estado del código:** IMPLEMENTADO y PROBADO (automatizado, cifras históricas del 2026-11-18 en `docs/estado/ESTADO_ACTUAL.md` §0.S20).
> - En esta tarea **no** se ejecutaron pruebas, porque no se modificó código.
> - **Apagado por defecto:** el cliente PULL de Wazuh (`incidesec.integraciones.wazuh.pull-habilitado=false`).
> - **Encendidos por defecto:** el barrido de órdenes y el disparador del sondeo automático (este último no hace nada con el cliente apagado).

## 1. Qué es

`integraciones` conecta IncideSec con los sistemas técnicos de cada organización para **registrar señales**, sin crear incidentes:

| Integración | Sentido | Qué hace | Estado real |
|---|---|---|---|
| **Gateway de correo Postfix/Rspamd** (Azure, bloque 14) | Entrante (PUSH) y extracción por el gateway | Ingesta de eventos de filtrado y entrega; políticas; órdenes de retención y liberación; contenido bajo demanda | IMPLEMENTADO; validación real parcial (bloque 14) |
| **Wazuh Indexer y Manager** | Saliente (PULL) | Alertas como señales y estado de conexión de los agentes aprobados | IMPLEMENTADO, apagado por defecto |
| **Colector genérico (API)** | Entrante (PUSH) | Eventos genéricos con un contrato abierto | IMPLEMENTADO |
| **Servidor SMTP propio Java 21** (bloque 18) | — | **Ninguna integración.** F1 no envía nada al backend | PROPUESTA (compatibilidad analizada en el bloque 18) |

**Qué problema resuelve:** una MYPE no puede revisar a mano los registros de su gateway o de su Wazuh. Este módulo convierte esos hechos en señales **trazables, deduplicadas y aisladas por organización**, y permite actuar sobre un correo concreto **sin** dar a IncideSec acceso de *shell* al gateway.

**Sin este módulo:** las señales se cargarían a mano, sin identidad estable ni deduplicación; el gateway y Wazuh serían islas.

## 2. Arquitectura

```mermaid
flowchart LR
  subgraph FE["Frontend (sesión web)"]
    F1["FuentesPage · PoliticasCorreoPage<br>(fuentesApi)"]
    F2["RetenidosPage · VisorCorreoDialog<br>(correoApi)"]
  end
  subgraph GW["Gateway Postfix/Rspamd (Azure)"]
    AD["incidesec_adaptador.py<br>claves INGESTA · POLITICAS · ORDENES"]
  end
  subgraph WZ["Wazuh (empresa o laboratorio)"]
    IX["Indexer"]
    MG["Manager API"]
  end
  F1 -- "cookie + CSRF" --> WEB["FuenteController · CredencialFuenteController<br>PoliticaCorreoController"]
  F2 -- "cookie + CSRF" --> WEB2["OrdenCorreoController · ContenidoCorreoController"]
  AD -- "X-Incidesec-Api-Key" --> CF["ColectorSecurityConfig<br>ColectorFilter → AutenticadorColector"]
  CF --> ING["IngestaController · GatewayPoliticasController<br>GatewayOrdenesController · ContenidoCorreoController"]
  WEB --> SVC["FuenteService · CredencialFuenteService · PoliticaCorreoService<br>CredencialSalienteService · VerificacionGatewayService · VerificacionWazuhService"]
  WEB2 --> SVC2["OrdenCorreoService · ContenidoCorreoService"]
  ING --> NUC["IngestaService (núcleo)<br>CorreoIngestaService"]
  ING --> SVC2
  ING --> SVC
  WEB --> PULL["WazuhPullService"]
  SCH["SondeoWazuhProgramado · OrdenesCorreoProgramado"] --> PULL
  SCH --> SVC2
  PULL --> SAL["DestinoSaliente · ClienteHttpsFijado<br>OperacionesWazuh · CifradoCredenciales"]
  SAL -- "HTTPS a la IP fijada, TLS verificado" --> IX
  SAL --> MG
  PULL --> NUC
  NUC --> REPO["IngestaRepositorio · CorreoRepositorio · FuenteRepositorio<br>CredencialFuenteRepositorio · OrdenCorreoRepositorio<br>PoliticaCorreoRepositorio · CredencialSalienteRepositorio"]
  SVC --> REPO
  SVC2 --> REPO
  REPO --> DB[("PostgreSQL<br>Incidesec_test")]
```

## 3. Límites del módulo

- **Dentro:** fuentes, credenciales de entrada y de salida, ingesta (genérica, correo y Wazuh), políticas de correo, órdenes, contenido bajo demanda, el asistente del gateway y el de Wazuh, la vinculación de instancias y la seguridad saliente.
- **Fuera:**
  - el ciclo de vida de una **señal** después de crearse (módulo `senales`);
  - la aprobación de **agentes** (módulo `agentes`, que usa `VinculacionWazuh`);
  - la **confirmación de instancias dedicadas** por el SUPERADMIN (módulo `plataforma`, que usa `FuenteRepositorio`);
  - el **gateway** en sí: Postfix, Rspamd, el Lua y el adaptador Python (bloque 14);
  - el **servidor SMTP propio** (bloque 18).

## 4. Tablas

| Tabla | Esquema | Escribe | Lee además |
|---|---|---|---|
| `fuentes_integracion` | V1 | `FuenteRepositorio` (y `PlataformaWazuhService` a través de él) | SQL propio de `agentes/repositorio`; `plataforma` y `agentes` también a través de `FuenteRepositorio` |
| `credenciales_fuente` | V4 (+ `ambito` en V8) | `CredencialFuenteRepositorio` | — |
| `credenciales_salientes_fuente` | V7 | `CredencialSalienteRepositorio` | — |
| `ejecuciones_ingesta` | V1 | `IngestaRepositorio` | — |
| `senales` | V1 | `IngestaRepositorio` (creación) | Los módulos `senales`, `ia` y `notificaciones`, entre otros |
| `senales_correo` y `adjuntos_correo` | V1 | `CorreoRepositorio` | `OrdenCorreoRepositorio`; SQL de `senales/repositorio` e `ia/repositorio` (para `senales_correo`) |
| `senales_wazuh` | V1 | `IngestaRepositorio.insertarWazuh` | SQL de `senales`, `ia` y `notificaciones` (sus repositorios) |
| `politicas_correo` y `despliegues_politica_correo` | V1 | `PoliticaCorreoRepositorio` | — |
| `ordenes_correo` | V8 (+ `aprobacion` en V9) | `OrdenCorreoRepositorio` | — |
| `configuracion_organizacion` (2 columnas, V9) | V9 | **`OrdenCorreoRepositorio.fijarPolitica`** (tabla de `organizaciones`: H-ORG-03 / H-INT-11) | — |
| `eventos_auditoria` | V1 | `AuditoriaService` (`seguridad`) | `FuenteRepositorio` y `OrdenCorreoRepositorio` como **estado** (H-06) |
| `agentes_wazuh` | V5 | `agentes` (y `WazuhPullService` a través de `AgenteRepositorio.registrarConexion`) | `FuenteRepositorio.wazuhProgramables` |

## 5. Documentos del bloque

| Documento | Contenido |
|---|---|
| `01_INVENTARIO_Y_RESPONSABILIDADES.md` | 53 archivos, 157 tipos y 462 métodos, con el criterio de recuento |
| `02_MAPA_DE_DEPENDENCIAS.md` | Dependencias internas y con `seguridad`, `agentes`, `plataforma`, `organizaciones` y `senales` |
| `03_FLUJOS_COMPLETOS.md` | Recorrido común más los flujos I-01 a I-14 y la situación del servidor SMTP propio (§9) |
| `04_HALLAZGOS.md` | H-03, H-04, H-06, H-07, H-15, H-27 y H-ORG-03 reverificados; H-INT-01 a H-INT-18 |
| `05_PREGUNTAS_DE_DEFENSA.md` | 24 preguntas |
| `06_INDICE_METODOS_Y_COBERTURA.md` | Cada tipo y cada método con su línea, su estado y su documento |
| `ARCHIVOS/01` a `11` | Explicación A–J por archivo |
| `ARCHIVOS/12_PRUEBAS.md` | 197 pruebas descritas |
