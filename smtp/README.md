# IncideSec SMTP — F1 (receptor local de laboratorio)

Receptor SMTP propio en Java 21, **independiente** del backend. Solo escucha en `127.0.0.1` y **no acepta correo**: todo DATA válido recibe `451`, porque F1 no tiene cola durable. No usa dependencias de terceros.

Documentación completa: `../docs_maestra/MODULOS/18_SERVIDOR_SMTP_PROPIO/10_IMPLEMENTACION_F1.md`.

## Compilar y probar

```bash
mvn -B -ntp clean verify
```

`verify` (y también `test` y `package`) ejecuta la suite completa mediante `PruebasSmtpTest`, que Surefire corre como prueba POJO sin JUnit. Debe aparecer `Pruebas ejecutadas: N, correctas: N, fallos: 0` y `Tests run: 1, Failures: 0`. Si una prueba falla, Maven termina con error (código distinto de 0). No usar `-DskipTests` para validar.

Ejecución directa, sin Maven, de la misma suite (código de salida 0 si todo pasa):

```bash
# Linux / macOS
java -cp target/classes:target/test-classes com.incidesec.smtp.PruebasSmtp
# Windows (PowerShell)
java -cp "target/classes;target/test-classes" com.incidesec.smtp.PruebasSmtp
```

## Ejecutar

```bash
java -jar target/incidesec-smtp-0.1.0-F1.jar [--puerto=2525] [--destinatarios=buzon@lab.invalid,postmaster@lab.invalid]
```

Otras claves:
- `--nombre-servidor`;
- `--max-conexiones`;
- `--max-destinatarios`;
- `--max-octetos-mensaje`;
- `--timeout-lectura-ms`;
- `--duracion-max-sesion-ms`;
- `--max-errores`.

Los destinatarios deben ser de dominios reservados: `.invalid`, `.test`, `.example` o `.localhost`, y no pueden repetirse con otras mayúsculas. `max-conexiones × max-octetos-mensaje` no puede superar 32 MiB (en F1 los mensajes se leen en memoria). El contenido de DATA debe ser de 7 bits: no se anuncia 8BITMIME.
