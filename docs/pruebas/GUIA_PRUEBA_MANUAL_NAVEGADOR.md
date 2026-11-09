# Guía de pruebas manuales en el navegador (prototipo de laboratorio)

Estado: **PREPARADA, sin ejecutar** (2026-11-09). Ningún resultado está registrado. Los pasos están en PENDIENTE o BLOQUEADO. Esta guía no es evidencia de validación: un caso pasa a VALIDADO solo con resultado real registrado y criterio académico confirmado (`docs/pruebas/evidencias/PLANTILLA_REGISTRO_EVIDENCIA_ACADEMICA.md`).

## Usuarios de laboratorio

| Usuario | Organización | Permisos (2026-11-09) | Uso en esta guía |
|---|---|---|---|
| `admin@lab-brian-a.example` | A (`lab-brian-a.example`) | ADMIN: 13 permisos; 18 tras O02 | Caso principal |
| `sinpermisos@lab-brian-a.example` | A | Sin permisos (existe en la base) | Acceso denegado (paso 11) |
| `admin@lab-brian-b.example` | B (`lab-brian-b.example`) | ADMIN: 13 permisos; 18 tras O02 | Aislamiento (paso 12) |

La contraseña la escribe la persona **en el formulario del navegador**. No se guarda en archivos, scripts, capturas, Postman ni mensajes.

## Prerrequisitos (comandos exactos)

1. Servidor, PowerShell, desde `backend/`:
   ```powershell
   cd "C:\Users\zapan\OneDrive\Desktop\Taller de grado II\InsideSec\backend"
   .\scripts\iniciar.cmd lab -SoloVerificar     # comprobar sin arrancar; debe mostrar base=Incidesec_test
   .\scripts\iniciar.cmd lab                    # arrancar; sin -Bootstrap
   ```
   Nunca usar `dev` para estas pruebas: `dev` apunta a `incidesec_dev` y el login escribe en esa base.
2. Interfaz, otra terminal, desde `frontend/`:
   ```powershell
   cd "C:\Users\zapan\OneDrive\Desktop\Taller de grado II\InsideSec\frontend"
   pnpm install
   pnpm dev
   ```
   Abrir `http://localhost:5173`. El proxy `/api` apunta a `localhost:8080`.
