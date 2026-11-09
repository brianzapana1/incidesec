# Guía de pruebas manuales en el navegador (prototipo de laboratorio)

Estado: **PREPARADA, sin ejecutar** (2026-11-09). Ningún resultado está registrado. O02 se **ejecutó** el 2026-11-09 (`docs/pruebas/PROCEDIMIENTO_RESPALDO_Y_PERMISOS_LABORATORIO.md` §8): los pasos que estaban BLOQUEADOS por permisos de los ADMIN A y B pasan a PENDIENTE. Los pasos siguen en PENDIENTE hasta registrar resultado real. Esta guía no es evidencia de validación: un caso pasa a VALIDADO solo con resultado real registrado y criterio académico confirmado (`docs/pruebas/evidencias/PLANTILLA_REGISTRO_EVIDENCIA_ACADEMICA.md`).

## Usuarios de laboratorio

| Usuario | Organización | Permisos (2026-11-09) | Uso en esta guía |
|---|---|---|---|
| `admin@lab-brian-a.example` | A (`lab-brian-a.example`) | ADMIN: 18 permisos (O02 ejecutado el 2026-11-09; antes 13) | Caso principal |
| `sinpermisos@lab-brian-a.example` | A | **ANALISTA: 10 permisos** (no es un usuario sin permisos; ver nota) | Permisos limitados (paso 11) |
| `admin@lab-brian-b.example` | B (`lab-brian-b.example`) | ADMIN: 18 permisos (O02 ejecutado el 2026-11-09; antes 13) | Aislamiento (paso 12) |

Nota sobre `sinpermisos@lab-brian-a.example`: tiene ANALISTA (`INCIDENTES_*` parciales, `ROLES_LEER`, `ROLES_ASIGNAR`, `USUARIOS_LEER`, `USUARIOS_CREAR`). No tiene `RIESGOS_*`, `EVIDENCIAS_*`, `ORGANIZACION_CONFIGURAR`, `AUDITORIA_LEER`, `ROLES_GESTIONAR` ni `USUARIOS_EDITAR`. Sirve para probar la segregación, pero **no** para probar un usuario sin permisos. Para ese caso hace falta un usuario adicional creado por la API administrativa, con contraseña escrita por la persona; no existe todavía.

La contraseña la escribe la persona **en el formulario del navegador**. No se guarda en archivos, scripts, capturas, Postman ni mensajes.

## Prerrequisitos (comandos exactos)

1. Servidor, PowerShell, desde `backend/`:
   ```powershell
   cd "C:\Users\zapan\OneDrive\Desktop\Taller de grado II\InsideSec\backend"
   .\scripts\iniciar.cmd lab -SoloVerificar     # comprobar sin arrancar; debe mostrar base=Incidesec_test
   .\scripts\iniciar.cmd lab                    # arrancar; sin -Bootstrap
   # Espere a «Servidor DISPONIBLE»: solo aparece tras confirmar que IncideSec responde.
   # Si el lanzador termina, lea el mensaje y los logs de %TEMP% (docs/arquitectura/GUIA_ARRANQUE_LOCAL.md §3.14).
   ```
   Nunca usar `dev` para estas pruebas: `dev` apunta a `incidesec_dev` y el login escribe en esa base.
2. Interfaz, otra terminal, desde `frontend/`:
   ```powershell
   cd "C:\Users\zapan\OneDrive\Desktop\Taller de grado II\InsideSec\frontend"
   pnpm install
   pnpm dev
   ```
   Abrir `http://localhost:5173`. El proxy `/api` apunta a `localhost:8080`.
