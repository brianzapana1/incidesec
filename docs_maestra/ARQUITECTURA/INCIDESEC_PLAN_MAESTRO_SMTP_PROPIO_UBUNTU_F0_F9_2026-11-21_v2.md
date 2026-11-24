# IncideSec — Plan maestro congelable del servidor SMTP propio en Ubuntu


> **Lectura guiada y autoridad del documento.** La Parte I conserva el plan F0–F9 inicial, con las actualizaciones de estado. La **Parte II** es el manual de conceptos, decisiones, pruebas, operación y defensa incorporado por ChatGPT. Los ejemplos son didácticos, no registros de ejecución. El software y la documentación técnica de Claude son referencias separadas: **no se declara superada una prueba que no hayamos observado**.

### Índice de estudio

- **Parte I (§1–§11):** alcance, arquitectura, puertos, decisiones, F0–F9, riesgos, SSH y Git.
- **Parte II (§12–§30):** desde la red y TCP hasta el correo completo, MTA/IMAP/Dovecot, TLS, seguridad, pruebas, CLI, diagramas, arquitectura de validación y defensa.
- **Anexo (§31):** bibliografía primaria ampliada y preguntas guía.

### Actualización del estado a 21 de noviembre de 2026

| Área | Estado verificable o comunicado | No deducir todavía |
|---|---|---|
| Ubuntu | 24.04.5 LTS, Java y `javac` 21.0.13.1, Maven 3.8.7, Python 3.12.3, Git instalado | Que exista un servidor público o una red segura por defecto |
| SSH | `ssh.service` no encontrado; `ufw` inactivo; Wi-Fi `192.168.18.6/24` en la captura | Que el puerto 22 sea accesible o que el router lo publique |
| Git | Claude informa `main` local en `8f43114`, sin remotos ni push | Que el código esté ya en GitHub o en Ubuntu |
| SMTP F1 | Claude informa 18 archivos en `smtp/` y 56/56 pruebas superadas en Windows | Que F1 esté validado en Ubuntu; que reciba correo real de Internet; que garantice durabilidad |
| Dovecot | Candidato a evaluarse en F6 como acceso IMAP y/o LMTP | Que esté instalado, aprobado o sustituya el servidor SMTP propio |


**Fecha de referencia original:** 20 de noviembre de 2026  
**Actualizado:** 21 de noviembre de 2026  
**Versión:** 2.0, manual maestro pedagógico ampliado; arquitectura por fases congelable, decisiones pendientes identificadas.  
**Propósito:** guía de estudio, ejecución verificable, documentación por hitos y defensa académica.  
**Importante:** el plan original ya cuenta con un avance: según el reporte de Claude Code, existe código F1 bajo `smtp/` y pasaron 56 pruebas en Windows; esto **no demuestra que F1 esté validada en Ubuntu**, ni que sus respuestas SMTP hayan sido auditadas de forma independiente. No afirma que el servidor de correo completo esté implementado. El gateway histórico en Azure permanece separado y no se modifica.

## 1. Objetivo y alcance

Crear un **receptor SMTP propio en Java 21** para el laboratorio de IncideSec, sin instalar Postfix ni Rspamd en la nueva laptop. La meta inicial es una **demostración N2 reproducible**, no un MTA de Internet listo para producción. El proceso Java será independiente del JAR Spring Boot y se integrará con IncideSec cuando el protocolo, la persistencia y los controles básicos sean comprobables. **Dovecot no está aprobado** y no forma parte del plan mínimo.

### Dos entornos que jamás deben confundirse

| Entorno | Estado | Componentes | Regla |
|---|---|---|---|
| Gateway Azure existente | Implementado parcialmente y con evidencia documental desigual | Postfix, Rspamd, adaptador, políticas y otras piezas por verificar in situ | Conservar; no cambiar MX/DNS ni servicios para este desarrollo. |
| Laptop HP Victus Ubuntu | Ubuntu instalado; código F1 reportado con 56 pruebas en Windows, sin validación Linux | Ubuntu 24.04.5 LTS, JDK 21, Maven, Python, Git | Desarrollar y comprobar recepción propia sin Postfix/Rspamd. |

### Qué significa «servidor de correo»

- **Receptor SMTP:** escucha conexiones TCP, conversa siguiendo SMTP y decide si acepta un mensaje para su procesamiento.
- **Motor de políticas:** examina señales y decide entregar, advertir, retener o rechazar dentro de las capacidades declaradas.
- **Cola durable:** guarda de forma recuperable el mensaje, sus destinatarios y su estado.
- **Entrega a buzón:** transfiere un mensaje a un destino consultable; **no** equivale a retirarlo de HOLD.
- **Servicio IMAP:** permite a un cliente como Thunderbird consultar buzones; **no está incluido** en el mínimo F1–F5.
- **MTA público completo:** requiere operación y controles adicionales, reintentos, interoperabilidad, gestión de fallos y seguridad permanente. Se considera etapa separada (F9), no un supuesto.

## 2. Arquitectura objetivo conceptual

```mermaid
flowchart TD
  A[Cliente SMTP de prueba] -->|TCP 127.0.0.1:2525| B[Listener Java]
  B --> C[Sesion y maquina de estados SMTP]
  C --> D[Validacion sintactica y de destinatarios]
  D --> E[Recepcion de DATA y des-escape de puntos]
  E --> F[Cola durable - F2]
  F --> G[Motor de politicas - F4]
  G --> H[Entrega o retencion - F6]
  G --> I[Integracion autenticada IncideSec - F5]
  I <--> J[Backend Spring Boot monolitico modular]
  J <--> K[PostgreSQL IncideSec]
  J <--> L[Frontend React]
```

**Nota sobre orden:** el diagrama expresa responsabilidades y sus conexiones; el orden definitivo de evaluación, persistencia, eventos, retención y entrega se fija con pruebas y contratos por fase. No se debe dibujar un ACK SMTP definitivo antes de garantizar persistencia. Los sistemas externos no son módulos dentro del mismo proceso Java.

## 3. Por qué y dónde se escucha cada puerto

Un **puerto** es un número lógico de un servicio de transporte; **no almacena mensajes ni datos persistentemente**. Los datos quedan en memoria/buffers durante la comunicación y, si corresponde, en la cola de disco. Un servicio se identifica por protocolo + dirección IP + puerto.

| Puerto | Uso típico | Decisión para IncideSec | Riesgo/control |
|---|---|---|---|
| TCP 2525 | Alternativo para pruebas SMTP | **F1–F8: 127.0.0.1:2525**; puerto configurable; no se publica por defecto | Impide acceso directo desde la LAN al estar ligado a loopback; no sustituye validaciones. |
| TCP 25 | SMTP entre servidores de correo | **No habilitar hasta F9 y aprobación** | Requiere MX, conectividad, antirelay, DNS/TLS, política operativa. |
| TCP 587 | Envío autenticado (*submission*) | Fuera del alcance mínimo | Exige diseño de autenticación, autorización y TLS. |
| TCP 465 | Envío con TLS implícito | Fuera del alcance mínimo | Exige configuración y validación de certificados. |
| TCP 22 | SSH para administrar Ubuntu | Opcional, acceso **solo desde la LAN** | Claves, verificación de host, firewall, sin redirección pública. |
| TCP 443 | HTTPS para IncideSec/API | Ya existe en otros componentes; reutilización futura controlada | TLS, identidad de servicios, autorización y protección de tokens. |
| TCP 143 / 993 | IMAP / IMAP sobre TLS | **No se abrirán** mientras no se apruebe el servicio de buzones | Acceso autenticado y aislamiento entre cuentas/organizaciones. |
| UDP/TCP 53 | DNS | Consultas DNS del sistema; no desarrollar un servidor DNS | Integridad de respuestas e interpretación de MX/SPF/DKIM/DMARC. |

**Precisión:** `127.0.0.1` es *loopback*, una dirección que apunta al propio equipo. Un cliente en Windows no puede acceder directamente al `127.0.0.1` de la laptop; para pruebas remotas habrá que aprobar un túnel SSH o cambiar el alcance de escucha y firewall. **No realizar ambas cosas automáticamente**.

## 4. Matriz de decisiones: congelar antes de implementar

| ID | Propuesta inicial | Estado | Puerta de cambio |
|---|---|---|---|
| DP-01 Lenguaje | Java 21, independiente del JAR Spring Boot | Propuesta por aprobar | Solo cambiar ante limitación demostrada. |
| DP-02 Protocolo | Núcleo SMTP propio usando JDK estándar para sockets, E/S y máquina de estados; bibliotecas para otras tareas solo si se aprueban por nombre, versión, licencia y riesgo | Parcialmente definido | No introducir silenciosamente SubEthaSMTP, Netty, JSSE externo ni otros frameworks. JSSE pertenece al JDK. |
| DP-03 Cola | Almacenamiento local en archivos y metadatos, con procedimiento de recuperación y compromiso durable por definir/verificar en F2 | Pendiente de diseño detallado | Ningún `250` de DATA hasta superar pruebas de durabilidad. |
| DP-04 Entrega | Destino local controlado, compatible con el alcance académico. Maildir/visor y Dovecot son **alternativas, no decisiones** | Pendiente | Probar lectura real antes de afirmar entrega a buzón. |
| DP-05 Integración | Servicio externo con identidad técnica separada; revisar contratos sin romper Azure | Propuesta | No cambiar backend sin migraciones y pruebas autorizadas. |
| DP-06 Puertos | 127.0.0.1:2525 para N1/N2; no root | Propuesta | 25 y escucha pública requieren nueva aprobación. |
| DP-07 Caída del backend | Política válida cacheada y outbox durable; si falta política válida, respuesta temporal/fallo cerrado; órdenes de liberación deben verificarse | Propuesta | Fijar límites de vigencia, reintentos y seguridad en F4/F5. |
| DP-08 Pruebas | JDK, Python `smtplib` existente, y pruebas automatizadas; dependencias JUnit u otras requieren revisión previa | Propuesta | No instalar herramientas silenciosamente. |
| DP-09 Objetivo | N2: demostración local reproducible | Propuesta | N3 correo público y N4 producción quedan fuera hasta aprobación. |

**Decisiones adicionales pendientes:** ubicación definitiva del código `smtp/` (se propone en raíz de InsideSec), estrategia Maven del sistema frente a wrapper sin descargas inesperadas, formato de respuesta de líneas CR/LF inválidas, tratamiento de múltiples organizaciones, mensajes retenidos vencidos, duplicados y modelo de buzones. Cada decisión lleva responsable, fecha, evidencia, alternativas, impacto y aprobación explícita; una nueva necesidad genera una **solicitud de cambio**, no una instalación inmediata.

### Baseline para evitar deriva técnica

1. Congelar versión de Java, Maven, estructura de paquetes, alcance F1 y criterios de prueba en un registro de decisiones.
2. Antes de cada F: identificar entradas y salidas, contratos, seguridad, herramientas ya existentes, pruebas y condición de cierre.
3. Si surge una dependencia/herramienta nueva: documentar **función, necesidad, alternativa sin dependencia, licencia, versión, costo y superficie de ataque**; pedir autorización antes de instalarla.
4. No avanzar a una fase que presuponga capacidades de otra fase incompleta. No ampliar F1 a TLS o recepción pública durante su implementación.
5. Preservar el gateway Azure y mantener un plan de regreso para los cambios futuros.

## 5. Ruta de hitos F0–F9: propósito, aprendizaje, entregables y puertas

### F0 — Preparar y verificar el laboratorio Ubuntu

**Razón:** confirmar que el host es apto y reproducible antes de desarrollar. **Estudiaremos:** kernel, distribución, JDK, Maven, Git, sockets, interfaces, loopback, usuarios, permisos, SSH, firewall, cifrado del disco, logs y controladores.  
**Estado observado (21 nov):** Ubuntu 24.04.5, LUKS2+LVM, Java 21.0.13.1, Maven 3.8.7, Python 3.12.3, Git 2.43.0, NVIDIA y hora verificados; `ss` no muestra escucha en 2525. `ssh.service` no existe y `ufw` está inactivo. **Pendiente:** instalar/aprobar OpenSSH Server, autenticación por claves, comprobar acceso desde Windows, revisar firewall y guardar evidencia literal.  
**Resultado:** ficha de hardware y red; directorio de evidencias; ambiente seguro sin SMTP público.  
**Criterio de cierre:** comandos y versiones verificadas, herramientas explícitamente aprobadas, ausencia de exposición pública no deseada.

### F1 — Conversación SMTP real sobre TCP, pero sin aceptación final

