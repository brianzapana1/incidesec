# Guía del módulo Configuración de organización

Fecha: 2026-11-09 · Commit de referencia: backend `bb6a221` (`feat(organizaciones): configuracion de organizacion y logotipo privado`); frontend `4422a9a` (`feat(organizaciones-ui): identidad visual por organizacion y pantalla de configuracion`) · Estado global: **IMPLEMENTADO y PROBADO de forma automatizada. NO VALIDADO**: sin HTTP real del módulo, sin ejecución de Postman, sin navegador, sin permiso concedido en la base de laboratorio (SQL O02 preparado y no ejecutado; O02 sustituye a O01).

Leyenda: **DISEÑADO** (previsto en documentos), **IMPLEMENTADO** (existe código), **PROBADO** (hay ejecución automatizada citada), **VALIDADO** (además, ejecución contra el sistema real y criterio académico confirmado). Lo que no se pudo comprobar se marca **POR VERIFICAR**.

Esta guía sigue `docs/arquitectura/PLANTILLA_GUIA_MODULO.md`. Sustituye al contrato propuesto de `GUIA_COMPLETA_FRONTEND.md` §17.6, que ya no describe el estado actual.

---

## 1. Propósito y alcance

**Qué resuelve.** Permite que cada organización (MYPE o PYME boliviana) personalice su identidad dentro de IncideSec: nombre visible, logotipo, color de marca, modo de interfaz, idioma y zona horaria predeterminados. Es la personalización por organización que la matriz de trazabilidad tenía como "propuesta".

**Qué incluye (IMPLEMENTADO):**
- Lectura de la configuración por cualquier usuario autenticado de su organización, con valores de plataforma si la organización nunca la configuró.
- Escritura de nombre visible, colores `#RRGGBB`, modo (`CLARO`, `OSCURO`, `SISTEMA`), idioma (patrón BCP-47) y zona horaria (IANA), con permiso `ORGANIZACION_CONFIGURAR`.
- Logotipo privado: subir, leer, reemplazar y retirar. Se valida por contenido y se guarda fuera del repositorio y de cualquier carpeta pública.
- Auditoría de cada cambio.

**Qué NO incluye (PENDIENTE o no aplica):**
- Preferencias JSONB (`preferencias`), que pertenecen al MFA (`mfa_correo`): el módulo no las lee ni las escribe.
- Modelo de riesgo predeterminado (`modelo_riesgo_predeterminado_id`): no se mapea ni se expone.
- Un logotipo con metadatos de cámara o GPS conservados: el saneado los elimina antes de guardar (D73). No se garantiza protección frente a archivos hostiles construidos a propósito (ver §11 y §14).
- Temas personalizados con CSS arbitrario: no existe ningún campo de CSS libre.
- Tematizar semántica de riesgo, alertas, errores, advertencias o éxito: quedan fuera por diseño.

---

## 2. Correspondencia con requisitos académicos

| Requisito (RF/RNF) | Cobertura (clases/endpoints) | Estado | Evidencia |
|---|---|---|---|
| Personalización por organización (nombre, colores, modo, idioma, logo). **ID académico**: E08 Aislamiento organizacional (confirmado por el usuario el 2026-11-09; redacción sin contrastar; mapeo POR VERIFICAR) | `ConfiguracionOrganizacionService`, `OrganizacionController`, `LogoAlmacen`, `LogoValidador`, `features/organizacion/*` | IMPLEMENTADO · PROBADO (automatizado) · **NO VALIDADO** | `OrganizacionIT` (15), `LogoValidadorTest` (5), `LogoSanitizadorTest` (5), `LogoAlmacenTest` (2), `organizacion.test.tsx` (28) |
| RNF-01 Control de acceso y aislamiento por organización | Organización tomada del principal; ningún endpoint recibe `organizacionId`; 404 en recursos ajenos | PROBADO (integración); no VALIDADO: sin HTTP real del módulo | `OrganizacionIT.elClienteNoPuedeElegirOrganizacionYUnaNoAfectaALaOtra`, `unaOrganizacionNoVeNiHeredaElLogoDeOtra` |
| RNF-04 Auditoría trazable | `AuditoriaService.registrarAtomico` en tres acciones | IMPLEMENTADO · PROBADO | `OrganizacionIT.subirReemplazarLeerYRetirarLogoConAuditoriaHashYSinFugaDeRutas`, `adminAutorizadoActualizaYQuedaAuditadoConElUsuario` |
| RNF-07 Usabilidad para PYMES (confirmado por el usuario; redacción no verificada) | Pantalla con textos traducidos, estados de carga, guardado y error, vista previa, contraste mostrado | PARCIAL · sin pruebas con usuarios | `organizacion.test.tsx`; sin usabilidad |
| RNF-08 Compatibilidad y diseño responsive (redacción no verificada) | Identidad aplicada en el encabezado y la barra lateral; colores solo por tokens | PARCIAL · sin navegador | `organizacion.test.tsx` (vista previa, contraste); sin medición de píxeles |

El texto de los RF y RNF no consta en el repositorio (ver `docs/academico/MATRIZ_TRAZABILIDAD.md`). No se asigna ningún identificador nuevo.

---

## 3. Fundamentos necesarios

- **Clave primaria compartida (1:1).** En `configuracion_organizacion` la clave primaria es `organizacion_id`, que a su vez es FK a `organizaciones`. Por eso no hay consulta por otro identificador: una organización solo puede leer o escribir su propia fila.
- **Fila ausente = valores por defecto.** Si no existe fila, el servicio devuelve los colores de plataforma (`#1769E0`, `#0FB5CE`), `CLARO`, `es-BO`, `America/La_Paz` y `personalizada=false`. Así la primera lectura nunca falla.
- **Bloqueo pesimista.** `OrganizacionRepository.bloquear` ejecuta `SELECT ... FOR UPDATE` sobre la fila de la organización antes de escribir. Serializa los cambios de configuración y de logotipo.
- **Auditoría atómica.** `AuditoriaService.registrarAtomico` escribe el evento en la misma transacción que el cambio: si la auditoría falla, el cambio se revierte.
- **Efectos sobre archivos tras commit.** El archivo anterior se borra solo cuando la transacción confirma (`TransactionSynchronization.afterCompletion`). Si hay rollback, se borra el archivo nuevo para no dejar huérfanos.
- **Multipart.** Spring recibe el archivo como `MultipartFile`; la aplicación lo lee a `byte[]`. Límites: 11 MB por archivo y 12 MB por petición (`application.properties`); el logotipo validado tiene como máximo 512 KB (`LogoValidador.MAX_BYTES`).

---

## 4. Arquitectura

- `web`: `OrganizacionController` (rutas `/api/organizacion/*`) y `web/dto/OrganizacionDtos` (records `ConfiguracionResponse` y `ActualizarConfiguracionRequest`).
- `servicio`: `ConfiguracionOrganizacionService` (lógica transaccional), `LogoAlmacen` (disco privado), `LogoValidador` (validación por contenido, sin estado), `LogoSanitizador` (eliminación de metadatos, D73) y `AlmacenPrivado` (comprobación de directorio al arrancar, compartida con evidencias; D71).
- `entidad` y `repositorio`: `ConfiguracionOrganizacion` (JPA) y `ConfiguracionOrganizacionRepository`.
- Reutiliza `seguridad`: `UsuarioAutenticado` (principal), `OrganizacionRepository` (bloqueo y nombre de respaldo), `AuditoriaService`, `ApiException`, `Permisos`.
- Frontend: `features/organizacion/*` más `shared/api/http.ts` (soporte de `FormData`, `DELETE` y `blob`) y `shared/theme/*` (predeterminado sin persistir).

