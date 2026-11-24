# 02_ORGANIZACIONES — Inventario y responsabilidades

> Verificado el 2026-11-24 con el código fuente y `javap -p` (`backend/target/classes`, 2026-11-17). Las líneas son las de `main` en `24fb61d`.

## 1. Archivos de producción (9 archivos, 904 líneas)

| # | Archivo (`backend/src/main/java/com/incidesec/backend/organizaciones/`) | Líneas | Tipos | Métodos y constructores explícitos | Capa | Responsabilidad | Documento |
|---|---|---:|---|---:|---|---|---|
| 1 | `entidad/ConfiguracionOrganizacion.java` | 101 | clase `@Entity` | 23 | entidad | Fila de `configuracion_organizacion` con los valores por defecto de la plataforma; operaciones del logotipo | `ARCHIVOS/01_ENTIDAD_Y_REPOSITORIO.md` §1 |
| 2 | `repositorio/ConfiguracionOrganizacionRepository.java` | 11 | interfaz `JpaRepository` | 0 declarados (hereda `findById`, `saveAndFlush`…) | repositorio | Acceso JPA por clave primaria = organización | `ARCHIVOS/01_ENTIDAD_Y_REPOSITORIO.md` §2 |
| 3 | `web/dto/OrganizacionDtos.java` | 31 | clase contenedora y 2 records | 1 | web/dto | Contrato JSON de entrada y salida, con validación Bean Validation | `ARCHIVOS/02_DTOS_Y_CONTROLADOR.md` §1 |
| 4 | `web/OrganizacionController.java` | 89 | clase `@RestController` | 6 | web | 5 endpoints `/api/organizacion/*`, autorización `@PreAuthorize` y cabeceras del logotipo | `ARCHIVOS/02_DTOS_Y_CONTROLADOR.md` §2 |
| 5 | `servicio/ConfiguracionOrganizacionService.java` | 199 | clase `@Service`, record `Logo` y clase anónima `TransactionSynchronization` | 11 | servicio | Lógica transaccional: leer, actualizar, subir, leer y quitar el logotipo; auditoría; limpieza de archivos tras la transacción | `ARCHIVOS/03_SERVICIO_CONFIGURACION.md` |
| 6 | `servicio/LogoAlmacen.java` | 130 | clase `@Component` | 9 | servicio (infraestructura) | Escritura atómica, lectura y borrado de logotipos en un directorio privado, con protección contra *path traversal* | `ARCHIVOS/04_ALMACENAMIENTO.md` §1 |
| 7 | `servicio/AlmacenPrivado.java` | 42 | clase de utilidades | 3 | servicio (infraestructura) | Rechazo en el arranque de directorios dentro del repositorio Git o bajo carpetas públicas. **También lo usa `evidencias`** | `ARCHIVOS/04_ALMACENAMIENTO.md` §2 |
| 8 | `servicio/LogoValidador.java` | 112 | clase de utilidades y record `Imagen` | 15 | servicio (seguridad de contenido) | Identificación por firma binaria (PNG, JPEG o WebP), lectura de dimensiones de la cabecera y límites | `ARCHIVOS/05_VALIDADOR_Y_SANITIZADOR.md` §1 |
| 9 | `servicio/LogoSanitizador.java` | 189 | clase de utilidades con bloque `static` | 10 | servicio (seguridad de contenido) | Recodificación de PNG y JPEG con ImageIO; reconstrucción del contenedor WebP sin metadatos | `ARCHIVOS/05_VALIDADOR_Y_SANITIZADOR.md` §2 |
| | **Total** | **904** | **14 tipos** | **78** | | | |

**Criterio de recuento** (el mismo que `../01_SEGURIDAD/06_INDICE_METODOS_Y_COBERTURA.md`):
- **cuentan** los constructores y métodos escritos en el código, incluidos getters, setters y el `afterCompletion` de la clase anónima;
- **no cuentan**:
  - los miembros implícitos de los records (constructor canónico, accesores, `equals`, `hashCode` y `toString`);
  - los métodos heredados de `JpaRepository`;
  - el constructor implícito de la clase anónima;
  - las 6 lambdas sintéticas de `ConfiguracionOrganizacionService` (`lambda$subirLogo$0/$1`, `lambda$quitarLogo$2`, `lambda$respuesta$3/$4` y `lambda$normalizarNombre$5`), que se explican **dentro** del método que las contiene;
  - el bloque `static { ImageIO.setUseCache(false); }` de `LogoSanitizador`: se documenta como elemento propio, pero no es un método.

