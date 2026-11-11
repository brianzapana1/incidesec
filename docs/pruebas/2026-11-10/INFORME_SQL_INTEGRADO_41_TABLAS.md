# Informe: SQL integrado de instalación nueva (41 tablas)

Archivo: `docs/sql/IncideSec_Esquema_Integrado_41_Tablas_DESDE_CERO.sql` (SHA-256 `275ac5fd6774f84bdea0fc62e835c90b4f8801d71eb086cb8e21e49e2852ceab`, 1 464 líneas). Fecha: 2026-11-10.

## Origen (sin inventar nada)
Concatenación exacta de V1 (39 tablas, forma final de V36), V2 (2 triggers), V4 y V5 del repositorio; los SHA-256 de cada fuente figuran en la cabecera. **No se usó `DB definitivo(1).sql` de ChatGPT**: el repositorio no lo contiene y no se ejecutó ni se leyó; V1 es la consolidación ya verificada de esa referencia. Si el estudiante desea contrastar ese archivo con V1, debe aportarlo (queda como tarea manual).

Cambios respecto de las fuentes: (1) se retiraron los calificadores `public.` del DDL; (2) se añadió una guarda que rechaza las bases `Incidesec_test` e `incidesec_dev`; (3) un `BEGIN`/`COMMIT` único; (4) comprobación final 41/484/102/127/24 y tablas nuevas vacías. V3 no se agrega: V1 ya trae su forma final.

## Sobre `public`
Quitar el prefijo **no** cambia de esquema: el archivo ejecuta `SET LOCAL search_path TO public` y todas las tablas siguen en `public`, como en `Incidesec_test`. La alternativa de un esquema privado `incidesec` es una propuesta separada y no ejecutada (`docs/arquitectura/PROPUESTA_ESQUEMA_PRIVADO_INCIDESEC.md`).

## Verificación (base temporal, PostgreSQL 18.3)
- Instalación limpia: código 0, 0,24 s, `NOTICE: IncideSec 41 tablas validado: 41 tablas, 484 columnas, 102 FK, 127 índices, 24 triggers`. Repetida con el archivo final (cambio posterior solo en comentarios): igual.
- Segunda ejecución sobre la misma base: aborta con `instalación bloqueada. public ya contiene 41 tabla(s)`.
- Comparación de catálogo (columnas sin `attnum`, restricciones, índices, triggers, funciones por `md5(prosrc)`, extensiones; 1 326 líneas en cada lado) frente a `Incidesec_test`: **6 diferencias, todas de V3** (`longitud_minima` default 12 frente a 15, `rotacion_intervalo_valor` default 90 frente a 30, CHECK `12..128` frente a `15..128`). Es esperado: `Incidesec_test` no tiene V3. Además, el orden físico de las dos columnas de V36 en `usuarios` difiere (no afecta al comportamiento).
- No verificado: la guarda de nombre de base (rechazar `Incidesec_test`/`incidesec_dev`) no se probó ejecutando el archivo contra esas bases (sería peligroso); se revisó por lectura. Tampoco se probó en pgAdmin ni con otro cliente.

## Estado
**DE REFERENCIA, verificado en instalación limpia temporal.** Se puede llamar "definitivo" solo después de la revisión del estudiante y de decidir V3 en `Incidesec_test`.
