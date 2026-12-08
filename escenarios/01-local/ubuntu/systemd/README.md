# Persistencia de SMTP y Dovecot en Ubuntu (propuesta; NO instalada)

**Evidencia (2026-12-07):** `uptime -s` = 13:24:13; `systemctl --user status incidesec-dovecot.service` = «could not be found»; `journalctl --user -u incidesec-dovecot.service` = sin entradas; `loginctl show-user` = `State=active`, `Linger=no`. Ubuntu arrancó a las 13:24 y SMTP/Dovecot (procesos lanzados a mano con `nohup`) no volvieron a arrancar. **Causa probable, no demostrada:** no existe ninguna unidad ni mecanismo de arranque; el reinicio mató los procesos manuales.

## Piezas
| Archivo | Qué hace |
|---|---|
| `incidesec-smtp.service` | unidad de usuario del SMTP: `Type=simple` + `smtp.sh primer-plano` (Java es el proceso principal; `Restart=on-failure`; no duplica) |
| Dovecot | ya implementado: `bash escenarios/01-local/ubuntu/demo-correo/demo-correo.sh servicio` crea `~/.config/systemd/user/incidesec-dovecot.service` (`Restart=on-failure`), detiene antes la instancia manual y NO duplica |

## Procedimiento (el propietario, consola Ubuntu; ningún paso pide contraseñas en el chat)
1. Estado previo: `bash escenarios/01-local/ubuntu/estado.sh` y `ss -ltn | grep -E '2530|1143'`.
2. Copiar la unidad: `mkdir -p ~/.config/systemd/user && cp escenarios/01-local/ubuntu/systemd/incidesec-smtp.service ~/.config/systemd/user/ && systemctl --user daemon-reload`.
3. Transición SMTP: `bash escenarios/01-local/ubuntu/smtp.sh detener` (la cola y el Maildir se conservan) y `systemctl --user enable --now incidesec-smtp.service`; comprobar `systemctl --user status incidesec-smtp.service`, `ss -ltn | grep 2530` y que el backend vuelva a responder 401 por 18080.
4. Dovecot: `bash escenarios/01-local/ubuntu/demo-correo/demo-correo.sh servicio` y `systemctl --user status incidesec-dovecot.service`.
5. Sin `linger`, las unidades de usuario arrancan al abrir sesión y se detienen al cerrar la última. Para que arranquen al encender el equipo sin sesión: `loginctl enable-linger $(id -un)` (**NO autorizado todavía**; requiere este procedimiento, su verificación y su rollback aprobados).

## Verificación y rollback
Reiniciar sesión y comprobar `systemctl --user is-active incidesec-smtp incidesec-dovecot`. Rollback: `systemctl --user disable --now incidesec-smtp.service incidesec-dovecot.service && rm ~/.config/systemd/user/incidesec-smtp.service ~/.config/systemd/user/incidesec-dovecot.service && systemctl --user daemon-reload && loginctl disable-linger $(id -un)`. La cola, el Maildir, las claves y las cuentas no se tocan; arrancar a mano con `smtp.sh iniciar` y `demo-correo.sh iniciar`.

## Observaciones del registro SMTP (15:24–15:51)
Arranque correcto (políticas v10, evaluación obligatoria, recuperación de cola válidos=3, escucha 127.0.0.1:2530). Los `IOException` de ORDENES (15:51:46) y VEREDICTOS (15:51:50) coinciden con la actualización del backend (el JAR nuevo arrancó a las 15:51:45) y los canales reintentan; los `EOFException` en SALUDO son compatibles con comprobaciones de conectividad que abren y cierran sin enviar. No se afirma otra causa.

