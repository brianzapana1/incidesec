# IncideSec — Reglas del repositorio

## Objetivo
Desarrollar un sistema web de registro,
evaluación de riesgo y seguimiento
trazable de incidentes tecnológicos de
seguridad para MYPES y PYMES bolivianas.

## Tecnologías
- Backend: Java 21 y Spring Boot.
- Frontend: React, TypeScript, Vite, pnpm.
- Persistencia: PostgreSQL.
- IA: Python, FastAPI, scikit-learn.
- Integraciones: Postfix, Rspamd y Wazuh.

## Base de datos
- Existe un esquema integrado de 34 tablas.
- No recrear ni eliminar el esquema.
- No inventar columnas ni relaciones.
- Revisar el SQL definitivo antes de
  implementar entidades JPA.
- Migraciones únicamente controladas.

## Seguridad
- Aislamiento entre organizaciones.
- Autenticación y autorización backend.
- Permisos por recurso.
- Validación de entradas.
- Auditoría de operaciones.
- Evidencias privadas.
- No exponer secretos.

## Desarrollo
- Arquitectura modular en capas.
- DTO separados de entidades.
- Servicios transaccionales.
- Código funcional, no esqueletos vacíos.
- Implementación progresiva.
- Pruebas unitarias y de integración.
- Evitar complejidad innecesaria.

## Reglas académicas
- Distinguir diseñado, implementado
  y validado.
- No inventar pruebas ni métricas.
- Conservar evidencias reproducibles.
- Respetar los requerimientos existentes.

## Entrega prioritaria
Etapa 3: jueves 12 de noviembre de 2026.
Pruebas unitarias, integración, regresión
y usabilidad.

## Restricciones
- No eliminar datos existentes.
- No ejecutar operaciones destructivas
  sin aprobación explícita.
- No cambiar la arquitectura.
- No inventar funcionalidades.
- Solicitar el SQL si es indispensable.
