# 11_PLATAFORMA — Mapa del módulo

> **Estado documental (2026-11-24):** bloque creado sobre el código de `main` en `e5121dd`. El paquete no cambia desde `a85352a` (2026-11-13).
> - El inventario se verificó con `javap -p` sobre `backend/target/classes`, compilado el 2026-11-17 y el 2026-11-18, después del último cambio de las fuentes.
> - **Estado del código:** IMPLEMENTADO y PROBADO (automatizado, cifras históricas): `PlataformaBdTemporalIT` 6/6 y `PlataformaUnitariasTest` 3/3, según `docs/estado/ESTADO_ACTUAL.md`.
> - **APAGADO por defecto:** `incidesec.plataforma.habilitada=false`.
> - En esta tarea **no** se ejecutaron pruebas, porque no se modificó código.

## 1. Qué es el plano de plataforma

IncideSec tiene **dos planos de identidad separados**:

| | Plano de organización (`seguridad`) | Plano de plataforma (`plataforma`) |
|---|---|---|
| Quién | Usuarios de una MYPE o PYME (ADMIN, analistas…) | **SUPERADMIN**: el operador del servicio IncideSec |
| Tabla de cuentas | `usuarios` (por organización) | `administradores_plataforma` (global, V6) |
| Sesión | Cookie `__Host-incidesec_sid` (`incidesec_sid` sin HTTPS; `SesionCookies`) → `SesionAuthentication`. Además, la organización tiene un control de inactividad | Cookie `__Host-incidesec_plat` (`incidesec_plat` sin HTTPS) → `UsernamePasswordAuthenticationToken` con la autoridad `PLATAFORMA_SUPERADMIN` |
| Segundo factor | Según la política de la organización | **TOTP siempre**: no existe sesión de plataforma sin él |
| Qué puede ver | El contenido de su organización | Solo **metadatos**: organizaciones, dominios, estados, conteos y fuentes Wazuh dedicadas. **Nunca** incidentes, evidencias, señales, correos ni IA |
| CSRF | `X-XSRF-TOKEN` (doble envío) | `Origin` permitido más la cabecera `X-Incidesec-Plataforma: 1` |

**Qué problema resuelve:** dar de alta organizaciones nuevas (inquilinos) sin SQL manual. También confirma qué instalación Wazuh pertenece de forma exclusiva a una empresa. Todo con una identidad que **no** puede leer el contenido de las empresas.

**Sin este módulo:** cada organización se crearía con scripts SQL o con `BootstrapService`, sin invitación de un solo uso, sin auditoría global y sin separación entre el operador y los datos de los clientes.

## 2. Arquitectura

```mermaid
flowchart LR
  FE1["Frontend /plataforma<br>PlataformaPage + DedicadasWazuh"] -- "cookie __Host-incidesec_plat<br>+ Origin + X-Incidesec-Plataforma" --> F
  FE2["Frontend /activar<br>ActivarPage (token en #fragmento)"] -- "POST /api/invitaciones/*<br>+ Origin + cabecera" --> F
  subgraph SEC["Cadena de Spring Security (SecurityConfig)"]
    F["PlataformaSesionFilter<br>(CSRF propio y sesión de plataforma)"]
  end
  F --> PC["PlataformaController"]
  F --> WC["PlataformaWazuhController"]
  PC --> PS["PlataformaService"]
  PC --> IS["InvitacionService"]
  WC --> WS["PlataformaWazuhService"]
  PS --> T["Tokens"]
  IS --> T
  PS --> EI["EnvioInvitacion.smtp"]
  PS --> R["PlataformaRepositorio (JDBC)"]
  IS --> R
  WS --> R
  WS --> FR["integraciones.FuenteRepositorio"]
  PS --> SEG["seguridad: MfaCripto, Totp, Base32, LimitadorLogin, PoliticaPassword, Permisos, ApiException"]
  R --> DB[("PostgreSQL: V6 (administradores_plataforma, sesiones_plataforma, eventos_plataforma, invitaciones_admin)<br>+ organizaciones, usuarios, roles, permisos, rol_permisos, usuario_roles, eventos_auditoria")]
  EI --> SMTP["SMTP saliente (spring.mail.*)"]
  CFG["PlataformaConfig<br>@ConditionalOnProperty habilitada=true"] -.crea los beans.-> PS & IS & R & F & WS
```

