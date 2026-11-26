# MODULOS — Índice de la documentación por módulos

Fecha de creación: 2026-11-19. Rama `feat/gateway-smtp-control`, HEAD `2fd509b`.

Este índice organiza la documentación técnica profunda de IncideSec en **bloques de documentación**. Es la continuación de la auditoría de la fase 1:
- `../00_MAPA_GENERAL.md` y `../01_INVENTARIO_COMPLETO.md` a `../05_TRAZABILIDAD_DOCUMENTAL_ESTADO.md`;
- `../EXPLICACION/00_INDICE.md`, que era el plan previo por carpetas y queda sustituido por este índice para el backend (ver §4).

> **Advertencia.** Los bloques son categorías de documentación. No equivalen a procesos independientes ni a nombres de paquetes. IncideSec se despliega como **un solo JAR** (monolito modular). Los bloques 01 a 11 son paquetes Java dentro de ese JAR. Los bloques 12 a 16 son otros componentes o sistemas externos. El 17 es transversal. El 18 es una categoría documental de **propuesta**: un servidor de correo propio no implementado.

## 1. Bloques internos del monolito (paquete `backend/src/main/java/com/incidesec/backend/`)

| Bloque | Paquete real | Archivos `.java` (main) | Estado de la documentación | Carpeta |
|---|---|---|---|---|
| 01_SEGURIDAD | `seguridad` | 70 (verificado el 2026-11-19 con `find`) | **DOCUMENTADO AL 100 % (2026-11-20)**: mapa, inventario, dependencias, flujos (único mapa integral, 23 flujos), glosario y defensa; lotes 1 a 5 profundos. Índice 06: **70/70 archivos y 464/464 métodos** completos, verificado con `javap -p`. Los `POR_VERIFICAR` (afirmaciones concretas) están listados en el índice 06 §1 | [`01_SEGURIDAD/`](01_SEGURIDAD/00_MAPA_DEL_MODULO.md) |
| 02_ORGANIZACIONES | `organizaciones` | 9 (verificados con `javap`, 2026-11-24) | **Documentado (2026-11-24):** 9/9 archivos, 14/14 tipos y 78/78 métodos y constructores con A–J; 29 pruebas descritas (no ejecutadas en la tarea); 7 flujos; 11 hallazgos H-ORG sin corregir | [`02_ORGANIZACIONES/`](02_ORGANIZACIONES/00_MAPA_DEL_MODULO.md) |
| 03_INCIDENTES | `incidentes` | 8 (fase 1) | Pendiente | — |
| 04_SENALES | `senales` | fase 1: incluido en el núcleo de negocio | Pendiente | — |
| 05_EVIDENCIAS | `evidencias` | 7 (verificados con `javap -p`, 2026-11-25) | **Documentado (2026-11-25, revisión `2709d22`; el paquete no cambia desde `f885f93`):** 7/7 archivos backend, 53/53 métodos y constructores con A–J, 17/17 funciones del frontend, 39 casos de prueba descritos (no ejecutados en la tarea); 9 flujos (E-00 a E-08); H-EVI-01 a 19 sin corregir (ninguno Alta ni Media) | [`05_EVIDENCIAS/`](05_EVIDENCIAS/00_MAPA_DEL_MODULO.md) |
| 06_RIESGOS | `riesgos` | 4 (verificados con `javap`, 2026-11-25) | **Documentado (2026-11-25):** 4/4 archivos, 11/11 tipos y 36/36 métodos y constructores con A–J; 51 pruebas descritas (no ejecutadas en la tarea); 11 flujos (R-00 a R-10); H-04 reverificado (H-RIE-03) y H-RIE-01 a 13 sin corregir (ninguno Alta ni Media); modelo 5×5 no aprobado ni cargado | [`06_RIESGOS/`](06_RIESGOS/00_MAPA_DEL_MODULO.md) |
| 07_INTEGRACIONES | `integraciones` (Wazuh, colector, correo, fuentes) | 53 (verificados con `javap`, 2026-11-24) | **Documentado (2026-11-24):** 53/53 archivos, 157/157 tipos y 462/462 métodos y constructores con A–J; 197 pruebas descritas (no ejecutadas en la tarea); 14 flujos; H-03, H-04, H-06, H-07, H-15, H-27 y H-ORG-03 reverificados y H-INT-01 a 18 nuevos, sin corregir. Resuelve el POR_VERIFICAR de Plataforma sobre secretos en la configuración JSON (con una limitación declarada). El servidor SMTP propio **no** está integrado | [`07_INTEGRACIONES/`](07_INTEGRACIONES/00_MAPA_DEL_MODULO.md) |
| 08_AGENTES | `agentes` | 4 (verificados con `javap`, 2026-11-25) | **Documentado (2026-11-25):** 4/4 archivos, 10/10 tipos y 36/36 métodos y constructores con A–J; SQL V5 (tabla, 4 índices, 3 triggers), frontend y 27 pruebas descritas (no ejecutadas en la tarea); 9 flujos (A-01 a A-09); H-03 reverificado (H-AGE-01) y H-AGE-02 a 12 nuevos, sin corregir. API real: `/api/integraciones/agentes-wazuh` | [`08_AGENTES/`](08_AGENTES/00_MAPA_DEL_MODULO.md) |
| 09_NOTIFICACIONES | `notificaciones` | fase 1: módulos de soporte | Pendiente | — |
| 10_IA_BACKEND | `ia` (cliente del servicio Python y de Ollama) | 14 (fase 1) | Pendiente | — |
| 11_PLATAFORMA | `plataforma` (superadministración, invitaciones) | 10 (verificados con `javap`, 2026-11-24) | **Documentado (2026-11-24):** 10/10 archivos, 22/22 tipos y 99/99 métodos y constructores con A–J; 9 pruebas descritas (no ejecutadas en la tarea); 9 flujos; H-01, H-18 y H-33 reverificados y H-PLA-04 a 12 nuevos, sin corregir | [`11_PLATAFORMA/`](11_PLATAFORMA/00_MAPA_DEL_MODULO.md) |

