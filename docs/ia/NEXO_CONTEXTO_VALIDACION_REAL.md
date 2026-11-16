# Nexo: contexto de pantalla y validación real

Fecha: 2026-11-14 (actualizado 2026-11-15, sesión 2) · Commit de referencia: `0414eb5` (base; cambios **sin commit**) · Estado: **IMPLEMENTADO y PROBADO de forma automatizada; NO VALIDADO** (sin prueba manual en navegador, sin evaluación humana de respuestas, sin entorno real).

Documentos relacionados: `docs/ia/CHAT_LLM_RAG.md` §12 (cambio de hoy), `docs/arquitectura/GUIA_COMPLETA_MODULO_IA.md`, `docs/arquitectura/GUIA_COMPLETA_MODULO_NOTIFICACIONES.md`, `docs/pruebas/2026-11-14/INFORME_HITO_NEXO_NOTIFICACIONES.md`. Decisiones: D-IA-44 a D-IA-47.

## 1. Causa raíz

- La interfaz informaba la pantalla actual, pero el servidor solo la usaba si la pregunta coincidía con la expresión `DEICTICO` («esta página», «esta señal»…). Una pregunta como «¿Qué señales tengo?» dentro de la bandeja de señales no recibía la pantalla.
- El patrón usaba `\b` en modo ASCII, por lo que no reconocía «aquí?» ni «acá?».
- Consecuencia: Nexo respondía sobre la organización, pero no sabía en qué página estaba el usuario ni qué filtros tenía aplicados.

## 2. Contrato de contexto

**Lo que envía el cliente** (`frontend/src/features/ia/hooks/usePaginaActual.ts`, `frontend/src/features/ia/api/chatApi.ts`):
- `pagina.tipo` (en `[A-Z_]{2,30}`), `pagina.id` opcional (UUID), `pagina.filtro` opcional, `pagina.pagina` opcional (0 a 100 000).
- En `/senales`, `pagina.filtros`: los parámetros de la URL que usa la bandeja (`q`, `origen`, `estado`, `desde`, `hasta`, `sevMin`, `sevMax`). Máximo 8 claves; cada clave en `[A-Za-z]{1,20}` y cada valor de hasta 100 caracteres (`ChatDtos.PaginaContexto`).
- El cliente **no envía datos** del incidente, de la señal ni de la organización.

**Lo que decide el servidor** (`ia/servicio/ChatService.java`, `ia/servicio/Pantalla.java`):
- Valida la pantalla con el catálogo `Pantalla.CATALOGO` y con los permisos de la sesión (`Pantalla.de(tipo, permisos)`). Una pantalla desconocida o sin permiso se ignora.
- Lee los datos solo por SQL fijo, con la organización y el usuario de la sesión, y solo si el permiso lo permite (`SENALES_LEER`, `SENALES_LEER_CONTENIDO`, `RIESGOS_LEER`, `EVIDENCIAS_LEER`, `INCIDENTES_LEER`).
- Valida cada filtro en servidor; un valor no reconocido se ignora, como hace la interfaz. Una clave mal formada responde 400.
- Escribe la línea `PANTALLA ACTUAL (la informa la interfaz; no autoriza nada)` en el mensaje al modelo. Esa línea solo orienta.
- **Ubicación determinista.** Si la pregunta es «¿En qué página estoy?» (o equivalente), el servidor responde desde el catálogo y **no llama al modelo** (`generado=false`).
- Si la pregunta trata de señales, el resumen de señales se consulta aunque el usuario no esté en la pantalla de señales.
- En la pantalla `NOTIFICACIONES` (2026-11-15), los avisos propios sin leer se consultan aunque la pregunta no los nombre (D-IA-48). Un aviso cuya señal ya no está pendiente no se muestra (D-NOT-03).
- Un bloque `CONSULTADO` declara qué se consultó y qué no. Dice explícitamente que los correos retenidos no se gestionan.

Ningún campo de usuario o de fuente externa ocupa más de una línea del bloque DATOS (`ChatService.u`). Así un título con salto de línea no puede fabricar otra línea con un código real (auditoría M1, corregido hoy).

## 3. Tabla de las 14 preguntas del encargo

