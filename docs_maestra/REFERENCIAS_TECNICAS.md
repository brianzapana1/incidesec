# Registro de referencias técnicas de IncideSec

Creado: 2026-11-25. Registro **único y centralizado** de las referencias técnicas, normativas y bibliográficas usadas en auditorías, desarrollo, documentación y pruebas. Solo lo actualiza el coordinador (agente principal); los subagentes le entregan sus referencias. No se duplica en otros documentos: estos enlazan aquí por identificador (`REF-…`).

`docs/academico/REFERENCIA_ACADEMICA_INCIDESEC.md` es otra cosa (referencia académica del proyecto, cambia solo por decisión del estudiante) y no se modifica desde aquí.

## 1. Reglas del registro

- **Estado de consulta:**
  - `VERIFICADA`: los metadatos (título, autores, fecha, estado, relaciones) se leyeron en la fuente oficial en la fecha indicada.
  - `CANDIDATA`: pertinente, pero sus metadatos no se leyeron todavía en la fuente oficial en esta sesión. No se cita en el documento universitario hasta pasar a `VERIFICADA`.
- **DOI de los RFC:** el RFC Editor asigna a cada RFC el DOI `10.17487/RFCnnnn`. En la consulta del 2026-11-25 el texto leído de las páginas `info` **no mostró el DOI**; el de RFC 9989 lo aportó el estudiante. Antes de citar, comprobarlo en la página del RFC (pie «DOI»). Se marca `DOI (patrón, comprobar)`.
- **Erratas:** «no consultadas» significa que no se abrió la pestaña de erratas; **no** equivale a «sin erratas».
- **Higiene de enlaces:** solo URL canónicas `https://`, sin parámetros de seguimiento (`utm_*`), sin rutas `file:///`, `AppData`, rutas locales de Windows, tokens ni credenciales.
- No se inventan autores, fechas, DOI ni páginas. Una referencia solo figura como «usada» si fundamenta una decisión, código o prueba concretos.

## 2. Normas IETF (RFC) — VERIFICADAS el 2026-11-25

Fuente: `https://www.rfc-editor.org/info/rfcNNNN` (26 páginas, HTTP 200). Erratas: no consultadas.

