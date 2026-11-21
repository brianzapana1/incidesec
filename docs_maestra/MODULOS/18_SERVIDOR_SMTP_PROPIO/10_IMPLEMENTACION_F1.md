# 18 — Implementación F1: receptor SMTP local de laboratorio

> **ESTADO (2026-11-20): IMPLEMENTADO y PROBADO EN WINDOWS. NO VALIDADO EN UBUNTU. NO es un servidor de correo: no acepta mensajes** (todo DATA válido recibe `451`).
>
> - Código en `smtp/`, sin confirmar en Git.
> - Autorización del estudiante, 2026-11-20:
>   - Java 21, proceso separado y sin dependencias de terceros;
>   - escucha solo en 127.0.0.1;
>   - sin Postfix, Rspamd, Dovecot, PostgreSQL, backend, frontend, Azure, Cloudflare ni DNS.
> - Las demás DP-SMTP siguen **pendientes**.
> - **No** están aprobados la cola, la entrega, TLS, SPF, DKIM ni DMARC.

## 1. Estado por pieza (PROPUESTO / IMPLEMENTADO / PROBADO / VALIDADO EN UBUNTU)

| Pieza | Propuesto | Implementado | Probado (Windows) | Validado en Ubuntu |
|---|---|---|---|---|
| Escucha en 127.0.0.1:2525 configurable, sin root | ✔ `08` §4 | ✔ `ServidorSmtp` | ✔ `I-CON-02` y `Get-NetTCPConnection` | ✘ |
| Límite global de conexiones (421) | ✔ | ✔ | ✔ `I-LIM-05` | ✘ |
| Límite por IP | ✔ `08` §4 | ✘ (L-03) | — | ✘ |
| Banner, HELO, EHLO, MAIL, RCPT, DATA, RSET, NOOP, QUIT | ✔ | ✔ `SesionSmtp` | ✔ `I-SMTP`, `I-SEQ` | ✘ |
| VRFY 252; 502 para los no implementados; 500 para los desconocidos | ✔ | ✔ | ✔ `I-SMTP-05` | ✘ |
| Máquina de estados explícita | ✔ `08` §5 | ✔ `EstadoSesion` | ✔ | ✘ |
| CRLF estricto, línea de 512 y 1000 octetos | ✔ | ✔ `LectorLineas` | ✔ `U-LIN`, `I-DAT-02`, `I-LIM-03` | ✘ |
| *Dot-stuffing* y terminación `CRLF.CRLF` | ✔ | ✔ `LectorDatos` | ✔ `U-DAT`, `I-DAT-01` | ✘ |
| Anti-*smuggling* (P-SMUG-01) | ✔ (en F7 según `05`; adelantado) | ✔ | ✔ `U-DAT-04`, `I-DAT-03` | ✘ |
| Tamaño máximo (SIZE y DATA) | ✔ | ✔ | ✔ `I-LIM-01`, `I-LIM-02` | ✘ |
| Límite de destinatarios (452) | ✔ | ✔ | ✔ `I-LIM-04` | ✘ |
| Tiempo de lectura y plazo de sesión (*slowloris*) | ✔ | ✔ | ✔ `I-TMP-01`, `I-TMP-02` | ✘ |
| Máximo de errores (421) | ✔ | ✔ | ✔ `I-SEQ-03` | ✘ |
| Antirrelay con lista explícita de `lab.invalid` | ✔ (por dominio en `08`) | ✔ por **buzón** | ✔ `I-REL-01` | ✘ |
| Registro sin contenido ni direcciones | ✔ | ✔ | ✔ `I-LOG-01` | ✘ |
| Huella SHA-256 del mensaje validado | ✔ | ✔ (solo en el log) | ✔ `U-DAT-01` | ✘ |
| **Aceptación durable y `250 queued as <id>`** | ✔ `08` §5 y §6 | ✘ **(F2)**: responde 451 | ✔ `I-ACE-02` (nunca 250) | ✘ |
| Escritura en `tmp/<id>.eml` | ✔ `08` §4 | ✘ (F2) | — | ✘ |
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

## 3. Inventario real (verificado con `javap -p` sobre `target/classes`)