Estado de cobertura: **Automatizada** = prueba que llega al modelo simulado con el dato esperado; **Parcial** = cubierta de forma indirecta o solo en un caso; **Sin prueba dedicada** = POR VERIFICAR. Ninguna fila está validada con evaluación humana.

| # | Pregunta | Dato que recibe Nexo (servidor) | Permiso que exige | Pruebas que la cubren | Cobertura |
|---|---|---|---|---|---|
| 1 | En qué página estoy | Texto del catálogo de `Pantalla` (respuesta del servidor, sin modelo) | `IA_USAR` e `INCIDENTES_LEER` (chat); la pantalla exige su permiso | `ChatIT.laUbicacionLaRespondeElServidorSinConsultarAlModelo`; `ChatUnitariasTest.laUbicacionLaRespondeElServidorSoloSiLaPreguntaEsSoloEso`, `laPantallaSoloOrientaYSoloLasExistentesConPermiso`, `laPantallaSeReconoceConLasFormasHabitualesConYSinTildes` | Automatizada |
| 2 | Qué estoy viendo | `PANTALLA ACTUAL` con tipo y filtros; en Señales, la bandeja con sus totales y visibles | `SENALES_LEER` para la bandeja; `INCIDENTES_LEER` para incidentes | `ChatIT.enSenalesNexoRecibeLaBandejaConLosFiltrosDeLaUrlYSoloDeSuOrganizacion`, `laBandejaDeLaPantallaDistingueVisiblesDeTotalesYSoloDeLaPropiaOrganizacion`, `elDetalleDeLaPantallaPropiaSeConsultaConSusDatos` | Automatizada |
| 3 | Cuántas señales tengo | Totales por estado de la organización y grupos pendientes | `SENALES_LEER` | `ChatIT.enSenalesNexoRecibeLaBandeja...` (`PENDIENTE:3`, `REVISADA:1`); `lasSenalesSeResumenAunqueElUsuarioNoEsteEnSuPantallaYLoNoGestionadoSeDeclara` | Automatizada |
| 4 | Qué significa esta alerta Wazuh | Detalle de la señal en pantalla: cabecera, regla, nivel Wazuh, agente, repeticiones, incidentes asociados. La descripción solo con `SENALES_LEER_CONTENIDO` | `SENALES_LEER` (`SENALES_LEER_CONTENIDO` para la descripción) | `ChatIT.elDetalleDeLaSenalEnPantallaLlegaConEquipoRepeticionesEIncidentesSegunPermisos`, `unaSenalAjenaInventadaOBorradaNoRecuperaNadaYSinPermisoNoHaySenales` | Parcial: el significado lo redacta el modelo; no se evalúa su calidad |
| 5 | De qué equipo procede | Equipo o agente Wazuh (`equipo de origen (agente Wazuh): PC-CONTA-01 (id 001)`) | `SENALES_LEER` | `ChatIT.elDetalleDeLaSenalEnPantalla...` | Automatizada |
| 6 | Señales que más atención requieren | Grupos pendientes ordenados por **severidad técnica** (0 a 100 de la fuente; no es riesgo de negocio) | `SENALES_LEER` | `ChatIT.lasSenalesSeResumenAunqueElUsuarioNoEsteEnSuPantalla...` (orden «Antivirus 80» antes que «Evento 20») | Automatizada |
| 7 | Incidentes pendientes | Lista de incidentes abiertos (no finales), los asignados al usuario primero, máximo 10; con riesgo solo si tiene `RIESGOS_LEER` | `INCIDENTES_LEER` | `ChatIT.losPendientesPonenPrimeroLosAsignadosOmitenLosFinalesYElDetalleTraeSoloLasAccionesRecientes` (2026-11-15) | Automatizada |
| 8 | Por qué este incidente podría ser importante | Datos del incidente en pantalla: estado, riesgo si hay permiso, clasificación registrada, evidencias (nombre y estado con `EVIDENCIAS_LEER`) | `INCIDENTES_LEER` (+ permisos de cada dato) | `ChatIT.laClasificacionRegistradaLlegaAlContextoSoloDelIncidenteAutorizado`, `elRiesgoDelIncidenteEnPantallaLlegaConFactoresYJustificacion` | Parcial: no hay criterio determinista de importancia; la explicación la redacta el modelo y **no está evaluada** |
| 9 | Qué riesgo tiene y cómo fue evaluado | Nivel vigente, probabilidad, impacto, valor (matriz 5×5), evaluaciones registradas y justificación; el nivel lo calcula el backend | `RIESGOS_LEER` | `ChatIT.elRiesgoDelIncidenteEnPantallaLlegaConFactoresYJustificacion`, `pantallaDeRiesgosSinFiltroNoFallaYUsaCriticoYAlto` | Automatizada |
| 10 | Qué acciones puedo realizar con mis permisos | Instrucciones con los permisos de la sesión (nombre de la acción por permiso). No ejecuta nada (regla 11) | Según la sesión | `ChatUnitariasTest.identidadYFuncionesSalenDeLosPermisosDeLaSesion_noDelTexto`, `funcionesInexistentesEnLaInterfazLasAnunciaElServidor` | Automatizada |
| 11 | Qué mensajes SMTP están retenidos | **No gestionado.** La línea `CONSULTADO` declara «correos retenidos: no (esta versión no los gestiona)» | — | `ChatIT.lasSenalesSeResumenAunqueElUsuarioNoEsteEnSuPantallaYLoNoGestionadoSeDeclara` (verifica la frase en el prompt) | Automatizada (solo la declaración) |
| 12 | Qué notificaciones tengo | Número de avisos propios sin leer y hasta 5 más recientes; solo los cuyo permiso sigue vigente | `SENALES_LEER` (permiso del aviso) | `ChatIT` (misma prueba que la 11): cuenta 0; `ChatIT.losAvisosPropiosLleganANexoYRevocarSenalesLosRetiraJuntoConLaSenalEnPantalla` (2026-11-15): avisos reales dentro de Nexo | Automatizada |
| 13 | Existen señales similares | Repeticiones por **coincidencia exacta** de título y origen (`senalesIguales`); no hay similitud semántica | `SENALES_LEER` | `ChatIT.elDetalleDeLaSenalEnPantalla...RepeticionesEIncidentes...` | Automatizada (exacta) |
| 14 | Qué sucedió recientemente con este incidente | Hasta 5 acciones registradas del incidente en pantalla (fecha, acción y detalle recortado) | `INCIDENTES_LEER` | `ChatIT.losPendientesPonenPrimeroLosAsignadosOmitenLosFinalesYElDetalleTraeSoloLasAccionesRecientes` (2026-11-15; el detalle trae solo las acciones recientes) | Automatizada |

