# Informe de pruebas: hito multiorganización (A1), AuthIT y auditoría de IA

Fecha: 2026-11-13. Base: `3750de6`. Commits locales sin push: `39ff396`, `9120e93`, `7791907` y `7083a4e`.

Entorno: BRIANPC (Windows 11 Pro, Java 21.0.9), PostgreSQL 18.3, base `Incidesec_test` y simulador HTTPS de Wazuh. La VM de Azure está **apagada a propósito**: no hubo ninguna consulta a Wazuh real.

**Estado:** IMPLEMENTADO y PROBADO con simulador. **La integración real no está validada.**

## 1. AuthIT y SenalesIT intermitentes: causa y corrección

| Paso | Resultado |
|---|---|
| Reproducción determinista | 200 ciclos de login → `expira_at = creada_at + 1 ms` → `GET /api/auth/me`. **54/200** respuestas 200 (2.ª corrida 18/200, 3.ª 10/200) |
| Evidencia | Justo antes del GET, la BD ya veía la sesión vencida (`expira_at < clock_timestamp()`). En cambio, `Instant.now()` de la JVM, tomado **después** del login y del UPDATE, seguía en `…26.6024906` frente a `expira_at` en `…26.603491`. El reloj de la JVM en Windows avanza a saltos de unos 15 ms |
| Conclusión | Defecto de la **prueba** (margen de 1 ms, menor que la resolución del reloj). La aplicación rechaza correctamente una sesión vencida según su reloj. El margen máximo de aceptación tras vencer es de unos 15 ms: **no explotable**. La ventana deslizante la renovaba porque, para la aplicación, seguía vigente |
| Mismo origen, defecto **real** | `EventoAuditoria.creadoAt = Instant.now()`: dos eventos en el mismo salto del reloj quedaban con la misma marca, y `ORDER BY creado_at, id` (UUID aleatorio) los desordenaba. Afectaba al historial de auditoría y de señales (`SenalesIT`, `AuthIT.auditoria…`). Lo mismo ocurría en `AccionSeguimiento.creadaAt` |
| Corrección (`39ff396`) | `MarcaTiempo.siguiente()`: marcas estrictamente crecientes con resolución de 1 µs, usadas en la auditoría y el seguimiento. La prueba de sesión vencida usa ahora un vencimiento de hace 59 min, una aserción más fuerte, no más débil |
| Validación | `MarcaTiempoTest` (50 000 marcas seguidas y 20 000 en paralelo: estrictas y únicas). `AuthIT` + `SenalesIT`: **5/5 corridas** limpias (190/190) tras la corrección, y otras **5/5** (43 pruebas cada una, con `MultiempresaWazuhIT`) en la regresión final |

Límite: `MarcaTiempo` es monótona dentro de una JVM. Con varias réplicas, el orden fino requeriría una secuencia en la BD (DDL no autorizado).

## 2. A1: apropiación de agentes ajenos

Diseño en `docs/arquitectura/MULTIEMPRESA_WAZUH.md`. Laboratorio: A = BRIANPC (`001`) y B = BRIAN (`002`) sobre un Wazuh **simulado** compartido.

`MultiempresaWazuhIT`: **5/5** (`9120e93` + `7791907`).

