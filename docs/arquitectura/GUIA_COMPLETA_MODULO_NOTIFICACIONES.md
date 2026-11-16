# Guía del módulo Notificaciones internas

Fecha: 2026-11-14; actualizada el 2026-11-15 (sesión 2: aviso urgente por correo y planificador) · Commit de referencia: `0414eb5` (base; el código del módulo y sus pruebas están **sin commit**) · Estado global: **implementado y probado de forma automatizada**; el aviso por correo está **apagado por defecto**; **no validado** en navegador ni con envío real de correo.

Documentos relacionados: `docs/notificaciones/IMPLEMENTACION_Y_PRUEBAS.md` (estado resumido), `docs/pruebas/2026-11-14/INFORME_HITO_NEXO_NOTIFICACIONES.md` (pruebas y auditoría), `docs/estado/DECISIONES_TECNICAS.md` (D-NOT-01 a D-NOT-03).

## 1. Propósito y alcance

Las notificaciones internas son la campana de la cabecera de IncideSec y la página `/notificaciones`. Avisan a una persona de algo que debe revisar. Una notificación **nunca crea ni confirma un incidente**.

**Incluye**
- Listar las notificaciones propias (paginadas, opcionalmente solo sin leer), contar las no leídas, marcar una como leída y marcar todas.
- Una única regla generadora, `SENAL_RELEVANTE`, determinista (sin IA), apagada por defecto.
- Retirada automática de un aviso si su señal deja de estar pendiente.
- Aviso urgente por correo (sesión 2, 2026-11-15): `CorreoAvisos`, cola sobre la misma tabla con canal `EMAIL`. **Apagado por defecto** (`INCIDESEC_NOTIFICACIONES_CORREO=false`). Ver §8, flujo E.

**Requiere el planificador.** Las tareas `@Scheduled` (regla, correo y limpieza) solo corren si `incidesec.planificador.habilitado` está en `true` (por defecto, D-PLAN-01). Antes de la sesión 2 ninguna tarea corría fuera de `staging`.

**No incluye (NO IMPLEMENTADO)**
- Preferencias de correo por usuario (el esquema no tiene dónde guardarlas; el idioma del correo es el de la organización).
- Avisos de riesgo, de asignación o de cambio de estado.
- Preincidentes automáticos.

## 2. Correspondencia con requisitos académicos

| Requisito (RF/RNF) | Cobertura (clases/endpoints) | Estado | Evidencia |
|---|---|---|---|
| Sin ID académico confirmado (POR VERIFICAR) | Aviso interno de señales relevantes; campana y página de notificaciones | D Sí · I Sí · P Sí (automatizado) · V No | `NotificacionesIT` 4/4 (2026-11-15; 3/3 el 2026-11-14); `notificaciones.test.tsx` 5 casos (2026-11-14) |
| Gestión de notificaciones de correo (aviso urgente; sin ID académico confirmado, POR VERIFICAR) | `CorreoAvisos`; cola EMAIL en `NotificacionRepositorio` | D Sí · I Sí (apagado por defecto) · P Sí con doble de SMTP (`NotificacionesIT`, 2026-11-15) · V No | Sin envío real a un buzón; sin preferencias por usuario |

El texto de los requisitos no se ha contrastado con el documento académico (no está en el repositorio). Ver `docs/academico/MATRIZ_TRAZABILIDAD.md` §1.

## 3. Fundamentos necesarios

- **Notificación.** Fila de la tabla existente `notificaciones` con `canal = 'IN_APP'`. El tipo de la fila es `OTRA` y el subtipo va en `contenido.subtipo` (hoy solo `SENAL_RELEVANTE`).
- **Leída sin columna nueva.** `PENDIENTE` significa sin leer; `ENVIADA` significa leída, y `enviada_at` guarda cuándo se leyó. Es una alternativa a la columna `leida_at` propuesta en H-06 (pendiente de decisión). Ver D-NOT-01.
- **Lista blanca por permiso.** Cada notificación lleva en `contenido.permiso` el permiso que exige ver la entidad enlazada (hoy `SENALES_LEER`). Si el usuario ya no tiene ese permiso, la fila no se muestra. El filtro es una lista blanca: sin la clave, no se ve.
- **Idempotencia.** La regla escribe `idempotencia_clave = 'SENAL:' || grupo || ':' || usuario`. Un índice único parcial sobre `(organizacion_id, idempotencia_clave)` evita duplicados aunque la regla se repita.
- **Agrupación.** Varias alertas con la misma regla, el mismo agente y la misma hora UTC forman un solo grupo, y el grupo genera un único aviso por usuario.
- **Marca de lectura y restricción de tiempo.** La tabla exige `enviada_at IS NULL OR enviada_at >= created_at`. La marca usa `greatest(now(), created_at)` porque `now()` es el inicio de la transacción y puede ser anterior a una fila creada en esa misma transacción.

