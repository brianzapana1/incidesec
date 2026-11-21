# 14 — Validación del gateway existente (entorno A)

Regla:
- **VALIDADO** solo con una evidencia real citada (un informe o una ejecución en la VM);
- **PROBADO** solo con pruebas automatizadas ejecutadas y con cifras;
- **IMPLEMENTADO** solo si el código existe.

Este documento se basa en los documentos del repositorio al 2026-11-19. **No se consultó la VM.**

## 1. Fuentes de evidencia

| Fuente | Qué contiene |
|---|---|
| `docs/pruebas/2026-11-16/INFORME_SMTP06A_HOLD_REAL.md` | HOLD real en Azure: ensayo fallido `EE6694054B` y exitoso `8CB93406F8`. Evidencia entregada por el estudiante y no reproducida por el agente. |
| `docs/estado/ESTADO_ACTUAL.md` §0.S5 | Validación manual SMTP-01 a SMTP-05 en Azure, **sin IncideSec** (Postfix 3.8.6 y Rspamd 4.3.0 instalados) |
| `ESTADO_ACTUAL.md` §0.S11 | HOLD validado: `SMTP-06-HOLD`, `set_pre_result{action="quarantine"}`, milter, Postfix `milter-hold` y cola `hold`, sin aparecer en `/var/mail/azureuser` |
| `ESTADO_ACTUAL.md` §0.S16 | User-Agent propio: Cloudflare 403 error 1010 con el de urllib y HTTP 200 con `IncideSec-Gateway/1.0` (**dato del usuario**) |
| `ESTADO_ACTUAL.md` §0.S17 | «Diagnóstico comprobado»: Rspamd no leía `politicas.json` por una umask 700. Indica una ejecución real de `politicas` en la VM. |
| `ESTADO_ACTUAL.md` §0.S20 | Staging (solo lectura, 2026-11-18): cola `F3B74405E5` con 2 órdenes, ambas CANCELADA; `F3B74405E5` y `8CB93406F8` **siguen retenidos** |

## 2. Estado por capacidad

| Capacidad | Implementado | Probado (automatizado) | Validado en Azure | Evidencia o comentario |
|---|---|---|---|---|
| Recepción SMTP por Postfix | Externo | — | **Sí** (SMTP-01 a 05, manual y sin IncideSec) | §0.S5 |
| Análisis por Rspamd | Externo | — | **Sí** (manual) | §0.S5 |
| Política Lua RETENER → HOLD | Sí | Prueba de escritorio Lua **no ejecutada** | **Sí**, con la versión del Lua de ese momento (`8CB93406F8`) | SMTP-06A. La versión corregida posterior (§0.S13) **no** está validada. |
| Fallo permisivo sin `quarantine` registrada | — | — | **Observado** (`EE6694054B` entregado) | Corregido con `actions.conf` |
| Sincronización automática de políticas | Sí | Sí (sintético) | **Parcial**: hubo una ejecución real con diagnóstico (§0.S17). La confirmación `APLICADA` 1/1 real **no consta**. | §0.S17: «publicar hasta `APLICADA` 1/1 real: NO EJECUTADO» |
| Ingesta (eventos a IncideSec) | Sí | Sí (`CorreoIngestaIT`; adaptador sintético) | **POR VERIFICAR**: existen señales y órdenes de `F3B74405E5` en staging, lo que implica una ingesta real, pero no se encontró un informe de la instalación de `instalar-ingesta.sh` | §0.S18 dice NO EJECUTADO a fecha del 2026-11-17; §0.S20 muestra datos reales en staging el 2026-11-18 |
| Orden de retención o liberación (backend) | Sí | Sí (`OrdenesCorreoIT` 9, `LiberacionDirectaIT` 8; 445/0 en integración, 2026-11-18) | — | §0.S20 |
| Ejecución real de una orden en Postfix | Sí (adaptador y envoltorio) | Sí (sintético; envoltorio con `sh`) | **No consta** | §0.S20: «NO VALIDADO: … ejecución real de una orden; entrega real al buzón». Las dos órdenes de `F3B74405E5` terminaron CANCELADA. |
| Entrega a un buzón tras la liberación | — | — | **No consta** | §0.S20 |
| Visor de contenido con un correo real | Sí | Sí (`ContenidoCorreoIT` 3/3) | **No** | §0.S19 |
| Cloudflare Access con el gateway | Sí | Sí (`AccesoCloudflareTest` 4/4) | **No** | §0.S14 |
| Dovecot | No | — | No | Solo diseño (Nivel 2) |

## 3. Discrepancia registrada (2026-11-19)

El encargo del 2026-11-19 afirma que en el entorno A «se han realizado pruebas reales de recepción, retención HOLD, liberación y entrega a buzón».

| Capacidad | ¿Hay evidencia en el repositorio? |
|---|---|
| Recepción | Sí |
| Retención HOLD | Sí |
| Liberación real | **No.** El último estado (§0.S20, 2026-11-18) dice lo contrario. |
| Entrega a buzón tras liberar | **No.** El mismo estado lo da como no validado. La entrega local de `EE6694054B` fue un **fallo permisivo**, no una liberación. |

**Tratamiento:**
- no se corrige ni se oculta: se registra aquí;
- si las pruebas de liberación y entrega se hicieron después del 2026-11-18, hay que aportar su evidencia. Debe incluir:
  1. la fecha;
  2. el identificador de cola;
  3. la orden, con su id y su estado;
  4. la línea `status=sent` de `mail.log`;
  5. la salida de `postqueue -j` antes y después;
  6. la ubicación del mensaje en el buzón.
- La evidencia se registra en `docs/pruebas/<fecha>/` y en `ESTADO_ACTUAL.md`, y después se actualiza la tabla §2.
- El procedimiento de observación, con los niveles E1 a E5, está en `05_PLAN_EVIDENCIAS_LIBERACION_REAL.md` (2026-11-19).

**Hasta entonces, en la defensa solo se afirma** la recepción, el análisis y la retención HOLD.

## 4. Pruebas pendientes del entorno A

Lista existente, sin duplicarla:
- GW-01 a GW-13 en `docs/integraciones/GUIA_VALIDACION_MANUAL_GATEWAY_SMTP.md` (**no ejecutadas**);
- pasos de la VM de `docs/pruebas/2026-11-18/PROCEDIMIENTO_LIBERACION_DIRECTA_Y_ACTIVACION_ORDENES.md`, que requieren autorización expresa;
- `PROCEDIMIENTO_PRUEBAS_LINUX_ADAPTADOR.md`: las pruebas omitidas en Windows (`fcntl` y `fork`).

**En esta fase no se ejecuta nada en la VM.**
