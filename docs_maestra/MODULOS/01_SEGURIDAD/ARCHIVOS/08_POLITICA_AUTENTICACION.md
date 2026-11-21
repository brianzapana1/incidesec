# Lote 4 (parte A): política de autenticación

**Alcance:**
- `PoliticaAutenticacionService`;
- `SeguridadController`;
- la entidad `PoliticaAutenticacion`;
- `PoliticaAutenticacionRepository`;
- los records de `Dtos` relacionados (`ActualizarPoliticaRequest`, `ReautenticacionRequest`, `PoliticaAutenticacionResponse` y `MetodosMfaDisponibles`).

Se aplica la plantilla A–J por elemento. En los métodos triviales los apartados se condensan, sin omitir ninguna expresión.

Código leído completo el 2026-11-19 (HEAD `2fd509b`). El esquema citado es `docs/sql/BASE DE DATOS FINAL 48 TABLAS/01_ESQUEMA_COMPLETO.sql`. **No se ejecutó ninguna prueba.**

| Archivo | Líneas | Elementos (inventario automático comprobado a mano) |
|---|---|---|
| `backend/src/main/java/com/incidesec/backend/seguridad/servicio/PoliticaAutenticacionService.java` | 249 | La clase, el record `EstadoPassword`, la constante `ZONA_POR_DEFECTO`, 11 campos, el constructor y 11 métodos |
| `backend/src/main/java/com/incidesec/backend/seguridad/web/SeguridadController.java` | 41 | La clase, el constructor y 2 métodos |
| `backend/src/main/java/com/incidesec/backend/seguridad/entidad/PoliticaAutenticacion.java` | 121 | La clase, 18 campos, 2 constructores, `porDefecto` y 32 *getters* y *setters* |
| `backend/src/main/java/com/incidesec/backend/seguridad/repositorio/PoliticaAutenticacionRepository.java` | 11 | La interfaz, sin métodos propios |
| `backend/src/main/java/com/incidesec/backend/seguridad/web/dto/Dtos.java` (parcial) | líneas 84–119 y 184–190 | 4 records y 2 `toString` |

**Qué es una «política de autenticación».** Es el conjunto de reglas que una organización elige para las contraseñas y el segundo factor:
- longitud mínima y clases de caracteres;
- rotación periódica (vencimiento);
- bloqueo de la reutilización de contraseñas anteriores;
- obligatoriedad del MFA y métodos permitidos.

Hay **una fila por organización** como máximo. Si no existe, rige una política «virtual» con los valores por defecto, que no se inserta.

---

# 1. Entidad `PoliticaAutenticacion`

## 1.0 La clase y su tabla

- **Anotaciones:** `@Entity` y `@Table(name = "politicas_autenticacion")` (líneas 16–18).
- **Javadoc (11–15):** la política es de **una** organización y su clave primaria es la organización. Sin fila, rige la política por defecto virtual (`porDefecto`) y no se inserta nada.

  > **Discrepancia documental (ampliación de H-12).** Esta Javadoc dice «mínimo 12», pero el campo tiene `longitudMinima = 15` (línea 38) y el *getter* nunca devuelve menos de 15 (línea 98).

**Campos y columnas** (DDL de las líneas 1166 y siguientes del esquema):

| Campo (línea) | Columna y tipo en la base | Valor inicial en Java | `DEFAULT` en la base | Restricción en la base |
|---|---|---|---|---|
| `organizacionId` (20–22) | `organizacion_id uuid`, PK | — | — | `politicas_autenticacion_pkey`; FK `fk_politicas_auth_organizacion → organizaciones(id)` |
| `rotacionHabilitada` (24–25) | `boolean` | `false` | `false` | — |
| `rotacionIntervaloValor` (27–28) | `smallint` | `90` | `90` | `1..3650` |
| `rotacionIntervaloUnidad` (30–32) | `varchar(6)` | `"DIAS"` | `'DIAS'` | `IN ('DIAS', 'MESES', 'ANIOS')` |
| `rotacionActivadaAt` (34–35) | `timestamptz`, nulo | `null` | — | `ck_politicas_auth_rotacion_activada`: con rotación habilitada, no nula |
| `longitudMinima` (37–38) | `smallint` | **`15`** | **`12`** | `12..128` |
| `exigirMayusculas`, `exigirMinusculas`, `exigirNumeros`, `exigirSimbolos`, `bloquearReutilizacion` (40–53) | `boolean` | `false` | `false` | — |
| `historialCantidad` (55–56) | `smallint` | `3` | `3` | `1..10` |
| `mfaObligatorio`, `totpPermitido`, `correoOtpPermitido` (58–65) | `boolean` | `false` | `false` | `ck_politicas_auth_mfa_posible`: MFA obligatorio exige al menos un método permitido |
| `createdAt` (67–68) | `timestamptz` | `Instant.now()` (`updatable = false`) | `now()` | — |
| `updatedAt` (70–71) | `timestamptz` | `Instant.now()` | `now()` | El trigger `trg_politicas_autenticacion_updated` lo **sobrescribe** con `now()` en cada `UPDATE` (§2.6) |
| `actualizadaPor` (73–74) | `uuid` | `null` | — | FK compuesta `fk_politicas_auth_editor (organizacion_id, actualizada_por) → usuarios(organizacion_id, id)`: el editor debe ser de la misma organización |

**No tiene `@Version`.** La concurrencia entre dos administradores se serializa con el bloqueo de la organización (§2.6).

## 1.1 Constructor `protected PoliticaAutenticacion()` (líneas 76–77)

Vacío y requerido por JPA (Hibernate lo usa al leer de la base). Como las inicializaciones de campo se ejecutan también en este constructor, `createdAt` y `updatedAt` reciben `Instant.now()` y luego Hibernate los sobrescribe con los valores de la fila.

## 1.2 Constructor `public PoliticaAutenticacion(UUID organizacionId)` (líneas 79–81)

Asigna solo la organización; el resto toma los valores iniciales de la tabla anterior. Lo llaman:
- `porDefecto` (línea 85);
- `PoliticaAutenticacionService.aplicar` (línea 129), cuando la organización aún no tiene fila.

