# 07_INTEGRACIONES — Flujos completos

> **Único documento de flujos del bloque.** Verificado contra el código de `main` en `198693f` el 2026-11-24.
> - Los records solo transportan datos.
> - `@Valid` lo ejecuta Spring MVC.
> - «Auditoría atómica» = `AuditoriaService.registrarAtomico` o `registrarDetalle` (en la transacción del llamador); «auditoría propia» = `registrar` (`REQUIRES_NEW`, tolera fallos).
>
> **Estado:** IMPLEMENTADO y PROBADO (automatizado; ver `ARCHIVOS/12_PRUEBAS.md`). En esta tarea no se ejecutó ninguna prueba ni petición HTTP. El gateway real de Azure y el Wazuh real del laboratorio están documentados en los bloques 14 y 15; aquí solo se describe el código.

Marcas: [HTTP] petición · [JAVA] llamada interna · [SQL] PostgreSQL · [EXT] sistema externo (gateway, Wazuh, DNS).

**Dos canales de entrada:**

| Canal | Quién llama | Autenticación | Cadena de Spring Security |
|---|---|---|---|
| Sesión web | Frontend React (`fuentesApi`, `correoApi`) | Cookie de sesión opaca + `X-XSRF-TOKEN` (módulo `seguridad`) | Cadena general (`SecurityConfig`) |
| Colector | Gateway Postfix/Rspamd (adaptador Python) o un colector genérico | `X-Incidesec-Api-Key: isc_…` con ámbito | `ColectorSecurityConfig` (`@Order(1)`, `/api/ingesta/**`) |

Wazuh **no** llama a IncideSec: IncideSec lo consulta (canal saliente, I-12 a I-14).

## 0. Recorrido común del canal del colector

```mermaid
sequenceDiagram
  participant GW as Gateway / colector
  participant CF as ColectorFilter
  participant AC as AutenticadorColector
  participant LC as LimitadorColector
  participant CR as CredencialFuenteRepositorio
  participant DB as PostgreSQL
  participant AZ as AuthorizationFilter (ColectorSecurityConfig)
  participant C as Controlador
  GW->>CF: [HTTP] /api/ingesta/** + X-Incidesec-Api-Key
  alt OPTIONS
    CF-->>GW: 403 ACCESO_DENEGADO
  else POST con Transfer-Encoding o sin Content-Length
    CF-->>GW: 411 LONGITUD_REQUERIDA
  else POST mayor de 2 MiB
    CF-->>GW: 413 CUERPO_DEMASIADO_GRANDE
  end
  CF->>AC: [JAVA] autenticar(cabecera, remoteAddr)
  AC->>AC: ClaveApi.analizar (forma exacta)
  AC->>CR: [JAVA] buscarVigente(identificador)
  CR->>DB: [SQL] credenciales_fuente JOIN fuentes_integracion (activa) JOIN organizaciones (activa), ACTIVA y no vencida
  AC->>AC: ClaveApi.coincide (tiempo constante, huella ficticia si no existe)
  alt falla
    AC->>CR: organizacionYId → AuditoriaService.registrar COLECTOR_AUTENTICACION_FALLIDA (≤ 1/min)
    AC->>LC: registrarFalloIp(ip)
    AC-->>CF: 401 CLAVE_API_INVALIDA o 429 DEMASIADOS_INTENTOS
  else válida
    AC->>LC: reservarCredencial(id) (429 si > 120/min)
    AC->>CR: marcarUso (≤ 1 escritura/min)
    AC-->>CF: ContextoColector(org, fuente, credencial, ámbito)
  end
  CF->>AZ: SecurityContext con la autoridad COLECTOR_ÁMBITO
  AZ->>AZ: /correo/politicas/** → COLECTOR_POLITICAS · /correo/ordenes/** → COLECTOR_ORDENES · resto → COLECTOR_INGESTA
  AZ->>C: handler(@AuthenticationPrincipal ContextoColector) o 403
  CF->>CF: finally: clearContext()
```

| Conexión | Datos | Motivo | Respuesta y después |
|---|---|---|---|
| `ColectorFilter.doFilterInternal` → `AutenticadorColector.autenticar` | Cabecera e IP | Única fuente de la identidad de la organización y la fuente | `ContextoColector`; una `DataAccessException` → 503 `COLECTOR_NO_DISPONIBLE` |
| `AutenticadorColector` → `CredencialFuenteRepositorio.buscarVigente` | Identificador público | Todas las condiciones de vigencia en **una** consulta | `Vigente` o vacío |
| `ColectorFilter` → `AuthorizationFilter` | `ColectorAuthentication` | El ámbito decide las rutas | Handler, o 403 |

## I-01. Alta, edición, activación y desactivación de una fuente

