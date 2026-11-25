# 07_INTEGRACIONES — Preguntas de defensa

> Respuestas demostrables con el código de `main` en `198693f` (2026-11-24). Cada respuesta cita dónde comprobarla. Las preguntas específicas de cada archivo están al final de cada documento de `ARCHIVOS/`.

## A. Aislamiento entre organizaciones

1. **«¿Cómo saben de qué organización es una señal que llega del gateway?»** De la fila de la credencial validada (`AutenticadorColector.autenticar` → `CredencialFuenteRepositorio.buscarVigente`). Ningún DTO de ingesta tiene campo de organización (`ARCHIVOS/11_DTO.md`).
2. **«¿Y si una empresa comparte Wazuh con otra?»** Solo se importan alertas de agentes **aprobados** en la organización y **asignados** por el operador, o de una instancia **dedicada** verificada y confirmada por el SUPERADMIN. Cada alerta se vuelve a comprobar al guardarla (`WazuhPullService.guardar`, `VinculacionWazuh.estado`). Prueba: `MultiempresaWazuhIT`.
3. **«¿Un usuario puede ver una fuente de otra empresa?»** No: todas las consultas de la sesión filtran por la organización del principal y devuelven 404 si no coincide (`FuenteRepositorio.porId`).

## B. Autenticación de servicios

4. **«¿Cómo se autentica el gateway?»** Con `X-Incidesec-Api-Key: isc_<id>.<secreto>`. El secreto tiene 256 bits, la base guarda solo su SHA-256 y la comparación es en tiempo constante. La cadena del colector es independiente de la sesión web (`ARCHIVOS/01` y `ARCHIVOS/02`).
5. **«¿Por qué tres tipos de clave?»** Separación de funciones (H-14): una clave que solo envía eventos no puede confirmar políticas ni ejecutar liberaciones; emitir una clave `ORDENES` exige el permiso de aprobar liberaciones.
6. **«¿Qué ve un atacante que prueba claves?»** Siempre el mismo 401; tras 20 fallos por minuto desde una IP, 429. Los fallos con un identificador real se auditan como máximo una vez por minuto.

## C. Idempotencia y transacciones

7. **«¿Qué pasa si el gateway manda dos veces el mismo lote?»** Con la misma `idempotenciaClave`, el segundo devuelve el resultado guardado (`repetida = true`). Sin clave, cada evento se deduplica por el índice único `ux_senales_externas`.
8. **«¿Un evento malo invalida el lote?»** No: la ingesta es parcial. Un error **inesperado** sí revierte todo el lote, para que el reintento sea seguro (`IngestaService.procesarLote`).
9. **«¿Cómo evitan que dos personas aprueben la misma liberación?»** `FOR UPDATE` de la orden, una guarda `WHERE estado = 'SOLICITADA'` y el CHECK de cuatro ojos en la base. La segunda recibe 409.
10. **«¿Por qué el sondeo Wazuh no es una sola transacción?»** Para no retener una conexión de base de datos durante la red. Cada página se confirma en su propia transacción y el cursor avanza después: un fallo hace releer la página, y la deduplicación lo absorbe.

## D. Correo: retención, liberación y políticas

11. **«¿IncideSec libera correos?»** **Autoriza**: crea una orden. El gateway la tira con su clave, comprueba la cola y ejecuta el envoltorio `incidesec-postsuper`. `EJECUTADA` no significa entregado: la entrega se demuestra con un evento `ENTREGA` posterior.
12. **«¿Quién puede liberar sin segunda aprobación?»** Solo con la política `DIRECTA` de la organización, el permiso `CORREO_LIBERAR_DIRECTO` y una puntuación de Rspamd conocida que no supere el tope. Queda auditado y la base impide reescribirlo (V9).
13. **«¿Cómo saben que el gateway aplicó la política publicada?»** El gateway devuelve la huella SHA-256 de lo instalado; si no coincide, la política queda en `ERROR` (`HASH_DISTINTO`).
14. **«¿Guardan el contenido de los correos?»** No. Se pide bajo demanda, vive en memoria 5 minutos, solo lo lee quien lo pidió y cada paso se audita sin el contenido.

## E. Wazuh y conexiones salientes

15. **«¿Pueden usar el backend para atacar la red interna (SSRF)?»** No: solo `https`, puertos permitidos, todas las IP resueltas públicas (salvo los recursos fijados por el operador), conexión a la IP validada sin volver a resolver y un error genérico (`DestinoSaliente`, `ClienteHttpsFijado`).
16. **«¿IncideSec puede borrar agentes o reglas de Wazuh?»** No: `OperacionesWazuh` solo admite cuatro operaciones de lectura y se aplica a toda llamada.
17. **«¿Dónde está la contraseña de Wazuh?»** O en una variable del operador ligada a la organización y al destino, o cifrada con AES-256-GCM, con un AAD que incluye la organización, la fuente, el propósito y el destino; la clave maestra está fuera de la base.

## F. Dependencias con otros módulos

18. **«¿Qué relación tiene con Plataforma?»** El SUPERADMIN usa `FuenteRepositorio` (consultas **globales** solo de metadatos) para confirmar instalaciones dedicadas, y escribe `configuracion.confirmacion`. Ver `../11_PLATAFORMA/03_FLUJOS_COMPLETOS.md` P-09.
19. **«¿Y con Organizaciones?»** `OrdenCorreoRepositorio` lee y escribe la política de liberación en `configuracion_organizacion`, una tabla de ese módulo (H-ORG-03 / H-INT-11).
20. **«¿Y con Seguridad?»** `AuditoriaService`, `PoliticaAutenticacionService.reautenticar`, `UsuarioAutenticado`, `ApiException` y `SecurityConfig.escribir`.

## G. Preguntas incómodas (respuesta honesta)

21. **«¿La configuración de una fuente nunca tiene secretos?»** Se bloquean los que tienen forma reconocible; un valor aleatorio bajo un nombre permitido no se puede detectar estáticamente (H-INT-01).
22. **«¿Pueden rotar la clave maestra de las credenciales?»** Se puede añadir la nueva y conservar la anterior para descifrar, pero el re-cifrado (`recifrarPendientes`) no tiene vía de ejecución en producción (H-INT-08).
23. **«¿Funciona con varias instancias del backend?»** No está diseñado para eso: el limitador, el contenido bajo demanda y la exclusión del sondeo viven en memoria (H-15 / H-INT-05).
24. **«¿El servidor SMTP propio ya envía eventos a IncideSec?»** No. F1 es un receptor local sin integración; el emisor real es el gateway Postfix/Rspamd (`03_FLUJOS_COMPLETOS.md` §9).