```plantuml
@startuml
title Componentes del módulo de configuración de organización
skinparam componentStyle rectangle
package "frontend" {
  [OrganizacionPage] as PAGE
  [AppLayout] as LAY
  [useIdentidad] as IDE
  [useOrganizacion] as USE
  [organizacionApi] as API
  [http.ts (peticion)] as HTTP
  [identidad.ts (contraste AA)] as LIB
  [ThemeProvider] as TH
}
package "backend: organizaciones" {
  [OrganizacionController] as CTRL
  [ConfiguracionOrganizacionService] as SVC
  [LogoAlmacen] as ALM
  [LogoValidador] as VAL
  [ConfiguracionOrganizacionRepository] as REPO
}
package "backend: seguridad (reutilizado)" {
  [OrganizacionRepository] as ORG
  [AuditoriaService] as AUD
  [SecurityConfig] as SEC
}
database "PostgreSQL" {
  [configuracion_organizacion] as TCO
  [organizaciones] as TORG
  [eventos_auditoria] as TAUD
}
folder "Disco privado\n(INCIDESEC_LOGO_DIR)" as DISCO

PAGE --> USE
LAY --> IDE
LAY --> USE
USE --> API
IDE --> USE
IDE --> LIB
IDE --> TH
API --> HTTP
HTTP --> CTRL : /api/organizacion
CTRL --> SVC
SVC --> REPO
SVC --> ORG : bloquear
SVC --> AUD
SVC --> ALM
SVC --> VAL
ALM --> DISCO
REPO --> TCO
ORG --> TORG
AUD --> TAUD
SEC ..> CTRL : cadena de filtros y CORS
@enduml
```

---

## 5. Inventario de archivos

| Ruta | Clase/componente | Responsabilidad | Métodos importantes | Usa | Lo invocan | Tablas (R/W) | Operaciones | Por qué es necesario |
|---|---|---|---|---|---|---|---|---|
| `backend/src/main/java/com/incidesec/backend/organizaciones/web/OrganizacionController.java` | `OrganizacionController` | Endpoints `/api/organizacion` | `obtener`, `actualizar`, `logo`, `subirLogo`, `quitarLogo` | `ConfiguracionOrganizacionService`, `LogoValidador` | Spring MVC | — | Reenvía al servicio; convierte `IOException` | Capa web sin lógica de negocio |
| `.../organizaciones/web/dto/OrganizacionDtos.java` | `OrganizacionDtos` (records) | Contratos de entrada y salida | `ConfiguracionResponse`, `ActualizarConfiguracionRequest` | Bean Validation | `OrganizacionController`, `ConfiguracionOrganizacionService` | — | Validación `@Pattern`, `@Size`, `@NotNull` | DTO separados de la entidad; nunca salen `organizacionId` ni la ruta privada |
| `.../organizaciones/servicio/ConfiguracionOrganizacionService.java` | `ConfiguracionOrganizacionService` (+ record `Logo`) | Lógica: obtener, actualizar, subir, quitar y leer logotipo | `obtener`, `actualizar`, `subirLogo`, `quitarLogo`, `leerLogo`, `respuesta`, `normalizarNombre`, `sha256`, `alTerminarTransaccion` | `ConfiguracionOrganizacionRepository`, `OrganizacionRepository`, `AuditoriaService`, `LogoAlmacen`, `LogoValidador` | `OrganizacionController` | `configuracion_organizacion` R/W; `organizaciones` (bloqueo, nombre); `eventos_auditoria` W | Transacciones, auditoría y coherencia BD-disco | Centraliza todas las reglas |
| `.../organizaciones/servicio/LogoAlmacen.java` | `LogoAlmacen` (`@Component`) | Almacenamiento privado en disco | `guardar`, `leer`, `borrar`, `configurado`, `resolver`, `validarBase` | Propiedad `incidesec.organizacion.logo-directorio` | `ConfiguracionOrganizacionService` | — (sistema de archivos) | Escritura temporal + `move` atómico; lectura y borrado | Mantiene los bytes fuera de la BD y fuera del repositorio |
| `.../organizaciones/servicio/LogoValidador.java` | `LogoValidador` (utilidad estática) | Valida por contenido PNG, JPEG y WebP y lee dimensiones | `analizar`, `png`, `jpeg`, `webp` | `ApiException` | `ConfiguracionOrganizacionService`, `OrganizacionController` (límite) | — | Firma binaria, cabecera, límites | No confía en nombre ni `Content-Type` del cliente |
| `.../organizaciones/entidad/ConfiguracionOrganizacion.java` | `ConfiguracionOrganizacion` (`@Entity`) | Mapea las columnas administradas | `tieneLogo`, `asignarLogo`, `quitarLogo`, setters | — | Repositorio y servicio | `configuracion_organizacion` | Solo las columnas del módulo | No mapea `preferencias` ni `modelo_riesgo_predeterminado_id` |
| `.../organizaciones/repositorio/ConfiguracionOrganizacionRepository.java` | `ConfiguracionOrganizacionRepository` | Acceso JPA por `organizacionId` | Heredados (`findById`, `saveAndFlush`) | `ConfiguracionOrganizacion` | Servicio | `configuracion_organizacion` R/W | — | Sin consultas por otro identificador |
| `frontend/src/features/organizacion/types.ts` | Tipos | Contratos de la API | `Configuracion`, `ActualizarConfiguracion` | — | API y hooks | — | — | Tipado sin `organizacionId` |
| `frontend/src/features/organizacion/api/organizacionApi.ts` | `organizacionApi` | Endpoints del módulo | `configuracion`, `actualizar`, `logo`, `subirLogo`, `quitarLogo` | `shared/api/http.ts` (`peticion`) | Hooks | — | GET, PUT, GET blob, POST multipart, DELETE | HTTP solo en `api/` |
| `frontend/src/features/organizacion/hooks/useOrganizacion.ts` | `useConfiguracionOrg`, `useLogoOrg`, `useGuardarConfiguracion`, `useSubirLogo`, `useQuitarLogo` | Caché de consulta y mutaciones | — | `organizacionApi`, React Query | `useIdentidad`, `OrganizacionPage` | — | Lectura con `staleTime` 5 min, sin reintento propio | Estado de servidor separado de la UI |
| `frontend/src/features/organizacion/hooks/useIdentidad.ts` | `useIdentidad` | Aplica identidad en la zona autenticada | `useIdentidad` (efectos) | `useOrganizacion`, `identidad.ts`, `ThemeProvider` | `AppLayout` | — | Propiedades CSS `--brand`, `--brand-fg`, `--accent`; idioma y tema predeterminados | Identidad en un único punto |
| `frontend/src/features/organizacion/lib/identidad.ts` | Funciones puras | Contraste WCAG, `colorAplicable`, `textoSobre`, conversiones | `contraste`, `contrasteSobreFondos`, `textoSobre`, `colorAplicable`, `idiomaDeOrg`, `temaDeOrg` | `normalizarTema` | `useIdentidad`, `OrganizacionPage` | — | Cálculo local | Impide colores ilegibles |
| `frontend/src/features/organizacion/components/LogoOrg.tsx` | `LogoOrg` | Muestra el logotipo como imagen decorativa | — | `useLogoOrg` | `AppLayout` | — | — | Sin logo no renderiza nada |
| `frontend/src/features/organizacion/pages/OrganizacionPage.tsx` | `OrganizacionPage` | Pantalla de configuración | — | hooks, `identidad.ts`, esquema | `routes.tsx` (ruta `/organizacion`) | — | Formulario, logotipo, vista previa | Edición solo con permiso; lectura para todos |
| `frontend/src/features/organizacion/schemas/organizacionSchema.ts` | `configuracionSchema` | Validación del formulario en cliente | — | `zod` | `OrganizacionPage` | — | — | Primera capa de validación (el servidor decide) |
| `frontend/src/features/organizacion/organizacion.test.tsx` | Pruebas Vitest | Pantalla y contraste | — | Testing Library, fetch simulado | `pnpm test` | — | — | Ver §11 |
| `backend/src/test/java/com/incidesec/backend/organizaciones/OrganizacionIT.java` | `OrganizacionIT` (14) | Integración HTTP sobre `Incidesec_test` | — | `IntegracionBase` | `mvn verify -Pintegracion` | `configuracion_organizacion`, `eventos_auditoria` | Lectura y escritura de prueba | Ver §11 |
| `backend/src/test/java/com/incidesec/backend/organizaciones/LogoValidadorTest.java` | `LogoValidadorTest` (5) | Unitaria del validador | — | `LogoValidador` | `mvn test` | — | — | Sin BD |
| `backend/src/test/java/com/incidesec/backend/organizaciones/LogoAlmacenTest.java` | `LogoAlmacenTest` (2) | Unitaria: rechaza directorio relativo (el vacío se permite) y rechaza directorios dentro del repositorio o bajo carpetas públicas | — | `LogoAlmacen`, `AlmacenPrivado` | `mvn test` | — | — | Sin BD |
| `backend/src/main/java/com/incidesec/backend/organizaciones/servicio/LogoSanitizador.java` | `LogoSanitizador` (utilidad estática) | Elimina metadatos y datos anexos: PNG y JPEG se recodifican con ImageIO; WebP se reconstruye con solo los trozos de imagen; animados rechazados | `sanear` | `LogoValidador.Imagen`, `ApiException`, ImageIO | `ConfiguracionOrganizacionService.subirLogo` | — | — | Privacidad (EXIF, GPS, polyglots); D73 |
| `backend/src/main/java/com/incidesec/backend/organizaciones/servicio/AlmacenPrivado.java` | `AlmacenPrivado` (utilidad estática) | Comprobación común de directorios privados al arrancar: fuera del repositorio git y sin carpetas públicas | `validarFueraDeRepositorioYPublico` | — | `LogoAlmacen.validarBase`, `EvidenciaAlmacen.validarBase` | — | Solo arranque | D71 |
| `backend/src/test/java/com/incidesec/backend/organizaciones/LogoSanitizadorTest.java` | `LogoSanitizadorTest` (7) | Unitaria: JPEG sin EXIF conserva la imagen; PNG sin datos tras IEND; WebP sin EXIF/XMP ni datos tras RIFF; cabeceras válidas pero corruptas rechazadas; WebP animado o sin imagen rechazado; dimensiones excesivas y WebP con VP8/VP8L incoherente con VP8X o truncado, rechazados (`7cc94c5`) | — | `LogoSanitizador` | `mvn test` | — | — | Sin BD |
| `backend/sql/organizacion/O01_permiso_organizacion_configurar_PROPUESTO.sql` | Script SQL | Inserta el permiso en el catálogo y, con descomentado manual, concede el permiso al ADMIN de una organización | — | — | Nadie (no ejecutado) | `permisos` W; `rol_permisos` W (opcional) | Transacción con salvaguarda `Incidesec_test` | Ver §6 y §13 (no ejecutar junto con O02) |
| `backend/sql/organizacion/O02_conceder_permisos_admin_laboratorio_PROPUESTO.sql` | Script SQL | Inserta 5 permisos en el catálogo (`RIESGOS_LEER`, `RIESGOS_EVALUAR`, `ORGANIZACION_CONFIGURAR`, `EVIDENCIAS_LEER`, `EVIDENCIAS_GESTIONAR`) y los concede al ADMIN de `lab-brian-a.example` y `lab-brian-b.example`; audita con `PERMISOS_CONCEDIDOS_SQL` | — | — | **Ejecutado el 2026-11-09** en `Incidesec_test` (autorización acotada; respaldo previo; aserciones; 10 relaciones y 2 eventos; verificado en solo lectura). El encabezado del SQL sigue diciendo «PREPARADO, NO EJECUTADO» (obsoleto) | `permisos` W; `rol_permisos` W; `eventos_auditoria` W | Transacción; salvaguarda `Incidesec_test`; `ON CONFLICT DO NOTHING` | Sustituye a O01 para el laboratorio (D78); ver §13 |

