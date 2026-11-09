# Informe de cierre del Hito A: políticas de autenticación y cambio de contraseña

Fecha: 2026-11-09 · Repositorio: `InsideSec` (rama `main`, sin push) · Commits locales del hito: `13990af`, `a0487d0`, `5a1606e`, `8fb0315` · Cambios sin commit: ver §9.

Este informe lo redacta `documentador-incidesec` a partir de los datos que entregó el agente principal y de la lectura del repositorio. **El documentador no reejecutó ninguna prueba, no se conectó a PostgreSQL, no recalculó hashes y no ejecutó Postman.** Las cifras de §4 son las comunicadas por `pruebas-incidesec`. Leyenda: DISEÑADO · IMPLEMENTADO · PROBADO (ejecución automatizada citada) · VALIDADO (además, criterio académico y ejecución real de HTTP o navegador). Este hito queda **PROBADO automáticamente; NO VALIDADO**.

---

## 1. Alcance del hito

| Parte | Estado | Dónde |
|---|---|---|
| Migración V36 (2 columnas en `usuarios`, 5 tablas nuevas) | Aplicada solo en `Incidesec_test` (2026-11-09) | `backend/sql/V36__autenticacion_politicas_mfa.sql` |
| Política de autenticación por organización (`GET`/`PUT /api/seguridad/politica`) | IMPLEMENTADO y PROBADO automáticamente | `seguridad/servicio/PoliticaAutenticacionService`, `PoliticaPassword`, `PoliticaVencimiento`; `seguridad/web/SeguridadController` |
| Cambio voluntario y obligatorio (`POST /api/auth/password`, `CAMBIO_PASSWORD_PENDIENTE`) | IMPLEMENTADO y PROBADO automáticamente | `seguridad/servicio/CambioPasswordService`; `seguridad/web/AuthController` |
| Permisos `SEGURIDAD_LEER` y `SEGURIDAD_CONFIGURAR` | En el catálogo del código y en la tabla `permisos` de `Incidesec_test`. **Ningún ADMIN de laboratorio los tiene** (A1) | `seguridad/Permisos.java`; `backend/sql/organizacion/O03_…PROPUESTO.sql` (no ejecutado) |
| Interfaz `/seguridad` y `/cuenta/seguridad`, pantalla de cambio obligatorio | IMPLEMENTADO y PROBADO con `fetch` simulado; commit `8fb0315` | `frontend/src/features/seguridad/*`, `features/cuenta/*` |
| Colección Postman, carpeta `8e` (20 peticiones) | IMPLEMENTADA, **no ejecutada**; pendiente de verificación por ejecución (§7) | `backend/postman/IncideSec.postman_collection.json` |
| Procedimiento de SQL controlado (`aplicar-sql.ps1`) | Corregido en `a0487d0`; usado para V36 | `backend/scripts/aplicar-sql.ps1` |

**No incluido:** MFA TOTP y por correo operativos (DISEÑADO; apagado: `totp-disponible` y `correo-disponible` = `false`), sesiones por cookie (DISEÑADO; las sesiones siguen con JWT Bearer y tabla `sesiones`), forzar el cambio de contraseña a otro usuario desde la API (M4).

---

## 2. Estado de la migración V36

### 2.1 Archivo y trazabilidad

- El archivo original se perdió por un error de `aplicar-sql.ps1` (borrado tras `-Aplicar`) **antes de commitearse**. Se corrigió en `a0487d0` y el archivo se restauró.
- Se recuperó el texto original de la transcripción de la sesión (escritura de las 18:14:37Z, sin ediciones posteriores). La **única diferencia** con el archivo actual es una línea de comentario `-- ESTADO: APLICADA...`.
- Hashes SHA-256 (comunicados por el agente principal; no recalculados por el documentador):

| Objeto | SHA-256 |
|---|---|
| Archivo actual `backend/sql/V36__autenticacion_politicas_mfa.sql` | `A7D5B0F6D2A600ADB047CFEE1F3317504260226AA294C638A5C24814189D61CD` |
| Texto original recuperado de la transcripción | `4AF9216BA3DD8AF1B6E5578A41441F4823B3E257A5B16A92BFD53077DB1C21C1` |

