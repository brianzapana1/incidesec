# Demostracion grafica de correo (escenario 01-local, organizacion A: laboratorio-a.test)

Herramientas AUXILIARES (no son software desarrollado en IncideSec): **Thunderbird en Windows** (ya instalado: `C:\Users\zapan\AppData\Local\Mozilla Thunderbird\thunderbird.exe`) y **Dovecot en Ubuntu**
(IMAP privado sobre los buzones ya entregados). El SMTP Java sigue siendo el unico receptor: Thunderbird le envia por el tunel; Dovecot no recibe ni reenvia correo y su configuracion no referencia cola, originales ni retenidos.
**Precision: NO es «solo lectura».** Dovecot SI escribe en el Maildir del usuario: marca leido (`new/`→`cur/` con `:2,S`), crea `.Sent`, `.Drafts`, `.Trash` y permite borrar. No existe una ACL de solo lectura. Lo que un cliente guarde por IMAP (borradores, enviados, copias) NO es una entrega autorizada por el gateway; la evidencia original queda en la cola del SMTP y la deduplicacion (`yaEntregado`) busca por prefijo de nombre en `new/` y `cur/`.

## Hechos leidos del codigo (no supuestos)
- SMTP Java: `127.0.0.1:2530`, **sin SMTP AUTH** (solo STARTTLS opcional). Solo se alcanza en loopback o por el tunel ssh.
- Anuncia `SIZE` y **no** anuncia 8BITMIME: un octeto ≥ 0x80 en DATA se rechaza con `550 5.6.0`. Thunderbird debe enviar 7 bits → ver el ajuste `mail.strictly_mime` abajo.
- Destinatarios aceptados = `--destinatarios`; el resto 550 (antirelay). `.test` es dominio reservado (RFC 2606).
- Maildir real: `~/incidesec-lab/smtp/buzones/<direccion>/{tmp,new,cur}` (hoy existen `buzon@lab.invalid` y `postmaster@lab.invalid`), archivos `<id>.<n>.incidesec` publicados por rename atomico: es un Maildir estandar por buzon, apto para `maildir:<buzones>/%u`.
  Dovecot mueve `new/`→`cur/` con `:2,S` al leer; `EntregaMaildir.yaEntregado` busca por prefijo en `cur/`, asi que una reentrega no duplica. El **original** queda en la cola, intacto.
- SPF/DKIM/DMARC de `.test`: NONE (sin DNS publico). Resultado real del laboratorio; no se falsea.
- Limite de aislamiento (NO es aislamiento fuerte del sistema operativo): Dovecot corre con TU mismo usuario de Ubuntu (instancia propia, sin root) y su configuracion solo apunta a `buzones/<direccion>`. La separacion es de configuracion, no de usuario del sistema; no hay `chmod 777` ni acceso a otros `/home`.

## 1. Ubuntu — actualizar y revisar (solo lectura)
```
cd ~/proyectos/incidesec && git pull --ff-only
bash escenarios/01-local/ubuntu/demo-correo/demo-correo.sh inspeccionar
```

## 2. Ubuntu — SMTP con los destinatarios de laboratorio (conserva cola y buzones historicos)
```
bash escenarios/01-local/ubuntu/smtp.sh config      # verifique la linea «Destinatarios» (incluye los 5 @laboratorio-a.test y los 2 historicos)
bash escenarios/01-local/ubuntu/smtp.sh detener && bash escenarios/01-local/ubuntu/smtp.sh iniciar
bash escenarios/01-local/ubuntu/smtp.sh estado
```
Si exporto `INCIDESEC_SMTP_DESTINATARIOS` en su sesion, esa variable manda sobre el default: incluya ahi los 7 destinatarios.

