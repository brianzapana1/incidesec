# REFERENCIA_ACADEMICA_INCIDESEC

Resumen académico para agentes de desarrollo. **No sustituye** al documento de grado: el PDF original (418 páginas) está fuera del repositorio y **no fue cargado ni revisado** al crear este archivo. Solo contiene información confirmada por el usuario. Si el documento académico cambia, el usuario lo comunica y se actualiza aquí; si el código difiere del documento, se registra en §9, no se "ajusta" este archivo.

## 1. Identidad
Sistema web para el registro, evaluación de riesgo y seguimiento trazable de incidentes tecnológicos de seguridad mediante servicio de entrada de correo electrónico y alertas generadas por Wazuh, con asistencia basada en IA. Caso: MYPES y PYMES bolivianas.

## 2. Alcance funcional
1. Autenticación y autorización.
2. Administración de usuarios, roles y permisos.
3. Registro manual de incidentes.
4. Recepción de señales del gateway SMTP.
5. Recepción de alertas de Wazuh.
6. Normalización y asociación de señales.
7. Evaluación de riesgo.
8. Matriz de riesgo 5×5.
9. Asignación de responsables.
10. Seguimiento y trazabilidad.
11. Asociación y protección de evidencias.
12. Reportes e indicadores.
13. Asistencia mediante inteligencia artificial.

## 3. Arquitectura prevista
Backend Java 21 + Spring Boot; PostgreSQL; frontend React + TypeScript + Vite; API REST; gateway SMTP con Postfix y Rspamd (Milter); DNS/MX para entrada de correo corporativo; Wazuh como fuente de alertas técnicas de equipos Windows (incluye Windows Defender); servicio IA en Python (clasificación textual, búsqueda por similitud, resumen).
El **gateway SMTP entrante** (Postfix/Rspamd) no es el **SMTP saliente** usado para el MFA por correo.

## 4. Límites
No es SIEM, SOC, DLP, antivirus ni antispam propio. Sin contención automática en endpoints. Sin inspección indiscriminada de buzones personales. No reemplaza al proveedor final de correo. La IA sugiere, no decide. Las organizaciones deben contar con las condiciones tecnológicas para habilitar las integraciones.

## 5. Metodología
Investigación descriptiva y aplicada. Técnicas: revisión documental, análisis de escenarios representativos, matriz de riesgo, pruebas funcionales, pruebas no funcionales, evaluación específica de IA. No hubo entrevistas, encuestas ni observación de campo propias.

## 6. Base de datos
Modelo relacional integrado de 34 tablas, 394 atributos y 80 claves foráneas (estado inicial documentado). La estructura física vigente la determinan el código y `docs/IncideSec_Esquema_Completo_34_Tablas.sql`. No reintroducir bases V1/V2 separadas.

## 7. Requisitos de riesgo confirmados
- **RF-07 Evaluación de riesgo por probabilidad e impacto**: valorar un incidente con probabilidad e impacto, obtener su clasificación, registrar justificación, evaluador y fecha, y conservar reevaluaciones históricas.
- **RF-08 Generación de matriz de riesgo**: representar las 25 combinaciones, mostrar niveles, permitir consultar resultados y conservar la versión del modelo usada.

Modelo: probabilidad 1–5, impacto 1–5, R = P × I, clasificaciones BAJO/MEDIO/ALTO/CRÍTICO, modelo configurable y versionado, criterios descriptivos, historial de reevaluaciones, decisión humana. **Los umbrales definitivos requieren fundamentación y validación: no están aprobados** y no deben presentarse como decisión tomada.

## 8. Correspondencia con secciones del documento
1.6 Objetivos · 1.8 Límites y alcances · 1.9 Metodología · 2.5 Riesgo tecnológico · 3.2 Requerimientos · 3.4 Diseño UML/C4 · 3.5 Base de datos · 3.6 Validación y pruebas · 3.7 Costos · 3.8 Desarrollo del prototipo.
Los apartados 3.6, 3.7 y 3.8 necesitan documentación adicional respaldada por resultados reales.

## 9. Pendiente de contrastar con el usuario
- Redacción exacta de RF-01…RF-13 y RNF (solo RF-07 y RF-08 están resumidos arriba).
- Umbrales de nivel (BAJO/MEDIO/ALTO/CRÍTICO) y texto de los criterios descriptivos de probabilidad e impacto.
- Si el modelo se define por organización (así lo impone el esquema: `modelos_riesgo.organizacion_id`) o es uno común.
- Contenido y resultados esperados de 3.6, 3.7 y 3.8.
- Discrepancias código/documento detectadas: ninguna registrada todavía.
