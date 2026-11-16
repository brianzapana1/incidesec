# Propuesta: administración de plataforma (SUPERADMIN), dominios y recuperación

Fecha: 2026-11-11; actualizada 2026-11-12. Estado: **IMPLEMENTADO detrás de V6 (apagado por defecto); V6 NO aplicada en `Incidesec_test`, `incidesec_dev` ni staging.**
- **SQL de propuesta:** `backend/sql/propuestas/V6__plataforma_superadmin_PROPUESTA.sql` (revisado el 2026-11-12) y su reversión `V6__plataforma_superadmin_ROLLBACK.sql`. Se comprobó **solo** en una base temporal propia (`incidesec_plataforma_tmp`, creada y eliminada con `backend/scripts/ensayo-plataforma.ps1`).
- **Impacto en el esquema:** con V6 el esquema pasaría de **41 a 46 tablas** (se añadió `invitaciones_admin`). El SQL de instalación de 41 tablas no cambia.
- **Requisitos previos para usarlo en una base real:** revisión del estudiante, respaldo verificable y autorización específica para aplicar V6. Ver §8.
- **Nota de actualización (2026-11-13, cierre de BD):** V6 está **APLICADA en `Incidesec_test`** (`backend/scripts/aplicar-v6-v7.ps1`; tablas vacías; no hay SUPERADMIN creado). Las menciones «NO aplicada» de este documento son históricas. Vigente: `docs/arquitectura/ESQUEMA_ACADEMICO_1_0.md`. El E2E de plataforma sigue NO EJECUTADO.

## 1. Decisión de identidad
| Opción | Evaluación |
|---|---|
| Rol `SUPERADMIN` dentro de `roles`/`rol_permisos` | **Descartada.** `rol_permisos` y `usuarios` exigen `organizacion_id`, que es el invariante del aislamiento. Un rol global obligaría a excepciones en cada consulta, y un error en una sola daría acceso a todas las empresas |
| **Identidad global separada** (`administradores_plataforma` + `sesiones_plataforma`) | **Elegida.** Una sesión de plataforma no es una sesión organizacional: `SesionAutenticador` no la reconoce y ningún endpoint de incidentes, evidencias, señales, correos ni IA la acepta |

Consecuencias:
- El SUPERADMIN **no ve contenido empresarial**.
- Un ADMIN de una organización no puede escalar a la plataforma: son tablas, cookies y rutas distintas.
- `organizacion_id` nunca llega del cliente como prueba de autorización.

## 2. Qué puede hacer el SUPERADMIN (rutas `/api/plataforma/**`, cookie de plataforma distinta, MFA en cada sesión)
| Operación | Detalle | Auditoría (`eventos_plataforma`) |
|---|---|---|
| Crear organización | Nombre y dominio declarado (sin verificar) | `ORGANIZACION_CREADA` |
| Designar el ADMIN inicial | Reutiliza la lógica de `BootstrapService`: organización, catálogo de permisos y rol ADMIN. Contraseña temporal de un solo uso, entregada por un canal separado; cambio obligatorio y MFA obligatoria en el primer acceso. Idempotente por dominio: si ya existe un ADMIN activo, no crea otro | `ADMIN_INICIAL_DESIGNADO` (sin contraseña) |
| Consultar el estado administrativo y técnico | Activa o suspendida, número de usuarios, fecha del último acceso, fuentes configuradas y su último contacto, versión del modelo de IA. **Solo conteos y estados**, nunca títulos ni textos | No se audita (lectura agregada) |
| Suspender o reactivar una organización | `organizaciones.activa`. Las sesiones de esa organización dejan de valer en la siguiente petición, porque `SesionAutenticador` ya exige una organización activa | `ORGANIZACION_SUSPENDIDA` / `REACTIVADA` con motivo |
| Verificar el dominio | Flujo del §4 | `DOMINIO_VERIFICADO` |
| Gestionar otros SUPERADMIN | Alta (con MFA obligatoria) y suspensión. Nunca el último activo: lo impide el trigger `trg_proteger_ultimo_superadmin` | `SUPERADMIN_CREADO` / `SUSPENDIDO` |

