# Material técnico para ChatGPT y la defensa: credenciales, autenticación y correo (2026-11-26)

Cada afirmación marcada **(código)** se comprobó en el archivo citado el 2026-11-26; las marcadas **(conceptual)** son conocimiento general, no una propiedad de IncideSec, y deben contrastarse con la referencia oficial antes de citarlas en la memoria. Lo diseñado, lo implementado y lo validado se distinguen siempre; el SMTP propio en producción pública es **NO-GO** (F9).

## 1. Claves de API de máquina (colectores y el SMTP propio)
- **Formato (código, `ClaveApi`):** `isc_<identificador>.<secreto>`. Identificador público de 24 caracteres alfanuméricos (localiza la fila; no es secreto). Secreto de 32 bytes de `SecureRandom` (256 bits) en Base64 URL sin relleno (43 caracteres). Patrón aceptado `^isc_([A-Za-z0-9]{16,32})\.([A-Za-z0-9_-]{43})$`. Cabecera HTTP `X-Incidesec-Api-Key`.
- **Qué se guarda (código):** solo `SHA-256(secreto)` en hexadecimal, jamás el secreto. Con 256 bits de entropía no hace falta una función lenta (BCrypt aportaría coste por petición sin ganancia): decisión de diseño **que debe defenderse** (el propio código dice que no fue revisada por un experto externo). Comparación de huellas con `MessageDigest.isEqual` (tiempo constante), incluso contra una huella ficticia cuando el identificador no existe.
- **Qué responde al fallar (código, `AutenticadorColector`):** un único `401 CLAVE_API_INVALIDA` para formato malo, identificador desconocido, secreto erróneo, credencial revocada o vencida (no revela cuál); límites de intentos fallidos por IP y de peticiones por credencial (429); los fallos con credencial conocida se auditan como mucho una vez por minuto, sin el secreto.
- **Vigencia (código):** la consulta de autenticación exige credencial ACTIVA, no vencida, **fuente ACTIVA y no borrada** y organización activa. La organización y la fuente salen de la fila de la credencial, **nunca** del cuerpo ni de cabeceras del cliente.
- **Ámbitos por función (código, H-14):** `INGESTA`, `POLITICAS`, `ORDENES`. Cada clave sirve para una sola función y `ColectorSecurityConfig` la convierte en una única autoridad (`COLECTOR_<ámbito>`); `/api/ingesta/correo/politicas/**` exige POLITICAS y `/api/ingesta/correo/ordenes/**` exige ORDENES. Una clave robada de INGESTA no puede confirmar políticas ni órdenes de liberación.
- **Generar y emitir (código, `CredencialFuenteService`):** pide la contraseña actual (reautenticación), la fuente debe ser PUSH, y para POLITICAS/ORDENES el operador debe tener `CORREO_POLITICAS_PUBLICAR` / `CORREO_LIBERAR_APROBAR`. Una fuente CORREO admite **una** clave vigente por función (`GATEWAY_YA_REGISTRADO`); se muestra **una sola vez**.
- **Rotación y revocación (código):** `rotar` emite una clave nueva con la misma función y deja la anterior válida solo durante un solapamiento (24 h por defecto; 0 = revocar de inmediato); `revocar` invalida de inmediato. Todo se audita (`CREDENCIAL_FUENTE_CREADA`, etc.) sin el secreto.
- **Cómo la usa el SMTP (código, `validar-f8-real.sh`):** `curl -H @archivo` con la cabecera en un archivo 0600 que se borra enseguida, para que la clave no aparezca en `ps` ni en el historial; las claves se leen con `read -rs`.

## 2. Máquinas frente a usuarios
| | Usuario de organización | Colector / SMTP propio | SUPERADMIN (plataforma) |
|---|---|---|---|
| Credencial | contraseña (+ TOTP) | clave de API por ámbito | contraseña + TOTP propio |
| Portador | cookie de sesión **opaca**, HttpOnly (el frontend no ve el token) | cabecera `X-Incidesec-Api-Key` | cookie de plataforma propia (SameSite=Strict) |
| Protecciones | CSRF (`X-XSRF-TOKEN`), MFA, revalidación de sesión y permisos en BD en cada petición | sin sesión, sin CSRF; hash SHA-256, ámbito, límites, auditoría | solo `/api/plataforma/**`, autoridad `PLATAFORMA_SUPERADMIN` |
| Cadena de seguridad | `SecurityConfig` | `ColectorSecurityConfig` (separada) | `PlataformaSesionFilter` |
(código: `AutenticadorColector` «no conoce sesiones, cookies ni CSRF».)

## 3. Roles, permisos, techo de privilegios y alta de organizaciones
Permisos por recurso (`Permisos.CATALOGO`, 37 hoy); roles por organización; el rol ADMIN es inmutable por la API; **techo de privilegios**: un operador solo da a un rol permisos que él mismo posee (`RolAdminService`); organización efectiva siempre de la sesión; recurso de otra organización = 404. Alta de organizaciones y capacidades: `DISENO_ALTA_ORGANIZACIONES_Y_CAPACIDADES.md`. Bloqueo y procedimiento de permisos de F8: `docs/estado/PROCEDIMIENTO_PERMISOS_CORREO_F8_2026-11-26.md`.

