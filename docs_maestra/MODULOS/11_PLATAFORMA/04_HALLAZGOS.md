# 11_PLATAFORMA — Hallazgos de arquitectura y seguridad

> **Sin corregir:** esta tarea no modifica código. Verificados contra `main` en `e5121dd` el 2026-11-24. Usan la misma escala que `../../ARQUITECTURA/01_AUDITORIA_Y_PLAN_DE_MEJORA.md`.
>
> **Verificación:** CONFIRMADO (visto en el código) o PLAUSIBLE (efecto deducido sin ejecución).

**No hay ningún hallazgo de severidad Alta.** Estos controles están presentes:
- contraseña y TOTP obligatorios;
- anti-*replay* atómico;
- tokens de 256 bits guardados como hash;
- cookie `__Host-` con `HttpOnly` y `SameSite=Strict`;
- CSRF por `Origin` más una cabecera propia;
- separación de los planos por tipo de autenticación;
- invitación de un solo uso en el fragmento;
- URL pública configurada (nunca la cabecera `Host`);
- *fail-fast* sin la V6 o sin TOTP;
- protección del último SUPERADMIN.

| Id | Severidad | Verificación | Hallazgo |
|---|---|---|---|
| **H-01** (= H-PLA-01) | Baja (arquitectura) | CONFIRMADO | El ciclo `seguridad ↔ plataforma` **sigue vigente**. Para verlo hay que buscar nombres calificados, no `import` |
| **H-18** (= H-PLA-02) | **Media** (arquitectura; sube desde Baja) | CONFIRMADO | `PlataformaRepositorio` escribe con SQL directo no solo `eventos_auditoria`, sino **7 tablas** de `seguridad` |
| **H-33** (= H-PLA-03) | Media (seguridad y operación) | CONFIRMADO | El TOTP del SUPERADMIN sigue fuera del diagnóstico de continuidad de `INCIDESEC_MFA_TOTP_KEY` |
| H-PLA-04 | Media (disponibilidad del operador) | CONFIRMADO en el código; efecto PLAUSIBLE | El limitador no libera los cupos `plat:ci` ni `plat:ip` tras un éxito: el SUPERADMIN se bloquea solo tras 5 operaciones correctas desde la misma IP en 15 min |
| H-PLA-05 | Baja | PLAUSIBLE | `getRemoteAddr()` detrás de un proxy: sin `forward-headers-strategy` (solo existe en el perfil `staging`), todos los clientes comparten la IP del proxy en los límites y en `ip_origen` |
| H-PLA-06 | Baja (documentación en código) | CONFIRMADO | Javadoc desactualizado y comentario fuera de lugar en `PlataformaConfig` |
| H-PLA-07 | Baja / informativo (diseño) | CONFIRMADO | La propiedad del dominio no se verifica; la tabla `verificaciones_dominio` de la V6 no tiene código |
| H-PLA-08 | Baja | CONFIRMADO | Las sesiones de plataforma no caducan por inactividad: `ultimo_uso_at` se escribe en cada petición y nadie lo lee. No hay tope de sesiones ni «cerrar todas» |
| H-PLA-09 | Baja | CONFIRMADO | `GET /organizaciones` con un tope fijo de 500 y sin paginación |
| H-PLA-10 | Baja | CONFIRMADO | Operaciones de varias sentencias sin transacción (`inscribir`, `iniciarSesion` y `enviar`) |
| H-PLA-11 | Baja | CONFIRMADO | En una carrera por el mismo dominio, la segunda alta recibe `409 CONFLICTO` genérico y no `DOMINIO_DUPLICADO` |
| H-PLA-12 | Baja (código muerto) | CONFIRMADO | `PlataformaRepositorio.admin(UUID)` no tiene llamadores; no existe ningún endpoint para gestionar SUPERADMIN además del *bootstrap* |

## H-01. El ciclo `seguridad ↔ plataforma` sigue vigente

- **Evidencia (2026-11-24):** `seguridad/config/SecurityConfig.java` usa `org.springframework.beans.factory.ObjectProvider<com.incidesec.backend.plataforma.web.PlataformaSesionFilter>` (línea 50) y `com.incidesec.backend.plataforma.web.PlataformaSesionFilter.AUTORIDAD` (68–69), con nombres totalmente calificados. En sentido inverso, `plataforma` importa `SeguridadProperties`, `MfaCripto`, `LimitadorLogin`, `PoliticaPassword`, `Permisos`, `ProteccionCsrf`, `SecurityConfig.escribir` y `ApiException` (`02_MAPA_DE_DEPENDENCIAS.md`).
- **Nota metodológica:** como no hay `import`, `grep "import …plataforma"` **no** lo detecta. Cualquier herramienta de análisis de ciclos debe trabajar sobre el *bytecode* o sobre los nombres calificados.
- **Impacto, alternativas y recomendación:** sin cambios respecto a H-01 en `../../ARQUITECTURA/01_AUDITORIA_Y_PLAN_DE_MEJORA.md`. La propuesta es una `SecurityFilterChain` propia de plataforma, con `@Order` y `securityMatcher`, como `ColectorSecurityConfig`. Riesgo de regresión: medio.

