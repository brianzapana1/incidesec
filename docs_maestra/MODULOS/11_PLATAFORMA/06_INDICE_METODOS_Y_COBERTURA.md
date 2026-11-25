# 11_PLATAFORMA — Índice de métodos y cobertura documental

> Creado el 2026-11-24 sobre `main` en `e5121dd`. El inventario se verificó con `javap -p` sobre `backend/target/classes` (clases del 2026-11-17 y del 2026-11-18; las fuentes del paquete no cambian desde `a85352a`, 2026-11-13) y contra el código fuente. Las líneas se comprobaron con un script.
>
> **Criterio:** `EXPLICADO_COMPLETO` significa que el elemento tiene una sección con la plantilla A–J. Los triviales comparten una sección o una fila de tabla con un A–J común, y cada uno tiene su fila aquí. Criterio de recuento: `01_INVENTARIO_Y_RESPONSABILIDADES.md` §1.

## 1. Totales

| Medida | Total | Explicado completo | Cobertura documental |
|---|---:|---:|---:|
| Archivos de producción | 10 | 10 | 100 % |
| Tipos (clases, interfaz y records) | 22 | 22 | 100 % |
| Métodos y constructores explícitos | 99 | 99 | 100 % |
| Archivos de prueba | 2 | 2 | 100 % |
| Pruebas `@Test` | 9 | 9 (descritas una por una) | 100 % |
| Flujos de punta a punta | 9 (P-01 a P-09) más el recorrido común | 9 | 100 % |

**Fórmula:** 99 / 99 × 100 = **100 %** de los métodos y constructores. No hay elementos parciales.

**Lo que esta cifra NO significa:**
- **No** es cobertura de pruebas, y las pruebas **no** se ejecutaron en esta tarea (`ARCHIVOS/07_PRUEBAS.md` §3 lista lo que no cubren).
- **Exactitud técnica:** cada afirmación se contrastó con el código. El POR_VERIFICAR sobre si `fuentes_integracion.configuracion_no_secreta` puede contener secretos quedó **resuelto** el 2026-11-24 en el bloque de Integraciones: lo que escribe el servidor (`verificacion` y `confirmacion`) no tiene secretos; lo que escribe el cliente bloquea las formas reconocibles, pero un valor aleatorio bajo una clave permitida no se puede descartar estáticamente (`../07_INTEGRACIONES/ARCHIVOS/03_FUENTES.md` §1.4, H-INT-01).

## 2. Tipos (22)

| # | Tipo | Archivo | Línea | Documento |
|---:|---|---|---:|---|
| 1 | `class PlataformaConfig` (`@Configuration`) | `PlataformaConfig.java` | 39 | `ARCHIVOS/01_CONFIGURACION_Y_BOOTSTRAP.md` §0 |
| 2 | `class PlataformaRepositorio` | `repositorio/PlataformaRepositorio.java` | 20 | `ARCHIVOS/02_REPOSITORIO.md` §0 |
| 3 | `record Admin` | ídem | 22 | `ARCHIVOS/02` §0.1 |
| 4 | `record Invitacion` | ídem | 30 | `ARCHIVOS/02` §0.1 |
| 5 | `record OrganizacionResumen` | ídem | 34 | `ARCHIVOS/02` §0.1 |
| 6 | `class PlataformaService` | `servicio/PlataformaService.java` | 35 | `ARCHIVOS/03_SERVICIO_PLATAFORMA.md` §1.0 |
| 7 | `record Inscripcion` | ídem | 37 | `ARCHIVOS/03` §1.0 |
| 8 | `record Creada` | ídem | 40 | `ARCHIVOS/03` §1.0 |
| 9 | `final class Tokens` | `servicio/Tokens.java` | 12 | `ARCHIVOS/03` §2 |
| 10 | `interface EnvioInvitacion` | `servicio/EnvioInvitacion.java` | 9 | `ARCHIVOS/03` §3 |
| 11 | `class InvitacionService` | `servicio/InvitacionService.java` | 25 | `ARCHIVOS/04_INVITACIONES.md` §0 |
| 12 | `record Datos` | ídem | 27 | `ARCHIVOS/04` §0 |
| 13 | `class PlataformaWazuhService` | `servicio/PlataformaWazuhService.java` | 32 | `ARCHIVOS/06_WAZUH_DEDICADAS.md` §0 |
| 14 | `class PlataformaController` (`@RestController`) | `web/PlataformaController.java` | 37 | `ARCHIVOS/05_WEB.md` §1.0 |
| 15 | `record Credenciales` | ídem | 39 | `ARCHIVOS/05` §1.0 |
| 16 | `record Confirmacion` | ídem | 47 | `ARCHIVOS/05` §1.0 |
| 17 | `record NuevaOrganizacion` | ídem | 55 | `ARCHIVOS/05` §1.0 |
| 18 | `record Token` | ídem | 59 | `ARCHIVOS/05` §1.0 |
| 19 | `record Activacion` | ídem | 66 | `ARCHIVOS/05` §1.0 |
| 20 | `class PlataformaSesionFilter` | `web/PlataformaSesionFilter.java` | 31 | `ARCHIVOS/05` §2.0 |
| 21 | `class PlataformaWazuhController` (`@RestController`) | `web/PlataformaWazuhController.java` | 27 | `ARCHIVOS/05` §3.0 |
| 22 | `record ConfirmarDedicada` | ídem | 29 | `ARCHIVOS/05` §3.0 |

