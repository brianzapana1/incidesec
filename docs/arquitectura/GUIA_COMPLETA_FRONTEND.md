# Guía completa del frontend de IncideSec

Fecha: 2026-11-08 · Commit de referencia: `8cca4cc` (último commit anterior a este hito; los cambios del frontend están **sin commit** en el árbol de trabajo, su hash se registrará al commitear) · Estado global: **implementado y probado de forma automatizada con `fetch` simulado; no validado** contra el backend real ni con usuarios.

Esta guía sigue la estructura de `docs/arquitectura/PLANTILLA_GUIA_MODULO.md`, adaptada a una aplicación de interfaz: no hay tablas propias (los datos viven en el backend), así que las secciones de modelo de datos y Postman se explican como "No aplica" con su motivo.

Leyenda: **DISEÑADO** (está previsto en documentos), **IMPLEMENTADO** (existe código), **PROBADO** (hay ejecución automatizada citada), **VALIDADO** (además, ejecución contra el sistema real y criterio académico confirmado). Lo que no se pudo comprobar se marca **POR VERIFICAR**.

---

## 1. Propósito y alcance

**Qué resuelve.** Es la pantalla con la que una persona de una MYPE o PYME boliviana entra a IncideSec, ve sus permisos, registra incidentes de seguridad, consulta su historial y cambia el estado de cada caso. Todo dato mostrado sale de la API real; no hay datos de ejemplo.

**Qué incluye (IMPLEMENTADO):**
- Inicio de sesión con dominio de la organización, correo y contraseña; mostrar u ocultar contraseña; estados de carga y errores traducidos.
- Segundo factor (MFA) solo como flujo preparado: aparece únicamente si el login responde `mfaRequerido=true`.
- Diseño propio con tokens de color, modo claro, oscuro y sistema; cabecera con organización y usuario.
- Idioma español e inglés sin recargar la página.
- Menú lateral según permisos, con cajón móvil; páginas 403, 404 y de error.
- Incidentes: listado con filtro de estado y paginación en la URL, registro, detalle, cambio de estado e historial con registro de acciones.

**Qué NO incluye (PENDIENTE o no iniciado):** asignación de responsable (requiere elegir un usuario), evaluación y matriz de riesgo en pantalla, evidencias, señales de correo, alertas de Wazuh, reportes, auditoría, administración de usuarios y roles, políticas, integraciones y asistente de IA. Los módulos sin pantalla muestran "Módulo en desarrollo" sin datos.

---

## 2. Correspondencia con requisitos académicos

El texto de los requisitos RF-01 a RF-13 y de los RNF no está en el repositorio (ver `docs/academico/MATRIZ_TRAZABILIDAD.md`). Los identificadores de esta tabla son los que constan en la matriz; los que no constan se marcan como propuestos.

| Requisito | Cobertura en el frontend | Estado | Evidencia |
|---|---|---|---|
| RF-01 Autenticación (login, sesión, logout) | `features/auth/*`, `shared/api/http.ts`, `app/guards.tsx` | IMPLEMENTADO · PROBADO (fetch simulado) · no VALIDADO contra backend real con contraseña | `auth.test.tsx` (27 pruebas de auth + sesión + rutas) |
| RF-02 Usuarios, roles y permisos | Solo se aplican permisos para mostrar u ocultar menús y pantallas (`navigation.ts`, `RequirePermission`). No hay pantallas de administración | PENDIENTE (UI de administración) | `auth.test.tsx`: menú por permisos y 403 |
| Incidentes (registro, estados, historial) | `features/incidents/*` | IMPLEMENTADO · PROBADO (fetch simulado) · no VALIDADO | `incidents.test.tsx` (14 pruebas) |
| Asignación de responsable (sección 9 del alcance, ID por confirmar) | No implementado en la UI | PENDIENTE | — |
| RF-07 y RF-08 (evaluación y matriz de riesgo) | No hay pantalla. El backend sí tiene endpoints (`riesgos/*`), la UI muestra "Módulo en desarrollo" | PENDIENTE | — |
| RNF-07 usabilidad para PYMES (propuesto, por confirmar) | Diseño con textos claros, errores traducidos, estados vacíos sin datos inventados, navegación por teclado | PARCIAL: sin pruebas de usabilidad con usuarios | Pruebas de componente; ver `INFORME_FRONTEND_HITO1.md` |
| RNF-08 compatibilidad y diseño responsive (propuesto, por confirmar) | Menú lateral en escritorio y cajón en móvil; tablas con desplazamiento horizontal | PARCIAL: sin pruebas en navegadores ni en anchos reales | Sin evidencia automatizada de viewport |

Los modos oscuro e ES/EN son requisitos adicionales pedidos por el usuario; **no están confirmados** en el documento de Taller II.

---

## 3. Fundamentos necesarios

Explicación desde cero de cada herramienta y dónde aparece en el proyecto.

- **React.** Biblioteca para construir interfaces con componentes. La pantalla es un árbol de funciones que devuelven elementos; cuando cambia el estado, React vuelve a dibujar solo lo necesario. Punto de entrada: `src/main.tsx`.
- **Componente.** Función que recibe datos (props) y devuelve interfaz. Ejemplo: `LoginForm` en `features/auth/components/LoginForm.tsx`, o `Button` en `shared/ui/Button.tsx`.
- **Props.** Datos que un componente padre entrega al hijo, de solo lectura. Ejemplo: `<Alert tipo="error" referencia={...}>` en `shared/ui/Alert.tsx`.
- **State (estado).** Valor que puede cambiar y que provoca un nuevo dibujado. Ejemplo: `useState` de `verClave` en `LoginForm` (mostrar u ocultar contraseña) o de `abierto` en `AppLayout` (cajón móvil).
- **Hooks.** Funciones que empiezan por `use` y permiten usar estado y servicios dentro de un componente. Ejemplos del proyecto: `useAuth()` (`authContext.ts`), `useTranslation()` (react-i18next), `useIncidentList()` (`incidents/hooks/useIncidents.ts`). Regla: solo se llaman en el nivel superior de un componente o de otro hook.
- **TypeScript.** JavaScript con tipos que el compilador revisa antes de ejecutar. Los contratos de la API están en `features/auth/types.ts` e `features/incidents/types.ts`. `pnpm build` ejecuta `tsc -b`.
- **Vite.** Servidor de desarrollo y empaquetador. En desarrollo sirve la aplicación en `http://localhost:5173` y, con el proxy, reenvía `/api` al backend (ver §20). Configuración: `vite.config.ts`.
- **pnpm.** Gestor de dependencias. Instala según `pnpm-lock.yaml`. Comandos: `pnpm install`, `pnpm dev`, `pnpm test`, `pnpm lint`, `pnpm build`.
- **Tailwind CSS 4.** Clases utilitarias en el propio HTML (`className="rounded-lg px-4"`). Se integra con el plugin `@tailwindcss/vite`. Configuración en `styles/index.css` (directiva `@theme inline`).
- **Tokens de diseño.** Variables CSS con nombres semánticos (`--bg`, `--fg`, `--brand`, `--line-strong`) definidas en `styles/tokens.css`. Los componentes usan solo clases como `bg-surface` o `text-fg-muted`, nunca colores fijos. Así el modo oscuro cambia solo las variables de `html.dark`.
- **TanStack Query.** Caché de datos del servidor: guarda respuestas, evita pedirlas dos veces, reintenta fallos de red y permite invalidar. Cliente en `app/queryClient.ts`; consultas en `incidents/hooks/useIncidents.ts`.
- **React Hook Form.** Gestiona los valores de un formulario y sus errores sin renderizar en cada tecla. Se usa en `LoginForm`, `MfaStep`, `IncidentFormPage` y el formulario de acciones de `IncidentDetailPage`.
- **Zod 4.** Define el esquema de validación en un solo lugar. Se conecta a React Hook Form con `@hookform/resolvers/zod`. Esquemas: `features/auth/schemas/loginSchema.ts` e `features/incidents/schemas/incidentSchemas.ts`.
- **i18next y react-i18next.** Diccionarios de texto por idioma y función `t('clave')`. Recursos en `src/i18n/locales/es.ts` y `en.ts`; inicialización en `src/i18n/index.ts`.
- **Vitest y Testing Library.** Vitest ejecuta pruebas unitarias y de componente; jsdom simula el navegador; Testing Library interactúa con la interfaz como lo haría una persona (por etiqueta, rol y texto). Configuración en `vite.config.ts` (bloque `test`) y `src/test/setup.ts`.

