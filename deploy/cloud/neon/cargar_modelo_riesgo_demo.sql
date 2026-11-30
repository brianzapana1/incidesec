-- =====================================================================================================================
-- IncideSec | Carga del modelo de riesgo 5x5 PROPUESTO como configuracion de DEMOSTRACION en la base cloud (Neon). Solo INSERT/UPDATE de FILAS en
-- modelos_riesgo y matriz_riesgo_celdas (tablas actuales; no cambia la estructura, D-DB-58). Los criterios y umbrales son los de R01
-- (docs/academico/PROPUESTA_MODELO_RIESGO.md): NO es una metodologia aprobada ni validada academicamente; la descripcion del modelo lo dice.
-- Criterios: R = P x I, P e I de 1 a 5. Niveles: 1-4 BAJO (prioridad 4) | 5-9 MEDIO (3) | 10-16 ALTO (2) | 17-25 CRITICO (1). Celdas: 8 BAJO / 7 MEDIO / 7 ALTO / 3 CRITICO.
-- Este script ACTIVA la v1 (vigente) para que los evaluadores vean la matriz; sin activarla, Riesgos aparece "sin modelo". Una sola transaccion; idempotente
-- (si ya existe la v1 no la duplica ni la modifica). Se niega en Incidesec_test e incidesec_dev: alli aplican R01/R02.
-- Uso (propietario de la base cloud; el dominio es el de la organizacion de demostracion ya creada):
--   psql -X -v ON_ERROR_STOP=1 -v dominio=<dominio-de-la-organizacion> -f cargar_modelo_riesgo_demo.sql "<cadena-de-conexion-del-propietario>"
-- =====================================================================================================================
\set ON_ERROR_STOP on
\if :{?dominio}
\else
  \echo 'Falta -v dominio=<dominio de la organizacion>. Abortado.'
  \quit
\endif
SELECT current_database() NOT IN ('Incidesec_test', 'incidesec_dev', 'incidesec_staging') AS bd_ok \gset
\if :bd_ok
\else
  \echo 'Base de laboratorio/desarrollo/staging: use R01/R02. Abortado: no se escribio nada.'
  \quit
\endif

BEGIN;
SELECT set_config('riesgos.dominio', :'dominio', true);
DO $$
DECLARE n int;
BEGIN
    SELECT count(*) INTO n FROM organizaciones WHERE dominio = current_setting('riesgos.dominio') AND deleted_at IS NULL;
    IF n <> 1 THEN RAISE EXCEPTION 'Se esperaba 1 organizacion vigente con dominio %, hay %', current_setting('riesgos.dominio'), n; END IF;
END $$;
SELECT id AS org_id FROM organizaciones WHERE dominio = :'dominio' AND deleted_at IS NULL \gset

