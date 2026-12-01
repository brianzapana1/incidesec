# Frontend de IncideSec

Aplicación web en React 19 + TypeScript + Vite 8 + Tailwind CSS 4, gestionada con pnpm. Consume la API REST de Spring Boot (`backend/`).

Documentación completa: documento privado del autor. Autenticación y sesión: documento privado del autor.

## Estado

Implementado y probado con pruebas unitarias que simulan la API (`pnpm test`) y con pruebas de extremo a extremo en Chromium (Playwright, `pnpm test:e2e`) contra un backend real de laboratorio. No hay pruebas de usabilidad con usuarios.

- Inicio de sesión (dominio, correo y contraseña), con mostrar u ocultar contraseña.
- Diseño con tokens de color, modo claro y oscuro (la opción «Sistema» se retiró de la interfaz).
- Idioma español e inglés sin recargar la página; selectores de idioma y tema en un menú accesible.
- Menú según permisos: barra lateral colapsable en escritorio y cajón en móvil (diálogo modal); páginas 403, 404 y de error.
- Incidentes: listado con filtro y paginación, registro, detalle, cambio de estado e historial de acciones.
- Administración: usuarios, roles y consulta de auditoría, sobre los endpoints `/api/admin` existentes.
- Módulos sin pantalla (riesgos, evidencias, personalización por organización) muestran "Módulo en desarrollo". La personalización solo tiene un contrato propuesto (documento privado del autor §17.6).

## Requisitos

- Node.js y pnpm (la versión mínima de Node no está fijada en el proyecto: POR VERIFICAR).
- Backend de laboratorio en marcha (ver más abajo).

## Comandos

Ejecutar desde `frontend/` (PowerShell):

```powershell
pnpm install          # instala según pnpm-lock.yaml
pnpm dev              # http://localhost:5173 (puerto fijo, strictPort)
pnpm test             # pruebas Vitest (jsdom, fetch simulado)
pnpm test:watch       # pruebas en modo vigilancia
pnpm lint             # ESLint
pnpm build            # tsc -b && vite build (comprueba tipos y genera dist/)
pnpm preview          # sirve dist/ para revisar la compilación
```

## Ejecutar con el backend de laboratorio

1. En `backend/`, arrancar el backend de laboratorio (base `Incidesec_test`):

   ```powershell
   .\scripts\iniciar.cmd lab
   ```

   Los secretos se leen de variables de entorno o del almacén cifrado del script (ver documento privado del autor). No escriba contraseñas en archivos.

2. En `frontend/`, ejecutar `pnpm dev` y abrir `http://localhost:5173`.

Las peticiones a `/api` se reenvían al backend mediante el proxy de Vite. No hace falta cambiar CORS.

**No use el backend `dev` (`incidesec_dev`) para probar acciones que escriben datos:** el inicio de sesión y las altas escriben en esa base.

## Variables de entorno (opcionales, no sensibles)

| Variable | Dónde se usa | Por defecto | Para qué sirve |
|---|---|---|---|
| `VITE_API_PROXY` | `vite.config.ts` (se lee del entorno del proceso) | `http://localhost:8080` | Dirección del backend al que `pnpm dev` reenvía `/api` |
| `VITE_API_URL` | `src/shared/api/http.ts` (se incluye al compilar) | vacío (mismo origen) | Prefijo de la API en la compilación de producción |

No existe archivo `.env` en el repositorio y no debe crearse uno con secretos. Las variables `VITE_*` quedan visibles en el código compilado.

## Sesión (importante)

- El token de sesión vive **solo en memoria** del navegador. No se guarda en `localStorage`, `sessionStorage` ni la URL.
- **Al recargar la página se pierde la sesión:** hay que volver a iniciar sesión.
- Si el servidor rechaza la sesión (401), la aplicación cierra la sesión local y pide iniciar sesión de nuevo.
- Solo se guardan tres preferencias en el navegador: el idioma (`incidesec.lang`), el tema (`incidesec.theme`) y si la barra lateral de escritorio está contraída (`incidesec.sidebar`; decisión D56, excepción a la regla de `CLAUDE.md` pendiente de aprobación).

## Estructura

```
frontend/
├── index.html              script inline que aplica tema e idioma antes del primer render
├── vite.config.ts          alias @, proxy /api y configuración de Vitest
├── src/
│   ├── main.tsx            punto de entrada (router + providers)
│   ├── app/                providers, rutas, guardas, cliente de consultas y layout
│   ├── features/
│   │   ├── auth/           login, MFA, sesión (AuthProvider), esquemas Zod
│   │   ├── shell/          inicio, menú, páginas 403/404/error, módulos en desarrollo
│   │   └── incidents/      listado, registro, detalle, estados y acciones
│   ├── shared/
│   │   ├── api/http.ts     cliente HTTP único (fetch), token en memoria
│   │   ├── lib/            errores traducidos y formato de fechas
│   │   ├── theme/          ThemeProvider (claro y oscuro)
│   │   ├── ui/             Button, Field, Alert, BackButton
│   │   └── components/     selector de idioma y de tema (MenuSelector), logotipo
│   ├── i18n/               español (base), inglés tipado contra el español
│   ├── styles/             tokens de color y estilos globales
│   └── test/               preparación y auxiliares de las pruebas
└── public/favicon.svg
```

## Pruebas

`pnpm test` ejecuta 87 pruebas en 6 archivos según la última ejecución del hito de 2026-11-09 (comunicada; recuento por archivo por verificar): `auth.test.tsx`, `incidents.test.tsx`, `features/admin/admin.test.tsx`, `shared/prefs.test.tsx`, `shared/ui/BackButton.test.tsx` y `shared/lib/errores.test.ts`. Resultados del hito anterior (53 pruebas): documento privado del autor.

`pnpm test` no llama al backend real. Las pruebas de extremo a extremo (`frontend/e2e/`: `humo`, `real`, `mfa-totp`, `perfil`, `plataforma`, `asistente`) exigen un backend en marcha y cuentas creadas por `backend/src/test/java/com/incidesec/backend/e2e/SemillaE2E.java`; sin ellos se omiten. Variables: `INCIDESEC_E2E_URL_BACKEND` (por defecto `http://localhost:8080`), `INCIDESEC_E2E_CUENTAS`, `INCIDESEC_E2E_PASSWORD` y, para MFA, `INCIDESEC_E2E_MAILPIT`. En Windows, `backend\scripts\newman-aislado.ps1 -Totp -Playwright` arranca un backend aislado (base desechable) y ejecuta Playwright; libere antes el puerto 5173.

## Idioma

Los textos están en `src/i18n/locales/es.ts` (idioma base) y `en.ts`. El tipo de `en.ts` se deriva de `es.ts`: si falta una clave en inglés, `pnpm exec tsc -b` falla.

## Tecnologías

React 19, TypeScript, Vite 8, Tailwind CSS 4, React Router 7, TanStack Query 5, React Hook Form, Zod 4, i18next, lucide-react, Vitest 5 con Testing Library. Las fuentes (Schibsted Grotesk y JetBrains Mono) están incluidas localmente.
