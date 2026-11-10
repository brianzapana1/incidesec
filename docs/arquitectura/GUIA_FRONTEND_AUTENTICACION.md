# Guía del frontend: autenticación y sesiones

Actualizada: 2026-11-09 · Commit de referencia: `5728ce7` (sesión por cookie HttpOnly y CSRF) · Estado: **implementado y probado con fetch simulado; no validado contra el backend con login exitoso**.

Esta guía complementa `GUIA_COMPLETA_FRONTEND.md` (§9–§11, §17.1). Explica solo cómo se maneja la sesión en el navegador. El lado del servidor (sesión opaca en cookie, CSRF, tabla `sesiones`, inactividad) está en `GUIA_COMPLETA_MODULO_SEGURIDAD.md` §R.

## 1. Idea central

La sesión viaja en la cookie `__Host-incidesec_sid` (HttpOnly, Secure, SameSite=Strict, sin `Domain`). El cuerpo de las respuestas no trae token: `accessToken` llega `null`. JavaScript no puede leer esa cookie, así que el frontend no guarda ningún token en memoria, `localStorage`, `sessionStorage` ni la URL. Las peticiones usan `credentials: 'include'`. Las no seguras reenvían el valor de la cookie `XSRF-TOKEN` en la cabecera `X-XSRF-TOKEN` (doble envío ligado a la sesión). El JWT y la cabecera `Authorization` ya no existen en la aplicación (D99 y D100 en `docs/estado/DECISIONES_TECNICAS.md`; D42 queda superada). El modo Bearer existe solo en laboratorio (perfil `test`, `incidesec.sesion.bearer-habilitado=true` y cabecera `X-Incidesec-Token-Mode: body`); el frontend no lo usa.

## 2. Piezas y responsabilidad

| Pieza | Archivo | Qué hace con la sesión |
|---|---|---|
| Estado de sesión en el cliente | `src/shared/api/http.ts` | Sin token. `sesionHttp` recuerda solo si la sesión está abierta (`abrir`, `cerrar`, `activa`) para decidir si un 401 significa «venció» |
| Cliente HTTP | `src/shared/api/http.ts` | `peticion()` envía la cookie (`credentials: 'include'`); en peticiones no seguras añade `X-XSRF-TOKEN` leído de `XSRF-TOKEN`. No usa `Authorization`. Ante 401 en una petición autenticada con sesión abierta, cierra la sesión local y avisa. Las peticiones `publica` (login y MFA) no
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
2. `authApi.login` envía `POST /api/auth/login` como petición pública (`publica: true`). Si el servidor acepta, fija las cookies `__Host-incidesec_sid` y `XSRF-TOKEN`.
3. Si la respuesta trae `mfaRequerido: true`, `iniciarSesion` devuelve el `desafioId` y se muestra `MfaStep`. Si no, sigue en el paso 4.
4. `abrirSesion` pide `GET /api/auth/me` (con la cookie) y, si responde bien, marca la sesión como abierta (`sesionHttp.abrir`).
5. Si `/me` falla, la sesión no se abre y el error se muestra en el formulario: un login sin perfil no es una sesión usable.
6. Si `/me` responde bien, se guarda `perfil` y se borra la marca de sesión vencida. `LoginPage` navega al destino.

### 3.2 Uso normal

Cada petición de `incidentsApi` (o de otra API autenticada) viaja con la cookie de sesión (`credentials: 'include'`); las no seguras añaden `X-XSRF-TOKEN`. Los permisos vienen del `perfil` (`permisos`), que el backend calcula en `GET /api/auth/me`. Al recargar la página, `AuthProvider` pide `GET /api/auth/me` con la cookie: si la sesión sigue válida, se restaura (comportamiento no comprobado en navegador).

### 3.3 Cierre voluntario