| Prueba exigida | Caso | Resultado |
|---|---|---|
| A consulta BRIANPC | `GET` del agente propio | 200 |
| A consulta BRIAN / B consulta BRIANPC | `GET /api/integraciones/agentes-wazuh/{id ajeno}` | 404 |
| A aprueba 002 / B aprueba 001 | Solicitar con el id, o aprobar indicando el id | 409 `AGENTE_NO_ASIGNADO`; el estado no cambia; rechazo auditado con actor |
| Manipular ids en HTTP | B revoca el agente de A por URL | 404 |
| Inyectar `organizacionId` | Cuerpo con `organizacionId` de B y fuente de B | 404; nada creado en B |
| Falsificar la instancia | Endpoint `https://WAZUH-SIM.lab.:9200/otra/ruta` | Misma instancia: sigue rechazado |
| Fuente de B importa alertas de A | Registro APROBADO heredado de 001 en B (insertado por SQL) + Indexer que ignora el filtro | 0 importadas en B; auditoría `SIN_ASIGNAR:1` |
| Fuente de A importa alertas de B | Sondeo de A | Solo 001 (6); 0 de 002 |
| Señal ajena | `GET /api/senales/{id de A}` como B | 404 (como A: 200) |
| Agente revocado | Revocar 001 y generar una alerta nueva | 0 importadas |
| Dos instalaciones, mismo id | `001` de otra instancia asignado a B | B lo aprueba; A no puede |
| Sondeo repetido | Segundo sondeo de A | 0 nuevas |
| Fuente inactiva | `activa = false` | 409 `FUENTE_NO_SONDEABLE` |
| Fuente ajena | A sondea la fuente de B | 404 |
| Concurrencia (identidad) | Dos ADMIN de A aprueban a la vez el 001 en dos fuentes de la misma instancia | 1 `APROBADO` y 1 `AGENTE_NO_ASIGNADO`; 1 vigente |
| Concurrencia (misma solicitud) | Dos ADMIN de B aprueban la misma solicitud a la vez | 1 `APROBADO` y 1 `ESTADO_INVALIDO` |
| Bean real sin asignaciones | Aprobación por HTTP en una fuente con endpoint | 409 |
| Evidencias ajenas | Cubierto por `EvidenciasIT.unaOrganizacionNoAccedeANiModificaEvidenciasDeOtra` (regresión) | APROBADA |

**Prueba de mutación:** eliminado el `pg_advisory_xact_lock`, la prueba de aprobaciones simultáneas **falló 3/3**. El bloqueo es necesario y está cubierto. Se restauró el código.

`AsignacionesWazuhTest`: **2/2**. Cubre normalización de la instancia, mismo id en dos instancias, otro puerto, configuración contradictoria o mal formada (aborta) y configuración vacía.

## 3. IA-01: caracteres de control en el contexto de Nexo

`ChatService.limpiarControl` reemplaza por espacio `\p{Cc}` (salvo salto de línea y tabulador), `\p{Cf}`, `\p{Zl}` y `\p{Zp}` en los DATOS antes del `Redactor` (`7083a4e`).

Resultados: `ChatUnitariasTest` **23/23** (+1) y `ChatIT` **32/32**, tras el cambio.

Auditoría completa de IA: `docs/ia/AUDITORIA_IA_2026-11-13.md`.

## 4. Regresión completa (`pruebas-incidesec`, HEAD `7791907`, 13:31–13:39)

| Comando | Resultado | Cifras |
|---|---|---|
| `mvn -B -ntp test` | APROBADA | **345/345**, 0 fallos, 0 errores, 0 omitidas |
| `mvn -B -ntp verify -Pintegracion` | APROBADA | **392/392**, 0 fallos, 0 errores, 0 omitidas (44 clases). `MultiempresaWazuhIT` 5, `WazuhPullIT` 8, `AgentesIT` 6, `AuthIT` 24, `SenalesIT` 14, `EmpaquetadoIT` 3 |
| Estabilidad: 5 corridas `AuthIT` + `SenalesIT` + `MultiempresaWazuhIT` | APROBADA | 43/43 en cada corrida |
| `probar-arranque.ps1 -Puerto 18080` | **ARRANQUE VERIFICADO** | Código 0; 401 en 4 rutas; 0 procesos del JAR al terminar |
| Frontend `tsc -b`, `lint`, `test`, `build` | APROBADA | 0 errores; 0 hallazgos; **315/315**; build OK |

Tras esta regresión se agregó IA-01 (`7083a4e`). Se volvieron a ejecutar `ChatUnitariasTest` (23/23) y `ChatIT` (32/32). Después se ejecutaron todas las unitarias: **346/346**, 0 fallos. La integración completa **no** se repitió tras IA-01; solo `ChatIT`.

`PlataformaBdTemporalIT` ejecutó 0 casos (requiere `INCIDESEC_PLATAFORMA_TMP_URL`).

## 5. No ejecutado

- **Wazuh real** (VM apagada): contrato de `sort`, tipos de `data.win.*`, filtros del Manager, DLS por organización, E2E A↔B en ambos sentidos. Todo NO EJECUTADO.
- Cambios en Azure, certificados, usuarios de Wazuh, `INCIDESEC_WAZUH_ASIGNACIONES` del laboratorio, fuentes y agentes reales en `Incidesec_test`: requieren autorización.
- Evaluación humana de Nexo, anotación multiclase y juicios de similares: PENDIENTES (`docs/ia/AUDITORIA_IA_2026-11-13.md` §6).
