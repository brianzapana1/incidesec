# 18 — Propuesta de decisiones DP-SMTP-01 a DP-SMTP-09

> **ESTADO: RECOMENDACIÓN — NINGUNA DECISIÓN APROBADA.** Este documento **recomienda**; no elige. Cada decisión requiere la aprobación expresa del estudiante y su registro en `docs/estado/DECISIONES_TECNICAS.md`. No se instaló ni se descargó nada.
>
> **Fuentes de versiones y licencias.** Consultadas el 2026-11-19 (§10). Se usaron agregadores y páginas oficiales, cuyos datos pueden estar desfasados. **Antes de aprobar**, cada versión se confirma en la fuente primaria: Maven Central, PyPI o `apt policy` en la laptop.

## 0. Resumen

| DP | Tema | Recomendación | ¿Requiere aprobación? |
|---|---|---|---|
| 01 | Lenguaje | **Java 21** (OpenJDK 21 de Ubuntu 24.04) | Sí |
| 02 | Protocolo | **Híbrido**: sesión, máquina de estados, parser y lector de DATA **propios**; TLS, MIME, DNS, SPF y DKIM con bibliotecas | Sí |
| 03 | Cola | **Sistema de archivos**: el cuerpo y el estado van en archivos separados, con renombrado atómico y huella del cuerpo dentro del estado | Sí |
| 04 | Entrega | **N1–N2: Maildir propio** + visor de IncideSec. **Dovecot por LMTP**: opcional, solo si se quiere mostrar IMAP con un cliente real. | Sí |
| 05 | Integración | **Reutilizar el contrato actual sin cambios**, como **otra fuente CORREO**, con un identificador de cola de 6 a 20 alfanuméricos | Sí |
| 06 | Puertos | **N1–N2: `127.0.0.1:2525`**, sin privilegios. **N3: puerto 25 con `AmbientCapabilities=CAP_NET_BIND_SERVICE`** | Sí (N3, más adelante) |
| 07 | IncideSec no responde | **La recepción sigue** con la última caché de políticas válida y un *outbox* en disco. Sin caché válida: **451** (fallo cerrado). | Sí |
| 08 | Pruebas | JUnit 5 con sockets reales en loopback + `python3` con `smtplib` (incluido en Ubuntu) para el intercambio manual. **Sin herramientas nuevas** en N1. | Sí, para cualquier herramienta adicional |
| 09 | Nivel objetivo | **N2**: demostración reproducible | Sí |

## 1. DP-SMTP-01 — Lenguaje

| Criterio | Java 21 | Python 3.12 |
|---|---|---|
| Disponibilidad en Ubuntu 24.04 | OpenJDK 21 es el JDK por defecto. Paquete inicial `openjdk-21` 21.0.3+9-1ubuntu1, con actualizaciones de seguridad posteriores. | Python 3.12 es el predeterminado: `python3.12` 3.12.3-1 al lanzamiento. |
| Biblioteca SMTP de servidor (referencia) | SubEthaSMTP (`com.github.davidmoten:subethasmtp`), Apache-2.0, última versión vista 7.2.2 | aiosmtpd, Apache-2.0, última versión vista 1.4.6 |
| MIME | **Angus Mail** (implementación de Jakarta Mail), EPL-2.0 OR GPL-2.0 con Classpath Exception (en algunos listados también BSD-3-Clause para los ejemplos); 2.0.5 vista. **Ya llega al backend** mediante `spring-boot-starter-mail` (`backend/pom.xml:54`). | `email` de la biblioteca estándar (sin dependencia) |
| DNS | dnsjava, BSD (2 o 3 cláusulas según la versión del POM); 3.6.5 vista | dnspython, ISC; 2.8.0 vista |
| SPF | Apache James jSPF 1.0.5 (Apache-2.0, marzo de 2025) | pyspf 2.0.14. **Licencia poco clara**: hay un conflicto histórico PSF/GPL entre sus metadatos y un script; hay que revisar el `LICENSE` del paquete. |
| DKIM | Apache James jDKIM 0.5 (Apache-2.0, mayo de 2025) | dkimpy 1.1.8 (tipo BSD) |
| TLS | JSSE (en el JDK) | `ssl` (biblioteca estándar) |
| Concurrencia | Hilos virtuales (Java 21): un hilo por sesión con código bloqueante y legible | `asyncio`, o hilos |
| Coherencia con el proyecto | Mismo lenguaje, JUnit y Maven que el backend. Se pueden copiar los patrones de validación de `CorreoNormalizador`. | Mismo lenguaje que el adaptador y la IA |
| Riesgo | Más líneas de partida. Las dependencias de James tienen versiones 0.x (jDKIM). | La licencia de pyspf. aiosmtpd tuvo el CVE-2024-27305 (*smuggling*, corregido en 1.4.5). |