- **Cola de correo (sesión 2, 2026-11-15).** Un aviso urgente por correo es otra fila de la misma tabla, con `canal = 'EMAIL'`. Estados PENDIENTE, PROCESANDO, ENVIADA, FALLIDA y CANCELADA. Las consultas de la campana filtran `canal = 'IN_APP'` y las de la cola filtran `canal = 'EMAIL'`, así los dos significados de `estado` no se mezclan (D-NOT-05).

## 4. Arquitectura

- Paquete raíz: `backend/src/main/java/com/incidesec/backend/notificaciones/` con `web/` (controlador y DTO), `servicio/` (servicio y planificador) y `repositorio/` (JDBC sobre la tabla).
- Sin entidad JPA: el repositorio usa `JdbcTemplate`, como el resto de consultas de lectura de la plataforma.
- Dependencias reales (constructores):

```plantuml
@startuml
package "web" {
  [NotificacionController] as C
  [NotificacionDtos] as D
}
package "servicio" {
  [NotificacionService] as S
  [GeneradorNotificaciones] as G
  [CorreoAvisos] as K
}
package "raiz" {
  [Planificador] as P
}
package "repositorio" {
  [NotificacionRepositorio] as R
}
[AuditoriaService] as A
[ChatService] as CH
C --> S
S --> R
S --> A
G --> S
K --> R : cola EMAIL
K --> A
P ..> G : @Scheduled (si habilitado)
P ..> K : @Scheduled (si habilitado)
CH --> S : listar (aviso sin leer en Nexo)
@enduml
```

## 5. Inventario de archivos

| Ruta | Clase/componente | Responsabilidad | Métodos importantes | Usa | Lo invocan | Tablas (R/W) | Operaciones | Por qué es necesario |
|---|---|---|---|---|---|---|---|---|
| `backend/src/main/java/com/incidesec/backend/notificaciones/web/NotificacionController.java` | `NotificacionController` | Endpoints `/api/notificaciones` | `listar`, `conteo`, `leer`, `leerTodas`, `permisos` (privado) | `NotificacionService` | Cliente HTTP (frontend, Postman) | — | — | Entrada REST; saca los permisos `PERM_*` de la sesión |
| `.../notificaciones/web/dto/NotificacionDtos.java` | records `Notificacion` (10 campos) y `Conteo` (`noLeidas`) | Forma de la respuesta | — | — | `NotificacionController`, `NotificacionService`, `ChatService` | — | — | DTO separado de la fila; no sale `organizacion_id` ni `usuario_destino_id` |
| `.../notificaciones/servicio/NotificacionService.java` | `NotificacionService` | Reglas de lectura, marcado y generación | `listar`, `conteo`, `leer`, `leerTodas`, `generarSenalesRelevantes`, `dto` (privado) | `NotificacionRepositorio`, `AuditoriaService` | `NotificacionController`, `GeneradorNotificaciones`, `ChatService` | `notificaciones` (R/W) | Lee, marca, audita | Lógica de aislamiento por usuario y organización; 404 si no es propia |
| `.../notificaciones/servicio/GeneradorNotificaciones.java` | `GeneradorNotificaciones` (paquete, `@ConditionalOnProperty`) | Planificador de `SENAL_RELEVANTE` | `revisar` (`@Scheduled`) | `NotificacionService` | Spring (scheduler) | — | — | Solo existe con `incidesec.notificaciones.senales-relevantes=true`; un fallo no revierte la ingesta |
| `backend/src/main/java/com/incidesec/backend/notificaciones/servicio/CorreoAvisos.java` | `CorreoAvisos` (`@ConditionalOnProperty incidesec.notificaciones.correo=true`) | Aviso urgente por correo: encola, despacha con reintentos y cierra cada fila (sesión 2) | `ciclo` (`@Scheduled`, paquete), `encolar` y `despachar` (públicos); `enviar`, `cerrar` y `mensaje` (privados) | `NotificacionRepositorio`, `AuditoriaService`, `JavaMailSender`, `MfaMailer`, `SeguridadProperties`, `SmtpMfaMailer` | Spring (scheduler); `NotificacionesIT` | `notificaciones` (R/W, cola EMAIL) | W | Único componente que habla con el SMTP; el mensaje no lleva contenido de la alerta |
| `backend/src/main/java/com/incidesec/backend/Planificador.java` | `Planificador` (`@Configuration @EnableScheduling`, `incidesec.planificador.habilitado`) | Enciende las tareas `@Scheduled` (sesión 2) | — | — | Spring | — | — | Sin él, ninguna tarea corre fuera de `staging`; `PlanificadorTest` comprueba la propiedad |
| `.../notificaciones/repositorio/NotificacionRepositorio.java` | `NotificacionRepositorio` (`record Fila`) | SQL de lectura, marcado y regla | `listar`, `contar`, `marcarLeidas`, `existe`, `generarSenalesRelevantes`; constante `PROPIAS`; cola de correo (sesión 2): `encolarCorreos`, `tomarCorreos`, `destinatario`, `cerrarCorreo`, `prohibirBaseDeDesarrollo` | `JdbcTemplate` | `NotificacionService` | `notificaciones`, `senales`, `senales_wazuh`, `usuarios`, `organizaciones`, `usuario_roles`, `roles`, `rol_permisos`, `permisos` | R (lectura) y W (`UPDATE`/`INSERT`) | Toda consulta lleva organización y usuario de la sesión |
| `backend/src/test/java/com/incidesec/backend/notificaciones/NotificacionesIT.java` | `NotificacionesIT` | Integración HTTP con MockMvc y base `Incidesec_test` | `sinSesionEs401`, `laReglaAvisaSoloAQuienRevisaSenales...`, `quienPierdeElPermisoDeLaEntidad...`, `elCorreoUrgenteSeEncolaUnaVezReintentaRevalidaAlEnviarYNoLlevaContenidoDeLaAlerta` | `NotificacionService` y `CorreoAvisos` (llamadas directas; doble de SMTP) | Maven (`-Pintegracion`) | escribe en `notificaciones`, `senales` | W (datos de prueba) | Prueba de aislamiento, de la regla, de la retirada y de la lista blanca |
| `frontend/src/features/notificaciones/api/notificacionesApi.ts` | `notificacionesApi`, interfaces `Notificacion` y `PaginaNotificaciones` | Llamadas HTTP | `listar`, `conteo`, `leer`, `leerTodas` | `shared/api/http.ts` | Hooks | — | — | HTTP solo en `api/` |
| `frontend/src/features/notificaciones/hooks/useNotificaciones.ts` | hooks | Estado y mutaciones | `useNotificaciones`, `useConteoNotificaciones`, `useLeerNotificacion`, `useLeerTodas` | `notificacionesApi` | `Campana`, `NotificacionesPage` | — | — | Caché y refresco tras marcar |
| `frontend/src/features/notificaciones/components/Campana.tsx` | `Campana` | Icono de la cabecera con contador | — | hook de conteo | `AppLayout.tsx` | — | — | Aviso visible en todas las pantallas |
| `frontend/src/features/notificaciones/pages/NotificacionesPage.tsx` | `NotificacionesPage` | Página `/notificaciones` | — | hooks | `app/routes.tsx` (ruta `notificaciones`) | — | — | Lista paginada con enlace interno |
| `frontend/src/features/notificaciones/notificaciones.test.tsx` | Vitest | 5 casos con API simulada | — | componentes | `pnpm test` | — | — | Regresión de la interfaz |
| `backend/src/main/resources/application.properties` (líneas 161 a 174) | propiedades | Activación y parámetros | — | — | Spring | — | — | Ver §10 |

