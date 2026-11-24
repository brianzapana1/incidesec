# 02_ORGANIZACIONES — Mapa del módulo

> **Estado documental (2026-11-24):** bloque creado sobre el código de `main` en `24fb61d`. El paquete no cambia desde `12db6ee` (2026-11-09).
> - El inventario se verificó con `javap -p` sobre `backend/target/classes`, compilado el 2026-11-17, después del último cambio de las fuentes.
> - **Estado del código:** IMPLEMENTADO y PROBADO (automatizado, cifras históricas en `docs/estado/ESTADO_ACTUAL.md`).
> - **No VALIDADO** con HTTP real ni Postman en esta tarea.
> - En esta tarea **no** se ejecutaron pruebas, porque no se modificó código.

## 1. Qué es el paquete `organizaciones` (y qué no es)

El nombre puede inducir a error. El paquete `com.incidesec.backend.organizaciones` **no** crea, administra ni elimina organizaciones. Su responsabilidad real es la **identidad visual y regional** de la organización del usuario autenticado. Persiste en la tabla `configuracion_organizacion`:
- nombre visible;
- colores de marca;
- modo de interfaz;
- idioma;
- zona horaria;
- logotipo privado.

| Tema | Dónde vive realmente | Documentación |
|---|---|---|
| Entidad `Organizacion` (tabla `organizaciones`: `id`, `nombre`, `dominio`, `activa`, `deleted_at`) | `seguridad/entidad/Organizacion.java` | `../01_SEGURIDAD/ARCHIVOS/11_RBAC_ENTIDADES_Y_REPOSITORIOS.md` §5 |
| `OrganizacionRepository` (`findByIdAndDeletedAtIsNull`, `bloquear` con `PESSIMISTIC_WRITE`, `buscarPorDominio`) | `seguridad/repositorio/` | Mismo documento, §8 |
| **Alta de organizaciones** | `plataforma/servicio/PlataformaService` (superadministración) y `seguridad/servicio/BootstrapService` (laboratorio) | Bloque `11_PLATAFORMA` (pendiente) y `../01_SEGURIDAD/ARCHIVOS/16_BOOTSTRAP_GUARDIAS_Y_LIMPIEZA.md` |
| Dominio de la organización (login por dominio) | `seguridad` (`AuthService`, `buscarPorDominio`) | `../01_SEGURIDAD/ARCHIVOS/04_AUTHCONTROLLER_Y_AUTHSERVICE.md` |
| Usuarios, roles y permisos (RBAC) | `seguridad` (`UsuarioAdminService`, `RolAdminService`) | `../01_SEGURIDAD/ARCHIVOS/12_ADMINISTRACION_USUARIOS_Y_ROLES.md` |
| Aislamiento entre organizaciones (la organización sale de la sesión) | `seguridad` (`SesionAutenticador` → `UsuarioAutenticado.organizacionId()`) | `../01_SEGURIDAD/ARCHIVOS/02_TOKEN_AUTENTICADOR_Y_SESION.md` |
| Política de liberación de correo (columnas `liberacion_correo` y `liberacion_directa_max_puntuacion` de la **misma** tabla) | `integraciones` (`OrdenCorreoRepositorio.politica` y `fijarPolitica`, SQL directo) | Hallazgo H-ORG-03 |

Este bloque documenta **solo** lo que existe en el paquete y sus relaciones. Lo de la tabla anterior se cita y **no** se repite.

## 2. Arquitectura del módulo

```mermaid
flowchart LR
  FE["Frontend<br>features/organizacion<br>(organizacionApi, useIdentidad, OrganizacionPage)"] -- "HTTPS + cookie de sesión<br>+ X-XSRF-TOKEN" --> C
  subgraph ORG["Paquete organizaciones"]
    C["web/OrganizacionController<br>/api/organizacion"]
    D["web/dto/OrganizacionDtos<br>(records: solo datos)"]
    S["servicio/ConfiguracionOrganizacionService<br>@Transactional"]
    V["servicio/LogoValidador<br>(firma binaria y cabecera)"]
    Z["servicio/LogoSanitizador<br>(quita metadatos)"]
    A["servicio/LogoAlmacen<br>(archivos privados)"]
    P["servicio/AlmacenPrivado<br>(comprobación de arranque)"]
    R["repositorio/ConfiguracionOrganizacionRepository<br>(JpaRepository)"]
    E["entidad/ConfiguracionOrganizacion<br>(@Entity)"]
  end
  C --> S
  C -.usa tipos.-> D
  S --> V
  S --> Z
  S --> A
  A --> P
  S --> R
  R --> E
  S -- "OrganizacionRepository.bloquear / findByIdAndDeletedAtIsNull" --> SEG["seguridad"]
  S -- "AuditoriaService.registrarAtomico" --> SEG
  R -- "JPA" --> DB[("PostgreSQL<br>configuracion_organizacion")]
  A -- "java.nio.file" --> FS[("INCIDESEC_LOGO_DIR<br>{org}/{uuid}.{ext}")]
```