```mermaid
sequenceDiagram
  participant FE as FuentesPage / FuenteFormDialog (fuentesApi)
  participant SEC as Cadena web (sesión + CSRF)
  participant FC as FuenteController
  participant FS as FuenteService
  participant FV as FuenteValidador / ClavesSecretas
  participant FR as FuenteRepositorio
  participant CS as CredencialSalienteRepositorio
  participant AU as AuditoriaService
  participant DB as PostgreSQL
  FE->>SEC: [HTTP] POST /api/integraciones/fuentes {tipo, clave, nombre, modo, endpointPublico, configuracion, referenciaSecreto, intervaloSegundos}
  SEC->>FC: PERM_FUENTES_GESTIONAR
  FC->>FS: [JAVA] crear(actor, req)
  FS->>FV: tipo, clave, modo, configuracion (sin verificacion/confirmacion), nombre, endpoint, referencia, intervalo (PULL: 3600 por defecto)
  FS->>FR: insertar(org, …)
  FR->>DB: [SQL] INSERT fuentes_integracion (activa=FALSE)
  alt ux_fuentes_clave_vigente
    FS-->>FE: 409 FUENTE_DUPLICADA
  end
  FS->>AU: registrarAtomico FUENTE_CREADA (TIPO, CLAVE)
  FS-->>FE: 201 FuenteResponse (tieneReferenciaSecreto, sin la referencia)
  FE->>FC: [HTTP] POST /{id}/activar
  FC->>FS: activar(actor, id)
  FS->>FR: bloquear (FOR UPDATE)
  FS->>FV: faltantesParaActivar
  opt WAZUH con V7
    FS->>CS: disponible() y activa(org, id, INDEXER)
  end
  alt faltan datos
    FS-->>FE: 409 FUENTE_INCOMPLETA + motivos
  else completa
    FS->>FR: fijarActiva(true)
    FS->>AU: FUENTE_ACTIVADA
    FS-->>FE: 200
  end
```

| Conexión | Datos | Motivo | Respuesta y después |
|---|---|---|---|
| `fuentesApi.crear` → `FuenteController.crear` | `CrearFuenteRequest` | Registrar un origen autorizado | 201; la fuente nace **inactiva** |
| `FuenteService.crear` → `FuenteValidador.configuracion` | Árbol JSON | Solo una configuración no secreta con el esquema cerrado del tipo | 400 `FUENTE_INVALIDA` o el texto validado |
| `FuenteService.actualizar` → `FuenteRepositorio.bloquear` | Org e id | Una fuente activa no se edita | 409 `FUENTE_ACTIVA` |
| `FuenteService.desactivar` → `FuenteRepositorio.fijarActiva(false)` | — | Cortar la ingesta | La prueba `verificacion` **se conserva** (6B) |

**Otros:** `GET /api/integraciones/fuentes` (`listar`, con el último sondeo de cada fuente Wazuh desde `eventos_auditoria`), `GET /capacidades`, `GET /{id}` (sin uso en el frontend).

## I-02. Credencial del colector: emisión, rotación y revocación

```mermaid
sequenceDiagram
  participant FE as CredencialesGatewayDialog (fuentesApi)
  participant CC as CredencialFuenteController
  participant CS as CredencialFuenteService
  participant PA as PoliticaAutenticacionService (seguridad)
  participant FR as FuenteRepositorio
  participant CR as CredencialFuenteRepositorio
  participant K as ClaveApi
  participant DB as PostgreSQL
  FE->>CC: [HTTP] POST /api/integraciones/fuentes/{f}/credenciales {passwordActual, expiraEnDias, ambito}
  CC->>CS: crear(actor, f, pwd, días, ámbito, autoridades de Authentication)
  CS->>CS: ámbito válido, POLITICAS exige CORREO_POLITICAS_PUBLICAR, ORDENES exige CORREO_LIBERAR_APROBAR (403)
  CS->>PA: reautenticar(actor, pwd, CREAR_CREDENCIAL_FUENTE)
  CS->>FR: bloquear(org, f) y modo PUSH (409 FUENTE_NO_PUSH)
  CS->>CR: contarVigentes(org, f, ámbito)
  alt CORREO con una vigente de ese ámbito
    CS-->>FE: 409 GATEWAY_YA_REGISTRADO
  end
  CS->>K: generar() → identificador, secreto de 256 bits, SHA-256
  CS->>CR: insertar(…, huella, …, ámbito)
  CR->>DB: [SQL] INSERT credenciales_fuente
  CS->>DB: [SQL] eventos_auditoria CREDENCIAL_FUENTE_CREADA (sin secreto)
  CS-->>FE: 201 CredencialCreada {claveApi: isc_ID.SECRETO} (una sola vez)
  Note over FE: el operador copia la clave al adaptador del gateway
  FE->>CC: [HTTP] POST …/{id}/rotar {passwordActual, solapamientoHoras, expiraEnDias}
  CC->>CS: rotar → clave nueva del mismo ámbito, la anterior vence en N h (0 = revocada)
```

