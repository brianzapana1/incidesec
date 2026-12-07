# Persistencia de SMTP y Dovecot en Ubuntu (propuesta; NO instalada)

**Evidencia (2026-12-07):** `uptime -s` = 13:24:13; `systemctl --user status incidesec-dovecot.service` = «could not be found»; `journalctl --user -u incidesec-dovecot.service` = sin entradas; `loginctl show-user` = `State=active`, `Linger=no`. Ubuntu arrancó a las 13:24 y SMTP/Dovecot (procesos lanzados a mano con `nohup`) no volvieron a arrancar. **Causa probable, no demostrada:** no existe ninguna unidad ni mecanismo de arranque; el reinicio mató los procesos manuales.

## Piezas
| Archivo | Qué hace |
|---|---|
| `incidesec-smtp.service` | unidad de usuario del SMTP (envuelve `smtp.sh iniciar/detener`; no duplica) |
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
