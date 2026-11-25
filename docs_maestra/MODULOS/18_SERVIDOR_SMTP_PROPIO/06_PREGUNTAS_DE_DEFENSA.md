# 18 — Preguntas de defensa (gateway existente y servidor propio)

> Las respuestas distinguen siempre entre lo **implementado y validado** (entorno A: Postfix + Rspamd en Azure) y lo **propuesto** (entorno B: servidor propio). Desde el 2026-11-20, la fase F1 del servidor propio está **implementada y probada en Windows** (§3). Si una respuesta deja de ser cierta, se corrige aquí y en `../14_GATEWAY_SMTP_LINUX/04_VALIDACION_GATEWAY_EXISTENTE.md`.

## 1. Gateway y papel de IncideSec

**P1. ¿Por qué existe un gateway de correo?**
Porque IncideSec no recibe correo: es una aplicación web. Para registrar como señales los hechos de correo (filtrado, retención, entrega), alguien tiene que estar en el camino del correo. Ese es el gateway: un MTA delante de los buzones de la organización, que recibe, analiza y decide.

**P2. ¿Qué aporta IncideSec y qué aportan las herramientas externas?**

| Aporta IncideSec (código propio) | Aportan las herramientas externas (entorno A) |
|---|---|
| Las políticas que define la organización en su pantalla (`/correo/politicas`) | La recepción SMTP (Postfix) |
| La traducción de esas políticas a una regla aplicable (módulo Lua) | El análisis SPF, DKIM, DMARC y la puntuación (Rspamd) |
| La trazabilidad: señales, auditoría, órdenes con doble aprobación | La cola y la retención HOLD (Postfix) |
| El adaptador que informa, sincroniza y ejecuta órdenes con un privilegio mínimo | La entrega (Postfix) |
| El visor seguro del contenido retenido y la asociación de señales a incidentes | — |

**P3. ¿Qué estáis desarrollando vosotros?**
- **Hoy:** el backend, el frontend, el adaptador Python, el módulo Lua, los envoltorios `incidesec-postsuper` e `incidesec-postcat` y los instaladores.
- **Como propuesta:** un servidor SMTP propio que sustituiría a Postfix y Rspamd en la laptop. **Es un diseño; no hay código.**

## 2. Servidor propio

**P4. ¿Qué significa desarrollar un servidor SMTP propio?**
Implementar la recepción del protocolo (la sesión y su máquina de estados), la validación de destinatarios, el almacenamiento fiable, el análisis, la cola con retención y liberación, la entrega y la integración. **No** significa necesariamente construir un servidor de correo completo con buzones e IMAP (`ARQUITECTURA/02` §2.1).

**P5. ¿Por qué hacerlo si Postfix funciona?**
Por el objetivo académico: comprender y poder explicar cada paso del protocolo, y que la lógica de política y retención sea propia y no dependa de una herramienta externa. **No** se afirma que vaya a ser más seguro ni más eficiente que Postfix.

**P6. ¿Cuál es el alcance académico?**
- **Recomendado, pendiente de decidir:** el nivel N2, una demostración reproducible en laboratorio (`01` §3).
- **N3**, la recepción real de Internet, solo si la red lo permite y se aprueba el cambio de MX.
- **Producción:** fuera del alcance.

**P7. ¿Qué diferencias hay entre el prototipo actual y el futuro?**

| | Actual (A) | Futuro (B) |
|---|---|---|
| Recepción | Postfix | Propia |
| Decisión | Rspamd y Lua mediante milter | Motor propio con una caché de políticas |
| Retención | Cola `hold` de Postfix | Estado `RETENIDO` de una cola propia |
| Liberación | `postsuper -H` mediante un envoltorio con sudo | Transición de estado interna; sin sudo |
| Identificador | Cola de Postfix (reutilizable) | Identificador propio no reutilizable |
| Integración | Adaptador Python, en modo *pull* | El mismo contrato HTTP, en modo *pull* |
| Estado | Implementado; HOLD validado en Azure | Diseño |

**P8. ¿Qué está implementado y qué es propuesta?**
Ver `../14_GATEWAY_SMTP_LINUX/04_VALIDACION_GATEWAY_EXISTENTE.md` §2.
- **Validado en Azure** (por evidencia manual del estudiante): la retención HOLD real (`8CB93406F8`).
- **Implementado y probado en el backend y con simulación:** la liberación por orden.
- **Sin evidencia de ejecución real en el repositorio** (2026-11-18): la ejecución real de una orden y la entrega a un buzón tras una liberación.
- **Propuesta:** todo el servidor propio.

**P9. ¿Qué riesgos tiene un servidor propio?**
- relay abierto;
- pérdida de mensajes si se responde `250` antes de guardar;
- *SMTP smuggling*;
- inyección STARTTLS;
- agotamiento de recursos;
- análisis de MIME hostil;
- mantenimiento sin una comunidad de seguridad;
- en la laptop, la recepción externa probablemente bloqueada por el ISP.

Cada uno tiene control y prueba en `04` §4 y `05` §3.

