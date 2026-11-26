# 05_EVIDENCIAS — Preguntas de defensa

> Respuestas verificadas contra el código de `main` en `2709d22` (2026-11-25). Entre paréntesis, la evidencia. Cuando la respuesta depende de algo no comprobado, se indica `POR_VERIFICAR`. Ninguna prueba se ejecutó en esta tarea.

**P1. ¿Qué es una «evidencia» en IncideSec?**
Un archivo adjunto a un incidente, guardado sin modificar en un directorio privado, con su metadato en la tabla `evidencias` (nombre, tipo, tamaño, SHA-256, estado, retención). Las señales externas (correo, Wazuh) no son evidencias: viven en `senales` (`Evidencia.java:16-21`).

**P2. ¿Cómo sabe el sistema de qué tipo es el archivo?**
Por su contenido: firmas `%PDF-`, PNG, `FF D8 FF`, `RIFF…WEBP` y cabeceras pcap/pcapng; el texto (txt, log, csv, json, eml) solo si la extensión está en la lista y el contenido es UTF-8 válido sin NUL. El `Content-Type` del cliente se ignora (`EvidenciaValidador.analizar`, líneas 34-49).

**P3. ¿Qué pasa si renombro un `.exe` a `.pdf`?**
`415 TIPO_NO_PERMITIDO`: empieza por `MZ`, no por `%PDF-` (`EvidenciasIT.rechazaTiposNoPermitidos…`, `malware.pdf`; sin ejecutar).

**P4. ¿Cuál es el tamaño máximo y dónde se controla?**
10 MB (`EvidenciaValidador.MAX_BYTES`), comprobado en el controlador (declarado) y en el validador (real); el contenedor corta antes a los 11 MB por archivo y 12 MB por petición. Los tres dan `413 ARCHIVO_DEMASIADO_GRANDE` (`application.properties:92-93`; `GlobalExceptionHandler.java:33-39`).

**P5. ¿Quién decide el nombre y la carpeta donde se guarda?**
El servidor: `{organizacionId}/{incidenteId}/{uuid}.dat`. El nombre del cliente solo se guarda, saneado, en `nombre_original` (`EvidenciaAlmacen.guardar`, línea 50).

**P6. ¿Cómo se evita el *path traversal*?**
Dos barreras al resolver cada ruta: una expresión regular de tres UUID y `.dat` más el prefijo `{org}/{incidente}/`, y `normalize()` + `startsWith` contra el directorio de esa organización e incidente (`EvidenciaAlmacen.resolver`, líneas 103-117; `EvidenciaAlmacenTest`).

**P7. ¿Cómo se evita acceder a la evidencia de otra organización?**
La organización sale de la sesión; las consultas la incluyen; las FK compuestas lo imponen; el almacén valida la ruta; y lo ajeno responde 404 igual que lo inexistente (`EvidenciaService.incidente/evidencia`; V1 líneas 341-344).

**P8. ¿Qué garantiza el SHA-256?**
Que el archivo en disco coincide con lo registrado cuando se subió. Se calcula en el servidor al subir y se recalcula en cada descarga; si difiere, `500 EVIDENCIA_NO_DISPONIBLE`. No protege contra quien cambie a la vez el archivo y la fila de la base (H-EVI-05).

**P9. ¿Por qué el archivo se entrega como `application/octet-stream`?**
Para que nada se interprete en el navegador: además lleva `attachment`, CSP `default-src 'none'; sandbox`, `nosniff` (por Spring Security) y `no-store`. El tipo detectado es solo informativo (`EvidenciaController.descargar`).

**P10. ¿Se registran las descargas?**
Sí: cada descarga verificada escribe `EVIDENCIA_DESCARGADA` en `eventos_auditoria` con el actor y el incidente, sin nombre ni ruta (`EvidenciaService.java:116`; `EvidenciasIT.cadaDescargaQuedaAuditada…`).

**P11. ¿Se puede agregar una evidencia a un incidente cerrado? ¿Y borrarla?**
Agregar no: `409 INCIDENTE_CERRADO` (CERRADO o FALSO_POSITIVO). Consultar, descargar y cambiar el estado de conservación sí. Borrar nunca: no existe endpoint y las FK son `RESTRICT`.

**P12. ¿Está validado el módulo?**
No. Está implementado y tiene pruebas automatizadas (4 + 4 + 14 + 17 descritas aquí; el proyecto documenta 154 de integración sin fallos el 2026-11-09). No se validó con HTTP real, navegador ni Postman, y en esta tarea no se ejecutó ninguna prueba.

## Cómo explicarlo en voz alta (1 minuto)

«Las respuestas se apoyan en el código: el tipo se decide por el contenido, la ruta la genera el servidor y se re-valida en cada acceso, la organización sale siempre de la sesión y lo ajeno es un 404. La huella SHA-256 se calcula al subir y se verifica al descargar, y cada alta, descarga y cambio de estado queda auditado. El módulo no está validado en entorno real: hay pruebas automatizadas, no una validación con navegador.»

## Preguntas difíciles adicionales

1. *Si el hash está en la misma base, ¿para qué sirve?* Detecta la alteración del archivo en disco o la pérdida; no la del par archivo-fila.
2. *¿Por qué dos escrituras (historial y auditoría)?* Son audiencias distintas: el equipo del incidente y la seguridad de la organización.
3. *¿Qué ocurre si el disco se llena?* `Files.write` lanza `IOException` y responde `500 ALMACENAMIENTO_FALLIDO`; no hay cuota previa (H-EVI-14).
4. *¿Por qué no se acepta un ZIP?* La lista blanca solo admite siete familias; los comprimidos pueden esconder ejecutables (H-EVI-18).

## Errores conceptuales a evitar

- Decir que el hash garantiza autenticidad o no repudio.
- Decir que la retención bloquea el borrado.
- Decir que el módulo está validado en entorno real.
- Decir que el `Content-Type` del cliente se usa para decidir el tipo.