**14 tipos:**
1. `ConfiguracionOrganizacion`;
2. `ConfiguracionOrganizacionRepository`;
3. `OrganizacionDtos`;
4. `OrganizacionDtos.ConfiguracionResponse`;
5. `OrganizacionDtos.ActualizarConfiguracionRequest`;
6. `OrganizacionController`;
7. `ConfiguracionOrganizacionService`;
8. `ConfiguracionOrganizacionService.Logo`;
9. `ConfiguracionOrganizacionService$1` (anónima);
10. `LogoAlmacen`;
11. `AlmacenPrivado`;
12. `LogoValidador`;
13. `LogoValidador.Imagen`;
14. `LogoSanitizador`.

## 2. Tabla `configuracion_organizacion` (PostgreSQL)

DDL en `backend/src/main/resources/db/migration/V1__esquema_integrado_39_tablas.sql`, líneas 965–990. V9 añadió dos columnas (`backend/sql/propuestas/V9__liberacion_directa.sql`, líneas 29–31).

| Columna | Tipo y restricción | ¿Mapeada por la entidad? | Quién la escribe |
|---|---|---|---|
| `organizacion_id` | `UUID PRIMARY KEY REFERENCES organizaciones(id) ON DELETE RESTRICT` | Sí (`@Id`) | `organizaciones` (JPA) e `integraciones` (SQL `INSERT … ON CONFLICT`) |
| `nombre_visible` | `VARCHAR(160)` nulo | Sí | `organizaciones` |
| `modelo_riesgo_predeterminado_id` | `UUID`; FK compuesta `(organizacion_id, modelo_riesgo_predeterminado_id) → modelos_riesgo` | **No** | Nadie desde el backend (verificado con `grep`) |
| `color_primario` | `CHAR(7) NOT NULL DEFAULT '#1769E0'`, `CHECK ~ '^#[0-9a-fA-F]{6}$'` | Sí | `organizaciones` |
| `color_secundario` | `CHAR(7) NOT NULL DEFAULT '#0FB5CE'`, mismo CHECK | Sí | `organizaciones` |
| `modo_interfaz` | `VARCHAR(8) NOT NULL DEFAULT 'CLARO'`, `CHECK IN ('CLARO','OSCURO','SISTEMA')` | Sí | `organizaciones` |
| `logo_ruta_privada` | `TEXT`, `CHECK (IS NULL OR btrim(...) <> '')` | Sí (sin setter público) | `organizaciones` (`asignarLogo`) |
| `logo_mime` | `VARCHAR(120)` | Sí | `organizaciones` |
| `logo_sha256` | `CHAR(64)`, `CHECK (IS NULL OR ~ '^[0-9a-fA-F]{64}$')` | Sí | `organizaciones` |
| `idioma` | `VARCHAR(15) NOT NULL DEFAULT 'es-BO'` | Sí | `organizaciones` |
| `zona_horaria` | `VARCHAR(80) NOT NULL DEFAULT 'America/La_Paz'` | Sí | `organizaciones` |
| `preferencias` | `JSONB NOT NULL DEFAULT '{}'`, `CHECK (jsonb_typeof = 'object')` | **No** (el MFA ya no lo usa) | Nadie desde este paquete |
| `updated_at` | `TIMESTAMPTZ NOT NULL DEFAULT now()` | **No** | Trigger `trg_configuracion_organizacion_updated` (`fn_actualizar_updated_at`, V1 línea 1057) |
| `actualizada_por` | `UUID`; FK compuesta `(organizacion_id, actualizada_por) → usuarios(organizacion_id, id) ON DELETE RESTRICT` | Sí | `organizaciones` e `integraciones` |
| `liberacion_correo` (V9) | `VARCHAR(10) NOT NULL DEFAULT 'DOBLE'`, `CHECK IN ('DOBLE','DIRECTA')` | **No** | `integraciones.OrdenCorreoRepositorio.fijarPolitica` |
| `liberacion_directa_max_puntuacion` (V9) | `NUMERIC(6,2)`, `CHECK (IS NULL OR >= 0)` | **No** | `integraciones` |

**Consecuencias de las columnas no mapeadas:**
- `spring.jpa.hibernate.ddl-auto=validate` solo exige que las columnas **mapeadas** existan con un tipo compatible. Por eso las no mapeadas no rompen el arranque.
- Hibernate nunca las incluye en sus `INSERT` ni en sus `UPDATE`. Un `INSERT` de la entidad las deja con su `DEFAULT`, y un `UPDATE` de la entidad no sobrescribe la política de liberación que escribió `integraciones`.

**FK compuesta de `actualizada_por`:** la base de datos garantiza que quien actualizó la configuración pertenece a **la misma** organización. Es un control de aislamiento en el esquema, además del que aplica el backend.

