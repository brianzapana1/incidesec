# 05_EVIDENCIAS — Frontend `features/evidencias`

> Código: `frontend/src/features/evidencias/` (5 archivos de producción y 1 de pruebas) más el montaje en `frontend/src/features/incidents/pages/IncidentDetailPage.tsx` (línea 13, import; línea 89, uso) y los textos `evid.*` de `frontend/src/i18n/locales/es.ts` (líneas 241–254) y `en.ts`. Verificado el 2026-11-25 en `main` (`2709d22`); último commit del directorio: `5728ce7` (2026-11-09). **No se ejecutó ninguna prueba ni el navegador en esta tarea.**
>
> Plantilla A–J abreviada para funciones del frontend. Reglas del proyecto (`CLAUDE.md`, «Frontend»): HTTP solo en `api/` y `shared/api/http.ts`; sin `fetch` en componentes; ningún texto visible fuera de `src/i18n/locales`; la sesión viaja en una cookie HttpOnly.

## 0. Los archivos

### 0.1 Dónde viven y por qué

| Archivo | Líneas | Capa | Responsabilidad |
|---|---:|---|---|
| `types.ts` | 18 | tipos | `EstadoEvidencia` y la interfaz `Evidencia` (espejo de `EvidenciaResponse`) |
| `api/evidenciasApi.ts` | 18 | `api/` | Las 4 llamadas HTTP (solo aquí) |
| `hooks/useEvidencias.ts` | 26 | `hooks/` | TanStack Query: lectura y dos mutaciones |
| `components/EvidenciasPanel.tsx` | 189 | `components/` | Panel completo: lista, alta, descarga con verificación y cambio de estado |
| `evidencias.test.tsx` | 206 | prueba | 17 casos con `fetch` simulado (`08_PRUEBAS.md`) |

- **Por qué `features/evidencias`:** arquitectura por funcionalidad (`features/<x>/{api,components,hooks,pages,schemas}`); no hay `pages/` ni `schemas/` porque el panel vive dentro del detalle del incidente y el único formulario es un `<select>` y un `<input type="date">`.
- **Quién lo usa:** `IncidentDetailPage` renderiza `<EvidenciasPanel incidenteId={id} cerrado={esFinal(i.estado)} />` (línea 89), dentro de la página del detalle (que exige `INCIDENTES_LEER`). No hay ruta ni entrada de navegación propias.
- **A quién llama:** `peticion` de `@/shared/api/http` (`fetch` con `credentials: 'include'`, cabecera `X-XSRF-TOKEN` en los métodos no seguros y el `FormData` enviado tal cual, `http.ts:90-116`), `useAuth().tienePermiso`, `mensajeDeError` (`shared/lib/errores.ts`), `fechaHora`, `Alert`, `Button`.
- **Seguridad:** `tienePermiso('EVIDENCIAS_LEER')` y `('EVIDENCIAS_GESTIONAR')` **solo muestran u ocultan** acciones; la autorización real la impone el backend (comentario de las líneas 34–36). No se guarda nada en `localStorage`/`sessionStorage`. El panel **no** muestra `rutaPrivada` (no la recibe).

### 0.2 Conceptos que aparecen por primera vez aquí

| Concepto | Definición simple | Definición técnica | En IncideSec |
|---|---|---|---|
| **TanStack Query** | Una biblioteca que pide datos y los recuerda | `useQuery`/`useMutation` con caché por clave y reintento | `useEvidencias` (clave `['evidencias', incidenteId]`) |
| **Invalidar caché** | Decirle a la interfaz que vuelva a pedir | `queryClient.invalidateQueries({ queryKey })` | Tras alta o cambio de estado se relee la lista y el historial del incidente |
| **`FormData`** | Los datos de un formulario con archivos | Objeto del navegador que se envía como `multipart/form-data` | `subir` agrega la parte `archivo` |
| **`Blob`** | Un bloque de bytes en el navegador | Objeto con contenido binario inmutable | `descargar` lo recibe y lo guarda con un enlace temporal |
| **Web Crypto (`crypto.subtle.digest`)** | La función de hash del navegador | API estándar que calcula SHA-256 sin bibliotecas | `huella` recalcula la huella en el cliente |
| **`URL.createObjectURL`** | Una dirección temporal para un `Blob` local | URL `blob:` válida solo en esa pestaña | Se usa para disparar la descarga |
| **i18n** | Los textos viven en archivos de idioma | `react-i18next`: `t('evid.title')` | `es.ts` base, `en.ts` tipado por él |
| **Componente controlado** | Un campo cuyo valor lo guarda React | `value` + `onChange` ligados a estado | El `<select>` de estado y la fecha |

