# 11_PLATAFORMA — Mapa de dependencias

> Verificado el 2026-11-24 con los `import` y los **nombres totalmente calificados** del código.
>
> **Aviso metodológico:** `grep "import com.incidesec.backend.plataforma"` fuera del paquete **no** devuelve nada. Aun así, `seguridad.config.SecurityConfig` usa `com.incidesec.backend.plataforma.web.PlataformaSesionFilter` con su nombre completo, sin `import`. La dependencia existe (H-01) y no se ve con esa búsqueda.

## 1. Dependencias internas

```mermaid
flowchart TD
  CFG[PlataformaConfig] -->|"new"| R[PlataformaRepositorio]
  CFG -->|"new + validarUrl + EnvioInvitacion.smtp"| PS[PlataformaService]
  CFG -->|"new"| IS[InvitacionService]
  CFG -->|"new"| F[PlataformaSesionFilter]
  CFG -->|"new"| WS[PlataformaWazuhService]
  CFG -->|"ApplicationRunner: contarAdmins, renovarAltaVencida, crearAdmin, evento"| R
  PC[PlataformaController] --> PS
  PC --> IS
  PC -->|"cookie(token, segundos)"| F
  WC[PlataformaWazuhController] --> WS
  F -->|"sesion(token)"| PS
  PS --> R
  PS --> T[Tokens]
  PS --> EI[EnvioInvitacion]
  IS --> R
  IS --> T
  WS --> R
```

Los records `Admin`, `Invitacion`, `OrganizacionResumen`, `Inscripcion`, `Creada`, `Datos` y los del controlador **solo transportan datos**.

## 2. Hacia `seguridad` (salientes)

| Desde | Elemento de `seguridad` | Uso |
|---|---|---|
| `PlataformaConfig` | `SeguridadProperties` (`mfa().remitente()`, `sesion().modoLocal()`, `cors().origins()`, `sesion().cookie().secure()`), `MfaCripto`, `MfaDisponibilidad.totp()`, `LimitadorLogin` y `PoliticaPassword.validar` | Construcción de los *beans* y *bootstrap* |
| `PlataformaService` | `MfaCripto.cifrar/descifrar`, `Totp.nuevoSecreto/verificar/uri`, `Base32.codificar`, `LimitadorLogin.reservarTodos/reiniciar`, `PoliticaPassword.validar`, `Permisos.CATALOGO` y `ApiException` | TOTP, límites, política de contraseñas y catálogo de permisos del rol ADMIN |
| `InvitacionService` | `LimitadorLogin`, `PoliticaPassword` y `ApiException` | Límite por IP y contraseña del ADMIN |
| `PlataformaSesionFilter` | `ProteccionCsrf.metodoSeguro/origenPermitido` y `SecurityConfig.escribir` | CSRF y respuestas `403` uniformes |
| `PlataformaWazuhService` | `ApiException` | Errores |

## 3. Desde `seguridad` (entrantes): el ciclo H-01

| Desde | Elemento de `plataforma` | Forma |
|---|---|---|
| `seguridad/config/SecurityConfig.filtros` | `ObjectProvider<com.incidesec.backend.plataforma.web.PlataformaSesionFilter>`, `PlataformaSesionFilter.AUTORIDAD` y `http.addFilterBefore(filtro, AuthorizationFilter.class)` | Nombre totalmente calificado, sin `import` |
| `seguridad/seguridad/SesionCookieFilter.shouldNotFilter` | Las rutas `/api/plataforma/` e `/api/invitaciones/` (texto) | Excluye esas rutas de la sesión de organización. Es una dependencia de contrato, no de tipo |

## 4. Hacia `integraciones`

| Desde | Elemento | Uso |
|---|---|---|
| `PlataformaConfig.plataformaWazuhService` | `integraciones.repositorio.FuenteRepositorio` | Inyección |
| `PlataformaWazuhService` | `FuenteRepositorio.dedicadasVerificadas`, `bloquearInstancia`, `bloquearGlobal`, `organizacionesVerificadas`, `organizacionesConfirmadas` y `fijarConfiguracion`; `FuenteRepositorio.Dedicada` y `Fila`; `AsignacionesWazuh.instancia` | Leer y modificar la configuración JSON de fuentes de **cualquier** organización (es el único punto del sistema que cruza organizaciones a propósito) |
| `PlataformaWazuhController` | `FuenteRepositorio.Dedicada` | Tipo de la respuesta |

`integraciones` **no** depende de `plataforma`, comprobado con `grep`: no hay ciclo.

## 5. Con `organizaciones`

**Ninguna** dependencia Java en ningún sentido. `plataforma` escribe la tabla `organizaciones`, que pertenece a `seguridad`, **no** `configuracion_organizacion`. Una organización recién creada no tiene configuración visual (`../02_ORGANIZACIONES/03_FLUJOS_COMPLETOS.md` F-07).

## 6. Tablas (resumen)

```mermaid
flowchart LR
  subgraph V6["Tablas propias (V6)"]
    AP[(administradores_plataforma)]
    SP[(sesiones_plataforma)]
    EP[(eventos_plataforma)]
    IA[(invitaciones_admin)]
    VD[("verificaciones_dominio<br>(sin uso)")]
  end
  subgraph SEGT["Tablas de seguridad"]
    O[(organizaciones)]
    P[(permisos)]
    RO[(roles / rol_permisos)]
    U[(usuarios / usuario_roles)]
    EA[(eventos_auditoria)]
  end
  FI[("fuentes_integracion (integraciones)")]
  R[PlataformaRepositorio] --> AP & SP & EP & IA
  R -->|"INSERT / UPDATE / FOR UPDATE"| O
  R -->|"INSERT"| P & RO & U & EA
  WS[PlataformaWazuhService] -->|"vía FuenteRepositorio"| FI
```
