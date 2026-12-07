# F9 por IPv6: comprobar la recepcion SIN exponer el SMTP

Estado (2026-12-07): **NO-GO**. La IPv4 WAN del router (10.93.143.66) es privada y la IPv4 de salida es otra (166.114.138.241): hay traduccion aguas arriba y una
redireccion IPv4 del router no basta. IPv6 delegado `2800:cd0:1800:6100::/56`; la **salida** IPv6 funciona (curl -6); la **entrada** IPv6 NO esta comprobada.

Plan vigente (sin cambios): dominio `incidesec.mayecy.com`, host `mx-incidesec.mayecy.com`, buzones `admin@`, `administracion@`, `soporte@`. MX raiz de
`mayecy.com` intacto (`mx1.mayecy.com`). Nada de DNS, router ni firewall se toca hasta que cada paso de abajo tenga evidencia y el propietario lo autorice.

## 1. Lo que el SMTP Java ya hace (leido del codigo, no probado en red real)
- `--escucha=<IP literal>` acepta IPv4 e IPv6 (`Configuracion.literal`); rechaza `0.0.0.0`/`::` (direccion concreta siempre) y un nombre DNS.
- Escucha fuera de loopback = perfil publico: exige `--directorio-cola`, `--tls-almacen` y `--dominios-piloto` (`Principal`, lineas ~192-202).
- SPF acepta `ip6:`, el resolutor consulta A y AAAA y hace PTR por `ip6.arpa`; los destinatarios fuera de `--dominios-piloto` se rechazan (antirelay).
- **Pendiente de probar**: bind real a una IPv6 global, STARTTLS sobre IPv6 y puerto 25 sin root (necesita `setcap cap_net_bind_service` o un `authbind`;
  decision del propietario: no se instala nada sin autorizacion).

## 2. Diagnostico de solo lectura (Ubuntu, sin cambios)
```
cd ~/proyectos/incidesec && git pull --ff-only
bash smtp/scripts/f9/diagnostico-ipv6.sh --iface wlp4s0 --muestras 3 --cada 20
```
Pegue la salida. Mire: (a) la direccion **no temporal** (`mngtmpaddr`) es la unica candidata a publicarse; (b) `valid_lft` bajo (3372 s al medir) indica que el
prefijo lo entrega el proveedor con arrendamiento corto: hay que confirmar que **no cambia** tras una renovacion (repita pasadas 1-2 h despues y tras reiniciar
el router); (c) si cambia, un AAAA fijo en DNS NO sirve y F9 por IPv6 es inviable sin DNS dinamico (no se propone sin autorizacion).

## 3. Prueba TCP desde otra red, con un listener temporal (limitado y reversible)
Objetivo: saber si el router/ISP deja entrar TCP por IPv6 **sin** tocar el router. Se abre un puerto alto, 5 minutos, solo hacia UNA direccion, y se cierra solo.
Necesita una red externa con IPv6 (datos moviles del telefono como punto de acceso; que NO sea la misma conexion).

1. En el equipo de prueba externo (Windows conectado al punto de acceso del telefono): `curl.exe -6 -s https://www.cloudflare.com/cdn-cgi/trace` y anote `ip=` (su IPv6 de origen).
2. En Ubuntu, con `D` = la direccion no temporal y `O` = la IPv6 de origen del paso 1:
   ```
   D=<direccion no temporal>; O=<ipv6 de origen>
   sudo ufw allow from "$O" to "$D" port 2599 proto tcp comment 'prueba-ipv6-temporal'
   sudo timeout 300 python3 -c "import socket;s=socket.socket(socket.AF_INET6);s.setsockopt(socket.SOL_SOCKET,socket.SO_REUSEADDR,1);s.bind(('$D',2599));s.listen(1);c,a=s.accept();print('CONEXION DESDE',a[0]);c.sendall(b'ok\n');c.close()"
   ```
3. Desde el equipo externo (5 minutos): `Test-NetConnection -ComputerName <D> -Port 2599` (o `curl.exe -6 -v telnet://[<D>]:2599`).
4. Cierre SIEMPRE: `sudo ufw delete allow from "$O" to "$D" port 2599 proto tcp` y `sudo ufw status numbered` (compruebe que ya no esta la regla).
Resultados: **conecta** = el router no filtra ese TCP entrante (la entrada por IPv6 es posible); **no conecta** = el firewall IPv6 del router bloquea la entrada. En ese
caso el cambio minimo a considerar (NO hecho, requiere autorizacion explicita) es una entrada en *Forward Rules -> IPv6 Port Mapping* para esa sola direccion y el
puerto; no DMZ, no desactivar el firewall, no tocar WAN/TR069/VoIP/IPTV/VLAN.

## 4. Puerto 25 (lo que usan los servidores de correo)
El paso 3 prueba el router, no al proveedor: muchos ISP bloquean el 25 entrante/saliente. Repita el paso 3 con el puerto **25** (`sudo` ya lo permite para el bind
del listener temporal) y los mismos cierres. Si el 25 entrante esta bloqueado por el proveedor, F9 por IPv6 propio es inviable: alternativa = la VM de Azure
(apagada; se reactiva solo con autorizacion explicita) conservando el mismo SMTP Java.

## 5. Despues de 2-4, y solo con evidencia y autorizacion (DNS en modo "DNS only")
`MX incidesec.mayecy.com -> mx-incidesec.mayecy.com (10)`; `AAAA mx-incidesec -> <direccion no temporal verificada>`; SPF/DMARC propuestos en `README.md`.
Una instalacion con solo AAAA no recibe correo de remitentes sin IPv6: **no se promete compatibilidad universal**. Gmail entrega por IPv6 a un MX con AAAA, pero eso
se comprueba con un envio real, no se supone. TLS: certificado publico para `mx-incidesec.mayecy.com` (no los certificados privados de Wazuh); aun no existe.

## 6. Gates que siguen cerrados
IPv6 entrante comprobada (3), puerto 25 sin bloqueo del proveedor (4), certificado TLS publico, modelo de correo VALIDADO (hoy en BORRADOR), corrida F8 real con
respaldos y un procedimiento de arranque sin root del puerto 25. Sin los seis, F9 = NO-GO.