3. Permisos: O02 ya concedió al ADMIN de A y de B los 5 permisos nuevos (2026-11-09; `PROCEDIMIENTO…` §8). Para que el navegador los use, **cerrar sesión y volver a entrar**, o esperar la relectura automática del perfil (la interfaz relee `/api/auth/me` al cambiar de pestaña, cada 120 s y tras una mutación; no hay aviso visible). Si el servidor no se ha reiniciado desde `d3a5244`, la auditoría de cambios de roles no tendrá detalle.
4. Almacenamiento: el lanzador define `INCIDESEC_LOGO_DIR` e `INCIDESEC_EVIDENCIAS_DIR` bajo `%LOCALAPPDATA%\IncideSec\almacen\`. Comprobado solo en el arranque (2026-11-09).
5. Archivos de prueba propios, fuera del repositorio y sin logotipos reales: un PNG pequeño válido (< 512 KB, ≤ 2048×2048 px), un SVG, un `.txt` renombrado a `.png` y un archivo pequeño para evidencias.
6. Riesgos: los ADMIN de A y B tienen ya `RIESGOS_LEER` y `RIESGOS_EVALUAR`. El modelo 5×5 **no está cargado** (SQL `backend/sql/riesgos/` R01–R06 sin ejecutar): la pantalla de riesgos debe mostrar el mensaje «No hay un modelo de riesgo configurado para esta organización» y ninguna evaluación se presenta como aprobada.

## Respuestas HTTP y capturas sin secretos

Herramientas de desarrollo (F12) → pestaña Red → clic en la petición → Cabeceras y Respuesta. Copiar solo método, ruta, código y cuerpo sin datos privados. **No** copiar la cabecera `Authorization`, el JWT que devuelve `/api/auth/login`, ni usar «Copiar como cURL» o HAR (incluyen el token). Si se guarda un HAR, borrar antes `Authorization` y el cuerpo del login.

Recortar contraseñas, tokens, correos reales y datos privados. Nombrar las capturas según `docs/pruebas/evidencias/README.md` y registrar el SHA-256 de cada una. No subir logotipos ni evidencias reales.

## Pasos de prueba (15)

Estado inicial: **EJECUTABLE** (el permiso ya existe) o **BLOQUEADO** (falta un permiso o la carpeta de almacenamiento). Al ejecutar, se completan «Resultado obtenido», «Evidencia», «Estado», «Fecha» y «Ejecutor» en el registro del final.

### 1. Login de `admin@lab-brian-a.example` (EJECUTABLE)
- Precondición: servidor y frontend en marcha; sin sesión.
- Pasos: abrir `http://localhost:5173`; escribir correo y contraseña en el formulario; entrar.
- Resultado esperado: entra al panel; el menú muestra las secciones del ADMIN.

### 2. Consulta de la organización, solo lectura (EJECUTABLE)
- Precondición: sesión de `admin@lab-brian-a.example`.
- Pasos: abrir «Organización».
- Resultado esperado: se muestran nombre visible, colores y logotipo vigentes. Como la organización no tiene fila en `configuracion_organizacion`, aparecen los valores de la plataforma. La lectura no exige permiso (D58); sin `ORGANIZACION_CONFIGURAR` la pantalla queda en solo lectura.

### 3. Cambiar nombre visible y colores (PENDIENTE: `ORGANIZACION_CONFIGURAR` concedido por O02)
- Precondición: O02 ejecutado y sesión reiniciada.
- Pasos: cambiar el nombre visible y el color de marca, primero con un color de bajo contraste y después con uno de contraste AA; guardar.
- Resultado esperado: el nombre aparece en la cabecera tras guardar; el color de bajo contraste se rechaza; el de contraste AA se aplica. El idioma y el tema predeterminados de la organización se aplican en la siguiente carga (D60).

### 4. Subir y consultar el logotipo (PENDIENTE: `ORGANIZACION_CONFIGURAR`; carpeta `INCIDESEC_LOGO_DIR`)
- Precondición: como el paso 3; `INCIDESEC_LOGO_DIR` definido.
- Pasos: subir un PNG válido; intentar subir un SVG y un `.txt` renombrado a `.png`; ver el logotipo en la cabecera.
- Resultado esperado: el PNG se acepta; el SVG y el `.txt` se rechazan con mensaje claro; el logotipo anterior se conserva. La red muestra `GET /api/organizacion/logo` con 200 (lectura para cualquier usuario de la organización, D58).

