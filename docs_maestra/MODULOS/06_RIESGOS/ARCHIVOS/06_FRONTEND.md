# 06_RIESGOS — Frontend (`frontend/src/features/riesgos/`)

> Verificado el 2026-11-25 en `main` (`356406a`; último commit de la carpeta: `5728ce7`, 2026-11-09) con `cat -n` de los 10 archivos (1 de prueba, descrito en `07_PRUEBAS.md` §4). **No se ejecutó** `pnpm test`, `tsc` ni el navegador en esta tarea.
>
> Reglas del proyecto que aplica (`CLAUDE.md`, «Frontend»): HTTP solo en `api/` y `shared/api/http.ts`; ningún texto visible fuera de `src/i18n/locales`; colores solo por *tokens*; **el riesgo oficial lo calcula el backend**; **los modelos de riesgo no aprobados no se presentan como aprobados**.

## 0. Archivos y responsabilidades

| Archivo | Líneas | Contenido | Quién lo usa |
|---|---:|---|---|
| `api/riesgosApi.ts` | 16 | Función `inc` y objeto `riesgosApi` con 6 funciones, una por endpoint | `hooks/useRiesgos.ts` |
| `types.ts` | 67 | Tipo `NivelRiesgo`, constante `NIVELES` y 6 interfaces espejo de `RiesgoDtos` | Todos los archivos del módulo |
| `schemas/riesgoSchema.ts` | 12 | `sinNul`, `escala`, `evaluacionSchema` (Zod) y tipo `EvaluacionForm` | `RiesgoPanel.FormEvaluar` |
| `utils/riesgo.ts` | 35 | `mensajeRiesgo`, `sinModelo`, interfaz `Criterio`, `aTexto` y `criterios` | `RiesgosPage`, `RiesgoPanel` |
| `hooks/useRiesgos.ts` | 45 | `TAMANO_PAGINA`, `TAMANO_HISTORIAL`, `retry` y 6 *hooks* | `RiesgosPage`, `RiesgoPanel` |
| `components/NivelBadge.tsx` | 22 | `ESTILO` y componente `NivelBadge` | `MatrizRiesgo`, `RiesgosPage`, `RiesgoPanel` |
| `components/MatrizRiesgo.tsx` | 44 | `ESCALA` y componente `MatrizRiesgo` | `RiesgosPage` |
| `components/RiesgoPanel.tsx` | 153 | Componentes `RiesgoPanel`, `Detalle` y `FormEvaluar` | `features/incidents/pages/IncidentDetailPage.tsx` línea 91 |
| `pages/RiesgosPage.tsx` | 163 | `NIVEL_INICIAL`, página `RiesgosPage` (exportación por defecto) e `InfoModelo` | `app/routes.tsx` línea 53 |
| `riesgos.test.tsx` | 232 | 11 declaraciones `it`/`it.each` (14 casos al expandir) | `pnpm test` |

**Integración fuera de la carpeta:**
- **Ruta:** `app/routes.tsx` línea 53: `{ path: 'riesgos', element: <RequirePermission permiso="RIESGOS_LEER"><RiesgosPage /></RequirePermission> }`.
- **Navegación:** `features/auth/permisos.ts` línea 40: `{ clave: 'riesgos', permiso: PERM.RIESGOS_LEER }` (el enlace «Riesgos» solo aparece con ese permiso).
- **Detalle del incidente:** `IncidentDetailPage.tsx` línea 91: `{tienePermiso('RIESGOS_LEER') && <RiesgoPanel incidenteId={id} />}`.
- **Asistente de IA:** `features/ia/hooks/usePaginaActual.ts` línea 23 informa la pantalla `RIESGOS` y el filtro `nivel` al chat.
- **Textos:** `i18n/locales/es.ts` líneas 418–440 (clave `risk`) y su equivalente tipado en `en.ts`; los códigos de error generales `MODELO_*` y `NO_EVALUADO` en las líneas 110–114.

## 1. `api/riesgosApi.ts`