---

## 4. Arquitectura

### 4.1 Capas y responsabilidades

| Carpeta | Responsabilidad | Regla |
|---|---|---|
| `src/app/` | Arranque de providers, rutas, guardas, cliente de consultas y layout principal | No contiene lógica de negocio |
| `src/features/auth/` | Login, sesión, MFA, perfil | Solo consume `shared/` y su propia API |
| `src/features/shell/` | Inicio, menú (`navigation.ts`), páginas 403/404/error y "en desarrollo" | Sin datos de ejemplo |
| `src/features/incidents/` | Listado, registro, detalle, estados y acciones de incidentes | Acceso a la API solo por `incidentsApi` |
| `src/shared/` | Cliente HTTP único (`api/http.ts`), componentes y controles comunes, tema, utilidades | Lo usan todas las features |
| `src/i18n/` | Idiomas, recursos y tipos de recursos | Paridad ES/EN comprobada por tipo |
| `src/styles/` | Tokens y estilos globales | Sin colores fijos en componentes |
| `src/test/` | Preparación de pruebas y auxiliares | Solo para pruebas |

### 4.2 Diagrama de componentes (PlantUML)

```plantuml
@startuml
skinparam componentStyle rectangle
package "app" {
  [main.tsx] --> [Providers]
  [main.tsx] --> [rutas (routes.tsx)]
  [rutas (routes.tsx)] --> [RequireAuth / RequirePermission (guards.tsx)]
  [rutas (routes.tsx)] --> [AppLayout]
}
package "features" {
  [LoginPage] --> [LoginForm]
  [LoginPage] --> [MfaStep]
  [LoginPage] --> [LifecyclePanel]
  [AuthProvider] --> [authApi]
  [IncidentListPage] --> [useIncidents]
  [IncidentDetailPage] --> [useIncidents]
  [IncidentFormPage] --> [useIncidents]
  [useIncidents] --> [incidentsApi]
  [HomePage] --> [navigation.ts]
}
package "shared" {
  [http.ts (peticion)]
  [errores.ts (mensajeDeError)]
  [ThemeProvider]
  [LanguageSwitcher]
  [ThemeSwitcher]
  [Button / Field / Alert]
}
[authApi] --> [http.ts (peticion)]
[incidentsApi] --> [http.ts (peticion)]
[http.ts (peticion)] --> [API Spring Boot /api]
[LoginForm] --> [errores.ts (mensajeDeError)]
[IncidentListPage] --> [errores.ts (mensajeDeError)]
[LanguageSwitcher] --> [i18n (cambiarIdioma)]
[ThemeSwitcher] --> [ThemeProvider]
@enduml
```

---

## 5. Inventario de archivos

Todas las rutas son relativas a `frontend/`. Hay **53 archivos en `src/`** y **11 archivos de configuración o documentación en la raíz**, más `public/favicon.svg`. Las pruebas (`*.test.ts(x)`) y `src/test/` cuentan en el total.

### 5.1 Configuración y raíz

| Ruta | Responsabilidad | Métodos / bloques importantes | Usa | Lo invocan | Por qué es necesario |
|---|---|---|---|---|---|
| `package.json` | Scripts y dependencias | `dev`, `build` (`tsc -b && vite build`), `lint`, `test` (`vitest run`), `test:watch`, `preview` | pnpm | pnpm | Define versiones (React 19, TS ~6.0.3, Vite ^8.3.5, Vitest ^5.1.0) |
| `pnpm-lock.yaml` | Versiones exactas instaladas | — | pnpm | pnpm | Instalación reproducible |
| `vite.config.ts` | Plugins, alias `@`, servidor, proxy `/api`, configuración de pruebas | `defineConfig`; proxy con `VITE_API_PROXY` (por defecto `http://localhost:8080`); bloque `test` (jsdom, globals, `setupFiles`, `css: false`, `restoreMocks: true`) | `@vitejs/plugin-react`, `@tailwindcss/vite`, `vitest/config` | Vite, Vitest | Mismo origen en desarrollo (no toca CORS) |
| `index.html` | Documento HTML; script inline antes del primer render | Script que lee `incidesec.theme` e `incidesec.lang` y aplica la clase `dark` y `lang` | — | Navegador | Evita el destello de tema incorrecto |
| `tsconfig.json` | Referencias de proyecto | `references` a `tsconfig.app.json` y `tsconfig.node.json` | — | `tsc -b` | Compila dos proyectos |
| `tsconfig.app.json` | Compilación de `src/` | `paths` `@/*`, `noUnusedLocals`, `noUnusedParameters`, `erasableSyntaxOnly`, `types: vite/client, vitest/globals, @testing-library/jest-dom` | — | `tsc -b` | Tipos estrictos del código de la aplicación. No declara `strict`: ver §21 (POR VERIFICAR el valor por defecto en TS 6.0) |
| `tsconfig.node.json` | Compilación de `vite.config.ts` | `module: nodenext`, `types: node` | — | `tsc -b` | Tipos del archivo de configuración |
| `eslint.config.js` | Reglas de lint | `js.configs.recommended`, `tseslint.configs.recommended`, `reactHooks.configs.flat.recommended`, `reactRefresh.configs.vite`; ignora `dist` | ESLint | `pnpm lint` | Detecta errores de hooks y de exportación |
| `README.md` | Instrucciones de la carpeta | Reemplazado en este hito por instrucciones reales | — | Personas que abren el repositorio | Documentación de uso |
| `.gitignore` | Excluye `node_modules`, `dist`, `*.local` | — | Git | Git | Evita subir dependencias y builds |
| `public/favicon.svg` | Icono de pestaña | — | `index.html` | Navegador | Identidad visual mínima |

### 5.2 `src/` (53 archivos)

