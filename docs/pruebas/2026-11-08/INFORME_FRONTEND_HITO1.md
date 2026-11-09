# Informe de pruebas — Frontend, hito 1

Fecha: 2026-11-08 · Repositorio: `main`, commit de referencia `8cca4cc` (los cambios del frontend están **sin commit**) · Carpeta: `frontend/`.

Hito: "frontend: diseño, temas, i18n, login real, layout/rutas protegidas e incidentes".

**Estado al cierre de este informe:** PROBADO de forma automatizada con la API simulada. **No VALIDADO**: no hay ejecución contra el backend real con inicio de sesión exitoso, ni pruebas de usabilidad con usuarios, ni E2E.

---

## 1. Alcance

Pruebas de la aplicación React: inicio de sesión, sesión en memoria, rutas protegidas, menú por permisos, idioma ES/EN, tema claro/oscuro/sistema, listado, registro, detalle, cambio de estado e historial de incidentes, y funciones de tratamiento de errores.

Fuera de alcance de este hito: backend (sin cambios en este hito; sus pruebas constan en `docs/pruebas/2026-11-08/INFORME_CIERRE_RIESGOS.md`), Postman (sin endpoints nuevos), pruebas E2E, usabilidad y compatibilidad de navegadores.

## 2. Entorno

- Sistema operativo: Windows 11 Pro (10.0.26200).
- Ejecución: PowerShell desde `frontend/`.
- Versiones de herramientas: las declaradas en `frontend/package.json` (Vitest ^5.1.0, Vite ^8.3.5, TypeScript ~6.0.3, React ^19.3.1). Las versiones instaladas están fijadas en `pnpm-lock.yaml`. Versión de Node.js y pnpm instaladas: POR VERIFICAR (no se registraron).
- Entorno de pruebas: jsdom con `fetch` sustituido por `simularApi` (`src/test/helpers.tsx`). **Ninguna prueba llama al servidor.**

## 3. Resultados

| Comando | Resultado | Ejecutado por |
|---|---|---|
| `pnpm test` (`vitest run`) | **53 pruebas en 4 archivos: 53 pasan, 0 fallos** | Agente principal, una ejecución tras las últimas correcciones |
| `pnpm exec tsc -b` | Sin errores (incluye la comprobación de paridad ES/EN por tipo) | Agente principal |
| `pnpm exec eslint .` | Sin problemas | Agente principal |
| `pnpm build` (`tsc -b && vite build`) | Correcto. JS **578.6 kB** (**179.9 kB** gzip). Aviso de fragmento mayor de 500 kB (sin *code splitting*) | Agente principal |

Historial: tres corridas consecutivas de Vitest, anteriores a las últimas correcciones, ejecutaron **42 pruebas** con el mismo resultado (todas pasan). La cifra vigente es **53**, ejecutada una vez tras las últimas correcciones. La estabilidad de la cifra de 53 **no se ha confirmado todavía con varias corridas**: pendiente.

### 3.1 Pruebas por archivo (recuento de la fuente)

| Archivo | Nº | Qué cubre |
|---|---|---|
| `src/features/auth/auth.test.tsx` | 27 | Login con el contrato real (cuerpo y cabecera Bearer); no guarda token ni contraseña en almacenamiento; 401 con correlación; 400, 403, 500 (parametrizado, 3 casos); 429 con `Retry-After`; error de red; validación antes de llamar; MFA (`mfaRequerido`, verificación); reenvío 202 sin cuerpo; teclado; destino seguro (5 casos parametrizados); 404 en login; botón deshabilitado durante el envío; menú por permisos; menú móvil con Escape; 403 y 404; módulos "en desarrollo" sin tablas; logout (con y sin fallo de red); 401 en petición autenticada |
| `src/features/incidents/incidents.test.tsx` | 14 | Listado con datos de la API; estado vacío; filtro enviado a la API y reintento tras 500; oculta crear sin permiso; validación de registro y redirección al detalle; 403 sin permiso de creación; historial real y cambio de estado con refresco; motivo obligatorio al cerrar y rechazo 409; registro de acción y vaciado del campo; id codificado (`..%2F..%2Fadmin`); aviso de historial truncado; sin botones de edición sin permiso; 404 de otra organización; fechas según el idioma |
| `src/shared/prefs.test.tsx` | 7 | Cambio de idioma sin recarga ni HTTP y con formularios intactos; errores de validación traducidos; persistencia solo de la preferencia de idioma; almacenamiento bloqueado; tema claro/oscuro persistido; "sistema" según `prefers-color-scheme`; restauración al iniciar |
| `src/shared/lib/errores.test.ts` | 5 | Texto traducido por código (no el del servidor) con referencia; 429 sin `Retry-After`; 5xx y 4xx desconocidos; red caída; espejo de transiciones y estados finales |
| **Total** | **53** | |

### 3.2 Verificación del contrato con el backend (comprobación manual, no es prueba automatizada)

Comunicada por el agente principal, realizada con `curl` a través del proxy de Vite contra el backend de laboratorio (`Incidesec_test`):

| Petición | Respuesta obtenida |
|---|---|
| `POST /api/auth/login` con dominio inexistente | 401 `CREDENCIALES_INVALIDAS` |
| `POST /api/auth/login` con cuerpo inválido | 400 `VALIDACION_FALLIDA` |
| `GET /api/incidentes` sin token | 401 `NO_AUTENTICADO` |