**P10. ¿Cómo validaréis su seguridad?**
- Con la matriz de `05` §3: relay, secuencias, límites, TLS, *smuggling*, MIME, persistencia, privilegios y registros.
- Cada prueba tiene una evidencia exigida.
- Además, una revisión de seguridad independiente antes de cualquier exposición pública.

Sin esa evidencia no se declara seguro.

**P11. ¿Cómo demostraréis la recepción, la retención y la entrega?**
- **Recepción:** transcripción SMTP con `250 … queued as <id>`, el archivo en la cola y la señal en IncideSec.
- **Retención:** política RETENER, estado `RETENIDO` y ningún intento de entrega en el journal.
- **Liberación:** orden aprobada por otra persona, orden `EJECUTADA` y evento ENTREGA.
- **Entrega:** el mensaje en el buzón o en el Maildir.

**P12. ¿Qué alternativas evaluasteis?**
`02`:
- lenguaje: Java o Python;
- protocolo: biblioteca, manual o híbrido;
- cola: archivos, SQLite, PostgreSQL propio o la base de IncideSec;
- entrega: Dovecot, Maildir, reenvío SMTP, IMAP propio o solo el visor;
- aislamiento;
- integración.

Además, la decisión histórica A, B y C de `docs/arquitectura/DECISION_GATEWAY_SMTP_A_B_C.md`.

**P13. ¿Por qué seleccionaríais una arquitectura concreta?**
**Todavía no está seleccionada.** Los criterios son:
1. cumplir N2 con evidencias;
2. minimizar el código propio en la criptografía y el MIME;
3. reutilizar el contrato probado del backend;
4. no acoplar el MTA a la base de IncideSec;
5. poder explicar cada línea.

**P14. ¿El backend sigue siendo un monolito?**
Sí. El servidor SMTP sería un **sistema externo**, como lo es hoy Postfix. Habla con el backend por HTTPS con claves técnicas por función. El backend sigue siendo un JAR con módulos internos.

**P15. ¿Por qué no meter el SMTP dentro del backend?**
- Expondría el puerto 25 en el proceso que tiene las credenciales de la base.
- Un fallo del correo tumbaría la web.
- Mezclaría ciclos de vida: la recepción de correo debe seguir aunque se reinicie la web.

**P16. ¿Qué pasa si IncideSec cae?**
- **Entorno A:** Rspamd sigue con las políticas instaladas y el adaptador encola los eventos en disco.
- **Entorno B (propuesto):** la recepción sigue con la caché de políticas y el *outbox* crece hasta que el backend vuelva (P-INT-02).

**P17. ¿Pueden perderse o duplicarse mensajes?**
- **Perderse:** no deberían, si el `250` se envía solo tras `fsync` y `rename` (`04` §3.2).
- **Duplicarse:** sí, en un caso concreto: una caída entre guardar y responder. SMTP no permite «exactamente una vez». Los duplicados se detectan y se registran.

**P18. ¿Qué es un open relay y cómo lo evitáis?**
Un servidor que reenvía correo de cualquiera a cualquiera. Se evita aceptando en `RCPT TO` solo los dominios y buzones configurados, y probándolo con dominios ajenos y con trucos de sintaxis (P-RELAY-01 a 03).

**P19. ¿Usaréis Dovecot?**
No está decidido (DP-SMTP-04). Dovecot daría buzones IMAP reales con poco esfuerzo, pero es una herramienta externa. Las alternativas son un Maildir propio, el reenvío al servidor de buzones de la organización o solo el visor de IncideSec. Implementar IMAP propio se desaconseja por su magnitud.

## 3. F1 implementado (2026-11-20)

**P20. ¿Qué hace exactamente F1?**
Es un receptor SMTP en Java 21, escrito sin bibliotecas SMTP, que escucha solo en 127.0.0.1:2525. Habla HELO, EHLO, MAIL, RCPT, DATA, RSET, NOOP, VRFY y QUIT con una máquina de estados explícita, valida el mensaje completo y responde **451**: no acepta correo porque no tiene una cola durable. Es un laboratorio, no un servidor de correo.

**P21. ¿Por qué 451 y no 250?**
Porque 250 significa «me hago responsable de este mensaje». Sin cola en disco, una caída del proceso lo perdería sin que nadie lo supiera. Con 451, el remitente conserva el mensaje y reintenta. El 250 llega en F2, solo después de un `fsync`.

**P22. ¿Cómo evitas el SMTP *smuggling*?**
Con dos reglas en dos clases:
1. `LectorLineas` solo corta una línea en CR LF. Un LF o un CR sueltos quedan dentro de la línea y la marcan.
2. `LectorDatos` solo termina DATA en una línea `.` limpia, y rechaza con `550 5.6.0` todo mensaje que contenga un CR o un LF suelto. Sigue leyendo hasta la terminación real, así que lo escondido tras un `\n.\n` nunca se ejecuta como comandos.

Lo prueban `U-DAT-04` (4 variantes de P-SMUG-01) e `I-DAT-03`.

