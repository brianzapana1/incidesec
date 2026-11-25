# 20 — F7: STARTTLS, SPF, DKIM y DMARC

> **ESTADO (2026-11-25):** **IMPLEMENTADO** y **PROBADO EN WINDOWS** (`mvn -B -ntp verify`: 177 correctas, 0 fallos, 1 omitida; JAR `incidesec-smtp-0.7.0-F7.jar`: `escenarios_f5_f7.py` 8/8 con certificado de laboratorio y zona DNS de laboratorio; regresión `escenarios_f2_f4.py` 9/9). **PENDIENTE DE UBUNTU.** DNS solo de **laboratorio** (`ResolutorDns.Zona`); el resolutor del sistema (`ResolutorDns.Jndi`) está implementado pero **NO VALIDADO**. Sin dependencias nuevas: JSSE, `java.security` y JNDI DNS del JDK 21. **No** es conformidad normativa completa (§7).

Normas consultadas el 2026-11-25 en el RFC Editor (ver `docs_maestra/REFERENCIAS_TECNICAS.md`): RFC 3207, 8996, 7208, 6376, 8301, 8463, 8601 y **RFC 9989** (DMARC vigente; sustituye a RFC 7489 y RFC 9091). RFC 9990 y 9991 (informes) quedan fuera de alcance.

## 1. Conceptos

- **TLS** (sencillo): un túnel cifrado entre dos programas. **Técnico:** protocolo que da confidencialidad, integridad y autenticación del servidor mediante un **handshake** (negociación de versión, suite y claves) y un **certificado** X.509 firmado por una autoridad (**PKI**). **KeyStore**: almacén de la clave privada y el certificado propios (aquí PKCS12 creado con `keytool`). **TrustStore**: almacén de las autoridades en las que se confía.
- **STARTTLS** (RFC 3207): la conexión SMTP empieza en claro y, tras `STARTTLS` → `220`, el MISMO socket se convierte en TLS. **Oportunista** = solo si el cliente lo pide; **obligatorio** (`--tls-obligatorio=true`) = `530` a MAIL sin TLS. Cifrar el enlace **no** es cifrado extremo a extremo: el servidor ve el contenido.
- **SPF** (RFC 7208): el dueño de un dominio publica en DNS qué IP pueden enviar con ese dominio en MAIL FROM. **DKIM** (RFC 6376): firma digital de cabeceras y cuerpo con una clave cuyo público está en DNS (`selector._domainkey.dominio`); la **canonicalización** (simple o relaxed) fija qué cambios tolera. **DMARC** (RFC 9989): exige que SPF o DKIM pasen con un dominio **alineado** con el del `From:` visible, y publica la política del dueño (`p=none|quarantine|reject`).
- **Alineación**: estricta = mismo dominio; relajada = mismo **dominio organizacional**, que RFC 9989 obtiene con el **DNS Tree Walk** (consultas `_dmarc.` subiendo etiquetas, máximo 8), no con una lista de sufijos ni «las dos últimas etiquetas».

## 2. Arquitectura

| Archivo | Responsabilidad |
|---|---|
| `red/ContextoTls.java` | carga PKCS12 (clave por `INCIDESEC_SMTP_TLS_CLAVE`), exige una sola clave y certificado vigente, `SSLContext` de JSSE |
| `sesion/SesionSmtp.starttls` | anuncio en EHLO, `220`, `SSLSocket` sobre el socket, TLS 1.2/1.3, reinicio a SALUDO, rechazo de texto tras STARTTLS |
| `protocolo/LectorLineas.pendientes` | detecta octetos en claro ya recibidos tras STARTTLS |
| `recepcion/Sobre.tls` | protocolo y suite de la transacción → `autenticacion.tls` |
| `autenticacion/ResolutorDns.java` | interfaz DNS; `Zona` (laboratorio) y `Jndi` (sistema, no validado) |
| `autenticacion/Spf.java` | `check_host()` completo con macros y límites |
| `autenticacion/Dkim.java` | verificación RSA-SHA256 y Ed25519-SHA256 |
| `autenticacion/Dmarc.java` | tree walk, organizacional, política, alineación, `t=y` |
| `autenticacion/Autenticador.java` | orquesta y produce `autenticacion.*`; cabecera `Authentication-Results` |
| `politicas/*` | condiciones `spf`/`dkim`/`dmarc` evaluables solo con autenticación activa |
| `entrega/EntregaMaildir` | `with ESMTPS`, `Authentication-Results` propio, neutraliza los falsificados |

