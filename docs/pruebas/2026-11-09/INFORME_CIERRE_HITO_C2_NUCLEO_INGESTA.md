# Informe de cierre del hito C2: núcleo de ingesta de señales

Fecha: 2026-11-09 · Módulo: `integraciones` · Commit previo: `a22be65` (C1) · Commit de C2: **pendiente; el hash se registrará al commitear**
Redactado por `documentador-incidesec`. Las cifras de pruebas son **comunicadas por el agente principal** a partir de sus ejecuciones reales; el documentador **no reejecutó ninguna prueba**. Lectura estática del código: 2026-11-09.

## 1. Resumen
C2 implementa el **núcleo** de la ingesta de señales técnicas a nivel de servicio: recibe un lote de eventos de una fuente ya identificada, normaliza cada evento, registra señales en estado `PENDIENTE`, descarta duplicados por identificador externo, aplica idempotencia de lote y deja auditoría. **No hay endpoint HTTP de ingesta ni autenticación del colector.** Ambos están **BLOQUEADOS** hasta aprobar la migración de credenciales (D-C2-01), cuyo SQL está preparado pero **no aplicado**.

## 2. Estado por componente

| Componente | Diseñado | Implementado | Probado (automatizado) | Validado |
|---|---|---|---|---|
| Núcleo de ingesta (`IngestaService`, `NormalizadorSenal`, `IngestaRepositorio`, `IngestaDtos`) | Sí | Sí, a nivel de servicio | Sí (`IngestaIT` 12, `NormalizadorSenalTest` 5, `FuenteServiceTest` 5, `ClavesSecretasTest` 2) | No |
| Endpoint HTTP de ingesta | Parcial (no hay contrato de ruta) | **No** (BLOQUEADO) | No | No |
| Autenticación del colector (credencial de máquina, D-C2-01) | Sí (`docs/md_desactualizados/arquitectura/PROPUESTA_CREDENCIALES_FUENTE.md`) | **No** | Solo DDL en base temporal (`PropuestaCredencialesFuenteIT` 3) | No |
| Tabla `credenciales_fuente` (V4) | Sí | **No aplicada** | Solo base temporal | No |
| Reglas de redacción y normalización | Sí | Sí | Sí (unitarias e IT) | No |
| Postman | — | Sin cambios (C2 no añade endpoints) | No ejecutada | No |
| Navegador / E2E | — | — | No | No |

**Regla de lectura:** PROBADO significa ejecución automatizada citada. VALIDADO requeriría además HTTP real del endpoint y criterio académico confirmado. Ninguna de las dos condiciones se cumple para la ingesta.

## 3. Archivos del hito

### 3.1 Código (`backend/src/main/java/com/incidesec/backend/integraciones/`)
- Nuevos: `servicio/IngestaService.java`, `servicio/NormalizadorSenal.java`, `servicio/ClavesSecretas.java`, `repositorio/IngestaRepositorio.java`, `web/dto/IngestaDtos.java`.
- Modificados: `repositorio/FuenteRepositorio.java` (método `compartir`, `FOR SHARE`), `servicio/FuenteValidador.java` (usa `ClavesSecretas` en lugar de su propia lista de subcadenas).

### 3.2 Pruebas (`backend/src/test/java/com/incidesec/backend/`)
- Nuevas unitarias: `integraciones/ClavesSecretasTest.java` (2), `integraciones/NormalizadorSenalTest.java` (5), `integraciones/FuenteServiceTest.java` (5).
- Nueva integración de servicio: `integraciones/IngestaIT.java` (12; base `Incidesec_test` mediante `IntegracionBase`).
- Nueva integración de propuesta: `PropuestaCredencialesFuenteIT.java` (3; base temporal, creada y eliminada por la prueba en el mismo servidor; no escribe en `Incidesec_test`).

### 3.3 SQL propuesto (NO aplicado; fuera de `db/migration`)
- `backend/sql/propuestas/V4__credenciales_fuente.sql` y `backend/sql/propuestas/V4__credenciales_fuente_ROLLBACK.sql`.

### 3.4 Documentación actualizada o creada
- Creado: `docs/md_desactualizados/arquitectura/PROPUESTA_CREDENCIALES_FUENTE.md`, `docs/pruebas/2026-11-09/INFORME_CIERRE_HITO_C2_NUCLEO_INGESTA.md` (este informe).
- Actualizados: `docs/arquitectura/GUIA_COMPLETA_MODULO_INTEGRACIONES.md` (§17 y secciones 1 a 16), `docs/estado/ESTADO_ACTUAL.md`, `docs/estado/DECISIONES_TECNICAS.md` (D-C2-01 a D-C2-04), `docs/estado/PLAN_TRABAJO_PENDIENTE.md` (§3), `docs/academico/MATRIZ_TRAZABILIDAD.md`.
- No modificados: `CLAUDE.md`, `docs/academico/REFERENCIA_ACADEMICA_INCIDESEC.md`, el documento Word, `backend/postman/`, `docs/pruebas/GUIA_POSTMAN_WINDOWS.md`.