## 3. Ubuntu — Dovecot YA instalado (2.3.21, Ubuntu 24.04): NO reinstalar; asegurar y configurar
Versiones: `dovecot-core` y `dovecot-imapd` 1:2.3.21+dfsg1-2ubuntu6.5 (+ `libexttextcat-2.0-0`, `libexttextcat-data`). La config es de la rama **2.3** (la 2.4 usa otra sintaxis).
**Primero apague el servicio del paquete**: con su configuracion por defecto escucha en todas las interfaces y autentica contra PAM (usuarios de Linux). No se usa: se usa una instancia propia.
```
sudo systemctl disable --now dovecot dovecot.socket 2>/dev/null; systemctl is-active dovecot      # debe decir inactive
ss -ltn | grep -E ':(143|993|110|995)' || echo "ningun puerto IMAP/POP3 del paquete escuchando"
D=escenarios/01-local/ubuntu/demo-correo/demo-correo.sh
bash $D usuarios       # 7 cuentas IMAP, contrasena aleatoria por buzon en ~/.config/incidesec/demo-correo/contrasenas.txt (0600); no se imprime
bash $D configurar     # genera ~/.config/incidesec/demo-correo/dovecot.conf y lo valida con doveconf (2.3)
bash $D iniciar        # instancia propia, sin root, en 127.0.0.1:1143
```
Persistente (opcional, sin root): `bash $D servicio` (unidad systemd de usuario `incidesec-dovecot.service`; `loginctl enable-linger $(id -un)` si debe arrancar sin sesion).
Verificacion (sin Thunderbird):
```
bash $D estado                                          # IMAP auxiliar: ACTIVO 127.0.0.1:1143
ss -ltnp | grep -E ':1143'                            # SOLO 127.0.0.1:1143, proceso dovecot
bash $D probar buzon@lab.invalid                        # IMAP OK ... mensajes en INBOX = N  (el mensaje historico entregado)
ss -ltn | grep -E ':(143|993|110|995)' || echo ok     # nada del paquete
tail -n 20 ~/.config/incidesec/demo-correo/dovecot.log   # sin «Fatal»
```
Permisos: el script crea `~/.config/incidesec/demo-correo` en 0700 y los archivos de usuarios/contrasenas en 0600; cada buzon nuevo en 0700. No ejecute `chmod -R` sobre `~/incidesec-lab/smtp`.
Si `configurar` o `iniciar` fallan, pegue el mensaje de `doveconf`/`dovecot.log`: nombra la directiva.
Contrasena de una cuenta (para Thunderbird): `bash $D contrasena admin@laboratorio-a.test`.

## 4. Windows — reenvios dentro de la UNICA sesion ssh administrada
En `%LOCALAPPDATA%\IncideSec\ubuntu.cmd` agregue la linea:
```
set INCIDESEC_TUNEL_CORREO=1
```
y ejecute `Iniciar.bat` (idempotente; si la sesion ya existe, solo añade los reenvios que faltan; la contrasena de Ubuntu se escribe una vez en la ventana ssh). `Estado.bat` debe mostrar
`SMTP Java 2530` e `IMAP auxiliar 1143` en SANO (saludo `220` / `* OK`). Si alguno sale CAIDO, no hay servicio detras: revise los pasos 2 y 3 (nada de ssh manual extra).

## 5. Thunderbird (Windows) — parametros definitivos
**Conserve la cuenta existente `brian.zapana@mayecy.com` (futura organizacion B): no la elimine ni la modifique.** Las cuentas de laboratorio son nuevas e independientes.
Menu → Nueva cuenta de correo → **Configurar manualmente**. Use `127.0.0.1` (NO `localhost`: en Windows resuelve primero a `::1` y el tunel solo enlaza IPv4).
Cuenta 1 `ventas@laboratorio-a.test`, cuenta 2 `admin@laboratorio-a.test`, cada una:

| | Servidor | Puerto | Seguridad | Autenticacion | Usuario |
|---|---|---|---|---|---|
| Entrada IMAP | `127.0.0.1` | `1143` | Ninguna | Contrasena normal | la direccion completa |
| Saliente SMTP | `127.0.0.1` | `2530` | Ninguna | Ninguna | (vacio) |

