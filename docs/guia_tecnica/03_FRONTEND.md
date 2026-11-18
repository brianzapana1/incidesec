# 03 - Frontend de IncideSec (React + TypeScript + Vite)

Documento de la guía técnica. Describe el código real de `frontend/` (verificado el 2026-11-16). Antecedentes que el código supera si discrepan: `docs/arquitectura/GUIA_COMPLETA_FRONTEND.md`, `GUIA_FRONTEND_AUTENTICACION.md`, `GUIA_FRONTEND_SENALES_FUENTES.md`.

Enlaces cruzados (no se repite su contenido): backend en [`02_backend/`](./02_backend/) (un archivo por módulo), seguridad en [`04_SEGURIDAD.md`](./04_SEGURIDAD.md), asistente Nexo en [`09_NEXO.md`](./09_NEXO.md).

## 1. Propósito

Interfaz web de IncideSec: registro de incidentes, bandeja de señales, evaluación de riesgo, evidencias, integraciones (fuentes y agentes Wazuh), asistente Nexo, administración (usuarios, roles, auditoría, política de seguridad, organización) y un plano separado de plataforma (SUPERADMIN). Es un cliente de la API REST de Spring Boot: no calcula el riesgo oficial, no decide autorización y no guarda datos sensibles en el navegador.

## 2. Arquitectura

- **Pila** (ver `frontend/package.json`): React 19, TypeScript ~6.0, Vite 8, React Router 7 (`react-router-dom`), TanStack Query 5, react-hook-form + zod 4 (`@hookform/resolvers`), i18next + react-i18next, Tailwind CSS 4 (plugin `@tailwindcss/vite`), lucide-react, qrcode.react, clsx, fuentes `@fontsource-variable/*`. Gestor: pnpm.
- **Por funcionalidad**: `src/features/<x>/{api,components,hooks,pages,schemas}` (+ `types.ts`, a veces `utils/`, `lib/`). Código transversal en `src/shared`, rutas y proveedores en `src/app`, textos en `src/i18n`, estilos en `src/styles`.
- **Regla de capas**: página/componente -> hook (TanStack Query) -> `api/*Api.ts` -> `shared/api/http.ts` -> `fetch`. No hay `fetch` fuera de `http.ts`.
- **Sin estado global propio** salvo `AuthProvider` (perfil y permisos) y `ThemeProvider`; el estado del servidor vive en la caché de TanStack Query. Los filtros de listas viven en la URL (`useSearchParams`).
- **Desarrollo**: `vite.config.ts` reenvía `/api` a `VITE_API_PROXY` (por defecto `http://localhost:8080`) en el puerto 5173 (`strictPort`); así el navegador usa un solo origen (cookies y CSRF sin CORS). Alias `@` -> `src`.

### 2.1 Proveedores y arranque

`src/main.tsx` crea `createBrowserRouter(rutas)` y renderiza `<Providers><RouterProvider/></Providers>` dentro de `StrictMode`. `src/app/providers.tsx` anida, de fuera hacia dentro: `I18nextProvider` -> `ThemeProvider` -> `QueryClientProvider` -> `AuthProvider`. Cambiar idioma o tema no remonta nada.

`index.html` carga `public/preferencias-iniciales.js` (archivo externo, por la CSP `script-src 'self'` del staging) que aplica la clase `dark` y `<html lang>` antes del primer render.

### 2.2 Enrutado y guardas (`src/app/routes.tsx`, `src/app/guards.tsx`)

Rutas públicas: `/login`, `/activar` (invitación), `/plataforma` (sesión propia del plano de plataforma). El resto cuelga de `RequireAuth` -> `AppLayout`:

| Ruta | Permiso exigido en UI | Página |
|---|---|---|
| `/` | sesión | `shell/pages/HomePage` |
| `/incidentes`, `/incidentes/nuevo`, `/incidentes/:id` | `INCIDENTES_LEER`, `INCIDENTES_CREAR`, `INCIDENTES_LEER` | `incidents/pages/*` |
| `/senales`, `/senales/:id` | `SENALES_LEER` | `senales/pages/*` |
| `/integraciones/fuentes`, `/integraciones/agentes` | `FUENTES_LEER`, `AGENTES_LEER` | `fuentes`, `agentes` |
| `/riesgos` | `RIESGOS_LEER` | `riesgos/pages/RiesgosPage` |
| `/asistente` | `IA_USAR` + `INCIDENTES_LEER` | `ia/pages/ChatPage` |
| `/usuarios`, `/roles`, `/auditoria` | `USUARIOS_LEER`, `ROLES_LEER`, `AUDITORIA_LEER` | `admin/pages/*` |
| `/seguridad` | `SEGURIDAD_LEER` | `seguridad/pages/SeguridadPage` |
| `/organizacion`, `/cuenta/seguridad`, `/notificaciones` | solo sesión (editar organización exige `ORGANIZACION_CONFIGURAR` dentro de la página) | respectivas |
| `/403`, `*` | - | `ForbiddenPage`, `NotFoundPage` |

`RequireAuth`: mientras `cargando` muestra `CargandoSesion`; sin perfil redirige a `/login` recordando `state.desde` (solo ruta interna; no si el cierre fue voluntario); si `perfil.cambioPasswordRequerido` muestra `CambioObligatorioPage`; si `perfil.mfaInscripcionRequerida` muestra `InscripcionMfaObligatoriaPage`. `RequirePermission` muestra `ForbiddenPage` sin cambiar la URL. `rutas` se exporta separado del router para probarlo con `createMemoryRouter`.

### 2.3 Shell (`app/layouts/AppLayout.tsx`, `features/shell`)

`AppLayout` arma barra lateral (menú filtrado por `tienePermiso` sobre `NAVEGACION` de `shell/navigation.ts`), cabecera con `Campana` (notificaciones), selector de idioma/tema, y monta `AsistenteFlotante` (Nexo). `shell/navigation.ts` declara cada ítem con `permiso`, `seccion` (`operacion`/`administracion`) e `implementado`; `MODULOS_PENDIENTES` lista módulos sin API (evidencias, alertas, reportes, integraciones) que el inicio muestra como "en desarrollo". `BienvenidaPrimerAcceso` se muestra con `perfil.primerAcceso`. `ErrorPage` es el `errorElement` de las rutas.

## 3. Estructura de carpetas

