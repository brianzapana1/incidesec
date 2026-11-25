# 07_INTEGRACIONES — Mapa de dependencias

> Verificado con `grep` de las importaciones y de los nombres totalmente calificados sobre `main` en `198693f` (2026-11-24). Las flechas indican «usa».

## 1. Dependencias salientes (integraciones → otros módulos)

| Módulo destino | Tipo usado | Desde | Para qué |
|---|---|---|---|
| `seguridad` | `servicio.AuditoriaService` (`registrar`, `registrarAtomico` y `registrarDetalle`) | 12 archivos (todos los servicios con efectos y el autenticador) | Auditoría de cada operación |
| `seguridad` | `servicio.PoliticaAutenticacionService.reautenticar` | `CredencialFuenteService`, `CredencialSalienteService` y `WazuhPullConfig` | Reautenticación antes de crear, rotar o revocar credenciales |
| `seguridad` | `seguridad.UsuarioAutenticado` | 14 archivos (servicios y controladores de la sesión) | Organización y usuario del principal. `WazuhPullService.sondearProgramadas` crea uno **sintético** (`usuarioId = null`, `nombre = "SONDEO_PROGRAMADO"`) |
| `seguridad` | `web.ApiException` | 15 archivos | Errores HTTP con códigos (`GlobalExceptionHandler` los traduce) |
| `seguridad` | `config.SecurityConfig.escribir` | `ColectorSecurityConfig` | Respuesta JSON de error en los filtros (H-10 de `ARQUITECTURA/01` trata su escape) |
| `agentes` | `repositorio.AgenteRepositorio` (`listar` y `registrarConexion`) | `WazuhPullService` y `WazuhPullConfig` | Agentes aprobados y su estado de conexión (H-03) |
| `agentes` | `web.dto.AgenteDtos.AgenteResponse` | `WazuhPullService.aprobados` | DTO de otro módulo dentro de un servicio (H-04) |
| `senales` | `web.dto.SenalDtos.TEXTO` | `OrdenesCorreoDtos` | El mismo patrón de texto libre para los motivos |

**Sin dependencias de código** con `organizaciones`, `plataforma`, `ia`, `incidentes`, `riesgos`, `evidencias` ni `notificaciones`. Con `organizaciones` la dependencia es **de datos**: el SQL directo sobre `configuracion_organizacion` (H-ORG-03 / H-INT-11).

## 2. Dependencias entrantes (otros módulos → integraciones)

| Módulo origen | Usa | Dónde | Para qué |
|---|---|---|---|
| `agentes` | `FuenteRepositorio` (`porId` y `bloquearInstancia`), `AsignacionesWazuh.instancia` y `VinculacionWazuh.autorizado` | `AgenteService.java`, líneas 35–65 y 103 | Aprobar un agente solo si la organización puede incorporarlo; una identidad (instancia + agente) vigente en una sola fuente (H-03) |
| `plataforma` | `FuenteRepositorio` (`dedicadasVerificadas`, `bloquearInstancia`, `bloquearGlobal`, `organizacionesVerificadas`, `organizacionesConfirmadas` y `fijarConfiguracion`), `FuenteRepositorio.Fila` y `Dedicada`, y `AsignacionesWazuh.instancia` | `PlataformaWazuhService`, `PlataformaWazuhController` y `PlataformaConfig` (nombre calificado, línea 91) | Confirmar, retirar o descartar instalaciones Wazuh dedicadas (P-09 de `../11_PLATAFORMA/03_FLUJOS_COMPLETOS.md`) |
| `ia` | — (solo el recurso `ia/guias-integraciones.json`, texto) | `GuiasIntegracion` | Guías de ayuda; sin dependencia de código |

**Dependencias de datos entrantes** (SQL de otros módulos sobre tablas de este bloque): `agentes/repositorio` lee `fuentes_integracion`; `senales/repositorio` lee `senales_correo` y `senales_wazuh`; `ia/repositorio` lee `senales_correo` y `senales_wazuh`; `notificaciones/repositorio` lee `senales_wazuh` (H-06).

## 3. Dependencias internas

