# 03 — Estado y decisiones vigentes de IncideSec

Fecha de corte: **2026-11-19**. Rama `feat/gateway-smtp-control`, HEAD `2fd509b` (2026-11-18 01:04 −04:00). Fuente principal: `docs/estado/` (ver la cobertura de lectura en `05_TRAZABILIDAD_DOCUMENTAL_ESTADO.md`). Cada afirmación se contrastó con el código cuando fue posible; si no, queda marcada.

## 1. Escala de estados usada en este documento

| Estado | Significado |
|---|---|
| **Diseñado** | Especificado en un documento; no necesariamente programado. |
| **Implementado** | Existe código funcional aparente en el repositorio. |
| **Probado con mocks** | Pruebas contra dobles (MockMvc, API simulada en Vitest, GreenMail, simulador HTTPS de Wazuh, Postfix simulado). |
| **Probado automáticamente** | Pruebas ejecutadas con cifras registradas en un informe o en `ESTADO_ACTUAL.md`. |
| **Validado con infraestructura real** | Comprobado contra servicios externos reales (VM, Wazuh real, Postfix real, buzón real). |
| **Pendiente** | Falta implementación o validación. |
| **No determinado** | No hay evidencia suficiente en el repositorio. |

Regla del propio proyecto (`ESTADO_ACTUAL.md`, línea 6): «VALIDADO solo aparece donde hay un informe con una ejecución real citada».

## 2. Fotografía del estado vigente (bloque §0.S20, 2026-11-18)

El bloque que manda en `docs/estado/ESTADO_ACTUAL.md` es **§0.S20 (liberación directa V9 y servicio de ÓRDENES)**, seguido de §0.S19 a §0.S13 para el gateway.

### 2.1 Últimos cambios implementados

- **V9: liberación directa de correo.** Una persona con `CORREO_LIBERAR_DIRECTO` puede liberar sin la aprobación de otra persona. Solo ocurre si la organización está en modo `DIRECTA`, el puntaje de Rspamd no supera el tope y el correo sigue retenido. El modo por defecto es `DOBLE` (cuatro ojos).
- **Backend:** `OrdenCorreoService` (`solicitarLiberacion`, `directa`, `politicaLiberacion`, `fijarPolitica`), `OrdenCorreoRepositorio`, `OrdenCorreoController` (`GET` y `PUT /api/correo/liberacion/politica`).
- **Frontend:** `features/correo/components/PoliticaLiberacionPanel.tsx`, `pages/RetenidosPage.tsx` y `lib/faseLiberacion.ts`.
- **Gateway:** `gateway/scripts/activar-ordenes.sh` (temporizador permanente `incidesec-ordenes.timer`).
- **Despliegue:** `deploy/demo-windows/aplicar-v9-staging.ps1` (preparado, **no ejecutado**).

### 2.2 Pruebas del último hito (cifras de `ESTADO_ACTUAL.md` §0.S20; no reejecutadas en esta auditoría)

| Prueba | Resultado registrado |
|---|---|
| `mvn test` (unitarias) | 387, 0 fallos |
| `mvn verify -Pintegracion` | 445, 0 fallos (incluye `LiberacionDirectaIT` 8 y `EmpaquetadoIT` 3) |
| Frontend (`tsc`, `eslint`, Vitest) | sin errores; 371/371 |
| `probar-arranque.ps1` | ARRANQUE VERIFICADO |
| `reconstruir-bd.ps1 -SinJar` | 48 tablas, 569 columnas, 121 FK, 150 índices, 31 triggers, 12 funciones, 37 permisos |

### 2.3 Lo que sigue NO validado (según el propio estado)

- `activar-ordenes.sh` (solo `bash -n`).
- V9 en `incidesec_staging`: **no aplicada** (consulta de solo lectura del 2026-11-18).
- La ejecución real de una orden, la entrega real al buzón y la latencia de la liberación.
- El formato real de `postcat -q` y el reinicio de la VM con el temporizador.
- Newman (Postman automatizado) en la colección completa.

## 3. Estado por componente