| ID | RFC | Título oficial | Autores | Fecha | Estado | Obsoletes | Actualizado por |
|---|---|---|---|---|---|---|---|
| REF-RFC5321 | 5321 | Simple Mail Transfer Protocol | J. Klensin | octubre 2008 | Draft Standard | RFC 2821 | RFC 7504 |
| REF-RFC5322 | 5322 | Internet Message Format | P. Resnick, Ed. | octubre 2008 | Draft Standard | RFC 2822 | RFC 6854 |
| REF-RFC3207 | 3207 | SMTP Service Extension for Secure SMTP over Transport Layer Security | P. Hoffman | febrero 2002 | Proposed Standard | RFC 2487 | RFC 7817 |
| REF-RFC1870 | 1870 | SMTP Service Extension for Message Size Declaration | J. Klensin; N. Freed; K. Moore | noviembre 1995 | Internet Standard | RFC 1653 | — |
| REF-RFC2034 | 2034 | SMTP Service Extension for Returning Enhanced Error Codes | N. Freed | octubre 1996 | Proposed Standard | — | — |
| REF-RFC3463 | 3463 | Enhanced Mail System Status Codes | G. Vaudreuil | enero 2003 | Draft Standard | RFC 1893 | RFC 3886, 4468, 4865, 4954, 5248 |
| REF-RFC2606 | 2606 | Reserved Top Level DNS Names | D. Eastlake 3rd; A. Panitz | junio 1999 | Best Current Practice | — | RFC 6761 |
| REF-RFC6761 | 6761 | Special-Use Domain Names | S. Cheshire; M. Krochmal | febrero 2013 | Proposed Standard | — | — |
| REF-RFC2045 | 2045 | MIME Part One: Format of Internet Message Bodies | N. Freed; N. Borenstein | noviembre 1996 | Draft Standard | RFC 1521, 1522, 1590 | RFC 2184, 2231, 5335, 6532 |
| REF-RFC2046 | 2046 | MIME Part Two: Media Types | N. Freed; N. Borenstein | noviembre 1996 | Draft Standard | RFC 1521, 1522, 1590 | RFC 2646, 3798, 5147, 6657, 8098 |
| REF-RFC2047 | 2047 | MIME Part Three: Message Header Extensions for Non-ASCII Text | K. Moore | noviembre 1996 | Draft Standard | RFC 1521, 1522, 1590 | RFC 2184, 2231 |
| REF-RFC2231 | 2231 | MIME Parameter Value and Encoded Word Extensions: Character Sets, Languages, and Continuations | N. Freed; K. Moore | noviembre 1997 | Proposed Standard | RFC 2184 | — |
| REF-RFC7208 | 7208 | Sender Policy Framework (SPF) for Authorizing Use of Domains in Email, Version 1 | S. Kitterman | abril 2014 | Proposed Standard | RFC 4408 | RFC 7372, 8553, 8616 |
| REF-RFC6376 | 6376 | DomainKeys Identified Mail (DKIM) Signatures | D. Crocker, Ed.; T. Hansen, Ed.; M. Kucherawy, Ed. | septiembre 2011 | Internet Standard | RFC 4871, 5672 | RFC 8301, 8463, 8553, 8616 |
| REF-RFC8301 | 8301 | Cryptographic Algorithm and Key Usage Update to DomainKeys Identified Mail (DKIM) | S. Kitterman | enero 2018 | Proposed Standard | — (actualiza RFC 6376) | — |
| REF-RFC8463 | 8463 | A New Cryptographic Signature Method for DomainKeys Identified Mail (DKIM) | J. Levine | septiembre 2018 | Proposed Standard | — (actualiza RFC 6376) | — |
| REF-RFC8601 | 8601 | Message Header Field for Indicating Message Authentication Status | M. Kucherawy | mayo 2019 | Proposed Standard | RFC 7601 | — |
| REF-RFC9989 | 9989 | Domain-Based Message Authentication, Reporting, and Conformance (DMARC) | T. Herr, Ed.; J. Levine, Ed. | mayo 2026 | Proposed Standard | **RFC 7489, RFC 9091** | — |
| REF-RFC9990 | 9990 | Domain-Based Message Authentication, Reporting, and Conformance (DMARC) Aggregate Reporting | A. Brotman, Ed. | mayo 2026 | Proposed Standard | RFC 7489 | — |
| REF-RFC9991 | 9991 | Domain-Based Message Authentication, Reporting, and Conformance (DMARC) Failure Reporting | S. Jones, Ed.; A. Vesely, Ed. | mayo 2026 | Proposed Standard | RFC 7489 (actualiza RFC 6591) | — |
| REF-RFC7489 | 7489 | Domain-based Message Authentication, Reporting, and Conformance (DMARC) | M. Kucherawy, Ed.; E. Zwicky, Ed. | marzo 2015 | Informational — **OBSOLETO** por RFC 9989, 9990, 9991 | — | — |
| REF-RFC9091 | 9091 | Experimental DMARC Extension for Public Suffix Domains | S. Kitterman; T. Wicinski, Ed. | julio 2021 | Experimental — **OBSOLETO** por RFC 9989 | — | — |
| REF-RFC8314 | 8314 | Cleartext Considered Obsolete: Use of TLS for Email Submission and Access | K. Moore; C. Newman | enero 2018 | Proposed Standard | — | RFC 8997 |
| REF-RFC8996 | 8996 | Deprecating TLS 1.0 and TLS 1.1 | K. Moriarty; S. Farrell | marzo 2021 | Best Current Practice | — | — |
| REF-RFC5598 | 5598 | Internet Mail Architecture | D. Crocker | julio 2009 | Informational | — | — |
| REF-RFC8616 | 8616 | Email Authentication for Internationalized Mail | J. Levine | junio 2019 | Proposed Standard | — (actualiza RFC 6376, 7208, 7489) | — |

Vigencia comprobada: RFC 5321, 5322, 6376 y 7208 **no** están obsoletos (solo actualizados). DMARC vigente = **RFC 9989** (no RFC 7489).

URL canónica de cada uno: `https://www.rfc-editor.org/rfc/rfcNNNN.html` (texto) y `https://www.rfc-editor.org/info/rfcNNNN` (ficha).

### 2.1 Forma APA 7 (plantilla verificada en sus metadatos)

> Herr, T. (Ed.), & Levine, J. (Ed.). (2026). *Domain-based message authentication, reporting, and conformance (DMARC)* (RFC 9989). RFC Editor. https://doi.org/10.17487/RFC9989

> Klensin, J. (2008). *Simple mail transfer protocol* (RFC 5321). RFC Editor. https://doi.org/10.17487/RFC5321

> Kitterman, S. (2014). *Sender policy framework (SPF) for authorizing use of domains in email, version 1* (RFC 7208). RFC Editor. https://doi.org/10.17487/RFC7208