- **Dónde y por qué:** en `api/`, el único lugar donde la funcionalidad hace HTTP (regla del proyecto).
- **`const inc = (id: string) => `/api/riesgos/incidentes/${encodeURIComponent(id)}``** (línea 4). **A.** Función flecha privada del módulo. **B.** Construir la base de las rutas del incidente. **C.** `id`. **D.** `encodeURIComponent` impide que un id con `/` o `?` cambie la ruta. **E.** La usan `vigente`, `historial` y `evaluar`. **F.** Texto. **G.** `inc('i-1')` → `/api/riesgos/incidentes/i-1`. **H.** Defensa ante ids manipulados en la URL del navegador. **I.** Indirecta (`riesgos.test.tsx`, rutas simuladas con `i-1`). **J.** «¿El servidor confía en este id?» No: lo convierte a UUID y lo filtra por organización.
- **`riesgosApi`** (líneas 7–16). Javadoc: «Solo endpoints existentes en RiesgoController. La organizacion sale de la sesion en el servidor.» Cada función llama a `peticion` de `shared/api/http.ts` (cookie HttpOnly, `credentials: 'include'` y `X-XSRF-TOKEN` en el `POST`):

| Función | Petición | Endpoint del backend |
|---|---|---|
| `modelo()` | `GET /api/riesgos/modelo` | `RiesgoController.modelo` |
| `matriz()` | `GET /api/riesgos/matriz` | `RiesgoController.matriz` |
| `porNivel(nivel, pagina, tamano)` | `GET /api/riesgos/incidentes?nivel=&pagina=&tamano=` | `RiesgoController.porNivel` |
| `vigente(id)` | `GET …/{id}/evaluacion-vigente` | `RiesgoController.vigente` |
| `historial(id, pagina, tamano)` | `GET …/{id}/evaluaciones?pagina=&tamano=` | `RiesgoController.historial` |
| `evaluar(id, cuerpo)` | `POST …/{id}/evaluaciones` con `{probabilidad, impacto, justificacion}` | `RiesgoController.evaluar` |

Los 6 endpoints del backend se usan; no se inventa ninguno. Ninguna función envía `organizacionId` (lo comprueba la prueba de `FormEvaluar`, `07_PRUEBAS.md` §4).

## 2. `types.ts`

- **Comentario** (línea 1): «Contratos reales de Spring Boot (riesgos/web/dto/RiesgoDtos.java). El nivel oficial lo calcula el servidor.»
- **`type NivelRiesgo = 'BAJO' | 'MEDIO' | 'ALTO' | 'CRITICO'`** y **`const NIVELES: NivelRiesgo[]`** (líneas 2–3): tercera copia de la lista de niveles (las otras: `CHECK` de V1 y `RiesgoService.NIVELES`). Solo se usa para el selector de filtro y para validar el parámetro `nivel` de la URL.
- **Interfaces** `ModeloRiesgo`, `CeldaMatriz`, `Matriz`, `Evaluacion`, `IncidenteRiesgo`, `Pagina<T>` y `EvaluarRiesgo` (líneas 5–67): mismos nombres de campo que los records. `criteriosProbabilidad` y `criteriosImpacto` son `unknown` (JSON libre). `CeldaMatriz.nivel` y `Evaluacion.nivel` son `string`, no `NivelRiesgo` (comentario de la línea 19: «se trata como texto por si el modelo define otros niveles»).
- **Sin lógica**; equivalen a los DTO del backend. Si un record cambia, TypeScript no lo detecta solo: es una copia manual.

## 3. `schemas/riesgoSchema.ts`

- **`sinNul`** (línea 4): `(s) => !s.includes(String.fromCharCode(0))`: rechaza el carácter NUL, como el `@Pattern` del backend.
- **`escala`** (línea 5): `z.string().regex(/^[1-5]$/, 'validation.required')`: los `<select>` entregan texto; solo `"1"` a `"5"` son válidos. El mensaje es una **clave de i18n**.
- **`evaluacionSchema`** (líneas 7–11): `probabilidad` y `impacto` con `escala`; `justificacion` con `trim().min(1)`, `max(4000)` y `refine(sinNul)`.
- **`type EvaluacionForm`** (línea 12): tipo inferido por Zod.
- **H.** Repite los límites de `EvaluarRequest` para dar errores inmediatos; **no** sustituye la validación del servidor.
- **Diferencia con el backend:** el `trim()` de Zod (espacios en blanco de JavaScript) no es el `String.trim()` de Java (caracteres ≤ U+0020): una justificación de solo `\u0001` pasa en el navegador y la rechaza el servidor con `400` (lo prueba `RiesgosIT.justificacionSoloConControlesDa400`, no el frontend).

