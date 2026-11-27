# PLAN_TRABAJO_PENDIENTE — IncideSec

Actualizado: 2026-11-24 (§0.S6: consolidación en `main`, F1 corregida, GitHub privado por HTTPS y validación pendiente en Ubuntu). Antes: 2026-11-16 (sesión del gateway: bloque §0.S4; commits locales `7dadfd9`, `bf1e167` y `254659d`; rama `feat/gateway-smtp-control`). Antes: 2026-11-13 (precongelación del modelo de datos: bloque §0.PREC; commits locales `7ee366f`, `5eced53` y `a47d9e2`). Antes: 2026-11-13 (multiorganización A1, AuthIT/SenalesIT, IA-01 y veredicto Go/No-Go NO-GO: bloque §0.MO; commits locales sin push `39ff396`, `9120e93`, `7791907` y `7083a4e`). Antes: 2026-11-13 (Nexo, identidad, scroll, botón flotante, títulos, contexto de pantalla, revocación, V6 ensayada en base temporal y nube gratuita: bloque §0.W; código en el commit `cadafb2` sobre `77d8d64`). Antes: 2026-11-12 (asistente empresarial, respuesta en vivo, explicación del clasificador y nube: bloque §0.V; código en el commit `93a919c`). Antes: 2026-11-12 (hito IA de calidad y SMTP real automático: bloque §0.U; últimos commits `5bfe9aa` y `8405ad0`). Antes: 2026-11-11 (cierre SQL-41, diccionario 40/41, asistente LLM+RAG, SUPERADMIN propuesto y ruta multiclase: bloque §0.Q; último commit `e871c21`). Antes: 2026-11-11 (HITO P, staging privado y E2E: base de commit `93ea95b`; el commit del Hito P se registra en `git log`; bloque §0.P y filas V5, V7, V14 y de rendimiento, E2E y usabilidad actualizadas). Antes: 2026-11-11 (hito IA-DATA: último commit `746d18f`; V9 y V21 actualizadas; V23 a V30 nuevas en §0). Antes: 2026-11-10 (hito IA integral: filas de IA en §0, §1 y §5 actualizadas; V9, V13 y V17 a V22 de §0; último commit `1a3c593`. Antes: estabilización MFA, auditoría, inicio y correo: V2 y V3 en §0 actualizadas; filas V11 a V14 nuevas; último commit `5b24833`; informe `docs/pruebas/2026-11-10/INFORME_PRUEBAS_ESTABILIZACION_MFA_AUDITORIA.md`). Anterior (cierre documental; orden vigente en §0 y retoma en `docs/estado/CONTINUIDAD_FINAL_INCIDESEC.md`; último commit `e4258fc`): (MFA TOTP de laboratorio, ajustes de C5 y frontend C6: filas de §1 y §2 de C5, MFA y C6; cambios de MFA, C5 y C6 incluidos en `07fefaa`; base de IA en `ia/` sin commit y NO EJECUTADA; último commit `07fefaa`). Anterior: preparación de C4 Wazuh: `WazuhNormalizador` y `DestinoSaliente` implementados y probados en unitarias con datos sintéticos, sin commit y sin HTTP; informe `docs/pruebas/2026-11-10/INFORME_CIERRE_PREPARACION_C4_WAZUH.md`. Antes: hito C3 adaptador de señales de correo a nivel de servicio: implementado y probado con datos sintéticos, no validado, commit `cd6d4e6`; C2 con commit `70d8cff`; filas C1, C2, C3 y C4 y C5 en §0 y §3; informe `docs/pruebas/2026-11-10/INFORME_CIERRE_HITO_C3_CORREO.md`). Antes: 2026-11-09 (hito C1 fuentes de integración: implementado y probado, sin commit; filas C1 en §0 y §3; informe `docs/pruebas/2026-11-09/INFORME_CIERRE_HITO_C1_FUENTES.md`). Antes: 2026-11-09 (hito M8 y Flyway preparado y apagado; commits `c8f47cd`, `7bcdeff` y `36c9a1b`; filas M8, F1 a F5 y P5 en §0; informe `docs/pruebas/2026-11-09/INFORME_CIERRE_HITO_M8_FLYWAY.md`). Antes: 2026-11-09 (cierre técnico del bloque MFA y sesiones: O03 ejecutado, M2, M3, M4, MFA TOTP y correo, sesiones por cookie HttpOnly y CSRF; commits locales `5be3095`, `1bfb89b`, `12db6ee`, `71b3363`, `20310b4`, `5728ce7`, `bfd823d`; estado de las filas A1 a A9 y P1 a P10 en §0; informe `docs/pruebas/2026-11-09/INFORME_CIERRE_BLOQUE_MFA_SESIONES.md`). Antes: 2026-11-09 (cierre del Hito A, políticas de autenticación y cambio de contraseña: commits locales `13990af`, `a0487d0`, `5a1606e` y `8fb0315`; pendientes en §0, filas A1 a A9). Antes: 2026-11-09 (hito de JAR ejecutable y arranque verificado; commits locales `0a522fc` y `e95dea6`; pendientes de la auditoría de scripts en §1 y R11 de §0). Antes: 2026-11-09 (hito RBAC, permisos efectivos, habilitación de módulos y riesgos UI; commits locales `27750e9`, `f65ffb1`, `d3a5244`, `b91139b`; O02 ejecutado; §0 reordenado). Antes: 2026-11-09 (hito de evidencias de incidentes, saneado de logotipos, almacén privado y laboratorio; commits locales desde `b5e6436` hasta `f885f93`). Antes: 2026-11-09 (hito de configuración de organización y pulido de calidad). Antes: 2026-11-09 (pulido de UI de Roles y layout, sin commit) y 2026-11-08 (tras el hito "frontend: diseño, temas, i18n, login real, layout/rutas protegidas e incidentes", y el hito de administración, selector de idioma y tema por menú, y botón Volver; cambios sin commit).
Entrega prioritaria: Etapa 3, jueves 2026-11-12 (pruebas unitarias, integración, regresión y usabilidad). Revisión académica: 2026-11-09.

**Leyenda de estado:** `pendiente` (no iniciado) · `en curso` · `hecho parcial` (existe código o documentación, con límites) · `hecho` (con evidencia citada).
**Prioridad:** Alta (bloquea la entrega del 12-11 o una decisión académica), Media (necesario para el alcance del Taller II), Baja (alcance futuro o dependiente de infraestructura externa).
**Porcentajes:** no se dan. Se usa solo el estado por actividad, con evidencia, para no inventar cifras de avance.

Regla de lectura: "VALIDADO" solo cuando hay ejecución real citada y criterio académico confirmado. Lo que aquí figura como `hecho` tiene su evidencia en la columna correspondiente.

---

## 0. Orden vigente (2026-11-12; prevalece sobre la tabla siguiente)

### 0.S30 Orden vigente al 2026-11-26 (prevalece sobre §0.S6 y sobre las filas de F2–F9; ESTADO_ACTUAL §0.S30; detalle: `PUNTO_CONTROL_F8_WAZUH_2026-11-26.md`)
| ID | Pendiente | Prioridad | Estado | Criterio de cierre / siguiente acción |
|---|---|---|---|---|
| P0-F8-REAL | F8 real: SMTP Ubuntu + backend + PostgreSQL + FastAPI + Ollama | Alta | listo para ejecutar | Arrancar con `f8-arrancar-real.ps1`; crear en React la fuente CORREO (`evaluacionObligatoria`) con las 3 claves; túnel SSH inverso; `validar-f8-real.sh`; `verificar-f8.ps1 -Ids`. Evidencia sanitizada. |
| P0-V3 | Aplicar V3 (15..128, rotación 90 conservada) | Alta | propuesta | Respaldo verificable + ensayo ROLLBACK (`aplicar-sql.ps1`) y orden expresa; luego regenerar BD FINAL y diccionario. No bloquea F8. |
| P0-WZ | Wazuh real con la VM existente | Alta | bloqueado | Conectar Tailscale (estudiante); comprobar 9200/55000 y TLS; seguir `PROCEDIMIENTO_WAZUH_REAL_AZURE.md`. Revisión SSRF/TLS/DLS y H-08 pendiente. |
| H-F8-01 | `PENDIENTE_EVALUACION` indefinida | Alta | **parcial** | Hecho: alerta a 60 min (`F8-EVA-08`); 452 ya existe (F2). Pendiente: reevaluación autorizada (máx. 3; V11 con columna `reevaluaciones`, permiso, orden `REEVALUAR`; aprobar antes) y política de purga. Nunca entrega sin veredicto. |
| H-F8-02 / 05 / 07 | Ver `ARCHIVOS/16` §6 | Baja/Info | **corregidos** (`F8-EVA-06`, `F8-EVA-07`; H-F8-05 sin prueba específica) | `mvn verify` 192/0/1. |
| H-F8-04, 06, 08, 09 | Registrados en `ARCHIVOS/16` §6 | Baja/Info | pendiente | Corregir si aparecen en F8 real; el resto con prueba. |
| P0-ACCESO | `app.mayecy.com` solo SUPERADMIN (D-ACCESO-01) | Alta | diseño | Filtro por host en el backend + H-PLA-04 antes de abrir; Caddy/Access después (estudiante y ChatGPT). |
| P1-WZ-LOCAL | Wazuh Manager+Indexer+Dashboard en el Victus (D-WAZUH-LOCAL-01) | Media | diseño | Medir CPU/RAM/disco del Victus; decidir; no instalar sin orden. |
| P0-REACT-F8 | Campos F8 en el formulario de fuente CORREO | Alta | **hecho** (frontend 31/31 en `fuentes`) | Verificar a mano en `pnpm dev` al crear la fuente. |
| IA-ES | Spam en español sin detector; Nexo sin evaluación independiente | Alta | **revisión focalizada hecha (exploratoria)**: `docs/ia/REVISION_FOCALIZADA_IA1_NEXO_2026-11-26.md` | Hallazgos: 0/6 spam en español como SPAM; IA 1 se abstiene en los dos legítimos del guion F8 (el paso `6-veredictos-reales` puede fallar por falta de entrega real: resultado honesto); `re:`/`ok` salió PHISHING en IA 1 aislada. Pendiente: corpus español (fuente/licencia/costo), evaluadores humanos, medición de Nexo; sin tocar modelos. |
| F5F7-UBU | Ubuntu F5–F7 sobre `2709d22` | Alta | **hecho** (184/0/0; 10/10; 8/8; salida 0; evidencias `~/incidesec-lab/evidencias/f5-f7/20261126-182148-2709d22`) | Solo vale para `2709d22`. |
| REG-F8-CAND | Regresión F2–F4/F5–F7 sobre `bf895da` y F8 real | Alta | pendiente (propietario y ChatGPT) | Revisión candidata congelada (D-F8-CAND-01); no mezclar conteos. |
| P0-F8-CURL | `validar-f8-real.sh` necesita `curl` (no instalado en Ubuntu) | Alta | **resuelto sin instalar**: `smtp/scripts/curl_shim.py` + wrapper en `~/lab-bin` (punto de control §14) | Propietario/ChatGPT lo usan en la primera corrida; la candidata no cambia. |
| P1-ALTA-ORG-2 | Nuevas organizaciones sin `CORREO_LIBERAR_DIRECTO` por defecto + «sincronizar permisos nuevos» desde SUPERADMIN | Media | decidido (D-F8-PERM-02); **pendiente de implementar** tras la primera corrida F8 | Cambio de código en `crearOrganizacion` y endpoint de plataforma; sin esquema. |
| P0-F8-PERM | Permisos de F8 (claves POLITICAS y ORDENES) | **Alta (bloquea F8)** | **diagnosticado; SQL propuesto sin aplicar** | Propietario: (1) Modificar la fuente con la referencia `smtp-propio-lab` y Activar; (2) generar INGESTA; (3) respaldo + ensayo ROLLBACK + orden expresa del SQL; (4) volver a iniciar sesión; (5) generar POLITICAS y ORDENES. `docs/estado/PROCEDIMIENTO_PERMISOS_CORREO_F8_2026-11-26.md`. |
| P1-ALTA-ORG | Capacidades de organizaciones nuevas y existentes | Media | diseño (`DISENO_ALTA_ORGANIZACIONES_Y_CAPACIDADES.md`) | Decidir si `crearOrganizacion` excluye `LIBERAR_DIRECTO` y si se implementa «sincronizar permisos nuevos» desde plataforma. |
| P1-DEFENSA | Material técnico para ChatGPT (claves, ámbitos, roles, SSH/TLS/OAuth2/mTLS/HMAC, SMTP empresarial) | Media | **hecho (primera versión)** (`MATERIAL_SEGURIDAD_CREDENCIALES_Y_CORREO_PARA_DEFENSA.md`) | Fichas A–J y referencias oficiales por verificar. |
| P0-IA1 | Mejora de IA 1 (TF-IDF + LinearSVC): spam en español | Alta | **diagnóstico hecho** (`docs/ia/DIAGNOSTICO_IA1_CASCADA_2026-11-26.md`) | Causas con evidencia (sin datos de spam en español; el phishing en español no certifica legítimos en inglés; validación de 188 ejemplos). Pendiente: corpus y etiquetado humano autorizados, criterios de aceptación, partición sin fuga, medición; nada descargado ni entrenado; candidata intacta. |
| P1-RIESGO-PERFIL | Perfil de riesgo (banco de 70, asistente, modelo 5×5, Nexo, informe) | Media | **motor hecho; resto bloqueado por decisión de esquema** | Decidir V12 (1 tabla `perfiles_riesgo`) y el permiso `RIESGOS_GESTIONAR`; luego API+cifrado+aviso, React (ES/EN), activación atómica, Nexo, informe. Pendiente EN de enunciados y etiquetas. |
| P1-REPO | Organización de GitHub (retirar `docs/`, `docs_maestra/`, `.claude/`, `CLAUDE.md` del HEAD) | Media | **propuesta** (`PROPUESTA_ORGANIZACION_REPOSITORIO_GITHUB_2026-11-26.md`) | No ejecutar hasta cerrar F8: respaldo bundle+zip con SHA-256 en Windows y Ubuntu, mover 10 SQL a `backend/sql/`, `mvn test`, `git rm --cached` con orden expresa. Decisiones: Actions, `gateway/`, `deploy/staging/`. |
| IA-ES-PROP | Propuesta de spam en español y evaluación de Nexo | Alta | **propuesta** (`docs/ia/PROPUESTA_MEJORA_SPAM_ES_Y_EVALUACION_NEXO.md`) | Decidir fuente de datos, evaluadores humanos y protocolo; nada descargado ni entrenado. |
| F8-SUPL | Tres casos legítimos en español suplementarios | Media | después de la primera ejecución real (D-F8-SUPL-01) | Textos en `docs/ia/casos/`; guion original intacto. |
| F8-CAT | Categorías de incidente de laboratorio para el incidente automático | Media | **bloqueado por datos; procedimiento propuesto** (`PROPUESTA_INICIALIZACION_LAB_CATEGORIAS_Y_MATRIZ_2026-11-26.md`: reutiliza `02_DATOS_INICIALES_PROPUESTO.sql` y `R01–R03`, sin tablas ni permisos nuevos) | `categorias_incidente` está vacía en las organizaciones de laboratorio y no hay API ni pantalla para crearlas: el incidente automático registrará `SIN_CATEGORIA_VALIDA`. Opciones: omitir en la demo F8 o aprobar una siembra de datos de laboratorio (decisión del propietario; no imponer taxonomía oficial). |
| H-F8-01-REEV | Reevaluación manual (máx. 3) | Media | **pendiente, sin esquema** | Sin V11/permiso 38 por ahora (D-F8-CAND-01). |
| DOC-RECON | Contradicciones: ESTADO §0.S29 (Linux F2–F4 ya validado), PLAN, BD 03, docs 22/23/24, doc 21 (177), D-DB-56 duplicado | Media | parcial | D-DB-57 aclara D-DB-56; resto en curso. |
| NUEVO-10…15, H-F3-*, H-F4-05/06/08/09/10, H-DOC-F5F7-09/11/13, H-INT-*, H-PLA-04/06, H-18, H-EVI-01…19, H-01…H-14, P-BD, Q/R/P/V | Hallazgos previos | varios | **sin revisar en esta sesión** | Se conservan; recuperar detalle con búsqueda focalizada y priorizar los que impidan F8/Wazuh o comprometan seguridad (H-EVI-02/03 primero). |

### 0.S6 Pendientes tras la consolidación en `main`, F1 corregida y GitHub privado (2026-11-24; `main` con `6a1b793`, `dcb2663`, `b505990` y el commit de estado; sin push; `docs/estado/ESTADO_ACTUAL.md` §0.S21; prevalece sobre §0.S5 en Git, servidor SMTP propio, laboratorio Ubuntu y siguiente paso)

| # | Actividad | Responsable | Prioridad | Estado | Evidencia o referencia |
|---|---|---|---|---|---|
| 1 | Primer push de `main` por HTTPS (GCM) a `https://github.com/brianzapana1/incidesec.git` | Estudiante | Alta | hecho (2026-11-24; `origin/main` = `24fb61d`) | `docs_maestra/INFRAESTRUCTURA_GIT/03_REPOSITORIO_PRIVADO_Y_SINCRONIZACION.md` §3 |
| 2 | Elegir la autenticación Ubuntu → GitHub (PAT de alcance mínimo o clave SSH de la laptop) | Estudiante | Alta | hecho (2026-11-24; GitHub CLI; clon en `~/proyectos/incidesec`, declarado) | Mismo documento, §4 |
| 3 | Clonar en Ubuntu y validar F1 (UB-F1-01 a 06): `mvn verify`, ejecutor, `ss`, `smtplib`, *smuggling*, parada y puerto libre | Estudiante; Claude registra la evidencia | Alta | hecho, pruebas funcionales superadas (2026-11-24, DECLARADO; trazabilidad del JAR confirmada en Ubuntu el 2026-11-25; ESTADO §0.S26). Pendiente: evidencia del mensaje `servidor detenido` en UB-F1-05 (prueba propuesta en `18_SERVIDOR_SMTP_PROPIO/12_APAGADO_Y_REGISTRO_F1.md` §6), archivar las evidencias (§7.10) y, opcional, UB-F1-06 | `docs_maestra/MODULOS/18_SERVIDOR_SMTP_PROPIO/10_IMPLEMENTACION_F1.md` §7 |
| 4 | Archivar la evidencia de Ubuntu en `docs/pruebas/<fecha>/smtp-f1-ubuntu/` y marcar «Validado en Ubuntu» | Claude | Alta | pendiente | `10_IMPLEMENTACION_F1.md` §7.10 |
| 5 | Verificar el SSH de la laptop (solo clave, `PasswordAuthentication no`, `PermitRootLogin no`) y `ufw` | Estudiante | Media | pendiente | `LINUX_LAPTOP/04_PRUEBAS_Y_EVIDENCIAS.md` F0-SSH-01 |
| 6 | F2: cola durable, `fsync`, recuperación, *streaming* a disco y `250 queued as <id>` | Claude, tras la aprobación de DP-SMTP-03 | Media | hecho en Windows (2026-11-25, `730c414`; el estudiante autorizó F2 a F4 y DP-SMTP-03 sin esperar al punto 4); PENDIENTE DE VALIDACIÓN UBUNTU | `10_IMPLEMENTACION_F1.md` §8; `07_PROPUESTA_DECISIONES_DP_SMTP.md` §3 |
| 7 | Decidir los buzones (Maildir propio u opción Dovecot LMTP/IMAP) antes de F6 | Estudiante | Media | pendiente | `11_ESTRATEGIA_DESPLIEGUE_UBUNTU_AZURE.md` §10 |
| 8 | Estrategia Azure (mismo Java en la VM, túnel o mantener Postfix): solo análisis; recoger los datos de solo lectura de la VM | Estudiante | Baja | pendiente | `11_ESTRATEGIA_DESPLIEGUE_UBUNTU_AZURE.md` §4 y §6 |
| 9 | Documentación maestra del módulo Organizaciones (`docs_maestra/MODULOS/02_ORGANIZACIONES`) | Claude | Media | hecho (2026-11-24; 78/78 métodos; ESTADO §0.S22). Siguiente: `11_PLATAFORMA` | `docs_maestra/MODULOS/00_INDICE_MODULOS.md` |
| 10 | Decidir si `INCIDESEC_SEGURIDAD_MIGRACION_Y_DICCIONARIO/` y la v1 del plan (`Ubuntu/`) se versionan | Estudiante | Baja | pendiente | Sin versionar a propósito |
| 11 | Documentación maestra de Plataforma (`docs_maestra/MODULOS/11_PLATAFORMA`) | Claude | Media | hecho (2026-11-24; 99/99 métodos; ESTADO §0.S23) | Siguiente: `07_INTEGRACIONES` (hecho, punto 13) |
| 12 | Corregir H-PLA-04 (liberar los cupos del limitador tras un éxito del SUPERADMIN), H-PLA-06 (comentarios) y evaluar H-18 (servicio de `seguridad` para el alta) | Claude, con autorización | Media | pendiente (solo documentado) | `docs_maestra/MODULOS/11_PLATAFORMA/04_HALLAZGOS.md` |
| 13 | Documentación maestra de Integraciones (`docs_maestra/MODULOS/07_INTEGRACIONES`) | Claude | Media | hecho (2026-11-24; 462/462 métodos; ESTADO §0.S24). `08_AGENTES` hecho el 2026-11-25 (36/36 métodos, `438d6d1`) | Siguiente: `06_RIESGOS` |
| 14 | Verificar V9 en `incidesec_staging` antes de usar esta versión allí (H-INT-16); dar una vía al operador para `recifrarPendientes` (H-INT-08); correcciones de una línea H-INT-13, 02 y 04 | Estudiante (verificar staging) y Claude, con autorización | Media | pendiente (solo documentado) | `docs_maestra/MODULOS/07_INTEGRACIONES/04_HALLAZGOS.md` §3 |
| 15 | Validar F2, F3 y F4 en Ubuntu con `bash smtp/scripts/validar-f2-f4-ubuntu.sh` y devolver las evidencias de `~/incidesec-lab/evidencias/f2-f4/` | Estudiante; Claude registra la evidencia | Alta | pendiente | `docs_maestra/MODULOS/18_SERVIDOR_SMTP_PROPIO/16_VALIDACION_UBUNTU_F2_F4.md` |
| 16 | F5, integración autenticada con IncideSec | Claude | Media | hecho en Windows (2026-11-25, `fc258fb`; backend SIMULADO); PENDIENTE DE UBUNTU y de backend real (F8) | `18_SERVIDOR_SMTP_PROPIO/18_IMPLEMENTACION_F5_INTEGRACION.md` |
| 17 | F6, entrega local Maildir y visor | Claude | Media | hecho en Windows (2026-11-25, `7baa204`); PENDIENTE DE UBUNTU. El punto 7 (decidir buzones) queda resuelto por D-SMTP-F6-01 (Maildir propio; Dovecot no autorizado) | `19_IMPLEMENTACION_F6_ENTREGA.md` |
| 18 | F7, STARTTLS, SPF, DKIM y DMARC (RFC 9989) | Claude | Media | hecho en Windows (2026-11-25, `a3fcdb7`; DNS de laboratorio); PENDIENTE DE UBUNTU; `ResolutorDns.Jndi` sin validar | `20_IMPLEMENTACION_F7_TLS_AUTENTICACION.md` |
| 19 | Validar F5–F7 en Ubuntu con `bash smtp/scripts/validar-f5-f7-ubuntu.sh` y devolver `~/incidesec-lab/evidencias/f5-f7/` | Estudiante; Claude registra | Alta | pendiente | `21_VALIDACION_UBUNTU_F5_F7.md` |
| 20 | F8: integración real con el backend en `Incidesec_test` (fuente CORREO propia, tres credenciales, señal, política APLICADA, orden LIBERAR, contenido) | Claude y estudiante, con autorización | Media | **no autorizada** | `18_IMPLEMENTACION_F5_INTEGRACION.md` §9 |
| 21 | Backend (solo documentado, no imprescindible para F5): NUEVO-10 caducidad de despliegues, NUEVO-11 responder 409 a CONFIRMADO con hash distinto, NUEVO-13 validar `referenciaLog` tras sustituir direcciones, NUEVO-15 lectura del conjunto vigente de políticas | Claude, con autorización | Baja | pendiente | `17_REVISION_FOCALIZADA_PREVIA_F5_F7.md` §3 |
| 22 | Documentación maestra de `06_RIESGOS` y A–J de las clases F5–F7 | Claude (subagentes) | Media | en curso (2026-11-25) | `docs_maestra/MODULOS/00_INDICE_MODULOS.md` |

