# 18 — Alternativas arquitectónicas

> **ESTADO: DISEÑO / PROPUESTA — NO IMPLEMENTADO.** Ninguna alternativa está elegida. **No se añade ninguna herramienta, dependencia, producto ni modelo de IA** sin justificación previa y aprobación del estudiante. Las bibliotecas citadas son **candidatas por evaluar**: hay que verificar su versión vigente, su licencia y su mantenimiento antes de cualquier aprobación.

Cada alternativa se evalúa con la misma rejilla:
- qué resuelve;
- ventajas y desventajas;
- complejidad y riesgos;
- costos;
- compatibilidad con IncideSec;
- requisitos de prueba;
- adecuación al alcance universitario.

## 1. Lenguaje (DP-SMTP-01)

| Criterio | Java 21 | Python 3 (≥ 3.12, como `ia/pyproject.toml`) |
|---|---|---|
| Qué resuelve | Todo el daemon | Todo el daemon |
| Ventajas | Mismo lenguaje, JDK, herramientas de prueba (JUnit) y empaquetado que el backend. TLS con JSSE. Hilos virtuales de Java 21 para muchas conexiones. El backend ya declara `spring-boot-starter-mail` (`backend/pom.xml:54`), lo que da `jakarta.mail` para analizar MIME y para enviar. | Prototipo rápido. Biblioteca estándar con `ssl`, `email` (MIME), `smtplib` (cliente) y `asyncio`. Ya existe un proceso Python (IA) y un adaptador Python en el entorno A. |
| Desventajas | Más código de partida. Consumo de memoria mayor que un proceso Python pequeño (sin medir). | Tipado dinámico: más pruebas para el mismo nivel de confianza. Rendimiento con muchas conexiones (sin medir; con `asyncio` suele ser suficiente para un laboratorio). |
| Complejidad | Media | Baja-media |
| Riesgos | Sobredimensionar con frameworks: **no** hace falta Spring en el daemon | Dependencias de terceros para SPF y DKIM |
| Costos | 0 (OpenJDK ya en uso) | 0 (Python ya en uso) |
| Compatibilidad con IncideSec | Alta: posibilidad de compartir DTO del contrato (sin compartir el JAR) | Alta por HTTP; reutiliza las ideas del adaptador (cola en disco, saneado) |
| Pruebas necesarias | JUnit con sockets reales en loopback | `unittest` con sockets reales en loopback |
| Adecuación a la tesis | Alta: coherencia con el backend defendido | Alta: claridad didáctica |

**Otras tecnologías** (Go, Rust): solo si existiera una razón concreta, como una biblioteca crítica que no existe en Java ni en Python. Hoy **no** se identifica ninguna, y añadirían un lenguaje nuevo que defender.

## 2. Implementación del protocolo (DP-SMTP-02)

| Opción | Qué es | Ventajas | Desventajas | Riesgo |
|---|---|---|---|---|
| **A. Biblioteca de servidor SMTP** | Java: SubEthaSMTP (hay *forks* mantenidos; **verificar** cuál, su versión y su licencia). Python: `aiosmtpd` (biblioteca de servidor del proyecto aio-libs, **verificar** la versión). | La sesión y el parser ya están probados. Menos superficie propia. | Menos control didáctico. Hay que comprobar cómo trata los LF sueltos (*smuggling*) y STARTTLS. | Medio: depender de su calidad |
| **B. Implementación manual** | Socket, lector de líneas CRLF, máquina de estados y parser propios | Máximo aprendizaje y control. Se explica línea a línea en la defensa. | Hay que acertar en todos los bordes (§4 de `04`). Muchas más pruebas. | Alto si las pruebas de borde son escasas |
| **C. Híbrido** | Sesión y máquina de estados propias; TLS, MIME, SPF y DKIM con bibliotecas | Equilibrio: el núcleo didáctico es propio y la criptografía y el MIME no se reinventan | Hay que integrar varias piezas | Medio |
| **D. Servidor completo existente** (Apache James u otro) | Usar o copiar un servidor de correo entero | Funcionalidad amplia | Contradice el objetivo («no copiar un servidor de correo completo»). No sería desarrollo propio. | — |