## 4. Decisiones (resumen; detalle en `DECISIONES_TECNICAS.md`)
- **D-C2-01** Credenciales de máquina: opción C (tabla `credenciales_fuente`, huella SHA-256 de secreto aleatorio de 256 bits). **Dirección aprobada por el estudiante; pendiente de migración.**
- **D-C2-02** Frontera de confianza (`ContextoFuente`, nunca organización del payload), revalidación de la fuente con `FOR SHARE`, una transacción por lote, ingesta parcial, estados `COMPLETADA`, `PARCIAL` y `FALLIDA`, máximo 100 eventos, señal `PENDIENTE` (nunca incidente).
- **D-C2-03** Deduplicación por `ux_senales_externas` (`ON CONFLICT DO NOTHING`); evento sin identificador externo rechazado (`SIN_IDENTIFICADOR`); idempotencia de lote por `ux_ingestas_idempotencia`; un lote totalmente rechazado queda `FALLIDA` y consume su clave (diseño).
- **D-C2-04** Redacción de metadatos por nombre (`[REDACTADO]`), límites de 16384 bytes y profundidad 5, NUL rechazado, `hash_origen` informativo (no clave de deduplicación), auditoría `INGESTA_REGISTRADA` con actor NULL.

## 5. Pruebas

### 5.1 Ejecuciones comunicadas (2026-11-09)
| Ejecución | Resultado | Notas |
|---|---|---|
| `mvn -B -ntp test` (antes de las correcciones de auditoría) | 234 pruebas unitarias, 0 fallos | Cifra final tras las correcciones: **no comunicada** |
| `mvn -B -ntp verify -Pintegracion` contra `Incidesec_test` (tras las correcciones) | BUILD SUCCESS; **263** pruebas de integración, 0 fallos | Incluye las unitarias (la cifra por fase no se comunicó). 263 = 248 de C1 + 15 de C2 (`IngestaIT` 12 y `PropuestaCredencialesFuenteIT` 3) |
| `mvn -B -ntp verify -Pintegracion` (antes de las correcciones) | 261 pruebas de integración, 0 fallos | — |
| `backend\scripts\probar-arranque.ps1 -Puerto 18080` | ARRANQUE VERIFICADO (HTTP 401 en los endpoints sondeados) | Ejecutado **antes** de las correcciones. **NO repetido** después |

### 5.2 Por clase
| Clase | Tipo | Pruebas | Qué cubre |
|---|---|---|---|
| `NormalizadorSenalTest` | Unitaria | 5 | Recorte y huella; campos opcionales; códigos de rechazo fijos; saltos de línea en la descripción; redacción en cualquier nivel conservando el evento |
| `ClavesSecretasTest` | Unitaria | 2 | Nombres con apariencia de secreto (incluidos acrónimos y español) e identificadores legítimos |
| `FuenteServiceTest` | Unitaria | 5 | Activación incompleta sin cambios; activación completa con una sola auditoría; actualización de activa (409) y ajena (404); duplicado sin auditoría; validación sin llegar al repositorio |
| `IngestaIT` | Integración (servicio) | 12 | Registro con procedencia y auditoría; duplicados dentro y fuera del lote; mismo identificador en otra fuente u otra organización; ingesta parcial; redacción persistida; idempotencia con reintento; fuente inactiva o ajena con el mismo error; NUL en metadatos sin tumbar el lote; lote vacío o excesivo (400); desactivación concurrente; lotes concurrentes con el mismo evento; lotes concurrentes con la misma clave |
| `PropuestaCredencialesFuenteIT` | Integración (base temporal) | 3 | Restricciones de V4 (formato, unicidad, hexadecimal, coherencia de revocación); clave compuesta que impide vincular una fuente de otra organización; rollback que elimina solo la tabla |

Las cifras por clase de C2 se contaron estáticamente (`@Test`) y coinciden con las del cuadro. La cifra de ejecución por clase no se comunicó.

### 5.3 No ejecutado
- Endpoint HTTP de ingesta (no existe).
- Postman y Newman (sin cambios en la colección; la carpeta `8h` de C1 tampoco se ha ejecutado).
- Navegador y E2E (no hay interfaz de ingesta).
- Concurrencia entre procesos reales (solo hilos en `IngestaIT`).
- Rearranque del JAR tras las correcciones (`probar-arranque.ps1`).
- Aplicación de V4 a `Incidesec_test` y cualquier escritura en `incidesec_dev`.