**Recomendación: Java 21**, por tres motivos:
1. la defensa ya cubre Java y Spring;
2. las licencias de las bibliotecas candidatas son claras (Apache-2.0 y BSD);
3. Angus Mail ya está en el árbol de dependencias del proyecto.

**Python sería válido** si se prioriza la rapidez y se resuelve antes la licencia de pyspf.

**Sin Spring en el daemon**: basta con Java SE y unas pocas bibliotecas. Así el arranque es pequeño y se explica línea a línea.

## 2. DP-SMTP-02 — Implementación del protocolo

| Pieza | Propia | Biblioteca | Motivo |
|---|---|---|---|
| Aceptar conexiones y aplicar límites | ✔ | — | Es el núcleo didáctico y aplica los límites por IP |
| Lector de líneas con CRLF estricto | ✔ | — | Es el control contra el *smuggling*. La historia de aiosmtpd (CVE-2024-27305) muestra que una biblioteca **no** garantiza este borde. |
| Parser de comandos (RFC 5321 §4.1) | ✔ | — | Núcleo didáctico |
| Máquina de estados | ✔ | — | Núcleo didáctico |
| Lector de DATA (*dot-stuffing*, tamaño, fin `CRLF.CRLF`) | ✔ | — | Núcleo didáctico y punto crítico de seguridad |
| STARTTLS | Orquestación propia | JSSE (`SSLSocketFactory.createSocket(socket, host, port, autoClose)` sobre el socket aceptado) | La criptografía **nunca** se escribe a mano |
| MIME | — | Angus Mail | Un parser MIME propio es una fuente conocida de fallos |
| SPF y DKIM | — | jSPF y jDKIM | Normas complejas y ya implementadas |
| DMARC | Lógica pequeña propia | Usa los resultados de SPF y DKIM y el TXT `_dmarc` | No se identificó una biblioteca Java madura. **Norma vigente:** RFC 9989 (DMARCbis, que deja obsoleta la RFC 7489), según fuentes secundarias; verificar en rfc-editor.org. |
| Public Suffix List (alineación DMARC) | — | Copia versionada de la lista o biblioteca, **por decidir** | Sin ella, la alineación relajada no es correcta |

**No se recomienda SubEthaSMTP** como núcleo: el protocolo dejaría de ser propio. Puede servir como **referencia de comportamiento** en pruebas comparativas, siempre que se apruebe usarlo.

## 3. DP-SMTP-03 — Cola persistente y consistencia entre metadatos y contenido

**Recomendación: sistema de archivos**, con esta disposición (propuesta):

```text
/var/lib/incidesec-smtp/
  tmp/                  # recepción en curso: nunca se considera aceptado
  mensajes/<id>.eml     # cuerpo tal como se recibió (+ Received), inmutable tras aceptarse
  estado/<id>.json      # metadatos y estado por destinatario; se reemplaza de forma atómica
  outbox/<n>-<id>.json  # eventos pendientes para IncideSec
  ordenes/resueltas.json
  politicas/cache.json  # última copia válida (con su huella)
```

