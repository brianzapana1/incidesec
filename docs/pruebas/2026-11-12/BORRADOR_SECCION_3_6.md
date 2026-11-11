# Borrador — 3.6 Validación y pruebas del sistema

> Borrador para adaptar al documento Word. Las cifras provienen de corridas reales del 2026-11-11 sobre el commit `9101f21` (`RESUMEN_RESULTADOS.md`). Los números de tabla y figura («Tabla N», «Figura N») se asignan en el Word.

La validación de IncideSec se organizó en cuatro niveles: pruebas unitarias, de integración, de regresión y de usabilidad.
- **Entorno:** un laboratorio local con una base PostgreSQL exclusiva para pruebas (`Incidesec_test`), aislada de la base de desarrollo. Antes de escribir cualquier dato, unas guardas de software verifican el nombre exacto de la base efectiva.
- **Datos:** todos los datos de prueba son sintéticos. Cada prueba de integración crea sus propias organizaciones con dominios `it-*.example`.

## 3.6.1 Pruebas unitarias
Las pruebas unitarias verifican cada componente de forma aislada, sustituyendo sus dependencias (repositorios, correo, reloj) por objetos simulados (Mockito en Java, entornos simulados en Vitest). De este modo se comprueban las reglas de negocio y de seguridad sin base de datos ni red.

| Suite | Herramienta | Pruebas | Resultado |
|---|---|---|---|
| Backend (Spring Boot) | JUnit 5 + Mockito (Maven Surefire) | 295 en 49 clases | 295 exitosas, 0 fallidas |
| Frontend (React) | Vitest + Testing Library | 283 en 19 archivos | 283 exitosas, 0 fallidas |
| Módulo de IA (Python) | pytest | 101 | 101 exitosas, 0 fallidas |

**Casos representativos:**
- **Autenticación:** una contraseña incorrecta produce un error genérico y auditado, y un usuario inexistente consume el mismo costo de comparación BCrypt, lo que evita la enumeración de cuentas.
- **Fuerza bruta:** el limitador bloquea una cuenta atacada desde muchas direcciones IP.
- **CSRF:** se rechazan las peticiones de modificación sin `Origin` ni `Referer`.
- **Riesgo:** la puntuación es el producto probabilidad × impacto y el nivel proviene de la celda del modelo 5×5. Sin un modelo vigente, el sistema responde 409 en lugar de inventar un nivel.
- **Incidentes:** se rechazan las transiciones de estado no permitidas.
- **MFA:** el algoritmo TOTP reproduce los vectores oficiales del RFC 6238 y no acepta un código ya utilizado.
- **IA:** el cliente solo se comunica con la interfaz local (127.0.0.1) y nace deshabilitado. Rechazar o modificar una sugerencia exige un motivo, lo que garantiza la supervisión humana.

(Figuras: CAP-U1 a CAP-U8.)

## 3.6.2 Pruebas de integración
Las pruebas de integración levantan el contexto completo de Spring Boot (seguridad, controladores, servicios y persistencia JPA) contra PostgreSQL. Verifican que las capas cooperan correctamente.

**Resultado:** 336 pruebas en 37 clases, todas exitosas (Maven Failsafe, perfil `integracion`).

**Escenarios cubiertos:**
- login con almacenamiento exclusivo del hash del token de sesión;
- cookies de sesión `HttpOnly` y `SameSite` comprobadas sobre un servidor HTTP real, con CSRF obligatorio;
- registro de incidentes con código correlativo, historial y auditoría;
- matriz de riesgo 5×5;
- evidencias con huella SHA-256;
- MFA TOTP sin emisión de sesión antes del segundo factor;
- **aislamiento entre organizaciones**: un recurso de otra organización responde 404.

**Integración con el servicio Python:**
- `IaIT` usa un servicio simulado.
- `IaPythonRealIT` levanta el proceso FastAPI real en la interfaz local, con token compartido. Recorre clasificación, similares, resumen y asistente, y la caída del proceso. Usa un modelo de ensayo **sintético**, por lo que sus predicciones no tienen valor científico.

**Otras verificaciones complementarias:**
- 14 flujos de extremo a extremo en un navegador real (Playwright con Chromium) contra el backend de laboratorio, todos exitosos;
- un subconjunto de la colección Postman ejecutado con Newman;
- una prueba de carga acotada de solo lectura: 3.200 peticiones sin errores.

**Alcance:**
- La recepción de correo (Postfix/Rspamd) y de alertas Wazuh se probó únicamente con cargas sintéticas en el colector y en los normalizadores.
- La conexión con esas herramientas reales **no se ha realizado todavía** y no se presenta como validada.

(Figuras: CAP-I1 a CAP-I5, CAP-P1 a CAP-P5, CAP-N1 a CAP-N9, CAP-E1.)

## 3.6.3 Pruebas de regresión
Después de los cambios más recientes se volvieron a ejecutar las suites completas: el perfil de despliegue, la guarda del bootstrap, la reubicación del script de preferencias de la interfaz por la política de seguridad de contenidos, y la colección de pruebas de API. Resultados: 295 unitarias de backend, 336 de integración, 283 de frontend y 101 de Python, sin fallos.

**Prueba inestable detectada:**
- **Síntoma:** la primera repetición de la suite de frontend mostró 282 de 283 pruebas exitosas.
- **Causa:** la prueba del asistente de inscripción TOTP consultaba un botón antes de que terminara la carga de datos. El fallo se manifestó al ejecutarse en paralelo con la compilación del backend.
- **Corrección:** se cambió la consulta por una que espera la aparición del elemento (commit `9101f21`).
- **Resultado:** la suite volvió a 283 de 283.

Este caso muestra la utilidad de la regresión para detectar inestabilidades, no solo defectos funcionales.

(Figuras: CAP-R1 a CAP-R4.)

## 3.6.4 Pruebas de usabilidad
- **Diseño:** la usabilidad se evalúa con personas, mediante un recorrido de diez tareas representativas (inicio de sesión, consulta y registro de incidentes, riesgo, señales, asistencia de IA, auditoría y cierre de sesión) y el cuestionario estandarizado SUS (System Usability Scale), de diez ítems con escala de 1 a 5 y un puntaje de 0 a 100.
- **Métricas:** por cada tarea se registran el tiempo, si se completó sin ayuda y los errores observados.
- **Estado a la fecha de este informe:** el instrumento y el protocolo están preparados (Anexo: guía de evaluadores y plantilla de registro), pero **la evaluación con participantes no se ha realizado**. Por ello no se reportan puntajes. Las pruebas automatizadas en navegador no sustituyen esta evaluación.

## Limitaciones
- **Sin validación externa:** no hay una integración real con Postfix/Rspamd ni con Wazuh.
- **IA:** no hay un modelo multiclase de incidentes aprobado. El experimento binario de phishing (SpaPhish, F1 macro 0,924) es exploratorio y se reporta por separado.
- **Cobertura parcial:** la colección Postman completa no se ejecutó, y el entorno de demostración por HTTPS no se ha publicado.
- **Carga:** las mediciones corresponden al equipo de laboratorio y no representan la capacidad de un servidor.