### 5. Crear un incidente (EJECUTABLE: `INCIDENTES_CREAR`)
- Pasos: crear un incidente con datos de laboratorio.
- Resultado esperado: aparece en el listado con su código `INC-` correlativo.

### 6. Seguimiento: acción y cambio de estado (EJECUTABLE: `INCIDENTES_SEGUIMIENTO`, `INCIDENTES_CAMBIAR_ESTADO`)
- Pasos: registrar una acción de seguimiento; cambiar el estado con una transición válida; intentar una transición no válida.
- Resultado esperado: la acción y el cambio aparecen en el historial. La transición no válida muestra un mensaje traducido (la API responde 409 `TRANSICION_INVALIDA`; la interfaz no muestra texto técnico).

### 7. Subir evidencia (PENDIENTE: `EVIDENCIAS_GESTIONAR` concedido por O02; carpeta `INCIDESEC_EVIDENCIAS_DIR`)
- Precondición: O02 ejecutado, sesión reiniciada, un incidente abierto.
- Pasos: en el detalle del incidente, adjuntar el archivo pequeño de prueba.
- Resultado esperado: la API responde 201 y la evidencia aparece en la lista con nombre, tamaño y SHA-256. En un incidente cerrado no se admite el alta (409 `INCIDENTE_CERRADO`) y el formulario se oculta.

### 8. Descargar evidencia (PENDIENTE: `EVIDENCIAS_LEER` concedido por O02)
- Pasos: descargar el archivo desde el panel de evidencias.
- Resultado esperado: se descarga como adjunto. La respuesta incluye la cabecera `X-Evidencia-Sha256` (visible en la pestaña Red, sin copiar tokens).

### 9. Verificación de integridad SHA-256 (PENDIENTE: depende de los pasos 7 y 8)
- Pasos: leer el mensaje de verificación del panel; después, en PowerShell, `Get-FileHash .\archivo-descargado -Algorithm SHA256` y comparar con el archivo original.
- Resultado esperado: el panel indica que la huella coincide; `Get-FileHash` devuelve el mismo valor que el registrado y que el archivo original.

### 10. Auditoría (EJECUTABLE para incidentes, con `AUDITORIA_LEER`; PENDIENTE para eventos de evidencias y de organización, tras los pasos 3 a 9)
- Pasos: abrir Auditoría y revisar los eventos de los pasos 3 a 8.
- Resultado esperado: aparecen los eventos que correspondan: `CONFIGURACION_ORGANIZACION_ACTUALIZADA`, `LOGO_ORGANIZACION_ACTUALIZADO`, `LOGO_ORGANIZACION_RETIRADO`, `EVIDENCIA_REGISTRADA` y `EVIDENCIA_DESCARGADA`. Los de organización y evidencias solo existirán tras los pasos bloqueados.

### 11. Permisos limitados con `sinpermisos@lab-brian-a.example` (ANALISTA; EJECUTABLE)
- Pasos: entrar con ese usuario; comprobar que el menú no muestra Riesgos, Auditoría ni las acciones de evidencias u organización; abrir por URL directa `/riesgos`, `/auditoria` y `/organizacion` (edición).
- Resultado esperado: las opciones no permitidas están ocultas; las rutas sin permiso muestran 403 sin cambiar la URL y sin llamar a la API; la pantalla de Organización queda en solo lectura.
- Límite: este usuario tiene 10 permisos, no cero. Un caso sin permisos requiere un usuario nuevo creado por la API (autorización del usuario).