## 3. Endpoints (solo existen con `incidesec.plataforma.habilitada=true`)

| Método y ruta | Acceso | Servicio |
|---|---|---|
| `POST /api/plataforma/auth/inscribir` | Público (`permitAll`), con limitador | `PlataformaService.inscribir` |
| `POST /api/plataforma/auth/confirmar` | Público, con limitador | `PlataformaService.confirmar` |
| `POST /api/plataforma/auth/login` | Público, con limitador | `PlataformaService.iniciarSesion` (fija la cookie) |
| `GET /api/plataforma/auth/yo` | `PLATAFORMA_SUPERADMIN` | Lee el principal |
| `POST /api/plataforma/auth/logout` | `PLATAFORMA_SUPERADMIN` | `PlataformaService.cerrarSesion` (borra la cookie) |
| `GET /api/plataforma/organizaciones` | `PLATAFORMA_SUPERADMIN` | `PlataformaService.organizaciones` |
| `POST /api/plataforma/organizaciones` | `PLATAFORMA_SUPERADMIN` | `PlataformaService.crearOrganizacion` (201) |
| `POST /api/plataforma/organizaciones/{id}/reenviar-invitacion` | `PLATAFORMA_SUPERADMIN` | `PlataformaService.reenviarInvitacion` |
| `POST /api/plataforma/organizaciones/{id}/suspender` y `…/reactivar` | `PLATAFORMA_SUPERADMIN` | `PlataformaService.fijarEstado` (204) |
| `GET /api/plataforma/wazuh/dedicadas` | `PLATAFORMA_SUPERADMIN` | `PlataformaWazuhService.dedicadas` |
| `POST /api/plataforma/wazuh/fuentes/{id}/confirmar`, `…/descartar-acceso` y `…/retirar` | `PLATAFORMA_SUPERADMIN` | `PlataformaWazuhService` (204) |
| `POST /api/invitaciones/validar` y `…/aceptar` | Público (`permitAll`), con limitador por IP | `InvitacionService` |

Con la plataforma deshabilitada, ni los controladores ni el filtro existen, y las rutas responden `404` (`SecurityConfig`, comentario de la línea 53).

## 4. Documentos del bloque

| Documento | Contenido |
|---|---|
| `01_INVENTARIO_Y_RESPONSABILIDADES.md` | Archivos, tipos, tablas de la V6 y su uso, configuración, frontend y pruebas |
| `02_MAPA_DE_DEPENDENCIAS.md` | Dependencias con `seguridad`, `integraciones` y las tablas de otros módulos |
| `03_FLUJOS_COMPLETOS.md` | **Documento central:** los 9 flujos de punta a punta |
| `04_HALLAZGOS.md` | H-01, H-18 y H-33 reverificados, más los hallazgos nuevos H-PLA-04 a 12 (sin corregir) |
| `05_PREGUNTAS_DE_DEFENSA.md` | Preguntas del panel |
| `06_INDICE_METODOS_Y_COBERTURA.md` | Los 99 métodos y constructores y los 22 tipos con su estado |
| `ARCHIVOS/01_CONFIGURACION_Y_BOOTSTRAP.md` | `PlataformaConfig` |
| `ARCHIVOS/02_REPOSITORIO.md` | `PlataformaRepositorio` y sus 3 records |
| `ARCHIVOS/03_SERVICIO_PLATAFORMA.md` | `PlataformaService` (y sus 2 records), `Tokens` y `EnvioInvitacion` |
| `ARCHIVOS/04_INVITACIONES.md` | `InvitacionService` y `Datos` |
| `ARCHIVOS/05_WEB.md` | `PlataformaController` (5 records), `PlataformaSesionFilter` y `PlataformaWazuhController` |
| `ARCHIVOS/06_WAZUH_DEDICADAS.md` | `PlataformaWazuhService` |
| `ARCHIVOS/07_PRUEBAS.md` | Las 9 pruebas existentes |

**No se repite** la documentación de `seguridad` (MFA, `LimitadorLogin`, `PoliticaPassword`, `SecurityConfig`) ni la de `organizaciones`: se enlaza.