## 4. `utils/riesgo.ts`

- **`mensajeRiesgo(e, t)`** (líneas 6–12). **A.** Función exportada; devuelve `{ texto, referencia? }`. **B.** Traducir errores: primero los propios del módulo, después el catálogo general. **D.** Si `e` es `ApiError`, busca `risk.errors.<codigo>` con `defaultValue: ''`; si existe, devuelve ese texto y `e.correlacion` como referencia; si no, `mensajeDeError(e, t)` de `shared/lib/errores`. **F.** Nunca muestra el `mensaje` del servidor (la prueba lo comprueba). **I.** `riesgos.test.tsx`, «traduce el error %i %s al evaluar» y «un error de la lista se explica y ofrece reintentar». **J.** «¿Por qué no mostrar el mensaje del servidor?» Para que todo texto visible esté en i18n y en el idioma elegido.
- **`sinModelo(e)`** (línea 14): `true` si es `ApiError` con `codigo === 'MODELO_NO_CONFIGURADO'`. Lo usa `RiesgosPage` para el estado vacío.
- **`interface Criterio { valor; texto }`** (líneas 16–19): par para mostrar.
- **`aTexto(v)`** (líneas 21–27), privada: convierte recursivamente cualquier JSON en texto: cadenas tal cual; números y booleanos con `String`; listas y objetos uniendo sus valores no vacíos con « — ».
- **`criterios(json)`** (líneas 30–35). **B.** Convertir el JSON libre de criterios en pares valor/texto. **D.** Lista → `valor` = posición + 1; objeto → `valor` = clave; otro valor → un solo par sin `valor`; descarta los textos vacíos. **H.** Comentario: «Solo texto: React lo escapa»: nunca se inserta HTML. **G.** Con los criterios de R01 (`{"1": {"nombre": "Muy baja", "descripcion": "Evento excepcional…"}}`) → `{valor: "1", texto: "Muy baja — Evento excepcional…"}`. **I.** «con lectura muestra el modelo…» (`1: Muy baja`, `5: Catastrófico` desde una **lista**) y la prueba del formulario (`3 — Media`, `4 — Mayor`).

## 5. `hooks/useRiesgos.ts`

- **`TAMANO_PAGINA = 20`**, **`TAMANO_HISTORIAL = 5`** (líneas 6–7).
- **`retry`** (línea 10): `(n, e) => !(e instanceof ApiError && e.status < 500) && n < 1`. Comentario: «Las respuestas 4xx del servidor son definitivas (modelo no configurado, 404, 403): no se reintentan.» Un `5xx` o un fallo de red se reintenta **una** vez.
- **`useModelo`**, **`useMatriz`** (líneas 12–13): `useQuery` con claves `['riesgos','modelo']` y `['riesgos','matriz']`.
- **`useRiesgosPorNivel(nivel, pagina, habilitado)`** (líneas 15–22): clave `['riesgos','lista',nivel,pagina]`; `placeholderData: keepPreviousData` (mantiene la página anterior mientras llega la nueva); `enabled: habilitado`.
- **`useEvaluacionVigente(id)`** (líneas 24–25) y **`useHistorialRiesgo(id, pagina)`** (líneas 27–33), este con `keepPreviousData`.
- **`useEvaluar(id)`** (líneas 36–45): `useMutation` que llama a `riesgosApi.evaluar`; en `onSuccess` **invalida** `['riesgos']` (vigente, historial, lista, modelo y matriz) y `['incidentes','acciones',id]` (comentario: «y el seguimiento del incidente»). El backend **no** crea una acción de seguimiento al evaluar (`02_SERVICIO.md` §4, F), así que esa segunda invalidación hoy solo provoca una relectura sin cambios (H-RIE-10).
- Concepto: **caché de consultas e invalidación (TanStack Query)**.

## 6. `pages/RiesgosPage.tsx`

