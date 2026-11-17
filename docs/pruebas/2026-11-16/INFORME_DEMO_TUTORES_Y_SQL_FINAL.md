# Informe: demo segura para tutores, TOTP autorizado en staging y carpeta SQL final de 48 tablas

- Fecha: 2026-11-16.
- Rama: `feat/gateway-smtp-control`. Base: `73e1b93`. **Sin commit al redactar**; el hash se registra en `git log`.
- Autor de las pruebas: agente principal (ejecución real). Este informe lo redactó el agente documentador a partir de esos resultados; no se re-ejecutó nada.
- Estados usados: DISEÑADO, IMPLEMENTADO, PROBADO, VALIDADO (ver `CLAUDE.md`, reglas académicas).

## 1. Alcance

Tres partes en un mismo hito:

1. **Demo para tutores desde el PC** (`deploy/demo-windows/`, D-DEP-07): Cloudflare Tunnel con nombre, Cloudflare Access con lista de correos, Caddy como origen único y perfil `staging`. Estado: IMPLEMENTADO; PROBADO solo su arranque sobre base temporal; NO PUBLICADA.
2. **TOTP autorizado en staging** (D-SEC-MFA-STAGING): `GuardiaTotpLaboratorio` y propiedades de `application-staging.properties`. Estado: IMPLEMENTADO y PROBADO.
3. **Carpeta SQL final de 48 tablas** (`docs/sql/BASE DE DATOS FINAL 48 TABLAS/`, D-DB-56), generada desde el catálogo físico de `Incidesec_test`. Estado: IMPLEMENTADA y PROBADA por reconstrucción en base desechable; datos de demo PENDIENTES.

Fuera de alcance: frontend (sin cambios), endpoints REST (sin cambios; Postman no se toca), `docs/academico/REFERENCIA_ACADEMICA_INCIDESEC.md` (no se modificó).

## 2. Archivos del hito

Código y configuración:

- `backend/src/main/java/com/incidesec/backend/seguridad/mfa/GuardiaTotpLaboratorio.java` (modificado)
- `backend/src/test/java/com/incidesec/backend/seguridad/mfa/GuardiaTotpLaboratorioTest.java` (modificado; prueba nueva `stagingSoloConAutorizacionExplicitaCookieSecureYSinModoLocal`)
- `backend/src/main/resources/application-staging.properties` (modificado)
- `backend/src/test/java/com/incidesec/backend/seguridad/DatosMaestrosSqlTest.java` (modificado; verifica la copia 02 de la carpeta final)
- `backend/scripts/reconstruir-bd.ps1` (modificado; switch `-CarpetaFinal`)
- `deploy/staging/preparar-bd.sh` (modificado; usa 01 y 02 de la carpeta final; `bash -n` correcto; NO ensayado en servidor)
- `docs/despliegue/GUIA_STAGING_PRIVADO.md` (modificado; paso 4, 48 tablas)

Nuevos:

- `deploy/demo-windows/preparar-bd.ps1`, `iniciar-demo.ps1`, `Caddyfile`, `cloudflared-config.yml.ejemplo`, `README.md`
- `docs/sql/BASE DE DATOS FINAL 48 TABLAS/` con `01_ESQUEMA_COMPLETO.sql`, `02_DATOS_MAESTROS.sql`, `03_BOOTSTRAP_SUPERADMIN.md`, `05_VERIFICACION_INTEGRIDAD.sql`, `06_ROL_APLICACION.sql`, `README_INSTALACION.md`. **`04_DATOS_DEMO_3_EMPRESAS.sql` no existe** (PENDIENTE).

Documentación actualizada por este informe: `docs/estado/ESTADO_ACTUAL.md` (§0.S12), `docs/estado/DECISIONES_TECNICAS.md` (D-DEP-07, D-SEC-MFA-STAGING, D-DB-56), `docs/academico/MATRIZ_TRAZABILIDAD.md` (bloque de respaldo 2026-11-16 y fila 3.4 de staging), `docs/guia_tecnica/04_SEGURIDAD.md` (§11), `05_BASE_DE_DATOS.md` (§1 de la tabla de carpetas, §11, §14), `11_DESPLIEGUE_Y_OPERACION.md` (§2, §4, §8) y `13_COBERTURA_Y_ACTUALIZACION.md` (discrepancia 17).

