# 11_PLATAFORMA — Preguntas de defensa

> Respuestas verificadas contra el código el 2026-11-24.

**P1. ¿Qué es el SUPERADMIN y por qué no es un usuario más?**
Es el operador del servicio IncideSec. Tiene una tabla propia (`administradores_plataforma`), una sesión propia (cookie `__Host-incidesec_plat`) y una autoridad propia (`PLATAFORMA_SUPERADMIN`). Los endpoints de organización exigen una `SesionAuthentication`, que el SUPERADMIN no tiene: **no puede leer** incidentes, evidencias, señales, correos ni IA.

**P2. ¿Por qué el TOTP es obligatorio para el SUPERADMIN?**
Porque su cuenta puede crear y suspender organizaciones. Por eso:
- `PlataformaConfig` no arranca sin TOTP disponible;
- `sesiones_plataforma.mfa_verificado_at` es `NOT NULL`;
- `iniciarSesion` exige el código en la misma petición que la contraseña;
- el CHECK de la tabla impide una cuenta `ACTIVO` sin semilla confirmada.

**P3. ¿Cómo se impide reutilizar un código TOTP?**
Con `consumirPaso`: `UPDATE … SET totp_ultimo_paso = ? WHERE id = ? AND totp_ultimo_paso < ?`. Es atómico, así que dos peticiones con el mismo código no pueden ganar las dos (`superadminExigeTotpNoReutilizaCodigos…`).

**P4. ¿Cómo se crea el primer SUPERADMIN si no hay ninguno?**
Con el *bootstrap* (`PlataformaConfig.plataformaBootstrap`), activado por variables de entorno.
- Solo actúa si no existe ningún administrador.
- La cuenta nace `PENDIENTE_MFA`, con una contraseña **temporal**, y tiene **60 minutos** para inscribir el TOTP y cambiarla.
- No hay ningún endpoint que cree SUPERADMIN.

**P5. ¿Cómo se da de alta una organización?**
En una transacción se crean la organización **inactiva**, el rol ADMIN con todos los permisos, el usuario ADMIN **inactivo** (con una contraseña que nadie conoce) y una invitación con el token guardado como hash. **Después del `commit`** se envía el correo. Si el SMTP falla, la organización no se pierde y se puede reenviar.

**P6. ¿Por qué el token de la invitación va en el fragmento `#`?**
Porque el navegador no envía el fragmento al servidor. No queda en los registros, ni en `Referer`, ni lo consume un escáner de enlaces del correo. La página lo lee, lo borra de la barra de direcciones y lo envía por `POST`.

**P7. ¿Se puede activar dos veces la misma invitación?**
No. `consumir` es un `UPDATE … WHERE estado='PENDIENTE' AND expira_at > now()`, dentro de una transacción con `FOR UPDATE` sobre la organización. `activarAdmin` exige además `activo = false` (`dosActivacionesSimultaneasDelMismoEnlaceSoloUnaGana`).

**P8. ¿Cómo se protege contra CSRF si la sesión es una cookie?**
- `SameSite=Strict`.
- En los `POST`, el `Origin` o el `Referer` deben estar en la lista CORS, **y** la petición debe llevar la cabecera `X-Incidesec-Plataforma: 1`.
- Un formulario de otro sitio no puede añadir una cabecera personalizada sin pasar por CORS.

**P9. ¿Por qué la URL de los enlaces no sale de la cabecera `Host`?**
Para impedir la inyección de cabecera `Host`: un atacante podría hacer que el correo apuntara a su dominio y robar el token. La URL es una propiedad validada: solo un origen `https`, sin ruta ni `userinfo`.

**P10. ¿Qué hace la plataforma con Wazuh?**
Confirma que una instalación Wazuh (`host:puerto` más `cluster_uuid`) es **exclusiva** de una organización. Solo lo hace si ninguna otra organización demostró acceso a esa instalación, y solo sobre la prueba exacta que el SUPERADMIN vio (si cambió, `409`). Nunca toca credenciales ni alertas.

**P11. ¿Qué pasa si se suspende una organización?**
`organizaciones.activa=false`. En la siguiente petición, `SesionAutenticador` rechaza las sesiones de sus usuarios. No se borra ningún dato, y la reactivación lo revierte.

**P12. ¿Se puede dejar el sistema sin SUPERADMIN?**
No por la aplicación ni por SQL directo: el trigger `trg_proteger_ultimo_superadmin` impide el `DELETE` y la suspensión del último `ACTIVO`, con un bloqueo *advisory* contra las carreras.

**P13. ¿Qué limitaciones conocidas tiene?**
- El ciclo `seguridad ↔ plataforma` (H-01).
- La escritura directa en las tablas RBAC (H-18).
- El TOTP sin diagnóstico de continuidad de la clave (H-33).
- El autobloqueo por el limitador tras 5 éxitos (H-PLA-04).
- La propiedad del dominio no se verifica (H-PLA-07).

Todo está documentado en `04_HALLAZGOS.md`, y nada se corrigió sin autorización.

**P14. ¿Está habilitado en la demostración?**
Por defecto **no** (`habilitada=false`). Encenderlo exige la V6, la clave TOTP, la URL pública y, para las invitaciones, el SMTP. Las pruebas automatizadas existen y constan aprobadas en cifras históricas; en esta tarea no se ejecutaron.