- **`NIVEL_INICIAL = 'CRITICO'`** (línea 15). Comentario: «El backend exige `nivel` en la lista; por defecto se muestra el más urgente.»
- **`RiesgosPage()`** (líneas 17–132), exportación por defecto. Paso a paso:
  1. Lee `modelo` y `matriz` (*hooks*).
  2. Lee `nivel` y `pagina` **de la URL** (`useSearchParams`): un `nivel` que no está en `NIVELES` se sustituye por `CRITICO`; `pagina` se normaliza a entero ≥ 0. Así, `nivel=<script>` no llega al servidor (lo comprueba también `chat.test.tsx` línea 237 para el contexto del asistente).
  3. `puedeIncidentes = tienePermiso('INCIDENTES_LEER')`; `noConfigurado = sinModelo(modelo.error) || sinModelo(matriz.error)`.
  4. La lista se **habilita** solo si `puedeIncidentes && !noConfigurado && (modelo.data || matriz.data)`: sin modelo no se llama a `GET /incidentes`.
  5. `cambiar(nuevo)` (línea 30) conserva el nivel y cambia la página en la URL; el selector de nivel reinicia la página.
  6. Renderiza, según el caso: el estado vacío «No hay un modelo de riesgo configurado para esta organización» con «Esta interfaz no permite activar modelos.» (`risk.noModel`), **sin** alerta de error; o una alerta con reintento para `MODELO_AMBIGUO`, `MODELO_INCOMPLETO`, `MODELO_INCOHERENTE` u otro fallo (textos propios en `risk.errors`); `InfoModelo`; `MatrizRiesgo`; la **nota oficial** y la tabla de incidentes con su paginación.
  7. **Nota oficial** (`risk.officialNote`, `es.ts` línea 423): «El nivel oficial lo calcula el servidor con el modelo vigente ({{code}}, versión {{version}}). Los criterios definitivos están sujetos a aprobación académica: ningún modelo se presenta aquí como aprobado.» Se muestra **siempre** que hay un modelo (cumple la regla de `CLAUDE.md` y D85).
  8. Sin `INCIDENTES_LEER`: en lugar de la tabla, el texto `risk.list.needIncidents`.
- **`InfoModelo({ m })`** (líneas 134–163): código, versión, «vigente desde», descripción y los criterios de probabilidad e impacto con la función interna **`bloque(titulo, json)`** (líneas 136–147), que usa `criterios` y no muestra nada si la lista está vacía.
- **Seguridad:** la ruta exige `RIESGOS_LEER` (`RequirePermission`); el servidor vuelve a exigirlo.

## 7. `components/MatrizRiesgo.tsx` y `components/NivelBadge.tsx`

- **`ESCALA = [1,2,3,4,5]`** (línea 5) y **`MatrizRiesgo({ celdas })`** (líneas 8–44): tabla HTML accesible con `<caption>` («Valor (probabilidad × impacto) y nivel por cada combinación.»), encabezados de columna por impacto y de fila por probabilidad (`scope="row"`), **5 arriba**. La función interna **`celda(p, i)`** (línea 10) busca la celda; si falta, muestra `common.none`. **No** calcula ningún nivel: solo muestra el que trae el servidor.
- **`ESTILO`** (líneas 5–10) y **`NivelBadge({ nivel })`** (líneas 13–22): insignia con **icono y texto** (comentario: «el color nunca es la única señal»), traducida por código con el propio código como respaldo; un nivel desconocido usa `CircleHelp` y un estilo neutro. Clases de Tailwind basadas en *tokens* (`text-ok`, `text-warn`, `text-danger`).

## 8. `components/RiesgoPanel.tsx`