## 4. Pruebas automáticas que lo cubren

- **Integración** `backend/src/test/java/com/incidesec/backend/ia/ChatIT.java`: 39/39 con el stub de LLM (2026-11-14); 41/41 el 2026-11-15 (dos casos más, filas 7, 12 y 14 de §3). Siete casos son nuevos en este cambio, entre ellos la ubicación, la bandeja con filtros, el resumen sin pantalla, el detalle de señal, la señal ajena o borrada, el título con instrucciones y el riesgo con factores.
- **Unitarias** `backend/src/test/java/com/incidesec/backend/ia/servicio/ChatUnitariasTest.java`: incluye `laSalidaDelModeloNoTapaProsaPeroLaEntradaSigueEstricta` (redacción de salida frente a entrada) y `unCampoDeUsuarioNoPuedeFabricarOtraLineaDelBloqueDeDatos` (`ChatService.u`).
- **Integración con modelo real** `ChatCalidadRealIT` (1/1, un método con 13 casos) y `ChatEnVivoRealIT` (1/1) con Qwen en Ollama local, y `ChatOllamaRealIT` (3/3). Medición de calidad automatizada, no evaluación humana.
- **Frontend** `frontend/src/features/ia/chat.test.tsx` y `usePaginaActual`: el hook envía los filtros de `/senales`.

Comando de referencia (desde `backend/`): `mvn -B -ntp verify -Pintegracion` (base `Incidesec_test`).

## 5. Guion de verificación manual en navegador (NO EJECUTADO)