No se guardó la salida en el repositorio. **No se ejecutó un login exitoso** porque no se dispone de las contraseñas de los administradores de laboratorio y no se crearon usuarios ni se cambiaron credenciales.

## 4. Reproducción

```powershell
cd "C:\Users\zapan\OneDrive\Desktop\Taller de grado II\InsideSec\frontend"
pnpm install
pnpm test
pnpm exec tsc -b
pnpm exec eslint .
pnpm build
```

Para la comprobación de contrato, con el backend de laboratorio en marcha (`backend\scripts\iniciar.cmd lab`) y `pnpm dev` activo:

```powershell
curl.exe -s -o NUL -w "%{http_code}" -X POST http://localhost:5173/api/auth/login -H "Content-Type: application/json" -d "{\"dominio\":\"no-existe.example\",\"correo\":\"x@no-existe.example\",\"password\":\"x\"}"
```

No incluya contraseñas reales en comandos ni en capturas. El procedimiento de login exitoso queda pendiente (ver §7).

## 5. Hallazgos de la auditoría (solo lectura, 2026-11-08)

- Sin hallazgos bloqueantes.
- Corregidos en este hito: respuesta 202 sin cuerpo en `http.ts`; aviso de historial truncado; contraste del texto del panel de login; ítem activo del menú; bordes de controles (≥ 3:1); claves i18n de los códigos de error del backend; codificación del id en la URL; `errorElement` en las rutas; y otros de la lista del auditor.
- Pendientes: versiones de dependencias sin contrastar (B1), doble fuente de la máquina de estados (B2), contraste del botón primario en hover (B7, estimado a mano), colores fijos en el panel de login (B8), sin CSP (B9), `Retry-After` no expuesto en CORS (B10), `MfaStep` llama a la API directamente (B11), claves i18n sin uso (B13), pérdida de datos en un 401 a mitad de formulario (B14). Detalle en `docs/arquitectura/GUIA_COMPLETA_FRONTEND.md` §21.

## 6. Qué no se ha probado

| Aspecto | Motivo |
|---|---|
| Inicio de sesión exitoso contra el backend real | No se dispone de credenciales de laboratorio verificadas por el agente; no se crearon usuarios |
| Listado, registro, estado y acciones de incidentes contra el backend real | Requiere cuenta con permisos `INCIDENTES_*` (re-bootstrap pendiente de autorización) |
| Pruebas E2E (Playwright no instalado) | Pendiente |
| Capturas de pantalla | No generadas |
| Usabilidad con usuarios de PYMES (Etapa 3) | Pendiente; no hay usuarios ni guion |
| Compatibilidad de navegadores y anchos de pantalla reales | No se ejecutó |
| Contraste y accesibilidad automatizadas (axe) | Contraste calculado a mano por el auditor; sin herramienta |
| Paridad ES/EN en ejecución | Solo comprobada por tipo (`tsc`) |
| Cobertura de código | No medida |
| MFA contra backend | El backend lo tiene apagado; solo con `fetch` simulado |
| Estabilidad de las 53 pruebas con varias corridas | Una ejecución registrada |
| Sesión tras recarga de página | Comportamiento esperado y documentado (sin persistencia del token); no hay prueba de recarga real |

## 7. Limitaciones

- Las pruebas usan `fetch` simulado: validan el comportamiento de la interfaz frente al contrato escrito, no el contrato real del servidor.
- No hay prueba automatizada de coincidencia entre la máquina de estados del frontend y la del backend (B2).
- El login exitoso y el uso real con datos no están comprobados: la pantalla de inicio con datos reales depende de esa comprobación.

## 8. Evidencia y reproducibilidad

- Los comandos de §4 reproducen las cifras. La salida de consola no se guardó como fichero: se recomienda guardarla con `pnpm test *> docs\pruebas\2026-11-08\frontend-vitest.txt` en una corrida posterior, sin incluir variables de entorno ni secretos.
- Código de pruebas: `frontend/src/features/auth/auth.test.tsx`, `frontend/src/features/incidents/incidents.test.tsx`, `frontend/src/shared/prefs.test.tsx`, `frontend/src/shared/lib/errores.test.ts`, auxiliares en `frontend/src/test/`.

## 9. Conclusión

- **PROBADO (automatizado, API simulada):** interfaz de login, sesión en memoria, rutas protegidas, menú por permisos, idioma, tema, listado, registro, detalle, cambio de estado, historial y tratamiento de errores. 53 pruebas pasan. Tipos, lint y build sin errores.
- **No VALIDADO:** falta la comprobación contra el backend real con inicio de sesión exitoso, las pruebas de usabilidad con usuarios y las pruebas E2E.
- Ningún dato de este informe proviene de una prueba de rendimiento, de usabilidad ni de compatibilidad.

## 10. Próximos pasos

1. Comprobar un inicio de sesión exitoso con una cuenta de laboratorio y registrar el resultado (sin contraseñas).
2. Repetir `pnpm test` dos o tres veces y guardar la salida en esta carpeta.
3. Autorizar el re-bootstrap y probar el módulo de incidentes con la interfaz.
4. Diseñar y ejecutar las pruebas de usabilidad con usuarios (Etapa 3).
5. Valorar una prueba E2E del flujo login → incidente → cambio de estado.