Opciones: `--tls-almacen=<p12>`, `--tls-obligatorio=true`, `--dns-zona=<archivo>` o `--dns-sistema=true`.

## 3. STARTTLS

```mermaid
sequenceDiagram
    participant C as Cliente
    participant S as SesionSmtp
    C->>S: EHLO cliente.test
    S-->>C: 250-SIZE / 250-STARTTLS / 250 ENHANCEDSTATUSCODES
    C->>S: STARTTLS
    alt hay texto en claro detrás (inyección)
        S-->>C: 554 5.5.1 Error: data after STARTTLS (cierre)
    else
        S-->>C: 220 2.0.0 Ready to start TLS
        C->>S: ClientHello … (handshake JSSE, TLS 1.2/1.3)
        alt handshake falla
            S--xC: cierre (nunca vuelve a texto plano)
        else
            Note over S: helo=null, estado SALUDO, LectorLineas nuevo
            C->>S: EHLO cliente.test (sin STARTTLS en la lista)
        end
    end
```

```mermaid
stateDiagram-v2
    [*] --> SALUDO_CLARO
    SALUDO_CLARO --> LISTO_CLARO: EHLO
    LISTO_CLARO --> TLS_SALUDO: STARTTLS + handshake OK
    SALUDO_CLARO --> TLS_SALUDO: STARTTLS + handshake OK
    LISTO_CLARO --> CERRADA: handshake fallido / datos tras STARTTLS
    TLS_SALUDO --> TLS_LISTO: EHLO (obligatorio de nuevo)
    TLS_LISTO --> TLS_TRANSACCION: MAIL (530 si obligatorio y sin TLS)
    TLS_TRANSACCION --> TLS_LISTO: DATA . / RSET
    TLS_LISTO --> TLS_LISTO: STARTTLS → 503 TLS already active
```

Certificados de laboratorio: `keytool -genkeypair -keyalg EC -groupname secp256r1 -dname CN=smtp.lab.invalid -ext SAN=dns:smtp.lab.invalid -validity 2 -storetype PKCS12`, en carpeta 0700, archivo 0600, contraseña aleatoria en una variable de entorno, borrado al final (`validar-f5-f7-ubuntu.sh` paso 4). Ningún certificado ni clave entra en Git. No se pidió ningún certificado público.

## 4. SPF, DKIM y DMARC

```mermaid
flowchart TD
    D[DATA completo en tmp/] --> A[Autenticador.evaluar con IP del socket, MAIL FROM, HELO]
    A --> SPF[Spf.evaluar: TXT v=spf1 del dominio de MAIL FROM o postmaster@HELO]
    A --> DK[Dkim.verificar: cada DKIM-Signature, clave s._domainkey.d]
    SPF --> DM[Dmarc.evaluar: From único, tree walk, alineación]
    DK --> DM
    DM --> P[Politica.evaluar con spf/dkim/dmarc]
    P -->|RECHAZAR| R550[550]
    P -->|DIFERIR| R451[451]
    P -->|ENTREGAR/ADVERTIR/RETENER| E[estado con autenticacion.* y 250]
```

- **SPF**: mecanismos `all, include, a, mx, ptr, ip4, ip6, exists`; `redirect`; macros `%{s l o d i v h r}` con dígitos, `r` y delimitadores (`p` = `unknown`, `c`/`t` solo en `exp`); límites 10 consultas y 2 búsquedas vacías (PERMERROR); `include` sin registro = PERMERROR; IPv4 mapeada en IPv6 se trata como IPv4; dominio no válido = NONE. Identidad: MAIL FROM o `postmaster@HELO` si está vacío; HELO también se evalúa aparte (informativo). **Loopback no es una IP de Internet**: en el laboratorio la zona autoriza `127.0.0.1` para simular un remitente legítimo.
- **DKIM**: hasta 5 firmas; `v=1`; `a=rsa-sha256` (≥ 1024 bits) o `ed25519-sha256`; `rsa-sha1` rechazado (RFC 8301); `h=` debe incluir `from`; selección de cabeceras de abajo arriba; `b=` vaciado en la propia firma; `bh` comparado en tiempo constante; clave `p=` vacía = revocada; `x=` caducada; `i=` dentro de `d=`; **`l=` no admitido** (política local más estricta). DNS temporal = TEMPERROR. Se verifica sobre el **original** guardado.
- **DMARC**: un único `From` con un único dominio (si no, PERMERROR); tree walk; `v=DMARC1` primera y exacta; varios registros = se descartan; `p` ausente = none; `p`/`sp`/`np` inválidos: con `rua` se actúa como none, sin `rua` no hay DMARC; `psd=y/n`; `np` para dominios inexistentes; `adkim`/`aspf`; SPF solo con MAIL FROM (RFC 9989 §4.4.2); `t=y` rebaja la disposición. Resultado: PASS, FAIL, NONE, TEMPERROR, PERMERROR. **Política publicada ≠ resultado ≠ acción local**: la acción la decide la política de IncideSec (p. ej. `dmarc=FAIL → RECHAZAR`).

