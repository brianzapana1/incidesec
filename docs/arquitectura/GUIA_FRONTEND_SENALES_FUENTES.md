# Guía del frontend: bandeja de señales y fuentes de integración (C6)

Estado: **IMPLEMENTADO y PROBADO con API simulada** (Vitest + jsdom, `fetch` simulado). **NO VALIDADO**: sin navegador, sin backend real en esta prueba, sin E2E, sin revisión de usabilidad ni de contraste. Fecha: 2026-11-10. Cambios sin commit al redactar; último commit del backend de C5: `372bab0`.

Guía de referencia del backend: `docs/arquitectura/GUIA_COMPLETA_MODULO_SENALES.md` (C5) y `docs/arquitectura/GUIA_COMPLETA_MODULO_INTEGRACIONES.md` (C1). Guía general del frontend: `docs/arquitectura/GUIA_COMPLETA_FRONTEND.md`.

---

## 1. Propósito y alcance

Dos pantallas nuevas sobre endpoints que ya existen:
- **Bandeja de señales** (`/senales`, `/senales/:id`): listado con filtros, detalle técnico, revisión (revisar, descartar, falso positivo, reabrir) y asociación o desasociación con incidentes.
- **Fuentes de integración** (`/integraciones/fuentes`): listado, alta, modificación, activación y desactivación de fuentes CORREO, WAZUH y API.

Fuera de alcance (no hay endpoint ni código): credenciales de colector (propuesta V4 sin aplicar), agentes Wazuh (propuesta V5 sin aplicar), estado de conexión con cualquier fuente, ingesta de señales desde la interfaz, creación manual de señales.

Regla del proyecto: la interfaz no inventa endpoints, no calcula riesgo y no presenta como válido lo que el servidor no ha confirmado.

---

## 2. Archivos

Todo bajo `frontend/src/features/`.

| Archivo | Responsabilidad |
|---|---|
| `senales/api/senalesApi.ts` | Única capa HTTP de señales (`/api/senales`). Codifica los ids de la URL |
| `senales/types.ts` | Contratos (`SenalResumen`, `SenalDetalle`, `Asociacion`, `EstadoSenal`, `FiltroSenales`) |
| `senales/hooks/useSenales.ts` | Consultas (`useSenales`, `useSenal`) y mutaciones; invalidan `['senales']` e `['incidentes']` |
| `senales/pages/SenalesPage.tsx` | Bandeja: filtros en la URL, paginación, estados vacío, error y carga |
| `senales/pages/SenalDetailPage.tsx` | Detalle: procedencia, datos técnicos, asociaciones, historial y acciones |
| `senales/components/DatosTecnicos.tsx` | Pares clave/valor como texto (React escapa el contenido) |
| `senales/components/EstadoSenalBadge.tsx` | Etiqueta de estado |
| `senales/components/MotivoDialog.tsx` | Diálogo de motivo (obligatorio o opcional según la acción) |
| `senales/senales.test.tsx` | 10 pruebas (ver §11) |
| `fuentes/api/fuentesApi.ts` | Única capa HTTP de fuentes (`/api/integraciones/fuentes`) |
| `fuentes/types.ts` | Contratos y reglas de tipo/modo (`MODOS_POR_TIPO`, `CONFIG_POR_TIPO`) |
| `fuentes/hooks/useFuentes.ts` | Consultas y mutaciones de fuentes |
| `fuentes/pages/FuentesPage.tsx` | Tabla, activar/desactivar, panel «Funciones aún no disponibles» |
| `fuentes/components/FuenteFormDialog.tsx` | Alta y modificación en `<dialog>` modal |
| `fuentes/fuentes.test.tsx` | 5 pruebas (ver §11) |

Rutas y navegación:
- `frontend/src/app/routes.tsx`: `senales` y `senales/:id` con `RequirePermission permiso="SENALES_LEER"`; `integraciones/fuentes` con `RequirePermission permiso="FUENTES_LEER"`.
- `frontend/src/features/shell/navigation.ts`: entradas «Señales» (operación, `SENALES_LEER`) y «Fuentes de integración» (administración, `FUENTES_LEER`).
- `frontend/src/i18n/locales/es.ts` (base) y `en.ts` (tipado por el primero): claves `senales.*` y `sources.*`.

---

## 3. Rutas, guardas y permisos