## 3. Decisiones

- **D-DEP-07.** Demo desde el PC con Cloudflare Tunnel y Access en `demo.incidesec.mayecy.com`. Oracle Always Free queda como migración posterior. Evaluación de hosting con páginas oficiales leídas el 2026-11-16 (sin verificar recursos reales en servicio): Northflank Sandbox, Oracle Always Free, Railway y Neon Free. Detalle en `deploy/demo-windows/README.md` §1.
- **D-SEC-MFA-STAGING.** TOTP en `staging` solo con `incidesec.seguridad.mfa.totp-autorizado-staging=true`, cookie `Secure` e `incidesec.sesion.modo-local=false`. Si `test` y `staging` están activos a la vez, el arranque falla.
- **D-DB-56.** Carpeta SQL final desde `pg_dump` del catálogo físico (no desde JPA). No congela la línea base académica; los criterios para congelarla están en `docs/sql/BASE DE DATOS FINAL 48 TABLAS/README_INSTALACION.md` §8.

## 4. Pruebas ejecutadas (2026-11-16, agente principal)

| Prueba | Comando o método | Resultado |
|---|---|---|
| Unitarias backend | `mvn test` con build aislado (`%LOCALAPPDATA%\IncideSec\build-aislado`) | 377/377 (antes 376; +1 prueba de la guardia TOTP) |
| Guardia TOTP | `GuardiaTotpLaboratorioTest` | 3/3 |
| Copia de datos maestros | `DatosMaestrosSqlTest` | 3/3 |
| Empaquetado | `mvn verify -Pintegracion -Dit.test=EmpaquetadoIT` | 3/3, BUILD SUCCESS |
| Arranque del JAR | `backend\scripts\probar-arranque.ps1 -Puerto 18080 -Jar` (build aislado) | ARRANQUE VERIFICADO: HTTP 401 en `/api/auth/me`, `/api/organizacion/configuracion`, `/api/riesgos/modelo` y `/api/admin/usuarios` |
| Reconstrucción desde cero | `backend\scripts\reconstruir-bd.ps1 -CarpetaFinal`, base `incidesec_recon_fl8ozdin` (OID 1458036, borrada) | Catálogo 48/566/121/150/30/11; 36 permisos; maestros idempotentes; `PlataformaBdTemporalIT` 6/6; JAR: login 200 con cookie HttpOnly, `/api/auth/me` con 36 permisos, contraseña incorrecta 401, aislamiento entre dos organizaciones, bootstrap repetido sin duplicar. Informe local `%LOCALAPPDATA%\IncideSec\reconstruccion\incidesec_recon_fl8ozdin.txt` |
| Arranque staging con TOTP | JAR con perfil `staging`, TOTP autorizado, plataforma y bootstrap SUPERADMIN sobre bases temporales con solo 01 y 02 (`incidesec_recon_tnhymr3h` y, tras correcciones, `incidesec_recon_pxvm2k9c`; ambas borradas con OID verificado) | Proceso vivo; 401 en `/api/auth/me` y `/api/plataforma/auth/yo`; `POST /api/plataforma/auth/login` 403 sin `Origin` y con `Origin` ajeno; SUPERADMIN en `PENDIENTE_MFA` con cambio de contraseña obligatorio; 0 líneas ERROR; ningún secreto en el registro |
| Verificación de integridad | `05_VERIFICACION_INTEGRIDAD.sql` sobre `Incidesec_test` (solo lectura) | 10 OK; 2 AVISO (09: 25760 organizaciones sin rol ADMIN; 12: 8748 usuarios sin rol; los crean las pruebas de integración) |
| Existencia de objetos | Consulta de solo lectura | El rol `incidesec_app` y la base `incidesec_staging` NO existen en el PostgreSQL local |

Cifras de la reconstrucción: el catálogo de la base temporal coincide con `Incidesec_test` salvo por las diferencias de la §5.

## 5. Diferencias de catálogo (no ocultadas)