Todos con el estado EXPLICADO_COMPLETO.

## 3. Métodos y constructores (99)

### 3.1 `PlataformaConfig.java` (8)

| # | Línea | Tipo | Elemento | Estado | Documento |
|---:|---:|---|---|---|---|
| 1 | 44 | METODO | `plataformaRepositorio(JdbcTemplate)` | EXPLICADO_COMPLETO | `ARCHIVOS/01` §1 |
| 2 | 53 | METODO | `validarUrl(String, boolean)` | EXPLICADO_COMPLETO | §2 |
| 3 | 68 | METODO | `plataformaService(…)` | EXPLICADO_COMPLETO | §3 |
| 4 | 79 | METODO | `invitacionService(…)` | EXPLICADO_COMPLETO (trivial) | §4 |
| 5 | 84 | METODO | `plataformaSesionFilter(PlataformaService, SeguridadProperties)` | EXPLICADO_COMPLETO (trivial) | §5 |
| 6 | 90 | METODO | `plataformaWazuhService(…)` | EXPLICADO_COMPLETO (trivial) | §6 |
| 7 | 97 | METODO | `registroFiltroPlataforma(PlataformaSesionFilter)` | EXPLICADO_COMPLETO | §7 |
| 8 | 110 | METODO | `plataformaBootstrap(…)` | EXPLICADO_COMPLETO | §8 |

### 3.2 `PlataformaRepositorio.java` (30)

