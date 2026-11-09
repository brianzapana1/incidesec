# Evidencias de pruebas manuales

Convención de nombres para capturas: `FECHA_CASO_descripcion.png`, p. ej. `2026-11-09_ORG-04_color-bajo-contraste.png` (FECHA en `AAAA-MM-DD`, CASO el ID de `GUIA_PRUEBA_MANUAL_NAVEGADOR.md`).

## Qué NO se sube
- Contraseñas, tokens JWT, cabeceras `Authorization`, cookies, correos reales de personas.
- Logotipos reales de organizaciones y evidencias reales de incidentes (usar imágenes de prueba generadas para el caso).
- Capturas con datos privados visibles: recortar o difuminar antes de guardar.

## Dónde van
`docs/pruebas/evidencias/capturas/` (con `.gitkeep`). El `.gitignore` actual **no** ignora las imágenes de esa carpeta: revise `git status` antes de cualquier commit y agregue solo capturas ya sanitizadas y aprobadas. Si no se van a versionar, añadir una regla `docs/pruebas/evidencias/capturas/*` con excepción de `.gitkeep` (pendiente de decisión del usuario).

## Hash de cada captura
```powershell
Get-FileHash .\docs\pruebas\evidencias\capturas\2026-11-09_ORG-04_color-bajo-contraste.png -Algorithm SHA256
```
Anote el hash en el campo "Captura" del registro (`PLANTILLA_REGISTRO_EVIDENCIA_ACADEMICA.md`). No se registran resultados que no se hayan ejecutado.