### 2.2 Limitación de la reconstrucción

**No puede demostrarse que el archivo sea idéntico byte a byte a lo que ejecutó `psql`.** No existe copia del archivo ejecutado, y el respaldo es anterior a la migración (no contiene el SQL). Lo que sí está comprobado es la **concordancia semántica** entre el SQL y el catálogo real (§2.3). Esa concordancia se obtuvo con un volcado de catálogo de solo lectura (`catalogo-v36.out`, generado por `catalogo-v36.ps1` en el directorio de trabajo de la sesión del agente principal; fuera de Git).

### 2.3 Comparación semántica: SQL de V36 frente al catálogo de `Incidesec_test`

| Elemento | Esperado según el SQL | Catálogo (comunicado) | Resultado |
|---|---|---|---|
| Tablas nuevas | 5: `politicas_autenticacion`, `historial_contrasenas`, `factores_mfa`, `desafios_verificacion`, `codigos_recuperacion_mfa` | 5 | Coincide |
| Columnas nuevas en `usuarios` | `password_cambiada_at TIMESTAMPTZ NULL`; `cambio_password_obligatorio BOOLEAN NOT NULL DEFAULT false` | Las dos, con tipo y nulabilidad | Coincide |
| Columnas en las tablas nuevas | 18 + 5 + 12 + 14 + 8 = 57 | 59 columnas en total con las 2 de `usuarios`, con tipos, nulabilidad y defaults | Coincide (suma comprobada sobre el SQL) |
| Clave primaria | 5 (una por tabla) | 5 | Coincide |
| Claves foráneas nuevas | 12 (5 simples a `organizaciones`; 7 compuestas `(organizacion_id, …)` a `usuarios` o `factores_mfa`) | 12, con la misma forma | Coincide |
| `CHECK` | Los declarados en columna y en tabla | Presentes | Coincide (comparación nombre a nombre pendiente de registrar; POR VERIFICAR el listado completo) |
| `UNIQUE` | `uq_factores_mfa_tenant_user_id` | Presente | Coincide |
| Índices | 4 explícitos (`ix_historial_password_usuario_fecha`, `ux_factores_mfa_usuario_tipo_vigente` parcial, `ix_desafios_usuario_pendientes` parcial, `ix_recuperacion_mfa_usuario`) más los implícitos de PK y UNIQUE: +10 | Presentes, incluidos los 2 parciales | Coincide (108 → 118) |
| Triggers | **2** en el SQL: `trg_politicas_autenticacion_updated` (BEFORE UPDATE, `fn_actualizar_updated_at`) y `trg_proteger_historial_contrasenas` (BEFORE UPDATE OR DELETE, `fn_impedir_modificacion_historial`) | **3** filas en el catálogo | **Resuelto.** El SQL crea 2 triggers. El catálogo muestra 3 filas porque `trg_proteger_historial_contrasenas` dispara en `UPDATE` y en `DELETE` (dos eventos, dos filas). Sin discrepancia |
| Objetos duplicados o parciales | Ninguno | Ninguno | Coincide |
| Filas (pruebas automáticas, no uso real) | — | `politicas_autenticacion` 27; `historial_contrasenas` 36; `factores_mfa` 0; `desafios_verificacion` 0; `codigos_recuperacion_mfa` 0; `usuarios` 5744 (5678 sin `password_cambiada_at`; 3 con `cambio_password_obligatorio`) | Informativo |

Totales de esquema: **antes de V36, 34 tablas / 394 columnas / 80 FK / 108 índices; después, 39 / 453 / 92 / 118.** Las cifras las comunicó el agente principal (consulta de solo lectura, repetida tras las pruebas de integración).

---

## 3. Estado físico de las bases

| Base | Estado | Respaldo |
|---|---|---|
| `Incidesec_test` | V36 aplicada el 2026-11-09 con `scripts/aplicar-sql.ps1` (ensayo con `ROLLBACK` y luego confirmación). 39 tablas. Escrita por pruebas de integración, como siempre | Previo a V36: `%LOCALAPPDATA%\IncideSec\respaldos\Incidesec_test_20261109_141507.dump` (fuera de Git). **Restauración de prueba no realizada** |
| `incidesec_dev` | **Sin modificar** (sin V36; 34 tablas, 394 columnas, 80 FK, 108 índices según el agente principal). Arrancar el backend contra ella falla con `ddl-auto=validate` (hallazgo B10) | No aplica (no se escribió) |

