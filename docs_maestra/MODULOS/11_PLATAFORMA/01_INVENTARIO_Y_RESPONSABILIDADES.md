# 11_PLATAFORMA — Inventario y responsabilidades

> Verificado el 2026-11-24 con el código fuente de `main` en `e5121dd` y con `javap -p` (`backend/target/classes`).

## 1. Archivos de producción (10 archivos, 1185 líneas)

| # | Archivo (`backend/src/main/java/com/incidesec/backend/plataforma/`) | Líneas | Tipos | Métodos y constructores explícitos | Capa | Responsabilidad | Documento |
|---|---|---:|---|---:|---|---|---|
| 1 | `PlataformaConfig.java` | 134 | clase `@Configuration` | 8 | config | Crea los *beans* **solo** con `habilitada=true`; falla en el arranque si falta la V6 o el TOTP; valida la URL pública; *bootstrap* del primer SUPERADMIN | `ARCHIVOS/01_CONFIGURACION_Y_BOOTSTRAP.md` |
| 2 | `repositorio/PlataformaRepositorio.java` | 254 | clase y 3 records (`Admin`, `Invitacion`, `OrganizacionResumen`) | 30 (29 de la clase y `Admin.toString`) | repositorio | SQL fijo y parametrizado (`JdbcTemplate`) sobre la V6 y sobre las tablas de la organización | `ARCHIVOS/02_REPOSITORIO.md` |
| 3 | `servicio/PlataformaService.java` | 230 | clase y 2 records (`Inscripcion`, `Creada`) | 16 | servicio | Autenticación del SUPERADMIN (contraseña y TOTP), sesión, alta de organizaciones, reenvío y suspensión | `ARCHIVOS/03_SERVICIO_PLATAFORMA.md` §1 |
| 4 | `servicio/Tokens.java` | 33 | clase `final` de paquete | 3 | servicio | Tokens opacos de 256 bits y su SHA-256 | `ARCHIVOS/03` §2 |
| 5 | `servicio/EnvioInvitacion.java` | 31 | interfaz funcional | 2 | servicio | Contrato de envío y su implementación SMTP | `ARCHIVOS/03` §3 |
| 6 | `servicio/InvitacionService.java` | 81 | clase y record `Datos` | 6 | servicio | Validar y aceptar la invitación (activación del ADMIN inicial) | `ARCHIVOS/04_INVITACIONES.md` |
| 7 | `servicio/PlataformaWazuhService.java` | 120 | clase | 7 | servicio | Confirmar, retirar o descartar la propiedad de instalaciones Wazuh dedicadas | `ARCHIVOS/06_WAZUH_DEDICADAS.md` |
| 8 | `web/PlataformaController.java` | 154 | clase `@RestController` y 5 records | 17 (13 de la clase y 4 `toString` de records) | web | 12 endpoints de autenticación, organizaciones e invitaciones | `ARCHIVOS/05_WEB.md` §1 |
| 9 | `web/PlataformaSesionFilter.java` | 87 | clase `OncePerRequestFilter` | 5 | web/seguridad | CSRF propio y sesión de plataforma | `ARCHIVOS/05` §2 |
| 10 | `web/PlataformaWazuhController.java` | 61 | clase `@RestController` y record `ConfirmarDedicada` | 5 | web | 4 endpoints de Wazuh dedicado | `ARCHIVOS/05` §3 |
| | **Total** | **1185** | **22 tipos** | **99** | | | |

**Criterio de recuento** (el mismo que Seguridad y Organizaciones):
- **cuentan** los constructores y métodos escritos, incluidos los **5 `toString` sobrescritos a mano** en records (`Admin`, `Credenciales`, `Confirmacion`, `Token` y `Activacion`): están escritos y tienen un propósito de seguridad (no registrar secretos);
- **no cuentan**:
  - los miembros implícitos de los records;
  - el constructor implícito de `PlataformaConfig`;
  - las lambdas sintéticas: el `ApplicationRunner` del *bootstrap*, la lambda de `EnvioInvitacion.smtp` y las de las transacciones. Se explican dentro de su método.

