# 23 — F8: validación con los componentes REALES (Windows + Ubuntu)

> **Nota 2026-11-28 (D-IA-ARQ-01):** el backend usa por defecto `motor-correo-v2` (IA 1 decide; Nexo solo explica; doc 22 §11). Donde este documento dice «las dos IA» describe el contrato v1; la corrida F8 con v2 **NO está ejecutada**.
>
> **ESTADO (2026-11-25):** guion y precondiciones IMPLEMENTADOS. **No ejecutado todavía con el backend real**: falta aplicar V10 en `Incidesec_test` (requiere autorización) y desplegar el backend con F8. Ninguna prueba con backend simulado cuenta como evidencia de este documento.

## 1. Qué corre dónde (topología de laboratorio vigente)

| Proceso | Máquina | Escucha | Lo arranca |
|---|---|---|---|
| Backend IncideSec (Spring Boot, JAR) | Windows | `127.0.0.1:8080` | `backend\scripts\iniciar.cmd lab` |
| PostgreSQL `Incidesec_test` | Windows | local | servicio existente |
| FastAPI (TF-IDF + LinearSVC; `/v1/clasificar-correo`) | Windows | `127.0.0.1:8090` | manual (`ia/README.md`, §2 de abajo) |
| Ollama / Qwen (Nexo) | Windows | `127.0.0.1:11434` | servicio existente; modelo `LlmModelo` de `config\local.psd1` |
| Frontend React | Windows | `pnpm dev` (proxy `/api` a 8080) | manual |
| SMTP propio (JAR 0.8.0-F8) | **Ubuntu** | `127.0.0.1:2530` | `smtp/scripts/validar-f8-real.sh` |
| Canal privado Ubuntu → Windows | — | Ubuntu `127.0.0.1:18080` → Windows `127.0.0.1:8080` | túnel SSH o la VPN privada ya autorizada (§3) |

Fronteras de confianza:
- **Correo → SMTP:** el contenido no es confiable.
- **SMTP → backend:** autenticado con la clave del ámbito, por un canal privado.
- **Backend → IA:** solo loopback y `X-Incidesec-Ia-Token`.
- **Backend → LLM:** loopback, sin herramientas, y el correo va como datos.

```mermaid
flowchart LR
    subgraph Ubuntu
      SMTP[SMTP propio 127.0.0.1:2530] --> T1[127.0.0.1:18080]
    end
    T1 -- túnel cifrado --> B
    subgraph Windows
      B[Backend 127.0.0.1:8080] --> PG[(Incidesec_test)]
      B --> P[FastAPI 127.0.0.1:8090]
      B --> Q[Ollama 127.0.0.1:11434]
      R[React] --> B
    end
```

## 2. Precondiciones en Windows (orden)

1. **V10 en `Incidesec_test`** (cambio de esquema, requiere autorización expresa del propietario):
   - respaldo con `pg_dump -Fc` fuera del repositorio;
   - `.\scripts\aplicar-sql.ps1 -Archivo propuestas\V10__evaluaciones_correo.sql -Respaldo <dump>` (ensayo, ROLLBACK; ya pasó el 2026-11-25);
   - `-Aplicar` cuando se autorice.
2. **Backend con F8:**
   - con `incidesec.correo.evaluacion.habilitada=true`;
   - y, solo en laboratorio, `incidesec.correo.evaluacion.permitir-modelo-no-validado=true`, porque los modelos de correo están en BORRADOR (doc 22 §6, regla 3). Sin esa opción todo queda INCIERTA y no se entrega nada: es lo correcto fuera del laboratorio.
3. **IA activas:**
   - `incidesec.ia.habilitada=true` con su token;
   - `incidesec.llm.habilitado=true` con el modelo ya autorizado. No se descarga otro.
