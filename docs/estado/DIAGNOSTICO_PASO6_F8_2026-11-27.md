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