> Crocker, D. (Ed.), Hansen, T. (Ed.), & Kucherawy, M. (Ed.). (2011). *DomainKeys identified mail (DKIM) signatures* (RFC 6376). RFC Editor. https://doi.org/10.17487/RFC6376

> Hoffman, P. (2002). *SMTP service extension for secure SMTP over transport layer security* (RFC 3207). RFC Editor. https://doi.org/10.17487/RFC3207

El resto sigue el mismo patrón con los datos de la tabla. El DOI se comprueba en la página antes de entregar (ver §1).

## 3. Documentación de plataforma — CANDIDATAS (metadatos no leídos aún en la fuente)

| ID | Institución | Título | URL canónica | Uso previsto |
|---|---|---|---|---|
| REF-JDK21-API | Oracle | Java SE 21 & JDK 21 API Specification | https://docs.oracle.com/en/java/javase/21/docs/api/ | `FileChannel`, `FileLock`, `Files.move(ATOMIC_MOVE)`, `HttpClient`, `SSLSocket`, `KeyStore`, `Signature`, `Runtime.addShutdownHook` |
| REF-JSSE21 | Oracle | Java Secure Socket Extension (JSSE) Reference Guide, Java SE 21 | https://docs.oracle.com/en/java/javase/21/security/java-secure-socket-extension-jsse-reference-guide.html | STARTTLS con `SSLSocketFactory.createSocket(Socket, …, autoClose)` (F7) |
| REF-JNDI-DNS | Oracle | JNDI DNS Service Provider (módulo `jdk.naming.dns`) | https://docs.oracle.com/en/java/javase/21/docs/api/jdk.naming.dns/module-summary.html | Consultas TXT para SPF, DKIM y DMARC sin dependencias (F7) |
| REF-KEYTOOL21 | Oracle | keytool, Java SE 21 Tools Reference | https://docs.oracle.com/en/java/javase/21/docs/specs/man/keytool.html | Certificados de laboratorio (F7) |
| REF-LINUX-FSYNC | Linux man-pages | fsync(2) | https://man7.org/linux/man-pages/man2/fsync.2.html | Durabilidad de archivo y directorio (F2, F5, F6) |
| REF-LINUX-RENAME | Linux man-pages | rename(2) | https://man7.org/linux/man-pages/man2/rename.2.html | Publicación atómica (F2, F5, F6) |
| REF-MAVEN-SUREFIRE | Apache Software Foundation | Maven Surefire Plugin | https://maven.apache.org/surefire/maven-surefire-plugin/ | Ejecución de pruebas |
| REF-PY-SMTPLIB | Python Software Foundation | smtplib — SMTP protocol client | https://docs.python.org/3/library/smtplib.html | Guiones de escenarios |
| REF-PY-SOCKET | Python Software Foundation | socket — Low-level networking interface | https://docs.python.org/3/library/socket.html | Prueba de *smuggling* |
| REF-GIT-LOG | Git | git-log documentation | https://git-scm.com/docs/git-log | Verificación de autoría |
| REF-CC-ATTRIB | Anthropic | Claude Code settings reference (attribution) | https://code.claude.com/docs/en/settings | `attribution.commit` en `.claude/settings.json` |
| REF-AZURE-SMTP | Microsoft | Troubleshoot outbound SMTP connectivity issues in Azure (Microsoft Learn) | https://learn.microsoft.com/en-us/troubleshoot/azure/virtual-network/troubleshoot-outbound-smtp-connectivity | F9: la restricción del TCP 25 **saliente** depende de la suscripción; no dice nada del entrante (doc 24 §2.2). URL aportada por el propietario como verificada el 2026-11-25; Claude no la reconsultó |
| REF-CF-EMAIL | Cloudflare | DNS troubleshooting: email issues | https://developers.cloudflare.com/dns/troubleshooting/email-issues/ | F9: el MX debe apuntar a un registro DNS-only, porque el proxy no transporta SMTP (doc 24 §1). Igual que la anterior: aportada por el propietario, no reconsultada |
| REF-SKLEARN-LINSVC | scikit-learn | sklearn.svm.LinearSVC (1.5) | https://scikit-learn.org/1.5/modules/generated/sklearn.svm.LinearSVC.html | IA 1: `decision_function` devuelve márgenes, no probabilidades (`docs/ia/CLASIFICADOR_CORREO_CASCADA.md`) |
| REF-SKLEARN-TFIDF | scikit-learn | sklearn.feature_extraction.text.TfidfVectorizer (1.5) | https://scikit-learn.org/1.5/modules/generated/sklearn.feature_extraction.text.TfidfVectorizer.html | IA 1: el vectorizador se ajusta solo con train |
| REF-OWASP-LLM01 | OWASP | OWASP Top 10 for LLM Applications 2025: LLM01 Prompt Injection | https://genai.owasp.org/llmrisk/llm01-prompt-injection/ | IA 2: el correo entra como dato no confiable delimitado, sin herramientas y con salida validada por esquema (`EvaluadorCorreoLlm`) |
| REF-PG18-DUMP | PostgreSQL Global Development Group | pg_dump (PostgreSQL 18) | https://www.postgresql.org/docs/18/app-pgdump.html | BD FINAL/01 generado con `--schema-only --no-owner --no-privileges` |

