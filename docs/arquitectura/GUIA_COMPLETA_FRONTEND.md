# Guía completa del frontend de IncideSec

Fecha: 2026-11-09 · Commits de referencia: `b5e6436` (cajón móvil, tokens, storage), `4422a9a` (identidad visual y pantalla de organización), `6444a41` (panel de evidencias en el detalle del incidente); base `c5cddb0` · Estado global: **implementado y probado de forma automatizada con `fetch` simulado; no validado** contra el backend real ni con usuarios.

Esta guía sigue la estructura de `docs/arquitectura/PLANTILLA_GUIA_MODULO.md`, adaptada a una aplicación de interfaz: no hay tablas propias (los datos viven en el backend), así que las secciones de modelo de datos y Postman se explican como "No aplica" con su motivo.

Leyenda: **DISEÑADO** (está previsto en documentos), **IMPLEMENTADO** (existe código), **PROBADO** (hay ejecución automatizada citada), **VALIDADO** (además, ejecución contra el sistema real y criterio académico confirmado). Lo que no se pudo comprobar se marca **POR VERIFICAR**.

---

## 1. Propósito y alcance

**Qué resuelve.** Es la pantalla con la que una persona de una MYPE o PYME boliviana entra a IncideSec, ve sus permisos, registra incidentes de seguridad, consulta su historial y cambia el estado de cada caso. Todo dato mostrado sale de la API real; no hay datos de ejemplo.

**Qué incluye (IMPLEMENTADO):**
- Inicio de sesión con dominio de la organización, correo y contraseña; mostrar u ocultar contraseña; estados de carga y errores traducidos.
- Segundo factor (TOTP, correo y recuperación): aparece únicamente si el login responde `mfaRequerido=true`. La gestión de factores está en `features/mfa` (2026-11-09; probada con `fetch` simulado, no validada en navegador).
- Diseño propio con tokens de color, modo claro y oscuro; cabecera con organización y usuario; selector de tema y de idioma en un menú accesible (`MenuSelector`).
- Idioma español e inglés sin recargar la página.
- Detalle de incidente: panel de evidencias (lista real, alta con `EVIDENCIAS_GESTIONAR`, descarga con la cookie de sesión y verificación local de SHA-256, cambio de estado de conservación). Sin navegador probado (`GUIA_COMPLETA_MODULO_EVIDENCIAS.md`).
- Menú lateral según permisos: barra lateral colapsable en escritorio (preferencia `incidesec.sidebar`, decisión D56) y cajón móvil como diálogo modal; páginas 403, 404 y de error.
- Incidentes: listado con filtro de estado y paginación en la URL, registro, detalle, cambio de estado e historial con registro de acciones.
- Administración (RF-02 y consulta de auditoría de RNF-04): usuarios (listado con búsqueda y filtro de estado en el cliente, alta, activar o desactivar con confirmación, roles), roles y permisos (alta, renombrar, permisos) y consulta de auditoría con filtros, sobre el `/api/admin` existente.
- Botón «Volver» en el detalle y en el registro de incidentes.
- Configuración de organización (`/organizacion`, IMPLEMENTADO y PROBADO con `fetch` simulado): nombre visible, logotipo privado (subir, reemplazar, retirar), colores con contraste AA, modo, idioma y zona horaria predeterminados. Sin `ORGANIZACION_CONFIGURAR` la pantalla es de solo lectura. Detalle y diagramas en `docs/arquitectura/GUIA_COMPLETA_MODULO_ORGANIZACION.md`; decisiones D57 a D61 y D64.

**Qué NO incluye (PENDIENTE o no iniciado):** asignación de responsable y edición de incidente (sin pantalla; los endpoints existen), señales de correo, alertas de Wazuh, reportes, políticas, integraciones y asistente de IA. Las evidencias sí tienen panel (ver §5 y `GUIA_COMPLETA_MODULO_EVIDENCIAS.md`), pero sin prueba en navegador. La personalización por organización ya tiene pantalla (ver lista de "Qué incluye" y §17.6). Desde 2026-11-09 la evaluación y la matriz de riesgo tienen pantalla (`/riesgos`), sin modelo aprobado cargado y sin validar en navegador (ver §8 y `GUIA_COMPLETA_MODULO_RIESGOS.md` §8.5). Los módulos sin pantalla siguen sin datos.

---

## 2. Correspondencia con requisitos académicos

El texto de los requisitos RF-01 a RF-13 y de los RNF no está en el repositorio (ver `docs/academico/MATRIZ_TRAZABILIDAD.md`). Los identificadores de esta tabla son los que constan en la matriz; los que no constan se marcan como propuestos.