**Nota 2026-11-25:** el estudiante autorizó F2, F3 y F4 sin esperar a archivar la evidencia de F1 (punto 4, que sigue pendiente). **Criterios originales para empezar F2:** F1 validada en Ubuntu con la evidencia archivada (puntos 3 y 4); DP-SMTP-03 aprobada (formato y ubicación de la cola); acuerdo sobre la prueba de caída entre la escritura y el `fsync`.

### 0.S5 Pendientes tras retención y liberación (H-13), credenciales por función (H-14), permisos de correo, build aislado y reconstrucción de la BD (2026-11-16, segunda parte; commits locales `6c26355`, `c883b06`, `fc7e63f`, `e4a3e79` y `b4d23ed`; rama `feat/gateway-smtp-control`; sin push ni merge a `main`; `docs/estado/ESTADO_ACTUAL.md` §0.S6 y `docs/estado/HANDOFF_FABLE_52_INCIDESEC.md` §12; prevalece sobre §0.S4 en órdenes, credenciales, permisos, build, base de datos, pruebas, Postman y siguiente paso)

Fuente: `docs/estado/HANDOFF_FABLE_52_INCIDESEC.md` §12.8. Los puntos 1 a 8 son los pendientes del momento; los pendientes generales del §0.S4 que siguen vigentes se conservan en el punto 11.