| Ruta | Clase / componente / módulo | Responsabilidad | Métodos y funciones importantes | Usa | Lo invocan | Operaciones de red o estado |
|---|---|---|---|---|---|---|
| `src/main.tsx` | Punto de entrada | Crea el router con `rutas`, monta `Providers` y `RouterProvider` dentro de `StrictMode` | `createBrowserRouter(rutas)`, `createRoot().render` | `app/providers`, `app/routes`, `styles/index.css` | Navegador (módulo) | — |
| `src/app/providers.tsx` | `Providers` | Orden de proveedores: i18n → tema → caché → autenticación | `Providers({children})`, `useState(crearQueryClient)` | `i18n`, `ThemeProvider`, `AuthProvider`, `crearQueryClient` | `main.tsx`, `test/helpers.tsx` | — |
| `src/app/routes.tsx` | `rutas: RouteObject[]` | Tabla de rutas: `/login` público; el resto bajo `RequireAuth` > `AppLayout` | — | Páginas de auth, incidents y shell; `guards`; `AppLayout` | `main.tsx`, `test/helpers.tsx` | — |
| `src/app/guards.tsx` | `RequireAuth`, `RequirePermission` | Sin perfil → `/login` con `state.desde`; sin permiso → `ForbiddenPage` | `RequireAuth()`, `RequirePermission({permiso, children})` | `useAuth`, `ForbiddenPage` | `routes.tsx` | — |
| `src/app/queryClient.ts` | `crearQueryClient` | Caché: `staleTime` 15 s, sin reenfoque, reintento de 1 vez solo para red o 5xx | `crearQueryClient()` | `ApiError`, `@tanstack/react-query` | `providers.tsx`, `test/helpers.tsx` | — |
| `src/app/layouts/AppLayout.tsx` | `AppLayout` (por defecto), `Enlace` (interno) | Cabecera, menú de escritorio, cajón móvil (Escape cierra), salto al contenido, cierre de sesión | `AppLayout()`, `salir()`, `menu`, `Enlace({item, alElegir})` | `useAuth`, `NAVEGACION`, `LanguageSwitcher`, `ThemeSwitcher`, `Marca`, `Button`, `NavLink` | `routes.tsx` | Llama `cerrarSesion` (POST logout) |
| `src/shared/api/http.ts` | `ApiError`, `NetworkError`, `sesionToken`, `registrarAlVencerSesion`, `peticion` | Único cliente HTTP (Fetch). Añade Bearer, parsea JSON, traduce errores, limpia sesión ante 401 | `peticion<T>(ruta, op)`, `sesionToken.poner/hay`, `registrarAlVencerSesion(fn)` | `fetch`, `import.meta.env.VITE_API_URL` | `authApi`, `incidentsApi`, `AuthProvider`, `errores.ts` | Todas las llamadas HTTP de la app |
| `src/shared/lib/errores.ts` | `mensajeDeError` | Convierte cualquier error en texto traducido más referencia de correlación; 429 usa `Retry-After` | `mensajeDeError(e, t)` | `ApiError`, `NetworkError` | `LoginForm`, `MfaStep`, páginas de incidentes | — |
| `src/shared/lib/format.ts` | `fechaHora` | Fecha y hora con `Intl` según el idioma activo | `fechaHora(iso)` | `i18n` | Páginas de incidentes | — |
| `src/shared/theme/themeContext.ts` | `ThemeContext`, `useTheme`, `CLAVE_TEMA` | Contrato del tema: `preferencia`, `efectivo`, `setPreferencia`; clave `incidesec.theme` | `useTheme()` | React | `ThemeProvider`, `ThemeSwitcher` | — |
| `src/shared/theme/ThemeProvider.tsx` | `ThemeProvider` | Lee la preferencia guardada, sigue `prefers-color-scheme`, alterna la clase `dark` en `<html>` | `leerPreferencia()`, `setPreferencia(p)` | `localStorage`, `matchMedia` | `providers.tsx`, `test/helpers.tsx` | Escribe `localStorage` (solo la preferencia) |
| `src/shared/ui/Button.tsx` | `Button` | Botón con variantes `primary`, `secondary`, `ghost`, `danger`; estado `cargando` con spinner y `aria-busy` | `Button({variante, cargando, ...})` | `clsx`, `lucide-react` | Login, incidentes, layout | — |
| `src/shared/ui/Alert.tsx` | `Alert` | Mensaje con icono (no solo color). `role="alert"` solo para errores | `Alert({tipo, referencia, children})` | `lucide-react` | Todas las pantallas con mensajes | — |
| `src/shared/ui/Field.tsx` | `Field` (forwardRef) | Etiqueta + campo + mensaje, con `aria-invalid` y `aria-describedby` | `Field({etiqueta, error, ayuda, derecha, ...})` | `useId` | `LoginForm`, `MfaStep`, `IncidentFormPage` | — |
| `src/shared/components/LanguageSwitcher.tsx` | `LanguageSwitcher` | Botones ES / EN con `aria-pressed` | `LanguageSwitcher()` | `cambiarIdioma` | `LoginPage`, `AppLayout` | Cambia idioma sin recarga |
| `src/shared/components/ThemeSwitcher.tsx` | `ThemeSwitcher` | Botones Claro / Sistema / Oscuro con `aria-pressed` | `ThemeSwitcher()` | `useTheme` | `LoginPage`, `AppLayout` | — |
| `src/shared/components/Logo.tsx` | `Logo`, `Marca` | Logotipo SVG y marca con nombre de la aplicación | `Logo({className})`, `Marca()` | `i18n` (en `Marca`) | `LoginPage`, `AppLayout`, `LifecyclePanel` | — |
| `src/features/auth/types.ts` | `LoginRequest`, `LoginResponse`, `Perfil` | Contratos de los DTO de autenticación | — | — | `authApi`, `AuthProvider`, `test/helpers.tsx` | — |
| `src/features/auth/api/authApi.ts` | `authApi` | Llamadas de autenticación | `login`, `perfil`, `logout`, `verificarMfa`, `reenviarMfa` | `peticion` | `AuthProvider`, `MfaStep` | POST login (público), GET me, POST logout, POST mfa/verificar y mfa/reenviar |
| `src/features/auth/schemas/loginSchema.ts` | `loginSchema`, `mfaSchema` | Validación de login (dominio, correo, contraseña) y de código MFA de 6 dígitos. Mensajes = claves i18n | `loginSchema.parse` (vía resolver) | `zod` | `LoginForm`, `MfaStep` | — |
| `src/features/auth/state/authContext.ts` | `AuthContext`, `useAuth` | Contrato del estado de sesión | `useAuth()` (lanza si no hay proveedor) | React | Casi todos los componentes con sesión | — |
| `src/features/auth/state/AuthProvider.tsx` | `AuthProvider` | Perfil, sesión vencida, inicio, MFA, cierre y permisos. Al cerrar o vencer, borra token, perfil y caché | `iniciarSesion`, `completarMfa`, `cerrarSesion`, `tienePermiso`, `abrirSesion`, `limpiar` | `authApi`, `sesionToken`, `registrarAlVencerSesion`, `useQueryClient` | `providers.tsx` | GET me tras el login; POST logout |
| `src/features/auth/pages/LoginPage.tsx` | `LoginPage` (por defecto) | Página de login; calcula el destino seguro y muestra el paso MFA si corresponde | `destino` (validación de ruta interna), `entrar()` | `LifecyclePanel`, `LoginForm`, `MfaStep`, `useAuth` | `routes.tsx` | — |
| `src/features/auth/components/LoginForm.tsx` | `LoginForm` | Formulario de login con mostrar u ocultar contraseña y errores traducidos | `enviar` (`handleSubmit`), `msg()` | React Hook Form, `zodResolver`, `loginSchema`, `useAuth`, `mensajeDeError`, `Field`, `Button`, `Alert` | `LoginPage` | POST login vía `iniciarSesion` |
| `src/features/auth/components/MfaStep.tsx` | `MfaStep` | Paso de segundo factor: código de 6 dígitos, reenviar, volver | `enviar`, `reenviar` | React Hook Form, `mfaSchema`, `authApi.reenviarMfa`, `useAuth` | `LoginPage` | POST mfa/verificar (vía `completarMfa`) y POST mfa/reenviar (directo, ver §21) |
| `src/features/auth/components/LifecyclePanel.tsx` | `LifecyclePanel` | Panel de marca del login: ciclo de vida de un incidente dibujado una vez | — | `Logo`, `i18n` | `LoginPage` | — |
| `src/features/auth/auth.test.tsx` | Pruebas | 27 pruebas: login, errores, MFA, destino seguro, rutas protegidas, menú, 403/404, logout y 401 | — | `test/helpers.tsx` | Vitest | fetch simulado |
| `src/features/shell/navigation.ts` | `NAVEGACION`, `MODULOS_PENDIENTES`, `ItemNav` | Menú: qué ítems existen, su permiso y si ya tienen pantalla | — | `lucide-react` | `AppLayout`, `HomePage` | — |
| `src/features/shell/pages/HomePage.tsx` | `HomePage` | Inicio con datos reales de la sesión y estado de los módulos | `HomePage()`, `Fila`, `Estado` (internos) | `useAuth`, `NAVEGACION`, `MODULOS_PENDIENTES` | `routes.tsx` | — |
| `src/features/shell/pages/ComingSoonPage.tsx` | `ComingSoonPage` | Marcador honesto "Módulo en desarrollo" | `ComingSoonPage({clave})` | `i18n` | `routes.tsx` | — |
| `src/features/shell/pages/ForbiddenPage.tsx` | `ForbiddenPage` | Página 403 | — | `Link` | `guards.tsx`, `routes.tsx` | — |
| `src/features/shell/pages/NotFoundPage.tsx` | `NotFoundPage` | Página 404 | — | `Link` | `routes.tsx` | — |
| `src/features/shell/pages/ErrorPage.tsx` | `ErrorPage` | Pantalla de error de render (`errorElement`) | — | `i18n` | `routes.tsx` | — |
| `src/features/incidents/types.ts` | `EstadoIncidente`, `IncidenteResumen`, `Incidente`, `Accion`, `Pagina<T>`, `CrearIncidente` | Contratos de incidentes | — | — | `incidentsApi`, hooks, páginas | — |
| `src/features/incidents/api/incidentsApi.ts` | `incidentsApi` | Endpoints de incidentes (sin asignar responsable) | `listar`, `obtener`, `crear`, `cambiarEstado`, `acciones`, `registrarAccion`, `ruta(id)` (`encodeURIComponent`) | `peticion` | `useIncidents` | GET/POST `/api/incidentes`, GET `/{id}`, PATCH `/{id}/estado`, GET/POST `/{id}/acciones` |
| `src/features/incidents/hooks/useIncidents.ts` | Hooks de consultas y mutaciones | Caché por claves y refresco tras cada cambio | `useIncidentList`, `useIncident`, `useIncidentActions`, `useCreateIncident`, `useChangeState`, `useRegisterAction`, `TAMANO_PAGINA = 20` | TanStack Query, `incidentsApi` | Páginas de incidentes | Invalida `['incidentes']` tras crear o cambiar estado; invalida acciones tras registrar |
| `src/features/incidents/schemas/incidentSchemas.ts` | `incidenteSchema`, `accionSchema`, `estadoSchema` | Límites iguales al backend y rechazo de U+0000 | — | `zod` | `IncidentFormPage`, `IncidentDetailPage` | `estadoSchema` no se usa (ver §21) |
| `src/features/incidents/utils/estados.ts` | `ESTADOS`, `siguientes`, `esFinal` | Espejo de la máquina de estados solo para la interfaz; `esFinal` exige motivo | `siguientes(e)`, `esFinal(e)` | — | `IncidentListPage`, `IncidentDetailPage`, pruebas | — |
| `src/features/incidents/components/StateBadge.tsx` | `StateBadge` | Estado con icono, texto y color | `StateBadge({estado})` | `lucide-react`, `i18n` | Páginas de incidentes | — |
| `src/features/incidents/pages/IncidentListPage.tsx` | `IncidentListPage` | Listado con filtro y paginación en la URL | `estado`, `pagina`, `cambiar()` | `useSearchParams`, `useIncidentList`, `StateBadge`, `fechaHora` | `routes.tsx` | GET `/api/incidentes` |
| `src/features/incidents/pages/IncidentFormPage.tsx` | `IncidentFormPage` | Registro de incidente; al crear abre el detalle | `enviar` | React Hook Form, `incidenteSchema`, `useCreateIncident` | `routes.tsx` | POST `/api/incidentes` |
| `src/features/incidents/pages/IncidentDetailPage.tsx` | `IncidentDetailPage` (por defecto), `AccionForm`, `CambiarEstado` (internos) | Detalle, historial, registrar acción, cambiar estado con motivo al cerrar | `IncidentDetailPage()`, `AccionForm({id})`, `CambiarEstado({id, actual})` | `useIncident`, `useIncidentActions`, `useChangeState`, `useRegisterAction`, `siguientes`, `esFinal` | `routes.tsx` | GET detalle y acciones, PATCH estado, POST acción |
| `src/features/incidents/incidents.test.tsx` | Pruebas | 14 pruebas: listado, registro, detalle, estado, historial, codificación de id, 404, fechas | — | `test/helpers.tsx` | Vitest | fetch simulado |
| `src/i18n/index.ts` | `i18n` (por defecto), `idiomaInicial`, `cambiarIdioma` | Inicializa i18next con recursos en el bundle; idioma guardado → navegador → español | `idiomaInicial()`, `cambiarIdioma(idioma)` | `i18next`, `react-i18next`, `locales/es.ts`, `locales/en.ts` | `providers.tsx`, `LanguageSwitcher`, pruebas | Escribe `localStorage` `incidesec.lang` |
| `src/i18n/types.ts` | `Recursos`, `Idioma`, `IDIOMAS` | Forma de los recursos derivada de `es.ts` | — | `import type es` | `en.ts`, `index.ts` | — |
| `src/i18n/locales/es.ts` | Diccionario español (idioma base) | Textos de toda la aplicación (110 líneas) | — | — | `index.ts`, `types.ts` | — |
| `src/i18n/locales/en.ts` | Diccionario inglés | Mismas claves que `es.ts`, tipado con `Recursos` | — | `types.ts` | `index.ts` | — |
| `src/styles/tokens.css` | Tokens de color | Variables de `:root` y de `html.dark` | — | — | `styles/index.css` | — |
| `src/styles/index.css` | Estilos globales | Tailwind, fuentes locales, variante `dark`, `@theme inline`, foco visible, movimiento reducido, animación de la traza del login | — | `tailwindcss`, `@fontsource-variable/*`, `tokens.css` | `main.tsx` | — |
| `src/shared/lib/errores.test.ts` | Pruebas | 5 pruebas: mensajes por código, 429, 5xx, red y transiciones espejo | — | `errores.ts`, `estados.ts` | Vitest | — |
| `src/shared/prefs.test.tsx` | Pruebas | 7 pruebas: idioma sin recarga, persistencia mínima, almacenamiento bloqueado, tema claro, oscuro y sistema | — | `test/helpers.tsx`, `test/setup.ts` | Vitest | — |
| `src/test/setup.ts` | Preparación de pruebas | `jest-dom`, limpieza, idioma es por defecto, simulación de `matchMedia` (`ponerEsquemaSistema`) | `beforeEach`, `afterEach` | `i18n`, `sesionToken` | Vitest (`setupFiles`) | — |
| `src/test/helpers.tsx` | Auxiliares de pruebas | Respuestas, perfil de ejemplo, sustitución de `fetch` y montaje de la aplicación | `respuesta`, `perfilDe`, `simularApi`, `montar`, `LOGIN_OK` | `Providers`, `rutas` | Pruebas | — |

