# 18 — Requisitos y alcance

> **ESTADO: DISEÑO / PROPUESTA — NO IMPLEMENTADO.**

## 1. Requisitos funcionales (propuestos)

La prioridad es la del orden de implementación recomendado; no está aprobada.

| ID | Requisito | Nivel mínimo | Origen |
|---|---|---|---|
| RF-01 | Aceptar sesiones SMTP (EHLO o HELO, MAIL, RCPT, DATA, RSET, NOOP, QUIT) con respuestas conformes a RFC 5321 | N1 | Protocolo |
| RF-02 | Aceptar destinatarios solo de los dominios y buzones configurados; el resto, `550 5.1.1` o `550 5.7.1` | N1 | Antirrelay |
| RF-03 | Recibir el contenido tras `DATA` hasta `CRLF.CRLF`, quitar el *dot-stuffing* e imponer el tamaño máximo | N1 | RFC 5321 §4.5.2 |
| RF-04 | Guardar el mensaje en almacenamiento estable **antes** de responder `250` | N1 | RFC 5321 §6.1 |
| RF-05 | Añadir la cabecera `Received:` | N1 | RFC 5321 §4.4 |
| RF-06 | Extraer metadatos (Message-ID, From, Subject, partes MIME, adjuntos con tipo, tamaño y SHA-256) sin guardar el contenido en IncideSec | N1 | D-GW-14 (el contenido se sirve solo bajo demanda) |
| RF-07 | Aplicar las políticas publicadas desde IncideSec (ENTREGAR, ADVERTIR, RETENER, RECHAZAR, DIFERIR) a partir de una copia local | N1 | Paridad con el entorno A (D-GW-05) |
| RF-08 | Retener un mensaje sin intentos de entrega | N1 | Paridad con HOLD |
| RF-09 | Liberar o retener por orden autorizada desde IncideSec, con comprobación del estado real y una ejecución como máximo por orden | N1 | Paridad con D-GW-06 y H-13 |
| RF-10 | Entregar al destino final según DP-SMTP-04 | N1 (local) | — |
| RF-11 | Reintentar las entregas fallidas temporalmente con espera creciente y abandonar tras un plazo configurable | N2 | RFC 5321 §4.5.4.1 |
| RF-12 | Informar a IncideSec los eventos FILTRADO y ENTREGA con idempotencia | N1 | Contrato `/api/ingesta/correo` |
| RF-13 | Servir el contenido de un retenido bajo demanda, sin persistirlo en IncideSec | N2 | D-GW-14 |
| RF-14 | Calcular SPF, DKIM y DMARC | N2 | Análisis |
| RF-15 | STARTTLS con certificado configurable | N2 | RFC 3207 |
| RF-16 | Recuperar tras una caída sin perder mensajes aceptados | N1 | Fiabilidad |

## 2. Requisitos no funcionales

| ID | Requisito | Medición |
|---|---|---|
| RNF-01 | Ningún mensaje con `250` se pierde ante una caída del proceso | Prueba de corte (P-PERS-02) |
| RNF-02 | Los duplicados por reintento son detectables (idempotencia) | P-DUP-01 |
| RNF-03 | No hay relay abierto | P-RELAY-01 a 03 |
| RNF-04 | El proceso no corre como root | `systemctl show -p User`, P-SYS-01 |
| RNF-05 | Ni el contenido de los mensajes ni los secretos aparecen en los registros | Revisión del journal, P-SEC-01 |
| RNF-06 | Límites configurables: conexiones, tamaño, destinatarios, tiempos de espera | P-LIM-* |
| RNF-07 | Una caída de IncideSec no detiene la recepción | P-INT-02 |
| RNF-08 | Rendimiento: **sin objetivo numérico aprobado**. Se medirá y se informará, sin inventar cifras | Fase 5 de `05` |

## 3. Niveles de alcance (no equivalentes)

| Nivel | Qué es | Red | Qué se puede afirmar al completarlo | Qué **no** se puede afirmar |
|---|---|---|---|---|
| **N1. Laboratorio local controlado** | El servidor en la laptop, probado con clientes de prueba en la misma máquina | Solo loopback (`127.0.0.1`), puerto alto | «El servidor implementa SMTP básico, la cola, la retención y la liberación, y se integra con IncideSec en laboratorio» | Que recibe correo real, que interopera con MTA reales o que es seguro en Internet |
| **N2. Demostración académica reproducible** | Lo mismo, con procedimiento escrito, datos sintéticos, TLS de laboratorio y evidencias (registros, capturas, salidas) repetibles por otra persona | Loopback o LAN aislada; dominio `.test` | «La demostración se reproduce paso a paso con evidencias» | Que funciona con el correo de Internet |
| **N3. Recepción externa real** | MTA reales de Internet entregan al servidor por su MX | IP pública, puerto 25 abierto, MX aprobado | «Recibe correo real de Internet para el dominio de pruebas», con identificadores y registros | Que está listo para una empresa |
| **N4. Producción empresarial** | Operación continua para una organización | Infraestructura gestionada | Solo con disponibilidad medida, monitorización, copias, respuesta a incidentes y auditoría externa | — |

### 3.1 Criterios para pasar de nivel

| De → a | Criterios objetivos (todos) |
|---|---|
| — → N1 | Ubuntu instalado y registrado en la bitácora; DP-SMTP-01 a 04 decididas; código revisado |
| N1 → N2 | Pruebas P-SMTP, P-SEQ, P-RELAY, P-PERS, P-RET, P-LIB, P-INT y P-DUP superadas con la evidencia de `05` §3; procedimiento escrito y ejecutado dos veces desde cero; ningún hallazgo de severidad alta abierto |
| N2 → N3 | P-TLS, P-SMUG, P-LIM y P-MIME superadas; revisión de seguridad independiente; IP pública y puerto 25 confirmados con el ISP o el proveedor; **aprobación expresa** del estudiante para cambiar el MX; plan de reversión al entorno A probado |
| N3 → N4 | Fuera del alcance de la tesis. Requiere disponibilidad, monitorización, copias, gestión de vulnerabilidades y soporte. **No se propone.** |

## 4. Alcance recomendado para la tesis (no decidido)

- **Objetivo realista:** N2, demostración académica reproducible. Además, el entorno A se conserva como evidencia de integración con infraestructura real.
- **N3:** solo si las condiciones de red lo permiten. La laptop doméstica probablemente no tiene el puerto 25 alcanzable (`ARQUITECTURA/02` §2.2).
- **Fuera de alcance propuesto:**
  - entrega saliente hacia Internet, porque la entregabilidad es muy costosa y no la exige el caso;
  - envío autenticado (MSA);
  - IMAP propio;
  - alta disponibilidad.

**DECISIÓN PENDIENTE (DP-SMTP-09).**

## 5. Trazabilidad con el objetivo del proyecto

El título exige un «servicio de entrada de correo electrónico». Un receptor SMTP con análisis, retención, liberación y trazabilidad **cubre la entrada**. La entrega saliente y los buzones son medios para demostrar la liberación, no fines del proyecto. Esta interpretación es una **propuesta**: si el panel o el tutor exigen otra, hay que registrarla en `docs/academico/`, con confirmación del estudiante.