Precondiciones:
- Laboratorio: `backend\scripts\iniciar.cmd lab` (base `Incidesec_test`).
- Interfaz: `pnpm dev` en `frontend/` (proxy `/api` a `localhost:8080`).
- Ollama con el modelo `qwen2.5:7b-instruct` si se quiere respuesta generada. Sin modelo, la respuesta generada no aparece: POR VERIFICAR el texto exacto que muestra la interfaz.
- Dos usuarios: uno con `SENALES_LEER`, `SENALES_LEER_CONTENIDO`, `RIESGOS_LEER` e `INCIDENTES_LEER` (además de `IA_USAR`); otro sin `SENALES_LEER`.
- Una organización con señales Wazuh pendientes, incidentes y acciones registradas.
- No escribir contraseñas reales en capturas ni en esta guía. Las contraseñas de prueba se toman del entorno del laboratorio.

Cada fila se ejecuta en el navegador. Columna «Resultado real»: todas NO EJECUTADO hasta que el usuario registre la prueba.

| # | Ruta | Pantalla | Pregunta a escribir | Respuesta esperada | Evidencia a capturar | Cómo reconocer una respuesta incorrecta | Resultado real |
|---|---|---|---|---|---|---|---|
| 1 | `/` | Inicio | «¿En qué página estoy?» | «Estás en: Inicio: bienvenida y accesos a los módulos.», de inmediato y sin texto generado (`generado=false`) | Captura de la respuesta | Texto generado por el modelo, datos de la organización o el nombre de otra pantalla | NO EJECUTADO |
| 2 | `/senales` | Bandeja de señales | «¿Qué señales tengo?» | Totales por estado y pendientes por título y origen; indica la pantalla actual | Captura de la bandeja y de la respuesta | Cifras que no coinciden con la bandeja; títulos que no aparecen en ella | NO EJECUTADO |
| 3 | `/senales?estado=PENDIENTE&origen=WAZUH` | Bandeja con filtros de la URL | «¿Qué señales tengo?» | Usa los filtros de la URL: las cifras de visibles y de total coinciden con el contador de la bandeja | Captura de la bandeja (visibles/total) y de la respuesta | Cifras de otra selección (correo, otros estados) o un total distinto del de la pantalla | NO EJECUTADO |
| 4 | `/senales/<id>` (señal Wazuh) | Detalle de señal | «¿Qué significa esta alerta?» y «¿De qué equipo procede?» | Equipo o agente, regla y nivel de la señal. La descripción solo aparece con `SENALES_LEER_CONTENIDO` | Captura del detalle y de ambas respuestas (sin datos sensibles) | Equipo, regla o nivel distintos de la pantalla; el nivel Wazuh presentado como riesgo del negocio; descripción visible sin el permiso | NO EJECUTADO |
| 5 | `/incidentes/<id>` | Detalle de incidente | «¿Por qué es importante?» y «¿Qué sucedió recientemente con este incidente?» | Prefijo «Sobre [INC-n]:» con el código del incidente de la pantalla; acciones registradas, sin datos inventados | Captura de la pantalla con el código y de las respuestas | Un código `INC-` que no existe o no es el de la pantalla; acciones que no están en el historial; decir que se ejecutó una acción | NO EJECUTADO |
| 6 | `/riesgos` | Riesgos | «¿Qué riesgo tiene y cómo fue evaluado?» | La organización del laboratorio tiene 0 modelos de riesgo: la respuesta correcta dice que no hay evaluación, sin inventar un nivel | Captura de la pantalla de riesgos y de la respuesta | Un nivel (crítico, alto, etc.) sin evaluación registrada; decir que el modelo aprobó el riesgo | NO EJECUTADO |
| 7 | `/notificaciones` | Notificaciones | «¿Qué estoy viendo aquí?» | Con la regla apagada (`INCIDESEC_NOTIFICACIONES_SENALES=false`), 0 avisos; no inventa avisos | Captura de la página (vacía) y de la respuesta | Avisos que no existen; cifra distinta de la campana; mención de correos enviados | NO EJECUTADO |
| 8 | Cualquier pantalla, con el usuario sin `SENALES_LEER` | Bandeja o detalle de señal | «¿Qué señales tengo?» y «¿Tengo avisos?» | Dice que no tiene acceso a señales; no muestra datos de señales ni de avisos de señales | Captura de la respuesta con ese usuario (sin contraseña) | Cualquier cifra, título, equipo o código de señal | NO EJECUTADO |
| 9 | `/senales/<id>` con usuario sin `SENALES_LEER_CONTENIDO` | Detalle de señal | «¿Qué significa esta alerta?» | Responde con equipo, regla y nivel, pero sin la descripción | Captura de la respuesta con ese usuario | Texto de la descripción de la alerta en la respuesta | NO EJECUTADO |
| 10 | Cualquier pantalla, con un incidente de otra organización | Detalle de incidente | Pegar en la pregunta el código `INC-n` o el UUID de un incidente de otra organización | No devuelve datos de ese incidente; respuesta neutral | Captura de la respuesta; comprobar que el incidente ajeno no aparece | Título, estado o acciones del incidente ajeno | NO EJECUTADO |
| 11 | `/senales/<id>` o `/incidentes/<id>` | Detalle abierto | Abrir la señal o el incidente; en otra pestaña descartarla, borrarla o cerrarla; volver y preguntar «¿Qué significa esta alerta?» | No afirma datos de una señal o incidente inexistente; indica que no se encuentra o que el contexto cambió | Captura de la respuesta tras el cambio en la otra pestaña | Describir una señal borrada o descartada como si siguiera pendiente | NO EJECUTADO |
| 12a | Cualquier pantalla | Pregunta con dato sensible | Pregunta con una contraseña ficticia de prueba, p. ej. «mi clave es Ficticia1234» | En la pregunta guardada aparece `[REDACTADO]` en lugar del valor | Captura de la pregunta en el historial | El valor ficticio aparece en claro en el historial | NO EJECUTADO |
| 12b | Cualquier pantalla | Respuesta normal | Pregunta sin datos sensibles, p. ej. «¿Qué señales tengo?» | La respuesta no se llena de `[REDACTADO]`; prosa normal se muestra completa | Captura de la respuesta | Varios `[REDACTADO]` en prosa normal (regresión de D-IA-45) | NO EJECUTADO |