## 1.3 `public static PoliticaAutenticacion porDefecto(UUID organizacionId)` (líneas 83–86)

- **B.** Crea la política **virtual**: un objeto Java **no** gestionado por JPA y que no se inserta.
- **D.** `return new PoliticaAutenticacion(organizacionId);`.
- **E.** Llamadores:
  - `PoliticaAutenticacionService.efectiva` (línea 80);
  - `PoliticaAutenticacionService.obtener` (línea 87).
- **Efecto:** cualquier organización sin fila se comporta como «sin rotación, 15 caracteres, sin clases obligatorias, sin MFA» (D95; ver la discrepancia sobre «12»).

## 1.4 *Getters* y *setters* (líneas 88–120)

| Métodos | Detalle |
|---|---|
| `getOrganizacionId()` | Solo lectura (no hay *setter*): la organización de una política no cambia |
| `isRotacionHabilitada()` / `setRotacionHabilitada(boolean)` | Directos |
| `getRotacionIntervaloValor()` / `setRotacionIntervaloValor(int v)` | El *setter* hace un **cast a `short`**: `(short) v`. Un `int` mayor que 32 767 se desbordaría, pero el DTO limita a 1..3650. |
| `getRotacionIntervaloUnidad()` / `setRotacionIntervaloUnidad(String)` | Directos |
| `getRotacionActivadaAt()` / `setRotacionActivadaAt(Instant)` | Directos |
| **`getLongitudMinima()`** (línea 98) | `return Math.max(15, longitudMinima);`. La Javadoc (línea 97) dice: «Nunca por debajo del mínimo del sistema (15), aunque la fila guarde un valor anterior». Una fila antigua con 12, que la base admite, se **eleva** a 15 al leerse. |
| `setLongitudMinima(int)` | Cast a `short` |
| `isExigirMayusculas` … `isCorreoOtpPermitido` y sus *setters* | Directos |
| `getHistorialCantidad()` / `setHistorialCantidad(int)` | Cast a `short` |
| `getUpdatedAt()` / `setUpdatedAt(Instant)` | Directos |
| `setActualizadaPor(UUID)` | **Solo *setter*:** no existe `getActualizadaPor()`. La respuesta de la API no expone quién editó. |

**Pruebas:**
- `PoliticaPasswordTest.elMinimoDelSistemaEs15YNoLoBajaUnaFilaAntiguaConValor12` (el *getter* elevado);
- `SeguridadPoliticaIT.sinFilaDevuelveLaPoliticaPorDefectoVirtualSinInsertar`.

---

# 2. `PoliticaAutenticacionService.java`

## 2.0 La clase, la constante, el record y los campos

| Elemento | Línea | Explicación |
|---|---|---|
| Javadoc | 34–38 | Es la política de la organización del **actor**: la organización sale siempre del principal. Sin fila rige la virtual. Los controles mínimos no se pueden desactivar. («12 caracteres» está desactualizado; el real es 15, H-12.) |
| `@Service public class PoliticaAutenticacionService` | 39–40 | Bean. Sin `@Transactional` de clase: cada método decide. |
| `static final ZoneId ZONA_POR_DEFECTO = ZoneId.of("America/La_Paz")` | 42 | Zona de respaldo (UTC−4, Bolivia, sin horario de verano). De paquete, para las pruebas. |
| `public record EstadoPassword(boolean cambioRequerido, Instant venceEn)` | 44–46 | Resultado de `estadoPassword`. `cambioRequerido` = cambio obligatorio **o** contraseña vencida; `venceEn` = el instante de vencimiento, o `null` si no hay rotación. Lo usan `SesionAutenticador.java:70` (`.cambioRequerido()`) y `AuthService.java:149–153` (`cambioRequerido()` y `venceEn()`). Lo construyen `estadoPassword` (línea 231) y `AuthService.perfil` (línea 150, con un `new EstadoPassword(false, null)` de respaldo). |
| `politicas` | 48 | `PoliticaAutenticacionRepository` |
| `configuraciones` | 49 | **`organizaciones.repositorio.ConfiguracionOrganizacionRepository`**: la dependencia hacia otro módulo (§2.10) |
| `usuarios`, `organizaciones` | 50–51 | Repositorios de `seguridad` |
| `encoder` | 52 | BCrypt (`reautenticar`) |
| `auditoria` | 53 | `AuditoriaService` |
| `limitador` | 54 | `LimitadorLogin` |
| `maxIntentosReautenticacion` | 55 | `props.login().maxIntentosCuenta()`: **5**, la misma cifra que el cupo de login cuenta + IP |
| `tx` | 56 | `TransactionTemplate`: una transacción **programática** para `actualizar` |
| `disponibilidad` | 57–58 | `MfaDisponibilidad`. La Javadoc dice: «ÚNICA fuente de disponibilidad de métodos de segundo factor (la misma que usa `MfaService`)». |
| `factores` | 59 | `FactorMfaRepositorio`, para contar los factores activos por tipo |

## 2.1 Constructor (líneas 61–76)

- **A.** `public PoliticaAutenticacionService(PoliticaAutenticacionRepository, ConfiguracionOrganizacionRepository, UsuarioRepository, OrganizacionRepository, PasswordEncoder, AuditoriaService, LimitadorLogin, SeguridadProperties, PlatformTransactionManager, MfaDisponibilidad, FactorMfaRepositorio)`.
- **D.** Asigna los campos. Calcula `maxIntentosReautenticacion = props.login().maxIntentosCuenta()` y crea `tx = new TransactionTemplate(tm)`, con propagación `REQUIRED` y el aislamiento por defecto de la base (READ COMMITTED en PostgreSQL).
- **E.** Lo inyectan, entre otros:
  - `SesionAutenticador`, `AuthService`, `MfaService`, `CambioPasswordService`, `UsuarioAdminService` y `SeguridadController`;
  - fuera del módulo, `agentes.servicio.AgenteService`, `integraciones.servicio.CredencialFuenteService`, `CredencialSalienteService` y `integraciones.config.WazuhPullConfig`.
- **Ciclo de beans.** No hay: ninguno de sus colaboradores depende de él.

