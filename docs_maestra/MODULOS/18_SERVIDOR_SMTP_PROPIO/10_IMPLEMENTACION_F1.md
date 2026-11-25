# 18 — Implementación F1: receptor SMTP local de laboratorio

> **ESTADO (2026-11-24, `6a1b793`): IMPLEMENTADO, CORREGIDO (H-F1-01, 03, 05, 06 y 07) y PROBADO EN WINDOWS con 68/68. NO VALIDADO EN UBUNTU. NO es un servidor de correo: no acepta mensajes** (todo DATA válido recibe `451`).
>
> - Código en `smtp/`, confirmado en Git con el commit `bf9571c` e integrado en `main` (`b528228`).
> - **Revalidado en Windows el 2026-11-24, antes de las correcciones,** sobre `main` en `8f43114`: 56/56 pruebas, código de salida 0 (JDK 21.0.9, Maven 3.9.14). Sondeo `smtplib` contra el proceso en `127.0.0.1:2525`: 250 en EHLO, 550 5.7.1 al relay, 451 4.3.0 tras DATA.
> - **Correcciones del 2026-11-24** (`6a1b793`, autorizadas por el estudiante; §5.2): `mvn -B -ntp clean verify` ejecuta las 68 pruebas y da 68/68; el ejecutor directo, también 68/68; el JAR real en `127.0.0.1:2525` dio 550 5.7.1, 550 5.1.1, 451 4.3.0, 550 5.6.0 al *smuggling* y 550 5.6.0 a los 8 bits. El proceso se detuvo y el puerto quedó libre.
> - Autorización del estudiante, 2026-11-20:
>   - Java 21, proceso separado y sin dependencias de terceros;
>   - escucha solo en 127.0.0.1;
>   - sin Postfix, Rspamd, Dovecot, PostgreSQL, backend, frontend, Azure, Cloudflare ni DNS.
> - Las demás DP-SMTP siguen **pendientes**.
> - **No** están aprobados la cola, la entrega, TLS, SPF, DKIM ni DMARC.

## 1. Estado por pieza (PROPUESTO / IMPLEMENTADO / PROBADO / VALIDADO EN UBUNTU)

> 2026-11-24: las pruebas funcionales UB-F1-01 a 05 se **superaron en Ubuntu según declara el estudiante** (§7.11). La columna «Validado en Ubuntu» sigue en ✘ hasta archivar las evidencias (§7.10).

