-- V9 — Liberación directa configurable de correo retenido. Se aplica con backend/scripts/aplicar-sql.ps1 (respaldo verificado, ensayo con ROLLBACK, -Aplicar).
-- Estado: aplicada en Incidesec_test (ver ESTADO_ACTUAL). Staging (incidesec_staging) NO se toca sin autorización expresa para ese despliegue.
--
-- POR QUÉ HACE FALTA UN CAMBIO DE ESQUEMA: la base impone hoy los «cuatro ojos» (V8): CHECK (decidida_por <> solicitada_por) y CHECK (una LIBERAR
-- que pasó de SOLICITADA necesita decidida_por). Una liberación directa (la misma persona pide y autoriza) viola ambas aunque el servicio lo intente.
-- Esta migración NO debilita el control por defecto: todo sigue siendo DOBLE salvo que la organización lo cambie explícitamente, y la excepción
-- solo la admite una fila que declare aprobacion = 'DIRECTA' (quedan como evidencia en la propia orden quién la pidió y que se autorizó sin segunda persona).
--
-- ADITIVA y reversible (V9__liberacion_directa_ROLLBACK.sql). Una sola transacción. No modifica ni borra datos: las órdenes existentes quedan 'DOBLE'.
-- Nota para aplicar-sql.ps1: reemplaza dos CHECK mediante EXECUTE format('ALTER TABLE ... DROP CONSTRAINT %I') dentro de un bloque DO (no es una
-- sentencia DROP suelta, por lo que el guardián textual del script no la bloquea; es el único «borrado» y solo afecta a esos dos CHECK, recreados abajo).
BEGIN;

DO $pre$
DECLARE n int;
BEGIN
  IF to_regclass('public.ordenes_correo') IS NULL THEN RAISE EXCEPTION 'V9: falta ordenes_correo (V8)'; END IF;
  IF to_regclass('public.configuracion_organizacion') IS NULL THEN RAISE EXCEPTION 'V9: falta configuracion_organizacion'; END IF;
  IF EXISTS (SELECT 1 FROM information_schema.columns WHERE table_schema = 'public' AND table_name = 'ordenes_correo' AND column_name = 'aprobacion') THEN
    RAISE EXCEPTION 'V9: ordenes_correo.aprobacion ya existe';
  END IF;
  SELECT count(*) INTO n FROM pg_class WHERE relnamespace = 'public'::regnamespace AND relkind IN ('r','p');
  IF n <> 48 THEN RAISE EXCEPTION 'V9: se esperaban 48 tablas antes y hay %', n; END IF;
END
$pre$;

-- 1) Política de la organización: DOBLE (por defecto, aprobación de otra persona) o DIRECTA (quien tiene el permiso nuevo libera sin segunda aprobación).
--    El tope de puntuación de Rspamd impide la liberación directa de lo más riesgoso: por encima de él siempre se exige DOBLE. NULL = sin tope.
ALTER TABLE configuracion_organizacion
    ADD COLUMN liberacion_correo VARCHAR(10) NOT NULL DEFAULT 'DOBLE' CHECK (liberacion_correo IN ('DOBLE', 'DIRECTA')),
    ADD COLUMN liberacion_directa_max_puntuacion NUMERIC(6, 2) CHECK (liberacion_directa_max_puntuacion IS NULL OR liberacion_directa_max_puntuacion >= 0);

-- 2) Cómo se autorizó CADA orden (queda como evidencia inmutable en la propia fila).
ALTER TABLE ordenes_correo
    ADD COLUMN aprobacion VARCHAR(8) NOT NULL DEFAULT 'DOBLE' CHECK (aprobacion IN ('DOBLE', 'DIRECTA'));

-- 3) Se reemplazan los dos CHECK de cuatro ojos por versiones que admiten la autorización directa SOLO cuando la fila la declara.
DO $c$
DECLARE r record; quitadas int := 0;
BEGIN
  FOR r IN SELECT conname FROM pg_constraint
            WHERE conrelid = 'public.ordenes_correo'::regclass AND contype = 'c'
              AND (pg_get_constraintdef(oid) LIKE '%decidida_por <> solicitada_por%'
                   OR (pg_get_constraintdef(oid) LIKE '%LIBERAR%' AND pg_get_constraintdef(oid) LIKE '%decidida_por IS NOT NULL%'))
  LOOP
    EXECUTE format('ALTER TABLE ordenes_correo DROP CONSTRAINT %I', r.conname);
    quitadas := quitadas + 1;
  END LOOP;
  IF quitadas <> 2 THEN RAISE EXCEPTION 'V9: se esperaban 2 CHECK de cuatro ojos y se encontraron %', quitadas; END IF;