4. **FastAPI** con `INCIDESEC_IA_MODELO_PHISHING_DIR`, `INCIDESEC_IA_MODELO_SPAM_DIR` e `INCIDESEC_IA_UMBRALES_CORREO`, que apuntan a los artefactos de `%LOCALAPPDATA%\IncideSec\datos-ia\experimentos\` (`docs/ia/CLASIFICADOR_CORREO_CASCADA.md`).
5. **En React, con un usuario autorizado:**
   - crear la fuente CORREO del servidor propio;
   - marcar «Exigir el veredicto de la evaluación automática antes de entregar o liberar» (antes del 2026-11-28 decía «de las dos IA»; `evaluacionObligatoria`; campo añadido al formulario el 2026-11-26: antes no existía en React) y, si se quiere el incidente automático, `incidentesAutomaticos` con el UUID del responsable y de las categorías (doc 22 §7); pantallas exactas en `docs/estado/PUNTO_CONTROL_F8_WAZUH_2026-11-26.md` §10;
   - generar las **tres** credenciales INGESTA, POLITICAS y ORDENES. La clave se muestra una sola vez: copiarla directamente a la terminal de Ubuntu (§4) y no guardarla en archivos.

## 3. Canal privado

Opción A (si Windows tiene OpenSSH Server habilitado y autorizado), desde Ubuntu:

```bash
ssh -N -L 18080:127.0.0.1:8080 <usuario>@<ip-privada-windows>
```

Cómo se lee la orden:
- `ssh`: el cliente OpenSSH.
- `-N`: no ejecuta ninguna orden remota; solo reenvía.
- `-L 18080:127.0.0.1:8080`: escucha en el **18080 local de Ubuntu** y lleva cada conexión, cifrada, al `127.0.0.1:8080` **visto desde Windows**.

Así el backend sigue escuchando solo en loopback, y el SMTP usa `http://127.0.0.1:18080/api/ingesta/correo`: HTTP hacia un loopback literal, que `ClienteIncideSec` admite porque el tramo de red va dentro de SSH.

Opción B: la red privada ya usada por el proyecto (Cloudflare Access/túnel de `gateway-api.mayecy.com`), con HTTPS y las variables `INCIDESEC_CF_ACCESS_CLIENT_ID/SECRET`. Comprobar antes que el túnel sigue vigente. **No** se abre ningún puerto público para esta prueba.

## 4. Ejecución en Ubuntu (el estudiante)

```bash
cd ~/proyectos/incidesec && git pull --ff-only
read -rs INCIDESEC_SMTP_CLAVE_INGESTA && export INCIDESEC_SMTP_CLAVE_INGESTA   # pegar la clave; no se ve ni queda en el historial
read -rs INCIDESEC_SMTP_CLAVE_POLITICAS && export INCIDESEC_SMTP_CLAVE_POLITICAS
read -rs INCIDESEC_SMTP_CLAVE_ORDENES && export INCIDESEC_SMTP_CLAVE_ORDENES
export INCIDESEC_F8_URL=http://127.0.0.1:18080/api/ingesta/correo
bash smtp/scripts/validar-f8-real.sh; echo "salida=$?"
```

Cómo se leen las órdenes:
- `read -rs VAR`: `-r` no interpreta barras invertidas y `-s` no muestra lo que se teclea. El valor no pasa por la línea de órdenes, así que no queda en `~/.bash_history`.
- `export`: lo hereda el proceso hijo (`java`); el guion nunca lo imprime.
- El guion usa `curl -H @archivo` (cabecera desde un archivo 0600 que borra enseguida), para que la clave no aparezca en `ps`.

Pasos del guion y criterio de aceptación:

| Paso | Comprueba | FALLA si |
|---|---|---|
| 1 | árbol limpio, URL admitida, forma de las 3 claves, y que el backend responde **el contrato F8**: `GET /ordenes`, `GET /ordenes/veredictos` y `GET /politicas` dan 200 con su JSON | cualquier otra cosa: 401 clave, 404 sin F8/V10, 000 sin canal. **No arranca nada simulado** |
| 2 | `mvn clean verify` de `smtp/` con 0 omitidas | fallos |
| 3 | escucha solo en loopback | otra dirección |
| 4 | 6 mensajes sintéticos (`escenarios_f8.py`) aceptados con 250 | sin 250 |
| 5 | **antes del veredicto no se entrega nada** | una copia sin veredicto |
| 6 | registra lo que decide IncideSec real (estado, veredicto, categoría). **No** lo compara con una etiqueta fija. **Sin confirmar (D-IA-ARQ-01):** espera hasta que todas las evaluaciones sean terminales (`INCIERTA` cuenta como terminal) con `GET /ordenes/evaluaciones/estado` (clave ORDENES; doc 22 §5.6 y §11.6); si el backend no responde 200, vuelve a la condición antigua | ningún mensaje recibe veredicto (todo pendiente o INCIERTA) o no hay ninguna copia entregada en el buzón (`6-veredictos-reales`, desde 2026-11-26: antes este paso aprobaba siempre); con la consulta de estado, `6-espera` si quedan evaluaciones sin terminar al agotar la espera |
| 7 | invariantes: toda copia entregada tiene veredicto ENTREGAR (o una liberación autorizada); ningún BLOQUEADO en el buzón; toda entrada se envió | se rompe uno |
| 8 | lectura con `VisorBuzon` y cabeceras de traza | — |
| 9 | `kill -9` y reinicio: no se pierde, no se reentrega y no cambia ninguna decisión | cambia algo |
| 10 | SIGTERM: 143 | otro código |