Archivos tocados fuera del módulo (commit `bb6a221`): `seguridad/Permisos.java` (permiso nuevo; el catálogo tenía 16 entradas en ese commit y hoy tiene 18, D75), `seguridad/config/SecurityConfig.java` (bean CORS renombrado y `DELETE`), `resources/application.properties` (directorio de logotipos y límites multipart).

---

## 6. Modelo de datos

- **Tabla:** `configuracion_organizacion` (definida en `docs/IncideSec_Esquema_Completo_34_Tablas.sql`, línea de `CREATE TABLE configuracion_organizacion`). No se crea ni altera tabla alguna: **sin migraciones de esquema**.
- **Columnas mapeadas:** `organizacion_id` (PK), `nombre_visible`, `color_primario` y `color_secundario` (`CHAR(7)`, con `@JdbcTypeCode(CHAR)`), `modo_interfaz`, `logo_ruta_privada`, `logo_mime`, `logo_sha256` (`CHAR(64)`), `idioma`, `zona_horaria`, `actualizada_por`.
- **Columnas NO mapeadas (a propósito):** `preferencias` (JSONB, usado por el MFA con `preferencias->>'mfa_correo'`) y `modelo_riesgo_predeterminado_id`. Hibernate no las lee ni las escribe, así que no las puede borrar ni modificar.
- **`updated_at`:** lo mantiene el trigger `trg_configuracion_organizacion_updated`; la entidad no lo mapea.
- **Claves foráneas compuestas (impuestas por PostgreSQL):** `(organizacion_id, actualizada_por)` → `usuarios(organizacion_id, id)` y `(organizacion_id, modelo_riesgo_predeterminado_id)` → `modelos_riesgo(organizacion_id, id)`. Esto impide que `actualizada_por` apunte a un usuario de otra organización.
- **Restricciones de BD:** `CHECK` de `#RRGGBB` en colores, `CHECK` de `modo_interfaz` en `CLARO`, `OSCURO`, `SISTEMA`, `CHECK` de `logo_sha256` en 64 hexadecimales.
- **Eliminación:** la fila sigue a la organización (`ON DELETE RESTRICT`). El módulo no elimina filas.
- **Logotipo:** las columnas `logo_*` se rellenan o se ponen a `NULL` juntas (`asignarLogo` y `quitarLogo`).
- **Permisos (tablas `permisos` y `rol_permisos`):** el permiso `ORGANIZACION_CONFIGURAR` debe existir en el catálogo y estar concedido a un rol. Ver §13 (SQL O02).
- **Estado del esquema en la base de laboratorio:** la tabla existe (según el esquema de 34 tablas). Estado tras O02 (2026-11-09): el permiso `ORGANIZACION_CONFIGURAR` existe en `Incidesec_test` y está concedido al ADMIN de `lab-brian-a.example` y `lab-brian-b.example` (ADMIN con 18 permisos, verificado en solo lectura). Otras organizaciones no lo tienen. El bootstrap actual concede el catálogo completo solo al ADMIN que crea (ver §13).