O02 (permisos de ADMIN de laboratorio para riesgos, organización y evidencias) se ejecutó el mismo día con respaldo previo (`…030822.dump`); no forma parte de este hito. O03 (`SEGURIDAD_*`) **no está ejecutado**.

---

## 4. Pruebas (comunicadas por `pruebas-incidesec`, 2026-11-09)

| Tipo | Comando | Resultado |
|---|---|---|
| Unitarias | `mvn -B -ntp test` (desde `backend/`) | **185** pruebas, 0 fallos |
| Integración | `mvn -B -ntp verify -Pintegracion` (contra `Incidesec_test`) | **190** pruebas, 0 fallos. Del hito: `CambioPasswordIT` **17**, `SeguridadPoliticaIT` **11**. Además en la suite: `EmpaquetadoIT` 3 y `PoliticaPrivilegiosIT` 13 (RBAC previo, no específico del hito). 19 clases `*IT` |
| Frontend: tipos | `pnpm exec tsc -b` | exit 0 |
| Frontend: lint | `pnpm lint` | exit 0 |
| Frontend: pruebas | `pnpm test` (Vitest, `fetch` simulado) | **191/191** en **12** archivos |
| Frontend: build | `pnpm build` | Correcto. Bundle JS 702.97 kB; aviso de más de 500 kB (sin *code splitting*) |
| Empaquetado y arranque | `backend\scripts\probar-arranque.ps1 -Puerto 18080` (perfil test) | **ARRANQUE VERIFICADO**: HTTP 401 de IncideSec en 4 rutas, proceso vivo, sin `APPLICATION FAILED`. El proceso `java` PID 40340 observado durante la prueba era `jdt.ls` de VS Code, no IncideSec |

**No se ejecutó:** recorrido en navegador, E2E, Postman/Newman, HTTP real de los endpoints nuevos contra un servidor `lab` con sesión de administrador.

Pruebas específicas del hito (según el código, sin informe propio por clase): `PoliticaPasswordTest` y `PoliticaVencimientoTest` (unitarias), `SeguridadPoliticaIT` (política virtual sin fila, `PUT` con diff auditado sin valores sensibles, `rotacionActivadaAt` solo en la transición de apagado a encendido, aislamiento entre organizaciones), `CambioPasswordIT` (cambio, historial append-only, reutilización con y sin bloqueo, dos cambios simultáneos, revocación de otras sesiones, vencimiento y cambio obligatorio, alta con la política).

**Sin prueba:** unitarias propias de `CambioPasswordService` y `PoliticaAutenticacionService`; 429 de la reautenticación; carrera login/MFA (M2); techo de `SEGURIDAD_CONFIGURAR` (M3).

---

## 5. Auditoría (`auditor-incidesec`, lectura estática; no reejecutada)

No hay hallazgos CRÍTICOS.