**Consistencia entre el contenido y los metadatos:**
1. El cuerpo se escribe en `tmp/<id>.eml`, con `fsync`.
2. Se calcula su **SHA-256 mientras se recibe**, en *streaming*.
3. El estado `tmp/<id>.json` incluye `sha256Cuerpo`, `tamano`, el sobre, los destinatarios con su estado y la política aplicada. También lleva `fsync`.
4. El **orden de compromiso** es: `rename` del cuerpo a `mensajes/`, después `rename` del estado a `estado/`, y por último `fsync` de ambos directorios. Solo entonces se responde `250`.
5. **Regla de recuperación:**
   - un `estado/<id>.json` sin su cuerpo es imposible por ese orden; si aparece, se marca como corrupto y se alerta;
   - un cuerpo sin estado es un mensaje **no aceptado** (sin `250`), y se borra;
   - un cuerpo cuya huella no coincide con `sha256Cuerpo` se marca corrupto y **no se entrega**.
6. El cuerpo **nunca se modifica** después de aceptarse. Las cabeceras de ADVERTIR se añaden **antes** del compromiso, o en la entrega (por decidir).
7. **Un solo escritor por mensaje**: el estado solo lo cambia el hilo que tiene su cerrojo, en memoria por `<id>`. Con un único proceso no hace falta `flock`.

**Alternativa: SQLite** con el controlador `xerial sqlite-jdbc`. La licencia y la versión **no** se verificaron. Da consultas y transacciones, pero añade una dependencia nativa y no mejora la garantía del cuerpo, que seguiría en archivos. Se puede pasar a ella más adelante si hacen falta consultas complejas.

## 4. DP-SMTP-04 — Entrega local, Maildir y Dovecot

| Opción | Qué demuestra | Dependencias | Recomendación |
|---|---|---|---|
| **Maildir propio** (`~buzon/Maildir/{tmp,new,cur}`, nombre único, `tmp` → `new`) | «El mensaje liberado llega al buzón»: un archivo en `new/` con su huella | Ninguna | **N1 y N2** |
| Visor de IncideSec (ya existe, D-GW-14) | Que la persona autorizada ve el contenido | Ninguna | Complemento |
| **Dovecot** por LMTP + IMAP | Que Thunderbird lo muestra en una bandeja real | `dovecot-core`, `dovecot-lmtpd` y `dovecot-imapd`. Ubuntu 24.04 trae 2.3.21 (paquete `1:2.3.21+dfsg1-2ubuntu…`; la versión actual se comprueba con `apt policy`). Ha recibido parches de seguridad recientes (por ejemplo, CVE-2025-59031 y CVE-2026-0394). Licencia **POR VERIFICAR** en `/usr/share/doc/dovecot-core/copyright`. | **Opcional en N2**, solo si se aprueba |
| Reenvío SMTP a un servidor de buzones | El caso real de una PYME | Cliente SMTP con Angus Mail | N3 o posterior |

Si se aprueba Dovecot, el servidor propio **solo** habla LMTP con él y no le delega la decisión de seguridad. Dovecot seguiría siendo una **herramienta externa** y así debe presentarse.

## 5. DP-SMTP-05 — Compatibilidad con el backend

Análisis completo en `09_COMPATIBILIDAD_CONTRATOS_INCIDESEC.md`.

**Recomendación:** registrar el servidor propio como **una fuente CORREO nueva**, con claves INGESTA, POLITICAS y ORDENES propias. Así:
- el gateway de Azure sigue en su fuente, sin cambios;
- las políticas son por fuente (`PoliticaResponse.fuenteId`), así que cada gateway recibe las suyas.

**Restricción descubierta (2026-11-19):** las órdenes y el contenido exigen un identificador de cola `[0-9A-Za-z]{6,20}`:
- `OrdenCorreoService.java:44` y `ContenidoCorreoService.java:44` (409 `MENSAJE_SIN_COLA`);
- CHECK de `ordenes_correo.smtp_queue_id` en V8.