```mermaid
flowchart LR
    F[From: a@correo.ejemplo.test] --> T1[_dmarc.correo.ejemplo.test: no]
    T1 --> T2[_dmarc.ejemplo.test: v=DMARC1; p=reject]
    T2 --> T3[_dmarc.test: no]
    T3 --> O[organizacional = ejemplo.test (el de menos etiquetas hallado)]
    O --> AL{DKIM d=ejemplo.test PASS?}
    AL -->|relajada: mismo organizacional| PASS
    AL -->|estricta: correo.ejemplo.test ≠ ejemplo.test| FAIL
```

## 5. Integración con políticas y evidencia

- Condiciones `spf`, `dkim`, `dmarc` con valores `PASS|FAIL|SOFTFAIL|NEUTRAL|NONE|TEMPERROR|PERMERROR`. Solo se aceptan si el servidor arranca con `--dns-zona` o `--dns-sistema` (archivo local) o, en IncideSec, con autenticación activa (`PoliticasRemotas(..., true)`); si no, FALLIDO `CONDICION_NO_EVALUABLE`. Sin resultado, la condición **no se cumple** (nunca equivale a PASS).
- Atributos del estado: `autenticacion.spf`, `.spf.dominio`, `.spf.motivo`, `.spf.helo`, `.dkim`, `.dkim.firmas` (`d= s= RESULTADO MOTIVO`), `.dmarc`, `.dmarc.dominio`, `.dmarc.organizacional`, `.dmarc.politica`, `.dmarc.disposicion`, `.dmarc.motivo`, `.instante`, `.tls`. Los eventos F5 llevan `resultadoSpf/Dkim/Dmarc` solo si se evaluaron.
- Copia entregada: `Authentication-Results: <servidor>; spf=…; dkim=…; dmarc=…` (RFC 8601) y `Received … with ESMTPS`. Un `Authentication-Results` que ya traía el mensaje con nuestro authserv-id se renombra a `X-IncideSec-AR-Externo` en la copia (RFC 8601 §5); el original no se toca. Nunca se lee un `Authentication-Results` del remitente como resultado propio.
- Los fallos DNS solo cuestan tiempo dentro del DATA (cada consulta JNDI con 3 s); la política puede DIFERIR (`spf=TEMPERROR`) en vez de aceptar sin verificar.

## 6. Pruebas

| Prueba | Qué comprueba |
|---|---|
| F7-SPF-01 | pass, fail, softfail, neutral, none, permerror (dos registros), temperror, dominio no válido |
| F7-SPF-02 | include, a/24, mx, redirect, exists con `%{ir}.%{v}`, ip6, IPv4 mapeada |
| F7-SPF-03 | > 10 consultas, > 2 vacías, include sin registro, mecanismo desconocido |
| F7-SPF-04 | MAIL FROM vacío → postmaster@HELO; HELO aparte; loopback de laboratorio |
| F7-DKIM-01 | vector de RFC 6376 §3.4.5 (relaxed y simple) y cuerpo vacío |
| F7-DKIM-02 | RSA-2048 y Ed25519 válidas; cuerpo y cabecera alterados; tolerancia relaxed |
| F7-DKIM-03 | clave revocada, rsa-sha1, clave de 512 bits, `l=`, sin From en `h=`, caducada, DNS temporal |
| F7-DMARC-01 | relajada por tree walk, estricta, SPF pass no alineado = FAIL, sin registro |
| F7-DMARC-02 | From repetido o con dos dominios, temperror, `t=y`, `v=` no primera, `p` inválido, `psd=y`, `np` |
| F7-POL-01 | política `dmarc=FAIL` solo con autenticación; 550 a suplantado; atributos; `Authentication-Results`; AR falsificado neutralizado; política remota con `dmarc` CONFIRMADA |
| F7-POL-02 | condición sin resultado no se cumple; TEMPERROR ≠ PASS |
| F7-TLS-01 | anuncio, 530 sin TLS, handshake con certificado de laboratorio, 503 a MAIL sin EHLO tras TLS, sin STARTTLS dentro de TLS, transacción cifrada, `autenticacion.tls`, 503 a STARTTLS repetido |
| F7-TLS-02 | certificado no confiable (cliente aborta), inyección tras STARTTLS → 554 y cierre, handshake inválido → sin respuesta SMTP en claro |
| F7-TLS-03 | contraseña errónea, almacén ausente, sin TLS configurado → 502 |

