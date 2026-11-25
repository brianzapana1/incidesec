# 02_ORGANIZACIONES — Hallazgos de arquitectura y seguridad

> **Sin corregir:** esta tarea no modifica código. Cada hallazgo se verificó contra el código de `main` en `24fb61d` el 2026-11-24.
>
> Escala de severidad, la misma que `../../ARQUITECTURA/01_AUDITORIA_Y_PLAN_DE_MEJORA.md`:
> - **Alta:** riesgo de seguridad o de pérdida de datos explotable;
> - **Media:** riesgo real acotado, o deuda que bloquea la evolución;
> - **Baja:** mejora o coherencia.
>
> **Verificación:** CONFIRMADO (visto en el código) o PLAUSIBLE (deducido sin ejecución).

**No se encontró ningún hallazgo de severidad Alta.** Los controles de aislamiento (la clave primaria es la organización de la sesión), de autorización (`@PreAuthorize`) y de contenido (firma, saneamiento, huella, CSP y `nosniff`) están presentes y cubiertos por pruebas.

| Id | Severidad | Verificación | Hallazgo |
|---|---|---|---|
| H-ORG-01 | Media (arquitectura) | CONFIRMADO | El ciclo `seguridad ↔ organizaciones` (H-02) **sigue vigente** |
| H-ORG-02 | Baja (arquitectura) | CONFIRMADO | `AlmacenPrivado` es una utilidad compartida que vive en `organizaciones` y la usa `evidencias` |
| H-ORG-03 | Media (arquitectura) | CONFIRMADO | La tabla `configuracion_organizacion` tiene dos escritores: `organizaciones` (JPA) e `integraciones` (SQL directo) |
| H-ORG-04 | Baja (funcional) | CONFIRMADO | La fila creada por `integraciones` hace que `personalizada=true` sin personalización visual |
| H-ORG-05 | Baja (documentación en código) | CONFIRMADO | El Javadoc de `LogoValidador` dice «No re-codifica: el archivo se guarda tal cual», ya falso; el comentario de `organizacionApi.logo` menciona un «Bearer» que ya no existe |
| H-ORG-06 | Baja (validación) | CONFIRMADO | `idioma` acepta cualquier etiqueta con forma BCP 47 (`xx-YY`), sin lista blanca |
| H-ORG-07 | Baja (mantenibilidad) | CONFIRMADO | Valores por defecto duplicados en tres lugares |
| H-ORG-08 | Baja (código) | CONFIRMADO | Validación redundante de la zona horaria |
| H-ORG-09 | Baja (concurrencia) | PLAUSIBLE | `leerLogo` puede dar un `404` transitorio durante un reemplazo concurrente |
| H-ORG-10 | Baja (disponibilidad) | PLAUSIBLE | Sin límite de frecuencia en la subida del logotipo |
| H-ORG-11 | Información (nombre del módulo) | CONFIRMADO | El paquete `organizaciones` no administra organizaciones |

## H-ORG-01. El ciclo `seguridad ↔ organizaciones` sigue vigente

- **Evidencia:**
  - `seguridad/servicio/PoliticaAutenticacionService.java` importa `organizaciones.repositorio.ConfiguracionOrganizacionRepository` (línea 18), lo inyecta (49 y 61) y lo usa en `zonaDe` (236);
  - `organizaciones` importa de `seguridad` `OrganizacionRepository`, `AuditoriaService`, `UsuarioAutenticado` y `ApiException` (`02_MAPA_DE_DEPENDENCIAS.md` §2).
- **Contraste documental:** `docs_maestra/00_MAPA_GENERAL.md` habla de los «tres ciclos … (corregido el 2026-11-19)». La frase es ambigua: el código de hoy **conserva** el ciclo. Ya estaba registrado como H-02 («Compromiso», P3) en `../../ARQUITECTURA/01_AUDITORIA_Y_PLAN_DE_MEJORA.md`.
- **Impacto:**
  - no rompe la compilación ni el arranque: no es un ciclo de *beans*;
  - impide extraer o probar cada módulo por separado;
  - una dependencia de **repositorio** de otro módulo salta la capa de servicio.