| Pieza | Propuesto | Implementado | Probado (Windows) | Validado en Ubuntu |
|---|---|---|---|---|
| Escucha en 127.0.0.1:2525 configurable, sin root | ✔ `08` §4 | ✔ `ServidorSmtp` | ✔ `I-CON-02` y `Get-NetTCPConnection` | ✘ |
| Límite global de conexiones (421) | ✔ | ✔ | ✔ `I-LIM-05` | ✘ |
| Límite por IP | ✔ `08` §4 | ✘ (L-03) en F1. **F3 (2026-11-25, `2081c45`): IMPLEMENTADO** (`ServidorSmtp.entrarIp`/`salirIp`, tope `maxConexionesPorIp` = 4; concurrencia, no tasa; en *loopback* equivale a `127.0.0.1`; `14_IMPLEMENTACION_F3_ABUSO.md`) | **F3: PROBADO EN WINDOWS** (`F3-IP-01`, `F3-IP-02`) | ✘ **PENDIENTE DE VALIDACIÓN UBUNTU** |
| Banner, HELO, EHLO, MAIL, RCPT, DATA, RSET, NOOP, QUIT | ✔ | ✔ `SesionSmtp` | ✔ `I-SMTP`, `I-SEQ` | ✘ |
| VRFY 252; 502 para los no implementados; 500 para los desconocidos | ✔ | ✔ | ✔ `I-SMTP-05` | ✘ |
| Máquina de estados explícita | ✔ `08` §5 | ✔ `EstadoSesion` | ✔ | ✘ |
| CRLF estricto, línea de 512 y 1000 octetos | ✔ | ✔ `LectorLineas` | ✔ `U-LIN`, `I-DAT-02`, `I-LIM-03` | ✘ |
| *Dot-stuffing* y terminación `CRLF.CRLF` | ✔ | ✔ `LectorDatos` | ✔ `U-DAT`, `I-DAT-01` | ✘ |
| Anti-*smuggling* (P-SMUG-01) | ✔ (en F7 según `05`; adelantado) | ✔ | ✔ `U-DAT-04`, `I-DAT-03` | ✘ |
| Tamaño máximo (SIZE y DATA) | ✔ | ✔ | ✔ `I-LIM-01`, `I-LIM-02` | ✘ |
| Límite de destinatarios (452) | ✔ | ✔ (solo cuenta buzones nuevos desde el 2026-11-24) | ✔ `I-LIM-04`, `I-RCP-05` | ✘ |
| Un solo destinatario por buzón (identidad canónica, H-F1-01) | ✔ | ✔ `PoliticaDestinatarios.buzonCanonico` | ✔ `U-POL-02`, `I-RCP-01` a `04` | ✘ |
| Rechazo de octetos de 8 bits sin 8BITMIME (H-F1-07) | ✔ | ✔ `LectorDatos` | ✔ `U-DAT-09`, `I-DAT-04` | ✘ |
| Presupuesto de memoria de mensajes ≤ 32 MiB (H-F1-06) | ✔ | ✔ `Configuracion` | ✔ `U-CFG-05` | ✘ |
| Tiempo de lectura y plazo de sesión (*slowloris*); ninguna lectura pasa del plazo (H-F1-05) | ✔ | ✔ | ✔ `I-TMP-01`, `I-TMP-02`, `I-TMP-03`, `U-LIN-08` | ✘ |
| Máximo de errores (421) | ✔ | ✔ | ✔ `I-SEQ-03` | ✘ |
| Antirrelay con lista explícita de `lab.invalid` | ✔ (por dominio en `08`) | ✔ por **buzón** | ✔ `I-REL-01` | ✘ |
| Registro sin contenido ni direcciones | ✔ | ✔ | ✔ `I-LOG-01` | ✘ |
| Huella SHA-256 del mensaje validado | ✔ | ✔ (solo en el log) | ✔ `U-DAT-01` | ✘ |
| **Aceptación durable y `250 queued as <id>`** | ✔ `08` §5 y §6 | ✘ en F1 (responde 451). **F2 (2026-11-25, `730c414`): IMPLEMENTADO** con `--directorio-cola` (`ColaDurable`, `13_IMPLEMENTACION_F2_COLA_DURABLE.md`) | ✔ `I-ACE-02` (nunca 250 en modo F1). **F2: PROBADO EN WINDOWS** (`F2-ACE-01`, `F2-FAL-01` a `09`, `F2-PRO-01`, `I-ACE-04`) | ✘ **PENDIENTE DE VALIDACIÓN UBUNTU** |
| Escritura en `tmp/<id>.eml` | ✔ `08` §4 | ✘ en F1. **F2 (2026-11-25, `730c414`): IMPLEMENTADO** por *streaming* (`BorradorDurable`, `13` §4) | **F2: PROBADO EN WINDOWS** (`F2-ACE-01`, `F2-ACE-02`, `F2-DAT-03`) | ✘ **PENDIENTE DE VALIDACIÓN UBUNTU** |
| STARTTLS, AUTH, SPF, DKIM, DMARC, MIME, cola, entrega, integración con IncideSec | ✔ (`07`, F2 a F9) | ✘ | — | ✘ |

## 2. Arquitectura real

Un proceso Java 21 (`incidesec-smtp-0.1.0-F1.jar`) **independiente** del backend: no comparte JAR, dependencias ni configuración. El backend sigue siendo un monolito modular y no se modificó.

```mermaid
flowchart LR
  CL["Cliente de pruebas<br>(ClientePrueba, smtplib)"] -- "TCP 127.0.0.1:2525" --> SV
  subgraph JVM["Proceso incidesec-smtp (Java 21)"]
    PR["arranque/Principal"] --> CF["arranque/Configuracion"]
    PR --> SV["red/ServidorSmtp<br>(aceptador + Semaphore)"]
    SV -- "hilo virtual por conexión" --> SE["sesion/SesionSmtp<br>(máquina de estados)"]
    SE --> LL["protocolo/LectorLineas<br>(CRLF estricto)"]
    SE --> CM["protocolo/Comando"]
    SE --> RU["protocolo/RutaSmtp"]
    SE --> PO["destinatarios/PoliticaDestinatarios"]
    SE --> LD["recepcion/LectorDatos<br>(dot-stuffing, límites)"]
    LD --> LL
    SE --> AC["recepcion/Aceptacion<br>(F1: NO_DURABLE)"]
  end
```

**Sentido de las dependencias**, sin ciclos:
- `arranque → red → sesion → {protocolo, destinatarios, recepcion}`;
- `recepcion → protocolo`;
- `arranque → protocolo` (validación de buzones).

**Paquetes no creados a propósito:**
- `cola/`, `politicas/`, `analisis/`, `integracion/` y `entrega/`: son de F2 en adelante;
- `validacion/`: la validación de rutas pertenece a `protocolo/RutaSmtp`;
- `Parser`, `MaquinaEstados` y `Respuesta` de `08` §3 como clases propias: el análisis cabe en `Comando` y `RutaSmtp`, y la máquina de estados está en `SesionSmtp` con el enum `EstadoSesion`. Separarlos crearía capas sin responsabilidad propia.

## 3. Inventario real (verificado con `javap -p` sobre `target/classes`; actualizado el 2026-11-24 tras `6a1b793`)

