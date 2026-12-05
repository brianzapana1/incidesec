# Escenario 2 — Azure (EN PAUSA)

Los dos servicios Azure están **apagados por decisión del propietario**. Esta carpeta no los reactiva, no modifica el portal, ni DNS, MX, NSG, firewall o router.

- `windows\Iniciar.bat` solo hace algo con el argumento `confirmar`, y entonces arranca la parte **local** histórica (Mayecy 8080, Laboratorio A 8081); el gateway de Azure se enciende, si algún día corresponde, desde el portal.
- `windows\Estado.bat` y `windows\Detener.bat` delegan en `backend\scripts\demo-dual.ps1` (estado de solo lectura / parada de lo local).
- `servidor\*.sh` usan **los mismos** scripts del laboratorio local (un solo código). `servidor\smtp.sh diagnostico-f9` ejecuta el diagnóstico de solo lectura de recepción pública.

**Recepción pública:** fase F9, **NO-GO vigente** (`smtp/scripts/f9/README.md`). Si se aprueba: SMTP Java propio en la VM, usuario no privilegiado en 2525 con redirección 25→2525 (`reglas-nft-puerto25.nft.ejemplo`), TLS, dominio exclusivo (propuesta: `incidesec.mayecy.com`; el MX raíz de `mayecy.com` **no se toca**). El gateway histórico Postfix/Rspamd/Dovecot se conserva como respaldo y **no se reinstala**. El bloqueo de Azure es del puerto 25 **saliente**; la recepción entrante depende del NSG y del firewall de la VM.
