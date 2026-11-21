# Liberación desde React y visor de mensajes retenidos: servicio de ÓRDENES (2026-11-17)

Estado: **IMPLEMENTADO y PROBADO con simuladores y base de pruebas. NO INSTALADO NI VALIDADO en el gateway real.** Ningún correo histórico se libera durante el desarrollo ni en las pruebas automáticas.

## 1. Qué existe (se reutilizó, no hay sistema paralelo)
| Pieza | Estado |
|---|---|
| Orden de liberar/retener: `ordenes_correo` (V8), `OrdenCorreoService`, clave técnica ORDENES, `GET /api/ingesta/correo/ordenes`, `POST …/{id}/resultado` | Ya existía y probada (`OrdenesCorreoIT` 9/9) |
| Adaptador `ordenes`: valida orden, comprueba la cola real con `postqueue -j` (estado `hold`, destinatario), ejecuta SOLO `incidesec-postsuper`, guarda el resultado en disco antes de confirmar (no repite `postsuper`) | Ya existía; probado con dobles (69 pruebas del adaptador) |
| Estado `entrega` de la orden: `ENTREGADO` (status=sent), `DIFERIDO` (status=deferred), `FALLIDO` (bounced/expired), `null` aún no informado | **Nuevo** (`OrdenResponse.entrega`) |
| Pantalla «Correo retenido»: botón «Liberar correo» con aviso, motivo obligatorio; fases claras; refresco automático (4 s con algo en curso, 20 s en reposo); tarjetas sin scroll horizontal | **Nuevo** |
| Visor seguro de mensaje (consulta bajo demanda de contenido) | **Nuevo** (ver §4) |
| `gateway/scripts/instalar-ordenes.sh` + `incidesec-postcat` | **Nuevo**, no ejecutado |

## 2. Estados que ve la persona (solo evidencia real)
Pendiente de aprobación → Aprobada: esperando al gateway → Ejecutando → **Liberado de HOLD** (Postfix aceptó `postsuper -H`) → **Entregado** (`status=sent`) | **Diferido** (`status=deferred`, Postfix reintenta) | **Entrega fallida** (`bounced`/`expired`). Además: Fallida en el gateway (código), Rechazada, Vencida, Cancelada. «Liberado de HOLD» nunca se presenta como «entregado».

## 3. Doble aprobación y liberación directa (análisis)
- Hoy **todas** las liberaciones exigen aprobación de OTRA persona, y la base lo impone con dos `CHECK` (`decidida_por <> solicitada_por`; una LIBERAR no avanza sin `decidida_por`). `OrdenesCorreoIT` lo prueba. **No se debilitó nada.**
- La liberación directa por una sola persona **no se puede hacer sin cambiar esas restricciones**: requiere esquema. Propuesta lista, **NO aplicada ni aprobada**: `backend/sql/propuestas/V9__liberacion_directa_PROPUESTA.sql` (+ `ROLLBACK`). Añade: política por organización `DOBLE` (por defecto) o `DIRECTA`, tope de puntuación de Rspamd por encima del cual siempre se exige doble aprobación, permiso separado `CORREO_LIBERAR_DIRECTO`, y la columna `aprobacion` en cada orden como evidencia. Los `CHECK` solo admiten «misma persona» cuando la fila declara `DIRECTA`. Sin validar contra la base todavía.
- Tras aprobar V9 falta código: lectura de la política, creación de la orden ya decidida, pruebas (con y sin permiso, sobre el tope, organización ajena) y la pantalla de administración. No se escribió antes para no dejar código que dependa de un esquema inexistente.

## 4. Visor de mensaje retenido (mínimo privilegio, sin copiar a PostgreSQL)
`POST /api/correo/senales/{id}/contenido` (permiso `SENALES_LEER_CONTENIDO`) → el gateway lo tira por el canal ORDENES (`GET /api/ingesta/correo/ordenes/contenido`) → comprueba que la cola existe y que el destinatario coincide (Postfix reutiliza identificadores) → lee con `incidesec-postcat` (solo `postcat -q`, salida ≤ 2 MiB) → devuelve cabeceras de lista blanca, texto, HTML, URLs y **metadatos** de adjuntos (nunca su contenido) → `POST …/contenido/{id}` → la persona lo consulta (`GET /api/correo/contenido/{id}`).
- El contenido vive **solo en memoria** del backend: 90 s la solicitud, 5 min el resultado; solo lo lee quien lo pidió (otra persona, aunque tenga el permiso: 404). Límite conocido: una instancia; si el backend reinicia, se vuelve a pedir.
- Auditoría sin contenido: `CORREO_CONTENIDO_SOLICITADO`, `…_ENTREGADO`/`…_FALLIDO`, `…_CONSULTADO` (una vez). Probado: ni `eventos_auditoria` ni `senales` contienen el texto (`ContenidoCorreoIT` 3/3).
- Contenido no confiable: texto como texto; URLs como texto sin enlace; HTML solo a petición, saneado por lista blanca sin atributos, dentro de `iframe sandbox=""` y CSP `default-src 'none'`; sin imágenes externas; adjuntos sin descarga.
- **Sin comprobar en real**: el formato de salida de `postcat -q` (marcas `*** MESSAGE CONTENTS` / `*** HEADER EXTRACTED`). Verificación de solo lectura, no toca el HOLD: `sudo postcat -q F3B74405E5 | head -20`. Si difiere, el visor responde «formato desconocido» y se ajusta `cuerpo_de_postcat`.