Las cifras marcadas «fase 1» vienen de `../04_ARQUITECTURA_MONOLITO_MODULAR.md` y se verificarán al empezar cada bloque.

## 2. Componentes fuera del JAR y sistemas externos

| Bloque | Ubicación real | Naturaleza | Estado |
|---|---|---|---|
| 12_FRONTEND | `frontend/` (React 19, TypeScript, Vite) | Aplicación cliente; se sirve aparte y habla con `/api` | Pendiente. Seguridad solo cita `frontend/src/shared/api/http.ts` como punto de contacto. |
| 13_IA_PYTHON | `ia/` (FastAPI, scikit-learn) | Proceso independiente en `127.0.0.1:8090` | Pendiente |
| 14_GATEWAY_SMTP_LINUX | `gateway/` (Postfix, Rspamd, Lua, adaptador Python, systemd) | Sistema externo en una VM Linux de Azure (**entorno A, existente; se conserva**) | **Iniciado (2026-11-19):** mapa, inventario, dependencias, flujos y validación en [`14_GATEWAY_SMTP_LINUX/`](14_GATEWAY_SMTP_LINUX/00_MAPA_DEL_MODULO.md). Pendiente: el documento por función del adaptador y del Lua. Incluye el caso `18814410FD` (ver `../00_MAPA_GENERAL.md` §H). |
| 15_INFRAESTRUCTURA | `deploy/` (Caddy, cloudflared, staging); laptop Ubuntu del entorno B | Despliegue y laboratorio | `deploy/`: pendiente. Laptop: estructura de bitácora en [`15_INFRAESTRUCTURA/LINUX_LAPTOP/`](15_INFRAESTRUCTURA/LINUX_LAPTOP/00_MAPA_LABORATORIO.md) (**Ubuntu sin instalar**, sin entradas reales) |
| 18_SERVIDOR_SMTP_PROPIO | `smtp/` (proyecto Maven aparte; F1 a F4) | **Categoría documental adicional: propuesta de servidor de correo propio en Ubuntu (entorno B), sin Postfix ni Rspamd** | **F1 IMPLEMENTADO, CORREGIDO Y PROBADO EN WINDOWS (2026-11-24, `6a1b793`); EN UBUNTU, PRUEBAS FUNCIONALES SUPERADAS (DECLARADO)** (estudiante, 2026-11-24; evidencias en la laptop, sin archivar: UB-F1-01 68/68 en dos ejecuciones; UB-F1-02 JAR sobre `e5121dd` solo en *loopback* 2525; UB-F1-03 6/6 escenarios; UB-F1-04 una sola 550 5.6.0; UB-F1-05 puerto liberado, **observación abierta**: falta `servidor detenido` en el registro de `tee`; UB-F1-06 opcional, no ejecutada; ver `10_IMPLEMENTACION_F1.md` §7.11 y la revisión del apagado `12_APAGADO_Y_REGISTRO_F1.md`). Receptor local en 127.0.0.1 que responde 451 sin persistencia (`10_IMPLEMENTACION_F1.md`); índice 06: 50/50 métodos con A–J; 68/68 pruebas en Windows (`mvn verify`). **F2 a F4 IMPLEMENTADO Y PROBADO EN WINDOWS (2026-11-25; `730c414` cola durable, `2081c45` controles de abuso y `c7b27fc` análisis y políticas), PENDIENTE DE VALIDACIÓN UBUNTU** (`13_IMPLEMENTACION_F2_COLA_DURABLE.md`, `14_IMPLEMENTACION_F3_ABUSO.md`, `15_IMPLEMENTACION_F4_ANALISIS_Y_POLITICAS.md` y guía `16_VALIDACION_UBUNTU_F2_F4.md`): 132 pruebas registradas, 131 correctas y 1 OMITIDA (`F2-RUT-01`) en Windows; índice 06: 45 tipos y 175 métodos con A–J, verificados con `javap -p`. El resto (F5 a F9), propuesta. [`18_SERVIDOR_SMTP_PROPIO/`](18_SERVIDOR_SMTP_PROPIO/00_MAPA_PROPUESTA.md); documento rector `../ARQUITECTURA/02_SERVIDOR_CORREO_PROPIO_UBUNTU.md`; decisiones DP-SMTP-01 a 09 pendientes del estudiante |
| 16_BASE_DATOS | `docs/sql/`, `backend/sql/` | PostgreSQL (48 tablas, V9) | Pendiente. Base: `../02_BASE_DATOS_AUDITORIA_INICIAL.md`. |