**Total de pruebas (frontend):** 27 + 14 + 7 + 5 = **53**, en 4 archivos (ver §18).

---

## 6. Modelo de datos

**No aplica.** El frontend no tiene tablas ni accede a PostgreSQL. Los tipos de `types.ts` reflejan los DTO del backend (`seguridad/web/dto/Dtos.java`, `incidentes/web/dto/IncidenteDtos.java`). El esquema de referencia es `docs/IncideSec_Esquema_Completo_34_Tablas.sql`, que el backend usa; no se modificó nada en este hito.

---

## 7. API consumida

Verificado contra los controladores: `seguridad/web/AuthController.java`, `seguridad/web/MfaController.java`, `seguridad/web/dto/Dtos.java`, `incidentes/web/IncidenteController.java`, `incidentes/web/dto/IncidenteDtos.java`, `seguridad/config/SecurityConfig.java`.

| Método y ruta | Permiso (`PERM_`) | Función del frontend | Respuestas que la UI trata |
|---|---|---|---|
| `POST /api/auth/login` | Público (`permitAll`) | `authApi.login` vía `AuthProvider.iniciarSesion` | 200 `LoginResponse`; 401 `CREDENCIALES_INVALIDAS`; 429 `DEMASIADOS_INTENTOS` con `Retry-After`; 400 `VALIDACION_FALLIDA` |
| `GET /api/auth/me` | Cualquier sesión válida | `authApi.perfil` tras el login | 200 `PerfilResponse`; 401 `NO_AUTENTICADO` |
| `POST /api/auth/logout` | Sesión válida | `authApi.logout` | 204 (la UI limpia igual aunque falle) |
| `POST /api/auth/mfa/verificar` | Público; **solo existe con MFA activo** | `authApi.verificarMfa` vía `completarMfa` | 200 `LoginResponse`; 401 `MFA_INVALIDO`; 429 |
| `POST /api/auth/mfa/reenviar` | Público; **solo con MFA activo** | `authApi.reenviarMfa` | 202 sin cuerpo; 503 `MFA_ENVIO_FALLIDO` |
| `GET /api/incidentes?estado&pagina&tamano` | `INCIDENTES_LEER` | `incidentsApi.listar` (tamaño 20) | 200 `PaginaResponse`; 400 `FILTRO_INVALIDO` |
| `POST /api/incidentes` | `INCIDENTES_CREAR` | `incidentsApi.crear` | 201 `IncidenteResponse` |
| `GET /api/incidentes/{id}` | `INCIDENTES_LEER` | `incidentsApi.obtener` | 200; 404 `NO_ENCONTRADO` |
| `PATCH /api/incidentes/{id}/estado` | `INCIDENTES_CAMBIAR_ESTADO` | `incidentsApi.cambiarEstado` (envía `estado` y `detalle` o `null`) | 200; 409 `TRANSICION_INVALIDA`; 400 `SOLICITUD_INVALIDA` (sin motivo al cerrar) o `ESTADO_INVALIDO` |
| `GET /api/incidentes/{id}/acciones?pagina&tamano` | `INCIDENTES_LEER` | `incidentsApi.acciones` (tamaño 100, máximo del backend) | 200 `PaginaResponse<AccionResponse>` |
| `POST /api/incidentes/{id}/acciones` | `INCIDENTES_SEGUIMIENTO` | `incidentsApi.registrarAccion` (solo envía `detalle`; el backend asigna `SEGUIMIENTO`) | 201; 400 `VALIDACION_FALLIDA` |