## 4. Trazabilidad concepto → referencia → fase → decisión

| Concepto | Referencia | Fase | Decisión / implementación | Prueba | Sección sugerida del documento |
|---|---|---|---|---|---|
| Responsabilidad tras `250` | REF-RFC5321 §4.1.1.4, §6.1 | F1, F2 | D-SMTP-F2-01: 250 solo tras compromiso durable | `PruebasCola` | Marco teórico; Arquitectura |
| Dominios reservados de laboratorio | REF-RFC2606, REF-RFC6761 | F1 | `Configuracion` exige `.invalid`, `.test`, `.example`, `.localhost` | `PruebasUnitarias` | Seguridad |
| SIZE y códigos extendidos | REF-RFC1870, REF-RFC2034, REF-RFC3463 | F1 | EHLO anuncia `SIZE` y `ENHANCEDSTATUSCODES` | `PruebasSmtp` | Marco práctico |
| MIME y nombres de adjuntos | REF-RFC2045, 2046, 2047, 2231 | F4 | `AnalizadorMensaje` | `PruebasPoliticas` | Marco práctico |
| Return-Path y Received en la entrega | REF-RFC5321 §4.4 | F6 | D-SMTP-F6-01; `EntregaMaildir.copia` | F6-ENT-01, F6-ENT-07 | Arquitectura |
| STARTTLS y versiones TLS | REF-RFC3207, REF-RFC8996, REF-JSSE21 (candidata) | F7 | D-SMTP-F7-01; `SesionSmtp.starttls`, `ContextoTls.cargar` | F7-TLS-01 a 03 | Seguridad |
| SPF | REF-RFC7208 | F7 | `Spf.evaluar`, `checkHost`, `expandir` | F7-SPF-01 a 04 | Seguridad |
| DKIM | REF-RFC6376 §3.4.5 (vector), 8301, 8463 | F7 | `Dkim.verificar` | F7-DKIM-01 a 03 | Seguridad |
| DMARC (tree walk §4.10, alineación §4.4, `t=` §4.7) | REF-RFC9989 (no RFC 7489) | F7 | `Dmarc.evaluar`, `arbol`, `organizacional` | F7-DMARC-01, 02 | Seguridad; Bibliografía |
| Authentication-Results (§2.2, §5) | REF-RFC8601 | F7 | `Autenticador.cabecera`, `EntregaMaildir.neutralizar` | F7-POL-01 | Seguridad |
| Outbox, idempotencia, al menos una vez | código y contrato del backend (`CorreoNormalizador`) | F5 | D-SMTP-F5-01 | F5-OUT-01 a 04 | Arquitectura; Pruebas |
| Atomicidad por renombrado y fsync | REF-LINUX-RENAME, REF-LINUX-FSYNC (candidatas) | F2, F5, F6 | `ColaDurable.cambiarEstado`, `EntregaMaildir.publicar` | F5-COL-01, F6-ENT-04 | Marco teórico; Validación |
| Arquitectura MTA/MDA/MUA | REF-RFC5598 | F6 | glosario de roles | — | Marco teórico |

Filas de F5–F7 completadas el 2026-11-25 con el método y la prueba exactos (`a3fcdb7`).

## 5. Historial

- 2026-11-25: creación; 26 RFC verificados en el RFC Editor; 11 referencias de plataforma registradas como CANDIDATAS.
- 2026-11-26: 6 CANDIDATAS nuevas para F8 y F9: Azure TCP 25 y Cloudflare (URL aportadas por el propietario), scikit-learn, OWASP LLM01 y pg_dump 18. Sus metadatos no se leyeron en esta sesión: siguen siendo CANDIDATAS hasta verificarlas en la fuente.
- 2026-11-25: RFC 9989 leído en sus §4.4, §4.5, §4.7, §4.8, §4.10, §5.3, §7.2 y §9.2 para implementar DMARC (citas en `18_SERVIDOR_SMTP_PROPIO/20_IMPLEMENTACION_F7_TLS_AUTENTICACION.md`). La página leída no mostró el DOI.