**Razón:** entender cómo funcionan el protocolo, sus estados y los errores antes de almacenar correo real. **Estudiaremos:** `ServerSocket`, conexión TCP, flujos de bytes, `CRLF`, comandos `EHLO/HELO`, `MAIL FROM`, `RCPT TO`, `DATA`, `RSET`, `NOOP`, `QUIT`, códigos 2xx/4xx/5xx, estado por sesión, timeouts, límites de tamaño, dot-stuffing, inyección y SMTP smuggling.  
**Implementación a auditar:** Claude informa que `smtp/` contiene F1 y pasó 56 pruebas en Windows. Debe verificarse si el proceso Java escucha solo en `127.0.0.1:2525`, destinatarios de prueba como `demo@lab.invalid`, sin SMTP AUTH ni STARTTLS; no anunciar extensiones no implementadas.  
**Punto crítico:** el prototipo puede leer DATA y comprobarlo, pero debe responder de forma temporal/no definitiva si todavía no hay almacenamiento seguro y recuperable. Responder `250` después de DATA asume responsabilidad de entrega según RFC 5321.  
**Resultado:** transcripción SMTP con casos aceptables hasta DATA y rechazos controlados; pruebas de secuencias inválidas; protocolo aún **experimental**, no entregador de correo.  
**Cierre:** pruebas de parser, máquina de estados, límites, concurrencia local y respuestas; ninguna aceptación durable falsa.

### F2 — Cola persistente y recuperación

**Razón:** un servidor que responde `250` debe asumir responsabilidad durable del mensaje y sus destinatarios. **Estudiaremos:** persistencia, escrituras atómicas, `fsync`, renombrado atómico en un mismo sistema de archivos, metadatos, UUID/identificador compatible, estados, cierre de proceso, reinicio, recuperación, idempotencia y duplicados.  
**Requisitos del diseño:** contenido y sobre SMTP (remitente/recipientes) completos y coherentes; controlar escritura incompleta, CRC/hash, cuotas, permisos de archivo, fallos de disco, reintentos y recuperación. El identificador para interoperar con el backend actual debe respetar el contrato encontrado por Claude: **6–20 caracteres ASCII alfanuméricos**; generar IDs impredecibles y comprobar colisiones, sin usar ruta de archivo proporcionada por el cliente.  
**Resultado:** cola durable local y test de recuperación después de proceso caído; `250` solo tras compromiso durable verificable.  
**Cierre:** pruebas de fallo de energía simuladas cuando sea posible, caída de proceso, disco lleno y reinicio; conciliación sin perder silenciosamente mensajes. Los casos de reintento/duplicado no se resolverán mediante deduplicación por hash indiscriminada.

### F3 — Destinatarios, antirelay y límites

**Razón:** evitar que terceros utilicen el servidor para enviar correo arbitrario y agoten recursos. **Estudiaremos:** validación del destinatario, dominios autorizados, ataques de relay abierto, cuotas, límites de conexión, tasas, tamaño máximo, límites por destinatario, backpressure, timeouts y respuestas 4xx/5xx.  
**Resultado:** únicamente destinatarios del laboratorio/dominios permitidos; rechazo de relay no autorizado; pruebas de presión y de entradas malformadas.  
**Cierre:** ningún envío no autorizado, consumo acotado de recursos y comportamiento predecible bajo errores.

### F4 — Interpretación de mensajes, señales y políticas

**Razón:** IncideSec debe diferenciar recepción de análisis y de decisión. **Estudiaremos:** RFC de formato de mensajes, MIME, límites de encabezados/cuerpo/adjuntos, representación de señales, reglas, puntuaciones, trazabilidad de políticas y retención.  
**Resultado:** motor de políticas propio con acciones verificables; documentos que distingan análisis básico local de verificaciones SPF/DKIM/DMARC, que se desarrollarán/validarán según su puerta correspondiente.  
**Cierre:** cada decisión se puede explicar y reproducir con un mensaje, reglas, entradas y resultado. No inventar capacidades equivalentes a Rspamd.

### F5 — Integración autenticada con IncideSec

**Razón:** el servidor debe generar eventos de correo, consultar políticas y procesar órdenes sin mezclar responsabilidades con Spring Boot. **Estudiaremos:** DTO/JSON, REST/HTTP, autenticación técnica por función, TLS, identidad de fuente, huellas de configuración, idempotencia, reintentos, outbox, auditoría y separación de organizaciones.  
**Acoplamientos reales detectados:** campos `accionRspamd`, `puntuacionRspamd`, `simbolosRspamd`; identificador de cola de 6–20 caracteres en endpoints de órdenes/contenido; liberación V9 por organización.  
**Resultado:** integración con entorno de pruebas autorizado, que preserva el gateway Azure.  
**Cierre:** flujo evento→caso/política→orden→resultado con pruebas de autorización, fallos de API y reintentos; nunca usar producción como banco de pruebas.

### F6 — Entrega local y visualización

**Razón:** «salió de HOLD», «se intentó entregar» y «está en el buzón» son estados diferentes. **Estudiaremos:** almacenes Maildir, permisos de archivos, formato de correo, entrega por destinatario, confirmación, separación de buzones y condiciones de recuperación.  
**Alternativas no aprobadas:** Maildir local + visor de IncideSec; Dovecot/LMTP/IMAP; reenvío SMTP a un servidor de prueba. Un visor no es un servicio IMAP.  
**Resultado:** prueba verificable de lectura en el destino seleccionado.  
**Cierre:** mensaje recuperable y verificable por identificadores, sin atribuir pruebas de entrega a un simple cambio de estado.

### F7 — TLS y autenticación de correo

**Razón:** proteger comunicaciones y evaluar la procedencia de los mensajes antes de considerar exposición exterior. **Estudiaremos:** certificados, PKI, cadena de confianza, TLS, STARTTLS, downgrade, MITM, autenticación de servicios HTTP, SPF, DKIM, DMARC, DNS, MTA-STS/DANE cuando el ámbito sea aplicable; análisis de mensajes engañosos.  
**Crítico:** en SMTP tradicional, STARTTLS oportunista **no garantiza** resistencia a MITM sin política y autenticación correctas. Cifrar enlace a enlace no constituye cifrado de contenido extremo a extremo.  
**Resultado:** negociación segura y verificable donde corresponda, pruebas negativas de certificados y downgrade; DNS y autenticación de remitentes en escenarios controlados.  
**Cierre:** pruebas de TLS/identidad/errores, sin afirmar protección que no se ha implementado.

### F8 — Demostración N2 de extremo a extremo y reproducibilidad

**Razón:** demostrar al panelista un sistema repetible, no un conjunto de capturas aisladas. **Estudiaremos:** evidencia, correlación de logs, métricas, automatización de pruebas, reproducción desde cero, fallos y recuperación, trazabilidad y límites reales.  
**Resultado:** instalación y ejecución reproducida dos veces, mensajes de prueba, políticas, HOLD, liberación, entrega/lectura y auditoría, con fuentes de evidencia.  
**Cierre:** protocolo de demostración, guion de defensa y matriz de cobertura firmada; sin declarar producción.

### F9 — Recepción externa N3: puerta opcional de alto riesgo

**Razón:** conectar correo desde Internet cambia las amenazas, requerimientos DNS y operación. **Estudiaremos:** MX, resolución pública, direcciones públicas/NAT, puerto TCP 25, firewalls, TLS, entrega y rebotes, abuso, monitorización, disponibilidad, backups, segregación multiempresa y compatibilidad con terceros.  
**Resultado posible:** piloto público restringido y aprobado; **no es requisito para cerrar N2**.  
**Condiciones:** infraestructura pública apropiada, política de seguridad, conectividad real, DNS aprobado, y gateway Azure preservado hasta tener alternativa validada. Jamás hacer un cambio de MX como experimento improvisado.

## 6. Modelo de amenazas y decisiones de seguridad

| Amenaza | Dónde ocurre | Medida prevista | Evidencia necesaria |
|---|---|---|---|
| MITM / escucha pasiva | TCP en red, SMTP/HTTP | F1 solo loopback; después TLS con identidad y política según el flujo | Certificados válidos, rechazo de suplantación, pruebas TLS. |
| STARTTLS stripping | SMTP público oportunista | F7 estudiar MTA-STS/DANE y no anunciar seguridad no implementada | Prueba de degradación, política aplicable y logs. |
| Open relay | `RCPT TO` a terceros | Destinatarios/dominios permitidos, sin relay arbitrario | Prueba negativa de relay no autorizado. |
| SMTP smuggling | Frontera de DATA y CRLF | Parser estricto, límites y terminación correcta; no tolerar secuencias ambiguas | Casos de protocolo malformado y segunda transacción inyectada. |
| Pérdida de mensaje | Entre DATA, disco y respuesta 250 | Persistencia del sobre y del cuerpo, `fsync`, recuperación | Pruebas de caída y disco lleno. |
| Duplicación | Cliente reintenta tras timeout | Identificadores, eventos idempotentes, estado transaccional | Prueba de ACK perdido y análisis de mensajes duplicados. |
| DoS por conexión/datos | Socket público/local | Timeouts, límites de tamaño, concurrencia y cuotas | Pruebas de presión y límites. |
| Fuga entre organizaciones | Cola, política, API, visor | Vinculación inequívoca a organización, control por destinatario y autorización | Pruebas cruzadas entre organizaciones. |
| Inyección en nombres/rutas | Identificador de cola/archivos | IDs generados por servidor, normalización, no aceptar rutas de usuario | Pruebas de traversal y escritura fuera de carpeta. |
| Exposición de secretos | Git, logs y configuración | Variables/secret manager autorizado, redacción, no versionar credenciales | Escaneo de archivos nuevos e historial Git antes de push. |
| Control remoto comprometido | SSH en LAN | Verificación de huella del host, claves Ed25519, firewall limitado, sin root | Inicio de sesión por clave, pruebas de rechazo y puertos. |

### Preguntas de defensa de seguridad

1. **¿Qué protege el puerto 2525?** El número no protege nada; la elección es de laboratorio. La protección principal es escuchar en loopback, sin exposición externa, y validar correctamente el protocolo.
2. **¿Por qué no aceptamos con 250 en F1?** Porque la aceptación definitiva crea una responsabilidad de procesamiento; F1 aún no garantiza persistencia durable. RFC 5321 §6.1.
3. **¿Qué diferencia hay entre TLS y cifrado del disco?** TLS protege datos en tránsito; LUKS2 protege almacenamiento cuando el volumen está bloqueado.
4. **¿SSH puede sufrir MITM?** Sí, si se acepta una clave de host fraudulenta. Hay que comprobar la huella antes de confiar, además de usar cifrado y autenticación.
5. **¿Qué es open relay?** Aceptar correo de remitentes arbitrarios para destinos ajenos sin autorización, permitiendo abuso del servidor.
6. **¿Por qué no instalar automáticamente todas las bibliotecas para SPF/DKIM/DMARC?** Porque aún no se aprobó su función, versión, licencia ni exposición de seguridad; se añaden solo después de una decisión formal y pruebas.

## 7. Acceso remoto Windows → Ubuntu mediante SSH (opcional)

**SSH (Secure Shell)** permite iniciar una terminal cifrada en la laptop Ubuntu desde Windows. Esto **no es Git**: SSH es administración remota; Git distribuye versiones del código. Se complementan.

**Precondiciones:** dos equipos en la misma LAN, nueva IP de Ubuntu confirmada, consola física disponible por si falla la configuración. No abrir/redirigir el puerto 22 en el router ni exponerlo a Internet.

### Diagnóstico previo (solo lectura) en Ubuntu

```bash
ip -4 -br addr
systemctl status ssh --no-pager
sudo ufw status verbose
```

- `ip -4 -br addr`: interfaces con direcciones IPv4, en formato breve. La IP `192.168.18.6` fue observada antes y puede cambiar por DHCP.
- `systemctl status ssh`: estado de la unidad SSH; `--no-pager` evita el paginador. Si no existe, el servidor SSH probablemente no está instalado.
- `sudo ufw status verbose`: estado del firewall y sus reglas, sin modificarlas.

### Instalación opcional **solo después de aprobación explícita**

**Herramienta propuesta:** `openssh-server` de los repositorios de Ubuntu. Es software libre, gratuito y proporciona `sshd`, el servicio que recibe conexiones SSH entrantes. Alternativas: trabajar en teclado local o usar consola gráfica. **No instalar si no se necesita acceso remoto**.

```bash
sudo apt update
sudo apt install openssh-server
sudo systemctl enable --now ssh
sudo systemctl status ssh --no-pager
sudo ss -ltnp '( sport = :22 )'
```

- `enable --now` pide arrancar el servicio ahora y habilitarlo para arranques futuros.
- `ss -ltnp`: sockets en escucha (`-l`), TCP (`-t`), puertos numéricos (`-n`), procesos (`-p`). Solo consulta.
- Si `ufw` está activo, limitar permiso SSH a la IP IPv4 de la PC Windows (no abrir indiscriminadamente toda la red). Determinar esa IP previamente con `ipconfig` en Windows.