**Fuera de alcance, sin excepción:** leer incidentes, evidencias, señales, correos, conversaciones o resultados de IA de una empresa. Tampoco existe «impersonar» a un usuario ni un acceso de emergencia al contenido. Si una empresa necesita soporte, uno de sus usuarios con permiso comparte lo necesario.

## 3. Bootstrap e instalación
Son tres operaciones distintas, que no deben confundirse:
1. **Instalación limpia:** `docs/sql/IncideSec_Esquema_Integrado_41_Tablas_DESDE_CERO.sql` (+ V6 cuando se apruebe). Crea la estructura y los catálogos. **Sin cuentas ni contraseñas.**
2. **Bootstrap del primer SUPERADMIN (una sola vez):**
   - el operador define, solo en el entorno de la sesión, `INCIDESEC_PLATAFORMA_BOOTSTRAP=true`, el correo y una contraseña temporal;
   - un `ApplicationRunner`, igual que `BootstrapRunner`, crea la cuenta con hash BCrypt, `estado = PENDIENTE_MFA` y `cambio_password_requerido = true`, y registra `SUPERADMIN_BOOTSTRAP`;
   - **aborta si ya existe cualquier administrador de plataforma**, así que no es repetible;
   - el operador quita las variables;
   - en el primer acceso se cambia la contraseña y se inscribe TOTP. Sin TOTP confirmado la cuenta no pasa a `ACTIVO` (CHECK del SQL).
   Nada de esto queda en Git, en el SQL, en ejemplos ni en la documentación.
3. **Restauración completa:** recuperar organizaciones, usuarios y cuentas creadas exige un **respaldo**: `pg_dump -Fc` restaurado con `pg_restore` en una base nueva, más los archivos privados (evidencias y logotipos) y las **claves protegidas** (`INCIDESEC_MFA_SECRET`, sin la cual los secretos TOTP cifrados no sirven). Un script `CREATE TABLE` no recupera cuentas. Procedimiento: `deploy/staging/respaldo.sh` y `docs/pruebas/PROCEDIMIENTO_RESPALDO_Y_PERMISOS_LABORATORIO.md`. La restauración se prueba siempre en una base nueva, nunca encima de una en uso.

## 4. Verificación de control del dominio
1. El SUPERADMIN, o el ADMIN de la organización, solicita verificar `empresa.bo`. El servidor genera 32 bytes aleatorios y muestra **una vez** el valor `incidesec-verificacion=<token>`. Solo guarda su SHA-256 (`verificaciones_dominio.token_hash`) y lo hace vencer en 7 días.
2. La empresa publica el registro TXT `_incidesec.empresa.bo` con ese valor.
3. IncideSec consulta el TXT con el resolvedor del servidor, sin seguir redirecciones ni consultar IPs indicadas por el usuario. Si coincide: estado `VERIFICADO`. Un mismo dominio solo puede estar verificado para **una** organización (índice único).
4. Solo un dominio `VERIFICADO` puede usarse para enrutar correo hacia el gateway y para atribuir señales de correo a esa organización.

## 5. Contrato futuro del gateway de correo (diseño; no instalado ni conectado)
`DNS MX → Postfix (gateway) → Rspamd (milter) → política → entrega al proveedor final o retención`.

**IncideSec recibe solo metadatos** por `POST /api/ingesta/correo`, con la clave de la fuente CORREO de **esa** organización (`credenciales_fuente`). Esos metadatos son:
- `Message-ID`, remitente y destinatarios del dominio verificado;
- asunto;
- SPF, DKIM y DMARC;
- puntuación y símbolos de Rspamd;
- acción SMTP;
- nombres y hashes de los adjuntos.