```
frontend/
  package.json  vite.config.ts  playwright.config.ts  eslint.config.js  tsconfig*.json  index.html
  public/        favicon.svg  preferencias-iniciales.js
  e2e/           asistente.spec.ts humo.spec.ts mfa-totp.spec.ts plataforma.spec.ts real.spec.ts totp.ts
  src/
    main.tsx
    app/         providers.tsx queryClient.ts routes.tsx guards.tsx layouts/AppLayout.tsx
    features/    admin agentes auth cuenta evidencias fuentes ia incidents mfa
                 notificaciones organizacion plataforma riesgos seguridad senales shell
    shared/      api/http.ts  lib/{errores,format}.ts  ui/{Alert,Actualizar,BackButton,Button,Field}.tsx
                 components/{LanguageSwitcher,Logo,MenuSelector,ThemeSwitcher}.tsx  theme/{ThemeProvider,themeContext}
    i18n/        index.ts types.ts locales/{es,en}.ts
    styles/      index.css tokens.css
    test/        setup.ts helpers.tsx
```

## 4. Archivos relevantes (formato por archivo clave)

### 4.1 `src/shared/api/http.ts`
- **Responsabilidad**: único cliente HTTP (Fetch). Exporta `peticion<T>`, `flujo` (NDJSON), `ApiError`, `NetworkError`, `sesionHttp`, `registrarAlVencerSesion`, `registrarAlDenegar`.
- **Entradas**: `ruta` y `Opciones` (`metodo`, `cuerpo` JSON o `FormData`, `blob`, `query`, `publica`, `signal`, `cabeceras`). Base `VITE_API_URL` o vacío (mismo origen).
- **Salidas**: JSON tipado, `Blob`, `undefined` (204/202); errores como `ApiError{status,codigo,correlacion,retryAfter,detalle}` o `NetworkError`.
- **Validaciones**: descarta `query` vacíos; parsea cuerpo de error JSON con tolerancia a cuerpos no JSON.
- **Seguridad**: `credentials: 'include'`; en métodos distintos de GET relee la cookie `XSRF-TOKEN` en cada petición y la envía en `X-XSRF-TOKEN` (el servidor la rota). Nunca hay cabecera `Authorization` ni token en JS. Un 401 en petición no `publica` con sesión activa y misma "generación" dispara el cierre de sesión (evita cerrar una sesión nueva por una respuesta tardía); un 403 relee el perfil salvo códigos `CSRF_INVALIDO`/`ORIGEN_NO_PERMITIDO`.
- **Dependencias**: solo APIs del navegador.
- **Pruebas**: `shared/lib/*.test.ts`, `features/auth/sesion.test.tsx`, y por mocks de `fetch` en cada `*.test.tsx`.
- **Estado**: implementado y probado.

### 4.2 `src/app/queryClient.ts`
- **Responsabilidad**: `QueryClient` con `staleTime` 15 s, sin refetch al enfocar la ventana, `retry` máximo 1 y nunca para 4xx. Al eliminarse de la caché la consulta `['organizacion','logo']` revoca la URL `blob:`.
- **Seguridad**: `AuthProvider` llama `queryClient.clear()` al cerrar sesión o vencer, de modo que no queda información privada en memoria.
- **Estado**: implementado.

### 4.3 `src/features/auth/state/AuthProvider.tsx` (+ `authContext.ts`, `permisos.ts`, `types.ts`)
- **Responsabilidad**: perfil (`GET /api/auth/me`), restauración de sesión al cargar, `iniciarSesion`, `completarMfa`, `cerrarSesion`, `tienePermiso`, `refrescarPerfil`.
- **Entradas/Salidas**: `iniciarSesion(LoginRequest)` devuelve `DesafioMfa` si hay segundo factor o `null`.
- **Validaciones**: `validarPerfil` rechaza perfiles sin `usuarioId`, `organizacionId`, `permisos`, `roles` (no concede nada por defecto); campos nuevos ausentes se tratan como `false`.
- **Seguridad**: relee el perfil tras 403 (máx. 1 vez/5 s), al volver a la pestaña (>30 s) y cada 120 s; si cambia la identidad no mezcla perfiles; `descartarCacheNoAutorizada` borra de la caché los datos cuyo permiso ya no tiene (mapa `CACHE_POR_PERMISO`). `PERM` en `permisos.ts` replica el catálogo del backend (`Permisos.java`) y solo sirve para mostrar/ocultar UI.
- **Pruebas**: `auth.test.tsx`, `sesion.test.tsx`, `rbac.test.tsx`.
- **Estado**: implementado.

### 4.4 `src/features/auth/{components,schemas,pages}`
`LoginForm.tsx` (formulario con `loginSchema`), `MfaStep.tsx` (segundo factor), `LoginPage.tsx` (orquesta ambos), `LifecyclePanel.tsx`, `CargandoSesion.tsx`, `schemas/loginSchema.ts` (zod: `dominio` <=255 sin espacios/`@`/`/`, `correo` <=320, `password` <=128; regex `CODIGO_6` y `CODIGO_RECUPERACION` `XXXXX-XXXXX`). Límites iguales a `LoginRequest` del backend.

### 4.5 `src/shared/ui`, `shared/components`, `shared/lib`
`Button`, `Field`, `Alert`, `Actualizar` (botón de relectura con hora), `BackButton`; `LanguageSwitcher`, `ThemeSwitcher`, `MenuSelector`, `Logo`; `lib/errores.ts` (`mensajeDeError`) y `lib/format.ts` (`fechaHora`, etc.). Pruebas: `shared/prefs.test.tsx`, `shared/ui/BackButton.test.tsx`, `shared/lib/errores.test.ts`, `shared/lib/codigosError.test.ts`.

## 5. Responsabilidades por capa

| Capa | Responsabilidad | Regla |
|---|---|---|
| `pages/` | Composición de pantalla, parámetros de URL, estados vacío/carga/error | Sin `fetch`; texto solo vía `t()` |
| `components/` | Piezas reutilizables y diálogos (`<dialog>` modal con restauración de foco) | Sin lógica de red directa |
| `hooks/` | `useQuery`/`useMutation`, claves de caché, invalidaciones | Tras mutar se relee del servidor, no se asume el resultado |
| `api/` | Una función por endpoint; codifica ids con `encodeURIComponent` | No inventa endpoints |
| `schemas/` | zod con mensajes = claves i18n y límites del backend | Mensajes se traducen al renderizar |
| `types.ts` | Contratos de los DTO del backend | Se alinean con `*/web/dto` |