**22 tipos:**
1. `PlataformaConfig`;
2. `PlataformaRepositorio`;
3. `Admin`;
4. `Invitacion`;
5. `OrganizacionResumen`;
6. `PlataformaService`;
7. `Inscripcion`;
8. `Creada`;
9. `Tokens`;
10. `EnvioInvitacion`;
11. `InvitacionService`;
12. `Datos`;
13. `PlataformaWazuhService`;
14. `PlataformaController`;
15. `Credenciales`;
16. `Confirmacion`;
17. `NuevaOrganizacion`;
18. `Token`;
19. `Activacion`;
20. `PlataformaSesionFilter`;
21. `PlataformaWazuhController`;
22. `ConfirmarDedicada`.

**Ningún *bean* del módulo es un `@Component`, `@Service` ni `@Repository`.** Todos los crea `PlataformaConfig`, condicionada a la propiedad; los controladores llevan la misma condición. Así, con la plataforma apagada, no existe nada del plano: ni rutas ni filtro.

## 2. Tablas

### 2.1 Tablas propias (V6: `backend/sql/propuestas/V6__plataforma_superadmin_PROPUESTA.sql`, aplicada en `Incidesec_test` el 2026-11-13 junto con V7, D-DB-52; D-PLAT-03 conserva su texto histórico «NO aplicada»)

| Tabla | Columnas clave y restricciones | Uso en el código |
|---|---|---|
| `administradores_plataforma` | `correo` con índice único `lower(correo)`; `password_hash`; `totp_secreto_cifrado`; `totp_confirmado_at`; `totp_ultimo_paso BIGINT` (contra la reutilización del código); `estado IN (PENDIENTE_MFA, ACTIVO, SUSPENDIDO)`; `cambio_password_requerido`; `creado_por` (FK a sí misma); `CHECK (estado <> 'ACTIVO' OR (totp_secreto_cifrado IS NOT NULL AND totp_confirmado_at IS NOT NULL))` | `crearAdmin`, `adminPorCorreo`, `renovarAltaVencida`, `guardarTotpPendiente`, `confirmarTotp`, `consumirPaso` y `contarAdmins` |
| | **Triggers:** `trg_proteger_ultimo_superadmin` (no admite `DELETE`; no permite suspender al último ACTIVO, con `pg_advisory_xact_lock`) y `trg_administradores_plataforma_updated` | Probado por `PlataformaBdTemporalIT.noSePuedeSuspenderNiBorrarAlUltimoSuperadminActivo` |
| `sesiones_plataforma` | `token_hash` único; `mfa_verificado_at NOT NULL` («no existe sesión sin segundo factor»); `expira_at`; `revocada_at`; `ultimo_uso_at`; `ip_origen INET`; `CHECK (expira_at > creada_at)` | `crearSesion`, `adminDeSesion`, `tocarSesion` y `revocarSesion` |
| `eventos_plataforma` | `administrador_id` (nulo en el *bootstrap* o la activación), `accion`, `organizacion_id`, `detalle JSONB` (objeto), `correlacion_id`. **Trigger `trg_proteger_eventos_plataforma`:** solo inserción (sin `UPDATE` ni `DELETE`) | `evento` |
| `invitaciones_admin` | `token_hash CHAR(64)` único con su CHECK de formato; `estado IN (PENDIENTE, USADA, REVOCADA)`; `envio_estado IN (PENDIENTE, ENVIADO, FALLIDO)`; FK compuesta `(organizacion_id, usuario_id) → usuarios`; **índice único parcial: una sola PENDIENTE por organización**; `CHECK (estado <> 'USADA' OR usada_at IS NOT NULL)` | `crearInvitacion`, `revocarPendientes`, `marcarEnvio`, `invitacionPorHash`, `ultimaInvitacion` y `consumir` |
| `verificaciones_dominio` | Verificación DNS TXT del dominio | **Sin uso en el código** (H-PLA-07) |

`esquemaDisponible()` comprueba **4** tablas (las de la tabla salvo `verificaciones_dominio`). Si falta alguna con la plataforma habilitada, el arranque falla.

### 2.2 Tablas de otros módulos que escribe `plataforma` (SQL directo, H-PLA-02 / H-18)

