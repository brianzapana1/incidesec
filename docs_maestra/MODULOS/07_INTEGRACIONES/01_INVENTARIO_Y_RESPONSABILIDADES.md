# 07_INTEGRACIONES — Inventario y responsabilidades

> Verificado el 2026-11-24 con el código fuente de `main` en `198693f` y con `javap -p` (`backend/target/classes`, 157 clases; las 7 fuentes modificadas por última vez en `2fd509b` y `420b403` tienen clases del 2026-11-21, posteriores).

## 1. Archivos de producción (53 archivos, 6991 líneas)

Ruta base: `backend/src/main/java/com/incidesec/backend/integraciones/`.

| # | Archivo | Líneas | Tipos | Métodos y constructores explícitos | Capa | Responsabilidad | Documento |
|---:|---|---:|---:|---:|---|---|---|
| 1 | `config/ColectorSecurityConfig.java` | 138 | 3 | 6 | config | Cadena de seguridad de `/api/ingesta/**`; filtro de tamaño y de clave | `ARCHIVOS/01` §1 |
| 2 | `config/WazuhPullConfig.java` | 103 | 1 | 7 | config | *Beans* salientes: destinos, asignaciones, vinculación, cifrado V7, credenciales y cliente PULL | `ARCHIVOS/01` §2 |
| 3 | `repositorio/CorreoRepositorio.java` | 56 | 1 | 4 | repositorio | `senales_correo` y `adjuntos_correo` | `ARCHIVOS/05` §2 |
| 4 | `repositorio/CredencialFuenteRepositorio.java` | 126 | 3 | 13 | repositorio | `credenciales_fuente` (solo la huella) | `ARCHIVOS/02` §4 |
| 5 | `repositorio/CredencialSalienteRepositorio.java` | 114 | 4 | 14 | repositorio | `credenciales_salientes_fuente` (cifrado) | `ARCHIVOS/10` §4 |
| 6 | `repositorio/FuenteRepositorio.java` | 193 | 5 | 16 | repositorio | `fuentes_integracion`, bloqueos y consultas globales para Plataforma | `ARCHIVOS/03` §3 |
| 7 | `repositorio/IngestaRepositorio.java` | 122 | 3 | 11 | repositorio | `senales`, `ejecuciones_ingesta` y `senales_wazuh` | `ARCHIVOS/04` §2 |
| 8 | `repositorio/OrdenCorreoRepositorio.java` | 284 | 6 | 24 | repositorio | `ordenes_correo`, retenidos, entrega y política de liberación | `ARCHIVOS/06` §1 |
| 9 | `repositorio/PoliticaCorreoRepositorio.java` | 153 | 3 | 15 | repositorio | `politicas_correo` y `despliegues_politica_correo` | `ARCHIVOS/07` §3 |
| 10 | `servicio/AsignacionesWazuh.java` | 111 | 1 | 7 | servicio | Asignación de agentes por el operador | `ARCHIVOS/09` §1 |
| 11 | `servicio/AutenticadorColector.java` | 94 | 2 | 5 | servicio | Autenticación de la clave del colector | `ARCHIVOS/02` §3 |
| 12 | `servicio/CifradoCredenciales.java` | 131 | 3 | 10 | servicio | AES-256-GCM con AAD | `ARCHIVOS/10` §3 |
| 13 | `servicio/ClaveApi.java` | 81 | 3 | 8 | servicio | Formato, generación y huella de las claves | `ARCHIVOS/02` §1 |
| 14 | `servicio/ClavesSecretas.java` | 52 | 1 | 2 | servicio | ¿El nombre de un campo parece un secreto? | `ARCHIVOS/03` §2 |
| 15 | `servicio/ClienteHttpsFijado.java` | 241 | 3 | 14 | servicio | HTTPS a la IP fijada con TLS verificado | `ARCHIVOS/10` §2 |
| 16 | `servicio/ContenidoCorreoService.java` | 191 | 2 | 10 | servicio | Contenido bajo demanda, en memoria | `ARCHIVOS/06` §6 |
| 17 | `servicio/CorreoIngestaService.java` | 81 | 1 | 4 | servicio | Ingesta del gateway de correo | `ARCHIVOS/05` §3 |
| 18 | `servicio/CorreoNormalizador.java` | 242 | 3 | 13 | servicio | Normalización y reglas de honestidad del correo | `ARCHIVOS/05` §1 |
| 19 | `servicio/CredencialFuenteService.java` | 183 | 1 | 14 | servicio | Emitir, rotar y revocar claves de entrada | `ARCHIVOS/02` §5 |
| 20 | `servicio/CredencialSalienteService.java` | 194 | 1 | 12 | servicio | Credenciales de servicio V7 de Wazuh | `ARCHIVOS/10` §5 |
| 21 | `servicio/DestinoSaliente.java` | 235 | 4 | 17 | servicio | Anti-SSRF | `ARCHIVOS/10` §1 |
| 22 | `servicio/FuenteService.java` | 154 | 1 | 10 | servicio | CRUD de fuentes | `ARCHIVOS/03` §4 |
| 23 | `servicio/FuenteValidador.java` | 175 | 2 | 12 | servicio | Reglas de las fuentes y de su configuración no secreta | `ARCHIVOS/03` §1 |
| 24 | `servicio/IngestaService.java` | 122 | 3 | 6 | servicio | Núcleo de la ingesta (lote, idempotencia y deduplicación) | `ARCHIVOS/04` §3 |
| 25 | `servicio/LimitadorColector.java` | 86 | 2 | 7 | servicio | Cupos por credencial y por IP | `ARCHIVOS/02` §2 |
| 26 | `servicio/NormalizadorSenal.java` | 115 | 3 | 6 | servicio | Normalización genérica y redacción | `ARCHIVOS/04` §1 |
| 27 | `servicio/OperacionesWazuh.java` | 40 | 2 | 3 | servicio | Lista cerrada de operaciones de lectura | `ARCHIVOS/08` §1 |
| 28 | `servicio/OrdenCorreoService.java` | 311 | 1 | 23 | servicio | Retención, liberación, política, barrido y canal del gateway | `ARCHIVOS/06` §2 |
| 29 | `servicio/OrdenesCorreoProgramado.java` | 39 | 1 | 2 | servicio | `@Scheduled` del barrido | `ARCHIVOS/06` §3 |
| 30 | `servicio/PoliticaCorreoService.java` | 292 | 1 | 21 | servicio | Políticas, simulación, conflictos y canal del gateway | `ARCHIVOS/07` §4 |
| 31 | `servicio/PoliticaCorreoSimulador.java` | 140 | 4 | 11 | servicio | Semántica del Lua y conflictos | `ARCHIVOS/07` §2 |
| 32 | `servicio/PoliticaCorreoValidador.java` | 188 | 1 | 15 | servicio | Esquema cerrado y forma canónica | `ARCHIVOS/07` §1 |
| 33 | `servicio/SondeoWazuhProgramado.java` | 28 | 1 | 2 | servicio | `@Scheduled` del sondeo automático | `ARCHIVOS/08` §4 |
| 34 | `servicio/VerificacionGatewayService.java` | 159 | 2 | 6 | servicio | Asistente del gateway (DNS MX) | `ARCHIVOS/05` §4 |
| 35 | `servicio/VerificacionWazuhService.java` | 107 | 3 | 3 | servicio | Asistente de Wazuh y registro de la prueba de acceso | `ARCHIVOS/09` §3 |
| 36 | `servicio/VinculacionWazuh.java` | 88 | 1 | 7 | servicio | Compartida o dedicada; quién puede incorporar | `ARCHIVOS/09` §2 |
| 37 | `servicio/WazuhNormalizador.java` | 171 | 2 | 8 | servicio | Normalización de una alerta | `ARCHIVOS/08` §2 |
| 38 | `servicio/WazuhPullService.java` | 622 | 9 | 30 | servicio | Cliente PULL: inspección, sondeo y agentes | `ARCHIVOS/08` §3 |
| 39 | `web/ContenidoCorreoController.java` | 60 | 1 | 5 | web | 4 endpoints (2 de sesión y 2 de gateway) | `ARCHIVOS/06` §7 |
| 40 | `web/CredencialFuenteController.java` | 73 | 1 | 5 | web | 4 endpoints | `ARCHIVOS/02` §6 |
| 41 | `web/FuenteController.java` | 150 | 1 | 14 | web | 13 endpoints | `ARCHIVOS/03` §5 |
| 42 | `web/GatewayOrdenesController.java` | 42 | 1 | 3 | web | 2 endpoints del gateway | `ARCHIVOS/06` §5 |
| 43 | `web/GatewayPoliticasController.java` | 47 | 1 | 3 | web | 2 endpoints del gateway | `ARCHIVOS/07` §6 |
| 44 | `web/IngestaController.java` | 47 | 1 | 3 | web | 2 endpoints de ingesta | `ARCHIVOS/04` §4 |
| 45 | `web/OrdenCorreoController.java` | 116 | 1 | 12 | web | 10 endpoints | `ARCHIVOS/06` §4 |
| 46 | `web/PoliticaCorreoController.java` | 91 | 1 | 9 | web | 8 endpoints | `ARCHIVOS/07` §5 |
| 47 | `web/dto/ContenidoCorreoDtos.java` | 51 | 7 | 1 | web/dto | Contenido bajo demanda | `ARCHIVOS/11` |
| 48 | `web/dto/CorreoDtos.java` | 46 | 5 | 1 | web/dto | Contrato del colector de correo | `ARCHIVOS/11` |
| 49 | `web/dto/CredencialesDtos.java` | 42 | 6 | 2 | web/dto | Claves de colector | `ARCHIVOS/11` |
| 50 | `web/dto/FuentesDtos.java` | 68 | 8 | 3 | web/dto | Fuentes y credenciales salientes | `ARCHIVOS/11` |
| 51 | `web/dto/IngestaDtos.java` | 36 | 5 | 1 | web/dto | Contrato de ingesta genérica | `ARCHIVOS/11` |
| 52 | `web/dto/OrdenesCorreoDtos.java` | 73 | 11 | 1 | web/dto | Órdenes y retenidos | `ARCHIVOS/11` |
| 53 | `web/dto/PoliticasCorreoDtos.java` | 87 | 14 | 1 | web/dto | Políticas y despliegues | `ARCHIVOS/11` |
| | **Total** | **6991** | **157** | **462** | | | |