| Id | Severidad | Hallazgo | Estado |
|---|---|---|---|
| A1 | ALTO | Los permisos `SEGURIDAD_LEER` y `SEGURIDAD_CONFIGURAR` existen, pero ningún ADMIN de laboratorio los tiene (0 en los 9 dominios `lab-*`). La función es inaccesible hasta ejecutar O03 (propuesto) o un bootstrap. En bases reales hará falta una migración controlada | **Pendiente** (autorización y respaldo) |
| M1 | MEDIO | La interfaz fijaba `historialCantidad` en 3 y pisaba el valor del servidor | **Corregido** en `formulario.ts` (sin commit) con prueba `formulario.test.ts` |
| M2 | MEDIO | Carrera login/MFA frente a cambio de contraseña: el login lee el hash sin bloqueo y puede emitir sesión tras la revocación | **Pendiente** (PLAN §0, A2) |
| M3 | MEDIO | `SEGURIDAD_CONFIGURAR` sin techo: puede activar rotación de 1 día o bajar requisitos sin confirmación del ADMIN | **Pendiente de decisión de diseño** (A3) |
| M4 | MEDIO | No hay vía de API para forzar el cambio obligatorio | **Pendiente de alcance** (A4) |
| B1 | BAJO | 400 (cambio voluntario) frente a 403 (reautenticación de la política) para contraseña incorrecta | Decisión D97; sin unificar |
| B2 | BAJO | El cupo de cambio se consume antes de validar la política | Pendiente (A5) |
| B3 | BAJO | La política se lee sin bloqueo | Pendiente (A5) |
| B4 | BAJO | Limitador en memoria, por instancia | Límite conocido (D16) |
| B5 | BAJO | El historial crece sin retención | Decisión D98; pendiente (A5) |
| B6 | BAJO | El espacio cuenta como símbolo; lista de contraseñas obvias corta | Pendiente (A5) |
| B7 | BAJO | Longitud por defecto 12 | Decisión académica; no se cambia |
| B8 | BAJO | BCrypt dentro de la transacción | Pendiente (A5) |
| B9 | BAJO | Dos consultas extra por petición | Pendiente (A5) |
| B10 | BAJO | `incidesec_dev` no tiene V36 | Abierto (no se modifica la base) |
| B11 | BAJO | El limitador puede expulsar contadores | Pendiente (A5) |

**Faltan pruebas** (A6): 429 de reautenticación, carrera de login, techo de `SEGURIDAD_CONFIGURAR`, unitarias de `CambioPasswordService` y `PoliticaAutenticacionService`.

---

## 6. Discrepancias código ↔ documentación encontradas al cerrar

| # | Discrepancia | Impacto | Acción |
|---|---|---|---|
| D-1 | `seguridad/mfa/JdbcDesafioRepositorio.crear` inserta la columna `enviado_at` (no existe en V36) y no informa `finalidad` (`NOT NULL`, sin defecto). `buscar` también lee `enviado_at` | Con `incidesec.mfa.enabled=true` la inserción fallaría. Hoy el bean no se crea (MFA apagado), por lo que no se ha ejecutado | Documentada en ESTADO §7 y en la guía de seguridad §J. **Corregir antes del Hito B** |
| D-2 | Colección `8e`: `passwordNuevoUsuario` | **Resuelto** por el coordinador: la variable se eliminó y las peticiones usan `{{usuarioNuevoPassword}}`, que genera la carpeta `2` | Cerrado |
| D-3 | Colección `8e`: `accessTokenNuevoAnterior` es manual | Sin valor, la petición «Sesion anterior revocada (401)» da 401 sin probar la revocación. Debe rellenarse con el token del usuario de prueba capturado antes del cambio | Pendiente: uso manual documentado en la guía §4.7 |
| D-4 | Colección `8e`: `accessTokenNuevo` debe ser un token vigente del usuario de prueba | La carpeta `2` desactiva y reactiva ese usuario; si la desactivación revoca sus sesiones, el token queda inservible. **POR VERIFICAR** con una ejecución | Pendiente de verificación por ejecución |
| D-5 | Triggers: V36 crea 2; el catálogo mostró 3 filas | `trg_proteger_historial_contrasenas` dispara en `UPDATE` y `DELETE` | **Resuelto** (ver §2.3) |

El punto de «Reutilizar la contraseña vigente» que se señaló como discrepancia **no es una discrepancia**: `CambioPasswordService.java:89` rechaza siempre la contraseña vigente (409 `PASSWORD_REUTILIZADA`), con o sin `bloquearReutilizacion`. El bloqueo solo afecta a los hashes del historial.
| D-7 | RNF-03: la matriz asigna el mismo ID al logotipo (ID confirmado por el usuario, sin definición en `REFERENCIA_ACADEMICA_INCIDESEC.md`) y a la política de contraseñas | Un mismo ID para dos requisitos | Documentada en `MATRIZ_TRAZABILIDAD` como discrepancia. Confirmar con el documento académico |
| D-8 | `PoliticaPrivilegiosIT` (13 pruebas) es RBAC previo al hito y no mide la política | Riesgo de atribuir cobertura de la política que no tiene | Corregido en los documentos: la cobertura del hito son `CambioPasswordIT` (17) y `SeguridadPoliticaIT` (11) |
| D-9 | `DEMASIADOS_INTENTOS` no tiene clave i18n en `es.ts` ni `en.ts` | Texto de error no traducido | **POR VERIFICAR** cómo se muestra (B15) |
| D-10 | `backend/sql/organizacion/O02_…PROPUESTO.sql` aún dice «PREPARADO, NO EJECUTADO» pese a estar ejecutado el 2026-11-09 | Documentación engañosa | Documentado en `backend/sql/README.md`; SQL no editado (R8) |
| D-11 | La guía de seguridad §J y `backend/README.md` citaban V35 como pendiente de aplicar | Instrucción obsoleta | Corregidas: V36 aplicada solo en `Incidesec_test`; V35 obsoleta |