| Ruta | Guarda de ruta | Acciones visibles según permiso |
|---|---|---|
| `/senales` | `SENALES_LEER` | Solo lectura |
| `/senales/:id` | `SENALES_LEER` | Revisar, descartar, falso positivo, reabrir: `SENALES_REVISAR`. Asociar y desasociar: `SENALES_ASOCIAR`, `INCIDENTES_LEER` **e** `INCIDENTES_SEGUIMIENTO` (`SenalDetailPage.tsx`, D-C5-14). Código, título y estado del incidente: `INCIDENTES_LEER` |
| `/integraciones/fuentes` | `FUENTES_LEER` | Alta, modificación, activar y desactivar: `FUENTES_GESTIONAR` |

Notas:
- El contenido sensible (remitente, destinatario, asunto, `payloadOriginal`, nombres de adjuntos) lo decide el **servidor**, no la interfaz. La interfaz muestra el aviso «Contenido sensible oculto» cuando el detalle llega con `payloadOriginal` nulo. No consulta `SENALES_LEER_CONTENIDO` en el cliente. Sin ese permiso el servidor también envía `descripcion` e `identificadorExterno` como `null` (D-C5-13); la interfaz no los inventa.
- Ocultar un botón no es control de acceso: el backend exige el permiso en cada endpoint (`@PreAuthorize`).

---

## 4. Estados y reglas de presentación

Estados de señal (`EstadoSenal`): `PENDIENTE`, `REVISADA`, `DESCARTADA`, `FALSO_POSITIVO`, `ASOCIADA`.

| Estado actual | Revisar | Descartar | Falso positivo | Reabrir | Asociar | Desasociar |
|---|---|---|---|---|---|---|
| `PENDIENTE` | Sí | Sí | Sí | No | Sí | No (no hay asociación) |
| `REVISADA` | No (ya revisada) | Sí | Sí | No | Sí | No |
| `DESCARTADA` | No | No | No | Sí | No | No |
| `FALSO_POSITIVO` | No | No | No | Sí | No | No |
| `ASOCIADA` | No (409 si se intenta) | No | No | No | Sí (varios incidentes) | Sí, por asociación |

Las reglas de la tabla reflejan el backend (`SenalService`). Tras desasociar la última asociación, la señal queda en `PENDIENTE` (no en `REVISADA`; ajuste de 2026-11-10, D-C5-12): la interfaz muestra el estado que devuelve el servidor, sin suponerlo. La interfaz oculta las acciones que el servidor rechazaría; si aun así llega un 409, se muestra el error traducido.

Incidentes en estado final (`CERRADO`, `FALSO_POSITIVO`): el selector de asociación no los ofrece. El botón **Desasociar** de una asociación con incidente final **sí aparece** (solo se comprueban los permisos); el servidor responde 409 `INCIDENTE_FINAL` y la interfaz muestra ese error. Es una mejora pendiente, no un fallo de seguridad.

---

## 5. Fuentes: reglas de presentación

- Tipos y modos según `fuentes/types.ts`: CORREO solo `PUSH`; WAZUH solo `PULL`; API `PUSH` o `PULL`. El servidor sigue validando.
- Intervalo solo para `PULL`, entre 30 y 86400 s.
- **Ninguna contraseña ni secreto en el formulario.** El campo «referencia del secreto» pide solo el identificador en el gestor de secretos (`[A-Za-z0-9_./:-]`, hasta 250). La API no devuelve esa referencia: la tabla muestra «Con referencia» o «Sin referencia».
- Tipo y clave no se pueden cambiar después de crear.
- Una fuente **activa** no se modifica: el botón «Modificar» está deshabilitado con un título que indica desactivarla antes. Si llega un 409 `FUENTE_ACTIVA`, se muestra como error.
- Activar una fuente incompleta responde 409 `FUENTE_INCOMPLETA`: la interfaz muestra el error y **no** un éxito. La fuente sigue inactiva.
- Panel «Funciones aún no disponibles»: credenciales de colector (V4 sin aplicar), agentes Wazuh (V5 sin aplicar) y estado de conexión (sin endpoint). No hay ningún indicador de conexión inventado.

---

## 6. Llamadas HTTP consumidas

Solo estos endpoints existen en el backend (`SenalController` y `FuenteController`):