## 6. Auditoría estática (`auditor-incidesec`, 2026-11-09)

### 6.1 Corregidos antes del cierre
- **ALTA:** `ClavesSecretas` aceptaba acrónimos en camelCase y términos en español mal detectados. Corregido con la comparación por palabras.
- **ALTA:** un NUL en metadatos hacía fallar todo el lote. Ahora el evento se rechaza con `METADATOS_INVALIDOS` y hay prueba en `IngestaIT`.
- **MEDIA:** carrera entre ingesta y desactivación. Corregida con `FOR SHARE` sobre la fuente.
- **V4:** la restricción exige `revocada_por` al revocar.
- Aserciones de concurrencia reforzadas en `IngestaIT`.

### 6.2 Pendientes registrados (guía §14.10 y §14.11)
(a) límite del cuerpo JSON antes de parsear (requisito del futuro controlador; 100 eventos de 16 KB son unos 1,6 MB); (b) `ContextoFuente` es un `record` público; la frontera es por convención; (c) V4: `expira_at` no cambia el estado, la consulta de autenticación debe filtrar vigencia, fuente activa y `deleted_at IS NULL` y probarse; no hay `reemplazada_por` ni límite de activas; (d) redacción solo por nombre; (e) `ux_senales_externas` no filtra `deleted_at` y `senales.fuente_tipo`/`fuente_clave` no tienen clave foránea; (f) SSRF de `endpointPublico` para C4; (g) la descripción no comprueba los caracteres C1 (0x80 a 0x9F), menor; (h) el rollback de V4 hace `DROP TABLE` sin guarda; usar solo con respaldo; (i) C1: auditoría antes y después y límite de cuerpo en `/api/integraciones/**`.

## 7. Operación: efecto esperado del bootstrap `FUENTES_*` (SOLO documentación; NO ejecutado)

**No se ha ejecutado el bootstrap en ninguna base.** Requiere autorización expresa del usuario y respaldo previo (`docs/pruebas/PROCEDIMIENTO_RESPALDO_Y_PERMISOS_LABORATORIO.md`).

### 7.1 Qué hace `BootstrapService.ejecutar` (verificado en el código)
1. Valida el correo y la contraseña del administrador (`PoliticaPassword.validar`) aunque el usuario ya exista.
2. Localiza la organización por UUID, por dominio o la crea; si está inactiva, aborta.
3. **Catálogo de permisos:** inserta en `permisos` solo los códigos de `Permisos.CATALOGO` que falten.
4. **Rol ADMIN:** lo busca por código y lo crea si no existe. Asigna **todos** los permisos de la tabla `permisos` al rol mediante `RolRepository.asignarPermiso` (`INSERT ... ON CONFLICT DO NOTHING`, idempotente).
5. **Usuario administrador:** si ya existe no se modifica; solo se asegura su rol si no hay otro administrador activo. Si no existe, lo crea y registra `ADMIN_CREADO`.
6. Los eventos de auditoría `BOOTSTRAP` solo se escriben al crear la organización, el rol o el administrador.

### 7.2 Cómo se invoca
- `.\scripts\iniciar.cmd lab -Bootstrap` (o `iniciar-laboratorio.ps1 -Bootstrap`). Con `-Bootstrap`, el script ejecuta el bootstrap primero para `lab-brian-b.example` y después para `lab-brian-a.example`, cada uno con su variable de entorno de sesión, y detiene el servidor entre ambos. Sin `-Bootstrap` no hay ejecución.
- El arranque verifica por JDBC que la base efectiva sea exactamente `Incidesec_test`, y `BootstrapRunner` exige la misma constante.

### 7.3 Efecto esperado sobre las organizaciones de laboratorio A y B
- **`permisos`:** se agregan solo los códigos del catálogo que falten. Según lo comunicado, son **2** (`FUENTES_LEER` y `FUENTES_GESTIONAR`). POR VERIFICAR con una consulta de solo lectura antes de ejecutar.
- **`rol_permisos`:** para el rol ADMIN de A y de B se agregan **2 filas por ADMIN** (4 en total). El ADMIN de cada organización pasa de 20 a 22 permisos (cifra de ESTADO tras O03; POR VERIFICAR).
- **Usuarios:** no se crean ni modifican los administradores ya existentes (salvo que no quede ningún administrador activo, caso que no se espera). No se borra ningún dato.
- **Auditoría:** no se espera ningún evento nuevo si las organizaciones, los roles y los administradores ya existen (los `BOOTSTRAP` solo se escriben al crear).
- **Sin efecto en `incidesec_dev`**: el bootstrap no se dirige a esa base.
- **Efecto sobre la interfaz:** las sesiones abiertas pueden necesitar relectura de permisos (`/api/auth/me`) para ver `FUENTES_*`.
- **Requisito:** el administrador de laboratorio debe tener contraseñas válidas en las variables de entorno de la sesión (se valida aunque el usuario exista).

