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

## 5. F3 implementado: controles de abuso (2026-11-25, commit local `2081c45`)

> **IMPLEMENTADO y PROBADO EN WINDOWS; PENDIENTE DE VALIDACIÓN UBUNTU.** Detalle: `14_IMPLEMENTACION_F3_ABUSO.md`.

**P33. ¿Qué añadiste en F3 si ya tenías un límite de conexiones?**
El límite global (8) protege al servidor, pero deja que una sola dirección ocupe todos los cupos. F3 añade un tope por dirección IP (4 por defecto) con `ConcurrentHashMap.compute`, un tope de 1000 comandos por sesión (un `NOOP` en bucle no es un error y retenía la conexión), un tope de 20 mensajes por sesión y un `421 4.3.0` ante cualquier excepción inesperada, que registra solo el nombre de la clase (`F3-IP-01`, `F3-CMD-01`, `F3-MSG-01`, `F3-EXC-01`).

**P34. ¿Por qué todos los límites de F3 responden `421` y no `5xx`?**
Porque son condiciones del momento, no un juicio sobre el mensaje. Con `421` el cliente conserva el correo y reintenta; con un `5xx` lo devolvería al remitente aunque fuera legítimo. Lo que sí es permanente (*relay*, *smuggling*, tamaño) sigue siendo `5xx`.

**P35. ¿Tu límite por IP sirve en el laboratorio?**
Limitado: el servidor solo escucha en `127.0.0.1`, así que todo cliente, incluidos los túneles SSH, llega como `127.0.0.1`. Hoy el tope por IP reduce la capacidad efectiva a 4 sesiones simultáneas. Distinguirá clientes cuando haya recepción desde la red (F8). Tampoco limita la **tasa** (conexiones por minuto), solo la concurrencia.

**P36. ¿Puede el mapa de conexiones por IP crecer sin límite?**
No. `salirIp` borra la entrada cuando el contador llega a 0, así que el mapa nunca tiene más entradas que conexiones abiertas, y estas nunca superan el cupo global. `F3-IP-02` abre 50 conexiones seguidas y comprueba que quedan 0 entradas.

## 6. F4 implementado: análisis local y motor de políticas (2026-11-25, commit local `c7b27fc`)

> **IMPLEMENTADO y PROBADO EN WINDOWS; PENDIENTE DE VALIDACIÓN UBUNTU.** Detalle: `15_IMPLEMENTACION_F4_ANALISIS_Y_POLITICAS.md`. La línea «F4» de P27 tiene código para el análisis local y la política de laboratorio; SPF, DKIM y DMARC siguen en F7.

**P37. ¿Cuándo decides si un mensaje se acepta, se retiene o se rechaza?**
Al final de DATA, con el contenido ya escrito y sincronizado en `tmp/`, y **antes** del punto de aceptación (D-SMTP-F4-01), como hace Postfix con el *milter* de Rspamd en el gateway. Así puedo responder `550 5.7.1` o `451 4.7.1` en la misma sesión sin generar rebotes; un rechazo no deja nada en disco (`F4-INT-02`).

**P38. Si la política dice ENTREGAR, ¿el correo llega al buzón?**
No. En F4 no hay entrega: ENTREGAR y ADVERTIR dejan el mensaje en `PENDIENTE_ENTREGA`, y cada destinatario sigue con `entrega=PENDIENTE` (`F4-INT-03`). RETENER lo deja en `RETENIDO` hasta una orden de F5. La entrega es F6.

**P39. ¿Qué pasa si el analizador falla con un mensaje raro?**
Fallo cerrado: el mensaje se acepta y queda `RETENIDO` con `decision.regla=ERROR_ANALISIS` (`F4-INT-04`). No lo rechazo con `451`, porque un mensaje que rompe el analizador lo rompería en cada reintento; y no lo entrego sin revisar. Además, el analizador nunca lanza por el contenido: ante una estructura inválida marca `ISC_MIME_MALFORMADO` y sigue (`F4-FUZ-01`, 500 mensajes aleatorios).

**P40. ¿Tus indicadores y tu puntuación son los de Rspamd?**
No. Son 17 reglas propias con prefijo `ISC_` y pesos fijos; la puntuación es una escala propia (como mucho 32). Si en F5 viajan en `simbolosRspamd` o `puntuacionRspamd`, la fuente debe identificarse como motor propio (H-INT-18, `09_COMPATIBILIDAD_CONTRATOS_INCIDESEC.md` §3).

**P41. ¿Cómo pruebas qué política aplicó el servidor a un mensaje?**
El estado de cada mensaje guarda `decision.regla`, `decision.coincidentes`, `decision.politica.version` y `decision.politica.sha256`. La huella es el SHA-256 de la forma canónica (reglas ordenadas por prioridad y código, listas ordenadas y sin duplicados), así que no cambia por reordenar el archivo y sí por cambiar cualquier regla o la versión (`F4-POL-01`). Al arrancar también se registra.