---

## 7. API

Prefijo: `/api/organizacion`. Todas exigen token Bearer. Ningún endpoint recibe `organizacionId`: la organización sale siempre de `UsuarioAutenticado`.

| Método y ruta | Permiso | Controlador → Servicio → Repositorio | Tablas | Respuestas (códigos) |
|---|---|---|---|---|
| `GET /api/organizacion/configuracion` | Autenticado (sin permiso) | `OrganizacionController.obtener` → `ConfiguracionOrganizacionService.obtener` → `ConfiguracionOrganizacionRepository.findById` (+ `OrganizacionRepository.findByIdAndDeletedAtIsNull` si el nombre está vacío) | `configuracion_organizacion` R, `organizaciones` R | 200 `ConfiguracionResponse` · 401 |
| `PUT /api/organizacion/configuracion` | `PERM_ORGANIZACION_CONFIGURAR` | `actualizar` → `actualizar` → `organizaciones.bloquear`, `saveAndFlush`, `AuditoriaService.registrarAtomico` | `configuracion_organizacion` R/W, `organizaciones` (bloqueo), `eventos_auditoria` W | 200 · 400 `VALIDACION_FALLIDA` · 401 · 403 `ACCESO_DENEGADO` |
| `GET /api/organizacion/logo` | Autenticado (sin permiso) | `logo` → `leerLogo` → `LogoAlmacen.leer` | `configuracion_organizacion` R; disco | 200 bytes (`Content-Type` de lista blanca) · 401 · 404 `NO_ENCONTRADO` (sin logo o archivo ausente) · 500 `LOGO_NO_DISPONIBLE` (integridad) o `ALMACENAMIENTO_FALLIDO` |
| `POST /api/organizacion/logo` (multipart, parte `archivo`) | `PERM_ORGANIZACION_CONFIGURAR` | `subirLogo` → `subirLogo` → `LogoValidador.analizar`, `LogoAlmacen.guardar`, `organizaciones.bloquear`, `saveAndFlush`, auditoría | `configuracion_organizacion` R/W, `organizaciones`, `eventos_auditoria` W; disco | 200 · 400 `ARCHIVO_INVALIDO` · 401 · 403 · 413 `ARCHIVO_DEMASIADO_GRANDE` · 415 `TIPO_NO_PERMITIDO` · 422 `DIMENSIONES_NO_PERMITIDAS` · 500 `ALMACENAMIENTO_FALLIDO` · 503 `ALMACENAMIENTO_NO_CONFIGURADO` |
| `DELETE /api/organizacion/logo` | `PERM_ORGANIZACION_CONFIGURAR` | `quitarLogo` → `quitarLogo` → `saveAndFlush`, auditoría | `configuracion_organizacion` W, `organizaciones`, `eventos_auditoria` W; disco (tras commit) | 200 · 401 · 403 |

**Cuerpo de `PUT /api/organizacion/configuracion`** (`ActualizarConfiguracionRequest`, sustitución completa):
- `nombreVisible`: opcional, máximo 160. Vacío = se muestra el nombre de la organización. No se admiten caracteres de control ni de formato invisible (incluidos separadores de línea).
- `colorPrimario`, `colorSecundario`: obligatorios, `^#[0-9a-fA-F]{6}$`.
- `modoInterfaz`: obligatorio, `CLARO`, `OSCURO` o `SISTEMA`.
- `idioma`: obligatorio, máximo 15, patrón `^[A-Za-z]{2,3}(-[A-Za-z0-9]{2,8})?$`. **No hay lista blanca de idiomas** (ver §14).
- `zonaHoraria`: obligatoria, máximo 80; debe estar en `ZoneId.getAvailableZoneIds()`.

**Respuesta `ConfiguracionResponse`:** `nombreVisible`, `colorPrimario`, `colorSecundario`, `modoInterfaz`, `idioma`, `zonaHoraria`, `tieneLogo`, `logoVersion` (SHA-256 del logotipo, usado como clave de caché), `personalizada` (`false` si no hay fila). Nunca incluye `organizacionId` ni `logo_ruta_privada`.

**Cabeceras de `GET /api/organizacion/logo`:** `Content-Type` fijo según la firma (`image/png`, `image/jpeg` o `image/webp`); `Content-Security-Policy: default-src 'none'; sandbox`; `Content-Disposition: inline; filename="logo"`; `ETag` con el SHA-256; `Cache-Control: private, no-cache`; `X-Content-Type-Options: nosniff` (lo añade Spring Security).

---

## 8. Flujos extremo a extremo

### 8.1 Primera lectura (sin fila)
1. `AppLayout` monta `useIdentidad`, que llama a `useConfiguracionOrg` → `organizacionApi.configuracion()` → `GET /api/organizacion/configuracion`.
2. `OrganizacionController.obtener` → `ConfiguracionOrganizacionService.obtener`: `repo.findById(org)` devuelve vacío → `respuesta(org, null)`: valores de plataforma, nombre de `OrganizacionRepository` y `personalizada=false`.
3. `useIdentidad` no aplica idioma ni tema de la organización (`personalizada=false`). No se aplican colores.

### 8.2 Guardar la configuración (PUT)
1. Usuario con `ORGANIZACION_CONFIGURAR` envía el formulario. `configuracionSchema` valida en cliente; el servidor decide.
2. `@PreAuthorize("hasAuthority('PERM_ORGANIZACION_CONFIGURAR')")` evalúa el permiso. Si falta, 403 `ACCESO_DENEGADO`.
3. `@Valid` valida `ActualizarConfiguracionRequest`. Si falla, 400 `VALIDACION_FALLIDA` con solo los nombres de campo.
4. `ConfiguracionOrganizacionService.actualizar` (`@Transactional`): normaliza el nombre; **bloquea** la fila de `organizaciones`; valida `zonaHoraria` contra `ZoneId`.
5. Carga o crea `ConfiguracionOrganizacion`; compara campo a campo y registra en `cambios` solo los que cambian.
6. Si hay cambios o es nueva: `actualizadaPor = usuarioId`, `saveAndFlush` y `AuditoriaService.registrarAtomico(... "CONFIGURACION_ORGANIZACION_ACTUALIZADA", "campos:...")`.
7. Devuelve la configuración. Si no hubo cambios, no escribe ni audita.
8. **Efecto en la interfaz:** tras guardar, la caché se actualiza, pero el idioma y el tema de la organización **no se aplican** hasta la próxima carga de la aplicación (comportamiento documentado en el auditor de frontend, hallazgo B10; ver D60).

```plantuml
@startuml
title PUT /api/organizacion/configuracion
actor "Admin con ORGANIZACION_CONFIGURAR" as ADM
participant "OrganizacionPage" as PAGE
participant "OrganizacionController" as CTRL
participant "ConfiguracionOrganizacionService" as SVC
participant "OrganizacionRepository" as ORG
participant "ConfiguracionOrganizacionRepository" as REPO
participant "AuditoriaService" as AUD
database "PostgreSQL" as DB
ADM -> PAGE: Guardar cambios
PAGE -> CTRL: PUT /api/organizacion/configuracion (Bearer)
CTRL -> CTRL: @PreAuthorize PERM_ORGANIZACION_CONFIGURAR
alt sin permiso
  CTRL --> PAGE: 403 ACCESO_DENEGADO
else permiso
  CTRL -> CTRL: @Valid ActualizarConfiguracionRequest
  alt datos invalidos
    CTRL --> PAGE: 400 VALIDACION_FALLIDA
  else valido
    CTRL -> SVC: actualizar(actor, req)
    SVC -> ORG: bloquear(org)
    ORG -> DB: SELECT ... FOR UPDATE (organizaciones)
    SVC -> SVC: zonaHoraria en ZoneId
    SVC -> REPO: findById(org)
    REPO -> DB: SELECT configuracion_organizacion
    SVC -> SVC: comparar campos, lista de cambios
    opt hay cambios o es nueva
      SVC -> REPO: saveAndFlush
      REPO -> DB: INSERT/UPDATE (updated_at por trigger)
      SVC -> AUD: registrarAtomico CONFIGURACION_ORGANIZACION_ACTUALIZADA
      AUD -> DB: INSERT eventos_auditoria
    end
    SVC --> CTRL: ConfiguracionResponse
    CTRL --> PAGE: 200
  end
end
@enduml
```

