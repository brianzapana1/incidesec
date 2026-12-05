# Guía para evaluadores (demostración web académica)

> Esta guía describe cómo será la demostración **cuando se despliegue**. A la fecha (2026-12-05) **no está desplegada**: no hay URL ni credenciales todavía; el propietario las entregará por un canal privado.

## 1. Qué es IncideSec
Sistema web para registrar, evaluar el riesgo y dar seguimiento trazable a incidentes tecnológicos de seguridad de MYPES y PYMES bolivianas. Esta demostración muestra la parte web con **datos DEMO**; el laboratorio completo (correo y Wazuh reales) es otro escenario.

## 2. Cómo entrar
1. Abra la URL que le indique el propietario. **La primera carga puede tardar hasta ~1 minuto** (servicio y base en reposo).
2. Inicie sesión con la cuenta de evaluador recibida (`EVALUADOR_LECTURA` o `EVALUADOR_OPERATIVO`). En el primer ingreso se le pedirá cambiar la contraseña.
3. Si la cuenta exige un segundo factor, será **TOTP** (aplicación autenticadora). No hay códigos por correo en esta modalidad.

## 3. Qué recorrer
| Pantalla | Qué observar |
|---|---|
| Inicio | Indicadores descriptivos con datos DEMO (sin la matriz 5×5) |
| Incidentes | Lista, detalle, seguimiento y trazabilidad de los incidentes `[DEMO]` |
| Riesgos | Modelo de riesgo y **matriz 5×5**; el riesgo oficial lo calcula el backend |
| Evidencias | Subida y descarga; **son temporales** y se pierden al reiniciar |
| Auditoría | Quién hizo qué y cuándo |
| Roles y permisos | Control por permiso; un evaluador de lectura no puede modificar |

## 4. Qué NO verá (y por qué)
- **Correo retenido / gateway SMTP:** no hay servidor de correo en esta modalidad; la pantalla lo indica.
- **Wazuh y señales:** no hay alertas reales; **no se muestran datos de ejemplo disfrazados de reales**.
- **Avisos por correo, OTP por correo, recuperación por correo:** no funcionan en el plan gratuito.
- **Modelos de IA:** si se habilitan, son experimentales (BORRADOR) y no se presentan como validados; no deciden nada automáticamente.

## 5. Cómo se distingue lo demostrado de lo implementado
Cada funcionalidad se informa como diseñada, implementada, probada automáticamente o validada con personas; esta demostración **no** sustituye las pruebas del laboratorio ni la validación con usuarios (SUS). Las evidencias reproducibles están en el repositorio.