| Archivo (`smtp/src/main/java/com/incidesec/smtp/`) | Líneas | Tipos | Métodos y constructores explícitos | Documento |
|---|---:|---|---:|---|
| `arranque/Configuracion.java` | 122 | record | 4 | `ARCHIVOS/01_ARRANQUE.md` |
| `arranque/Principal.java` | 41 | clase | 2 | `ARCHIVOS/01_ARRANQUE.md` |
| `red/ServidorSmtp.java` | 152 | clase | 10 | `ARCHIVOS/02_RED.md` |
| `protocolo/LectorLineas.java` | 129 | clase, record `Linea` e interfaz `Espera` | 7 | `ARCHIVOS/03_PROTOCOLO.md` |
| `protocolo/Comando.java` | 30 | record | 1 | `ARCHIVOS/03_PROTOCOLO.md` |
| `protocolo/RutaSmtp.java` | 71 | record | 2 | `ARCHIVOS/03_PROTOCOLO.md` |
| `sesion/EstadoSesion.java` | 17 | enum | 0 | `ARCHIVOS/04_SESION.md` |
| `sesion/SesionSmtp.java` | 275 | clase e interfaz `Accion` | 13 | `ARCHIVOS/04_SESION.md` |
| `recepcion/LectorDatos.java` | 98 | clase, enum `Defecto` y record `Mensaje` | 4 | `ARCHIVOS/05_RECEPCION_Y_DESTINATARIOS.md` |
| `recepcion/Aceptacion.java` | 21 | interfaz y enum `Resultado` | 1 | `ARCHIVOS/05_RECEPCION_Y_DESTINATARIOS.md` |
| `recepcion/Sobre.java` | 17 | record | 1 | `ARCHIVOS/05_RECEPCION_Y_DESTINATARIOS.md` |
| `destinatarios/PoliticaDestinatarios.java` | 59 | clase y enum `Decision` | 5 | `ARCHIVOS/05_RECEPCION_Y_DESTINATARIOS.md` |
| **Total `main`** | **1032** | **19 tipos** | **50** | |
| `src/test/java/com/incidesec/smtp/` (5 archivos) | 983 | 5 clases, 3 interfaces y 1 clase anónima | 36 | `ARCHIVOS/06_PRUEBAS.md` |
| `pom.xml` | 54 | — | — | §4 |
| `README.md` | — | — | — | Instrucciones mínimas |

## 4. Dependencias y compilación

- **Dependencias de terceros: ninguna**, ni en ejecución ni en pruebas. Solo el JDK:
  - `java.net` (`ServerSocket` y `Socket`);
  - `java.util.concurrent` (`Semaphore` e hilos virtuales);
  - `java.util.logging`;
  - `java.security.MessageDigest`;
  - `java.util.regex`.
- **Complementos de Maven**, fijados a las versiones que ya gestiona Spring Boot 4.1.2 en el backend:
  - `clean` 3.5.0;
  - `resources` 3.5.0;
  - `compiler` 3.15.0, con `release 21` y `-Xlint:all`;
  - `surefire` 3.5.6: desde el 2026-11-24 ejecuta `PruebasSmtpTest` como prueba POJO, con su proveedor `surefire-junit3` 3.5.6 (`ARCHIVOS/06_PRUEBAS.md` §1);
  - `jar` 3.5.1, con `Main-Class`;
  - `install` 3.1.4.
- No hay *wrapper* de Maven en `smtp/`. En Windows se usó Maven 3.9.14. En Ubuntu está instalado Maven 3.8.7 (declarado por el estudiante el 2026-11-24, con OpenJDK 21.0.13.1).
- **Compatibilidad verificada el 2026-11-24** leyendo `requiredMavenVersion` en el `META-INF/maven/plugin.xml` de cada complemento fijado: los seis exigen Maven ≥ 3.6.3 y Java ≥ 1.8. Maven 3.8.7 cumple. Falta la prueba real en Ubuntu (UB-F1-01).
- **Corregido el 2026-11-24 (H-F1-03):** `mvn test`, `package` y `verify` ejecutan la suite completa y fallan si una prueba falla. Antes, `BUILD SUCCESS` no ejecutaba ninguna prueba. Surefire informa `Tests run: 1` (la suite), y el detalle de las 68 está en la salida. `-DskipTests` sigue saltándolas.

## 5. Limitaciones conocidas de F1