| Método y ruta | Función del cliente | Permiso del servidor |
|---|---|---|
| `GET /api/senales` | `senalesApi.listar` | `SENALES_LEER` |
| `GET /api/senales/{id}` | `senalesApi.detalle` | `SENALES_LEER` |
| `POST /api/senales/{id}/revisar` | `senalesApi.revisar` (nota opcional) | `SENALES_REVISAR` |
| `POST /api/senales/{id}/descartar` | `senalesApi.descartar` (motivo) | `SENALES_REVISAR` |
| `POST /api/senales/{id}/falso-positivo` | `senalesApi.falsoPositivo` (motivo) | `SENALES_REVISAR` |
| `POST /api/senales/{id}/reabrir` | `senalesApi.reabrir` (motivo) | `SENALES_REVISAR` |
| `POST /api/senales/{id}/asociaciones` | `senalesApi.asociar` (`incidenteId`, motivo) | `SENALES_ASOCIAR` + `INCIDENTES_LEER` + `INCIDENTES_SEGUIMIENTO` |
| `POST /api/senales/{id}/asociaciones/{incidenteId}/desasociar` | `senalesApi.desasociar` (motivo) | `SENALES_ASOCIAR` + `INCIDENTES_LEER` + `INCIDENTES_SEGUIMIENTO` |
| `GET /api/integraciones/fuentes` | `fuentesApi.listar` | `FUENTES_LEER` |
| `POST /api/integraciones/fuentes` | `fuentesApi.crear` | `FUENTES_GESTIONAR` |
| `PUT /api/integraciones/fuentes/{id}` | `fuentesApi.actualizar` | `FUENTES_GESTIONAR` |
| `POST /api/integraciones/fuentes/{id}/activar` | `fuentesApi.activar` | `FUENTES_GESTIONAR` |
| `POST /api/integraciones/fuentes/{id}/desactivar` | `fuentesApi.desactivar` | `FUENTES_GESTIONAR` |

La organización nunca se envía desde el cliente: sale de la sesión en el servidor. Los ids de la URL se codifican con `encodeURIComponent`.

Lectura de la lista de incidentes para el selector de asociación: `GET /api/incidentes` con `pagina=0` y `tamano=100` (`incidentsApi.listar`). Requiere `INCIDENTES_LEER` y solo se hace al abrir el diálogo de asociar y si el usuario puede asociar. El selector filtra en cliente los finales y los ya asociados.

---

## 7. Seguridad de la interfaz

- **Sin `fetch` en componentes.** Todo pasa por `shared/api/http.ts` (`peticion`), que usa `credentials: 'include'` y la cabecera `X-XSRF-TOKEN` en peticiones no seguras.
- **Sin storage de datos.** No se usa `localStorage` ni `sessionStorage` para señales ni fuentes.
- **Contenido no confiable como texto.** Los valores de correo, Wazuh, adjuntos y `payloadOriginal` se muestran con `DatosTecnicos` (React escapa). Una prueba comprueba que un intento de inyección no se interpreta.
- **Sin secretos en formularios.** Ver §5.
- **Errores.** `mensajeDeError` traduce el código del servidor. Un error nunca se presenta como éxito.
- **Ids en la URL.** Se codifican antes de construir la ruta.

---

## 8. Estado de la lista y filtros

- Filtros en la URL (`q`, `origen`, `estado`, `desde`, `hasta`, `sevMin`, `sevMax`, `pagina`): compartibles y navegables con atrás y adelante.
- Página por defecto de 20 filas (`TAMANO_SENALES`); la página se limita a 0–1000 en el cliente.
- Estados visibles: carga, error con reintento, vacío real («no inventa señales») y resultados.
- Cambiar filtros reinicia la página a 0.

---

## 9. Internacionalización y tema

- Todo texto visible sale de `src/i18n/locales/es.ts` y `en.ts`. Las claves de señales están bajo `senales.*` y las de fuentes bajo `sources.*`. Las etiquetas de campo técnicas usan `senales.fields.<clave>` con `defaultValue` (la clave si no hay traducción). En los ajustes de 2026-11-10 se añadieron las claves de campos técnicos que faltaban.
- Cambiar de idioma no recarga la página.
- Colores solo por tokens (`styles/tokens.css`) mediante clases de Tailwind existentes.

---

## 10. Errores que la interfaz traduce o muestra

| Código del servidor | Dónde | Mensaje |
|---|---|---|
| `NO_ENCONTRADO` (404) | Detalle y acciones | Error traducido; el detalle no se muestra como éxito |
| `ESTADO_INVALIDO` (409) | Transiciones | Error traducido |
| `SENAL_ASOCIADA` (409) | Revisar una señal asociada | Error traducido |
| `SENAL_YA_ASOCIADA` (409) | Asociar de nuevo la misma pareja | Error traducido; la señal **no** aparece asociada (prueba) |
| `INCIDENTE_FINAL` (409) | Asociar o desasociar | Error traducido |
| `VALIDACION_FALLIDA` (400) | Motivo vacío | Error traducido |
| `FILTRO_INVALIDO` (400) | Parámetros de la bandeja | Error traducido |
| `FUENTE_ACTIVA` (409) | Modificar una fuente activa | Error traducido (el botón está deshabilitado antes) |
| `FUENTE_INCOMPLETA` (409) | Activar | Error traducido; la fuente sigue inactiva. La respuesta incluye motivos que la interfaz todavía no lista (hallazgo abierto) |
| `FUENTE_DUPLICADA` (409) | Crear con clave repetida | Error traducido |
| 403 | Acciones sin permiso | El botón no aparece; si llega un 403, error traducido |

