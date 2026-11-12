# Informe de pruebas — Hito LLM + RAG (asistente conversacional)

- **Fecha:** 2026-11-11.
- **Commit:** `e871c21`.
- **Entorno:** el mismo de `RESUMEN_RESULTADOS.md` (Windows 11, Java 21.0.9, Node 24.18.0, PostgreSQL 18.3, base `Incidesec_test`).

**Proveedor LLM: DOBLE de pruebas (`StubLlm`, texto fijo).** No se ejecutó ningún modelo real.

## Resultados
| Suite | Comando | Resultado |
|---|---|---|
| Unitarias backend | `mvn -B -ntp test` (23:06:33) | **300/300** (295 anteriores + 5 de `ChatUnitariasTest`) |
| Integración backend | `mvn -B -ntp verify -Pintegracion` (23:06:42 a 23:08:27) | **352/352** (336 anteriores + 16 de `ChatIT`), incluye `EmpaquetadoIT` |
| Vitest | `pnpm exec vitest run` | **288/288** (283 + 5 de `chat.test.tsx`). La guarda `codigosError.test.ts` detectó una traducción faltante (`LLM_LIMITE_CONSULTAS`), que se corrigió antes del resultado |
| TypeScript / ESLint / build | `pnpm exec tsc -b`, `pnpm lint`, `pnpm build` | Sin errores |
| Arranque real | `.\scripts\probar-arranque.ps1 -Puerto 18080` | **ARRANQUE VERIFICADO** |
| pytest | — | No reejecutado: no cambió código Python (último: 101/101, 2026-11-11 17:36) |

## Casos de `ChatIT` (16; datos sintéticos en organizaciones `it-*.example`)
Flujo completo con referencias verificadas · 401 sin sesión y 403 con cookie sin CSRF · 403 sin `IA_USAR` o sin `INCIDENTES_LEER` · el UUID y el código de otra organización no recuperan nada · conversación ajena: 404 para otro usuario y para otra organización · revocar permisos oculta respuestas previas y quita datos del contexto · inyección en evidencia tratada como dato, sin efectos · sin datos no se llama al modelo · cita no enviada neutralizada · proveedor caído, lento o vacío no guarda nada · secretos redactados en contexto, pregunta y respuesta · límites de tamaño y de consultas (429 + `Retry-After`) · conversación cerrada y auditoría sin textos · las respuestas de chat no aparecen en las sugerencias del incidente · un cuerpo que gotea se corta por plazo total y libera el cupo · cerrar mientras el modelo responde no agrega mensajes.

## Auditoría
`auditor-incidesec` revisó el módulo en solo lectura:
- Hallazgos críticos: ninguno.
- 1 ALTO, 3 MEDIO y 3 BAJO, **corregidos** con su prueba.
- 2 riesgos documentados: retención física de `resultados_ia` y uso de un proveedor remoto.

Detalle: `docs/ia/CHAT_LLM_RAG.md` §7.

## NO ejecutado
- Un modelo generativo real: Ollama no está instalado.
- La calidad y la fidelidad de las respuestas.
- E2E del chat en navegador.
- Newman de la carpeta `8l`.
- La recuperación de niveles de riesgo en integración: crear una evaluación exige un modelo de riesgo completo, así que solo está cubierta por revisión de código.