| Id | Limitación | Consecuencia | Fase |
|---|---|---|---|
| L-01 | No hay persistencia: todo DATA válido recibe `451 4.3.0` | Ningún mensaje queda aceptado. Un remitente real reintentaría hasta rendirse | F2 |
| L-02 | El mensaje se guarda en memoria durante la validación (hasta `maxOctetosMensaje` × `maxConexiones`, 8 MiB con los valores predeterminados; desde el 2026-11-24, el producto tiene un tope de 32 MiB, H-F1-06) | Aceptable con estos límites; no escala | F2 (*streaming* a disco) |
| L-03 | No hay límite por IP | Irrelevante en *loopback*; necesario antes de escuchar en la red | Antes de F9. **Resuelto en F3** (2026-11-25, `2081c45`): límite de conexiones simultáneas por IP; el límite de **tasa** sigue sin implementar (`14_IMPLEMENTACION_F3_ABUSO.md` §6) |
| L-04 | `RutaSmtp` no admite partes locales entre comillas, literales de IP ni `<postmaster>` sin dominio (RFC 5321 §4.5.1 lo exige) | `RCPT TO:<postmaster>` da 501. `postmaster@lab.invalid` sí se acepta | F3 |
| L-05 | No hay 8BITMIME, SMTPUTF8, PIPELINING anunciado, CHUNKING ni DSN | Los clientes usan 7 bits y sin parámetros. Desde el 2026-11-24, un octeto ≥ 0x80 en DATA da `550 5.6.0` (H-F1-07). Los comandos encadenados funcionan igualmente (`I-SEQ-04`) | Por decidir |
| L-06 | No hay STARTTLS ni AUTH (502) | Todo viaja en claro, aceptable solo en *loopback* | F7 |
| L-07 | Sin política para datos enviados antes del banner | No se detecta al «cliente impaciente» | Por decidir (`08` §5) |
| L-08 | Los errores se cuentan en total, no seguidos | Un cliente legítimo con muchos rechazos (550) puede llegar a 421 | Revisar en F3 |
| L-09 | Las mayúsculas no se distinguen en la parte local | Es una simplificación respecto a RFC 5321 §2.4 | Mantener o revisar en F3 |
| L-10 | Cualquier usuario local del equipo puede conectarse a 127.0.0.1:2525 | No hay autenticación entre procesos | Aceptado para el laboratorio |
| L-11 | Si `accept()` falla en bucle con el socket abierto (sin descriptores), el aceptador reintenta sin pausa | Consumo de CPU en una situación anómala | Revisar en F2 |

**F1 no es un servidor listo para producción** ni para recibir correo de Internet.

### 5.1 Hallazgos de la auditoría del 2026-11-24 (redactados antes de corregir; estado actual en §5.2)

| Id | Severidad | Hallazgo | Evidencia | Corrección propuesta | Antes de |
|---|---|---|---|---|---|
| H-F1-01 | Baja (sube a media en F2) | `SesionSmtp.rcpt` deduplica destinatarios comparando el texto exacto, pero `PoliticaDestinatarios` no distingue mayúsculas. `RCPT TO:<buzon@lab.invalid>` y `RCPT TO:<BUZON@lab.invalid>` reciben 250 y el `Sobre` lleva **dos** destinatarios para el mismo buzón | Sondeo `smtplib` del 2026-11-24: ambos 250 2.1.5 | Deduplicar por la forma normalizada (`toLowerCase(Locale.ROOT)`), la misma que usa la política, y añadir una prueba | F2 (con cola, sería una entrega duplicada) |
| H-F1-02 | Diseño (decisión) | `Configuracion` solo admite destinatarios de dominios reservados (`.invalid`, `.test`, `.example`, `.localhost`) y la escucha es fija en 127.0.0.1. Es un control deliberado de F1, pero impide usar `@mayecy.com` incluso en el laboratorio | `Configuracion.java` líneas 26 y 43-45 | Decidir en F3 o F9 un modo explícito (por ejemplo, un perfil público validado) | Cualquier uso de `mayecy.com` |
| H-F1-03 | Baja (proceso) | `BUILD SUCCESS` sin pruebas (§4) | `mvn -B -ntp test` del 2026-11-24: ninguna línea `Tests run` | Documentar siempre el ejecutor; enlazarlo a Maven requeriría un complemento nuevo (pendiente de aprobación) | Cada validación |
| H-F1-04 | Operativa | En Windows seguía vivo desde el 2026-11-20 un proceso F1 (`java -jar target\incidesec-smtp-0.1.0-F1.jar --puerto=2525`, PID 41652) que bloquea el JAR: `mvn clean` falla con «El proceso no tiene acceso al archivo» | `Get-NetTCPConnection -LocalPort 2525` y `Win32_Process` del 2026-11-24 | El estudiante lo detiene (`Stop-Process -Id 41652`) | Próxima compilación en Windows |
| H-F1-05 | Baja | El plazo de sesión se comprueba antes de cada lectura: la duración real puede llegar a `duracion-max-sesion-ms + timeout-lectura-ms` | `LectorLineas.llenar` | Documentado; ajustar el temporizador del socket al tiempo restante en F3 | F3 |
| H-F1-06 | Baja | Con los máximos de configuración (64 conexiones × 10 MiB) el contenido en memoria puede llegar a 640 MiB, por encima del *heap* predeterminado en equipos pequeños | Rangos de `Configuracion` | Se resuelve con el *streaming* a disco de F2 (L-02) | F2 |
| H-F1-07 | Información | Se aceptan octetos de 8 bits en DATA aunque no se anuncia 8BITMIME | `LectorDatos` no filtra | Decidir en F4 si se rechazan o se registran (L-05) | F4 |

### 5.2 Estado de los hallazgos tras `6a1b793` (2026-11-24)

