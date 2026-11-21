# IncideSec SMTP — F1 (receptor local de laboratorio)

Receptor SMTP propio en Java 21, **independiente** del backend. Solo escucha en `127.0.0.1` y **no acepta correo**: todo DATA válido recibe `451`, porque F1 no tiene cola durable. No usa dependencias de terceros.

Documentación completa: `../docs_maestra/MODULOS/18_SERVIDOR_SMTP_PROPIO/10_IMPLEMENTACION_F1.md`.

## Compilar y probar

```bash
mvn -B -ntp clean package
# Linux / macOS
java -cp target/classes:target/test-classes com.incidesec.smtp.PruebasSmtp
# Windows (PowerShell)
java -cp "target/classes;target/test-classes" com.incidesec.smtp.PruebasSmtp
```

El código de salida es 0 si todas las pruebas pasan.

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

Los destinatarios deben ser de dominios reservados: `.invalid`, `.test`, `.example` o `.localhost`.