## 2.2 `public PoliticaAutenticacion efectiva(UUID organizacionId)` (líneas 78–81)

- **B.** Devuelve la política vigente, la virtual si no hay fila. «No inserta nada».
- **D.** `return politicas.findById(organizacionId).orElseGet(() -> PoliticaAutenticacion.porDefecto(organizacionId));`.
  - `findById` (heredado de `CrudRepository`) emite `SELECT … FROM politicas_autenticacion WHERE organizacion_id = ?`, por la clave primaria.
  - `orElseGet` crea la virtual solo si hace falta.
- **Transacción.** El método no la declara: usa la del llamador o, si no hay, la de Spring Data para la lectura.
- **E. Llamadores:**
  - `estadoPassword` (línea 226);
  - `MfaService.java:122, 134, 146, 199, 273, 411, 454`;
  - `CambioPasswordService.java:87`;
  - `UsuarioAdminService.java:87`.
- **Costo por petición.** En una petición autenticada, `SesionAutenticador` llama a `estadoPassword` (una lectura) y, si hay MFA disponible, `MfaService.inscripcionRequerida` vuelve a llamar a `efectiva` (otra lectura de la **misma** fila). No hay caché. Es una observación de rendimiento, de bajo impacto: lectura por clave primaria.

## 2.3 `public PoliticaAutenticacionResponse obtener(UsuarioAutenticado actor)` (líneas 83–88)

- **A.** `@Transactional(readOnly = true)`.
- **B.** Atiende `GET /api/seguridad/politica`.
- **D.**
  1. `org = actor.organizacionId()`: la organización **de la sesión**.
  2. `fila = politicas.findById(org)`.
  3. `respuesta(org, fila.orElseGet(() -> porDefecto(org)), fila.isPresent())`: el tercer argumento, `personalizada`, indica si existe la fila.
- **F.** `PoliticaAutenticacionResponse`. Sin escritura.
- **I.** `SeguridadPoliticaIT.sinFilaDevuelveLaPoliticaPorDefectoVirtualSinInsertar` y `laPoliticaDeUnaOrganizacionNoCambiaLaDeOtra`.

## 2.4 `public PoliticaAutenticacionResponse actualizar(UsuarioAutenticado actor, ActualizarPoliticaRequest req)` (líneas 90–97)

- **A.** Sin anotaciones. Javadoc (90–93): la reautenticación va **antes** de la transacción, para que su fallo se audite en una transacción propia sin competir con el bloqueo de la organización.
- **D.**
  1. `reautenticar(actor, req.passwordActual(), "POLITICA_AUTENTICACION")`. Si falla, lanza 403 o 429 y no se abre ninguna transacción.
  2. `return tx.execute(s -> aplicar(actor, req));`: ejecuta `aplicar` en una transacción. Si `aplicar` lanza una `RuntimeException`, como `ApiException`, `TransactionTemplate` hace **rollback** y la relanza.
- **Por qué una transacción programática y no `@Transactional`.** Porque `aplicar` es **privado** y se llama desde la misma clase. Una anotación en un método privado, o una autollamada, **no** pasaría por el proxy de Spring y no tendría efecto. `TransactionTemplate` evita ese problema.
- **E.** Lo llama `SeguridadController.actualizar` (línea 39).

## 2.5 `public void reautenticar(UsuarioAutenticado actor, String password, String contexto)` (líneas 99–120)

### A–B

- **Javadoc (99):** reautenticación reciente por contraseña para operaciones sensibles (403, nunca 401; limitada por usuario).
- **Qué es la reautenticación.** Pedir otra vez la contraseña antes de una acción grave, aunque haya una sesión válida. Protege frente a una sesión ajena abierta o a una cookie robada: quien no conoce la contraseña no puede cambiar la política, exigir cambios ni inscribir el MFA.

### C. Entradas

| Parámetro | Procedencia |
|---|---|
| `actor` | El principal |
| `password` | `passwordActual` de un DTO validado (`@NotBlank`, máximo 128, sin NUL) |
| `contexto` | Un literal que identifica la operación; va a la auditoría. Debe pasar la validación `[A-Za-z0-9_,:. -]{1,300}` de `AuditoriaService.json`. |

### D. Ejecución

| Líneas | Paso |
|---|---|
| 101 | `clave = "reauth:" + actor.usuarioId()`: un contador **por usuario**, compartido por todas las operaciones |
| 102–105 | `espera = limitador.reservar(clave, maxIntentosReautenticacion)`. Si es mayor que 0: 429 `DEMASIADOS_INTENTOS` con `Retry-After`. Cada intento, **también los correctos**, consume un cupo, que se reinicia al acertar (línea 119). |
| 107–109 | `ok = usuarios.findByIdAndOrganizacionIdAndDeletedAtIsNull(...).filter(Usuario::estaVigente).map(u -> encoder.matches(password, u.getPasswordHash())).orElse(false)`. Relee el usuario (su hash **actual**) y compara con BCrypt. Si el usuario no existe o no está vigente, `ok = false`. |
| 110–112 | `catch (IllegalArgumentException e) { ok = false; }`: `BCryptPasswordEncoder.matches` puede lanzar esa excepción ante un hash con formato inválido (comportamiento conocido de Spring Security; aquí se neutraliza) |
| 113–118 | Si `!ok`: (a) `auditoria.registrar(org, actor, "REAUTENTICACION_FALLIDA", "usuario", actor, contexto)`, en una transacción propia; (b) `throw new ApiException(403, "REAUTENTICACION_REQUERIDA", "Confirme su contrasena actual para continuar.")`. El comentario de la línea 116 explica el 403: «un 401 haría cerrar la sesión al frontend por una clave mal escrita» (ver `http.ts:172`). |
| 119 | `limitador.reiniciar(clave)` tras el éxito |

### E. Llamadores (14)

| Archivo y línea | Contexto |
|---|---|
| `PoliticaAutenticacionService.java:95` | `POLITICA_AUTENTICACION` |
| `UsuarioAdminService.java:135` y `:160` | Exigir el cambio de contraseña; restablecer el MFA |
| `MfaService.java:291, 348, 424, 445` | Inscribir TOTP y correo; regenerar códigos; revocar un factor |
| `agentes/servicio/AgenteService.java:122, 153` | Operaciones sensibles sobre agentes Wazuh |
| `integraciones/servicio/CredencialFuenteService.java:85, 127, 145` | Credenciales de fuentes |
| `integraciones/servicio/CredencialSalienteService.java:90, 125` | Credenciales salientes |

