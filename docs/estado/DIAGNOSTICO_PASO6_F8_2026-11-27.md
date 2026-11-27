# Diagnóstico del paso 6 de F8 (segunda corrida, 2026-11-27 15:58:36) — solo lectura

Método: SELECT sobre `Incidesec_test` limitado a Laboratorio A y a los seis identificadores de cola; volcado de hilos (`jstack`, solo lectura) del backend en ejecución; lectura del código. No se reenvió, alteró ni forzó nada; no se reinició ningún servicio; no se imprimió ninguna clave ni contenido de correo.

## 1. Los seis mensajes (estado a las ~16:15)
| Caso | Cola SMTP | Evento de INGESTA (`senales_correo`) | Fila `evaluaciones_correo` | `estado` / `intentos` | Señal enlazada | Reclamada (`tomada_at` es de veredictos; aquí `proximo_intento_at`) | IA 1 / IA 2 / veredicto | Gateway |
|---|---|---|---|---|---|---|---|---|
| legitimo-es | NSBY7O6PQGZR6QBUE6J1 | sí (1) | sí, creada 15:59:01 | PENDIENTE / 0 | no | **nunca**: `proximo_intento_at` = `creada_at` | — / — / — | NO_APLICA |
| legitimo-en | FQNENULS1INX6QWJLDVB | sí (1) | sí, 15:59:01 | PENDIENTE / 0 | no | nunca | — | NO_APLICA |
| phishing-es | BYURFAN4B2C592ZRM3AD | sí (1) | sí, 15:59:01 | PENDIENTE / 0 | no | nunca | — | NO_APLICA |
| spam-en | YMN87H5KEVYK5WJQGYOP | sí (1) | sí, 15:59:01 | PENDIENTE / 0 | no | nunca | — | NO_APLICA |
| indicio-malware | XFKU126SU4IEKLV7FDD3 | sí (1) | sí, 15:59:01 | PENDIENTE / 0 | no | nunca | — | NO_APLICA |
| incierto-corto | 18XFUSOT513GUKX7TXW2 | sí (1) | sí, 15:59:01 | PENDIENTE / 0 | no | nunca | — | NO_APLICA |
Resumen: las 6 filas están en `PENDIENTE`, 0 intentos, sin error registrado, sin señal enlazada, sin resultado de IA, sin veredicto, sin publicación al gateway; la entrada con texto sigue conservada (`entrada ? 'texto'` = verdadero, como corresponde a «no decidida»).

## 2. Hasta dónde llegó cada punto de la cadena
| Etapa | Resultado | Evidencia |
|---|---|---|
| Credencial INGESTA y envío del evento | **OK** | 6 filas en `senales_correo` por cola |
| Outbox y entrada de evaluación | **OK** | 6 filas en `evaluaciones_correo` con `entrada` y hash |
| Configuración de la fuente | **OK** | activa, `evaluacionObligatoria`, 3 claves |
| **Programador (`EvaluacionCorreoProgramado.tic`)** | **NUNCA SE EJECUTÓ** | `proximo_intento_at` = `creada_at` y `intentos = 0` en las 6 (si hubiera corrido, el reclamo habría pasado a `EN_PROCESO` o reprogramado la fila); **ningún hilo `scheduling-*` existe** en el volcado de hilos del backend (54 hilos, ninguno de planificación) |
| Transacciones / arrendamientos | no alcanzados | ninguna fila `EN_PROCESO`, ninguna `tomada_at` |
| FastAPI / Ollama | no alcanzados | `resultado_clasificador` y `resultado_llm` vacíos; el registro del backend no muestra errores de evaluación (solo líneas de chat) |
| Veredicto y su aplicación por el SMTP | no alcanzados | `veredicto` nulo, `gateway_estado = NO_APLICA` |

## 3. Causa exacta
El backend de laboratorio se lanza con `--spring.profiles.active=test`, y **`application-test.properties` fija `incidesec.planificador.habilitado=false`** (línea 9; las pruebas de integración lo apagan a propósito). La clase `Planificador` (`@EnableScheduling`) solo existe con esa propiedad en `true` (`@ConditionalOnProperty`, `matchIfMissing = true`). Sin planificador, **ninguna tarea `@Scheduled` corre**, entre ellas `EvaluacionCorreoProgramado.tic()`. El bean sí se construye (por eso aparece «Evaluacion de correo HABILITADA…» y ese texto, que decía «programador activo», **era engañoso: probaba la existencia del bean, no la ejecución**; lo corrijo). No es un fallo de credenciales, envío, outbox, señal, IA, Ollama ni del SMTP. Mi comprobación anterior («programador confirmado activo») era incorrecta.
Descartado con evidencia: INGESTA (llegaron los 6 eventos), outbox y entrada (6 filas), configuración de la fuente, transacciones y arrendamientos (ninguna fila reclamada), conexiones con FastAPI/Ollama (no se intentaron), abstención/desacuerdo (no hubo evaluación).

