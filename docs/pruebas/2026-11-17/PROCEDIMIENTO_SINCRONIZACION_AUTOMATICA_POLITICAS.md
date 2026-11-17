# Sincronización automática de políticas (Ubuntu ↔ IncideSec), 2026-11-17

Estado: **PREPARADO, NO INSTALADO NI VALIDADO en Ubuntu.** Las pruebas Linux del adaptador (`PermisosPoliticasTest`) se omiten en Windows y deben ejecutarse una vez en la VM (paso 2). Sustituye al §4 de `INSTALACION_ADAPTADOR_UBUNTU_SERVICIO_RESTRINGIDO.md` (fases B en adelante); la fase A (consulta) de ese documento sigue valiendo.

## Qué cambió y por qué
- **Causa de `CARGA_DISTINTA`:** el adaptador creaba `politicas.json` con el usuario y umask del servicio (0644/0600) dentro de un directorio 700; el proceso de Rspamd (`_rspamd`) no podía leerlo y cargaba 0 políticas. El adaptador lo restauró y confirmó `FALLIDO` (correcto).
- **Por qué «0 confirmados, 0 fallidos»:** `GET /api/ingesta/correo/politicas` solo entrega despliegues `SOLICITADO`/`EN_PROCESO`. El de la versión 1 ya se había consumido y cerrado como `FALLIDO`; no quedaba nada pendiente. No es un fallo del adaptador.
- **Corrección permanente:** el archivo temporal nace con modo 0640 y el grupo `_rspamd` y reemplaza al anterior de forma atómica; el directorio es setgid con grupo `_rspamd` (lo deja el instalador). Antes de recargar se comprueba que `_rspamd` puede leer el archivo y recorrer sus directorios y que ningún otro usuario puede escribirlo; si no, se confirma `FALLIDO` con `PERMISOS_RSPAMD` y se restaura la versión anterior. Después sigue la comprobación REAL de carga en el registro de Rspamd (`codigo:version` exactos).
- **Una vuelta a la vez:** cerrojo `politicas.lock` en el spool; el temporizador mide 30 s desde que termina la vuelta anterior.
- **Reintento:** ya existía en el backend: `Publicar` sobre una política en `ERROR` crea un despliegue nuevo (misma política y versión, otra fila de historial, auditada). React ahora muestra el error real del gateway y «Reintentar publicación».

## 1. Instalación inicial (una sola vez, operador técnico)
Desde Windows (PowerShell, raíz del repo); el adaptador nuevo y el instalador:
```powershell
scp gateway\adaptador\incidesec_adaptador.py gateway\scripts\instalar-politicas.sh azureuser@57.156.57.102:~/incidesec-stage/
```
En la VM:
```bash
cd ~/incidesec-stage && sed -i 's/\r$//' instalar-politicas.sh incidesec_adaptador.py && sha256sum incidesec_adaptador.py   # compare con el del repo
sudo bash instalar-politicas.sh ~/incidesec-stage/incidesec_adaptador.py
```
El script no imprime secretos: solo verifica por nombre que `/etc/incidesec-adaptador.env` define `INCIDESEC_URL`, `INCIDESEC_CLAVE_POLITICAS` y las dos variables de Cloudflare. Instala usuario `incidesec-adaptador`, directorios, sudoers (solo `systemctl reload rspamd`), servicio y temporizador, y deja `enable --now`. Es idempotente y repara los permisos del `politicas.json` ya existente sin cambiar su contenido.

## 2. Paquete de pruebas y permisos del servicio en Linux (sin instalar nada)
Las pruebas viven en un directorio **plano** de la VM (`~/incidesec-stage`): adaptador, pruebas y los dos `.lua` que revisa `LuaSintaxisTest` van juntos. Desde Windows (raíz del repo):
```powershell
.\gateway\scripts\empaquetar-pruebas-linux.ps1        # crea %TEMP%\incidesec-pruebas-gateway.tgz (sin secretos)
scp $env:TEMP\incidesec-pruebas-gateway.tgz azureuser@57.156.57.102:~/
```
En la VM:
```bash
mkdir -p ~/incidesec-stage && tar -xzf ~/incidesec-pruebas-gateway.tgz -C ~/incidesec-stage && cd ~/incidesec-stage
sed -i 's/\r$//' *.py *.sh *.lua
python3 -m unittest -v test_adaptador 2>&1 | tail -15      # OK; las 5 de PermisosPoliticasTest y LuaSintaxisTest en "ok", no "skipped"
sudo bash comprobar-permisos-servicio.sh                    # permisos REALES del usuario del servicio, con las restricciones de la unidad
```
Si actualiza el adaptador instalado: `sudo bash instalar-politicas.sh ~/incidesec-stage/incidesec_adaptador.py` (idempotente; guarda copia `.previo`).
`comprobar-permisos-servicio.sh` no modifica nada: ejecuta `configtest`, `configdump actions`, lectura del registro, `sudo -l` de la recarga (sin ejecutarla), escritura en `/var/lib` y spool y lectura de `_rspamd` sobre `politicas.json`, todo con `systemd-run` y el mismo usuario y sandbox que la unidad. Los «Permission denied» sobre archivos internos de `/var/lib/rspamd` son avisos de `configtest` sin root; lo que importa es su **código de salida 0** (`OK rspamadm configtest`). Si ese código fuera distinto de 0, no publique: avíseme con la salida y se corrige el comando de comprobación.