| Requisito | Cobertura en el frontend | Estado | Evidencia |
|---|---|---|---|
| RF-01 Autenticación (login, sesión, logout) | `features/auth/*`, `shared/api/http.ts`, `app/guards.tsx` | IMPLEMENTADO · PROBADO (fetch simulado) · no VALIDADO contra backend real con contraseña | `auth.test.tsx` (27 pruebas de auth + sesión + rutas) |
| RF-02 Usuarios, roles y permisos | `features/admin/*` (usuarios, roles y auditoría) sobre `AdminController`; los permisos también ocultan menús y pantallas (`navigation.ts`, `RequirePermission`) | IMPLEMENTADO · PROBADO (fetch simulado) · no VALIDADO contra backend real | `admin.test.tsx` (28 contando los casos de `it.each`) y `auth.test.tsx` (menú por permisos, 403) |
| Incidentes (registro, estados, historial) | `features/incidents/*` | IMPLEMENTADO · PROBADO (fetch simulado) · no VALIDADO | `incidents.test.tsx` (14 pruebas) |
| Asignación de responsable (sección 9 del alcance, ID por confirmar) | No implementado en la UI | PENDIENTE | — |
| RF-07 y RF-08 (evaluación y matriz de riesgo) | Pantalla `/riesgos` (2026-11-09): matriz 5×5, incidentes por nivel, evaluación vigente, historial y formulario. Sin modelo cargado muestra el estado «No hay un modelo de riesgo configurado» | IMPLEMENTADO · PROBADO (`riesgos.test.tsx`, fetch simulado) · no VALIDADO (modelo no cargado, sin navegador) | `features/riesgos/*`; `docs/arquitectura/GUIA_COMPLETA_RBAC_PERMISOS.md` |
| RNF-07 usabilidad para PYMES (confirmado por el usuario; redacción exacta por verificar) | Diseño con textos claros, errores traducidos, estados vacíos sin datos inventados, navegación por teclado | PARCIAL: sin pruebas de usabilidad con usuarios | Pruebas de componente; ver `INFORME_FRONTEND_HITO1.md` |
| RNF-08 compatibilidad y diseño responsive (confirmado por el usuario; redacción exacta por verificar) | Barra lateral en escritorio (colapsable) y cajón en móvil (diálogo modal); tablas con desplazamiento horizontal; encabezado de ancho estable con selectores de idioma y tema | PARCIAL: sin pruebas en navegadores ni en anchos reales | Sin evidencia de viewport; la estabilidad del encabezado se comprueba por clases en jsdom |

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
| `src/features/admin/` | Usuarios, roles y consulta de auditoría | Acceso a la API solo por `adminApi`; las reglas de la pantalla son espejo de UX, el servidor decide |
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
  [UsersPage] --> [useAdmin]
  [RolesPage] --> [useAdmin]
  [AuditPage] --> [useAdmin]
  [useAdmin] --> [adminApi]
}
package "shared" {
  [http.ts (peticion)]
  [errores.ts (mensajeDeError)]
  [ThemeProvider]
  [LanguageSwitcher]
  [ThemeSwitcher]
  [MenuSelector]
  [BackButton]
  [Button / Field / Alert]
}
[authApi] --> [http.ts (peticion)]
[incidentsApi] --> [http.ts (peticion)]
[adminApi] --> [http.ts (peticion)]
[http.ts (peticion)] --> [API Spring Boot /api]
[LoginForm] --> [errores.ts (mensajeDeError)]
[IncidentListPage] --> [errores.ts (mensajeDeError)]
[LanguageSwitcher] --> [i18n (cambiarIdioma)]
[LanguageSwitcher] --> [MenuSelector]
[ThemeSwitcher] --> [MenuSelector]
[ThemeSwitcher] --> [ThemeProvider]
@enduml
```

---

## 5. Inventario de archivos

Todas las rutas son relativas a `frontend/`. Hay **65 archivos en `src/`** (`.ts`, `.tsx` y `.css`; recuento del hito de administración) y **11 archivos de configuración o documentación en la raíz**, más `public/favicon.svg`. Las pruebas (`*.test.ts(x)`) y `src/test/` cuentan en el total.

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

### 5.2 `src/` (65 archivos)

| Ruta | Clase / componente / módulo | Responsabilidad | Métodos y funciones importantes | Usa | Lo invocan | Operaciones de red o estado |
|---|---|---|---|---|---|---|
| `src/main.tsx` | Punto de entrada | Crea el router con `rutas`, monta `Providers` y `RouterProvider` dentro de `StrictMode` | `createBrowserRouter(rutas)`, `createRoot().render` | `app/providers`, `app/routes`, `styles/index.css` | Navegador (módulo) | — |
| `src/app/providers.tsx` | `Providers` | Orden de proveedores: i18n → tema → caché → autenticación | `Providers({children})`, `useState(crearQueryClient)` | `i18n`, `ThemeProvider`, `AuthProvider`, `crearQueryClient` | `main.tsx`, `test/helpers.tsx` | — |
| `src/app/routes.tsx` | `rutas: RouteObject[]` | Tabla de rutas: `/login` público; el resto bajo `RequireAuth` > `AppLayout` | — | Páginas de auth, incidents y shell; `guards`; `AppLayout` | `main.tsx`, `test/helpers.tsx` | — |
| `src/app/guards.tsx` | `RequireAuth`, `RequirePermission` | Sin perfil → `/login` con `state.desde`; sin permiso → `ForbiddenPage` | `RequireAuth()`, `RequirePermission({permiso, children})` | `useAuth`, `ForbiddenPage` | `routes.tsx` | — |
| `src/app/queryClient.ts` | `crearQueryClient` | Caché: `staleTime` 15 s, sin reenfoque, reintento de 1 vez solo para red o 5xx | `crearQueryClient()` | `ApiError`, `@tanstack/react-query` | `providers.tsx`, `test/helpers.tsx` | — |
| `src/app/layouts/AppLayout.tsx` | `AppLayout` (por defecto), `Enlace` (interno) | Cabecera, barra de escritorio colapsable (16 rem o 4,5 rem, solo iconos; `incidesec.sidebar`), cajón móvil como diálogo modal (Escape cierra; el foco va al botón de cerrar; sin trampa de foco con Tab), salto al contenido, cierre de sesión | `AppLayout()`, `salir()`, `menu(compacto)`, `alternar()`, `leerContraida()`, `Enlace({item, compacto, alElegir})` | `useAuth`, `NAVEGACION`, `LanguageSwitcher`, `ThemeSwitcher`, `Marca`, `Button`, `NavLink` | `routes.tsx` | Llama `cerrarSesion` (POST logout) |
| `src/shared/api/http.ts` | `ApiError`, `NetworkError`, `registrarAlVencerSesion`, `peticion` | Único cliente HTTP (Fetch). `credentials: 'include'`; `X-XSRF-TOKEN` en métodos no seguros; parsea JSON, traduce errores, avisa de sesión vencida ante 401 | `peticion<T>(ruta, op)`, `registrarAlVencerSesion(fn)` | `fetch`, `import.meta.env.VITE_API_URL` | `authApi`, `incidentsApi`, `AuthProvider`, `errores.ts` | Todas las llamadas HTTP de la app |
| `src/shared/lib/errores.ts` | `mensajeDeError` | Convierte cualquier error en texto traducido más referencia de correlación; 429 usa `Retry-After` | `mensajeDeError(e, t)` | `ApiError`, `NetworkError` | `LoginForm`, `MfaStep`, páginas de incidentes | — |
| `src/shared/lib/format.ts` | `fechaHora` | Fecha y hora con `Intl` según el idioma activo | `fechaHora(iso)` | `i18n` | Páginas de incidentes | — |
| `src/shared/theme/themeContext.ts` | `ThemeContext`, `useTheme`, `CLAVE_TEMA`, `normalizarTema` | Contrato del tema: `preferencia` (`light` o `dark`), `setPreferencia`; clave `incidesec.theme`; `normalizarTema` resuelve `system`/`sistema` una vez y cualquier valor desconocido a claro | `useTheme()`, `normalizarTema(v)` | React, `matchMedia` (solo al normalizar) | `ThemeProvider`, `ThemeSwitcher` | — |
| `src/shared/theme/ThemeProvider.tsx` | `ThemeProvider` | Lee la preferencia guardada con `normalizarTema`, alterna la clase `dark` en `<html>`; **no** escucha cambios del sistema después de cargar | `leerPreferencia()`, `setPreferencia(p)` | `localStorage`, `themeContext` | `providers.tsx`, `test/helpers.tsx` | Escribe `localStorage` (solo la preferencia) |
| `src/shared/ui/Button.tsx` | `Button` | Botón con variantes `primary`, `secondary`, `ghost`, `danger`; estado `cargando` con spinner y `aria-busy` | `Button({variante, cargando, ...})` | `clsx`, `lucide-react` | Login, incidentes, layout | — |
| `src/shared/ui/Alert.tsx` | `Alert` | Mensaje con icono (no solo color). `role="alert"` solo para errores | `Alert({tipo, referencia, children})` | `lucide-react` | Todas las pantallas con mensajes | — |
| `src/shared/ui/Field.tsx` | `Field` (forwardRef) | Etiqueta + campo + mensaje, con `aria-invalid` y `aria-describedby` | `Field({etiqueta, error, ayuda, derecha, ...})` | `useId` | `LoginForm`, `MfaStep`, `IncidentFormPage` | — |
| `src/shared/components/LanguageSwitcher.tsx` | `LanguageSwitcher` | Selector de idioma: `MenuSelector` con Español y English (`menuitemradio`) | `LanguageSwitcher()` | `MenuSelector`, `cambiarIdioma` | `LoginPage`, `AppLayout` | Cambia idioma sin recarga |
| `src/shared/components/ThemeSwitcher.tsx` | `ThemeSwitcher` | Selector de tema: `MenuSelector` con Claro y Oscuro (sin «Sistema») | `ThemeSwitcher()` | `MenuSelector`, `useTheme` | `LoginPage`, `AppLayout` | — |
| `src/shared/components/MenuSelector.tsx` | `MenuSelector` | Botón con menú de opción única (`aria-haspopup`, `role="menu"`, `menuitemradio`); Escape, flechas, Inicio y Fin; devuelve el foco al botón; ancho fijo por prop | `MenuSelector({nombre, icono, valor, opciones, alElegir, ancho})` | `clsx`, `lucide-react` | `LanguageSwitcher`, `ThemeSwitcher` | — |
| `src/shared/ui/BackButton.tsx` | `BackButton` | Botón «Volver»: `navigate(-1)` si hay una entrada anterior de la aplicación; si no, navega a la ruta de respaldo | `BackButton({fallback, children})` | `react-router-dom`, `lucide-react` | `IncidentDetailPage`, `IncidentFormPage` | — |
| `src/shared/ui/BackButton.test.tsx` | Pruebas | 3 pruebas: ruta de respaldo sin historial, retroceso con historial, nombre accesible y foco por teclado | — | `BackButton` | Vitest | — |
| `src/features/admin/api/adminApi.ts` | `adminApi` | Endpoints de `/api/admin` | `usuarios`, `crearUsuario`, `estadoUsuario`, `asignarRoles`, `roles`, `crearRol`, `renombrarRol`, `permisosDelRol`, `permisos`, `auditoria` | `peticion` | `hooks/useAdmin.ts` | Ver §7 |
| `src/features/admin/hooks/useAdmin.ts` | Hooks de consultas y mutaciones | Caché bajo `['admin', ...]`; cada mutación refresca la consulta afectada desde el servidor | `useUsuarios`, `useRoles`, `usePermisos`, `useAuditoria`, `useCrearUsuario`, `useEstadoUsuario`, `useAsignarRoles`, `useCrearRol`, `useRenombrarRol`, `usePermisosDelRol`, `TAMANO_AUDITORIA = 20` | TanStack Query, `adminApi` | Páginas de admin | Lectura y escritura de `/api/admin` |
| `src/features/admin/schemas/adminSchemas.ts` | `usuarioSchema`, `rolSchema`, `nombreRolSchema` | Validación de formularios de usuario y rol (ver §14) | — | `zod` | `UsersPage`, `RolesPage` | — |
| `src/features/admin/types.ts` | `Usuario`, `Rol`, `Permiso`, `EventoAuditoria`, `Pagina<T>`, `CrearUsuario`, `FiltroAuditoria` | Contratos de administración | — | — | `adminApi`, páginas | — |
| `src/features/admin/components/PermisosPicker.tsx` | `PermisosPicker` | Selector de permisos de un rol; solo ofrece los que el actor posee (`otorgables`); muestra etiqueta, descripción traducida y código técnico (texto secundario) | `PermisosPicker({catalogo, seleccion, alCambiar, otorgables, deshabilitado})` | React, `permisosEtiquetas.ts` | `RolesPage` | — |
| `src/features/admin/permisosEtiquetas.ts` | `moduloDe`, `etiquetaPermiso`, `descripcionPermiso`, `etiquetaConModulo` | Etiquetas y descripciones traducidas de cada permiso (`admin.perm.<CODIGO>.{label,desc}`, una entrada por permiso del catálogo en ES y EN, incluidos `EVIDENCIAS_*` y `ORGANIZACION_CONFIGURAR`). Un código sin traducción cae al código y a la descripción de la API. Chips «Módulo: Etiqueta» | `etiquetaConModulo(t, codigo)` | `i18next` (`TFunction`) | `PermisosPicker`, `RolesPage` | — |
| `src/features/admin/pages/UsersPage.tsx` | `UsersPage` (y `NuevoUsuario`, `FilaUsuario` internos) | Listado con búsqueda y filtro de estado (cliente), alta, activar o desactivar con confirmación, asignación de roles; reglas espejo | `MAX_ROLES = 8`, `otorgable(r, perfil)`, `useRoles(tienePermiso('ROLES_LEER'))` | `useAdmin`, `useAuth`, `Field`, `Button`, `Alert` | `routes.tsx` | GET usuarios, roles; POST usuario; PATCH estado; PUT roles |
| `src/features/admin/pages/RolesPage.tsx` | `RolesPage` | Roles con sus permisos (chips «Módulo: Etiqueta», código en `title`); alta de rol con ayudas y placeholders (ADMIN, ADMINISTRADOR); renombrar con ayuda; reemplazar permisos; ADMIN sin botón de edición | — | `useAdmin`, `PermisosPicker` | `routes.tsx` | GET roles y permisos; POST rol; PUT rol; PUT permisos |
| `src/features/admin/pages/AuditPage.tsx` | `AuditPage` | Eventos paginados (20 por página) con filtros de acción, entidad y fechas; el actor se muestra truncado | — | `useAuditoria`, `fechaHora` | `routes.tsx` | GET auditoría |
| `src/features/admin/admin.test.tsx` | Pruebas | 28 casos (contando los de `it.each`): acceso 403, menú, usuarios, roles, auditoría, errores traducidos | — | `test/helpers.tsx` | Vitest | fetch simulado |
| `src/features/evidencias/api/evidenciasApi.ts`, `hooks/useEvidencias.ts`, `types.ts` | Datos | Cliente de evidencias (`/api/incidentes/{id}/evidencias`), hooks de lectura, alta y estado, tipos | `evidenciasApi.listar/subir/descargar/cambiarEstado` | `shared/api/http.ts` (`blob`, `FormData`), React Query | `EvidenciasPanel` | — | Sin HTTP real | Ver `GUIA_COMPLETA_MODULO_EVIDENCIAS.md` §5 |
| `src/features/evidencias/components/EvidenciasPanel.tsx` | `EvidenciasPanel` | Lista, alta, descarga con la cookie de sesión y verificación local de SHA-256 (`crypto.subtle`), cambio de estado con fecha de retención; oculta el alta sin `EVIDENCIAS_GESTIONAR` o con incidente cerrado | `EvidenciasPanel({incidenteId, cerrado})` | `useEvidencias`, `evidenciasApi`, permisos de sesión | `IncidentDetailPage.tsx` | — | Pantalla | — |
| `src/features/evidencias/evidencias.test.tsx` | Pruebas | 17 casos (11 `it` y 6 de `it.each`): permisos, lista, alta, validación en cliente, incidente cerrado, descarga e integridad, estado, idioma | — | `test/helpers.tsx` | Vitest | fetch simulado |
| `src/shared/components/Logo.tsx` | `Logo`, `Marca` | Logotipo SVG y marca con nombre de la aplicación; `Marca({reducida})` deja solo el escudo y el nombre queda en `sr-only` | `Logo({className})`, `Marca({reducida})` | `i18n` (en `Marca`) | `LoginPage`, `AppLayout`, `LifecyclePanel` | — |
| `src/features/auth/types.ts` | `LoginRequest`, `LoginResponse`, `Perfil` | Contratos de los DTO de autenticación | — | — | `authApi`, `AuthProvider`, `test/helpers.tsx` | — |
| `src/features/auth/api/authApi.ts` | `authApi` | Llamadas de autenticación | `login`, `perfil`, `logout`, `verificarMfa`, `reenviarMfa` | `peticion` | `AuthProvider`, `MfaStep` | POST login (público), GET me, POST logout, POST mfa/verificar y mfa/reenviar |
| `src/features/auth/schemas/loginSchema.ts` | `loginSchema`, `mfaSchema` | Validación de login (dominio, correo, contraseña) y de código MFA de 6 dígitos. Mensajes = claves i18n | `loginSchema.parse` (vía resolver) | `zod` | `LoginForm`, `MfaStep` | — |
| `src/features/auth/state/authContext.ts` | `AuthContext`, `useAuth` | Contrato del estado de sesión | `useAuth()` (lanza si no hay proveedor) | React | Casi todos los componentes con sesión | — |
| `src/features/auth/state/AuthProvider.tsx` | `AuthProvider` | Perfil, sesión vencida, inicio, MFA, cierre y permisos. Restaura la sesión con `/api/auth/me` al cargar. Al cerrar o vencer, borra perfil y caché | `iniciarSesion`, `completarMfa`, `cerrarSesion`, `tienePermiso`, `abrirSesion`, `limpiar` | `authApi`, `registrarAlVencerSesion`, `useQueryClient` | `providers.tsx` | GET me tras el login; POST logout |
| `src/features/auth/pages/LoginPage.tsx` | `LoginPage` (por defecto) | Página de login; calcula el destino seguro y muestra el paso MFA si corresponde | `destino` (validación de ruta interna), `entrar()` | `LifecyclePanel`, `LoginForm`, `MfaStep`, `useAuth` | `routes.tsx` | — |
| `src/features/auth/components/LoginForm.tsx` | `LoginForm` | Formulario de login con mostrar u ocultar contraseña y errores traducidos | `enviar` (`handleSubmit`), `msg()` | React Hook Form, `zodResolver`, `loginSchema`, `useAuth`, `mensajeDeError`, `Field`, `Button`, `Alert` | `LoginPage` | POST login vía `iniciarSesion` |
| `src/features/auth/components/MfaStep.tsx` | `MfaStep` | Paso de segundo factor: código de 6 dígitos, reenviar, volver | `enviar`, `reenviar` | React Hook Form, `mfaSchema`, `authApi.reenviarMfa`, `useAuth` | `LoginPage` | POST mfa/verificar (vía `completarMfa`) y POST mfa/reenviar (directo, ver §21) |
| `src/features/auth/components/LifecyclePanel.tsx` | `LifecyclePanel` | Panel de marca del login: ciclo de vida de un incidente dibujado una vez | — | `Logo`, `i18n` | `LoginPage` | — |
| `src/features/auth/permisos.ts` | `PERM` (18 códigos exactos), `CACHE_POR_PERMISO`, `descartarCacheNoAutorizada`, `validarPerfil` | Constantes y reglas de permisos efectivos en la interfaz (2026-11-09) | `validarPerfil`, `descartarCacheNoAutorizada` | — | `AuthProvider`, páginas y `RequirePermission` | — |
| `src/features/auth/rbac.test.tsx` | Pruebas | 17 pruebas: segregación de menú y rutas, relectura de permisos, descarte de caché, perfil inválido, 401 con token anterior | — | `test/helpers.tsx` | Vitest | fetch simulado |
| `src/features/riesgos/*` | Módulo de riesgos (UI) | `RiesgosPage`, `MatrizRiesgo`, `RiesgoPanel`, `NivelBadge`, `api/riesgosApi.ts`, `hooks/useRiesgos.ts`, `schemas`, `utils/riesgo.ts`, `riesgos.test.tsx` (14) | — | `shared/api`, `i18n` (clave `risk`) | `routes.tsx`, `IncidentDetailPage` | fetch simulado |
| `src/features/auth/auth.test.tsx` | Pruebas | 27 pruebas: login, errores, MFA, destino seguro, rutas protegidas, menú, 403/404, logout y 401 | — | `test/helpers.tsx` | Vitest | fetch simulado |
| `src/features/shell/navigation.ts` | `NAVEGACION`, `MODULOS_PENDIENTES`, `ItemNav` | Menú: qué ítems existen, su permiso y si ya tienen pantalla | — | `lucide-react` | `AppLayout`, `HomePage` | — |
| `src/features/shell/pages/HomePage.tsx` | `HomePage` | Inicio con datos reales de la sesión y estado de los módulos | `HomePage()`, `Fila`, `Estado` (internos) | `useAuth`, `NAVEGACION`, `MODULOS_PENDIENTES` | `routes.tsx` | — |
| `src/features/shell/pages/ComingSoonPage.tsx` | `ComingSoonPage` | Marcador honesto "Módulo en desarrollo". **Sin uso desde 2026-11-09** (`/riesgos` usa `RiesgosPage`); se conserva como archivo | `ComingSoonPage({clave})` | `i18n` | — (sin importar en `routes.tsx`) | — |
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
| `src/features/incidents/incidents.test.tsx` | Pruebas | 16 pruebas: listado, registro, detalle, estado, historial, codificación de id, 404, fechas, «Volver», selectores con ancho fijo al cambiar de idioma | — | `test/helpers.tsx` | Vitest | fetch simulado |
| `src/i18n/index.ts` | `i18n` (por defecto), `idiomaInicial`, `cambiarIdioma` | Inicializa i18next con recursos en el bundle; idioma guardado → navegador → español | `idiomaInicial()`, `cambiarIdioma(idioma)` | `i18next`, `react-i18next`, `locales/es.ts`, `locales/en.ts` | `providers.tsx`, `LanguageSwitcher`, pruebas | Escribe `localStorage` `incidesec.lang` |
| `src/i18n/types.ts` | `Recursos`, `Idioma`, `IDIOMAS` | Forma de los recursos derivada de `es.ts` | — | `import type es` | `en.ts`, `index.ts` | — |
| `src/i18n/locales/es.ts` | Diccionario español (idioma base) | Textos de toda la aplicación (110 líneas) | — | — | `index.ts`, `types.ts` | — |
| `src/i18n/locales/en.ts` | Diccionario inglés | Mismas claves que `es.ts`, tipado con `Recursos` | — | `types.ts` | `index.ts` | — |
| `src/styles/tokens.css` | Tokens de color | Variables de `:root` y de `html.dark` | — | — | `styles/index.css` | — |
| `src/styles/index.css` | Estilos globales | Tailwind, fuentes locales, variante `dark`, `@theme inline`, foco visible, movimiento reducido, animación de la traza del login | — | `tailwindcss`, `@fontsource-variable/*`, `tokens.css` | `main.tsx` | — |
| `src/shared/lib/errores.test.ts` | Pruebas | 5 pruebas: mensajes por código, 429, 5xx, red y transiciones espejo | — | `errores.ts`, `estados.ts` | Vitest | — |
| `src/shared/prefs.test.tsx` | Pruebas | 11 pruebas: idioma sin recarga, persistencia mínima, almacenamiento bloqueado, tema claro y oscuro, menú de idioma accesible, sin opción Sistema, valor histórico `system` | — | `test/helpers.tsx`, `test/setup.ts` | Vitest | — |
| `src/test/setup.ts` | Preparación de pruebas | `jest-dom`, limpieza, idioma es por defecto, simulación de `matchMedia` (`ponerEsquemaSistema`) | `beforeEach`, `afterEach` | `i18n` | Vitest (`setupFiles`) | — |
| `src/test/helpers.tsx` | Auxiliares de pruebas | Respuestas, perfil de ejemplo, sustitución de `fetch` y montaje de la aplicación | `respuesta`, `perfilDe`, `simularApi`, `montar`, `LOGIN_OK` | `Providers`, `rutas` | Pruebas | — |

**Total de pruebas (frontend):** 249 en 14 archivos (bloque MFA y sesiones, 2026-11-09; cifra comunicada por el agente principal y verificada por Claude; ver §18).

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
| `POST /api/auth/mfa/verificar` | Público; funciona si el método MFA está activo en el despliegue (apagado por defecto) | `authApi.verificarMfa` vía `completarMfa` | 200 `LoginResponse`; 401 `MFA_INVALIDO`; 429 |
| `POST /api/auth/mfa/reenviar` | Público; con el método MFA activo en el despliegue | `authApi.reenviarMfa` | 202 sin cuerpo; 503 `MFA_ENVIO_FALLIDO` |
| `GET /api/incidentes?estado&pagina&tamano` | `INCIDENTES_LEER` | `incidentsApi.listar` (tamaño 20) | 200 `PaginaResponse`; 400 `FILTRO_INVALIDO` |
| `POST /api/incidentes` | `INCIDENTES_CREAR` | `incidentsApi.crear` | 201 `IncidenteResponse` |
| `GET /api/incidentes/{id}` | `INCIDENTES_LEER` | `incidentsApi.obtener` | 200; 404 `NO_ENCONTRADO` |
| `PATCH /api/incidentes/{id}/estado` | `INCIDENTES_CAMBIAR_ESTADO` | `incidentsApi.cambiarEstado` (envía `estado` y `detalle` o `null`) | 200; 409 `TRANSICION_INVALIDA`; 400 `SOLICITUD_INVALIDA` (sin motivo al cerrar) o `ESTADO_INVALIDO` |
| `GET /api/incidentes/{id}/acciones?pagina&tamano` | `INCIDENTES_LEER` | `incidentsApi.acciones` (tamaño 100, máximo del backend) | 200 `PaginaResponse<AccionResponse>` |
| `POST /api/incidentes/{id}/acciones` | `INCIDENTES_SEGUIMIENTO` | `incidentsApi.registrarAccion` (solo envía `detalle`; el backend asigna `SEGUIMIENTO`) | 201; 400 `VALIDACION_FALLIDA` |
| `GET /api/admin/usuarios` | `USUARIOS_LEER` | `adminApi.usuarios` (lista completa, sin paginación en la API) | 200 |
| `POST /api/admin/usuarios` | `USUARIOS_CREAR` | `adminApi.crearUsuario` (envía `correo`, `nombre`, `password`, `rolIds`) | 400 `PASSWORD_NO_VALIDA`; 409 `CORREO_DUPLICADO` |
| `PATCH /api/admin/usuarios/{id}/estado` | `USUARIOS_EDITAR` | `adminApi.estadoUsuario` (envía `activo`) | 409 `ULTIMO_ADMIN`, `AUTODESACTIVACION` |
| `PUT /api/admin/usuarios/{id}/roles` | `ROLES_ASIGNAR` | `adminApi.asignarRoles` (envía `rolIds`, máximo 8) | 403 `ELEVACION_NO_PERMITIDA` |
| `GET /api/admin/roles` | `ROLES_LEER` | `adminApi.roles` | 200 |
| `POST /api/admin/roles` | `ROLES_GESTIONAR` | `adminApi.crearRol` (envía `codigo`, `nombre`, `permisos`) | 409 `ROL_DUPLICADO`; 409 `ROL_PROTEGIDO` si el código es ADMIN |
| `PUT /api/admin/roles/{id}` | `ROLES_GESTIONAR` | `adminApi.renombrarRol` (envía `nombre`) | Sin `ROL_PROTEGIDO` en el método `renombrar` (POR VERIFICAR si ADMIN queda protegido aquí) |
| `PUT /api/admin/roles/{id}/permisos` | `ROLES_GESTIONAR` | `adminApi.permisosDelRol` (envía `permisos`, reemplaza) | 409 `ROL_PROTEGIDO` para ADMIN; 403 `ELEVACION_NO_PERMITIDA` |
| `GET /api/admin/permisos` | `ROLES_LEER` | `adminApi.permisos` (catálogo) | 200 |
| `GET /api/admin/auditoria?pagina&tamano&accion&entidad&desde&hasta` | `AUDITORIA_LEER` | `adminApi.auditoria` (tamaño 20; máximo del backend 100) | 400 `FILTRO_INVALIDO` |

No usado: `GET /api/admin/roles/{id}`. Los códigos de estado son los de `UsuarioAdminService`, `RolAdminService` y `AuditoriaConsultaService`.

Fuera de la UI (sin pantalla, IMPLEMENTADO en backend): `PUT /api/incidentes/{id}/responsable` (requiere elegir usuario) y `PATCH /api/incidentes/{id}` (edición). Los endpoints de riesgos sí tienen pantalla desde 2026-11-09.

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
| `/riesgos` | `RequirePermission RIESGOS_LEER` | `RiesgosPage` | Sí, con permiso (2026-11-09) |
| `/usuarios` | `RequirePermission USUARIOS_LEER` | `UsersPage` | Sí, con permiso |
| `/roles` | `RequirePermission ROLES_LEER` | `RolesPage` | Sí, con permiso |
| `/auditoria` | `RequirePermission AUDITORIA_LEER` | `AuditPage` | Sí, con permiso |
| `/403` | — | `ForbiddenPage` | No |
| `*` | — | `NotFoundPage` | No |

Notas:
- `errorElement: <ErrorPage />` está en la raíz de login y en el grupo protegido, así un fallo de render muestra la pantalla de error.
- `RequirePermission` oculta la pantalla sin cambiar la URL. Es **solo experiencia de usuario**: cada endpoint lo impone Spring Security con `@PreAuthorize`.
- `RequireAuth` sin perfil redirige a `/login` con `state.desde` (ruta interna actual).
- **Permisos (2026-11-09):** el menú usa permisos exactos (Incidentes `INCIDENTES_LEER`, Riesgos `RIESGOS_LEER`, Usuarios `USUARIOS_LEER`, Roles `ROLES_LEER`, Auditoría `AUDITORIA_LEER`); Organización es visible a todos los autenticados y su edición exige `ORGANIZACION_CONFIGURAR`. Las acciones (crear incidente, cambiar estado, seguimiento, evidencias, riesgos, organización) se ocultan sin permiso. No existen en la interfaz los botones «Editar incidente» ni «Asignar responsable» (brecha; ver §21). Detalle en `docs/arquitectura/GUIA_COMPLETA_RBAC_PERMISOS.md` §7.

---

## 9. Estado de la aplicación

> **Nota (2026-11-10, C6):** se añaden dos módulos de interfaz: bandeja de señales (`/senales`, `/senales/:id`, permiso `SENALES_LEER`) y fuentes de integración (`/integraciones/fuentes`, permiso `FUENTES_LEER`). Están en `features/senales` y `features/fuentes`. Se prueban con API simulada (suite de 264 pruebas comunicada), sin navegador ni E2E. Guía propia: `docs/arquitectura/GUIA_FRONTEND_SENALES_FUENTES.md`. Las dos pantallas siguen las mismas reglas de este documento (HTTP solo en `api/`, sin secretos, sin storage de datos, textos en i18n).

| Tipo de estado | Dónde vive | Ejemplos |
|---|---|---|
| Sesión (perfil, sesión vencida) | `AuthProvider` (React state) | `perfil`, `sesionVencida` |
| Sesión | Cookie `__Host-incidesec_sid` HttpOnly (la gestiona el navegador; JavaScript no la lee) y cookie `XSRF-TOKEN` legible, reenviada como `X-XSRF-TOKEN` (desde 2026-11-09, sustituye al token Bearer en memoria) | `shared/api/http.ts`, `AuthProvider` |
| Permisos efectivos | `AuthProvider` (perfil con `permisos`, releído de `/api/auth/me`) | Se relee tras mutaciones de administración, tras un 403 (límite 5 s), al volver a la pestaña (más de 30 s) y cada 120 s; lo no autorizado se descarta de la caché por módulo (D82–D83) |
| Datos del servidor | Caché de TanStack Query | listas, detalle, acciones |
| Preferencias | `localStorage` (solo preferencias de interfaz) | `incidesec.lang`, `incidesec.theme`, `incidesec.sidebar` (D56; la regla de `CLAUDE.md` admite preferencias no sensibles de interfaz desde `b5e6436`, D65). No se guarda nada de la organización: su idioma y tema son predeterminados de sesión (D60) |
| Estado de formulario | React Hook Form | valores, errores, `isSubmitting` |
| Estado de interfaz local | `useState` del componente | `verClave`, `abierto` del menú, `desafio` de login |
| Filtro y página de incidentes | Parámetros de la URL (`useSearchParams`) | `?estado=NUEVO&pagina=1` |

Al cerrar sesión o al recibir 401, `AuthProvider` limpia el perfil y ejecuta `queryClient.clear()`: no queda ningún dato privado en la caché. No hay token que limpiar: la cookie la borra el servidor en el logout.

---

## 10. Cliente HTTP (`shared/api/http.ts`)

Función `peticion<T>(ruta, opciones)`:
1. Construye la URL con `BASE + ruta` (`BASE` = `VITE_API_URL`, vacío por defecto) y `window.location.origin`; añade `query` sin valores vacíos.
2. Añade `Accept: application/json`, `Content-Type` solo si hay cuerpo, y `credentials: 'include'` (la cookie de sesión viaja sola). En métodos no seguros (POST, PUT, PATCH, DELETE) añade `X-XSRF-TOKEN` leído de la cookie `XSRF-TOKEN` en cada petición (no se cachea: el servidor lo rota tras login y cambio de contraseña). No añade `Authorization`.
3. Llama a `fetch`. Si falla la red lanza `NetworkError`; si la petición es un `AbortError`, lo deja pasar.
4. Si la respuesta es correcta, lee el texto y parsea JSON solo si hay contenido (204 y 202 no tienen cuerpo).
5. Si hay error, lee `codigo`, `mensaje` y `correlacion` del cuerpo JSON (si no es JSON, deja `ERROR_INTERNO`), lee `Retry-After` y lanza `ApiError`.
6. Ante **401 en una petición autenticada** (no pública): llama al callback registrado por `AuthProvider` (`registrarAlVencerSesion`). Las peticiones públicas (login y MFA) no interpretan el 401 como sesión vencida.

El texto del servidor (`mensaje`) se conserva en `ApiError` pero **no se muestra**: la interfaz muestra solo el texto traducido por código (§15).

---

## 11. Sesión por cookie HttpOnly, CSRF y restauración (2026-11-09; sustituye al token en memoria de D42)

Hechos del backend (D99, D100): la sesión es un token opaco en la cookie `__Host-incidesec_sid` (HttpOnly, Secure, SameSite=Strict). El JWT y la cabecera `Authorization` del navegador **ya no existen**. El backend emite la cookie `XSRF-TOKEN` (legible) y exige `X-XSRF-TOKEN` en cada método no seguro (403 `CSRF_INVALIDO`). El origen debe estar permitido (403 `ORIGEN_NO_PERMITIDO`).

Qué hace el frontend:
- **Sin token en JavaScript.** Ni `localStorage`, ni `sessionStorage`, ni memoria. Las pruebas de `auth.test.tsx`, `sesion.test.tsx` y `seguridad.test.tsx` deberían comprobarlo (POR VERIFICAR qué aserta cada una; el texto anterior de `auth.test.tsx` se refería al token en memoria).
- **Login y MFA:** tras una respuesta correcta, el servidor ya fijó las cookies; `AuthProvider` carga `/api/auth/me` y solo entonces considera abierta la sesión. Con MFA pendiente, `LoginResponse` trae `mfaRequerido`, `desafioId` y `metodoMfa`; la pantalla pasa al paso de segundo factor (`features/auth/components/MfaStep.tsx`).
- **Restauración al recargar:** `AuthProvider` llama a `GET /api/auth/me` al cargar. Si hay cookie válida, la sesión se restaura; un 401 significa que no hay sesión, **sin aviso de sesión vencida**.
- **CSRF:** `http.ts` relee `XSRF-TOKEN` de `document.cookie` en cada petición no segura (no lo cachea: el servidor lo rota tras login, cambio de contraseña y operaciones MFA sensibles).
- **Logout:** `POST /api/auth/logout` (el servidor revoca la sesión y borra las cookies). Después, limpieza local **siempre**, aunque la llamada falle.
- **Expiración:** el backend fija un techo absoluto de 8 h (`ttl-minutos`=480) y 30 min de inactividad. La interfaz se entera en la siguiente petición con 401 y muestra «Su sesión venció o fue cerrada».

Límites:
- La restauración y el comportamiento de cookies en navegador real **no están validados manualmente** (solo jsdom con `fetch` simulado).
- Las pruebas de seguridad de cookies y CSRF están en el backend (`SesionCookieIT`, `ProteccionCsrfTest`); el frontend solo consume el contrato.
- Modo laboratorio: el navegador no usa Bearer. Postman sí, con `X-Incidesec-Token-Mode: body` (ver `GUIA_POSTMAN_WINDOWS.md` §4.9).

Decisiones: D99 (sesión en cookie), D100 (CSRF propio). D42 queda superada.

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

- Preferencias: `light` (claro) o `dark` (oscuro). Se guardan en `localStorage` con la clave `incidesec.theme` (solo la preferencia). La opción «Sistema» se retiró de la interfaz (decisión D50). Un valor guardado `system` o `sistema` (valor histórico, admitido por `configuracion_organizacion.modo_interfaz` con `CLARO`, `OSCURO` o `SISTEMA`) se resuelve **una vez** al cargar con `prefers-color-scheme`; sin valor o con valor desconocido, claro (`normalizarTema`).
- Selector: `ThemeSwitcher` (menú Claro / Oscuro, `MenuSelector`; D51).
- Antes del primer render, el script de `index.html` aplica la clase `dark` en `<html>` (sin destello). Ese script solo reconoce `dark` y `system` (no `oscuro` ni `sistema`); hoy no se escriben esos valores (pendiente B11 de §21.1).
- `ThemeProvider` no escucha `prefers-color-scheme` después de cargar: el tema no cambia solo mientras el usuario trabaja. Mantiene sincronizada la clase `dark`.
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
| Usuario (alta) | `usuarioSchema` | `correo` obligatorio, ≤ 320, formato de correo; `nombre` obligatorio, ≤ 160; `password` de 12 a 128 caracteres. **B12:** el servidor limita a 72 bytes (`PASSWORD_NO_VALIDA`) y el cliente no lo comprueba antes de enviar |
| Rol (alta) | `rolSchema` | `codigo` con formato `^[A-Za-z][A-Za-z0-9_]{1,59}$`; `nombre` obligatorio, ≤ 100 |
| Filtro de auditoría | Regla en `AuditPage` (no Zod) | Rango de fechas invertido: avisa y no envía las fechas; acción con formato inválido: avisa y no consulta; filtros inválidos de la URL se ignoran |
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

Códigos con clave i18n: `CREDENCIALES_INVALIDAS`, `NO_AUTENTICADO`, `ACCESO_DENEGADO`, `NO_ENCONTRADO`, `VALIDACION_FALLIDA`, `SOLICITUD_INVALIDA`, `CONFLICTO`, `TRANSICION_INVALIDA`, `INCIDENTE_CERRADO`, `FILTRO_INVALIDO`, `ESTADO_INVALIDO`, `TIPO_RESERVADO`, `MFA_INVALIDO`, `MFA_ENVIO_FALLIDO`, `ERROR_INTERNO`, y de administración `CORREO_DUPLICADO`, `PASSWORD_NO_VALIDA`, `AUTODESACTIVACION`, `ULTIMO_ADMIN`, `ELEVACION_NO_PERMITIDA`, `ROL_DUPLICADO`, `ROL_PROTEGIDO`.

Sin clave (caen al mensaje genérico): `RESPONSABLE_SIN_ACCESO`. `MODELO_NO_CONFIGURADO` tiene clave propia desde 2026-11-09 (estado vacío en la pantalla de riesgos); `MODELO_AMBIGUO`, `MODELO_INCOHERENTE` y `MODELO_INCOMPLETO` tienen texto en `i18n` (clave `risk`); no se han visto en navegador. Códigos de administración del backend que no tengan clave: POR VERIFICAR contra la lista de `UsuarioAdminService` y `RolAdminService`.

Otros manejos: `ErrorPage` para fallos de render; en listados, error con botón "Reintentar" (con `retry` de TanStack Query: una vez, solo red o 5xx).

---

## 16. Seguridad del frontend

- **Sesión:** cookie HttpOnly y token CSRF (§11). No se guarda token ni contraseña en el navegador; el formulario se vacía al cerrar sesión.
- **Destino tras el login:** solo rutas internas (`/...`). Se rechazan `//`, `\`, URLs externas y `/login` (prueba parametrizada con 5 casos).
- **Identificador en la URL:** `incidentsApi` codifica el id con `encodeURIComponent`; un valor como `../../admin` no cambia la ruta de la petición (prueba "codifica el id").
- **Aislamiento:** la organización sale siempre de la sesión del backend (`GET /api/auth/me`); el frontend no envía `organizacionId` (solo aparece en el tipo `Perfil` y en el auxiliar de pruebas). Un recurso de otra organización llega como 404 y se muestra como "No se pudo cargar".
- **Permisos en pantalla:** `tienePermiso` solo oculta. La autorización real es del backend.
- **Sin HTML inyectado:** React escapa el contenido; `escapeValue: false` en i18next es seguro porque React ya escapa.
- **Sin `dangerouslySetInnerHTML` ni `innerHTML`:** búsqueda por texto en `src/` sin coincidencias (no es análisis estático formal).
- **Sin CSP:** el script inline del tema impediría una política `script-src 'self'` sin hash. Pendiente (ver §21).
- **Administración:** no se envía `organizacionId` (prueba «la organizacion no viaja»). La interfaz solo espeja las reglas (propia fila, roles no otorgables, ADMIN protegido); el servidor decide y la interfaz traduce su rechazo por código.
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
7. **`peticion`** (`shared/api/http.ts`) envía `POST /api/auth/login` con `credentials: 'include'` y sin cabecera `Authorization`. El proxy de Vite lo reenvía a `localhost:8080`.
8. **Spring Boot:** `AuthController.login` valida `LoginRequest` (`Dtos.java`: dominio o `organizacionId`, correo, contraseña) y llama a `AuthService.login(req, ip)`. `SecurityConfig` ya permite `POST /api/auth/login` sin token.
9. **AuthService** reserva cupos en `LimitadorLogin` (IP+organización, cuenta+IP, cuenta global); si se excede, responde 429 `DEMASIADOS_INTENTOS` con `Retry-After`.
10. **PostgreSQL (lectura):** `OrganizacionRepository.buscarPorDominio` y `UsuarioRepository.buscarPorCorreo` buscan la organización y el usuario. Se compara la contraseña con BCrypt (siempre, aunque el usuario no exista).
11. Si hay error, **AuditoriaService** escribe `LOGIN_FALLIDO` en `eventos_auditoria` (con límite por ventana) y responde 401 `CREDENCIALES_INVALIDAS`.
12. Si es correcto y **MFA** está apagado, **EmisorSesion.emitir** crea el id de sesión, genera el **token opaco** (`TokenService.generar`, 32 bytes) y guarda en `sesiones` el **hash SHA-256** del token con su expiración inicial (`SesionService.expiracionInicial`). La respuesta fija las cookies `__Host-incidesec_sid` y `XSRF-TOKEN`. Escribe `LOGIN_EXITOSO` en `eventos_auditoria`.
13. La respuesta es `LoginResponse` con `accessToken` en `null` (solo viene en modo laboratorio), `mfaRequerido: false` y las cookies.
14. **AuthProvider.iniciarSesion** recibe la respuesta: si `mfaRequerido` es true devuelve el `desafioId` (paso MFA); si no, llama a `abrirSesion`.
15. **abrirSesion** pide el perfil con `authApi.perfil()`; la sesión ya está en las cookies.
16. **GET /api/auth/me:** `SesionAutenticador` valida la cookie (token opaco, hash SHA-256) y **revalida la sesión en BD** (hash, revocación, expiración, usuario y organización activos) y carga los permisos como `PERM_*`. `AuthController.me` devuelve `PerfilResponse` (`AuthService.perfil`, `UsuarioRepository.rolesDe`).
17. **AuthProvider** guarda el `perfil` en el estado. Si la petición de perfil falla, no abre la sesión y relanza el error.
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
AP -> HTTP: login(datos)  [publica: sin Authorization]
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
  ES --> HTTP: 200 LoginResponse (sin accessToken; Set-Cookie de sesión y XSRF-TOKEN)
end
HTTP --> AP: LoginResponse
AP -> AP: (sin token en JavaScript: la cookie la gestiona el navegador)
AP -> HTTP: perfil()  [GET /api/auth/me con cookie]
HTTP -> AC: GET /api/auth/me
note right: SesionAutenticador revalida la sesión en BD y carga PERM_*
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
participant "LanguageSwitcher (MenuSelector)" as LS
participant "cambiarIdioma (i18n/index.ts)" as CI
participant "ThemeSwitcher (MenuSelector)" as TS
participant "ThemeProvider" as TP
database "localStorage" as LSD
Usuario -> LS: abre el menú y elige English (Escape cierra y devuelve el foco)
LS -> CI: cambiarIdioma('en')
CI -> CI: i18n.changeLanguage('en')  [los componentes se vuelven a dibujar]
CI -> CI: document.documentElement.lang = 'en'
CI -> LSD: incidesec.lang = 'en'
Usuario -> TS: abre el menú y elige Oscuro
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

### 17.5 Administración de usuarios y roles (reglas espejo)

Hechos del código (`features/admin`), con el servidor como autoridad:
- **Carga:** `UsersPage` pide usuarios siempre; pide roles solo si el actor tiene `ROLES_LEER`. Si `/roles` falla, no se ofrece asignar roles en las filas.
- **Propia fila:** no se ofrece desactivar ni cambiar roles (`admin.test.tsx`).
- **Desactivar:** pide confirmación; cancelar no llama a la API. El rechazo `ULTIMO_ADMIN` se muestra traducido. La desactivación revoca sesiones en el servidor (guía de seguridad §K).
- **Roles en la fila o en el alta:** una casilla queda deshabilitada si el actor no posee el permiso del rol (`otorgable`) o si ya hay 8 roles (`MAX_ROLES`, espejo de `@Size(max = 8)`). El rol ADMIN no tiene botón de edición si el actor no es administrador.
- **Alta de usuario:** envía `correo`, `nombre`, `password` y `rolIds`. **Residual (POR VERIFICAR):** si `/roles` falla, el selector queda oculto y se envía `rolIds: []`.
- **Roles:** crear (código validado; `ROL_DUPLICADO`), reemplazar permisos con `PermisosPicker` (solo permisos que el actor posee; `ROL_PROTEGIDO` para ADMIN en el servidor). Renombrar: sin código `ROL_PROTEGIDO` en el servidor (POR VERIFICAR).
- **Nombres de permisos:** la lista de roles y el selector muestran etiqueta y descripción traducidas (`admin.perm`); el código técnico queda visible como texto secundario o en `title`. Un permiso nuevo del backend sin traducción se muestra con su código.
- **Auditoría:** eventos paginados de 20; filtros de acción, entidad y fechas; rango invertido y formato inválido no se envían.

```plantuml
@startuml
actor Admin
participant "UsersPage" as UP
participant "useAdmin" as UA
participant "adminApi" as AA
participant "AdminController" as AC
database "PostgreSQL" as DB
Admin -> UP: abre /usuarios
UP -> UA: useUsuarios(); useRoles() solo con ROLES_LEER
UA -> AA: usuarios() / roles()
AA -> AC: GET /api/admin/usuarios, GET /api/admin/roles
AC -> DB: lectura filtrada por la organización de la sesión
UP --> Admin: filas; en la propia fila no hay acciones
Admin -> UP: desactivar un usuario ajeno
UP --> Admin: confirmación (cancelar no llama a la API)
Admin -> UP: confirmar
UA -> AA: estadoUsuario(id, false)
AA -> AC: PATCH /api/admin/usuarios/{id}/estado
alt ULTIMO_ADMIN o AUTODESACTIVACION
  AC --> UP: 409, mensaje traducido por código
else correcto
  AC -> DB: UPDATE usuario, revoca sesiones, auditoría
  AC --> UA: 200
  UA -> UA: refresca la lista desde el servidor
end
@enduml
```

### 17.6 Personalización por organización: estado real (implementado y probado; no validado)

**Estado (2026-11-09):** IMPLEMENTADO en backend (`bb6a221`) y frontend (`4422a9a`); **PROBADO** de forma automatizada (`OrganizacionIT` 14 en integración; `organizacion.test.tsx` 28 con `fetch` simulado). **NO VALIDADO**: sin HTTP real del módulo, sin Postman ejecutada, sin navegador, y el permiso `ORGANIZACION_CONFIGURAR` no está concedido a ningún rol real hasta ejecutar el SQL O01 (preparado, no ejecutado). Guía completa del módulo con diagramas: `docs/arquitectura/GUIA_COMPLETA_MODULO_ORGANIZACION.md`.

Lo implementado en el cliente (`features/organizacion/`):
- Pantalla `/organizacion` (`OrganizacionPage`): nombre visible, logotipo (subir, reemplazar, retirar con confirmación y foco), selector de color con HEX y contraste, preferencias (idioma, tema, zona horaria) y vista previa aislada. Sin permiso, solo lectura. Estados de carga, guardado y error; ES y EN.
- Identidad en la zona autenticada (`useIdentidad`): solo se escriben `--brand`, `--brand-fg` y `--accent`, y solo si el color cumple contraste AA (4.5:1) frente a los fondos del tema actual y admite texto encima (D61). Riesgo, error, advertencia y éxito no se tematizan. No hay CSS arbitrario.
- Idioma y tema de la organización: valor predeterminado una vez por sesión, solo si la persona no tiene preferencia guardada; no se persisten y se revierten al cerrar sesión (D60). Guardar en la pantalla no los aplica hasta la próxima carga.
- Logotipo: se pide con la cookie de sesión y se muestra como `blob:` local; la URL se revoca al salir de la caché (`app/queryClient.ts`).
- Lo que sigue pendiente: validación con backend real, navegador y criterio académico.

Hechos verificados (2026-11-09):
- Endpoints reales (`OrganizacionController`, prefijo `/api/organizacion`): `GET /configuracion` (cualquier autenticado), `PUT /configuracion` (`ORGANIZACION_CONFIGURAR`), `GET /logo` (cualquier autenticado), `POST /logo` (multipart, `ORGANIZACION_CONFIGURAR`), `DELETE /logo` (`ORGANIZACION_CONFIGURAR`). Ninguno recibe `organizacionId`.
- `GET /logo` responde con `Content-Type` de lista blanca, `Content-Security-Policy: default-src 'none'; sandbox` y `ETag` con el SHA-256. El `Content-Type` real del archivo nunca lo decide el cliente.
- El frontend usa `organizacionApi` (`features/organizacion/api/organizacionApi.ts`) y `shared/api/http.ts` (ahora con `FormData`, `DELETE` y respuesta `blob`).
- `modo_interfaz = SISTEMA` (valor histórico) se resuelve una vez en el cliente (`normalizarTema`, D50).

Límites para la interfaz: el logotipo no se re-codifica (D59), la pantalla depende del permiso para editar (D58) y el color de marca puede parecerse a un color semántico (B13).

```plantuml
@startuml
title Configuración de organización: flujo real (implementado, probado; no validado)
actor Admin
participant "Frontend (useIdentidad, OrganizacionPage)" as FE
participant "OrganizacionController" as OC
participant "ConfiguracionOrganizacionService" as OS
database "configuracion_organizacion" as CO
database "Almacenamiento privado (LogoAlmacen)" as AP
FE -> OC: GET /api/organizacion/configuracion
OC -> OS: leer (organización de la sesión)
OS -> CO: SELECT sin logo_ruta_privada
OS --> FE: nombreVisible, colores, modoInterfaz, idioma, tieneLogo
FE -> FE: verificar contraste; si falla, tokens IncideSec
FE -> OC: GET /api/organizacion/logo
OC -> AP: leer bytes; verificar SHA-256
OC --> FE: bytes con Content-Type fijo y nosniff
Admin -> FE: cambia colores o nombre visible
FE -> OC: PUT /api/organizacion/configuracion [ORGANIZACION_CONFIGURAR]
OC -> OS: validar #RRGGBB y permisos
OS -> CO: UPDATE solo columnas propias (conserva preferencias)
OS -> CO: registrar en auditoría
OS --> FE: 200
@enduml
```

---

### 17.7 Gestión de seguridad y cambio de contraseña (Hito A, 2026-11-09)

Estado: **IMPLEMENTADO y PROBADO con `fetch` simulado; NO VALIDADO** (sin navegador ni backend real). Commit `8fb0315`; la corrección de `formulario.ts` (no pisar `historialCantidad`) y su prueba están sin commit.

**Pantallas.**
- `/seguridad` (`SeguridadPage`, `features/seguridad/pages/`): exige `SEGURIDAD_LEER` (`RequirePermission` en `app/routes.tsx`; enlace en Administración solo con ese permiso). Dos pestañas: **política de contraseñas** (`PoliticaPasswordTab`: longitud, reglas de caracteres, rotación con unidad días, meses o años, bloqueo de reutilización) y **MFA** (`MfaTab`). Sin `SEGURIDAD_CONFIGURAR` la página es de solo lectura.
- `/cuenta/seguridad` (`CuentaSeguridadPage`, `features/cuenta/`): cambio voluntario con `CambiarPasswordForm` (`POST /api/auth/password`). Accesible a cualquier sesión autenticada.
- Pantalla de cambio obligatorio (`CambioObligatorioPage`): `app/guards.tsx` la muestra en lugar del resto de la aplicación cuando `cambioPasswordRequerido` es `true`. El servidor responde 403 a los endpoints distintos de `/api/auth/me`, `/api/auth/logout` y `/api/auth/password` mientras dura la condición.

**Reautenticación.** Guardar la política abre `ConfirmarGuardado` (`features/seguridad/components/`): resumen de cambios, impacto y campo para la contraseña actual, que viaja como `passwordActual` en el `PUT`. Un 403 `REAUTENTICACION_REQUERIDA` muestra «La contraseña actual es incorrecta. No se guardó ningún cambio.»

**MFA no disponible.** `MfaTab` deshabilita los métodos y la obligatoriedad mientras `metodosDisponibles` sea `false` y muestra «Aún no disponible en este servidor». Ningún método se presenta como operativo si el servidor no lo declara. `formulario.ts` (`cuerpoDe`) nunca envía un método desactivado.

**Estado del formulario.** `lib/formulario.ts` (`formDe`, `cuerpoDe`) conserva `historialCantidad` del servidor al enviar. Antes fijaba 3 (corregido, sin commit; `lib/formulario.test.ts`). Los campos numéricos se escriben como texto y se validan al enviar.

**Errores.** Se traducen por código (`shared/lib/errores.ts`, D49): `PASSWORD_ACTUAL_INCORRECTA`, `PASSWORD_REUTILIZADA`, `PASSWORD_DEBIL` (con la lista de `motivos` traducida; los desconocidos se ignoran), `REAUTENTICACION_REQUERIDA`, `METODO_MFA_NO_DISPONIBLE` y `MFA_NO_DISPONIBLE` (claves en `es.ts` y `en.ts`). `DEMASIADOS_INTENTOS` no tiene clave propia en los locales (POR VERIFICAR cómo se muestra). El texto del servidor no se muestra.

**Seguridad del cliente.** La contraseña se envía solo en el cuerpo de la petición (prueba `seguridad.test.tsx`). Nada se guarda en `localStorage`, `sessionStorage` ni en la URL. No hay token en el navegador: la sesión va en cookie HttpOnly (D99). Cambiar de idioma no recarga la página.

**Pruebas (2026-11-09, `fetch` simulado).** `features/seguridad/seguridad.test.tsx` (acceso por permiso, menú, pantalla de política, reautenticación, errores traducidos, MFA no disponible, cambio voluntario y obligatorio) y `features/seguridad/lib/formulario.test.ts` (conservación de `historialCantidad`). Incluidas en las 191 pruebas de 12 archivos.

**No se probó:** navegador, recorrido manual con los administradores de laboratorio (requiere O03 para ver la política), relectura de permisos tras un cambio de contraseña en otra pestaña, y la pantalla de cambio obligatorio con una cuenta real. Límite de la interfaz: ocultar no es control de acceso; el servidor decide.

---

### 17.8 Segundo factor, restablecimiento de MFA, exigir cambio y límites de política (2026-11-09; probado con `fetch` simulado, no validado en navegador)

- **Segundo factor del propio usuario** (`features/mfa/`): `api/mfaApi.ts` (factores, inscripción TOTP y correo, confirmación, códigos de recuperación, revocación); `components/AsistenteInscripcion.tsx`, `MetodosInscripcion.tsx`, `ConfirmarMfaDialog.tsx`, `CodigosRecuperacion.tsx` y `SeccionMfa.tsx`; `pages/InscripcionMfaObligatoriaPage.tsx` (inscripción cuando la política exige MFA y la sesión está restringida con `MFA_INSCRIPCION_PENDIENTE`). La sección aparece en la página de seguridad de la cuenta (`/cuenta/seguridad`; POR VERIFICAR la ruta exacta en `app/routes.tsx`).
- **Códigos de recuperación:** se muestran una sola vez, al confirmar o regenerar. La interfaz no los guarda ni los registra.
- **Restablecer el MFA de otra cuenta y exigir cambio de contraseña** (`features/admin/api/adminApi.ts`, pantalla de usuarios): dos acciones con confirmación. Se ocultan sin `USUARIOS_EDITAR` y `SEGURIDAD_CONFIGURAR`. El servidor decide (403 `ELEVACION_NO_PERMITIDA`, 409 `AUTO_OPERACION`, 403 `REAUTENTICACION_REQUERIDA`) y la interfaz traduce el código.
- **Límites de política** (`features/seguridad/`, pestaña de contraseñas `PoliticaPasswordTab.tsx`; reglas de formulario en `lib/formulario.ts`): longitud mínima 15; rotación en días, meses o años dentro de los límites del backend; si la rotación es menor de 30 días, la interfaz pide confirmación reforzada (`confirmarRotacionCorta`); cambiar la política exige la contraseña actual (POR VERIFICAR el detalle de la confirmación en `lib/formulario.ts`). Las reglas espejo son solo de experiencia de usuario: el servidor valida.
- **Cambio obligatorio** (`features/cuenta/`, `CambioObligatorioPage`): con `cambioPasswordRequerido` en `/api/auth/me`, la interfaz redirige a la pantalla de cambio hasta completarlo.
- **Lo que la interfaz no hace:** no hay «olvidé mi contraseña» (no implementado en el backend) ni recuperación de MFA sin dispositivo ni códigos.

## 18. Pruebas

### 18.1 Tabla

| Archivo | Tipo | Qué verifica | Nº de pruebas | Resultado y fecha | Informe |
|---|---|---|---|---|---|
| `src/features/auth/auth.test.tsx` | Componente + integración de rutas (fetch simulado) | Login con contrato real, errores 400/401/403/404/429/500 y red, MFA, reenvío 202, teclado, destino seguro (5 casos), menú por permisos, móvil con Escape, 403/404, módulos en desarrollo, logout (también con fallo), 401 | 27 | Pasan en `pnpm test` (2026-11-08) | `docs/pruebas/2026-11-08/INFORME_FRONTEND_HITO1.md` |
| `src/features/incidents/incidents.test.tsx` | Componente + integración (fetch simulado) | Listado real, estado vacío, filtro y reintento, permiso de creación, registro y validación, historial, cambio de estado con 409, motivo al cerrar, acciones, codificación de id, historial truncado, 404, fechas por idioma, selectores con ancho fijo y orden al cambiar de idioma, «Volver» | 16 | Ídem | Ídem |
| `src/shared/prefs.test.tsx` | Componente | Idioma sin recarga conservando formularios, claves visibles, persistencia mínima, almacenamiento bloqueado, menú de idioma accesible (Escape y foco), elección por teclado, tema claro/oscuro, sin opción Sistema, valor histórico `system`, restauración | 11 | Ídem | Ídem |
| `src/shared/ui/BackButton.test.tsx` | Componente | Ruta de respaldo sin historial, retroceso con historial, nombre accesible y foco por teclado | 3 | Ídem | Ídem |
| `src/features/admin/admin.test.tsx` | Componente + integración (fetch simulado) | Acceso 403 por ruta sin permiso (3 casos), menú por permisos, listado y filtros de usuarios, alta sin `organizacionId`, errores traducidos (`ULTIMO_ADMIN`, `ROL_DUPLICADO`, `FILTRO_INVALIDO`), activar, asignar roles, propia fila, confirmación al desactivar, roles no otorgables, permisos de rol, auditoría con filtros y rango; barra lateral (contraer, persistir y expandir); diálogo móvil con Escape; completitud de etiquetas ES y EN; validación del código de rol con placeholder ADMIN | 25 (contando `it.each`; recuento estático del 2026-11-09) | Ídem | Ídem |
| `src/shared/lib/errores.test.ts` | Unitaria | Mensaje traducido por código (no el del servidor), 429, 5xx, 4xx desconocido, red, transiciones espejo | 5 | Ídem | Ídem |
| `src/features/organizacion/organizacion.test.tsx` | Componente + integración (fetch simulado) | Pantalla de configuración: lectura, solo lectura sin permiso, guardado y errores traducidos (400, 403, 404), 401 que cierra sesión, reintento, cambio de idioma sin perder datos, logotipo (subida, errores 413, 422, 503 y 403), contraste y paridad de `tokens.css?raw` | 28 | Comunicado por el agente principal (2026-11-09) | `docs/pruebas/2026-11-09/INFORME_ORGANIZACION_Y_PULIDO_FRONTEND.md` (cita 20 en su ejecución anterior) |
| `src/features/auth/rbac.test.tsx` | Componente + integración (fetch simulado) | Segregación de menú y rutas, acciones ocultas, relectura de permisos, descarte de caché, perfil inválido, 401 con token anterior | 17 | Comunicado por el agente principal (2026-11-09) | — |
| `src/features/riesgos/riesgos.test.tsx` | Componente + integración (fetch simulado) | Pantalla de riesgos: matriz, incidentes por nivel, evaluación vigente (404 «sin evaluación»), historial, formulario con `RIESGOS_EVALUAR`, `MODELO_NO_CONFIGURADO` | 14 | Ídem | — |
| **Total (2026-11-09, bloque MFA y sesiones; verificado por Claude)** | | | **249** (14 archivos) | **166**, todas pasan (comunicado por el agente principal; informe de `pruebas-incidesec` POR VERIFICAR). Cifra anterior: 135 en 8 archivos (`INFORME_EVIDENCIAS_Y_SANEADO_LOGOS.md` §3.3). Antes: 118 en 7 archivos (110 del informe de pruebas más 8 de correcciones). Las filas «Ídem» de la columna Informe citan el informe del hito anterior (53 pruebas) | |

### 18.2 Comandos (desde `frontend/`, PowerShell)

```powershell
pnpm install
pnpm test          # vitest run: 249 pruebas en 14 archivos (bloque MFA y sesiones, 2026-11-09; verificado por Claude), jsdom, fetch simulado
pnpm exec tsc -b   # compilación de tipos (incluye el control de paridad es/en)
pnpm exec eslint . # lint
pnpm build         # tsc -b && vite build
```

Resultados comunicados (2026-11-08): `tsc -b` sin errores; `eslint .` sin problemas; `pnpm build` correcto con bundle JS de **578.6 kB** (**179.9 kB** gzip) y aviso de fragmento mayor de 500 kB (sin *code splitting*). Hito de administración y controles: `tsc -b`, `eslint` y `build` sin errores según el agente principal; **el tamaño del bundle no se volvió a medir en este hito (POR VERIFICAR)**. Hito de 2026-11-09 (comunicado por el agente principal, no reejecutado por el documentador): `tsc -b`, `pnpm lint` y `pnpm build` sin errores; bundle JS de **615.20 kB** (**188.65 kB** gzip) con el mismo aviso de 500 kB.

### 18.3 Qué NO se probó

- Ninguna prueba contra el backend real. La única comprobación con el backend fue `curl` a través del proxy de Vite (ver §20.3): login con dominio inexistente (401), cuerpo inválido (400) y sin token (401).
- **Login exitoso real no comprobado:** no se dispone de las contraseñas de los administradores de laboratorio y no se crearon usuarios.
- Sin E2E (Playwright no instalado), sin capturas de pantalla, sin pruebas de contraste automatizadas, sin axe, sin pruebas de usabilidad con usuarios, sin pruebas de viewport ni de navegadores.
- MFA solo con `fetch` simulado; el backend tiene el MFA apagado.
- Sin cobertura medida (no se ejecutó con cobertura).
- Evidencias: sin prueba contra `/api/incidentes/{id}/evidencias` real ni en navegador. La verificación local del SHA-256 usa `crypto.subtle`, que solo existe en contextos seguros (HTTPS o `localhost`); si no está disponible, `huella` devuelve `null` y el panel avisa de que no se pudo verificar (código en `EvidenciasPanel.tsx`, función `huella`). Comprobar en el despliegue real.
- Administración: sin prueba contra `/api/admin` real; la paginación de usuarios no existe en la API; el cajón móvil es un `<dialog>` modal (commit `b5e6436`) y se prueba en jsdom: foco inicial, Tab contenido, Escape y retorno del foco; no hay verificación en navegador; el alta con `/roles` fallido no tiene prueba (residual de §17.5).
- Encabezado: la estabilidad de los selectores se comprueba por clases de ancho fijo y orden en jsdom, no por píxeles.

---

## 19. Postman

**No aplica a la interfaz.** El frontend no añadió endpoints. La colección `backend/postman/IncideSec.postman_collection.json` sí incluye desde 2026-11-09 la carpeta `Organizacion` (11 peticiones del backend de organización; ver `GUIA_COMPLETA_MODULO_ORGANIZACION.md` §12), y las carpetas de MFA `8f` y `8g` y «Sesión por cookie» (ver `GUIA_POSTMAN_WINDOWS.md` §4.8 y §4.9). Ejecutada: no. Los endpoints `/api/admin/*` que consume la interfaz ya existían; su cobertura en la colección no se ha revisado en este hito (POR VERIFICAR). Las pruebas manuales de la interfaz no están en Postman.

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

Numeración del auditor de la ronda de login e incidentes (solo lectura, 2026-11-08). Corregidos en esa ronda: A1, M1–M7, B3–B6, B12, B15. La ronda de administración usa otra numeración: ver §21.1.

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
| B15 | Hito A: la gestión de seguridad y el cambio de contraseña solo se han probado con `fetch` simulado; `DEMASIADOS_INTENTOS` sin clave i18n (POR VERIFICAR); la página `/seguridad` no es visible para el ADMIN de laboratorio sin O03 | Validación y textos | Recorrido en navegador tras O03; añadir clave i18n si procede (§17.7) |
| B14 | Un 401 a mitad de formulario pierde los datos escritos. Códigos de administración y riesgos sin clave i18n | Experiencia | Guardar borrador o pantalla de reingreso |
| Obs. 1 | Lectura: un 401 en `GET /api/auth/me` justo tras el login muestra también "sesión vencida" | Mensaje confuso | Probar y corregir (POR VERIFICAR) |
| Obs. 2 | `tsconfig.app.json` no declara `strict`. En TS 6.0 el valor por defecto de `strict` sería `true` | Rigor de tipos | Confirmar en la documentación de TS 6.0 (POR VERIFICAR) |
| Obs. 3 | `@hookform/resolvers` declarado como `^7.0.3` junto a `zod` 4 | Compatibilidad | Confirmar la combinación soportada (POR VERIFICAR); la build y las pruebas pasan |
| Obs. 4 | `estadoSchema` existe pero no se usa en ninguna pantalla | Limpieza | Eliminar o usar (ver B13) |
| Obs. 5 | `AppLayout.tsx` tiene una línea con sangría incorrecta (`const [abierto...`) y `LoginPage.tsx` un `&&` sin espacio | Estilo | Corrección cosmética (no bloqueante) |
| Obs. 6 | `MfaStep` no muestra la referencia de correlación en los errores | Soporte | Añadir `referencia` |
| P1 | Restauración de sesión al recargar (antes D42, superada) | Usabilidad | Resuelta con cookie HttpOnly y `GET /api/auth/me` (D99); falta validarla en navegador |
| P2 | Sin code splitting: bundle 615.20 kB (cifra comunicada el 2026-11-09; no reejecutada) | Rendimiento | `React.lazy` por módulo |
| P3 | Sin paridad es/en en ejecución, sin E2E, sin axe, sin contraste automático | Calidad | Pruebas nuevas |
| P4 | Sin pantallas: correo, Wazuh, reportes, IA; sin pantalla para editar incidente ni asignar responsable (endpoints existen) | Alcance | Ver `docs/estado/PLAN_TRABAJO_PENDIENTE.md` |
| P5 | Relectura de permisos periódica, no instantánea: la interfaz puede mostrar un permiso ya revocado hasta la siguiente relectura (el servidor lo rechaza). Sin E2E ni navegador de esta función | Experiencia y verificación | Pruebas en navegador (`docs/pruebas/GUIA_PRUEBA_MANUAL_NAVEGADOR.md` R1–R10) |

---

### 21.1 Auditoría de la ronda de administración (2026-11-08)

Numeración propia de esta ronda; **no equivale** a B1–B14 de la tabla anterior.

Corregidos con prueba: el hallazgo de alta (roles enviados vacíos si `/roles` falla; corrección parcial, ver residual), M1–M4, M7, M8, B5, B7, B8, B10.

| Id | Pendiente | Impacto | Acción |
|---|---|---|---|
| M5 | Cajón móvil: **resuelto en `b5e6436`** (`<dialog>` modal, con trampa de Tab, Escape y retorno de foco; verificado en jsdom). Pendiente: verificación en navegador | Accesibilidad | Prueba de teclado en navegador real |
| M6 | Overlay `bg-black/50` y `LifecyclePanel` con colores fuera de tokens | Diseño por tokens | Pasar a tokens |
| M9 | Detalle de auditoría mostrado sin redacción en el cliente | Información sensible | Backend: único escritor con lista blanca (verificado en código, `AuditoriaService.json`). **POR VERIFICAR** en filas reales de `Incidesec_test` |
| B1 | Textos fuera de i18n (placeholders de auditoría, separadores) | Paridad es/en | Mover a `locales` |
| B2 | `aria-label` del botón de cerrar sesión distinto del texto visible | Etiqueta accesible | Alinear |
| B3 | Las flechas no funcionan desde el botón del menú; solo con el foco dentro del menú | Teclado | Abrir y navegar con flechas desde el botón |
| B4 | Foco no devuelto tras cerrar formularios | Teclado | Devolver el foco al disparador |
| B6 | Sin indicador de carga en la consulta de auditoría | Experiencia | Añadir estado de carga |
| B9 | Pendiente sin descripción en el resumen del hito | — | POR VERIFICAR con el auditor |
| B11 | El script de `index.html` solo reconoce `dark` y `system`; no lee `oscuro` ni `sistema`. Sin efecto hoy | Coherencia | Alinear con `normalizarTema` |
| B12 | Contraseña: el cliente admite de 12 a 128 caracteres; el servidor limita a 72 bytes (`PASSWORD_NO_VALIDA`) | Validación en dos capas | Validar bytes en cliente o mostrar el límite |
| B13 | `BackButton` tras recargar: `location.key` puede no ser `default` | Navegación | POR VERIFICAR y corregir si procede |

Pruebas faltantes: cajón móvil, teclado adicional del menú, paridad de `index.html`.

Limitaciones de la API (no son defectos de la interfaz): usuarios sin paginación ni filtros; sin edición de nombre ni de correo; sin cambio de contraseña; auditoría sin campo de resultado y sin filtros de actor o entidad en pantalla.

Residual: `NuevoUsuario` envía `rolIds: []` si `/roles` falla, porque el selector queda oculto (POR VERIFICAR).

---

## 22. Defensa académica

1. **¿Por qué React y no una plantilla PHP?** Componentes reutilizables, tipado con TypeScript y un ecosistema maduro. La API REST ya separa backend y frontend.
2. **¿Qué es un componente y qué es un hook?** Una función que devuelve interfaz; un hook es una función `use...` que reutiliza lógica de estado o de servicios (por ejemplo `useAuth`).
3. **¿Dónde guarda la sesión?** En una cookie HttpOnly que JavaScript no puede leer, y el navegador la reenvía sola. Al recargar, `GET /api/auth/me` la restaura. No hay token en `localStorage`, `sessionStorage` ni en la URL.
4. **¿Por qué cookies HttpOnly y no JWT?** Una sesión opaca en cookie se puede revocar al instante y no obliga a gestionar una clave de firma (D99). El coste es CSRF: el frontend envía `X-XSRF-TOKEN` en los métodos no seguros (D100).
5. **¿El frontend decide quién puede ver qué?** No. Oculta menús según permisos para la experiencia; Spring Security y `@PreAuthorize` deciden en cada endpoint.
6. **¿Qué pasa si alguien manipula la URL de un incidente de otra organización?** El backend responde 404; la pantalla muestra "No se pudo cargar el incidente".
7. **¿Por qué se valida dos veces (Zod y backend)?** Zod evita viajes inútiles y da mensajes inmediatos; el backend es la validación real.
8. **¿Qué se muestra cuando falla la red o el servidor?** Un mensaje traducido por código con una referencia de correlación; nunca el texto técnico del servidor.
9. **¿Cómo se cambia de idioma sin perder datos?** `i18n.changeLanguage` vuelve a dibujar los textos; el estado de los formularios no se toca. La prueba lo verifica.
10. **¿Cómo se garantiza que inglés tiene todas las claves?** El tipo `Recursos` se deriva de `es.ts`; si falta una clave en `en.ts`, `tsc` falla. Esto no sustituye una prueba en ejecución.
11. **¿Por qué no shadcn/ui?** Para evitar CLI y dependencias adicionales. Los controles mínimos (Button, Field, Alert) usan tokens propios.
12. **¿Qué tan probado está?** 249 pruebas en 14 archivos con `fetch` simulado (bloque MFA y sesiones, 2026-11-09; cifra verificada por Claude). No hay E2E ni pruebas con usuarios; no se probó un login exitoso ni la administración contra el backend real.
13. **¿Qué significa "sin datos de ejemplo"?** Las pantallas no muestran cifras inventadas; los módulos no implementados dicen "en desarrollo".
14. **¿Por qué el modo oscuro se aplica antes del render?** Un script en `index.html` lee la preferencia y pone la clase `dark`, así no hay destello claro-oscuro.
15. **¿Qué falta para la usabilidad (Etapa 3)?** Pruebas con usuarios reales de PYMES, cuestionario y registro de resultados. Hoy no existen.

---

## 23. Checklist de cierre

- [x] Guía completa en `docs/arquitectura/` (esta guía)
- [x] Bloque MFA y sesiones (2026-11-09): **249 en 14 archivos**, todas pasan (verificado por Claude). Hito anterior: pruebas unitarias y de componente ejecutadas: **166 en 10 archivos**, todas pasan (hito RBAC y riesgos UI, 2026-11-09; cifra comunicada por el agente principal, pendiente de informe de `pruebas-incidesec`). Cifra anterior: 135 en 8 archivos (informe de evidencias de 2026-11-09); `docs/pruebas/2026-11-08/INFORME_FRONTEND_HITO1.md` cita 53 del hito anterior
- [ ] Informe de pruebas del hito de administración en `docs/pruebas/2026-11-08/` (PENDIENTE)
- [ ] Pruebas contra backend real con login exitoso (PENDIENTE: credenciales de laboratorio no verificadas por el agente)
- [ ] E2E y pruebas de usabilidad (PENDIENTE)
- [x] Postman: no aplica a la interfaz (sin endpoints nuevos); la colección del backend sí cambió (ver §19)
- [x] Sin secretos en archivos, logs ni capturas
- [x] Sin cambios en el esquema de base de datos
- [x] `docs/estado/ESTADO_ACTUAL.md` actualizado
- [x] `docs/estado/DECISIONES_TECNICAS.md` actualizado (D42 a D55)
- [ ] Hash del commit del hito (PENDIENTE: se registrará al commitear)
</content>