## 1. `types.ts` (18 líneas)

- **`export type EstadoEvidencia = 'VIGENTE' | 'RETENIDA' | 'ARCHIVADA'`** (línea 3).
- **`export interface Evidencia`** (líneas 5–18): `id`, `incidenteId`, `nombreOriginal`, `mime: string | null`, `tamanoBytes: number`, `sha256`, `estado: EstadoEvidencia`, `subidaPor`, `subidaPorNombre: string | null` (comentario: «null si la cuenta ya no esta disponible»), `creadaAt: string`, `retencionHasta: string | null`. El comentario de cabecera dice que son «Contratos reales de EvidenciaDtos.java. Nunca incluyen la ruta privada ni organizacionId». Coincide campo a campo con `EvidenciaResponse` (11 campos; `Instant` llega como texto ISO-8601).
- Sin funciones: no hay métodos que documentar.

## 2. `api/evidenciasApi.ts` (18 líneas)

| # | Línea | Elemento | A–J abreviada |
|--:|---:|---|---|
| 2.1 | 4 | `const base = (incidenteId: string) => \`/api/incidentes/${encodeURIComponent(incidenteId)}/evidencias\`` | **B.** Construir la URL base. `encodeURIComponent` evita que un id con `/` o `?` altere la ruta. **E.** Lo usan las cuatro funciones |
| 2.2 | 8 | `listar(incidenteId)` | `GET base` → `peticion<Evidencia[]>`. **Backend:** `EvidenciaController.listar`. **E.** `useEvidencias` |
| 2.3 | 9–13 | `subir(incidenteId, archivo: File)` | Crea `new FormData()`, `datos.append('archivo', archivo)` (el nombre de la parte debe ser `archivo`, igual que `@RequestPart("archivo")`) y `POST` con `cuerpo: datos`. No fija `Content-Type`: el navegador pone el `boundary` (`http.ts:93-95`; la prueba comprueba que `Content-Type` es `undefined`). **Backend:** `registrar`. **E.** `useSubirEvidencia` |
| 2.4 | 15 | `descargar(incidenteId, id)` | `GET …/{id}/archivo` con `{ blob: true }` → `Blob`. El comentario dice «Bytes con el Bearer (un enlace directo no puede enviarlo)»: **obsoleto**, la sesión viaja en cookie (H-EVI-10). **Backend:** `descargar`. **E.** `Tarjeta.descargar` |
| 2.5 | 16–17 | `cambiarEstado(incidenteId, id, estado, retencionHasta?)` | `PATCH …/{id}/estado` con cuerpo `{ estado, retencionHasta }` (si `retencionHasta` es `undefined`, `JSON.stringify` omite la clave). **Backend:** `cambiarEstado`. **E.** `useEstadoEvidencia` |

- **Entradas/salidas:** UUID y datos → promesas; errores como `ApiError`/`NetworkError` (de `http.ts`).
- **No existe** una función para `GET /{id}` (`obtener`): el backend lo ofrece, la interfaz no lo usa.
- **Seguridad:** la organización la pone el servidor desde la sesión; el cliente no la envía.
- **Pruebas:** `evidencias.test.tsx` (subida, descarga con cookies, estado).

## 3. `hooks/useEvidencias.ts` (26 líneas)

| # | Línea | Elemento | A–J abreviada |
|--:|---:|---|---|
| 3.1 | 5 | `clave(incidenteId)` | `['evidencias', incidenteId] as const`: clave de caché |
| 3.2 | 8–9 | `useEvidencias(incidenteId, habilitado)` | `useQuery({ queryKey, queryFn: () => evidenciasApi.listar(incidenteId), enabled: habilitado })`. `habilitado` evita consultar sin `EVIDENCIAS_LEER` (el backend respondería 403). **E.** `EvidenciasPanel` |
| 3.3 | 12–21 | `useMut<A, R>(incidenteId, fn)` | `useMutation({ mutationFn: fn, onSuccess })`. `onSuccess` invalida `['evidencias', incidenteId]` **y** `['incidentes', 'acciones', incidenteId]` (el backend escribe una acción de seguimiento; así el historial de la página se actualiza sin recargar). `void` descarta la promesa |
| 3.4 | 23 | `useSubirEvidencia(incidenteId)` | `useMut(incidenteId, (f: File) => evidenciasApi.subir(incidenteId, f))` |
| 3.5 | 24–26 | `useEstadoEvidencia(incidenteId)` | `useMut(incidenteId, (v: { id; estado; retencionHasta? }) => evidenciasApi.cambiarEstado(incidenteId, v.id, v.estado, v.retencionHasta))` |