## 3. Endpoints

| Método y ruta | Autorización | Servicio | Respuesta |
|---|---|---|---|
| `GET /api/organizacion/configuracion` | Cualquier sesión normal de la organización (regla `anyRequest` de `SecurityConfig`) | `obtener` | `ConfiguracionResponse` |
| `PUT /api/organizacion/configuracion` | `PERM_ORGANIZACION_CONFIGURAR` | `actualizar` | `ConfiguracionResponse` |
| `GET /api/organizacion/logo` | Sesión normal | `leerLogo` | Bytes de la imagen, con `Content-Type` de la lista blanca, CSP `default-src 'none'; sandbox`, ETag y `no-cache, private` |
| `POST /api/organizacion/logo` (multipart, parte `archivo`) | `PERM_ORGANIZACION_CONFIGURAR` | `subirLogo` | `ConfiguracionResponse` |
| `DELETE /api/organizacion/logo` | `PERM_ORGANIZACION_CONFIGURAR` | `quitarLogo` | `ConfiguracionResponse` |

**Ningún endpoint recibe un `organizacionId`:** la organización sale siempre de `UsuarioAutenticado.organizacionId()`.

## 4. Documentos del bloque

| Documento | Contenido |
|---|---|
| `01_INVENTARIO_Y_RESPONSABILIDADES.md` | Archivos, tipos, responsabilidades, tabla y columnas, configuración y pruebas existentes |
| `02_MAPA_DE_DEPENDENCIAS.md` | Dependencias internas y entre módulos, verificadas con `import` y SQL |
| `03_FLUJOS_COMPLETOS.md` | **Documento central de conexiones:** los 5 flujos de punta a punta (frontend → controlador → servicio → BD o disco → respuesta) |
| `04_HALLAZGOS.md` | Hallazgos de arquitectura y seguridad con evidencia, severidad y recomendación (sin corregir) |
| `05_PREGUNTAS_DE_DEFENSA.md` | Preguntas del panel con respuestas verificadas |
| `06_INDICE_METODOS_Y_COBERTURA.md` | Los 78 métodos y constructores y los 14 tipos, con su estado y documento |
| `ARCHIVOS/01_ENTIDAD_Y_REPOSITORIO.md` | `ConfiguracionOrganizacion` y `ConfiguracionOrganizacionRepository` |
| `ARCHIVOS/02_DTOS_Y_CONTROLADOR.md` | `OrganizacionDtos` y `OrganizacionController` |
| `ARCHIVOS/03_SERVICIO_CONFIGURACION.md` | `ConfiguracionOrganizacionService`, su record `Logo` y su clase anónima |
| `ARCHIVOS/04_ALMACENAMIENTO.md` | `LogoAlmacen` y `AlmacenPrivado` |
| `ARCHIVOS/05_VALIDADOR_Y_SANITIZADOR.md` | `LogoValidador`, su record `Imagen` y `LogoSanitizador` |
| `ARCHIVOS/06_PRUEBAS.md` | Las 5 clases de prueba (29 pruebas) y su estado de ejecución |

## 5. Regla de sincronización

Cualquier cambio en `backend/src/main/java/com/incidesec/backend/organizaciones/**` se refleja con `/doc-sync-incidesec` en:
- la sección del método en `ARCHIVOS/`;
- su fila en `06_INDICE_METODOS_Y_COBERTURA.md`;
- el flujo afectado en `03_FLUJOS_COMPLETOS.md`, si cambia una conexión.