**Endpoints:** 45 *handlers*. Por canal:
- **sesión web, 37:**
  - `/api/integraciones/fuentes/**`: `FuenteController` 13, `CredencialFuenteController` 4 y `PoliticaCorreoController` 8;
  - `/api/correo/**`: `OrdenCorreoController` 10 y `ContenidoCorreoController` 2;
  - `capacidades` y `obtener` cuentan entre los 13 de `FuenteController`;
- **colector, 8:** `IngestaController` 2, `GatewayPoliticasController` 2, `GatewayOrdenesController` 2 y `ContenidoCorreoController` 2.

## 2. Criterio de recuento (el mismo que Seguridad, Organizaciones y Plataforma)

**Cuentan:**
- los constructores escritos, incluido el **constructor compacto** de `DestinoSaliente.Confiable`;
- los métodos escritos, también los privados, estáticos, `@Override` y `default`;
- los **2 métodos abstractos** de interfaces (`IngestaService.Procesador.procesar` y `WazuhPullService.AlmacenCredenciales.buscar`);
- los **9 `toString` sobrescritos a mano** en records, todos para no imprimir secretos: `ClaveApi.Generada` y `Presentada`, `CifradoCredenciales.Cifrado`, `CredencialSalienteRepositorio.Activa` y `PorRecifrar`, `WazuhPullService.Credencial`, `CredencialesDtos.CredencialCreada`, y `FuentesDtos.CredencialSalienteRequest` y `ReautenticacionRequest`.