**Lecturas desde otros módulos:**
- `notificaciones.NotificacionRepositorio.destinatario`: `LEFT JOIN configuracion_organizacion` para el idioma de los avisos (`coalesce(c.idioma, 'es')`).
- `seguridad.PoliticaAutenticacionService.zonaDe`: `ConfiguracionOrganizacionRepository.findById` para la zona horaria del vencimiento de contraseñas (hallazgo H-ORG-01).

## 3. Configuración

| Propiedad (`backend/src/main/resources/application.properties`) | Valor | Efecto |
|---|---|---|
| `incidesec.organizacion.logo-directorio=${INCIDESEC_LOGO_DIR:}` (línea 91) | Vacío por defecto | Vacío: la subida responde `503 ALMACENAMIENTO_NO_CONFIGURADO`. Con valor: debe ser una ruta **absoluta**, fuera del repositorio y de carpetas públicas, o el arranque falla (`LogoAlmacen.validarBase`) |
| `spring.servlet.multipart.max-file-size=11MB` y `max-request-size=12MB` (92–93) | Global (comparte el tope con `evidencias`) | Por encima, Spring lanza `MaxUploadSizeExceededException` → `413 ARCHIVO_DEMASIADO_GRANDE` (`GlobalExceptionHandler`) |
| `spring.servlet.multipart.file-size-threshold=12MB` (95) | — | El archivo se mantiene en memoria y no pasa por temporales del contenedor |
| `LogoValidador.MAX_BYTES = 512 * 1024` y `MAX_LADO = 2048` | Constantes de código | Tope funcional del logotipo: 512 KiB y 2048 × 2048 píxeles |

## 4. Permisos

| Permiso | Uso | Origen |
|---|---|---|
| `ORGANIZACION_CONFIGURAR` (autoridad `PERM_ORGANIZACION_CONFIGURAR`) | `PUT /configuracion`, `POST /logo` y `DELETE /logo` | Catálogo en código: `seguridad/Permisos.java` línea 95 («Modificar nombre visible, colores, preferencias…»). Siembra SQL: `backend/sql/organizacion/O01_permiso_organizacion_configurar_PROPUESTO.sql` y `O02_…` |
| — (solo sesión) | `GET /configuracion` y `GET /logo` | `SecurityConfig`, regla `anyRequest` (sesión normal, sin cambio de contraseña pendiente) |

## 5. Frontend relacionado (`frontend/src/features/organizacion/`)

| Archivo | Función | Endpoint que usa |
|---|---|---|
| `api/organizacionApi.ts` | `configuracion`, `actualizar`, `logo` (blob), `subirLogo` (`FormData` con la parte `archivo`), `quitarLogo` | Los 5 de §3 de `00` |
| `hooks/useOrganizacion.ts` | `useConfiguracionOrg` (React Query, `staleTime` de 5 min, sin reintento); `useLogoOrg` (clave = `logoVersion`; URL `blob:`); mutaciones que escriben la respuesta en la caché | — |
| `hooks/useIdentidad.ts` | Aplica `--brand`, `--brand-fg` y `--accent` solo con contraste AA. Aplica el idioma y el tema de la organización una vez por sesión, solo si el usuario no eligió los suyos, y los revierte al salir | `GET /configuracion` |
| `lib/identidad.ts` | Contraste WCAG, `idiomaDeOrg` (lleva el código a `es` o `en`), `temaDeOrg`, listas `IDIOMAS_ORG` y `ZONAS_ORG` | — |
| `pages/OrganizacionPage.tsx` | Formulario; `edita = tienePermiso('ORGANIZACION_CONFIGURAR')`. El backend vuelve a autorizar: la interfaz solo oculta los controles | `PUT`, `POST` y `DELETE` |
| `components/LogoOrg.tsx` | Muestra el logotipo de la barra lateral | `GET /logo` |
| `schemas/organizacionSchema.ts` | Validación Zod en el cliente (no sustituye `@Valid`) | — |

## 6. Pruebas existentes (`backend/src/test/java/com/incidesec/backend/organizaciones/`)

| Clase | Tipo | Pruebas (`@Test`) | Documento |
|---|---|---:|---|
| `LogoValidadorTest` | Unitaria | 5 | `ARCHIVOS/06_PRUEBAS.md` |
| `LogoSanitizadorTest` | Unitaria | 7 | ídem |
| `LogoAlmacenTest` | Unitaria | 2 | ídem |
| `OrganizacionIT` | Integración (etiqueta `integration`, contra `Incidesec_test`) | 15 | ídem |
| `ImagenesPrueba` | Utilidad (generador de imágenes sintéticas) | 0 | ídem |
| **Total** | | **29** | |

**Estado:** PROBADO según las cifras históricas de `docs/estado/ESTADO_ACTUAL.md` (`OrganizacionIT` 15 en la corrida de integración de 154). **NO EJECUTADO** en esta tarea.
