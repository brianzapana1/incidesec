# Guía de lectura de `docs/aprendizaje/`

Esta carpeta explica, con lenguaje didáctico, partes concretas de IncideSec ya implementadas. No es un documento de estado: el estado vigente está en `docs/estado/ESTADO_ACTUAL.md` y las decisiones en `docs/estado/DECISIONES_TECNICAS.md`.

## Vocabulario de estado (regla del proyecto)

- **DISEÑADO:** existe una propuesta escrita.
- **IMPLEMENTADO:** existe el código.
- **PROBADO:** hay una ejecución real citada (comando, cifras y fecha).
- **VALIDADO:** además, la prueba cubre el entorno real (por ejemplo, Postfix y Rspamd reales en Ubuntu).

Cada guía indica en su primera sección en qué estado está cada parte.

## Orden sugerido de lectura

0. `docs/aprendizaje/gateway/FLUJO_POSTFIX_MILTER_RSPAMD_LUA.md`: el recorrido de un correo por Postfix, el milter, Rspamd, el módulo Lua y la cola HOLD, con lo confirmado y lo no confirmado.
1. `docs/aprendizaje/gateway/ORDENES_DE_CORREO.md`: cómo IncideSec y el gateway coordinan la retención y liberación de un correo (H-13), con diagramas de estados, de secuencia, de punta a punta y del barrido.
2. `docs/aprendizaje/gateway/ADAPTADOR_Y_MODULO_LUA.md`: el adaptador del gateway (funciones reales), el módulo Lua y la simulación, con lo probado y lo no probado.
3. `docs/guia_tecnica/07_GATEWAY_SMTP.md` §16: la misma materia, en formato de referencia técnica.
4. `docs/estado/DECISIONES_TECNICAS.md`: D-GW-06 a D-GW-09 explican por qué se decidió así.
5. `docs/estado/INFORME_ESPECIAL_SONNET_GATEWAY_2026-11-16.md` y `docs/pruebas/2026-11-16/INFORME_FASE_A_GATEWAY_LOCAL.md`: qué se encontró, qué se cambió, qué se probó y qué falta.

## Contenido actual

| Documento | Tema | Estado |
|---|---|---|
| `gateway/ORDENES_DE_CORREO.md` | Órdenes de retención y liberación de correo: estados, flujo, clases, tablas, errores, seguridad, barrido, reconciliación y pruebas. | IMPLEMENTADO y PROBADO en backend, con simulación y botón de cancelar en el frontend; NO VALIDADO con Postfix ni Rspamd reales |
| `gateway/ADAPTADOR_Y_MODULO_LUA.md` | Adaptador del gateway (`incidesec_adaptador.py`), módulo Lua, envoltorio y simulación. | Código IMPLEMENTADO; probado con muestras y simulación; Lua y cerrojo en Ubuntu NO PROBADOS |
| `gateway/FLUJO_POSTFIX_MILTER_RSPAMD_LUA.md` | Recorrido de un correo: Postfix, milter, Rspamd, Lua, HOLD y `postsuper`; funciones y mensajes de registro reales; lo no confirmado. | Documento didáctico; nada de la cadena está ejecutado en Ubuntu; NO CONFIRMADO lo marcado |

## Convenciones de estos documentos

- Los diagramas usan flechas (`──>`, `->`) y cada flecha está explicada debajo del diagrama.
- Los nombres de clases, métodos, tablas y endpoints son los del código del repositorio; se pueden buscar con `Grep`.
- Ninguna guía contiene contraseñas, claves ni tokens.
