# demo-correo — Dovecot AUXILIAR para ver el correo entregado en Thunderbird

**No es parte de IncideSec.** Es un IMAP de **solo lectura** (127.0.0.1:1143, sin root, sin TLS porque solo escucha en loopback y se alcanza por el túnel ssh) sobre los buzones Maildir que **entrega el SMTP Java**. Ve únicamente `buzones/<dirección>/`: nunca la cola, los originales, el outbox ni los retenidos. El Dovecot del paquete (`/etc/dovecot`) **no se reactiva**. Guía de uso paso a paso: `DEMO_CORREO.md`.

| Archivo | Qué es |
|---|---|
| `demo-correo.sh` | Orquestador (bash). Subcomandos abajo. |
| `dovecot-incidesec.conf.plantilla` | Configuración de Dovecot 2.3.x con marcadores `@…@` que el script sustituye. |
| `DEMO_CORREO.md` | Procedimiento de demostración (Thunderbird, cuentas, comprobaciones). |

## Subcomandos de `demo-correo.sh`
| Orden | Efecto | Cambia algo |
|---|---|---|
| `inspeccionar` | Versiones, ruta de buzones, estructura Maildir, puertos 2530/1143. | no |
| `usuarios` | Crea las cuentas IMAP de `laboratorio-a.test` (+ buzones históricos) con contraseña aleatoria propia; guarda hash y claves en archivos 0600; **nunca imprime** contraseñas. Si la cuenta ya existe **no** cambia su clave. | sí (crea cuentas nuevas) |
| `configurar` | Genera `~/.config/incidesec/demo-correo/dovecot.conf` desde la plantilla y la valida con `doveconf -n`. No arranca nada. | solo archivos de configuración |
| `iniciar` / `detener` / `estado` | Un Dovecot **de usuario** en 127.0.0.1:1143; no inicia otro si el 1143 ya escucha; `detener` solo mata el suyo (PID propio). | sí / no |
| `servicio` | Alternativa persistente: unidad systemd **de usuario** (ver `../systemd/`). Detiene antes la instancia manual y no duplica. | sí |
| `permisos` | **Solo lectura**: permisos efectivos y alcance de otros usuarios; avisa si la configuración mencionara la cola. | no |
| `probar <dirección>` | Login IMAP real y conteo de INBOX (sin imprimir la contraseña). | no |
| `contrasena <dirección>` | Muestra la contraseña de **esa** cuenta para pegarla en Thunderbird. | no |

## Explicación del script (bloques; ~125 líneas)
- **`set -u`**: una variable no definida es un error (evita borrar/leer rutas vacías por un typo).
- **Variables**: `AQUI` carpeta del script; `LAB`/`BUZ` buzones del SMTP (`~/incidesec-lab/smtp/buzones`, reemplazables por `INCIDESEC_LAB_DIR`/`INCIDESEC_BUZONES`); `DIR` = `~/.config/incidesec/demo-correo` (`chmod 700`); `DOMINIO=laboratorio-a.test`; `CUENTAS` = las acordadas (admin, ventas, contabilidad, soporte, proveedor) más los históricos `buzon@lab.invalid` y `postmaster@lab.invalid` (se conservan para ver correo ya entregado).
- **`cmd_usuarios`**: el hash se calcula con `openssl passwd -6 -stdin` (**contraseña por stdin, no por argv**: no queda en la lista de procesos). No usa `doveadm pw` porque lee la configuración del paquete e intenta un socket de root (`/run/dovecot/stats-writer`: causa probable del «Permission denied» histórico). Formato `usuario:{SHA512-CRYPT}hash`.
- **`cmd_configurar`**: `sed` sustituye `@DIR@`, `@BUZONES@`, `@USUARIO@`, `@UID@`, `@GID@`, `@HOME@`; crea `run/` y `state/` (700); `doveconf -c … -n` valida.
- **`cmd_iniciar`**: exige configuración previa; si `ss -ltn '( sport = :1143 )'` ya ve el puerto no arranca otro; arranca `dovecot -c …` y comprueba que el puerto escuche (si no, indica el log).
- **`cmd_servicio`**: ver `../systemd/README.md` y `../systemd/incidesec-dovecot.service.referencia`; usa `Restart=on-failure` y `ExecStart=dovecot -F -c …` (`-F` = primer plano, lo que systemd necesita).
- **`cmd_permisos`**: `namei -l` muestra la cadena de directorios; `stat` los modos esperados (directorios 700 salvo `run` 755, que Dovecot fija a propósito; secretos 600); `find -perm /o+rwx` lista lo accesible por otros (vacío = nada).
- **`cmd_probar`**: un Python mínimo (`imaplib`) con usuario y clave por **variables de entorno** (no por argumentos) abre `INBOX` en modo solo lectura.
- **Despacho (`case`)**: elige el subcomando; sin argumento muestra la ayuda de la cabecera.

## Explicación de la plantilla (`dovecot-incidesec.conf.plantilla`)
| Directiva | Para qué |
|---|---|
| `protocols = imap`, `listen = 127.0.0.1` | solo IMAP y solo loopback: sin LMTP, POP3, submission ni relay |
| `base_dir`, `state_dir`, `log_path` en `@DIR@` | instancia **propia**, sin tocar `/var` ni `/run` del sistema |
| `default_internal_user/group`, `first/last_valid_uid/gid` = usuario actual | corre sin root y **solo** con el uid del propietario |
| `ssl = no`, `disable_plaintext_auth = no`, `auth_mechanisms = plain login` | sin TLS porque es loopback + túnel ssh; autenticación simple |
| `mail_location = maildir:@BUZONES@/%u` | cada usuario (`%u` = su dirección) ve **solo** su Maildir |
| `mmap_disable = yes`, `lock_method = dotlock` | compatible con el Maildir que escribe el SMTP Java (sin bloqueos mmap) |
| `namespace inbox { … }` con `Drafts/Sent/Trash` automáticos | carpetas que Thunderbird espera; `separator = .` |
| `passdb passwd-file` (`SHA512-CRYPT`) | contraseñas **propias** por buzón en `usuarios.passwd` (0600); **sin PAM**: los usuarios de Linux no pueden iniciar sesión |
| `userdb static` | uid/gid fijos y `home=@BUZONES@/%u` |
| `service imap-login` 127.0.0.1:1143; `imaps` puerto 0 | solo el puerto 1143; el TLS (993) queda deshabilitado |
| `service auth` / `auth-worker` con el usuario propio; `chroot =` | sin privilegios elevados |

## Seguridad, errores y recuperación
- Dovecot marca «leído» moviendo `new/` → `cur/` con `:2,S`; la entrega del SMTP ya lo tolera (busca por prefijo).
- Errores: «Primero: configurar» (falta `dovecot.conf`); «1143 ya escucha» (hay otra instancia: no se inicia otra); «no arrancó: vea `dovecot.log`».
- Recuperación: `permisos` (solo lectura) → `configurar` → `iniciar`. La cola y el Maildir no se tocan nunca.