| Conexión | Datos | Motivo | Respuesta y después |
|---|---|---|---|
| `CredencialFuenteService.crear` → `PoliticaAutenticacionService.reautenticar` | Contraseña actual | Operación sensible | 401 o 403 si falla (módulo `seguridad`) |
| `emitir` → `CredencialFuenteRepositorio.insertar` | **Solo la huella** | La base nunca tiene el secreto | El id |
| Rotar → `acotarExpiracion` | Ahora + horas | Solapamiento sin cortar el servicio | La anterior deja de valer sola |
| Revocar → `revocar` | Id | Corte inmediato | El siguiente uso → 401 (I-00) |

## I-03. Ingesta genérica (`POST /api/ingesta/eventos`)

```mermaid
sequenceDiagram
  participant COL as Colector API (clave INGESTA)
  participant IC as IngestaController
  participant IS as IngestaService
  participant NS as NormalizadorSenal
  participant FR as FuenteRepositorio
  participant IR as IngestaRepositorio
  participant DB as PostgreSQL
  COL->>IC: [HTTP] LoteRequest {idempotenciaClave, eventos[1..100]}
  IC->>IS: ingerir(colector.contexto(), lote)  (@Transactional)
  IS->>FR: compartir(org, fuente) FOR SHARE, activa y tipo API
  alt no
    IS-->>COL: 403 FUENTE_NO_AUTORIZADA (el mismo para cualquier causa)
  end
  IS->>IR: iniciar(org, fuente, clave)
  IR->>DB: [SQL] INSERT ejecuciones_ingesta ON CONFLICT DO NOTHING
  alt clave ya usada
    IS->>IR: porIdempotencia → resultado guardado
    IS-->>COL: 200 repetida=true
  end
  loop cada evento
    IS->>NS: normalizar (códigos fijos, redacción de nombres secretos, ≤ 16 KiB)
    IS->>IR: insertarSiNueva
    IR->>DB: [SQL] INSERT senales … ON CONFLICT (ux_senales_externas) DO NOTHING RETURNING id
  end
  IS->>IR: finalizar(estado COMPLETADA, PARCIAL o FALLIDA, conteos)
  IS->>DB: [SQL] eventos_auditoria INGESTA_REGISTRADA (actor NULL)
  IS-->>COL: 200 IngestaResponse (resultado por evento)
```

| Conexión | Datos | Motivo | Respuesta y después |
|---|---|---|---|
| `IngestaService.procesarLote` → `FuenteRepositorio.compartir` | Org y fuente **de la clave** | Comprobar en la base que la fuente sigue activa; `FOR SHARE` coordina con la desactivación | 403 o la fila |
| → `IngestaRepositorio.iniciar` | Clave de idempotencia | Lote repetido sin reprocesar | El resultado guardado |
| → `insertarSiNueva` | Señal normalizada con el tipo y la clave de la fuente | Deduplicación atómica | Nueva o duplicada |

Después: las señales quedan `PENDIENTE` para el módulo `senales` (revisión y asociación a incidentes, fuera de este bloque).

## I-04. Ingesta del gateway de correo (`POST /api/ingesta/correo`)

```mermaid
sequenceDiagram
  participant PF as Postfix + Rspamd (Azure, bloque 14)
  participant AD as incidesec_adaptador.py (clave INGESTA)
  participant IC as IngestaController
  participant CI as CorreoIngestaService
  participant IS as IngestaService.procesarLote
  participant CN as CorreoNormalizador
  participant CO as CorreoRepositorio
  participant IR as IngestaRepositorio
  participant DB as PostgreSQL
  PF->>AD: [EXT] registro de Postfix y resultado del milter
  AD->>IC: [HTTP] LoteCorreoRequest {idempotenciaClave, eventos[]}
  IC->>CI: ingerir(ctx, lote)
  CI->>IS: procesarLote(ctx, "CORREO", …)
  loop cada evento
    IS->>CN: normalizar → identidad q:COLA|SHA(DESTINATARIO)|FASE|SEGUNDOS[|P]
    alt fase ENTREGA
      CI->>CO: accionesFiltrado(prefijo |FILTRADO|, fecha)
      CO->>DB: [SQL] último FILTRADO ≤ 5 min de la misma cola y destinatario
      Note over CI: SIN_FILTRADO_PREVIO o CONTRADICE_FILTRADO → evento RECHAZADO
    end
    CI->>IR: insertarSiNueva(org, "CORREO", claveFuente, …)
    alt ya existía
      CI->>IR: hashExistente → otra huella = CONFLICTO_IDENTIDAD, la misma = DUPLICADA
    else nueva
      CI->>CO: insertarExtension (senales_correo) e insertarAdjunto (solo metadatos)
    end
  end
  IS-->>AD: 200 IngestaResponse
```

| Conexión | Datos | Motivo | Respuesta y después |
|---|---|---|---|
| Adaptador → `IngestaController.correo` | `EventoCorreo` (propuesta de Rspamd ≠ acción de Postfix) | Documentar lo que hizo el gateway | Resultado por evento |
| `CorreoIngestaService.verificarCorrelacion` → `CorreoRepositorio.accionesFiltrado` | Prefijo de la identidad | Una entrega solo es creíble con un filtrado previo coherente | Rechazo con un código fijo |
| `insertarExtension` | Direcciones, asunto, SPF/DKIM/DMARC, puntuación y símbolos | Datos personales fuera del *payload* | Visibles solo con `SENALES_LEER_CONTENIDO` |