| # | Línea | Tipo | Elemento | Estado | Documento |
|---:|---:|---|---|---|---|
| 9 | 25 | METODO | `Admin.toString()` | EXPLICADO_COMPLETO | `ARCHIVOS/02` §0.1 |
| 10 | 40 | CONSTRUCTOR | `PlataformaRepositorio(JdbcTemplate)` | EXPLICADO_COMPLETO (trivial) | §1 |
| 11 | 44 | METODO | `t(ResultSet, String)` | EXPLICADO_COMPLETO (trivial) | §1 |
| 12 | 50 | METODO | `esquemaDisponible()` | EXPLICADO_COMPLETO | §2 |
| 13 | 65 | METODO | `admin(ResultSet, int)` | EXPLICADO_COMPLETO (trivial) | §1 |
| 14 | 71 | METODO | `contarAdmins()` | EXPLICADO_COMPLETO | §3 |
| 15 | 75 | METODO | `adminPorCorreo(String)` | EXPLICADO_COMPLETO | §3 |
| 16 | 79 | METODO | `admin(UUID)` | EXPLICADO_COMPLETO (sin llamadores, H-PLA-12) | §3 |
| 17 | 83 | METODO | `crearAdmin(String, String, String, UUID)` | EXPLICADO_COMPLETO | §3 |
| 18 | 93 | METODO | `renovarAltaVencida(String, String, Duration)` | EXPLICADO_COMPLETO | §3 |
| 19 | 102 | METODO | `guardarTotpPendiente(UUID, String)` | EXPLICADO_COMPLETO | §3 |
| 20 | 107 | METODO | `confirmarTotp(UUID, long, String)` | EXPLICADO_COMPLETO | §3 |
| 21 | 116 | METODO | `consumirPaso(UUID, long)` | EXPLICADO_COMPLETO | §3 |
| 22 | 122 | METODO | `crearSesion(UUID, String, Instant, String)` | EXPLICADO_COMPLETO | §4 |
| 23 | 130 | METODO | `adminDeSesion(String)` | EXPLICADO_COMPLETO | §4 |
| 24 | 139 | METODO | `tocarSesion(String)` | EXPLICADO_COMPLETO | §4 |
| 25 | 143 | METODO | `revocarSesion(String)` | EXPLICADO_COMPLETO | §4 |
| 26 | 149 | METODO | `evento(UUID, String, UUID, String)` | EXPLICADO_COMPLETO | §5 |
| 27 | 156 | METODO | `dominioOcupado(String)` | EXPLICADO_COMPLETO | §6.1 |
| 28 | 162 | METODO | `crearOrganizacionPendiente(…)` | EXPLICADO_COMPLETO | §6.2 |
| 29 | 179 | METODO | `organizaciones(int)` | EXPLICADO_COMPLETO | §6.3 |
| 30 | 193 | METODO | `fijarActiva(UUID, boolean)` | EXPLICADO_COMPLETO | §6.4 |
| 31 | 199 | METODO | `crearInvitacion(…)` | EXPLICADO_COMPLETO | §7 |
| 32 | 206 | METODO | `revocarPendientes(UUID)` | EXPLICADO_COMPLETO | §7 |
| 33 | 210 | METODO | `marcarEnvio(UUID, String)` | EXPLICADO_COMPLETO | §7 |
| 34 | 214 | METODO | `invitacionPorHash(String)` | EXPLICADO_COMPLETO | §7 |
| 35 | 224 | METODO | `ultimaInvitacion(UUID)` | EXPLICADO_COMPLETO | §7 |
| 36 | 235 | METODO | `consumir(UUID)` | EXPLICADO_COMPLETO | §7 |
| 37 | 241 | METODO | `bloquearOrganizacion(UUID)` | EXPLICADO_COMPLETO | §7 |
| 38 | 246 | METODO | `activarAdmin(UUID, UUID, String)` | EXPLICADO_COMPLETO | §7.1 |

### 3.3 `PlataformaService.java` (16)

| # | Línea | Tipo | Elemento | Estado | Documento |
|---:|---:|---|---|---|---|
| 39 | 60 | CONSTRUCTOR | `PlataformaService(…)` | EXPLICADO_COMPLETO | `ARCHIVOS/03` §1.1 |
| 40 | 74 | METODO | `segundosSesion()` | EXPLICADO_COMPLETO (trivial) | §1.2 |
| 41 | 80 | METODO | `limitar(String, String)` | EXPLICADO_COMPLETO | §1.3 |
| 42 | 89 | METODO | `credenciales()` | EXPLICADO_COMPLETO (trivial) | §1.4 |
| 43 | 94 | METODO | `verificarPassword(String, String)` | EXPLICADO_COMPLETO | §1.5 |
| 44 | 102 | METODO | `exigirAltaVigente(Admin)` | EXPLICADO_COMPLETO | §1.6 |
| 45 | 109 | METODO | `inscribir(String, String, String)` | EXPLICADO_COMPLETO | §1.7 |
| 46 | 122 | METODO | `confirmar(String, String, String, String, String)` | EXPLICADO_COMPLETO | §1.8 |
| 47 | 141 | METODO | `iniciarSesion(String, String, String, String)` | EXPLICADO_COMPLETO | §1.9 |
| 48 | 154 | METODO | `sesion(String)` | EXPLICADO_COMPLETO | §1.10 |
| 49 | 161 | METODO | `cerrarSesion(Admin, String)` | EXPLICADO_COMPLETO (trivial) | §1.11 |
| 50 | 168 | METODO | `organizaciones()` | EXPLICADO_COMPLETO (trivial) | §1.12 |
| 51 | 172 | METODO | `crearOrganizacion(…)` | EXPLICADO_COMPLETO | §1.13 |
| 52 | 191 | METODO | `reenviarInvitacion(Admin, UUID)` | EXPLICADO_COMPLETO | §1.14 |
| 53 | 205 | METODO | `enviar(…)` | EXPLICADO_COMPLETO | §1.15 |
| 54 | 220 | METODO | `fijarEstado(Admin, UUID, boolean)` | EXPLICADO_COMPLETO | §1.16 |