---

## 7. Postman (carpeta `8e`)

- 20 peticiones: política 13 (`GET`/`PUT`) y cambio de contraseña 7 (`POST /api/auth/password`, `GET /api/auth/me`). Colección total: **137 peticiones en 15 carpetas**.
- **Ejecutada: no.** Requiere que el ADMIN tenga `SEGURIDAD_LEER` y `SEGURIDAD_CONFIGURAR` (O03 no ejecutado), rellenar a mano `accessTokenNuevoAnterior` (D-3) y verificar por ejecución `accessTokenNuevo` (D-4).
- **Una colección ya importada no contiene `8e` ni `Organizacion`.** Hay que reimportar la colección (Postman no se sincroniza solo).
- Variables nuevas, todas vacías: `passwordActual`, `passwordNueva`, `accessTokenNuevoAnterior` (3). La contraseña del usuario de prueba la genera la carpeta `2` (`usuarioNuevoPassword`). Ninguna contraseña ni token está en el repositorio.
- Pendiente de la carpeta: `accessTokenNuevoAnterior` es manual; verificar por ejecución toda la carpeta `8e`.
- Guía: `docs/pruebas/GUIA_POSTMAN_WINDOWS.md` §4.7 y §5.1.

---

## 8. Limitaciones

1. La reconstrucción de V36 es semántica, no byte a byte (§2.2).
2. El documentador no ha ejecutado ninguna prueba ni consulta; las cifras son las comunicadas.
3. Sin navegador, sin E2E, sin HTTP real del módulo contra un servidor `lab` con sesión de administrador.
4. La política no es usable por el ADMIN de laboratorio hasta O03 (A1).
5. El limitador de intentos es por instancia (B4).
6. Sin restauración de prueba del respaldo de `Incidesec_test`.
7. Los IDs RF-01, RF-02, RNF-01 a RNF-04 y el RNF-03 usado aquí están **por confirmar** con el documento académico, que no está en el repositorio.

---

## 9. Cambios en el árbol de trabajo (sin commit al cerrar)

- `frontend/src/features/seguridad/lib/formulario.ts` (+ `formulario.test.ts`, sin seguimiento): la interfaz ya no fija `historialCantidad` en 3.
- `backend/postman/IncideSec.postman_collection.json`: carpeta `8e`.
- `backend/sql/organizacion/O03_conceder_seguridad_admin_laboratorio_PROPUESTO.sql`: propuesto, **no ejecutado**.
- Documentación de este cierre (hash pendiente de registrar al commitear).
- No se commitean: `.postman/`, `postman/`, `INCIDESEC_SEGURIDAD_MIGRACION_Y_DICCIONARIO/`.

---

## 10. Pendientes de validación manual (NO ejecutado)

**Recorrido de navegador con los administradores de laboratorio: NO EJECUTADO, pendiente.** No se registra ningún resultado. Requiere O03 para la pantalla de política. Casos a ejecutar (cuando se autorice): cambio voluntario de contraseña, cierre de sesión y acceso con la contraseña nueva, cambio obligatorio con una cuenta de prueba, guardado de política con confirmación de contraseña, reautenticación fallida, y comprobación de que no se muestra ningún texto técnico.

Referencia de casos: `docs/pruebas/GUIA_PRUEBA_MANUAL_NAVEGADOR.md` (los casos del hito deben añadirse ahí). Resultados en `docs/pruebas/evidencias/` solo cuando se ejecuten.