## H-18. Escritura directa en las tablas de Seguridad (alcance ampliado)

- **Evidencia:** `PlataformaRepositorio.crearOrganizacionPendiente` (líneas 161–177) y `activarAdmin` (245–253) escriben en:

| Tabla | Operación |
|---|---|
| `organizaciones` | `INSERT` y dos `UPDATE` |
| `permisos` | `INSERT … ON CONFLICT DO NOTHING` |
| `roles` | `INSERT` |
| `rol_permisos` | `INSERT … SELECT` |
| `usuarios` | `INSERT` y `UPDATE` |
| `usuario_roles` | `INSERT` |
| `eventos_auditoria` | Dos `INSERT` |

  Además, `fijarActiva` y `bloquearOrganizacion` actúan sobre `organizaciones`.
- **Diferencia con lo registrado:** H-18 solo mencionaba `eventos_auditoria`. El acoplamiento real es **todo el modelo RBAC** de `seguridad`.
- **Impacto:**
  - cualquier cambio en las tablas de RBAC (columnas, reglas, auditoría) debe replicarse a mano en este SQL;
  - las reglas de `seguridad` (por ejemplo, `AuditoriaService.guardar` o la validación de roles) no se aplican aquí.

  Hoy es **correcto y atómico**: una sola transacción, y la base protege con FK y CHECK.
- **Alternativas:**
  1. Un servicio de `seguridad` («crear organización con su administrador inicial») que `plataforma` llame. Aumenta la dependencia `plataforma → seguridad`, que ya existe, pero centraliza las reglas.
  2. Mantenerlo y documentarlo.
- **Recomendación:** la 1, cuando se autorice tocar código. Hasta entonces, la severidad sube a **Media** por el alcance real.

## H-33. TOTP de plataforma sin control de continuidad de la clave

- **Evidencia (2026-11-24):**
  - `PlataformaService.inscribir` (línea 117) cifra con `MfaCripto.cifrar`; `confirmar` (135) e `iniciarSesion` (145) descifran;
  - `PlataformaRepositorio.guardarTotpPendiente` (102–104) guarda el resultado **sin** versión de clave;
  - `seguridad/mfa/DiagnosticoClaveTotp` solo consulta `factores_mfa` (líneas 46, 48 y 67), **no** `administradores_plataforma`.
- **Consecuencia:** si cambia o se pierde `INCIDESEC_MFA_TOTP_KEY`, el SUPERADMIN no puede descifrar su semilla, **no puede entrar**, y el arranque no lo advierte. Recuperarse exige intervenir la BD: el *bootstrap* solo renueva altas `PENDIENTE_MFA`.
- **Recomendación:** igual que en H-33 (diagnóstico de descifrado al arrancar, o una huella de versión con una migración aprobada). **Mientras tanto:** conservar la clave (`mfa-lab.ps1 Exportar`) antes de cualquier demostración.

## H-PLA-04. El SUPERADMIN puede bloquearse a sí mismo

- **Evidencia:**
  - `PlataformaService.limitar` (líneas 80–87) reserva tres cupos en cada `inscribir`, `confirmar` e `iniciarSesion`;
  - `LimitadorLogin.reservarTodos` solo devuelve los cupos cuando **otro** cupo está lleno;
  - tras un inicio correcto, solo se ejecuta `limitador.reiniciar("plat:c:" + correo)` (línea 149);
  - `plat:ci:<correo>|<ip>` (máximo 5) y `plat:ip:<ip>` (máximo 50) **no** se liberan.
- **Efecto deducido:** el sexto inicio de sesión **correcto** desde la misma IP en 15 min (`SeguridadProperties.login.ventanaMinutos`, 15 por defecto) responde `429`. En una demostración con varios inicios de sesión seguidos, por ejemplo al probar el cierre de sesión, puede ocurrir.
- **No cubierto por pruebas:** `PlataformaBdTemporalIT` usa un limitador simulado.
- **Contraste:** el inicio de sesión de la **organización** sí lo hace bien. `AuthService` (líneas 112–114) ejecuta, tras el éxito, `reiniciar(claveCuentaIp)`, `reiniciar(claveCuenta)` y `liberar(claveIpOrg)`.
- **Recomendación:** aplicar el mismo patrón en `iniciarSesion` y en `confirmar`: `reiniciar("plat:ci:…")`, `reiniciar("plat:c:…")` y `liberar("plat:ip:…")`. Es un cambio de tres líneas, que requiere autorización y una prueba con el limitador real.

