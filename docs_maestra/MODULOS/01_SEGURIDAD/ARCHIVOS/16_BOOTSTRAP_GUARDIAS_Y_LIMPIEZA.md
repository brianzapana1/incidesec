# Lote 5 (grupo D): inicialización y procesos programados

**Alcance:** `BootstrapRunner`, `BootstrapService` (con el record `Resultado`), `PerfilTestGuard` y `LimpiezaSesionesJob`.

Plantilla A–J. Código leído completo el 2026-11-20 (HEAD `2fd509b`). **No se ejecutó ninguna prueba ni ningún *bootstrap*.**

| Archivo (bajo `.../seguridad/servicio/`) | Líneas | Elementos (contrastados con `javap -p`) |
|---|---|---|
| `BootstrapRunner.java` | 48 | `@Component` condicional, 2 constantes, 3 campos, constructor y `run` |
| `BootstrapService.java` | 133 | `@Service`, el record anidado `Resultado`, 7 campos, constructor, `ejecutar` y `hay` |
| `PerfilTestGuard.java` | 33 | `@Component @Profile("test")`, constante, campo, constructor y `run` |
| `LimpiezaSesionesJob.java` | 30 | `@Configuration @EnableScheduling` condicional, 2 campos, constructor y `limpiar` |

**Relación con la regla del repositorio** (`CLAUDE.md`, «Base de datos»): `BootstrapRunner` acepta solo `Incidesec_test`, `incidesec_staging` o una base desechable `incidesec_recon_[a-z0-9]{8}`. `PerfilTestGuard` aborta si la base efectiva del perfil `test` no es `Incidesec_test`. Estas dos clases **son** esa regla en el código.

---

# 1. `BootstrapRunner.java`

## 1.0 La clase

```java
@Component
@ConditionalOnProperty(prefix = "incidesec.bootstrap", name = "enabled", havingValue = "true")
public class BootstrapRunner implements ApplicationRunner
```

- `@ConditionalOnProperty`: el *bean* **solo existe** si `incidesec.bootstrap.enabled=true`. Por defecto, `SeguridadProperties.Bootstrap.enabled` tiene `@DefaultValue("false")`, y la condición es `false` si la propiedad falta. Con el *bootstrap* apagado, la clase ni siquiera se instancia.
- Javadoc: no es un *endpoint*; antes de escribir comprueba la base **efectiva**.

| Constante o campo | Valor o uso |
|---|---|
| `BD_PERMITIDAS` | `Set.of("Incidesec_test", "incidesec_staging")`: constantes, no configurables, como `GuardiaBdPruebas` y `PerfilTestGuard` |
| `BD_RECONSTRUCCION` | `Pattern` `incidesec_recon_[a-z0-9]{8}`: la base desechable de `backend/scripts/reconstruir-bd.ps1` |
| `servicio`, `props`, `jdbc` | Las dependencias |

Constructor (33–37): asigna las tres.

## 1.1 `public void run(ApplicationArguments args)` (líneas 39–47)

- **A.** `@Override` de `ApplicationRunner`. Spring Boot lo ejecuta **una vez**, después de refrescar el contexto (con el servidor web ya escuchando).
- **B.** Ejecutar el *bootstrap* **solo** sobre una base permitida.
- **C.** `args`: no se usan.
- **D.**
  1. `efectiva = jdbc.queryForObject("SELECT current_database()", String.class)`: el nombre de la base a la que **realmente** está conectado el *pool*, no el que dice la URL de configuración (una URL podría apuntar a otro servidor con nombres repetidos, o a una base distinta por un alias).
  2. Si `efectiva` es `null` o no es exactamente (`Set.contains` usa `equals`, que distingue mayúsculas) una permitida, ni cumple `BD_RECONSTRUCCION` (`matches` exige la coincidencia **completa**): `IllegalStateException` («Bootstrap abortado ... No se escribió nada.»).
  3. `servicio.ejecutar(props.bootstrap())`.
- **F.** Una excepción en un `ApplicationRunner` hace **fallar el arranque**: Spring Boot cierra el contexto.
- **G.**

| Base efectiva | Resultado |
|---|---|
| `Incidesec_test` | Ejecuta |
| `incidesec_test` (minúscula) | Aborta |
| `incidesec_dev` | Aborta sin escribir |
| `incidesec_recon_ab12cd34` | Ejecuta |
| `incidesec_recon_AB12CD34` o `incidesec_recon_ab12cd345` | Aborta |

