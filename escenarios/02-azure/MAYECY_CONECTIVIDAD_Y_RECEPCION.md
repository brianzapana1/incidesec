# Mayecy — conectividad autenticada y recepción real (PREPARADO, NO DESPLEGADO)

Un solo backend de negocio (el central, en Windows). Mayecy tiene SU VM con SU SMTP Java, SU cola durable, SU Maildir y SU Dovecot. Nada de esto está activo hasta que el propietario autorice recursos Azure, DNS y MX.

## 1. Tres rutas, cada una con su propio túnel SSH (usuario y clave SSH propios de la VM de Mayecy; sin puertos públicos)

| Ruta | Sentido | Puerto en el equipo central | Puerto en la VM de Mayecy |
|---|---|---|---|
| Ingesta/órdenes (SMTP → backend) | `-R` | backend `127.0.0.1:18090` | `127.0.0.1:18081` (`INCIDESEC_F8_URL=http://127.0.0.1:18081/api/ingesta/correo`) |
| OTP e invitaciones (backend → SMTP) | `-L` | `127.0.0.1:2531` | SMTP de Mayecy `127.0.0.1:2525` |
| Thunderbird (IMAP) | `-L` | `127.0.0.1:1144` | Dovecot de Mayecy `127.0.0.1:1143` |

El puerto 2530 sigue siendo SOLO el SMTP de Laboratorio A. Los puertos 2531 y 1144 son de Mayecy: nunca se mezclan.

## 2. Autorización por organización (no por sufijo)
- El backend enruta OTP e invitaciones con una TABLA explícita de dominio → SMTP propio:
  `INCIDESEC_MFA_ENTREGA_PRIVADA_RUTAS="laboratorio-a.test=127.0.0.1:2530,mayecy.test=127.0.0.1:2531"` (propiedad `incidesec.mfa.entrega-privada.rutas`). Todo host debe ser loopback; un dominio `.test` que no figure NO se enruta (se rechaza con `SMTP_DESTINO_RESERVADO`); un dominio repetido es un error de arranque.
- La ingesta de Mayecy se autentica con claves API **creadas en IncideSec para la organización Mayecy** (ámbitos INGESTA y ORDENES). Una clave de Mayecy no puede leer ni enviar eventos de Laboratorio A (la organización sale de la clave).
- El Service Token de Cloudflare (si se usa HTTPS en vez de SSH) es otra capa y NO sustituye la clave API.

## 3. Pasos físicos (cuando el propietario lo autorice)
1. En la VM: `git clone`/`pull --ff-only`, `mvn -B -ntp -f smtp/pom.xml clean verify`, `bash escenarios/02-azure/servidor/preparar-mayecy.sh --dominio mayecy.test --aplicar` (crea 3 buzones, contraseñas aleatorias en `~/.config/incidesec/demo-correo-mayecy/contrasenas.txt`, 0600).
2. En IncideSec: crear la organización Mayecy (SUPERADMIN), su fuente CORREO y las claves INGESTA/ORDENES; guardarlas en la VM en `~/.config/incidesec/smtp-mayecy` (0600).
3. Iniciar el SMTP de Mayecy con su cola (`INCIDESEC_LAB_DIR=$HOME/incidesec-mayecy/smtp INCIDESEC_SMTP_PUERTO=2525 INCIDESEC_F8_URL=http://127.0.0.1:18081/api/ingesta/correo bash escenarios/02-azure/servidor/smtp.sh iniciar`) y su Dovecot (`INCIDESEC_DEMO_DIR=... INCIDESEC_DEMO_DOMINIO=mayecy.test INCIDESEC_DEMO_CUENTAS="admin@mayecy.test ventas@mayecy.test soporte@mayecy.test" bash escenarios/01-local/ubuntu/demo-correo/demo-correo.sh iniciar`); persistencia con las unidades de usuario como en Ubuntu local.
4. En el equipo central, abrir los túneles hacia la VM (un `ssh -N` con los tres `-L/-R` de la tabla) y reiniciar el backend con `INCIDESEC_MFA_ENTREGA_PRIVADA_RUTAS` (lo fija `escenario-entorno.ps1` cuando se conecte; hoy no está cableado).
5. Thunderbird: cuenta IMAP `127.0.0.1:1144`, usuario `admin@mayecy.test` (o ventas/soporte), contraseña del archivo anterior, sin SSL (loopback por túnel); SMTP de envío: `127.0.0.1:2531` sin autenticación.

## 4. Recepción real desde Gmail (NO-GO hasta cumplirse TODO)
- Dominio PÚBLICO controlado y confirmado por el propietario (hoy NO: `mayecy.com` no está comprado/confirmado; se usa `mayecy.test`).
- Registro MX (y A/AAAA del host) del dominio o de un SUBDOMINIO de pruebas; **no se toca el MX raíz**.
- IP pública fija de la VM, NSG con TCP 25 **entrante**, firewall de la VM, redirección 25→2525 (`smtp/scripts/f9/reglas-nft-puerto25.nft.ejemplo`), STARTTLS con certificado del nombre del MX, destinatarios autorizados, antirelay, SPF/DKIM/DMARC del dominio. El puerto 25 saliente de Azure bloqueado NO impide recibir.
- Cloudflare proxy HTTP no transporta SMTP: los registros de correo van sin proxy.
- Prueba mínima: un correo legítimo desde Gmail a `ventas@<dominio>`; después casos benignos. No se declara recepción real mientras no se haya hecho.