Es la **reautenticación común del monolito**: tres módulos dependen de este método.

### F. Salida y efectos

`void` si la contraseña es correcta. Si no, lanza 403 o 429.

| Caso | Efectos |
|---|---|
| Fallo | Un cupo consumido y una fila `REAUTENTICACION_FALLIDA` |
| Éxito | Cupo reiniciado |

Si el llamador está dentro de una transacción (`UsuarioAdminService` con `@Transactional`), el 403 provoca su rollback, pero la auditoría ya está confirmada (`REQUIRES_NEW`).

### G. Escenarios

| Intento | Resultado |
|---|---|
| Contraseña correcta | Continúa; contador a 0 |
| 1.º a 5.º incorrectos | 403 `REAUTENTICACION_REQUERIDA` y auditoría |
| 6.º en la ventana | 429, sin comprobar la contraseña |
| Sesión de un usuario desactivado | No llega aquí (el filtro responde 401 antes) |

### H. Justificación

La reautenticación en cada operación sensible es una práctica estándar de «autenticación escalonada» (*step-up*).

| Opción | Comentario |
|---|---|
| La actual (contraseña cada vez) | Simple |
| Una «reautenticación reciente válida N minutos» | Evitaría pedirla repetidamente, pero exige guardar estado |

### I. Pruebas

- `SeguridadPoliticaIT.reautenticacionIncorrectaDa403SinCambiosYSeAudita`.
- `ExigirCambioPasswordIT.reautenticacionIncorrectaOAusenteNoCambiaNada`.
- Las pruebas de MFA, agentes y credenciales lo ejercitan de forma indirecta.

## 2.6 `private PoliticaAutenticacionResponse aplicar(UsuarioAutenticado actor, ActualizarPoliticaRequest req)` (líneas 122–183)

### A–B

Es privado y se ejecuta **dentro** de `tx.execute`. Reemplaza la política completa (`PUT`), con un diff auditado.

### D. Ejecución por bloques

| Líneas | Bloque | Qué y por qué |
|---|---|---|
| 123–124 | `organizaciones.bloquear(org)` | `OrganizacionRepository.bloquear`: `@Lock(PESSIMISTIC_WRITE)` sobre la fila de `organizaciones`, que emite `SELECT … FOR UPDATE`. **Serializa** dos actualizaciones simultáneas de la política, y también los cambios de administradores y de configuración, que bloquean la misma fila (`UsuarioAdminService.java:108`, `ConfiguracionOrganizacionService.java:66`). Como la entidad no tiene `@Version`, este bloqueo es lo que evita perder actualizaciones. El `Optional` devuelto se ignora: la organización existe porque la sesión es válida. |
| 125 | `validarLimites(req)` | §2.7. Solo comprueba la petición. |
| 126 | `validarMfa(req)` | §2.8 |
| 127–129 | `fila = politicas.findById(org); nueva = fila.isEmpty(); p = fila.orElseGet(() -> new PoliticaAutenticacion(org));` | Si no hay fila, se parte de una entidad **nueva** con los valores por defecto |
| 130–135 | Si se retira un método MFA en uso, 409 `METODO_MFA_EN_USO` | Si el método **estaba** permitido (`p.isTotpPermitido()`), la petición lo retira (`!req.totpPermitido()`) y existen factores **ACTIVOS** de ese tipo en la organización (`factores.contarActivosPorTipo(org, FactorMfa.TOTP) > 0`), se rechaza. Lo mismo con el correo. El comentario de la línea 130 aclara que el mensaje no enumera usuarios. `contarActivosPorTipo` es SQL JDBC (`FactorMfaRepositorio.java:119`), aislado por organización. |
| 136 | `ahora = Instant.now()` | |
| 138–143 | Listas `agregados` y `retirados`; si es `nueva`, añaden `personalizada:true` y `personalizada:false` | Así la creación de la fila siempre es un cambio auditable, aunque los valores sean iguales a los por defecto |
| 144–145 | `activada = !req.rotacionHabilitada() ? null : p.isRotacionHabilitada() ? p.getRotacionActivadaAt() : ahora;` | Ternario anidado (comentario de la línea 144). Si la rotación se **apaga**, la fecha pasa a `null`. Si ya estaba **encendida**, se **conserva** la fecha original, para no reiniciar los vencimientos. Si se **enciende** ahora (de falso a verdadero), es `ahora`. Esa fecha es la base del vencimiento de las cuentas sin `password_cambiada_at` (`PoliticaVencimiento.vencimiento`). |
| 146–158 | 13 llamadas a `diff(campo, antes, despues, agregados, retirados)` | Una por campo configurable: rotación (3), longitud, 4 clases, bloqueo de reutilización, historial y MFA (3). `rotacionActivadaAt` **no** se compara, porque es derivado. |
| 159–161 | `if (agregados.isEmpty()) return respuesta(org, p, true);` | Sin cambios, no hay escritura ni auditoría (comentario de la línea 160). Solo puede ocurrir con una fila existente: con `nueva`, `agregados` ya contiene `personalizada:true`. |
| 163–178 | 16 *setters* | Copian los 13 valores de la petición, más `rotacionActivadaAt = activada`, `actualizadaPor = actor.usuarioId()` y `updatedAt = ahora` |
| 179 | `p = politicas.saveAndFlush(p)` | **Fila nueva:** la entidad no implementa `Persistable` y tiene el id asignado, así que Spring Data la trata como existente y llama a `merge`, que hace un `SELECT` por la clave primaria (sin resultado) y luego un `INSERT`. **Fila existente:** `UPDATE`. `flush` envía el SQL ya, dentro de la transacción. Las restricciones `CHECK` de la base actúan aquí; una violación lanza `DataIntegrityViolationException`, que se traduce en 409 `CONFLICTO` (`GlobalExceptionHandler`). |
| 180–181 | `auditoria.registrarCambio(org, actor, "POLITICA_AUTENTICACION_ACTUALIZADA", "politica_autenticacion", org, "politica", agregados, retirados)` | En la **misma** transacción (`repo.save`): si la auditoría falla, se revierte el cambio. Genera JSON `{"ref":"politica","agregados":[…],"retirados":[…]}`, ordenado, y cada valor debe cumplir `[A-Za-z0-9_:. -]{1,120}` (`AuditoriaService.seguro`). Los valores son booleanos, números y `DIAS`/`MESES`/`ANIOS`, siempre válidos. |
| 182 | `return respuesta(org, p, true)` | |