## 6. Flujo entre capas

```mermaid
flowchart TD
  A[Página / componente] --> B[Hook TanStack Query]
  B --> C[api/xxxApi.ts]
  C --> D[shared/api/http.ts peticion/flujo]
  D --> E[fetch con cookie HttpOnly + X-XSRF-TOKEN]
  E --> F[Spring Boot /api/*: autenticación, @PreAuthorize, servicio, BD]
  F --> E
  D -- 401 sesión activa --> G[AuthProvider limpia perfil y caché]
  D -- 403 --> H[AuthProvider relee /api/auth/me]
  D -- ApiError --> B
  B --> A
```

## 7. Flujo de datos y estado

- **Servidor -> UI**: `useQuery` con claves jerárquicas (`['senales','lista',filtro]`, `['incidentes',...]`, `['riesgos',...]`, `['chat',...]`, `['notificaciones',...]`, `['fuentes']`, `['admin',...]`). `placeholderData: keepPreviousData` en listados paginados para evitar parpadeo.
- **UI -> servidor**: `useMutation` + `invalidateQueries` (p. ej. cualquier mutación de señales invalida `['senales']` y `['incidentes']`; evaluar riesgo invalida `['riesgos']` y las acciones del incidente).
- **Actualización periódica**: señales y notificaciones sondean cada 60 s (`refetchInterval`, solo con pestaña visible); el perfil cada 120 s. No hay WebSocket/SSE; el chat de Nexo usa streaming NDJSON por `fetch`.
- **Almacenamiento del navegador**: solo `incidesec.lang` (`es`/`en`) y `incidesec.theme` (`light`/`dark`, el valor histórico `system` se resuelve una vez) en `localStorage`, y preferencia de barra lateral. Todo acceso va en `try/catch`. Nada de tokens, contraseñas, códigos MFA ni datos privados (lo comprueba `e2e/humo.spec.ts`).

## 8. Features: archivos, endpoints, datos y pruebas

Los endpoints se contrastaron con los controladores en `backend/src/main/java/com/incidesec/backend/*/web`. Detalle de cada endpoint y su autorización: ver el archivo del módulo en [`02_backend/`](./02_backend/) y [`04_SEGURIDAD.md`](./04_SEGURIDAD.md).

### 8.1 `auth`
- **Archivos**: `api/authApi.ts`, `components/{LoginForm,MfaStep,LifecyclePanel,CargandoSesion}.tsx`, `pages/LoginPage.tsx`, `schemas/loginSchema.ts`, `state/{AuthProvider.tsx,authContext.ts}`, `permisos.ts`, `types.ts`.
- **Endpoints** (`AuthController`, `MfaController`): `POST /api/auth/login`, `GET /api/auth/me`, `POST /api/auth/logout`, `POST /api/auth/password`, `POST /api/auth/mfa/verificar`, `POST /api/auth/mfa/reenviar`. Login y MFA se llaman con `publica: true`.
- **Datos**: `LoginRequest`, `LoginResponse` (`accessToken` y `tokenType` siempre `null`: la sesión va en cookie), `DesafioMfa`, `Perfil`.
- **Pruebas**: `auth.test.tsx`, `sesion.test.tsx`, `rbac.test.tsx`; E2E `humo.spec.ts`, `real.spec.ts`.

### 8.2 `mfa` (inscripción y gestión de factores)
- **Archivos**: `api/mfaApi.ts`, `components/{AsistenteInscripcion,CodigosRecuperacion,ConfirmarMfaDialog,MetodosInscripcion,QrOtpauth,SeccionMfa}.tsx`, `hooks/useFactores.ts`, `metodos.ts`, `pages/InscripcionMfaObligatoriaPage.tsx`, `types.ts`.
- **Endpoints** (`MfaController`): `GET /api/auth/mfa/factores`, `POST .../totp/inscribir`, `.../totp/confirmar`, `.../correo/inscribir`, `.../correo/confirmar`, `.../codigos-recuperacion/regenerar`, `.../factores/{id}/revocar`. Las acciones sensibles piden `passwordActual`.
- **Datos**: factores, secreto/URI `otpauth` (se dibuja como QR con `qrcode.react`, nunca se guarda), códigos de recuperación (mostrados una sola vez).
- **Pruebas**: `mfa.test.tsx`; E2E `mfa-totp.spec.ts` (incluye autoverificación RFC 6238 en `e2e/totp.ts`).

### 8.3 `cuenta`
`components/CambiarPasswordForm.tsx`, `pages/CambioObligatorioPage.tsx` (pantalla única que bloquea el resto cuando hay cambio exigido o contraseña vencida), `pages/CuentaSeguridadPage.tsx` (cambio de contraseña + `SeccionMfa`). Endpoint: `POST /api/auth/password` (vía `authApi.cambiarPassword`). Sin `api/` propio. Pruebas indirectas en `auth.test.tsx`/`mfa.test.tsx`.

### 8.4 `incidents`
- **Archivos**: `api/incidentsApi.ts`, `hooks/useIncidents.ts`, `pages/{IncidentListPage,IncidentFormPage,IncidentDetailPage}.tsx`, `components/StateBadge.tsx`, `schemas/incidentSchemas.ts`, `utils/estados.ts`, `types.ts`.
- **Endpoints** (`IncidenteController`): `GET /api/incidentes` (`estado`, `pagina`, `tamano`), `GET /api/incidentes/{id}`, `POST /api/incidentes`, `PATCH /api/incidentes/{id}/estado`, `GET|POST /api/incidentes/{id}/acciones`. El backend también expone `PATCH /{id}` y `PUT /{id}/responsable`, que el cliente no usa (verificado: no hay llamadas en `incidentsApi.ts`).
- **Datos**: incidentes (resumen/detalle), acciones de seguimiento, estados `NUEVO, EN_REVISION, EN_TRATAMIENTO, CERRADO, FALSO_POSITIVO`.
- **Pruebas**: `incidents.test.tsx`; E2E `real.spec.ts`.