## 7. Revisión previa, F5, F6 y F7 implementados (2026-11-25, `356406a`, `fc258fb`, `7baa204`, `a3fcdb7`)

> **IMPLEMENTADO y PROBADO EN WINDOWS (177 correctas y 1 omitida, según el coordinador); PENDIENTE DE VALIDACIÓN UBUNTU; F5 solo con backend SIMULADO; DNS solo de laboratorio.** Detalle: `17` a `21` y `ARCHIVOS/10` a `15`. Las preguntas propias de cada fase están en esos documentos; aquí, las transversales y las que dependen de los hallazgos de `04_PROTOCOLOS_Y_SEGURIDAD.md` §6.

**P42. Si IncideSec está caído, ¿qué le pasa al correo?**
Se sigue recibiendo y decidiendo con la última política confirmada (caché `politicas-incidesec/`). Los eventos esperan en disco (el propio estado es el *outbox*) y el hilo `smtp-integracion` reintenta cada canal con espera creciente hasta 5 min (`Integracion.canal`). La recepción nunca espera a ese hilo (`F5-OUT-02`).

**P43. ¿Cómo garantizas que no se pierde la señal de un correo aceptado?**
El evento no se guarda aparte: se deriva de `estado/<id>.properties`, que se publica con `fsync` antes del `250`. Solo se anota «ya confirmado» (`outbox/enviados/<id>.F`) cuando IncideSec responde. Un corte después del `250` deja el evento pendiente (D-SMTP-F5-01). Es «al menos una vez»: un reenvío lleva la misma identidad y el backend lo cuenta como DUPLICADA.

**P44. ¿Quién decide liberar un correo retenido?**
IncideSec (permisos, doble aprobación o liberación directa, auditoría). El servidor solo ejecuta órdenes que le llegan con la clave ORDENES de su fuente y comprueba el estado real: id de cola válido, destinatario coincidente y `RETENIDO`. La transición es comparar-y-cambiar (`ColaDurable.cambiarEstado`) y el resultado se guarda antes de confirmarlo (`Ordenes.tratar`). Liberar no es entregar.

**P45. ¿Cómo evitas entregar un correo dos veces tras una caída?**
Nombre determinista `<id>.<n>.incidesec`: si ya está en `new/` o en `cur/` (con banderas), no se vuelve a escribir (`EntregaMaildir.yaEntregado`, `F6-ENT-04`). Y el estado por destinatario se anota en una sola transición.

**P46. ¿Por qué el servidor puede rechazar con 550 un correo que dice venir de tu banco?**
Porque la política de laboratorio tiene `dmarc=FAIL → RECHAZAR` y DMARC falla: ni SPF ni DKIM pasan alineados con el dominio del `From:` (`escenarios_f5_f7.py`, escenario 5). La acción la decide la política, no DMARC.

**P47. ¿Es fiable la cabecera `Authentication-Results` de las copias entregadas?**
Los resultados que usa la **política** siempre fueron los propios. La **cabecera** tenía dos defectos que se corrigieron en `08c129c`: (a) H-DOC-F5F7-01 (ALTA): `d=` y `s=` de una firma inválida llegaban sin validar, y un selector con espacios podía mostrar `dkim=pass` y una coma romper la entrega de otros mensajes; ahora `Autenticador.ficha` los sanea y `cabecera` solo acepta una forma estricta (`REV2-01`); (b) H-DOC-F5F7-02: la neutralización de `Authentication-Results` falsos no cubría la forma plegada ni el comentario; ahora sí (`REV2-02`). Un `Authentication-Results` que llegue con el nombre de nuestro servidor se renombra a `X-IncideSec-AR-Externo`.

**P48. ¿El TLS protege contra un atacante en la red?**
Con `--tls-obligatorio`, nada se acepta sin TLS (`530`). Sin esa opción, STARTTLS es oportunista y un atacante activo puede quitar el anuncio. En los dos casos el cifrado es del **enlace**: el servidor ve el contenido.

**P49. ¿Qué cambió en la revisión previa a F5 y por qué era bloqueante?**
El analizador dejaba de mirar ante una cabecera malformada o pasado el adjunto 50, y la política por defecto era ENTREGAR: F6 habría entregado ejecutables sin ver. Se corrigió el analizador y se añadió un suelo no configurable: análisis incompleto → RETENER (`SUELO_ANALISIS_INCOMPLETO`). Desde `08c129c` se compara `filename` con `name` y se marca `ISC_MIME_MALFORMADO` si difieren (`REV2-03`); queda sin cubrir `filename` frente a `filename*` dentro de la misma cabecera (H-DOC-F5F7-05, corregido en parte).

**P50. ¿Qué no has validado todavía?**
Nada de F2 a F9 en Ubuntu; F5 y F8 contra el backend real; `ResolutorDns.Jndi` contra DNS reales; un corte de energía real; la recepción desde Internet. Lo que existe son pruebas en Windows (190 registradas, 189 ejecutadas correctas y 1 omitida, según el coordinador) y guiones de Ubuntu escritos y no ejecutados (`validar-f5-f7-ubuntu.sh`, `validar-f8-real.sh`).