## 3. Comprobar que queda automático
```bash
systemctl is-enabled incidesec-politicas.timer        # enabled  (sobrevive a un reinicio)
systemctl is-active  incidesec-politicas.timer        # active
systemctl list-timers incidesec-politicas.timer --no-pager     # NEXT dentro de ~30 s
journalctl -u incidesec-politicas.service -n 5 --no-pager      # una línea JSON por vuelta: "error": null
```
Reinicio opcional (decisión suya): `sudo reboot` y repetir las tres primeras comprobaciones. Si el servicio da `HTTP_403`, revise Cloudflare Access/Service Token; `HTTP_401`/`403` con clave, que la clave sea de ámbito POLITICAS.

## 4. Verificar la carga real ANTES de enviar correo
```bash
sudo ls -l /var/lib/incidesec-adaptador/politicas.json      # -rw-r----- incidesec-adaptador _rspamd
sudo -u _rspamd test -r /var/lib/incidesec-adaptador/politicas.json && echo "Rspamd lee el archivo"
sudo grep 'incidesec:' /var/log/rspamd/rspamd.log | tail -1  # "incidesec: 1 politicas cargadas: <codigo>:<version>"
```
No continúe si no aparece la política con su versión.

## 5. Prueba desde React (sin tocar Ubuntu)
1. «Protección del correo»: la política existente está en `ERROR` (`CARGA_DISTINTA`). Pulse **Reintentar publicación** y confirme. Pasa a «Sincronizando».
2. En ≤ 30–40 s el temporizador la descarga, la instala, recarga Rspamd, comprueba la carga y confirma. La pantalla se relee sola cada 5 s: debe pasar a «Aplicada» y **1/1**.
3. Política nueva: «Crear política» → Probar regla → Guardar y publicar. Repetir 2. Nunca se ejecuta `python3 … politicas` a mano.
4. Desactivar: interruptor → confirmar; el gateway retira la política y la pantalla lo refleja tras la confirmación.

## 6. Prueba del correo (solo tras el §4)
1. Desde Gmail, a `brian.zapana@mayecy.com`, con el remitente de la política `RETENER`.
2. `sudo postqueue -p`: el mensaje debe aparecer retenido (HOLD). Thunderbird (túnel SSH a Dovecot) **no** debe recibirlo. No toque los HOLD anteriores (p. ej. `8CB93406F8`).
3. Que el mensaje aparezca en «Correo retenido» exige la fase de INGESTA (`postfix`/`enviar`), **todavía no instalada ni probada**. Tampoco están instaladas ni probadas las órdenes de liberación; la liberación seguirá exigiendo aprobación de otra persona.

## 7. Backend desactualizado (`sincronizacion.undefined`, «No se pudo revisar conflictos»)
Causa comprobada: el JAR por defecto de `iniciar-demo.ps1` (`%LOCALAPPDATA%\IncideSec\build-aislado\backend-0.0.1-SNAPSHOT.jar`, 2026-11-16 20:31) era anterior al commit `8c754a9`: sin el campo `sincronizacion` ni `GET …/conflictos`. Se reconstruyó (2026-11-17 19:03) con `mvn -B -ntp -f backend\pom.xml "-Dincidesec.build.dir=%LOCALAPPDATA%\IncideSec\build-aislado" -DskipTests package`; **hay que reiniciar el backend** (detenerlo y ejecutar `.\deploy\demo-windows\iniciar-demo.ps1`) para que lo use. La interfaz ahora muestra «Sincronización desconocida» si el servidor no la informa y un error real si fallan los conflictos.
