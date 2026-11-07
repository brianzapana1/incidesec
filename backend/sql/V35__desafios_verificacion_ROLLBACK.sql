-- INCIDESEC | REVERSION de V35__desafios_verificacion.sql
-- ESTADO: PREPARADA, NO EJECUTADA. Es DESTRUCTIVA (elimina la tabla nueva y sus desafios): exige aprobacion explicita.
-- Solo afecta a la tabla agregada por V35; no toca las 34 tablas originales.
-- Antes: SELECT current_database();  y respaldo (pg_dump) si la tabla contiene datos que se quieran conservar.
BEGIN;
DROP TABLE IF EXISTS desafios_verificacion;
COMMIT;