- **H.** Comprobar el nombre en el servidor, y no en el texto de la URL, cierra el error más grave posible: un *bootstrap* (que crea un administrador) sobre la base de desarrollo.
- **I.** `servicio/BootstrapRunnerTest` (5 pruebas): `aborta_sinEscribirNada_siLaBaseEfectivaEsIncidesecDev`, `laComparacionDeNombreDistingueMayusculas`, `staging_seAceptaSoloConSuNombreExacto`, `laBaseDesechableDeReconstruccionSoloConSuPatronExacto` y `ejecutaSoloSiLaBaseEfectivaCoincideExactamente`.

---

# 2. `BootstrapService.java`

## 2.0 La clase y el record `Resultado`

Javadoc: una reconciliación **idempotente** en **una** transacción (si algo falla, *rollback* total) que crea solo lo que falta. Un administrador que ya existe no se modifica (ni su contraseña ni su estado). Sin credenciales por defecto.

```java
public record Resultado(UUID organizacionId, UUID adminId, boolean organizacionCreada, boolean adminCreado)
```

Lo devuelve `ejecutar`. `BootstrapRunner` lo **ignora**; lo usan las pruebas (`AuditoriaBootstrapIT`). Métodos implícitos: constructor canónico, 4 accesores, `equals`, `hashCode` y `toString` (sin secretos).

Campos: `log`, `organizaciones`, `permisos`, `roles`, `usuarios`, `encoder` y `auditoria`. Constructor (44–52).

## 2.1 `@Transactional public Resultado ejecutar(Bootstrap p)` (líneas 54–128)

- **A.** Público y transaccional (`REQUIRED`). Lo llaman `BootstrapRunner.run` y las pruebas.
- **B.** Deja una organización utilizable con un rol `ADMIN` completo y un administrador que puede entrar.
- **C.** `p`: `SeguridadProperties.Bootstrap`, que llega solo por variables de entorno (`INCIDESEC_BOOTSTRAP_*`):
  - `orgId`, `orgDominio` y `orgNombre`;
  - `adminCorreo`, `adminNombre` y `adminPassword`;
  - su `toString` oculta la contraseña (`07_SEGURIDADPROPERTIES.md`).
- **D.**

| Líneas | Bloque |
|---|---|
| 56–59 | `correo = adminCorreo` sin espacios y en minúsculas. Vacío o sin `@`: `IllegalStateException("falta INCIDESEC_BOOTSTRAP_ADMIN_CORREO valido")`. Es una validación mínima, no un `@Email` |
| 60–64 | `PoliticaPassword.validar(adminPassword, correo)`. Si es débil: `IllegalStateException` con el motivo de la regla (nunca la clave). **No** aplica la política de la organización (todavía puede no existir) |
| 67–82 | **Organización (1):** <br>- con `orgId`: `findByIdAndDeletedAtIsNull(UUID.fromString(...))`; si no existe, `IllegalStateException`. Un `orgId` que no es UUID lanza `IllegalArgumentException` desde `UUID.fromString` (también aborta, con otro tipo de excepción); <br>- si no, por `orgDominio` (en minúsculas) con `buscarPorDominio`; <br>- si no se encuentra: exige `orgNombre` y crea `new Organizacion(nombre, dominio)` con `saveAndFlush`; `orgCreada = true` |
| 83–85 | Organización no vigente (inactiva o borrada): aborta |
| 87–89 | Si se creó: `registrarAtomico(orgId, null, "BOOTSTRAP", "organizacion", orgId, "ORGANIZACION_CREADA")` |
| 92–97 | **Catálogo (2):** lee los códigos existentes y, por cada entrada de `Permisos.CATALOGO` que falte, `permisos.save(new Permiso(...))`; después `flush()`. **No** actualiza las descripciones de los permisos existentes ni borra los sobrantes |
| 100–104 | **Rol ADMIN (3):** `buscarPorCodigo(orgId, "admin")`. Si no existe, crea `Rol(orgId, "ADMIN", "Administrador")` y audita `ROL_CREADO` |
| 105–107 | Asigna **todos** los permisos de la tabla (`findAll`) al rol `ADMIN` con `asignarPermiso` (`ON CONFLICT DO NOTHING`, idempotente). Así, un permiso nuevo del catálogo llega al `ADMIN` en el siguiente *bootstrap* |
| 110–119 | **Administrador (4):** `buscarPorCorreo(orgId, correo)`. Si no existe, crea el `Usuario` con `encoder.encode(password)` y `passwordCambiadaAt = now`, y audita `ADMIN_CREADO`. **No** fija `cambioPasswordObligatorio` (a diferencia de `UsuarioAdminService.crear`) |
| 122–124 | Un administrador **existente** recupera el rol `ADMIN` **solo** si la organización se quedó sin ningún administrador activo (`contarAdminsActivos(orgId, usuario) == 0`). Así, reiniciar con el *bootstrap* encendido no deshace una degradación deliberada |
| 126–127 | `log.info("Bootstrap completado: organizacion=... (creada=...) admin creado=...")`, sin el correo ni la contraseña, y el `Resultado` |

