# 05 — Trazabilidad documental de `docs/estado/`

Ruta real verificada: `docs/estado/` (8 archivos Markdown, 3 953 líneas, unos 860 KB). No hay otros archivos en esa carpeta. Los documentos originales **no se modificaron**.

## 1. Inventario

| # | Archivo | Líneas | Bytes | Modificado (disco) | Último commit | Propósito |
|---|---|---|---|---|---|---|
| 1 | `docs/estado/ESTADO_ACTUAL.md` | 1 268 | 361 535 | 2026-11-18 01:01 | `2fd509b` | Estado vigente. El bloque §0 manda; lo demás es historial cronológico (§0.S20 hasta §0.2, y §1 a §12) |
| 2 | `docs/estado/DECISIONES_TECNICAS.md` | 320 | 219 101 | 2026-11-18 01:02 | `2fd509b` | Registro de decisiones confirmadas (una fila por decisión) |
| 3 | `docs/estado/PLAN_TRABAJO_PENDIENTE.md` | 686 | 136 530 | 2026-11-16 04:57 | `e2e6f84` | Pendientes por hito (§0.S5 a §0.P) y tablas históricas por área (§1 a §9) |
| 4 | `docs/estado/CONTINUIDAD_FINAL_INCIDESEC.md` | 341 | 37 289 | 2026-11-11 01:12 | `93ea95b` | Documento de retoma del 2026-11-11 (HITO IA-DATA). Hoy es histórico |
| 5 | `docs/estado/HANDOFF_FABLE_52_INCIDESEC.md` | 508 | 48 306 | 2026-11-16 05:05 | `e2e6f84` | Relevo entre sesiones (sesiones 1 a 3 y gateway; manda el §12) |
| 6 | `docs/estado/HANDOFF_OPUS.md` | 145 | 16 644 | 2026-11-16 18:52 | `27ae6fd` | Siete tareas de mayor complejidad: matriz 5×5, Lua, órdenes atascadas, multi-instancia, hallazgos, interfaz de reconciliación y riesgos del gateway |
| 7 | `docs/estado/INFORME_ESPECIAL_SONNET_GATEWAY_2026-11-16.md` | 450 | 39 478 | 2026-11-16 17:04 | `259c482` | Expiración y cancelación de órdenes (H-13), fase A y preparación de SMTP-06A |
| 8 | `docs/estado/PLAN_MAESTRO_INCIDESEC_SMTP_IA_BD.md` | 235 | 18 642 | 2026-11-14 18:08 | `2baaaa4` | Auditoría de la fase 0 (2026-11-14): opciones SMTP A/B/C, IA, Nexo, notificaciones y BD reproducible |

## 2. Estado de lectura (registro honesto)

Algunos archivos tienen líneas de miles de caracteres; por eso cuatro documentos se leyeron con líneas truncadas. «Completo» significa todas las líneas sin truncar.

| Archivo | Secciones leídas | Cobertura |
|---|---|---|
| `ESTADO_ACTUAL.md` | Líneas 1 a 1166 completas: §0.S20 a §0.2 y §1 a §9. Líneas 1167 a 1268 (§10 a §12, historial de limitaciones, próximos pasos antiguos y referencias), truncadas a 600 caracteres por línea | **Casi completa** |
| `DECISIONES_TECNICAS.md` | Las 320 líneas, truncadas a 230 caracteres (identificador y comienzo de cada decisión). D-GW-*, D-DB-53 a D-DB-57, D-DEP-05 a D-DEP-07, D-SEC-* y D-BUILD-01, truncadas a 380 caracteres | **Parcial**: identificadores y título de todas las decisiones, pero no el texto completo de cada justificación |
| `PLAN_TRABAJO_PENDIENTE.md` | Encabezado y §0.S5 completos (líneas 1 a 30); titulares de todo el resto | **Parcial** |
| `CONTINUIDAD_FINAL_INCIDESEC.md` | §0, §10 y §11 (truncados a 260 caracteres); titulares del resto | **Parcial** (documento histórico) |
| `HANDOFF_FABLE_52_INCIDESEC.md` | §12.2 a §12.9 (truncados a 300 caracteres); titulares del resto | **Parcial** (manda el §12) |
| `HANDOFF_OPUS.md` | Todo el documento (truncado a 450 caracteres por línea) | **Casi completa** |
| `INFORME_ESPECIAL_SONNET_GATEWAY_2026-11-16.md` | §1 completo; titulares de §2 a §17 | **Parcial** |
| `PLAN_MAESTRO_INCIDESEC_SMTP_IA_BD.md` | §1, §2, §6, §8, §9, §12, §13, §14 y §15 (truncados a 500 caracteres) | **Parcial** (faltan §3 a §5, §7, §10 y §11) |