## 3. Bloque transversal

| Bloque | Alcance | Estado |
|---|---|---|
| 17_FLUJOS_END_TO_END | Recorridos completos entre bloques: login → incidente → riesgo; correo retenido → orden → liberación; Wazuh → señal → incidente | Pendiente. Los flujos internos de seguridad están en `01_SEGURIDAD/03_FLUJOS_COMPLETOS.md`. |

## 4. Relación con `EXPLICACION/`

`../EXPLICACION/00_INDICE.md` planificaba subcarpetas por carpeta del repositorio, como `backend/seguridad/`. Desde esta fase, la documentación profunda del backend vive en `MODULOS/<bloque>/ARCHIVOS/`. Sigue este orden de trabajo:
1. mapa del módulo;
2. inventario;
3. dependencias;
4. flujos;
5. lotes de archivos.

Seguridad es el primer bloque. No se crean carpetas vacías para los bloques pendientes: cada una se crea al empezar su estudio.

## 5. Estructura de cada bloque (plantilla)

```text
MODULOS/<NN_BLOQUE>/
  00_MAPA_DEL_MODULO.md             qué es, límites, componentes, diagramas
  01_INVENTARIO_Y_RESPONSABILIDADES.md  todos los archivos, con responsabilidad y estado
  02_MAPA_DE_DEPENDENCIAS.md        conexiones reales entre clases y con otros módulos
  03_FLUJOS_COMPLETOS.md            ÚNICO documento de flujos y conexiones del bloque (ver regla abajo)
  04_GLOSARIO_<BLOQUE>.md           vocabulario profesional
  05_PREGUNTAS_DE_DEFENSA.md        preguntas del tribunal con respuestas demostrables
  06_INDICE_METODOS_Y_COBERTURA.md  cada tipo, constructor y método con su estado
  ARCHIVOS/NN_<lote>.md             explicación profunda por lotes, con una sección por método
```

**Regla para todos los bloques (desde el 2026-11-19).**
- Se documenta **cada** clase, interfaz, record, constructor (también los compactos), método (público, privado, estático, `@Override`, `default`), lambda con lógica y validación, con la plantilla A–J de `01_SEGURIDAD/06_INDICE_METODOS_Y_COBERTURA.md` §0.
- Hay un Markdown por archivo fuente, o por un grupo pequeño muy relacionado, con una sección localizable por elemento.
- Equivalentes en otros lenguajes:
  - **React:** componentes, props, hooks, efectos, callbacks, estado, renderizado, HTTP y errores;
  - **Python:** funciones, clases, parámetros, tipos, algoritmos y retornos;
  - **Lua:** callbacks de Rspamd, condiciones y acciones;
  - **Linux:** cada directiva, unidad systemd, script y comando con sus opciones;
  - **SQL:** consultas, joins, transacciones, funciones, índices, restricciones y triggers.