### 8.3 Subir logotipo (POST)
1. Permiso `ORGANIZACION_CONFIGURAR` (`@PreAuthorize`). Nota: Spring resuelve la parte `archivo` antes de evaluar el método, así que un usuario sin permiso que no adjunta archivo recibe 400, no 403 (comportamiento esperado de Spring, **POR VERIFICAR** con una prueba; ver §14).
2. `subirLogo` del controlador: si `archivo.getSize()` supera 512 KB, 413 `ARCHIVO_DEMASIADO_GRANDE`. Lee los bytes (`getBytes`). Por encima de 12 MB, el contenedor responde 413 antes (`GlobalExceptionHandler`).
3. `ConfiguracionOrganizacionService.subirLogo`: si `LogoAlmacen.configurado()` es falso, 503 `ALMACENAMIENTO_NO_CONFIGURADO`.
4. `LogoValidador.analizar(datos)`: firma PNG, JPEG o WebP; si no coincide, 415 `TIPO_NO_PERMITIDO`; lee ancho y alto de la cabecera; si supera 2048 px, 422 `DIMENSIONES_NO_PERMITIDAS`.
5. `LogoSanitizador.sanear(datos, original)` (D73): PNG y JPEG se decodifican y recodifican con ImageIO sin metadatos; WebP se reconstruye con solo los trozos de imagen y se rechazan los animados. Si el resultado supera 512 KB, 413. `LogoValidador.analizar` se repite sobre el archivo saneado.
6. `organizaciones.bloquear(org)`; carga la fila y guarda la ruta anterior.
7. `LogoAlmacen.guardar`: crea `{base}/{orgId}/`, escribe un temporal `.tmp-*.part`, lo mueve a `{orgId}/{uuid}.{ext}` (movimiento atómico si el sistema lo permite) y devuelve la ruta **relativa** generada por el servidor. El SHA-256 que se guarda es el del archivo saneado.
8. Registra en la sincronización de transacción: en commit borra el archivo anterior; en rollback borra el archivo nuevo.
9. `asignarLogo(ruta, mime, sha256)`, `saveAndFlush`, auditoría `LOGO_ORGANIZACION_ACTUALIZADO` con `tipo:{ext},bytes:{n}`.

```plantuml
@startuml
title POST /api/organizacion/logo (subida de logotipo)
actor "Admin" as ADM
participant "OrganizacionController" as CTRL
participant "ConfiguracionOrganizacionService" as SVC
participant "LogoValidador" as VAL
participant "LogoAlmacen" as ALM
participant "OrganizacionRepository" as ORG
participant "ConfiguracionOrganizacionRepository" as REPO
participant "AuditoriaService" as AUD
database "PostgreSQL" as DB
folder "Disco privado" as DISCO
ADM -> CTRL: POST /logo (multipart archivo)
CTRL -> CTRL: @PreAuthorize ORGANIZACION_CONFIGURAR
CTRL -> CTRL: tamano > 512 KB ?
CTRL -> SVC: subirLogo(actor, bytes)
SVC -> ALM: configurado()
SVC -> VAL: analizar(bytes)
SVC -> ORG: bloquear(org)
ORG -> DB: SELECT FOR UPDATE
SVC -> REPO: findById(org)
SVC -> ALM: guardar(org, bytes, ext)
ALM -> DISCO: temporal y move a {orgId}/{uuid}.ext
note over SVC: registerSynchronization:\ncommit -> borrar anterior\nrollback -> borrar nuevo
SVC -> REPO: saveAndFlush (logo_ruta_privada, mime, sha256)
REPO -> DB: UPDATE configuracion_organizacion
SVC -> AUD: registrarAtomico LOGO_ORGANIZACION_ACTUALIZADO
AUD -> DB: INSERT eventos_auditoria
SVC --> CTRL: ConfiguracionResponse (tieneLogo, logoVersion)
CTRL --> ADM: 200
@enduml
```

### 8.4 Leer logotipo (GET)
1. Cualquier usuario autenticado de la organización. `leerLogo` busca la fila; si no hay logotipo, 404.
2. `LogoAlmacen.leer` re-resuelve la ruta: debe cumplir el patrón `{uuid}/{uuid}.(png|jpg|webp)`, empezar por `{orgId}/` y quedar dentro de `{base}/{orgId}`. Si no, 500 `ALMACENAMIENTO_FALLIDO` (sin revelar la ruta). Si el archivo no existe, 404.
3. Verifica SHA-256 frente a `logo_sha256` y que el MIME esté en la lista blanca. Si no, registra `LOGO_INTEGRIDAD_FALLIDA` y responde 500 `LOGO_NO_DISPONIBLE`.
4. Responde los bytes con las cabeceras de §7. En el frontend, `useLogoOrg` convierte la respuesta en `blob:` local (un `<img src>` no puede enviar el Bearer) y revoca la URL al salir de la caché (`app/queryClient.ts`).

### 8.5 Retirar logotipo (DELETE)
1. Permiso `ORGANIZACION_CONFIGURAR`. Bloquea la organización. Si no hay logotipo, responde 200 sin cambios ni auditoría.
2. Guarda la ruta, llama a `quitarLogo()` (deja `logo_*` a `NULL`), `saveAndFlush`, y registra en commit el borrado del archivo.
3. Auditoría `LOGO_ORGANIZACION_RETIRADO`.

### 8.6 Carga de identidad en el frontend
1. `AppLayout` llama a `useIdentidad()` tras la autenticación.
2. `useConfiguracionOrg` consulta `GET /configuracion` (caché de 5 min, sin reintento propio; si falla, se usa la apariencia estándar).
3. Si `personalizada=true` y el usuario no tiene preferencia guardada (`incidesec.lang` / `incidesec.theme`), se aplican una vez por sesión el idioma y el tema de la organización (`aplicarPredeterminada`, sin persistir).
4. Colores: `colorAplicable(hex, tema)` comprueba contraste 4.5:1 frente a `bg`, `surface` y `surface-2` del tema actual y que haya texto legible encima. Solo entonces escribe `--brand`, `--brand-fg` y `--accent` en `document.documentElement`. Si no cumple, quedan los tokens de IncideSec.
5. Al salir de la sesión, `useIdentidad` revierte idioma y tema aplicados por defecto, salvo que la persona los haya elegido entretanto, y limpia las propiedades CSS.

