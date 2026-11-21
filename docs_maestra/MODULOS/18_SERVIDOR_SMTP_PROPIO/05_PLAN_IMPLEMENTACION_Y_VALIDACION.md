# 18 — Plan de implementación y validación

> **Actualización del 2026-11-20:** **F1 implementada** (`10_IMPLEMENTACION_F1.md`). Se superaron en Windows:
> - P-SMTP-02 y 03;
> - P-SEQ-01 a 06;
> - P-RELAY-01 y 03;
> - P-LIM-01 a 05;
> - P-SMUG-01, adelantada de F7.
>
> P-SMTP-01 y P-SMTP-04 solo **parcialmente**: sin cola, la respuesta es 451, y `<postmaster>` sin dominio no se admite. Nada se validó en Ubuntu. El resto **no se ejecutó**.
>
> **ESTADO ANTERIOR: DISEÑO / PROPUESTA — NO IMPLEMENTADO. NINGUNA PRUEBA EJECUTADA.** Cada fase empieza solo con la decisión y la autorización expresas del estudiante. **No** se instala ninguna herramienta sin aprobación previa: la justificación va en `../15_INFRAESTRUCTURA/LINUX_LAPTOP/03_SERVICIOS_Y_CONFIGURACION.md` §3.

## 1. Fases (orden recomendado)

| Fase | Contenido | Condición previa | Criterio de salida |
|---|---|---|---|
| F0 | Ubuntu instalado; bitácora; decisiones DP-SMTP-01 a 04 y 09 | Instalación autorizada | Bitácora con las salidas reales; decisiones registradas en `docs/estado/DECISIONES_TECNICAS.md` |
| F1 | Listener, sesión, máquina de estados y parser (sin TLS), en loopback | F0 | P-SMTP y P-SEQ superadas |
| F2 | Recepción de DATA y almacenamiento atómico; recuperación | F1 | P-PERS-01 a 04 superadas |
| F3 | Validación de destinatarios y antirrelay; límites | F2 | P-RELAY y P-LIM superadas |
| F4 | MIME y políticas desde una caché local (sin IncideSec); retención | F3 | P-MIME y P-RET superadas |
| F5 | Integración con `Incidesec_test`: eventos, políticas, órdenes y contenido | F4 + claves de laboratorio creadas por el estudiante | P-INT, P-LIB y P-DUP superadas |
| F6 | Entrega local (DP-SMTP-04) y reintentos | F5 + la decisión sobre Dovecot | P-ENT superadas |
| F7 | STARTTLS, SPF, DKIM, DMARC y anti-*smuggling* | F6 | P-TLS y P-SMUG superadas |
| F8 | Demostración reproducible (N2) | F7 | Procedimiento ejecutado dos veces desde cero; informe en `docs/pruebas/<fecha>/` |
| F9 | Recepción externa (N3) | F8 + IP pública + **aprobación del cambio de MX** | `01` §3.1 |

## 2. Herramientas de prueba

Ninguna está aprobada.
- **Preferencia:** clientes de prueba escritos con la biblioteca estándar del lenguaje elegido (`smtplib` en Python; `jakarta.mail` o sockets en Java).
- **Herramientas externas:** cualquier cliente o escáner externo (por ejemplo, para probar TLS) requiere la justificación y la aprobación de `15_INFRAESTRUCTURA/LINUX_LAPTOP/03` §3.
- **`openssl s_client`:** suele venir con Ubuntu (**POR VERIFICAR** tras instalar).

## 3. Escenarios de prueba y evidencia exigida

**Evidencia mínima en todas las pruebas:**
- la transcripción SMTP del cliente (comandos y respuestas);
- las líneas del journal del servidor con fecha;
- el estado de la cola antes y después;
- cuando corresponda, la respuesta del backend o la fila consultada en `Incidesec_test` (solo `SELECT`).

Sin esta evidencia, la prueba **no** se declara superada.