```mermaid
flowchart TB
  subgraph web
    FC[FuenteController]
    CFC[CredencialFuenteController]
    PCC[PoliticaCorreoController]
    OCC[OrdenCorreoController]
    CCC[ContenidoCorreoController]
    IC[IngestaController]
    GPC[GatewayPoliticasController]
    GOC[GatewayOrdenesController]
  end
  subgraph config
    CSC[ColectorSecurityConfig]
    WPC[WazuhPullConfig]
  end
  subgraph servicio
    AC[AutenticadorColector] --> CA[ClaveApi]
    AC --> LC[LimitadorColector]
    FS[FuenteService] --> FV[FuenteValidador] --> CS0[ClavesSecretas]
    CFS[CredencialFuenteService] --> CA
    IS[IngestaService] --> NS[NormalizadorSenal] --> CS0
    CIS[CorreoIngestaService] --> IS
    CIS --> CN[CorreoNormalizador] --> NS
    PCS[PoliticaCorreoService] --> PCV[PoliticaCorreoValidador] --> FV
    PCS --> PCSim[PoliticaCorreoSimulador]
    OCS[OrdenCorreoService]
    OCP[OrdenesCorreoProgramado] --> OCS
    CCS[ContenidoCorreoService]
    VGS[VerificacionGatewayService] --> VW[VinculacionWazuh]
    WPS[WazuhPullService] --> IS
    WPS --> WN[WazuhNormalizador] --> NS
    WPS --> OW[OperacionesWazuh]
    WPS --> DS[DestinoSaliente]
    WPS --> HC[ClienteHttpsFijado] --> DS
    WPS --> VW --> AW[AsignacionesWazuh]
    WPS --> CSS[CredencialSalienteService] --> CC[CifradoCredenciales]
    SWP[SondeoWazuhProgramado] --> WPS
    VWS[VerificacionWazuhService] --> WPS
    VWS --> VW
  end
  CSC --> AC
  WPC --> DS & AW & VW & CC & CSS & WPS & HC
  FC --> FS & WPS & VWS & VGS & CSS
  CFC --> CFS
  PCC --> PCS
  OCC --> OCS
  CCC --> CCS
  IC --> IS & CIS
  GPC --> PCS
  GOC --> OCS
```

| Repositorio | Usado por |
|---|---|
| `FuenteRepositorio` | `FuenteService`, `CredencialFuenteService`, `IngestaService`, `OrdenCorreoService`, `ContenidoCorreoService`, `PoliticaCorreoService`, `VerificacionGatewayService`, `VerificacionWazuhService`, `VinculacionWazuh`, `WazuhPullService` y `CredencialSalienteService` (y `agentes` y `plataforma`) |
| `CredencialFuenteRepositorio` | `AutenticadorColector`, `CredencialFuenteService` y `VerificacionGatewayService` |
| `IngestaRepositorio` | `IngestaService`, `CorreoIngestaService`, `WazuhPullService` y `VerificacionGatewayService` |
| `CorreoRepositorio` | `CorreoIngestaService` |
| `OrdenCorreoRepositorio` | `OrdenCorreoService` y `ContenidoCorreoService` (`mensaje`) |
| `PoliticaCorreoRepositorio` | `PoliticaCorreoService` |
| `CredencialSalienteRepositorio` | `CredencialSalienteService` y `FuenteService` (activar una fuente Wazuh con V7) |

**Reutilizaciones transversales:**
- `NormalizadorSenal.hash`, `FECHA_MINIMA`, `FUTURO_TOLERADO`, `MAX_TITULO` y la excepción `Rechazo` las usan los tres normalizadores;
- `FuenteValidador.DOMINIO` la usan `PoliticaCorreoValidador` y `VerificacionGatewayService`;
- `OperacionesWazuh.INDICE` la usa `FuenteValidador`;
- `CorreoNormalizador.RESULTADOS` la usan `PoliticaCorreoValidador` y `PoliticaCorreoService`;
- `VinculacionWazuh.leer` la usan `CredencialSalienteService`, `VerificacionGatewayService` y `VerificacionWazuhService`.

## 4. Sistemas externos

| Sistema | Dirección | Componente | Protocolo |
|---|---|---|---|
| Gateway Postfix/Rspamd (Azure) | Entrante | `IngestaController`, `GatewayPoliticasController`, `GatewayOrdenesController` y `ContenidoCorreoController` | HTTPS con `X-Incidesec-Api-Key` (el adaptador es el cliente) |
| Wazuh Indexer | Saliente | `WazuhPullService` → `ClienteHttpsFijado` | HTTPS con `Basic` a la IP fijada |
| Wazuh Manager API | Saliente | Ídem | HTTPS con `Basic` (JWT) y después `Bearer` |
| DNS público | Saliente | `VerificacionGatewayService.mxSistema` (JNDI) y `DestinoSaliente.resolutorSistema` | DNS |
| Servidor SMTP propio (F1, bloque 18) | **Ninguna** | — | — |

## 5. Ciclos

- **`agentes ↔ integraciones`** (H-03): **vigente**.
- **`seguridad ← integraciones`:** solo en un sentido. `seguridad` no importa nada de `integraciones` (comprobado con `grep` de `integraciones.` en `seguridad/`, sin resultados).
- **`plataforma → integraciones`:** solo en un sentido.
