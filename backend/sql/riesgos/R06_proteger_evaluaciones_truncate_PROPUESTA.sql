-- INCIDESEC | R06: PROTECCION CONTRA TRUNCATE DEL HISTORIAL DE EVALUACIONES DE RIESGO (propuesta)
-- ESTADO: PREPARADO, NO EJECUTADO. Cambia la base (agrega un trigger); requiere aprobacion explicita y respaldo.
-- El trigger existente trg_proteger_evaluaciones es POR FILA (UPDATE/DELETE) y no se dispara con TRUNCATE.
-- Este script solo AGREGA un trigger por sentencia que reutiliza fn_impedir_modificacion_historial() (siempre lanza excepcion).
-- Mismo patron que backend/sql/privilegios_minimos_aplicacion.sql para eventos_auditoria. No altera datos ni el trigger existente.
-- Un superusuario aun podria deshabilitar el trigger: la defensa completa incluye el rol de aplicacion sin TRUNCATE
-- (privilegios_minimos_aplicacion.sql).
--
-- Uso (solo Incidesec_test):  psql -h localhost -U <usuario> -d Incidesec_test -v ON_ERROR_STOP=1 -f R06_proteger_evaluaciones_truncate_PROPUESTA.sql
-- Rollback: DROP TRIGGER trg_proteger_evaluaciones_truncate ON evaluaciones_riesgo;
-- (acciones_seguimiento tiene el mismo hueco; se puede agregar un trigger analogo con la misma aprobacion.)
\set ON_ERROR_STOP on

SELECT current_database() = 'Incidesec_test' AS bd_ok \gset
\if :bd_ok
\else
  \echo 'Base distinta de Incidesec_test. Abortado.'
  \quit
\endif

BEGIN;
DROP TRIGGER IF EXISTS trg_proteger_evaluaciones_truncate ON evaluaciones_riesgo;
CREATE TRIGGER trg_proteger_evaluaciones_truncate
BEFORE TRUNCATE ON evaluaciones_riesgo
FOR EACH STATEMENT EXECUTE FUNCTION fn_impedir_modificacion_historial();
COMMIT;