## H-PLA-05. IP del cliente detrás de un proxy

- **Evidencia:** el controlador pasa `req.getRemoteAddr()`. `server.forward-headers-strategy=native` solo aparece en `application-staging.properties` (línea 7).
- **Impacto:** si se despliega detrás de un proxy (Caddy o Cloudflare Tunnel) sin ese perfil:
  - los cupos por IP (`plat:ip`, `inv:ip`) son **compartidos** por todos los clientes: un atacante agota el cupo de todos;
  - `ip_origen` registra la IP del proxy.
- **Recomendación:** documentar el perfil obligatorio. Es el mismo riesgo que el comentario de `application.properties`, línea 40, ya señala para la organización.

## H-PLA-06. Comentarios desactualizados en `PlataformaConfig`

- **Evidencia:**
  - el Javadoc de la clase (líneas 32–33) dice «requiere la migracion V6 (propuesta, NO aplicada)»; `PlataformaRepositorio`, en su Javadoc de las líneas 15–16, dice «aplicada en `Incidesec_test` el 2026-11-13»;
  - el comentario «Desactiva el registro automatico como filtro de servlet…» (línea 88) está encima de `plataformaWazuhService` y no de `registroFiltroPlataforma`;
  - el mensaje de error de `plataformaRepositorio` también dice «propuesta, no aplicada».
- **Recomendación:** corregirlos en el próximo cambio de código autorizado.

## H-PLA-07. Sin verificación de la propiedad del dominio

- **Evidencia:** `crearOrganizacion` solo valida la **sintaxis** del dominio y que no esté duplicado. `verificaciones_dominio` (V6, líneas 64–79) no aparece en ningún archivo de `backend/src/main/java`. `InvitacionService` declara que verifica el **correo**, no el dominio.
- **Impacto:** el dominio se usa para iniciar sesión (`AuthService` y `buscarPorDominio`). Un SUPERADMIN podría registrar el dominio de otra empresa y bloquear su alta legítima posterior con `DOMINIO_DUPLICADO`. Es un riesgo de **confianza en el operador**, no de un atacante externo.
- **Recomendación:** documentarlo como límite del alcance. Implementar la verificación DNS TXT sería una **funcionalidad nueva**: requiere aprobación.

## H-PLA-08. Ciclo de vida de las sesiones de plataforma

- **Evidencia:**
  - la vida es absoluta (`expira_at` = el inicio más 120 min);
  - `tocarSesion` hace un `UPDATE` de `ultimo_uso_at` en **cada** petición, pero ninguna consulta lo usa;
  - no hay un tope de sesiones por administrador, ni una revocación global.
- **Recomendación:** un control de inactividad, como en la sesión de organización, o eliminar la escritura si no se va a usar.

## H-PLA-09. Lista de organizaciones sin paginación

`organizaciones(500)` (`PlataformaService`, línea 169). Con más de 500 organizaciones, las más antiguas no aparecen. Es irrelevante para el alcance de MYPES del proyecto.

## H-PLA-10. Pasos sin transacción

- **Evidencia:**
  - `inscribir`: `guardarTotpPendiente` y `evento`;
  - `iniciarSesion`: `consumirPaso`, `crearSesion` y `evento`;
  - `enviar`: `marcarEnvio` y `evento`.

  Cada sentencia va en *autocommit* por separado.
- **Impacto:** un fallo intermedio deja un evento sin registrar o un paso TOTP consumido sin sesión. No hay riesgo de seguridad: en el segundo caso, el usuario espera al siguiente código.
- **Recomendación:** aceptarlo, o envolverlo en `TransactionTemplate` si se quiere una auditoría exacta.

## H-PLA-11. Código de error en la carrera por el dominio

El índice `ux_organizaciones_dominio_vigente` garantiza la integridad. La segunda alta concurrente recibe `409 CONFLICTO` (`DuplicateKeyException`) en lugar de `409 DOMINIO_DUPLICADO`. Solo afecta al mensaje.

## H-PLA-12. Gestión de SUPERADMIN y código muerto

- `PlataformaRepositorio.admin(UUID)` (líneas 79–81) no tiene llamadores (verificado con `grep`).
- No hay endpoints para crear un segundo SUPERADMIN, suspender uno o recuperar el MFA. El estado `SUSPENDIDO` existe en la tabla, pero solo se puede fijar con SQL manual.
- **Recomendación:** mantenerlo así, porque reduce la superficie de ataque, o eliminar `admin(UUID)`. Documentar el procedimiento manual de recuperación junto a H-33.