**Controles obligatorios:**
- **Sin open relay:** `relay_domains` solo contiene dominios `VERIFICADO`; `mynetworks` solo loopback; `smtpd_relay_restrictions = permit_mynetworks, reject_unauth_destination`.
- **Sin cruces entre organizaciones:** cada dominio se asigna a una sola organización. Postfix (`transport_maps`) y la clave de ingesta corresponden a esa organización. El colector rechaza metadatos de un dominio que no es de la fuente.
- **Sin bucles:** límite de saltos (`hopcount_limit`), cabecera propia de traza y nunca reenviar al gateway de origen.
- **Sin buzón central:** los correos **no** se reenvían a la bandeja del SUPERADMIN ni de nadie de IncideSec. La entrega va al proveedor de la empresa. El contenido completo solo se conserva si una política aprobada lo exige, y se ve con `SENALES_LEER_CONTENIDO`.

## 6. Recuperación del acceso global
- **Primera línea:** dos SUPERADMIN activos, con TOTP en dispositivos distintos. El trigger impide suspender al último.
- **Segunda línea:** códigos de recuperación de un solo uso, como los de la MFA organizacional, guardados fuera de línea.
- **Último recurso (break-glass):** solo con acceso al servidor y a la base. Un script de mantenimiento, que no es un endpoint, restablece la contraseña y el TOTP de un SUPERADMIN existente; deja `PENDIENTE_MFA` y `cambio_password_requerido`, y registra `RECUPERACION_PLATAFORMA` en `eventos_plataforma` con `administrador_id` NULL. No da acceso a contenido empresarial.

## 7. Pruebas que debería tener la implementación
- Una sesión de plataforma recibe 401 o 403 en todos los endpoints organizacionales: incidentes, evidencias, señales, IA y chat.
- Un ADMIN organizacional recibe 403 o 404 en `/api/plataforma/**`.
- Bootstrap: segundo intento abortado; cuenta sin TOTP no activa.
- Suspender al último SUPERADMIN: rechazado por trigger. Suspender una organización invalida sus sesiones.
- Dominio: token incorrecto o vencido rechazado; un mismo dominio no se verifica para dos organizaciones.
- Auditoría de plataforma sin contenido empresarial; `eventos_plataforma` es solo de inserción.

## 8. Implementación del 2026-11-12 (alta verificada de organizaciones por invitación)
**Qué existe en el código** (paquete `backend/src/main/java/com/incidesec/backend/plataforma/`; frontend `frontend/src/features/plataforma/`):
- `incidesec.plataforma.habilitada=false` por defecto. Con `false` no se crean el controlador ni el filtro, y las rutas `/api/plataforma/**` e `/api/invitaciones/**` responden **404** (comprobado por `AuthIT`). La pantalla `/plataforma` muestra «no está habilitada».
- Con `true`, el arranque **falla** si faltan las tablas de V6, si TOTP no está disponible o si `incidesec.plataforma.url-publica` no es un origen `https` (o `http://localhost` en modo local). El enlace nunca se arma con la cabecera `Host`.
- **Flujo:** SUPERADMIN (TOTP obligatorio, código no reutilizable) registra nombre, dominio y correo del ADMIN inicial. Se crean la organización inactiva, el rol ADMIN y el usuario inactivo con una contraseña inutilizable. Se envía un correo con el enlace `/activar#t=<token>`, sin contraseña. El invitado abre el enlace; **abrirlo no activa nada**. Elige su contraseña y confirma por POST. Queda activo y entra por `/login` con dominio, correo y contraseña. El MFA sigue la política de su organización.
- **Token:** 256 bits aleatorios en base64url (43 caracteres), viaja en el fragmento `#t=` (no llega a registros de servidor ni a `Referer`; la página lo quita de la barra). Se guarda solo su SHA-256. Vigencia de 72 h (configurable de 1 a 168). Un solo uso con `UPDATE ... WHERE estado='PENDIENTE' AND expira_at > now()` atómico. Reenviar revoca el anterior. Una sola invitación pendiente por organización (índice único parcial). Respuesta uniforme `INVITACION_NO_VALIDA` (404) para usado, vencido o inexistente. Límite de intentos por IP.
- **CSRF del plano de plataforma:** `Origin` permitido más la cabecera `X-Incidesec-Plataforma: 1` en todo método no seguro. Cookie propia `__Host-incidesec_plat` (`incidesec_plat` en modo local): HttpOnly, Secure, SameSite=Strict. No autentica fuera de `/api/plataforma/`.
- **Correo:** se registra `ENVIADO` o `FALLIDO` según el resultado de `JavaMailSender`. `ENVIADO` **no prueba la entrega** en el buzón. Si el SMTP falla, la organización queda creada y la invitación se puede reenviar.
- **Suspender/reactivar** solo después de la activación (`ORGANIZACION_PENDIENTE`, 409, antes). No toca el contenido de la empresa.
- **Verificación de dominio (DNS TXT):** la tabla `verificaciones_dominio` está **solo diseñada**. Hoy se verifica el **correo** del ADMIN (control del buzón), no la propiedad del dominio.

