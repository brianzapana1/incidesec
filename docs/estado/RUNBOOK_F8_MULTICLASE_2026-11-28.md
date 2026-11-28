# Runbook F8 con el candidato multiclase de correo (2026-11-28)

Alcance: activar en el FastAPI existente (127.0.0.1:8090) el candidato `propio-asistido-multiclase-1` (TF-IDF + LinearSVC, 3 clases, BORRADOR) como alternativa a `correo-cascada-v1`, y completar F8 con entregas reales. **Solo laboratorio.** No sustituye la cascada, no se marca VALIDADO, no abre el test sellado, no hay otro backend/BD/FastAPI. El reinicio lo hacen el propietario y ChatGPT.

## 1. Qué cambió en el código
- `ia/incidesec_ia/correo.py`: `Multiclase` + `cargar_multiclase` (verifica hash del manifiesto, clases LEGITIMO/SPAM/PHISHING, taxonomía `multiclase-correo-propio-v1`, `umbral_abstencion`, modelo de ensayo no permitido). Abstiene si el margen top1−top2 < umbral (0,830387, fijado en validación). Mismo contrato JSON que la cascada: `version_cascada` lleva `propio-asistido-multiclase-1`; `modelos[0].estado = BORRADOR`; `margenes` trae `top1_top2`, los puntajes por clase y el margen bajo la clave de la categoría decidida.
- `ia/servicio/app.py`: variable `INCIDESEC_IA_CORREO_MODO` = `cascada` (por defecto) | `multiclase` y `INCIDESEC_IA_MODELO_CORREO_MULTICLASE_DIR`. Modo desconocido, sin modelo o artefacto inválido → `/v1/clasificar-correo` responde 503 (`MODO_CORREO_INVALIDO`, `SIN_MODELO`, `MODELO_INVALIDO`) y el resto del servicio sigue. `/v1/estado.clasificador_correo` informa `modo`, `version_cascada` y `modelos`.
- `backend/scripts/f8-arrancar-real.ps1 -ModeloCorreo cascada|multiclase`.
- Backend Java: **sin cambios**. `MotorCorreoV2` trata el modelo BORRADOR como no validado: sin `INCIDESEC_CORREO_EVALUACION_PERMITIR_NO_VALIDADO=true` (solo perfil `lab`/`test`) el resultado es INCIERTA `MODELO_NO_VALIDADO`; con el permiso decide por la clasificación y persiste `modelo_validado=false`.

## 2. Pruebas ejecutadas (2026-11-28)
- IA: `test_correo_multiclase.py` (8 casos: contrato que valida el backend, categoría, versión, hash, abstención, taxonomía/ensayo, estado, modos inválidos, rollback por defecto) + regresión `test_correo.py` y `test_servicio.py`: 56/56; suite completa `ia/tests` 164/164; backend unitarias 447/447.
- Java: `EvaluadorCorreoLlmTest` (12) incluye la respuesta multiclase real contra `ClienteIa.validarClasificacionCorreo` (BORRADOR → no validada; abstención sin categoría válida).
- **No ejecutado:** arranque real con el modo multiclase, entrega Maildir con este modelo, retención/liberación reales.

## 3. Prueba offline (14 mensajes sintéticos inventados; humo, NO evaluación; test sellado no usado)
`python -I datos\propio\prueba_offline_multiclase.py <modelo> --cascada <dir_phishing> <dir_spam> <umbrales>` — resultado real:

| esperado | idioma | multiclase | cascada histórica | asunto |
|---|---|---|---|---|
| LEGITIMO | es | LEGITIMO | abstiene | Cambio de horario de la reunión |
| LEGITIMO | es | abstiene (0,793) | abstiene | Cotización de papelería |
| LEGITIMO | es | LEGITIMO | abstiene | Acta de la reunión de ayer |
| LEGITIMO | en | LEGITIMO | abstiene | Minutes from Tuesday's meeting |
| LEGITIMO | en | LEGITIMO | abstiene | Invoice for consulting services |
| SPAM | es | abstiene | abstiene | Oferta imperdible solo por hoy |
| SPAM | es | abstiene | PHISHING | Gane dinero desde casa |
| SPAM | en | abstiene (0,127) | SPAM | Congratulations, you won a free prize |
| PHISHING | es | PHISHING | PHISHING | Su cuenta será suspendida |
| PHISHING | es | PHISHING | PHISHING | Paquete retenido en aduana |
| PHISHING | es | abstiene (0,390) | PHISHING | Factura pendiente urgente |
| PHISHING | en | PHISHING | SPAM | Security alert: verify your account |
| PHISHING | en | abstiene | abstiene | Your mailbox is almost full |
| LEGITIMO | es | abstiene (0,763) | abstiene | Re: ok |

Lectura sin conclusiones: el multiclase decide 8 de 14 y las 8 decisiones coinciden con lo esperado; abstiene en 6 (incluye 1 legítimo, los tres spam y 2 phishing); no entregó como legítimo ningún spam ni phishing. La cascada histórica abstiene en casi todos los legítimos. n = 14 y un modelo entrenado con 143 mensajes de etiquetas asistidas: no son métricas.

## 4. Activar el candidato (controlado, lo hacen ustedes)
Precondición: backend/FastAPI/SMTP detenidos por su procedimiento (no hay un FastAPI aparte que iniciar a mano: el launcher arranca el suyo).
```powershell
cd C:\Users\zapan\OneDrive\Desktop\Taller de grado II\InsideSec
git pull --ff-only origin main
cd backend
.\scripts\f8-arrancar-real.ps1 -SoloVerificar -ModeloCorreo multiclase     # comprueba artefacto, puertos 8080/8090 libres y Ollama; no arranca nada
.\scripts\f8-arrancar-real.ps1 -ModeloCorreo multiclase                    # FastAPI con el candidato + backend lab (planificador ENCENDIDO, permitir-no-validado=true)
```
El launcher imprime `clasificador de correo: multiclase` y la respuesta de `/v1/estado` y de una clasificación de prueba. Comprobación manual (en otra consola, con el token que **no** se imprime: tómenlo de la consola del launcher solo si lo necesitan):
```powershell
$h = @{ 'X-Incidesec-Ia-Token' = $env:INCIDESEC_IA_TOKEN }
(Invoke-RestMethod http://127.0.0.1:8090/v1/estado -Headers $h).clasificador_correo | ConvertTo-Json -Depth 4
# esperado: disponible=true, modo=multiclase, version_cascada=propio-asistido-multiclase-1, modelos[0].estado=BORRADOR, sha256_modelo=35026a29...
Invoke-RestMethod http://127.0.0.1:8090/v1/clasificar-correo -Method Post -ContentType 'application/json; charset=utf-8' -Headers $h -Body (@{asunto='Cambio de horario';texto='Hola equipo, la reunion pasa a las 15:00 en la sala de juntas. Gracias.';urls=@()} | ConvertTo-Json)
# esperado: 200 con categoria/abstencion, margenes, umbrales.abstencion=0.830387, modelos, version_cascada
```
`sha256_modelo` esperado: `35026a292610b84a9780fb560ba67161461d8ed1774c12e14585d1e12b61a457` (manifiesto en `…\propio_humano_v1\dataset_asistido_v1\corrida_1\modelo`).

## 5. Rollback (sin borrar nada)
Detener y volver a arrancar **sin** `-ModeloCorreo` (o con `-ModeloCorreo cascada`): el launcher elimina `INCIDESEC_IA_CORREO_MODO` y carga `correo-cascada-v1` con sus artefactos intactos. Comprobar `clasificador_correo.modo = cascada` y `version_cascada = correo-cascada-v1`.