## 4. Qué conserva el guion cuando el paso 6 termina por tiempo
`validar-f8-real.sh` espera `ESPERA_SEGUNDOS` (900 s), escribe `estados.tsv` y con la comprobación nueva marca `6-veredictos-reales` **FALLO** (0 con veredicto); sigue con 7–10 (invariantes, visor, `kill -9` y reinicio, SIGTERM) y sale con código 1. **Conserva** en `~/incidesec-lab/evidencias/f8/<fecha>-bf895da/`: `resumen.txt`, `entorno.txt`, `maven-verify.txt`, `jar-sha256.txt`, `ss-escucha.txt`, `precondiciones.txt`, `envio.txt`, `ids.tsv`, `estados.tsv`, `visor.txt`, `copias-cabeceras.txt`, `servidor-1.log`, `servidor-2.log`. **Elimina** (trap `limpiar`) la carpeta temporal `~/incidesec-lab/f8-XXXXXXXX` con la cola, los buzones y las claves temporales, y mata solo su propio Java: se pierde la cola de esta corrida, pero no hay copias entregadas que preservar (0 entregas). Recomendación: comprimir y respaldar el directorio de evidencias antes de la tercera corrida.

## 5. Corrección (sin interferir con la corrida actual)
1. `backend/scripts/f8-arrancar-real.ps1`: define `INCIDESEC_PLANIFICADOR_HABILITADO=true` (una variable de entorno prevalece sobre `application-test.properties`; cada tarea `@Scheduled` conserva su bandera, así que Wazuh PULL, notificaciones y avisos siguen apagados) y la retira al salir.
2. `EvaluacionCorreoProgramado`: el registro de arranque ahora distingue «planificador ENCENDIDO» de una **advertencia** «planificador APAGADO: ningún correo se evaluará».
3. Compila; script validado sintácticamente. **No se probó con un reinicio** (prohibido ahora).

## 6. Orden para el propietario (después de preservar esta corrida)
```powershell
# 1) Dejar terminar validar-f8-real.sh (saldrá con FALLO en 6-veredictos-reales) y respaldar ~/incidesec-lab/evidencias/f8/<fecha>-bf895da (tar.gz + sha256).
# 2) Windows, desde backend\ (solo procesos propios):
.\scripts\f8-detener-real.ps1 -Simular ; .\scripts\f8-detener-real.ps1
.\scripts\f8-arrancar-real.ps1        # reconstruye el JAR (cambió el código) y arranca con el planificador encendido
# 3) Comprobar en el registro (%TEMP%\incidesec-lab-servidor.out.log):  «planificador ENCENDIDO»  y, tras unos segundos, que `jstack` muestre un hilo scheduling-1
# 4) Las 6 filas PENDIENTE de hoy se evaluarán solas (su correo ya no está en la cola del SMTP: el SMTP responderá NO_EN_COLA y quedarán como fallidas; es esperado).
# 5) Tercera corrida: PATH="$HOME/lab-bin:$PATH" bash ~/lab-bin/credenciales-smtp.sh ejecutar   (o validar-f8-real.sh)
```
Resultado esperado de la tercera corrida: veredictos reales de ambas IA para los 6 mensajes (por ejemplo abstenciones en los legítimos: **se conservan, no se corrigen**) y, si ningún legítimo recibe consenso, `6-veredictos-reales` puede seguir fallando por falta de entrega real (honesto).