`cerrarSesion`:
1. Llama a `POST /api/auth/logout` (el backend revoca la sesión primero y audita después).
2. En `finally` (siempre, aunque la llamada falle): sesión local cerrada (`sesionHttp.cerrar`), `perfil` a `null`, `queryClient.clear()`, `sesionVencida = false`.
3. `AppLayout` navega a `/login` con `replace`.

### 3.4 Sesión vencida o revocada (401)

1. Cualquier petición autenticada que responde 401 con la sesión abierta hace que `peticion` cierre la sesión local y llame al aviso registrado con `registrarAlVencerSesion`.
2. `AuthProvider` ejecuta `limpiar()` y pone `sesionVencida = true`.
3. `RequireAuth` ve que no hay perfil y redirige a `/login` con `state.desde` (la ruta donde estaba).
4. `LoginPage` muestra "Su sesión venció o fue cerrada. Inicie sesión de nuevo."

Las peticiones **públicas** (login, MFA) no disparan este camino: un 401 de contraseña incorrecta se trata como error del formulario.

## 4. Destino tras el login

`LoginPage` lee `location.state.desde` y acepta solo rutas internas que empiezan por `/`. Rechaza `//`, cualquier `\`, URLs externas, `javascript:` y `/login` (evita bucles y redirecciones abiertas). En otro caso va a `/`. Pruebas: `auth.test.tsx`, bloque "destino posterior al login" (5 casos parametrizados).

## 5. Qué no guarda el navegador

| Dato | Dónde | Por qué |
|---|---|---|
| Token de sesión (opaco) | Solo en la cookie `__Host-incidesec_sid` (HttpOnly, Secure, SameSite=Strict); JavaScript no la lee. En BD solo se guarda su SHA-256 | El navegador la envía y el servidor la valida en cada petición |
| Contraseña | Nunca se guarda (estado del formulario de React Hook Form, que se vacía al cerrar sesión) | Seguridad |
| Perfil y permisos | Memoria (`AuthProvider`) | Se piden de nuevo al iniciar sesión |
| Caché de datos | Memoria (TanStack Query) | Se borra al cerrar o vencer sesión |
| Idioma | `localStorage` `incidesec.lang` | Preferencia, no dato privado |
| Tema | `localStorage` `incidesec.theme` | Preferencia, no dato privado |

Las pruebas `auth.test.tsx` ("no guarda token ni contrasena en localStorage ni sessionStorage") y `prefs.test.tsx` comprueban que no aparecen el token ni la contraseña en ningún almacenamiento.

## 6. Limitaciones

- **Recarga de página:** la sesión se restaura con `GET /api/auth/me` si la cookie sigue válida. Esta restauración **no está comprobada en navegador** (P1 de `PLAN_TRABAJO_PENDIENTE.md`).
- **Sin aviso previo de vencimiento.** La interfaz no conoce el vencimiento de la sesión; se entera con el 401 de la siguiente petición (techo absoluto de 480 minutos y inactividad de 30 minutos en el backend).
- **Sin renovación de sesión.** La sesión no se alarga por la interfaz; la vence el backend por techo o por inactividad.
- **Posible mensaje doble** si `GET /api/auth/me` devuelve 401 justo después del login: lectura del código, no probada (POR VERIFICAR).
- **MFA:** el flujo existe en el frontend, pero el backend lo tiene apagado y no está validado. Solo se probó con `fetch` simulado.

## 7. Cómo verificar

```powershell
# desde frontend/
pnpm test     # incluye auth.test.tsx y prefs.test.tsx
```

Verificación manual recomendada con el backend de laboratorio (`backend\scripts\iniciar.cmd lab`): iniciar sesión con una cuenta de laboratorio, comprobar que la cookie `__Host-incidesec_sid` no aparece en `document.cookie` (es HttpOnly), que `Object.keys(localStorage)` no contiene ningún token, recargar y confirmar que la sesión se restaura con la cookie. **Esta verificación manual no se ha realizado** (PENDIENTE).