## Solicitud agrupada de autorización (S98) — unidades de usuario + linger
**No instalado. No se detuvo ningún proceso. Se pide autorizar, en una sola decisión y en este orden:**
1. **Unidades de usuario** `incidesec-smtp.service` (archivo de esta carpeta) e `incidesec-dovecot.service` (la genera `demo-correo.sh servicio`; copia de lectura: `incidesec-dovecot.service.referencia`). Sin root, sin tocar `/etc`.
2. **`loginctl enable-linger <usuario>`** (única acción con efecto de sistema): hace que las unidades arranquen al encender el equipo sin sesión abierta.
- **Impacto:** el SMTP y el Dovecot auxiliar pasan de procesos manuales (`nohup`) a servicios que sobreviven al reinicio. Durante la transición hay un corte de segundos del puerto 2530 (el SMTP encola y reintenta; no se pierde correo ya encolado: la cola durable y el Maildir no se tocan).
- **Qué NO hace:** no reactiva el Dovecot del paquete, no crea ni borra cuentas, no borra cola ni Maildir, no abre puertos fuera de 127.0.0.1, no usa root, no cambia DNS/MX.
- **Orden y comandos (consola Ubuntu, el propietario):** (a) estado previo `bash escenarios/01-local/ubuntu/estado.sh; ss -ltn | grep -E '2530|1143'`; (b) pasos 2–4 del procedimiento de arriba; (c) solo después `loginctl enable-linger $(id -un)`.
- **Verificación:** `systemctl --user is-active incidesec-smtp incidesec-dovecot` = `active active`; `loginctl show-user $(id -un) -p Linger` = `Linger=yes`; reiniciar Ubuntu y comprobar `ss -ltn | grep -E '2530|1143'` y que el backend vuelva a entregar (401 en `/api/auth/me` por el túnel, y un correo de prueba llega al Maildir).
- **Rollback:** el de arriba (`disable --now`, borrar las dos unidades, `daemon-reload`, `loginctl disable-linger`); luego `bash escenarios/01-local/ubuntu/smtp.sh iniciar` y `demo-correo.sh iniciar`.
- **Si Windows o el backend están apagados:** el SMTP sigue aceptando correo y lo deja en la cola durable; las evaluaciones/órdenes se reintentan cuando el backend vuelve por el túnel (los canales reintentan). Nada se entrega sin evaluar mientras la evaluación sea obligatoria.

## AUTORIZADO (S99) — comandos exactos para el propietario (consola Ubuntu; ninguna contraseña por el chat)
```bash
cd ~/proyectos/incidesec && git pull --ff-only                      # trae los scripts
bash escenarios/01-local/ubuntu/systemd/instalar-persistencia.sh    # unidades de usuario + verificación (SIN linger)
bash escenarios/01-local/ubuntu/systemd/instalar-persistencia.sh --linger   # solo cuando lo anterior salió OK: habilita linger (puede pedir SU contraseña en esa consola)
```
Rollback: `bash escenarios/01-local/ubuntu/systemd/revertir-persistencia.sh [--linger]`.
Qué comprueba el instalador: usuario no root, systemd de usuario operativo, repositorio en `~/proyectos/incidesec`, Dovecot auxiliar configurado; que **no haya duplicados** (un solo proceso SMTP, no se reinicia lo ya activo); que 2530 y 1143 escuchen **solo en 127.0.0.1**. No toca cola, Maildir, cuentas, claves, Wazuh ni firewall.
Pruebas posteriores (sin reiniciar el equipo): (1) `systemctl --user is-active incidesec-smtp incidesec-dovecot` → `active active`; (2) **reinicio de la unidad**: `systemctl --user restart incidesec-smtp` y volver a comprobar 2530 y que el backend vuelva a recibir entregas; (3) **recuperación automática (S100)**: la unidad es `Type=simple` y ejecuta `smtp.sh primer-plano`, que hace `exec java …`: el **proceso principal de la unidad ES Java**, y `Restart=on-failure` (10 s, máx. 5 en 5 min) lo reinicia si muere. Prueba: `systemctl --user show incidesec-smtp -p MainPID` (anote el PID) → `kill -9 <ese PID>` → espere ~12 s → `systemctl --user show incidesec-smtp -p MainPID,NRestarts,ActiveState` debe mostrar **otro PID**, `NRestarts=1` y `active`; `ss -ltn | grep 2530` debe volver a escuchar y la cola/Maildir siguen intactos (se recuperan al arrancar). Sin duplicados: `primer-plano` se niega a arrancar si ya hay otro SMTP de IncideSec o el 2530 está ocupado; con la unidad activa use `systemctl --user start|stop|restart`, no `smtp.sh iniciar/detener`. Un `stop` normal envía SIGTERM (apagado ordenado; el código 143 cuenta como éxito); el Dovecot auxiliar también tiene `Restart=on-failure`; (4) **cerrar la consola** y abrir otra: siguen `active`; (5) logs: `journalctl --user -u incidesec-smtp -n 50` y `bash escenarios/01-local/ubuntu/smtp.sh logs`; (6) comunicación con el backend: `bash escenarios/01-local/ubuntu/estado.sh` (401 por 127.0.0.1:18080) y en Windows `escenarios\01-local\ssh\Estado.bat`. Con `linger`, también tras cerrar la última sesión; la prueba con reinicio completo del equipo queda para después (no es obligatoria para la comprobación inicial).

## Corrección S100 sobre `oneshot`
La versión anterior de `incidesec-smtp.service` era `Type=oneshot` + `RemainAfterExit=yes` (wrapper de `smtp.sh iniciar`): systemd daba la unidad por «activa» aunque Java muriera, **sin recuperación automática**. Se sustituyó por `Type=simple` supervisando Java directamente (ver arriba). Antes de instalar, el instalador detiene **solo** el SMTP lanzado a mano (`smtp.sh detener`: SIGTERM, cola y Maildir intactos). Sigue sin probarse en Ubuntu: lo ejecuta el propietario.