| Archivo (`smtp/src/main/java/com/incidesec/smtp/`) | Líneas | Tipos | Métodos y constructores explícitos | Documento |
|---|---:|---|---:|---|
| `arranque/Configuracion.java` | 107 | record | 4 | `ARCHIVOS/01_ARRANQUE.md` |
| `arranque/Principal.java` | 41 | clase | 2 | `ARCHIVOS/01_ARRANQUE.md` |
| `red/ServidorSmtp.java` | 152 | clase | 10 | `ARCHIVOS/02_RED.md` |
| `protocolo/LectorLineas.java` | 109 | clase y record `Linea` | 5 | `ARCHIVOS/03_PROTOCOLO.md` |
| `protocolo/Comando.java` | 30 | record | 1 | `ARCHIVOS/03_PROTOCOLO.md` |
| `protocolo/RutaSmtp.java` | 71 | record | 2 | `ARCHIVOS/03_PROTOCOLO.md` |
| `sesion/EstadoSesion.java` | 17 | enum | 0 | `ARCHIVOS/04_SESION.md` |
| `sesion/SesionSmtp.java` | 271 | clase e interfaz `Accion` | 13 | `ARCHIVOS/04_SESION.md` |
| `recepcion/LectorDatos.java` | 83 | clase, enum `Defecto` y record `Mensaje` | 3 | `ARCHIVOS/05_RECEPCION_Y_DESTINATARIOS.md` |
| `recepcion/Aceptacion.java` | 21 | interfaz y enum `Resultado` | 1 | `ARCHIVOS/05_RECEPCION_Y_DESTINATARIOS.md` |
| `recepcion/Sobre.java` | 17 | record | 1 | `ARCHIVOS/05_RECEPCION_Y_DESTINATARIOS.md` |
| `destinatarios/PoliticaDestinatarios.java` | 41 | clase y enum `Decision` | 3 | `ARCHIVOS/05_RECEPCION_Y_DESTINATARIOS.md` |
| **Total `main`** | **960** | **18 tipos** | **45** | |
| `src/test/java/com/incidesec/smtp/` (4 archivos) | 843 | 4 clases, 3 interfaces y 1 clase anónima | 33 | `ARCHIVOS/06_PRUEBAS.md` |
| `pom.xml` | 48 | — | — | §4 |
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
  - `surefire` 3.5.6, sin pruebas que ejecutar;
  - `jar` 3.5.1, con `Main-Class`;
  - `install` 3.1.4.
- No hay *wrapper* de Maven en `smtp/`. En Windows se usó Maven 3.9.14. En Ubuntu, el candidato de `apt` era 3.8.7 (OP-002), y la versión instalada está **pendiente** de su `mvn -version`. Los complementos fijados exigen Maven ≥ 3.6.3: **POR VERIFICAR** con la versión real.

## 5. Limitaciones conocidas de F1

| Id | Limitación | Consecuencia | Fase |
|---|---|---|---|
| L-01 | No hay persistencia: todo DATA válido recibe `451 4.3.0` | Ningún mensaje queda aceptado. Un remitente real reintentaría hasta rendirse | F2 |
| L-02 | El mensaje se guarda en memoria durante la validación (hasta `maxOctetosMensaje` × `maxConexiones`, 8 MiB con los valores predeterminados) | Aceptable con estos límites; no escala | F2 (*streaming* a disco) |
| L-03 | No hay límite por IP | Irrelevante en *loopback*; necesario antes de escuchar en la red | Antes de F9 |
| L-04 | `RutaSmtp` no admite partes locales entre comillas, literales de IP ni `<postmaster>` sin dominio (RFC 5321 §4.5.1 lo exige) | `RCPT TO:<postmaster>` da 501. `postmaster@lab.invalid` sí se acepta | F3 |
| L-05 | No hay 8BITMIME, SMTPUTF8, PIPELINING anunciado, CHUNKING ni DSN | Los clientes usan 7 bits y sin parámetros. Los comandos encadenados funcionan igualmente (`I-SEQ-04`) | Por decidir |
| L-06 | No hay STARTTLS ni AUTH (502) | Todo viaja en claro, aceptable solo en *loopback* | F7 |
| L-07 | Sin política para datos enviados antes del banner | No se detecta al «cliente impaciente» | Por decidir (`08` §5) |
| L-08 | Los errores se cuentan en total, no seguidos | Un cliente legítimo con muchos rechazos (550) puede llegar a 421 | Revisar en F3 |
| L-09 | Las mayúsculas no se distinguen en la parte local | Es una simplificación respecto a RFC 5321 §2.4 | Mantener o revisar en F3 |
| L-10 | Cualquier usuario local del equipo puede conectarse a 127.0.0.1:2525 | No hay autenticación entre procesos | Aceptado para el laboratorio |
| L-11 | Si `accept()` falla en bucle con el socket abierto (sin descriptores), el aceptador reintenta sin pausa | Consumo de CPU en una situación anómala | Revisar en F2 |