## 4. SSH, TLS, API Key, OAuth2, mTLS y HMAC (conceptual)
| Mecanismo | Qué autentica / protege | Dónde aparece aquí | Límite |
|---|---|---|---|
| **SSH** | acceso remoto cifrado; autentica a la persona/equipo con clave o contraseña; reenvía puertos | túnel `ssh -R` Ubuntu←Windows (laboratorio) | no es autenticación de la aplicación: solo el canal |
| **TLS** | cifra el canal y autentica al **servidor** con su certificado (y verifica nombre/CA) | HTTPS hacia Wazuh (siempre verificado), STARTTLS del SMTP (F7), Cloudflare | por sí solo no identifica al cliente |
| **API Key** | un secreto compartido que identifica a una máquina/aplicación | colectores y SMTP propio | quien la roba la usa; por eso: ámbito, vigencia, rotación, revocación, hash y límites |
| **OAuth2** | delegación de acceso con tokens de corta vida emitidos por un servidor de autorización | **no se usa**; sería la alternativa si hubiera terceros delegando | más piezas (servidor de autorización, ciclos de tokens) |
| **mTLS** | TLS donde **ambos** extremos presentan certificado | **no se usa** | exige una PKI y su gestión de certificados |
| **HMAC** | firma de cada mensaje con un secreto compartido (integridad y autenticidad por petición) | **no se usa** (la integridad de las políticas se protege con huella SHA-256 + canal TLS; no hay firma propia, lo dice `gateway/README.md`) | no cifra; también exige un secreto compartido |
Por qué API Key aquí: es lo más simple que cumple (máquina a máquina, una función por clave, revocable, auditable) sin una PKI ni un servidor OAuth; sus límites están declarados.

## 5. Flujo real de correo en F8 (clases y métodos)
SMTP (Java): `ServidorSmtp` recibe → `ColaDurable` acepta en `PENDIENTE_EVALUACION` (`Evaluaciones.pendiente`) → `Integracion.evaluacion` envía la entrada mínima (`Evaluaciones.entrada`, `ClienteIncideSec`, ámbito INGESTA) a `POST /api/ingesta/correo/evaluaciones` → backend: `EvaluacionCorreoService` registra → `EvaluacionCorreoProgramado.tic/procesar` llama a `ClienteIa` (FastAPI, TF-IDF + LinearSVC) y a `EvaluadorCorreoLlm` (Ollama/Qwen) → `MotorCorreo` decide de forma determinista (exige coincidencia de las dos IA o la regla técnica de adjunto peligroso) → cierra (`cerrar`) y expone el veredicto → SMTP `Integracion.veredictos` lo pide a `GET …/ordenes/veredictos` (ámbito ORDENES) y `Evaluaciones.aplicar/resolver` cambia el estado con comparar-y-cambiar y hash → `EntregaMaildir` entrega solo `PENDIENTE_ENTREGA` o `LIBERADO`. Alertas: `Integracion.evaluacion` registra a los 60 min sin veredicto (H-F8-01).
Alternativas descartadas (decisiones): Postfix + Rspamd + Lua + adaptador Python (gateway histórico de Azure, conservado como evidencia); un solo modelo multiclase mezclado (corpus de distintos idiomas; ver diagnóstico de IA 1); decisión solo por IA 1 o solo por Nexo (se exige coincidencia).

## 6. SMTP empresarial permanente, con y sin servidor de correo existente
- **Estado real:** el SMTP propio **recibe, analiza, evalúa y entrega a Maildir local**; no reenvía por SMTP saliente ni sirve IMAP (decisiones vigentes: sin Postfix/Rspamd/Dovecot en el servidor nuevo, y **sin SMTP saliente nuevo sin autorización**). F9 (recepción pública) es NO-GO hasta cumplir puertas.
- **Diferencias:** *Maildir* = formato de carpeta en disco (un archivo por mensaje) donde el SMTP deja la copia; *reenvío SMTP* = entregar el mensaje a otro servidor por SMTP (relay); *IMAP* = protocolo para que un cliente de correo **lea** un buzón remotamente (necesita un servidor IMAP que lea el Maildir). Maildir **no** equivale a IMAP ni a webmail ni a reenvío a Gmail.
- **Empresa con servidor de correo existente:** el modelo natural sería *puerta de entrada*: MX → SMTP propio → (veredicto) → **reenvío** al servidor de la empresa. **Requiere una función de reenvío que hoy no existe** y una decisión de arquitectura.
- **Empresa sin servidor:** el correo quedaría en Maildir y solo se lee con el visor de laboratorio; para uso diario haría falta un lector (IMAP o webmail), **fuera del alcance actual**.
- **Configuración permanente (conceptual, no validada para producción):** servicio gestionado (systemd) con reinicio, certificado TLS público, cola y buzones en disco con respaldo, DNS (MX, SPF, DKIM, DMARC) y política de retención; antes, F9 con puertas explícitas (TCP 25, reputación, antirelay, DNS real).

## 7. Qué falta para completar este material
Fichas A–J por clase de las partes tocadas (`docs_maestra`), reverificación de lo marcado (código) cuando cambie, y referencias oficiales verificadas (RFC de TLS/SMTP/SPF/DKIM/DMARC, OAuth 2.0, NIST) antes de citarlas.