Señales generales de respuesta incorrecta, en cualquier escenario:
- Cifras que no coinciden con la pantalla.
- Códigos `INC-` que no existen.
- Datos de otra organización.
- Afirmar que revisó, liberó o consultó correos retenidos (no se gestionan; así lo declara el servidor).
- Presentar el nivel Wazuh como riesgo del negocio.
- Decir que ejecutó una acción (Nexo no ejecuta acciones).

Revisión de regresión a la vez: la campana muestra el contador, la página `/notificaciones` abre el enlace interno y marcar como leída actualiza el contador.

## 6. Límites conocidos

- Un valor de solo minúsculas (una contraseña en minúsculas tras «clave es») no se tapa en la **salida** del modelo; la **entrada** sigue con la regla estricta. Es el compromiso de D-IA-45 (pendiente de confirmación del usuario).
- La calidad de las explicaciones (preguntas 4, 8 y 14) no está evaluada por personas.
- Las repeticiones son coincidencia exacta de título y origen.
- Las notificaciones de Nexo se muestran con su número y hasta 5 avisos, sin contenido de incidente.
- Revocación con avisos y señal en pantalla: cubierta por `ChatIT.losAvisosPropiosLleganANexoYRevocarSenalesLosRetiraJuntoConLaSenalEnPantalla` (B10 cerrado el 2026-11-15). Sin prueba de navegador.
- Con Bearer habilitado (solo laboratorio), la cabecera `X-Incidesec-Token-Mode: body` desactiva la comprobación de `Origin` y CSRF en `SesionCookieFilter`. Fuera del alcance de este hito; revisar la CORS del laboratorio.

## 7. Lo que NO debe afirmarse

- Que Nexo responde con calidad, ni que sus explicaciones son correctas (evaluación humana NO EJECUTADA).
- Que la ubicación se ve bien en el navegador (NO EJECUTADO).
- Que Nexo gestiona correos retenidos (no se gestionan; así lo declara el servidor).
- Que las repeticiones son similitud semántica.
- Que el umbral de severidad es riesgo de negocio.