**Ensayo de V6 y respaldo (2026-11-12, noche; SIN COMMIT):** `backend/scripts/ensayo-plataforma.ps1` creó la base temporal `incidesec_plataforma_tmp`, validó la base de 41 tablas (484 columnas, 102 FK, 127 índices, 24 triggers), aplicó V6 (46 tablas), ejecutó `PlataformaBdTemporalIT` (5/5), aplicó el ROLLBACK (41), volvió a aplicar V6 (46) y eliminó la base temporal. Antes, respaldo verificable de `Incidesec_test`: `%LOCALAPPDATA%\IncideSec\respaldos\Incidesec_test_20261112_234341_antes_V6.dump` (20 354 551 bytes; `pg_restore --list`: 362 entradas; SHA-256 en el `.sha256` junto al dump). **V6 NO aplicada en `Incidesec_test`**: falta la aprobación explícita del estudiante. No se creó ninguna cuenta SUPERADMIN.

**Pruebas ejecutadas el 2026-11-12:**
| Prueba | Alcance | Resultado |
|---|---|---|
| `PlataformaBdTemporalIT` (5) | JDBC y servicios reales contra la base temporal con V6 | 5/5 |
| `PlataformaUnitariasTest` (3) | filtro CSRF/origen, cookie solo en rutas de plataforma, URL pública | 3/3 |
| `AuthIT` (24, incluye plataforma apagada = 404) | contexto Spring contra `Incidesec_test` | 24/24 |
| `plataforma.test.tsx` (5) | Vitest con fetch simulado: `/activar` y `/plataforma` | 5/5 |
| `frontend/e2e/plataforma.spec.ts` (5) | Chromium real del flujo completo | **NO EJECUTADA** |

**Por qué la prueba en navegador no se ejecutó:** la plataforma exige TOTP. `GuardiaTotpLaboratorio` solo permite TOTP con el perfil `test`, y `PerfilTestGuard` solo permite ese perfil con `Incidesec_test`. Ahí V6 no está aplicada. No se debilitó ninguna guardia. La prueba queda preparada para cuando V6 se autorice.

**Pendiente de autorización (en este orden):**
1. Respaldo verificable de `Incidesec_test`.
2. Aplicar V6 revisada en `Incidesec_test` (aprobación específica).
3. Arrancar `iniciar.cmd lab -Correo` con `INCIDESEC_PLATAFORMA_HABILITADA=true`, `INCIDESEC_PLATAFORMA_URL_PUBLICA=http://localhost:5173` y un SUPERADMIN de arranque (`INCIDESEC_PLATAFORMA_BOOTSTRAP=true` con `_CORREO` y `_PASSWORD`).
4. Ejecutar `plataforma.spec.ts` (`INCIDESEC_E2E_PLATAFORMA=1`) y la carpeta Postman `8m`.
5. Decisión aparte para habilitar TOTP fuera del laboratorio (staging), que hoy la guardia impide.