### 8.5 `riesgos`
- **Archivos**: `api/riesgosApi.ts`, `hooks/useRiesgos.ts`, `components/{MatrizRiesgo,NivelBadge,RiesgoPanel}.tsx`, `pages/RiesgosPage.tsx`, `schemas/riesgoSchema.ts`, `utils/riesgo.ts`, `types.ts`.
- **Endpoints** (`RiesgoController`): `GET /api/riesgos/modelo`, `GET /api/riesgos/matriz`, `GET /api/riesgos/incidentes?nivel=`, `GET /api/riesgos/incidentes/{id}/evaluacion-vigente`, `GET|POST /api/riesgos/incidentes/{id}/evaluaciones`.
- **Datos**: modelo, matriz 5x5, evaluación (probabilidad, impacto, justificación) y nivel. El nivel oficial lo calcula el backend; la UI solo lo presenta. Si el modelo no está aprobado no se muestra como aprobado.
- **Pruebas**: `riesgos.test.tsx`.

### 8.6 `evidencias`
- **Archivos**: `api/evidenciasApi.ts`, `components/EvidenciasPanel.tsx` (se incrusta en `IncidentDetailPage`), `hooks/useEvidencias.ts`, `types.ts`.
- **Endpoints** (`EvidenciaController`): `GET /api/incidentes/{id}/evidencias`, `POST` (multipart `FormData`), `GET .../{eid}/archivo` (descarga como `Blob`), `PATCH .../{eid}/estado`. `GET /{id}` del backend no se usa en el cliente.
- **Datos**: metadatos y huella SHA-256 (evidencias privadas; el contenido solo se descarga con permiso).
- **Pruebas**: `evidencias.test.tsx`; E2E `real.spec.ts`.

### 8.7 `senales`
- **Archivos**: `api/senalesApi.ts`, `hooks/useSenales.ts`, `pages/{SenalesPage,SenalDetailPage}.tsx`, `components/{DatosTecnicos,EstadoSenalBadge,MotivoDialog}.tsx`, `types.ts`.
- **Endpoints** (`SenalController`): `GET /api/senales` (filtros), `GET /api/senales/{id}`, `POST /{id}/revisar`, `/descartar`, `/falso-positivo`, `/reabrir`, `POST /{id}/asociaciones`, `POST /{id}/asociaciones/{incidenteId}/desasociar`. No se usan `GET /{id}/asociaciones` ni `GET /api/incidentes/{id}/senales` (no hay llamadas en `senalesApi.ts`).
- **Permisos UI**: `SENALES_REVISAR` para revisar/descartar/reabrir; asociar exige `SENALES_ASOCIAR` + `INCIDENTES_LEER` + `INCIDENTES_SEGUIMIENTO`; `payloadOriginal` llega `null` sin `SENALES_LEER_CONTENIDO`.
- **Pruebas**: `senales.test.tsx`.

### 8.8 `fuentes`
- **Archivos**: `api/fuentesApi.ts`, `hooks/useFuentes.ts`, `pages/FuentesPage.tsx`, `components/{FuenteFormDialog,CredencialesDialog,VerificacionPanel}.tsx`, `types.ts`.
- **Endpoints** (`FuenteController`): `GET|POST /api/integraciones/fuentes`, `PUT /{id}`, `POST /{id}/activar|desactivar|sondear` (`?recuperarHoras=`), `GET /capacidades`, `POST /{id}/wazuh/verificar`, `POST /{id}/correo/verificar`, `GET|POST /{id}/credenciales-salientes`, `POST /{id}/credenciales-salientes/{proposito}/revocar`. `CredencialFuenteController` (`.../fuentes/{fuenteId}/credenciales`, `rotar`, `revocar`) no es consumido por el frontend.
- **Datos**: fuente (tipo `CORREO|WAZUH|API|MANUAL`, modo `PULL`/push, intervalo 30..86400 s, configuración), resultados de verificación, metadatos de credenciales (el secreto se envía una vez y no se vuelve a recibir).
- **Pruebas**: `fuentes.test.tsx`.

### 8.9 `agentes`
`api/agentesApi.ts`, `hooks/useAgentes.ts`, `pages/AgentesPage.tsx`. Endpoints (`AgenteController`, base `/api/integraciones/agentes-wazuh`): `GET` (`estado`, `tamano=100`), `POST` (solicitar), `POST /{id}/aprobar`, `/rechazar`, `/revocar` (aprobar/revocar exigen `passwordActual`). No usa `GET /{id}` ni `PUT /{id}/activo`. Pruebas: `agentes.test.tsx`.

### 8.10 `ia` (Nexo)
- **Archivos**: `api/{iaApi,chatApi}.ts`, `hooks/{useIa,useChat,usePaginaActual}.ts`, `components/{AsistenteFlotante,HiloChat,IaPanel,NexoIcono,TextoMarkdown}.tsx`, `pages/ChatPage.tsx`, `types.ts`.
- **Endpoints** (`IaController`, `ChatController`): `GET /api/ia/estado`; por incidente `GET /api/incidentes/{id}/ia/sugerencias`, `POST .../ia/clasificacion|similares|resumen`; `POST /api/ia/sugerencias/{id}/decision`; `POST /api/ia/asistente`; chat `GET /api/ia/chat/estado`, `GET|POST /api/ia/conversaciones`, `GET|POST /api/ia/conversaciones/{id}/mensajes`, `POST .../mensajes/flujo` (streaming NDJSON con `flujo()`), `POST .../cerrar`.
- **Datos**: sugerencias de IA (aceptar/modificar/rechazar con `IA_DECIDIR`), conversaciones y mensajes. `usePaginaActual.paginaDe` deriva el contexto solo de la ruta y filtros de URL (nunca DOM ni datos); el servidor revalida todo. `TextoMarkdown` renderiza la respuesta sin HTML crudo. Descripción funcional y de seguridad: [`09_NEXO.md`](./09_NEXO.md).
- **Pruebas**: `ia.test.tsx`, `chat.test.tsx`, `markdown.test.tsx`; E2E `asistente.spec.ts` (parte contra un LLM real local; no se ejecuta sin él).

### 8.11 `notificaciones`
`api/notificacionesApi.ts`, `hooks/useNotificaciones.ts`, `components/Campana.tsx`, `pages/NotificacionesPage.tsx`. Endpoints (`NotificacionController`): `GET /api/notificaciones` (`pagina`, `tamano`), `GET /conteo`, `POST /{id}/leer`, `POST /leer-todas`. Pruebas: `notificaciones.test.tsx`.