Por eso el identificador del servidor propio debe ser de **20 caracteres alfanuméricos**: por ejemplo, 12 bytes aleatorios de `SecureRandom` en Base32 sin relleno, o una marca de tiempo más bytes aleatorios. Un ULID (26) o un UUID (32 o 36) **no caben**.

## 6. DP-SMTP-06 — Puertos y permisos en Linux

| Nivel | Escucha | Privilegio | Cortafuegos |
|---|---|---|---|
| N1 | `127.0.0.1:2525` | Ninguno (puerto ≥ 1024) | No se abre nada |
| N2 | `127.0.0.1:2525`, o la IP de una LAN aislada si se aprueba | Ninguno | `ufw` cerrado salvo que se apruebe |
| N3 | `0.0.0.0:25` | `AmbientCapabilities=CAP_NET_BIND_SERVICE` + `CapabilityBoundingSet=CAP_NET_BIND_SERVICE` en la unidad, con un usuario `incidesec-smtp` sin shell | 25/tcp solo tras aprobación |

**Activación por socket de systemd: no recomendada.** Java recibe el socket heredado con `System.inheritedChannel()` al estilo de inetd, lo que encaja mal con el descriptor 3 de systemd (**POR VERIFICAR**). La capacidad ambiental es más simple de explicar.

Endurecimiento de la unidad (propuesta):
- `NoNewPrivileges=yes`, `ProtectSystem=strict`, `ProtectHome=yes` y `PrivateTmp=yes`;
- `ReadWritePaths=/var/lib/incidesec-smtp` (y el Maildir si se usa);
- `RestrictAddressFamilies=AF_INET AF_INET6 AF_UNIX`;
- `EnvironmentFile=/etc/incidesec-smtp.env` (0600, root).

## 7. DP-SMTP-07 — Comportamiento cuando IncideSec no responde

| Situación | Comportamiento recomendado | Justificación |
|---|---|---|
| Backend caído o con 5xx, 401 o 429 | Se sigue recibiendo y aplicando la **última caché válida**. Los eventos se acumulan en `outbox/` y se reintentan con espera creciente (60 s × 2^n, hasta 1 h), como el adaptador actual. | La recepción no debe depender de la web (RNF-07) |
| Caché de políticas inexistente o con huella incorrecta al arrancar | **451 4.3.0** en `DATA` (fallo cerrado) y alerta en el registro | Igual que `milter_default_action = tempfail` del entorno A. No se aplica una política desconocida. |
| Excepción al evaluar una política | Se registra; la política se considera **no coincidente** y se continúa con la siguiente, como el `pcall` del Lua. Si el error es global (por ejemplo, el analizador MIME), **451**. | Paridad con el entorno A |
| *Outbox* por encima de un umbral (por ejemplo, N eventos o M MB) | Alerta. **No** se rechaza correo por eso. | Evita perder la recepción por un problema de trazabilidad |
| Órdenes sin poder consultarse | Los retenidos siguen retenidos. **Nada** se libera sin orden. | Fallo seguro |
| Disco lleno | **452 4.3.1** | RFC 5321 |

## 8. DP-SMTP-08 — Herramientas de prueba

| Herramienta | ¿Ya disponible? | Uso | Requiere aprobación |
|---|---|---|---|
| JUnit 5 + Maven (las mismas que el backend) | Se descargan con Maven al compilar | Unitarias y de integración con sockets en `127.0.0.1` y puerto efímero | Sí, como dependencias del proyecto nuevo |
| `python3` + `smtplib` | Sí (Ubuntu 24.04 trae Python 3.12) | Intercambio manual reproducible (`set_debuglevel(1)` imprime la transcripción) | No |
| `openssl s_client -starttls smtp` | Normalmente sí (paquete `openssl` de la base: **POR VERIFICAR** tras instalar) | Probar STARTTLS (F7) | No, si viene instalado |
| Angus Mail como cliente SMTP | Con la dependencia | Prueba de interoperabilidad con un cliente de terceros | Incluida en DP-01 |
| `nc` / `ncat` | **POR VERIFICAR** (`netcat-openbsd` suele venir) | Bytes crudos (*smuggling*, líneas malformadas) | No, si viene. Alternativa: un script `python3` con `socket`. |
| swaks u otros | No | — | **Sí**: no se proponen en N1 |