| Id | Estado | Qué se hizo | Prueba |
|---|---|---|---|
| H-F1-01 | **CORREGIDO** | Deduplicación por identidad canónica (`PoliticaDestinatarios.buzonCanonico`); un repetido no consume cupo; `Configuracion` rechaza equivalentes | `U-POL-02`, `U-CFG-04`, `I-RCP-01` a `05` |
| H-F1-02 | **SE MANTIENE** (decisión del estudiante, 2026-11-24) | En F1 siguen 127.0.0.1, el puerto 2525, los dominios reservados y la lista explícita. `mayecy.com` se decidirá en las fases de políticas, buzones y exposición pública | `U-CFG-03`, `I-CON-02` |
| H-F1-03 | **CORREGIDO** | `PruebasSmtpTest` (POJO) ejecutado por Surefire; sin dependencias nuevas en el `pom` | `mvn verify` 68/68; fallo intencional con código 1 |
| H-F1-04 | **RESUELTO** | Se comprobaron el PID, el ejecutable, la línea de órdenes, la fecha de creación (2026-11-20 20:49:41) y el puerto. Después se detuvo con `Stop-Process`: puerto libre y JAR desbloqueado | Salidas en el informe de la tarea |
| H-F1-05 | **CORREGIDO** | `LectorLineas.Espera` fija `min(restante, timeoutLectura)` antes de cada lectura | `U-LIN-08`, `I-TMP-03` |
| H-F1-06 | **ACOTADO** | Tope `maxConexiones × maxOctetosMensaje ≤ 32 MiB`, con un pico teórico de unos 96 MiB. El *streaming* a disco sigue en F2 | `U-CFG-05` |
| H-F1-07 | **CORREGIDO** | Un octeto ≥ 0x80 da `550 5.6.0`; 8BITMIME no se anuncia; el NUL queda pendiente para F4 | `U-DAT-09`, `I-DAT-04` |

**Comprobado sin hallazgos:** CRLF estricto y anti-*smuggling*; *dot-stuffing*; 512/1000 octetos; tamaño en SIZE y en DATA; límite de destinatarios; tiempos; máximo de errores; antirrelay por buzón; sin 250 tras DATA (`I-ACE-02` y sondeo en vivo); cierre de sockets con `try-with-resources` y liberación del semáforo en `finally`; parada con `shutdown hook`; registro sin contenido ni direcciones.

## 6. Compatibilidad con el código actual de IncideSec

- Hasta F5, F1 **no** usa ninguno de los contratos de `09_COMPATIBILIDAD_CONTRATOS_INCIDESEC.md` §1:
  - `POST /api/ingesta/correo`;
  - las políticas;
  - las órdenes;
  - el contenido.
- No hay HTTP, PostgreSQL ni credenciales del colector.
- Nada del backend cambió. `git status` del 2026-11-20 solo añade `smtp/` y `docs_maestra/` (ver el informe de la tarea).
- La huella SHA-256 del mensaje completo que calcula `LectorDatos` **no** tiene un campo equivalente en el contrato de ingesta. La ingesta usa SHA-256 en los adjuntos (`adjuntos[].sha256`) y dentro de la identidad del evento (`sha256(dest)`, `09` §1.1). Su uso en F5 queda **POR DECIDIR**.

## 7. Validación en Ubuntu (procedimiento; ejecutado por el estudiante el 2026-11-24, resultado DECLARADO en §7.11)

> Actualizado el 2026-11-24. Las pruebas de Windows **no** equivalen a pruebas en Ubuntu. Hasta tener la salida literal de cada paso, la columna «Validado en Ubuntu» de §1 sigue en ✘.
>
> Estados que se usan: **IMPLEMENTADO** (el código existe), **PROBADO EN WINDOWS** (56/56 el 2026-11-20; 68/68 el 2026-11-24 tras `6a1b793`), **PROBADO EN UBUNTU** (salida literal entregada), **VALIDADO CON EVIDENCIA** (salida archivada en `docs/pruebas/<fecha>/` y citada), **PENDIENTE**.

### 7.1 Obtener el código

**Camino recomendado: clon del repositorio privado**, después de publicar `main` (`../../INFRAESTRUCTURA_GIT/03_REPOSITORIO_PRIVADO_Y_SINCRONIZACION.md` §3 y §4).

```bash
git config --global core.autocrlf input
git clone https://github.com/brianzapana1/incidesec.git ~/proyectos/incidesec   # pide autenticación: ver INFRAESTRUCTURA_GIT/03 §4
cd ~/proyectos/incidesec
git log -1 --format='%H %s'     # anotar: debe ser el commit publicado desde Windows
git status --short              # debe estar vacío
```

- `git log -1 --format='%H %s'`: muestra el último commit (`-1`) con su hash completo (`%H`) y su asunto (`%s`). Ese hash identifica exactamente qué código se prueba.
- Si `main` aún no se publicó, la alternativa es el ZIP sin `target/` por memoria USB o `scp` (ver la versión anterior de este apartado en el historial de Git, commit `b38fa67`).

