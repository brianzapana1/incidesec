# 03. Bootstrap del primer SUPERADMIN y alta de organizaciones

Estado: **IMPLEMENTADO** (código existente: `PlataformaConfig.plataformaBootstrap`, `PlataformaService`, `InvitacionService`).
- **PROBADO** con `PlataformaBdTemporalIT` 6/6 y con el arranque `staging` sobre la base final (`README_INSTALACION.md` §6).
- **NO VALIDADO** con un teléfono real sobre la URL pública.

No hay SQL ni contraseña fija en el repositorio: la cuenta la crea la aplicación al arrancar, una sola vez.

## Qué datos usa el login
| Pantalla | Dominio | Correo | Contraseña | Segundo factor |
|---|---|---|---|---|
| `/plataforma` (SUPERADMIN) | No se usa: la plataforma no pertenece a ninguna organización | El correo que el estudiante escribe en `-BootstrapSuperadmin` | Temporal en el primer acceso; después, la que el estudiante elija | TOTP obligatorio (aplicación de autenticación) |
| `/login` (administrador de una organización) | El dominio de la organización creada, por ejemplo `incidesec.mayecy.com` | El correo indicado al crear la organización | La que el administrador elige al abrir la invitación | Según la política de la organización |

## Pasos
1. **Base y servicio:** `.\deploy\demo-windows\preparar-bd.ps1` (una vez).
2. **Primer arranque con bootstrap:** `.\deploy\demo-windows\iniciar-demo.ps1 -Smtp -BootstrapSuperadmin`.
   - Pide el correo (el buzón real del estudiante) y una contraseña TEMPORAL de 15 caracteres o más, oculta.
   - La contraseña solo vive en ese proceso: no se guarda en disco, Git ni registros.
   - Resultado: cuenta `PENDIENTE_MFA` con cambio de contraseña obligatorio (registro: `SUPERADMIN inicial creado`).
   - Si ya existe un SUPERADMIN, el bootstrap no hace nada (o renueva un alta vencida).
3. **Detener y arrancar sin bootstrap:** Ctrl+C y luego `.\deploy\demo-windows\iniciar-demo.ps1 -Smtp`. El bootstrap no debe quedar encendido.
4. **Primer acceso:** abrir `https://demo.incidesec.mayecy.com/plataforma` e ingresar el correo y la contraseña temporal. Después:
   - escanear el QR con Google o Microsoft Authenticator y confirmar con un código;
   - elegir la contraseña definitiva.
   - Ventana de alta: 60 minutos desde el bootstrap (`PlataformaService.VENTANA_ALTA`). Si vence, repetir el paso 2 con una contraseña temporal nueva (renovación).
5. **Crear una organización:** en `/plataforma` → organizaciones, cargar:
   - el nombre;
   - el dominio (por ejemplo `incidesec.mayecy.com`);
   - el correo del administrador inicial.

   IncideSec envía la invitación por el SMTP real. El enlace lleva el token en el fragmento `#` y vence en 72 h. Sin SMTP la invitación queda `FALLIDO` y se reenvía después.
6. **Activación:** el administrador abre el enlace (`/activar`), elige su contraseña y entra por `/login` con dominio, correo y contraseña. Luego configura MFA desde su perfil o desde la política de la organización.
7. **Gestión:** desde `/plataforma`, el SUPERADMIN lista, suspende y reactiva organizaciones y reenvía invitaciones. No ve incidentes ni datos internos de las organizaciones.

## Respaldo de las claves
`%LOCALAPPDATA%\IncideSec\demo\totp.key` y `mfa-secret.key` (DPAPI) se generan una vez. Perder `totp.key` invalida todos los TOTP inscritos. Para respaldarlas, exportarlas cifradas fuera de OneDrive. No hay script de exportación para la demo: es PENDIENTE (`mfa-lab.ps1 Exportar` solo cubre el laboratorio).