```plantuml
@startuml
title Carga de identidad de la organizacion (frontend)
participant "AppLayout" as LAY
participant "useIdentidad" as IDE
participant "useConfiguracionOrg" as USE
participant "organizacionApi / http.ts" as API
participant "identidad.ts" as LIB
participant "ThemeProvider" as TH
participant "i18n" as I18N
participant "GET /api/organizacion/configuracion" as BE
LAY -> IDE: useIdentidad()
IDE -> USE: query configuracion
USE -> API: configuracion()
API -> BE: GET (Bearer)
BE --> API: ConfiguracionResponse
API --> IDE: cfg
alt personalizada = false
  IDE --> LAY: apariencia estandar
else personalizada = true
  IDE -> IDE: hayGuardado(incidesec.lang)?
  opt sin preferencia de idioma
    IDE -> I18N: changeLanguage(idiomaDeOrg)
  end
  IDE -> IDE: hayGuardado(incidesec.theme)?
  opt sin preferencia de tema
    IDE -> TH: aplicarPredeterminada(temaDeOrg) (no persiste)
  end
  IDE -> LIB: colorAplicable(colorPrimario, tema)
  LIB --> IDE: true/false (AA 4.5:1)
  IDE -> IDE: setProperty --brand, --brand-fg, --accent
  IDE --> LAY: nombre, logoVersion
end
@enduml
```

---

## 9. Seguridad

- **Autenticación:** token Bearer; `SecurityConfig` exige autenticación para `/api/**` (`anyRequest().authenticated()`).
- **Autorización:** `GET /configuracion` y `GET /logo` solo exigen sesión válida. Las escrituras exigen `PERM_ORGANIZACION_CONFIGURAR`.
- **Decisión de permiso único:** `ORGANIZACION_CONFIGURAR` controla tanto la configuración como el logotipo (D57). Leer la propia configuración no exige permiso (D58).
- **Aislamiento:** la organización sale de `UsuarioAutenticado.organizacionId()` (la sesión en BD). Ningún endpoint, DTO ni consulta recibe `organizacionId`. La tabla usa `organizacion_id` como clave primaria, y PostgreSQL impone las FK compuestas.
- **Validación de entradas:** colores por regex, zona horaria contra `ZoneId`, nombre sin caracteres de control ni de formato, idioma por patrón. El logotipo se valida por contenido (firma y cabecera), nunca por nombre ni por `Content-Type` del cliente.
- **Logotipo privado:** almacenamiento fuera del repositorio y de carpetas públicas. La aplicación exige ruta absoluta y, al arrancar, comprueba (`AlmacenPrivado`, D71) que no esté dentro del repositorio git ni bajo carpetas públicas; la protección del sistema operativo sigue siendo responsabilidad del despliegue. Saneado antes de guardar (D73). Nombre generado por el servidor (`{orgId}/{uuid}.{ext}`). Ruta relativa en la BD. Re-resolución y comprobación de prefijo en cada lectura y borrado (anti path traversal). Verificación de SHA-256 al leer.
- **Entrega segura del archivo:** `Content-Type` fijo de la lista blanca, `nosniff`, CSP `default-src 'none'; sandbox`, `Cache-Control: private, no-cache` y `ETag` con el hash.
- **Límite de tamaño:** 11 MB por archivo y 12 MB por petición multipart (`spring.servlet.multipart.max-file-size=11MB` y `max-request-size=12MB`); 512 KB para el logotipo validado y saneado. Por encima del contenedor, 413 `ARCHIVO_DEMASIADO_GRANDE` (`GlobalExceptionHandler`).
- **CORS:** lista blanca por propiedad `incidesec.cors.origins` (variable `INCIDESEC_CORS_ORIGINS`). Desde `bb6a221` el bean se llama `corsConfigurationSource` (Spring Security solo detecta ese nombre) y permite `DELETE`. Antes, la lista blanca no se aplicaba (ver D62).
- **Auditoría:** `CONFIGURACION_ORGANIZACION_ACTUALIZADA` (motivo `campos:...`), `LOGO_ORGANIZACION_ACTUALIZADO` (motivo `tipo:...,bytes:...`), `LOGO_ORGANIZACION_RETIRADO`. Todas atómicas con la operación. Ningún motivo incluye rutas, correos ni contenido del logotipo.
- **Secretos:** el módulo no maneja secretos. `INCIDESEC_LOGO_DIR` es una ruta, no un secreto.
- **Errores sin fuga:** las excepciones de disco no exponen la ruta; el registro de error solo guarda `org` y el tipo de excepción.

---

## 10. Configuración

| Propiedad / variable | Valor por defecto | Efecto si falta |
|---|---|---|
| `incidesec.organizacion.logo-directorio` = `${INCIDESEC_LOGO_DIR:}` (`application.properties`) | vacío | La subida responde **503 `ALMACENAMIENTO_NO_CONFIGURADO`**. La configuración de colores y nombre funciona igual. La lectura de un logotipo existente también falla con 503 |
| Ruta de `INCIDESEC_LOGO_DIR` | — | **Debe ser absoluta**: si es relativa, el arranque falla (`IllegalStateException` en `LogoAlmacen.validarBase`). Debe quedar **fuera del repositorio y de cualquier carpeta publicada**: desde 2026-11-09 la aplicación lo comprueba al arrancar (`AlmacenPrivado`, D71), con la limitación de que la comprobación del repositorio requiere un `.git` en el árbol de ejecución (POR VERIFICAR en cada despliegue) |
| `spring.servlet.multipart.max-file-size` y `max-request-size` | `11MB` y `12MB` | Peticiones mayores: 413 `ARCHIVO_DEMASIADO_GRANDE` (`GlobalExceptionHandler`) |
| `incidesec.cors.origins` (`INCIDESEC_CORS_ORIGINS`) | `http://localhost:5173` | Solo afecta a navegadores de otro origen. Con el proxy de Vite no aplica |

Ejemplo de preparación en PowerShell, solo para la sesión y sin guardar la ruta en el repositorio (ruta de ejemplo, debe elegirla quien despliega):

```powershell
$env:INCIDESEC_LOGO_DIR = 'C:\IncideSec\almacen-privado\logos'   # absoluta, fuera del repositorio
```

---

## 11. Pruebas

| Clase | Tipo | Qué verifica | N | Resultado y fecha | Informe |
|---|---|---|---|---|---|
| `LogoValidadorTest` | Unitaria | Aceptación de PNG, JPEG y WebP por contenido y lectura de dimensiones; rechazo de SVG, HTML y otros formatos aunque digan ser imagen; vacío, tamaño y dimensiones excesivas; cabeceras truncadas; la extensión y el `Content-Type` del cliente no influyen | 5 | Ejecutada 2026-11-09 (cifra del informe de organización) | `docs/pruebas/2026-11-09/INFORME_ORGANIZACION_Y_PULIDO_FRONTEND.md` §3.1 |
| `LogoSanitizadorTest` | Unitaria | Saneado: JPEG sin EXIF conserva imagen y dimensiones; PNG sin datos tras IEND; WebP sin EXIF/XMP ni datos tras RIFF; rechazo de cabeceras válidas pero corruptas; rechazo de WebP animado o sin imagen | 5 | Añadida en el hito de evidencias (2026-11-09). Ejecutada: 0 fallos en el informe | `docs/pruebas/2026-11-09/INFORME_EVIDENCIAS_Y_SANEADO_LOGOS.md` §3.1 y §4.3 |
| `LogoAlmacenTest` | Unitaria | Rechaza directorio relativo (vacío permitido); rechaza directorios dentro del repositorio o bajo carpetas públicas | 2 | Ídem | Ídem |
| `OrganizacionIT` | Integración (`integration`, `Incidesec_test`) | Sin token (401); sin fila (valores de plataforma); lectura sin permiso; PUT con permiso y auditoría con usuario; nombre vacío; conservación de `preferencias` (MFA); validaciones; aislamiento entre organizaciones; CORS con DELETE; fila con ruta sin hash; subida, reemplazo, lectura y retirada con auditoría y sin fuga de rutas; rechazo de SVG/HTML y archivos grandes; logo ajeno; ruta manipulada o archivo alterado | 15 (recuento estático; 14 en el informe de 2026-11-09) | Cifra comunicada; el informe de 2026-11-09 cita 14 | Ídem §4.1 |
| `organizacion.test.tsx` | Componente (Vitest, `fetch` simulado) | Pantalla, permisos de solo lectura, validación, traducción de errores 400/403/404, 401 que cierra sesión, reintento, cambio de idioma sin perder datos, errores de subida, contraste, identidad y `--brand` | 28 | Comunicado por el agente principal 2026-11-09 (`pnpm test` 118/118). Recuento del informe: 20 (antes de correcciones) | Ídem §4.2 |
| `admin.test.tsx` (barra lateral y diálogo móvil) | Componente | Relacionado con el hito de pulido (no es del módulo) | 28 | Ídem | Ídem §4.3 |