### 7.4 Respaldo y autorización
- Respaldo verificable de `Incidesec_test` previo (`pg_dump -Fc` y `pg_restore --list`), fuera del repositorio, según el procedimiento.
- Consulta de solo lectura previa de `permisos` y de `rol_permisos` para los ADMIN de A y B.
- **Autorización expresa del usuario.** Sin ella, las peticiones a `/api/integraciones/fuentes` dan 403 para los ADMIN actuales.

## 8. Discrepancias código ↔ documentos (encontradas y registradas)
1. **Regla de claves de configuración (C1 y C2):** D118 y la guía de C1 describían una lista de subcadenas (`clave`, `llave`, `sesion`, entre otras). `ClavesSecretas` la sustituye por una comparación por palabras, que **ya no rechaza** `clave` ni `sesion` sueltas. `FuenteValidadorTest` no cubre esas claves. Registrado como POR VERIFICAR (guía §14.11; D-C2-04). D118 no se reescribe; la decisión de aceptar o revertir queda al estudiante.
2. **Estado de C1:** `ESTADO_ACTUAL`, `MATRIZ` y la guía de C1 decían «sin commit». `git log` muestra `a22be65`. Corregido en la documentación.
3. **Guía de C1:** decía que no existían pruebas unitarias de `FuenteService`. Existen `FuenteServiceTest` (5) desde C2. Corregido.
4. **Guía de C1:** la cabecera citaba `36c9a1b` como referencia. Corregida a `a22be65`.
5. **PLAN §3:** no definía el alcance de C2. Se añadieron las filas de C2; el alcance de C3 y C5 **no figura en la documentación** (POR VERIFICAR).
6. **`PropuestaCredencialesFuenteIT`:** crea una base temporal en el mismo servidor con `CREATE DATABASE`, lo que exige permiso `CREATEDB`. Antes no estaba documentado; POR VERIFICAR en otros entornos.

## 9. Partes técnicas que el agente principal debe verificar
- Que `ClavesSecretas` cumpla la decisión sobre `clave` y `sesion` (ver §8.1); la prueba no lo cubre.
- Que la cifra de unitarias tras las correcciones se obtenga con `mvn -B -ntp test` (no comunicada).
- Que `RolRepository.asignarPermiso` sea idempotente sobre `rol_permisos` real (ON CONFLICT DO NOTHING lo indica en el código).
- Que el contenido de `ContextoFuente` no pueda construirse desde un controlador antes de la capa de credenciales (hoy el `record` es público).
- Las cifras del bootstrap (2 permisos nuevos, 2 filas por ADMIN, 20 a 22 permisos) con una consulta de solo lectura antes de cualquier ejecución.

## 10. Comandos de referencia (desde `backend\`, PowerShell; variables `INCIDESEC_TEST_DB_*` en la sesión)
```powershell
mvn -B -ntp test
mvn -B -ntp verify -Pintegracion
.\scripts\probar-arranque.ps1 -Puerto 18080
```
Base usada: `Incidesec_test`. Nunca `incidesec_dev`. **No reejecutar** solo para documentar.

## 11. Pendientes para cerrar C2 y el siguiente paso
1. Verificar los Markdown (hecho en este hito) y registrar el hash del commit de C2 tras confirmar `git status` y `git diff --check`.
2. **`probar-arranque.ps1` repetido tras las correcciones: ARRANQUE VERIFICADO (código 0, 401 en los endpoints sondeados). Cerrado.** Texto original del pendiente: `CLAUDE.md` exige la prueba de ARRANQUE REAL en el cierre de un hito que afecte al backend; C2 lo afecta. Hasta ejecutarla, el cierre del hito queda incompleto en este punto (la prueba de 2026-11-09 es previa a las correcciones). Si no se puede ejecutar, se informa como NO EJECUTADA.
3. Decidir sobre V4: aprobación expresa, respaldo y aplicación a `Incidesec_test` (o descartar la opción C).
4. Implementar la capa de credenciales y el endpoint de ingesta máquina a máquina, con pruebas HTTP y actualización de Postman (reimportar la colección).
5. Decidir la regla de `ClavesSecretas` frente a D118.
6. Autorizar o no el bootstrap `FUENTES_*` (ver §7).

## 12. Qué NO significa este informe
- No significa que la ingesta esté disponible para ningún origen externo: no hay ruta HTTP ni autenticación del colector.
- No significa que la migración V4 esté aprobada o aplicada.
- No significa que C3 a C5 estén diseñados; su alcance no figura en la documentación.