Fuera de la UI (sin pantalla, DISEÑADO o IMPLEMENTADO en backend): `PUT /api/incidentes/{id}/responsable` (requiere elegir usuario), `PATCH /api/incidentes/{id}` y `/api/riesgos/*`.

---

## 8. Rutas y guardas

Tabla de `src/app/routes.tsx` (`rutas`). Todas las rutas hijas de `RequireAuth` se renderizan dentro de `AppLayout`.

| Ruta | Guarda | Componente | Visible en el menú |
|---|---|---|---|
| `/login` | — | `LoginPage` | No |
| `/` (índice) | `RequireAuth` | `HomePage` | Sí (sin permiso) |
| `/incidentes` | `RequirePermission INCIDENTES_LEER` | `IncidentListPage` | Sí |
| `/incidentes/nuevo` | `RequirePermission INCIDENTES_CREAR` | `IncidentFormPage` | No (se enlaza desde el listado) |
| `/incidentes/:id` | `RequirePermission INCIDENTES_LEER` | `IncidentDetailPage` | No |
| `/riesgos` | `RequirePermission RIESGOS_LEER` | `ComingSoonPage clave="risks"` | Sí, con permiso (en desarrollo) |
| `/usuarios` | `RequirePermission USUARIOS_LEER` | `ComingSoonPage clave="users"` | Sí, con permiso (en desarrollo) |
| `/roles` | `RequirePermission ROLES_LEER` | `ComingSoonPage clave="roles"` | Sí, con permiso (en desarrollo) |
| `/auditoria` | `RequirePermission AUDITORIA_LEER` | `ComingSoonPage clave="audit"` | Sí, con permiso (en desarrollo) |
| `/403` | — | `ForbiddenPage` | No |
| `*` | — | `NotFoundPage` | No |

Notas:
- `errorElement: <ErrorPage />` está en la raíz de login y en el grupo protegido, así un fallo de render muestra la pantalla de error.
- `RequirePermission` oculta la pantalla sin cambiar la URL. Es **solo experiencia de usuario**: cada endpoint lo impone Spring Security con `@PreAuthorize`.
- `RequireAuth` sin perfil redirige a `/login` con `state.desde` (ruta interna actual).

---

## 9. Estado de la aplicación

| Tipo de estado | Dónde vive | Ejemplos |
|---|---|---|
| Sesión (perfil, sesión vencida) | `AuthProvider` (React state) | `perfil`, `sesionVencida` |
| Token Bearer | Módulo `shared/api/http.ts` (variable en memoria) | `sesionToken` |
| Datos del servidor | Caché de TanStack Query | listas, detalle, acciones |
| Preferencias | `localStorage` (solo dos claves) | `incidesec.lang`, `incidesec.theme` |
| Estado de formulario | React Hook Form | valores, errores, `isSubmitting` |
| Estado de interfaz local | `useState` del componente | `verClave`, `abierto` del menú, `desafio` de login |
| Filtro y página de incidentes | Parámetros de la URL (`useSearchParams`) | `?estado=NUEVO&pagina=1` |

Al cerrar sesión o al recibir 401, `AuthProvider.limpiar()` pone el token a `null`, el perfil a `null` y ejecuta `queryClient.clear()`: no queda ningún dato privado en la caché.

---

## 10. Cliente HTTP (`shared/api/http.ts`)

Función `peticion<T>(ruta, opciones)`:
1. Construye la URL con `BASE + ruta` (`BASE` = `VITE_API_URL`, vacío por defecto) y `window.location.origin`; añade `query` sin valores vacíos.
2. Añade `Accept: application/json`, `Content-Type` solo si hay cuerpo y `Authorization: Bearer <token>` salvo que la petición sea `publica` (login y MFA).
3. Llama a `fetch`. Si falla la red lanza `NetworkError`; si la petición es un `AbortError`, lo deja pasar.
4. Si la respuesta es correcta, lee el texto y parsea JSON solo si hay contenido (204 y 202 no tienen cuerpo).
5. Si hay error, lee `codigo`, `mensaje` y `correlacion` del cuerpo JSON (si no es JSON, deja `ERROR_INTERNO`), lee `Retry-After` y lanza `ApiError`.
6. Ante **401 en una petición autenticada** (no pública y con token): borra el token y llama al callback registrado por `AuthProvider` (`registrarAlVencerSesion`).

El texto del servidor (`mensaje`) se conserva en `ApiError` pero **no se muestra**: la interfaz muestra solo el texto traducido por código (§15).

---

## 11. JWT y sesiones en memoria

Hechos del backend: el API solo admite `Authorization: Bearer` (`SecurityConfig`: `STATELESS`, CSRF deshabilitado, sin cookies). No hay cookies `HttpOnly` ni *refresh tokens*.

Decisiones del frontend (D42, ver `docs/estado/DECISIONES_TECNICAS.md`):
- El token vive **solo en memoria** del módulo `shared/api/http.ts`. No se guarda en `localStorage`, `sessionStorage`, URL ni cookies. Las pruebas comprueban que el token y la contraseña no aparecen en ninguno de los almacenamientos (`auth.test.tsx`, "no guarda token ni contrasena").
- **Limitación conocida:** al recargar la página se pierde la sesión y hay que volver a iniciarla. Es el coste de no persistir el token.
- No hay aviso previo de expiración. El backend fija un techo de 8 h y una inactividad de 30 min (`SesionService`, D8); la interfaz se entera en la siguiente petición con 401 y muestra "Su sesión venció o fue cerrada".
- Logout: primero `POST /api/auth/logout`; después, limpieza local **siempre** (aunque la llamada falle).

Lectura del código (no probada): si el 401 llega en `GET /api/auth/me` justo después del login, `peticion` dispara también el aviso de sesión vencida y el error del formulario. Ver §21.

---

## 12. Internacionalización (`src/i18n/`)

- Recursos en el bundle (`resources`), inicialización síncrona: no hay carga diferida ni parpadeo.
- Idioma inicial: `incidesec.lang` guardado (solo `es` o `en` se aceptan) → idioma del navegador (`en*` → inglés) → español. `fallbackLng: 'es'`.
- `cambiarIdioma(idioma)` llama a `i18n.changeLanguage`, actualiza `document.documentElement.lang` y guarda la preferencia. No recarga la página: los formularios conservan lo escrito y no hay llamadas HTTP (`prefs.test.tsx`).
- **Paridad:** `en.ts` se declara como `Recursos`, derivado de `es.ts` (`types.ts`). Una clave que falte en inglés rompe `tsc`. Esto comprueba la paridad **por tipo**; no hay prueba en tiempo de ejecución (ver §21).
- Los mensajes de validación son claves (`validation.required`, etc.) y se traducen al mostrarse, así cambian al cambiar de idioma.
- Las fechas usan `Intl.DateTimeFormat` con el idioma activo (`shared/lib/format.ts`).

---

## 13. Tema (`ThemeProvider`)

- Preferencias: `light`, `dark` o `system`. Se guardan en `localStorage` con la clave `incidesec.theme` (solo la preferencia).
- Antes del primer render, el script de `index.html` aplica la clase `dark` en `<html>` (sin destello).
- `ThemeProvider` sigue `prefers-color-scheme` cuando la preferencia es `system` y mantiene sincronizada la clase.
- Los colores son tokens CSS (`styles/tokens.css`): `:root` para claro y `html.dark` para oscuro. Tailwind usa `@custom-variant dark (&:where(.dark, .dark *))`.
- Si `localStorage` está bloqueado, el tema y el idioma siguen funcionando en memoria (prueba "almacenamiento del navegador bloqueado").

---

## 14. Formularios y validaciones

| Formulario | Esquema | Reglas principales (iguales a las del backend) |
|---|---|---|
| Login | `loginSchema` | `dominio` obligatorio, ≤ 255, sin espacios, `@` ni `/`; `correo` obligatorio, ≤ 320, formato de correo; `password` obligatoria, ≤ 128 |
| Código MFA | `mfaSchema` | Exactamente 6 dígitos |
| Registro de incidente | `incidenteSchema` | `titulo` obligatorio, ≤ 250; `descripcion` obligatoria, ≤ 10000; sin U+0000 |
| Acción de seguimiento | `accionSchema` | `detalle` obligatorio, ≤ 4000; sin U+0000 |
| Cambio de estado | Regla en `CambiarEstado` (no Zod) | Si el estado destino es final (`CERRADO` o `FALSO_POSITIVO`), el motivo es obligatorio |