Contrasena IMAP: la de `demo-correo.sh contrasena <direccion>`. Thunderbird avisara que la conexion no esta cifrada: marque «Entiendo los riesgos» (es loopback + tunel ssh). **No** use smtp.gmail.com.
Ajuste obligatorio (por el 8-bit): Configuracion → General → Editor de configuracion → `mail.strictly_mime` = **true** (fuerza quoted-printable/base64; si no, un acento puede dar `550 5.6.0 8-bit data not allowed`).
Para ver el buzon historico, añada tambien `buzon@lab.invalid` por IMAP (solo entrada).

## 6. Casos graficos (evidencia: Thunderbird + `smtp.sh logs` + pantalla de IncideSec)
1. Legitimo: ventas → admin, texto cotidiano. Esperado: llega a admin; sin ruido en Señales.
2. Retencion: politica Retener sobre `proveedor@laboratorio-a.test` (cuenta solo de salida: use su remitente). Esperado: NO llega a Thunderbird; aparece en Correo retenido.
3. Liberacion: libere (directa o solicitud + aprobacion). Esperado: llega UNA vez.
4. Advertencia: politica Advertir; Thunderbird → «Ver origen» muestra la cabecera real.
5. Bloqueo: politica Bloquear sobre un remitente propio inocuo. Esperado: no llega; IncideSec registra la decision.
6. IA: politica Retener con la casilla IA marcada y sin marcar, mismos datos.
7. Destinatario inexistente `nadie@laboratorio-a.test` → 550.
8. Antirelay: destino externo → 550.
9. Recuperacion: detenga el backend un momento, envie, reinicie: la cola durable reevalua sin duplicados.

## 7. Estado
Implementado: destinatarios, reenvios en `tuneles.ps1` (autoprueba `Probar` OK), `demo-correo.sh` (+ `probar`), plantilla Dovecot sin POP3/LMTP (`bash -n` OK).
NO validado fisicamente: instalacion/arranque de Dovecot, login IMAP, Thunderbird y los 9 casos.

## 8. Causa de las advertencias observadas y auditoria de permisos
- `Error: net_connect_unix(/run/dovecot/stats-writer) failed: Permission denied` al crear usuarios: causa probable, `doveadm pw` lee la configuracion del PAQUETE (`/etc/dovecot`) y trata de usar el socket de estadisticas de root. No afecto a los hashes (la prueba `probar buzon@lab.invalid` paso). Desde esta version `usuarios` calcula el hash con `openssl passwd -6 -stdin` (la contrasena no pasa por argv y no depende de la config del paquete). Comprobacion opcional de la causa: `doveadm pw -s SHA512-CRYPT -p x 2>&1 | head -3`. No se oculto con `/dev/null` ni se cambiaron permisos de `/run/dovecot`.
- `Warning: Fixing permissions of .../demo-correo/run to be world-readable`: Dovecot fija `base_dir` a 0755 a proposito para que los procesos de login lleguen a sus sockets. Como el directorio padre es 0700, otros usuarios no pueden atravesarlo. Verifiquelo sin cambiar nada: `bash $D permisos` (cadena de directorios, modos, sockets, alcance de otros con `find -perm /o+rwx`; esperado vacio).
- Persistencia: `bash $D servicio` detiene primero la instancia manual (solo por su PID propio), comprueba que el 1143 quede libre y arranca `incidesec-dovecot.service` (systemd de usuario). `bash $D estado` indica «manual» o «servicio»; `bash $D detener` detiene el que corresponda. Tras un reinicio de Ubuntu el servicio arranca con la sesion del usuario; sin sesion abierta exige `loginctl enable-linger $(id -un)` (NO activado: requiere su autorizacion). `bash estado.sh` (raiz) muestra una seccion INFO del IMAP auxiliar y avisa si 143/993 escuchan fuera de loopback.
- Aislamiento entre buzones: la config usa `mail_location = maildir:<buzones>/%u` y `home` por usuario, asi que un usuario IMAP no lista el buzon de otro; se comprueba con `probar` de una cuenta y un `SELECT` de otro buzon (debe fallar). Para Azure se preparara un usuario del sistema dedicado con permisos minimos (aqui no existe).