## 9. DP-SMTP-09 — Nivel objetivo

**Recomendación: N2**, una demostración académica reproducible, por tres motivos:
1. cubre la «entrada de correo» del título con recepción, análisis, retención, liberación y trazabilidad;
2. no depende del puerto 25 del ISP ni de cambiar el MX;
3. se puede repetir ante el panel.

**N3** solo si se confirma una IP pública con el puerto 25 y se aprueba el cambio de MX. **El entorno A sigue siendo la evidencia de infraestructura real.**

## 10. Fuentes consultadas (2026-11-19)

- SubEthaSMTP: [javadoc.io (7.2.2)](https://javadoc.io/doc/com.github.davidmoten/subethasmtp), [POM 7.0.1 (Apache-2.0)](https://repository.jboss.org/nexus/repository/central/com/github/davidmoten/subethasmtp/7.0.1/subethasmtp-7.0.1.pom), [mvnrepository](https://mvnrepository.com/artifact/com.github.davidmoten/subethasmtp/7.0.1)
- aiosmtpd: [pypi.org](https://pypi.org/project/aiosmtpd), [Safety (1.4.6)](https://data.safetycli.com/packages/pypi/aiosmtpd), [NVD CVE-2024-27305](https://nvd.nist.gov/vuln/detail/CVE-2024-27305), [Postfix: SMTP Smuggling](https://postfix.org/smtp-smuggling.html)
- Ubuntu 24.04: [notas de la versión](https://documentation.ubuntu.com/release-notes/24.04/), [python3.12 en noble](https://packages.ubuntu.com/noble/python3), [openjdk-21 en noble](https://launchpad.net/ubuntu/noble/+source/openjdk-21), [dovecot-core en noble](https://ubuntuupdates.org/package/core/noble/main/updates/dovecot-core)
- Angus Mail: [licencias (Oracle)](https://docs.oracle.com/cd/G13662_01/ogglc/copy-licenses-angus-mail-2.0.3.html), [Maven Central](https://central.sonatype.com/artifact/org.eclipse.angus/all/)
- dnsjava: [Maven Central](https://central.sonatype.com/artifact/dnsjava/dnsjava/). jSPF y jDKIM: [descargas de Apache James](https://james.apache.org/download.cgi), [jSPF 1.0.5](https://james.apache.org/james/update/2025/03/03/jspf-1.0.5.html), [jDKIM 0.5](https://james.apache.org/james/update/2025/05/21/jdKim0.5.html)
- Python: [dnspython](https://pypi.python.org/pypi/dnspython), [dkimpy](https://pypi.org/pypi/dkimpy), [pyspf](https://pypi.org/pypi/pyspf), [revisión de Fedora sobre la licencia de pyspf](https://lists.fedoraproject.org/archives/list/package-review@lists.fedoraproject.org/message/GEMC4WXDLGXDGEOA475FWDBR33QQ7QBO)
- Normas: [DMARCbis como RFC 9989/9990/9991 (fuente secundaria)](https://www.suped.com/blog/dmarcbis-is-now-published-as-rfc-9989-9990-9991), [draft-ietf-dmarc-dmarcbis-41](https://datatracker.ietf.org/doc/draft-ietf-dmarc-dmarcbis-41), [draft-ietf-emailcore-rfc5321bis-44](https://datatracker.ietf.org/doc/html/draft-ietf-emailcore-rfc5321bis-44). La 5321bis **sigue siendo un borrador** en lo consultado: la norma vigente es la RFC 5321.