- La sincronización posterior a cada cambio de código la hace `/doc-sync-incidesec`.

**Regla de flujos (desde el 2026-11-19).**
- Cada bloque tiene **un solo** `03_FLUJOS_COMPLETOS.md`, que es su documento central de conexiones. No se crea un Markdown aparte por cada relación entre clases.
- Cada conexión indica:
  1. el archivo y el método de origen;
  2. el archivo y el método de destino;
  3. los datos enviados;
  4. el motivo;
  5. la respuesta;
  6. qué sucede después;
  7. los errores;
  8. el resultado final.
- Se usan rutas y firmas reales.
- Se distingue el tipo de comunicación: HTTP, llamada interna, SQL, SMTP o proceso local.
- Un DTO transporta datos: no se presenta como si llamara a servicios.
- Cada flujo incluye diagramas Mermaid y una explicación oral para la defensa.
- Un flujo **propuesto** (bloque 18) nunca se mezcla con uno **implementado** (bloque 14) y lleva siempre su estado en la cabecera.

| Bloque | Documento principal de flujos |
|---|---|
| 01_SEGURIDAD | `01_SEGURIDAD/03_FLUJOS_COMPLETOS.md` (ampliado el 2026-11-19 con los §15 a §18; el 2026-11-20, §9 a §13 profundizados y §19 a §23 añadidos) |
| 02_ORGANIZACIONES | `02_ORGANIZACIONES/03_FLUJOS_COMPLETOS.md` (F-01 a F-07) |
| 06_RIESGOS | `06_RIESGOS/03_FLUJOS_COMPLETOS.md` (R-00 a R-10) |
| 08_AGENTES | `08_AGENTES/03_FLUJOS_COMPLETOS.md` (A-01 a A-09) |
| 07_INTEGRACIONES | `07_INTEGRACIONES/03_FLUJOS_COMPLETOS.md` (recorrido común del colector, I-01 a I-14 y §9: el servidor SMTP propio, sin integración) |
| 11_PLATAFORMA | `11_PLATAFORMA/03_FLUJOS_COMPLETOS.md` (P-01 a P-09) |
| 14_GATEWAY_SMTP_LINUX | `14_GATEWAY_SMTP_LINUX/03_FLUJOS_COMPLETOS.md` (implementación existente) |
| 18_SERVIDOR_SMTP_PROPIO | `18_SERVIDOR_SMTP_PROPIO/03_FLUJOS_COMPLETOS.md` (propuesta en §1 a §5; flujos **implementados** de F1 en §6, F2 en §7, F3 en §8, F4 en §9 y diagrama integral F0–F4 en §10) |
| 15_INFRAESTRUCTURA/LINUX_LAPTOP | No aplica: es una bitácora de operaciones, sin flujos de código |
| Resto de bloques | `<NN_BLOQUE>/03_FLUJOS_COMPLETOS.md`, que se crea al empezar cada bloque |

## 6. Convenciones de estado

| Etiqueta | Significado |
|---|---|
| Implementado | El código existe en `backend/src/main`. |
| Probado (unitario) | Lo cubre una prueba `*Test` sin PostgreSQL; puede usar mocks. |
| Probado (integración) | Lo cubre una prueba `*IT` contra `Incidesec_test`. El último registro (§0.S20 de `docs/estado/ESTADO_ACTUAL.md`) informa 445/0. En esta fase no se ejecutó nada. |
| Validado real | Hay evidencia con navegador o infraestructura real. Solo se afirma si hay evidencia documentada. |
| PENDIENTE DE VERIFICAR | No se pudo establecer sin una lectura más profunda. |

## 7. Progreso