## 5. La orden aprobada de `F3B74405E5`
- No se generó otra ni se canceló. **Cuidado con el plazo:** una orden APROBADA que el gateway no toma en 60 min la **cancela el sistema** (`EXPIRADA`, barrido cada 60 s mientras el backend esté encendido). Si ya venció, aparecerá «Vencida sin ejecutarse» y habrá que pedir otra liberación (acto suyo, no mío). El plazo se puede ampliar con `INCIDESEC_CORREO_ORDENES_MINUTOS_APROBADA` al arrancar el backend (decisión suya).
- El mecanismo actual puede ejecutarla de forma segura: solo actúa sobre la cola `F3B74405E5` si sigue en `hold` y el destinatario coincide; las demás retenciones (p. ej. `8CB93406F8`) no tienen orden y no se tocan.
- Reiniciar el backend con el JAR nuevo (`.\deploy\demo-windows\iniciar-demo.ps1`) antes de usar la pantalla nueva.

## 6. Procedimiento inicial (una sola vez; usted decide cuándo activar)
Requisitos ya hechos: `instalar-politicas.sh` e `instalar-ingesta.sh`.
1. React → Fuentes → «Claves del gateway»: generar la clave **ORDENES** (necesita `CORREO_LIBERAR_APROBAR`). En la VM, pegarla con `read -rs` en `/etc/incidesec-adaptador.env` como `INCIDESEC_CLAVE_ORDENES` (nunca en el chat).
2. Windows: `.\gateway\scripts\empaquetar-pruebas-linux.ps1`; `scp $env:TEMP\incidesec-pruebas-gateway.tgz azureuser@57.156.57.102:~/`.
3. VM: `mkdir -p ~/incidesec-stage && tar -xzf ~/incidesec-pruebas-gateway.tgz -C ~/incidesec-stage && cd ~/incidesec-stage && sha256sum -c SHA256SUMS && python3 -m unittest test_adaptador 2>&1 | tail -4`.
4. VM: `sudo bash instalar-ordenes.sh ~/incidesec-stage/incidesec_adaptador.py`. **Instala y verifica, no activa.** Las verificaciones usan colas inválidas a propósito; también comprueban que el usuario NO puede ejecutar `postsuper`/`postcat` directamente y que la cola de Postfix es escribible bajo el sandbox de la unidad.
5. Lectura de solo lectura: `sudo postcat -q F3B74405E5 | head -20` (confirma el formato del visor).
6. **Solicitar autorización expresa** y entonces: `sudo systemctl enable --now incidesec-ordenes.timer`. Desde ese instante se ejecuta la orden aprobada de `F3B74405E5`.
7. `journalctl -u incidesec-ordenes.service -n 5 --no-pager` (JSON, `"error": null`); en React el estado avanza solo hasta Entregado/Diferido/Entrega fallida, y el correo aparece en Thunderbird.
Detener: `sudo systemctl disable --now incidesec-ordenes.timer`. Reversa completa al final de `instalar-ordenes.sh`.

## 7. Riesgos y límites
- El servicio corre sin `NoNewPrivileges` (sudo debe elevar) y con la cola de Postfix escribible: el único privilegio de root son los dos envoltorios, validados y listados en `sudoers`. Si alguien comprometiera al usuario `incidesec-adaptador`, podría liberar cualquier mensaje retenido del gateway: por eso no tiene shell ni red más allá de HTTPS y su clave solo vale para su fuente.
- La entrega se informa por el seguimiento de `mail.log` (servicio de ingesta): sin él, la orden queda en «Liberado de HOLD, entrega no confirmada».
- Tras reiniciar el seguimiento de `mail.log`, una ENTREGA cuyo `from=` se leyó antes pierde remitente y Message-ID (límite ya conocido).
- Todo lo de la VM está **sin validar** hasta ejecutar los pasos 3 a 7.