**Por qué no se leyó todo:** `DECISIONES_TECNICAS.md` y `ESTADO_ACTUAL.md` suman unos 580 KB. Las partes no leídas son historial que el bloque §0 declara superado o duplicado en otros documentos. **Pendiente para una fase posterior:**
- leer el texto completo de `DECISIONES_TECNICAS.md`, en lotes;
- leer §0.S4 a §0.P de `PLAN_TRABAJO_PENDIENTE.md`;
- leer §2 a §17 del informe especial.

## 3. Decisiones: vigentes frente a históricas

| Tipo | Identificadores | Dónde mirar |
|---|---|---|
| Vigentes de arquitectura | D1 (monolito modular), D3 (SQL controlado), D99 (sesión opaca), D-DB-53 a D-DB-57, D-GW-05 a D-GW-17, D-SEC-CORREO, D-SEC-MFA-STAGING, D-DEP-07, D-BUILD-01, D-GIT-01 | `03_ESTADO_Y_DECISIONES_VIGENTES.md` §4 |
| Superadas, marcadas en el propio registro | D2 (34 tablas, superada por D-DB-41), D5 y D6 (JWT, superadas por D99), D8 (parcial), D-GW-01 (superada por D-GW-05 y D-GW-06), D-DB-50 (superada por D-DB-51), D-IA-27 (superada) | Columna «Decisión» con la marca **SUPERADA** |
| Propuestas, no adoptadas | D-DEP-05 (nube gratuita: NO-GO), D-GW-02 (adoptada en parte por D-GW-05) | `DECISIONES_TECNICAS.md` |

Nota de orden: en el archivo, las filas D-GW-05, D-GW-04 y D-GW-03 aparecen en ese orden, antes de D-GW-06. El registro no es estrictamente cronológico por número.

## 4. Implementaciones verificadas en el código (contraste documento ↔ código)

| Afirmación documental | Verificación en el repositorio (2026-11-19) | Resultado |
|---|---|---|
| Monolito modular, paquete `com.incidesec.backend.<modulo>` | 11 paquetes: agentes, evidencias, ia, incidentes, integraciones, notificaciones, organizaciones, plataforma, riesgos, seguridad y senales; una sola clase `@SpringBootApplication` (`BackendApplication.java`) | Confirmado (falta `plataforma` en la lista de `CLAUDE.md`) |
| JWT eliminado | `SecurityConfig` usa `SessionCreationPolicy.STATELESS`, desactiva el CSRF de Spring y añade `SesionCookieFilter` | Confirmado |
| 37 permisos tras V9 | `Permisos.java`: 37 constantes `public static final String` | Confirmado |
| V9: 3 columnas | `V9__liberacion_directa.sql`: `configuracion_organizacion.liberacion_correo`, `configuracion_organizacion.liberacion_directa_max_puntuacion` y `ordenes_correo.aprobacion VARCHAR(8)` | Confirmado |
| El código usa V9 | `OrdenCorreoRepositorio` lee y escribe `liberacion_correo`, `liberacion_directa_max_puntuacion` y `aprobacion` | Confirmado |
| Liberar ejecuta `postsuper -H` | `gateway/scripts/incidesec-postsuper`: `liberar` ejecuta `/usr/sbin/postsuper -H "$cola"`; `retener` ejecuta `-h` | Confirmado; **no** ejecuta `postqueue -i` |
| Clasificador TF-IDF + LinearSVC | `ia/incidesec_ia/entrenar.py`: `TfidfVectorizer` + `LinearSVC`, baseline `ComplementNB`, persistencia `joblib` | Confirmado |
| Servicio IA solo en loopback y con token | `ia/servicio/app.py`: 127.0.0.1:8090, cabecera `X-Incidesec-Ia-Token`, `hmac.compare_digest` | Confirmado |
| Modelo de Nexo | `backend/scripts/iniciar.ps1:210` y `deploy/demo-windows/iniciar-demo.ps1:82`: `qwen2.5:7b-instruct` por defecto. `application.properties` deja `incidesec.llm.modelo` vacío y el protocolo en `openai`; los lanzadores lo cambian | Confirmado (configurado por el lanzador) |
| Wazuh: Indexer y Manager | `WazuhPullService`: `wazuh-alerts-*/_search`, `/security/user/authenticate` y `/agents?select=...`; lista cerrada en `OperacionesWazuh` | Confirmado |
| Deduplicación de señales | `IngestaRepositorio`: `ON CONFLICT (organizacion_id, fuente_tipo, fuente_clave, identificador_externo) ... DO NOTHING` e idempotencia de lote | Confirmado |

## 5. Contradicciones registradas