## 6. Entrega real en Ubuntu (F8), sin tocar evidencias históricas
Cada corrida crea su carpeta de evidencias (`~/incidesec-lab/evidencias/f8/<fecha>-<commit>/`); las anteriores no se modifican. Ubuntu: `git pull --ff-only origin main` solo si van a usar el guion nuevo.
1. **Entrega Maildir de legítimos:** `bash smtp/scripts/validar-f8-real.sh` (cuarta corrida ya validada) y, con el SMTP en marcha, `python3 -I smtp/scripts/escenarios_f8_suplementarios.py 2530 <salida.tsv> ana@bueno.test` (3 legítimos en español + `supl-retener-politica`). Esperado con el candidato: los legítimos que el modelo decida como LEGITIMO y que no estén bajo política RETENER ni DMARC FAIL llegan al buzón con la copia `X-IncideSec-Cola`; los que el modelo abstenga quedan INCIERTA (no se entregan) y se informan, no se cuentan como aprobados. **F8 solo se aprueba si hay ≥ 1 entrega real autorizada.**
2. **Retención liberable:** publicar en React una política con acción RETENER para el remitente de prueba (`ana@bueno.test`) en la fuente CORREO; el mensaje `supl-retener-politica`, si IA 1 lo clasifica LEGITIMO, queda `RETENER_LIBERABLE` (motivo `POLITICA_RETENER`) y NO llega al buzón.
3. **Liberación con aprobación** (Postman carpeta 8s): usuario con `CORREO_LIBERAR_SOLICITAR` → `POST /api/correo/senales/{id}/liberar`; otra persona con `CORREO_LIBERAR_APROBAR` → `POST /api/correo/ordenes/{id}/aprobar`; el gateway (ORDENES) ejecuta; verificar `orden.liberar.*` en la cola y la copia en el buzón. Esperado: `ENTREGADO` confirmado por Postfix/Maildir.
4. **Liberación directa:** usuario con `CORREO_LIBERAR_DIRECTO` y política que lo permita → 201 APROBADA DIRECTA; sin política que lo permita → SOLICITADA DOBLE (requiere segunda persona). Ver petición «Liberar correo con política vigente y CORREO_LIBERAR_DIRECTO» (8s).
5. **Doble liberación:** repetir la liberación de la misma señal → 409 `YA_LIBERADO`/`ORDEN_…` y **una sola** copia en el buzón (`ls buzon@lab.invalid/new | grep <cola>` = 1).
6. **Recuperación con entregas reales:** tras tener ≥ 1 entrega, el paso 9 del guion (kill -9 y reinicio) comprueba sin pérdida, sin reentrega y sin cambiar decisiones.
7. **Estado terminal:** el paso 6 del guion usa `GET …/ordenes/evaluaciones/estado` (corregido en `005b4bd`) y termina en cuanto todas son terminales.
Tras cada corrida: `backend\scripts\verificar-f8.ps1` (Windows) muestra `motor`, `ia1`, `nexo_explicacion`, `validado=false`.

## 7. Próximas fuentes de entrenamiento ampliado (REGISTRADAS; NO se han descargado ni usado)
| Fuente | Identificador |
|---|---|
| SpearPhishMX | DOI 10.17632/h4bxjk84jb.1 |
| Phishing Email Curated Datasets | DOI 10.5281/zenodo.8339691 |
| AIT Alert Data Set | DOI 10.5281/zenodo.8263181 |
| OTRF Security-Datasets | github.com/OTRF/Security-Datasets |
Pendiente tras restablecer la cuota semanal: revisar licencia y procedencia de cada una (manifiesto de procedencia como `docs/ia/MANIFIESTOS_FUENTES.md`), descargar fuera del repo, comprobar solapamiento y fuga contra los datos existentes con `preparar_dataset_asistido.py` y reentrenar con el procedimiento de `docs/ia/PROCEDIMIENTO_ETIQUETADO_Y_ENTRENAMIENTO_IA1.md`. Las dos primeras apuntan a correo (IA 1); AIT y OTRF son telemetría de seguridad (clasificador de incidentes/Wazuh, trabajo independiente).