Consumidor fuera del paquete: `ia/servicio/ChatService.java` (bloque de notificaciones, `NOTIFICACION` y `notificaciones.listar`), que informa a Nexo las notificaciones propias sin leer si la pregunta las menciona.

## 6. Modelo de datos

- Tabla usada: `notificaciones` (V1, sin cambios de esquema en este hito). Columnas usadas: `id`, `organizacion_id`, `usuario_destino_id`, `tipo`, `canal`, `estado`, `idempotencia_clave`, `contenido` (JSONB), `enviada_at`, `created_at`.
- CHECK relevantes: `tipo IN ('ASIGNACION','RIESGO','ESTADO','RECORDATORIO','OTRA')`; `canal IN ('IN_APP','EMAIL','WEBHOOK')`; `estado IN ('PENDIENTE','PROCESANDO','ENVIADA','FALLIDA','CANCELADA')`; `contenido` debe ser objeto; `enviada_at IS NULL OR enviada_at >= created_at`.
- Claves: FK compuestas `(organizacion_id, usuario_destino_id)` a `usuarios`; `uq_notificaciones_tenant_id (organizacion_id, id)`.
- Índices: `ux_notificaciones_idempotencia` (único sobre `organizacion_id, idempotencia_clave`); `ix_notificaciones_cola (estado, programada_at, proximo_intento_at)`; `ix_notificaciones_destino (organizacion_id, usuario_destino_id, created_at DESC)`.
- Disparador: `trg_notificaciones_updated`.
- Uso de la cola de correo (sesión 2; sin cambio de esquema): filas `canal = 'EMAIL'` con `tipo` y `contenido` copiados del aviso interno e `idempotencia_clave = 'EMAIL:' || clave del aviso` (índice único `ux_notificaciones_idempotencia`). Estados: PENDIENTE → PROCESANDO → ENVIADA | FALLIDA | CANCELADA. `intentos` y `max_intentos` (5); `proximo_intento_at` (espera doble, tope 60 min); `tomada_por` y `tomada_at` (reclamo con `FOR UPDATE SKIP LOCKED`; una fila PROCESANDO de más de 10 min se retoma); `ultimo_error_redactado` (código estable, nunca el texto del SMTP); `enviada_at` (cuándo se aceptó el envío).
- Cambios propuestos: **ninguno**. La decisión de columna `leida_at` (H-06) sigue pendiente; D-NOT-05 propone no necesitarla.
- Riesgo para el futuro despachador: `ix_notificaciones_cola` mezcla `PENDIENTE` (sin leer) con la cola de envío. El despachador filtra `canal = 'EMAIL'` (B4 cerrado en la sesión 2). `ix_notificaciones_cola` no incluye `canal` (BAJO C7, pendiente; rendimiento).
- Ver el SQL oficial en `docs/sql/IncideSec_Esquema_Academico_1_0_47_Tablas_DESDE_CERO.sql` y el diccionario en `docs/academico/esquema_1_0/`.

