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
Modelo relacional integrado de 34 tablas, 394 atributos y 80 claves foráneas (estado inicial documentado). La estructura física vigente la determinan el código y `docs/IncideSec_Esquema_Completo_34_Tablas.sql`. No reintroducir bases V1/V2 separadas. El PDF de Taller II cita un diccionario de 18 tablas: el repositorio refleja 34; corregir el Word (pendiente, no modificado desde aquí). `configuracion_organizacion` (1:1 con `organizaciones`) es la base prevista de la personalización por empresa: está en el esquema, sin implementar; el MFA ya la lee para `preferencias->>'mfa_correo'`.

## 7. Requisitos de riesgo confirmados
- **RF-07 Evaluación de riesgo por probabilidad e impacto**: valorar un incidente con probabilidad e impacto, obtener su clasificación, registrar justificación, evaluador y fecha, y conservar reevaluaciones históricas.
- **RF-08 Generación de matriz de riesgo**: representar las 25 combinaciones, mostrar niveles, permitir consultar resultados y conservar la versión del modelo usada.
- **E07 Evaluación y reevaluación mediante escenarios** (confirmado por el usuario, en forma resumida): evaluar y reevaluar mediante escenarios. Análisis por escenarios: no identificado en el código (POR VERIFICAR).
- **RNF-07 Usabilidad para PYMES** y **RNF-08 Compatibilidad y diseño responsive** (confirmados por el usuario, en forma resumida; redacción exacta no verificada).

Modelo: probabilidad 1–5, impacto 1–5, R = P × I, clasificaciones BAJO/MEDIO/ALTO/CRÍTICO, modelo configurable y versionado, criterios descriptivos, historial de reevaluaciones, decisión humana. **Los umbrales definitivos requieren fundamentación y validación: no están aprobados** y no deben presentarse como decisión tomada.

**Caracterización de la matriz (confirmada por el usuario):** modelo semicuantitativo, configurable y versionado por organización, orientado por principios de ISO 31000:2018 y técnicas de IEC 31010:2019. Estas normas no imponen umbrales numéricos: los umbrales de este proyecto son una decisión del proyecto y están pendientes de fundamentación. Los rangos 1–4, 5–9, 10–16 y 17–25 (BAJO, MEDIO, ALTO, CRÍTICO, en ese orden) **no están aprobados**. Pendiente de examinar: combinaciones de impacto severo y la diferencia entre riesgo inherente y riesgo residual. El código no implementa dos evaluaciones y no debe presentarse como si lo hiciera.

## 8. Correspondencia con secciones del documento
1.6 Objetivos · 1.8 Límites y alcances · 1.9 Metodología · 2.5 Riesgo tecnológico · 3.2 Requerimientos · 3.4 Diseño UML/C4 · 3.5 Base de datos · 3.6 Validación y pruebas · 3.7 Costos · 3.8 Desarrollo del prototipo.
Confirmados por el usuario para riesgos: 1.9.3.3 Matriz de riesgo y validación; 2.5.2 Probabilidad, impacto y consecuencias de incidentes ya ocurridos; 2.5.4 Matriz 5x5 y R = P x I.
Los apartados 3.6, 3.7 y 3.8 necesitan documentación adicional respaldada por resultados reales.

## 9. Pendiente de contrastar con el usuario
- Redacción exacta de RF-01…RF-13 y de los RNF. Confirmados en forma resumida por el usuario: RF-07, RF-08, E07, RNF-07, RNF-08 y los apartados 1.9.3.3, 2.5.2 y 2.5.4. El PDF no se ha revisado para contrastarlos.
- Umbrales de nivel (BAJO/MEDIO/ALTO/CRÍTICO) y texto de los criterios descriptivos de probabilidad e impacto.
- Si el modelo se define por organización (así lo impone el esquema: `modelos_riesgo.organizacion_id`) o es uno común.
- Contenido y resultados esperados de 3.6, 3.7 y 3.8.
- Discrepancias código/documento registradas (no se ajusta este archivo al código):
  1. El PDF de Taller II cita un diccionario de 18 tablas; el esquema integrado y el código usan 34. Pendiente corregir el Word.
  2. RF-01 aparece en la matriz para autenticación y para MFA; confirmar el ID académico del MFA.
  3. Personalización por organización: sin implementación (solo tabla y contrato propuesto). Si el documento la exige, falta; POR VERIFICAR en el PDF.
  4. Modo oscuro y ES/EN: no confirmados en el documento; el código los implementa como requisitos adicionales.