### 8.12 `organizacion`
`api/organizacionApi.ts`, `hooks/{useOrganizacion,useIdentidad}.ts`, `components/LogoOrg.tsx`, `lib/identidad.ts`, `pages/OrganizacionPage.tsx`, `schemas/organizacionSchema.ts`. Endpoints (`OrganizacionController`): `GET|PUT /api/organizacion/configuracion`, `GET /logo` (Blob -> URL `blob:`), `POST /logo` (multipart), `DELETE /logo`. Pruebas: `organizacion.test.tsx`.

### 8.13 `admin`
`api/adminApi.ts`, `hooks/useAdmin.ts`, `pages/{UsersPage,RolesPage,AuditPage}.tsx`, `components/{ExigirCambioDialog,PermisosPicker,RestablecerMfaDialog}.tsx`, `permisosEtiquetas.ts`, `schemas/adminSchemas.ts`, `types.ts`. Endpoints (`AdminController`, `/api/admin`): `usuarios` (GET, POST, `PATCH /{id}/estado`, `PUT /{id}/roles`, `POST /{id}/exigir-cambio-password`, `POST /{id}/restablecer-mfa`), `roles` (GET, POST, `PUT /{id}`, `PUT /{id}/permisos`), `GET /permisos`, `GET /auditoria`. Acciones críticas piden `passwordActual`. Pruebas: `admin.test.tsx`.

### 8.14 `seguridad` (política de seguridad de la organización)
`api/seguridadApi.ts`, `hooks/useSeguridad.ts`, `pages/SeguridadPage.tsx`, `components/{MfaTab,PoliticaPasswordTab,ConfirmarGuardado,Interruptor}.tsx`, `lib/formulario.ts`, `types.ts`. Endpoints (`SeguridadController`): `GET|PUT /api/seguridad/politica`. Pruebas: `seguridad.test.tsx`, `lib/formulario.test.ts`.

### 8.15 `plataforma` (SUPERADMIN e invitaciones)
`api/plataformaApi.ts`, `pages/{PlataformaPage,ActivarPage}.tsx`, `components/DedicadasWazuh.tsx`. Endpoints (`PlataformaController`, `PlataformaWazuhController`): `/api/plataforma/auth/{inscribir,confirmar,login,yo,logout}`, `GET|POST /api/plataforma/organizaciones`, `.../{id}/reenviar-invitacion|suspender|reactivar`, `/api/invitaciones/{validar,aceptar}`, `/api/plataforma/wazuh/dedicadas` y `.../fuentes/{id}/{confirmar,descartar-acceso,retirar}`. Es un plano con sesión propia, separado de la sesión de organización (cabecera `X-Incidesec-Plataforma`). Pruebas: `plataforma.test.tsx`; E2E `plataforma.spec.ts` (requiere V6 aplicada).

### 8.16 `shell`
`navigation.ts`, `pages/{HomePage,ComingSoonPage,ErrorPage,ForbiddenPage,NotFoundPage}.tsx`, `components/BienvenidaPrimerAcceso.tsx`. Sin endpoints propios. Pruebas: `bienvenida.test.tsx`.

## 9. Flujos detallados

### 9.1 Inicio de sesión con MFA
Archivos: `auth/pages/LoginPage.tsx`, `LoginForm.tsx`, `MfaStep.tsx`, `AuthProvider.tsx`, `authApi.ts`, `http.ts`, `app/guards.tsx`.

```mermaid
flowchart TD
  A[Usuario abre ruta protegida] --> B{RequireAuth: GET /api/auth/me}
  B -- 401 --> C[Navigate /login con state.desde]
  C --> D[LoginForm: zod loginSchema dominio/correo/password]
  D --> E[AuthProvider.iniciarSesion -> POST /api/auth/login publica]
  E --> F{mfaRequerido?}
  F -- no --> J[abrirSesion: GET /api/auth/me + validarPerfil]
  F -- si, desafioId + metodo --> G[MfaStep: 6 digitos o codigo recuperacion]
  G --> H[POST /api/auth/mfa/verificar]
  G -. CORREO .-> R[POST /api/auth/mfa/reenviar]
  H --> J
  J --> K[sesionHttp.abrir, perfil en estado]
  K --> L{Perfil restringido?}
  L -- cambioPasswordRequerido --> M[CambioObligatorioPage]
  L -- mfaInscripcionRequerida --> N[InscripcionMfaObligatoriaPage]
  L -- no --> O[Outlet: ruta original o /]
```

Puntos: el servidor fija las cookies (sesión HttpOnly y XSRF) en la respuesta; el cuerpo no trae token. En TOTP se alterna a código de recuperación; en CORREO hay reenvío y, en laboratorio, aviso `correoLocal` (código en Mailpit). El código vive solo en el estado del formulario. Errores: `mensajeDeError` traduce `errors.<codigo>` y 429 usa `Retry-After`. Si el login ocurre mientras vuela una petición anterior, el contador de "generación" impide cerrar la sesión nueva con un 401 tardío.

### 9.2 Visualización y filtrado de señales
Archivos: `senales/pages/SenalesPage.tsx`, `hooks/useSenales.ts`, `api/senalesApi.ts`, `components/EstadoSenalBadge.tsx`, `SenalDetailPage.tsx`.

```mermaid
flowchart TD
  A[Usuario con SENALES_LEER abre /senales] --> B[SenalesPage lee y sanea params URL]
  B --> C[Borrador del formulario: se aplica solo al enviar]
  C --> D[setSearchParams q, origen, estado, desde, hasta, sevMin, sevMax, pagina]
  D --> E[useSenales filtro: queryKey senales/lista/filtro]
  E --> F[GET /api/senales con fuenteTipo, estado, desde/hasta ISO, severidadMin/Max]
  F --> G[Tabla paginada 20 por pagina + refresco cada 60 s]
  G --> H[Clic: /senales/:id -> GET /api/senales/id]
  H --> I{Permisos}
  I -- SENALES_REVISAR --> J[revisar / descartar / falso-positivo / reabrir con MotivoDialog]
  I -- SENALES_ASOCIAR + INCIDENTES_LEER + INCIDENTES_SEGUIMIENTO --> K[asociar / desasociar incidente]
  J --> L[invalidate senales e incidentes]
  K --> L
```

Validaciones de URL: `q` <=100 caracteres; `origen`/`estado` solo si pertenecen a las listas (`ORIGENES`, `ESTADOS_SENAL`); fechas `YYYY-MM-DD`; severidades enteros de 1 a 3 dígitos; `pagina` acotada a 0..1000. Mapea `origen` de URL a `fuenteTipo` de la API. El backend valida de nuevo.