## 8. F8 y F9 implementados (2026-11-25, `767a315`, `fbdeafd`, `8f3c21a`)

> **IMPLEMENTADO y PROBADO EN WINDOWS con un backend SIMULADO; NO VALIDADO con el backend, FastAPI y Ollama reales ni en Ubuntu. F9 pública = NO-GO.** Detalle: `22` a `24`, `ARCHIVOS/16_EVALUACION_F8_Y_PERFIL_F9.md` y `03_FLUJOS_COMPLETOS.md` §15 a §17.

**P51. ¿Qué impide que un backend comprometido haga entregar un phishing o un spam por el canal de veredictos?**
Tres capas locales en `Evaluaciones.resolver`: solo cuatro combinaciones de `veredicto` y `categoria` son válidas (`ENTREGAR` solo con `LEGITIMO`; `BLOQUEAR` solo con `PHISHING` o `MALWARE_INDICIO`; `RETENER_NO_LIBERABLE` solo con `SPAM`); el `sha256` del veredicto debe ser el del original; y solo se parte de `PENDIENTE_EVALUACION` con comparar-y-cambiar. Además, `BLOQUEADO` no se libera por ninguna orden (`NO_LIBERABLE`). Lo que **no** impide un backend que mienta con `ENTREGAR`+`LEGITIMO`: esa decisión es de su motor, y la regla «lo que la política retiene se retiene» vive allí, no aquí (H-F8-07).

**P52. Si IncideSec, el clasificador o Qwen están caídos, ¿qué le pasa al correo ya aceptado?**
Con `motor-correo-v2` (D-IA-ARQ-01) Qwen caído no afecta al correo: solo retrasa la explicación (doc 22 §11.4); lo que sigue vale para IncideSec o el clasificador caídos (y para Qwen con v1). Nada se entrega: queda en `PENDIENTE_EVALUACION` (fallo cerrado) y los canales reintentan con espera creciente; la recepción SMTP sigue. El riesgo de operación es que un pendiente no caduca (H-F8-01): con horas de caída la cola alcanza su máximo y el servidor responde `452 4.3.1` a lo nuevo. Un `400` o `409` de IncideSec marca la entrada como enviada y deja el mensaje pendiente a revisión manual.

**P53. ¿Por qué la IA decide después del `250` y no antes?**
Porque Nexo con Qwen local tarda de segundos a más de un minuto y el backend o el túnel pueden caer; mantener la sesión abierta consumiría conexiones y, con el backend caído, habría que responder `451` a todo. Con la aceptación durable el `250` depende solo de lo local (F2–F4). La consecuencia asumida: el remitente no recibe un `550` por la IA y **nunca** se genera un rebote (sin *backscatter*): el bloqueo es una cuarentena que conserva el original (doc 22 §2).

**P54. ¿Qué datos del correo salen de la máquina SMTP hacia IncideSec y cuáles no?**
Salen: asunto (≤ 998), texto (≤ 20 000 caracteres, o el HTML sin etiquetas), URLs como texto (≤ 50), nombre, tipo y tamaño de cada adjunto, SPF/DKIM/DMARC propios, indicadores `ISC_*`, la acción de la política y su versión. **No** salen el contenido de los adjuntos ni los encabezados completos. Antes de enviar se comprueba que el original coincide con su SHA-256 (`Evaluaciones.entrada`). Es salida de datos del correo hacia el backend, por diseño (H-F8-09).

**P55. ¿Qué garantiza el perfil público de F9 y qué no?**
Garantiza que, si se pide escuchar fuera de loopback con `--escucha=<IP>`, el arranque exige cola durable, almacén TLS, evaluación obligatoria, DNS del sistema y un dominio piloto exacto (sin comodín); por defecto nada cambia (127.0.0.1 y dominios reservados). **No** exige `--tls-obligatorio=true` (H-F8-03: STARTTLS puede quedar opcional), la prueba `F9-PUB-01` solo valida objetos y no abre un socket, y el DNS real no se midió. El piloto con `mayecy.com` está en NO-GO (doc 24).

## 9. Cómo explicarlo en voz alta (F8 y F9, ≈ 1 minuto)

«Con F8 el servidor acepta el correo con `250` y lo deja pendiente; IncideSec decide con un clasificador (IA 1) y un motor determinista (desde D-IA-ARQ-01, 2026-11-28; antes, con las dos IA), mientras Nexo solo explica la decisión después, y el servidor solo aplica cuatro combinaciones de veredicto válidas, con la huella del original y con comparar-y-cambiar. Spam, phishing y malware acaban en una cuarentena que nadie libera; si algo falla, el correo espera. Lo que sé que falta: los pendientes no caducan, el backend real y Ubuntu no se han probado, y el perfil público de F9 exige certificado pero no TLS obligatorio. El piloto público está en NO-GO.»
