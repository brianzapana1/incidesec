# Plantilla obligatoria — Guía didáctica de módulo

Copie este archivo a `docs/arquitectura/GUIA_<MODULO>.md` (p. ej. `GUIA_INCIDENTES.md`, `GUIA_RIESGOS.md`, `GUIA_CORREO.md`, `GUIA_WAZUH.md`, `GUIA_IA.md`, `GUIA_FRONTEND.md`) y complete **todas** las secciones con hechos del código real. Modelo de referencia ya completo: `GUIA_COMPLETA_MODULO_SEGURIDAD.md`.

Reglas: rutas exactas; solo clases y métodos que existan; distinguir DISEÑADO / IMPLEMENTADO / VALIDADO; no inventar resultados de pruebas ni métricas; sin secretos; no duplicar el SQL del esquema (referenciarlo). Si una sección no aplica al módulo (p. ej. Python/IA no tiene JPA), escribir "No aplica" y por qué; no borrar la sección.

---

# Guía del módulo <NOMBRE>

Fecha: <AAAA-MM-DD> · Commit de referencia: `<hash>` · Estado global: <diseñado | implementado | validado>

## 1. Propósito y alcance
- Qué problema resuelve y para quién (MYPES/PYMES bolivianas).
- Qué incluye y qué NO incluye este módulo.

## 2. Correspondencia con requisitos académicos
| Requisito (RF/RNF) | Cobertura (clases/endpoints) | Estado | Evidencia |
|---|---|---|---|
| | | | |
Indicar si el texto del requisito se verificó contra el documento académico.

## 3. Fundamentos necesarios
Conceptos nuevos que introduce este módulo (explicados desde cero y ligados a una clase concreta).

## 4. Arquitectura
- Paquetes y responsabilidades.
- Diagrama PlantUML de dependencias reales (solo las presentes en constructores/llamadas).

## 5. Inventario de archivos
Una fila por archivo (incluye pruebas, configuración y scripts):
| Ruta | Clase/componente | Responsabilidad | Métodos importantes | Usa | Lo invocan | Tablas (R/W) | Operaciones | Por qué es necesario |
|---|---|---|---|---|---|---|---|---|

## 6. Modelo de datos
- Tablas del esquema que usa (referencia al SQL oficial, sin copiarlo), claves, FK compuestas, eliminación lógica.
- Cambios propuestos al esquema: ninguno / migración preparada (ruta) / aprobada / aplicada, con respaldo.

## 7. API
| Método y ruta | Permiso | Controlador → Servicio → Repositorio | Tablas | Respuestas (códigos) |
|---|---|---|---|---|

## 8. Flujos extremo a extremo
Por cada caso de uso principal: pasos numerados con archivo y método, SQL relevante, transacciones, auditoría, errores, y diagrama de secuencia PlantUML con nombres reales.

## 9. Seguridad
- Autenticación y autorización (permisos nuevos `PERM_*`, `@PreAuthorize`).
- Aislamiento por organización (cómo se obtiene la organización; 404 entre organizaciones).
- Validación de entradas y DTO separados de entidades.
- Auditoría (acciones nuevas) y datos sensibles/evidencias privadas.
- Manejo de secretos y errores sin fugas.

## 10. Configuración
Propiedades (`application*.properties`), variables de entorno nuevas, perfiles, valores por defecto, qué falla si falta.

## 11. Pruebas
| Clase | Tipo (unitaria/integración/regresión) | Qué verifica | N | Resultado y fecha | Informe |
|---|---|---|---|---|---|
- Comandos exactos para reproducir. Base usada (`Incidesec_test`; nunca `incidesec_dev`).
- Qué NO se probó.

## 12. Postman
Carpetas/peticiones nuevas en `backend/postman/`, variables, orden de ejecución, resultados esperados y estado (ejecutada / no ejecutada) con evidencia en `docs/pruebas/<fecha>/postman/`.

## 13. Operación y laboratorio
Cómo arrancar y probar el módulo (PowerShell/variables), datos de laboratorio, limpieza.

## 14. Limitaciones, riesgos y pendientes
Riesgos residuales honestos y trabajo futuro.

## 15. Defensa académica
10–20 preguntas probables con respuestas técnicas comprensibles.

## 16. Checklist de cierre del módulo
- [ ] Guía completa (esta plantilla) en `docs/arquitectura/`
- [ ] Pruebas unitarias e integración ejecutadas y reportes guardados en `docs/pruebas/<fecha>/`
- [ ] Colección Postman actualizada (y ejecutada o declarada como no ejecutada)
- [ ] Sin secretos en archivos, logs ni capturas
- [ ] Esquema respetado (sin columnas ni relaciones inventadas; migraciones solo con aprobación)
- [ ] `docs/estado/ESTADO_ACTUAL.md` actualizado (hechos comprobados, último commit, pruebas, pendientes, siguiente paso)
- [ ] `docs/estado/DECISIONES_TECNICAS.md` actualizado solo si hubo decisión nueva