**Auditoría `auditor-incidesec` (2026-11-12, solo lectura):** sin hallazgos críticos; 1 alto, 7 medios y varios bajos.
| Hallazgo | Decisión |
|---|---|
| A1: un tercero que conoce el correo bloqueaba el login del SUPERADMIN con 5 intentos | **Corregido**: cupo estricto por correo + IP; cupo global alto por correo y por IP |
| M1: «Se envió» cuando solo el SMTP aceptó el mensaje | **Corregido**: el texto dice que el servidor de correo lo aceptó y que eso no confirma la entrega |
| M2: un reenvío concurrente con la aceptación podía dejar una invitación nueva vigente | **Corregido**: ambos bloquean la fila de la organización (`FOR UPDATE`); `activarAdmin` exige `activo = false` (regresión en `PlataformaBdTemporalIT`) |
| M3: dos suspensiones concurrentes podían dejar sin SUPERADMIN activo | **Corregido en V6**: `pg_advisory_xact_lock` en el trigger. No existe endpoint de suspensión de SUPERADMIN |
| M5: Referrer-Policy solo en Caddy | **Corregido**: `no-referrer` en `SecurityConfig` (comprobado en `AuthIT`) |
| B1: URL pública con `usuario:clave@` | **Corregido** (prueba en `PlataformaUnitariasTest`) |
| B2: `Token` sin `toString` enmascarado; B5: método sin uso | **Corregidos** |
| B8: efecto en el inicializador de `useState` de `/activar` (StrictMode) | **Corregido**: la barra se limpia en el efecto |
| M4: la cuenta de arranque PENDIENTE_MFA no caduca | **Pendiente**: retirar `INCIDESEC_PLATAFORMA_BOOTSTRAP_*` tras el primer arranque; caducidad a decidir |
| M6: el dominio no se verifica por DNS | **Riesgo aceptado y visible en la interfaz** hasta implementar `verificaciones_dominio` |
| M7: sin prueba HTTP con la plataforma habilitada ni prueba de 429 real | **Pendiente**: depende de V6 en `Incidesec_test` (ver lista de autorización) |
| B3, B4, B7, B9 (GET de invitaciones con 401, 409 genérico en carrera de dominio, CORS sin la cabecera propia, texto de política) | Registrados; sin cambio. La plataforma funciona solo en el mismo origen (proxy Vite o Caddy) |

## 9. Confirmación de instalaciones Wazuh dedicadas (IMPLEMENTADA 2026-11-13; commit `5eced53`)

- **Estado:** lo que esta sección proponía está IMPLEMENTADO y ENSAYADO en base temporal (`PlataformaBdTemporalIT` 5/5 en dos aplicaciones). NO aplicado en `Incidesec_test` (requiere V6 aplicada). Sin E2E con HTTP real.
- **Qué hace el SUPERADMIN:** ve las instalaciones Wazuh dedicadas (solo metadatos técnicos: organización, fuente, instancia, `cluster_uuid`, fecha de verificación); confirma con instancia y `cluster_uuid`; retira la confirmación; descarta la prueba de acceso de una fuente inactiva. Todo queda en `eventos_plataforma`.
- **Reglas:** decisiones D-PLAT-04 (confirmación sin transferencias silenciosas) y D-PLAT-05 (regla 6B: desactivar no borra la prueba). Detalle en `docs/arquitectura/GUIA_COMPLETA_MODULO_INTEGRACIONES.md` §27 y `docs/md_desactualizados/arquitectura/PRECONGELACION_MODELO_DATOS.md` §6.
- **Límite aceptado:** la confirmación es una decisión de confianza. Si se confirma por error, la organización ve toda la instancia. Sin reautenticación en estas acciones (B8); la sesión de plataforma exige TOTP.