- **Alternativas:**
  1. Una interfaz `ZonaHorariaOrganizacion` en `seguridad`, implementada en `organizaciones` (inversión de dependencias). Es la propuesta de H-02.
  2. Leer `zona_horaria` con SQL propio desde `seguridad`. Cambia un ciclo por un acceso a una tabla ajena.
  3. Mover `zona_horaria` a `politicas_autenticacion`. Es un cambio de esquema, y no se justifica.
- **Recomendación:** la alternativa 1, cuando se autorice tocar código. Es un cambio pequeño: una interfaz, una implementación y el constructor de `PoliticaAutenticacionService`.

## H-ORG-02. `AlmacenPrivado` vive en `organizaciones` y lo usa `evidencias`

- **Evidencia:** `evidencias/servicio/EvidenciaAlmacen.java`, línea 18, importa `organizaciones.servicio.AlmacenPrivado`.
- **Impacto:** `evidencias` depende de `organizaciones` por una utilidad genérica. No crea un ciclo, pero acopla dos módulos sin relación de dominio.
- **Alternativa:** moverla a un paquete común de infraestructura. Requiere decidir el nombre, porque la arquitectura actual no tiene un paquete `comun`.
- **Recomendación:** mantenerla y registrarla. Moverla solo si se crea un paquete común por otra razón.

## H-ORG-03. Dos escritores en `configuracion_organizacion`

> **Reverificado desde Integraciones el 2026-11-24:** vigente (`OrdenCorreoRepositorio.fijarPolitica`, líneas 129–136). Ver `../07_INTEGRACIONES/04_HALLAZGOS.md` H-INT-11.

- **Evidencia:**
  - `integraciones/repositorio/OrdenCorreoRepositorio.java`, líneas 128–135: `INSERT INTO configuracion_organizacion (…) ON CONFLICT (organizacion_id) DO UPDATE SET liberacion_correo, liberacion_directa_max_puntuacion, actualizada_por`;
  - la entidad JPA no mapea esas columnas.
- **Impacto:**
  - la tabla «del módulo de organizaciones» tiene una parte que administra otro módulo, sin pasar por su servicio ni por su bloqueo;
  - hoy es **seguro**: los dos escriben columnas disjuntas, salvo `actualizada_por`, y Hibernate no sobrescribe las columnas que no mapea;
  - pero el contrato de la tabla queda repartido.
- **Alternativas:**
  1. Que `integraciones` llame a un método de servicio de `organizaciones`.
  2. Mover la política de liberación a una tabla propia de `integraciones` (cambio de esquema).
  3. Documentarlo y mantenerlo.
- **Recomendación:** la 3 por ahora: la línea base del Esquema Académico 1.0 solo admite cambios de esquema justificados, y las columnas llegaron con V9 (D-DB-57). Añadir la mención en el Javadoc de la entidad cuando se toque el código.

## H-ORG-04. `personalizada=true` sin personalización visual

- **Evidencia:** `fijarPolitica` crea la fila con los valores por defecto, y `respuesta` devuelve `personalizada=true` para cualquier fila existente (línea 169).
- **Impacto:** `useIdentidad` aplica entonces el idioma (`es-BO` → `es`) y el tema (`CLARO`) «de la organización» a quien no eligió los suyos. Como son los valores por defecto, el efecto visible se reduce a forzar el tema claro en vez de «sistema». No es un riesgo de seguridad.
- **Recomendación:** decidir si `personalizada` debe significar «existe una fila» o «la organización eligió su identidad visual». Si es lo segundo, hace falta una marca explícita.

## H-ORG-05. Comentarios desactualizados

