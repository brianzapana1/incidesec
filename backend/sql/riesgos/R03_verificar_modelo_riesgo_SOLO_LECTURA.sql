-- INCIDESEC | R03: VERIFICACION DE SOLO LECTURA DEL MODELO DE RIESGO (no modifica nada)
-- Uso:  psql -h localhost -U <usuario> -d Incidesec_test -v org_id=<UUID> -f R03_verificar_modelo_riesgo_SOLO_LECTURA.sql
-- Cada consulta indica el resultado esperado.

SELECT current_database() AS base;   -- esperado: Incidesec_test

-- 1) Versiones del modelo de la organizacion (una sola vigente por codigo)
SELECT codigo, version_modelo, vigente, vigente_desde, left(descripcion, 60) AS descripcion
  FROM modelos_riesgo WHERE organizacion_id = :'org_id'::uuid ORDER BY codigo, version_modelo;

-- 2) Celdas por version: esperado 25 y 25 combinaciones distintas
SELECT m.codigo, m.version_modelo, count(c.modelo_id) AS celdas, count(DISTINCT (c.probabilidad, c.impacto)) FILTER (WHERE c.modelo_id IS NOT NULL) AS combinaciones
  FROM modelos_riesgo m LEFT JOIN matriz_riesgo_celdas c ON c.modelo_id = m.id
 WHERE m.organizacion_id = :'org_id'::uuid GROUP BY m.codigo, m.version_modelo ORDER BY 1, 2;

-- 3) Coherencia valor = P x I: esperado 0 filas
SELECT m.version_modelo, c.* FROM matriz_riesgo_celdas c JOIN modelos_riesgo m ON m.id = c.modelo_id
 WHERE m.organizacion_id = :'org_id'::uuid AND c.valor <> c.probabilidad * c.impacto;

-- 4) Distribucion de niveles por version (propuesta v1: BAJO 8, MEDIO 7, ALTO 7, CRITICO 3)
SELECT m.version_modelo, c.nivel, count(*) AS celdas, min(c.valor) AS r_min, max(c.valor) AS r_max, min(c.prioridad) AS prioridad
  FROM matriz_riesgo_celdas c JOIN modelos_riesgo m ON m.id = c.modelo_id
 WHERE m.organizacion_id = :'org_id'::uuid GROUP BY m.version_modelo, c.nivel ORDER BY m.version_modelo, min(c.valor);

-- 5) Monotonia: una celda con mayor P e I iguales o mayores nunca debe tener un nivel menor. Esperado: 0 filas
WITH n AS (SELECT c.*, CASE nivel WHEN 'BAJO' THEN 1 WHEN 'MEDIO' THEN 2 WHEN 'ALTO' THEN 3 ELSE 4 END AS ord
             FROM matriz_riesgo_celdas c JOIN modelos_riesgo m ON m.id = c.modelo_id WHERE m.organizacion_id = :'org_id'::uuid)
SELECT a.modelo_id, a.probabilidad, a.impacto, a.nivel AS nivel_menor, b.probabilidad AS p2, b.impacto AS i2, b.nivel AS nivel_mayor
  FROM n a JOIN n b ON a.modelo_id = b.modelo_id AND b.probabilidad >= a.probabilidad AND b.impacto >= a.impacto
 WHERE b.ord < a.ord;

-- 6) Evaluaciones por version de modelo (historial conservado)
SELECT m.version_modelo, count(e.id) AS evaluaciones
  FROM modelos_riesgo m LEFT JOIN evaluaciones_riesgo e ON e.modelo_id = m.id
 WHERE m.organizacion_id = :'org_id'::uuid GROUP BY m.version_modelo ORDER BY 1;

-- 7) Modelos vigentes por organizacion (esperado: a lo sumo 1 por codigo y 1 en total para el modulo)
SELECT organizacion_id, count(*) AS vigentes FROM modelos_riesgo WHERE vigente GROUP BY organizacion_id HAVING count(*) > 1;
