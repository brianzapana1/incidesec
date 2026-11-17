# Ingesta del correo retenido: de Postfix/Rspamd a «Correo retenido» (2026-11-17)

Estado: **PREPARADO, NO INSTALADO NI VALIDADO con Postfix y Rspamd reales.** Este procedimiento reutiliza el adaptador ya implementado (`postfix`, `escuchar`, `enviar`) y el backend de ingesta; no hay órdenes (liberar/retener) en esta fase.

## 1. Qué hay y qué se añadió
| Pieza | Ya existía | Nuevo en esta etapa |
|---|---|---|
| `escuchar` (receptor de `metadata_exporter`, 127.0.0.1:8765), `postfix` (traductor de líneas), `enviar` (cola en disco, reintentos con espera creciente, lotes idempotentes, apartado de rechazos) | Sí (probado solo con muestras sintéticas) | — |
| Seguimiento del registro de Postfix **sin perder líneas tras reiniciar** | No (solo `tail -F -n0 \| postfix`, que pierde lo ocurrido con el servicio caído) | `postfix --archivo /var/log/mail.log [--desde-inicio]`: guarda (inodo, desplazamiento) en `<spool>/postfix.pos`; entrega al menos una vez; una línea a medias no se consume; rotación = leer el archivo nuevo desde el principio. 7 pruebas nuevas |
| Servicios systemd y `metadata_exporter.conf` | No (solo descritos) | `gateway/scripts/instalar-ingesta.sh`, `gateway/rspamd/local.d/metadata_exporter.conf` |
| «Correo retenido»: fuente, propuesta de Rspamd, acción real de Postfix, política aplicada | Parcial | `GET /api/correo/retenidos` añade `fuenteNombre`, `motivoTecnico` y `politica` (sin cambios de esquema) |

## 2. Tres hechos distintos (no se mezclan)
- **Propuesta de Rspamd:** `accionRspamd` + puntuación, evento FILTRADO de `escuchar`. La política que Rspamd aplicó llega como `POLITICA codigo:version ACCION_SOLICITADA` (lo que IncideSec *pidió*, no prueba de retención).
- **Acción real de Postfix:** evento FILTRADO con `accionSmtp = RETENER` (línea `milter-hold` del registro). Es lo que define que el mensaje figure como retenido.
- **Estado confirmado de entrega:** solo un evento ENTREGA con `status=sent` (`estadoRelay = ENTREGADO`) posterior. Un mensaje en HOLD **no** muestra «Entregado».
Ambos eventos FILTRADO del mismo mensaje son filas distintas (identidad con sufijo `|P` para la propuesta); la pantalla las une por fuente, cola y destinatario. Si falta alguno, el campo queda vacío.

## 3. Instalación inicial (una vez, operador técnico)
Requisitos: `instalar-politicas.sh` ya ejecutado, y en `/etc/incidesec-adaptador.env` la clave **INGESTA** (`INCIDESEC_CLAVE_COLECTOR`), creada en React (Fuentes → «Claves del gateway») y pegada con `read -rs`; nunca en el chat.
Desde Windows: `.\gateway\scripts\empaquetar-pruebas-linux.ps1` y `scp $env:TEMP\incidesec-pruebas-gateway.tgz azureuser@57.156.57.102:~/`. En la VM:
```bash
mkdir -p ~/incidesec-stage && tar -xzf ~/incidesec-pruebas-gateway.tgz -C ~/incidesec-stage && cd ~/incidesec-stage && sed -i 's/\r$//' *.py *.sh *.lua *.conf
python3 -m unittest test_adaptador 2>&1 | tail -4                 # OK; sin skipped en PermisosPoliticasTest
sudo bash instalar-politicas.sh ~/incidesec-stage/incidesec_adaptador.py      # solo para actualizar el adaptador (idempotente)
sudo bash instalar-ingesta.sh
```
`instalar-ingesta.sh`: comprueba por nombre las variables, localiza el grupo que lee `/var/log/mail.log`, crea tres servicios del usuario `incidesec-adaptador` (seguimiento del registro sin red; receptor solo loopback; envío con temporizador de 30 s; `NoNewPrivileges`, sistema de solo lectura salvo el spool), arranca receptor y seguimiento **antes** de crear `metadata_exporter.conf` (si no existe; si ya existe no lo toca), valida con `rspamadm configtest` y recarga Rspamd. No instala `ordenes`.

## 4. Verificación (sin tocar los HOLD existentes)
```bash
systemctl is-enabled incidesec-ingesta-postfix incidesec-ingesta-rspamd incidesec-ingesta-enviar.timer
systemctl is-active  incidesec-ingesta-postfix incidesec-ingesta-rspamd incidesec-ingesta-enviar.timer
journalctl -u incidesec-ingesta-enviar.service -n 5 --no-pager          # JSON: "error": null
sudo ls /var/spool/incidesec-adaptador/pendientes | wc -l              # baja a 0 cuando IncideSec los acepta
sudo ls /var/spool/incidesec-adaptador/rechazados | head              # debe estar vacio; si no, ver el motivo (.motivo)
sudo cat /var/spool/incidesec-adaptador/postfix.pos                    # {"ino":..,"off":..} avanza con el registro
```
La primera ejecución usa `--desde-inicio`: recupera **todo** lo ya registrado en `mail.log` (incluido el HOLD `F3B74405E5` y los anteriores) como eventos; IncideSec descarta los repetidos. No libera, no borra ni reprocesa nada en Postfix.
En React → «Correo retenido» debe aparecer `F3B74405E5` con fecha, cola, remitente → destinatario, fuente, «Acción real de Postfix: retenido (milter-hold)» y, si Rspamd lo informó, la propuesta y la política.

## 5. Si el HOLD no aparece (evidencia, sin inventar)
1. `sudo grep F3B74405E5 /var/log/mail.log` y revisar que exista una línea `milter-hold:` con `from=<…> to=<…> proto=… helo=<…>`. Su formato real puede diferir del esperado (el traductor se probó con muestras sintéticas): si es así, pegue **esa línea** (puede ocultar direcciones) y se ajusta `_MILTER`.
2. `ls /var/spool/incidesec-adaptador/rechazados/` y el `.motivo` de cada archivo: `CONFLICTO_IDENTIDAD`, `SIN_FILTRADO_PREVIO`, `HTTP_4xx`.
3. Propuesta de Rspamd ausente: comprobar que `metadata_exporter` entrega algo — `journalctl -u incidesec-ingesta-rspamd`, y un mensaje nuevo debe dejar un archivo en `pendientes/` con `"fase": "FILTRADO"`. El JSON del selector `default` no se ha comprobado contra Rspamd real; el receptor responde 400 a lo que no entiende.

## 6. Límites conocidos
- Rotación de `mail.log`: la cola del archivo rotado no leída se pierde.
- Tras reiniciar el seguimiento, la ENTREGA de un mensaje cuyo `from=` se leyó antes carece de remitente y Message-ID (el traductor guarda esos datos en memoria).
- Solo metadatos: nunca el cuerpo ni adjuntos. Los rechazos previos a la cola (`NOQUEUE`) no se informan.
- Todo lo de este documento está **sin validar en Ubuntu**.