- **`RiesgoPanel({ incidenteId })`** (líneas 17–63). Comentario: «El padre solo lo monta con RIESGOS_LEER; el formulario exige además RIESGOS_EVALUAR.» Lee la vigente y el historial; `sinEvaluar` (línea 23) es `true` con un `404 NO_EVALUADO` y muestra «Sin evaluación todavía» en vez de un error; muestra `FormEvaluar` solo con `tienePermiso('RIESGOS_EVALUAR')`; pagina el historial de 5 en 5.
- **`Detalle({ e, titulo, compacto })`** (líneas 65–80): `NivelBadge`, «Probabilidad P × Impacto I = V», «Modelo {code} v{version}», «Evaluó» con los **8 primeros** caracteres del UUID del evaluador, la fecha y, si no es compacto, la nota «Nivel calculado por el servidor con el modelo vigente.». La justificación se muestra como texto (`whitespace-pre-wrap`), escapado por React.
- **`FormEvaluar({ incidenteId, onGuardado })`** (líneas 82–153): `react-hook-form` con `zodResolver(evaluacionSchema)`. Funciones internas:
  - **`opcion(n, lista)`** (líneas 95–98): `<option>` con el número y, si existe, el texto del criterio del modelo (`3 — Media`);
  - **`enviar`** (líneas 100–111): envía **solo** `{probabilidad: Number(…), impacto: Number(…), justificacion}`; al terminar, reinicia el formulario, vuelve a la página 0 del historial y muestra «Evaluación registrada.»; si falla, guarda el error y lo traduce con `mensajeRiesgo`;
  - **`selector(campo, etiqueta, lista)`** (líneas 113–127): `<label>` asociado, `aria-invalid` y mensaje de error con `role="alert"`.
  - Contador `n / 4000` con `useWatch`.
- **Lo que el panel NO hace:** calcular el nivel ni mostrar una vista previa del nivel antes de enviar.
- **Hueco de interfaz:** un usuario con `RIESGOS_EVALUAR` pero sin `RIESGOS_LEER` no ve el panel y no puede evaluar desde la interfaz, aunque el backend se lo permitiría (H-RIE-06).

## 9. Diagrama

```mermaid
flowchart LR
  R["app/routes.tsx<br>RequirePermission RIESGOS_LEER"] --> P[RiesgosPage]
  D["IncidentDetailPage<br>tienePermiso RIESGOS_LEER"] --> RP[RiesgoPanel]
  P --> IM[InfoModelo] & MR[MatrizRiesgo] & NB[NivelBadge]
  MR --> NB
  RP --> DE[Detalle] & FE["FormEvaluar<br>(RIESGOS_EVALUAR)"]
  DE --> NB
  P -- "useModelo, useMatriz, useRiesgosPorNivel" --> H[hooks/useRiesgos]
  RP -- "useEvaluacionVigente, useHistorialRiesgo" --> H
  FE -- "useModelo, useEvaluar" --> H
  FE -.-> S["evaluacionSchema (Zod)"]
  H --> A[riesgosApi]
  A -- "peticion (shared/api/http.ts)" --> API["/api/riesgos/* (RiesgoController)"]
```

## 10. Cierre para la defensa

**Explicación oral (~1 minuto).** «La interfaz de riesgos tiene dos puntos de entrada: la pantalla `/riesgos`, con el modelo vigente, la matriz 5×5 y la lista de incidentes por nivel, y el panel de riesgo del detalle de cada incidente, con la evaluación vigente, el historial y el formulario. Las seis llamadas HTTP están en `riesgosApi` y corresponden a los seis endpoints reales. La interfaz nunca calcula el nivel: lo muestra con texto e icono tal como lo devuelve el servidor, y siempre avisa que ningún modelo se presenta como aprobado. Si no hay modelo, muestra un estado vacío claro y no pide la lista.»

**Preguntas difíciles.**
1. *¿El frontend podría mostrar un nivel distinto al oficial?* No calcula ninguno; si el servidor devolviera un nivel desconocido, la insignia mostraría el código tal cual con un icono neutro.
2. *¿Por qué el nivel y la página están en la URL?* Para poder compartir el enlace y que atrás y adelante funcionen; además se validan antes de usarlos.
3. *¿Qué pasa si falla el servidor?* Las respuestas 4xx no se reintentan; los 5xx, una vez; después se muestra el error traducido con un botón «Reintentar» y la referencia de correlación.
4. *¿Cómo cumple «ningún modelo no aprobado como aprobado»?* Con la nota fija `risk.officialNote` y el texto de la descripción del propio modelo, que en R01 empieza por «PROPUESTA v1 (pendiente de aprobacion)».

**Errores conceptuales a evitar.**
- Decir que la validación de Zod protege el sistema: es comodidad; protege el servidor.
- Decir que la interfaz «activa» modelos: no puede (`risk.noModel.help`).
- Decir que la matriz se dibuja con umbrales del frontend: se dibuja con las celdas del servidor.