### 9.3 Registro de incidentes
Archivos: `incidents/pages/IncidentFormPage.tsx`, `schemas/incidentSchemas.ts`, `hooks/useIncidents.ts`, `api/incidentsApi.ts`, `IncidentDetailPage.tsx`.

```mermaid
flowchart TD
  A[/incidentes/nuevo: RequirePermission INCIDENTES_CREAR] --> B[react-hook-form + incidenteSchema titulo<=250, descripcion<=10000, sin NUL]
  B -- invalido --> B1[Mensajes i18n bajo el campo]
  B -- valido --> C[useCrearIncidente: POST /api/incidentes]
  C -- ApiError --> C1[Alert con mensajeDeError + referencia]
  C -- 201 --> D[invalida ['incidentes'] y navega /incidentes/id con state.creado]
  D --> E[IncidentDetailPage: GET /api/incidentes/id y /acciones]
  E --> F{Permisos}
  F -- INCIDENTES_SEGUIMIENTO --> G[AccionForm: POST /acciones detalle<=4000]
  F -- INCIDENTES_CAMBIAR_ESTADO --> H[CambiarEstado: PATCH /estado]
  F -- RIESGOS_LEER / IA_USAR --> I[RiesgoPanel / IaPanel]
```

La organización, el creador y el código del incidente los fija el backend; el formulario solo envía `titulo` y `descripcion`.

### 9.4 Evaluación de riesgos
Archivos: `riesgos/components/RiesgoPanel.tsx` (en el detalle del incidente), `pages/RiesgosPage.tsx`, `schemas/riesgoSchema.ts`, `hooks/useRiesgos.ts`, `MatrizRiesgo.tsx`.

```mermaid
flowchart TD
  A[Detalle de incidente con RIESGOS_LEER] --> B[GET evaluacion-vigente y historial /evaluaciones]
  B --> C{RIESGOS_EVALUAR?}
  C -- no --> D[Solo lectura]
  C -- si --> E[FormEvaluar: probabilidad 1-5, impacto 1-5, justificacion<=4000]
  E -- invalido --> E1[Error i18n]
  E -- valido --> F[POST /api/riesgos/incidentes/id/evaluaciones]
  F --> G[Backend calcula puntaje y nivel oficial con el modelo]
  G --> H[invalida riesgos y acciones del incidente; vuelve a pagina 0 del historial]
  I[/riesgos: GET /modelo, /matriz, /incidentes?nivel=] --> J[Matriz y listado filtrado por nivel]
```

El frontend nunca calcula el nivel: muestra lo devuelto (`NivelBadge`, `MatrizRiesgo`).

### 9.5 Uso de Nexo (feature `ia`)
Archivos: `ia/components/AsistenteFlotante.tsx`, `HiloChat.tsx`, `TextoMarkdown.tsx`, `hooks/useChat.ts`, `usePaginaActual.ts`, `api/chatApi.ts`, `http.ts#flujo`, `pages/ChatPage.tsx`, `IaPanel.tsx`.

```mermaid
flowchart TD
  A[Usuario con IA_USAR abre boton flotante o /asistente] --> B[GET /api/ia/chat/estado: LLM disponible?]
  B -- no --> B1[Aviso: asistente no disponible, sin respuestas inventadas]
  B -- si --> C[Escribe pregunta]
  C --> D{Conversacion existe?}
  D -- no --> D1[POST /api/ia/conversaciones solo al enviar la 1a pregunta]
  D -- si --> E
  D1 --> E[paginaDe: contexto solo de ruta y filtros de URL]
  E --> F[POST /conversaciones/id/mensajes/flujo NDJSON con AbortController]
  F --> G[parcial crece por fragmento; boton Detener aborta]
  G --> H[Evento final: respuesta verificada reemplaza lo provisional]
  H --> I[invalida chat/mensajes y chat/conversaciones]
  J[IaPanel en detalle de incidente] --> K[POST clasificacion / similares / resumen -> Sugerencia]
  K --> L{IA_DECIDIR?}
  L -- si --> M[POST /ia/sugerencias/id/decision aceptar/modificar/rechazar]
```

El chat exige además `INCIDENTES_LEER` (ruta `/asistente` y backend). Los reintentos automáticos se desactivan para 4xx, 503 y 504 (cada intento cuenta en el límite del servidor). Al desmontar el hilo se aborta la petición para que una respuesta no caiga en otra conversación. Ver [`09_NEXO.md`](./09_NEXO.md).

### 9.6 Gestión de fuentes
Archivos: `fuentes/pages/FuentesPage.tsx`, `components/{FuenteFormDialog,CredencialesDialog,CredencialesGatewayDialog,VerificacionPanel}.tsx`, `hooks/useFuentes.ts`, `api/fuentesApi.ts`. `CredencialesGatewayDialog` (solo fuentes CORREO) gestiona las claves del gateway (INGESTA, POLITICAS, ORDENES) sobre `/api/integraciones/fuentes/{id}/credenciales`; la clave se muestra una vez y solo en memoria.
Políticas de correo («Protección del correo»): `components/{PoliticasCorreoPanel,AsistentePolitica,SimuladorPoliticas,Modal,Interruptor}.tsx` y `politicasModelo.ts` (código y prioridad automáticos; `SimuladorPoliticas` exporta `ProbarRegla`). Solo frontend; sin endpoints nuevos.

```mermaid
flowchart TD
  A[/integraciones/fuentes con FUENTES_LEER] --> B[GET /fuentes y GET /fuentes/capacidades]
  B --> C{FUENTES_GESTIONAR?}
  C -- no --> C1[Solo lectura]
  C -- si --> D[FuenteFormDialog: tipo, modo, clave regex, nombre, intervalo 30..86400 si PULL]
  D --> E[POST /fuentes o PUT /fuentes/id]
  E --> F[invalida ['fuentes']]
  F --> G[Activar / Desactivar]
  F --> H[Sondear -> POST /id/sondear?recuperarHoras= ; invalida senales y agentes]
  F --> I[Asistentes de solo lectura: POST /wazuh/verificar o /correo/verificar]
  F --> J[CredencialesDialog: POST /credenciales-salientes con passwordActual; el secreto no se devuelve]
```

La clave de fuente debe cumplir `^[A-Za-z0-9][A-Za-z0-9_.-]{0,99}$`. La referencia de credencial no se devuelve por la API: dejar vacío no la cambia.