Reglas, sea cual sea la opción:
- la **criptografía** (TLS, firmas DKIM) **nunca** se implementa a mano: siempre con JSSE, `ssl` o bibliotecas;
- el **análisis MIME** se hace con `jakarta.mail` o `email` de la biblioteca estándar. Un parser MIME propio es una fuente conocida de vulnerabilidades.

Bibliotecas candidatas para la autenticación del remitente (**verificar** todo antes de aprobar):

| Función | Java | Python |
|---|---|---|
| Consultas DNS (MX, TXT) | dnsjava | dnspython |
| SPF | Apache James jSPF | pyspf |
| DKIM | Apache James jDKIM | dkimpy |
| DMARC | Implementación pequeña sobre los resultados de SPF y DKIM y el registro `_dmarc` (requiere la *Public Suffix List* para la alineación relajada) | Igual (o una biblioteca, por evaluar) |

## 3. Almacenamiento de la cola (DP-SMTP-03)

| Opción | Cómo garantiza la atomicidad | Ventajas | Desventajas | Pruebas |
|---|---|---|---|---|
| **A. Sistema de archivos** (estilo Maildir: `tmp/` → `fsync` → `rename` a `nuevo/`; un archivo de estado JSON por mensaje) | `rename` atómico dentro del mismo sistema de archivos más `fsync` del archivo y del directorio | Sin dependencias. Inspeccionable con `ls` y `cat`. Es el patrón que **ya usa** el adaptador (`_escribir`: `.tmp`, `fsync`, `os.replace`, `gateway/adaptador/incidesec_adaptador.py:82`). | Las consultas («todos los retenidos de X») exigen recorrer directorios o un índice propio. Los cambios de estado concurrentes necesitan cerrojos. | Corte de energía simulado (matar el proceso entre pasos) y recorrido de recuperación |
| **B. SQLite** (modo WAL) | Transacciones ACID locales | Consultas SQL, transacciones y un solo archivo. Buena para el estado; el cuerpo del mensaje se guarda como archivo. | Una dependencia más. Un solo escritor. | Corte durante la transacción |
| **C. PostgreSQL propio del servidor** (una base distinta de IncideSec) | ACID | Potente | Un servicio más que instalar y operar en la laptop. Excesivo para un laboratorio. | Igual |
| **D. La base de IncideSec** | ACID | Un solo almacén | **Acopla** el MTA a la base de la aplicación: una caída de PostgreSQL detiene el correo y el proceso expuesto a Internet tendría credenciales de la base. Contradice la separación actual (el gateway no toca la base). | — |

Orientación técnica, **no decisión**:
- **A** para el cuerpo del mensaje en todas las variantes;
- **A** o **B** para el estado;
- **D** desaconsejada.

## 4. Entrega final y buzones (DP-SMTP-04)

| Opción | Qué es | Ventajas | Desventajas | Complejidad | ¿Desarrollo propio? |
|---|---|---|---|---|---|
| **A. Dovecot** (LMTP para la entrega e IMAP para la consulta) | El servidor propio entrega por LMTP a Dovecot, y la persona lee con Thunderbird por IMAP | Buzones reales y estándar; probado ampliamente; permite demostrar «llega al buzón» con un cliente real | Una herramienta externa más que instalar y aprobar. Hay que configurar autenticación y usuarios. | Media | No (es la parte de buzones) |
| **B. Maildir propio sin IMAP** | El servidor escribe en `~/Maildir/new/` (formato estándar) | Sin dependencias; formato documentado | Para «leer» hace falta un cliente que lea Maildir local (por ejemplo, Thunderbird no lo lee de forma nativa por defecto: **POR VERIFICAR**) o el visor de IncideSec | Baja | Sí |
| **C. Reenvío SMTP a un servidor de buzones existente** | Tras liberar, el servidor reenvía al servidor de buzones real de la organización (un relay hacia dentro) | Es el **caso real de un gateway** para una PYME (`docs/arquitectura/DECISION_GATEWAY_SMTP_A_B_C.md` §8) | Requiere un destino SMTP aceptado (conector o IP autorizada) y **entrega saliente** fiable, con reintentos | Media-alta | Sí (cliente SMTP) |
| **D. IMAP propio** | Implementar IMAP4rev2 | Control total | RFC 9051 es extenso y con estado (carpetas, marcas, UID, IDLE…). Magnitud similar o mayor que el propio MTA. | Muy alta | Sí |
| **E. Solo el visor de IncideSec** | El «buzón» es la pantalla de correo retenido o liberado de IncideSec | Reutiliza `VisorCorreoDialog` y D-GW-14 | No es un buzón de correo: la persona no recibe el mensaje en su cliente | Baja | — |