### Efectos sobre PostgreSQL

| Efecto | Detalle |
|---|---|
| Bloqueo | `SELECT … FOR UPDATE` sobre `organizaciones` hasta el `COMMIT` |
| Escritura | `INSERT` o `UPDATE` de `politicas_autenticacion` |
| Auditoría | `INSERT` en `eventos_auditoria` |
| Trigger | En un `UPDATE`, `trg_politicas_autenticacion_updated` ejecuta `fn_actualizar_updated_at` (`NEW.updated_at := now()`, esquema líneas 58–65 y 2732). `now()` en PostgreSQL es la hora de **inicio de la transacción**. |

**Desfase menor.** Por ese trigger, el `updated_at` guardado no es exactamente el `ahora` de Java. Hibernate no relee la fila, así que la respuesta devuelve el valor Java y no el de la base. La diferencia es de milisegundos.

### G. Escenarios (ilustrativos)

| Petición | Resultado |
|---|---|
| Primera vez, con los valores por defecto | `INSERT`; auditoría con `personalizada:true`; 200 |
| Misma política que la existente | Sin escritura; 200 |
| Encender la rotación con 90 DIAS | `rotacionActivadaAt = ahora`; diff `rotacionHabilitada:false → true` |
| Cambiar de 90 a 120 DIAS con la rotación ya encendida | `rotacionActivadaAt` se **conserva** |
| Retirar TOTP con factores TOTP activos | 409 `METODO_MFA_EN_USO`; rollback |

### I. Pruebas

`SeguridadPoliticaIT`:
- `actualizaPersisteYAuditaElDiffSinValoresSensibles`
- `rotacionActivadaAtSoloCambiaEnLaTransicionDeApagadoAEncendido`
- `mfaObligatorioYMetodosNoDisponiblesDan409`
- `laPoliticaDeUnaOrganizacionNoCambiaLaDeOtra`

**No se localizó ninguna prueba de:** `METODO_MFA_EN_USO`, ni de dos actualizaciones simultáneas.

## 2.7 `private void validarLimites(ActualizarPoliticaRequest req)` (líneas 185–202)

- **Javadoc:** son los límites aprobados (M3). Con la rotación activa: de 7 días a 3 años según la unidad (DIAS 7..1095, MESES 1..36, ANIOS 1..3). Por debajo de 30 días exige una confirmación reforzada. El mínimo de longitud (15) lo impone el DTO.
- **D.**
  1. `if (!req.rotacionHabilitada()) return;`: con la rotación apagada, el intervalo **no** se valida aquí. Solo aplican el DTO (1..3650) y el `CHECK` de la base, y el valor se guarda tal cual. Al encenderla más adelante, la nueva petición pasará por esta validación.
  2. `v = req.rotacionIntervaloValor()`.
  3. `max = switch (unidad) { case "DIAS" -> 1095; case "MESES" -> 36; default -> 3; }`: una **expresión `switch`** de Java 14 o posterior. El `default` cubre `ANIOS`, porque el DTO ya restringe con `@Pattern(DIAS|MESES|ANIOS)`.
  4. `min = "DIAS".equals(unidad) ? 7 : 1`.
  5. Si `v < min || v > max`: 400 `ROTACION_FUERA_DE_LIMITES`, «El intervalo de renovación debe estar entre 7 días y 3 años».
  6. Si la unidad es `DIAS`, `v < 30` y `confirmarRotacionCorta` no es `TRUE`: 409 `CONFIRMACION_REQUERIDA`. `Boolean.TRUE.equals(...)` trata el `null` como «no confirmado», lo que resuelve la duda que dejó abierta `03_DTOS…` §8.
- **Nota.** `MESES = 1` (unos 30 días) no exige confirmación, aunque sea casi igual que `DIAS = 29`, que sí la exige.

| Petición | Resultado |
|---|---|
| Apagada, 2 DIAS | Pasa (no se valida) |
| DIAS 6 | 400 |
| DIAS 20, sin confirmar | 409 |
| DIAS 20, `confirmarRotacionCorta = true` | Pasa |
| MESES 37 | 400 |
| ANIOS 3 | Pasa |

- **I.** `SeguridadPoliticaIT.limitesDeRotacionYConfirmacionReforzadaMenorDe30Dias` y `valoresInvalidosDan400`.

## 2.8 `private void validarMfa(ActualizarPoliticaRequest req)` (líneas 204–215)

- **Javadoc:** el MFA obligatorio exige un método operativo; un método solo se permite si está disponible en el despliegue.
- **D.**
  1. `mfaObligatorio && !disponibilidad.totp() && !disponibilidad.correo()`: 409 `MFA_NO_DISPONIBLE`.
  2. `(totpPermitido && !disponibilidad.totp()) || (correoOtpPermitido && !disponibilidad.correo())`: 409 `METODO_MFA_NO_DISPONIBLE`.
  3. `mfaObligatorio && !totpPermitido && !correoOtpPermitido`: 400 `MFA_SIN_METODO`. Coincide con el `CHECK ck_politicas_auth_mfa_posible` de la base.
- **Observación (hallazgo H-26).** La regla 2 se evalúa **antes** de la comprobación de «método en uso» de `aplicar`. Supongamos una organización que tiene `totpPermitido = true` y factores TOTP activos, y que después el **despliegue** desactiva TOTP (`totp-disponible=false`):
  - cualquier `PUT` que mantenga `totpPermitido = true` falla con `METODO_MFA_NO_DISPONIBLE`;
  - cualquier `PUT` que lo ponga en `false` falla con `METODO_MFA_EN_USO`.

  El administrador queda **sin poder modificar ningún campo de la política**, incluidos los ajenos al MFA, hasta que el despliegue vuelva a habilitar TOTP o desaparezcan los factores activos. Lo deduje del orden del código; ninguna prueba cubre el caso.