| Fecha | Bloque | Entregado |
|---|---|---|
| 2026-11-19 | 01_SEGURIDAD | 00 a 05 y `ARCHIVOS/01` y `ARCHIVOS/02` (lote 1: cadena de filtros y sesión opaca) |
| 2026-11-19 (2.ª pasada) | 01_SEGURIDAD | `06_INDICE_METODOS_Y_COBERTURA.md` (577 elementos); adendas por método en `ARCHIVOS/01` y `ARCHIVOS/02`; lote 2 en `ARCHIVOS/03_DTOS_AUTENTICACION.md` y `ARCHIVOS/04_AUTHCONTROLLER_Y_AUTHSERVICE.md` |
| 2026-11-19 (lote 3) | 01_SEGURIDAD | `ARCHIVOS/05_EMISION_ROTACION_Y_LIMITADOR.md`, `06_PERSISTENCIA_SESION_Y_USUARIO.md` y `07_SEGURIDADPROPERTIES.md`; índice 06: 19 archivos completos y 109 métodos completos |
| 2026-11-19 (lote 4) | 01_SEGURIDAD | `ARCHIVOS/08_POLITICA_AUTENTICACION.md` y `09_CAMBIO_PASSWORD_E_HISTORIAL.md`; 9 archivos más y 4 records de `Dtos` |
| 2026-11-19 (correo propio) | 14, 15/LINUX_LAPTOP, 18 y 01 | Bloque 14 (00–04, gateway existente); bitácora `15_INFRAESTRUCTURA/LINUX_LAPTOP/` (00–05); bloque 18 (00–06, propuesta); `../ARQUITECTURA/02_SERVIDOR_CORREO_PROPIO_UBUNTU.md`; `01_SEGURIDAD/03_FLUJOS_COMPLETOS.md` §15–18 |
| 2026-11-19 (SMTP, preparación) | 18 y 14 | `18/07_PROPUESTA_DECISIONES_DP_SMTP.md`, `18/08_FASE_F0_Y_PRIMER_HITO.md`, `18/09_COMPATIBILIDAD_CONTRATOS_INCIDESEC.md`, `14/05_PLAN_EVIDENCIAS_LIBERACION_REAL.md`; corrección del formato del identificador de cola (6–20 alfanuméricos) en `ARQUITECTURA/02`, `18/03` y `18/04` |
| 2026-11-20 (lote 5, cierre) | 01_SEGURIDAD y 15/LINUX_LAPTOP | `ARCHIVOS/10` a `17` (42 archivos); índice 06 verificado con `javap` (2 filas falsas eliminadas; 464 métodos); `03_FLUJOS_COMPLETOS.md` §9–13 y §19–23; `../ARQUITECTURA/01` H-28 a H-36 y prioridades §5.1. Laptop: OP-001 (declarada) y OP-002 (verificación F0) con CMD-01 a CMD-07 |
| 2026-11-20 (SMTP F1) | 18 y 15/LINUX_LAPTOP | Implementación F1 en `smtp/` (12 archivos y 45 métodos; 56 pruebas en Windows): `18/10_IMPLEMENTACION_F1.md`, `18/06_INDICE_METODOS_Y_COBERTURA.md`, `18/ARCHIVOS/01` a `06`, `03_FLUJOS_COMPLETOS.md` §6 y notas de estado en 00, 05, 06 y 08. Laptop: OP-003 (JDK y Maven declarados, sin salidas) |
| 2026-11-24 (auditoría de continuidad SMTP) | 18, 15/LINUX_LAPTOP e INFRAESTRUCTURA_GIT | Nuevo `18/11_ESTRATEGIA_DESPLIEGUE_UBUNTU_AZURE.md` (PROPUESTA). `18/10`: revalidación 56/56 en Windows, compatibilidad de Maven 3.8.7, hallazgos H-F1-01 a 07 y §7 reescrita (validación en Ubuntu y túnel SSH). Laptop: F0-PKG-02 y F0-SSH-01 declaradas. Sin cambios de código |
| 2026-11-24 (SMTP F1, correcciones) | 18 | `6a1b793`: `ARCHIVOS/01` §1.1, `03` §1.1–1.3, `04` §2.1, §2.3, §2.7 y §2.8, `05` §1 y §4, `06_PRUEBAS` §1, §2, §3b y §5; `06_INDICE` (19 tipos, 50 métodos, 68 pruebas); `03_FLUJOS_COMPLETOS.md` §6; `10` §1, §3, §4, §5.2 y §7.4; `06_PREGUNTAS` P25; `11` §7 y §11. Plan maestro v2 en `../ARQUITECTURA/` |
| 2026-11-24 (Organizaciones) | 02 | Nuevo bloque `02_ORGANIZACIONES/` (`00` a `06`, `ARCHIVOS/01` a `06`). El paquete solo administra `configuracion_organizacion` (identidad visual y logotipo); la entidad `Organizacion`, el alta, los dominios y el RBAC están en `seguridad` y `plataforma`. H-ORG-01 confirma que el ciclo H-02 sigue en el código. Sin cambios de código |
| 2026-11-24 (Plataforma) | 11 | Nuevo bloque `11_PLATAFORMA/` (`00` a `06`, `ARCHIVOS/01` a `07`). Plano del SUPERADMIN apagado por defecto. H-18 se amplía a Media: `PlataformaRepositorio` escribe 7 tablas de `seguridad`. Nuevo H-PLA-04: el limitador bloquea al SUPERADMIN tras 5 éxitos. Sin cambios de código |
| 2026-11-24 (Integraciones) | 07 | Nuevo bloque `07_INTEGRACIONES/` (`00` a `06`, `ARCHIVOS/01` a `12`). Colector máquina a máquina con claves por ámbito, ingesta, correo del gateway Postfix/Rspamd (políticas, órdenes y contenido), Wazuh PULL y salidas seguras. Hallazgos Media: H-INT-08 (`recifrarPendientes` sin vía de ejecución), H-INT-16 (el código exige V9; staging figuraba sin V9) y H-INT-11 (= H-ORG-03). Sin cambios de código |
| 2026-11-24 (F1 Ubuntu) | 18 | Fila 18 y `10_IMPLEMENTACION_F1.md` §1, §7 y §7.11 nueva: pruebas funcionales UB-F1-01 a 05 superadas (DECLARADO), trazabilidad del JAR (`e5121dd` frente a `198693f`, fuentes iguales) y análisis del *shutdown hook*. Sin cambios de código |
| 2026-11-25 (F1 apagado) | 18 | Nuevo `12_APAGADO_Y_REGISTRO_F1.md` (pedagógico: *hook*, señales, sockets, sesiones, `java.util.logging`, `tee` y `ss`; confirmado frente a hipótesis). Ajustes puntuales en `ARCHIVOS/01` (F e I), `ARCHIVOS/02` §1.6 (D y J), `06` (pruebas en Ubuntu), `00_MAPA_PROPUESTA` y `10` §7.11 (trazabilidad confirmada en Ubuntu). Sin cambios de código |
| 2026-11-25 (SMTP F2 a F4) | 18 y 15/LINUX_LAPTOP | F2 (`bb73b26`, documentado antes): `13`, `ARCHIVOS/07`. F3 y F4 (esta pasada): nuevos `14_IMPLEMENTACION_F3_ABUSO.md`, `15_IMPLEMENTACION_F4_ANALISIS_Y_POLITICAS.md`, `16_VALIDACION_UBUNTU_F2_F4.md`, `ARCHIVOS/08_ANALISIS.md` y `ARCHIVOS/09_POLITICAS.md`; secciones afectadas de `ARCHIVOS/01`, `02`, `04`, `06` y `07`, `06_INDICE` (45 tipos y 175 métodos con `javap -p`; F2 reverificado), `03_FLUJOS_COMPLETOS.md` §7.4 (sustituido), §8, §9 y §10, `06_PREGUNTAS` P33 a P41, `00_MAPA_PROPUESTA` y `10` §1 (límite por IP y L-03). Laptop: filas UB-F2-01 a UB-F4-04 en `04_PRUEBAS_Y_EVIDENCIAS.md`, todas PENDIENTES DE VALIDACIÓN UBUNTU. Sin cambios de código |
| 2026-11-19 | Transversal | `../ARQUITECTURA/01_AUDITORIA_Y_PLAN_DE_MEJORA.md` (19 hallazgos priorizados, sin aplicar) |
| 2026-11-25 (Agentes) | 08 | Nuevo bloque `08_AGENTES/` (`00` a `07`, `ARCHIVOS/01` a `07`): solicitud, aprobaci�n con contrase�a, revocaci�n y activo de agentes Wazuh; SQL V5; frontend. H-AGE-01 (= H-03) vigente; H-AGE-02 a 12 Baja o informativos. Sin cambios de c�digo |
| 2026-11-25 (SMTP propio F5–F7) | 18 | Nuevos `17_REVISION_FOCALIZADA_PREVIA_F5_F7.md`, `18_IMPLEMENTACION_F5_INTEGRACION.md`, `19_IMPLEMENTACION_F6_ENTREGA.md`, `20_IMPLEMENTACION_F7_TLS_AUTENTICACION.md` y `21_VALIDACION_UBUNTU_F5_F7.md`. F5–F7 implementadas y probadas en Windows (177/177, 1 omitida), pendientes de Ubuntu. A–J de las clases nuevas: en curso |
| 2026-11-25 (Riesgos) | 06 | Nuevo bloque `06_RIESGOS/` (`00` a `07`, `ARCHIVOS/01` a `07`): modelos, matriz 5×5 y evaluaciones; SQL R01–R06; frontend. H-RIE-01 a 13 Baja o informativos. Sin cambios de código |