Orientación técnica, **no decisión**:
- **N1:** B o E;
- **N2:** A (si se aprueba Dovecot) o B;
- **N3 en adelante:** C es lo realista para una organización;
- **D desaconsejada** por magnitud.

## 5. Aislamiento del proceso

| Opción | Ventajas | Desventajas |
|---|---|---|
| **Un proceso** (sesión, cola, entrega e integración en hilos o tareas) | Simple, un despliegue, estado compartido sin protocolo interno | Un fallo de memoria del analizador afecta a todo |
| **Proceso principal + subproceso de análisis** (MIME, HTML) | El contenido hostil queda aislado, con límites de memoria y tiempo | Más complejidad: comunicación entre procesos y manejo de cuelgues |
| **Varios servicios** (recepción, entrega, integración) | Aislamiento fuerte | Excesivo para el alcance. Más estados intermedios y fallos parciales. |

Orientación técnica: **un proceso** con endurecimiento de systemd (`NoNewPrivileges`, `ProtectSystem=strict`, `ReadWritePaths` solo para la cola, `PrivateTmp`, usuario dedicado). Un subproceso de análisis se valora más adelante.

## 6. Integración con IncideSec (DP-SMTP-05)

| Opción | Qué implica | Cambios en el backend |
|---|---|---|
| **A. Reutilizar el contrato actual** (`/api/ingesta/correo`, `…/politicas`, `…/ordenes`, `…/ordenes/contenido`) | El servidor propio actúa como «otro gateway» con claves INGESTA, POLITICAS y ORDENES de una fuente CORREO | Ninguno para funcionar. Los nombres `accionRspamd`, `puntuacionRspamd` y `simbolosRspamd` cambiarían de significado (`ARQUITECTURA/02` §5). |
| **B. Ampliar el contrato** con campos neutrales (`motorAnalisis`, `puntuacion`, `senalesAnalisis`) manteniendo los actuales | Compatibilidad hacia atrás con el entorno A | Cambio de DTO, normalizador, pruebas y Postman. **No en esta fase.** |
| **C. Contrato nuevo** | Libertad total | Duplica lógica probada. Desaconsejado. |

Modelo de comunicación:
- **pull** desde el servidor hacia IncideSec, como hoy (`DECISION_GATEWAY_SMTP_A_B_C.md` §4.3: «el adaptador tira y no recibe»);
- IncideSec **no** abre conexiones hacia el servidor de correo, así que la laptop no necesita puertos de entrada para la integración.

## 7. Matriz resumen

| Decisión | Opción más simple que cumple N2 | Opción más didáctica | Riesgo principal |
|---|---|---|---|
| Lenguaje | Python | Java (coherencia) o Python (claridad) | Ninguno determinante |
| Protocolo | Biblioteca | Manual o híbrido | Bordes del protocolo |
| Cola | Archivos | Archivos | `fsync` y recuperación |
| Entrega | Maildir o visor | Dovecot por LMTP | Instalar un componente externo |
| Integración | Contrato actual | Contrato actual | Significado de los campos de Rspamd |

**Todas estas decisiones quedan pendientes del estudiante.**