### 7.2 Herramientas

```bash
java -version; javac -version; mvn -version
```
Esperado: OpenJDK 21.0.13.1 y Maven 3.8.7, con «Java version: 21» en la salida de `mvn -version`. Si Maven muestra otra versión de Java, ajustar `JAVA_HOME` antes de seguir.

### 7.3 Carpeta de evidencias (fuera del repositorio)

```bash
EVID=~/evidencias/smtp-f1/$(date +%F_%H%M)
mkdir -p "$EVID"
git -C ~/proyectos/incidesec log -1 --format='%H %s' > "$EVID/commit.txt"
{ java -version; mvn -version; uname -a; } > "$EVID/entorno.txt" 2>&1
```
- `$(date +%F_%H%M)`: fecha y hora (`2026-11-25_1930`), para no sobrescribir corridas anteriores.
- `2>&1`: `java -version` escribe en la salida de errores; así queda en el archivo.

### 7.4 Compilación y pruebas (UB-F1-01)

```bash
cd ~/proyectos/incidesec/smtp
mvn -B -ntp clean verify 2>&1 | tee "$EVID/mvn.txt"
echo "codigo_mvn=${PIPESTATUS[0]}" | tee -a "$EVID/mvn.txt"
java -cp target/classes:target/test-classes com.incidesec.smtp.PruebasSmtp 2>&1 | tee "$EVID/pruebas.txt"
echo "codigo=${PIPESTATUS[0]}" | tee -a "$EVID/pruebas.txt"
sha256sum target/incidesec-smtp-0.1.0-F1.jar | tee "$EVID/jar.sha256"
```
- `-B` modo sin interacción; `-ntp` oculta el progreso de descargas. La primera vez Maven descarga los complementos: requiere Internet.
- Desde `6a1b793`, `verify` ejecuta la suite (H-F1-03). En `mvn.txt` deben aparecer `Using auto detected provider org.apache.maven.surefire.junit.JUnit3Provider`, `Pruebas ejecutadas: 68, correctas: 68, fallos: 0`, `Tests run: 1, Failures: 0`, `BUILD SUCCESS` y `codigo_mvn=0`. La primera vez Maven descarga además `surefire-junit3-3.5.6.jar`.
- El ejecutor directo repite la misma suite fuera de Maven: es la segunda evidencia (`codigo=0`).
- En Linux el separador del *classpath* es `:` (en Windows, `;`).
- `${PIPESTATUS[0]}`: código de salida de `java`, no de `tee`.
- `I-CON-02` intenta conectar por la IP de la Wi-Fi y espera un rechazo inmediato.

### 7.5 Arranque y escucha (UB-F1-02)

Terminal 1:
```bash
cd ~/proyectos/incidesec/smtp
java -jar target/incidesec-smtp-0.1.0-F1.jar --puerto=2525 2>&1 | tee "$EVID/servidor.log"
```
Los registros de `java.util.logging` salen por la salida de errores; `2>&1` los lleva al archivo.

Terminal 2:
```bash
ss -ltnp 'sport = :2525' | tee "$EVID/ss-arranque.txt"
```
- `ss`: lista sockets; `-l` en escucha, `-t` TCP, `-n` sin resolver nombres, `-p` proceso (se ve sin `sudo` porque el proceso es del mismo usuario).
- Esperado: `127.0.0.1:2525` y `java`. **Nunca** `0.0.0.0:2525` ni `*:2525`.

### 7.6 Conversación con `smtplib` (UB-F1-03)

Guardar como `$EVID/conversacion.py` (no dentro del repositorio):
```python
import smtplib
s = smtplib.SMTP("127.0.0.1", 2525, local_hostname="cliente.test", timeout=10)
s.set_debuglevel(1)                                   # imprime cada línea enviada y recibida
print("EHLO", s.ehlo())
print("MAIL", s.mail("remitente@origen.test"))
print("RCPT externo", s.rcpt("alguien@ejemplo.com"))  # esperado 550 5.7.1 (relay)
print("RCPT desconocido", s.rcpt("nadie@lab.invalid"))# esperado 550 5.1.1
print("RCPT valido", s.rcpt("buzon@lab.invalid"))     # esperado 250 2.1.5
print("DATA", s.data(b"Subject: F1\r\n\r\nHola\r\n.linea con punto\r\n"))  # esperado 451 4.3.0
print("QUIT", s.quit())
```
```bash
python3 -I "$EVID/conversacion.py" 2>&1 | tee "$EVID/conversacion.txt"
```
`-I` aísla al intérprete: no carga módulos de la carpeta actual.

### 7.7 *Smuggling* por socket directo (UB-F1-04)

Los scripts de §7.6 y §7.7 se ejecutaron tal cual en Windows el 2026-11-24 contra el F1 de `127.0.0.1:2525` y dieron las respuestas esperadas. Eso prueba los scripts, **no** Ubuntu.