- React Hook Form con `zodResolver`; `noValidate` en el formulario para que el navegador no interfiera.
- Errores visibles en el campo (`aria-invalid`, `aria-describedby`, `role="alert"`).
- El botón se deshabilita mientras se envía (`cargando`), lo que evita el doble envío (prueba "deshabilita el boton mientras se envia").
- Espejo de transiciones (`features/incidents/utils/estados.ts`): solo para no ofrecer cambios que se sabe inválidos. **El servidor decide**: si el estado no es válido responde 409 `TRANSICION_INVALIDA` y la interfaz lo muestra.

---

## 15. Manejo de errores

`shared/lib/errores.ts` → `mensajeDeError(e, t)` devuelve `{ texto, referencia? }`:
- `NetworkError` → `errors.network`.
- `ApiError` con 429 → `errors.tooManyAttempts` con los segundos de `Retry-After`, o `errors.tooManyAttemptsNoTime`.
- `ApiError` con otro código → clave `errors.<CODIGO>` si existe; si no, `errors.ERROR_INTERNO` (5xx) o `errors.unknown` (resto).
- `referencia` = `correlacion` del backend, mostrada como "Referencia: …" para soporte.

Principio: **nunca se muestra el texto del servidor** (que está en español técnico), solo el texto traducido por código.

Códigos con clave i18n: `CREDENCIALES_INVALIDAS`, `NO_AUTENTICADO`, `ACCESO_DENEGADO`, `NO_ENCONTRADO`, `VALIDACION_FALLIDA`, `SOLICITUD_INVALIDA`, `CONFLICTO`, `TRANSICION_INVALIDA`, `INCIDENTE_CERRADO`, `FILTRO_INVALIDO`, `ESTADO_INVALIDO`, `TIPO_RESERVADO`, `MFA_INVALIDO`, `MFA_ENVIO_FALLIDO`, `ERROR_INTERNO`.

Sin clave (caen al mensaje genérico): `RESPONSABLE_SIN_ACCESO`, `MODELO_NO_CONFIGURADO`, `MODELO_INCOHERENTE`, `MODELO_AMBIGUO` y los códigos de administración y riesgos (no hay pantallas para ellos).

Otros manejos: `ErrorPage` para fallos de render; en listados, error con botón "Reintentar" (con `retry` de TanStack Query: una vez, solo red o 5xx).

---

## 16. Seguridad del frontend

- **Token:** solo en memoria (§11). Ninguna contraseña se guarda; el formulario se vacía al cerrar sesión.
- **Destino tras el login:** solo rutas internas (`/...`). Se rechazan `//`, `\`, URLs externas y `/login` (prueba parametrizada con 5 casos).
- **Identificador en la URL:** `incidentsApi` codifica el id con `encodeURIComponent`; un valor como `../../admin` no cambia la ruta de la petición (prueba "codifica el id").
- **Aislamiento:** la organización sale siempre de la sesión del backend (`GET /api/auth/me`); el frontend no envía `organizacionId` (solo aparece en el tipo `Perfil` y en el auxiliar de pruebas). Un recurso de otra organización llega como 404 y se muestra como "No se pudo cargar".
- **Permisos en pantalla:** `tienePermiso` solo oculta. La autorización real es del backend.
- **Sin HTML inyectado:** React escapa el contenido; `escapeValue: false` en i18next es seguro porque React ya escapa.
- **Sin `dangerouslySetInnerHTML` ni `innerHTML`:** búsqueda por texto en `src/` sin coincidencias (no es análisis estático formal).
- **Sin CSP:** el script inline del tema impediría una política `script-src 'self'` sin hash. Pendiente (ver §21).
- **Variables de entorno:** ningún secreto. Solo `VITE_API_URL` y `VITE_API_PROXY` (no sensibles). Las variables `VITE_*` se incluyen en el bundle; no deben usarse para secretos.

---

## 17. Flujos extremo a extremo

### 17.1 Inicio de sesión (recorrido paso a paso)

1. **Navegador** abre `/incidentes` sin sesión. `RequireAuth` (`app/guards.tsx`) ve `perfil === null` y redirige a `/login` con `state.desde = "/incidentes"`.
2. **`LoginPage`** (`features/auth/pages/LoginPage.tsx`) calcula `destino` y muestra `LifecyclePanel` y `LoginForm`.
3. **`LoginForm`** (`components/LoginForm.tsx`) usa React Hook Form con `zodResolver(loginSchema)`. El usuario escribe y pulsa "Iniciar sesión".
4. **Zod** (`schemas/loginSchema.ts`) valida dominio, correo y contraseña. Si falla, muestra claves de error traducidas y no llama a la red.
5. **`enviar`** llama a `iniciarSesion({dominio, correo, password})` de `AuthProvider` (`state/AuthProvider.tsx`), con datos recortados.
6. **`authApi.login`** (`api/authApi.ts`) llama a `peticion('/api/auth/login', { metodo: 'POST', publica: true })`.
7. **`peticion`** (`shared/api/http.ts`) envía `POST /api/auth/login` **sin** cabecera Bearer. El proxy de Vite lo reenvía a `localhost:8080`.
8. **Spring Boot:** `AuthController.login` valida `LoginRequest` (`Dtos.java`: dominio o `organizacionId`, correo, contraseña) y llama a `AuthService.login(req, ip)`. `SecurityConfig` ya permite `POST /api/auth/login` sin token.
9. **AuthService** reserva cupos en `LimitadorLogin` (IP+organización, cuenta+IP, cuenta global); si se excede, responde 429 `DEMASIADOS_INTENTOS` con `Retry-After`.
10. **PostgreSQL (lectura):** `OrganizacionRepository.buscarPorDominio` y `UsuarioRepository.buscarPorCorreo` buscan la organización y el usuario. Se compara la contraseña con BCrypt (siempre, aunque el usuario no exista).
11. Si hay error, **AuditoriaService** escribe `LOGIN_FALLIDO` en `eventos_auditoria` (con límite por ventana) y responde 401 `CREDENCIALES_INVALIDAS`.
12. Si es correcto y **MFA** está apagado, **EmisorSesion.emitir** crea el id de sesión, genera el **JWT** (`TokenService`, HS256) y guarda en `sesiones` el **hash SHA-256** del token con su expiración inicial (`SesionService.expiracionInicial`). Escribe `LOGIN_EXITOSO` en `eventos_auditoria`.
13. La respuesta es `LoginResponse` con `accessToken`, `tokenType: "Bearer"`, `expiresIn` y `mfaRequerido: false`.
14. **AuthProvider.iniciarSesion** recibe la respuesta: si `mfaRequerido` es true devuelve el `desafioId` (paso MFA); si no, llama a `abrirSesion`.
15. **abrirSesion** guarda el token en memoria con `sesionToken.poner` y pide el perfil con `authApi.perfil()`.
16. **GET /api/auth/me:** `SesionJwtConverter` valida el JWT y **revalida la sesión en BD** (hash, revocación, expiración, usuario y organización activos) y carga los permisos como `PERM_*`. `AuthController.me` devuelve `PerfilResponse` (`AuthService.perfil`, `UsuarioRepository.rolesDe`).
17. **AuthProvider** guarda el `perfil` en el estado. Si la petición de perfil falla, borra el token y relanza el error.
18. **LoginForm** llama a `alIniciar()`; **LoginPage** navega a `destino` (la ruta original si era interna, o `/`).
19. **RequireAuth** ahora ve `perfil` y deja pasar; **RequirePermission** comprueba `INCIDENTES_LEER` con `tienePermiso`.
20. **HomePage** (`features/shell/pages/HomePage.tsx`) muestra "Hola, <nombre>" con la organización, los permisos y el estado de los módulos. Ruta `/` sin datos de ejemplo.

Diagrama de secuencia:

```plantuml
@startuml
actor Navegador
participant "LoginForm + zod" as LF
participant "AuthProvider" as AP
participant "authApi / http.ts" as HTTP
participant "AuthController" as AC
participant "AuthService" as AS
participant "LimitadorLogin" as LL
participant "EmisorSesion / TokenService" as ES
database "PostgreSQL\n(usuarios, sesiones, eventos_auditoria)" as DB

