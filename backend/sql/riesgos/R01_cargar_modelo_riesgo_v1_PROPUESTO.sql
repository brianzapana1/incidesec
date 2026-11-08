-- INCIDESEC | R01: CARGA (SIN ACTIVAR) DEL MODELO DE RIESGO 5x5, VERSION 1, PARA UNA ORGANIZACION
-- ESTADO: PREPARADO, NO EJECUTADO. Los criterios y umbrales son una PROPUESTA pendiente de aprobacion explicita
--         (docs/academico/PROPUESTA_MODELO_RIESGO.md). No ejecutar hasta que el responsable los apruebe.
-- Solo INSERT en modelos_riesgo y matriz_riesgo_celdas. No crea tablas, no borra ni modifica filas, no activa el modelo
-- (vigente = FALSE): la activacion es un paso aparte (R02). Una sola transaccion: o se carga todo o nada.
--
-- Uso (solo Incidesec_test; respaldo previo segun backend/sql/README.md):
--   psql -h localhost -U <usuario> -d Incidesec_test -v ON_ERROR_STOP=1 -v org_id=<UUID de la organizacion> -f R01_cargar_modelo_riesgo_v1_PROPUESTO.sql
-- Reglas de la propuesta: nivel por R = P x I:  1-4 BAJO (prioridad 4) | 5-9 MEDIO (3) | 10-16 ALTO (2) | 17-25 CRITICO (1).

\set ON_ERROR_STOP on
\if :{?org_id}
\else
  \echo 'Falta -v org_id=<UUID>. Abortado.'
  \quit
\endif

SELECT current_database() = 'Incidesec_test' AS bd_ok \gset
\if :bd_ok
\else
  \echo 'Base distinta de Incidesec_test. Abortado: no se escribio nada.'
  \quit
\endif

BEGIN;

-- psql no interpola variables dentro de $...$: se pasan por parametros de sesion locales a la transaccion.
SELECT set_config('riesgos.org_id', :'org_id', true);

-- La organizacion debe existir y estar vigente.
DO $$
BEGIN
    IF NOT EXISTS (SELECT 1 FROM organizaciones WHERE id = current_setting('riesgos.org_id')::uuid AND deleted_at IS NULL) THEN
        RAISE EXCEPTION 'La organizacion % no existe o esta eliminada', current_setting('riesgos.org_id');
    END IF;
END $$;

INSERT INTO modelos_riesgo (organizacion_id, codigo, version_modelo, descripcion, criterios_probabilidad, criterios_impacto, vigente)
VALUES (
    :'org_id'::uuid, 'RIESGO_5X5', 1,
    'PROPUESTA v1 (pendiente de aprobacion): matriz 5x5, R = P x I, BAJO 1-4, MEDIO 5-9, ALTO 10-16, CRITICO 17-25.',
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
    FALSE);

-- Las 25 celdas; el nivel y la prioridad dependen solo de R = P x I (valor lo exige el CHECK de la tabla).
INSERT INTO matriz_riesgo_celdas (modelo_id, probabilidad, impacto, valor, nivel, prioridad)
SELECT m.id, p, i, p * i,
       CASE WHEN p * i <= 4 THEN 'BAJO' WHEN p * i <= 9 THEN 'MEDIO' WHEN p * i <= 16 THEN 'ALTO' ELSE 'CRITICO' END,
       CASE WHEN p * i <= 4 THEN 4 WHEN p * i <= 9 THEN 3 WHEN p * i <= 16 THEN 2 ELSE 1 END
  FROM modelos_riesgo m
 CROSS JOIN generate_series(1, 5) AS p
 CROSS JOIN generate_series(1, 5) AS i
 WHERE m.organizacion_id = :'org_id'::uuid AND m.codigo = 'RIESGO_5X5' AND m.version_modelo = 1;

-- Verificacion dentro de la transaccion: exactamente 25 celdas y modelo NO activado.
DO $$
DECLARE n int;
BEGIN
    SELECT count(*) INTO n FROM matriz_riesgo_celdas c JOIN modelos_riesgo m ON m.id = c.modelo_id
     WHERE m.organizacion_id = current_setting('riesgos.org_id')::uuid AND m.codigo = 'RIESGO_5X5' AND m.version_modelo = 1;
    IF n <> 25 THEN RAISE EXCEPTION 'Se esperaban 25 celdas y hay %', n; END IF;
    IF EXISTS (SELECT 1 FROM modelos_riesgo WHERE organizacion_id = current_setting('riesgos.org_id')::uuid AND codigo = 'RIESGO_5X5' AND version_modelo = 1 AND vigente) THEN
        RAISE EXCEPTION 'El modelo no debe quedar activo en R01';
    END IF;
END $$;

COMMIT;
\echo 'Modelo RIESGO_5X5 v1 cargado SIN activar. Verifique con R03 y active con R02 solo tras la aprobacion.'