**F1 no es un servidor listo para producción** ni para recibir correo de Internet.

## 6. Compatibilidad con el código actual de IncideSec

- Hasta F5, F1 **no** usa ninguno de los contratos de `09_COMPATIBILIDAD_CONTRATOS_INCIDESEC.md` §1:
  - `POST /api/ingesta/correo`;
  - las políticas;
  - las órdenes;
  - el contenido.
- No hay HTTP, PostgreSQL ni credenciales del colector.
- Nada del backend cambió. `git status` del 2026-11-20 solo añade `smtp/` y `docs_maestra/` (ver el informe de la tarea).
- La huella SHA-256 del mensaje completo que calcula `LectorDatos` **no** tiene un campo equivalente en el contrato de ingesta. La ingesta usa SHA-256 en los adjuntos (`adjuntos[].sha256`) y dentro de la identidad del evento (`sha256(dest)`, `09` §1.1). Su uso en F5 queda **POR DECIDIR**.

## 7. Ejecución en Ubuntu (procedimiento; NO ejecutado)

Los archivos del repositorio de Windows **no** aparecen solos en la laptop. Hay tres opciones, y en todas se copia **solo** `smtp/`.

**Opción A (recomendada), memoria USB o carpeta compartida:**
1. En Windows, crear un archivo con `smtp/` sin `target/`. Desde la raíz del repositorio, en PowerShell:
   ```powershell
   git status --short smtp        # confirmar qué se copia
   tar -a -c -f "$env:USERPROFILE\Desktop\incidesec-smtp-f1.zip" --exclude=smtp/target smtp
   ```
   El `tar` de Windows 10 y 11 crea un ZIP con `-a` y una extensión `.zip`.
2. Copiar el ZIP a la laptop.
3. En Ubuntu:
   ```bash
   mkdir -p ~/incidesec && cd ~/incidesec
   unzip ~/Descargas/incidesec-smtp-f1.zip      # o la ruta donde quedó
   cd smtp
   ```

**Opción B, `scp` por la LAN**, solo si SSH ya está activo en la laptop: **no** se instala nada para esto. Desde Windows: `scp -r smtp usuario@192.168.18.6:~/incidesec/` (sin `target`: borrarlo antes o usar la opción A).

**Opción C, `git`:** solo después de que el estudiante autorice un commit y su envío. Hoy **no** está autorizado.

**Compilación y pruebas en Ubuntu.** En Linux el separador de *classpath* es `:`, no `;`:
```bash
java -version && javac -version && mvn -version     # registrar la salida literal (OP-004)
mvn -B -ntp clean package                           # descarga los complementos la primera vez: requiere Internet
java -cp target/classes:target/test-classes com.incidesec.smtp.PruebasSmtp ; echo "codigo=$?"
```
Esperado: `Pruebas ejecutadas: 56, correctas: 56, fallos: 0` y `codigo=0`.

`I-CON-02` en Linux debería obtener un rechazo inmediato al conectar por la IP Wi-Fi (192.168.18.6).

**Ejecución del receptor y evidencia** (tres terminales):
```bash
# terminal 1
java -jar target/incidesec-smtp-0.1.0-F1.jar --puerto=2525
# terminal 2
sudo ss -ltnp | grep 2525          # esperado: 127.0.0.1:2525 y el proceso java; NUNCA 0.0.0.0:2525
python3 - <<'EOF'
import smtplib
s = smtplib.SMTP("127.0.0.1", 2525, local_hostname="cliente.test"); s.set_debuglevel(1)
try:
    s.sendmail("remitente@origen.test", ["buzon@lab.invalid"], b"Subject: F1\r\n\r\nHola\r\n.linea con punto\r\n")
except smtplib.SMTPDataError as e:
    print("451 esperado:", e.smtp_code)
s.quit()
EOF
# terminal 1: Ctrl+C -> debe registrar "servidor detenido" (prueba del shutdown hook)
```

Guardar las salidas literales y registrarlas en `../15_INFRAESTRUCTURA/LINUX_LAPTOP/01_BITACORA_INSTALACION.md` como OP-004. Hasta entonces, la columna «Validado en Ubuntu» de §1 sigue en ✘.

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