### Conexión inicial desde PowerShell de Windows

```powershell
ssh -V
Test-NetConnection 192.168.18.6 -Port 22
ssh brianzapana@192.168.18.6
```

**Sustituir la IP por la IP vigente.** Antes de aceptar por primera vez la huella del host SSH, comprobarla en la consola física de Ubuntu:

```bash
ssh-keygen -lf /etc/ssh/ssh_host_ed25519_key.pub
```

La huella de la clave de host autenticará el equipo de destino. La contraseña de inicio de sesión podrá usarse temporalmente si el servidor la permite; conviene pasar a claves Ed25519 y luego restringir autenticación por contraseña **solo después de comprobar acceso por clave en una segunda sesión**.

**Claves SSH de usuario:** se generan en Windows; solo la clave pública va a `~/.ssh/authorized_keys` en Ubuntu. La privada no se comparte ni se versiona. Las conexiones SSH a la laptop no permiten por sí mismas publicar un servidor SMTP en Internet.

## 8. Git: pasar el proyecto a `main` y sincronizar ambas PC

**Git conserva historia de versiones; `main` es una rama (puntero a commits), no una carpeta que deba contener indiscriminadamente cualquier archivo.** La sincronización propuesta será mediante un **repositorio privado**, preferentemente GitHub, pero todavía no se ha creado ni verificado el remoto.

### Flujo correcto y seguro

```text
Windows: InsideSec en rama feat/gateway-smtp-control
  -> inspección de status, ramas, remotos e historial
  -> revisión de archivos permitidos y secretos en estado actual e HISTORIA
  -> commit(s) locales selectivos en rama de trabajo
  -> comprobar test de código si hay cambios funcionales
  -> integración segura en main local (merge o fast-forward según historial)
  -> revisar main resultante y diffs; pedir autorización de push
  -> repositorio privado remoto -> push explícito de main
  -> Ubuntu: git clone (primera vez) / git pull --ff-only (siguientes)
```

**No usar:** `git add .` o `git add -A` sin revisar, `git push --force`, `git reset --hard`, `git clean -fd`, rebase destructivo, sobrescribir un `main` remoto divergente o reescribir la historia sin autorización. 

**Revisión imprescindible:** `CLAUDE.md`, `.claude/skills/`, `.claude/agents/`, `docs_maestra/`, `docs/estado/` y cualquier nueva carpeta `smtp/` pueden ser apropiados para versionar después de inspección. **No incluir por defecto** `INCIDESEC_SEGURIDAD_MIGRACION_Y_DICCIONARIO/` ni `deploy/demo-windows/Caddyfile.bak-20261116-230115`, ni `*.env`, `.env*` con secretos, claves privadas, respaldos de BD, logs con tokens, `target/`, `node_modules/`, `.venv`, colas de correo y datos de buzones. Una carpeta privada no es un lugar seguro para almacenar credenciales.

**Advertencia crítica:** eliminar un secreto del estado actual **no lo elimina de commits anteriores**. Debe auditarse el historial que se pretende subir. Si se descubre una credencial real, detener la publicación, rotarla y planificar remediación antes del push.

### Primer clon en Ubuntu (solo después de confirmar `main` remoto)

```bash
git --version
# Desde un directorio de trabajo elegido explícitamente:
git clone <URL_PRIVADA_DEL_REPOSITORIO>
cd <DIRECTORIO_CREADO>
git branch --show-current
git status --short
```

No inventar URL, usuario de GitHub ni token. GitHub puede autenticarse mediante clave SSH propia o mecanismo HTTPS autorizado; no incluir credenciales en comandos compartidos. No duplicar la carpeta de evidencias o almacenar datos operativos dentro del repositorio.

### Reglas para la documentación

- `docs_maestra/MODULOS/<MODULO>/03_FLUJOS_COMPLETOS.md`: **un solo** mapa integral por módulo, con origen, método, destino, tipo de datos, resultado y errores.
- `ARCHIVOS/*.md`: explicación individual de cada archivo/clase/método (A–J), y un índice de cobertura real.
- `docs_maestra/MODULOS/15_INFRAESTRUCTURA/LINUX_LAPTOP/`: bitácora real de Ubuntu; nunca inventar salidas ni datos privados.
- `docs_maestra/MODULOS/18_SERVIDOR_SMTP_PROPIO/`: especificaciones, pruebas, flujo y documentación del servidor **propio**; indicar PROPUESTA/IMPLEMENTADO/PROBADO/VALIDADO.
- `doc-sync-incidesec`: actualizar solo secciones afectadas; ante cambios fuera de Git necesita evidencia explícita aportada por la persona.

## 9. Sesión de estudio y reporte después de cada hito

Cada fase F0–F9 produce, **al cierre del hito mayor**, un paquete de aprendizaje:

1. **Mapa**: qué procesos, archivos, clases, puertos y protocolos participaron, con Mermaid.
2. **Por qué**: problema que resuelve, decisión técnica y alternativa descartada.
3. **Cómo**: flujo de datos end-to-end con secuencia y valores/estados no sensibles.
4. **Comandos**: cada programa, opción, argumento, permisos, efectos, salida literal y fallos observados.
5. **Código**: por clase y método, firma, parámetros, validaciones, dependencias, retornos, errores, pruebas (A–J).
6. **Seguridad**: amenazas, controles, límites y pruebas negativas.
7. **Evidencias**: pruebas realmente ejecutadas, logs y resultados; no confundir pruebas locales con validación pública.
8. **Defensa oral**: explicación de un minuto, explicación extendida y entre 5 y 10 preguntas difíciles con respuestas y rutas donde se demuestra.
9. **Estado**: APROBADO / PENDIENTE / BLOQUEADO y decisión de pasar a la siguiente fase.

La documentación debe registrar lo realmente ocurrido. Si un comando falla, se estudia también el motivo, se registra la corrección y se comprueba el resultado. No es necesario repetir un Markdown entero por cada pulsación de teclado.

## 10. Próximas acciones, sin cambiar el plan

**Ya confirmado:** Ubuntu, Java 21, `javac`, Maven, Python 3.12.3, Git, puerto 2525 sin escucha; `main` local consolidado en `8f43114`, sin remoto ni push; F1 implementada según Claude y probada 56/56 en Windows.  
**Ahora:** crear carpeta de evidencias; instalar/configurar SSH bajo autorización, claves y reglas de red; auditar F1 y la inclusión de archivos para publicar; crear GitHub privado y publicar `main` tras revisión; clonar en Ubuntu.  
**Después:** ejecutar las pruebas F1 en Ubuntu, capturar transcript SMTP y corregir solo desviaciones demostradas antes de aprobar F2.  
**No ahora:** puerto 25, DNS/MX, instalación de Postfix/Rspamd, Dovecot, bibliotecas externas no aprobadas, modificación del backend, almacenamiento empresarial, despliegue público.

## 11. Bibliografía técnica para verificar durante el desarrollo

- SMTP básico: RFC 5321, especialmente responsabilidad al aceptar DATA — https://www.rfc-editor.org/rfc/rfc5321
- STARTTLS: RFC 3207 — https://www.rfc-editor.org/rfc/rfc3207
- MTA-STS: RFC 8461 — https://www.rfc-editor.org/rfc/rfc8461
- DANE para SMTP: RFC 7672 — https://www.rfc-editor.org/rfc/rfc7672
- OpenSSH en Ubuntu — https://ubuntu.com/server/docs/how-to/security/openssh/
- UFW Ubuntu — https://ubuntu.com/server/docs/firewalls/
- Cliente SMTP de pruebas Python — https://docs.python.org/3.12/library/smtplib.html
- Guía de Git — https://git-scm.com/docs/git-push
- Protección de secretos GitHub — https://docs.github.com/en/authentication/keeping-your-account-and-data-secure/removing-sensitive-data-from-a-repository

**Estado de este documento:** plan y manual de estudio redactados por ChatGPT. Se adjuntan los avances reportados, sin sustituir pruebas reproducibles ni inspección del código; las evidencias de ejecución en Ubuntu se incorporarán a `docs_maestra/`.


---

# PARTE II — MANUAL PEDAGÓGICO EXHAUSTIVO PARA ENTENDER, CONSTRUIR Y DEFENDER INCIDESEC SMTP

## 12. Empecemos por el mapa completo: ¿cómo llega realmente un correo?

El correo es una **cadena de procesos y protocolos diferentes**. No hay un único programa mágico que haga «todo el correo». Estos elementos cooperan. Para un estudiante de ingeniería, lo esencial es distinguir **quién envía**, **quién transporta**, **quién acepta responsabilidad**, **quién analiza**, **quién guarda** y **quién presenta el mensaje a la persona**.

```mermaid
flowchart TD
    H[Persona remitente] --> MUA[Cliente de correo: Thunderbird o webmail]
    MUA -->|SMTP submission TCP 587 o 465 con TLS y autenticacion| MSA[Servidor de envio del remitente MSA]
    MSA -->|Consulta DNS MX del dominio destino| DNS[Resolver DNS]
    DNS -->|Nombre del servidor receptor y sus registros| MSA
    MSA -->|SMTP entre servidores TCP 25 en N3, no en F1| MTA[Servidor SMTP propio Java de IncideSec]
    MTA --> VAL[Protocolo y validacion de destinatarios]
    VAL --> COLA[Cola durable F2]
    COLA --> POL[Analisis y politicas F4]
    POL <--> API[API del backend IncideSec F5]
    API <--> DB[(PostgreSQL IncideSec)]
    API <--> WEB[Frontend React y visor]
    POL -->|Retencion| HOLD[HOLD, autorizacion y trazabilidad]
    HOLD -->|Liberacion autorizada| ENT[Agente de entrega F6]
    POL -->|Permitir| ENT
    ENT -->|LMTP por socket Unix o TCP interno, si se aprueba| DOV[Dovecot opcional]
    ENT -.->|Alternativa propia aprobada| MAILDIR[Maildir]
    DOV --> STORAGE[Almacen de buzones]
    STORAGE -->|IMAP 993 protegido con TLS| LECTOR[Thunderbird: leer buzones]
```

**Qué existe hoy:** un gateway Azure Postfix/Rspamd que no se modificará, un backend IncideSec y código F1 reportado en Java para Windows. **Qué es propuesta:** el trayecto completo de nuestro servidor SMTP Java hasta IMAP/Thunderbird y la recepción exterior. **No confundir:** que un registro aparezca en IncideSec no prueba que el correo se entregó y leyó en un buzón.

Para **F1**, la versión mínima del mapa es deliberadamente menor:

```mermaid
sequenceDiagram
    participant P as Python smtplib, misma laptop
    participant T as TCP del kernel de Ubuntu
    participant J as Listener Java en 127.0.0.1:2525
    participant S as Sesion y maquina de estados
    P->>T: Conectar al puerto 2525
    T->>J: Nueva conexion TCP
    J-->>P: 220 saludo SMTP
    P->>S: EHLO lab.invalid
    S-->>P: 250 capacidades reales
    P->>S: MAIL FROM y RCPT TO validos
    S-->>P: Respuestas segun estado
    P->>S: DATA, contenido y punto final
    Note over S: F1 no debe aceptar definitivamente sin persistencia durable
    S-->>P: 451 rechazo temporal, si F2 no esta implementada
    P->>S: QUIT
    S-->>P: 221 despedida
```

El diagrama ilustra la **respuesta final objetivo de F1**: hay que comprobar con el código y la salida real si Claude la implementó así; las 56 pruebas no demuestran por sí solas esa condición.

## 13. Qué es un protocolo, una red, una capa y un paquete

Una red conecta dispositivos para que intercambien información. **Un protocolo** es un conjunto de reglas sobre mensajes, formato, orden y comportamiento ante errores. Si dos programas no coinciden en el protocolo, recibir bytes no basta para comprenderlos.

| Capa conceptual | Ejemplo en nuestro laboratorio | Pregunta que resuelve |
|---|---|---|
| Aplicación | SMTP, IMAP, DNS, HTTP, SSH | ¿Qué mensaje significa `DATA`, `FETCH`, `GET` o `EHLO`? |
| Seguridad de la comunicación | TLS 1.3, SSH transport | ¿Cómo se cifra, autentica y protege la integridad del canal? |
| Transporte | TCP | ¿Cómo viajan los bytes de manera fiable y ordenada entre procesos? |
| Red | IPv4 / IPv6 | ¿A qué equipo debe dirigirse la información? |
| Enlace y medio | Wi-Fi/Ethernet | ¿Cómo se mueve una trama entre equipos vecinos? |