**Comandos (desde `backend/`, PowerShell):**
```powershell
mvn -B -ntp test                                  # unitarias (incluye LogoValidadorTest y LogoAlmacenTest)
mvn -B -ntp verify -Pintegracion                  # integración; exige INCIDESEC_TEST_DB_URL/USER/PASSWORD apuntando a Incidesec_test
```
**Frontend (desde `frontend/`):** `pnpm exec tsc -b`, `pnpm lint`, `pnpm test`, `pnpm build`.

**Resultados citados (2026-11-09):** backend `mvn test` 157 OK; `verify -Pintegracion` 139 OK (`OrganizacionIT` 14); frontend `tsc -b` y `lint` sin errores, `pnpm test` 118/118 en 7 archivos, `pnpm build` correcto (bundle JS ~637 kB, aviso de más de 500 kB). Cifras comunicadas por el agente principal y por `pruebas-incidesec`; el documentador no las reejecutó. **Hito posterior (evidencias y saneado, 2026-11-09, informe `docs/pruebas/2026-11-09/INFORME_EVIDENCIAS_Y_SANEADO_LOGOS.md`):** unitarias 171, integración 154 (`OrganizacionIT` 15), frontend 135 en 8 archivos; 0 fallos, 0 errores y 0 omitidas en las tres suites.

**Tras el commit `7cc94c5` (correcciones M5/M6 y multipart, 2026-11-09):** unitarias **173** (`LogoSanitizadorTest` pasa de 5 a 7), integración **154** (`OrganizacionIT` 15), frontend **135** sin cambios; 0 fallos. Comunicado por el agente principal; comandos `mvn -B -ntp test`, `mvn -B -ntp verify -Pintegracion` y `pnpm test`. El documentador no las reejecutó.

**Qué NO se probó:**
- Ningún HTTP real del módulo ni Postman.
- Concurrencia real con hilos (dos PUT simultáneos, dos subidas simultáneas): **no probada**.
- Eficacia del saneado frente a archivos hostiles (carga útil oculta, polyglots reales) más allá de los casos de `LogoSanitizadorTest`: no probada con un corpus de archivos maliciosos (POR VERIFICAR). Según el informe de 2026-11-09 (§5), tampoco hay prueba de JPEG en CMYK. La coherencia WebP VP8/VP8L con VP8X tiene prueba unitaria desde `7cc94c5`, pero no por la API.
- Permiso `ORGANIZACION_CONFIGURAR` concedido a un ADMIN real de `Incidesec_test` (A y B, O02 2026-11-09): verificado en solo lectura en la base; el flujo HTTP real con ese ADMIN no está probado (ni en Postman ni en navegador).
- Navegador real, accesibilidad automatizada, E2E, viewport.
- Comportamiento exacto de una subida mayor de 12 MB en el logotipo: no verificado por prueba (POR VERIFICAR).
- No existe prueba unitaria de `ConfiguracionOrganizacionService` (la cobertura es de integración).

---

## 12. Postman

Las peticiones del módulo están en la carpeta `Organizacion (configuracion y logotipo; ...)` de `backend/postman/IncideSec.postman_collection.json`, entre la `8d` y la `9` (la `9` debe quedar al final porque cierra la sesión). Son 11 peticiones:

| # | Petición | Token | Estado esperado |
|---|---|---|---|
| 1 | Obtener configuración | `{{accessToken}}` | 200; sin `organizacionId` ni `logo_ruta_privada` |
| 2 | Configuración sin token | ninguno | 401 |
| 3 | Actualizar configuración | `{{accessToken}}` (precondición de permiso) | 200; `colorPrimario` = `#1769E0` |
| 4 | Color no válido | `{{accessToken}}` | 400 |
| 5 | Actualizar sin permiso | `{{accessTokenSinPermisos}}` | 403 |
| 6 | Subir logotipo sin permiso | `{{accessTokenSinPermisos}}` + archivo PNG | 403 |
| 7 | Subir logotipo PNG | `{{accessToken}}` + archivo PNG | 200 (requiere `INCIDESEC_LOGO_DIR`) |
| 8 | Leer logotipo | `{{accessToken}}` | 200; `Content-Type` de la lista blanca |
| 9 | Logotipo sin token | ninguno | 401 |
| 10 | Retirar logotipo | `{{accessToken}}` | 200; `tieneLogo` = false |
| 11 | Leer logotipo tras retirarlo | `{{accessToken}}` | 404 |

**Precondiciones:** servidor con `INCIDESEC_LOGO_DIR` definido; el ADMIN del token debe tener `ORGANIZACION_CONFIGURAR` (O02 aprobado y ejecutado, o bootstrap autorizado); las peticiones 6 y 7 requieren adjuntar un PNG pequeño en la parte `archivo` (la colección no incluye archivos).

**Estado:** **no ejecutada** en Postman ni en Newman. Una colección importada antes no contiene estas peticiones: hay que reimportarla (Postman no se sincroniza solo). Ver `docs/pruebas/GUIA_POSTMAN_WINDOWS.md` §4.5.

---

## 13. Operación y laboratorio

**Preparar la base de laboratorio (`Incidesec_test`), solo con autorización:**
1. Verificar la base: `SELECT current_database();` debe devolver `Incidesec_test`.
2. Respaldo verificable (`pg_dump -Fc` y `pg_restore --list`), según `backend/sql/README.md`.
3. `backend/sql/organizacion/O02_conceder_permisos_admin_laboratorio_PROPUESTO.sql` (sustituye a O01, D78): **ejecutado el 2026-11-09** en A y B. Inserta 5 permisos en el catálogo (idempotente) y concede `ORGANIZACION_CONFIGURAR`, `RIESGOS_LEER`, `RIESGOS_EVALUAR`, `EVIDENCIAS_LEER` y `EVIDENCIAS_GESTIONAR` al ADMIN de `lab-brian-a.example` y `lab-brian-b.example`, sin tocar otras organizaciones.
4. Ejecutar solo con aprobación explícita. **No ejecutado** a la fecha de esta guía.

**Alternativa:** `.\scripts\iniciar-laboratorio.ps1 -Bootstrap` concede el catálogo completo (incluido `ORGANIZACION_CONFIGURAR`) al ADMIN que se crea en el bootstrap. Las organizaciones ya existentes no reciben el permiso nuevo. Requiere autorización explícita.

**Arranque:** `.\scripts\iniciar.cmd lab` (ver `docs/arquitectura/GUIA_ARRANQUE_LOCAL.md`), con `INCIDESEC_LOGO_DIR` definida en la misma sesión.