### 12. Aislamiento entre organizaciones, A frente a B (EJECUTABLE para incidentes, usuarios y auditoría; PENDIENTE para logotipo y evidencias, con O02 ya ejecutado)
- Pasos: con A, anotar la URL de un incidente creado; cerrar sesión; entrar con `admin@lab-brian-b.example`; abrir esa URL. Repetir con el listado de usuarios.
- Resultado esperado: B recibe 404 para el incidente de A y su listado de usuarios no incluye a los de A. Para logotipo y evidencias (`GET .../evidencias/{id}` de A pedida desde B) el resultado esperado es 404, tras O02.

### 13. Cambio de idioma ES/EN (EJECUTABLE)
- Pasos: cambiar el idioma desde el menú del encabezado en varias pantallas, con un formulario a medio rellenar.
- Resultado esperado: los textos cambian al instante, sin recargar la página ni perder los datos del formulario.

### 14. Tema claro y oscuro (EJECUTABLE)
- Pasos: cambiar el tema desde el menú del encabezado.
- Resultado esperado: el cambio es inmediato, sin recarga, y el texto sigue siendo legible.

### 15. Cierre de sesión (EJECUTABLE)
- Pasos: cerrar sesión; intentar volver atrás a una pantalla protegida.
- Resultado esperado: vuelve al login y la pantalla protegida no muestra datos. Recargar la página también pierde la sesión (decisión D42, limitación conocida).

## Registro de ejecución (rellenar al ejecutar; Estado: PENDIENTE, APROBADO, FALLIDO o BLOQUEADO)

| Paso | Caso | Estado inicial | Resultado obtenido | Evidencia (ruta, sin datos privados) | Estado | Fecha | Ejecutor |
|---|---|---|---|---|---|---|---|
| 1 | Login A | EJECUTABLE | | | PENDIENTE | | |
| 2 | Consulta de organización | EJECUTABLE | | | PENDIENTE | | |
| 3 | Nombre y colores | PENDIENTE tras O02 | | | PENDIENTE | | |
| 4 | Logotipo | PENDIENTE tras O02 | | | PENDIENTE | | |
| 5 | Crear incidente | EJECUTABLE | | | PENDIENTE | | |
| 6 | Seguimiento y estado | EJECUTABLE | | | PENDIENTE | | |
| 7 | Subir evidencia | PENDIENTE tras O02 | | | PENDIENTE | | |
| 8 | Descargar evidencia | PENDIENTE tras O02 | | | PENDIENTE | | |
| 9 | Verificación SHA-256 | PENDIENTE tras O02 | | | PENDIENTE | | |
| 10 | Auditoría | EJECUTABLE parcial | | | PENDIENTE | | |
| 11 | Acceso sin permisos | EJECUTABLE | | | PENDIENTE | | |
| 12 | Aislamiento A frente a B | EJECUTABLE parcial | | | PENDIENTE | | |
| 13 | Idioma ES/EN | EJECUTABLE | | | PENDIENTE | | |
| 14 | Tema claro/oscuro | EJECUTABLE | | | PENDIENTE | | |
| 15 | Cierre de sesión | EJECUTABLE | | | PENDIENTE | | |

## Casos adicionales (sin paso asignado; PENDIENTE)

- **MOV-01:** ancho menor de 1024 px; abrir el menú móvil, recorrerlo con Tab y cerrarlo con Escape. Esperado: el foco queda dentro del diálogo y vuelve al botón al cerrar.
- **BAR-01:** ancho de escritorio; colapsar y expandir la barra lateral. Esperado: los enlaces siguen accesibles con la barra contraída.
- **ROL-01:** Roles. Esperado: los permisos aparecen con etiquetas legibles, no con códigos crudos.
- **USR-01:** Usuarios. Esperado: solo aparecen usuarios de la propia organización.

## Recorrido RBAC y riesgos (2026-11-09; PENDIENTE)

Pasos nuevos tras O02 y la pantalla de riesgos. Cada paso se ejecuta solo con la persona delante del navegador; no se registran resultados sin ejecutarlos.