## I-05. Verificación del gateway de correo (asistente, solo lectura)

```mermaid
sequenceDiagram
  participant FE as VerificacionPanel (fuentesApi.verificarGateway)
  participant FC as FuenteController
  participant VG as VerificacionGatewayService
  participant FR as FuenteRepositorio
  participant DNS as DNS público (JNDI)
  participant CR as CredencialFuenteRepositorio
  participant IR as IngestaRepositorio
  FE->>FC: [HTTP] POST /api/integraciones/fuentes/{id}/correo/verificar (FUENTES_GESTIONAR)
  FC->>VG: verificar(actor, id)  (sin transacción)
  VG->>FR: porId (CORREO, si no 409)
  VG->>DNS: [EXT] MX de DOMINIO (2 s, 1 reintento)
  VG->>CR: contarVigentes(org, f) (cualquier ámbito)
  VG->>IR: actividad(últimas 24 h)
  VG->>VG: PENDIENTE_CONFIGURACION / DNS_NO_VALIDO / ESPERANDO_EVENTOS / OPERATIVO / DEGRADADO
  VG->>VG: AuditoriaService.registrar GATEWAY_VERIFICACION (propia)
  VG-->>FE: Resultado {pasos, registrosMx, estado}
```

Después: nada cambia en el DNS ni en el gateway. La persona corrige la configuración y vuelve a verificar.

## I-06. Políticas de correo: crear, publicar, aplicar en el gateway y confirmar

```mermaid
sequenceDiagram
  participant FE as PoliticasCorreoPage / AsistentePolitica
  participant PC as PoliticaCorreoController
  participant PS as PoliticaCorreoService
  participant PV as PoliticaCorreoValidador
  participant PR as PoliticaCorreoRepositorio
  participant DB as PostgreSQL
  participant AD as Adaptador (clave POLITICAS)
  participant RS as Rspamd (incidesec_politicas.lua)
  FE->>PC: [HTTP] POST /api/integraciones/fuentes/{f}/politicas-correo (CORREO_POLITICAS_GESTIONAR)
  PC->>PS: crear → PV.codigo, accion, condiciones (canónicas), coherente (ENTREGAR+remitentes exige DMARC PASS)
  PS->>PR: insertar (BORRADOR)
  FE->>PC: [HTTP] POST …/{id}/publicar (CORREO_POLITICAS_PUBLICAR)
  PC->>PS: publicar → bloqueadaSinDespliegue, ≤ 100 activas
  PS->>PV: configuracion(id, código, versión, prioridad, acción, activa=true, condiciones) → texto canónico
  PS->>PR: solicitar(PUBLICAR, config, hashAnterior, SHA-256) y fijarEstado(PENDIENTE)
  AD->>PS: [HTTP] GET /api/ingesta/correo/politicas
  PS->>PR: pendientesDeFuente (FOR UPDATE, SOLICITADO → EN_PROCESO)
  PS-->>AD: DespliegueGateway {config canónica, hash}
  AD->>AD: comprueba sha256(config) == hash
  AD->>RS: [EXT] instala la regla
  AD->>PS: [HTTP] POST …/politicas/{d}/resultado {CONFIRMADO, hashAplicado, referencia}
  PS->>PS: hash distinto → FALLIDO HASH_DISTINTO, ya cerrado → idempotente o 409
  PS->>PR: finalizar y fijarEstado(APLICADA, aplicada_confirmada_at)
  PS->>DB: [SQL] eventos_auditoria CORREO_POLITICA_CONFIRMADA
```

| Conexión | Datos | Motivo | Respuesta y después |
|---|---|---|---|
| `publicar` → `PoliticaCorreoRepositorio.solicitar` | Configuración canónica y su huella | Registrar qué se pidió instalar | `PENDIENTE` hasta la confirmación |
| Adaptador → `pendientes` | Clave `POLITICAS` | El gateway tira; IncideSec no abre conexiones | Despliegues de **su** fuente |
| Adaptador → `resultado` | Estado y huella aplicada | Sin confirmación nada figura como aplicado | `APLICADA` o `ERROR` |

**Simulación** (`POST …/simular`, `CORREO_POLITICAS_GESTIONAR`): `PoliticaCorreoService.simular` → `PoliticaCorreoSimulador.coincidentes`. Solo en memoria: `tipo = SIMULACION` y `aplicadaEnGateway = false`. **Conflictos:** `GET …/conflictos`.

## I-07. Liberación con doble aprobación (modo `DOBLE`)

