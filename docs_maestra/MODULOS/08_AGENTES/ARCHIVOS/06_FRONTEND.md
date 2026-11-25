# 08_AGENTES — Frontend que consume el módulo

> Código: `frontend/src/features/agentes/` (`api/agentesApi.ts` 32 líneas, `hooks/useAgentes.ts` 10, `pages/AgentesPage.tsx` 170), `app/routes.tsx` (línea 52), `features/shell/navigation.ts` (línea 27) y textos en `i18n/locales/es.ts` (bloque `agents`, líneas 752–765). Verificado el 2026-11-25 en `b4b71e8`.
>
> Plantilla A–J adaptada a React (componentes, *hooks*, estado, efectos, HTTP y errores). Conceptos en negrita: `../07_CONCEPTOS_CLAVE.md`.

## 0. Dónde vive y por qué

- Arquitectura por funcionalidad (`CLAUDE.md`, «Frontend»): `features/agentes/{api,hooks,pages}`. El HTTP vive **solo** en `api/` y en `shared/api/http.ts`; el componente no llama a `fetch`.
- La sesión viaja en una cookie HttpOnly; el frontend nunca ve el token. `peticion` añade `credentials: 'include'` y `X-XSRF-TOKEN` en los métodos no seguros (detalle en `../../01_SEGURIDAD/`).
- **El backend vuelve a autorizar todo**: ocultar un botón no es un control de seguridad (Javadoc de `AgentesPage`, línea 19).

## 1. `api/agentesApi.ts`

### 1.1 Tipos (líneas 3–21)

| Tipo | Contenido | Relación con el backend |
|---|---|---|
| `EstadoVinculacion` | Unión `'SOLICITADO' \| 'APROBADO' \| 'RECHAZADO' \| 'REVOCADO'` | Igual que el `CHECK` y que `Set.of(...)` de `AgenteService.listar` (H-AGE-08: cuarta copia de la lista) |
| `ESTADOS_VINCULACION` | Arreglo con los 4 valores | Opciones del filtro |
| `interface Agente` | 11 campos: `id`, `fuenteId`, `activoId`, `wazuhAgentId`, `nombreEquipo`, `estadoVinculacion`, `estadoConexion` (unión de 4), `solicitadoAt`, `aprobadoAt`, `revocadoAt`, `motivoRevocacion` | **Subconjunto** de los 16 de `AgenteResponse`: omite `solicitadoPor`, `aprobadoPor`, `ultimaConexionAt`, `revocadoPor` y `version`, que el JSON sí trae (TypeScript no los rechaza; simplemente no se tipan) |
| `PaginaAgentes` | `{contenido, pagina, tamano, total}` | `PaginaResponse<AgenteResponse>` |

El comentario de la línea 3 declara la fuente: «Contrato real de AgenteController (agentes/web/dto/AgenteDtos.java)».

### 1.2 Constantes y funciones (líneas 23–32)

- `base = '/api/integraciones/agentes-wazuh'` y `ruta(id) = base + '/' + encodeURIComponent(id)`: **`encodeURIComponent`** escapa el id antes de meterlo en la URL (defensa ante un id manipulado con `/` o `?`).
- `agentesApi.listar(estado?)` → `GET base?estado=<codificado>&tamano=100` o `GET base?tamano=100`. Siempre pide **100**, el máximo que acepta el backend, y **nunca pagina** (no envía `pagina`): con más de 100 agentes la pantalla mostraría solo los 100 más recientes (H-AGE-09).
- `solicitar(d)` → `POST base` con `{fuenteId, nombreEquipo, wazuhAgentId?}`.
- `aprobar(id, d)` → `POST ruta(id)/aprobar` con `{passwordActual, wazuhAgentId?}`.
- `rechazar(id, motivo)` → `POST ruta(id)/rechazar` con `{motivo}`.
- `revocar(id, d)` → `POST ruta(id)/revocar` con `{passwordActual, motivo}`.
- **No existen** funciones para `GET /{id}` ni `PUT /{id}/activo` (H-AGE-09).
- **E.** Todas delegan en `peticion<T>(ruta, {metodo, cuerpo})` de `shared/api/http.ts`, que serializa el cuerpo, añade las cabeceras y convierte un error HTTP en una excepción que `mensajeDeError` traduce.