## 4. `components/EvidenciasPanel.tsx` (189 líneas)

### 4.1 Imports y constantes (líneas 1–16)

| Líneas | Elemento | Explicación |
|---:|---|---|
| 1–2 | `clsx`, íconos de `lucide-react` (`Archive`, `Download`, `FileUp`, `Lock`, `ShieldCheck`) | Utilidad de clases e íconos (estados y acciones) |
| 3–4 | `useRef`, `useState`, `useTranslation` | Referencia al `<input type="file">`, estado local e i18n |
| 5–9 | `useAuth`, `fechaHora`, `mensajeDeError`, `Alert`, `Button` | Permisos, formato de fecha, traducción de errores y componentes de interfaz |
| 10–12 | `evidenciasApi`, los tres hooks, tipos | Capa de datos |
| 14 | `const MAX_BYTES = 10 * 1024 * 1024` | Tope de comodidad (igual al del backend, pero **duplicado**: no viene de la API) |
| 16 | `type Aviso = { tipo: 'ok' \| 'error' \| 'info'; texto: string; referencia?: string }` | Mensaje mostrado en un `Alert`; `referencia` es el identificador de correlación del servidor |

### 4.2 `tamano(bytes, idioma)` (líneas 18–21)

- **B.** Mostrar un tamaño legible. **D.** `Intl.NumberFormat(idioma, { maximumFractionDigits: 1 })`; `< 1024` → `"N B"`; `< 1 MiB` → KB; si no, MB. **E.** `Tarjeta`. **F.** Texto. **G.** `2048` → `2 KB` (la prueba lo comprueba). **H.** Usa el idioma activo para el separador decimal. **J.** Divide entre 1024 (KiB/MiB) pero rotula KB/MB, por convención del proyecto.

### 4.3 `huella(blob)` (líneas 23–31)

- **B.** Calcular el SHA-256 de lo descargado en el navegador. **D.** (1) `!globalThis.crypto?.subtle` → `null` (por ejemplo, contexto no seguro/HTTP sin TLS). (2) `crypto.subtle.digest('SHA-256', await blob.arrayBuffer())`. (3) Convierte a hexadecimal minúsculo (`toString(16).padStart(2,'0')`). (4) Cualquier excepción → `null`. **E.** `Tarjeta.descargar`. **F.** Cadena de 64 caracteres o `null`. **G.** `null` → «Descarga completada. Este navegador no pudo calcular la huella para verificarla.». **H.** La verificación es **adicional** y no bloquea la descarga. **J.** Carga el archivo completo en memoria (≤ 10 MB).

### 4.4 `EvidenciasPanel({ incidenteId, cerrado })` (líneas 38–100)

- **A.** Componente exportado; props: UUID del incidente y si el incidente es final (`esFinal(i.estado)`).
- **D.**
  1. Líneas 39–45: `t`/`i18n`, `lee = tienePermiso('EVIDENCIAS_LEER')`, `gestiona = tienePermiso('EVIDENCIAS_GESTIONAR')`, `q = useEvidencias(incidenteId, lee)`, `subir = useSubirEvidencia(...)`, `archivo = useRef`, `aviso` (estado).
  2. Línea 47: `if (!lee) return null` (sin permiso no se renderiza **ni se consulta**; los *hooks* se llamaron antes para respetar las reglas de React).
  3. Líneas 66–78: `<section aria-labelledby="evid-titulo">` con el título `Evidencias (N)` y, **solo si `gestiona && !cerrado`**, un `<input type="file" className="sr-only" data-testid="evid-input" aria-label=…>` y un botón «Agregar evidencia» que hace `archivo.current?.click()`.
  4. Líneas 79–80: texto de ayuda (formatos y 10 MB) si se puede subir; nota «El incidente está cerrado: reábralo para agregar evidencias.» si `gestiona && cerrado`.
  5. Línea 81: `Alert` con el último `aviso`.
  6. Líneas 83–97: estados de la consulta: cargando (`role="status"`), error (con `mensajeDeError` y botón «Reintentar» → `q.refetch()`), vacío («Este incidente aún no tiene evidencias.») y lista de `<Tarjeta>` (`key={e.id}`).