```mermaid
sequenceDiagram
  participant A as Persona A (CORREO_LIBERAR_SOLICITAR) — RetenidosPage
  participant B as Persona B (CORREO_LIBERAR_APROBAR)
  participant OC as OrdenCorreoController
  participant OS as OrdenCorreoService
  participant OR as OrdenCorreoRepositorio
  participant DB as PostgreSQL
  participant AD as Adaptador (clave ORDENES)
  participant PF as Postfix (postsuper)
  A->>OC: [HTTP] POST /api/correo/senales/{s}/liberar {motivo}
  OC->>OS: solicitarLiberacion(actor, permisos, s, motivo)
  OS->>OR: mensaje (FOR UPDATE OF senales), cola [0-9A-Za-z]{6,20}
  OS->>OR: expirar(vencidas de la señal)
  OS->>OS: accion_smtp = RETENER, no liberado, no entregado
  OS->>OR: politica(org) = DOBLE → insertar(LIBERAR, SOLICITADA)
  OS->>DB: [SQL] CORREO_LIBERACION_SOLICITADA (registrarDetalle)
  B->>OC: [HTTP] POST /api/correo/ordenes/{o}/aprobar
  OC->>OS: decidir(aprobar) → B ≠ A (y CHECK cuatro ojos en la base)
  OS->>OR: decidir(APROBADA) WHERE estado='SOLICITADA'
  AD->>OS: [HTTP] GET /api/ingesta/correo/ordenes
  OS->>OR: expirar(fuente) y tomar(org, fuente, credencial): APROBADA → EN_PROCESO
  OS-->>AD: OrdenGateway {id, LIBERAR, cola, destinatario}
  AD->>PF: [EXT] comprueba la cola y el destinatario, sudo incidesec-postsuper (postsuper -H COLA)
  AD->>OS: [HTTP] POST …/ordenes/{o}/resultado {EJECUTADA, LIBERADA}
  OS->>OS: misma credencial (si no, 409 GATEWAY_DISTINTO), idempotente
  OS->>OR: finalizar(EJECUTADA)
  PF-->>AD: [EXT] reenvío posterior (status=sent)
  AD->>OS: [HTTP] /api/ingesta/correo (evento ENTREGA) → I-04
  Note over OS: respuesta(): entrega = ENTREGADO, entregaConfirmada = true
```

| Conexión | Datos | Motivo | Respuesta y después |
|---|---|---|---|
| `solicitarLiberacion` → `OrdenCorreoRepositorio.mensaje` | Señal | Bloquear el mensaje y serializar órdenes concurrentes | 404 o 409 `MENSAJE_SIN_COLA` |
| `decidir` → `repo.decidir` | Estado `APROBADA` y el aprobador | Cuatro ojos | 409 `MISMO_SOLICITANTE` u `ORDEN_NO_PENDIENTE` |
| Adaptador → `pendientes` → `tomar` | Credencial `ORDENES` | La orden queda ligada al gateway que la toma | `EN_PROCESO` |
| Adaptador → `resultado` | `EJECUTADA` o `FALLIDA` y un código | El resultado real | `EJECUTADA` **no** es «entregado» |

**Retener** (`POST /senales/{s}/retener`, `CORREO_RETENER`): una orden `RETENER` nace `APROBADA` y sigue los mismos pasos del gateway (`incidesec-postsuper` con `postsuper -h <cola>`; `gateway/adaptador/incidesec_adaptador.py`, líneas 773–775).

## I-08. Liberación directa y política de liberación (V9; escritura en `configuracion_organizacion`)

```mermaid
sequenceDiagram
  participant ADM as Persona con CORREO_POLITICAS_PUBLICAR (PoliticaLiberacionPanel)
  participant OP as Persona con CORREO_LIBERAR_DIRECTO
  participant OC as OrdenCorreoController
  participant OS as OrdenCorreoService
  participant OR as OrdenCorreoRepositorio
  participant DB as PostgreSQL
  ADM->>OC: [HTTP] PUT /api/correo/liberacion/politica {modo: DIRECTA, maxPuntuacion | sinTope}
  OC->>OS: fijarPolitica (DIRECTA exige decidir el tope)
  OS->>OR: fijarPolitica
  OR->>DB: [SQL] INSERT INTO configuracion_organizacion … ON CONFLICT (organizacion_id) DO UPDATE (tabla del módulo organizaciones: H-ORG-03 / H-INT-11)
  OS->>DB: [SQL] CORREO_LIBERACION_POLITICA_CAMBIADA (antes y después)
  OP->>OC: [HTTP] POST /api/correo/senales/{s}/liberar
  OC->>OS: solicitarLiberacion(actor, permisos, …)
  OS->>OR: politica(org) y puntuacion(org, s) (la propia o la de Rspamd en ±1 h)
  alt DIRECTA + permiso + (sin tope o puntuación conocida ≤ tope)
    OS->>OR: insertarDirecta (APROBADA, decidida_por = solicitada_por, aprobacion = DIRECTA)
    OS->>DB: [SQL] CORREO_LIBERACION_DIRECTA {política, tope, puntuación, cola}
  else cualquier otro caso
    OS->>OR: insertar(SOLICITADA) → I-07
  end
```

