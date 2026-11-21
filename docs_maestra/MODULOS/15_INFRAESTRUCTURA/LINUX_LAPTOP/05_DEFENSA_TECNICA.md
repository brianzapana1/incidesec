# 15 / LINUX_LAPTOP — Defensa técnica del laboratorio

> Al 2026-11-20, Ubuntu está instalado (declarado; OP-001 sin evidencia) y la verificación F0 está registrada con resultados resumidos (OP-002). **No** hay ningún servicio del proyecto. Lo que sigue distingue lo que ya se puede afirmar de lo que aún está planificado.

## Qué se podrá defender, y con qué evidencia

| Afirmación | Evidencia necesaria | Estado |
|---|---|---|
| «La laptop tiene Ubuntu 24.04 LTS instalado y actualizado» | OP-001 en la bitácora, `lsb_release -a`, `apt` sin pendientes | **Parcial**: instalado (declarado); 24.04 inferido del sufijo `~24.04`; sin `lsb_release` |
| «El equipo es adecuado para el laboratorio» | `lscpu` y `lspci` | **Declarado** (OP-002): x86_64, 10 núcleos y 16 hilos, VT-x |
| «El reloj es fiable (TOTP, TLS y registros)» | `timedatectl` | **Declarado** (OP-002): NTP activo, America/La_Paz |
| «Parto de un estado limpio: nada escucha en los puertos de correo» | `ss -ltn` | **Declarado** (OP-002); falta `sudo ss -ltnp` y `ufw` |
| «Las versiones de Java y Maven se eligieron con datos» | `apt-cache policy` | **Declarado** (OP-002): 21.0.13.1 y 3.8.7, no instalados |
| «El servidor SMTP propio corre como un servicio sin root» | Unidad systemd, `systemctl status`, `ps -o user` | Pendiente (no hay código) |
| «Solo escucha donde debe» | `ss -ltnp` y `ufw status` | Pendiente |
| «Cada comando usado está justificado» | Fichas de `02_COMANDOS_EXPLICADOS.md` | Plantilla lista |
| «Nada se instaló sin justificación» | Fichas aprobadas de `03` §3 | Plantilla lista |

## Preguntas previsibles

**¿Por qué una laptop y no un servidor?**
Es un laboratorio controlado y barato. Para recibir correo externo real haría falta una IP pública y el puerto 25 abierto. Eso es probable que no esté disponible en una red doméstica (`ARQUITECTURA/02` §2.2). Por eso el objetivo propuesto es el nivel N2, una demostración reproducible.

**¿Por qué no usar la VM de Azure?**
La VM es el gateway existente con Postfix y Rspamd, y se conserva como evidencia. Mezclar en ella el servidor propio contaminaría ambas evidencias.

**¿Cómo sé que lo registrado es real?**
- Cada entrada de la bitácora contiene las salidas literales que aportó el estudiante.
- Lo no aportado figura como «NO REGISTRADO».
- Ninguna entrada se redacta a partir de lo que «debería» haber pasado.

## Cómo defender la preparación del laboratorio (F0)

**Guion breve.** «Antes de instalar nada, levanté el estado del equipo con siete comandos de solo lectura:
- `lscpu` (CPU de 64 bits, 16 hilos, VT-x);
- `lspci -nnk` y `nvidia-smi` (las dos GPU con sus controladores);
- `timedatectl` (hora sincronizada en la zona de Bolivia, necesaria para TOTP y TLS);
- `ip -br addr` (Wi-Fi en una red privada);
- `ss -ltn` (solo el DNS local y CUPS en *loopback*, nada de correo);
- `apt-cache policy` (las versiones exactas de JDK 21 y Maven que entregaría Ubuntu).

Todo queda en la bitácora, con lo que demuestra y lo que **no**.»

**Preguntas previsibles:**
- *«¿Tiene CUDA?»* El controlador admite hasta CUDA 13.2; el *toolkit* no consta como instalado, y el proyecto SMTP no lo necesita.
- *«¿Y la virtualización?»* La CPU tiene VT-x; si KVM está disponible no lo comprobé (`ls -l /dev/kvm`).
- *«¿El equipo está expuesto?»* En TCP solo escuchan servicios locales del sistema en *loopback*. No he auditado UDP ni el cortafuegos; es la siguiente verificación.
- *«¿Por qué no instalaste Java directamente?»* Porque la elección del lenguaje (DP-SMTP-01) y de la herramienta de construcción están pendientes de aprobación, y cada instalación se registra con su evidencia.
- *«¿Qué tan fiable es este registro?»* Son resultados que resumí yo, sin la salida literal. Para la defensa conviene guardar las salidas en `docs/pruebas/2026-11-20/`.