- **I.** `SeguridadPoliticaIT.mfaObligatorioYMetodosNoDisponiblesDan409`.

## 2.9 `private static void diff(String campo, Object antes, Object despues, List<String> agregados, List<String> retirados)` (líneas 217–222)

- **D.** `if (!String.valueOf(antes).equals(String.valueOf(despues))) { retirados.add(campo + ":" + antes); agregados.add(campo + ":" + despues); }`.
  - Compara las **representaciones de texto**. Así funciona igual con `boolean` (convertido automáticamente en `Boolean`), `int` frente a `Integer`, y `String`.
  - Los primitivos `antes` y los `Integer` y `Boolean` del DTO, tras el *autoboxing*, se comparan como texto (`"90"` frente a `"90"`).
- **Efecto.** Añade un par a cada lista, solo si cambió el valor.
- **Ejemplo.** `diff("longitudMinima", 15, 20, …)` añade `retirados ["longitudMinima:15"]` y `agregados ["longitudMinima:20"]`.

## 2.10 `public EstadoPassword estadoPassword(Usuario u, Instant ahora)` (líneas 224–232)

- **Javadoc:** es el estado de la contraseña según la política **vigente ahora**. Se evalúa en cada petición, así que un token antiguo no elude el vencimiento.
- **D.**
  1. `p = efectiva(u.getOrganizacionId())`.
  2. `venc = p.isRotacionHabilitada() ? PoliticaVencimiento.vencimiento(p, u.getPasswordCambiadaAt(), zonaDe(org)) : Optional.empty()`. Sin rotación, ni siquiera se consulta la zona.
  3. `vencida = venc.filter(v -> PoliticaVencimiento.vencida(v, ahora)).isPresent()`.
  4. `return new EstadoPassword(u.isCambioPasswordObligatorio() || vencida, venc.orElse(null))`.
- **E.** Llamadores: `SesionAutenticador.java:70` (en **cada** petición) y `AuthService.java:149` (`/me`).

| `cambioPasswordObligatorio` | Rotación | Vencimiento | `cambioRequerido` | `venceEn` |
|---|---|---|---|---|
| `false` | Apagada | — | `false` | `null` |
| `true` | Apagada | — | `true` | `null` |
| `false` | 90 DIAS, cambio hace 100 días | Pasado | `true` | La fecha |
| `false` | 90 DIAS, cambio hace 10 días | Futuro | `false` | La fecha |
| `false` | Encendida, `passwordCambiadaAt = null` y `rotacionActivadaAt = null` | `Optional.empty()` | `false` | `null` |

El último caso es imposible por el `CHECK ck_politicas_auth_rotacion_activada`.

- **I.** `CambioPasswordIT.contrasenaVencidaBloqueaEndpointsNormalesPeroPermiteMeCambiarYLuegoAcceder`, `usuarioMigradoSinFechaNoVenceHastaLaActivacionMasElIntervalo` y `SesionCookieIT.unaCookieValidaNoOmiteElVencimientoDeLaContrasena`.

## 2.11 `ZoneId zonaDe(UUID organizacionId)` (líneas 234–240): la dependencia hacia `organizaciones`

- **A.** De paquete (sin modificador), así que se puede probar desde el mismo paquete.
- **D.**

  ```java
  try {
      return configuraciones.findById(organizacionId).map(c -> ZoneId.of(c.getZonaHoraria())).orElse(ZONA_POR_DEFECTO);
  } catch (DateTimeException e) {
      return ZONA_POR_DEFECTO;
  }
  ```

  1. `configuraciones.findById(org)` (`organizaciones.repositorio.ConfiguracionOrganizacionRepository`, heredado de `JpaRepository`) emite `SELECT … FROM configuracion_organizacion WHERE organizacion_id = ?`.
  2. `.map(c -> ZoneId.of(c.getZonaHoraria()))`: `getZonaHoraria()` (`organizaciones/entidad/ConfiguracionOrganizacion.java:83`; el valor inicial en Java es `"America/La_Paz"`, línea 57). `ZoneId.of` convierte el texto IANA en una zona.
  3. Sin fila de configuración, `ZONA_POR_DEFECTO`.
  4. Un texto de zona inválido hace que `ZoneId.of` lance `DateTimeException` (o su subclase `ZoneRulesException`), y se usa la zona por defecto. **Falla abierta** a La Paz, sin registrar nada.
- **E.** Solo lo llama `estadoPassword` (línea 228), y solo si la rotación está habilitada.

**Relación con el ciclo arquitectónico (H-02).** Este método es **el único punto** en el que `seguridad` depende de `organizaciones`. Lo verifiqué: es el único import de `organizaciones` en todo el paquete `seguridad`. El sentido inverso, `organizaciones → seguridad`, es amplio (§5.1 de `02_MAPA_DE_DEPENDENCIAS.md`).

- **Consecuencia.** El ciclo de compilación existe por **un** campo y **una** llamada.
- **No hay ciclo de beans.** `ConfiguracionOrganizacionRepository` es una interfaz de Spring Data sin dependencias hacia `seguridad`.
- **Corrección mínima ya propuesta en H-02 (no aplicada).** Que `seguridad` declare una interfaz propia, `ZonaHorariaOrganizacion` con `ZoneId zonaDe(UUID)`, y que `organizaciones` la implemente. Solo cambiarían este campo, el constructor y una clase nueva en `organizaciones`.
- **Costo.** Una lectura de `configuracion_organizacion` en cada petición de una organización con rotación activa. Se suma a la lectura de la política (§2.2).
- **I.** `PoliticaVencimientoTest.laZonaCambiaElDiaCalendarioDeLaBase` prueba la zona en la función pura. **No se localizó ninguna prueba** del respaldo ante una zona inválida en `zonaDe`.

