# 02_ORGANIZACIONES — Mapa de dependencias

> Verificado el 2026-11-24:
> - con `grep -rn "import com.incidesec.backend.organizaciones"` en todo `backend/src/main/java`;
> - con los `import` de cada archivo del paquete;
> - con `grep -rn "configuracion_organizacion"` para el SQL directo.
>
> No se dibujan llamadas que no existan en el código.

## 1. Dependencias internas

```mermaid
flowchart TD
  OC[OrganizacionController] -->|"obtener, actualizar, leerLogo, subirLogo, quitarLogo"| S[ConfiguracionOrganizacionService]
  OC -->|"constante MAX_BYTES"| LV[LogoValidador]
  OC -.->|"tipos de parámetro y retorno"| DTO["OrganizacionDtos.ActualizarConfiguracionRequest<br>OrganizacionDtos.ConfiguracionResponse"]
  OC -.->|"tipo de retorno de leerLogo"| LOGO["ConfiguracionOrganizacionService.Logo"]
  S -->|"analizar (2 veces)"| LV
  S -->|"sanear"| LS[LogoSanitizador]
  LS -->|"MAX_BYTES, MAX_LADO, Imagen"| LV
  S -->|"configurado, guardar, leer, borrar"| LA[LogoAlmacen]
  LA -->|"validarFueraDeRepositorioYPublico (arranque)"| AP[AlmacenPrivado]
  S -->|"findById, saveAndFlush"| R[ConfiguracionOrganizacionRepository]
  R -->|"entidad gestionada"| E[ConfiguracionOrganizacion]
  S -->|"new, getters, setters, asignarLogo, quitarLogo, tieneLogo"| E
  S -->|"construye"| DTO
```

- Los DTO son **records de datos**: no ejecutan lógica. La validación declarativa (`@NotNull`, `@Pattern`…) la evalúa Spring MVC por `@Valid`, antes de entrar al método del controlador.
- `LogoValidador` y `LogoSanitizador` son clases `final` con métodos `static`, sin estado: no son *beans* de Spring.
- `LogoAlmacen` sí es un *bean* (`@Component`), porque recibe la propiedad del directorio.

## 2. Dependencias hacia otros módulos (salientes)

| Desde (organizaciones) | Hacia | Elemento usado | Para qué |
|---|---|---|---|
| `OrganizacionController` | `seguridad.seguridad.UsuarioAutenticado` | Principal inyectado con `@AuthenticationPrincipal` | Obtener la organización y el usuario de la sesión |
| `OrganizacionController`, `ConfiguracionOrganizacionService`, `LogoAlmacen`, `LogoValidador` y `LogoSanitizador` | `seguridad.web.ApiException` | Excepción de negocio con estado HTTP y código | Errores uniformes; los traduce `GlobalExceptionHandler` |
| `ConfiguracionOrganizacionService` | `seguridad.repositorio.OrganizacionRepository` | `bloquear(UUID)` (bloqueo pesimista de escritura sobre la fila de `organizaciones`; la cláusula exacta, `FOR UPDATE` o `FOR NO KEY UPDATE`, queda POR_VERIFICAR, igual que en `../01_SEGURIDAD/ARCHIVOS/11_RBAC_ENTIDADES_Y_REPOSITORIOS.md` §8.2) y `findByIdAndDeletedAtIsNull(UUID)` | Serializar las escrituras de una organización; nombre de la organización por defecto |
| `ConfiguracionOrganizacionService` | `seguridad.servicio.AuditoriaService` | `registrarAtomico(org, actor, accion, entidad, entidadId, motivo)` | Evento de auditoría en la **misma** transacción |
| `ConfiguracionOrganizacionService` (lambdas de `respuesta`) | `seguridad.entidad.Organizacion` | `getNombre()` | Nombre por defecto |

**Spring y el JDK:** Spring Web MVC, Spring Security (`@PreAuthorize`), Spring Data JPA, Spring Transaction (`TransactionSynchronizationManager`), Jakarta Validation, Hibernate (`@JdbcTypeCode`), SLF4J, `java.nio.file`, `java.security.MessageDigest`, `java.time.ZoneId`, `javax.imageio` y `java.awt.image`. **Sin dependencias de terceros** propias del módulo.

## 3. Dependencias desde otros módulos (entrantes)

| Desde | Elemento de `organizaciones` | Tipo | Comentario |
|---|---|---|---|
| `seguridad.servicio.PoliticaAutenticacionService` (línea 18, import; campo en la línea 49; uso en `zonaDe`, línea 236) | `ConfiguracionOrganizacionRepository.findById(...).map(getZonaHoraria)` | Java | **Cierra el ciclo `seguridad ↔ organizaciones`** (H-02 de la auditoría de arquitectura; hallazgo H-ORG-01) |
| `evidencias.servicio.EvidenciaAlmacen` (línea 18) | `AlmacenPrivado.validarFueraDeRepositorioYPublico` | Java | Utilidad compartida ubicada en `organizaciones` (hallazgo H-ORG-02) |
| `integraciones.repositorio.OrdenCorreoRepositorio.politica` y `fijarPolitica` (líneas 123–135) | Tabla `configuracion_organizacion`: `SELECT` y `INSERT … ON CONFLICT DO UPDATE` de `liberacion_correo`, `liberacion_directa_max_puntuacion` y `actualizada_por` | SQL directo (`JdbcTemplate`) | Escritura en una tabla compartida (hallazgo H-ORG-03) |
| `notificaciones.repositorio.NotificacionRepositorio.destinatario` (línea 167) | `LEFT JOIN configuracion_organizacion` (`idioma`) | SQL directo (lectura) | Idioma del aviso por correo |
| Frontend `features/organizacion` | Los 5 endpoints REST | HTTP | `organizacionApi.ts` |

## 4. Ciclo `seguridad ↔ organizaciones`

```mermaid
flowchart LR
  subgraph SEG[seguridad]
    PAS["PoliticaAutenticacionService.zonaDe"]
    OR[OrganizacionRepository]
    AS[AuditoriaService]
    UA[UsuarioAutenticado]
    AE[ApiException]
  end
  subgraph ORG[organizaciones]
    COR[ConfiguracionOrganizacionRepository]
    COS[ConfiguracionOrganizacionService]
  end
  PAS -->|findById| COR
  COS --> OR
  COS --> AS
  COS --> UA
  COS --> AE
```

- **Compila y funciona.** Java y Spring permiten ciclos entre paquetes. No hay ciclo de *beans* en el arranque, porque `PoliticaAutenticacionService` depende del repositorio, no del servicio.
- **Problema:** los dos módulos no se pueden separar ni probar de forma independiente, y la regla de «módulos en capas» del monolito modular queda debilitada. Corrección propuesta (no aplicada): H-02 en `../../ARQUITECTURA/01_AUDITORIA_Y_PLAN_DE_MEJORA.md` y H-ORG-01 en `04_HALLAZGOS.md`.

## 5. Dependencias con Plataforma

- El paquete `plataforma` **crea** organizaciones (escribe `organizaciones`, `usuarios` y `usuario_roles`; H-18 de la auditoría de arquitectura). **No** crea filas de `configuracion_organizacion`: comprobado con `grep`, `plataforma` no menciona la tabla.
- Una organización nueva no tiene configuración. `ConfiguracionOrganizacionService.respuesta` devuelve los valores de la plataforma con `personalizada=false` hasta el primer `PUT` o la primera subida de logotipo.
- No hay ninguna llamada Java entre `plataforma` y `organizaciones`.