`smtplib` normaliza los finales de línea, así que no sirve para enviar un LF suelto. Guardar como `$EVID/smuggling.py`:
```python
import socket
s = socket.create_connection(("127.0.0.1", 2525), timeout=10)
f = s.makefile("rb")
def orden(linea):
    if linea is not None:
        s.sendall(linea)
    r = f.readline().decode().rstrip()
    while r[3:4] == "-":
        r = f.readline().decode().rstrip()
    print(repr(linea), "->", r)
orden(None)
orden(b"EHLO cliente.test\r\n")
orden(b"MAIL FROM:<remitente@origen.test>\r\n")
orden(b"RCPT TO:<buzon@lab.invalid>\r\n")
orden(b"DATA\r\n")
orden(b"Subject: x\r\n\r\nparte1\n.\nMAIL FROM:<oculto@origen.test>\r\n.\r\n")  # esperado 550 5.6.0
orden(b"QUIT\r\n")
s.close()
```
```bash
python3 -I "$EVID/smuggling.py" 2>&1 | tee "$EVID/smuggling.txt"
```
Esperado: tras el contenido, **una sola** respuesta `550 5.6.0 Bare CR or LF not allowed in message`. El `MAIL FROM` escondido no se ejecuta.

### 7.8 Parada y puerto liberado (UB-F1-05)

- En la terminal 1, `Ctrl+C`. Envía SIGINT, que activa el *shutdown hook*. El registro debe terminar con `servidor detenido`.
- No usar `kill -9`: no ejecuta el *shutdown hook*.
```bash
ss -ltn 'sport = :2525' | tee "$EVID/ss-parada.txt"    # esperado: solo la cabecera, sin sockets
```

### 7.9 Prueba desde Windows por túnel SSH (UB-F1-06, opcional)

El servidor sigue escuchando **solo** en 127.0.0.1 de Ubuntu. El túnel lleva el tráfico dentro de SSH. No se abre el 2525 a la LAN.

En PowerShell de Windows:
```powershell
ssh -N -L 2526:127.0.0.1:2525 brianzapana@192.168.18.6
```
- `-L 2526:127.0.0.1:2525`: el puerto 2526 de **Windows** se reenvía al `127.0.0.1:2525` **visto desde Ubuntu**.
- Se usa 2526 porque en Windows el 2525 puede estar ocupado (H-F1-04).
- `-N`: no abre una terminal remota; solo mantiene el túnel.

En otra ventana de Windows, el mismo `conversacion.py` cambiando el puerto a 2526. En Ubuntu, `ss -ltnp 'sport = :2525'` debe seguir mostrando solo `127.0.0.1`.

Esta prueba **no** valida la autenticación por clave ni el endurecimiento de SSH: eso se verifica aparte (`../15_INFRAESTRUCTURA/LINUX_LAPTOP/`).

### 7.10 Registro

1. Copiar la carpeta `$EVID` a `docs/pruebas/<fecha>/smtp-f1-ubuntu/` en un commit de documentación. No contiene mensajes `.eml` ni secretos; revisarla antes.
2. Registrar cada prueba en `../15_INFRAESTRUCTURA/LINUX_LAPTOP/04_PRUEBAS_Y_EVIDENCIAS.md` como OP-004, con el commit.
3. Marcar ✔ en la columna «Validado en Ubuntu» de §1 solo para las filas cubiertas por una salida archivada.

### 7.11 Resultado en Ubuntu (2026-11-24, DECLARADO por el estudiante)

> Las evidencias están en `~/incidesec-lab/evidencias/f1/` de la laptop. Claude **no** las inspeccionó ni están archivadas en el repositorio (§7.10 pendiente). Detalle por prueba: `../15_INFRAESTRUCTURA/LINUX_LAPTOP/04_PRUEBAS_Y_EVIDENCIAS.md`.

- **Pruebas funcionales de F1 en Ubuntu: SUPERADAS (declarado).**
  - UB-F1-01: 68/68 en dos ejecuciones (`24fb61d` y `e5121dd`).
  - UB-F1-02: JAR independiente, escucha exclusiva en *loopback* TCP 2525.
  - UB-F1-03: transacción completa, 6/6 escenarios, salida 0 (451 4.3.0, 550 5.1.1, 550 5.7.1, 250 2.1.5, 550 5.6.0, RSET y NOOP 250, QUIT 221).
  - UB-F1-04: una sola respuesta 550 5.6.0 tras DATA y QUIT 221; registro `DATA octetos=55 defecto=FIN_DE_LINEA_INVALIDO sha256=null respuesta=550`.
  - UB-F1-05: puerto liberado según `ss`, confirmado en dos ejecuciones anteriores; en la última falta el registro explícito del *hook*.
  - UB-F1-06 (opcional): no ejecutada.