## 2. `hooks/useAgentes.ts`

### 2.1 `useAgentes(estado: string)` (línea 4)

- **A.** *Hook* que devuelve `useQuery({ queryKey: ['agentes', estado], queryFn: () => agentesApi.listar(estado || undefined) })`.
- **B.** Leer y **almacenar en caché** la lista con **TanStack Query**.
- **D.** La clave incluye el filtro: cambiar el estado crea otra entrada de caché y dispara otra consulta. `estado || undefined`: la cadena vacía significa «todos».
- **F.** Objeto de consulta con `data`, `isError`, `error`, `isSuccess`…

### 2.2 `useAccionAgente<A>(fn: (a: A) => Promise<unknown>)` (líneas 7–10)

- **A.** *Hook* genérico que devuelve `useMutation({ mutationFn: fn, onSuccess: () => void qc.invalidateQueries({ queryKey: ['agentes'] }) })`.
- **B.** Ejecutar una acción y, si tiene éxito, **invalidar** todas las listas `['agentes', …]` para releerlas del servidor: «el estado mostrado es siempre el real» (comentario, línea 6). No hay actualización optimista.
- **D.** `void` descarta la promesa de `invalidateQueries` a propósito.

## 3. `pages/AgentesPage.tsx` (componente `AgentesPage`, exportación por defecto)

### 3.1 Estado y datos (líneas 21–54)

| Línea | Elemento | Explicación |
|---:|---|---|
| 22–23 | `useTranslation()`, `useAuth()` | Textos de `es.ts`/`en.ts`; `tienePermiso(codigo)` del perfil |
| 24–25 | `estado` + `useAgentes(estado)` | Filtro y lista |
| 26–28 | `useFuentes(tienePermiso('FUENTES_LEER'))`, `wazuh`, `nombreFuente(id)` | Carga las fuentes **solo** si hay permiso; filtra las `WAZUH`; muestra el nombre o «Fuente no visible» |
| 29–30 | `puedeSolicitar`, `puedeAprobar` | `AGENTES_SOLICITAR` y `AGENTES_APROBAR` |
| 32–38 | `sol` (formulario) y `solicitar = useAccionAgente(...)` | Envía `nombreEquipo.trim()` y `wazuhAgentId.trim() || undefined`; `enviarSolicitud` hace `preventDefault`, `mutate` y vacía el formulario al terminar con éxito |
| 40–45 | `accion` (`{tipo, agente}` o `null`), `datos` (`password`, `motivo`, `wazuhAgentId`) y `ejecutar = useAccionAgente((a) => …)` | Un ternario elige `aprobar`, `rechazar` o `revocar` según `a.tipo` |
| 46–50 | `abrir(a)` | `ejecutar.reset()` (borra el error anterior), precarga el id técnico de la solicitud y abre el formulario |
| 51–54 | `confirmar(e)` | `mutate(accion)`; al éxito cierra y **borra la contraseña** del estado |

### 3.2 Renderizado (líneas 56–169)

1. Encabezado y `Alert` con `agents.notConnected`: «Un agente aprobado aquí es una autorización administrativa: no significa que esté instalado ni conectado…».
2. **Formulario de solicitud** (solo si `puedeSolicitar`):
   - sin `FUENTES_LEER` → mensaje `agents.needSources`;
   - con fuentes cargadas y ninguna `WAZUH` → `agents.noWazuhSource`;
   - si no: `<select required>` de fuentes Wazuh; `Field` del nombre (`required`, `maxLength=200`); `Field` del id técnico (`maxLength=100`, `pattern="[A-Za-z0-9._\-]*"`, mismo alfabeto que el backend); botón deshabilitado sin fuente o sin nombre.
   - error → `Alert tipo="error"` con `mensajeDeError(solicitar.error, t).texto`; éxito → `agents.requested`.
