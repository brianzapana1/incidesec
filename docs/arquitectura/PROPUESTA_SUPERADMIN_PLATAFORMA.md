# Propuesta: administración de plataforma (SUPERADMIN), dominios y recuperación

Fecha: 2026-11-11. Estado: **DISEÑADO, no implementado, no aplicado.**
- **SQL de propuesta:** `backend/sql/propuestas/V6__plataforma_superadmin_PROPUESTA.sql`. No se ejecutó en ninguna base y su sintaxis no se ha comprobado contra PostgreSQL.
- **Impacto en el esquema:** con V6 el esquema pasaría de **41 a 45 tablas**. El SQL de instalación de 41 tablas no cambia; V6 sería una migración separada.
- **Requisitos previos:** revisión del estudiante, respaldo verificable y autorización.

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