- **E.** `PoliticaPassword`, `OrganizacionRepository`, `PermisoRepository`, `RolRepository`, `UsuarioRepository`, `PasswordEncoder` y `AuditoriaService.registrarAtomico` (con `actorId = null`, es decir, el sistema).
- **F.** Inserciones en `organizaciones`, `permisos`, `roles`, `rol_permisos`, `usuarios`, `usuario_roles` y `eventos_auditoria`, todas en una transacción.
- **G.**

| Escenario | Resultado |
|---|---|
| Base vacía con nombre, dominio, correo y una contraseña fuerte | Organización, 37 permisos, `ADMIN` y administrador creados; `Resultado(…, true, true)` |
| Segunda ejecución idéntica | Nada nuevo; `Resultado(…, false, false)` |
| El administrador fue degradado a propósito y hay otro administrador | No recupera el rol |
| La organización se quedó sin administradores | El administrador configurado recupera el rol `ADMIN` |
| Contraseña débil | Aborta sin crear nada |
| `orgId` de una organización inexistente | Aborta sin crear nada |

- **H.**
  - Una sola transacción da el «todo o nada».
  - La idempotencia permite dejar el *bootstrap* encendido en `staging` sin efectos acumulados.
  - Proteger una degradación deliberada evita que un reinicio anule una decisión de seguridad.
- **Límite.** El administrador creado por el *bootstrap* no queda obligado a cambiar la contraseña al primer acceso. La contraseña la eligió quien despliega, por variable de entorno; es coherente con el uso de laboratorio y de *staging*, pero distinto de un alta administrativa (O-5.20).
- **I.** `AuditoriaBootstrapIT` (8 pruebas):
  - `elBootstrapEstaApagadoPorDefectoYEnElPerfilDePruebas`;
  - `bootstrapCreaOrganizacionRolPermisosYAdministradorQuePuedeEntrar`;
  - `bootstrapEsIdempotenteYNoToca_unAdministradorExistente`;
  - `reiniciarConElBootstrapEncendidoNoRestauraElRolAdminDeUnaDegradacionDeliberada`;
  - `bootstrapRecuperaElRolAdminSiLaOrganizacionSeQuedoSinAdministradores`;
  - `bootstrapRechazaClavesDebilesSinCrearNada`;
  - `bootstrapConOrganizacionInexistenteFallaSinCrearNada`;
  - además, las dos pruebas de auditoría del mismo archivo (`eventoDeAuditoriaNoSePuedeModificarNiEliminar` y `auditoriaRechazaMotivosQueNoSonLiteralesInternos`).

## 2.2 `private static boolean hay(String s)` (líneas 130–132)

`s != null && !s.isBlank()`. Una variable de entorno definida pero vacía cuenta como ausente.

---

# 3. `PerfilTestGuard.java`

## 3.0 La clase

`@Component @Profile("test") implements ApplicationRunner`. Javadoc: el perfil `test` relaja BCrypt y los límites. Para que esos valores no se usen por accidente en otro entorno, el perfil solo puede arrancar si la base efectiva es exactamente `Incidesec_test`. `BD_PERMITIDA = "Incidesec_test"`. Constructor (21–23): guarda `jdbc`.

## 3.1 `public void run(ApplicationArguments args)` (líneas 25–32)

- **D.** `SELECT current_database()`. Si no es igual (`equals`) a `Incidesec_test`: `IllegalStateException` («El perfil 'test' solo puede usarse con la base Incidesec_test (base efectiva: ...). Arranque abortado.»).
- **F.** Aborta el arranque. Como es un `ApplicationRunner`, corre con el puerto ya abierto: durante un instante el servidor escucha antes de cerrarse.
- **Relación con `GuardiaBdPruebas`** (en las pruebas, fuera de `seguridad/main`): esa guardia protege la suite de pruebas; esta, el **arranque** de la aplicación con el perfil `test`. Son dos capas.
- **I.** `servicio/PerfilTestGuardTest`: `elPerfilTestSoloArrancaContraIncidesecTest` y `elPerfilTestAbortaContraDevCualquierOtraBaseOMinusculas`.