Navegador -> LF: escribe dominio, correo y contraseña
LF -> LF: zodResolver(loginSchema)
LF -> AP: iniciarSesion(datos)
AP -> HTTP: login(datos)  [publica: sin Bearer]
HTTP -> AC: POST /api/auth/login
AC -> AS: login(req, ip)
AS -> LL: reservarTodos(cupos)
AS -> DB: buscar organización y usuario, comparar BCrypt
alt credenciales incorrectas
  AS -> DB: INSERT eventos_auditoria LOGIN_FALLIDO
  AS --> HTTP: 401 CREDENCIALES_INVALIDAS
else correcto
  AS -> ES: emitir(org, usuario)
  ES -> DB: INSERT sesiones (hash SHA-256 del token)
  ES -> DB: INSERT eventos_auditoria LOGIN_EXITOSO
  ES --> HTTP: 200 LoginResponse (accessToken)
end
HTTP --> AP: LoginResponse
AP -> AP: sesionToken.poner(accessToken) [solo memoria]
AP -> HTTP: perfil()  [GET /api/auth/me con Bearer]
HTTP -> AC: GET /api/auth/me
note right: SesionJwtConverter revalida la sesión en BD y carga PERM_*
AC --> HTTP: 200 PerfilResponse
AP -> AP: setPerfil(perfil)
LF -> Navegador: navigate(destino) -> HomePage
@enduml
```

### 17.2 Listado, registro, detalle y cambio de estado de incidentes

- **Listado** (`IncidentListPage`): `useIncidentList(estado, pagina)` → `incidentsApi.listar` → `GET /api/incidentes?pagina=&tamano=20[&estado=]`. El filtro y la página viven en la URL; `keepPreviousData` evita parpadeos al paginar. Enlace a cada detalle por código.
- **Registro** (`IncidentFormPage`): validación Zod → `useCreateIncident` → `POST /api/incidentes` (201). Al éxito, invalida `['incidentes']` y navega a `/incidentes/<id>` con `state.creado` para mostrar "Incidente INC-… registrado".
- **Detalle** (`IncidentDetailPage`): `useIncident(id)` y `useIncidentActions(id)` (pide la página 0 con tamaño 100). Muestra el historial con el total y avisa si hay más acciones que las mostradas.
- **Cambio de estado** (`CambiarEstado`): lista solo `siguientes(actual)` (espejo de UX). Si el destino es final, exige motivo en la interfaz; el servidor vuelve a exigirlo (400). Respuesta 409 → mensaje de transición no permitida. Al éxito invalida `['incidentes']`, lo que refresca detalle, listado y acciones.
- **Acción de seguimiento** (`AccionForm`): `POST /api/incidentes/{id}/acciones` con `{detalle}`; el backend registra tipo `SEGUIMIENTO`. Al éxito vacía el campo e invalida el historial.

Diagrama (PlantUML):

```plantuml
@startuml
actor Usuario
participant "CambiarEstado" as CE
participant "useChangeState" as UC
participant "incidentsApi" as IA
participant "IncidenteController" as IC
database "PostgreSQL" as DB
Usuario -> CE: elige nuevo estado y motivo
CE -> UC: mutateAsync({estado, detalle})
UC -> IA: cambiarEstado(id, estado, detalle)
IA -> IC: PATCH /api/incidentes/{id}/estado
IC -> DB: cambio de estado + acciones_seguimiento (misma transacción)
IC --> IA: 200 IncidenteResponse
UC -> UC: invalidateQueries(['incidentes'])
CE --> Usuario: "Estado actualizado."
@enduml
```

### 17.3 Cambio de idioma y de tema (sin recarga)

```plantuml
@startuml
actor Usuario
participant "LanguageSwitcher" as LS
participant "cambiarIdioma (i18n/index.ts)" as CI
participant "ThemeSwitcher" as TS
participant "ThemeProvider" as TP
database "localStorage" as LSD
Usuario -> LS: pulsa EN
LS -> CI: cambiarIdioma('en')
CI -> CI: i18n.changeLanguage('en')  [los componentes se vuelven a dibujar]
CI -> CI: document.documentElement.lang = 'en'
CI -> LSD: incidesec.lang = 'en'
Usuario -> TS: pulsa Oscuro
TS -> TP: setPreferencia('dark')
TP -> TP: useEffect -> classList.toggle('dark', true) en <html>
TP -> LSD: incidesec.theme = 'dark'
note over LSD: no se guardan tokens ni datos de sesión
@enduml
```

### 17.4 Cierre de sesión y 401

- **Logout:** `AppLayout.salir` → `cerrarSesion` → `POST /api/auth/logout` (204). En `finally` se limpia el estado y la caché; luego `navigate('/login', { replace: true })`.
- **401 en una petición autenticada:** `peticion` borra el token y llama a `alVencerSesion` → `limpiar()` + `sesionVencida = true`. `RequireAuth` redirige a `/login` y se muestra "Su sesión venció o fue cerrada".

---

## 18. Pruebas

### 18.1 Tabla

| Archivo | Tipo | Qué verifica | Nº de pruebas | Resultado y fecha | Informe |
|---|---|---|---|---|---|
| `src/features/auth/auth.test.tsx` | Componente + integración de rutas (fetch simulado) | Login con contrato real, errores 400/401/403/404/429/500 y red, MFA, reenvío 202, teclado, destino seguro (5 casos), menú por permisos, móvil con Escape, 403/404, módulos en desarrollo, logout (también con fallo), 401 | 27 | Pasan en `pnpm test` (2026-11-08) | `docs/pruebas/2026-11-08/INFORME_FRONTEND_HITO1.md` |
| `src/features/incidents/incidents.test.tsx` | Componente + integración (fetch simulado) | Listado real, estado vacío, filtro y reintento, permiso de creación, registro y validación, historial, cambio de estado con 409, motivo al cerrar, acciones, codificación de id, historial truncado, 404, fechas por idioma | 14 | Ídem | Ídem |
| `src/shared/prefs.test.tsx` | Componente | Idioma sin recarga conservando formularios, claves visibles, persistencia mínima, almacenamiento bloqueado, tema claro/oscuro/sistema, restauración | 7 | Ídem | Ídem |
| `src/shared/lib/errores.test.ts` | Unitaria | Mensaje traducido por código (no el del servidor), 429, 5xx, 4xx desconocido, red, transiciones espejo | 5 | Ídem | Ídem |
| **Total** | | | **53** | **53 pasan** (ejecución única de Claude principal tras las últimas correcciones; corridas previas de 42 pruebas dieron el mismo resultado) | |

### 18.2 Comandos (desde `frontend/`, PowerShell)

```powershell
pnpm install
pnpm test          # vitest run: 53 pruebas, jsdom, fetch simulado
pnpm exec tsc -b   # compilación de tipos (incluye el control de paridad es/en)
pnpm exec eslint . # lint
pnpm build         # tsc -b && vite build
```

Resultados comunicados (2026-11-08): `tsc -b` sin errores; `eslint .` sin problemas; `pnpm build` correcto con bundle JS de **578.6 kB** (**179.9 kB** gzip) y aviso de fragmento mayor de 500 kB (sin *code splitting*).

### 18.3 Qué NO se probó

- Ninguna prueba contra el backend real. La única comprobación con el backend fue `curl` a través del proxy de Vite (ver §20.3): login con dominio inexistente (401), cuerpo inválido (400) y sin token (401).
- **Login exitoso real no comprobado:** no se dispone de las contraseñas de los administradores de laboratorio y no se crearon usuarios.
- Sin E2E (Playwright no instalado), sin capturas de pantalla, sin pruebas de contraste automatizadas, sin axe, sin pruebas de usabilidad con usuarios, sin pruebas de viewport ni de navegadores.
- MFA solo con `fetch` simulado; el backend tiene el MFA apagado.
- Sin cobertura medida (no se ejecutó con cobertura).

---

## 19. Postman

**No aplica.** Este hito no añadió ni cambió endpoints del backend; la colección `backend/postman/IncideSec.postman_collection.json` no se modificó. Las pruebas manuales de la interfaz no están en Postman.

---

## 20. Configuración y operación

### 20.1 Variables

| Variable | Dónde se lee | Valor por defecto | Efecto |
|---|---|---|---|
| `VITE_API_URL` | `shared/api/http.ts` (`import.meta.env`) | vacío (mismo origen) | Prefijo de la API en el bundle. Se fija al compilar; con vacío usa el proxy de Vite en desarrollo |
| `VITE_API_PROXY` | `vite.config.ts` (`process.env`, no `import.meta.env`) | `http://localhost:8080` | Destino del proxy `/api` en `pnpm dev` |