## 7. API

| Método y ruta | Permiso | Controlador → Servicio → Repositorio | Tablas | Respuestas (códigos) |
|---|---|---|---|---|
| `GET /api/notificaciones?soloNoLeidas=&pagina=&tamano=` | Sin permiso propio: solo las propias (sesión) | `NotificacionController.listar` → `NotificacionService.listar` → `NotificacionRepositorio.listar` / `contar` | `notificaciones` (+ `senales` y `usuarios` en la lista blanca) | 200 `PaginaResponse`; 400 `FILTRO_INVALIDO` (`tamano` > 50 o página fuera de rango); 401 sin sesión |
| `GET /api/notificaciones/conteo` | Sin permiso propio | `conteo` → `servicio.conteo` → `repo.contar` | igual | 200 `{ "noLeidas": n }`; 401 |
| `POST /api/notificaciones/{id}/leer` | Sin permiso propio | `leer` → `servicio.leer` → `repo.marcarLeidas` / `existe` | `notificaciones` (W) | 204 (idempotente: leer una ya leída también da 204); 404 si es ajena, de otra organización o inexistente; 401 |
| `POST /api/notificaciones/leer-todas` | Sin permiso propio | `leerTodas` → `servicio.leerTodas` → `repo.marcarLeidas(null)` | `notificaciones` (W) | 200 `{ "noLeidas": n }` (0 salvo llegada en ese instante); 401 |

Sin endpoints nuevos en la sesión 2: el aviso por correo no tiene API.

Notas: `tamano` por defecto 20 y máximo 50. Ningún endpoint recibe `organizacionId` ni `usuarioId`. El cuerpo de las respuestas no incluye `organizacion_id` ni `usuario_destino_id`.

## 8. Flujos extremo a extremo

**Flujo A. Generación de un aviso (SENAL_RELEVANTE).**
1. `GeneradorNotificaciones.revisar()` se ejecuta cada `incidesec.notificaciones.revision-ms` (60 000 ms por defecto), con `fixedDelay` (no se solapa consigo mismo). Solo corre si el planificador está encendido (`incidesec.planificador.habilitado`, `true` por defecto; D-PLAN-01); la prueba llama al método directamente.
2. `NotificacionService.generarSenalesRelevantes()` construye la regla `WAZUH_NIVEL_MINIMO=<n>;v1` y llama al repositorio.
3. `NotificacionRepositorio.generarSenalesRelevantes` ejecuta **una** sentencia `INSERT ... SELECT DISTINCT ON ... ON CONFLICT DO NOTHING RETURNING organizacion_id`:
   - señales `PENDIENTES`, no borradas, con `senales_wazuh.wazuh_rule_level >= nivel` y `recibida_at` dentro de `ventana-horas` (24 por defecto);
   - agrupadas por `md5(regla | agente | hora UTC)`;
   - destinatarios: usuarios activos de la **misma** organización activa con `SENALES_REVISAR` **y** `SENALES_LEER` (la fila no nace si el destinatario no podría verla);
   - `prioridad`: `CRITICA` si nivel ≥ 15, `ALTA` si ≥ 12, `MEDIA` en otro caso;
   - `enlace = '/senales/' + senal_id`; `permiso = 'SENALES_LEER'`; `titulo` cortado a 160 caracteres.
4. Por cada organización con filas creadas, se audita `NOTIFICACIONES_GENERADAS` (subtipo, cantidad y regla). No se audita el texto.

**Flujo B. Lectura desde la campana.** `Campana.tsx` → `useConteoNotificaciones` → `GET /api/notificaciones/conteo`. La página `/notificaciones` usa `useNotificaciones(pagina)` → `GET /api/notificaciones`.

**Flujo C. Marcar como leída.** `POST /{id}/leer` → `NotificacionService.leer` → `marcarLeidas` ejecuta `UPDATE ... SET estado='ENVIADA', enviada_at=greatest(now(), created_at)` solo si la fila es propia, visible por permisos y `PENDIENTE`. Si no cambió ninguna fila, `existe` decide: visible = 204 (ya leída); no visible = 404.