| ID | Escenario | Resultado esperado | Evidencia adicional |
|---|---|---|---|
| P-SMTP-01 | Sesión válida completa (EHLO, MAIL, RCPT, DATA, QUIT) | `220`, `250`, `250`, `250`, `354`, `250 … queued as <id>`, `221` | Archivo en `cola/<id>` con `Received:` |
| P-SMTP-02 | HELO en vez de EHLO | `250` sin extensiones | Transcripción |
| P-SMTP-03 | RSET a mitad de la transacción | `250`; MAIL de nuevo funciona | Transcripción |
| P-SMTP-04 | `postmaster@dominio` | Aceptado | Transcripción |
| P-SEQ-01 | RCPT antes de MAIL | `503 5.5.1` | Transcripción |
| P-SEQ-02 | DATA sin RCPT aceptado | `554` o `503` | Transcripción |
| P-SEQ-03 | MAIL sin EHLO | `503` | Transcripción |
| P-SEQ-04 | Comando desconocido o malformado (`MAIL FRM`, falta `<>`, línea de 600 octetos) | `500` o `501`; la sesión sigue | Transcripción |
| P-SEQ-05 | N errores seguidos | `421` y cierre | Transcripción y journal |
| P-SEQ-06 | *Pipelining*: MAIL, RCPT y DATA en un solo envío | Respuestas en orden | Captura de bytes |
| P-RELAY-01 | RCPT a un dominio externo | `550 5.7.1` | Transcripción; nada en la cola |
| P-RELAY-02 | Trucos de ruta (`a%b@dominio`, `@x:a@y`, comillas) | Rechazo o interpretación estricta | Transcripción |
| P-RELAY-03 | Destinatario inexistente de un dominio protegido | `550 5.1.1` | Transcripción |
| P-LIM-01 | Mensaje mayor que `SIZE` (declarado) | `552` en MAIL | Transcripción |
| P-LIM-02 | Mensaje mayor que el máximo (sin declarar) | `552` tras DATA; nada en la cola; memoria estable | Transcripción y uso de memoria |
| P-LIM-03 | Conexiones simultáneas por encima del límite | `421` para las sobrantes | Journal con recuentos |
| P-LIM-04 | Cliente lento (*slowloris*) | Cierre por tiempo de espera | Journal |
| P-LIM-05 | Más destinatarios que el máximo | `452` | Transcripción |
| P-TLS-01 | STARTTLS y EHLO de nuevo | Sesión cifrada; extensiones sin STARTTLS | `openssl s_client` (si está disponible y aprobado) |
| P-TLS-02 | Versiones TLS antiguas | Rechazadas | Salida del cliente |
| P-TLS-03 | Inyección: `STARTTLS\r\nRCPT TO:…` en el mismo envío | El RCPT inyectado **no** se ejecuta | Transcripción y journal |
| P-SMUG-01 | Cuerpo con `\n.\n`, `\r.\r` y `\r\n.\n` | El mensaje no se parte en dos; se rechaza según `04` §2.3 | Cola con un mensaje como máximo |
| P-MIME-01 | `multipart/mixed` con un adjunto PDF | Metadatos y SHA-256 correctos | Evento FILTRADO |
| P-MIME-02 | Cabeceras codificadas (RFC 2047), nombre de adjunto UTF-8 | Decodificadas correctamente | Evento |
| P-MIME-03 | MIME malformado o anidado en profundidad | Análisis acotado; el servidor no cae | Journal y memoria |
| P-RET-01 | Política RETENER que coincide | `250`; estado `RETENIDO`; sin intentos de entrega | Estado y journal |
| P-RET-02 | Política RECHAZAR | `550` en la sesión; nada en la cola | Transcripción |
| P-RET-03 | Política DIFERIR | `451`; nada en la cola | Transcripción |
| P-LIB-01 | Orden LIBERAR aprobada en IncideSec | `RETENIDO → PENDIENTE_ENTREGA → ENTREGADO`; orden `EJECUTADA`; evento ENTREGA | Fila de `ordenes_correo` (SELECT) y estado local |
| P-LIB-02 | Orden LIBERAR sobre un mensaje no retenido | `FALLIDA` con motivo | Respuesta del backend |
| P-LIB-03 | Confirmación perdida (backend caído tras la ejecución) | La vuelta siguiente reconfirma **sin** repetir | Registro local de órdenes |
| P-ENT-01 | Entrega al destino local | `ENTREGADO` | Mensaje en el buzón o en Maildir |
| P-ENT-02 | Destino caído | `DIFERIDO` y reintentos con espera creciente | Journal con las horas |
| P-ENT-03 | Destino responde 5xx | `FALLIDO`; sin rebote a Internet | Estado y evento |
| P-PERS-01 | Matar el proceso durante DATA | Sin `250`; temporal borrado al arrancar | Journal de recuperación |
| P-PERS-02 | Matar el proceso tras `fsync` y antes del `250` | Mensaje en la cola; duplicado al reintentar, detectado | Cola y registro de duplicados |
| P-PERS-03 | Reinicio con mensajes `DIFERIDO` y `RETENIDO` | Se conservan; se reprograman los diferidos | Estado antes y después |
| P-PERS-04 | Disco lleno (sistema de archivos de prueba pequeño o cuota) | `452 4.3.1`; nada corrupto | Transcripción y journal |
| P-INT-01 | Evento FILTRADO | `REGISTRADA` | Respuesta y señal en `Incidesec_test` |
| P-INT-02 | Backend caído | La recepción sigue; el *outbox* crece; al volver se envía | Journal y respuestas |
| P-INT-03 | Clave inválida | 401; reintento sin pérdida; sin registrar la clave | Journal |
| P-DUP-01 | El mismo evento dos veces | `DUPLICADA` | Respuesta |
| P-DB-01 | PostgreSQL caído (el backend responde 5xx) | Igual que P-INT-02 | Journal |
| P-ORG-01 | Mensaje a un dominio de la organización B | Se informa con la clave de B; A no lo ve | Señal solo en B |
| P-SEC-01 | Revisión del journal tras todas las pruebas | Sin cuerpo, asunto ni secretos | `journalctl -u incidesec-smtp` revisado |
| P-SYS-01 | Usuario y endurecimiento | No es root; `systemd-analyze security` aceptable | Salidas |
| P-LOG-01 | Cada decisión tiene una línea en el journal con `<id>`, política y acción | Correlación con la señal | Journal y señal |
| P-AUD-01 | Liberación auditada en IncideSec | `eventos_auditoria` con orden, actor y aprobador | SELECT |

## 4. Criterios de cierre de cada fase

1. Todas las pruebas de la fase superadas con su evidencia, guardada en `docs/pruebas/<fecha>/`.
2. Código revisado: `auditor-incidesec` en solo lectura, o revisión humana.
3. Documentación sincronizada con `/doc-sync-incidesec` en este bloque. Al existir código, se crean `06_INDICE_METODOS_Y_COBERTURA.md` y `ARCHIVOS/`.
4. Commit local según `.claude/rules/git-workflow.md`, **cuando lo autorice el flujo del hito**.
5. Estado actualizado en `docs/estado/ESTADO_ACTUAL.md` con «PROBADO» o «VALIDADO», **solo** con la evidencia citada.

## 5. Plan de reversión

- El entorno A sigue operativo y **no se toca** en ninguna fase.
- Hasta F9 el entorno B no recibe correo real, así que no hay nada que revertir en el DNS.
- En F9, la reversión es devolver el MX al valor anterior, que se registra **antes** del cambio. El procedimiento se escribe y se aprueba antes de cambiar el MX.
