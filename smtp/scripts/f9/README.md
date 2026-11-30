# F9 — Piloto de recepción pública `@incidesec.mayecy.com` (preparación; NO-GO vigente)

Mayecy se usa **solo como dominio de correo**. La aplicación web NO se aloja aquí (ver `DESPLIEGUE_CLOUD.md`). Cloudflare se usa **solo como DNS** para este propósito. No se publica nada, no se abre el puerto 25 y no se toca el router ni el firewall hasta que el propietario apruebe cada paso.

Estado del código (verificado): el perfil público ya existe (`--escucha=<IP literal>` y `--dominios-piloto=<dominio>`); se niega a arrancar fuera de loopback sin cola durable, TLS, evaluación obligatoria y DNS real (`F9-PUB-01`), y acepta las tres direcciones aprobadas y el nombre del MX con el perfil completo (`F9-PUB-02`). Suite SMTP: 193 escenarios `OK` (2026-11-30, Windows).

## 1. Nombres y direcciones aprobados
- Dominio del destinatario: `incidesec.mayecy.com`
- Direcciones: `admin@`, `administracion@`, `soporte@` en ese dominio (sin buzones personales, IMAP ni webmail; la entrega es un Maildir local).
- Servidor MX propuesto: `mx-incidesec.mayecy.com` (nombre **DNS-only**: el proxy HTTP de Cloudflare no transporta SMTP).
- No se modifica el MX del dominio raíz `mayecy.com` ni `mx1`, `app`, `admin`, `gateway-api`.

## 2. Registros DNS propuestos (NO publicados)
| # | Nombre | Tipo | Valor | Depende de |
|---|---|---|---|---|
| D1 | `mx-incidesec.mayecy.com` | A (DNS-only, TTL 300) | **`<IP_PUBLICA>` — por obtener; no se inventa** | IP pública alcanzable |
| D3 | `incidesec.mayecy.com` | TXT | `v=spf1 -all` (el piloto no envía) | — |
| D4 | `_dmarc.incidesec.mayecy.com` | TXT | `v=DMARC1; p=reject` | D3 |
| D2 | `incidesec.mayecy.com` | MX | `10 mx-incidesec.mayecy.com` (**al final**, tras el GO) | D1 y F8 validado |
| D5 | PTR de `<IP_PUBLICA>` | PTR | `mx-incidesec.mayecy.com` | lo configura quien entrega la IP |
Rollback: borrar D2, esperar el TTL, detener el servicio, retirar la regla nftables; conservar la cola como evidencia.

## 3. Condiciones GO / NO-GO (todas deben ser «sí» y firmadas por el propietario)
| Puerta | Evidencia exigida | Estado |
|---|---|---|
| Corrida F8 real | `validar-f8-real.sh` salida 0 + `verificar-f8.ps1` correlacionado + ≥ 1 entrega Maildir autorizada | **NO** (pendiente en Ubuntu) |
| Ubuntu F2–F7 | `validar-f2-f4-ubuntu.sh` y `validar-f5-f7-ubuntu.sh` con salida 0 | **NO** |
| Modelo de correo | VALIDADO con criterios aprobados; hoy BORRADOR | **NO** |
| IP pública alcanzable | `diagnostico-f9.sh` sin CGNAT; prueba externa `nc -vz <IP> 25` desde otra red | **NO** (sin IP) |
| TLS | certificado público para `mx-incidesec.mayecy.com`, almacén 0600, renovación definida | **NO** |
| DNS real probado | `--dns-sistema=true` validado con el presupuesto DNS | **NO** |
| Respaldo y rollback | respaldo de cola y BD; rollback DNS ensayado | **NO** |
| Costos y permisos | IP/certificado/VM aprobados con costo | **NO** |
| Correo existente intacto | MX de `mayecy.com` sin cambios | sí |
**Decisión vigente: NO-GO.**

## 4. Mensajes que el modelo no puede evaluar (política conservadora, ya vigente)
Con `--evaluacion-obligatoria=true`, un mensaje sin veredicto concluyente (IA 1 se abstiene, el backend no responde, evaluación INCIERTA) **no se entrega**: queda pendiente/retenido y se informa. Un modelo en BORRADOR solo decide con `permitir-no-validado` (solo laboratorio); en el piloto público los BORRADOR **no deben decidir la entrega**: sin un modelo VALIDADO, todo mensaje real queda retenido para revisión humana (no se entrega; no se abre ningún adjunto ni enlace).

## 5. Qué ejecutar y cuándo (Ubuntu; ninguno cambia el sistema salvo donde se indica)
1. **Ahora, solo lectura:** `bash smtp/scripts/f9/diagnostico-f9.sh --jar <JAR> --tls <almacen.p12>` → tabla PASS/FALLA/MANUAL. Si aparece `CGNAT`, la recepción en el 25 desde esa red es imposible: no hay arreglo local (hay que conseguir otra IP o red; decisión y costo del propietario).
2. **Con autorización:** usuario y directorios (`incidesec-smtp-publico.service.ejemplo`, cabecera), redirección 25→2525 (`reglas-nft-puerto25.nft.ejemplo`), unidad systemd.
3. **Con autorización y tras el GO:** D1, D3, D4 y, al final, D2.
4. Prueba con **una** cuenta controlada: un mensaje benigno, uno de phishing sintético sin enlaces reales y un spam sintético. Nunca malware real ni envíos masivos.

## 6. Decisiones que necesita del propietario (agrupadas)
1. ¿Qué IP pública y qué equipo recibirán el puerto 25 (el Victus en casa detrás de NAT/CGNAT, o un servidor aparte con IP pública)? Si hay NAT, ¿autoriza el reenvío del puerto en el router?
2. Certificado público para `mx-incidesec.mayecy.com` (proveedor y método de validación; herramienta ACME no instalada aún).
3. Aprobación de los registros D1–D5 uno por uno, con su costo.
4. Fecha del GO/NO-GO firmado.

## 7. Renovación del certificado (procedimiento, no ejecutado)
Validación DNS-01 contra Cloudflare con un token de **solo edición de TXT en esa zona**, guardado fuera de Git (0600). Tras renovar: regenerar el PKCS12 (0600) y reiniciar el servicio (`systemctl restart incidesec-smtp`). Comprobar la caducidad con `openssl pkcs12 -in almacen.p12 -nokeys -passin env:INCIDESEC_SMTP_TLS_CLAVE | openssl x509 -noout -enddate`.
