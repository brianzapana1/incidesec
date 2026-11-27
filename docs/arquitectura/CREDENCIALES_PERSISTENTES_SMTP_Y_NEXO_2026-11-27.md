# Credenciales persistentes del SMTP propio y estabilidad de Nexo (2026-11-27)

Estado: scripts **creados y probados solo con claves falsas generadas al azar** en Windows (Git Bash); los permisos 600/700 deben comprobarse en Ubuntu. El servicio systemd es un **ejemplo no instalado**. Las claves reales nunca pasaron por esta sesión. La candidata `bf895da` no cambia.

## 1. Qué se entrega (en `smtp/scripts/lab/`; se extraen fuera del repositorio de Ubuntu, como el shim)
| Archivo | Para qué |
|---|---|
| `credenciales-smtp.sh` | `configurar` (pide cada clave con `read -rs`, valida la forma, guarda en archivo 600 dentro de un directorio 700, escritura atómica, pregunta el vencimiento), `estado` (permisos, forma y días a vencer; sin imprimir claves; salida distinta de 0 si algo falla), `probar` (GET `/politicas` y `/ordenes`: 200 = vigente y fuente activa), `ejecutar` (carga las 3 en el entorno del hijo y lanza `validar-f8-real.sh` u otra orden), `rotar`/`recuperar`/`descartar-prev` |
| `smtp-servicio-lanzador.sh` | arranque permanente: lee las 3 claves de `$CREDENTIALS_DIRECTORY` (systemd) o del directorio privado y hace `exec java -jar …` |
| `incidesec-smtp.service.ejemplo` | servicio systemd con `LoadCredential=`, `NoNewPrivileges`, `ProtectSystem=strict`, reinicio automático |
**Ubicación de los secretos:** `~/.config/incidesec/smtp/{ingesta,politicas,ordenes}.key` (directorio 700, archivos 600) y `vigencia.txt` (solo fechas, sin secretos). No se regeneran en cada arranque: se guardan una vez y se reutilizan hasta rotar.

## 2. Comandos en Ubuntu (el propietario; las claves se teclean sin eco y no pasan por el chat)
```bash
cd <clon-incidesec> && git fetch origin
mkdir -p ~/lab-bin ~/incidesec-lab/lanzador
for f in curl_shim.py; do git show origin/main:smtp/scripts/$f > ~/lab-bin/$f; done
git show origin/main:smtp/scripts/lab/credenciales-smtp.sh > ~/lab-bin/credenciales-smtp.sh
git show origin/main:smtp/scripts/lab/smtp-servicio-lanzador.sh > ~/incidesec-lab/lanzador/smtp-servicio-lanzador.sh; chmod 700 ~/incidesec-lab/lanzador/*.sh
bash ~/lab-bin/credenciales-smtp.sh configurar     # una sola vez: 3 claves y sus fechas de vencimiento (hoy: 2027-02-25 según PostgreSQL)
bash ~/lab-bin/credenciales-smtp.sh estado         # permisos 600/700, forma, días a vencer
bash ~/lab-bin/credenciales-smtp.sh probar         # POLITICAS y ORDENES -> HTTP 200 con el túnel y el backend arriba
bash ~/lab-bin/credenciales-smtp.sh ejecutar       # equivale a validar-f8-real.sh con las 3 claves cargadas (desde la raíz del clon; PATH con ~/lab-bin si falta curl)
```
**Rotación:** crear la clave nueva en React (la anterior sigue válida durante el solapamiento) → `rotar AMBITO` (guarda la anterior como `.prev`) → `probar` → si falla `recuperar AMBITO`; si funciona `descartar-prev AMBITO`. **Expiradas o revocadas:** `estado` marca CADUCADA por fecha; `probar` devuelve 401 y no distingue entre inválida, revocada, caducada o fuente inactiva (es intencional: el backend responde igual en todos los casos). **Recuperación:** si se pierde un archivo, no se puede reconstruir (solo se guarda el SHA-256 en la base): generar una clave nueva en React y `configurar`.

## 3. Lo que NO se afirma
- **Permisos 600 no son cifrado:** impiden que otros usuarios de este equipo lean el archivo; `root` y quien tenga el disco lo leen. El cifrado en reposo sería `systemd-creds encrypt` + `LoadCredentialEncrypted=` (no verificado aquí).
- **En RAM el secreto existe en claro** mientras el proceso corre (`/proc/<pid>/environ`, legible por el mismo usuario y root).
- `rm` de la `.prev` no es borrado seguro en discos con journaling.

## 4. Nexo: «modelo ocupado» (causa y cambio)
**Causa (código, `ProveedorLlm`):** un único `Semaphore` justo de **2 cupos** (`incidesec.llm.max-concurrentes`, por defecto 2) lo comparten el asistente conversacional (una respuesta en streaming ocupa un cupo hasta 120 s) y la evaluación de correo; `tryAcquire(2 s)` y, si no hay cupo, `503 LLM_OCUPADO`. Ollama además atiende por su cuenta una petición a la vez según su configuración. **Efecto:** `EvaluadorCorreoLlm` lo convertía en `IA_NO_DISPONIBLE`, que **gasta un intento** de los 6 (esperas 1/2/4/8/16 min) y termina en INCIERTA.
**Cambio (backend, compila y pasa `EvaluadorCorreoLlmTest` 8/8 con un caso nuevo):** `LLM_OCUPADO`/`IA_OCUPADA` ahora es `IA_OCUPADA`; `EvaluacionCorreoProgramado.procesar` **reprograma en 20 s sin gastar intentos**, como máximo 30 min desde la creación; pasado ese plazo cuenta como no disponible. **No resuelto definitivamente:** no hay prueba simultánea real (chat + evaluación) ni se ejecutó `EvaluacionCorreoIT` (escribe en `Incidesec_test` durante F8); el backend en ejecución usa el JAR anterior y recoge el cambio en el próximo reinicio. Pendiente: prueba simultánea (2 chats en streaming + 1 evaluación) midiendo tiempos, y decidir un cupo **reservado** para la evaluación si el asistente sigue compitiendo.

## 5. Conceptos para el manual (resumen; el detalle lo desarrolla ChatGPT)
- **Tres API Keys:** una por función (INGESTA, POLITICAS, ORDENES); una clave robada solo puede hacer lo suyo; cada una se revoca por separado.
- **Dónde está cada dato:** la clave completa solo en el archivo 600 del Ubuntu (y brevemente en la RAM del proceso); en PostgreSQL solo su SHA-256 y el identificador público; en Git, nada.
- **Bash:** `read -rs` lee sin eco ni interpretar `\`; `export` pasa la variable a los procesos hijos (java); un proceso hijo hereda el entorno, no la shell; no hay secretos en `ps` porque no van como argumento.
- **SHA-256 frente a cifrado:** el hash no se revierte (sirve para comprobar, no para recuperar); el cifrado sí se revierte con la clave.
- **Fuente activa frente a credencial vigente:** la credencial puede estar vigente y aun así dar 401 si la fuente está inactiva. **Error real resuelto:** `smtp_propio_lab` estaba inactiva porque `referencia_secreto` estaba vacía (`FuenteValidador.faltantesParaActivar`); tras ponerla y activar, `GET /ordenes`, `/ordenes/veredictos` y `/politicas` dieron 200.
- **401 frente a 200:** 401 = no autenticado (clave inválida/revocada/caducada o fuente inactiva); 200 = autenticado y autorizado para ese ámbito.