INSERT INTO modelos_riesgo (organizacion_id, codigo, version_modelo, descripcion, criterios_probabilidad, criterios_impacto, vigente)
SELECT :'org_id'::uuid, 'RIESGO_5X5', 1,
    'DEMOSTRACION cloud - PROPUESTA v1 NO APROBADA ni validada academicamente: matriz 5x5, R = P x I, BAJO 1-4, MEDIO 5-9, ALTO 10-16, CRITICO 17-25.',
    $json$
    {"1": {"nombre": "Muy baja", "descripcion": "Evento excepcional: requiere condiciones poco comunes y no hay antecedentes en la organizacion."},
     "2": {"nombre": "Baja", "descripcion": "Poco probable: podria ocurrir de forma aislada; hay controles que normalmente lo impiden."},
     "3": {"nombre": "Media", "descripcion": "Posible: ha ocurrido o podria ocurrir en la organizacion o en organizaciones similares; los controles reducen pero no eliminan la posibilidad."},
     "4": {"nombre": "Alta", "descripcion": "Probable: ha ocurrido en la organizacion y las condiciones que lo permitieron siguen presentes."},
     "5": {"nombre": "Muy alta", "descripcion": "Casi seguro o en curso: el evento se esta materializando o se repite, sin controles efectivos."}}
    $json$::jsonb,
    $json$
    {"1": {"nombre": "Insignificante", "descripcion": "Sin efecto en la operacion ni en la informacion; se resuelve con tareas rutinarias."},
     "2": {"nombre": "Menor", "descripcion": "Afecta a una persona o equipo; operacion casi normal; informacion no sensible o sin perdida."},
     "3": {"nombre": "Moderado", "descripcion": "Afecta a un area o servicio no critico; interrupcion acotada; posible exposicion limitada de informacion interna."},
     "4": {"nombre": "Mayor", "descripcion": "Afecta un servicio critico o a varias areas; exposicion de informacion confidencial o de clientes; recuperacion con esfuerzo significativo."},
     "5": {"nombre": "Severo", "descripcion": "Detiene operaciones esenciales o compromete informacion critica o datos personales a gran escala; consecuencias legales, economicas o reputacionales graves."}}
    $json$::jsonb,
    FALSE
 WHERE NOT EXISTS (SELECT 1 FROM modelos_riesgo WHERE organizacion_id = :'org_id'::uuid AND codigo = 'RIESGO_5X5' AND version_modelo = 1);

INSERT INTO matriz_riesgo_celdas (modelo_id, probabilidad, impacto, valor, nivel, prioridad)
SELECT m.id, p, i, p * i,
       CASE WHEN p * i <= 4 THEN 'BAJO' WHEN p * i <= 9 THEN 'MEDIO' WHEN p * i <= 16 THEN 'ALTO' ELSE 'CRITICO' END,
       CASE WHEN p * i <= 4 THEN 4 WHEN p * i <= 9 THEN 3 WHEN p * i <= 16 THEN 2 ELSE 1 END
  FROM modelos_riesgo m CROSS JOIN generate_series(1, 5) AS p CROSS JOIN generate_series(1, 5) AS i
 WHERE m.organizacion_id = :'org_id'::uuid AND m.codigo = 'RIESGO_5X5' AND m.version_modelo = 1
   AND NOT EXISTS (SELECT 1 FROM matriz_riesgo_celdas c WHERE c.modelo_id = m.id);

-- Activa SOLO si no hay otro modelo vigente (no desplaza un modelo que alguien ya haya activado).
UPDATE modelos_riesgo SET vigente = TRUE, vigente_desde = now()
 WHERE organizacion_id = :'org_id'::uuid AND codigo = 'RIESGO_5X5' AND version_modelo = 1 AND NOT vigente
   AND NOT EXISTS (SELECT 1 FROM modelos_riesgo o WHERE o.organizacion_id = :'org_id'::uuid AND o.codigo = 'RIESGO_5X5' AND o.vigente);

DO $$
DECLARE n int; d text;
BEGIN
    SELECT count(*) INTO n FROM matriz_riesgo_celdas c JOIN modelos_riesgo m ON m.id = c.modelo_id
     WHERE m.organizacion_id = (SELECT id FROM organizaciones WHERE dominio = current_setting('riesgos.dominio') AND deleted_at IS NULL) AND m.codigo = 'RIESGO_5X5' AND m.version_modelo = 1;
    IF n <> 25 THEN RAISE EXCEPTION 'Se esperaban 25 celdas y hay %', n; END IF;
END $$;
COMMIT;
SELECT m.version_modelo, m.vigente, count(c.*) AS celdas,
       count(*) FILTER (WHERE c.nivel = 'BAJO') AS bajo, count(*) FILTER (WHERE c.nivel = 'MEDIO') AS medio,
       count(*) FILTER (WHERE c.nivel = 'ALTO') AS alto, count(*) FILTER (WHERE c.nivel = 'CRITICO') AS critico
  FROM modelos_riesgo m JOIN matriz_riesgo_celdas c ON c.modelo_id = m.id WHERE m.organizacion_id = :'org_id'::uuid GROUP BY m.version_modelo, m.vigente;