Después: el gateway la toma como en I-07. El *trigger* de V9 impide convertir después una orden `DOBLE` en `DIRECTA`.

## I-09. Barrido de órdenes y reconciliación manual

```mermaid
sequenceDiagram
  participant SCH as OrdenesCorreoProgramado (@Scheduled cada 60 s)
  participant OS as OrdenCorreoService
  participant OR as OrdenCorreoRepositorio
  participant DB as PostgreSQL
  participant P as Persona (CORREO_LIBERAR_APROBAR)
  SCH->>DB: [SQL] SELECT current_database() (incidesec_dev → no hace nada)
  SCH->>OS: barrer()  (@Transactional)
  OS->>OR: expirar(null, null, null, 24 h, 60 min)
  OR->>DB: [SQL] UPDATE … CANCELADA/EXPIRADA … FOR UPDATE SKIP LOCKED RETURNING
  OS->>DB: [SQL] CORREO_ORDEN_EXPIRADA por orden (actor NULL)
  OS->>OR: atascadasSinAlerta(30 min)
  OS->>DB: [SQL] CORREO_ORDEN_ATASCADA (una vez por orden)
  P->>OS: [HTTP] POST /api/correo/ordenes/{o}/reconciliar {resultado, motivo}  (solo API: sin frontend)
  OS->>OS: atascada (reloj de la aplicación) → si no, 409 ORDEN_NO_ATASCADA
  OS->>OR: reconciliar(EJECUTADA o FALLIDA, RECONCILIADA_MANUAL)
```

Después: una orden atascada **nunca** se reejecuta ni se cancela sola. La persona comprueba en el gateway (`postqueue -j`) qué ocurrió.

## I-10. Contenido bajo demanda de un correo

```mermaid
sequenceDiagram
  participant FE as VisorCorreoDialog (SENALES_LEER_CONTENIDO)
  participant CC as ContenidoCorreoController
  participant CS as ContenidoCorreoService (memoria, synchronized)
  participant OR as OrdenCorreoRepositorio
  participant AD as Adaptador (clave ORDENES)
  participant PF as Postfix (incidesec-postcat, lectura de la cola)
  FE->>CC: [HTTP] POST /api/correo/senales/{s}/contenido → 202
  CC->>CS: solicitar → OR.mensaje (cola válida) y fuente CORREO activa
  CS->>CS: una solicitud viva por persona y mensaje, ≤ 200 abiertas, PENDIENTE 90 s
  CS->>CS: CORREO_CONTENIDO_SOLICITADO (registrarDetalle)
  AD->>CC: [HTTP] GET /api/ingesta/correo/ordenes/contenido
  CC->>CS: pendientes → PENDIENTE → EN_PROCESO (una vez)
  AD->>PF: [EXT] sudo incidesec-postcat (postcat -q COLA, solo lectura), cabeceras elegidas, texto, HTML, URL y metadatos de adjuntos
  AD->>CC: [HTTP] POST /api/ingesta/correo/ordenes/contenido/{id} {LISTO | ERROR, código, contenido acotado}
  CC->>CS: resultado → LISTO (5 min) o ERROR, CORREO_CONTENIDO_ENTREGADO sin el contenido
  FE->>CC: [HTTP] GET /api/correo/contenido/{id} (sondeo del frontend)
  CC->>CS: consultar → solo la misma persona y organización, primer LISTO → CORREO_CONTENIDO_CONSULTADO
```

Después: el contenido desaparece a los 5 minutos o al reiniciar el backend. **Nunca** se escribe en PostgreSQL.

## I-11. Credencial saliente V7 (registro cifrado de la contraseña de servicio de Wazuh)

```mermaid
sequenceDiagram
  participant FE as CredencialesDialog (fuentesApi.registrarCredencial)
  participant FC as FuenteController
  participant SS as CredencialSalienteService
  participant PA as PoliticaAutenticacionService
  participant FR as FuenteRepositorio
  participant CI as CifradoCredenciales (AES-256-GCM)
  participant SR as CredencialSalienteRepositorio
  participant DB as PostgreSQL
  FE->>FC: [HTTP] POST /api/integraciones/fuentes/{f}/credenciales-salientes {proposito, usuario, secreto, passwordActual}
  FC->>SS: registrar(actor, f, propósito, usuario, secreto.toCharArray(), pwd)
  SS->>SS: exigirDisponible (clave maestra y tabla V7, si no 503)
  SS->>PA: reautenticar(REGISTRAR_CREDENCIAL_SALIENTE)
  SS->>FR: bloquear (WAZUH) → instancia del propósito (endpoint o managerUrl)
  SS->>CI: cifrar(org, f, propósito, instancia, bytes) con AAD = org|fuente|propósito|instancia|versión
  SS->>SS: pone a cero los bytes en claro
  SS->>SR: revocarActiva (rotación) e insertar(cifrado, versión)
  SR->>DB: [SQL] credenciales_salientes_fuente
  SS->>DB: [SQL] CREDENCIAL_SALIENTE_REGISTRADA o ROTADA (PROPOSITO, sin secreto)
  SS-->>FE: 200 [Metadatos] (sin el secreto)
```