## 7. Señales frente a evaluaciones sin señal (colas_con_senal = 6 y evaluaciones_sin_senal = 6)
**No es una contradicción ni un defecto adicional: son dos hechos distintos.** `verificar-f8.ps1` cuenta (a) `count(DISTINCT smtp_queue_id)` en `senales_correo` (existencia de señal por cola) y (b) las filas de `evaluaciones_correo` con `senal_id IS NULL` (asociación). Comprobado por SELECT: existen **6 señales independientes** (6 `senal_id` distintos, fase `FILTRADO`, estado `PENDIENTE`, `fecha_evento` 15:58:59), creadas por el evento de INGESTA del SMTP (`CorreoIngestaService`). La **asociación** evaluación→señal no se hace al registrar la evaluación: la hace **solo el programador**, la primera vez que reclama la fila (`EvaluacionCorreoProgramado.procesar`: `repo.senalDe(...)` y `repo.enlazarSenal(...)`; si aún no hay señal espera `senal-espera-s` = 30 s hasta `senal-espera-max-min` = 60 min y luego cierra INCIERTA `SENAL_AUSENTE`). Como el planificador estuvo apagado, las 6 filas nunca se reclamaron y quedaron sin enlazar. Observación menor del verificador: la consulta de señales no filtra por organización (los identificadores de cola son únicos, no afecta aquí).

## 8. Los cuatro procesos de `f8-detener-real.ps1 -Simular` (todos del laboratorio)
| PID | Proceso | Padre | Qué es |
|---|---|---|---|
| 21464 | `Common Files\Oracle\Java\javapath\java.exe` | 4692 (PowerShell que lanzó el script) | el «shim» de Oracle en el PATH: arranca el JDK real como hijo |
| 29740 | `Program Files\Java\jdk-21\bin\java.exe` `-jar …\ejecucion\backend-d9da13ef726a9a10.jar --spring.profiles.active=test` | 21464 | la **JVM real** del backend (escucha en 8080) |
| 11384 | `venv-ia\Scripts\python.exe -m uvicorn servicio.app:app` | 4692 | lanzador del entorno virtual |
| 41920 | `Python312\python.exe -m uvicorn servicio.app:app --host 127.0.0.1 --port 8090` | 11384 | el intérprete real de FastAPI (escucha en 8090) |
El script solo detiene a quien ESCUCHA en 8080/8090 si su línea de órdenes coincide, y a su padre solo si también coincide; no toca PostgreSQL, Ollama ni otros java/python. El PowerShell 4692 es la consola que arrancó el laboratorio; terminará solo (su `finally` ya no tendrá nada que detener).

## 9. Tareas `@Scheduled` que quedan activas al encender el planificador (estado efectivo en laboratorio)
| Tarea | Bandera | Efectiva | Efecto externo |
|---|---|---|---|
| `EvaluacionCorreoProgramado.tic` (5 s) | `incidesec.correo.evaluacion.habilitada` | **ACTIVA** (la define el script) | llama a FastAPI y Ollama locales; escribe en `evaluaciones_correo` y auditoría |
| `OrdenesCorreoProgramado.barrer` (60 s) | `incidesec.correo.ordenes.barrido` (`matchIfMissing=true`) | **ACTIVA por defecto** | solo BD: cancela órdenes de liberación vencidas y audita las atascadas; sin red |
| `SondeoWazuhProgramado.revisar` (120 s) | `…wazuh.sondeo-automatico` (por defecto `true`) | tarea ACTIVA pero **inerte**: `WazuhPullService.sondearProgramadas` hace `if (!habilitado) return 0` y `pull-habilitado` = `INCIDESEC_WAZUH_PULL_HABILITADO` (por defecto `false`, no definida por los scripts) | ninguna consulta a Wazuh |
| `CorreoAvisos` | `incidesec.notificaciones.correo` | APAGADA (`false`) | ningún correo de avisos |
| `GeneradorNotificaciones` | `incidesec.notificaciones.senales-relevantes` | APAGADA (`false`) | ninguna notificación generada |
| `LimpiezaSesionesJob` | `incidesec.sesion.limpieza-activa` | APAGADA (`false`) | ninguna purga de sesiones |
No existe ninguna tarea programada que purgue evidencias. **Antes del reinicio**, en la consola que lo hará, comprobar que nadie definió variables que cambien lo anterior (muestra nombres y solo valores booleanos):
`Get-ChildItem Env: | Where-Object Name -match '^INCIDESEC_(WAZUH|NOTIFICACIONES|LIMPIEZA|PLANIFICADOR|CORREO_ORDENES)' | Select-Object Name,@{n='Valor';e={if($_.Value -in 'true','false'){$_.Value}else{'(definida)'}}}`
Debe salir vacío (el script añade `INCIDESEC_PLANIFICADOR_HABILITADO=true` al arrancar). **Verificación posterior (no basta el mensaje de arranque):** hilo `scheduling-1` en `jstack`, y las 6 filas pasando de `PENDIENTE`/`intentos 0` a reclamadas (`senal_id` enlazado; luego `EN_PROCESO`/`DECIDIDA`/`INCIERTA`).