**Flujo D. Retirada de un aviso.** La lista blanca exige, para avisos sin leer con `senalId`, que la señal siga `PENDIENTE` y no borrada. Si el revisor la descarta, asocia o revisa, el aviso deja de contarse y de listarse. Si la señal vuelve a `PENDIENTE`, reaparece (`NotificacionesIT`, caso del contador 2 → 1 → 2).

```plantuml
@startuml
actor Usuario
participant "Campana / Página" as F
participant NotificacionController as C
participant NotificacionService as S
participant NotificacionRepositorio as R
database "notificaciones" as N
Usuario -> F : abre la campana
F -> C : GET /api/notificaciones/conteo
C -> S : conteo(actor, permisos)
S -> R : contar(org, usuario, permisos, true)
R -> N : SELECT count(*) ... PROPIAS
N --> F : { noLeidas }
Usuario -> F : marca como leída
F -> C : POST /api/notificaciones/{id}/leer
C -> S : leer(actor, permisos, id)
S -> R : marcarLeidas(...) / existe(...)
R -> N : UPDATE estado = 'ENVIADA'
C --> F : 204
@enduml
```

**Flujo E. Aviso urgente por correo (sesión 2; APAGADO por defecto; `incidesec.notificaciones.correo=true`).**
1. `CorreoAvisos.ciclo()` (`@Scheduled`, cada `incidesec.notificaciones.revision-ms`) llama a `encolar()` y después a `despachar()`. Un fallo del ciclo se registra con el tipo de excepción y se reintenta en el siguiente.
2. `encolar()` → `NotificacionRepositorio.encolarCorreos(prioridades, horas)`: una fila `EMAIL` por cada aviso `SENAL_RELEVANTE` sin leer (`IN_APP`, `PENDIENTE`) cuya prioridad está en `correo-prioridades` y que está dentro de la ventana. `ON CONFLICT DO NOTHING`: repetirlo no duplica.
3. `despachar()` → `tomarCorreos(instancia, 20)`: reclama hasta 20 filas `PENDIENTE` o `FALLIDA` vencidas, las marca `PROCESANDO` y suma un intento (`FOR UPDATE SKIP LOCKED`). También retoma `PROCESANDO` de más de 10 min; si era el último intento, la cierra como `FALLIDA` (`SIN_CIERRE`).
4. `enviar(c)` revalida con `destinatario(org, usuario, permisos, senal)`: usuario y organización activos, `SENALES_LEER` y `SENALES_REVISAR` vigentes, señal `PENDIENTE`. Si no se cumple: `CANCELADA` (`YA_NO_CORRESPONDE`). Dominio reservado sin captura local: `CANCELADA` (`SMTP_DESTINO_RESERVADO`).
5. Envía con `JavaMailSender` (`SimpleMailMessage`, español o inglés según la organización). Si el SMTP acepta: `ENVIADA` con `enviada_at`. Si falla: `FALLIDA` con un código estable (`SmtpMfaMailer.clasificar`) y `proximo_intento_at` con espera doble (tope 60 min). Al agotar `max_intentos` no hay más reintentos.
6. Cada resultado final se audita (`NOTIFICACION_CORREO_ENVIADA`, `_FALLIDA` o `_CANCELADA`), sin dirección ni contenido. Un fallo al auditar se registra y no aborta el lote.

Máquina de estados de la cola (solo canal `EMAIL`):
```
PENDIENTE --tomar--> PROCESANDO --SMTP acepta--> ENVIADA
PROCESANDO --error y quedan intentos--> FALLIDA --tomar tras la espera--> PROCESANDO
PROCESANDO --error con intentos agotados--> FALLIDA (final)
PROCESANDO --ya no corresponde--> CANCELADA (final)
```

Garantía: «al menos una vez». Si el proceso cae entre el envío y el registro, el correo puede repetirse.

## 9. Seguridad