3. Permisos: los pasos **BLOQUEADO** exigen `ORGANIZACION_CONFIGURAR`, `EVIDENCIAS_LEER` o `EVIDENCIAS_GESTIONAR`, que hoy no tiene el ADMIN de laboratorio. Se desbloquean solo tras ejecutar O02 con autorización final (`docs/pruebas/PROCEDIMIENTO_RESPALDO_Y_PERMISOS_LABORATORIO.md` §6.6) y **cerrar sesión y volver a entrar**.
4. Almacenamiento: el lanzador define `INCIDESEC_LOGO_DIR` e `INCIDESEC_EVIDENCIAS_DIR` bajo `%LOCALAPPDATA%\IncideSec\almacen\`. Comprobado solo en el arranque (2026-11-09).
5. Archivos de prueba propios, fuera del repositorio y sin logotipos reales: un PNG pequeño válido (< 512 KB, ≤ 2048×2048 px), un SVG, un `.txt` renombrado a `.png` y un archivo pequeño para evidencias.
6. Riesgos: los permisos `RIESGOS_*` no se usan en esta guía. El modelo 5×5 **no está cargado** (SQL `backend/sql/riesgos/` R01–R06 sin ejecutar); una evaluación respondería 409 `MODELO_NO_CONFIGURADO`.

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

### 3. Cambiar nombre visible y colores (BLOQUEADO: `ORGANIZACION_CONFIGURAR`)
- Precondición: O02 ejecutado y sesión reiniciada.
- Pasos: cambiar el nombre visible y el color de marca, primero con un color de bajo contraste y después con uno de contraste AA; guardar.
- Resultado esperado: el nombre aparece en la cabecera tras guardar; el color de bajo contraste se rechaza; el de contraste AA se aplica. El idioma y el tema predeterminados de la organización se aplican en la siguiente carga (D60).

### 4. Subir y consultar el logotipo (BLOQUEADO: `ORGANIZACION_CONFIGURAR`; carpeta `INCIDESEC_LOGO_DIR`)
- Precondición: como el paso 3; `INCIDESEC_LOGO_DIR` definido.
- Pasos: subir un PNG válido; intentar subir un SVG y un `.txt` renombrado a `.png`; ver el logotipo en la cabecera.
- Resultado esperado: el PNG se acepta; el SVG y el `.txt` se rechazan con mensaje claro; el logotipo anterior se conserva. La red muestra `GET /api/organizacion/logo` con 200 (lectura para cualquier usuario de la organización, D58).

### 5. Crear un incidente (EJECUTABLE: `INCIDENTES_CREAR`)
- Pasos: crear un incidente con datos de laboratorio.
- Resultado esperado: aparece en el listado con su código `INC-` correlativo.

### 6. Seguimiento: acción y cambio de estado (EJECUTABLE: `INCIDENTES_SEGUIMIENTO`, `INCIDENTES_CAMBIAR_ESTADO`)
- Pasos: registrar una acción de seguimiento; cambiar el estado con una transición válida; intentar una transición no válida.
- Resultado esperado: la acción y el cambio aparecen en el historial. La transición no válida muestra un mensaje traducido (la API responde 409 `TRANSICION_INVALIDA`; la interfaz no muestra texto técnico).

### 7. Subir evidencia (BLOQUEADO: `EVIDENCIAS_GESTIONAR`; carpeta `INCIDESEC_EVIDENCIAS_DIR`)
- Precondición: O02 ejecutado, sesión reiniciada, un incidente abierto.
- Pasos: en el detalle del incidente, adjuntar el archivo pequeño de prueba.
- Resultado esperado: la API responde 201 y la evidencia aparece en la lista con nombre, tamaño y SHA-256. En un incidente cerrado no se admite el alta (409 `INCIDENTE_CERRADO`) y el formulario se oculta.

### 8. Descargar evidencia (BLOQUEADO: `EVIDENCIAS_LEER`)
- Pasos: descargar el archivo desde el panel de evidencias.
- Resultado esperado: se descarga como adjunto. La respuesta incluye la cabecera `X-Evidencia-Sha256` (visible en la pestaña Red, sin copiar tokens).

### 9. Verificación de integridad SHA-256 (BLOQUEADO: depende de los pasos 7 y 8)
- Pasos: leer el mensaje de verificación del panel; después, en PowerShell, `Get-FileHash .\archivo-descargado -Algorithm SHA256` y comparar con el archivo original.
- Resultado esperado: el panel indica que la huella coincide; `Get-FileHash` devuelve el mismo valor que el registrado y que el archivo original.

### 10. Auditoría (EJECUTABLE para incidentes, con `AUDITORIA_LEER`; BLOQUEADO para eventos de evidencias y de organización)
- Pasos: abrir Auditoría y revisar los eventos de los pasos 3 a 8.
- Resultado esperado: aparecen los eventos que correspondan: `CONFIGURACION_ORGANIZACION_ACTUALIZADA`, `LOGO_ORGANIZACION_ACTUALIZADO`, `LOGO_ORGANIZACION_RETIRADO`, `EVIDENCIA_REGISTRADA` y `EVIDENCIA_DESCARGADA`. Los de organización y evidencias solo existirán tras los pasos bloqueados.

### 11. Acceso sin permisos con `sinpermisos@lab-brian-a.example` (EJECUTABLE)
- Pasos: entrar con ese usuario; abrir las pantallas de incidentes, usuarios y roles, y una URL directa de una de ellas.
- Resultado esperado: el menú aparece reducido; las pantallas no muestran datos y el servidor responde 403 cuando se pide un recurso sin permiso.

### 12. Aislamiento entre organizaciones, A frente a B (EJECUTABLE para incidentes, usuarios y auditoría; BLOQUEADO para logotipo y evidencias hasta O02)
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
| 3 | Nombre y colores | BLOQUEADO | | | BLOQUEADO | | |
| 4 | Logotipo | BLOQUEADO | | | BLOQUEADO | | |
| 5 | Crear incidente | EJECUTABLE | | | PENDIENTE | | |
| 6 | Seguimiento y estado | EJECUTABLE | | | PENDIENTE | | |
| 7 | Subir evidencia | BLOQUEADO | | | BLOQUEADO | | |
| 8 | Descargar evidencia | BLOQUEADO | | | BLOQUEADO | | |
| 9 | Verificación SHA-256 | BLOQUEADO | | | BLOQUEADO | | |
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

## Nota sobre riesgos

Esta guía no prueba el módulo de riesgos. `RIESGOS_LEER` y `RIESGOS_EVALUAR` se concederán con O02, pero el modelo 5×5 no está cargado y no hay pantalla de riesgos en la interfaz. Ningún resultado de riesgo debe presentarse como aprobado.