- **E.** `IncidentDetailPage`. **F.** JSX. **H.** Las acciones de gestión se ocultan en un incidente cerrado (el backend responde `409` de todos modos).

### 4.5 `elegir(f)` (líneas 49–63; función interna de `EvidenciasPanel`)

- **B.** Validar el archivo en el cliente y subirlo. **C.** `File | undefined` del `onChange`.
- **D.** (1) Limpia el `<input>` (`archivo.current.value = ''`) para permitir elegir el mismo archivo otra vez. (2) `!f` → fin. (3) `setAviso(null)`. (4) `f.size === 0` → aviso «El archivo está vacío.» (5) `f.size > MAX_BYTES` → «El archivo supera los 10 MB.» (sin llamar al servidor). (6) `await subir.mutateAsync(f)` → aviso «Evidencia registrada.»; error → `mensajeDeError(e, t)` con `texto` y `referencia`.
- **G.** Un PDF de 31 bytes → «Evidencia registrada.» y la lista se relee. Un `.exe` → el servidor responde 415 y el texto mostrado es el de `errors.TIPO_NO_PERMITIDO` (**genérico de logotipos**: H-EVI-02).
- **H.** El comentario del código dice «Comodidad: el servidor valida el CONTENIDO real y el tamano.»

### 4.6 `Tarjeta({ evidencia: e, incidenteId, gestiona, idioma })` (líneas 102–189)

- **A.** Componente interno (no exportado), una tarjeta por evidencia.
- **Estado local:** `aviso`, `descargando`, `estado` (valor inicial `e.estado`), `hasta` (fecha elegida). `cambiar = useEstadoEvidencia(incidenteId)`. `Icono` = `Archive` (ARCHIVADA), `Lock` (RETENIDA) o `ShieldCheck`.
- **Contenido:** nombre (`break-words`), estado traducido (`evid.states.*`) y retención si existe (`fechaHora`), botón «Descargar» con `aria-label` «Descargar {nombre}», y una `<dl>` con tamaño, tipo (`e.mime ?? t('common.none')`), fecha y autor (`subidaPorNombre ?? «usuario no disponible»`) y SHA-256 completo (`break-all font-mono`).
- **Gestión (solo `gestiona`, líneas 167–185):** `<select>` con los tres estados; si `estado === 'RETENIDA'`, `<input type="date" min={hoy}>` con ayuda «Opcional. Debe ser una fecha futura.»; botón «Aplicar» **deshabilitado** si `estado === e.estado && (estado !== 'RETENIDA' || !hasta)` (sin cambios).
- **H.** El texto del nombre se muestra como contenido de React (se escapa): un nombre con `<script>` no se ejecuta.

#### 4.6.1 `descargar` (líneas 111–134)

- **D.** (1) `setAviso(null)`, `setDescargando(true)`. (2) `blob = await evidenciasApi.descargar(...)`. (3) `calculada = await huella(blob)`. (4) `url = URL.createObjectURL(blob)`; crea un `<a>` con `href = url`, `download = e.nombreOriginal`, `rel = 'noopener'`, lo agrega al documento, `click()`, `remove()`; `setTimeout(() => URL.revokeObjectURL(url), 10_000)`. (5) Aviso: `calculada === null` → informativo («no pudo calcular»); `calculada === e.sha256.toLowerCase()` → éxito («La huella SHA-256 coincide con la registrada.»); si no → error «Atención: … NO coincide con la registrada.». (6) `catch` → `mensajeDeError` (p. ej. 500 `EVIDENCIA_NO_DISPONIBLE` → «La evidencia no está disponible o su integridad no pudo verificarse.»). (7) `finally` → `setDescargando(false)`.
- **Observación:** el archivo se **entrega al usuario antes de conocer el resultado de la verificación local**, y la verificación compara contra el hash que **informa la propia lista**, no contra una fuente independiente. La comprobación fuerte la hace el servidor (`EvidenciaService.descargar`).