- **Autenticación.** `SecurityConfig` exige sesión para `anyRequest()`: las rutas sin excepción pasan por la decisión de sesión (incluido `CAMBIO_PASSWORD_PENDIENTE`). Sin sesión, 401.
- **Autorización.** Sin `@PreAuthorize`: el módulo no tiene permiso propio. Los permisos vigentes llegan como `PERM_*` (`NotificacionController.permisos`).
- **Aislamiento.** La organización y el usuario salen de `UsuarioAutenticado` (la sesión), nunca de la petición. Lo ajeno o inexistente responde 404.
- **Lista blanca.** Una fila sin `contenido.permiso`, o con un permiso que el usuario no tiene, no se ve (`NULL = ANY` no es verdadero). Esto cierra el fallo B3 de la auditoría (filtro que fallaba abierto).
- **Revocación.** Quien pierde `SENALES_LEER` deja de ver sus avisos de señales sin tocar la fila (prueba `quienPierdeElPermisoDeLaEntidad...`).
- **Datos.** `titulo` y `equipo` vienen de la fuente externa (Wazuh). Se guardan tal cual y el frontend los muestra como texto. El enlace es interno (`/senales/…`); la interfaz comprueba que sea ruta interna (auditoría B5).
- **Auditoría.** `NOTIFICACIONES_GENERADAS` por organización, sin textos de notificación. Por correo, `NOTIFICACION_CORREO_ENVIADA`, `_FALLIDA` o `_CANCELADA` en su resultado final, sin dirección ni contenido.
- **Secretos.** Ninguno en el módulo. La propiedad de activación se lee de `INCIDESEC_NOTIFICACIONES_SENALES` (valor booleano, no secreto).
- **Destinatarios (corregido tras la auditoría).** La regla crea avisos solo para usuarios con `SENALES_REVISAR` **y** `SENALES_LEER`, porque la lista blanca exige `SENALES_LEER`; así no nace una fila que su destinatario no podría ver. `NotificacionesIT` comprueba que el usuario con solo `SENALES_REVISAR` tiene 0 filas.
- **Correo (sesión 2).** El mensaje no lleva título, equipo ni contenido de la alerta: solo la prioridad y un enlace a `/senales/{id}`, que exige iniciar sesión. El enlace se valida con un patrón de UUID. La base del enlace sale de `incidesec.plataforma.url-publica` (nunca de la cabecera `Host`). Antes de enviar se revalida el destinatario. No se envía a dominios reservados (`.example`, `.test`) salvo captura local (Mailpit). Del SMTP solo se guarda un código estable, nunca su texto. Las credenciales SMTP van en variables de entorno (`SPRING_MAIL_*`), no en archivos.

## 10. Configuración

| Propiedad | Valor por defecto | Variable de entorno | Efecto |
|---|---|---|---|
| `incidesec.notificaciones.senales-relevantes` | `${INCIDESEC_NOTIFICACIONES_SENALES:false}` | `INCIDESEC_NOTIFICACIONES_SENALES` | `true` crea `GeneradorNotificaciones`. Apagado: no escribe nada |
| `incidesec.notificaciones.wazuh-nivel-minimo` | `${INCIDESEC_NOTIFICACIONES_WAZUH_NIVEL:10}` | `INCIDESEC_NOTIFICACIONES_WAZUH_NIVEL` | Nivel de regla Wazuh mínimo. **10 es una PROPUESTA, pendiente de aprobación** (D-NOT-02). Si está fuera de 1..15, el arranque falla |
| `incidesec.notificaciones.ventana-horas` | `24` | — | Ventana de recepción; se acota a 1..168 |
| `incidesec.notificaciones.revision-ms` | `60000` | — | Periodo de la regla y del ciclo de correo |
| `incidesec.notificaciones.correo` | `${INCIDESEC_NOTIFICACIONES_CORREO:false}` | `INCIDESEC_NOTIFICACIONES_CORREO` | `true` crea `CorreoAvisos`. Exige SMTP (`SPRING_MAIL_*`), remitente real (`INCIDESEC_MFA_REMITENTE`) y una base distinta de `incidesec_dev`; si no, el arranque falla. Apagado: no encola ni envía |
| `incidesec.notificaciones.correo-prioridades` | `${INCIDESEC_NOTIFICACIONES_CORREO_PRIORIDADES:CRITICA}` | `INCIDESEC_NOTIFICACIONES_CORREO_PRIORIDADES` | Prioridades que generan correo, separadas por comas (`CRITICA`, `ALTA`, `MEDIA`). Con `correo=true`, otro valor hace fallar el arranque |
| `incidesec.plataforma.url-publica` | `${INCIDESEC_PLATAFORMA_URL_PUBLICA:}` | `INCIDESEC_PLATAFORMA_URL_PUBLICA` | Base del enlace del correo (`https://host` o `http://localhost`). Vacía: el correo no lleva enlace. Mal formada: el arranque falla con `correo=true` |
| `incidesec.planificador.habilitado` | `true` (en `application-test.properties`: `false`) | — (propiedad, no variable de entorno) | Enciende `@EnableScheduling` (`Planificador`). Apagado: ninguna tarea programada corre (sondeo Wazuh, regla, correo, limpieza de sesiones) |

Qué falla si falta: nada en los avisos internos; todas las propiedades tienen valor por defecto. Con `correo=true`, el arranque falla si falta el SMTP, si el remitente es de ejemplo o si `url-publica` está mal formada. Si `senales-relevantes` está en `false`, la regla no escribe aunque el planificador esté encendido, y la campana solo muestra avisos que ya existan.

**Advertencia.** La regla escribe en la base. Nunca debe ejecutarse contra `incidesec_dev`. Para pruebas, usar `Incidesec_test`.

## 11. Pruebas

