# Guía del frontend: autenticación y sesiones

Fecha: 2026-11-08 · Commit de referencia: `8cca4cc` (los cambios del frontend están sin commit) · Estado: **implementado y probado con fetch simulado; no validado contra el backend con login exitoso**.

Esta guía complementa `GUIA_COMPLETA_FRONTEND.md` (§9–§11, §17.1). Explica solo cómo se maneja la sesión en el navegador. El lado del servidor (JWT, tabla `sesiones`, inactividad) está en `GUIA_COMPLETA_MODULO_SEGURIDAD.md`.

## 1. Idea central

El backend solo acepta `Authorization: Bearer <JWT>` y no usa cookies. Por eso el frontend guarda el token **únicamente en memoria de JavaScript**: no en `localStorage`, `sessionStorage`, cookies ni la URL. Consecuencia: si la página se recarga, la sesión se pierde y hay que volver a iniciarla. Es una decisión consciente (D42 en `docs/estado/DECISIONES_TECNICAS.md`).

## 2. Piezas y responsabilidad

| Pieza | Archivo | Qué hace con la sesión |
|---|---|---|
| Almacén del token | `src/shared/api/http.ts` | Variable privada `token`. Exporta `sesionToken.poner(t)` y `sesionToken.hay()` |
| Cliente HTTP | `src/shared/api/http.ts` | `peticion()` añade `Authorization: Bearer` salvo en peticiones `publica` (login y MFA). Ante 401 en una petición autenticada, borra el token y avisa |
| Aviso de vencimiento | `src/shared/api/http.ts` | `registrarAlVencerSesion(fn)`: `AuthProvider` lo registra al montarse |
| Estado de sesión | `src/features/auth/state/AuthProvider.tsx` | `perfil`, `sesionVencida`, `iniciarSesion`, `completarMfa`, `cerrarSesion`, `tienePermiso` |
| Contrato del estado | `src/features/auth/state/authContext.ts` | `AuthContextValue` y el hook `useAuth()` |
| Llamadas de auth | `src/features/auth/api/authApi.ts` | `login`, `perfil`, `logout`, `verificarMfa`, `reenviarMfa` |
| Guardas de ruta | `src/app/guards.tsx` | `RequireAuth` (sin perfil → `/login`), `RequirePermission` (sin permiso → 403) |
| Pantalla de login | `src/features/auth/pages/LoginPage.tsx` | Calcula el destino tras el login y muestra el aviso de sesión vencida |
| Caché | `src/app/queryClient.ts` y `AuthProvider` | Al cerrar o vencer sesión: `queryClient.clear()` |

## 3. Ciclo de vida

### 3.1 Inicio de sesión

1. `LoginForm` valida con Zod y llama a `iniciarSesion`.
2. `authApi.login` envía `POST /api/auth/login` **sin** Bearer (`publica: true`).
3. Si la respuesta trae `mfaRequerido: true`, `iniciarSesion` devuelve el `desafioId` y se muestra `MfaStep`. Si no, sigue en el paso 4.
4. `abrirSesion` guarda el `accessToken` con `sesionToken.poner` y pide `GET /api/auth/me` (ya con Bearer).
5. Si `/me` falla, el token se borra (`sesionToken.poner(null)`) y el error se muestra en el formulario: un login sin perfil no es una sesión usable.
6. Si `/me` responde bien, se guarda `perfil` y se borra la marca de sesión vencida. `LoginPage` navega al destino.

### 3.2 Uso normal

Cada petición de `incidentsApi` (o de otra API autenticada) añade `Authorization: Bearer <token>` desde la memoria del módulo HTTP. Los permisos vienen del `perfil` (`permisos`), que el backend calcula en `GET /api/auth/me`.

### 3.3 Cierre voluntario

`cerrarSesion`:
1. Llama a `POST /api/auth/logout` (el backend revoca la sesión primero y audita después).
2. En `finally` (siempre, aunque la llamada falle): token a `null`, `perfil` a `null`, `queryClient.clear()`, `sesionVencida = false`.
3. `AppLayout` navega a `/login` con `replace`.

### 3.4 Sesión vencida o revocada (401)

1. Cualquier petición autenticada que responde 401 hace que `peticion` borre el token y llame a `alVencerSesion`.
2. `AuthProvider` ejecuta `limpiar()` y pone `sesionVencida = true`.
3. `RequireAuth` ve que no hay perfil y redirige a `/login` con `state.desde` (la ruta donde estaba).
4. `LoginPage` muestra "Su sesión venció o fue cerrada. Inicie sesión de nuevo."

Las peticiones **públicas** (login, MFA) no disparan este camino: un 401 de contraseña incorrecta se trata como error del formulario.

## 4. Destino tras el login

`LoginPage` lee `location.state.desde` y acepta solo rutas internas que empiezan por `/`. Rechaza `//`, cualquier `\`, URLs externas, `javascript:` y `/login` (evita bucles y redirecciones abiertas). En otro caso va a `/`. Pruebas: `auth.test.tsx`, bloque "destino posterior al login" (5 casos parametrizados).

## 5. Qué no guarda el navegador

| Dato | Dónde | Por qué |
|---|---|---|
| Token JWT | Memoria (`http.ts`) | No accesible tras recargar ni desde otras pestañas |
| Contraseña | Nunca se guarda (estado del formulario de React Hook Form, que se vacía al cerrar sesión) | Seguridad |
| Perfil y permisos | Memoria (`AuthProvider`) | Se piden de nuevo al iniciar sesión |
| Caché de datos | Memoria (TanStack Query) | Se borra al cerrar o vencer sesión |
| Idioma | `localStorage` `incidesec.lang` | Preferencia, no dato privado |
| Tema | `localStorage` `incidesec.theme` | Preferencia, no dato privado |

Las pruebas `auth.test.tsx` ("no guarda token ni contrasena en localStorage ni sessionStorage") y `prefs.test.tsx` comprueban que no aparecen el token ni la contraseña en ningún almacenamiento.

## 6. Limitaciones

- **Recarga de página = sesión perdida.** Hay que volver a iniciar sesión.
- **Sin aviso previo de vencimiento.** La interfaz no conoce el `expiresIn` del login; se entera con el 401 de la siguiente petición (techo 8 h e inactividad 30 min en el backend).
- **Sin renovación de token ni cookies.** Requeriría un cambio de arquitectura en el backend.
- **Posible mensaje doble** si `GET /api/auth/me` devuelve 401 justo después del login: lectura del código, no probada (POR VERIFICAR).
- **MFA:** el flujo existe en el frontend, pero el backend lo tiene apagado y no está validado. Solo se probó con `fetch` simulado.

## 7. Cómo verificar

```powershell
# desde frontend/
pnpm test     # incluye auth.test.tsx y prefs.test.tsx
```

Verificación manual recomendada con el backend de laboratorio (`backend\scripts\iniciar.cmd lab`): iniciar sesión con una cuenta de laboratorio, comprobar que el token no aparece en `localStorage` (consola del navegador: `Object.keys(localStorage)`), recargar y confirmar que se pide iniciar sesión de nuevo. **Esta verificación manual no se ha realizado** (PENDIENTE).