**Proceso real de envío:** la aplicación crea bytes SMTP; TCP los divide y transmite en segmentos; IP selecciona el destino; Wi-Fi/Ethernet los transporta físicamente; el receptor realiza el proceso inverso. El receptor SMTP debe reconstruir las **líneas de la aplicación**; TCP no garantiza que un `read()` devuelva exactamente una línea completa.

Un **paquete IP** es una unidad de datos de la capa de red. Un **segmento TCP** transporta datos y metadatos como puertos, números de secuencia y confirmaciones. Un **socket** es una interfaz que el sistema operativo ofrece a la aplicación para usar la red; no es un archivo de mensajes ni una base de datos.

**Alternativas:** en transporte existen UDP y otros protocolos; HTTP/3 usa QUIC sobre UDP. Eso no convierte a UDP o QUIC en sustitutos directos del SMTP tradicional: exigiría protocolos o infraestructura nuevos y otros clientes. Para SMTP normal usamos TCP por interoperabilidad y por el modelo fiable de flujo de bytes definido en su especificación [RFC 9293].

## 14. TCP explicado desde cero y comparado con UDP

**TCP** = *Transmission Control Protocol*. Su función es permitir una comunicación entre dos extremos con bytes en orden, detección de pérdidas, retransmisión, control de flujo y gestión de congestión. No interpreta direcciones de correo, no sabe qué es `EHLO` y no cifra el contenido por sí mismo.

### 14.1. Qué ocurre cuando conectamos

1. Un programa **cliente** crea un socket y solicita conexión hacia una IP y puerto.
2. El kernel del cliente inicia la conexión, normalmente con intercambio `SYN`, `SYN-ACK` y `ACK`.
3. El kernel del servidor reconoce que existe un listener en esa dirección y puerto.
4. El proceso servidor acepta la conexión: en Java, un `ServerSocket.accept()` puede producir un `Socket` asociado a la sesión.
5. Desde ese momento ambos intercambian bytes. TCP intenta entregarlos ordenados y retransmitir pérdidas recuperables.
6. La aplicación añade sus propias reglas y confirma **la aceptación del correo** mediante respuestas SMTP, distintas de los ACK de TCP.

**Muy importante para la defensa:** recibir un **ACK TCP** solo confirma aspectos del flujo de transporte; recibir **`250 OK` después de DATA** expresa aceptación del mensaje a nivel SMTP. Son garantías distintas.

### 14.2. TCP vs UDP y alternativas

| Aspecto | TCP | UDP |
|---|---|---|
| Conexión | Conexión lógica mantenida | Datagramas sin conexión al estilo TCP |
| Orden | Proporciona bytes en orden | No garantiza orden de aplicación |
| Retransmisión | Integrada | Depende de la aplicación/protocolo superior |
| Cifrado | No incorporado | No incorporado |
| Uso en IncideSec | SMTP, SSH, HTTPS habitual, IMAP | Consultas DNS frecuentes, no SMTP estándar |
| Elección | Necesaria para interoperabilidad SMTP convencional | No se propone reemplazar SMTP por UDP |

**Otras alternativas:** QUIC añade fiabilidad y seguridad sobre UDP para protocolos que lo adoptan; TLS puede funcionar sobre TCP. Esas tecnologías no se eligen por moda, sino por los protocolos que debemos interoperar.

## 15. Direcciones IP, `127.0.0.1`, loopback, puertos y el signo `:`

### 15.1. ¿Qué es `127.0.0.1`?

Es una dirección IPv4 del bloque de **loopback**. Identifica al mismo host. Cuando un programa conecta a `127.0.0.1` desde Ubuntu, el tráfico vuelve al propio Ubuntu: no sale por el Wi-Fi para viajar a tu PC Windows. Su equivalente frecuente IPv6 es `::1`.

Tu Wi-Fi tenía la IP privada `192.168.18.6/24` en la evidencia compartida. Es una dirección distinta: permite que otros equipos de la red local te localicen **si** el servicio escucha en una interfaz accesible y las reglas de red lo permiten.

- `127.0.0.1`: solo el mismo equipo.
- `192.168.18.6`: interfaz Wi-Fi local observada, susceptible de cambiar por DHCP.
- `0.0.0.0` como dirección de **escucha**: todas las interfaces IPv4 disponibles; no significa «Internet» por sí sola, pero aumenta la superficie de acceso.

### 15.2. ¿Qué es un puerto?

Es un número de 0 a 65535 dentro del protocolo de transporte. Permite que el sistema operativo dirija una conexión a un programa concreto del mismo equipo. **No almacena correo.** Un mensaje queda en memoria o disco según el diseño; el puerto es una dirección lógica de comunicación, no un directorio.

`127.0.0.1:2525` se lee: **dirección IP de destino** `127.0.0.1` + **puerto TCP** `2525`; los dos puntos son una notación convencional de separación. El protocolo TCP debe indicarse o inferirse por contexto. El formato IPv6 en URL puede llevar corchetes, por ejemplo `[::1]:2525`.

### 15.3. ¿Qué significa que un listener esté “ligado” a loopback?

*Bind* = **asociar** el socket servidor a una dirección IP local y un puerto. Si Java hace `bind(127.0.0.1, 2525)`, el kernel entregará al listener las conexiones TCP destinadas a ese endpoint local. Normalmente, una conexión desde Windows hacia `192.168.18.6:2525` **no** llegaría a ese listener. Un túnel SSH puede transportar una conexión segura hasta el loopback de Ubuntu sin abrir el puerto SMTP a la LAN.

### 15.4. ¿Por qué 2525? ¿Es ley?

**No.** `2525` es una elección frecuente de laboratorio, no un puerto obligatorio de SMTP ni una exigencia de la RFC. Es conveniente porque es mayor que 1023 y en Linux normalmente no requiere privilegios especiales; permite evitar colisiones con el puerto 25 y no sugiere que nuestro prototipo es un MTA público. Podríamos utilizar 1025, 2526, 8025, 10025 u otro puerto libre. **Congelamos 2525 por consistencia y reproducibilidad**, no por una obligación universal.

### 15.5. Puertos principales: para qué sirven y quién los utiliza

| Puerto / transporte | Servicio típico | Quién conecta y con qué finalidad | ¿Lo usaremos? |
|---|---|---|---|
| **25/TCP** | SMTP MTA→MTA | Un servidor de correo entrega a otro; resolución por MX | Solo F9, si se aprueba recepción exterior |
| **587/TCP** | Submission | Un cliente/persona entrega correo a un servidor de envío (MSA), normalmente autenticado | No para el receptor F1; posible extensión futura |
| **465/TCP** | Submissions TLS implícito | Cliente de envío negocia TLS inmediatamente antes de mandar comandos SMTP | Alternativa a 587, fuera de F1–F6 |
| **2525/TCP** | Alternativo de laboratorio | `smtplib` → nuestro `ServerSocket` local | **Sí, 127.0.0.1:2525 en F1** |
| **22/TCP** | SSH | Windows administra Ubuntu; también Git por SSH hacia el proveedor remoto | Sí para administración LAN; son conexiones SSH diferentes |
| **443/TCP** | HTTPS | Navegador o componentes consultan API vía HTTP protegido con TLS | F5 para comunicación autenticada con IncideSec |
| **143/TCP** | IMAP tradicional | Cliente consulta buzones; si se permite, debe proteger credenciales con STARTTLS | No en F1; solo si se aprueba la fase de buzones |
| **993/TCP** | IMAP con TLS implícito | Thunderbird consulta correo con canal TLS desde el principio | Posible elección de F6 con Dovecot |
| **110/TCP, 995/TCP** | POP3 / POP3S | Cliente descarga correo; 995 incorpora TLS implícito | No propuesto, alternativa histórica a IMAP |
| **53/UDP y TCP** | DNS | Consultar A, AAAA, MX, TXT, etc.; UDP habitual, TCP también necesario | El host hará consultas, no construiremos DNS propio |
| **24/TCP o socket Unix** | LMTP, según despliegue | Agente de entrega → servicio de buzones | En F6 preferir evaluar **socket Unix local**, sin exponer red |

**Importante:** que un puerto esté registrado por IANA para un servicio no obliga a que todos los laboratorios utilicen ese número. El uso público interoperable sí exige respetar convenciones y normas aplicables.

### 15.6. Un servicio SSH y un servidor SMTP no comparten puerto

Puedes tener `sshd` escuchando TCP/22 para entrar a Ubuntu y el proceso Java escuchando TCP/2525 para pruebas SMTP. También puedes tener el backend Spring Boot en otro puerto o computadora. El sistema operativo distingue las conexiones por protocolo, direcciones y puertos, entre otros datos.

## 16. ¿Qué son SMTP, MUA, MSA, MTA, MDA, IMAP, LMTP y Dovecot?

| Sigla | Nombre | Función exacta | Ejemplo |
|---|---|---|---|
| **SMTP** | Simple Mail Transfer Protocol | Reglas para entregar y transferir mensajes | `MAIL FROM`, `RCPT TO`, `DATA` |
| **MUA** | Mail User Agent | Aplicación con la que una persona escribe o lee correo | Thunderbird, cliente móvil, webmail |
| **MSA** | Mail Submission Agent | Acepta correo saliente de usuarios autorizados | Servicio de envío en 587/465 |
| **MTA** | Mail Transfer Agent | Acepta/transfiere mensajes entre servidores y administra responsabilidades de transporte | Nuestro Java aspirará a implementar una parte; Postfix en Azure |
| **MDA/LDA** | Mail/Local Delivery Agent | Deposita un mensaje en el buzón final | Mecanismo de entrega hacia Maildir o LMTP |
| **IMAP** | Internet Message Access Protocol | Acceso remoto al buzón: listar, leer, buscar, marcar mensajes | Thunderbird consulta Dovecot |
| **LMTP** | Local Mail Transfer Protocol | Transferencia desde un sistema de correo al servicio de entrega local | Java F6 → Dovecot LMTP |
| **MCP** | Model Context Protocol (en IA) | Protocolo para integrar herramientas y fuentes de contexto con asistentes de IA | **No es el cliente que envía correo** |

Si en una explicación anterior se habló de «cliente MCP» como remitente de correo, sería una confusión: el cliente que habla SMTP es un **cliente SMTP**; si representa al usuario final, se suele hablar de MUA. MCP pertenece a otro ámbito del proyecto relacionado con herramientas de IA y no forma parte del protocolo SMTP.

### 16.1. ¿Por qué necesitamos algo equivalente a un MTA?

Nuestro objetivo incluye **recibir** correo por SMTP y **gestionar lo aceptado**: validación, retención, enrutamiento, reintentos, errores y entrega. Esas son responsabilidades características de un receptor/MTA. Aunque no lo llamemos «MTA», no desaparecen. Sí existen alternativas arquitectónicas:

- **Instalar un MTA maduro:** Postfix, Exim, OpenSMTPD, etc.; opción descartada para el **nuevo** laboratorio por tu decisión de construir el protocolo propio.
- **Servicio de correo administrado:** delega la recepción/entrega en un proveedor; reduce mantenimiento, pero ya no demuestra un receptor SMTP propio.
- **API o webhook de correo:** el proveedor recibe SMTP y notifica a IncideSec; útil como producto, pero no resuelve el objetivo académico de implementar la sesión SMTP.
- **Servidor propio acotado:** Java 21 + alcance N2 con responsabilidades explícitas y sin prometer producción.

No desarrollaremos necesariamente **todas** las capacidades de un MTA empresarial. F9 es una puerta opcional. Para N2 es suficiente acreditar el recorrido y las garantías de laboratorio especificadas.

### 16.2. ¿IMAP envía correo?

**No.** IMAP sirve principalmente para **acceder** a un buzón que ya contiene mensajes: autenticarse, seleccionar bandeja, leer encabezados, obtener contenido, marcar leído, buscar, sincronizar. Es diferente de SMTP, que transporta y transfiere mensajes. POP3 es otra alternativa de acceso; IMAP es preferible cuando se necesita sincronización y carpetas persistentes entre clientes.

### 16.3. ¿Dovecot reemplazaría nuestro SMTP?

**No si se integra con alcance acotado.** Dovecot puede proporcionar IMAP para Thunderbird y LMTP para entrega local. Nuestro proceso Java continúa controlando la recepción SMTP, políticas, HOLD, liberación, cola y órdenes. Dovecot no se usará para hacer el análisis propio ni sustituir a Postfix/Rspamd.

**Recomendación provisional:** incorporar **Dovecot como opción preferente de F6 si tu demostración exige un buzón real accesible desde Thunderbird**, mediante LMTP interno y IMAP protegido. Requiere tu aprobación específica y revisión de licencia, versión, configuración, usuarios, almacenamiento y recursos antes de instalar. En F1–F5 **no hace falta**.