| Componente | Estado vigente | Evidencia principal | Límite que no debe ocultarse |
|---|---|---|---|
| Autenticación, sesión opaca en cookie HttpOnly, CSRF propio | Implementado y probado automáticamente (MockMvc, HTTP real de Tomcat en `SesionHttpRealIT`) | `seguridad/seguridad/SesionCookieFilter`, `SesionAutenticador`; `ESTADO_ACTUAL.md` §4 | La «VALIDADO» de 2026-11-07 era del JWT anterior y no se traslada (§4, fila 2) |
| RBAC (37 permisos en `Permisos.java`) y aislamiento por organización | Implementado y probado automáticamente | 106 `@PreAuthorize` en el código; `AdminIT`, `PoliticaPrivilegiosIT`, `MultiempresaWazuhIT` | No validado en navegador con usuarios reales |
| MFA TOTP y OTP por correo | Implementado y probado (GreenMail, Mailpit, Playwright `mfa-totp.spec.ts` 4/4 con cuenta de prueba) | `seguridad/mfa/*` | Teléfono físico NO EJECUTADO; OTP a buzón externo NO VALIDADO |
| Incidentes | Implementado y probado | `IncidentesIT` 16 | Sin pantalla para editar ni para asignar responsable (los endpoints existen) |
| Riesgos 5×5 | Implementado y probado | `RiesgosIT` 19 | **Modelo no cargado** (409 `MODELO_NO_CONFIGURADO`); umbrales no aprobados; validación conceptual pendiente (`HANDOFF_OPUS.md` tarea 1) |
| Evidencias | Implementado y probado | `EvidenciasIT` 14 | Sin procedencia u origen en el esquema; sin borrado |
| Señales (bandeja) | Implementado y probado | `SenalesIT` | — |
| Wazuh (PULL desde el Indexer y el Manager) | Implementado y probado con un simulador HTTPS | `WazuhPullService`, `WazuhPullIT` | Ver §5: el piloto real figura como validado en un plan y como no ejecutado en el estado |
| Gateway SMTP: ingesta, políticas, órdenes y contenido | Implementado y probado con adaptador sintético | `integraciones/*Correo*`, `gateway/adaptador` | HOLD real validado en Azure por evidencia manual (§0.S10); flujo completo IncideSec → Postfix → buzón no validado en el repositorio |
| Clasificador TF-IDF + LinearSVC | Implementado (pipeline y servicio FastAPI) | `ia/incidesec_ia/entrenar.py`, `ia/servicio/app.py` | **No hay clasificador multiclase validado**: 0 etiquetas humanas; taxonomía v2 no aprobada |
| Nexo (Ollama + `qwen2.5:7b-instruct`) | Implementado y probado con Qwen real en pruebas de integración | `backend/.../ia/servicio/ChatService.java`, `ProveedorLlm`; `ChatEnVivoRealIT` | Evaluación humana de la calidad PENDIENTE |
| Notificaciones internas y aviso por correo | Implementado y probado; el correo está apagado por defecto | `notificaciones/*`, `NotificacionesIT` | Ningún correo real enviado (§0.S2) |
| Plataforma SUPERADMIN (V6) | Implementado y probado en bases temporales | `plataforma/*` | Apagada por defecto (`incidesec.plataforma.habilitada=false`) |
| Usabilidad con personas y carga | Pendiente | `ESTADO_ACTUAL.md` §0.00 | SUS sin respuestas; carga solo de 3 200 GET en laboratorio |
| Producción | **NO-GO** | `docs/despliegue/MATRIZ_GO_NOGO_PRODUCCION.md` | 6 bloqueantes (§0.S3) |

## 4. Decisiones vigentes más relevantes para la defensa

Registro completo: `docs/estado/DECISIONES_TECNICAS.md`. Tiene 320 líneas, una por decisión: D1 a D121 y luego los prefijos D-C*, D-IA-*, D-GW-*, D-DB-*, D-DEP-*, D-WZ-*, D-NOT-*, D-PLAT-*, D-SEC-*, D-BUILD-01, D-GIT-01, D-PROD-* y D-PLAN-01.