### 3.4 `Tokens.java` (3) y `EnvioInvitacion.java` (2)

| # | Línea | Tipo | Elemento | Estado | Documento |
|---:|---:|---|---|---|---|
| 55 | 17 | CONSTRUCTOR | `private Tokens()` | EXPLICADO_COMPLETO (trivial) | `ARCHIVOS/03` §2 |
| 56 | 20 | METODO | `Tokens.nuevo()` | EXPLICADO_COMPLETO | §2 |
| 57 | 26 | METODO | `Tokens.hash(String)` | EXPLICADO_COMPLETO | §2 |
| 58 | 11 | METODO | `EnvioInvitacion.enviar(String, String, String, Duration)` (abstracto) | EXPLICADO_COMPLETO | §3.1 |
| 59 | 14 | METODO | `EnvioInvitacion.smtp(JavaMailSender, String)` | EXPLICADO_COMPLETO | §3.2 |

### 3.5 `InvitacionService.java` (6)

| # | Línea | Tipo | Elemento | Estado | Documento |
|---:|---:|---|---|---|---|
| 60 | 35 | CONSTRUCTOR | `InvitacionService(…)` | EXPLICADO_COMPLETO (trivial) | `ARCHIVOS/04` §1 |
| 61 | 42 | METODO | `noValida()` | EXPLICADO_COMPLETO (trivial) | §2 |
| 62 | 46 | METODO | `limitar(String)` | EXPLICADO_COMPLETO | §3 |
| 63 | 51 | METODO | `vigente(String)` | EXPLICADO_COMPLETO | §4 |
| 64 | 58 | METODO | `validar(String, String)` | EXPLICADO_COMPLETO | §5 |
| 65 | 64 | METODO | `aceptar(String, String, String)` | EXPLICADO_COMPLETO | §6 |

### 3.6 `PlataformaWazuhService.java` (7)

| # | Línea | Tipo | Elemento | Estado | Documento |
|---:|---:|---|---|---|---|
| 66 | 40 | CONSTRUCTOR | `PlataformaWazuhService(…)` | EXPLICADO_COMPLETO (trivial) | `ARCHIVOS/06` §0 |
| 67 | 46 | METODO | `dedicadas()` | EXPLICADO_COMPLETO (trivial) | §1 |
| 68 | 50 | METODO | `confirmar(Admin, UUID, String, String)` | EXPLICADO_COMPLETO | §2 |
| 69 | 80 | METODO | `retirar(Admin, UUID)` | EXPLICADO_COMPLETO | §3 |
| 70 | 96 | METODO | `descartarAcceso(Admin, UUID)` | EXPLICADO_COMPLETO | §4 |
| 71 | 108 | METODO | `cfg(Fila)` | EXPLICADO_COMPLETO (trivial) | §5 |
| 72 | 113 | METODO | `detalle(UUID, String, String)` | EXPLICADO_COMPLETO (trivial) | §5 |

### 3.7 `PlataformaController.java` (17)