### 9.7 Notificaciones
Archivos: `notificaciones/components/Campana.tsx`, `pages/NotificacionesPage.tsx`, `hooks/useNotificaciones.ts`, `api/notificacionesApi.ts`.

```mermaid
flowchart TD
  A[AppLayout monta Campana] --> B[useConteoNotificaciones GET /api/notificaciones/conteo cada 60 s, sin reintentos]
  B --> C[Insignia con noLeidas; si falla, sin numero]
  C --> D[Clic: /notificaciones]
  D --> E[useNotificaciones pagina: GET /api/notificaciones?pagina&tamano=20]
  E --> F{Accion}
  F -- una --> G[POST /id/leer]
  F -- todas --> H[POST /leer-todas]
  G --> I[invalida ['notificaciones']: conteo y lista se releen]
  H --> I
```

No hay canal en vivo: el sondeo de 60 s es una decisión documentada en el código (alternativa: SSE si se requiere inmediatez).

## 10. Formularios y validación

- Patrón: `react-hook-form` + `zodResolver` (login, incidentes, riesgo, organización, admin) o validación local por regex/estado (diálogos de fuentes, código MFA con `register(..., {validate})`).
- Los mensajes de los schemas son **claves i18n** (`validation.required`, `validation.tooLong`, ...); el componente llama `t(msg)` al renderizar, así siguen el idioma activo.
- Límites alineados con DTO del backend (login 255/320/128, incidente 250/10000, acción 4000, riesgo 1..5). Se rechaza U+0000 en el cliente (PostgreSQL no lo admite). La validación del cliente es ergonomía: el backend valida de nuevo y responde 400 con `codigo`.

## 11. i18n, tema y tokens

- `src/i18n/locales/es.ts` es el idioma base; `en.ts` está tipado por él (`i18n/types.ts`), por lo que faltar una clave rompe `tsc`. Recursos empaquetados e inicialización síncrona (sin parpadeo). Idioma inicial: `localStorage['incidesec.lang']` -> navegador -> `es`. `cambiarIdioma` no recarga y actualiza `<html lang>`. Regla del repositorio: ningún texto visible fuera de `src/i18n/locales`.
- Errores: `mensajeDeError` busca `errors.<codigo>` en el recurso local (no muestra el texto del servidor) y añade la referencia de correlación para soporte.
- Tema: `ThemeProvider` alterna la clase `dark` en `<html>`; `styles/tokens.css` define variables semánticas (`--bg`, `--surface`, `--fg`, `--brand`, `--accent`, `--danger`, ...) con valores para `html.dark`, ajustadas por contraste WCAG AA. Los componentes usan solo tokens (Tailwind 4 los expone como utilidades `bg-surface`, `text-fg-muted`, `border-line`).

## 12. Dependencias (`frontend/package.json`)

| Grupo | Paquete (rango) | Uso |
|---|---|---|
| Ejecución | react / react-dom ^19.3.1 | UI |
| | react-router-dom ^7.18.5 | Rutas, `useSearchParams` |
| | @tanstack/react-query ^5.107.1 | Caché y mutaciones |
| | react-hook-form ^7.91.0, @hookform/resolvers ^7.0.3, zod ^4.6.7 | Formularios y validación |
| | i18next ^27.0.1, react-i18next ^18.0.0 | Internacionalización |
| | qrcode.react ^4.2.0 | QR de inscripción TOTP |
| | lucide-react, clsx, @fontsource-variable/{schibsted-grotesk,jetbrains-mono} | Iconos, clases, tipografía |
| Desarrollo | vite ^8.3.5, @vitejs/plugin-react, tailwindcss + @tailwindcss/vite ^4.3.5 | Build y estilos |
| | typescript ~6.0.3, eslint ^10, typescript-eslint ^8.72, eslint-plugin-react-hooks/-refresh | Tipos y lint |
| | vitest ^5.1.0, jsdom ^31, @testing-library/{react,jest-dom,user-event} | Pruebas unitarias/componentes |
| | @playwright/test 1.65.0 | E2E |

Scripts: `dev`, `build` (`tsc -b && vite build`), `lint`, `test` (`vitest run`), `test:watch`, `test:e2e`, `test:e2e:ui`, `preview`. TypeScript se mantiene en 6.0 por compatibilidad de typescript-eslint (regla del repositorio).

## 13. Validaciones (resumen transversal)

1. Entrada de formularios: zod/regex con límites del backend.
2. Parámetros de URL: se sanean antes de usarlos (listas blancas, regex, rangos) en `SenalesPage` y `usePaginaActual`.
3. Rutas: ids con `encodeURIComponent` en `api/` para impedir que `/` o `..` cambien la ruta.
4. Respuesta de `/me`: `validarPerfil`.
5. Redirección post-login: solo rutas internas (`state.desde`).

## 14. Seguridad

- **Sesión**: cookie HttpOnly opaca; el frontend nunca ve el token. `credentials: 'include'` y `X-XSRF-TOKEN` en peticiones no GET (relectura de cookie por petición). Detalle del lado servidor: [`04_SEGURIDAD.md`](./04_SEGURIDAD.md).
- **Permisos en UI = comodidad**: `RequirePermission`, filtro del menú y botones condicionados solo ocultan interfaz. La autorización real, el aislamiento entre organizaciones (recurso ajeno: 404) y la auditoría están en el backend (`@PreAuthorize`). Un 403 provoca relectura del perfil.
- **Caché**: se vacía al cerrar sesión o vencer; al perder un permiso se descarta la caché asociada.
- **Almacenamiento**: solo idioma, tema y barra lateral. `e2e/humo.spec.ts` verifica que no haya tokens/secretos en storage ni cookies legibles por JS.
- **Secretos**: contraseñas actuales, secretos de credenciales y códigos MFA viven solo en el estado del formulario durante el envío; los códigos de recuperación se muestran una vez.
- **XSS**: React escapa; el Markdown de Nexo se procesa con `TextoMarkdown` (no se inyecta HTML crudo). CSP en staging exige scripts externos (`preferencias-iniciales.js`).
- **Plano de plataforma**: sesión separada; la cookie de plataforma no abre rutas de organización (cubierto por `e2e/plataforma.spec.ts`).

## 15. Pruebas