## 2.12 `private PoliticaAutenticacionResponse respuesta(UUID org, PoliticaAutenticacion p, boolean personalizada)` (líneas 242–248)

- **D.** Construye el record con 19 componentes:
  - los 14 valores de `p`, incluido `getLongitudMinima()`, que ya está elevado a 15 o más;
  - `personalizada`;
  - `new MetodosMfaDisponibles(disponibilidad.totp(), disponibilidad.correo())`, lo disponible en el **despliegue**;
  - `usuarios.contarActivos(org)` y `usuarios.contarActivosSinFechaDeCambio(org)`, dos `SELECT count`;
  - `personalizada ? p.getUpdatedAt() : null`.
- **Efecto.** Dos consultas de recuento por respuesta.
- **Para qué sirve.** Informa al administrador cuántas cuentas activas tiene y cuántas **no** tienen fecha de cambio. Esas cuentas vencerían a partir de la **activación** de la rotación, y el dato sirve para advertir antes de encenderla.

## 2.13 Defensa de `PoliticaAutenticacionService`

**En un minuto.** Este servicio guarda las reglas de contraseña y de MFA de cada organización. Si una organización no configuró nada, se usa una política virtual por defecto que no se escribe en la base. Para cambiar la política, el administrador debe reescribir su contraseña: es una reautenticación limitada a 5 intentos, que responde 403 para no cerrar la sesión. Después:
1. se bloquea la fila de la organización;
2. se validan los límites (de 7 días a 3 años, con confirmación por debajo de 30 días) y la disponibilidad del MFA;
3. se impide retirar un método MFA en uso;
4. se calcula el diff y se guarda el cambio junto con su auditoría, en la misma transacción.

Además, en cada petición calcula si la contraseña del usuario venció, según el calendario de la zona horaria de la organización.

**Preguntas:**

1. *«¿Por qué una transacción programática?»*
   Porque `aplicar` es privado. Una anotación `@Transactional` en un método privado, o una autollamada, no pasa por el proxy de Spring.
2. *«¿Qué impide que dos administradores se pisen?»*
   `organizaciones.bloquear(org)` (`FOR UPDATE`) al inicio de `aplicar`.
3. *«¿Por qué `rotacionActivadaAt` no cambia si ya estaba activa?»*
   Para no reiniciar los vencimientos de las cuentas migradas (líneas 144–145).
4. *«¿Dónde está el ciclo con Organizaciones?»*
   Solo en `zonaDe` (líneas 234–240), por la zona horaria.
5. *«¿Por qué la reautenticación responde 403 y no 401?»*
   Porque un 401 haría que el frontend cerrara la sesión (comentario de la línea 116).

**Errores que debe evitar:**
- Decir que la política por defecto está en la base.
- Decir que la rotación «obliga a cambiar la contraseña a todos al activarla»: el vencimiento se cuenta desde el último cambio o, si no se conoce, desde la activación.
- Decir que `estadoPassword` solo se evalúa al iniciar sesión.

---

# 3. `SeguridadController.java`

## 3.0 La clase

- **Anotaciones:** `@RestController` y `@RequestMapping("/api/seguridad")` (líneas 19–20).
- **Javadoc (18):** gestiona la política de la organización del usuario autenticado; **nunca** se recibe `organizacionId`.
- **Campo:** `private final PoliticaAutenticacionService politicas` (línea 23).
- **Frontend:** `frontend/src/features/seguridad/api/seguridadApi.ts:6–7` (`GET` y `PUT`).

## 3.1 Constructor `SeguridadController(PoliticaAutenticacionService)` (líneas 25–27)

Inyección por constructor.

## 3.2 `obtener(@AuthenticationPrincipal UsuarioAutenticado actor)` (líneas 29–33)

- **Anotaciones:** `@GetMapping("/politica")` y `@PreAuthorize("hasAuthority('PERM_SEGURIDAD_LEER')")`.
- **D.** `return politicas.obtener(actor);`.
- **F.** 200 con `PoliticaAutenticacionResponse`. Sin el permiso, 403. Sin sesión, 401.
- **I.** `SeguridadPoliticaIT.sinTokenDa401` y `sinPermisoDa403YConSoloLeerNoSePuedeEscribir`.

## 3.3 `actualizar(@AuthenticationPrincipal UsuarioAutenticado actor, @Valid @RequestBody ActualizarPoliticaRequest req)` (líneas 35–40)

- **Anotaciones:** `@PutMapping("/politica")` y `@PreAuthorize("hasAuthority('PERM_SEGURIDAD_CONFIGURAR')")`.
- **Validación.** `@Valid` aplica Bean Validation al DTO (§5.1) antes de entrar al método.
- **D.** `return politicas.actualizar(actor, req);`.

| Respuesta | Causa |
|---|---|
| 200 | Política actualizada |
| 400 | `VALIDACION_FALLIDA`, `ROTACION_FUERA_DE_LIMITES` o `MFA_SIN_METODO` |
| 403 | `ACCESO_DENEGADO` o `REAUTENTICACION_REQUERIDA` |
| 409 | `CONFIRMACION_REQUERIDA`, `MFA_NO_DISPONIBLE`, `METODO_MFA_NO_DISPONIBLE`, `METODO_MFA_EN_USO` o `CONFLICTO` |
| 429 | Demasiados intentos de reautenticación |

Al ser `PUT`, exige `Origin` y `X-XSRF-TOKEN` (filtro).

## 3.4 Defensa

**En un minuto.** Dos rutas: leer la política exige `SEGURIDAD_LEER`; reemplazarla exige `SEGURIDAD_CONFIGURAR`, un cuerpo válido y la contraseña del administrador. La organización siempre sale de la sesión.

**Error que debe evitar:** decir que se puede cambiar la política de otra organización enviando su id. El endpoint no lo acepta.

---

# 4. `PoliticaAutenticacionRepository.java`

`public interface PoliticaAutenticacionRepository extends JpaRepository<PoliticaAutenticacion, UUID>` (línea 10).

- **No declara métodos propios.**
- **Javadoc (9):** «La PK es la organización: no existe lectura cruzada entre organizaciones».
- **Métodos heredados que se usan:**
  - `findById(UUID)`: en `efectiva`, `obtener` y `aplicar`;
  - `saveAndFlush(PoliticaAutenticacion)`: en `aplicar`.
