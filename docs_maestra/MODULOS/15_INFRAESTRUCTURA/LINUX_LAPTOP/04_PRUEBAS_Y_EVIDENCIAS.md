# 15 / LINUX_LAPTOP — Pruebas y evidencias

> **Sin pruebas del servidor SMTP** (2026-11-20): no hay código. Sí constan las **verificaciones de entorno F0** (OP-002), que no son pruebas funcionales. Los escenarios del servidor propio están diseñados en `../../18_SERVIDOR_SMTP_PROPIO/05_PLAN_IMPLEMENTACION_Y_VALIDACION.md` §3 y no se repiten aquí. Esta página registra **las ejecuciones reales** en la laptop.

## Plantilla de registro

| Campo | Contenido |
|---|---|
| ID de prueba (de 18/05 o de laboratorio) | |
| Fecha y hora | |
| Versión del código (commit) | |
| Precondiciones | |
| Pasos ejecutados | |
| Resultado esperado | |
| Resultado obtenido | |
| Evidencia (ruta en `docs/pruebas/<fecha>/`) | |
| Veredicto | SUPERADA / FALLIDA / BLOQUEADA, solo con evidencia |
| Observaciones | |

## Registro

| ID | Fecha | Veredicto | Evidencia |
|---|---|---|---|
| F0-HW-01 (CPU de 64 bits con VT-x) | 2026-11-20 | **VERIFICACIÓN DECLARADA** | OP-002, CMD-01: resumen del estudiante, sin archivo |
| F0-HW-02 (GPU y controladores) | 2026-11-20 | VERIFICACIÓN DECLARADA | CMD-02 y CMD-03 |
| F0-TIME-01 (zona y NTP) | 2026-11-20 | VERIFICACIÓN DECLARADA | CMD-04 |
| F0-NET-01 (interfaces y dirección privada) | 2026-11-20 | VERIFICACIÓN DECLARADA | CMD-05 |
| F0-NET-02 (ni el 25 ni el 2525 en escucha TCP) | 2026-11-20 | VERIFICACIÓN DECLARADA | CMD-06 |
| F0-PKG-01 (JDK 21 y Maven disponibles, no instalados) | 2026-11-20 | VERIFICACIÓN DECLARADA | CMD-07 |
| F0-KVM-01 | — | **NO EJECUTADA** | — |
| F0-PKG-02 (instalados OpenJDK 21.0.13.1, `javac` 21.0.13.1, Maven 3.8.7, Python 3.12.3, Git 2.43.0) | 2026-11-24 | VERIFICACIÓN DECLARADA | Resumen del estudiante, sin archivo |
| F0-SSH-01 (OpenSSH Server en escucha en TCP 22; conexión desde la PC Windows) | 2026-11-24 | VERIFICACIÓN DECLARADA | Resumen del estudiante, sin archivo. **No verificados:** autenticación solo por clave, `PasswordAuthentication no`, `PermitRootLogin no`, reglas de `ufw` |
| UB-F1-01 (`mvn verify` de `smtp/` en Ubuntu) | 2026-11-24 | **SUPERADA (DECLARADA)**: 68/68 en **dos** ejecuciones correctas, sobre los commits `24fb61d` y `e5121dd` (el código de `smtp/` es idéntico en ambos: `git diff` vacío) | Evidencias del estudiante en `~/incidesec-lab/evidencias/f1/` (laptop), **no archivadas** en el repositorio ni inspeccionadas por Claude |
| UB-F1-02 (arranque del JAR independiente y escucha) | 2026-11-24 | **SUPERADA (DECLARADA)**: JAR generado sobre `e5121dd`; escucha **exclusiva** en *loopback* TCP 2525 (`[::ffff:127.0.0.1]:2525`, 127.0.0.1 en forma IPv4 mapeada en IPv6); proceso Java PID 4253. SHA-256 del JAR: `204473cb6770ccc0d44e0248211dca4b6f7726504c902d9169ba330c23f6cd7b`, calculado cuando `HEAD` ya estaba en `198693f` (el JAR sigue siendo el de `e5121dd`; las fuentes de `smtp/` no cambian entre `e5121dd`, `198693f` y `b5fb6c7`, comprobado con `git diff` en Windows el 2026-11-24 y por el estudiante en Ubuntu el 2026-11-25 con `git diff --exit-code` 0, `git status --short -- smtp/` vacío y el SHA-256 recalculado idéntico) | Ídem |
| UB-F1-03 (transacción SMTP completa) | 2026-11-24 | **SUPERADA (DECLARADA)**: 6/6 escenarios manuales correctos, código de salida 0. DATA válido → `451 4.3.0`; buzón inexistente → `550 5.1.1`; antirrelay → `550 5.7.1`; segundo buzón autorizado → `250 2.1.5`; DATA con delimitaciones incorrectas → `550 5.6.0`; RSET y NOOP → `250`; QUIT → `221`. El guion usado amplía el de `10_IMPLEMENTACION_F1.md` §7.6 (que no incluye RSET ni un segundo buzón) y no está en el repositorio | Ídem |
| UB-F1-04 (*smuggling* por socket directo) | 2026-11-24 | **SUPERADA (DECLARADA)**: guion original extraído con AWK de `10_IMPLEMENTACION_F1.md` §7.7 y ejecutado con `socket` de Python. **Una sola** respuesta `550 5.6.0` tras DATA, seguida de QUIT `221`; código de salida 0. Registro Java: `DATA octetos=55 defecto=FIN_DE_LINEA_INVALIDO sha256=null respuesta=550` | Ídem |
| UB-F1-05 (parada y puerto liberado) | 2026-11-24 | **SUPERADA CON OBSERVACIÓN (DECLARADA)**: liberación del puerto 2525 confirmada con `ss` en dos ejecuciones anteriores. **Observación abierta:** el último registro capturado con `tee` **no** contiene `servidor detenido`; el mensaje de apagado **no** se declara verificado hasta tener evidencia. Revisión en `../../18_SERVIDOR_SMTP_PROPIO/12_APAGADO_Y_REGISTRO_F1.md`. El puerto liberado no prueba por sí solo que el *hook* terminó: el sistema operativo libera el socket al morir el proceso | Ídem |
| UB-F1-06 (prueba por túnel SSH, opcional) | — | NO EJECUTADA | — |
| F0-FW-01 (`ufw`) | — | NO EJECUTADA | — |
| F0-OS-01 (`lsb_release -a`) | — | NO EJECUTADA | — |

**Significado de «VERIFICACIÓN DECLARADA».** El estudiante ejecutó el comando y resumió el resultado en el chat (2026-11-20). No hay salida literal ni archivo en `docs/pruebas/2026-11-20/`. Sirve para planificar, pero como evidencia de defensa es más débil que una captura. Para elevarla a «SUPERADA», guardar la salida literal (sin MAC, IPv6 globales, Machine ID ni Boot ID) en `docs/pruebas/2026-11-20/F0_<comando>.txt` y enlazarla aquí.

**Regla.** Una prueba sin evidencia adjunta es **NO EJECUTADA**, aunque se recuerde haberla hecho.