| Clase | Tipo | Qué verifica | N | Resultado y fecha | Informe |
|---|---|---|---|---|---|
| `NotificacionesIT` | Integración (MockMvc, base `Incidesec_test`) | 401 sin sesión; la regla avisa solo a quien revisa señales de la misma organización, agrupa y no duplica; retirada al cambiar la señal; leer todas solo toca las propias; lista blanca; aviso por correo con doble de SMTP (cola, reintento, revalidación, sin contenido de la alerta) | 4 | 4/4, 2026-11-15 (parte de `verify -Pintegracion` 416/416); 3/3 el 2026-11-14 | `docs/pruebas/2026-11-15/INFORME_SESION_2_CORREO_PLANIFICADOR.md`; `docs/pruebas/2026-11-14/INFORME_HITO_NEXO_NOTIFICACIONES.md` |
| `PlanificadorTest` | Unitaria | El planificador está encendido por defecto y se apaga solo de forma explícita | 1 | 1/1, 2026-11-15 (parte de `mvn test` 368/368) | `docs/pruebas/2026-11-15/INFORME_SESION_2_CORREO_PLANIFICADOR.md` |
| `ChatIT` (aviso sin leer en Nexo) | Integración | «¿Qué mensajes SMTP están retenidos y qué notificaciones tengo?» incluye el bloque de notificaciones (contador 0 en ese caso); avisos reales dentro de Nexo y revocación de `SENALES_LEER` (sesión 2) | 2 de 41 | 41/41, 2026-11-15; 39/39 el 2026-11-14 | `docs/pruebas/2026-11-15/INFORME_SESION_2_CORREO_PLANIFICADOR.md`; mismo informe de 2026-11-14 |
| `notificaciones.test.tsx` | Unitaria de interfaz (API simulada) | Campana, página y acciones | 5 | incluido en Vitest 324/324, 2026-11-14 | mismo informe |

Comandos (desde `backend/`, PowerShell):
```powershell
mvn -B -ntp verify -Pintegracion      # incluye NotificacionesIT; base Incidesec_test (variables INCIDESEC_TEST_DB_*)
```
Frontend (desde `frontend/`): `pnpm test`.

**No se probó**
- Las tareas programadas en ejecución real: `PlanificadorTest` comprueba la propiedad, y las pruebas llaman a los métodos directamente. El sondeo y la regla no se han observado corriendo (NO EJECUTADO).
- Envío real de correo: la prueba usa un doble del SMTP (NO EJECUTADO).
- `MailpitRealIT` con Mailpit activo (NO EJECUTADO en la sesión 2).
- La verificación de que `NotificacionesIT` no dejó avisos fuera de organizaciones `it-*` se hizo por consulta el 2026-11-15 (HANDOFF §2.6); no es una prueba automatizada.
- Navegador, E2E y Newman (NO EJECUTADO).
- Revocación de permisos con avisos y con la señal en pantalla de Nexo: cubierta por `ChatIT.losAvisosPropiosLleganANexoYRevocarSenalesLosRetiraJuntoConLaSenalEnPantalla` (B10 cerrado el 2026-11-15); la prueba de navegador sigue pendiente.
- Concurrencia de dos instancias del backend (la idempotencia lo previene, pero no se midió).

## 12. Postman

- Carpeta `8q. Notificaciones internas` en `backend/postman/IncideSec.postman_collection.json`, con **9 peticiones**: sin token (401), listar (guarda `notificacionId`), solo no leídas, conteo, tamaño fuera de rango (400 `FILTRO_INVALIDO`), marcar inexistente (404), otra organización no puede marcar (404, con `accessTokenB`), marcar (204 o 404), leer todas (noLeidas = 0).
- Variable nueva de colección: `notificacionId` (vacía). `accessTokenB` debe rellenarse a mano con una sesión de otra organización.
- Estado: **NO EJECUTADA** con Postman ni Newman. Requiere reimportar la colección.

## 13. Operación y laboratorio

1. Arrancar el laboratorio con `.\scripts\iniciar.cmd lab` (base `Incidesec_test`).
2. Para generar avisos: definir `INCIDESEC_NOTIFICACIONES_SENALES=true` en la sesión de PowerShell antes de arrancar. Sin esa variable, no se crea ningún aviso.
3. Tener señales Wazuh `PENDIENTES` con nivel ≥ `INCIDESEC_NOTIFICACIONES_WAZUH_NIVEL` (o usar el umbral 10 por defecto) y usuarios con `SENALES_REVISAR` y `SENALES_LEER` en la organización.
4. Correo de avisos (solo `lab`, con autorización expresa y nunca contra `incidesec_dev`): `INCIDESEC_NOTIFICACIONES_CORREO=true`, SMTP de captura local (Mailpit) y `INCIDESEC_PLATAFORMA_URL_PUBLICA=http://localhost:8080` si se quiere enlace. POR VERIFICAR qué variables fija `iniciar.cmd lab -Correo` para este aviso. No activar contra un SMTP real sin decisión (D-GW-02).
5. No hay borrado de avisos desde la interfaz. Para limpiar un laboratorio hay que hacerlo con un procedimiento aprobado, sin tocar `incidesec_dev`.