- **Aislamiento.** Como la clave primaria **es** el `organizacion_id`, `findById(actor.organizacionId())` solo puede devolver la política propia.

---

# 5. Records de `Dtos.java` relacionados

## 5.1 `ActualizarPoliticaRequest` (líneas 84–108)

**Javadoc (84):** es el reemplazo completo de la política de la organización del actor; nunca recibe `organizacionId`.

| Componente | Tipo | Anotaciones | Notas |
|---|---|---|---|
| `rotacionHabilitada` | `Boolean` | `@NotNull` | Se usan *wrappers* (`Boolean`, `Integer`) para que `@NotNull` detecte un campo **ausente** en el JSON. Un `boolean` primitivo valdría `false` por defecto. |
| `rotacionIntervaloValor` | `Integer` | `@NotNull @Min(1) @Max(3650)` | Igual que el `CHECK` de la base; los límites finos están en `validarLimites` |
| `rotacionIntervaloUnidad` | `String` | `@NotNull @Pattern(regexp = "DIAS\|MESES\|ANIOS")` | `@Pattern` exige que coincida la cadena completa |
| `longitudMinima` | `Integer` | `@NotNull @Min(15) @Max(128)` | El mínimo 15 está **aquí**; la base admitiría 12 |
| `exigirMayusculas`, `exigirMinusculas`, `exigirNumeros`, `exigirSimbolos`, `bloquearReutilizacion` | `Boolean` | `@NotNull` | |
| `historialCantidad` | `Integer` | `@NotNull @Min(1) @Max(10)` | Igual que el `CHECK` |
| `mfaObligatorio`, `totpPermitido`, `correoOtpPermitido` | `Boolean` | `@NotNull` | |
| `passwordActual` | `String` | `@NotBlank @Size(max = 128) @Pattern(SIN_NUL)` | Para `reautenticar` |
| `confirmarRotacionCorta` | `Boolean` | **Ninguna**: admite `null` | Su Javadoc está **dentro** de la lista de componentes (línea 102). `null` cuenta como «no confirmado» (§2.7). |

- **`toString()` (líneas 104–107):** devuelve `"ActualizarPoliticaRequest[passwordActual=***]"`. Oculta la contraseña y **omite** todo lo demás.
- **Desempaquetado en el servicio.** `req.rotacionHabilitada()` devuelve un `Boolean`, que en las condiciones se **desempaqueta** a `boolean`. Gracias a `@NotNull` nunca es `null` en ese punto; sin la validación, provocaría `NullPointerException`.
- **Pruebas.** `SeguridadPoliticaIT.valoresInvalidosDan400`. Las del `toString` no se localizaron.

## 5.2 `ReautenticacionRequest(@NotBlank @Size(max = 128) @Pattern(regexp = SIN_NUL) String passwordActual)` (líneas 109–116)

- **Javadoc (109):** reautenticación reciente del operador en operaciones sensibles.
- **`toString()` (líneas 112–115):** `"ReautenticacionRequest[passwordActual=***]"`.
- **Recibido por:**
  - `AdminController.java:78` (exigir el cambio) y `:87` (restablecer el MFA);
  - `MfaController.java:82` (inscribir TOTP) y `:92` (inscribir el correo).
- **Duplicado en otro módulo (H-27).** `integraciones/web/dto/FuentesDtos.java:58` declara **otro** `ReautenticacionRequest` con `@NotBlank @Size(max = 200)` y **sin** `@Pattern(SIN_NUL)`. Lo usa `integraciones/web/FuenteController.java:140`. Una contraseña con NUL llegaría a BCrypt en lugar de ser rechazada con 400. La contraseña real nunca coincidiría, así que el resultado sería 403. No se localizó ninguna prueba de ese caso.

## 5.3 `MetodosMfaDisponibles(boolean totp, boolean correo)` (línea 118)

- Record sin métodos propios.
- Se usa con dos significados distintos según el contexto:
  - disponibilidad del **despliegue**, en `respuesta` (§2.12) y en `MfaService.java:415`;
  - permisos de la **política**, en `MfaService.java:416`.

## 5.4 `PoliticaAutenticacionResponse` (líneas 184–190)

Tiene 19 componentes:
- `rotacionHabilitada`, `rotacionIntervaloValor`, `rotacionIntervaloUnidad` y `rotacionActivadaAt`;
- `longitudMinima`, `exigirMayusculas`, `exigirMinusculas`, `exigirNumeros` y `exigirSimbolos`;
- `bloquearReutilizacion` e `historialCantidad`;
- `mfaObligatorio`, `totpPermitido` y `correoOtpPermitido`;
- `personalizada` (si existe la fila);
- `metodosDisponibles` (del despliegue);
- `usuariosActivos` y `usuariosSinFechaDeCambio`;
- `actualizadaAt` (`null` con la política virtual).

No tiene métodos propios, y no contiene secretos: un `toString` implícito es seguro. Lo construye `PoliticaAutenticacionService.respuesta`.

---

# 6. Defensa conjunta (lote 4, parte A)

| Pregunta | Respuesta verificada |
|---|---|
| ¿Quién puede cambiar la política? | Quien tenga `SEGURIDAD_CONFIGURAR` **y** escriba su contraseña actual (`SeguridadController.java:36`, `PoliticaAutenticacionService.reautenticar`) |
| ¿Qué pasa si no hay política? | Rige la virtual `porDefecto`: sin rotación, 15 caracteres y sin MFA, sin insertar nada (`efectiva`, `obtener`) |
| ¿Se puede bajar el mínimo de 15? | No: el DTO impone `@Min(15)` y el *getter* aplica `Math.max(15, …)` (`PoliticaAutenticacion.java:98`) |
| ¿Cómo se audita un cambio? | `registrarCambio` guarda el diff (`agregados` y `retirados`) en la misma transacción. Si falla, no hay cambio. |
| ¿Qué tiene que ver Organizaciones? | Solo la zona horaria, para calcular el vencimiento (`zonaDe`); es el origen del ciclo H-02 |