#### 4.6.2 `aplicar` (líneas 136–145)

- **D.** (1) `setAviso(null)`. (2) `cambiar.mutateAsync({ id: e.id, estado, retencionHasta: estado === 'RETENIDA' && hasta ? new Date(\`${hasta}T23:59:59\`).toISOString() : undefined })`: la fecha elegida se interpreta como **fin del día en hora local** y se envía en UTC. (3) Éxito → «Estado actualizado.»; error → `mensajeDeError`.
- **Observaciones:** `min={new Date().toISOString().slice(0, 10)}` usa la fecha **UTC** de hoy, que puede diferir de la local cerca de la medianoche (H-EVI-16). Tras el cambio, el estado local `estado` no se vuelve a sincronizar con `e.estado` (solo se inicializa una vez); como la lista se relee y `Tarjeta` conserva su `key`, el `<select>` queda en lo elegido.

## 5. Montaje, rutas y textos

- **Montaje:** `IncidentDetailPage.tsx:89`, después de la sección de historial y antes del panel de riesgo y de IA (`tienePermiso(...)`).
- **Textos:** claves `evid.*` (`title`, `add`, `empty`, `help`, `closedNote`, `uploaded`, `badSize`, `badEmpty`, `uploadedBy`, `size`, `type`, `sha`, `date`, `retention`, `download`, `downloadOf`, `verified`, `mismatch`, `notVerified`, `states.{VIGENTE,RETENIDA,ARCHIVADA}`, `setState`, `apply`, `retentionDate`, `retentionHelp`, `stateChanged`, `unknownUser`) en `es.ts:241-254`; `en.ts` está tipado por `es.ts`.
- **Errores del servidor:** se traducen con `errors.<codigo>` (`es.ts:30, 77-83`). Cuatro de esas claves (`ARCHIVO_INVALIDO`, `TIPO_NO_PERMITIDO`, `ARCHIVO_DEMASIADO_GRANDE`, `ALMACENAMIENTO_FALLIDO`) están redactadas para **logotipos** (H-EVI-02); `ALMACENAMIENTO_NO_CONFIGURADO` y `EVIDENCIA_NO_DISPONIBLE` sí sirven a evidencias.

**Funciones y componentes documentados:** `base`, `listar`, `subir`, `descargar`, `cambiarEstado` (5); `clave`, `useEvidencias`, `useMut`, `useSubirEvidencia`, `useEstadoEvidencia` (5); `tamano`, `huella`, `EvidenciasPanel`, `elegir`, `Tarjeta`, `descargar`, `aplicar` (7). **Total: 17.** `types.ts` no tiene funciones.

## Cómo explicarlo en voz alta (1 minuto)

«El panel de evidencias vive dentro del detalle del incidente. Muestra una tarjeta por evidencia con nombre, estado, tamaño, tipo, autor y huella. Quien tiene permiso de gestión puede subir un archivo —el navegador solo adelanta dos comprobaciones, vacío y más de 10 MB— y cambiar el estado de conservación. Al descargar, el navegador recalcula el SHA-256 y avisa si coincide con el registrado. Los permisos solo muestran u ocultan botones: la autorización real la impone el backend. Todas las llamadas HTTP están en un solo archivo y todos los textos en los archivos de idioma.»

## Preguntas difíciles

1. *¿La verificación de huella del navegador es una garantía?* No: compara con el hash que entrega la misma API; es informativa. La garantía fuerte es la del servidor.
2. *¿Qué pasa si el navegador no soporta `crypto.subtle`?* `huella` devuelve `null` y el panel avisa «no pudo calcular la huella»; la descarga igual se entrega.
3. *¿Por qué la lista se vuelve a cargar tras subir?* `useMut.onSuccess` invalida la consulta de evidencias y la del historial del incidente.
4. *¿Por qué los mensajes de error de tipo y tamaño son confusos?* Reutilizan los textos de logotipos (H-EVI-02).
5. *¿La interfaz guarda algo en `localStorage`?* No.

## Errores conceptuales a evitar

- Decir que ocultar un botón protege el endpoint.
- Decir que las pruebas de `evidencias.test.tsx` validan el backend: simulan `fetch`.
- Decir que la interfaz usa `GET /{id}`: no lo usa.