Sin `.env` versionado. No hay secretos en el frontend.

### 20.2 Arranque

Backend (laboratorio, sin bootstrap, desde `backend/`):

```powershell
.\scripts\iniciar.cmd lab     # base Incidesec_test; secretos por DPAPI (ver docs/arquitectura/GUIA_ARRANQUE_LOCAL.md)
```

Frontend (desde `frontend/`):

```powershell
pnpm install
pnpm dev                      # http://localhost:5173 (strictPort)
```

Para pruebas que escriben datos, usar siempre el backend `lab` (`Incidesec_test`). El modo `dev` apunta a `incidesec_dev`, donde el login y los POST escriben.

### 20.3 Comprobación del contrato (sin usuarios nuevos)

Verificación comunicada por el agente principal (`curl` a través del proxy de Vite, 2026-11-08; no se guardó salida en el repositorio): `POST /api/auth/login` con dominio inexistente → 401 `CREDENCIALES_INVALIDAS`; cuerpo inválido → 400 `VALIDACION_FALLIDA`; sin token en `GET /api/incidentes` → 401 `NO_AUTENTICADO`. No se ejecutó un login exitoso.

---

## 21. Limitaciones, riesgos y pendientes

Numeración del auditor (solo lectura, 2026-11-08). Corregidos en el hito: A1, M1–M7, B3–B6, B12, B15.

| Id | Riesgo o pendiente | Impacto | Acción |
|---|---|---|---|
| B1 | Versiones de dependencias no contrastadas con el registro. `react-router-dom` y `react-router` pueden ser redundantes | Mantenimiento | Revisar `pnpm why react-router` y elegir una (POR VERIFICAR) |
| B2 | Doble fuente de la máquina de estados: `utils/estados.ts` (frontend) y `EstadoIncidente` (backend) | Divergencia silenciosa | Prueba de contrato o generar la tabla desde un único origen. El servidor siempre manda |
| B7 | Hover del botón primario ~4.5:1 (estimado a mano) | Contraste | Medir con herramienta |
| B8 | Panel del login con colores fijos de Tailwind (slate/teal) sobre navy | Excepción de tokens | Pasar a tokens |
| B9 | Sin CSP; el script inline del tema la impediría sin hash | Seguridad web | Añadir hash del script o mover a archivo |
| B10 | `Retry-After` no expuesto en CORS | Solo si el frontend va en otro origen | Con el proxy no afecta. Backend sin modificar |
| B11 | `MfaStep` llama a `authApi.reenviarMfa` directamente desde un componente | Arquitectura | Mover a `AuthProvider` |
| B13 | Claves i18n sin uso (`common.save/close/back/cancel/optional`, `shell.account`, `app.tagline`, `auth.hidePassword`, `risk.levels.*`) y `estadoSchema` sin uso | Limpieza | Eliminar o usar |
| B14 | Un 401 a mitad de formulario pierde los datos escritos. Códigos de administración y riesgos sin clave i18n | Experiencia | Guardar borrador o pantalla de reingreso |
| Obs. 1 | Lectura: un 401 en `GET /api/auth/me` justo tras el login muestra también "sesión vencida" | Mensaje confuso | Probar y corregir (POR VERIFICAR) |
| Obs. 2 | `tsconfig.app.json` no declara `strict`. En TS 6.0 el valor por defecto de `strict` sería `true` | Rigor de tipos | Confirmar en la documentación de TS 6.0 (POR VERIFICAR) |
| Obs. 3 | `@hookform/resolvers` declarado como `^7.0.3` junto a `zod` 4 | Compatibilidad | Confirmar la combinación soportada (POR VERIFICAR); la build y las pruebas pasan |
| Obs. 4 | `estadoSchema` existe pero no se usa en ninguna pantalla | Limpieza | Eliminar o usar (ver B13) |
| Obs. 5 | `AppLayout.tsx` tiene una línea con sangría incorrecta (`const [abierto...`) y `LoginPage.tsx` un `&&` sin espacio | Estilo | Corrección cosmética (no bloqueante) |
| Obs. 6 | `MfaStep` no muestra la referencia de correlación en los errores | Soporte | Añadir `referencia` |
| P1 | Pérdida de sesión al recargar (decisión D42) | Usabilidad | Solo revisitable con cookies HttpOnly o refresh token en backend (decisión de arquitectura) |
| P2 | Sin code splitting: bundle 578.6 kB | Rendimiento | `React.lazy` por módulo |
| P3 | Sin paridad es/en en ejecución, sin E2E, sin axe, sin contraste automático | Calidad | Pruebas nuevas |
| P4 | Sin pantallas: usuarios, roles, auditoría, riesgos, evidencias, correo, Wazuh, reportes, IA | Alcance | Ver `docs/estado/PLAN_TRABAJO_PENDIENTE.md` |

---

## 22. Defensa académica

1. **¿Por qué React y no una plantilla PHP?** Componentes reutilizables, tipado con TypeScript y un ecosistema maduro. La API REST ya separa backend y frontend.
2. **¿Qué es un componente y qué es un hook?** Una función que devuelve interfaz; un hook es una función `use...` que reutiliza lógica de estado o de servicios (por ejemplo `useAuth`).
3. **¿Dónde guarda el token?** Solo en memoria del módulo HTTP. Así no queda en `localStorage` ni en la URL, pero se pierde al recargar. Es una decisión consciente y limitada.
4. **¿Por qué no cookies HttpOnly?** El backend es stateless y solo admite Bearer (`SecurityConfig`). Cambiarlo sería una decisión de arquitectura del backend.
5. **¿El frontend decide quién puede ver qué?** No. Oculta menús según permisos para la experiencia; Spring Security y `@PreAuthorize` deciden en cada endpoint.
6. **¿Qué pasa si alguien manipula la URL de un incidente de otra organización?** El backend responde 404; la pantalla muestra "No se pudo cargar el incidente".
7. **¿Por qué se valida dos veces (Zod y backend)?** Zod evita viajes inútiles y da mensajes inmediatos; el backend es la validación real.
8. **¿Qué se muestra cuando falla la red o el servidor?** Un mensaje traducido por código con una referencia de correlación; nunca el texto técnico del servidor.
9. **¿Cómo se cambia de idioma sin perder datos?** `i18n.changeLanguage` vuelve a dibujar los textos; el estado de los formularios no se toca. La prueba lo verifica.
10. **¿Cómo se garantiza que inglés tiene todas las claves?** El tipo `Recursos` se deriva de `es.ts`; si falta una clave en `en.ts`, `tsc` falla. Esto no sustituye una prueba en ejecución.
11. **¿Por qué no shadcn/ui?** Para evitar CLI y dependencias adicionales. Los controles mínimos (Button, Field, Alert) usan tokens propios.
12. **¿Qué tan probado está?** 53 pruebas automatizadas con `fetch` simulado. No hay E2E ni pruebas con usuarios; no se probó un login exitoso contra el backend real.
13. **¿Qué significa "sin datos de ejemplo"?** Las pantallas no muestran cifras inventadas; los módulos no implementados dicen "en desarrollo".
14. **¿Por qué el modo oscuro se aplica antes del render?** Un script en `index.html` lee la preferencia y pone la clase `dark`, así no hay destello claro-oscuro.
15. **¿Qué falta para la usabilidad (Etapa 3)?** Pruebas con usuarios reales de PYMES, cuestionario y registro de resultados. Hoy no existen.

---

## 23. Checklist de cierre

- [x] Guía completa en `docs/arquitectura/` (esta guía)
- [x] Pruebas unitarias y de componente ejecutadas (53, con cifras citadas en `docs/pruebas/2026-11-08/INFORME_FRONTEND_HITO1.md`)
- [ ] Pruebas contra backend real con login exitoso (PENDIENTE: credenciales de laboratorio no verificadas por el agente)
- [ ] E2E y pruebas de usabilidad (PENDIENTE)
- [x] Postman: no aplica (sin endpoints nuevos)
- [x] Sin secretos en archivos, logs ni capturas
- [x] Sin cambios en el esquema de base de datos
- [x] `docs/estado/ESTADO_ACTUAL.md` actualizado
- [x] `docs/estado/DECISIONES_TECNICAS.md` actualizado (D42 a D49)
- [ ] Hash del commit del hito (PENDIENTE: se registrará al commitear)
</content>