## 14. Limitaciones, riesgos y pendientes

- **Semántica compartida.** `PENDIENTE`/`ENVIADA` reutilizan el estado de la cola de envío. Resuelto para el correo: toda consulta filtra el canal (B4; D-NOT-05). Si se aprueba H-06 (`leida_at`), cambian solo las consultas de `NotificacionRepositorio`.
- **Una regla y un correo.** Sin avisos de riesgo, asignación o estado, sin preincidentes y sin preferencias de correo por usuario. El correo solo cubre `SENAL_RELEVANTE`.
- **Umbral 10 sin aprobar.** Es propuesta del desarrollo; el valor de producción lo decide el estudiante (D-NOT-02).
- **Planificador de instancia única.** Con varias réplicas, cada una ejecutaría la consulta; la idempotencia evita duplicados, no el coste. La cola de correo sí se reclama con `SKIP LOCKED`. La exclusión del sondeo Wazuh sigue solo en memoria (W1).
- **Permisos.** Resuelto en código: los destinatarios necesitan `SENALES_REVISAR` y `SENALES_LEER` (§9).
- **Sin pruebas de navegador.** Interfaz `NO VALIDADA`.
- **Entrega «al menos una vez».** Un correo puede repetirse si el proceso cae entre el envío y el registro.
- **Idioma del correo.** Es el de la organización (`configuracion_organizacion.idioma`), no el del usuario.
- **Título truncado** a 160 caracteres; sin paginación más allá de 50 por página.
- **Ventana de 24 horas.** Una señal más antigua no genera aviso aunque siga pendiente.

## 15. Defensa académica

1. **¿Por qué no se usa una columna nueva para «leída»?** Porque la tabla ya tiene `estado` y `enviada_at`, y el esquema de 47 tablas está congelado. Es una decisión a confirmar (D-NOT-01); H-06 propone la alternativa.
2. **¿Puede un aviso crear un incidente?** No. Ninguna ruta de este módulo crea ni modifica incidentes.
3. **¿Cómo se evita que un usuario vea avisos de otra organización?** La organización y el usuario salen de la sesión y todas las consultas los filtran; lo ajeno responde 404.
4. **¿Qué pasa si el usuario pierde un permiso?** La lista blanca oculta la fila en la siguiente consulta, sin borrarla.
5. **¿Por qué una alerta repetida no produce cientos de avisos?** La regla agrupa por regla, agente y hora UTC, y la idempotencia impide duplicados.
6. **¿Por qué la regla está apagada por defecto?** Escribe en la base y el umbral aún no está aprobado.
7. **¿Qué ocurre si la regla falla?** Se escribe un mensaje de log con el tipo de excepción (no el texto) y se reintenta en el siguiente ciclo; no revierte la ingesta.
8. **¿Por qué no se usa IA para generar el aviso?** La regla es determinista porque el clasificador no está validado (ver `docs/ia/ESTADO_IA.md`).
9. **¿Qué se audita?** La generación por organización (subtipo, cantidad, regla), sin textos.
10. **¿Está validado?** No. Está probado con pruebas automatizadas; la validación en navegador está pendiente.
11. **¿Por qué el correo no lleva el contenido de la alerta?** El título y el equipo vienen de una fuente externa y el correo sale de la organización. El enlace exige iniciar sesión.
12. **¿Qué pasa si el SMTP falla?** La fila queda `FALLIDA` con un código estable y espera doble, hasta 5 intentos. El aviso interno no se pierde.
13. **¿Por qué el correo está apagado?** No hay envío real validado y no hay decisión sobre el SMTP (D-GW-02).

## 16. Checklist de cierre del módulo

- [x] Guía completa (esta plantilla) en `docs/arquitectura/`
- [x] Pruebas de integración y unitarias de interfaz ejecutadas, con cifras en el informe `docs/pruebas/2026-11-14/`
- [ ] Colección Postman reimportada y ejecutada (carpeta `8q` NO EJECUTADA)
- [x] Sin secretos en archivos, logs ni capturas
- [x] Esquema respetado (sin cambios; `notificaciones` de V1)
- [x] `docs/estado/ESTADO_ACTUAL.md` actualizado (§0.NX)
- [x] `docs/estado/DECISIONES_TECNICAS.md` actualizado (D-NOT-01 a D-NOT-03)
- [ ] Prueba manual en navegador (NO EJECUTADA)
- [x] Aviso urgente por correo implementado y apagado por defecto; probado con doble de SMTP (`NotificacionesIT` 4/4, 2026-11-15). Envío real NO EJECUTADO
- [x] Planificador de tareas encendido por defecto (D-PLAN-01; `PlanificadorTest`, 2026-11-15). Observación en ejecución real NO EJECUTADA
- [ ] Commit (decisión del usuario)