Desglose: 66 constructores, 1 constructor compacto, 393 métodos y 2 métodos abstractos = **462**.

**No cuentan** (aparecen en `javap -p`, pero el compilador los genera):
- 92 constructores canónicos implícitos de records, con sus accesores, `equals`, `hashCode` y `toString` no sobrescritos;
- los constructores por defecto de `ColectorSecurityConfig`, `WazuhPullConfig`, `ContenidoCorreoService.Solicitud` y `WazuhPullService.Conteo`;
- los miembros del enum `FuenteValidador.Tipo` (`values`, `valueOf`, `$values` y el constructor);
- las lambdas sintéticas (`lambda$…`), que se explican dentro de su método: las 5 de `cadenaColector`, los `RowMapper`, los procesadores de la ingesta y la constante `AlmacenCredenciales.NINGUNO`;
- los bloques `static {}`.

**Comprobación cruzada (script):** todos los métodos y constructores del código fuente aparecen en `javap` con el mismo nombre y número de parámetros. Todo lo que aparece solo en `javap` pertenece a las categorías implícitas anteriores. El constructor compacto de `Confiable` corresponde en `javap` al canónico de 3 parámetros.

## 3. Tipos (157)

| Clase de tipo | Número | Ejemplos |
|---|---:|---|
| Clases | 61 | 53 de nivel superior (una por archivo, incluidas las 7 contenedoras de DTO) más 8 internas: `ColectorAuthentication`, `ColectorFilter`, `Ilegible`, `Fallo`, `Rechazado`, `Rechazo`, `Solicitud` y `Conteo` |
| Records | 93 | 49 en los DTO; 44 en los repositorios y servicios (`Fila`, `Vigente`, `Orden`, `Retenido`, `Validado`, `Alerta`, `Inspeccion`…) |
| Interfaces | 2 | `IngestaService.Procesador<T>` y `WazuhPullService.AlmacenCredenciales` |
| Enums | 1 | `FuenteValidador.Tipo` (privado) |

La lista completa, con su línea, está en `06_INDICE_METODOS_Y_COBERTURA.md` §2.

## 4. Archivos de prueba

32 archivos en `backend/src/test/java/com/incidesec/backend/integraciones/` (31 clases de prueba y la utilidad `SimuladorWazuh`) con **197** métodos de prueba: 97 unitarias y 100 de integración. Ver `ARCHIVOS/12_PRUEBAS.md`.

## 5. Responsabilidades por subsistema

| Subsistema | Archivos | Responsabilidad |
|---|---|---|
| Canal del colector | 1, 11, 13, 25 | Identidad máquina a máquina, ámbitos y límites |
| Fuentes | 6, 14, 22, 23, 41 | Registro, validación y activación de los orígenes |
| Credenciales de entrada | 4, 19, 40 | Claves de API por función |
| Ingesta | 7, 24, 26, 44 | Núcleo con idempotencia y deduplicación |
| Correo (gateway existente) | 3, 8, 9, 16–18, 28–32, 34, 39, 42, 43, 45, 46 | Señales, políticas, órdenes, contenido y verificación |
| Wazuh | 2, 10, 27, 33, 35–38 | PULL, vinculación, asignación y verificación |
| Salidas seguras | 5, 12, 15, 20, 21 | Anti-SSRF, TLS y cifrado V7 |
| Contratos | 47–53 | DTO |
