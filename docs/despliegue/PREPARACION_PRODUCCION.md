# Preparación de staging y producción (2026-11-12)

Estado: **DISEÑADO. Nada publicado.** No se contrató ningún servicio, no se modificó DNS y no se abrió ningún túnel.
Complementa, sin repetir: `DIAGNOSTICO_DESPLIEGUE.md` (bloqueantes B1–B15 y ensayo del 2026-11-11), `GUIA_STAGING_PRIVADO.md` (puesta en marcha), `MFA_STAGING.md` y `GUIA_EVALUADORES.md`.

## 1. Lista de comprobación del staging privado
| Requisito | Estado | Dónde |
|---|---|---|
| Base independiente `incidesec_staging` (nunca `incidesec_dev` ni `Incidesec_test`) | Preparado y ensayado en el portátil (2026-11-11) | `deploy/staging/preparar-bd.sh`, B1 |
| Rol de BD con privilegios mínimos (`incidesec_app`) | Preparado y ensayado | B5 |
| Solo datos ficticios; cuentas de evaluador | Diseño; **cuentas no creadas** | `GUIA_STAGING_PRIVADO.md` §4, B13 |
| HTTPS en un solo origen (Caddy, Let's Encrypt) | Preparado; **no ejecutado** (no hay VPS ni dominio) | `deploy/staging/Caddyfile`, B12 |
| Cookie `__Host-` Secure/HttpOnly/SameSite=Strict, CSRF, `Origin` | Ensayado con el perfil `staging` en el portátil | B2, B7 |
| CSP, HSTS, `Referrer-Policy`, `X-Frame-Options` | En Caddy; `Referrer-Policy` también en el backend desde 2026-11-12 | `Caddyfile`, `SecurityConfig` |
| CORS = origen público | Variable `INCIDESEC_CORS_ORIGINS` | B7 |
| Secretos fuera del repositorio | `.env` con permisos 600, generado en el servidor | B4 |
| Respaldos | `deploy/staging/respaldo.sh`; **restauración no probada en un servidor** | B11 |
| Monitoreo | **Pendiente**: solo registros de Caddy y del backend (sin cabeceras sensibles). Falta alerta de caída y de espacio en disco | — |
| SMTP real (OTP por correo e invitaciones) | **Bloqueado**: requiere proveedor y credenciales del estudiante | `GUIA_SMTP_Y_OTP_CORREO.md` §3.1, B8 |
| Verificación de enlaces de invitación | Implementado detrás de V6; **V6 no aplicada** | `PROPUESTA_SUPERADMIN_PLATAFORMA.md` §8 |
| MFA TOTP | Apagado en staging: `GuardiaTotpLaboratorio` solo lo permite con el perfil `test` (decisión pendiente) | B3, `MFA_STAGING.md` |
| Límites del LLM | En código: 2 consultas concurrentes, 20 preguntas por usuario cada 10 min, 12 000 caracteres de contexto, 700 tokens, 120 s | `application.properties` (`incidesec.llm.*`) |
| Ollama nunca expuesto | El cliente solo acepta loopback salvo `incidesec.llm.permitir-remoto=true` | `ProveedorLlm` |

## 2. Opciones para el LLM en staging
El modelo validado en el laboratorio es `qwen2.5:7b-instruct` en Ollama, en el portátil del estudiante. Las cifras de costo y latencia **no se midieron**: se indican como «por verificar».

| Opción | Cómo funciona | Ventajas | Riesgos y límites |
|---|---|---|---|
| **A. VPS sin LLM** | `INCIDESEC_LLM_HABILITADO=false`. El asistente responde `LLM_DESHABILITADO`; el resto del sistema funciona | Lo más simple y barato. Ningún dato sale del VPS. Nada que exponer | El tribunal no ve el asistente en vivo en staging |
| **B. VPS + LLM en el portátil** | Ollama sigue en `127.0.0.1` del portátil. Un canal privado (WireGuard o Tailscale) lo une al VPS. El backend del VPS usa la IP privada con `permitir-remoto=true` | Reutiliza el modelo ya validado. Sin costo de GPU | El portátil debe estar encendido durante la evaluación. Los datos ficticios viajan al portátil. Hay que restringir el canal al puerto 11434 y solo desde el VPS. Latencia por verificar |
| **C. VPS con GPU** | Ollama en el mismo VPS, ligado a `127.0.0.1` | Asistente siempre disponible; nada sale del servidor | Costo mensual alto (por verificar). Más superficie que administrar |
| **D. Proveedor externo (API compatible con OpenAI)** | `INCIDESEC_LLM_URL` del proveedor, `INCIDESEC_LLM_API_KEY`, `permitir-remoto=true` | Sin hardware propio | Los datos de incidentes salen a un tercero. Exige términos de tratamiento de datos y autorización expresa. No aceptable con datos reales de una PYME sin esa revisión. Requiere validar que el modelo respete citas y redacción |

**Recomendación:** opción **A** para el staging del tribunal, y una demostración del asistente en el portátil (laboratorio). La opción **B** solo si el tribunal pide el asistente en vivo en staging, con canal privado y el portátil disponible. Las opciones C y D requieren decisión de costo y de privacidad del estudiante.

En todas las opciones: Ollama nunca escucha en una interfaz pública, el LLM no ejecuta SQL ni decide qué datos ve (lo decide Spring por organización y permisos), y las respuestas no citan referencias que no existan.

## 3. Bloqueantes y pendientes registrados (no se ocultan)
| # | Pendiente | Tipo |
|---|---|---|
| P1 | VPS, dominio, certificado y correos de los evaluadores | Decisión y gestión del estudiante |
| P2 | Cuentas de evaluador | Se crean tras el bootstrap de staging |
| P3 | SMTP real (OTP por correo e invitaciones) | Credenciales del estudiante |
| P4 | Aplicar V6 (SUPERADMIN) en `Incidesec_test` y después en staging | Aprobación específica + respaldo verificable |
| P5 | TOTP fuera del laboratorio (staging) | Decisión: reemplazar `GuardiaTotpLaboratorio` con su prueba |
| P6 | Matriz de riesgo 5×5 sin modelo aprobado por la organización | Los modelos no aprobados no se presentan como aprobados |
| P7 | IA multiclase sin etiquetas humanas | Sin modelo validado, la clasificación queda NO DISPONIBLE |
| P8 | n8n | Solo diseño; nunca decide sobre seguridad |
| P9 | Postfix/Rspamd | Pendiente; el SMTP saliente de OTP no es ese gateway |
| P10 | Wazuh real | Cliente PULL probado solo contra un simulador; Wazuh no está instalado |
| P11 | Usabilidad con personas | Cuestionario listo en `GUIA_EVALUADORES.md`; sin participantes todavía |
| P12 | Monitoreo y prueba de restauración del respaldo | Pendiente en el servidor |

## 4. Actualización del 2026-11-15

Las secciones 1 a 3 son del 2026-11-12. Cambios desde entonces: V6 y V7 están aplicadas en `Incidesec_test` (47 tablas), el despliegue de staging usa ya el SQL de 47 tablas (`deploy/staging/preparar-bd.sh`, sin ensayar), existe la parte 1 del adaptador del gateway (`gateway/`) y hay un flujo de CI preparado (`.github/workflows/ci.yml`, sin ejecutar: el repositorio no tiene remoto). El veredicto vigente está en `MATRIZ_GO_NOGO_PRODUCCION.md`.

### 4.1 Entornos y secretos

| Entorno | Base | Dónde viven los secretos | Regla |
|---|---|---|---|
| Desarrollo | `incidesec_dev` | DPAPI en `%LOCALAPPDATA%\IncideSec` (`iniciar.cmd dev`) | Solo arranque y lectura |
| Pruebas y laboratorio | `Incidesec_test` | DPAPI (`iniciar.cmd lab`, `entorno-pruebas.ps1`) | Única base de pruebas |
| Staging | `incidesec_staging` | `deploy/staging/.env`, `.env.smtp` y `secrets/` (modo 600, ignorados por Git) | Solo datos ficticios |
| Producción | Por definir (ver 4.3) | Gestor de secretos del servidor: Docker secrets o `LoadCredential=` de systemd | Secretos nuevos, generados en el servidor |

Ningún secreto de desarrollo, pruebas o staging se reutiliza en producción. Lista de variables: `backend/README.md` §3. Plantilla sin valores reales: `deploy/staging/.env.ejemplo` (no existe ni se usa un `.env` en la raíz del repositorio).

### 4.2 Clave maestra V7 en producción

Mecanismo y laboratorio: `docs/arquitectura/ESQUEMA_ACADEMICO_1_0.md` §6. Para producción:

| Tema | Procedimiento | Estado |
|---|---|---|
| Provisión | Generar la clave **en el servidor** (`openssl rand -base64 32`, `umask 077`) en un archivo `0400` del usuario del servicio, referido por `INCIDESEC_CREDENCIALES_CLAVE_ARCHIVO`. En staging: `deploy/staging/secrets/credenciales.clave` montado de solo lectura | Preparado en el compose; sin ensayar |
| Clave del portátil | **No se copia.** DPAPI la liga a un usuario y a un equipo Windows; un servidor Linux no puede leerla y exportarla la expondría. Las credenciales salientes se registran de nuevo desde la interfaz en el entorno nuevo | Regla |
| Respaldo | Copia de la clave fuera de la base y **separada** de los respaldos de PostgreSQL (gestor de secretos o medio fuera de línea). Sin la clave, un respaldo restaurado no descifra las credenciales: fallo seguro, se registran otra vez | Pendiente: decidir el lugar |
| Rotación | Clave nueva como vigente y la anterior en `INCIDESEC_CREDENCIALES_CLAVES_ANTERIORES`; `CredencialSalienteService.recifrarPendientes()` re-cifra | **Pendiente:** ese método no tiene endpoint ni tarea que lo invoque |
| Recuperación ante pérdida | No existe recuperación de la clave. Se genera una nueva y se registran de nuevo las credenciales | Documentado |
| Compromiso de la clave | Rotar la clave y cambiar en Wazuh las contraseñas de las cuentas de servicio afectadas | Procedimiento sin ensayar |

### 4.3 PostgreSQL

- La aplicación se conecta con `incidesec_app` (sin superusuario, sin DDL, sin `TRUNCATE`; solo `SELECT` e `INSERT` en `eventos_auditoria`; sin `DELETE` ni `UPDATE` en los historiales inmutables). El propietario solo se usa para crear el esquema y en el arranque único de bootstrap.
- `BootstrapRunner` solo acepta `Incidesec_test` e `incidesec_staging` (D-DEP-01). **Una base de producción con otro nombre exige una decisión nueva** y cambiar esa guarda con su prueba. No se cambió.
- Flyway sigue apagado. Una instalación nueva usa el SQL de 47 tablas; una actualización de esquema, scripts controlados de `backend/sql/` con respaldo previo.
- Sin definir: retención de `eventos_auditoria`, de señales y de notificaciones; cifrado del disco y de los respaldos; copia fuera del servidor.

### 4.4 Qué se aloja dónde

| Servicio | Qué es | Puede ir junto a IncideSec |
|---|---|---|
| Frontend y backend de IncideSec | Sitio estático y JAR detrás de un proxy HTTPS | — |
| PostgreSQL | Base de IncideSec | Sí (red interna, sin puerto público) o servicio administrado |
| Servicio de IA (Python) y Ollama | Auxiliares, solo en loopback | Sí; Ollama exige memoria o GPU |
| Gateway de correo (Postfix, Rspamd, adaptador) | Recibe el correo de la empresa; necesita el puerto 25 | Mejor en una máquina aparte: otro perfil de riesgo |
| Wazuh (Manager e Indexer) | Fuente de señales | Aparte; puede ser de la empresa o no existir |
| Buzón final | Microsoft 365, Google Workspace, Dovecot u otro | Es del cliente; IncideSec no lo aloja |
| SMTP saliente de notificaciones | Relay autenticado por 587 para OTP y avisos | Servicio externo; no es el gateway |

Opciones de alojamiento de la aplicación, sin compra ni contratación realizada: un VPS con Docker Compose (lo que prepara `deploy/staging/`), un servidor físico o una VM de la empresa con el mismo compose, o una nube con PostgreSQL administrado. Azure, Tailscale, Nginx y un VPS de pago son elecciones del laboratorio, no requisitos del producto. Comparación de nubes: `NUBE_GRATUITA_GO_NOGO.md` y `NUBE_INCIDESEC_LLM_GO_NOGO.md`.

### 4.5 Operación

| Tema | Estado |
|---|---|
| Comprobación de vida | `GET /api/auth/me` responde 401 (compose y `probar-arranque.ps1`). No hay comprobación de disponibilidad que consulte la base ni Actuator |
| Parada | La de Spring Boot por defecto; sin prueba de parada con peticiones en curso |
| Reinicio | `restart: unless-stopped`; sin ensayar en un servidor |
| Registros | Texto en la salida estándar con rotación de Docker; Caddy en JSON sin cabeceras sensibles. Sin agregación ni alertas |
| Actualización y vuelta atrás | `GUIA_STAGING_PRIVADO.md` §3, pasos 10 y 11 (escritos el 2026-11-15): respaldo, imagen anterior etiquetada, versión nueva, comprobación; vuelta atrás con la imagen anterior y el respaldo. Sin ensayar |
| CI | Preparado, sin ejecutar. Sin despliegue automático |
