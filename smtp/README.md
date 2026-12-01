# IncideSec SMTP (servidor SMTP propio, versión 0.8.0-F8)

Servidor SMTP propio en Java 21, **independiente** del backend y sin dependencias de terceros. Recibe correo, lo somete a la evaluación previa a la entrega del backend (clasificación de IA 1 y motor determinista) y entrega, retiene o bloquea según la política de la organización. Por defecto solo escucha en `127.0.0.1`; el perfil público (`--escucha=<IP literal>` y `--dominios-piloto=<dominio>`) se niega a arrancar fuera de loopback sin cola durable, TLS y evaluación obligatoria.

- Laboratorio F8 (Ubuntu, contra el backend real por túnel privado): `scripts/lab/credenciales-smtp.sh` y `scripts/validar-f8-real.sh`. Un `250` SMTP solo prueba que el servidor aceptó el mensaje, no la entrega final.
- Piloto de recepción pública (F9, **preparación; NO-GO vigente**): `scripts/f9/README.md`. No se publica ningún DNS, MX ni puerto sin autorización.
- Documentación detallada: documento privado del autor (no publicado).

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
java -jar target/incidesec-smtp-0.8.0-F8.jar [--puerto=2525] [--destinatarios=buzon@lab.invalid,postmaster@lab.invalid]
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