1. **Usuario: backends locales (NO EJECUTADO).** Detener los procesos PID 32320 y 14900, que siguen desde `backend\target\`, y arrancar con `backend\scripts\iniciar.cmd lab` (copia de ejecución fuera de `target\`, D-BUILD-01).
2. **Claude: corrida completa de integración (NO EJECUTADA).** `mvn -B -ntp verify -Pintegracion` tras la corrección de `SeguridadPoliticaIT` (29 a 34). Solo se repitieron `SeguridadPoliticaIT` 12/12 y `EmpaquetadoIT` 3/3.
3. **Claude: colección Postman (PENDIENTE).** Corregir en `backend/postman/IncideSec.postman_collection.json` la descripción de `8r` (cita `FUENTES_GESTIONAR`; hoy crear exige `CORREO_POLITICAS_GESTIONAR` y publicar `CORREO_POLITICAS_PUBLICAR`) y la de `8s` (falta `CORREO_RETENER`). Recuento de 323 peticiones en 31 carpetas (cifra del agente principal; no reverificada).
4. **Usuario: Postman (NO EJECUTADO).** Reimportar la colección (reemplazar, no sumar) y ejecutar `8r` y `8s`. `docs/pruebas/GUIA_POSTMAN_WINDOWS.md` §4.24 y §4.25.
5. **Usuario: navegador (NO EJECUTADO).** `/correo/retenidos`, retención desde el detalle de señal y `PoliticasCorreoDialog` (permisos separados).
6. **Gateway: VM y Rspamd reales (NO EJECUTADO).** Instalar `gateway/adaptador` y `gateway/scripts/incidesec-postsuper` (sudoers solo para ese archivo); verificar `gateway/rspamd/incidesec_politicas.lua` (`set_pre_result` desde el postfiltro, `quarantine` a HOLD, `lua.local.d`); ejecutar GW-01 a GW-13 de `docs/integraciones/GUIA_VALIDACION_MANUAL_GATEWAY_SMTP.md` y una orden de retención y otra de liberación de extremo a extremo.
7. **Decisiones pendientes del usuario.** MEDIO-6 (cancelar o expirar un despliegue atascado; cancelar sin saber si el gateway instaló crea divergencia); expiración o cancelación de órdenes APROBADAS que el gateway no toma; BAJO-17 (`CORREO_POLITICA_CONFIRMADA` se audita sin usuario ni credencial). ALTO-2 queda mitigado por una clave por función (POR VERIFICAR si basta).
8. **Git (decisión del usuario).** Merge `--no-ff` de `feat/gateway-smtp-control` a `main` solo con aprobación. Sin push. Remoto privado: H-09.
9. **Documentación pendiente (no pedida en este relevo).** `docs/academico/esquema_1_0/der/` (regenerar a 48 tablas); `docs/arquitectura/GUIA_COMPLETA_MODULO_INTEGRACIONES.md` (H-13 y H-14; POR VERIFICAR si el cierre lo exige); `docs/guia_tecnica/12_INVENTARIO_MARKDOWN.md` (`GUIA_BASE_DATOS_RECONSTRUCCION.md`).
10. **Base de datos.** Flyway sigue APAGADO (V4 a V8 en `backend/sql/propuestas/`). `verificaciones_dominio` sin código (P-BD-12). MFA por HTTP en la base de reconstrucción NO EJECUTADO. `reconstruir-bd.ps1` tiene `PgBin` fijo en `D:\Program Files\bin` por defecto.
11. **Pendientes generales vigentes.** Opciones B y C del gateway (tras la prueba comparativa); dataset de IA y LinearSVC (`docs/ia/`); Nexo en navegador (`docs/ia/NEXO_CONTEXTO_VALIDACION_REAL.md` §5); notificaciones (D-NOT-02); riesgos 5x5 (H-02); Wazuh real; SUPERADMIN (H-04); H-08 (preincidentes), H-10 (`INCIDESEC_SEGURIDAD_MIGRACION_Y_DICCIONARIO/`, inspeccionada y no incorporada), H-11 (servidor, dominio y base de producción); producción (NO-GO, `docs/despliegue/MATRIZ_GO_NOGO_PRODUCCION.md`).

### 0.S4 Pendientes tras la sesión del gateway (2026-11-16; commits locales `7dadfd9`, `bf1e167` y `254659d`; rama `feat/gateway-smtp-control`; sin push ni merge a `main`; `docs/estado/ESTADO_ACTUAL.md` §0.S5; [HISTÓRICO: los puntos 2, 3, 5, 6 y 8 quedan superados en §0.S5; los demás siguen vigentes]; prevalece sobre §0.S3 en gateway, pruebas, Postman y siguiente paso)

Fuente: `docs/estado/HANDOFF_FABLE_52_INCIDESEC.md` §11.8.

1. **HECHO: adaptador en `gateway/adaptador`.** Repetido con `python -m unittest -v test_adaptador`: 28/28. El fallo aislado que vio el documentador coincidió con una edición en curso de las pruebas.
2. **Usuario: arranque real (NO EJECUTADO).** Detener los dos backends locales que tienen abierto `backend/target/backend-0.0.1-SNAPSHOT.jar`; reconstruir con `backend\scripts\iniciar.cmd lab` o `mvn -B -ntp -DskipTests package`; ejecutar `backend\scripts\probar-arranque.ps1 -Puerto 18080`. `EmpaquetadoIT` falló (2) por el JAR en uso.
3. **Usuario: Postman (NO EJECUTADO).** Reimportar la colección (317 peticiones en 30 carpetas) y ejecutar `8r` (políticas de correo) y `8q`. `docs/pruebas/GUIA_POSTMAN_WINDOWS.md` §4.24.
4. **Usuario: navegador (NO EJECUTADO).** Pantalla de políticas en Integraciones > Fuentes (`PoliticasCorreoDialog`) y el guion de Nexo de §0.S3 punto 1.
5. **Decisión H-13 (sin decidir).** HOLD y liberación desde la interfaz necesitan una tabla de órdenes del gateway: cambio del Esquema Académico 1.0, requiere aprobación (D-DB-53). Sin ella, la liberación sigue manual (`postsuper -H` en el gateway).
6. **Decisión H-14 (sin decidir).** Credencial propia para confirmar políticas (ALTO-1 de `gateway/README.md`). Hoy la clave del colector también confirma.
7. **Gateway: validación con IncideSec (NO EJECUTADO).** Instalar el adaptador en la VM `vm-incidesec-smtp` y ejecutar GW-01 a GW-13 de `docs/integraciones/GUIA_VALIDACION_MANUAL_GATEWAY_SMTP.md`. La validación manual SMTP-01 a SMTP-05 (Postfix y Rspamd, sin IncideSec) fue aprobada por el estudiante; no prueba la integración.
8. **Gateway: abiertos sin decidir.** ALTO-2 (un gateway por fuente), MEDIO-6 (cancelar despliegue atascado), MEDIO-7 (`hashConfiguracion` es la huella deseada), MEDIO-13 (permiso propio para publicar políticas, decisión del usuario; `CORREO_POLITICAS` es solo un nombre sugerido en `gateway/README.md`, no existe en el código), BAJO-17 (`credencialId` en la auditoría). Lua `incidesec_politicas.lua`: NO PROBADO.
9. **Git (decisión del usuario).** Merge `--no-ff` de `feat/gateway-smtp-control` a `main` tras aprobación. Sin push. Remoto privado: H-09.
10. **Pendientes generales (sin cambio en esta sesión).** Opciones B y C del gateway (tras la prueba comparativa; `docs/arquitectura/DECISION_GATEWAY_SMTP_A_B_C.md` §5 y §6); dataset de IA y LinearSVC (`docs/ia/`); Nexo en navegador (`docs/ia/NEXO_CONTEXTO_VALIDACION_REAL.md` §5); notificaciones (D-NOT-02 y avisos por asignación, riesgo y error de fuente); riesgos 5x5 (H-02); Wazuh real; reconstrucción de la BD (H-07); SUPERADMIN (H-04); producción (NO-GO, `docs/despliegue/MATRIZ_GO_NOGO_PRODUCCION.md`); CI sin ejecutar. Los textos de cada uno siguen en §0.S2, §0.NX y en las secciones 1 a 6 de este documento.

### 0.S3 Pendientes tras la sesión 3 (2026-11-15; commits locales hasta `54668b4`; sin push; `docs/estado/ESTADO_ACTUAL.md` §0.S3; prevalece sobre §0.S2 y §0.NX en Git, despliegue y gateway) [HISTÓRICO en gateway, pruebas, Postman y siguiente paso: ver §0.S4]

Fuente: `docs/estado/HANDOFF_FABLE_52_INCIDESEC.md` §9.7 y §9.8.

1. **Usuario, navegador (NO EJECUTADO).** `backend\scripts\iniciar.cmd lab` y `pnpm dev`; guion de `docs/ia/NEXO_CONTEXTO_VALIDACION_REAL.md` §5; observar el primer sondeo automático de Wazuh.
2. **Usuario, Azure (PREPARADO; NO EJECUTADO).** VM del gateway con `docs/integraciones/PROCEDIMIENTO_GATEWAY_SMTP_AZURE.md` §4 y §5; pruebas 1 a 8, sin abrir el puerto 25; anotar resultados reales y los `[VERIFICAR]`.
3. **Claude, con H-08 decidida.** Implementar §6.3 de HANDOFF (confirmación humana de señales o de grupos) en una rama `feat/preincidentes`. Sin decisión no hay trabajo de preincidentes.
4. **[HISTÓRICO: H-12 RESUELTA el 2026-11-16, D-GW-04; ver §0.S4.]** **Claude, con H-12 decidida.** Resolver la colisión de identidad del gateway (adaptador o `CorreoNormalizador`; `gateway/README.md`).
5. **Decisiones del usuario.** H-08 a H-12 (HANDOFF §9.7) y H-05 (D-GW-02, que condiciona la liberación de retenidos).
6. **Despliegue.** Matriz NO-GO con 6 bloqueantes (`docs/despliegue/MATRIZ_GO_NOGO_PRODUCCION.md`). Las correcciones de `deploy/staging/` no tienen segunda auditoría ni ejecución; Docker, CI y el SQL de 47 tablas siguen NO EJECUTADOS.
7. **Sin cambio:** Nexo, notificaciones (umbral D-NOT-02, avisos por asignación, riesgo y error de fuente) y clasificador IA (H-07). Ver §0.S2 y §0.NX.
8. **HECHO:** commits del trabajo acumulado (HANDOFF §6.1 y §9.1; rango `0414eb5..HEAD`).

### 0.S2 Pendientes tras la sesión 2 (2026-11-15; SIN COMMIT; `docs/estado/ESTADO_ACTUAL.md` §0.S2; prevalece sobre §0.NX)

Fuente: `docs/estado/HANDOFF_FABLE_52_INCIDESEC.md` §4 y §6; informe `docs/pruebas/2026-11-15/INFORME_SESION_2_CORREO_PLANIFICADOR.md`.

1. **Commits (decisión del usuario). HECHO en la sesión 3 (§0.S3; HANDOFF §9.1).** [HISTÓRICO: pendiente en la sesión 2] Orden propuesto en HANDOFF §5 (6 commits; sin `git add .`; sin `.postman/` ni `postman/`). Este documentador no ha hecho commit.
2. **Prueba manual en navegador (NO EJECUTADA).** Guion de `docs/ia/NEXO_CONTEXTO_VALIDACION_REAL.md` §5 con dos usuarios, más la campana y `/notificaciones`. Observar en el registro que el sondeo automático corre (con PULL habilitado en `lab`).
3. **Postman.** Reimportar la colección (311 peticiones en 29 carpetas). Ejecutar `8q`, `8l` y la petición de fuentes sin intervalo. `accessTokenB` se rellena a mano. NO EJECUTADA.
4. **Decisiones del usuario.**
   - H-01: agente «BrianLaptop» (conservar o revocar).
   - H-02: aprobar umbrales de riesgo y autorizar `R01` y `R02` en `Incidesec_test`.
   - H-04: crear el primer SUPERADMIN.
   - H-05: D-GW-02.
   - H-06: `leida_at` ya no es necesaria (D-NOT-05); cerrar o mantener.
   - H-07: taxonomía de categorías.
   - D-NOT-02: umbral 10 para producción; 7 u 8 para ver avisos en el laboratorio.
   - D-IA-45: redacción de salida.
   - D-NOT-01, D-NOT-04 y D-NOT-05: adoptadas en sesión, pendientes de confirmación.
   - Nueva: preferencias de correo por usuario (requiere columna nueva).
5. **Autorizaciones pendientes.** (a) Ensayo del SQL de 47 tablas en base temporal (ruta A de `backend/sql/reconstruccion/00_INSTRUCCIONES.md`). (b) Prueba de correo con Mailpit en `lab` (captura local, nunca SMTP real). (c) `R01` y `R02`. (d) Piloto Wazuh en Azure (§0.BD; requiere clave maestra V7).
6. **Correo de avisos.** Encender `INCIDESEC_NOTIFICACIONES_CORREO=true` solo tras (5b). Sin envío real validado. Pendiente BAJO C7: `ix_notificaciones_cola` no incluye `canal` (rendimiento).
7. **Auditoría Wazuh, SQL y SUPERADMIN (sin corregir).**
   - W1 MEDIO: exclusión de sondeos solo en memoria.
   - W2 MEDIO: mismo agente aprobado en dos organizaciones (decisión H-01).
   - W3 BAJO: `FUENTE_NO_SONDEABLE` fuera de la espera creciente.
   - S1 MEDIO: el bootstrap de organización no marca cambio obligatorio de contraseña (decisión: exigirlo en código o en procedimiento).
   - S2 MEDIO: reinicio con variables de bootstrap de SUPERADMIN reabre la ventana de 60 min.
   - S3 INFO: comentario desfasado en `PlataformaConfig`.
8. **Nexo.** B4 y B10 cerrados. Pendientes: B8 (`IaService.recortar` por UTF-16; preexistente) y B9 (N+1 al listar fuentes Wazuh).
9. **Esquema.** Reverificar el SHA-256 del SQL de 47 tablas (`21c7f7f30454…a7012ca4`) en base temporal. Hasta entonces no se afirma que el script reproduce la base.
10. **Discrepancia documental (no corregida).** `docs/ia/GUIA_ETIQUETADO.md` usa `DESCONOCIDA` (taxonomía v1); `docs/ia/TAXONOMIA_RECOMENDADA_V2.md` usa `EVIDENCIA_INSUFICIENTE`. Se resuelve con H-07.
11. **Preincidentes (propuesta, no implementada).** Primera entrega sin cambio de esquema (HANDOFF §6.5). Sin IA mientras no haya modelo validado.
12. **Clasificador multiclase.** Bloqueado por H-07, por el segundo evaluador y por la anotación con kappa (HANDOFF §6.6).
13. **Notificaciones.** Sin preferencias por usuario; sin avisos de riesgo, asignación ni estado. `MailpitRealIT` NO EJECUTADO.

### 0.NX Pendientes tras Nexo contextual, notificaciones internas y sondeo Wazuh (2026-11-14; SIN COMMIT; `docs/estado/ESTADO_ACTUAL.md` §0.NX; prevalece sobre §0.BD en estos temas) [HISTÓRICO en los puntos marcados; ver §0.S2]

1. **Commits (decisión del usuario). HECHO en la sesión 3 (§0.S3; HANDOFF §9.1).** [HISTÓRICO: sin commit al cierre de la sesión 2] Todo el trabajo del hito está sin commit: Nexo, notificaciones, sondeo Wazuh, SQL corregido, Postman y documentación. Propuesta: separar por tema, sin `git add .`, con `git diff --check` previo. Este documentador no ha hecho commit.
2. **Prueba manual en navegador (NO EJECUTADA).** Guion de `docs/ia/NEXO_CONTEXTO_VALIDACION_REAL.md` §5 (Inicio, Señales con filtros, detalle de señal, detalle de incidente, Riesgos, usuario sin `SENALES_LEER`) y, con dos usuarios, la campana y la página `/notificaciones`.
3. **Decisiones del estudiante.** D-NOT-02 (umbral 10 de `wazuh-nivel-minimo`, PROPUESTA); D-NOT-01 (`estado` como «leída» frente a H-06); D-IA-45 (redacción de salida); la regla de avisos exige `SENALES_REVISAR` y `SENALES_LEER` (resuelto en código tras la auditoría).
4. **Postman.** Reimportar `backend/postman/IncideSec.postman_collection.json`. [HISTÓRICO: hoy 311 peticiones, ver §0.S2.] Cifra verificada: 310 peticiones en 29 carpetas (`node` con `JSON.parse`). Ejecutar `8q` y `8l`, con `INCIDESEC_NOTIFICACIONES_SENALES=true` solo sobre `Incidesec_test`.
5. **Verificaciones sin ejecutar.** [CERRADO en §0.S2: la consulta se hizo.] Consulta de que `NotificacionesIT` no dejó filas fuera de organizaciones `it-*` (`psql` no está en el PATH). La exclusión de organizaciones suspendidas en el sondeo tiene prueba: `WazuhPullIT.sondeoAutomaticoRespetaIntervaloNoDuplicaYEsperaTrasFallos` (D-WZ-12).
6. **Auditoría pendiente.** [HISTÓRICO: B4 y B10 cerrados en §0.S2.] B4 (todo despachador debe filtrar `canal <> 'IN_APP'`), B8 (`IaService.recortar` por UTF-16; preexistente), B9 (N+1 en fuentes Wazuh), parte de B10 (revocación con señal en pantalla). Observación: `X-Incidesec-Token-Mode: body` con Bearer desactiva Origin y CSRF (solo laboratorio); revisar la CORS del laboratorio.
7. **Esquema.** Reverificar en base temporal, con autorización, el SQL de 47 tablas corregido (SHA-256 `21c7f7f3…12ca4`). Hasta entonces no se afirma que el script corregido reproduce la base.
8. **Plan maestro sin cambio.** H-01 (agente «BrianLaptop»), H-02 (modelos de riesgo), H-05 (D-GW-02), H-06 (`leida_at`), H-07 (taxonomía). [HISTÓRICO: el correo de avisos se implementó y quedó apagado en §0.S2; siguen pendientes las preferencias.] Correo de avisos (outbox, reintentos, preferencias) NO IMPLEMENTADO.
9. **Sondeo Wazuh.** Defectos conocidos sin corregir: sin exclusión entre instancias; asignaciones solo en `INCIDESEC_WAZUH_ASIGNACIONES`; `AgentesPage` pide el id a mano.
10. **Piloto Wazuh en Azure (de §0.BD).** Sigue pendiente de autorización expresa y de la clave maestra V7.

### 0.BD Pendientes tras el cierre de BD y el Esquema Académico 1.0 (2026-11-13; último commit de código `da4e85e`; `docs/estado/ESTADO_ACTUAL.md` §0.BD; prevalece sobre §0.PREC y §0.CONS)

Línea base: `docs/arquitectura/ESQUEMA_ACADEMICO_1_0.md`. Informe: `docs/pruebas/2026-11-13/INFORME_HITO_CIERRE_BD.md`.

**Estado de los pasos previos (§0.PREC y §0.CONS):**

| Paso previo | Estado |
|---|---|
| PREC 1, 2, 3 y 10; CONS 1, 2, 3 y 5 (aprobar, respaldar, ensayar y aplicar V6+V7) | **CERRADO** el 2026-11-13: respaldo verificado, ensayo, aplicación en una transacción con `backend/scripts/aplicar-v6-v7.ps1`; catálogo 47/547/115/144/29 |
| PREC 5 (carga de `INCIDESEC_CREDENCIALES_CLAVE` desde DPAPI en `iniciar.ps1`) | **CERRADO** (`da4e85e`) |
| PREC 6 y CONS 4 y 6 (regresión integral, arranque; código V7) | **CERRADO**: integración 406/406, unitarias 363/363, arranque verificado (código V7 en `5eced53` y `a47d9e2`) |
| PREC 4 (clave maestra V7 del laboratorio) | **PENDIENTE**: paso manual del estudiante (P-BD-1) |
| PREC 7 (E2E de plataforma) | **PENDIENTE**: decisión (P-BD-3) |
| PREC 8 (Postman) | **PARCIAL**: colección de 299 peticiones actualizada; reimportación y ejecución de `8m` y `8p` pendientes (P-BD-5) |
| PREC 9 y CONS 7 a 14 (Azure y Wazuh real) | **PENDIENTE** (P-BD-2) |

**Pendientes vigentes.** Los M2 a M5 son IDs de la auditoría de BD del 2026-11-13; no confundirlos con M4, M6 y M7 de la auditoría de plataforma del 2026-11-12, cuyo estado queda sin verificar.

| # | Pendiente | Autorización | Bloquea |
|---|---|---|---|
| P-BD-1 | Clave maestra V7 del laboratorio: creación manual con DPAPI en `%LOCALAPPDATA%\IncideSec\credenciales-salientes.key` (`ESQUEMA_ACADEMICO_1_0.md` §6); respaldo fuera de línea. Sin ella, el registro de credenciales responde 503 | **[AUT]** manual del estudiante | Registrar credenciales en `lab`; piloto Azure |
| P-BD-2 | Piloto Azure y Wazuh real: encender la VM, NSG y proxy sin exponer 9200 ni 55000, usuarios de servicio de solo lectura, escenarios 1 y 2, sondeos reales, apagar la VM (`docs/despliegue/PROCEDIMIENTO_WAZUH_REAL_AZURE.md` §F) | **[AUT]** (VM, costo) | Validación de Wazuh real y de la confirmación dedicada |
| P-BD-3 | E2E `frontend/e2e/plataforma.spec.ts`: requiere un SUPERADMIN persistente e imborrable en `Incidesec_test`. Decidir si se crea | **[AUT]** decisión (crea datos) | Validación de 6A y 6B en navegador |
| P-BD-4 | E2E `asistente.spec.ts` y `mfa-totp.spec.ts`: NO EJECUTADOS (configuración específica: LLM de laboratorio y cuenta sin MFA) | **[AUT]** | Cierre del E2E completo |
| P-BD-5 | Postman: reimportar `backend/postman/IncideSec.postman_collection.json` (299 peticiones). Newman no está instalado; ejecutar `8m` y `8p` solo con autorización | **[AUT]** si escribe datos | Evidencia Postman de V6 y V7 |
| P-BD-6 | Auditoría M2: una organización suspendida con fuente activa deja a otra dedicada en CONFLICTO sin salida de plataforma | Pendiente (plataforma apagada) | Activación de la plataforma |
| P-BD-7 | Auditoría M3: colisión de `cluster_uuid` entre organizaciones (fallo cerrado; trade-off con el caso proxy A-1) | Decisión de diseño | Activación de la plataforma |
| P-BD-8 | Auditoría M4: el cupo global de 50 intentos por correo puede bloquear al SUPERADMIN. Documentar la recuperación o quitar el cupo global | Decisión | Activación de la plataforma |
| P-BD-9 | Auditoría M5: intentos fallidos de SUPERADMIN sin evento | Pendiente | Activación de la plataforma |
| P-BD-10 | B7: la rotación de clave (`CredencialSalienteService.recifrarPendientes()`) no tiene punto de entrada operativo | Pendiente | Rotación de la clave maestra |
| P-BD-11 | B9: `TRUNCATE` no bloqueado por triggers; rol único `postgres` propietario y usado por la aplicación en laboratorio (R-3) | Pendiente (privilegios mínimos sin aplicar) | Mínimo privilegio |
| P-BD-12 | B10: `verificaciones_dominio` reservada y sin uso en código | Pendiente | — |
| P-BD-13 | Q9 / V3: `longitud_minima` 15 sin aplicar en `Incidesec_test` (ver Q9; no altera tablas ni conteos) | **[AUT]** con respaldo verificable justo antes | Coincidencia del catálogo con el SQL de instalación nueva (hoy 6 líneas de diferencia, todas de V3) |
| P-BD-14 | Riesgos residuales: sesión de plataforma sin inactividad, respaldos en disco sin cifrar (B3) y el resto de B1 a B15 | Pendiente | — |
| P-BD-15 | Documentación: DER sin renderizar (PlantUML no instalado); esquema 1.0 no incorporado al documento académico Word (no tocado en este hito); `CLAUDE.md` modificado sin commit por el agente principal: revisar y commitear con el hito | Pendiente | Entrega académica |

**Siguiente paso:** P-BD-1 (clave manual del estudiante) y después P-BD-2 (piloto Azure), ambos con autorización expresa.

### 0.PREC Pendientes tras la precongelación del modelo (2026-11-13; sin commit de docs; `docs/estado/ESTADO_ACTUAL.md` §0.PREC) [HISTÓRICO: los pasos 1, 2, 3, 5, 6 y 10 quedaron cerrados por §0.BD]

Ninguna acción de esta tabla se había ejecutado en ese momento. «[AUT]» = requiere autorización expresa del estudiante en ese momento; la autorización de un paso no cubre el siguiente. `incidesec_dev` no se toca. Flyway sigue apagado.

| # | Acción | Autorización | Bloquea |
|---|---|---|---|
| 1 | Aprobar V6+V7 (47 tablas) o una alternativa (D-DB-50, D-DB-51; `docs/md_desactualizados/arquitectura/PRECONGELACION_MODELO_DATOS.md` §10) | **[AUT]** Decisión expresa del estudiante | Aplicación y congelación del esquema |
| 2 | Respaldo verificable de `Incidesec_test` justo antes: `pg_dump -Fc`, `pg_restore --list` y SHA-256 | **[AUT]** | Paso 3 |
| 3 | Aplicar V6 y luego V7 en `Incidesec_test` con `backend/scripts/aplicar-sql.ps1` (estrategia C, una sola ventana). Comprobar el catálogo: 47 tablas, 547 columnas, 115 FK, 32 únicas, 215 CHECK, 144 índices, 29 triggers, 11 funciones | **[AUT]** y respaldo del paso 2 | Congelación; pasos 4, 6 y 7 |
| 4 | Clave maestra V7 del laboratorio (`INCIDESEC_CREDENCIALES_CLAVE`): generarla, guardarla con DPAPI fuera de OneDrive y del repositorio, y respaldarla fuera de línea. Si se pierde, las credenciales cifradas hay que registrarlas de nuevo | **[AUT]** | Registrar credenciales en laboratorio |
| 5 | Extender `backend/scripts/iniciar.ps1` para cargar `INCIDESEC_CREDENCIALES_CLAVE` desde DPAPI (hoy no lo hace; búsqueda sin coincidencias). Cambio de script, sin código Java | **[AUT]** | Arranque de `lab` con V7 |
| 6 | Regresión integral `mvn -B -ntp verify -Pintegracion` (todas las ITs) y `probar-arranque.ps1` tras el paso 3 | Sin datos nuevos | Cierre del hito (CLAUDE: arranque obligatorio antes de una versión demostrable) |
| 7 | Habilitar la plataforma en laboratorio (`incidesec.plataforma.habilitada=true`) y ejecutar el E2E `plataforma.spec.ts` (confirmación SUPERADMIN con HTTP real) | **[AUT]** si el laboratorio escribe datos | Validación de 6A |
| 8 | Reimportar `backend/postman/IncideSec.postman_collection.json` (299 peticiones) y ejecutar la carpeta `8p` (con Newman o a mano) | **[AUT]** si escribe datos | Evidencia Postman de V7 y plataforma |
| 9 | Azure y Wazuh real: encender la VM, NSG, respaldos, proxy, TLS, pilotos 1 y 2 | **[AUT]**; ver §0.CONS, pasos 7 a 14 | Validación de V7 con Wazuh real y de la confirmación dedicada |
| 10 | Rollback si el paso 3 falla: restaurar el respaldo del paso 2. Los `_ROLLBACK` solo valen si las tablas nuevas siguen vacías | **[AUT]** | Recuperación de `Incidesec_test` |

### 0.CONS Pendientes tras la consolidación final (2026-11-13; sin commit; `docs/estado/ESTADO_ACTUAL.md` §0.CONS; prevalece sobre §0.MO en estos temas) [HISTÓRICO en V6, V7 y el esquema: superado por §0.BD; los pasos 1 a 6 están cerrados; 7 a 14 pendientes, ver §0.BD]

Ninguna acción de esta tabla se ha ejecutado. «[AUT]» = requiere autorización expresa del estudiante en ese momento; la autorización de un paso no cubre el siguiente. La VM de Azure sigue apagada.

| # | Acción | Autorización | Bloquea |
|---|---|---|---|
| 1 | Aprobar o rechazar V6+V7 (47 tablas) o una alternativa (D-DB-50; `docs/arquitectura/CONSOLIDACION_FINAL_ARQUITECTURA_Y_ESQUEMA.md` §8) | **[AUT]** Decisión del estudiante | Ensayo, aplicación, código V7 y congelación del modelo |
| 2 | Respaldo verificable de `Incidesec_test` justo antes del cambio: `pg_dump -Fc`, `pg_restore --list` y SHA-256 | **[AUT]** | Aplicación (paso 5) |
| 3 | Ensayo en base temporal (`backend/scripts/ensayo-plataforma.ps1`, patrón): 41 → V6 → V7 → ROLLBACK V7 → ROLLBACK V6 → V6+V7 → eliminar la base temporal. Incluye `PlataformaBdTemporalIT` y una prueba temporal de V7 (POR CREAR) | **[AUT]** (crea y borra una base temporal) | Aplicación; `PlataformaBdTemporalIT` hoy NO EJECUTADA (0 casos) |
| 4 | Implementar el código de V7: `CifradoCredenciales` (AES-256-GCM de la JCA con datos asociados), `CredencialSalienteRepositorio`, `POST/DELETE /api/integraciones/fuentes/{id}/credenciales-salientes` con reautenticación; `WazuhPullService.credencial()` prefiere la credencial ACTIVA de V7 y deja `env:` como compatibilidad | Tras la aprobación del paso 1 | Carga de credenciales desde la interfaz |
| 5 | Aplicar V6 y V7 en `Incidesec_test` con estrategia C (`aplicar-sql.ps1`) y registrar conteos del catálogo (tablas, columnas, FK, índices, triggers) | **[AUT]** y respaldo del paso 2 | Congelación del modelo (criterios de §10 de la consolidación) |
| 6 | Regresión completa y `probar-arranque.ps1` tras la aplicación | Ninguna (sin datos nuevos); ejecutar tras el paso 5 | Congelación |
| 7 | Azure: encender la VM (anotar la hora, el costo corre desde aquí) | **[AUT]** Manual, en el portal | Todo lo de Wazuh real |
| 8 | Leer el NSG (esperado: ninguna regla de entrada a 9200 ni a 55000 desde Internet) | **[AUT]** Solo lectura | Proxy y pasos 9 a 12 |
| 9 | Respaldo de configuraciones de Wazuh (`opensearch.yml`, `ossec.conf`, `internal_users.yml`, `roles*.yml`, certificados) | **[AUT]** | Cambios en Wazuh |
| 10 | Proxy privado con verificación del upstream (D-WZ-09) o alternativa, y Indexer solo por red privada (B2) | **[AUT]** Cambia la VM | Conectividad hacia el Indexer |
| 11 | Identidad TLS verificable `wazuh.incidesec.internal` firmada por la CA de Wazuh (D-WZ-05, B1); almacén solo con la CA (`INCIDESEC_WAZUH_TRUSTSTORE`, B4) | **[AUT]** Toca certificados | Verificación TLS sin excepciones |
| 12 | Usuarios de servicio de solo lectura en Indexer y Manager, con DLS por organización cuando haya más de una (B3) | **[AUT]** Toca usuarios de Wazuh | Aislamiento en el origen (Piloto 2) |
| 13 | Piloto 1 (Azure como instalación dedicada de una organización de prueba): registrar la fuente DEDICADA desde la interfaz; verificar con **Verificar conexión**; confirmar la instancia con `uuid-org@host:puerto=*` en `INCIDESEC_WAZUH_ASIGNACIONES` | **[AUT]** (la confirmación es una decisión de confianza) | Sondeo del Piloto 1 |
| 14 | Piloto 2 (Laboratorio A = `001`, B = `002`, instalación compartida): asignaciones del operador; cualquier dedicada sobre esa instancia queda en `CONFLICTO` (es lo correcto) | **[AUT]** | Demostración multiorganización sobre Wazuh real |
| 15 | Sondeo real autorizado: importa alertas como señales PENDIENTES en `Incidesec_test` (escribe datos) y luego deduplicación | **[AUT]** (B5) | Verificación de señales reales |
| 16 | Newman o Postman contra el servidor: reimportar `backend/postman/IncideSec.postman_collection.json` (292 peticiones) y ejecutar la carpeta `8o` | **[AUT]** si escribe datos; la carpeta 8o es solo lectura | Evidencia de Postman |
| 17 | E2E Playwright de Fuentes (verificación de Wazuh y del gateway) y de la plataforma (`plataforma.spec.ts`) | Sin cambio en datos si se usa el laboratorio | Validación de interfaz |
| 18 | Hito de correo real: VPS, Postfix, Rspamd, TLS, MX, HOLD y colector con búfer persistente (§5.3 de la consolidación) | **[AUT]** | Gateway OPERATIVO real y habilitación operativa |
| 19 | Investigar la intermitencia de `ChatEnVivoRealIT.asistenteEmpresarialEnVivoConModeloReal` (línea 185) con el modelo real | Sin datos nuevos | Regresión limpia |
| 20 | Commit local del hito tras revisión (código, pruebas, auditoría y documentación). No hay push | **Decisión del estudiante** | Cierre formal del hito |
| 21 | Evaluar H-DB-4 (tabla de asignaciones del operador en lugar de `INCIDESEC_WAZUH_ASIGNACIONES`): candidata a excepción justificada si el Piloto 2 lo exige | **[AUT]** y registro en DECISIONES | Alta de instalaciones dedicadas sin editar variables |
| 22 | Diccionario de datos del esquema de 47 tablas, generado desde el catálogo real tras el paso 5 (no antes) | Tras el paso 5 | Documento académico |

Veredicto vigente: producción NO-GO (`docs/despliegue/MATRIZ_GO_NOGO_PRODUCCION.md`). El modelo de datos está en NO-GO hasta cumplir los criterios de §10 de la consolidación.

### 0.MO Multiorganización A1, AuthIT/SenalesIT, IA-01 y Go/No-Go (2026-11-13; commits locales sin push `39ff396`, `9120e93`, `7791907` y `7083a4e`; prevalece sobre §0.WZ en A1 y AuthIT; `docs/estado/ESTADO_ACTUAL.md` §0.MO)
Orden de las acciones. Ninguna se ha ejecutado. La VM de Azure está apagada a propósito. Las acciones 1 a 3 cambian la VM o sus servicios, la 4 cambia la configuración de la plataforma, y las acciones 5 y 6 escriben datos en `Incidesec_test` (cada una requiere autorización expresa del estudiante).
1. **Encender la VM y leer el NSG (con autorización):** reglas de entrada para 22, 443, 9200 y 55000, y comprobaciones previas de solo lectura de `docs/arquitectura/MULTIEMPRESA_WAZUH.md` §3 (`ss -tlnp`, `opensearch.yml`, SAN y CA de `indexer.pem` y `root-ca.pem`, `filebeat test output`, `systemctl status wazuh-dashboard`, `agent_control -l`, `tailscale status`). Procedimiento: `docs/despliegue/PROCEDIMIENTO_WAZUH_REAL_AZURE.md` §A. Respaldo previo de `opensearch.yml`, `api.yaml` y certificados.
2. **Conectividad hacia el Indexer (D-WZ-09):** proxy Nginx en la VM (`MULTIEMPRESA_WAZUH.md` §3, alternativa 1a) tras validar el SAN del certificado del Indexer (POR VERIFICAR). Si no valida, acceso directo restringido (alternativa 2), que reinicia el Indexer. Tailscale Serve está descartado.
3. **Usuarios de servicio por organización con DLS (D-WZ-08, `MULTIEMPRESA_WAZUH.md` §2.A):** `incidesec_lector_<org>` en el Indexer con DLS `agent.id` por organización, y `incidesec_api_<org>` en el Manager. Prueba obligatoria: como usuario de A, `_search` de 002 da 0; `_count` total solo de 001; `_mget` o `GET _doc` de un documento de B no lo devuelve; `_plugins/_security/authinfo` sin roles heredados. Verificar que `agent.id` es `keyword` en el índice real (POR VERIFICAR).
4. **Asignación del laboratorio (D-WZ-06):** definir `INCIDESEC_WAZUH_ASIGNACIONES` con el uuid de la organización A y `001`, y el de la organización B y `002`, contra la instancia del endpoint de la fuente. Sin esta variable, la fuente con endpoint no aprueba ni importa nada. Reiniciar el backend. Sustituir por la tabla de V6 solo si se autoriza.
5. **Fuentes y agentes en Laboratorio A y B (autorización de datos):** crear una fuente WAZUH PULL inactiva en cada organización; solicitar y aprobar 001 en A y 002 en B; activar y sondear. Comprobar que cada organización solo ve sus señales.
6. **E2E real en ambos sentidos (criterio de Go/No-Go):** pasos del §16 del prompt del hito (el prompt no está en el repositorio: POR VERIFICAR). Secuencia A: evento de Defender → Indexer → sondeo de A → señal solo en A → consulta permitida en A y denegada en B → repetición sin duplicados → auditoría → evaluación de un incidente → Nexo con alcance de A. Secuencia inversa con BRIAN y la organización B.
7. **IA (`docs/ia/AUDITORIA_IA_2026-11-13.md` §6):** evaluación humana de las baterías de Nexo (11 + 7 casos) con la rúbrica; anotación de las 200 filas de VCDB por dos anotadores con kappa ≥ 0,6; juicios de relevancia de 30 consultas de similares y P@5; batería de 30 casos de inyección con Qwen real (correo, alerta, evidencia); cerrar B5, B6 y B9 de Nexo.
8. **Go/No-Go (`docs/despliegue/MATRIZ_GO_NOGO_PRODUCCION.md`):** restauración de respaldo probada en base nueva con 41 tablas; monitoreo con una alerta probada; SMTP real; E2E de la acción 6; evaluación humana mínima de Nexo. Mientras falte cualquiera, el veredicto sigue en NO-GO.
9. **Secretos (DPAPI):** extender `iniciar.ps1` a `INCIDESEC_WAZUH_CRED_*`, como ya cubre las contraseñas de BD y MFA. Criterio: ningún secreto en archivos ni historial.

### 0.WZ Wazuh real (2026-11-13; código `358a13c` y pruebas `0daa50c`; acciones del estudiante en orden; `docs/estado/ESTADO_ACTUAL.md` §0.WZ)
Ninguna acción de esta lista se ha ejecutado. B1 a B5 requieren autorización expresa (B5 escribe en `Incidesec_test`). Procedimiento: `docs/despliegue/PROCEDIMIENTO_WAZUH_REAL_AZURE.md`.
1. **B1, identidad TLS (servidor):** emitir el certificado `wazuh.incidesec.internal` con la CA existente de Wazuh, solo para la capa HTTP del Indexer y de la API del Manager. Respaldar `opensearch.yml` y `api.yaml` antes. Decidir si se autoriza (D-WZ-05).
2. **B2, red privada (servidor y cortafuegos):** `network.host` del Indexer, reglas `ufw` solo en `tailscale0` para 9200 y 55000. Comprobar antes la regla SSH. Revisar el NSG (procedimiento A.4).
3. **B3, usuarios de solo lectura:** `incidesec_lector` (alertas de `wazuh-alerts-4.x-*`) en el Indexer y `incidesec_api_ro` (`agent:read` de 001 y 002) en el Manager. Las contraseñas se introducen en avisos ocultos, nunca en archivos ni en el historial.
4. **B4, confianza y credenciales en BRIANPC:** truststore PKCS12 con solo la CA pública (fuera de OneDrive); variables `INCIDESEC_WAZUH_TRUSTSTORE`, `INCIDESEC_WAZUH_TRUSTSTORE_PASSWORD`, `INCIDESEC_SALIENTES_CONFIABLES` (`=ip` fijada), `INCIDESEC_WAZUH_PULL_HABILITADO` y `INCIDESEC_WAZUH_CRED_IDX` / `_MGR` (JSON ligado a la organización y al destino). Luego `.\scripts\iniciar.cmd lab`.
5. **B5, datos en `Incidesec_test` (autorización expresa):** como ADMIN de Laboratorio A, crear la fuente WAZUH PULL `wazuh-azure-lab` (inactiva), solicitar y aprobar los agentes 001 y 002, activarla y pulsar «Consultar ahora». Repetir para comprobar que no duplica. Revisar las señales como PENDIENTES. Comprobar el aislamiento con Laboratorio B.
6. **R4 a R11 del informe** (`docs/pruebas/2026-11-13/INFORME_HITO_WAZUH_REAL.md` §4): contrato del Indexer (`sort` de `[long, string]`, procedimiento A.3); consulta de solo lectura del Manager (`GET /agents`); verificación de los agentes 001 y 002 (`agent_control`, `agent_groups`); alertas nuevas de Defender tras limpiar `ossec.conf` (A.2); sondeo controlado; segundo sondeo sin duplicar; revisión de señales; rechazo entre organizaciones.
7. **Decisión A1 (ALTO, condicionado):** [RESUELTO en IncideSec, §0.MO; la DLS en Wazuh sigue pendiente, acción 3 de §0.MO] aislamiento de agentes si dos organizaciones comparten un Wazuh (DLS por `agent.id` o unicidad por instancia).
8. **Decisión B15/M7:** qué permiso exige sondear (hoy `FUENTES_GESTIONAR`; ¿`SENALES_*` o un permiso nuevo?).
9. **[RESUELTO en §0.MO: causa en la prueba, no en la aplicación]** Revisar `AuthIT` intermitente: `sesionExpiradaEnBdEsRechazadaAunqueElTokenSigaVigente` devolvió 200 con la sesión vencida. Un 200 así no debería ocurrir; revisar en un hito de seguridad antes de la entrega. Los otros dos fallos intermitentes (`auditoriaRegistraLoginLogoutYFalloSinSecretos`, `SenalesIT.transicionesDeEstadoConMotivoYHistorialAuditado`) quedan en la misma revisión.
10. **Cierre:** `pruebas-incidesec` con la integración completa limpia (hoy 3 fallos), `probar-arranque.ps1`, Markdown verificados y commit local del hito por el estudiante o por Claude principal tras aprobación.

### 0.W Nexo: identidad, scroll, botón flotante, títulos, contexto de pantalla, revocación, V6 ensayada y nube gratuita (2026-11-12 noche / 2026-11-13; código en `cadafb2`; prevalece sobre §0.V en estos temas)

**Cerrado con ejecución real comunicada** (cifras en `docs/pruebas/2026-11-12/REGRESION_HITO_NEXO.md`; estado en `ESTADO_ACTUAL.md` §0.0000000000):
- Regresión final: unitarias 336/336; integración 383/383 (`ChatIT` 32/32, `ChatEnVivoRealIT` 1/1 con Qwen real); arranque VERIFICADO; pytest 105/105; Vitest 310/310; Playwright 23 passed, 0 failed, 8 skipped (las 8 no cuentan como aprobadas).
- Auditoría: 0 críticos; ALTO-1 y MEDIO-1 corregidos con prueba; MEDIO-2 abierto.
- V6: ensayada solo en base temporal (41 → 46 → ROLLBACK → 41 → 46; `PlataformaBdTemporalIT` 5/5). Respaldo verificado de `Incidesec_test`. NO aplicada.
- Nube: NO-GO (`docs/despliegue/NUBE_GRATUITA_GO_NOGO.md`). Nada contratado ni publicado.

**Pendiente, en orden sugerido:**
1. **Commit local del hito:** HECHO: `cadafb2` (código y pruebas) y el commit de esta documentación (ver `git log`); sin push.
2. **Aprobación explícita de V6 en `Incidesec_test`:** el respaldo ya existe (`%LOCALAPPDATA%\IncideSec\respaldos\Incidesec_test_20261112_234341_antes_V6.dump`). Después: E2E de plataforma (`plataforma.spec.ts`, 5 casos, NO EJECUTADO), M4 (retirar la cuenta de arranque) y M7 (prueba HTTP con plataforma habilitada y 429 real), según `PROPUESTA_SUPERADMIN_PLATAFORMA.md` §8.
3. **Logotipo oficial de IncideSec:** diseño y actualización PENDIENTES; el logotipo actual no se cambió. Icono de Nexo (`NexoIcono.tsx`) propuesto, a aprobar.
4. **Evaluación humana de Nexo:** responsable de la ficha institucional (`backend/src/main/resources/ia/ficha-institucional.json`, texto base) y revisores de `BATERIA_NEXO.md` (N1 a N4) y de `BATERIA_ASISTENTE_EMPRESARIAL.md` (E1 a E7). Nueva corrida de la batería tras los cambios de redacción.
5. **Auditoría abierta de Nexo:** MEDIO-2 (coste de revalidar cada 250 ms, no medido), B1 (falso positivo de la heurística ENTIDAD), B5 (título visible tras perder `INCIDENTES_LEER`), B6 (consulta síncrona sin control de una en curso), B8 (ventana de ms antes de guardar) y B9 (cliente que no lee el flujo, cupo hasta 120 s). Son IDs de esta auditoría; los B1 a B13 de §0.V son otros.
6. **Pruebas de navegador pendientes:** botón flotante y creación diferida de conversación sin prueba dedicada; capturas nuevas tras el ajuste móvil (`docs/pruebas/2026-11-12/capturas/`, pendientes de regenerar).
7. **Despliegue gratuito:** recomendación D-DEP-05 (PC de escritorio con túnel saliente, Qwen por loopback) **sin adoptar**. Publicación NO-GO hasta autorización del estudiante y prueba por HTTPS real. Caddy sin ensayar (B12 de §0.V).
8. **Wazuh real (siguiente hito):** instalar Wazuh de laboratorio, registrar fuente y credencial, validar el PULL (D-C4-07 a D-C4-09) contra la API real. Contrato real **POR VERIFICAR**.
9. **Postman:** reimportar la colección del repositorio (`backend/postman/IncideSec.postman_collection.json`, 286 peticiones); una colección ya importada no tiene «Preguntar con contexto de pantalla» ni «Preguntar en vivo» hasta reimportarla.

### 0.V Asistente empresarial, respuesta en vivo, explicación del clasificador y preparación para la nube (2026-11-12 noche tardía; prevalece sobre §0.U en chat, respuesta en vivo, clasificación y nube)

**Cerrado con ejecución real comunicada** (commit `93a919c`; cifras en `docs/pruebas/2026-11-12/REGRESION_HITO_ASISTENTE_EMPRESARIAL.md`; estado en `ESTADO_ACTUAL.md` §0.000000000):
- Regresión final: unitarias 331/331; integración 377/377 (`ChatIT` 26/26, `ChatEnVivoRealIT` 1/1 con Qwen real); arranque VERIFICADO; pytest 105/105; Vitest 310/310; Playwright 22 passed, 0 failed, 8 skipped.
- Auditoría: 0 críticos; ALTO-1, ALTO-2 y los MEDIO corregidos con prueba, salvo MEDIO-2 (sin prueba dedicada).
- Nube: NO-GO hoy (`docs/despliegue/NUBE_INCIDESEC_LLM_GO_NOGO.md`). Nada contratado ni publicado.

**Pendiente, en orden sugerido:**
1. **Commit local del hito:** lo decide el agente principal tras verificar el árbol (`git status`, `git diff --check`); sin push. Este bloque no registra el hash.
2. **Ficha del producto y nombre visible:** el responsable revisa el texto base de SOBRE INCIDESEC (D-IA-34). No hay misión institucional aprobada.
3. **Evaluación humana de la batería E1 a E7** (`docs/pruebas/2026-11-12/BATERIA_ASISTENTE_EMPRESARIAL.md`). Decidir los revisores. Hace falta una nueva corrida de la batería tras la redacción de E6 («margen de confianza», corregida después de la corrida registrada).
4. **Auditoría abierta:** B1 (ventana de 2 s entre revocación y corte), B8 (heurística ENTIDAD), B9 (ReDoS no medido), B10 (409 frente a 404 con `IA_DECIDIR`), B11 (prefijo antes del cupo), B12 (Caddy no ensayado), B13 (nombre de la organización en el prompt); prueba faltante de MEDIO-2 y de un cliente que no lee el flujo.
5. **Decisión sobre `ChatOllamaRealIT`:** la pregunta se reformuló para no activar `OTRA_ORGANIZACION`. Confirmar que el responsable acepta ese cambio de la prueba.
6. **Registro de rendimiento:** las cifras de la respuesta en vivo (primer fragmento y total) son comunicadas y su registro no está versionado: POR VERIFICAR. Versionar el registro de `ChatEnVivoRealIT` o citar solo `RENDIMIENTO_QWEN.md`.
7. **Nube:** decidir si se ensaya Caddy con Docker (B12). Cualquier publicación exige autorización y cumplir la puerta de `NUBE_INCIDESEC_LLM_GO_NOGO.md`.
8. **Clasificador multiclase:** sin cambios de estado; ver `docs/ia/RUTA_CLASIFICADOR_MULTICLASE.md` (taxonomía v2 sin aprobar; 0 etiquetas humanas).
9. **Playwright:** las 8 omitidas (3 MFA TOTP, 5 plataforma) siguen sin validar.

### 0.U Hito IA de calidad y SMTP real automático (2026-11-12 noche; prevalece sobre §0.T en SMTP, chat, MeAJOR y multiclase)

**Cerrado con ejecución real comunicada** (commits `5bfe9aa` y `8405ad0`; cifras en `docs/pruebas/2026-11-12/INFORME_HITO_IA_CALIDAD.md`):
- SMTP real automático en laboratorio con verificación previa, login fail-closed con factor activo (`MfaDisponibilidadIT` 5/5) y captura local solo declarada. Arranque VERIFICADO.
- Chat: identidad y funciones desde la sesión, controles del servidor y Qwen medido. Playwright real: 22 passed, 8 skipped, 0 failed.
- Datasets: MeAJOR con test fuera de distribución (F1 macro 0,8997 con apertura única); SpaPhish con validación cruzada solo en train.

**Pendiente, en orden sugerido:**
1. **Entrega SMTP real (estudiante):** crear la contraseña de aplicación nueva; actualizar la cuenta emisora en `backend\config\local.psd1`; `iniciar.cmd lab -ConfigurarSmtp`; confirmar «SMTP VERIFICADO» y la recepción en un buzón externo (`docs/arquitectura/GUIA_SMTP_Y_OTP_CORREO.md` §3.1). La contraseña anterior se considera comprometida y no estaba guardada en el equipo: revocarla si no se ha hecho. Hasta entonces la entrega externa es NO VALIDADA.
2. **Evaluación humana de la batería del chat:** el código tiene 13 casos (incluye C1 a C3); la transcripción documentada en `docs/pruebas/2026-11-12/BATERIA_CALIDAD_CHAT_QWEN.md` cubre 10 y debe actualizarse. Decidir los revisores.
3. **MeAJOR, Parquet:** inspeccionar `meajor_cleaned_preprocessed.parquet.gzip` (requiere `pyarrow`) o consultar a los autores, para saber si Nazario y Nigerian Fraud están en la descarga oficial. Hasta entonces la causa de su ausencia NO está demostrada.
4. **MeAJOR, evaluación por idioma** (≈95 % de inglés; no hecha).
5. **Auditoría del chat:** M7 (advertencia de ventana solo en log), B9 (foco del diálogo flotante y `aria-live` del hilo) y M3 y M4 del chat (instrucción repetida; límite por usuario y no por organización). Los códigos M3 y M4 de la auditoría SMTP están cerrados; no confundirlos.
6. **Clasificador multiclase (`docs/ia/RUTA_CLASIFICADOR_MULTICLASE.md`):** 0 etiquetas humanas; taxonomía v2 sin aprobar. Discrepancia a resolver antes del paso 4: la ruta indica piloto 152 y lote L1 300, y el manifiesto (`ia/datos/anotacion/manifiesto_anotacion.json`) declara 20 + 152 + 28 = 200 casos sin lote L1 en el repositorio (POR VERIFICAR).
7. **Después:** Wazuh real (contrato de la API y decisión B15) y Postfix/Rspamd (§0.T, punto 5).

### 0.T Correo OTP (avisos y diagnóstico), chatbot con Qwen real y demostración a tutores (2026-11-12 tarde; prevalece sobre §0.S en estos temas)

**Cerrado con ejecución real** (cifras en `docs/pruebas/2026-11-12/INFORME_HITO_CORREO_CHATBOT.md`; commits `12a7806`, `b71a634` y `bba00f7`):
- Correo: `correoLocal` y avisos; aceptado no es entregado; clasificación de fallos; `SmtpMfaMailerTest` 4/4, `GuardiaSmtpRelajadoTest` 3/3, `MfaFuncionalIT` 20/20.
- Chatbot: protocolo nativo de Ollama (`ChatIT` 18/18, `ChatUnitariasTest` 6/6, `ChatCalidadRealIT` 1/1 con Qwen real); Playwright 21 passed, 8 skipped, 0 failed.
- Demostración: NO-GO para URL HTTPS hoy (`docs/despliegue/DEMO_TUTORES_GO_NOGO.md`).

**Pendiente, en orden sugerido:**
1. **Prueba SMTP real (estudiante):** `.\scripts\iniciar.cmd lab -SmtpReal`, contraseña de aplicación por solicitud oculta, línea «SMTP VERIFICADO» y recepción en un buzón externo (`docs/arquitectura/GUIA_SMTP_Y_OTP_CORREO.md` §3.1). Sin ella, la entrega no está validada.
2. **Evaluación humana de la batería del chatbot:** 10 casos en `docs/pruebas/2026-11-12/BATERIA_CALIDAD_CHAT_QWEN.md` (cada caso «Evaluación humana: PENDIENTE»). Decidir los revisores.
3. **Auditoría pendiente:** B3 (prueba de `VerificacionSmtp`), B6, M3 (instrucción repetida por el modelo) y M4 (límite de consultas por organización).
4. **Demostración en vivo** según `DEMO_TUTORES_GO_NOGO.md` §3 (pantalla compartida). Entrega formal: sábado 14 de noviembre de 2026.
5. **Después:** Wazuh real (contrato de la API y decisión B15) y Postfix/Rspamd.

### 0.S Chat, alta de organizaciones (V6 no aplicada), Wazuh PULL (apagado), guías MFA/SMTP y preparación de producción (2026-11-12; prevalece sobre §0.R en estos temas, salvo §0.T)

**Cerrado con ejecución real** (cifras en `docs/pruebas/2026-11-12/INFORME_HITO_PLATAFORMA_WAZUH.md`; commits `ccc44ef`, `64c343a`, `0d75a7e` y `1430836`):
- Chat: error «destroy is not a function» corregido con regresión en `chat.test.tsx`; `frontend/e2e/asistente.spec.ts` 5/5 en Chromium contra `iniciar.cmd lab`.
- Regresión comunicada: unitarias 311/311; integración 360/360; `probar-arranque.ps1` ARRANQUE VERIFICADO; Vitest 303/303; Playwright 20 passed, 8 skipped, 0 failed.
- Plataforma (V6 solo en base temporal): `PlataformaBdTemporalIT` 5/5, `PlataformaUnitariasTest` 3/3, `AuthIT` 24/24, `plataforma.test.tsx` 5/5.
- Wazuh PULL (simulador propio, no Wazuh real): `ClienteHttpsFijadoTest` 5/5, `WazuhPullIT` 4/4, `FuentesIT` 7/7, `FuenteValidadorTest` 10/10.

**Pendiente, en orden sugerido** (cada punto requiere autorización o un dato del estudiante):
1. **Commit de cierre (lo hace Claude principal, sin push):** documentación de este hito y `docs/despliegue/PREPARACION_PRODUCCION.md` (sin commitear). Reimportar la colección de 284 peticiones en Postman (reemplazar la anterior).
2. **V6 SUPERADMIN (P4 de `docs/despliegue/PREPARACION_PRODUCCION.md`):** decidir su aplicación en `Incidesec_test` con respaldo verificable; ensayo de rollback en base temporal. Después, ejecutar `frontend/e2e/plataforma.spec.ts` (5) y la prueba M7 (HTTP con plataforma habilitada y 429 real). Hasta entonces, el alta de organizaciones no se ha probado en navegador.
3. **Auditoría de plataforma pendiente:** M4 (caducidad de la cuenta bootstrap) y M6 (dominio sin verificación DNS; riesgo aceptado visible en la interfaz). Detalle: `docs/arquitectura/PROPUESTA_SUPERADMIN_PLATAFORMA.md` §8.
4. **TOTP fuera del laboratorio (P5):** decisión sobre `GuardiaTotpLaboratorio` y su prueba; no se cambia sin decisión.
5. **Teléfono físico y cuentas E2E:** ejecutar `docs/pruebas/GUIA_PRUEBA_QR_TOTP_CON_TELEFONO.md` pasos 7 a 9 y completar las 3 pruebas con cuenta de `mfa-totp.spec.ts` (variables `INCIDESEC_E2E_DOMINIO`, `INCIDESEC_E2E_CORREO`, `INCIDESEC_E2E_PASSWORD`; valores fuera del repositorio).
6. **SMTP externo:** credenciales del estudiante para el procedimiento E2E de `docs/arquitectura/GUIA_SMTP_Y_OTP_CORREO.md`. Hasta entonces, la entrega a buzón externo no está validada.
7. **Wazuh PULL:** (a) contrato real de la API de Wazuh (Indexer `_search` con `sort` por `timestamp` y `id`, Manager `agents` con `lastKeepAlive`) con un Wazuh instalado o de laboratorio; (b) decidir B15 (el sondeo exige `FUENTES_GESTIONAR`, no `SENALES_*`); (c) decidir A2 (alertas de un agente aprobado después de avanzar el cursor se pierden) y los límites de la ventana; (d) interfaz de sondeo (hoy solo API); (e) decidir si se activa la bandera en laboratorio. Limitaciones completas: `docs/arquitectura/GUIA_COMPLETA_MODULO_INTEGRACIONES.md` §23.
8. **Staging:** decidir la opción de LLM (recomendación A, no confirmada: `docs/despliegue/PREPARACION_PRODUCCION.md` §2) y resolver los bloqueantes P1 a P12 de su §3.

### 0.R Estabilización MFA, permisos de laboratorio, LLM real, asistente flotante y agentes (2026-11-12; prevalece sobre §0.Q en Q1, Q2 y en MFA de laboratorio)

**Cerrado con ejecución real** (cifras en `docs/pruebas/2026-11-12/INFORME_HITO_MFA_PERMISOS_LLM.md`; commits `fe473c5` y `5ce0908`):
- TOTP de laboratorio sin `-Totp` en `iniciar.cmd lab` (arranque real verificado; `-SinTotp` lo apaga).
- Permisos ADMIN de `lab-brian-a` y `lab-brian-b` de 20 a 31/31 (respaldo verificado, ensayo con ROLLBACK, COMMIT, 0 permisos cruzados).
- Primera inferencia real con Ollama 0.40.16 y `qwen2.5:7b-instruct` (Q1 y Q2 de §0.Q cerrados; `ChatOllamaRealIT` 2/2; conversación real 1,4 s). **La calidad NO está evaluada** (Q3 sigue abierto).
- Asistente flotante (Vitest +4) y pantalla de agentes Wazuh (Vitest +4; sin conexión a Wazuh).
- E2E MFA TOTP en Chromium 4/4 (`frontend/e2e/mfa-totp.spec.ts`, corrida previa) y `MailpitRealIT` 4/4 con Mailpit local.

**Pendientes** (no ejecutados; no se declaran hechos):

| Orden | Categoría | Actividad | Prioridad | Estado |
|---|---|---|---|---|
| R1 | MFA (teléfono) | Prueba con teléfono físico según `docs/pruebas/GUIA_PRUEBA_QR_TOTP_CON_TELEFONO.md` | Alta | pendiente (**NO EJECUTADO**) |
| R2 | MFA (correo) | OTP por correo de punta a punta en la interfaz con `iniciar.cmd lab -Correo` (Mailpit local) | Media | pendiente (**NO EJECUTADO**) |
| R3 | MFA (SMTP) | SMTP externo: no hay credenciales del estudiante; no se configura ni se prueba | Media | pendiente (**BLOQUEADO** por credenciales) |
| R4 | MFA (política) | `lab-brian-b.example` no tiene fila de política; su ADMIN activa TOTP en `/seguridad` si lo quiere (no se hace por SQL en este hito) | Baja | pendiente (decisión del administrador de laboratorio) |
| R5 | IA (calidad) | Evaluación de fidelidad con dos revisores sobre lista cerrada (Q3) y batería de 30 casos de inyección | Alta | pendiente (**NO EJECUTADO**; sin métricas) |
| R6 | IA (E2E del panel) | Recorrido del asistente flotante en navegador; hoy solo Vitest | Media | pendiente (**NO EJECUTADO**) |
| R7 | Wazuh | Conector PULL de Wazuh (C4) y su instalación con el estudiante; cierre de SSRF antes de cualquier conexión (Q11) | Media | pendiente (**NO INICIADO**) |
| R8 | Plataforma | SUPERADMIN V6: decisión del estudiante antes de cualquier SQL (Q7) | Media (decisión) | pendiente (**NO aprobada**) |
| R9 | Staging | MFA en staging: requiere aprobar el cambio de guarda (`docs/despliegue/MFA_STAGING.md`; solo diseño) | Media (decisión) | pendiente (**DISEÑADO**) |
| R10 | Seguridad (riesgo residual) | `cuentas.json` de `SemillaE2E` guarda contraseñas de cuentas de prueba en claro en `%LOCALAPPDATA%` (fuera del repositorio) | Baja | riesgo **aceptado** y documentado |

- **Regla operativa:** detener `iniciar.cmd lab` antes de `mvn verify -Pintegracion` (evita `53300` en `SesionHttpRealIT`).

### 0.Q Cierre del hito SQL-41, diccionario, asistente LLM+RAG, SUPERADMIN y ruta multiclase (2026-11-11; prevalece sobre §0.P en estos temas)

**Cerrado con ejecución real** (cifras en `docs/pruebas/2026-11-12/INFORME_SQL41_ENSAYO_RESTAURACION.md` e `INFORME_HITO_CHAT_LLM_RAG.md`): SQL de 41 tablas **definitivo para instalación nueva** (ensayo en `incidesec_restore_tmp`, eliminada; 41/484/102/127/24; 20/20 triggers; commit `022887d`; el archivo no se modificó); diccionario definitivo de las entidades 40 y 41 (commit `3887d59`); asistente conversacional LLM+RAG implementado y **probado con doble** (commit `e871c21`; unitarias 300/300, integración 352/352, Vitest 288/288, arranque VERIFICADO). Postman: 266 peticiones y 24 carpetas (`8l` con 10).

**Pendientes** (no ejecutados; no se declaran hechos):

| Orden | Categoría | Actividad | Prioridad | Estado |
|---|---|---|---|---|
| Q1 | IA (modelo real) | Instalar Ollama y `qwen2.5:7b-instruct` en el equipo del estudiante, con su autorización, sin `OLLAMA_HOST=0.0.0.0` (`docs/ia/CHAT_LLM_RAG.md` §5 y §6) | Alta | pendiente (**NO INSTALADO**; sin autorización registrada) |
| Q2 | IA (primera respuesta) | Primera respuesta real del asistente, con la evidencia del paso 7 de `CHAT_LLM_RAG.md` §6 (`resultados_ia` `RESPUESTA_CHAT` con `modelos_ia`). Requiere Q1 y la concesión de `IA_USAR` e `INCIDENTES_LEER` al usuario de prueba | Alta | pendiente (**NO EJECUTADO**) |
| Q3 | IA (evaluación) | Evaluación de fidelidad sobre lista cerrada de preguntas (dos revisores), 30 casos de inyección y latencia (`DISENO_LLM_RAG.md` §5). Sin esto no se afirma calidad | Alta | pendiente (**NO EJECUTADO**; sin métricas) |
| Q4 | IA (E2E) | Recorrido del chat en navegador (`/asistente`) con Playwright; hoy solo hay pruebas de componente con API simulada (`chat.test.tsx`) | Media | pendiente (**NO EJECUTADO**) |
| Q5 | Postman | Reimportar la colección (266 peticiones, reemplazando la anterior) y ejecutar `8l` con LLM apagado (espera 503 `LLM_DESHABILITADO`); Newman completo solo con autorización | Media | pendiente (**NO EJECUTADO**) |
| Q6 | IA (retención) | Purga o retención física de `conversaciones_ia` y `mensajes_ia`, y de `resultados_ia.salida` (protegida por trigger). Hoy la retención de 90 días solo oculta. Exige política de retención autorizada y cambio de esquema o de trigger | Media (decisión) | pendiente (**NO APLICADA**) |
| Q7 | Plataforma (SUPERADMIN) | Revisión y decisión del estudiante sobre `docs/arquitectura/PROPUESTA_SUPERADMIN_PLATAFORMA.md` y `backend/sql/propuestas/V6__plataforma_superadmin_PROPUESTA.sql`. Antes de cualquier SQL: comprobar la sintaxis en una base temporal y respaldo. Esquema futuro 41 → 45 tablas | Media (decisión) | pendiente (**DISEÑADO, NO aprobada**; D-PLAT-01) |
| Q8 | IA (taxonomía y evaluador B) | Aprobar la taxonomía v2 y designar al evaluador B independiente; luego anotar y calcular kappa. Es el paso 1 y 2 de `docs/ia/RUTA_CLASIFICADOR_MULTICLASE.md`; sin esto no hay clasificador multiclase | Alta (decisión humana) | pendiente (ver V13, V22 y V23) |
| Q9 | Base de datos (V3) | Decidir si V3 se aplica en `Incidesec_test`. Exige respaldo verificable justo antes; 819 filas tienen `longitud_minima` menor que 15. La instalación nueva ya usa 15/30 (D-DB-44) | Alta (decisión) | pendiente (**V3 NO aplicada**; ver V4) |
| Q10 | Académico | Incorporar las entidades 40 y 41 al `Documento Taller II.docx` siguiendo `docs/academico/diccionario_entidades_40_41/LEEME.md` (sección «Cómo incorporarlo»); se relaciona con P11 (actualizar a 41 tablas) | Media | pendiente (**NO INCORPORADO** por el agente) |
| Q11 | Wazuh | Siguiente sesión: cliente PULL de Wazuh (C4) con el cierre de SSRF antes de cualquier conexión (ver P8) | Media | pendiente (**NO INICIADO**) |
| Q12 | Ruta multiclase | Pasos 3 a 10 de `docs/ia/RUTA_CLASIFICADOR_MULTICLASE.md` (calibración, anotación principal, acuerdo, desacuerdos, consolidación, entrenamiento, test sellado y publicación). Ninguno empieza sin el paso 1 y el paso 2 | Media | pendiente |

### 0.P Hito P (2026-11-11): cerrado y pendientes (prevalece sobre V5, V7, V14 y las filas de carga, E2E y usabilidad)

**Cerrado con ejecución real** (cifras en `docs/pruebas/2026-11-11/INFORME_HITO_P_STAGING_E2E.md`): unitarias backend 295/295; Vitest 283/283; `tsc`, `lint` y `build` sin errores; `EmpaquetadoIT` 3/3; `probar-arranque.ps1` ARRANQUE VERIFICADO; E2E Playwright 14/14 (`real.spec` 10 y humo 4) contra el backend `lab`; Newman en subconjunto 17/17 tras corregir las carpetas 1 y 9 (primera corrida: 20 fallos analizados, 0 defectos de backend); carga acotada de laboratorio 3 200 GET, 0 errores. Perfil `staging` y `BootstrapRunner` con `incidesec_staging` (D-DEP-01), `deploy/` diseñado (D-DEP-02) y script de preferencias externo por CSP (D-DEP-03).

**Pendientes** (no ejecutados; no se declaran hechos):

| Orden | Categoría | Actividad | Prioridad | Estado |
|---|---|---|---|---|
| P1 | Git | Commit del Hito P con archivos explícitos, tras la verificación de Claude principal. Sin `postman/`, `.postman/`, `INCIDESEC_SEGURIDAD_MIGRACION_Y_DICCIONARIO/` ni `docs/academico/REFERENCIA_ACADEMICA_INCIDESEC.md`. Sin push | Alta | pendiente (hash en `git log`) |
| P2 | Postman | Reimportar la colección (256 peticiones, reemplazando la anterior). Newman completo solo cuando se autorice: faltan carpetas 2, 3, 7, MFA, riesgos, integraciones e IA. Comando Newman: `docs/pruebas/2026-11-11/INFORME_HITO_P_STAGING_E2E.md` §2 | Media | parcial: subconjunto 17/17 (2026-11-11); **completo NO EJECUTADO** |
| P3 | Cuenta sin permisos | Crear una cuenta sin permisos (con autorización) para el caso 403 de la petición 8c de Newman; `lectorA` tiene `INCIDENTES_LEER` por diseño | Media | pendiente (no creada) |
| P4 | Staging (Docker) | Validar en la laptop Docker Compose, Caddy y TLS (HSTS, CSP, `X-Forwarded-*`, cookie `__Host-`), sin publicar | Alta | pendiente (**NO EJECUTADO**) |
| P5 | Staging (publicación) | Publicar para el tribunal con VPS, dominio y túnel o Access, creados por el estudiante, con la lista explícita de correos de evaluadores. No publicar desde el repositorio | Alta (acción del estudiante) | pendiente (**staging NO publicado**) |
| P6 | Usabilidad | Aplicar el guion y el cuestionario SUS (`docs/despliegue/GUIA_EVALUADORES.md`) con personas de PYMES. Registrar las respuestas reales; no inventarlas | Alta (Etapa 3) | pendiente (**sin respuestas**) |
| P7 | MFA E2E | Ejecutar `e2e/mfa-totp.spec.ts` contra `Incidesec_test` con una cuenta sin MFA previo | Media | pendiente (**NO EJECUTADO**; también V7) |
| P8 | Wazuh | Cliente PULL de Wazuh (C4) con cierre de SSRF antes de cualquier conexión. Hoy solo hay normalizador y destinos, con datos sintéticos | Media | pendiente (**NO VALIDADO**) |
| P9 | Correo | Gateway Postfix y Rspamd reales en laboratorio. Hoy solo servicio con datos sintéticos | Media | pendiente (**NO VALIDADO**) |
| P10 | Regla permanente | Decidir si `CLAUDE.md` registra `incidesec_staging` como segunda base permitida del bootstrap (hoy el texto dice solo `Incidesec_test`) | Media | **cerrado** (2026-11-11: `CLAUDE.md` registra `incidesec_staging` solo para el bootstrap; D-DEP-01) |
| P11 | Académico | Actualizar el documento académico al esquema de 41 tablas (registrado desde la auditoría; `CLAUDE.md` y D2 aún citan 34) | Media | pendiente (B8) |
| P12 | IA | Pendientes de IA sin cambios: V9, V13, V17 a V30 | — | ver §0 |

| Orden | Categoría | Actividad | Prioridad | Estado |
|---|---|---|---|---|
| V1 | MFA (prioritario) | Prueba manual en navegador con `docs/pruebas/GUIA_PRUEBA_MFA_LABORATORIO.md` (incluye habilitar TOTP en `/seguridad` como ADMIN de A, sin `mfaObligatorio`); anotar en `docs/pruebas/plantillas/EVIDENCIA_MFA_3_6.md` sin secretos | Alta | pendiente (**NO EJECUTADA**; nunca probada por una persona en navegador) |
| V2 | Cierre de versión (backend) | Detener el servidor `lab` del puerto 8080; `mvn -B -ntp verify -Pintegracion` completo (incluye `EmpaquetadoIT`) y `.\scripts\probar-arranque.ps1` desde `backend/` | Alta | **hecho (2026-11-10, estabilización):** `mvn -B -ntp verify -Pintegracion` 306 pruebas, 0 fallos, incluye `EmpaquetadoIT` 3/3; `probar-arranque.ps1` ARRANQUE VERIFICADO (informe `docs/pruebas/2026-11-10/INFORME_PRUEBAS_ESTABILIZACION_MFA_AUDITORIA.md`) |
| V3 | Git | Commit de la ronda (MFA, agentes backend, IA, E2E y documentación) solo tras verificar Markdown y regresión; sin `postman/` ni `.postman/`; sin push | Alta | **parcial:** los commits de código y pruebas del bloque están hechos (`3acaee5` a `5b24833`); falta el commit de la documentación (hash pendiente) |
| V4 | Base de datos | Estrategia C aplicada en `Incidesec_test` (V4 y V5, 41 tablas, 2026-11-10; D-DB-41). **V3 pendiente de decisión** (819 filas `<15`; aplicar exige respaldo justo antes) | Alta (decisión V3) | **hecho** (V4 y V5); **V3 NO aplicada** |
| V5 | Postman | Reimportar la colección (256 peticiones, HITO P) reemplazando la anterior; validar el JSON con `JSON.parse`; ejecutar `8h`, `8i`, `8j` y la carpeta de agentes (tras conceder permisos); resumen sin tokens | Media | parcial: Newman en subconjunto 17/17 el 2026-11-11 (§0.P, P2); resto **NO EJECUTADO** |
| V6 | Agentes Wazuh (interfaz y pruebas reales) | Pantalla de agentes (no existe). Pruebas con la tabla real: `AgentesIT` 6/6 (HITO D). Conexión a Wazuh: no planificada en este orden | Media | pendiente (no iniciado) |
| V7 | E2E (Playwright) | Ejecutar el flujo MFA real (`pnpm exec playwright test e2e/mfa-totp.spec.ts`) con cuenta de `Incidesec_test` sin MFA previo; ajustar selectores si hace falta; decidir si se versiona la configuración en el commit de la ronda | Media | **E2E real PROBADO 14/14** (2026-11-11, Chromium contra `lab`: `real.spec` 10 y humo 4); **MFA real NO EJECUTADO** (§0.P, P7) |
| V8 | Permisos en bases | Ejecutar, con autorización y respaldo, `backend/sql/propuestas/conceder_permisos_integraciones_lab.sql` (9 permisos FUENTES, SENALES y AGENTES a los ADMIN de A y B; sustituye a `conceder_permisos_fuentes.sql`; probado en restauración temporal; **no ejecutado** en `Incidesec_test`) | Media | pendiente |
| V9 | IA | Etiquetado humano del piloto VCDB: evaluador A y evaluador B independiente (E-07), acuerdo kappa (`anotacion.py acuerdo`) y resolución de desacuerdos; no entrenar antes | Media | pendiente (sin etiquetas; fichas A/B vacías; lote L1 preparado en IA-DATA, V23) |
| V10 | Frontend (señales y fuentes) | Pruebas de desasociar y de edición de fuente; `FUENTE_INCOMPLETA` con lista de motivos; revisión en navegador | Baja | pendiente |
| V11 | QR y SMTP (estudiante) | Escanear el QR TOTP con teléfono real (`docs/pruebas/GUIA_PRUEBA_QR_TOTP_CON_TELEFONO.md`); probar SMTP real en un buzón privado (`docs/arquitectura/GUIA_SMTP_Y_OTP_CORREO.md` §3). No activar `correo-disponible` antes | Alta | pendiente (**NO EJECUTADO** por el agente) |
| V12 | Auditoría (decisión) | Decidir si se autoriza la instantánea inmutable de nombre y correo del actor (D-AUD-02; propuesta, requiere privacidad, retención y migración) | Media | pendiente (decisión del estudiante; **NO APLICADA**) |
| V13 | IA (decisión) | Aprobar `docs/ia/TAXONOMIA_RECOMENDADA_V2.md` antes de etiquetar (V9 depende de esto), junto con las decisiones E-01 a E-13 de `docs/ia/AUDITORIA_CIENTIFICA_IA.md` §16 | Media | pendiente (**DISEÑADA, no aprobada**) |
| V14 | Evidencias de Taller II | Pruebas de rendimiento, de carga y de usabilidad con usuarios | Alta (entrega 2026-11-12) | carga acotada de laboratorio **hecha** (2026-11-11: 3 200 GET, 0 errores; no es VPS); **usabilidad con personas pendiente** (P6, sin respuestas) |
| V15 | Colector de señales (D6, HITO D) | Pendientes del auditor: prueba HTTP real de Tomcat (framing, rutas con barra final o mayúsculas); `server.forward-headers-strategy` tras proxy; listado de credenciales paginado; dos cabeceras `X-Incidesec-Api-Key`; concurrencia de crear y rotar; claves ligadas al usuario creador; pantalla de credenciales (decisión) | Media | pendiente (no iniciado) |
| V16 | Verificación de cierre de HITO D | Repetir `EmpaquetadoIT` y `probar-arranque.ps1` tras las correcciones del auditor del colector (no ejecutados después de ellas); luego `mvn -B -ntp verify -Pintegracion` completo | Alta | pendiente (**NO EJECUTADO** tras las correcciones) |
| V17 | IA (permisos en BD) | Decidir y, con respaldo verificable, ejecutar `backend/sql/propuestas/conceder_permisos_ia_lab.sql` en `Incidesec_test` (concede `IA_USAR` e `IA_DECIDIR` a los ADMIN de laboratorio; probado solo en restauración temporal) | Media | pendiente (**NO EJECUTADO**; decisión E-09) |
| V18 | IA (demostración) | Arrancar el servicio Python (`uvicorn servicio.app:app` en 127.0.0.1:8090, con `INCIDESEC_IA_TOKEN`; `INCIDESEC_IA_PERMITIR_MODELO_ENSAYO=1` solo para demostrar con el modelo de ensayo) y el backend `lab` con `INCIDESEC_IA_HABILITADA=true`; comprobar el panel con un ADMIN de laboratorio (`docs/ia/INTEGRACION_SPRING_PYTHON.md` §7) | Media | pendiente (**NO EJECUTADO** en navegador) |
| V19 | IA (Postman y E2E) | Reimportar la colección (256 peticiones), ejecutar la carpeta `8k` con resumen sin tokens (`GUIA_POSTMAN_WINDOWS.md` §4.15) y el recorrido E2E del panel de IA con Playwright | Media | pendiente (**NO EJECUTADO**) |
| V20 | IA (juicios humanos) | Juicios de relevancia de similares (umbral provisional 0,10, E-10) y rúbrica de resumen 1–5 con dos revisores | Media | pendiente (sin juicios) |
| V21 | IA (corpus) | Corpus E (laboratorio Wazuh/Postfix; antes llamado «C»; E-13). Corpus B (SpaPhish), C (MeAJOR) y D (AIT-ADS) importados en IA-DATA (`746d18f`); licencias por manifiesto (C-02 en lo que toca a B; ver V30) | Baja | pendiente (corpus E depende del laboratorio; B, C y D importados) |
| V22 | IA (decisiones del estudiante) | Aprobar la taxonomía v2 (E-01), congelar los 28 ids de test (E-02), declarar el criterio de abstención antes de correr (E-05), aceptar la abstención sin DDL (E-12) y confirmar las decisiones técnicas D-IA-12 a D-IA-14 (E-08, E-09, E-12) | Alta | pendiente (decisión humana) |
| V23 | IA-DATA (anotación) | Anotar el piloto (200) y el lote L1 (300 principal + 60 sellado) con el evaluador B, independiente de A (`docs/ia/PLAN_ANOTACION.md`); validar, calcular acuerdo y kappa, adjudicar desacuerdos (adjudicador distinto de A y B, con motivo) y consolidar. No entrenar antes | Media | pendiente (**NO EJECUTADO**; fichas vacías) |
| V24 | IA-DATA (cruces) | Revisar a mano los 6 pares VCDB–EuRepoC con coseno ≥ 0,6 (`ia/datos/manifiestos/cruces.json`; detalle en archivo privado) antes de excluir ningún caso | Media | pendiente |
| V25 | IA-DATA (datos) | Decidir si se mueven el piloto (`ia/datos/vcdb_piloto/*`) y las fichas A/B con texto (`ia/datos/anotacion/ficha_*.csv`) fuera de OneDrive, a `%LOCALAPPDATA%\IncideSec\datos-ia`. Hoy están ignorados por Git pero dentro de OneDrive | Alta (decisión del estudiante) | pendiente |
| V26 | IA-DATA (licencia) | Confirmar el uso no comercial de EuRepoC (CC BY-NC 4.0) antes de cualquier uso en un producto o derivado | Alta (decisión) | pendiente |
| V27 | IA-DATA (académico) | Decidir si el experimento binario SpaPhish entra a la sección 3.6 como experimento complementario, exploratorio y con sus límites | Media (decisión) | pendiente |
| V28 | IA-DATA (AIT-ADS) | Definir una tarea compatible para AIT-ADS (etiqueta por ventana; grupo = escenario) y su prueba de lotes contra el normalizador Java (no ejecutada) | Media | pendiente |
| V29 | IA (corpus E) | Corpus E propio en el laboratorio IncideSec, en español y con la tarea real del sistema (E-13) | Baja | pendiente (depende del laboratorio) |
| V30 | IA-DATA (verificación) | Licencias de SpaPhish v5 (Mendeley) y MeAJOR 2.0 / AIT-ADS / EuRepoC (Zenodo) ya verificadas en las API oficiales el 2026-11-11; decidir si las discrepancias de EuRepoC (3 416 frente a 3 414) y de AIT-ADS (2 293 628 frente a 2 600 263) se registran en la sección 3.8 | Media | pendiente (decisión de redacción) |

## 0 (histórico). Orden de prioridades tras el hito de organización (2026-11-09)

Estado de referencia: commits locales desde `b5e6436` hasta `f885f93` (sin push); pruebas de 2026-11-09 verificadas en `docs/pruebas/2026-11-09/INFORME_EVIDENCIAS_Y_SANEADO_LOGOS.md` (0 fallos en las tres suites). Orden por lo que bloquea la validación y la entrega del 12-11. Las actividades se separan por categoría.

| Orden | Categoría | Actividad | Prioridad | Estado |
|---|---|---|---|---|
| A1 | Backend / BD (decisión y operación) | Conceder `SEGURIDAD_LEER` y `SEGURIDAD_CONFIGURAR` al ADMIN de laboratorio mediante `backend/sql/organizacion/O03_conceder_seguridad_admin_laboratorio_PROPUESTO.sql` (**ejecutado el 2026-11-09** en `Incidesec_test`, con respaldo verificado y ensayo con `ROLLBACK`; efecto: ADMIN de A y B de 18 a 20 permisos). En bases reales hará falta una migración controlada | Alta | hecho (2026-11-09) |
| A2 | Backend (concurrencia) | M2: carrera entre login/MFA y cambio de contraseña. El login lee el hash sin bloqueo y puede emitir sesión tras la revocación. Corregir y añadir prueba de carrera | Alta | hecho (`5be3095`, D101; `SesionConcurrenciaIT`, `CambioPasswordIT`; PROBADO automatizado) |
| A3 | Decisión (diseño) | M3: `SEGURIDAD_CONFIGURAR` sin techo (puede activar rotación de 1 día o bajar requisitos sin confirmación del ADMIN). Decidir techo o confirmación reforzada | Alta (decisión) | hecho (`5be3095`, D105: límites de la app y confirmación para rotación menor de 30 días) |
| A4 | Alcance | M4: no hay vía de API para forzar el cambio obligatorio. Decidir si se añade (con permiso y auditoría) o se documenta como límite | Media (decisión) | hecho (`5be3095`, D104: `exigir-cambio-password` con permiso, reautenticación y auditoría; el olvido de contraseña por correo sigue pendiente, ver P2) |
| A5 | Backend (hallazgos bajos) | B1 (400 frente a 403 para la contraseña actual), B2 (cupo de cambio consumido antes de validar la política), B3 (política leída sin bloqueo), B4 y B11 (limitador en memoria y expulsión de contadores), B5 (historial sin retención; D98), B6 (espacio como símbolo y lista de contraseñas obvias corta), B8 (BCrypt dentro de la transacción), B9 (dos consultas extra por petición), B10 (`incidesec_dev` sin V36) | Media | pendiente |
| A6 | Pruebas faltantes | 429 de reautenticación, carrera de login, techo de `SEGURIDAD_CONFIGURAR`, y unitarias de `CambioPasswordService` y `PoliticaAutenticacionService` | Alta | parcial: la carrera de login está cubierta (`SesionConcurrenciaIT`); pendientes 429 de reautenticación, techo de `SEGURIDAD_CONFIGURAR` y unitarias de ambos servicios |
| A7 | Pruebas manuales (navegador) | Recorrido en navegador con admins de laboratorio: política (requiere A1), cambio voluntario, cambio obligatorio y cierre de sesión. **No ejecutado**; no registrar resultados sin ejecutarlo | Alta | pendiente (ejecución por la persona) |
| A8 | Postman | Pendiente en `8e`: `accessTokenNuevoAnterior` es manual (capturar el token del usuario de prueba antes del cambio; sin él, el 401 no prueba la revocación). Verificar por ejecución la carpeta completa, incluido que `accessTokenNuevo` sea un token vigente tras la carpeta `2`. Después reimportar (166 peticiones; `8e` con 20 y 4 de rotación; `8f`, `8g` y «Sesión por cookie» nuevas) y ejecutar con resumen sin tokens. Revisar la carpeta `8` (cita V35) | Alta | pendiente (no ejecutada) |
| A9 | MFA y cookies (Hito B) | `JdbcDesafioRepositorio` corregido para V36; TOTP, códigos de recuperación y correo con pruebas contra `Incidesec_test`; sesión migrada a cookie HttpOnly con CSRF. **Implementado y probado automáticamente (2026-11-09); no validado en navegador; MFA obligatorio no activado** | Alta | hecho parcial (automatizado; falta validación manual, ver P1 a P4) |
| C1 | Integraciones (backend) | Fuentes de integración (configuración de CORREO, WAZUH y API; activación controlada; permisos `FUENTES_*`). Commit `a22be65`. Pendientes: protección SSRF antes de C4; auditoría con valores antes y después; ejecutar la carpeta `8h` de Postman tras autorizar el bootstrap (`FuenteServiceTest` ya existe desde C2) | Alta | hecho parcial (IMPLEMENTADO y PROBADO automatizado, 2026-11-09; no VALIDADO) |
| C3 | Integraciones (correo, servicio) | Adaptador de señales de correo: contrato de evento, reglas de honestidad, identidad y conflicto, correlación ENTREGA/FILTRADO y adjuntos solo como metadatos. Sin HTTP. Commit `cd6d4e6`. Pendientes: validar con Postfix y Rspamd reales en laboratorio; B4, B6 y B7 (por confirmar); CHECK de coherencia de M5 (requiere migración aprobada) | Alta | hecho parcial (IMPLEMENTADO y PROBADO a nivel de servicio con datos sintéticos, 2026-11-10; NO VALIDADO) |
| C4 y C5 | Integraciones (siguientes sub-hitos) | C4 (Wazuh, PULL): **preparación implementada sin commit** (`WazuhNormalizador`, `DestinoSaliente` y pruebas unitarias; sin cliente HTTP, persistencia ni endpoint). Falta: activación PULL por `DestinoSaliente`, cliente con IP fijada, pruebas con servidor local simulado, decisión sobre `agentes_wazuh`. C5: alcance no figura en la documentación (POR VERIFICAR) | Cerrar el SSRF antes de cualquier HTTP (D-C4-06) | preparación de C4 (IMPLEMENTADO y PROBADO unitario, 2026-11-10; NO VALIDADO) |
| R1 | Pruebas manuales (A/B) | Recorrido manual en navegador con `docs/pruebas/GUIA_PRUEBA_MANUAL_NAVEGADOR.md` §«Recorrido RBAC y riesgos» (R1–R10): login A, permisos efectivos en Roles, Organización, Evidencias con SHA-256, Riesgos sin modelo, login B (aislamiento), permisos limitados (ANALISTA), cierre de sesión. Antes: reiniciar `lab` para cargar `d3a5244` y cerrar sesión para releer permisos | Alta | pendiente (ejecución por la persona; sin resultados registrados) |
| R2 | Decisión (RBAC) | Decidir M1: aplicar el techo de delegación también al ADMIN en roles, o documentar la exención (D86) | Alta (decisión) | pendiente de decisión del usuario |
| R3 | Backend / operación | Reiniciar el servidor de laboratorio (`.\scripts\iniciar.cmd lab`, sin `-Bootstrap`) para cargar `d3a5244` (auditoría con detalle) y `e95dea6` (scripts endurecidos; el lanzador valida el JAR) | Alta | pendiente (el proceso en ejecución usa el código anterior) |
| R4 | Caso sin permisos | Crear, solo con autorización, un usuario de prueba sin roles por la API administrativa (contraseña escrita por la persona) para probar el 403 de cero permisos. Hoy `sinpermisos@` es ANALISTA | Media | pendiente de autorización |
| R5 | Riesgos 5×5 | Aprobación académica de criterios y umbrales antes de cargar R01–R06 (la pantalla ya existe y muestra «sin modelo») | Alta (decisión académica) | pendiente |
| R6 | Frontend (brechas) | Decidir si se añaden pantallas para «Editar incidente» (`PATCH /api/incidentes/{id}`) y «Asignar responsable» (`PUT /api/incidentes/{id}/responsable`); los endpoints existen y el backend exige `INCIDENTES_EDITAR` e `INCIDENTES_ASIGNAR` | Media | pendiente de decisión |
| R7 | Pruebas E2E | Playwright u otra herramienta para el recorrido de permisos y la relectura (no disponible hoy) | Media | pendiente |
| R8 | Documentación | Encabezado de `backend/sql/organizacion/O02_…PROPUESTO.sql`: ya dice EJECUTADO (verificado 2026-11-09). Sin pendiente | Baja | hecho |
| R10 | Operación (arranque) | Probar el arranque en `dev` (`.\scripts\iniciar.cmd dev`, `mvn spring-boot:run`) solo para arranque y GET sin datos; no escribir en `incidesec_dev` | Media | pendiente (no ejecutado) |
| R11 | Auditoría de scripts (2026-11-09) | Decidir sobre DPAPI frente a «solo variables de entorno de la sesión» (CLAUDE.md) y corregir el mensaje «para esta sesión» de `iniciar-laboratorio.ps1` (D31) | Alta (decisión) | pendiente de decisión del usuario |
| R9 | Pruebas (informe) | Informe `docs/pruebas/2026-11-09/INFORME_RBAC_PERMISOS_Y_RIESGOS_UI.md` escrito por `pruebas-incidesec`; confirmar cifras (173 unitarias, 159 integración, 166 frontend) | Alta | pendiente |
| 1 | Backend / operación | **Respaldo hecho** (2026-11-09, `pg_dump -Fc` de `Incidesec_test`, fuera del repositorio; SHA-256 y datos en `docs/pruebas/2026-11-09/INFORME_ARRANQUE_LABORATORIO_Y_RESPALDO.md`). **O02 ejecutado el 2026-11-09** (con respaldo previo de 2026-11-09 `…030822.dump`; procedimiento en `docs/pruebas/PROCEDIMIENTO_RESPALDO_Y_PERMISOS_LABORATORIO.md` §8). Antes, pendiente: `backend/sql/organizacion/O02_conceder_permisos_admin_laboratorio_PROPUESTO.sql` (permisos del ADMIN de laboratorio: `RIESGOS_LEER`, `RIESGOS_EVALUAR`, `ORGANIZACION_CONFIGURAR`, `EVIDENCIAS_LEER`, `EVIDENCIAS_GESTIONAR`). O01 no se ejecutará (lo cubre O02). Procedimiento en `docs/pruebas/PROCEDIMIENTO_RESPALDO_Y_PERMISOS_LABORATORIO.md` | Alta | respaldo hecho; O02 pendiente de autorización final (`EXPLAIN` sin ejecutar: plan correcto) |
| 2 | Pruebas | Pruebas manuales en navegador con `docs/pruebas/GUIA_PRUEBA_MANUAL_NAVEGADOR.md` (evidencias, logotipo, organización, barra lateral, cajón): registrar resultados reales en `docs/pruebas/evidencias/` | Alta | pendiente (casos PENDIENTE; sin resultados) |
| 3 | Backend / operación | Definir `INCIDESEC_LOGO_DIR` e `INCIDESEC_EVIDENCIAS_DIR` (absolutas, fuera del repositorio, distintas). `scripts/almacen.ps1` las define por defecto; `probar-almacen.ps1` 19/19 y arranque real de `lab` ejecutados (2026-11-09). Falta fijar las rutas en cada entorno de despliegue | Alta | hecho parcial (probado en laboratorio, no validado) |
| 4 | Pruebas (Postman) | Reimportar la colección en Postman (117 peticiones; las carpetas `Organizacion` (11) y `Evidencias` (7) ya están en el repositorio) y ejecutar esas carpetas; guardar resumen sin tokens | Alta | pendiente (no ejecutada; reimportar) |
| 5 | Evidencias (esquema) | Decidir si se requiere procedencia u origen de la evidencia. Si sí, proponer un cambio de esquema y aprobarlo antes de tocar código o SQL (no creado) | Alta (decisión) | pendiente de decisión |
| 6 | Académico | Contrastar con el documento académico la redacción de RF-10, RF-15, E08, E09, RNF-03 y RNF-05 (IDs confirmados por el usuario el 2026-11-09) y confirmar el mapeo fila–ID propuesto en `MATRIZ_TRAZABILIDAD` (POR VERIFICAR con el usuario) | Alta | parcial (IDs registrados; redacción sin contrastar) |
| 7 | Riesgos (backend y datos) | Aprobar criterios y umbrales con fundamentación; aprobar y ejecutar el SQL de carga R01–R06 con respaldo | Alta | pendiente |
| 8 | Frontend | Revisión visual en navegador de barra lateral, cajón, pantalla de organización, panel de evidencias y contraste (B2, B13); pruebas E2E con Playwright o equivalente | Alta | pendiente |
| 9 | Correo y Wazuh | Decidir si el gateway Postfix/Rspamd y la integración Wazuh se implementan en plazo o se presentan como diseño (observación 3, crítica) | Crítica (decisión) | pendiente de decisión |
| 10 | IA | Hito IA integral (`539b4d9`, `1a3c593`, 2026-11-10): pipeline v2, integración Spring Boot ↔ Python, panel y permisos. Pendiente: etiquetado humano (V9), decisiones E-01 a E-13, juicios de relevancia y umbral de similares (E-10), corpus en español (E-13); no entrenar con datos reales antes. Ver `docs/ia/ESTADO_IA.md` | Crítica (decisión) | DISEÑADO e IMPLEMENTADO; PROBADO (lógica e integración con datos sintéticos, 2026-11-10); VALIDADO NO |
| 11 | Backend (seguridad de archivos) | Logotipos: lista blanca de idioma y pruebas de concurrencia (M5/M6 cerrados en `7cc94c5`). Evidencias: cuota por organización, paginación, `fsync` antes del movimiento, `toRealPath` (symlinks); `%TEMP%` cubierto por D79 (comportamiento no probado en ejecución) | Media | pendiente |
| 12 | Pruebas de usabilidad | Usabilidad con usuarios reales de PYMES (Etapa 3): guion, usuarios y registro de resultados | Alta | pendiente |
| 13 | Documento académico | Apartados 3.4.4, 3.6, 3.7, 3.8 y conclusiones (§9.1); observaciones de la relatora 1, 2, 4 y 7 (§9) | Alta | parcial |
| 14 | Documentación | Registrar el hash del commit de esta documentación al commitear; reejecutar la suite si cambia código | Alta | pendiente |
| P1 | Pruebas manuales (navegador) | Recorrido propuesto en `INFORME_CIERRE_BLOQUE_MFA_SESIONES.md`: login por cookie, restauración al recargar, cambio de contraseña, política, exigir cambio, inscripción TOTP, códigos de recuperación, login con TOTP, restablecimiento de MFA y cierre de sesión. **No ejecutado**; no registrar resultados sin ejecutarlos | Alta | pendiente (ejecución por la persona) |
| P2 | Recuperación de cuentas | Restablecimiento de contraseña por correo (olvido) y recuperación de MFA para quien pierde el dispositivo y los códigos. Requiere SMTP operativo y diseño | Alta (decisión) | pendiente |
| P3 | Administradores protegidos | Procedimiento de mayor garantía FUERA de la API para restablecer contraseña o MFA de administradores (la API no lo permite, D104) | Alta (decisión) | pendiente |
| P4 | Correo en producción | SMTP real verificado y STARTTLS forzado (M7). Decidir si el OTP por correo se ofrece en producción (es el factor más débil, D103) | Alta | pendiente (bloquea el uso en producción) |
| P5 | Decisiones M5 y M8 | M5: revocar el último factor CORREO solo con contraseña. M8: el alta ya exige cambio (D110); quedan decidir primer acceso, caducidad de la clave temporal y exposición del flag | Media (decisión del usuario) | M8 parcial (ver fila M8); M5 pendiente de decisión |
| P6 | Hallazgos bajos del auditor | B3 a B9 y B11 a B16 (lista en `ESTADO_ACTUAL` §10): limitador en memoria, auditoría sin IP, auditoría no fail-closed, entropía heurística de claves, versión de clave no usada al descifrar, CHECK SQL frente a la app, `iniciar.ps1 dev` puede escribir en `incidesec_dev` (advertido), `probar-arranque` con perfil test, sin guarda contra `SPRING_PROFILES_ACTIVE=test` | Media | pendiente |
| P7 | Despliegue | HSTS, redirección HTTPS, proxy inverso con `forward-headers-strategy` y límites compartidos entre instancias (no están en el repositorio) | Media | pendiente (despliegue) |
| P8 | Postman | Reimportar la colección (183 peticiones tras C1) y ejecutar `8e`, `8f`, `8g` y «Sesión por cookie» con resumen sin tokens. El documentador no validó el JSON con un parser (POR VERIFICAR) | Alta | pendiente |
| P9 | Pruebas del bloque | Prueba aislada de la exención CSRF de laboratorio (B-auditoría); revalidar la sesión por cookie en navegador (la validación de 2026-11-07 era del JWT anterior) | Media | pendiente |
| M8 | Seguridad (decisión y pruebas) | Alta administrativa con cambio de contraseña obligatorio: implementada y probada (`AdminIT` 17; D110). Pendiente: decidir primer acceso y caducidad de la clave temporal; exponer o no el flag en `UsuarioResponse`; registrar la exigencia en `USUARIO_CREADO`; marcar el administrador de `BootstrapService`; prueba unitaria de éxito de `crear`; IT del flujo MFA con sesión pendiente | Alta (decisión) | parcial (auditor ALTO A4) |
| F1 | Migraciones (Flyway) | Flyway preparado y **apagado**; probado solo en bases temporales (`FlywayMigracionesIT` 5, `FlywayConfiguracionTest` 2). No adoptado en ninguna base (D111 a D115) | Alta | hecho parcial (preparado y probado en temporal; no adoptado) |
| F2 | Migraciones (operación) | Adoptar en `Incidesec_test`: respaldo verificado, comparación de catálogo de solo lectura, una ejecución controlada con baseline 1 y después V2 y V3 (V3 modifica filas). `ESTRATEGIA_FLYWAY.md` §6 | Alta (decisión) | pendiente de autorización explícita |
| F3 | Migraciones (decisión) | `incidesec_dev` (34 tablas, sin V36) no es candidata a baseline en 1: decidir si se aplica V36 allí (autorización aparte) o se recrea | Media (decisión) | pendiente |
| F4 | Gobernanza | Alinear `CLAUDE.md` (dice 34 tablas y no menciona Flyway), D2 y la documentación con Flyway preparado. Cambiar `CLAUDE.md` solo con decisión del usuario (regla permanente) | Alta (decisión) | pendiente (auditor A2) |
| F5 | Postman | Reimportar la colección. Comprobar con ejecución que la carpeta `2`, `8e` y las peticiones con `accessTokenNuevo` siguen pasando con el flag de M8 activo (solo `/me`, `/password`, logout y MFA permitidos). POR VERIFICAR | Alta | pendiente (no ejecutada) |
| P10 | Cobertura unitaria | `MfaServiceTest` (22) se eliminó: añadir unitarias de `MfaService` con mocks si el tribunal o la auditoría lo piden | Baja | pendiente (decisión) |

## 1. Backend e infraestructura

| Actividad | Prioridad | Estado | Dependencia | Módulo | Evidencia |
|---|---|---|---|---|---|
| Autenticación, sesiones revocables, inactividad 30 min y techo 8 h | Alta | hecho (VALIDADO con reserva: `InactividadRealIT` sensible a máquinas lentas) | — | `seguridad` | `docs/pruebas/2026-11-07/INFORME_CIERRE_FINAL_SEGURIDAD.md`; `docs/pruebas/2026-11-08/INFORME_CIERRE_RIESGOS.md` |
| Usuarios, roles y permisos (RF-02) | Alta | hecho (VALIDADO según informe 2026-11-07) | — | `seguridad` (`AdminController`) | `AdminIT`, `RolesAuditoriaIT`, `PoliticaPrivilegiosIT` |
| Auditoría append-only y consulta | Alta | hecho (VALIDADO según informe) | Privilegios mínimos para `TRUNCATE` (ver §1, última fila de esta tabla) | `seguridad` | `RolesAuditoriaIT`, `AuditoriaBootstrapIT` |
| Incidentes: registro, estados, historial, responsable | Alta | hecho parcial (IMPLEMENTADO y PROBADO automatizado; no VALIDADO: sin HTTP real ni Postman ejecutada) | Re-bootstrap para permisos `INCIDENTES_*` (ver fila siguiente) | `incidentes` | `IncidentesIT` (16), `IncidenteServiceTest` (16), `EstadoIncidenteTest` (3); `docs/arquitectura/GUIA_COMPLETA_MODULO_INCIDENTES.md` |
| Re-bootstrap en `Incidesec_test` para asignar `INCIDENTES_*` y `RIESGOS_*` a los ADMIN existentes | Alta | pendiente (requiere autorización explícita) | Autorización del usuario (`iniciar-laboratorio.ps1 -Bootstrap`) | `seguridad` (`BootstrapService`, `BootstrapRunner`) | `ESTADO_ACTUAL` §11; `MATRIZ_TRAZABILIDAD` §3 |
| Hallazgo H1: base permitida del bootstrap configurable (`incidesec.bootstrap.bd-permitida`) | Alta | pendiente de decisión (constante o configurable) | — | `seguridad` (`BootstrapRunner`) | `ESTADO_ACTUAL` §10; `MATRIZ_TRAZABILIDAD` §3 |
| Fundamentación y aprobación académica del modelo de riesgo (umbrales y criterios P e I) | Alta | pendiente | Revisión académica (ver §6) | `riesgos` (datos) | `docs/academico/PROPUESTA_MODELO_RIESGO.md` (pendiente de aprobación); `REFERENCIA_ACADEMICA_INCIDESEC.md` §7 |
| Carga segura del modelo 5×5 en laboratorio (`backend/sql/riesgos/` R01–R06) | Alta | preparado, no ejecutado (no probado contra PostgreSQL; `psql` está en `D:\Program Files\bin` desde 2026-11-09) | Aprobación de umbrales; respaldo verificable; aprobación explícita | `riesgos` | `backend/sql/riesgos/README.md`; `ESTADO_ACTUAL` §6 |
| Decidir si evaluar incidentes `CERRADO` o `FALSO_POSITIVO` es válido | Media | pendiente de decisión de producto | — | `riesgos` (`RiesgoRepositorio.bloquearIncidente`) | `MATRIZ_TRAZABILIDAD` §3 |
| Asignación de permisos `RIESGOS_LEER` y `RIESGOS_EVALUAR` a las organizaciones reales | Alta | hecho parcial: concedidos al ADMIN de A y B por O02 (2026-11-09, verificado en solo lectura); otras organizaciones pendientes de procedimiento aprobado | Re-bootstrap (fila anterior) | `seguridad` (`BootstrapService`) | `docs/pruebas/GUIA_POSTMAN_WINDOWS.md` §2 (procedimiento de bootstrap; sin ejecutar para riesgos) |
| Evidencias de incidentes y almacenamiento seguro (archivos privados, SHA-256, descarga verificada, estado de conservación) | Alta | hecho parcial (IMPLEMENTADO y PROBADO automatizado, 2026-11-09; no VALIDADO: sin HTTP real, Postman ni navegador). Brecha: procedencia/origen no existe en el esquema | Prueba manual (§0, orden 2); colección Postman (§0, orden 4); propuesta de esquema solo si se aprueba (§0, orden 5) | `evidencias` | `docs/arquitectura/GUIA_COMPLETA_MODULO_EVIDENCIAS.md`; `EvidenciasIT` (14), `EvidenciaValidadorTest` (4), `EvidenciaAlmacenTest` (4) |
| Señales de correo y alertas Wazuh como fuente de evidencias | Baja | pendiente (sin código; tablas `senales`, `senales_correo`, `senales_wazuh` en el esquema) | Gateway y Wazuh (§3) | — | `MATRIZ_TRAZABILIDAD` (señales y Wazuh) |
| Política de autenticación y cambio de contraseña (Hito A) | Alta | hecho parcial (IMPLEMENTADO y PROBADO automatizado; no VALIDADO: sin navegador ni HTTP real del módulo; V36 aplicada solo en `Incidesec_test`) | A1 (O03) para usar la política como ADMIN de laboratorio; A2 a A6 | `seguridad` (`PoliticaAutenticacionService`, `CambioPasswordService`) | `docs/pruebas/2026-11-09/INFORME_CIERRE_HITO_A_POLITICAS_PASSWORD.md`; `CambioPasswordIT` 17, `SeguridadPoliticaIT` 11 |
| MFA por correo: validación integral | Alta | hecho parcial (código y pruebas unitarias; apagado por defecto; la forma de `desafios_verificacion` cambió con V36 y `JdbcDesafioRepositorio` ya es compatible con V36 (2026-11-09); bloqueado para producción: faltan SMTP real y STARTTLS). V35 obsoleta (sustituida por V36, aplicada en `Incidesec_test`) | Corregir `JdbcDesafioRepositorio` (A9); `INCIDESEC_MFA_SECRET` y SMTP | `seguridad/mfa` |
| MFA TOTP, códigos de recuperación y sesiones por cookie | Alta | implementado y probado automáticamente (2026-11-09); no validado en navegador; `totp-disponible=false` | A9 | `seguridad/mfa`, `seguridad/seguridad` | `docs/estado/ESTADO_ACTUAL.md` §4 y §7 | `ESTADO_ACTUAL` §7; `MfaFuncionalIT` (18), `TotpTest`, `MfaCriptoTest`, `SmtpMfaMailerTest` (2), `MfaDisponibilidadIT` (4), `SesionCookieIT` |
| Privilegios mínimos PostgreSQL y bloqueo de `TRUNCATE` sobre auditoría e historiales | Media | pendiente de aprobación (SQL preparado, no aplicado) | Aprobación con respaldo | `backend/sql/privilegios_minimos_aplicacion.sql` | `MATRIZ_TRAZABILIDAD` §3 (hallazgo #5) |
| Migraciones con Flyway (preparado y apagado; probado en bases temporales; no adoptado) | Media | hecho parcial (F1 a F3 en §0) | Autorización para la adopción (F2) | `backend/src/main/resources/db/migration`, `application.properties`, `scripts/jar.ps1` | `docs/arquitectura/ESTRATEGIA_FLYWAY.md`; `FlywayMigracionesIT` (5), `FlywayConfiguracionTest` (2); `docs/pruebas/2026-11-09/FLYWAY_comparacion_catalogo.txt` |
| Límite de intentos de login compartido entre instancias | Baja | pendiente (limitador en memoria, una instancia) | Infraestructura compartida | `seguridad` (`LimitadorLogin`) | `DECISIONES_TECNICAS` D16 |
| Respaldos y despliegue (VPS) | Media | pendiente | Decisión de infraestructura | — | `docs/arquitectura/GUIA_ARRANQUE_LOCAL.md` (sección VPS) — POR VERIFICAR su contenido actual |
| Pruebas de rendimiento del backend | Baja | hecho parcial (2026-11-11: carga acotada de solo lectura en laboratorio, 3 200 GET, 0 errores; sin VPS) | Capacidad de VPS (staging no publicado) | `backend/scripts/prueba-carga.py` | `INFORME_HITO_P_STAGING_E2E.md` §3 |
| Pruebas de concurrencia de evaluación de riesgo | Media | pendiente (sin prueba real de concurrencia) | — | `riesgos` | `INFORME_CIERRE_RIESGOS.md` |
| Reportes e indicadores (endpoints) | Media | pendiente | Modelos de datos aprobados para indicadores | — | `MATRIZ_TRAZABILIDAD` (Reportes: D No) |
| Automatizaciones y recordatorios (p. ej., vencimiento de incidentes) | Baja | pendiente (sin diseño) | Reglas de negocio aprobadas | — | — |
| Arranque en `dev` (`mvn spring-boot:run` contra `incidesec_dev`; solo arranque y GET sin datos) | Media | pendiente (no ejecutado) | Decisión de no escribir en `incidesec_dev` | `backend/scripts/iniciar.ps1` | `docs/arquitectura/GUIA_ARRANQUE_LOCAL.md` §4 |
| Auditoría de scripts de arranque (2026-11-09): validación estructural del JAR (sin hash ni tamaño mínimo), TOCTOU, fecha de modificación con OneDrive, orden del driver en `~/.m2`, `-Reconstruir` en `dev`, `-SoloVerificar` con secretos, Ctrl+C en `dev`, rotación de logs en `%TEMP%`, claves de laboratorio sin validar por variable de entorno y limpieza del bootstrap en `finally` | Media | pendiente | — | `backend/scripts/jar.ps1`, `iniciar.ps1`, `iniciar-laboratorio.ps1` | `docs/estado/ESTADO_ACTUAL.md` §10 |

## 2. Frontend

| Actividad | Prioridad | Estado | Dependencia | Módulo | Evidencia |
|---|---|---|---|---|---|
| Login y sesiones (token en memoria, 401, logout, destino seguro) | Alta | hecho parcial (PROBADO con `fetch` simulado; login exitoso contra backend real no comprobado) | Credenciales de laboratorio y verificación manual (ver `GUIA_FRONTEND_AUTENTICACION.md` §7) | `features/auth`, `shared/api/http.ts` | `auth.test.tsx` (27) |
| Sesión tras recargar la página | Media | pendiente de decisión (requiere cookies HttpOnly o refresh token en backend) | Decisión de arquitectura del backend | `shared/api/http.ts` | `DECISIONES_TECNICAS` D42 |
| Temas (claro y oscuro; «Sistema» retirado de la interfaz) | Media | hecho parcial (PROBADO con jsdom; un valor guardado `system` se resuelve una vez; sin prueba de contraste automatizada) | Herramienta de contraste (B7, B8 de la guía) | `shared/theme`, `styles/tokens.css` | `prefs.test.tsx` (11) |
| Selector de idioma y tema por menú, encabezado de ancho fijo, botón Volver | Media | hecho parcial (PROBADO con jsdom; sin medición de píxeles ni navegador real) | Playwright o equivalente para verificar maquetación | `shared/components/MenuSelector.tsx`, `shared/ui/BackButton.tsx` | `prefs.test.tsx`, `BackButton.test.tsx` (3) |
| Internacionalización ES/EN | Media | hecho parcial (paridad comprobada por tipo; sin prueba en ejecución) | Pruebas de paridad en runtime | `i18n/` | `prefs.test.tsx`; `tsc -b` |
| Navegación y permisos (menú, 403, 404, error) | Alta | hecho parcial (PROBADO; sin E2E) | — | `app/`, `features/shell` | `auth.test.tsx` (menú y rutas) |
| Responsive (escritorio y cajón móvil) | Media | hecho parcial (IMPLEMENTADO: barra lateral colapsable y cajón como diálogo modal, 2026-11-09; sin pruebas de viewport ni de navegadores) | Playwright o equivalente | `app/layouts/AppLayout.tsx` | — |
| Foco del cajón móvil (auditor M5): atrapar el foco con Tab dentro del diálogo | Media | pendiente (hecho parcial: `role="dialog"`, `aria-modal`, foco al cerrar y Escape) | Prueba de teclado | `app/layouts/AppLayout.tsx` | `GUIA_COMPLETA_FRONTEND.md` §21.1 |
| Dashboard (inicio con datos reales de sesión y estado de módulos) | Media | hecho parcial (sin indicadores: dependen de reportes) | Reportes (backend) | `features/shell/pages/HomePage.tsx` | `auth.test.tsx` (inicio) |
| Administración de usuarios (listado, alta, activar o desactivar, roles) | Media | hecho parcial (IMPLEMENTADO y PROBADO con fetch simulado; sin paginación ni filtros en API; sin edición de nombre, correo ni contraseña en API; sin validación con backend real) | Verificación con backend lab y cuenta con `USUARIOS_*` y `ROLES_*` | `features/admin` | `admin.test.tsx` (28 contando los casos de `it.each`: 25 `it(` más 3; recuento estático del 2026-11-09) |
| Administración de roles y permisos (crear, renombrar, permisos) | Media | hecho parcial (IMPLEMENTADO y PROBADO con fetch simulado; sin validación con backend real) | Igual que usuarios | `features/admin` | `admin.test.tsx` |
| Personalización por organización (nombre visible, colores, modo, idioma, logo) | Media | hecho parcial (IMPLEMENTADO y PROBADO automatizado, 2026-11-09; no VALIDADO: sin HTTP real ni Postman; permiso sin conceder al ADMIN de laboratorio hasta O02) | O02 (§0, orden 1); `INCIDESEC_LOGO_DIR` (§0, orden 3) | `organizaciones` (backend) y `features/organizacion` (frontend) | `OrganizacionIT` (15), `organizacion.test.tsx` (28); `docs/arquitectura/GUIA_COMPLETA_MODULO_ORGANIZACION.md` |
| Postman: carpeta `Organizacion` (11 peticiones) | Alta | pendiente (en la colección, no ejecutada; reimportar) | Reimportación (§0, orden 4) | `backend/postman/` | `docs/pruebas/GUIA_POSTMAN_WINDOWS.md` §4.5 |
| Incidentes: listado, registro, detalle, cambio de estado, historial y acciones | Alta | hecho parcial (IMPLEMENTADO y PROBADO con `fetch` simulado; no VALIDADO contra backend real) | Verificación con backend lab y cuenta con `INCIDENTES_*` | `features/incidents` | `incidents.test.tsx` (16) |
| Incidentes: asignación de responsable | Media | pendiente (requiere elegir un usuario) | Listado de usuarios accesible con permiso (POR VERIFICAR) | `features/incidents` | — |
| Evaluación de riesgo y matriz 5×5 en pantalla | Alta | hecho parcial (2026-11-09: pantalla `/riesgos` y panel en el incidente, PROBADOS con `fetch` simulado; sin modelo cargado; no validada en navegador; la UI no presenta ningún modelo como aprobado) | Aprobación de umbrales (§1) y modelo cargado | `features/risks` (no existe) | `MATRIZ_TRAZABILIDAD` (RF-07, RF-08) |
| Evidencias y adjuntos (panel en el detalle del incidente) | Alta | hecho parcial (IMPLEMENTADO y PROBADO con `fetch` simulado, 2026-11-09; 17 casos; no VALIDADO en navegador ni contra backend real). Alta oculta sin `EVIDENCIAS_GESTIONAR` o con incidente cerrado | Prueba manual (§0, orden 2) | `features/evidencias`, `features/incidents` | `evidencias.test.tsx` (17); `docs/arquitectura/GUIA_COMPLETA_MODULO_EVIDENCIAS.md` §5 |
| Señales de correo (bandeja de señales) | Baja | pendiente (sin backend) | Gateway Postfix/Rspamd (§3) | — | — |
| Alertas de Wazuh | Baja | preparación de C4 sin commit (normalizador y validador; sin cliente ni endpoint) | Integración Wazuh (§3) | — | — |
| Reportes e indicadores | Media | pendiente (sin backend) | Reportes (§1) | — | — |
| Auditoría (consulta en pantalla con filtros de acción, entidad y fechas) | Media | hecho parcial (IMPLEMENTADO y PROBADO con fetch simulado; sin filtros de actor ni de entidad en pantalla; detalle mostrado sin redacción adicional) | Verificación con backend lab | `features/admin/pages/AuditPage.tsx` | `admin.test.tsx`; `RolesAuditoriaIT` (backend) |
| Políticas e integraciones (pantallas) | Baja | pendiente (sin diseño) | Alcance | — | — |
| Asistente de IA (pantalla) | Baja | hecho parcial (IMPLEMENTADO y PROBADO con API simulada, 2026-11-10: asistente por reglas en el panel del detalle de incidente; sin navegador) | Playwright y revisión visual (V19) | `frontend/src/features/ia` | `ia.test.tsx` (9); `docs/arquitectura/GUIA_COMPLETA_MODULO_IA.md` |
| Calidad: contraste automatizado, axe, E2E Playwright, paridad es/en en ejecución, CSP, code splitting (bundle 615.20 kB, comunicado 2026-11-09), limpieza de claves i18n sin uso | Media | pendiente | Herramientas de prueba | `frontend/` | `GUIA_COMPLETA_FRONTEND.md` §21 |
| Pruebas de usabilidad con usuarios reales de PYMES | Alta | pendiente (Etapa 3); guion y SUS preparados en `docs/despliegue/GUIA_EVALUADORES.md`, **sin respuestas** (P6) | Usuarios y guion de tareas (ver §6) | — | — |

## 3. Integraciones

| Actividad | Prioridad | Estado | Dependencia | Módulo | Evidencia |
|---|---|---|---|---|---|
| Fuentes de integración: configuración (C1) | Alta | hecho parcial (IMPLEMENTADO y PROBADO automatizado, 2026-11-09: alta, consulta, edición, activación y desactivación de fuentes CORREO, WAZUH y API; no recibe ni consulta señales) | Decisión de SSRF antes de C4 (commit de C1 hecho: `a22be65`) | `integraciones` | `FuentesIT` (7), `FuenteValidadorTest` (9, recuento estático de 2026-11-10); `docs/arquitectura/GUIA_COMPLETA_MODULO_INTEGRACIONES.md` |
| Ingesta de señales: núcleo de servicio (C2) | Alta | hecho parcial (IMPLEMENTADO y PROBADO a nivel de servicio, 2026-11-09: normalización, deduplicación, ingesta parcial e idempotencia de lote; **sin HTTP**; commit `70d8cff`) | Credenciales de máquina (fila siguiente) para el endpoint | `integraciones` | `IngestaIT` (13), `NormalizadorSenalTest` (5), `ClavesSecretasTest` (2), `FuenteServiceTest` (5); `GUIA_COMPLETA_MODULO_INTEGRACIONES.md` §17; D-C2-02 a D-C2-04 |
| Credenciales de máquina por fuente (D-C2-01, opción C) | Alta | DISEÑADO y **pendiente de decisión de migración**: SQL en `backend/sql/propuestas/` sin aplicar; probado solo en base temporal (`PropuestaCredencialesFuenteIT`, 3) | Aprobación expresa; respaldo verificable; aplicar a `Incidesec_test` (no a `incidesec_dev`); actualizar `privilegios_minimos_aplicacion.sql` (sin DELETE); decidir Flyway según `ESTRATEGIA_FLYWAY.md` | `integraciones` | `PropuestaCredencialesFuenteIT` | `docs/md_desactualizados/arquitectura/PROPUESTA_CREDENCIALES_FUENTE.md`; D-C2-01 |
| Endpoint HTTP de ingesta y autenticación del colector (C2) | Alta | **BLOQUEADO**: no se implementa hasta aprobar la migración de credenciales y la capa de verificación | Fila anterior | — | — | — |
| Bandeja de señales (C5): listado con filtros, detalle, revisión con motivo, descarte, falso positivo, reabrir y asociación a incidentes | Alta | hecho: IMPLEMENTADO y PROBADO por HTTP simulado (`SenalesIT` 13 tras los ajustes, comunicado 2026-11-10); **NO VALIDADO** (sin navegador ni datos reales). Ajustes sin commit al redactar | Concesión de `SENALES_*` (fila posterior) | `senales` | `SenalesIT`; `docs/arquitectura/GUIA_COMPLETA_MODULO_SENALES.md`; `docs/pruebas/2026-11-10/INFORME_CIERRE_MFA_LAB_Y_C6.md` |
| Decisión M2 de C5: contenido de la señal visible a `SENALES_LEER` | Alta | **hecho 2026-11-10** (decisión del estudiante): permiso `SENALES_LEER_CONTENIDO` y proyección explícita en camelCase (D-C5-10). Pendiente: concederlo en bases (fila de concesión) | — | `senales` | `GUIA_COMPLETA_MODULO_SENALES.md` §9 y §14 |
| Desasociación de señales (M3 de C5) | Media | **hecho 2026-11-10** (decisión del estudiante): `POST .../desasociar` con motivo, auditoría `SENAL_DESASOCIADA` y vuelta a `PENDIENTE` si no quedan asociaciones (D-C5-11; estado corregido por D-C5-12) | — | `incidente_senal` | `GUIA_COMPLETA_MODULO_SENALES.md` §8.6 |
| Concesión de `FUENTES_*` y `SENALES_*` a los ADMIN de bases existentes | Alta | **preparada**: `backend/sql/propuestas/conceder_permisos_fuentes.sql` concede 6 permisos (incluye `SENALES_LEER_CONTENIDO`). **No ejecutada**. `permisos` tiene 26 filas en `Incidesec_test` (las pruebas de integración insertan los permisos faltantes); verificar por SELECT antes de ejecutar, sin asumir 25 | Autorización explícita; respaldo verificable de `Incidesec_test` | `backend/sql/propuestas/` | `PROCEDIMIENTO_CONCEDER_PERMISOS_FUENTES.md` |
| Habilitar TOTP permitido en la política de A (vía preferida: `/seguridad` como ADMIN de A, sin SQL) | Alta | **pendiente de la prueba manual** (guía §4.1). Permisos `SEGURIDAD_*` de A y B verificados por SELECT (2026-11-10): discrepancia cerrada (D-MFA-LAB-07). Sin `mfaObligatorio` | Servidor `lab` arrancado con `-Totp` | `frontend/src/features/seguridad/components/MfaTab.tsx` | `docs/pruebas/GUIA_PRUEBA_MFA_LABORATORIO.md` §4.1 |
| Alternativa por SQL para habilitar TOTP en A y B (`habilitar_totp_laboratorio.sql`) | Baja | **preparada, NO ejecutada**. Solo si se descarta la vía de `/seguridad`. B se omite sin fila de política. Requiere detener el servidor, respaldo y autorización | Autorización; respaldo | `backend/sql/propuestas/` | `PROCEDIMIENTO_HABILITAR_TOTP_LABORATORIO.md` |
| Hallazgos abiertos de la auditoría del bloque MFA y C6 (2026-11-10) | Alta | **abiertos**: canario de la clave TOTP al arrancar (cambiar `INCIDESEC_MFA_TOTP_KEY` invalida TOTP con 401 y solo deja log; el auditor citó `INCIDESEC_TEST_TOTP_KEY`, POR VERIFICAR); `MfaService.confirmarTotp` 500 si el secreto pendiente es ilegible; autorización de vincular señales (decisión: `INCIDENTES_EDITAR` o `SEGUIMIENTO`); hash del destinatario sin contenido (decisión); accesibilidad de la UI (botones sin nombre de fila, foco al cerrar diálogos; no verificado en navegador); aviso de éxito persistente; `FUENTE_INCOMPLETA` sin motivos; faltan pruebas de UI de desasociar y de edición de fuente; STARTTLS sin SMTPS 465 y sin verificación de identidad sobre STARTTLS comprobada | Decisión del estudiante para la autorización; resto a corregir | `seguridad/mfa`, `senales`, `frontend` | `INFORME_CIERRE_MFA_LAB_Y_C6.md` §6 |
| Prueba manual del MFA TOTP de laboratorio | Alta | **preparada, NO ejecutada**: guía con 30 pasos (M-00 a M-29; M-00 es la habilitación en `/seguridad`) y plantilla de evidencia | Habilitación de TOTP; el estudiante ejecuta | `seguridad/mfa` | `docs/pruebas/GUIA_PRUEBA_MFA_LABORATORIO.md`; `docs/pruebas/plantillas/EVIDENCIA_MFA_3_6.md` |
| Ajuste de D-C1-01: actualizar fuente sin referencia de secreto | Baja | hecho; sin prueba específica (cubierto solo de forma indirecta por `FuentesIT`) | Añadir un test de integración específico | `integraciones/servicio/FuenteService` | D-C1-01 |
| Propuesta V5 `agentes_wazuh` (registro de agentes Wazuh por organización y fuente) | Media | DISEÑADO y PROBADO solo en base temporal (`AgentesWazuhMigracionIT` 7, comunicado); **NO APLICADO**. Pendiente: corregir D1 (un `APROBADO` puede retroceder sin trigger), decidir doble control (D2), decidir Flyway y el orden con V4 | Autorización expresa y respaldo de `Incidesec_test`; decisión sobre V4 (opción A o C) | `integraciones` (propuesta) | `AgentesWazuhMigracionIT`; `docs/md_desactualizados/arquitectura/PROPUESTA_AGENTES_WAZUH_V5.md` |
| Capa de aplicación de agentes Wazuh (servicio, API y permisos `AGENTES_*`) | Media | pendiente (sin código) | V5 aplicada y corregida | — | `docs/md_desactualizados/arquitectura/PROPUESTA_AGENTES_WAZUH_V5.md` §12 |
| Frontend de la bandeja de señales y de fuentes (C6) | Media | **hecho con API simulada** (`senales.test.tsx` 10, `fuentes.test.tsx` 5; 2026-11-10). **Pendiente**: revisión en navegador, E2E (sin Playwright; decisión de dependencia) y contraste | Decisión sobre Playwright | `frontend/src/features/senales`, `frontend/src/features/fuentes` | `docs/arquitectura/GUIA_FRONTEND_SENALES_FUENTES.md` |
| Base de IA (`ia/`, `docs/ia/`): decisiones académicas del estudiante | Crítica | propuesta, pendiente de confirmación del estudiante: taxonomía (`TAXONOMIA_PROPUESTA.md`), umbral de abstención (val), representación de la abstención en BD (resuelta sin DDL en `salida`; E-12 pendiente), juicios de relevancia, justificación de FastAPI (E-08) y permisos `IA_*` (E-09) | Decisión del estudiante y tutor | `ia/`, `docs/ia/` | `docs/ia/DISENO_COMPONENTE_IA.md` §1 y §6 |
| Política opcional de doble control para agentes Wazuh | Baja | decidida como **opcional y futura**, no obligatoria (D-V5-06). No se implementa | Solo si el estudiante la pide para una organización concreta | `integraciones` (V5 propuesta) | `docs/md_desactualizados/arquitectura/PROPUESTA_AGENTES_WAZUH_V5.md` §10 |
| Colección Postman y prueba en navegador de la ingesta | Media | pendiente (sin endpoint; no hay nada que probar por HTTP) | Endpoint de ingesta | — | — | — |
| Ingesta de Wazuh (C4) y alcance de C5 (C4 incluye la petición saliente a `endpointPublico` con protección SSRF) | Media | preparación implementada, commit `46c7838` (`WazuhNormalizador`, `DestinoSaliente` y sus pruebas unitarias; guía §19; análisis `docs/md_desactualizados/arquitectura/ANALISIS_AGENTES_WAZUH.md`). Pendiente: cliente HTTP, persistencia y endpoint. Alcance de C5 POR VERIFICAR | C2 y decisión de SSRF | — | — | — |
| Gateway SMTP entrante (Postfix y Rspamd Milter) | Media | pendiente: el adaptador de servicio existe (C3), pero no hay gateway ni conexión real | Infraestructura de correo, DNS/MX; decisión del usuario | — | `REFERENCIA_ACADEMICA_INCIDESEC.md` §3 |
| Validación del adaptador de correo con Postfix y Rspamd reales en laboratorio (C3) | Alta | pendiente (requiere infraestructura de laboratorio; sin ella C3 no pasa a VALIDADO) | Gateway (fila anterior); infraestructura | — | — |
| Aprobación de los procedimientos V4 y `FUENTES_*` (opción A o C; respaldo verificable de `Incidesec_test`; `conceder_permisos_fuentes.sql`) | Alta | pendiente de decisión del usuario. Procedimientos preparados y no ejecutados | Autorización explícita; respaldo fuera del repositorio; backend y pruebas detenidos | `integraciones`, `backend/sql` | `docs/md_desactualizados/arquitectura/PROCEDIMIENTO_APLICAR_V4_CREDENCIALES.md`; `PROCEDIMIENTO_CONCEDER_PERMISOS_FUENTES.md` |
| DNS y registros MX para el correo corporativo | Media | pendiente | Dominio y servidor | — | — |
| Correo saliente (SMTP) para el MFA | Media | hecho parcial (GreenMail local; sin entrega a buzón real) | Activar MFA (§1) | `seguridad/mfa` | `SmtpMfaMailerTest` (2) |
| Normalización y asociación de señales con incidentes (`incidente_senal`) | Baja | hecho parcial: asociación y revisión en la bandeja de C5 (IMPLEMENTADO y PROBADO por HTTP simulado, 2026-11-10; NO VALIDADO); sin normalización adicional | Decisiones M2 y M3 de C5 | `senales` | `SenalesIT` (11); `docs/arquitectura/GUIA_COMPLETA_MODULO_SENALES.md` |
| Integración Wazuh (alertas de equipos Windows, incluye Defender) | Baja | pendiente (sin conexión; solo el normalizador de la preparación de C4, commit `46c7838`) | Instalación de Wazuh en laboratorio | — | `MATRIZ_TRAZABILIDAD` (alertas de Wazuh) |
| Servicio de IA en Python/FastAPI: clasificación textual, similitud y resumen | Baja | hecho parcial: IMPLEMENTADO y PROBADO (servicio en loopback, contrato v1, `IaPythonRealIT` 5/5; 2026-11-10); clasificación NO DISPONIBLE sin modelo validado | Aprobación académica del servicio (E-08) y de un modelo validado | `ia/servicio/app.py`, `backend/.../ia` | `docs/arquitectura/GUIA_COMPLETA_MODULO_IA.md` |
| Dataset reproducible para el servicio de IA | Baja | pendiente (el pipeline reproducible existe; falta un corpus aprobado en español) | Etiquetas humanas y corpus aprobado (E-13; C-02) | — | `docs/ia/AUDITORIA_CIENTIFICA_IA.md` §2 |
| Políticas de correo (reglas de entrada) | Baja | pendiente | Gateway | — | — |

## 4. Pruebas

| Actividad | Prioridad | Estado | Dependencia | Módulo | Evidencia |
|---|---|---|---|---|---|
| Integración de fuentes (`FuentesIT`, 7) y suite completa (`mvn -B -ntp verify -Pintegracion`, `Incidesec_test`) | Alta | hecho (248 ejecutadas, 0 fallos, 2026-11-09; incluye `FuentesIT` 7/7, `EmpaquetadoIT` 3/3 y `FlywayMigracionesIT` 5/5) | — | backend | `docs/pruebas/2026-11-09/INFORME_CIERRE_HITO_C1_FUENTES.md` |
| Unitarias backend (`mvn -B -ntp test`) | Alta | hecho (173 ejecutadas tras `7cc94c5`, 0 fallos, 2026-11-09; 171 antes de ese commit; 157 en el hito de organización y 151 el 2026-11-08) | — | backend | `docs/pruebas/2026-11-09/INFORME_EVIDENCIAS_Y_SANEADO_LOGOS.md` §3.1 |
| Integración de evidencias (`EvidenciasIT`, 14) y de organización (`OrganizacionIT`, 15) y suite de integración (`mvn -B -ntp verify -Pintegracion`, `Incidesec_test`) | Alta | hecho (154 ejecutadas, 0 fallos, 2026-11-09; 139 en el hito de organización y 125 el 2026-11-08) | — | backend | `docs/pruebas/2026-11-09/INFORME_EVIDENCIAS_Y_SANEADO_LOGOS.md` §3.2 |
| Unitarias backend antiguas (`mvn -B -ntp test`, 2026-11-08) | Alta | hecho (151 ejecutadas, 0 fallos, 2026-11-08) | — | backend | `docs/pruebas/2026-11-08/reportes/cierre-riesgos/consola/unit-mvn-test.txt` |
| Integración backend (`mvn -B -ntp verify -Pintegracion`, `Incidesec_test`) | Alta | hecho (125 ejecutadas, 0 fallos, 2026-11-08) | — | backend | `docs/pruebas/2026-11-08/reportes/cierre-riesgos/consola/integracion-completa.txt` |
| Empaquetado y arranque del JAR (`EmpaquetadoIT` 3 pruebas; `probar-arranque.ps1`; arranque de `lab`) | Alta | hecho (2026-11-09: ARRANQUE VERIFICADO; `EmpaquetadoIT` 2/2 en el informe previo a `e95dea6` y 3 en la versión final comunicada). Pendiente: arranque de `dev` y login real contra el servidor | — | `backend/scripts/`, `EmpaquetadoIT.java` | `docs/pruebas/2026-11-09/INFORME_EMPAQUETADO_Y_ARRANQUE.md`; `ESTADO_ACTUAL` §5 |
| Regresión completa tras los cambios del frontend | Alta | pendiente (los cambios son solo de frontend; reejecutar la suite backend si cambia código Java) | — | backend | — |
| Frontend: pruebas de componente y unitarias (`pnpm test`) | Alta | hecho (166 pruebas en 10 archivos, todas pasan, 2026-11-09, hito RBAC y riesgos UI; comunicado por el agente principal, informe POR VERIFICAR. Antes: 135 pruebas en 8 archivos, todas pasan, 2026-11-09; incluye `evidencias.test.tsx` 17; `tsc -b`, `lint` y `build` sin errores). Antes: 118 en 7 archivos | — | `frontend/` | `docs/pruebas/2026-11-09/INFORME_EVIDENCIAS_Y_SANEADO_LOGOS.md` §3.3 |
| Evidencias: pruebas de extremo a extremo HTTP (alta, descarga, estado) y manual en navegador | Alta | pendiente (solo automatizadas; sin HTTP real ni Postman) | Backend `lab` con `INCIDESEC_EVIDENCIAS_DIR`; O02 | `backend/`, `frontend/` | `docs/pruebas/GUIA_PRUEBA_MANUAL_NAVEGADOR.md` |
| Frontend: análisis de tipos, lint y build (`tsc -b`, `eslint .`, `pnpm build`) | Alta | hecho (sin errores; bundle 578.6 kB) | — | `frontend/` | `INFORME_FRONTEND_HITO1.md` |
| Pruebas de integración de la interfaz con backend real (login exitoso, incidentes) | Alta | pendiente | Credenciales de laboratorio; cuenta con permisos | `frontend/` + backend lab | — |
| HTTP real del módulo de incidentes | Alta | pendiente | Re-bootstrap | `incidentes` | `ESTADO_ACTUAL` §11 |
| Colección Postman: `8b` (incidentes), `8c` (acciones), `8d` (riesgos) | Alta | pendiente (no ejecutada) | Reimportar colección; re-bootstrap; modelo vigente para `8d` | `backend/postman/` | `docs/pruebas/GUIA_POSTMAN_WINDOWS.md` §5.1 |
| E2E (Playwright) del flujo login → incidentes → estado | Media | hecho parcial (2026-11-11: `real.spec.ts` 10/10 y humo 4/4 en Chromium contra `lab`; MFA E2E no ejecutado) | MFA real con cuenta de `Incidesec_test` (P7) | `frontend/e2e/` | `docs/pruebas/GUIA_E2E_PLAYWRIGHT.md` |
| Usabilidad con usuarios reales (Etapa 3) | Alta | pendiente | Usuarios, guion y registro de resultados | — | — |
| Accesibilidad automatizada (axe) y contraste (WCAG AA) | Media | pendiente (contraste calculado a mano por el auditor) | Herramienta | `frontend/`, `styles/tokens.css` | `GUIA_COMPLETA_FRONTEND.md` §21 |
| Seguridad: pruebas HTTP de aislamiento en incidentes y riesgos | Alta | pendiente | Re-bootstrap; dos organizaciones de laboratorio | `incidentes`, `riesgos` | `MATRIZ_TRAZABILIDAD` (RNF-01) |
| Rendimiento y carga | Baja | hecho parcial (2026-11-11: carga acotada de laboratorio, 0 errores; sin VPS) | Capacidad de VPS (P5) | `backend/scripts/prueba-carga.py` | `INFORME_HITO_P_STAGING_E2E.md` §3 |
| Concurrencia (evaluación de riesgo, altas simultáneas) | Media | pendiente | — | `riesgos`, `incidentes` | `DECISIONES_TECNICAS` D28, D36 |

## 5. Documentación

| Actividad | Prioridad | Estado | Dependencia | Módulo | Evidencia |
|---|---|---|---|---|---|
| Estado vigente (`ESTADO_ACTUAL.md`) con el hito de frontend | Alta | hecho | — | `docs/estado/` | Este hito |
| Decisiones técnicas del frontend (D42 a D56), de organización (D57 a D66) y de evidencias y saneado (D67 a D75) | Alta | hecho | — | `docs/estado/DECISIONES_TECNICAS.md` | D56 resuelta por D65 (`CLAUDE.md` actualizado en `b5e6436`); D54 y D59 marcadas como superadas (D57–D61; D73); D67 a D75 añadidas en el hito de evidencias |
| Guía del módulo de evidencias (`GUIA_COMPLETA_MODULO_EVIDENCIAS.md`) con la plantilla | Alta | hecho (2026-11-09; estado real: implementado y probado, no validado) | Revisión académica (§6) | `docs/arquitectura/` | Este hito |
| Guía del módulo de organización (`GUIA_COMPLETA_MODULO_ORGANIZACION.md`) y corrección de la guía del frontend (§17.6 sustituido por el estado real) | Alta | hecho | — | `docs/arquitectura/` | Este hito (diagramas PlantUML de componentes, PUT, subida de logotipo y carga de identidad) |
| Guía del frontend con diagramas (selectores, administración, contrato propuesto de personalización) | Alta | hecho | — | `docs/arquitectura/GUIA_COMPLETA_FRONTEND.md` | Este hito |
| Informe de pruebas del hito de administración y controles en `docs/pruebas/2026-11-08/` | Alta | pendiente (no creado; el principal decide) | Recuento exacto de `pnpm test` | `docs/pruebas/2026-11-08/` | — |
| Guía completa del frontend y guía de autenticación | Alta | hecho | — | `docs/arquitectura/GUIA_COMPLETA_FRONTEND.md`, `GUIA_FRONTEND_AUTENTICACION.md` | Este hito |
| `frontend/README.md` con instrucciones reales | Media | hecho | — | `frontend/` | Este hito |
| Matriz de trazabilidad con RNF-07 y RNF-08 (IDs propuestos) y cobertura del frontend | Alta | hecho parcial (IDs por confirmar en el documento académico) | Revisión académica (§6) | `docs/academico/MATRIZ_TRAZABILIDAD.md` | Este hito |
| Guía de módulo de correo (gateway) con la plantilla | Baja | pendiente | Módulo implementado | — | `docs/arquitectura/PLANTILLA_GUIA_MODULO.md` |
| Guías de Wazuh y reportes con la plantilla (la guía de IA se hizo el 2026-11-10: `GUIA_COMPLETA_MODULO_IA.md`) | Baja | pendiente | Módulos implementados | — | `PLANTILLA_GUIA_MODULO.md` |
| Colección Postman sincronizada con el backend (reimportar en Postman) | Alta | pendiente | Ejecución de `8b`/`8c`/`8d` | `backend/postman/` | `docs/pruebas/GUIA_POSTMAN_WINDOWS.md` |
| Nota sobre dominios de laboratorio en la guía de Postman (`lab-a` frente a `lab-brian-a`) | Media | hecho parcial (nota añadida; valores no cambiados: POR VERIFICAR) | Confirmación del usuario | `docs/pruebas/GUIA_POSTMAN_WINDOWS.md` | Este hito |
| Diagramas UML/C4 con estructuras antiguas | Alta | pendiente | Revisión académica (§6) | Documento de grado (ubicación de los diagramas: POR VERIFICAR; no están en el repositorio) | — |
| Confirmar que el agente `documentador-incidesec` se invoca por nombre en una sesión nueva | Baja | pendiente | Nueva sesión | `.claude/agents/` | `ESTADO_ACTUAL` §9 |
| Registrar el hash del commit del hito de frontend | Alta | pendiente | Commit aprobado por el usuario | Git | `ESTADO_ACTUAL` §9 |

## 6. Documento académico

| Actividad | Prioridad | Estado | Dependencia | Módulo | Evidencia |
|---|---|---|---|---|---|
| Contrastar la redacción de RF-01 a RF-13 y de los RNF con las implementaciones | Alta | pendiente (el documento de 418 páginas no está en el repositorio) | Acceso al PDF por el usuario | `docs/academico/` | `REFERENCIA_ACADEMICA_INCIDESEC.md` §9 |
| Revisar diagramas UML/C4 con estructuras antiguas (capítulo 3.4) | Alta | pendiente | Revisión académica del 9-11 | Documento | `REFERENCIA_ACADEMICA_INCIDESEC.md` §8 |
| Evidencias para 3.6 (validación y pruebas): reportes de pruebas, Postman, usabilidad | Alta | parcial. Evidencia disponible: unitarias 173 (tras `7cc94c5`; 171 antes) y de integración 154 (`mvn`, 2026-11-09, `Incidesec_test`, 0 fallos según `INFORME_EVIDENCIAS_Y_SANEADO_LOGOS.md`; antes 157/139 y 151/125); HTTP real 23/23 de seguridad (2026-11-07); frontend con `fetch` simulado: 135 en 8 archivos (2026-11-09, todas pasan). Límites: sin usabilidad con usuarios, sin E2E, sin Postman ejecutada, sin HTTP real del frontend ni de incidentes, riesgos y evidencias | Pruebas pendientes (§4) | Documento | `INFORME_CIERRE_RIESGOS.md`; `INFORME_CIERRE_FINAL_SEGURIDAD.md`; `INFORME_FRONTEND_HITO1.md` |
| Costos (3.7) | Media | pendiente: no hay datos de costos en el repositorio y no se inventan | Datos del usuario | Documento | `REFERENCIA_ACADEMICA_INCIDESEC.md` §8 |
| Implementación real del prototipo (3.8): descripción, capturas y limitaciones | Alta | parcial: **descripción de implementación disponible** (login, layout, incidentes, administración, selectores, botón Volver; módulos de seguridad, incidentes y riesgos en backend). Capturas no existen. Limitaciones en `GUIA_COMPLETA_FRONTEND.md` §21 y `ESTADO_ACTUAL` §10 | Capturas del frontend con backend real; decisión sobre datos de demostración | Documento | `GUIA_COMPLETA_FRONTEND.md`; `GUIA_COMPLETA_MODULO_*.md` |
| Umbrales y criterios del modelo de riesgo con fundamentación | Alta | pendiente | Ver §1 | Documento y `docs/academico/PROPUESTA_MODELO_RIESGO.md` | — |
| Identificadores RF y RNF (RF-01 aparece para autenticación y MFA) | Alta | pendiente | Documento académico | `MATRIZ_TRAZABILIDAD` §3 | — |
| Requisitos adicionales pedidos por el usuario (modo oscuro, ES/EN): decidir si se incorporan al documento | Media | pendiente | Decisión del usuario | Documento | `MATRIZ_TRAZABILIDAD` (RNF-07, RNF-08) |
| Apartado 3.4.4 | Alta | pendiente: el contenido del apartado no consta en el repositorio (POR VERIFICAR qué debe cubrir) | Documento de grado | Documento | `REFERENCIA_ACADEMICA_INCIDESEC.md` §8 |
| Conclusiones | Alta | pendiente: depende de 3.6, 3.7 y de las observaciones 1, 5 y 7 de §9 | Documento de grado | Documento | — |

---

## 7. Revisión académica del 9 de noviembre de 2026

Qué se puede demostrar hoy con evidencia citada y qué no.

| Afirmación | ¿Demostrable hoy? | Evidencia o motivo |
|---|---|---|
| Autenticación con JWT, sesión revocable y aislamiento por organización (backend) | Sí | Informe 2026-11-07 (HTTP real 23/23); `SesionesIT`, `AdminIT` |
| Usuarios, roles y permisos con privilegios por operación | Sí | `AdminIT`, `PoliticaPrivilegiosIT` |
| Auditoría de acciones de seguridad (append-only) | Sí | `RolesAuditoriaIT`, `AuditoriaBootstrapIT` |
| Registro, estados e historial de incidentes en el backend | Sí, con pruebas automatizadas | `IncidentesIT` (16/16), `IncidenteServiceTest` (16) |
| Evaluación de riesgo y matriz 5×5 en el backend | Sí, con pruebas automatizadas; no con modelo aprobado | `RiesgosIT` (19/19), `RiesgoServiceTest` (13); umbrales sin aprobar |
| Interfaz de login con gestión segura del token y mensajes traducidos | Sí, con pruebas de componente | `auth.test.tsx` (27) con `fetch` simulado |
| Interfaz de incidentes (listado, registro, detalle, estado e historial) | Sí, con pruebas de componente | `incidents.test.tsx` (16) con `fetch` simulado |
| Evidencias de incidentes: subida, descarga con verificación de SHA-256, estado de conservación (backend y panel) | Sí, con pruebas automatizadas (`EvidenciasIT` 14, unitarias 8, `evidencias.test.tsx` 17); **no con HTTP real ni en navegador** | `docs/arquitectura/GUIA_COMPLETA_MODULO_EVIDENCIAS.md` |
| Configuración de organización y logotipo privado (backend) | Sí, con pruebas de integración; sin HTTP real ni validación | `OrganizacionIT` (15), `LogoValidadorTest` (5), `LogoSanitizadorTest` (5), `LogoAlmacenTest` (2); `GUIA_COMPLETA_MODULO_ORGANIZACION.md` |
| Identidad visual por organización (frontend: colores con contraste AA, idioma y tema predeterminados) | Sí, con pruebas de componente | `organizacion.test.tsx` (28) con `fetch` simulado |
| Idioma ES/EN y modo oscuro | Sí, con pruebas de componente | `prefs.test.tsx` (11) |
| Login exitoso y navegación con datos reales en una demostración | **No comprobado** | Requiere credenciales de laboratorio que el agente no verificó; hacerlo antes del 9-11 o describirlo como pendiente |
| Pruebas de usabilidad con usuarios de PYMES | **No** | No existen; sin usuarios ni resultados |
| Evaluación de riesgo en la interfaz | **Sí, sin validar** (2026-11-09: pantalla `/riesgos`, PROBADA con `fetch` simulado) | Modelo 5×5 no cargado; sin navegador; no presenta ningún modelo como aprobado |
| Matriz de riesgo con umbrales aprobados | **No** | Pendiente de fundamentación y aprobación |
| MFA (TOTP y correo) en funcionamiento | **No demostrable en navegador ni en producción** | Implementado y probado automáticamente (2026-11-09); apagado (`totp-disponible=false`); correo bloqueado para producción; MFA obligatorio no activado (D108) |
| Correo entrante (Postfix/Rspamd), Wazuh, reportes, procedencia de evidencias (IA: implementada y probada el 2026-11-10; ver su fila) | **No** | Sin código (procedencia: no existe en el esquema) |
| Migraciones versionadas con Flyway (sobre el esquema de BD) | **No** (preparadas y probadas solo en bases temporales; no adoptadas en `Incidesec_test` ni en `incidesec_dev`) | `docs/arquitectura/ESTRATEGIA_FLYWAY.md` |
| Costos del proyecto (3.7) | **No** | Sin datos en el repositorio |
| Capturas de pantalla del prototipo | **No** | No se han generado |
| Colección Postman ejecutada | **No** | Pendiente de reimportar y ejecutar |

Decisiones que el usuario debe tomar antes del 9-11 (las que bloquean la demostración):
1. Autorizar el re-bootstrap en `Incidesec_test` (`.\scripts\iniciar.cmd lab -Bootstrap`) para que los ADMIN tengan `INCIDENTES_*` y `RIESGOS_*`.
2. Confirmar la base permitida del bootstrap (hallazgo H1).
3. Decidir si el MFA se activa tras la validación manual (A9 implementado y probado automáticamente; MFA obligatorio NO activado; correo bloqueado para producción). La migración V36 ya está aplicada en `Incidesec_test`; V35 es obsoleta.
4. Decidir si se muestran o no los módulos "en desarrollo" en la demostración.
5. Aportar el documento académico o confirmar la redacción de RF-01 a RF-13 y de los RNF.

## 8. Mantenimiento de este plan

- Se actualiza al cerrar cada hito, junto con `ESTADO_ACTUAL.md`.
- Una actividad solo pasa a `hecho` con evidencia citada (informe con fecha, fichero o ejecución real).
- No se añaden porcentajes de avance sin definir antes el criterio.

---

## 9. Observaciones de la relatora (7)

Estado según evidencia del repositorio, no según documentos escritos. Los textos de las observaciones no constan en el repositorio: solo se registran título y prioridad indicados por el usuario.

| # | Observación | Prioridad | Estado según evidencia | Evidencia | Acción pendiente |
|---|---|---|---|---|---|
| 1 | Coherencia de alcance e implementación | Crítica | **Parcial.** Implementado en backend: identidad, usuarios, roles y auditoría (validado según informe 2026-11-07); incidentes y riesgos (probados, no validados). Implementado en frontend: login, incidentes, administración (probado con `fetch` simulado). **No implementado:** correo entrante, Wazuh, IA, reportes. Evidencias de incidentes: implementadas y probadas (2026-11-09), sin validar. La personalización por organización está implementada y probada (2026-11-09), sin validar | `docs/academico/MATRIZ_TRAZABILIDAD.md`; `ESTADO_ACTUAL` §4 | Ajustar el texto del documento a lo implementado o marcar explícitamente lo diseñado |
| 2 | Contextualización documental de MYPES y PYMES | Alta | **Pendiente.** El documento de grado no está en el repositorio; el contexto solo consta en `REFERENCIA_ACADEMICA_INCIDESEC.md` §1 | `docs/academico/REFERENCIA_ACADEMICA_INCIDESEC.md` §1, §9 | Aportar el texto del capítulo de contexto y contrastarlo con el repositorio |
| 3 | Integración de correo y Wazuh | Crítica | **Pendiente.** Sin código del gateway (Postfix y Rspamd). Wazuh: solo normalizador y validador de destinos de la preparación de C4 (sin commit, sin conexión). Tablas `senales`, `senales_correo`, `senales_wazuh` solo en el esquema. El SMTP del código es saliente y solo para MFA (probado con GreenMail; sin entrega a buzón real) | `ESTADO_ACTUAL` §4; `MATRIZ_TRAZABILIDAD` (señales, Wazuh) | Decidir si se implementa en el plazo o se presenta como diseño; preparar infraestructura de laboratorio |
| 4 | Metodología y evidencia de validación | Alta | **Parcial.** Hay pruebas automatizadas (backend: 173 unitarias (tras `7cc94c5`) y 159 de integración (154 más `RbacModulosNuevosIT` 5), 0 fallos el 2026-11-09 (comunicado; informe POR VERIFICAR); frontend: 166 pruebas con `fetch` simulado (10 archivos), todas pasan, 2026-11-09). Faltan: usabilidad con usuarios, E2E, HTTP real de incidentes y riesgos, ejecución de Postman, validación de umbrales | §4 y §5 de este plan; `ESTADO_ACTUAL` §5 | Ejecutar y registrar la usabilidad (Etapa 3), Postman `8b`, `8c`, `8d`, y pruebas HTTP reales |
| 5 | Fundamentación y evaluación de IA | Crítica | **Parcial.** Base reproducible escrita en `ia/` y diseño en `docs/ia/`, pruebas de lógica e integración ejecutadas el 2026-11-10 (78 Python; `IaIT` 13/13; `IaPythonRealIT` 5/5), con datos sintéticos. No hay modelo entrenado con etiquetas humanas, dataset real ni métricas científicas. Lo que falta lo aporta el estudiante (`docs/ia/ESTADO_IA.md`). La metodología menciona "evaluación específica de IA" sin evidencia | `REFERENCIA_ACADEMICA_INCIDESEC.md` §3, §5 | Definir alcance mínimo, dataset y métricas antes de implementar; no declarar resultados |
| 6 | Evaluación y priorización de riesgos | Alta | **Parcial.** RF-07 y RF-08 implementados y probados en backend (`RiesgoServiceTest` 13, `RiesgosIT` 19), sin modelo aprobado cargado ni pantalla. Pendiente: fundamentación de la matriz con referencia a ISO 31000:2018 e IEC 31010:2019 (como marco de principios y técnicas; las normas no fijan umbrales); umbrales 1–4, 5–9, 10–16 y 17–25 sin aprobar; examen de combinaciones de impacto severo; diferencia entre riesgo inherente y residual (el código no implementa dos evaluaciones); escenarios (E07) | `REFERENCIA_ACADEMICA_INCIDESEC.md` §7; `MATRIZ_TRAZABILIDAD` §1 | Aprobar criterios y umbrales con fundamentación; decidir el tratamiento de inherente frente a residual |
| 7 | Seguridad y tratamiento de evidencias | Crítica | **Parcial.** Seguridad de identidad validada según informe 2026-11-07 (sesión opaca en cookie HttpOnly con revalidación en BD, sesión revocable, aislamiento por organización, auditoría append-only, límite de intentos en memoria; el informe de 2026-11-07 valida el JWT anterior, ya retirado). MFA (TOTP y correo) implementado y probado automáticamente el 2026-11-09, apagado y sin validación manual (V36 aplicada solo en `Incidesec_test`). **Evidencias: implementadas y probadas automáticamente (2026-11-09), NO validadas** (almacenamiento privado fuera de BD, SHA-256 verificado al descargar, descargas auditadas; sin HTTP real ni navegador). Brecha: la procedencia u origen no existe en el esquema. Detalle de auditoría: el único escritor admite motivos literales (`AuditoriaService.json`), no verificado sobre filas reales. Límites: `TRUNCATE` sin cubrir y limitador de una instancia | `docs/pruebas/2026-11-07/INFORME_CIERRE_FINAL_SEGURIDAD.md`; `GUIA_COMPLETA_MODULO_SEGURIDAD.md` §K | Prueba manual y HTTP real de evidencias; decidir procedencia u origen (propuesta de esquema solo con aprobación); añadir la carpeta Postman; corregir el MFA (A9) y aprobar privilegios mínimos con respaldo |

### 9.1 Apartados académicos a completar

| Apartado | Estado según evidencia | Evidencia disponible |
|---|---|---|
| 3.4.4 | Pendiente: contenido no consta en el repositorio (POR VERIFICAR) | — |
| 3.6 Validación y pruebas | Parcial, con límites (ver fila de §6) | Unitarias 173 y de integración 159 (154 más `RbacModulosNuevosIT` 5; comunicado, 0 fallos; 173 tras `7cc94c5`); HTTP real 23/23 de seguridad (2026-11-07); frontend 135 con `fetch` simulado (2026-11-09, todas pasan) |
| 3.7 Costos | Pendiente; no hay datos de costos en el repositorio y no se inventan | — |
| 3.8 Desarrollo del prototipo | Descripción de implementación disponible; capturas pendientes | `GUIA_COMPLETA_FRONTEND.md`; guías de módulos de seguridad, incidentes y riesgos |
| Conclusiones | Pendiente; depende de 3.6, 3.7 y de las observaciones 1, 5 y 7 | — |
