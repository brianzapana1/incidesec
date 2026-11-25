# 21 — Validación en Ubuntu de F5, F6 y F7 (guía para el estudiante)

> **ESTADO (2026-11-25): PENDIENTE DE VALIDACIÓN UBUNTU.** Nada de esto se ha ejecutado en la laptop. Claude no ejecuta comandos en Ubuntu; el estudiante los ejecuta y aporta las salidas. La validación F2–F4 (doc 16, sobre `0e7a6e4`) es independiente y se hace antes o por separado: este guion **no** sobrescribe sus evidencias.

## 1. Orden exacto

```bash
cd ~/proyectos/incidesec && git pull --ff-only && git log -1 --oneline
ss -ltn 'sport = :2525'; ss -ltn 'sport = :18089'
bash smtp/scripts/validar-f5-f7-ubuntu.sh
```

- `git pull --ff-only`: descarga y avanza solo si no hay divergencia (Ubuntu nunca crea commits).
- `ss -ltn 'sport = :2525'`: `ss` lista sockets; `-l` en escucha, `-t` TCP, `-n` sin resolver nombres; el filtro deja el puerto 2525. Debe mostrar solo la cabecera (si hay un servidor F1–F4 vivo, pararlo antes).
- `bash …`: ejecuta el guion; su código de salida es 0 solo si los 10 pasos dan `RESULTADO …: OK`.

## 2. Qué hace cada paso

| Paso | Comprueba | Evidencia |
|---|---|---|
| 1 | commit, Java, Maven, Python, sistema de archivos (`findmnt`), `smtp/` sin cambios | `entorno.txt` |
| 2 | `mvn clean verify` 177/177 **sin omitidas** (en Linux sí se crean enlaces simbólicos: F2-RUT-01 debe ejecutarse) | `maven-verify.txt` |
| 3 | un solo JAR y su SHA-256 | `jar-sha256.txt` |
| 4 | certificado EC P-256 de laboratorio con `keytool`, almacén 0600 en carpeta 0700, contraseña aleatoria solo en el entorno | `certificado.txt` (sin la contraseña) |
| 5 | arranque con TLS obligatorio, zona DNS, política F7 y buzones; escucha solo en 127.0.0.1 | `ss-escucha.txt`, `servidor-1.log` |
| 6 | `escenarios_f5_f7.py`: 8 escenarios F7 | `escenarios-f7.txt` |
| 7 | buzón con 1 copia, `with ESMTPS`, `Authentication-Results`, estado `ENTREGADO`, copia 0600 | `visor.txt`, `entrega.txt` |
| 8 | `kill -9` + reinicio: `recuperacion validos=1`, sin segunda copia | `recuperacion.txt`, `servidor-2.log` |
| 9 | F5 contra **backend SIMULADO** (`backend_simulado_f5.py`): evento FILTRADO, `motivoTecnico` propio, sin campos de Rspamd, clave presente en la cabecera y ausente del registro, marcador en `outbox/enviados` | `backend-simulado.jsonl`, `f5-evento.txt`, `servidor-f5.log` |
| 10 | SIGTERM solo a Java: código 143, puerto libre | `parada.txt` |

Evidencias en `~/incidesec-lab/evidencias/f5-f7/<fecha>-<commit>/`; `resumen.txt` guarda toda la salida (`exec > >(tee …)`: redirige la salida del guion a `tee`, que la escribe a la vez en pantalla y en el archivo).

## 3. Seguridad del guion

- Solo termina procesos que arrancó él: guarda el PID (`$!`) y antes de matarlo comprueba en `/proc/<pid>/cmdline` que es `incidesec-smtp` o `backend_simulado_f5` (`propio`). Nunca `pkill java`.
- `kill -9` (SIGKILL) solo en el paso 8 y sobre su propio Java: simula una caída sin *shutdown hook*. **No equivale a un corte de energía.**
- Todo en `mktemp -d ~/incidesec-lab/f5-f7-XXXXXXXX` (0700), borrado al salir por `trap limpiar EXIT`.
- Sin red externa: SMTP en 127.0.0.1:2525, backend simulado en 127.0.0.1:18089, DNS de archivo. La clave INGESTA es ficticia.

## 4. Criterios de aceptación pendientes

- [ ] `mvn verify` en Ubuntu con 0 fallos y 0 omitidas.
- [ ] 8/8 escenarios F7 y los pasos 7–10 OK.
- [ ] Revisar a mano `entrega.txt`: el `Received` y el `Authentication-Results` son los de §3 del doc 19 y §5 del doc 20.
- [ ] Integración con el **backend real** en `Incidesec_test` (condición de F8, doc 18 §9): NO cubierta por este guion.
- [ ] `ResolutorDns.Jndi` con un DNS autorizado de laboratorio: NO cubierto.

## 5. Explicación oral (≈ 1 minuto)

«El guion repite en Linux lo probado en Windows y añade lo que Windows no puede probar: que el `fsync` de directorios funciona, que la prueba de enlaces simbólicos se ejecuta y que la recuperación tras matar el proceso no duplica la entrega. Genera su propio certificado de laboratorio, usa un DNS de archivo y un backend simulado, y solo mata los procesos que él mismo arrancó.»

## 6. Preguntas de defensa

1. **¿Por qué un backend simulado y no IncideSec?** Para probar el contrato y la durabilidad sin escribir en bases de datos; la prueba con el backend real es F8.
2. **¿Por qué se comprueba `/proc/<pid>/cmdline` antes de `kill`?** Porque un PID puede reutilizarse; así nunca se mata un proceso ajeno.
3. **¿Qué significa el 143?** 128 + 15 (SIGTERM): la JVM terminó por la señal tras ejecutar sus *hooks*.

**Errores a evitar:** dar por validada la integración real; tratar `kill -9` como prueba de corte eléctrico.