- **Trazabilidad del JAR:** SHA-256 `204473cb6770ccc0d44e0248211dca4b6f7726504c902d9169ba330c23f6cd7b`. El JAR se generó sobre `e5121dd`; el hash se calculó con `HEAD` en `198693f`. Son commits distintos, pero `git diff e5121dd 198693f -- smtp/` y `git diff e5121dd HEAD -- smtp/` están vacíos (comprobado en Windows el 2026-11-24): las fuentes del servidor son las mismas. El hash no se recalculó en Windows.
  - **Confirmado por el estudiante en Ubuntu (2026-11-25):** `git diff --exit-code 24fb61d e5121dd -- smtp/` = 0; `git diff --exit-code e5121dd b5fb6c7 -- smtp/` = 0; `git status --short -- smtp/` vacío; el SHA-256 del JAR `incidesec-smtp-0.1.0-F1.jar`, recalculado, es idéntico. El contenido versionado de `smtp/` es equivalente entre esas revisiones.
- **Observaciones de cierre pendientes:**
  1. El registro capturado con `tee` en UB-F1-05 no muestra `servidor detenido`. **No** se declara verificado el mensaje de apagado hasta tener evidencia. Revisión completa del apagado, confirmado frente a hipótesis: `12_APAGADO_Y_REGISTRO_F1.md`.
  2. Archivar las evidencias según §7.10 y, solo entonces, marcar ✔ en la columna «Validado en Ubuntu» de §1.
  3. UB-F1-06, opcional.

**Análisis del *shutdown hook* (lectura del código, sin cambios):**

- `Principal.main` registra `Runtime.getRuntime().addShutdownHook(new Thread(servidor::close, "smtp-parada"))` solo después de `servidor.iniciar()`.
- `ServidorSmtp.close()` cierra la escucha y los sockets activos, espera hasta 5 s a los hilos y escribe `LOG.info("servidor detenido")` como **última** acción.
- El registro usa `java.util.logging` sin configuración propia: el `ConsoleHandler` por defecto escribe en **`System.err`**.

Causas posibles de que falte la línea, de más a menos probable:

1. **`tee` muere a la vez que Java.** `Ctrl+C` envía SIGINT a **todo** el grupo de procesos en primer plano de la terminal, no solo a Java. `tee` sin `-i` termina de inmediato. El *hook* de Java se ejecuta después de recibir la señal, así que su última línea llega a una tubería sin lector. Java ignora SIGPIPE y `PrintStream` descarta el `IOException` en silencio: la línea se pierde sin error visible. Es compatible con lo observado y no indica un fallo del servidor.
2. **Carrera con el *hook* propio de `java.util.logging`.** `LogManager` registra su propio *shutdown hook*, que llama a `reset()` y quita los manejadores del registrador raíz. La JVM ejecuta los *hooks* en paralelo y sin orden garantizado. Si `reset()` gana, `servidor detenido` no se escribe en ningún sitio, aunque `close()` termine bien. Esta carrera existe con o sin `tee`.
3. **`2>&1` ausente.** Si la orden fue `java -jar … | tee`, la tubería solo lleva `stdout` y todo el registro va a la terminal, no al archivo. Como el archivo sí contiene la línea DATA de UB-F1-04, es poco probable si se usó el mismo archivo. Hay que confirmarlo con la orden exacta.

`ss` sin el 2525 confirma que el proceso soltó el puerto, pero no que `close()` terminara: el sistema operativo libera el socket al morir el proceso.

Comprobación que puede hacer el estudiante (no ejecutada por Claude):
- Redirigir el registro a un archivo **sin** `tee`, con `java -jar … > "$EVID/parada.log" 2>&1 &`, parar con `kill -INT <PID>` y leer el archivo.
- Si `servidor detenido` aparece, la causa era 1.
- Si sigue faltando con varias repeticiones, la causa es 2 y se registraría como limitación de F1. Una corrección posible, **no** autorizada ni aplicada, es escribir esa línea directamente en `System.err` dentro de `close()`.

## 8. Qué falta para F2 (persistencia, cola y aceptación durable)

1. **Aprobar DP-SMTP-03** (cola en archivos según `07` §3, o la alternativa) y la ubicación del directorio de la cola.
2. **Implementar `Aceptacion` durable:**
   - escribir el contenido por *streaming* en `tmp/<id>`, con `<id>` generado por el servidor;
   - `fsync` del archivo y del directorio;
   - mover de forma atómica a la cola;
   - devolver `DURABLE` **solo** después.
   - Con eso cambian el 451 por `250 2.0.0 OK queued as <id>`, L-01 y L-02.
3. **Metadatos del sobre** junto al mensaje, en un formato por decidir; y la cabecera `Received:` (RFC 5321 §4.4).
4. **Recuperación al arrancar:** limpiar `tmp/` y retomar los mensajes de la cola.
5. **Pruebas de F2:**
   - simular un fallo entre la escritura y el `fsync` (el resultado debe ser 451);
   - reinicio con mensajes en la cola;
   - disco lleno;
   - límite de mensajes en la cola.
6. **Decidir JUnit** (DP-SMTP-08) antes de que crezca el número de pruebas.
7. **Validar F1 en Ubuntu (§7)** antes de empezar F2, para que F2 parta de una base comprobada en el entorno B.