### 16.4. ¿Cómo comprobaremos que un correo realmente llegó?

Diseñamos pruebas con cinco niveles, nunca intercambiables:

1. **Recepción SMTP:** se observó `DATA`, pero puede haberse rechazado después.
2. **Aceptación durable:** `250` final respaldado por cola persistente recuperable.
3. **Procesamiento y políticas:** decisión registrada, por ejemplo HOLD.
4. **Entrega final:** LMTP responde éxito **por destinatario** y el mensaje aparece físicamente en el almacén correspondiente; no basta haber salido de HOLD.
5. **Consulta por IMAP:** Thunderbird entra con una cuenta de prueba, lista INBOX y recupera el mensaje concreto, correlacionado por `Message-ID`, destinatario y un identificador interno. La lectura debe comprobarse separadamente del registro de IncideSec.

Si el mensaje sigue retenido, **no debe aparecer en el buzón**. Si se libera y entrega, sí. Además, un correo destinado a dos destinatarios puede tener **dos resultados de entrega diferentes**; por ello habrá estado por destinatario.

### 16.5. Dovecot vs Maildir vs visor: comparación para el panelista

| Opción | Qué ofrece | Qué NO ofrece por sí sola | Adecuación |
|---|---|---|---|
| Maildir propio | Archivos en `tmp/`, `new/`, `cur/`; facilita comprobar persistencia | No ofrece IMAP, autenticación de buzones ni cliente remoto | Muy útil en F2/F6 inicial |
| Visor React de IncideSec | Interfaz y trazabilidad propia | No equivale a entregar a un buzón estándar ni prueba interoperabilidad IMAP | Complemento de seguimiento |
| Dovecot IMAP + LMTP | Acceso interoperable con Thunderbird y entrega local | No reemplaza nuestra recepción/políticas SMTP | **Candidato fuerte para F6** |
| IMAP propio | Control total del protocolo | Gran esfuerzo, superficie de seguridad y pruebas de interoperabilidad | Desaconsejado para alcance académico N2 |
| Servicio de buzones externo | Interoperabilidad delegada | Depende de terceros; puede requerir red/credenciales | Alternativa si se aprueba |


### 16.6. Precaución técnica si se aprueba Dovecot en F6

