-- INCIDESEC | R02: ACTIVACION CONTROLADA DE UNA VERSION DEL MODELO DE RIESGO
-- ESTADO: PREPARADO, NO EJECUTADO. Requiere aprobacion explicita de los criterios y umbrales (R01 ya cargado y verificado con R03).
-- Marca como vigente la version indicada y deja NO vigentes las demas versiones del mismo codigo de la organizacion.
-- No borra ni modifica celdas; las evaluaciones ya registradas siguen apuntando a su modelo (modelo_id) y version.
-- Una sola transaccion. El indice ux_modelos_riesgo_vigente garantiza un unico vigente por (organizacion, codigo).
--
-- Uso (solo Incidesec_test):
--   psql -h localhost -U <usuario> -d Incidesec_test -v ON_ERROR_STOP=1 -v org_id=<UUID> -v version=<n> -f R02_activar_modelo_riesgo.sql
-- Por defecto codigo RIESGO_5X5.

\set ON_ERROR_STOP on
\if :{?org_id}
\else
  \echo 'Falta -v org_id=<UUID>. Abortado.'
  \quit
\endif
\if :{?version}
\else
  \echo 'Falta -v version=<n>. Abortado.'
  \quit
\endif

SELECT current_database() = 'Incidesec_test' AS bd_ok \gset
\if :bd_ok
\else
  \echo 'Base distinta de Incidesec_test. Abortado: no se escribio nada.'
  \quit
\endif

BEGIN;

SELECT set_config('riesgos.org_id', :'org_id', true), set_config('riesgos.version', :'version', true);

-- El modelo a activar debe existir y tener exactamente las 25 celdas.
DO $$
DECLARE n int;
BEGIN
    SELECT count(*) INTO n FROM matriz_riesgo_celdas c JOIN modelos_riesgo m ON m.id = c.modelo_id
     WHERE m.organizacion_id = current_setting('riesgos.org_id')::uuid AND m.codigo = 'RIESGO_5X5'
       AND m.version_modelo = current_setting('riesgos.version')::int;
    IF n <> 25 THEN RAISE EXCEPTION 'El modelo RIESGO_5X5 v% no existe o no tiene 25 celdas (hay %)', current_setting('riesgos.version'), n; END IF;
END $$;

UPDATE modelos_riesgo SET vigente = FALSE
 WHERE organizacion_id = :'org_id'::uuid AND codigo = 'RIESGO_5X5' AND vigente AND version_modelo <> :version;

UPDATE modelos_riesgo SET vigente = TRUE, vigente_desde = now()
 WHERE organizacion_id = :'org_id'::uuid AND codigo = 'RIESGO_5X5' AND version_modelo = :version AND NOT vigente;

COMMIT;
\echo 'Activacion terminada. Verifique con R03.'