---

# 4. `LimpiezaSesionesJob.java`

## 4.0 La clase

```java
@Configuration
@EnableScheduling
@ConditionalOnProperty(prefix = "incidesec.sesion", name = "limpieza-activa", havingValue = "true")
public class LimpiezaSesionesJob
```

- Javadoc: **apagado por defecto** (`incidesec.sesion.limpieza-activa=false`); corre una vez al día.
- `@EnableScheduling` aparece también en `backend/src/main/java/com/incidesec/backend/Planificador.java`, que enciende el planificador por defecto (`incidesec.planificador.habilitado`, `matchIfMissing = true`). Su Javadoc explica que, hasta el 2026-11-15, `@EnableScheduling` existía solo aquí, así que fuera de `staging` ninguna tarea programada se ejecutaba. Hoy la anotación de esta clase es **redundante** e inofensiva: repetir `@EnableScheduling` no crea un segundo planificador. Las pruebas de integración apagan el planificador (`application-test.properties`) e invocan las tareas directamente.
- Campos: `log` y `sesiones` (`SesionService`). Constructor (22–24).

## 4.1 `void limpiar()` (líneas 26–29)

- **A.** `@Scheduled(cron = "${incidesec.sesion.limpieza-cron:0 30 3 * * *}")`. Visibilidad de paquete: Spring lo invoca por reflexión.
- **B.** Borra físicamente las sesiones vencidas o revocadas antes de la retención configurada.
- **D.** `log.info("Limpieza de sesiones vencidas: {} eliminadas", sesiones.limpiarVencidas(Instant.now()))`.
- **Expresión cron de Spring** (6 campos: segundo, minuto, hora, día, mes, día de la semana): `0 30 3 * * *` = todos los días a las **03:30:00**, en la zona horaria de la JVM (no se fija `zone`).
- **E.** `SesionService.limpiarVencidas` (`02_TOKEN_AUTENTICADOR_Y_SESION.md`; usa `incidesec.sesion.retencion-dias`).
- **F.** Un `DELETE` sobre `sesiones` y una línea de log. Una excepción no detiene el planificador: Spring la registra y la ejecución siguiente se intenta igual.
- **I.** No hay una prueba del *job* en sí (`grep LimpiezaSesionesJob` en `src/test` no encuentra nada). `limpiarVencidas` se prueba en `SesionServiceTest` (línea 107) y en `SesionesIT.laLimpiezaEliminaSoloSesionesMuertasHaceMasDeLaRetencion` y `laLimpiezaNuncaTocaSesionesDeOtraOrganizacionVigentes`.

---

# 5. Defensa del grupo D

- *«¿Cómo se crea el primer administrador sin una contraseña por defecto en el código?»* Con el *bootstrap*, que solo existe si se enciende por variable de entorno, solo actúa sobre una base de nombre exacto permitido, exige una contraseña fuerte por variable de entorno y queda auditado como `BOOTSTRAP`.
- *«¿Qué impide que una prueba borre datos de desarrollo?»* `PerfilTestGuard` (aplicación) y `GuardiaBdPruebas` (suite): el perfil `test` no arranca fuera de `Incidesec_test`.
- *«¿Las sesiones vencidas se acumulan?»* Sí, si la limpieza está apagada (el valor por defecto). Una sesión vencida **no sirve** para autenticarse (`SesionService` comprueba `expira_at`); solo ocupa espacio. La limpieza es una tarea de mantenimiento opcional.

# 6. Observaciones de este documento

| Id | Observación | Evidencia | Tipo |
|---|---|---|---|
| O-5.20 | El administrador creado por el *bootstrap* no queda con `cambioPasswordObligatorio = true` | `BootstrapService.java:114–116` frente a `UsuarioAdminService.java:97` | Decisión a confirmar |
| O-5.21 | `PerfilTestGuard` y `BootstrapRunner` comprueban la base en un `ApplicationRunner`, es decir, con el puerto HTTP ya abierto (a diferencia de `DiagnosticoClaveTotp.exigirContinuidad`, que lo hace al construir el *bean*) | Ciclo de vida de Spring Boot | Ventana breve; diseño mejorable |
| O-5.22 | `@EnableScheduling` en `LimpiezaSesionesJob` es redundante con `Planificador` (resto del cambio del 2026-11-15) | `LimpiezaSesionesJob.java:14`; `Planificador.java` | Código redundante (cosmético) |