- **Unitarias/componentes (Vitest + jsdom + Testing Library)**, `pnpm test`: 22 archivos `*.test.ts(x)` bajo `src` (sumados ~4200 líneas): `features/{admin,agentes,auth(3),evidencias,fuentes,ia(3),incidents,mfa,notificaciones,organizacion,plataforma,riesgos,seguridad(2),senales,shell}`, `shared/prefs.test.tsx`, `shared/lib/{errores,codigosError}.test.ts`, `shared/ui/BackButton.test.tsx`. `src/test/helpers.tsx` provee `simularApi` (sustituye `fetch` con claves `"METODO /ruta"` y simula la cookie de sesión), `perfilDe`, `respuesta`; `setup.ts` configura jest-dom. Config en `vite.config.ts` (`restoreMocks`, excluye `e2e/`).
- **E2E (Playwright, Chromium)**, `pnpm test:e2e`: `humo.spec.ts` (login, idioma/tema sin recarga, storage sin secretos, redirección), `real.spec.ts` (flujo contra backend de laboratorio: login, incidente, evidencia, señales, IA, auditoría, multitenencia, permisos mínimos, logout), `mfa-totp.spec.ts`, `plataforma.spec.ts`, `asistente.spec.ts`. Un solo worker; reporte `list` (sin HTML para no volcar secretos); requieren backend/credenciales de laboratorio.
- **Estado de ejecución**: esta guía no ejecutó ninguna prueba. Los resultados vigentes están en los informes de `docs/pruebas/`; no se declaran aquí números de aprobación.
- Comprobaciones estáticas: `pnpm exec tsc -b`, `pnpm lint`.

## 16. Estado real

- **Implementado** (código presente y con pruebas): autenticación con MFA TOTP/correo y códigos de recuperación, cambio de contraseña obligatorio, inscripción MFA obligatoria, incidentes (alta, lista, detalle, acciones, estado), señales (bandeja con filtros, detalle, revisión, asociación), riesgos (modelo, matriz, evaluación, historial), evidencias, fuentes (CRUD, sondeo, asistentes Wazuh/gateway, credenciales salientes), agentes Wazuh, Nexo (panel por incidente, chat con streaming, flotante), notificaciones, organización (identidad y logo), administración, política de seguridad, plano de plataforma, i18n es/en, tema claro/oscuro.
- **Órdenes de correo (`features/correo`, commit `0123aa3`; IMPLEMENTADO y PROBADO con vitest 339/339, de ellas 8 de cancelar):** `RetenidosPage` muestra el botón «Cancelar orden» solo para SOLICITADA o APROBADA y según el permiso del tipo; `MotivoDialog` exige motivo y evita el doble envío; `correoApi.cancelar` hace `POST /api/correo/ordenes/{id}/cancelar`. NO IMPLEMENTADO: reconciliar desde la interfaz (sin `reconcil` en `features/correo`). NO VALIDADO en navegador. La marca de atascada sí existe desde 2026-11-17 (ver el punto siguiente).
- **Correo retenido, visor y estados (2026-11-17, sin commit; `ESTADO_ACTUAL` §0.S19):** IMPLEMENTADO y PROBADO con vitest 365/365 (`correo.test.tsx`, `lib/htmlSeguro.test.ts`). `RetenidosPage` muestra tarjetas sin scroll horizontal, refresca cada 4 s con algo en curso y cada 20 s en reposo, y pide motivo obligatorio para «Liberar correo». `components/VisorCorreoDialog.tsx` muestra el contenido solo a petición: texto como texto, URLs sin enlace, adjuntos sin descarga y HTML en `iframe sandbox=""` con CSP `default-src 'none'` (saneado por `lib/htmlSeguro.ts`). `lib/faseLiberacion.ts` traduce el estado a fases; `OrdenResponse.entrega` (`ENTREGADO`, `DIFERIDO`, `FALLIDO` o `null`) y `atascada` se muestran en `types.ts`. Endpoints: `POST /api/correo/senales/{id}/contenido`, `GET /api/correo/contenido/{id}`. NO VALIDADO en navegador ni con un correo real.
- **Liberación directa y política de liberación (2026-11-18, sin commit; `ESTADO_ACTUAL` §0.S20; `07_GATEWAY_SMTP.md` §19):** IMPLEMENTADO y PROBADO con vitest 371/371, `tsc` y `eslint` sin errores. `components/PoliticaLiberacionPanel.tsx` (modo DOBLE o DIRECTA y tope; «Cambiar modo» solo con `CORREO_POLITICAS_PUBLICAR`); `pages/RetenidosPage.tsx` (botón «Liberar correo» con aviso directo o doble; fase «Liberando correo…»; aviso «La liberación aún no se completó» cuando el gateway no ha tomado la orden); `lib/faseLiberacion.ts`; `api/correoApi.ts` (`politica`, `fijarPolitica`); i18n es/en. NO VALIDADO en navegador ni con un correo real.
- **Validado**: lo que cubren las pruebas anteriores según sus informes; no se reverificó en esta guía.
- **Diseñado, sin pantalla**: evidencias como módulo propio, alertas, reportes (aparecen solo como "en desarrollo" en el inicio vía `MODULOS_PENDIENTES`).

## 17. Limitaciones

- Sin tiempo real: sondeo de 60 s en señales/notificaciones.
- Sin modo offline ni PWA.
- Endpoints del backend no consumidos por la UI: `PATCH /api/incidentes/{id}`, `PUT /{id}/responsable`, `GET /api/senales/{id}/asociaciones`, `GET /api/incidentes/{id}/senales`, `GET /api/integraciones/fuentes/{id}`, `CredencialFuenteController`, `PUT .../agentes-wazuh/{id}/activo`, `GET /api/admin/roles/{id}`, `/api/ingesta/*` (este último es para colectores, no para la UI).
- Los E2E reales dependen de backend, base `Incidesec_test` y, el del asistente, de un LLM local.
- Los permisos en `permisos.ts` se mantienen a mano en paralelo a `Permisos.java`; una divergencia solo afectaría la UI, no la seguridad.

## 18. Próximos pasos

1. Pantallas de evidencias globales, alertas y reportes (hoy solo "en desarrollo").
2. Edición de incidente y asignación de responsable (endpoints ya existentes en el backend).
3. Sustituir el sondeo por SSE si se requiere inmediatez.
4. Validar accesibilidad y usabilidad con usuarios (Etapa 3 del proyecto) y registrar evidencias reproducibles.
5. Generar los tipos desde el contrato del backend para evitar la sincronización manual de `types.ts` y `PERM`.