**P23. ¿Cómo demuestras que no es un relay abierto?**
`PoliticaDestinatarios` acepta **solo** los buzones de una lista explícita, y la configuración obliga a que sean de dominios reservados (`.invalid`, `.test`, `.example`, `.localhost`). Un dominio ajeno da `550 5.7.1` (`I-REL-01`). Además, el servidor solo escucha en 127.0.0.1 (`I-CON-02`).

**P24. ¿Qué límites protegen al servidor?**
- Conexiones: 8 (421).
- Línea de comando: 512 octetos; línea de texto: 1000 octetos.
- Mensaje: 1 MiB (SIZE y 552).
- Destinatarios: 10 (452).
- Errores: 10 (421).
- Tiempo de lectura de 30 s y plazo de sesión de 5 min, contra los clientes callados y los lentos (*slowloris*).

**P25. ¿Por qué no usaste JUnit?**
Porque la autorización de F1 exige aprobar primero cualquier dependencia. Las 68 pruebas (56 hasta el 2026-11-20) usan un ejecutor de unas 100 líneas con el JDK. Desde el 2026-11-24, Surefire lo ejecuta como prueba POJO (`PruebasSmtpTest`), así que `mvn verify` falla si una prueba falla, sin añadir JUnit. La propuesta de JUnit (EPL-2.0) sigue en `ARCHIVOS/06_PRUEBAS.md` §1.

**P26. ¿Está validado en Ubuntu?**
**No.** Todo se ejecutó en Windows 11. El procedimiento para Ubuntu (copiar solo `smtp/`, compilar, ejecutar las pruebas y `sudo ss -ltnp`) está en `10_IMPLEMENTACION_F1.md` §7, y se registrará como OP-004 en la bitácora.

**P27. ¿Qué falta para recibir correo de verdad?**
- F2: cola durable y aceptación.
- F3: buzones y límites por IP.
- F4: políticas.
- F5: integración con IncideSec.
- F6: entrega.
- F7: STARTTLS, SPF, DKIM y DMARC.
- F9: puerto 25 y MX.

Ninguna está aprobada todavía.

## 4. F2 implementado: cola durable (2026-11-25, commit local `730c414`)

> **IMPLEMENTADO y PROBADO EN WINDOWS; PENDIENTE DE VALIDACIÓN UBUNTU.** Desde esta fecha, la línea «F2: cola durable y aceptación» de P27 está implementada (DP-SMTP-03 autorizado el 2026-11-25); las demás fases siguen sin aprobar. Detalle: `13_IMPLEMENTACION_F2_COLA_DURABLE.md`.

**P28. ¿En qué momento exacto el servidor acepta un mensaje?**
Cuando el estado `tmp/<id>.properties` se renombra a `estado/<id>.properties` y se hace `fsync` del directorio `estado/`. Antes ya se hizo `fsync` del contenido, se escribió y sincronizó el estado en `tmp/`, se movió el contenido a `mensajes/` y se sincronizó ese directorio. Solo después se responde `250 2.0.0 OK queued as <id>`. Si cualquier paso falla, se responde `451` y se retira todo (`F2-FAL-02` a `08`).

**P29. ¿Por qué no basta con cerrar el archivo, o con un `rename` atómico?**
Cerrar no lleva nada al disco: los datos pueden seguir en la *page cache*. El `rename` es atómico (nadie ve un estado intermedio), pero su nuevo nombre no es durable hasta el `fsync` del directorio. Hacen falta las dos cosas: `fsync` del archivo antes del `rename` y `fsync` del directorio después.

**P30. ¿Tus pruebas demuestran que el mensaje sobrevive a un corte de luz?**
No. En Windows, Java no puede sincronizar un directorio y el programa lo avisa en el registro. Las 98 pruebas que pasaron en Windows prueban la **lógica**: los fallos inyectados en cada paso, la recuperación y que matar el proceso (`F2-PRO-01`) no pierde un mensaje confirmado. Matar el proceso no vacía la *page cache*, así que no equivale a un corte. La validación en Ubuntu con ext4 está pendiente y el corte de energía no se ha probado.

**P31. ¿Puede haber mensajes duplicados?**
Sí. Si el `250` se pierde (el cliente se corta tras el compromiso, `F2-ACK-01`) o el proceso cae justo después del punto de aceptación, el mensaje queda aceptado y el cliente reintenta. SMTP no permite saber si el cliente leyó la respuesta, y la RFC 5321 prefiere un duplicado a una pérdida. F2 garantiza «al menos una vez»; no hay deduplicación por huella.

**P32. ¿Qué hace la recuperación con lo que encuentra al arrancar?**
Borra `tmp/` (nada de ahí recibió `250`). Verifica cada estado de `estado/` (forma, tamaño y SHA-256 del contenido): los coherentes son aceptados y los incoherentes se apartan a `corruptos/`. Los contenidos sin estado se apartan a `huerfanos/`. Nunca borra nada fuera de `tmp/` y lo apartado se revisa a mano (`F2-REC-01` y `F2-REC-02`).