Después, en Windows (solo lectura):

```powershell
. .\scripts\entorno-pruebas.ps1; .\scripts\verificar-f8.ps1 -Ids <ruta>\ids.tsv
```

Correlaciona cada cola con su señal, la evaluación (categorías de IA 1; con `motor-correo-v1` también la de Nexo; con v2 la columna `nexo_explicacion` muestra el estado de la explicación: PENDIENTE, GENERADA o VENCIDA), el veredicto, el motor, si el modelo estaba validado, la confirmación del gateway y el incidente automático. Comprueba también que `texto` ya no se conserva.

## 5. Pruebas manuales complementarias (con evidencia)

| Prueba | Cómo | Esperado |
|---|---|---|
| IA 1 caída | detener FastAPI y enviar un mensaje | evaluación con reintentos y luego INCIERTA; el SMTP sigue en `PENDIENTE_EVALUACION` y no entrega |
| IA 2 caída | detener Ollama | **v1:** igual que la anterior. **v2 (por defecto, D-IA-ARQ-01):** la decisión y la entrega no cambian; la explicación queda `PENDIENTE` (reintento 20 s ocupado, 60 s error) y vence a los 60 min (`VENCIDA`, se elimina el texto). **Sin ejecutar** |
| Backend caído | cortar el túnel | el SMTP acepta, encola y espera; al volver, envía; nada se entrega sin veredicto |
| Liberación prohibida | en React o por la API, LIBERAR un BLOQUEADO | 409 `NO_LIBERABLE` del backend; y aunque se forzara, el SMTP responde `NO_LIBERABLE` |
| Retención liberable | política RETENER publicada desde React y un mensaje que IA 1 clasifica LEGITIMO (v1: que ambas IA ven LEGITIMO) | `RETENIDO`, LIBERAR DOBLE o DIRECTA, y entrega |
| Dos organizaciones | credencial de la organización B contra la cola de A | no ve ni decide nada de A (404/403) |
| Wazuh | alerta de prueba segura desde la API de Wazuh existente | señal y sospecha **sin** incidente automático; confirmación humana |

## 6. Qué demuestra y qué no

Demuestra la cadena real y sus invariantes en laboratorio. No demuestra eficacia estadística de las IA: los modelos son exploratorios (BORRADOR) y la etapa de spam no sirve para español (`docs/ia/CLASIFICADOR_CORREO_CASCADA.md`). Tampoco es un corte de energía (`kill -9` solo mata el proceso) ni recepción desde Internet (eso es F9).

## 7. Cómo explicarlo en voz alta (1 minuto)

«En F8 ya no hay nada simulado. El servidor corre en Ubuntu y habla con el backend de IncideSec del escritorio por un túnel cifrado. El backend guarda en PostgreSQL y consulta el clasificador real y Qwen local. El guion falla si no encuentra el backend real; no tiene un plan B falso. Mandamos seis correos inventados y registramos lo que deciden las IA, coincida o no con lo esperado. Y comprobamos lo que nunca puede fallar: nada se entrega sin veredicto y un bloqueado jamás llega al buzón.»

## 8. Preguntas de defensa

1. **¿Por qué el guion no compara la categoría con lo esperado?** Porque el resultado es del modelo real. Compararlo con una etiqueta fija convertiría la prueba en un test de la etiqueta. Lo que sí es obligatorio son los invariantes de entrega.
2. **¿Cómo sé que no hablé con un servidor falso?** El paso 1 exige el contrato F8 con claves reales, y `verificar-f8.ps1` encuentra las mismas colas en `Incidesec_test`. Un falso no escribe en esa base.
3. **¿Por qué HTTP y no HTTPS en el túnel?** El tramo de red va cifrado por SSH. El HTTP solo existe entre procesos de la misma máquina en cada extremo, y el cliente solo lo admite hacia un loopback literal.
4. **¿Qué pasa si Qwen tarda diez minutos?** El correo espera en `PENDIENTE_EVALUACION`: la sesión SMTP ya terminó con 250. Nada se pierde ni se entrega antes.

**Errores a evitar:** decir que F8 está validada antes de ejecutar este guion contra el backend real; presentar las categorías de la IA como verdad; decir que `kill -9` prueba un corte de energía.