- **Evidencia:**
  - `LogoValidador.java`, líneas 10–11: «No re-codifica: el archivo se guarda tal cual, por eso solo se entrega con Content-Type fijo y nosniff». Desde `LogoSanitizador` (línea 109 del servicio), lo guardado es el archivo **saneado**.
  - `frontend/src/features/organizacion/api/organizacionApi.ts`, línea 10: «Bytes del logotipo con el Bearer». La sesión viaja en una cookie HttpOnly; no hay *Bearer*.
- **Impacto:** confunde al lector y al panel. No afecta al comportamiento.
- **Recomendación:** corregir los dos comentarios en el próximo cambio de código autorizado.

## H-ORG-06. `idioma` sin lista blanca

- **Evidencia:** `@Pattern("^[A-Za-z]{2,3}(-[A-Za-z0-9]{2,8})?$")` en `ActualizarConfiguracionRequest`. El frontend ofrece solo `IDIOMAS_ORG`, pero la API acepta `xx-YY`.
- **Impacto:** `idiomaDeOrg` del frontend lleva lo desconocido a un idioma soportado, y las notificaciones usan `coalesce(idioma, 'es')`. No se observó ningún fallo, solo un dato sin significado.
- **Recomendación:** validar contra los idiomas soportados (`es` y `en` con su región), si se quiere un dato estricto.

## H-ORG-07. Valores por defecto duplicados

- **Evidencia:** `#1769E0`, `#0FB5CE`, `CLARO`, `es-BO` y `America/La_Paz` aparecen en:
  - los inicializadores de la entidad;
  - los literales de `ConfiguracionOrganizacionService.respuesta` (líneas 163–164);
  - el `DEFAULT` del DDL;
  - y `ZONA_POR_DEFECTO` en `PoliticaAutenticacionService`.
- **Recomendación:** constantes únicas en la entidad, como ya existen para los colores (`COLOR_*_BASE`).

## H-ORG-08. Validación redundante de la zona

- **Evidencia:** en `actualizar`, líneas 68–75, `ZoneId.of(zona)` se ejecuta después de comprobar `ZoneId.getAvailableZoneIds().contains(zona)`. Su `catch (DateTimeException)` no se puede alcanzar.
- **Recomendación:** eliminar el bloque. Es trivial.

## H-ORG-09. `404` transitorio en una lectura concurrente

- **Evidencia:** `leerLogo` no toma ningún bloqueo. `subirLogo` borra el archivo anterior en `afterCompletion(COMMITTED)`. Un `GET` que leyó la fila **antes** del `commit` y el archivo **después** del borrado obtiene `null` y responde `404`.
- **Impacto:** un logotipo ausente durante un instante. El frontend lo vuelve a pedir cuando cambia `logoVersion`.
- **Recomendación:** aceptar el riesgo; está documentado.

## H-ORG-10. Sin límite de frecuencia en la subida

- **Evidencia:** no hay ningún limitador en `subirLogo`. Cada subida decodifica hasta 2048 × 2048 píxeles con ImageIO, unos 16 MiB por imagen RGBA en memoria.
- **Impacto:** un usuario **autorizado** (`ORGANIZACION_CONFIGURAR`) podría cargar la CPU y la memoria con muchas subidas concurrentes. No lo puede hacer un usuario sin el permiso.
- **Recomendación:** un limitador por organización, como el que ya existe para el inicio de sesión, si se expone a Internet.

## H-ORG-11. El nombre del módulo no describe su responsabilidad

- **Evidencia:** la entidad `Organizacion`, su repositorio, el alta, los dominios, los usuarios y los roles están en `seguridad` y en `plataforma`. `organizaciones` solo tiene la configuración de identidad.
- **Impacto:** quien busque «cómo se crea una organización» en `organizaciones` no lo encontrará. Este bloque lo aclara en `00_MAPA_DEL_MODULO.md` §1.
- **Recomendación:** mantener el nombre (cambiarlo es un cambio de arquitectura) y conservar la tabla de §1.
