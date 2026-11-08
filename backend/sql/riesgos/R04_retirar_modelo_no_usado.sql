-- INCIDESEC | R04: RETIRO (NO es un rollback automatico) DE UNA VERSION DE MODELO CARGADA POR ERROR (destructivo y acotado)
-- ESTADO: PREPARADO, NO EJECUTADO. Requiere aprobacion explicita y respaldo verificable.
-- Solo elimina una version que NO esta vigente y NO tiene evaluaciones (si las tiene, la FK RESTRICT y la guarda lo impiden:
-- un modelo usado jamas se borra; se crea una version nueva). Elimina sus 25 celdas y la fila del modelo, nada mas.
--
-- Uso (solo Incidesec_test):
--   psql -h localhost -U <usuario> -d Incidesec_test -v ON_ERROR_STOP=1 -v org_id=<UUID> -v version=<n> -f R04_retirar_modelo_no_usado.sql
\set ON_ERROR_STOP on

SELECT current_database() = 'Incidesec_test' AS bd_ok \gset
\if :bd_ok
\else
  \echo 'Base distinta de Incidesec_test. Abortado.'
  \quit
\endif

BEGIN;

SELECT set_config('riesgos.org_id', :'org_id', true), set_config('riesgos.version', :'version', true);

DO $$
DECLARE mid uuid;
BEGIN
    SELECT id INTO mid FROM modelos_riesgo
     WHERE organizacion_id = current_setting('riesgos.org_id')::uuid AND codigo = 'RIESGO_5X5'
       AND version_modelo = current_setting('riesgos.version')::int;
    IF mid IS NULL THEN RAISE EXCEPTION 'No existe esa version'; END IF;
    IF EXISTS (SELECT 1 FROM modelos_riesgo WHERE id = mid AND vigente) THEN RAISE EXCEPTION 'La version esta vigente: no se retira'; END IF;
    IF EXISTS (SELECT 1 FROM configuracion_organizacion WHERE modelo_riesgo_predeterminado_id = mid) THEN RAISE EXCEPTION 'La version es el modelo predeterminado de la organizacion: no se retira'; END IF;
    IF EXISTS (SELECT 1 FROM evaluaciones_riesgo WHERE modelo_id = mid) THEN RAISE EXCEPTION 'La version tiene evaluaciones: no se retira'; END IF;
    DELETE FROM matriz_riesgo_celdas WHERE modelo_id = mid;
    DELETE FROM modelos_riesgo WHERE id = mid;
END $$;

COMMIT;