| Tabla (dueño) | Operación | Método |
|---|---|---|
| `organizaciones` (seguridad) | `INSERT` (`activa=false`); `UPDATE activa`; `SELECT … FOR UPDATE` | `crearOrganizacionPendiente`, `fijarActiva`, `activarAdmin` y `bloquearOrganizacion` |
| `permisos` (seguridad) | `INSERT … ON CONFLICT (codigo) DO NOTHING` del catálogo `Permisos.CATALOGO` | `crearOrganizacionPendiente` |
| `roles` y `rol_permisos` (seguridad) | Rol `ADMIN` con **todos** los permisos del catálogo | `crearOrganizacionPendiente` |
| `usuarios` y `usuario_roles` (seguridad) | ADMIN inicial **inactivo**, con un hash inutilizable; activación con la contraseña elegida | `crearOrganizacionPendiente` y `activarAdmin` |
| `eventos_auditoria` (seguridad) | `ORGANIZACION_CREADA_PLATAFORMA` y `ADMIN_INICIAL_ACTIVADO` | `crearOrganizacionPendiente` y `activarAdmin` |
| `fuentes_integracion` (integraciones), a través de `FuenteRepositorio` | Lectura y escritura de `configuracion` (JSON: `verificacion` y `confirmacion`) | `PlataformaWazuhService` |

## 3. Configuración (`backend/src/main/resources/application.properties`, líneas 133–139)

| Propiedad | Por defecto | Efecto |
|---|---|---|
| `incidesec.plataforma.habilitada` (`INCIDESEC_PLATAFORMA_HABILITADA`) | `false` | Interruptor general del plano |
| `incidesec.plataforma.url-publica` | vacío | Origen HTTPS de los enlaces de invitación (`validarUrl`). Con la plataforma habilitada y la URL inválida, el arranque falla |
| `incidesec.plataforma.invitacion-horas` | 72 | Acotado a 1–168 |
| `incidesec.plataforma.sesion-minutos` | 120 | Acotado a 5–480; vida **absoluta** de la sesión |
| `incidesec.plataforma.bootstrap.enabled`, `.correo`, `.password` y `.nombre` | `false` y vacíos | *Bootstrap* único del SUPERADMIN; solo por variables de entorno |
| Requisito | — | `MfaDisponibilidad.totp()` debe ser `true` (`INCIDESEC_MFA_TOTP_KEY`); si no, el arranque falla |

## 4. Frontend (`frontend/src/features/plataforma/`)

| Archivo | Función |
|---|---|
| `api/plataformaApi.ts` | `OP = { publica: true, cabeceras: { 'X-Incidesec-Plataforma': '1' } }`. Las 15 llamadas: 13 de `plataformaApi` y 2 de `invitacionApi`. «Pública» quiere decir que un `401` no dispara el cierre de la sesión de organización |
| `pages/PlataformaPage.tsx` (ruta `/plataforma`) | Inicio de sesión con correo, contraseña y código; inscripción con QR (`QrOtpauth`) y confirmación; lista y alta de organizaciones; reenvío, suspensión y reactivación |
| `components/DedicadasWazuh.tsx` | Lista de fuentes dedicadas; confirmar, descartar y retirar |
| `pages/ActivarPage.tsx` (ruta `/activar`) | Lee el token del **fragmento** (`#t=…`, 43 caracteres). Lo **borra** de la barra con `history.replaceState`. Llama a `validar` y, con la contraseña, a `aceptar` |
| `plataforma.test.tsx` | Pruebas del frontend (no documentadas aquí) |

## 5. Pruebas existentes

| Clase | Tipo | `@Test` | Estado |
|---|---|---:|---|
| `PlataformaUnitariasTest` | Unitaria | 3 | PROBADO (histórico) |
| `PlataformaBdTemporalIT` | Integración en la base **temporal** `incidesec_plataforma_tmp` (`scripts/ensayo-plataforma.ps1`; se omite sin `INCIDESEC_PLATAFORMA_TMP_URL`) | 6 | PROBADO (histórico: 6/6 en las reconstrucciones de BD) |

Detalle: `ARCHIVOS/07_PRUEBAS.md`. **No ejecutadas** en esta tarea.