Después: el cliente PULL la descifra en cada sondeo (I-13, `buscar`). Si cambia el destino de la fuente, deja de descifrarse.

## I-12. Verificación de Wazuh y vinculación de la instancia

```mermaid
sequenceDiagram
  participant FE as VerificacionPanel (fuentesApi.verificarWazuh)
  participant FC as FuenteController
  participant VW as VerificacionWazuhService
  participant WP as WazuhPullService.inspeccionar
  participant DS as DestinoSaliente + ClienteHttpsFijado
  participant WZ as Wazuh Indexer y Manager
  participant FR as FuenteRepositorio
  participant VI as VinculacionWazuh / AsignacionesWazuh
  participant DB as PostgreSQL
  FE->>FC: [HTTP] POST /api/integraciones/fuentes/{f}/wazuh/verificar
  FC->>VW: verificar(actor, f)
  VW->>WP: inspeccionar (FUERA de transacción)
  WP->>DS: validar(endpoint) → IP fijada y TLS verificado
  WP->>WZ: [EXT] GET / (Basic) → cluster_uuid, versión
  WP->>WZ: [EXT] POST /INDICE/_search size 0 → permiso de lectura
  opt managerUrl
    WP->>WZ: [EXT] POST /security/user/authenticate → JWT, GET /, GET /agents?…limit=500
  end
  WP-->>VW: Inspeccion {pasos, instancia, clusterUuid, agentes visibles}
  VW->>DB: [SQL] TransactionTemplate: pg_advisory_xact_lock(instancia) y FOR UPDATE de la fuente
  VW->>FR: si hay prueba: fijarConfiguracion(verificacion = {instancia, clusterUuid, versiones, modalidad, verificadaAt, verificadaPor})
  VW->>DB: [SQL] WAZUH_VERIFICACION (registrarAtomico)
  VW->>VI: estado(org, f) y autorizado(agente) por cada agente visible
  VW-->>FE: Resultado (solo los agentes incorporables, CONFLICTO se muestra como DEDICADA_SIN_CONFIRMAR)
```

**Dependencia con Plataforma (P-09 de `../11_PLATAFORMA/03_FLUJOS_COMPLETOS.md`):** el SUPERADMIN lista `FuenteRepositorio.dedicadasVerificadas` y confirma con `bloquearInstancia`, `bloquearGlobal`, `organizacionesVerificadas`, `organizacionesConfirmadas` y `fijarConfiguracion(confirmacion = …)`. A partir de ahí, `VinculacionWazuh.estado` devuelve `DEDICADA_VERIFICADA`. Ese flujo no se repite aquí.

**Dependencia con Agentes:** `agentes.AgenteService` usa `FuenteRepositorio.porId` y `bloquearInstancia`, `AsignacionesWazuh.instancia` y `VinculacionWazuh.autorizado` para aprobar un agente (H-03).

## I-13. Sondeo PULL manual de Wazuh («Consultar ahora»)

```mermaid
sequenceDiagram
  participant FE as FuentesPage (fuentesApi.sondear)
  participant FC as FuenteController
  participant WP as WazuhPullService
  participant AR as AgenteRepositorio (agentes)
  participant VI as VinculacionWazuh
  participant SS as CredencialSalienteService (AlmacenCredenciales)
  participant OW as OperacionesWazuh
  participant HC as ClienteHttpsFijado
  participant IX as Wazuh Indexer
  participant IS as IngestaService.procesarLote
  participant IR as IngestaRepositorio
  participant DB as PostgreSQL
  FE->>FC: [HTTP] POST /api/integraciones/fuentes/{f}/sondear?recuperarHoras=…
  FC->>WP: sondear (habilitado, si no 503, enCurso, si no 409)
  WP->>WP: fuente WAZUH, PULL, activa, con endpoint, índice wazuh-alerts-…
  WP->>WP: destino (DestinoSaliente.validar, rechazo → WAZUH_DESTINO_RECHAZADO + 409)
  WP->>SS: credencial: buscar(V7) / gestiona / referencia env:INCIDESEC_WAZUH_CRED_* ligada a org y destino
  WP->>AR: aprobados (APROBADO de la fuente)
  WP->>VI: autorizados(org, f, ids)
  alt ninguno
    WP-->>FE: sin descarga (minimización)
  end
  WP->>IR: ultimoCursor
  loop solape y después avance (≤ 10 páginas de 100, 120 s de presupuesto)
    WP->>OW: exigir(POST, /INDICE/_search)
    WP->>HC: enviar(IP fijada, TLS con el nombre)
    HC->>IX: [EXT] _search {terms agent.id aprobados, sort timestamp e id, search_after, excludes full_log}
    WP->>IS: procesarLote(ctx, "WAZUH", null, hits, guardar)  (transacción por página)
    IS->>IR: insertarSiNueva + insertarWazuh (solo agentes aprobados, si no AGENTE_NO_APROBADO)
    WP->>IR: fijarCursor (solo en el avance)
  end
  opt managerUrl
    WP->>HC: JWT y GET /agents?…agents_list=… (lotes de 100)
    WP->>AR: registrarConexion (CONECTADO, DESCONECTADO, NUNCA_CONECTADO o DESCONOCIDO)
  end
  WP->>DB: [SQL] WAZUH_SONDEO {páginas, nuevas, recuperadas, …} (auditoría propia)
  WP-->>FE: SondeoResponse (sin cursores ni datos)
```

