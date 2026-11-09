# Guía de pruebas manuales en el navegador

Estado: **PREPARADA, sin ejecutar** (2026-11-09). Ningún resultado de esta guía está registrado todavía.

## Prerrequisitos
1. Servidor: `cd backend; .\scripts\iniciar.cmd lab` (base `Incidesec_test`; define `INCIDESEC_LOGO_DIR` e `INCIDESEC_EVIDENCIAS_DIR` fuera del repositorio). Comprobar antes con `.\scripts\iniciar.cmd lab -SoloVerificar`.
2. Interfaz: `cd frontend; pnpm dev` y abrir la URL que indique Vite (el proxy `/api` apunta a `localhost:8080`).
3. Organizaciones de laboratorio `lab-brian-a.example` y `lab-brian-b.example`. Para los casos con permiso `ORGANIZACION_CONFIGURAR` o `RIESGOS_*` hay que haber ejecutado antes `O02` (ver `PROCEDIMIENTO_RESPALDO_Y_PERMISOS_LABORATORIO.md`); si no, esos casos quedan BLOQUEADO.
4. Imágenes de prueba propias (un PNG pequeño válido < 512 KB y ≤ 2048×2048; un SVG; un `.txt` renombrado a `.png`). No usar logotipos reales.
5. La contraseña se escribe solo en el navegador. Nunca en archivos, capturas ni mensajes.

## Cómo capturar respuestas HTTP sin filtrar secretos
Herramientas de desarrollo (F12) → pestaña Red → clic en la petición → pestañas Cabeceras/Respuesta. Copiar solo método, ruta, código y el cuerpo de la respuesta. **No** copiar la cabecera `Authorization` ni el JWT que devuelve `/api/auth/login`; no usar "Copiar como cURL/HAR" (incluyen el token). Si se necesita un HAR, borrar `Authorization` y el cuerpo del login antes de guardarlo.

## Reglas de privacidad de las capturas
Recortar contraseñas, tokens, correos reales y datos privados; usar solo datos de laboratorio; nombrar según `evidencias/README.md`; registrar el SHA-256 y completar `evidencias/PLANTILLA_REGISTRO_EVIDENCIA_ACADEMICA.md`. No subir logotipos ni evidencias reales.

## Casos
Estados iniciales: PENDIENTE (puede ejecutarse), BLOQUEADO (falta un permiso o módulo). Las columnas Resultado, Fecha y Evidencia se llenan al ejecutar.

