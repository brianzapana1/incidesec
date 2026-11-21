# Corrección del Lua en Ubuntu: `unexpected symbol near ']'` (2026-11-17)

Estado: corrección **IMPLEMENTADA en el repositorio y probada solo por una comprobación textual**; **NO VALIDADA en Rspamd** (no hay intérprete Lua en Windows). Lo valida `rspamadm configtest` en la VM, que ejecuta el estudiante.

## Causa

`gateway/rspamd/incidesec_politicas.lua`, línea 16, terminaba el comentario de cabecera con `]]]`. Un comentario `--[[ … ]]` cierra en el primer `]]`; el tercer `]` quedaba suelto y Lua lo rechaza (`unexpected symbol near ']'`). El defecto entró con el commit `47f228f`. Corrección: `]]]` pasa a `]]`. Sin otro cambio en el Lua.

Prueba de regresión: `gateway/adaptador/test_adaptador.py`, clase `LuaSintaxisTest` (falla si algún comentario largo deja texto tras su cierre; comprobada contra el defecto reintroducido). No sustituye a `configtest`.

## Qué hace el fallo hoy en la VM

`configtest` falla, pero Rspamd sigue ejecutándose con la configuración ya cargada. **No reinicie Rspamd antes de que `configtest` pase**: un reinicio con el archivo roto dejaría el filtro sin cargar el módulo. Postfix usa `milter_default_action=tempfail`: con Rspamd caído, el correo se difiere.

## Actualización segura (terminal SSH de `azureuser`)

Desde Windows, en la raíz del repositorio:

```powershell
scp -i <RUTA_CLAVE> gateway/rspamd/incidesec_politicas.lua azureuser@<IP_VM>:/tmp/incidesec_politicas.lua
```

En la VM:

```bash
LUA=/etc/rspamd/lua.local.d/incidesec_politicas.lua
sed -i 's/\r$//' /tmp/incidesec_politicas.lua                 # quita CRLF de Windows
sed -n 16p /tmp/incidesec_politicas.lua                       # esperado exactamente: ]]
sha256sum /tmp/incidesec_politicas.lua                        # esperado: f5a6a4a638f35860cdca5e5ca9c6a1417a43d4e7036a88110a90af7c365192fe

# 1. Respaldo (conserva la versión rota para el registro)
sudo cp -a "$LUA" /root/incidesec_politicas.lua.$(date +%F-%H%M).previo
ls -l /root/incidesec_politicas.lua.*.previo

# 2. Instalar y probar ANTES de reiniciar
sudo install -o root -g root -m 0644 /tmp/incidesec_politicas.lua "$LUA"
sudo rspamadm configtest 2>&1 | tail -20                      # esperado: syntax OK
```

Si `configtest` NO dice `syntax OK`: no reinicie; vaya a «Rollback» y envíe la salida completa.

Si dice `syntax OK`:

```bash
ROOT_LOG=/var/log/rspamd/rspamd.log
OFFSET=$(sudo stat -c %s "$ROOT_LOG")
sudo systemctl restart rspamd && sleep 5
systemctl is-active rspamd postfix redis-server               # esperado: tres "active"
sudo tail -c +$((OFFSET+1)) "$ROOT_LOG" | grep -i incidesec   # esperado: "incidesec: N politicas cargadas ..."
sudo rspamadm configdump actions | grep -A2 quarantine        # esperado: quarantine con no_threshold
sudo ss -ltnp | grep -E ':(25|11332)\b'                       # Postfix solo en 127.0.0.1; el milter en 127.0.0.1:11332
```

Riesgo: el reinicio interrumpe el análisis unos segundos (Postfix difiere por `tempfail`). Esto no cambia puertos, DNS ni MX.

## Rollback

```bash
sudo cp -a /root/incidesec_politicas.lua.<FECHA>.previo "$LUA"
sudo rspamadm configtest 2>&1 | tail -5
```

Si el `.previo` es la versión con `]]]`, `configtest` seguirá fallando: es el estado de partida, no una regresión. Para tener Rspamd sin el módulo mientras se investiga, mueva el archivo fuera de `/etc/rspamd/lua.local.d/` (`sudo mv "$LUA" /root/incidesec_politicas.lua.fuera`), ejecute `configtest` y, solo si pasa, reinicie. Sin el módulo no se aplica ninguna política de IncideSec (el análisis normal sigue).

## Después

Con `configtest` en `syntax OK` y la línea `politicas cargadas`, siguen los pasos de `docs/pruebas/2026-11-16/INFORME_SMTP06A_HOLD_REAL.md` §7.1 a §7.3 (caso positivo con el Lua nuevo, caso negativo y restauración). Hasta entonces el Lua actual figura como **NO VALIDADO**.
