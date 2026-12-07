# Demostracion grafica de correo (escenario 01-local, organizacion A: laboratorio-a.test)

Herramientas AUXILIARES (no son software desarrollado en IncideSec): Thunderbird (cliente) y Dovecot (IMAP de solo lectura sobre los buzones que ya entrego el SMTP Java).
El SMTP Java sigue siendo el unico receptor: Thunderbird envia a el; Dovecot nunca recibe ni reenvia correo ni ve cola, originales, retenidos ni bloqueados.

## Hechos leidos del codigo (no supuestos)
- El SMTP Java escucha en 127.0.0.1:2530, **sin SMTP AUTH** (solo STARTTLS opcional). Por eso solo se alcanza en loopback o por el tunel ssh administrado; nunca se expone.
- Acepta `RCPT TO` solo de `--destinatarios` (resto 550 = antirelay). `.test` es dominio reservado (RFC 2606): aceptado en el perfil local sin DNS publico.
- Maildir real: `~/incidesec-lab/smtp/buzones/<direccion>/{tmp,new,cur}`, archivos `<id>.<n>.incidesec` publicados por rename atomico. Es un Maildir estandar por buzon: Dovecot lo lee con `maildir:<buzones>/%u`.
  Al leer, Dovecot mueve `new/`→`cur/` con `:2,S`; `EntregaMaildir.yaEntregado` ya busca por prefijo en `cur/`, asi que una reentrega no duplica. El **original** (evidencia) queda en la cola, intacto.
- Destinatarios de laboratorio añadidos al DEFAULT de `smtp/scripts/lab/operar-smtp.sh` (los historicos se conservan): admin, ventas, contabilidad, soporte, proveedor `@laboratorio-a.test`.
- La autenticacion SPF/DKIM/DMARC de `.test` sera NONE/lab (sin DNS publico). No se falsea: es el resultado real del laboratorio.

## 1. Ubuntu: inspeccion (solo lectura) y reinicio del SMTP con los destinatarios
```
cd ~/proyectos/incidesec && git pull --ff-only
bash escenarios/01-local/ubuntu/demo-correo/demo-correo.sh inspeccionar
bash escenarios/01-local/ubuntu/smtp.sh config          # comprueba Destinatarios, Maildir y JAR efectivos
bash escenarios/01-local/ubuntu/smtp.sh detener && bash escenarios/01-local/ubuntu/smtp.sh iniciar
```
(Si `INCIDESEC_SMTP_DESTINATARIOS` ya esta exportada en su sesion, incluya ahi los cinco `@laboratorio-a.test`; la cola y los buzones historicos no se tocan.)

## 2. Instalar Dovecot (REQUIERE SU AUTORIZACION; solo paquetes de Ubuntu, sin Postfix/Rspamd)
```
sudo apt install dovecot-core dovecot-imapd
sudo systemctl disable --now dovecot      # el servicio del paquete (143/993 en todas las interfaces) NO se usa; se usa la instancia propia en 127.0.0.1:1143
bash escenarios/01-local/ubuntu/demo-correo/demo-correo.sh usuarios      # cuentas IMAP propias, contrasena aleatoria por buzon (no se imprime)
bash escenarios/01-local/ubuntu/demo-correo/demo-correo.sh configurar    # valida la config con doveconf
bash escenarios/01-local/ubuntu/demo-correo/demo-correo.sh iniciar
```
Contrasena de una cuenta (para pegarla en Thunderbird): `bash .../demo-correo.sh contrasena admin@laboratorio-a.test`.

## 3. Thunderbird: donde y como
Opcion elegida: **Thunderbird en Windows por la MISMA sesion ssh administrada** (una sola ventana de contrasena). En `%LOCALAPPDATA%\IncideSec\ubuntu.cmd` agregue la linea `set INCIDESEC_TUNEL_CORREO=1` y ejecute `Iniciar.bat`:
se añaden solo los reenvios que faltan `-L 127.0.0.1:2530` (SMTP) y `-L 127.0.0.1:1143` (IMAP); `Estado.bat` los muestra con su saludo `220` / `* OK`. Alternativa sin tunel: Thunderbird en el propio Ubuntu apuntando a `localhost`.

Cuenta 1 (`ventas@laboratorio-a.test`) y cuenta 2 (`admin@laboratorio-a.test`), cada una:
- Entrada: IMAP, servidor `localhost`, puerto **1143**, seguridad **Ninguna**, autenticacion contrasena normal, usuario = la direccion completa, contrasena = la de `demo-correo.sh contrasena`.
- Saliente: SMTP, servidor `localhost`, puerto **2530**, seguridad **Ninguna**, autenticacion **Ninguna** (el SMTP Java no ofrece AUTH; Thunderbird advertira que no hay cifrado: es loopback/tunel). **No** use smtp.gmail.com para estas pruebas.

## 4. Casos graficos (evidencia: Thunderbird + `smtp.sh logs` + pantalla de IncideSec)
1. Legitimo: ventas → admin, texto cotidiano. Esperado: aparece en la bandeja de admin; sin ruido en Señales.
2. Retencion: politica Retener sobre `proveedor@laboratorio-a.test`; envie desde proveedor. Esperado: NO llega a Thunderbird; aparece en Correo retenido.
3. Liberacion: libere (directa o solicitud+aprobacion). Esperado: llega UNA vez a Thunderbird.
4. Advertencia: politica Advertir; Thunderbird → «Ver origen» muestra la cabecera de advertencia real.
5. Bloqueo: politica Bloquear sobre un remitente propio inocuo. Esperado: no llega a Thunderbird; IncideSec registra la decision.
6. IA: politica Retener con la casilla IA marcada y sin marcar, mismos datos.
7. Destinatario inexistente: enviar a `nadie@laboratorio-a.test` → 550.
8. Antirelay: enviar a un dominio externo → 550.
9. Recuperacion: detenga el backend un momento, envie, reinicie: la cola durable reevalua sin duplicados.

## 5. Estado
Implementado: destinatarios de laboratorio, reenvios opcionales en `tuneles.ps1` (autoprueba `Probar`: TODO OK), `demo-correo.sh` y plantilla Dovecot (sintaxis `bash -n` OK).
NO validado fisicamente: instalacion y arranque de Dovecot, Thunderbird, los 9 casos. Dovecot sin root con `mail_uid` propio es la configuracion mas simple; si `doveconf` la rechaza, el mensaje de error indica la directiva a ajustar.
