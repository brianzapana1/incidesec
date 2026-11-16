# Procedimiento: pruebas Linux del adaptador y del módulo Lua (sin tocar Postfix)

Estado: PREPARADO el 2026-11-16. **NO EJECUTADO.** Ninguna de estas pruebas se declara aprobada hasta que se ejecuten y se registre su salida.

## Para qué

En el equipo de desarrollo (Windows) quedaron sin ejecutar:

| Prueba | Archivo | Por qué no corrió en Windows |
|---|---|---|
| Cerrojo de una sola instancia (`flock`) | `gateway/adaptador/test_adaptador.py` → `CerrojoTest` | `fcntl` solo existe en POSIX |
| Dos adaptadores `ordenes` a la vez sobre el mismo spool; no repetir lo ejecutado tras un reinicio | `test_adaptador.py` → `DosProcesosTest` | Usa `fork` y `fcntl` |
| Lógica del módulo Lua (carga, validación, precedencia, condiciones, acciones, errores) | `gateway/rspamd/test_incidesec_politicas.lua` | No hay intérprete Lua en el equipo de desarrollo |

Las demás pruebas del adaptador (41 en total) sí corrieron en Windows: `python -m unittest test_adaptador` → `Ran 41 tests … OK (skipped=3)`; las 3 omitidas son las anteriores de Python.

## Garantías de seguridad de estas pruebas

- Todo usa **dobles**: un servidor de IncideSec falso (funciones Python) y un «Postfix» falso (una clase que registra las llamadas). **No se ejecuta `postqueue`, `postsuper`, `sudo` ni `systemctl`** de verdad. Se puede comprobar leyendo `Gateway`, `Ordenes` e `IncideSecOrdenes` en `test_adaptador.py`.
- Cada prueba trabaja en un directorio temporal propio (`tempfile`); no lee ni escribe `/var/spool`, `/var/lib`, `/etc` ni `/var/log`.
- No hace falta `sudo` ni ninguna clave: se ejecutan como usuario normal. **No** ejecutarlas como `root` ni como `incidesec-adaptador`.
- No se define ninguna variable `INCIDESEC_*`.
- Puede hacerse en **cualquier** Ubuntu (incluso una máquina que no sea el gateway). Si se hace en la VM del gateway, comprobar antes y después que la cola no cambió (§4).

## 1. Preparar un directorio temporal

Desde tu equipo, copia **solo** estos tres archivos (el módulo Lua se necesita junto a su prueba):

```powershell
scp -i <RUTA_CLAVE> gateway/adaptador/incidesec_adaptador.py gateway/adaptador/test_adaptador.py gateway/rspamd/incidesec_politicas.lua gateway/rspamd/test_incidesec_politicas.lua azureuser@57.156.57.102:/tmp/
```

En la máquina Ubuntu:

```bash
mkdir -p ~/pruebas-adaptador && cd ~/pruebas-adaptador
mv /tmp/incidesec_adaptador.py /tmp/test_adaptador.py /tmp/incidesec_politicas.lua /tmp/test_incidesec_politicas.lua .
python3 --version            # 3.11 o superior (Ubuntu 24.04 trae 3.12)
id -un                       # NO debe ser root
```

## 2. Antes: estado de la cola (solo si se ejecuta en la VM del gateway)

```bash
sudo postqueue -j | wc -l
sudo postqueue -j | grep -cE '"queue_name": ?"hold"'
```

Anota ambos números.

## 3. Ejecutar

```bash
# 3.1 Todo el adaptador (debe terminar OK; en Linux no debe haber pruebas omitidas por fcntl)
python3 -m unittest -v test_adaptador 2>&1 | tail -60

# 3.2 Solo las pruebas de concurrencia y cerrojo, para registrar su salida aparte
python3 -m unittest -v test_adaptador.CerrojoTest test_adaptador.DosProcesosTest

# 3.3 Repetirlas varias veces (la concurrencia puede fallar de forma intermitente)
for i in $(seq 1 10); do python3 -m unittest test_adaptador.DosProcesosTest 2>&1 | tail -1; done
```

Resultado esperado de 3.1: `Ran 41 tests … OK` con `skipped=0` (o solo omisiones ajenas a `fcntl`/`fork`). De 3.3: diez líneas `OK`.

Qué comprueba `DosProcesosTest.test_dos_procesos_a_la_vez_ejecutan_postsuper_una_sola_vez`: dos procesos llaman a `ejecutar_ordenes_exclusivo` sobre el **mismo** spool y el mismo pedido de IncideSec; el «postsuper» falso tarda 1,5 s. Sin el cerrojo, ambos lo ejecutarían (el segundo llega antes de que el primero guarde `ordenes-resueltas.json`). Con el cerrojo, el segundo devuelve `omitida: YA_EN_EJECUCION` y el archivo de marcas tiene **una** línea.

## 4. Prueba del módulo Lua (lógica, sin Rspamd)

```bash
sudo apt install -y lua5.4        # solo si no está (instalar un paquete es un cambio local; en la VM del gateway, preferir otra máquina)
lua5.4 test_incidesec_politicas.lua
echo "código de salida: $?"
```

Esperado: `N comprobaciones, 0 fallos` y código 0. Cada fallo imprime `FALLA: <nombre>`. La prueba sustituye `rspamd_logger`, `ucl`, `rspamd_cryptobox_hash`, `rspamd_config` y la tarea; **no prueba** Rspamd, el postfiltro real ni Postfix (eso es SMTP-06A). Escrita sin poder ejecutarla: si falla por un detalle del propio doble, corregir la prueba y registrarlo.

## 5. Después

Si se ejecutó en la VM del gateway: repetir los dos comandos de §2; los números deben ser idénticos. Borrar el directorio temporal: `rm -rf ~/pruebas-adaptador`.

## 6. Qué registrar

Guarda la salida de 3.1, 3.2, 3.3 y §4 (`script -q ~/pruebas-linux.log` antes de empezar y `exit` al terminar). Con ella se actualizan `docs/estado/ESTADO_ACTUAL.md` y `docs/estado/INFORME_ESPECIAL_SONNET_GATEWAY_2026-11-16.md` (de «NO PROBADO en Linux» a «PROBADO en Ubuntu 24.04, `<fecha>`»). Hasta entonces permanecen como **NO EJECUTADO**.

## Lo que estas pruebas NO cubren

- No prueban `flock` entre dos servicios `systemd` reales (se prueba entre dos procesos Python).
- No prueban el sudoers ni `incidesec-postsuper` con privilegios.
- No prueban Postfix, Rspamd ni el Milter reales.