3. **Lista**: `<select>` de estado; error, vacío o tabla con nombre, id técnico (o `—`), fuente, vinculación, conexión, fecha (`fechaHora`) y, si `puedeAprobar`, acciones: `Aprobar`/`Rechazar` si `SOLICITADO`; `Revocar` si `APROBADO`. Los textos del estado salen de `agents.states.*` y `agents.connections.*`.
4. **Formulario de confirmación** (si `accion`):
   - id técnico obligatorio (`pattern` con `+`) **solo** al aprobar una solicitud sin id;
   - motivo (`maxLength=1000`) en rechazar y revocar;
   - contraseña (`type="password"`, `autoComplete="current-password"`, `maxLength=128`) en aprobar y revocar;
   - error del backend traducido; botón principal y «Cancelar» (que también borra los datos).

- **Seguridad en la interfaz:**
  - React escapa el texto de `nombreEquipo` y `motivo` al renderizar (no se usa `dangerouslySetInnerHTML`);
  - la contraseña solo vive en el estado del componente y se borra al terminar o cancelar; nunca va a `localStorage`;
  - los límites `maxLength` y `pattern` son ayuda de usabilidad: la validación real es la del backend.
- **Comentario desactualizado** (líneas 16–20): dice que «la conexión real con Wazuh (cliente PULL) aún no existe»; existe (`WazuhPullService`), aunque apagado por defecto. El texto visible `agents.notConnected` **sí** está actualizado (H-AGE-03).

## 4. Ruta y navegación

- `app/routes.tsx`, línea 52: `{ path: 'integraciones/agentes', element: <RequirePermission permiso="AGENTES_LEER"><AgentesPage /></RequirePermission> }`. Sin el permiso se muestra «No tiene acceso» y **no** se consulta la API (prueba `sin AGENTES_LEER la ruta queda protegida…`).
- `features/shell/navigation.ts`, línea 27: entrada `agents`, icono `Cpu`, sección `administracion`, `implementado: true`.
- `features/fuentes/components/VerificacionPanel.tsx`, línea 72: enlace «ir a agentes» tras verificar una fuente Wazuh.
- `features/ia/hooks/usePaginaActual.ts`, línea 10: la ruta se asocia a la pantalla `AGENTES` del asistente.

## 5. Cierre para la defensa

**Explicación oral (~1 minuto).** «La pantalla de agentes usa tres piezas: `agentesApi` con las llamadas HTTP, dos *hooks* de TanStack Query para leer y para ejecutar acciones, y la página. Tras cada acción, la lista se vuelve a pedir al servidor, así que nunca muestra un estado inventado. Los botones aparecen según los permisos, pero el backend vuelve a comprobarlo todo. La página avisa que aprobar no es lo mismo que estar conectado. Aprobar y revocar piden la contraseña, que se borra del estado al terminar.»

**Preguntas difíciles.**
1. *Si edito el HTML y muestro el botón «Aprobar», ¿puedo aprobar?* No: el backend responde `403` sin `AGENTES_APROBAR` y `403 REAUTENTICACION_REQUERIDA` con una contraseña incorrecta.
2. *¿Por qué no se actualiza la tabla localmente tras aprobar?* Para mostrar siempre el estado real (incluidos `aprobadoAt` y el id técnico definitivo); se invalida la caché y se relee.
3. *¿Qué pasa con más de 100 agentes?* La pantalla solo muestra los 100 más recientes del filtro: no hay paginación en la interfaz (H-AGE-09).

**Errores conceptuales a evitar.**
- Decir que el frontend valida la seguridad.
- Decir que la pantalla conoce el token de sesión.
- Decir que la pantalla permite asociar activos: ese endpoint existe en el backend, pero no en la interfaz.
