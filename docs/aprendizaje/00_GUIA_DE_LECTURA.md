# Guía de lectura de `docs/aprendizaje/`

Esta carpeta explica, con lenguaje didáctico, partes concretas de IncideSec ya implementadas. No es un documento de estado: el estado vigente está en `docs/estado/ESTADO_ACTUAL.md` y las decisiones en `docs/estado/DECISIONES_TECNICAS.md`.

## Vocabulario de estado (regla del proyecto)

- **DISEÑADO:** existe una propuesta escrita.
- **IMPLEMENTADO:** existe el código.
- **PROBADO:** hay una ejecución real citada (comando, cifras y fecha).
- **VALIDADO:** además, la prueba cubre el entorno real (por ejemplo, Postfix y Rspamd reales en Ubuntu).

Cada guía indica en su primera sección en qué estado está cada parte.

## Orden sugerido de lectura

1. `gateway/ORDENES_DE_CORREO.md`: cómo IncideSec y el gateway coordinan la retención y liberación de un correo (H-13), con diagramas de estados y de secuencia.
2. `docs/guia_tecnica/07_GATEWAY_SMTP.md` §16: la misma materia, en formato de referencia técnica.
3. `docs/estado/DECISIONES_TECNICAS.md`: D-GW-06, D-GW-07 y D-GW-08 explican por qué se decidió así.
4. `docs/estado/INFORME_ESPECIAL_SONNET_GATEWAY_2026-11-16.md`: qué se encontró, qué se cambió y qué falta.

## Contenido actual

| Documento | Tema | Estado |
|---|---|---|
| `gateway/ORDENES_DE_CORREO.md` | Órdenes de retención y liberación de correo: estados, flujo, clases, tablas, errores, seguridad y pruebas. | IMPLEMENTADO y PROBADO en backend y con datos sintéticos; NO VALIDADO con Postfix ni Rspamd reales |

## Convenciones de estos documentos

- Los diagramas usan flechas (`──>`, `->`) y cada flecha está explicada debajo del diagrama.
- Los nombres de clases, métodos, tablas y endpoints son los del código del repositorio; se pueden buscar con `Grep`.
- Ninguna guía contiene contraseñas, claves ni tokens.