Vectores: el de canonicalización es de la norma; las firmas se generan en la prueba con claves nuevas (no hay vector criptográfico fijo de RFC 8463 en el repositorio: pendiente, §7).

## 7. Grado real de conformidad (sin exagerar)

| Norma | Implementado | No implementado / límites |
|---|---|---|
| RFC 3207 | STARTTLS, reinicio de estado, sin anuncio tras TLS, 530 obligatorio, rechazo de texto tras STARTTLS | sin autenticación de cliente; sin política MTA-STS/DANE (no aplica a un receptor de laboratorio) |
| RFC 7208 | `check_host` completo, macros, límites | `exp=` no se evalúa (solo explica); `%{p}` = `unknown`; sin `Received-SPF` |
| RFC 6376 / 8301 / 8463 | verificación de firmas | no firma; `l=` rechazado por política local; sin vector fijo de RFC 8463 |
| RFC 9989 | tree walk, organizacional, `psd`, `sp`/`np`, `t`, alineación, resultados | sin informes (RFC 9990/9991); sin «MAY» de From múltiples (se trata como PERMERROR) |
| RFC 8601 | `Authentication-Results` propio y neutralización | sin `reason`/`policy` adicionales |
| DNS | `Zona` de laboratorio validada | `Jndi` sin validar; sin DNSSEC |

## 8. Explicación oral (≈ 1 minuto)

«F7 añade dos cosas distintas. STARTTLS cifra el tramo entre el cliente y nuestro servidor con JSSE del JDK; si el handshake falla se corta, nunca seguimos en claro, y cualquier texto que el cliente mande pegado a STARTTLS se rechaza para evitar inyecciones. Y SPF, DKIM y DMARC comprueban quién envía: SPF mira si la IP está autorizada para el dominio de MAIL FROM, DKIM verifica una firma digital del mensaje original y DMARC exige que alguno de los dos pase con un dominio alineado con el From que ve el usuario, usando el método de RFC 9989 para hallar el dominio organizacional. El resultado no decide solo: lo usa la política de IncideSec, y un error temporal nunca cuenta como aprobado.»

## 9. Preguntas de defensa

1. **¿Por qué SPF pass no basta para DMARC?** Porque SPF valida el MAIL FROM, que puede ser de otro dominio que el `From:` visible; DMARC exige alineación.
2. **¿Por qué no «las dos últimas etiquetas» para el dominio organizacional?** Falla con `co.uk`, `gob.bo` y similares; RFC 9989 lo resuelve con el tree walk sobre registros `_dmarc`.
3. **¿Qué impide un ataque de degradación a texto plano?** Con `--tls-obligatorio` no se acepta MAIL sin TLS; sin él, STARTTLS es oportunista y un MITM puede quitar el anuncio: es una limitación conocida del SMTP oportunista.
4. **¿Por qué se rechaza `l=` si la norma lo permite?** Porque permite añadir contenido no firmado al final de un mensaje con firma válida.
5. **¿Se confía en el `Authentication-Results` del mensaje?** No; se calcula el propio y el ajeno con nuestro nombre se neutraliza en la copia.

**Errores a evitar:** «TLS = extremo a extremo»; «DMARC pass = remitente legítimo seguro» (prueba autorización del dominio, no intención); «DNS de laboratorio = DNS real validado».
