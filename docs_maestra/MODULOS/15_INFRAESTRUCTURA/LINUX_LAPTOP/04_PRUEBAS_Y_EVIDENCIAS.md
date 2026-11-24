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
| UB-F1-01 (`mvn verify` de `smtp/` en Ubuntu, commit `24fb61d`) | 2026-11-24 | **VERIFICACIÓN DECLARADA**: 68/68 según el estudiante | Archivos `entorno.txt` y `maven-verify.txt` en la laptop, **no archivados** en el repositorio |
| UB-F1-02 a UB-F1-06 (JAR independiente, `ss`, `smtplib`, *smuggling* y parada) | — | **NO EJECUTADAS** | — |
| F0-FW-01 (`ufw`) | — | NO EJECUTADA | — |
| F0-OS-01 (`lsb_release -a`) | — | NO EJECUTADA | — |

**Significado de «VERIFICACIÓN DECLARADA».** El estudiante ejecutó el comando y resumió el resultado en el chat (2026-11-20). No hay salida literal ni archivo en `docs/pruebas/2026-11-20/`. Sirve para planificar, pero como evidencia de defensa es más débil que una captura. Para elevarla a «SUPERADA», guardar la salida literal (sin MAC, IPv6 globales, Machine ID ni Boot ID) en `docs/pruebas/2026-11-20/F0_<comando>.txt` y enlazarla aquí.

**Regla.** Una prueba sin evidencia adjunta es **NO EJECUTADA**, aunque se recuerde haberla hecho.