| ID | Precondición (permiso) | Pasos | Resultado esperado | Estado inicial | Resultado | Fecha | Evidencia |
|---|---|---|---|---|---|---|---|
| AUT-01 | Usuario ADMIN de lab-brian-a | Abrir la app, iniciar sesión con dominio `lab-brian-a.example`, escribiendo la contraseña en el navegador | Entra al panel; el menú muestra solo lo permitido | PENDIENTE | | | |
| AUT-02 | Usuario ADMIN de lab-brian-b | Igual con `lab-brian-b.example` | Entra; ve su propia organización | PENDIENTE | | | |
| ORG-01 | `ORGANIZACION_CONFIGURAR` (la lectura puede variar) | Ir a Configuración de organización | Se muestran nombre visible, colores y logotipo actuales (solo lectura) | BLOQUEADO | | | |
| ORG-02 | `ORGANIZACION_CONFIGURAR` | Cambiar el nombre visible y guardar | Nuevo nombre en cabecera y pantalla; recarga lo conserva | BLOQUEADO | | | |
| ORG-03 | `ORGANIZACION_CONFIGURAR` | Cambiar color primario y secundario con buen contraste, guardar | Se aplican a la interfaz sin recargar | BLOQUEADO | | | |
| ORG-04 | `ORGANIZACION_CONFIGURAR` | Elegir un color primario de bajo contraste (p. ej. amarillo muy claro) | Aviso de contraste insuficiente; el color no se aplica | BLOQUEADO | | | |
| ORG-05 | `ORGANIZACION_CONFIGURAR` | Subir un PNG válido | Se acepta; el logotipo aparece | BLOQUEADO | | | |
| ORG-06 | `ORGANIZACION_CONFIGURAR` | Subir un SVG y luego un `.txt` renombrado a `.png` | Ambos rechazados con mensaje claro; el logotipo anterior se conserva | BLOQUEADO | | | |
| ORG-07 | `ORGANIZACION_CONFIGURAR` | Consultar el logotipo (se carga en la cabecera/pantalla) | Se muestra el logo vigente; la red muestra `GET /api/organizacion/logo` con 200 | BLOQUEADO | | | |
| ORG-08 | `ORGANIZACION_CONFIGURAR` | Subir otro PNG distinto | Reemplaza al anterior | BLOQUEADO | | | |
| ORG-09 | `ORGANIZACION_CONFIGURAR` | Retirar el logotipo y confirmar en el diálogo | Pide confirmación; al aceptar se retira; cancelar no lo retira | BLOQUEADO | | | |
| ORG-10 | A y B con permiso | Configurar nombre/color/logo distintos en A y B; alternar sesiones | Cada una ve solo lo suyo | BLOQUEADO | | | |
| UI-01 | Sesión iniciada | Cambiar ES/EN | Textos cambian sin recargar la página | PENDIENTE | | | |
| UI-02 | Sesión iniciada | Cambiar claro/oscuro y luego idioma; recargar y volver a entrar | Lo elegido por la persona prevalece sobre el idioma/tema por defecto de la organización | PENDIENTE | | | |
| UI-03 | Sesión iniciada con preferencias propias | Cerrar sesión | Se revierten idioma y tema a los valores por defecto (los de la organización si aplica) | PENDIENTE | | | |
| INC-01 | Permiso de lectura de incidentes | Listar incidentes | Lista de la organización propia | PENDIENTE | | | |
| INC-02 | Permiso de creación de incidentes | Crear un incidente | Aparece en la lista | PENDIENTE | | | |
| INC-03 | Permiso de gestión de incidentes | Cambiar el estado de un incidente | Estado actualizado; transición válida | PENDIENTE | | | |
| INC-04 | Permiso de gestión de incidentes | Registrar una acción de seguimiento | La acción aparece en el incidente | PENDIENTE | | | |
| RSK-01 | `RIESGOS_LEER` / `RIESGOS_EVALUAR` | Ver y registrar una evaluación de riesgo; comprobar si el modelo se presenta como aprobado | Riesgo calculado por el backend; un modelo no aprobado no se presenta como aprobado | BLOQUEADO | | | |
| USR-01 | Permiso de usuarios | Ver la lista de usuarios | Solo usuarios de la propia organización | PENDIENTE | | | |
| ROL-01 | Permiso de roles | Ver roles y permisos | Etiquetas amigables (no códigos crudos) | PENDIENTE | | | |
| AUD-01 | Permiso de auditoría | Tras ORG-02..09, abrir Auditoría | Eventos `CONFIGURACION_ORGANIZACION_ACTUALIZADA` y `LOGO_ORGANIZACION_*` visibles | BLOQUEADO | | | |
| MOV-01 | Sesión iniciada | Ancho < 1024 px: abrir menú, pulsar Tab repetidamente, pulsar Escape | Se abre; el foco queda atrapado dentro; Escape lo cierra y el foco vuelve al botón | PENDIENTE | | | |
| BAR-01 | Sesión iniciada | Ancho de escritorio: colapsar y expandir la barra lateral | Se colapsa/expande; los elementos siguen accesibles | PENDIENTE | | | |

## Evidencias de incidentes (BLOQUEADO hasta desplegar el módulo y sus permisos `EVIDENCIAS_*`)

| ID | Precondición | Pasos | Resultado esperado | Estado inicial | Resultado | Fecha | Evidencia |
|---|---|---|---|---|---|---|---|
| EVI-01 | `EVIDENCIAS_GESTIONAR` | Subir un archivo de prueba a un incidente | Se acepta; aparece en la lista | BLOQUEADO | | | |
| EVI-02 | `EVIDENCIAS_LEER` | Listar las evidencias del incidente | Lista con nombre, tamaño y hash | BLOQUEADO | | | |
| EVI-03 | `EVIDENCIAS_LEER` | Descargar la evidencia; calcular `Get-FileHash .\archivo -Algorithm SHA256` | El SHA-256 coincide con el mostrado y con el archivo original | BLOQUEADO | | | |
| EVI-04 | `EVIDENCIAS_GESTIONAR` | Retener o archivar una evidencia | Cambia de estado; no se elimina | BLOQUEADO | | | |
| EVI-05 | Sesión de B, id de evidencia de A | Pedir la evidencia de A estando en B (URL o red) | Respuesta 404 | BLOQUEADO | | | |