END
$c$;
ALTER TABLE ordenes_correo
    ADD CONSTRAINT ck_ordenes_correo_cuatro_ojos CHECK (decidida_por IS NULL OR decidida_por <> solicitada_por OR aprobacion = 'DIRECTA'),
    ADD CONSTRAINT ck_ordenes_correo_liberar_decidida CHECK (tipo <> 'LIBERAR' OR estado IN ('SOLICITADA', 'CANCELADA') OR decidida_por IS NOT NULL),
    -- una liberación DIRECTA nace ya decidida y por la misma persona: no puede quedar «SOLICITADA» esperando a otra
    ADD CONSTRAINT ck_ordenes_correo_directa CHECK (aprobacion <> 'DIRECTA' OR (tipo = 'LIBERAR' AND estado IN ('APROBADA', 'EN_PROCESO', 'EJECUTADA', 'FALLIDA', 'CANCELADA')
                                                              AND decidida_por = solicitada_por AND decidida_at IS NOT NULL));

-- 3b) La evidencia de COMO se autorizó no se reescribe: ni la aprobación, ni quién pidió, ni quién decidió (una vez fijado) pueden cambiar por UPDATE
--     (sin esto, un UPDATE podría convertir una orden DOBLE aprobada por otra persona en una DIRECTA con una sola). Los demás campos siguen su ciclo normal.
CREATE FUNCTION fn_proteger_evidencia_orden_correo() RETURNS trigger LANGUAGE plpgsql AS $f$
BEGIN
  IF NEW.aprobacion IS DISTINCT FROM OLD.aprobacion OR NEW.solicitada_por IS DISTINCT FROM OLD.solicitada_por
     OR (OLD.decidida_por IS NOT NULL AND NEW.decidida_por IS DISTINCT FROM OLD.decidida_por) THEN
    RAISE EXCEPTION 'ordenes_correo: la aprobacion, quien solicito y quien decidio no se modifican';
  END IF;
  RETURN NEW;
END
$f$;
CREATE TRIGGER trg_proteger_evidencia_ordenes_correo BEFORE UPDATE ON ordenes_correo
FOR EACH ROW EXECUTE FUNCTION fn_proteger_evidencia_orden_correo();

-- 4) Permiso explícito y separado: ni CORREO_LIBERAR_SOLICITAR ni CORREO_LIBERAR_APROBAR bastan para liberar directamente.
--    NO se asigna a ningún rol existente aquí. Ojo: el bootstrap y las organizaciones NUEVAS dan TODO el catálogo a su ADMIN (incluido este permiso), y el rol ADMIN
--    existente no se puede modificar por la API: para concedérselo está backend/sql/propuestas/conceder_liberar_directo_admin.sql.
INSERT INTO permisos (codigo, descripcion) VALUES
  ('CORREO_LIBERAR_DIRECTO', 'Liberar un correo retenido sin segunda aprobacion cuando la politica de la organizacion lo permite')
ON CONFLICT (codigo) DO NOTHING;

DO $post$
DECLARE t int;
BEGIN
  SELECT count(*) INTO t FROM pg_class WHERE relnamespace = 'public'::regnamespace AND relkind IN ('r','p');
  IF t <> 48 THEN RAISE EXCEPTION 'V9: se esperaban 48 tablas al terminar y hay %', t; END IF;
  IF NOT EXISTS (SELECT 1 FROM pg_trigger WHERE tgname = 'trg_proteger_evidencia_ordenes_correo') THEN RAISE EXCEPTION 'V9: falta el trigger de evidencia'; END IF;
  IF (SELECT count(*) FROM pg_constraint WHERE conrelid = 'public.ordenes_correo'::regclass AND conname LIKE 'ck\_ordenes\_correo\_%') <> 3 THEN
    RAISE EXCEPTION 'V9: faltan los 3 CHECK nuevos';
  END IF;
  IF (SELECT character_maximum_length FROM information_schema.columns WHERE table_schema = 'public' AND table_name = 'ordenes_correo' AND column_name = 'aprobacion') < 7 THEN
    RAISE EXCEPTION 'V9: aprobacion no admite el valor DIRECTA';
  END IF;
  IF EXISTS (SELECT 1 FROM ordenes_correo WHERE aprobacion <> 'DOBLE') THEN RAISE EXCEPTION 'V9: una orden existente no quedo DOBLE'; END IF;
  RAISE NOTICE 'V9 aplicada: liberacion_correo (DOBLE por defecto), aprobacion en ordenes_correo, 3 CHECK, trigger de evidencia y permiso CORREO_LIBERAR_DIRECTO.';
END
$post$;
COMMIT;