| # | Documento A | Documento B / código | Interpretación | Por verificar |
|---|---|---|---|---|
| C1 | `ESTADO_ACTUAL.md:3`: «Actualizado: 2026-11-16 … Último cierre: §0.S12» | `ESTADO_ACTUAL.md:20`: §0.S20 del 2026-11-18 manda | La cabecera no se actualizó | — |
| C2 | §0.S20 y §0.S15 a §0.S19: «SIN COMMIT» | `git log`: `24101d2` y `2fd509b` (V9, mismo mensaje), `420b403`, `99d84b0`, `b03c39e`, `c887fd7`, `22df31a` y `52fe6bb` | Los documentos se escribieron antes del commit y no se actualizaron. Los dos commits de V9 con el mismo título merecen revisión | Diff de `24101d2` frente a `2fd509b` |
| C3 | `CLAUDE.md`: 48 tablas, 566 columnas, 30 triggers, 11 funciones | §0.S20: 569 columnas, 31 triggers, 12 funciones, 37 permisos | `CLAUDE.md` quedó en V8 | Decisión del usuario (regla permanente) |
| C4 | `CLAUDE.md`: 10 módulos | Código: 11 (`plataforma`) | Omisión en `CLAUDE.md` | — |
| C5 | `PLAN_MAESTRO…:` §1: «piloto Azure VALIDADO el 2026-11-14 (891 señales)» | `ESTADO_ACTUAL.md` §0.WZ, §0.MO y §0.BD (2026-11-13): «integración real NO EJECUTADA» | El plan es posterior y no tiene un bloque equivalente en `ESTADO_ACTUAL.md` | El informe del piloto en `docs/pruebas/2026-11-14/` |
| C6 | `D-DB-56` y `docs/sql/BASE DE DATOS FINAL 48 TABLAS/`: «SQL final» | `01_ESQUEMA_COMPLETO.sql` no contiene `liberacion_correo` y `02_DATOS_MAESTROS.sql` no contiene `CORREO_LIBERAR_DIRECTO` | La carpeta «final» es anterior a V9; `reconstruir-bd.ps1` aplica V9 después | Ver `02_BASE_DATOS_AUDITORIA_INICIAL.md` §4 |
| C7 | `PLAN_TRABAJO_PENDIENTE.md` (2026-11-16) | V9 y §0.S13 a §0.S20 | El plan no se actualizó desde §0.S5 | — |
| C8 | `CONTINUIDAD_FINAL_INCIDESEC.md` (41 tablas) | 48 tablas | Documento histórico | — |
| C9 | `HANDOFF_FABLE_52` §12.9: «árbol limpio salvo `INCIDESEC_SEGURIDAD_…`» | Estado inicial de esta auditoría: también `deploy/demo-windows/Caddyfile.bak-20261116-230115` sin versionar | Respaldo manual posterior | — |
| C10 | Contexto del estudiante: correo `18814410FD` liberado desde React | Ningún archivo de `docs/` menciona `18814410FD` | El caso no está documentado en el repositorio | Logs de Postfix del gateway |

## 6. Problemas resueltos citados en `estado` (muestra significativa)

- **H-12**, colisión de identidad Rspamd/Postfix: resuelta con el sufijo `|P` (D-GW-04).
- **Lua con `]]]`**: el error sintáctico se corrigió (§0.S13), pero no se validó en Rspamd.
- **Cloudflare 1010** por el User-Agent de urllib: resuelto con `IncideSec-Gateway/1.0` (§0.S16).
- **Rspamd no podía leer `politicas.json`**: resuelto con el modo 0640 y el grupo `_rspamd` (§0.S17).
- **502 de `app.mayecy.com`**: Caddy no estaba en marcha; ahora lo arranca `iniciar-demo.ps1` (§0.S15).
- **`quarantine` no registrada**: el mensaje se entregaba; resuelto con `actions.conf` y HOLD real (§0.S10).
- **`aprobacion VARCHAR(6)`** no admitía `DIRECTA`: cambiado a `VARCHAR(8)` (§0.S20).
- **AuthIT intermitente**: la causa era la resolución del reloj de Windows; se corrigió con `MarcaTiempo` (§0.MO).
- **JAR sobrescrito por Maven** con backends abiertos: resuelto con D-BUILD-01.

## 7. Prioridades que se derivan del estado

1. Llevar V9 a staging y validar una liberación real de extremo a extremo (con autorización).
2. Documentar con evidencia el piloto de Wazuh real (C5).
3. Cerrar las brechas académicas: evaluación de Nexo, etiquetado del clasificador, umbrales 5×5 y usabilidad.
4. Actualizar `CLAUDE.md`, `PLAN_TRABAJO_PENDIENTE.md` y la cabecera de `ESTADO_ACTUAL.md` (tarea del documentador; no se hizo en esta auditoría).