| Conexión | Datos | Motivo | Respuesta y después |
|---|---|---|---|
| `WazuhPullService.destino` → `DestinoSaliente.validar` | URL de la fuente | Anti-SSRF | `Validado` (IP fijada) o 409 genérico |
| `credencial` → `AlmacenCredenciales.buscar` | Org, fuente y propósito | Credencial V7 ligada al destino | `Credencial` en memoria |
| `enviar` → `OperacionesWazuh.exigir` | Método y ruta | Solo lectura | `Fallo OPERACION_NO_PERMITIDA` |
| `barrer` → `IngestaService.procesarLote` | Página de *hits* | El mismo núcleo de idempotencia | Conteos; el cursor avanza después |
| Fallo de red → `fallido` | Código cerrado | Auditar sin datos | 502 `WAZUH_NO_DISPONIBLE` |

## I-14. Sondeo automático programado

```mermaid
sequenceDiagram
  participant SCH as SondeoWazuhProgramado (@Scheduled cada 120 s)
  participant WP as WazuhPullService.sondearProgramadas
  participant FR as FuenteRepositorio.wazuhProgramables
  participant DB as PostgreSQL
  SCH->>WP: revisar()
  WP->>FR: [SQL] WAZUH PULL activas, organización activa, intervalo y ≥ 1 agente APROBADO, último intento y fallos seguidos desde eventos_auditoria
  loop cada programable
    WP->>WP: vencida: intervalo × 2^min(fallos, 6), con tope de max(intervalo, 24 h)
    WP->>WP: sin agentes autorizados → se omite (sin red ni auditoría)
    WP->>WP: sondear(UsuarioAutenticado(null, org, …, "SONDEO_PROGRAMADO"), f) → I-13
  end
```

Después: el siguiente ciclo vuelve a calcular el vencimiento con la auditoría como fuente de estado (H-06). Un fallo de una fuente no detiene las demás.

## 9. Servidor SMTP propio (Java 21): situación real y compatibilidad futura

**Hoy no existe ningún flujo entre el servidor SMTP propio y el backend.**
- F1 (`smtp/`, bloque 18) es un receptor local en `127.0.0.1:2525` que responde `451 4.3.0` en `DATA`, sin persistencia.
- No tiene clave de colector, no llama a `/api/ingesta/**` y este código no lo conoce.
- F2 **no está autorizada**.

El único emisor real del canal de correo es el **gateway Postfix/Rspamd de Azure** (bloque 14).

Si en una fase futura autorizada el servidor propio sustituyera al gateway, podría reutilizar **los mismos** contratos. El análisis detallado está en `../18_SERVIDOR_SMTP_PROPIO/09_COMPATIBILIDAD_CONTRATOS_INCIDESEC.md`. Restricciones del código actual que debería cumplir:

| Contrato actual | Restricción que impone este código | Archivo |
|---|---|---|
| `POST /api/ingesta/correo` | Cola o sesión `[A-Za-z0-9._-]{1,160}`; la fase `FILTRADO`/`ENTREGA`; la coherencia acción/código/relay; un `FILTRADO` previo para cada `ENTREGA` | `CorreoNormalizador`, `CorreoIngestaService` |
| Órdenes y contenido | Cola `[0-9A-Za-z]{6,20}` (formato Postfix; también un CHECK de V8). Si no, 409 `MENSAJE_SIN_COLA` | `OrdenCorreoService`, `ContenidoCorreoService` |
| Puntuación y propuesta | `puntuacionRspamd` y `accionRspamd` tienen la semántica de Rspamd; el tope de la liberación directa se basa en esa puntuación | `OrdenCorreoRepositorio.puntuacion` |
| Políticas | El esquema de condiciones y la semántica son los del Lua de Rspamd | `PoliticaCorreoValidador`, `PoliticaCorreoSimulador` |
| Autenticación | Una clave `isc_…` por función (`INGESTA`, `POLITICAS` y `ORDENES`) en una fuente `CORREO` `PUSH` | `CredencialFuenteService` |

Nada de esto está implementado ni probado para el servidor propio. **Distinguir:** el gateway existente está IMPLEMENTADO (y parcialmente validado según el bloque 14); el servidor propio integrado con el backend es una **PROPUESTA**.