En determinados flujos, Dovecot puede generar notificaciones de fallo (*bounces*) o redirecciones. Su documentación de LMTP indica que una configuración predeterminada puede invocar un programa compatible con `sendmail` para enviar esos avisos. **Como hemos decidido no instalar Postfix ni Rspamd en Ubuntu, antes de aprobar Dovecot evaluaremos cómo se gestionan esos correos de salida sin introducir silenciosamente otro MTA.** Las opciones podrían ser devolver el estado al servidor propio, una integración explícita con su cola o un mecanismo externo autorizado. Debe estudiarse y probarse; no se instalará ninguna compatibilidad `sendmail` por sorpresa. Fuente: [Dovecot — LMTP Server](https://doc.dovecot.org/main/core/config/delivery/lmtp.html).

Tampoco basta «instalar Dovecot»: hay que definir usuarios de buzón, rutas y propiedad de Maildir, aislamiento por organización, credenciales, autenticación IMAP, SSL/TLS, certificados, LMTP local, registros y estrategia de respaldo. La decisión formal se cierra **antes de F6**, no mientras se programa el adaptador de entrega.

## 17. ¿Qué es un listener Java y dónde entra el kernel?

Un **listener** es un componente que espera conexiones entrantes en una dirección y puerto. En Java, una implementación básica usa `java.net.ServerSocket`. Cuando se crea o enlaza, el servidor pide al **kernel** de Linux reservar un endpoint local para escuchar conexiones. El kernel se encarga de la pila TCP/IP y ofrece al programa un socket para cada conexión aceptada.

**Kernel** = núcleo del sistema operativo. Coordina procesos, memoria, archivos, dispositivos, controladores y operaciones de red. Ubuntu es una distribución que incluye un kernel Linux más aplicaciones, herramientas y servicios.

Pseudocódigo conceptual (NO es copia del código real de Claude):

```java
InetAddress local = InetAddress.getByName("127.0.0.1");
try (ServerSocket server = new ServerSocket()) {
    server.bind(new InetSocketAddress(local, 2525), 32);
    while (activo) {
        Socket cliente = server.accept();
        // Atender de forma limitada y segura la sesión del cliente.
    }
}
```

- `InetAddress`: representa una dirección IP.
- `InetSocketAddress`: combina dirección IP y puerto.
- `ServerSocket`: socket que escucha conexiones nuevas.
- `bind(...)`: solicita enlazar un endpoint local; `32` es ejemplo de backlog, no límite completo de clientes.
- `accept()`: entrega una conexión establecida para atender una sesión.
- `Socket`: representa la comunicación bidireccional con un cliente.
- `try-with-resources`: cierra recursos al terminar incluso si ocurre un error.

**Alternativas Java:** API tradicional bloqueante `java.net`, NIO `ServerSocketChannel`, frameworks de red. Elegimos API estándar sencilla al principio para entender el protocolo; NIO solo si pruebas de carga justifican complejidad. No agregamos Netty ni otro framework sin autorización.

## 18. ¿Qué es una sesión y una máquina de estados SMTP?

Una **sesión SMTP** es una conversación mantenida entre un cliente y un servidor sobre una conexión. Guarda información temporal como saludo, remitente del sobre, destinatarios, tamaño recibido y estado actual. No equivale a la sesión de login web de IncideSec.

Una **máquina de estados** limita qué operaciones son válidas según lo que ocurrió antes. Ejemplo didáctico simplificado:

```mermaid
stateDiagram-v2
    [*] --> Conectado
    Conectado --> Saludado: EHLO o HELO
    Saludado --> Remitente: MAIL FROM valido
    Remitente --> Destinatarios: RCPT TO permitido
    Destinatarios --> LeyendoDATA: DATA, responder 354
    LeyendoDATA --> Saludado: Fin de DATA y resultado final
    Saludado --> Saludado: NOOP
    Remitente --> Saludado: RSET
    Destinatarios --> Saludado: RSET
    Conectado --> Cerrado: QUIT
    Saludado --> Cerrado: QUIT
    Remitente --> Cerrado: QUIT
    Destinatarios --> Cerrado: QUIT
    Cerrado --> [*]
```

**Simplificación deliberada:** SMTP puede permitir múltiples transacciones por conexión; el estado tras finalizar DATA debe permitir otra transacción de acuerdo con la implementación y RFC. Estados de error, límites y reset se especifican en las tablas reales de F1. No usar este dibujo como reemplazo de la implementación real.

¿Qué pasa si el cliente envía `DATA` sin `MAIL FROM` y un `RCPT TO` válido? El servidor no debería aceptar el cuerpo; una respuesta típica es **`503 Bad sequence of commands`**. Eso demuestra por qué el parser por sí solo no basta: hay que verificar sintaxis **y secuencia**.

**Parser:** interpreta las letras y argumentos (`MAIL FROM:<...>`). **Máquina de estados:** decide si ese comando se permite ahora. **Servicio de destinatarios:** decide si ese destinatario pertenece a los permitidos. Son tres preguntas diferentes.

## 19. Validación sintáctica, destinatarios, sobre y cabeceras

- **Sintaxis:** que el comando siga el formato del protocolo; por ejemplo, estructura de `MAIL FROM`, límites de línea, cierre `CRLF`, caracteres y delimitadores permitidos.
- **Semántica:** que lo pedido tenga sentido en la sesión actual, p. ej., `RCPT TO` solo después de un remitente aceptado.
- **Validación de destinatarios:** que la cuenta y el dominio pertenezcan al conjunto autorizado por el laboratorio o la organización, y que no se use nuestro servidor para reenviar a terceros libremente.
- **Sobre SMTP (*envelope*):** remitente de retorno `MAIL FROM` y destinatarios `RCPT TO`, utilizados para transporte. No necesariamente coinciden con `From:` y `To:` de las **cabeceras visibles del mensaje**.
- **Cabeceras RFC 5322:** `From:`, `To:`, `Subject:`, `Date:`, `Message-ID:` y otras, que describen el mensaje al usuario y a los sistemas de procesamiento. Pueden ser engañosas, por eso se usan autenticaciones adicionales en fases posteriores.

**Ejemplo:** una cabecera `To: gerente@lab.invalid` no autoriza el mensaje por sí sola si el sobre SMTP dice `RCPT TO:<tercero@otro.invalid>`. El control antirelay debe basarse en la identidad y los destinatarios de sobre y en las políticas pertinentes.

## 20. ¿Qué es DATA, CRLF, dot-stuffing, MIME y smuggling?

### 20.1. DATA

El comando `DATA` indica que el cliente quiere transmitir el contenido del mensaje (cabeceras, línea vacía y cuerpo) **después** de definir remitente y al menos un destinatario aceptado. El servidor responde generalmente `354` si está listo para recibir el contenido. No es una base de datos llamada DATA; es un verbo del protocolo SMTP.

### 20.2. CRLF

En SMTP, las líneas se delimitan convencionalmente con dos caracteres especiales: `CR` (*carriage return*, retorno de carro, `\r`) y `LF` (*line feed*, salto de línea, `\n`). **CRLF es la secuencia `\r\n`**. Una implementación estricta no debe aceptar combinaciones ambiguas que distintas máquinas puedan interpretar de forma distinta.

### 20.3. Dot-stuffing y des-escape de puntos

SMTP utiliza una línea que contiene **solo un punto** para terminar DATA: conceptualmente `\r\n.\r\n`. ¿Qué ocurre si el contenido verdadero contiene una línea que comienza por `.`? El cliente agrega otro punto delante, de manera que no se confunda con el terminador. Al recibirlo, el servidor retira **un** punto de protección de las líneas que lo requieren.

**Ejemplo ilustrativo** (el texto visible a la derecha del separador no forma parte de los bytes enviados):

```text
Cliente envia dentro de DATA        Mensaje interpretado
..Hola                              .Hola
...texto                            ..texto
.                                   FIN DE DATA
```

Se deben preservar los bytes del contenido que corresponden, no eliminar cualquier punto que aparezca. La frontera entre DATA y el siguiente comando exige especial cuidado.

### 20.4. SMTP smuggling

Se refiere a aprovechar **interpretaciones distintas del final de DATA entre sistemas SMTP** para que los mismos bytes se interpreten como uno o varios mensajes de forma diferente. Es relevante cuando un proxy o gateway es más tolerante que el siguiente servidor. Medidas: terminación estricta, CRLF correcto, rechazo de secuencias ambiguas y pruebas negativas; no basta filtrar una palabra peligrosa.

### 20.5. MIME

**MIME (Multipurpose Internet Mail Extensions)** permite que el correo contenga varias partes (texto, HTML, imágenes, adjuntos), tipos de contenido, codificaciones y límites multipart. SMTP transmite el mensaje; MIME describe cómo interpretar su interior. El tratamiento MIME llega especialmente en F4, con límites de tamaño, profundidad, expansiones y adjuntos; no debemos declarar un antivirus propio sin implementar y validar capacidades reales.

## 21. Cola durable, retención HOLD, `250`, reintentos y duplicados

**Cola (*queue*)** = conjunto de mensajes aceptados pendientes de procesar, entregar, retener o reintentar. **Durable** significa que sus datos y estados sobreviven a caídas y reinicios razonables dentro del modelo de fallo probado.

No basta con tener una carpeta `tmp/`. La cola requiere conservar **el mensaje y la información del sobre**: identificador de cola, remitente, destinatarios, organización/fuente, fecha, huella de integridad, estado por destinatario y versión de política cuando aplique.

### Ciclo simplificado

```mermaid
flowchart TD
  A[DATA completo] --> B[Validar sintaxis y limites]
  B --> C[Persistir contenido y metadatos]
  C --> D{Compromiso durable comprobado?}
  D -->|No| E[4xx temporal o 5xx si error permanente adecuado]
  D -->|Si| F[250 aceptado por SMTP]
  F --> G[Aplicar politica y registrar eventos]
  G --> H{Resultado}
  H -->|HOLD| I[Retener hasta orden valida]
  H -->|Permitir| J[Planificar entrega]
  I -->|Liberar autenticado| J
  J --> K{Entrega por destinatario}
  K -->|Aceptada| L[Registrar exito final]
  K -->|Temporalmente fallida| M[Reintento con limite y politica]
  K -->|Permanentemente fallida| N[Estado terminal y notificacion si corresponde]
```

**La garantía `250` es crítica:** una respuesta de aceptación después de DATA supone asumir la responsabilidad SMTP, no «el cliente se conectó» ni «los bytes llegaron». La RFC 5321 §6.1 describe esa responsabilidad.

**Escritura atómica:** estrategia para que un cambio de estado sea visible completo o no visible, evitando archivos parcialmente publicados. `fsync`: operación de sincronización con almacenamiento que ayuda a garantizar persistencia de datos/metadatos según sistema de archivos y hardware; escribir dos archivos de forma secuencial no crea automáticamente una transacción atómica entre ambos. Se necesitan protocolo de recuperación, nombres temporales, validación de huellas, controles de orden, renombrados y pruebas de fallo.

**ACK perdido:** incluso si el servidor guarda y responde `250`, la conexión puede caer antes de que el cliente vea esa respuesta. El cliente puede reintentar y producir un correo duplicado. Por eso no prometeremos «exactly once» extremo a extremo. Buscaremos idempotencia donde sea posible, rastreo por identificador y manejo explícito de duplicados, sin eliminar mensajes distintos solo porque tengan el mismo hash.

**HOLD:** estado administrativo en el que el servidor impide la entrega hasta que exista autorización. Liberar HOLD no significa que el buzón haya aceptado el mensaje; la entrega es una fase posterior y comprobable.

**ID de cola:** el backend actual, según auditoría de Claude, exige en órdenes y contenido caracteres ASCII alfanuméricos de longitud 6–20. Se propone un identificador generado por el servidor de **20 caracteres alfanuméricos**, comprobando colisiones. No usar directamente UUID estándar de 36 caracteres ni ULID estándar de 26 caracteres sin cambiar el contrato autorizado.

## 22. DNS y MX: cómo encuentra un remitente el servidor receptor

**DNS (Domain Name System)** es el sistema distribuido que traduce nombres y publica distintos registros. **MX (Mail Exchanger)** declara qué servidores reciben correo para un dominio y su preferencia.

Ejemplo **ficticio**, no hay que publicarlo:

```text
empresa.invalid.               MX 10 correo.empresa.invalid.
correo.empresa.invalid.        A     203.0.113.10
```

Un MTA emisor pregunta al DNS por los MX del dominio del destinatario, obtiene el nombre del host receptor y resuelve su dirección IP A/AAAA, luego intenta una conexión SMTP (usualmente TCP/25). Un MX no almacena correos y no es una URL HTTPS. Las prioridades menores se prefieren normalmente sobre números mayores, sujeto a reglas aplicables.

- **A:** nombre → IPv4.
- **AAAA:** nombre → IPv6.
- **MX:** servidor de correo preferido para un dominio.
- **TXT:** texto DNS donde suelen publicarse SPF y DMARC, entre otros.
- **TLSA:** asocia material de certificado/clave con un servicio dentro de DANE con DNSSEC.
- **CNAME:** alias, con restricciones relevantes cuando se usa en objetivos específicos.

La dirección `203.0.113.10` y el dominio `.invalid` son ejemplos reservados para documentación, no objetivos reales de conexión.

### DNS no equivale a conectividad

Tener un MX correcto no garantiza que lleguen correos. También necesitamos IP pública alcanzable, ruta de red, firewall, puerto TCP/25 utilizable, proceso receptor funcionando, respuestas SMTP correctas, permisos para destinatarios y operación estable. Tu laptop dentro de una LAN con NAT **no es automáticamente un servidor SMTP público**. La fase F9 exige una evaluación separada de proveedor, puertos, DNS y seguridad; no cambiaremos el MX de Azure por improvisación.

## 23. SPF, DKIM y DMARC: tres piezas distintas

| Mecanismo | Pregunta | Cómo funciona en términos sencillos | Límite importante |
|---|---|---|---|
| **SPF** | ¿La IP emisora está autorizada para el dominio del sobre SMTP? | Consulta una política publicada en DNS y la compara con la IP del emisor | No autentica por sí solo el contenido ni el From visible |
| **DKIM** | ¿La firma del mensaje corresponde a una clave publicada por un dominio? | Firma criptográfica de ciertos encabezados y cuerpo; la clave pública se consulta por DNS | Una firma válida no prueba que el mensaje sea inocuo |
| **DMARC** | ¿Se alinea una autenticación SPF/DKIM válida con el dominio del `From:` visible, y qué política declara el propietario? | Evalúa resultados y alineación; puede especificar política y reportes | No sustituye antimalware, filtros ni autorización de destinatarios |

**Estado normativo a noviembre de 2026:** SPF RFC 7208; DKIM RFC 6376; DMARC RFC **9989** (publicada en mayo de 2026); los informes DMARC se describen en las RFC 9990 y 9991. La RFC 7489 es histórica/sustituida en ese conjunto. En F7 consultaremos versiones normativas y verificaremos los casos exactos antes de afirmar conformidad.

**Alternativas:** filtros basados en IP, reputación, análisis de contenido o heurísticas no equivalen a SPF/DKIM/DMARC. Podrán complementar nuestras políticas, no reemplazar su función de autenticación de dominios.

## 24. TLS y MITM: cómo funciona realmente y qué protege

### 24.1. ¿Qué es TLS y de dónde viene?

**TLS (Transport Layer Security)** es un protocolo estandarizado por la IETF, desarrollado como evolución de SSL para crear comunicaciones con confidencialidad, integridad y autenticación del extremo bajo las verificaciones adecuadas. No es un archivo mágico «almacenado en un puerto»: es un **protocolo implementado en software**, con algoritmos criptográficos y claves; el sistema utiliza certificados y almacenes de confianza para decidir a qué identidad creer.

TLS opera **encima de TCP** en nuestro caso típico. Los datos de SMTP o HTTPS se protegen antes de transmitirse; al llegar al extremo se verifican y descifran para que el programa autorizado los procese.

### 24.2. Handshake TLS simplificado

1. El cliente inicia la negociación: versiones TLS y algoritmos soportados, datos aleatorios y material para acuerdo de claves.
2. El servidor responde con parámetros elegidos y, normalmente, un **certificado** que contiene identidad y clave pública.
3. El cliente verifica la **cadena de confianza**, vigencia y nombre del servidor según la política aplicable. En algunos flujos SMTP públicos la verificación es oportunista y requiere políticas adicionales para ser obligatoria.
4. Ambos derivan claves simétricas de sesión mediante un intercambio de claves, típicamente efímero.
5. Los mensajes posteriores se cifran y autentican con claves de sesión (por ejemplo, algoritmos AEAD).
6. La aplicación recibe el texto original **solo después** de las comprobaciones criptográficas adecuadas.

### 24.3. ¿Dónde se alojan las claves?

- **Clave privada del servidor:** debe residir en un almacén protegido (archivo con permisos adecuados, keystore Java o sistema aprobado), nunca en Git, logs o documentación pública.
- **Certificado público:** puede enviarse a clientes; no es un secreto.
- **Autoridades de certificación de confianza:** se mantienen en truststores del sistema/JVM o una infraestructura privada diseñada.
- **Claves de sesión:** normalmente viven temporalmente en memoria del proceso y en el estado del protocolo; no se almacenan en el correo ni en un puerto.

**En Java** podemos usar **JSSE**, que forma parte del JDK 21; no requiere introducir un framework nuevo. Usar JSSE no significa que TLS esté habilitado automáticamente: hay que implementar configuración, identidad, certificados, protocolos y pruebas.

### 24.4. ¿Por qué protege los datos en tránsito?

Porque el atacante que intercepte paquetes de red ve bytes protegidos criptográficamente y, sin las claves de sesión, no debería poder descifrar el contenido ni alterar registros TLS válidamente. Pero sí podría interrumpir la conexión y existe riesgo de suplantación si **el cliente no verifica la identidad correcta**.

**No protege:** un endpoint comprometido, un mensaje ya descifrado en disco, un servidor legítimo que inspecciona el contenido, malware dentro del host, un certificado falso aceptado por el usuario o filtración de la clave privada.

### 24.5. STARTTLS vs TLS implícito

- **STARTTLS:** la conexión comienza con un protocolo legible; se anuncia la extensión y luego se solicita el cambio a TLS. Es propio de SMTP y otras aplicaciones, pero no basta por sí solo para garantizar que un intermediario activo no pueda degradar una negociación **oportunista**.
- **TLS implícito:** la negociación TLS empieza inmediatamente al abrir la conexión, como en el servicio de submission TCP/465 y en IMAP TCP/993.
- **MTA-STS / DANE:** mecanismos adicionales para imponer requisitos de TLS e identidad en determinadas rutas de correo entre servidores, con políticas y DNSSEC en el caso DANE.

**MITM activo:** puede alterar o desviar tráfico sin las protecciones necesarias. Para F1 basta aislamiento loopback; para F7 necesitaremos pruebas de certificado válido, nombre equivocado, certificado no confiable, downgrade y política. Para F9 público la decisión de TLS debe responder al modelo de amenaza real.

### 24.6. SMTP, SSH y LUKS protegen cosas distintas

| Protección | Área | ¿Qué cubre? | ¿Qué NO demuestra? |
|---|---|---|---|
| SSH | Sesión Windows↔Ubuntu | Transporte cifrado y autenticación de host/usuario | Que el SMTP Java acepte/entregue correos |
| TLS SMTP/IMAP/HTTPS | Tránsito entre extremos de aplicación | Cifrado e integridad del canal y autenticación según configuración | Que el contenido sea extremo a extremo privado |
| LUKS2 | SSD cifrado | Datos almacenados cuando el volumen está bloqueado | Seguridad de una sesión Ubuntu ya desbloqueada |
| SPF/DKIM/DMARC | Autenticación de dominio del remitente | Señales para políticas de origen y alineación | Ausencia de malware/phishing |
| RBAC y auditoría | Backend IncideSec | Permisos y trazabilidad | Que el transporte TCP esté cifrado |

## 25. Política operativa, seguridad por defecto y alcance académico

Una **política operativa** es el conjunto de decisiones de funcionamiento que define qué acepta el servidor, cuándo retiene, a qué destino entrega, cuánto intenta reentregar, cuánto tiempo conserva mensajes y cómo responde ante fallos. Debe ser explícita, versionada y verificable.

Ejemplos de decisiones que no debemos improvisar:

- Lista de dominios y destinatarios autorizados para evitar **open relay**.
- Política cuando el backend IncideSec no responde (usar último snapshot válido con límites o devolver `451`).
- Tiempo máximo en HOLD, destino de mensajes vencidos y autorización para liberación.
- Cuotas máximas de disco, tamaño de correo, número de destinatarios y conexiones.
- Política de reintentos con retrasos; estados temporales y permanentes.
- Protección contra contenido malicioso, MIME anidado y archivos adjuntos.
- Identidad de cada organización y segregación de mensajes.
- Retención de logs, borrado seguro según alcance y protección de datos personales.
- Configuración de TLS/certificados cuando corresponda.
- Procedimiento de recuperación por caída, reinicio y disco lleno.

**Open relay** = permitir que terceros utilicen el servidor como intermediario de entrega a destinatarios ajenos sin autorización. Lo evitamos al validar RCPT TO en función del destino y del rol autorizado. Simplemente responder `250` a cualquier `RCPT TO` es incorrecto para un sistema expuesto.

**Fallo cerrado (*fail closed*)** no significa siempre «no aceptar ningún mensaje». Significa preservar la política de seguridad ante incertidumbre; un `451` temporal puede ser correcto si no hay reglas confiables. En entornos con cola persistente y políticas cacheadas hay un diseño más complejo, siempre sujeto a validación.

## 26. SSH en tu caso: diagnóstico real y procedimiento por fases sin sorpresas

### 26.1. Qué verificamos ya

El 21 de noviembre compartiste:

```text
$ systemctl status ssh --no-pager
Unit ssh.service could not be found.

$ ip -4 -br addr
lo      UNKNOWN 127.0.0.1/8
wlp4s0  UP      192.168.18.6/24

$ sudo ufw status verbose
Estado: inactivo
```

**Interpretación:** la unidad `ssh.service` no está presente (probablemente no está instalado OpenSSH Server), el Wi-Fi tiene una dirección IPv4 local y UFW está inactivo. Esto **no prueba** que la laptop tenga el puerto 22 abierto en el router. **También puede haber filtrado por otro nivel**.

### 26.2. Instalación propuesta de una sola herramienta nueva

**OpenSSH Server:** paquete gratuito y mantenido para administración remota; alternativa: trabajar físicamente delante de Ubuntu. Su instalación está justificada para operar desde Windows. No requiere montar otro servidor web, VPN ni publicar puertos en el router.

Comandos **a ejecutar en Ubuntu tras aprobar OpenSSH Server**:

```bash
sudo apt update
sudo apt install openssh-server
sudo systemctl enable --now ssh
systemctl is-active ssh
sudo ss -ltnp '( sport = :22 )'
```

**Explicación:**

| Comando/fracción | Significado | Efecto | Verificación |
|---|---|---|---|
| `sudo` | Elevar permisos del comando | Da privilegios para administrar paquetes/servicios | Exige contraseña/privilegios propios |
| `apt update` | Refrescar índices de paquetes | Modifica caché local de índices; NO instala upgrades | Salida de APT |
| `apt install openssh-server` | Instalar servicio SSH | Descarga/instala paquete y dependencias | `systemctl status ssh` |
| `systemctl enable` | Habilitar inicio automático | Ajusta enlaces de unidades systemd | `systemctl is-enabled ssh` |
| `--now` | Aplicar el cambio también ahora | Arranca el servicio inmediatamente | `systemctl is-active ssh` |
| `ss -ltnp` | Sockets listening, TCP, numeric, process | Consulta puertos y PIDs; no modifica red | Ver listener TCP/22 |
| `'( sport = :22 )'` | Filtro local por puerto 22 | Solo filas de socket local 22 | No aparecerá SMTP por confusión |

**Seguridad:** durante la preparación el servicio puede escuchar en las interfaces de la laptop; la restricción a Windows se hará mediante reglas de UFW una vez conocida la IP Windows. Hasta entonces, usar LAN privada de confianza, contraseña fuerte y sin redirección pública. Si la LAN no es confiable, configurar el firewall/identidad antes de dejar expuesto el servicio.

### 26.3. Verificar identidad antes de conectar desde Windows

En Ubuntu (consola física):

```bash
ssh-keygen -lf /etc/ssh/ssh_host_ed25519_key.pub
```

- `ssh-keygen` gestiona y examina claves SSH.
- `-l` muestra huella digital.
- `-f` selecciona el archivo **público de host** (no la clave privada).

En PowerShell de Windows:

```powershell
ssh -V
Test-NetConnection 192.168.18.6 -Port 22
ssh brianzapana@192.168.18.6
```

Verificar la huella **exacta** contra Ubuntu antes de aceptar `yes` por primera vez. Si la IP cambió, usar la dirección vigente. **No subir claves privadas a chats ni repositorios**.

### 26.4. Autenticación por clave Ed25519 (recomendada)

En PowerShell de Windows, crear un par de claves **dedicado a esta laptop**:

```powershell
New-Item -ItemType Directory -Force -Path "$env:USERPROFILE\.ssh" | Out-Null
ssh-keygen -t ed25519 -a 100 -f "$env:USERPROFILE\.ssh\id_ed25519_victus" -C "windows-a-victus"
```

- `-t ed25519`: algoritmo de firma.
- `-a 100`: endurece la derivación de clave a partir de la frase de paso del archivo privado.
- `-f`: ruta donde guardar el par de claves.
- `-C`: comentario identificador, no parte del protocolo de autenticación.

Al crear la clave, elegir una frase de paso fuerte. **Guardar en Windows el archivo privado** `id_ed25519_victus`; compartir **solo** el `.pub` con Ubuntu.

Después de validar la primera conexión por contraseña y la huella de host, copiar la clave pública a Ubuntu (ejemplo desde PowerShell):

```powershell
Get-Content "$env:USERPROFILE\.ssh\id_ed25519_victus.pub" | ssh brianzapana@192.168.18.6 'umask 077; mkdir -p ~/.ssh; cat >> ~/.ssh/authorized_keys; chmod 700 ~/.ssh; chmod 600 ~/.ssh/authorized_keys'
```

Esto **solo envía la clave pública** por la conexión SSH. Se guarda en `authorized_keys`, donde el servidor busca claves de usuario permitidas. Verificar luego:

```powershell
ssh -i "$env:USERPROFILE\.ssh\id_ed25519_victus" brianzapana@192.168.18.6
```

No desactivar la autenticación por contraseña sin confirmar en una segunda terminal que funciona el inicio por clave. Evitar bloquear el propio acceso remoto.

### 26.5. UFW, limitación a Windows y riesgo de cortarse el acceso

Primero consulta en Windows:

```powershell
ipconfig
```

Identifica la IPv4 de la PC Windows en la misma LAN, **no uses el 192.168.18.6 de Ubuntu como IP origen**. Con esa dirección, una regla **conceptual** sería:

```bash
sudo ufw allow from <IP_REAL_DE_WINDOWS> to any port 22 proto tcp
sudo ufw enable
sudo ufw status numbered
```

**No copiar literalmente `<IP_REAL_DE_WINDOWS>`**: sustituirlo por la IP comprobada. Aplicar el cambio solo teniendo acceso físico a Ubuntu y tras confirmar que la regla permite a Windows. Si se activa UFW sin esa regla, el firewall podría impedir SSH. Mantener control del firewall aunque una red privada use NAT. No añadir reglas para SMTP/2525: en F1 escucha en loopback y no necesita entrada desde LAN.


### 26.6. Túnel SSH para probar SMTP desde Windows sin publicar el puerto 2525

Una vez que SSH esté configurado y el SMTP se ejecute en Ubuntu escuchando **solo** `127.0.0.1:2525`, podemos probarlo desde la PC Windows mediante **reenvío local de puertos SSH**. Esta función de OpenSSH crea un canal cifrado para la prueba; no requiere abrir el listener Java en `0.0.0.0` ni autorizar el puerto SMTP en el router.

En PowerShell, después de verificar identidad del host y autenticación por clave:

```powershell
ssh -i "$env:USERPROFILE\.ssh\id_ed25519_victus" -N -L 12525:127.0.0.1:2525 brianzapana@192.168.18.6
```

- `-i`: archivo de identidad privada local en Windows.
- `-N`: no ejecutar una shell/comando remoto; mantener el túnel.
- `-L`: crear redirección local. `12525` es **puerto local en Windows** elegido para evitar que un servidor F1 Windows ocupe 2525; `127.0.0.1:2525` es el destino visto **desde Ubuntu**.
- `brianzapana@192.168.18.6`: usuario y dirección LAN vigentes de Ubuntu, sustituir si cambian.

**Mapa del túnel:** `cliente en Windows → Windows 127.0.0.1:12525 → canal SSH cifrado TCP/22 → Ubuntu 127.0.0.1:2525 → Java`. La aplicación SMTP sigue sin aceptar conexiones directas desde la LAN. No es equivalente a cifrar SMTP de extremo a extremo si otros sistemas usan conexiones diferentes; es una técnica acotada de laboratorio.

La conexión queda abierta mientras el túnel exista; se termina con `Ctrl+C` en esa consola. Verificar que el puerto local 12525 esté libre antes de iniciarlo. Este paso es **posterior** a la validación básica de F1 sobre la misma laptop.

## 27. Git y GitHub: lo que ya hizo Claude y lo que falta

### 27.1. Estado declarado el 21-11-2026

Claude informó que la rama `main` local quedó en el commit `8f43114`, con integraciones desde `feat/gateway-smtp-control` y las nuevas carpetas de documentación y SMTP. También reportó **56 pruebas F1 exitosas en Windows**. No configuró remotos ni ejecutó `push`.

**Importante:** en un prompt Git que originalmente enfatizaba documentación, aparece `smtp/` como código ya creado y confirmado. Debemos **auditar lo que existe** antes de ampliar F1 o darlo por aprobado. No se puede deducir qué bibliotecas contiene, cuál es su implementación de DATA o si responde 451/250 sin abrir el código/los resultados.

Archivos que Claude dejó fuera: `INCIDESEC_SEGURIDAD_MIGRACION_Y_DICCIONARIO/` (histórico antiguo), respaldo de Caddy, y el Markdown maestro anterior en `Ubuntu/`. **No incluirlos automáticamente** al publicar. Recomiendo mover una copia revisada de este documento a `docs_maestra/` en un commit documental específico, si apruebas su contenido.

### 27.2. Camino seguro hacia el GitHub privado

1. En GitHub crear un repositorio **privado**, vacío, sin README/`gitignore` iniciales, por ejemplo `incidesec`.
2. En Windows comprobar `git status`, `git log -1`, `git branch` y `git remote -v` desde la raíz de InsideSec.
3. Registrar en GitHub una clave pública SSH de **Windows** o configurar autenticación HTTPS autorizada, sin exponer la privada.
4. Revisar archivos y **todo el historial a publicar**; el análisis por patrones es útil pero no prueba matemáticamente ausencia de secretos. Si aparece un secreto real, detener el push y rotarlo/planificar remediación.
5. Establecer remoto solamente cuando se conozca la URL real:

   ```bash
   git remote add origin git@github.com:USUARIO_O_ORGANIZACION/incidesec.git
   git push -u origin main
   ```

   Los comandos se ejecutan **en la PC Windows**, no en Ubuntu, usando el identificador real. No usar `--force`.
6. En GitHub comprobar que el repo sigue **privado**, que `main` sea principal y que se restrinja el force-push/borrado según las opciones disponibles.
7. En Ubuntu generar **otra clave de usuario diferente** para GitHub; conectar con `ssh -T git@github.com` y clonar:

   ```bash
   mkdir -p ~/proyectos
   git config --global core.autocrlf input
   git clone git@github.com:USUARIO_O_ORGANIZACION/incidesec.git ~/proyectos/incidesec
   cd ~/proyectos/incidesec
   git status --short
   git log -1 --oneline
   ```

**No confundir tres accesos SSH distintos:** (a) Windows→Ubuntu para administración; (b) Windows→GitHub para publicar; (c) Ubuntu→GitHub para clonar. Cada equipo usa sus propias claves, host fingerprints y permisos. Un archivo `authorized_keys` de Ubuntu no sustituye las claves que GitHub necesita.

### 27.3. Primer F1 en Ubuntu después de clonar

No asumir que la compilación Windows es Linux. Primero inspeccionar `smtp/pom.xml`, su README y el procedimiento real; ejecutar las pruebas con la versión Maven aprobada y compilar. Capturar evidencia:

- `git log -1 --oneline` en Ubuntu igual al commit remoto esperado.
- `java -version`, `javac -version`, `mvn -version`.
- Salida de compilación y pruebas con conteos.
- `ss -ltn '( sport = :2525 )'` antes y mientras corre el servidor.
- Transcript SMTP con Python `smtplib` u otra herramienta **ya aprobada**.
- Verificación de que `127.0.0.1` es el único endpoint de escucha.
- Prueba específica sobre aceptación de DATA, mensajes malformados, destinatarios no autorizados y cierre del proceso.
- Registro de la discrepancia si F1 usa dependencias nuevas o responde `250` sin cola.

No comenzar F2 hasta cerrar la auditoría F1.

## 28. Comandos: cómo se leen y qué significa cada uno

Una línea de terminal tiene **programa**, **opciones**, **argumentos** y a veces **operadores del shell**. Un puerto no es una ruta; `~` se expande a tu carpeta personal; comillas pueden agrupar argumentos; `|` encadena la salida de un programa a la entrada de otro.

| Comando | Partes | Tipo | ¿Qué demuestra / cuál es el límite? |
|---|---|---|---|
| `java -version` | `java` ejecución JVM; `-version` imprime versión | Solo lectura | Java ejecutable; no prueba que exista `javac` |
| `javac -version` | Compilador Java y su versión | Solo lectura | JDK disponible; no prueba compilación de SMTP |
| `mvn -version` | Maven y entorno Java asociado | Solo lectura | Maven instalado y JVM elegida; no prueba tests |
| `python3 --version` | Runtime Python | Solo lectura | Disponible para pruebas `smtplib` |
| `git --version` | CLI de control de versiones | Solo lectura | Programa instalado, no conexión remota |
| `ss -ltn '( sport = :2525 )'` | `-l` listeners, `-t` TCP, `-n` numeric, filtro `sport` | Solo lectura | No listener observado; no demuestra firewall |
| `ls -ld ~/incidesec-lab/evidencias/f1` | `-l` formato detallado, `-d` muestra el directorio | Solo lectura | Existencia/permisos del directorio |
| `mkdir -p ~/incidesec-lab/evidencias/f1` | `-p` padres, ruta local | **Modifica** sistema de archivos | Crea carpeta, no instala servicio |
| `systemctl status ssh --no-pager` | `status` unidad, `--no-pager` salida directa | Solo lectura | Servicio/estado, no confirma acceso remoto |
| `ip -4 -br addr` | IPv4, breve, direcciones | Solo lectura | IP de interfaces; DHCP puede modificarla |
| `sudo ufw status verbose` | Privilegios, firewall UFW, detalle | Solo lectura | Estado de UFW, no reglas externas del router |
| `ss -ltnp` | Añade `-p` PID/proceso cuando autorizaciones lo permiten | Solo lectura | Qué proceso escucha puertos; no prueba identidad externa |
| `ssh-keygen -lf ...pub` | `-l` fingerprint, `-f` archivo público | Solo lectura | Huella del host/clave consultada |
| `git status --short` | Vista abreviada de cambios | Solo lectura | Archivos Git locales, no asegura ausencia de secretos |
| `git pull --ff-only` | Actualiza solo si hay avance lineal | **Modifica** copia local | Evita merge implícito; requiere no pisar cambios |
| `git push -u origin main` | Publica commits y configura tracking | **Modifica** remoto | No usar antes de autorización, auditoría y creación privada |

**Tu error observado:** `ss-ltn` no existe: el programa es `ss` y sus opciones `-ltn` están separadas por espacio. **Otro error observado:** `ls -ld` informó que no existía la carpeta; se corrige con `mkdir -p`, no alterando permisos globales.

## 29. Plan F0–F9 como currículo de ingeniería: qué entregaremos por cada hito

| Fase | Conocimiento necesario | Construcción/decisión | Evidencia obligatoria | Pregunta difícil del panelista |
|---|---|---|---|---|
| F0 | Linux, sockets, TCP/IP, Java/Maven, SSH, Git, firewall | Host confiable, acceso remoto y repo sincronizado | Versiones, red, consola por clave y hash de commit | ¿Cómo pruebas que no publicaste un puerto SMTP? |
| F1 | RFC 5321, parseo, sesiones, CRLF, sockets, estados | Listener/SMTP local, sin aceptación durable | 56 tests Windows reportados **más** tests en Ubuntu, transcript y 451 | ¿Qué pasa si envío DATA sin RCPT? |
| F2 | FS, durabilidad, `fsync`, atomicidad, recuperación | Cola de cuerpo+metadatos y 250 tras commit | Pruebas de crash, reintentos, disco lleno, integridad | ¿Por qué escribir un `.eml` no garantiza que el mensaje sobreviva? |
| F3 | Antirelay, control recursos, autorización | Destinatarios, cuotas, timeouts, límites | Tests negativos y presión | ¿Cómo evitas un open relay? |
| F4 | RFC 5322/MIME, reglas, políticas de correo | Evaluación propia, HOLD seguro | Casos permitir/retener/rechazar | ¿Qué ocurre con un adjunto MIME malformado? |
| F5 | HTTPS, JWT/API keys según contrato, idempotencia, RBAC | Pull de políticas/órdenes, auditoría | End-to-end con `Incidesec_test`, sin Azure | ¿Cómo vinculas un mensaje a una organización y fuente? |
| F6 | MDA, Maildir, LMTP, IMAP, Dovecot | Entrega visible en buzón real o alternativa aprobada | LMTP aceptado, Maildir/IMAP y Thunderbird | ¿Demuestras recepción o entrega final? |
| F7 | TLS/PKI, identidad, SPF/DKIM/DMARC, amenazas MITM | TLS y autenticación según rutas | Certificado válido/inválido, downgrade y DNS | ¿STARTTLS por sí solo evita MITM? |
| F8 | Integración E2E, observabilidad, reproducibilidad | Demo N2 desde cero dos veces | Logs, pruebas, vídeo/bitácora, matriz objetivos | ¿Qué evidencia reproduce un tercero sin ti? |
| F9 | DNS MX público, TCP/25, NAT, operación, abuso | Piloto externo opcional | Conectividad y entrega externa verificada | ¿Por qué tu laptop detrás de NAT no basta para recibir correo del mundo? |

**Regla de avance:** cada F tiene un registro de decisión aprobado, pruebas observadas y criterios de aceptación. No se instala una dependencia durante una fase porque «sería cómoda»; antes se explica su necesidad, alternativas, licencia, versión, costo, seguridad e impacto, y se obtiene permiso. ChatGPT redacta este manual técnico por grandes hitos y Claude Code mantiene las explicaciones del código real en paralelo.

## 30. Preguntas difíciles de defensa con respuestas breves y precisas

1. **¿Por qué Java en vez de Python?** Java 21 coincide con el backend existente y ofrece API de sockets y concurrencia; Python sigue siendo útil como cliente de pruebas. La elección no implica que Python sea incapaz de implementar SMTP.
2. **¿Por qué escribir un servidor SMTP si Postfix es más maduro?** El caso académico busca demostrar comprensión y control de la recepción/política; no se atribuye superioridad de seguridad ni producción al prototipo. El gateway Postfix actual se conserva y sirve como referencia.
3. **¿Qué valor aporta IncideSec si el correo ya llega por SMTP?** Políticas por organización, trazabilidad, evaluación de riesgo, eventos y seguimiento de incidentes, no solo transporte.
4. **¿Cuál es la diferencia entre `RCPT TO` y `To:`?** El primero pertenece al sobre de transporte; el segundo es cabecera visible y puede no coincidir.
5. **¿Por qué el listener está en `127.0.0.1`?** Para mantener la prueba en el propio host y no publicar prematuramente el protocolo; no es un mecanismo de autorización o cifrado.
6. **¿Por qué 2525?** Puerto configurable de laboratorio mayor que 1023; no es un puerto SMTP obligatorio ni un almacén de mensajes.
7. **¿TCP evita MITM?** No. TCP brinda fiabilidad/orden, no autenticación criptográfica ni confidencialidad. TLS y correcta verificación de identidad atienden esos riesgos.
8. **¿Qué protege TLS?** El canal entre extremos autenticados según configuración; no los datos una vez descifrados ni la seguridad de endpoints.
9. **¿Por qué STARTTLS oportunista puede fallar?** Un atacante puede intentar degradar la negociación si no existe política de uso y autenticación exigida.
10. **¿Por qué responder 451 en F1 al terminar DATA?** Porque la implementación experimental todavía no tiene una cola durable; no debe aceptar responsabilidad que no puede cumplir.
11. **¿Por qué Dovecot?** Si se aprueba en F6, ofrece un servidor de acceso IMAP y de entrega LMTP maduros mientras nosotros conservamos recepción SMTP y políticas propias. La alternativa IMAP propio amplía mucho el alcance.
12. **¿Qué prueba que Thunderbird vio el mensaje?** La autenticación IMAP de una cuenta de prueba y la recuperación del mensaje específico en INBOX; un evento IncideSec o salida de HOLD no bastan.
13. **¿Qué es open relay?** Reenvío a destinos no autorizados; se evita comprobando destinatarios, dominios permitidos y autorización.
14. **¿Cómo evitas pérdida tras un 250?** Persistencia durable de contenido y metadatos, protocolo de recuperación, pruebas de crash y gestión de reintentos.
15. **¿Cómo detectas duplicados?** Identificadores, estados y eventos idempotentes cuando corresponda, reconociendo que en SMTP existen situaciones de ACK perdido y reintento.
16. **¿Qué significan 56 pruebas Windows?** Que esos casos declarados pasaron en el entorno Windows; no demuestran por sí solos ejecución Ubuntu, conformidad total SMTP ni seguridad para Internet.
17. **¿Por qué usar Git y SSH juntos?** Git distribuye versiones del código; SSH da acceso remoto cifrado o autentica conexiones con GitHub. Son funciones diferentes.
18. **¿Por qué no publicar el MX ahora?** Porque la laptop tiene conectividad LAN, pero no se verificaron IP pública, puerto 25 y garantías operativas; además el gateway Azure no debe ponerse en riesgo.
19. **¿Se puede enviar correo sin un MTA?** Se puede delegar en un servicio/API externo, pero algún sistema sigue desempeñando las funciones de transporte. El proyecto decidió aprender e implementar una parte propia.
20. **¿Qué diferencia hay entre IMAP y SMTP?** SMTP transporta/entrega; IMAP permite consultar buzones almacenados.

## 31. Bibliografía ampliada y enlaces oficiales de estudio

**Fuentes normativas (RFC Editor; edición relevante al 21-11-2026):**

1. **RFC 9293 — TCP**, servicio de flujo de bytes fiable y ordenado. https://www.rfc-editor.org/rfc/rfc9293
2. **RFC 5321 — SMTP**, comandos, respuestas, DATA y responsabilidad de aceptación. https://www.rfc-editor.org/rfc/rfc5321
3. **RFC 5322 — Internet Message Format**, cabeceras y formato de mensajes. https://www.rfc-editor.org/rfc/rfc5322
4. **RFC 2045 y RFC 2046 — MIME**, representación de partes y tipos de contenido. https://www.rfc-editor.org/rfc/rfc2045 y https://www.rfc-editor.org/rfc/rfc2046
5. **RFC 6409 — Message Submission**, MSA y puerto 587. https://www.rfc-editor.org/rfc/rfc6409
6. **RFC 8314 — TLS para submission e IMAP/POP3**, puertos 465 y 993. https://www.rfc-editor.org/rfc/rfc8314
7. **RFC 9051 — IMAP4rev2**, protocolo de consulta de buzones. https://www.rfc-editor.org/rfc/rfc9051
8. **RFC 2033 — LMTP**, transferencia local. https://www.rfc-editor.org/rfc/rfc2033
9. **RFC 1035 — DNS**, registros y funcionamiento. https://www.rfc-editor.org/rfc/rfc1035
10. **RFC 3207 — SMTP STARTTLS**, negociación de seguridad en SMTP. https://www.rfc-editor.org/rfc/rfc3207
11. **RFC 8446 — TLS 1.3**, versión del protocolo. https://www.rfc-editor.org/rfc/rfc8446
12. **RFC 8461 — SMTP MTA-STS**, políticas estrictas de TLS. https://www.rfc-editor.org/rfc/rfc8461
13. **RFC 7672 — DANE para SMTP**, autenticación por DNSSEC/TLSA. https://www.rfc-editor.org/rfc/rfc7672
14. **RFC 7208 — SPF**, validación de rutas autorizadas. https://www.rfc-editor.org/rfc/rfc7208
15. **RFC 6376 — DKIM**, firmas del mensaje. https://www.rfc-editor.org/rfc/rfc6376
16. **RFC 9989 — DMARC**, publicada mayo 2026. https://www.rfc-editor.org/rfc/rfc9989
17. **RFC 9990 — informes agregados DMARC**, mayo 2026. https://www.rfc-editor.org/rfc/rfc9990
18. **RFC 9991 — informes de fallo DMARC**, mayo 2026. https://www.rfc-editor.org/rfc/rfc9991
19. **RFC 7505 — Null MX**, cuando un dominio no recibe correo. https://www.rfc-editor.org/rfc/rfc7505
20. **RFC 8689 — SMTP REQUIRETLS**, requisito por mensaje. https://www.rfc-editor.org/rfc/rfc8689

**Manuales operativos primarios:**

21. OpenSSH Server Ubuntu: https://ubuntu.com/server/docs/how-to/security/openssh-server/
22. Firewall UFW Ubuntu: https://ubuntu.com/server/docs/firewalls/
23. Java SE 21 `ServerSocket` (Oracle): https://docs.oracle.com/en/java/javase/21/docs/api/java.base/java/net/ServerSocket.html
24. Java SE 21 JSSE Guide: https://docs.oracle.com/en/java/javase/21/security/java-secure-socket-extension-jsse-reference-guide.html
25. Python `smtplib` 3.12: https://docs.python.org/3.12/library/smtplib.html
26. Dovecot, LMTP: https://doc.dovecot.org/main/core/config/delivery/lmtp.html
27. Dovecot, Maildir: https://doc.dovecot.org/2.3/admin_manual/mailbox_formats/maildir/
28. Dovecot, IMAP configuración y conceptos: https://doc.dovecot.org/
29. Git comandos oficiales: https://git-scm.com/docs
30. GitHub, subir código local: https://docs.github.com/en/migrations/importing-source-code/using-the-command-line-to-import-source-code/adding-locally-hosted-code-to-github
31. GitHub, añadir remoto: https://docs.github.com/en/get-started/git-basics/managing-remote-repositories
32. GitHub, secretos en historial: https://docs.github.com/en/authentication/keeping-your-account-and-data-secure/removing-sensitive-data-from-a-repository
33. Postfix, SMTP smuggling (referencia comparativa, **no** requiere instalar Postfix): https://www.postfix.org/smtp-smuggling.html

### Nota editorial de referencias

Las fuentes describen estándares y tecnologías, **no certifican nuestro código**. Los nombres de bibliotecas, versiones y configuraciones operativas deberán contrastarse de nuevo cuando se apruebe cada hito. La fecha de las RFC de mayo de 2026 se verificó en RFC Editor; las verificaciones se realizaron para actualizar esta guía y no deben confundirse con pruebas del servidor.

---

**Cierre de versión 2.0.** Este manual es la documentación pedagógica redactada por ChatGPT y queda como baseline conceptual. Claude mantiene por separado la documentación del código real. Ninguna decisión pendiente se transforma en instalación, migración o cambio de arquitectura sin autorización expresa.