---

## 11. Pruebas

| Archivo | Casos | Qué verifica |
|---|---|---|
| `senales/senales.test.tsx` | **10** (`it(`) | Lista con filtros como parámetros y sin organización; estado vacío; error con reintento; 403 de ruta sin `SENALES_LEER` sin consultar la API; aviso de contenido oculto; texto sin interpretar; acciones según permiso y estado; descartar exige motivo y relee el detalle; 409 al asociar muestra error y no asociación; asociaciones sin `INCIDENTES_LEER` no revelan el título |
| `fuentes/fuentes.test.tsx` | **5** (`it(`) | Lista sin secretos y con funciones pendientes declaradas; alta con campos permitidos; referencia como identificador con advertencia; 409 al activar y la fuente sigue inactiva; fuente activa no modificable |

Total de la suite del frontend tras C6, comunicado por el agente principal y confirmado en la última comunicación: **264 pruebas, todas pasan**, con `tsc -b`, `eslint` y `pnpm build` sin errores. **Recuento del documentador:** 15 casos nuevos (10 + 5), frente a los 9 + 5 comunicados; la cifra de `senales.test.tsx` se corrige aquí a 10. Las cifras no se reejecutaron.

Límites de estas pruebas:
- **API simulada.** No hay backend real ni navegador. No prueban CORS, cookies, CSRF ni el comportamiento de la base.
- Sin E2E: no hay Playwright ni otra herramienta de navegador instalada. La instalación es una decisión pendiente del estudiante (dependencia de desarrollo).
- No hay pruebas de contraste ni de usabilidad.

---

## 12. Postman

Las peticiones de la bandeja están en la carpeta `8i` de `backend/postman/IncideSec.postman_collection.json` (29 peticiones tras este ajuste). Las de fuentes, en `8h` (17). **Ninguna está ejecutada.** Ver `docs/pruebas/GUIA_POSTMAN_WINDOWS.md` §4.10 y §4.11.

---

## 13. Limitaciones y pendientes

- **NO VALIDADO** en navegador ni con datos reales de Postfix, Rspamd o Wazuh.
- **[2026-11-14, SIN COMMIT]** El chat (`usePaginaActual.ts`) envía a Nexo los filtros de la URL de `/senales`, y la página de fuentes muestra «Última consulta» con `ultimoSondeoAt` y `ultimoSondeoOk` (la tabla de §4 y el contrato de §6 no cambian). Sin prueba en navegador: NO VALIDADO. Detalle en `docs/ia/NEXO_CONTEXTO_VALIDACION_REAL.md`.
- Botón **Desasociar** visible con incidente final (ver §4).
- Hallazgos de la auditoría de los ajustes, ABIERTOS (2026-11-10; no verificados en navegador):
  - Botones repetidos sin nombre de fila (lectores de pantalla) y foco no devuelto al disparador al cerrar los diálogos (accesibilidad).
  - Un aviso de éxito puede quedar visible tras un fallo posterior.
  - `FUENTE_INCOMPLETA` no lista los motivos.
  - Faltan pruebas de interfaz de desasociar y de edición de fuente.
- Sin paginación de fuentes (la API devuelve la lista completa de la organización).
- El selector de asociación solo consulta los primeros 100 incidentes. Una organización con más incidentes no verá los demás en el diálogo (POR VERIFICAR el comportamiento con volumen real).
- Sin indicador de conexión: no hay endpoint.
- Sin pruebas de concurrencia en la interfaz.
- La decisión sobre instalar Playwright para E2E sigue pendiente.

---

## 14. Checklist de cierre del frontend C6

- [x] Rutas protegidas con permisos (`routes.tsx`).
- [x] Menú con permisos (`navigation.ts`).
- [x] Sin `fetch` en componentes; HTTP solo en `api/` y `shared/api/http.ts`.
- [x] Sin storage de datos sensibles.
- [x] Contenido como texto.
- [x] Errores traducidos; 409 no se muestra como éxito.
- [x] i18n ES y EN.
- [x] Pruebas unitarias de la interfaz con API simulada (15 casos nuevos; comunicado 264 en la suite).
- [ ] Revisión en navegador.
- [ ] E2E.
- [ ] Contraste y usabilidad.
- [ ] Ejecución de las peticiones de Postman contra el backend.