- Comparación de `pg_dump` frente a `Incidesec_test`: 124 líneas = 62 pares.
- 60 pares son reescritura equivalente de `ARRAY[...]` por `pg_dump` (iguales al normalizar).
- 2 pares son `fn_validar_credencial_saliente` y `fn_proteger_credencial_saliente`. En `Incidesec_test` sus cuerpos llevan CR porque V7 se aplicó desde un archivo de Windows. Sin CR, el md5 coincide: `f9a7b2fc67b54370b33a070ef75ec955` y `e52db22ccdfbf2a2a52577fb2d725a9c`.
- `reconstruir-bd.ps1` no falla por diferencias (no hay lista permitida). Límite registrado (hallazgo 8 de la auditoría).

## 6. Auditoría (`auditor-incidesec`, solo lectura)

Resultado: 0 ALTO confirmados; MEDIO 1 a 10; BAJO 11 a 18.

Corregidos:

- 1: test y staging activos a la vez (ahora falla el arranque).
- 3: `internal-proxies` solo loopback en `iniciar-demo.ps1`.
- 5: 30 de 31 triggers y FALLA de 05 detiene `preparar-bd.ps1`.
- 6 (parcial): contraseña por stdin en `preparar-bd.ps1` y `06_ROL_APLICACION.sql`.
- 7: `06` quita atributos privilegiados.
- 9: sobreafirmación corregida en el README.
- 10: `GUIA_STAGING_PRIVADO.md`.
- 11: comentarios.
- 13: longitud de contraseña y código de salida de `java`.
- 14: documentado.

Abiertos:

- 2: staging no está ligado a la base `incidesec_staging`. No hay guarda equivalente a `PerfilTestGuard`.
- 4: Cloudflare Access es solo perímetro. El backend no valida `Cf-Access-Jwt-Assertion`; si se borra la aplicación de Access, el login queda expuesto con contraseña y MFA.
- 6 (resto): `preparar-bd.sh` sigue pasando `-v app_pwd` y `-e PGPASSWORD` por argumentos.
- 8: sin lista de diferencias de catálogo permitidas.
- 15 a 18 (BAJO): sin corregir.

## 7. NO EJECUTADO

- Suite completa de integración (solo `EmpaquetadoIT`).
- Frontend (sin cambios).
- `06_ROL_APLICACION.sql` y la aplicación conectada como `incidesec_app`.
- `preparar-bd.ps1` e `iniciar-demo.ps1` (requieren la contraseña del superusuario de PostgreSQL del estudiante).
- `preparar-bd.sh` en un servidor.
- Caddy y `cloudflared` (no instalados).
- Cloudflare Access, registro DNS y URL pública. No se tocó Cloudflare.
- Login TOTP del SUPERADMIN con teléfono.
- OTP por correo en la demo.
- Northflank, Oracle, Railway y Neon (solo lectura de páginas oficiales).
- Postman: no cambia (sin endpoints nuevos ni modificados).

## 8. Estado por parte

| Parte | Diseñado | Implementado | Probado | Validado |
|---|---|---|---|---|
| Demo desde el PC | Sí (D-DEP-07) | Sí (`deploy/demo-windows/`) | Solo el arranque del JAR en base temporal | No |
| TOTP staging | Sí (`MFA_STAGING.md`) | Sí | Unitarias 3/3 y arranque del JAR | No (sin teléfono ni servidor) |
| Carpeta SQL final 48 | Sí | Sí | Reconstrucción en base desechable | No (sin servidor; 04 pendiente) |

## 9. Pendientes y siguiente paso

1. Estudiante: seguir `deploy/demo-windows/README.md` §3 (compilar, `preparar-bd.ps1`, bootstrap del SUPERADMIN, Caddy, `cloudflared` y registro DNS, Access ANTES de compartir, comprobaciones del paso 9).
2. Crear las tres organizaciones de demo desde `/plataforma`; después, `04_DATOS_DEMO_3_EMPRESAS.sql` (no existe todavía).
3. Cerrar los hallazgos abiertos 2 y 4 de la auditoría.
4. SMTP-06 con el Lua nuevo: hash `c50209b2…` en `/tmp` de la VM, estado no verificado por el agente documental.
5. Antes de declarar la versión lista para demostración: `probar-arranque.ps1` ya verificado sobre el JAR del build aislado; repetirlo tras cualquier cambio de backend.
