# Propuesta (NO ejecutada): esquema privado `incidesec` y rol `incidesec_app`

Estado 2026-11-10: **DISEÑADA**. Hoy todo vive en `public` (laboratorio y SQL de referencia). Nada de esto se aplicó ni se creó.

## Por qué considerarlo para producción
Aislar los objetos de IncideSec de `public` (que históricamente concede `CREATE`/`USAGE` ampliamente), permitir privilegios mínimos por esquema y evitar choques de nombres con extensiones.

## Qué habría que cambiar (impacto)
| Área | Implicación |
|---|---|
| SQL de instalación | Reemplazar `SET LOCAL search_path TO public` por `CREATE SCHEMA incidesec` + `search_path = incidesec, public` y adaptar guardas y comprobaciones (`pg_class.relnamespace`). Las funciones/triggers (`fn_actualizar_updated_at`, etc.) pasan al nuevo esquema. |
| JDBC / HikariCP | `currentSchema=incidesec` en la URL o `spring.datasource.hikari.schema`. |
| Hibernate/JPA | `spring.jpa.properties.hibernate.default_schema=incidesec`; `ddl-auto=validate` seguiría validando. |
| SQL nativo y consultas JDBC | Hoy no usan prefijo; funcionarían con `search_path`. Las que usan `to_regclass('public....')` o `'public'::regnamespace` (guardas, `AgenteRepositorio.disponible()`, pruebas) deben parametrizarse. |
| Flyway | `spring.flyway.schemas=incidesec` y `default-schema`; la tabla de historial iría en ese esquema; migraciones sin calificar. Requiere re-baselinar. |
| Pruebas y guardas | `GuardiaBdPruebas`, catálogos de `extraer_catalogo_SOLO_LECTURA.sql` y ITs que consultan `public` se adaptan. |
| Datos existentes | `ALTER TABLE ... SET SCHEMA` para 41 tablas + funciones + secuencias (no hay secuencias: UUID); requiere ventana, respaldo y autorización; no es un cambio trivial en `Incidesec_test`. |

## Rol `incidesec_app` (plan, sin crear)
- `LOGIN`, sin `SUPERUSER`/`CREATEDB`/`CREATEROLE`; clave por variable de entorno, nunca en archivos versionados.
- `USAGE` sobre el esquema; `SELECT, INSERT, UPDATE` por tabla según módulo; **sin `DELETE`** salvo tablas donde la aplicación borra de verdad (sesiones, desafíos); `eventos_auditoria`: solo `SELECT, INSERT`; `agentes_wazuh`: sin `DELETE` (lo impide además el trigger).
- Sin `TRUNCATE`, `REFERENCES`, `TRIGGER`, `CREATE`. Base de partida: `backend/sql/propuestas/privilegios_minimos_aplicacion.sql` (revisar contra las 41 tablas antes de usarlo).
- El propietario de los objetos sería otro rol (`incidesec_owner`) que solo usa el procedimiento de migración.
- Orden recomendado: primero las pruebas de la aplicación con el rol en una restauración temporal, después `Incidesec_test`, después cualquier otra base.

## Decisión pendiente del estudiante
Adoptar o no el esquema privado; si se adopta, hacerlo con la instalación nueva (menor riesgo) y no migrando `Incidesec_test` en caliente.