**Datos de laboratorio:** la pantalla y la API no crean datos por sí solas. Las pruebas de integración crean un directorio temporal de logotipos fuera del repositorio.

**Limpieza:** los archivos de logotipo quedan en `INCIDESEC_LOGO_DIR/{orgId}/`. Retirar el logotipo borra el archivo tras el commit; los archivos huérfanos (si falla el borrado) no se limpian automáticamente.

---

## 14. Limitaciones, riesgos y pendientes

**Del auditor de backend (no corregidas, aceptadas o pendientes):**
- El logotipo se **sanea** antes de guardarse (D73; sustituye la decisión pendiente de D59). Los hallazgos M5 y M6 del auditor de backend están cerrados en `7cc94c5`: las dimensiones se leen de la cabecera y se limitan a 2048×2048 antes de decodificar, y en WebP las dimensiones de VP8/VP8L se acotan y se comparan con el lienzo VP8X. Cobertura: pruebas unitarias de `LogoSanitizadorTest`; sin prueba por la API.
- El directorio de logotipos se valida al arrancar (absoluto, fuera del repositorio git y sin carpetas públicas; D71). Limitación: la comprobación del repositorio requiere un `.git` en el árbol de ejecución (POR VERIFICAR en cada despliegue).
- `idioma` sin lista blanca (patrón BCP-47 solamente).
- La autorización se evalúa después de parsear el cuerpo multipart (hasta 12 MB). Un usuario sin permiso que no envía `archivo` recibe 400 y no 403.
- Tamaños superiores a 512 KB: responde 413 `ARCHIVO_DEMASIADO_GRANDE` desde el controlador. Por encima de 12 MB lo responde el contenedor, y `GlobalExceptionHandler` lo mapea también a 413 `ARCHIVO_DEMASIADO_GRANDE` (cubierto por código, no por una prueba de logotipo).
- Concurrencia no probada con hilos.
- El permiso `ORGANIZACION_CONFIGURAR` solo está concedido al ADMIN de laboratorio A y B (O02, 2026-11-09). Otras organizaciones necesitan O02 o un procedimiento aprobado (ver §13).

**Del auditor de frontend (documentados):**
- B2: los botones con `hover:brightness-110` pueden bajar el contraste cerca del límite de 4.5:1.
- B13: el color de marca puede parecerse a los colores semánticos (riesgo, error, aviso, éxito).
- B9: zonas IANA y códigos de idioma sin traducir en la pantalla.
- B8: el logotipo desaparece brevemente al cambiar de versión (la caché se renueva).
- B7: el diálogo móvil queda modal si se pasa a escritorio.
- M6: dependencia del permiso documentada (el usuario sin permiso ve solo lectura).
- La trampa de foco y el resto del diálogo móvil se verifican solo en jsdom.

**Pendientes del módulo:**
- O02 ya ejecutado (2026-11-09). Pendiente: reimportar la colección Postman y ejecutar la carpeta `Organizacion`; probar en navegador (`docs/pruebas/GUIA_PRUEBA_MANUAL_NAVEGADOR.md` pasos 2 a 4 y R3).
- Definir la ubicación de `INCIDESEC_LOGO_DIR` en cada entorno.
- Pruebas de concurrencia, HTTP real y navegador.
- Lista blanca de idioma o de zonas, si se decide.
- Corpus de archivos maliciosos para el saneado (POR VERIFICAR). Los hallazgos M5 y M6 quedan cerrados en `7cc94c5`.

---

## 15. Defensa académica

1. **¿Por qué la organización no viaja en la petición?** Porque sería un dato que el cliente podría cambiar. El servidor la toma de la sesión en BD (`UsuarioAutenticado`), y ningún endpoint la recibe.
2. **¿Qué pasa si una organización no tiene configuración?** La lectura devuelve los valores de plataforma con `personalizada=false`. La primera escritura crea la fila.
3. **¿Cómo se evita que un color ilegible llegue a la pantalla?** El servidor exige `#RRGGBB`. El cliente solo aplica el color si cumple contraste 4.5:1 frente a los fondos del tema actual y admite texto encima; si no, usa los tokens de IncideSec.
4. **¿Por qué no se usan CSS personalizados?** No hay campo de CSS en la API. Solo se escriben tres propiedades (`--brand`, `--brand-fg`, `--accent`).
5. **¿Por qué el logotipo no se sirve desde una URL pública?** Porque el logotipo es privado de la organización. Se entrega con el Bearer, y el navegador lo recibe como `blob:` local.
6. **¿Cómo se validan los archivos?** Por firma y cabecera del contenido, con límite de tamaño y dimensiones. Nunca por nombre ni por `Content-Type` del cliente.
7. **¿Dónde se guarda el logotipo?** En disco, en un directorio privado configurado por entorno (`INCIDESEC_LOGO_DIR`), con nombre generado por el servidor. La BD guarda solo la ruta relativa, el tipo y el SHA-256.
8. **¿Qué pasa si falla la escritura en BD después de guardar el archivo?** Con rollback, el archivo nuevo se borra. Con commit, el anterior se borra.
9. **¿Qué garantiza la auditoría?** Que cada cambio tiene un evento en la misma transacción, con el usuario que lo hizo.
10. **¿Por qué no se modifican `preferencias` ni el modelo de riesgo predeterminado?** Porque `preferencias` guarda la bandera del MFA y el modelo de riesgo pertenece a otro módulo. Hibernate no las mapea.
11. **¿Por qué el idioma y el tema de la organización no se guardan en el navegador?** Porque serían preferencias de la organización copiadas al equipo de una persona. Se aplican como valor predeterminado de la sesión y se revierten al salir.
12. **¿Qué permiso se necesita para cambiar la identidad?** `ORGANIZACION_CONFIGURAR`, el mismo para configuración y logotipo.
13. **¿Qué significa VALIDADO aquí?** Nada todavía: hay pruebas automatizadas citadas, pero no HTTP real, Postman ni criterio académico confirmado.
14. **¿Por qué el permiso no aparece para los administradores existentes?** Porque el bootstrap solo concede el catálogo al crear el ADMIN. Para las organizaciones existentes hace falta el script O02 (autorizado), que concede los permisos del ADMIN de laboratorio.
15. **¿Por qué el contraste se calcula en el cliente si el servidor no lo valida?** El servidor valida el formato del color. El contraste depende del tema del cliente, así que se decide en la interfaz; la semántica de riesgo no se tematiza.

---

## 16. Checklist de cierre del módulo

- [x] Guía completa (esta plantilla) en `docs/arquitectura/`
- [x] Pruebas unitarias e integración ejecutadas con cifras citadas (2026-11-09; informe `docs/pruebas/2026-11-09/`)
- [ ] Colección Postman actualizada y **ejecutada** (actualizada: sí; ejecutada: no)
- [x] Sin secretos en archivos, logs ni capturas (verificado en la documentación del módulo)
- [x] Esquema respetado (sin tablas ni columnas nuevas; `preferencias` y `modelo_riesgo_predeterminado_id` no mapeados)
- [x] Permiso `ORGANIZACION_CONFIGURAR` concedido al ADMIN de A y B en la base de laboratorio (O02 ejecutado 2026-11-09; verificado en solo lectura)
- [ ] HTTP real del módulo y validación con criterio académico
- [x] `docs/estado/ESTADO_ACTUAL.md` actualizado
- [x] `docs/estado/DECISIONES_TECNICAS.md` actualizado (D57 a D66, D73; D54 y D59 superadas)