| # | Línea | Tipo | Elemento | Estado | Documento |
|---:|---:|---|---|---|---|
| 73 | 42 | METODO | `Credenciales.toString()` | EXPLICADO_COMPLETO | `ARCHIVOS/05` §1.0 |
| 74 | 50 | METODO | `Confirmacion.toString()` | EXPLICADO_COMPLETO | §1.0 |
| 75 | 61 | METODO | `Token.toString()` | EXPLICADO_COMPLETO | §1.0 |
| 76 | 68 | METODO | `Activacion.toString()` | EXPLICADO_COMPLETO | §1.0 |
| 77 | 77 | CONSTRUCTOR | `PlataformaController(…)` | EXPLICADO_COMPLETO (trivial) | §1.1 |
| 78 | 86 | METODO | `inscribir(Credenciales, HttpServletRequest)` | EXPLICADO_COMPLETO | §1.2 |
| 79 | 92 | METODO | `confirmar(Confirmacion, HttpServletRequest)` | EXPLICADO_COMPLETO | §1.2 |
| 80 | 97 | METODO | `login(Credenciales, HttpServletRequest)` | EXPLICADO_COMPLETO | §1.2 |
| 81 | 103 | METODO | `yo(Admin)` | EXPLICADO_COMPLETO | §1.2 |
| 82 | 108 | METODO | `logout(Admin, HttpServletRequest)` | EXPLICADO_COMPLETO | §1.2 |
| 83 | 116 | METODO | `organizaciones()` | EXPLICADO_COMPLETO | §1.3 |
| 84 | 122 | METODO | `crear(Admin, NuevaOrganizacion)` | EXPLICADO_COMPLETO | §1.3 |
| 85 | 127 | METODO | `reenviar(Admin, UUID)` | EXPLICADO_COMPLETO | §1.3 |
| 86 | 133 | METODO | `suspender(Admin, UUID)` | EXPLICADO_COMPLETO | §1.3 |
| 87 | 139 | METODO | `reactivar(Admin, UUID)` | EXPLICADO_COMPLETO | §1.3 |
| 88 | 146 | METODO | `validar(Token, HttpServletRequest)` | EXPLICADO_COMPLETO | §1.4 |
| 89 | 151 | METODO | `aceptar(Activacion, HttpServletRequest)` | EXPLICADO_COMPLETO | §1.4 |

### 3.8 `PlataformaSesionFilter.java` (5)

| # | Línea | Tipo | Elemento | Estado | Documento |
|---:|---:|---|---|---|---|
| 90 | 41 | CONSTRUCTOR | `PlataformaSesionFilter(PlataformaService, List<String>, boolean)` | EXPLICADO_COMPLETO (trivial) | `ARCHIVOS/05` §2.0 |
| 91 | 47 | METODO | `nombreCookie()` | EXPLICADO_COMPLETO | §2.1 |
| 92 | 51 | METODO | `cookie(String, long)` | EXPLICADO_COMPLETO | §2.2 |
| 93 | 57 | METODO | `shouldNotFilter(HttpServletRequest)` | EXPLICADO_COMPLETO | §2.3 |
| 94 | 63 | METODO | `doFilterInternal(…)` | EXPLICADO_COMPLETO | §2.4 |

### 3.9 `PlataformaWazuhController.java` (5)

| # | Línea | Tipo | Elemento | Estado | Documento |
|---:|---:|---|---|---|---|
| 95 | 35 | CONSTRUCTOR | `PlataformaWazuhController(PlataformaWazuhService)` | EXPLICADO_COMPLETO (trivial) | `ARCHIVOS/05` §3.0 |
| 96 | 40 | METODO | `dedicadas()` | EXPLICADO_COMPLETO | §3.1 |
| 97 | 46 | METODO | `confirmar(Admin, UUID, ConfirmarDedicada)` | EXPLICADO_COMPLETO | §3.1 |
| 98 | 52 | METODO | `descartarAcceso(Admin, UUID)` | EXPLICADO_COMPLETO | §3.1 |
| 99 | 58 | METODO | `retirar(Admin, UUID)` | EXPLICADO_COMPLETO | §3.1 |

**Recuento:** 8 + 30 + 16 + 3 + 2 + 6 + 7 + 17 + 5 + 5 = **99**. Coincide con `javap -p`, una vez quitados los miembros implícitos de los records, el constructor implícito de `PlataformaConfig` y las lambdas sintéticas.

## 4. Registro de cambios

| Fecha | Cambio |
|---|---|
| 2026-11-24 | Creación del bloque completo: 10 archivos, 22 tipos y 99 métodos `EXPLICADO_COMPLETO`; 9 pruebas descritas; 9 flujos. Hallazgos: H-01, H-18 (ampliado a Media) y H-33 reverificados, más H-PLA-04 a 12 nuevos, sin corregir. Sin cambios de código |