- **R1. Login A** (`admin@lab-brian-a.example`). Resultado esperado: el menú muestra Incidentes, Riesgos, Usuarios, Roles, Auditoría y Organización.
- **R2. Permisos efectivos.** Abrir Roles y revisar el rol ADMIN (solo lectura: el rol ADMIN está protegido y la API no lo modifica). Resultado esperado: los permisos de Riesgos, Evidencias y Organización aparecen como asignables y no con la nota «no puede delegarlo».
- **R3. Organización (editar marca).** Cambiar el nombre visible o un color AA y guardar (es el paso 3 de la guía). Resultado esperado: se guarda y la cabecera se actualiza.
- **R4. Evidencias.** Subir un archivo de prueba pequeño, descargarlo y comparar el SHA-256 con `Get-FileHash` (pasos 7 a 9). Resultado esperado: la huella coincide.
- **R5. Riesgos (modelo no configurado).** Abrir Riesgos. Resultado esperado: un mensaje claro «No hay un modelo de riesgo configurado para esta organización» (409 `MODELO_NO_CONFIGURADO`); la pantalla no presenta ningún nivel como aprobado.
- **R6. Crear un rol de laboratorio limitado** (`LAB_LECTOR` con `EVIDENCIAS_LEER` y `RIESGOS_LEER`). **Solo si la persona lo decide**, y sin modificar el rol ADMIN ni los roles de otros usuarios. Resultado esperado: el rol aparece con etiquetas legibles y en la auditoría de roles se ve el detalle de los permisos añadidos.
- **R7. Asignar el rol a un usuario de prueba.** Solo si la persona crea antes ese usuario de prueba con la API y decide asignarle el rol. Resultado esperado: el usuario ve solo las secciones de ese rol tras releer el perfil o entrar de nuevo.
- **R8. Login B** (`admin@lab-brian-b.example`). Resultado esperado: no aparece ningún dato de A (incidente, usuario o evidencia; 404 para recursos de A).
- **R9. Permisos limitados** (`sinpermisos@lab-brian-a.example`, ANALISTA; paso 11). Resultado esperado: sin Riesgos ni Auditoría en el menú; rutas por URL denegadas sin llamada a la API.
- **R10. Cierre de sesión** (paso 15).

Registro del recorrido RBAC:

| Paso | Caso | Estado inicial | Resultado obtenido | Evidencia (ruta, sin datos privados) | Estado | Fecha | Ejecutor |
|---|---|---|---|---|---|---|---|
| R1 | Login A y menú | PENDIENTE | | | PENDIENTE | | |
| R2 | Permisos efectivos en Roles | PENDIENTE | | | PENDIENTE | | |
| R3 | Organización (marca) | PENDIENTE | | | PENDIENTE | | |
| R4 | Evidencias y SHA-256 | PENDIENTE | | | PENDIENTE | | |
| R5 | Riesgos sin modelo | PENDIENTE | | | PENDIENTE | | |
| R6 | Rol LAB_LECTOR (solo si la persona lo decide) | PENDIENTE | | | PENDIENTE | | |
| R7 | Asignación a usuario de prueba (solo si se crea) | PENDIENTE | | | PENDIENTE | | |
| R8 | Login B y aislamiento | PENDIENTE | | | PENDIENTE | | |
| R9 | Permisos limitados (ANALISTA) | PENDIENTE | | | PENDIENTE | | |
| R10 | Cierre de sesión | PENDIENTE | | | PENDIENTE | | |

## Nota sobre riesgos

Esta guía prueba la pantalla de riesgos solo en el recorrido R5. `RIESGOS_LEER` y `RIESGOS_EVALUAR` ya están concedidos a los ADMIN de A y B (O02). El modelo 5×5 **no está cargado** (R01–R06 sin ejecutar), así que no hay evaluación real que validar. Ningún resultado de riesgo debe presentarse como aprobado. Las pruebas automatizadas de la pantalla (`riesgos.test.tsx`) usan `fetch` simulado y no sustituyen a este recorrido.