| Decisión | Contenido | Estado |
|---|---|---|
| D1 | **Monolito modular en capas** (web → servicio → repositorio/entidad), sin microservicios; justificación: alcance de proyecto de grado, menos complejidad operativa | Vigente |
| D3 y D-DB-53 | Cambios de esquema solo por script controlado, con aprobación y respaldo; Esquema Académico 1.0 como línea base con control de cambios | Vigente (conteo enmendado por D-DB-54 y D-DB-57) |
| D99 | La sesión opaca en cookie HttpOnly sustituye al JWT (commit `71b3363`) | Vigente |
| D-DB-54 | V8: `credenciales_fuente.ambito` y tabla `ordenes_correo` (48 tablas) | Aplicada en `Incidesec_test` |
| D-DB-55 | Reconstrucción completa y reproducible desde cero (`backend/scripts/reconstruir-bd.ps1`) | Verificada en base desechable |
| D-DB-56 | Carpeta SQL final de 48 tablas generada con `pg_dump --schema-only` | Implementada; **anterior a V9** (ver `02_BASE_DATOS_AUDITORIA_INICIAL.md` §4) |
| D-DB-57 | V9: CHECK de liberación directa y trigger de evidencia en `ordenes_correo` | Aplicada solo en `Incidesec_test` |
| D-GW-05 | IncideSec administra las políticas de correo y el gateway las «tira» (pull) | Implementada; no validada de extremo a extremo |
| D-GW-06 | Retención y liberación por órdenes que toma el gateway (H-13) | Implementada; no validada con Postfix real desde el repositorio |
| D-GW-07 | Credenciales técnicas del gateway separadas por función: INGESTA, POLITICAS y ORDENES | Implementada |
| D-GW-12 | IncideSec define las políticas; Lua solo las ejecuta; paridad Java-Lua con casos JSON compartidos | Implementada; Lua no validado en Rspamd tras la corrección |
| D-GW-13 | Service Token de Cloudflare Access opcional en el adaptador | Implementada; no validada contra Cloudflare |
| D-GW-14 | El contenido de un correo retenido solo vive en memoria (90 s y 5 min), nunca en PostgreSQL | Implementada |
| D-GW-15, D-GW-16, D-GW-17 | Liberación directa con política por organización, tope que falla cerrado y el ADMIN autorizado a usar DIRECTA (decisión del usuario) | Implementadas (2026-11-18) |
| D-SEC-CORREO | Permisos propios de correo: `CORREO_POLITICAS_GESTIONAR`, `_PUBLICAR`, `CORREO_RETENER`, `CORREO_LIBERAR_SOLICITAR`, `_APROBAR` | Vigente |
| D-DEP-07 | Demo para tutores desde el PC del estudiante con Cloudflare Tunnel y Access (`demo.incidesec.mayecy.com`) | Implementada en `deploy/demo-windows/`; publicación real no consta |
| D-SEC-MFA-STAGING | TOTP en el perfil `staging` solo con autorización explícita y cookie `Secure` | Vigente |
| D-BUILD-01 | Build aislado y copia de ejecución del JAR fuera de `target\` | Vigente |
| D-IA-18 | El experimento SpaPhish es binario y **exploratorio** | Vigente |
| D-IA-23 | Nexo usa el protocolo nativo de Ollama `/api/chat` con `num_ctx=8192` | Vigente |
| D-WZ-11 | Modalidad Wazuh COMPARTIDA por defecto; DEDICADA_VERIFICADA exige prueba y confirmación | Vigente |
| D-GIT-01 | Commit local por hito probado, sin push | Vigente (CLAUDE.md, `.claude/rules/git-workflow.md`) |

## 5. Contradicciones detectadas (resumen; el detalle está en el documento 05)

1. **Fecha y bloque «vigente» de `ESTADO_ACTUAL.md`.** La línea 3 dice «Actualizado: 2026-11-16, último cierre §0.S12». El bloque que manda es §0.S20, del 2026-11-18.
2. **§0.S20 dice «SIN COMMIT».** `git log` muestra V9 confirmado en dos commits con el mismo mensaje: `24101d2` y `2fd509b`. Los bloques §0.S15 a §0.S19 también dicen «SIN COMMIT», pero su contenido aparece en los commits `52fe6bb` a `420b403` (según los mensajes de `git log --oneline`; no se comparó el diff de cada uno).
3. **`CLAUDE.md` describe `Incidesec_test` con 566 columnas, 30 triggers y 11 funciones** (estado tras V8). Tras V9 son 569, 31 y 12, y el catálogo tiene 37 permisos. El pendiente (9) de §0.S20 lo reconoce.
4. **`CLAUDE.md` enumera 10 módulos de backend.** El código tiene 11: falta `plataforma` en la lista.
5. **Wazuh real.** `PLAN_MAESTRO_INCIDESEC_SMTP_IA_BD.md` §1 (2026-11-14) dice «piloto Azure VALIDADO el 2026-11-14 (891 señales)» y §12 cita el agente 002 con 31 señales ingeridas. Los bloques de `ESTADO_ACTUAL.md` revisados (§0.WZ, §0.MO, §0.BD) dicen «integración real NO EJECUTADA». Esos bloques son del 2026-11-13, anteriores al plan. **No se encontró en `ESTADO_ACTUAL.md` un bloque que registre el piloto real.** Hay que comprobar el informe que lo respalda antes de citarlo en la defensa.
6. **`PLAN_TRABAJO_PENDIENTE.md` está detenido en el 2026-11-16 (§0.S5).** No recoge V9 ni §0.S13 a §0.S20.
7. **`CONTINUIDAD_FINAL_INCIDESEC.md` (2026-11-11) describe 41 tablas.** Es historial; no debe usarse como estado.

## 6. Pendientes prioritarios (orden de §0.S20; varios requieren autorización)

1. **[Autorización]** Ensayo y aplicación de V9 en `incidesec_staging` con `deploy\demo-windows\aplicar-v9-staging.ps1`.
2. Reiniciar el backend de la demo con `iniciar-demo.ps1`.
3. **[Autorización]** Conceder `CORREO_LIBERAR_DIRECTO` al ADMIN (`backend/sql/propuestas/conceder_liberar_directo_admin.sql`).
4. Empaquetar las pruebas de Linux y copiarlas a la VM con `sha256sum -c`.
5. **[Autorización]** `sudo bash activar-ordenes.sh --intervalo 5` en la VM.
6. Prueba real controlada sobre la cola retenida `F3B74405E5`.
7. Reimportar la colección Postman y ejecutar Newman.
8. Revisar el estado de Git y actualizar `CLAUDE.md` con las cifras de V9 (regla permanente: la decide el usuario).

Pendientes académicos transversales:
- Evaluación humana de Nexo.
- Etiquetado humano y kappa para el clasificador.
- Aprobación de los umbrales de la matriz 5×5 y su validación conceptual.
- Usabilidad (SUS) con personas.
- Datos iniciales de `categorias_incidente` (H-07).
- Decisiones H-01 a H-14 abiertas: ver `PLAN_TRABAJO_PENDIENTE.md` y `HANDOFF_FABLE_52_INCIDESEC.md` §12.6.

## 7. Contexto nuevo de infraestructura (registrado, sin acción)

El estudiante evalúa reducir la dependencia de Azure con dos equipos propios:
- Laptop: 16 GB de RAM y RTX 3050 Ti, candidata a servidor Linux local.
- PC: 32 GB de RAM y RTX 3060 Ti, donde hoy corre Qwen.

También evalúa la opción C del gateway (SMTP y filtro propios). Esa opción ya aparece como «investigación» en `PLAN_MAESTRO` §2 y en `docs/arquitectura/DECISION_GATEWAY_SMTP_A_B_C.md`. En esta auditoría no se modificó Postfix, Rspamd, ninguna VM ni Azure.

Implicaciones que conviene estudiar en fases posteriores:
- La URL del gateway y del backend (`gateway-api.mayecy.com`, Cloudflare Access).
- La IP de Tailscale de Wazuh (`100.90.235.64`).
- El hecho de que el registro MX público no consta como configurado.
- La opción C sustituiría Postfix y Rspamd. Las órdenes (`postsuper`), el Lua y la lectura del registro de Postfix están acoplados a Postfix y Rspamd y tendrían que rehacerse.

## 8. Implicaciones para el documento de grado

- **No presentar como validado:**
  - el clasificador multiclase;
  - la calidad de Nexo;
  - la matriz 5×5 con umbrales;
  - el flujo completo de liberación hasta el buzón;
  - el MFA con teléfono físico;
  - el staging o la producción.
- **Distinguir tres capas en la integración del correo:**
  - el gateway sin IncideSec (SMTP-01 a SMTP-05, evidencia manual del estudiante);
  - el HOLD real por política Lua (SMTP-06A, evidencia manual);
  - la integración IncideSec ↔ gateway (implementada, probada con un adaptador sintético).
- **Métricas de IA:** el F1 macro de 0,924 (SpaPhish, 186 muestras de prueba según el contexto del estudiante; el repositorio lo cita sin desglose en lo leído) es de un experimento binario exploratorio con etiquetas de los autores. No mide el clasificador de incidentes de IncideSec.
- **Diagramas que probablemente están desactualizados:** el DER (`docs/academico/esquema_1_0/der/` no está regenerado a 48 tablas ni a V9) y cualquier diagrama que muestre JWT (eliminado) o 34, 41 o 47 tablas.
- **Cambios arquitectónicos históricos que deben distinguirse:**
  - JWT → sesión opaca;
  - gateway en solo lectura (D-GW-01) → políticas y órdenes por pull (D-GW-05 y D-GW-06);
  - cuatro ojos obligatorios (V8) → DOBLE o DIRECTA (V9).
- **Coherencia diseño ↔ implementación ↔ validación:** usar la tabla del §3 como base de la sección de resultados.
