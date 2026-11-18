-- V9 — Liberación directa configurable de correo retenido (PROPUESTA, NO APLICADA, NO APROBADA). Requiere autorización expresa y respaldo verificable.
-- Aplicación controlada (cuando se apruebe): backend/scripts/aplicar-sql.ps1 en Incidesec_test (respaldo, ensayo con ROLLBACK, -Aplicar).
--
-- POR QUÉ HACE FALTA UN CAMBIO DE ESQUEMA: la base impone hoy los «cuatro ojos» (V8): CHECK (decidida_por <> solicitada_por) y CHECK (una LIBERAR
-- que pasó de SOLICITADA necesita decidida_por). Una liberación directa (la misma persona pide y autoriza) viola ambas aunque el servicio lo intente.
-- Esta propuesta NO debilita el control por defecto: todo sigue siendo DOBLE salvo que la organización lo cambie explícitamente.
--
-- ADITIVA y reversible (V9__liberacion_directa_ROLLBACK.sql). Una sola transacción. No modifica ni borra datos: las órdenes existentes quedan 'DOBLE'.
BEGIN;

DO $pre$
BEGIN
  IF to_regclass('public.ordenes_correo') IS NULL THEN RAISE EXCEPTION 'V9: falta ordenes_correo (V8)'; END IF;
  IF EXISTS (SELECT 1 FROM information_schema.columns WHERE table_schema = 'public' AND table_name = 'ordenes_correo' AND column_name = 'aprobacion') THEN
    RAISE EXCEPTION 'V9: ordenes_correo.aprobacion ya existe';
  END IF;
END
$pre$;

-- 1) Política de la organización: DOBLE (por defecto, aprobación de otra persona) o DIRECTA (quien tiene el permiso nuevo libera sin segunda aprobación).
--    El tope de puntuación de Rspamd impide la liberación directa de lo más riesgoso: por encima de él siempre se exige DOBLE. NULL = sin tope.
ALTER TABLE configuracion_organizacion
    ADD COLUMN liberacion_correo VARCHAR(10) NOT NULL DEFAULT 'DOBLE' CHECK (liberacion_correo IN ('DOBLE', 'DIRECTA')),
    ADD COLUMN liberacion_directa_max_puntuacion NUMERIC(6, 2) CHECK (liberacion_directa_max_puntuacion IS NULL OR liberacion_directa_max_puntuacion >= 0);

-- 2) Cómo se autorizó CADA orden (queda como evidencia inmutable en la propia fila).
ALTER TABLE ordenes_correo
    ADD COLUMN aprobacion VARCHAR(6) NOT NULL DEFAULT 'DOBLE' CHECK (aprobacion IN ('DOBLE', 'DIRECTA'));

-- 3) Se reemplazan los dos CHECK de cuatro ojos por versiones que admiten la autorización directa SOLO cuando la fila la declara.
DO $c$
DECLARE r record;
BEGIN
  FOR r IN SELECT conname FROM pg_constraint
            WHERE conrelid = 'public.ordenes_correo'::regclass AND contype = 'c'
              AND (pg_get_constraintdef(oid) LIKE '%decidida_por <> solicitada_por%'
                   OR (pg_get_constraintdef(oid) LIKE '%LIBERAR%' AND pg_get_constraintdef(oid) LIKE '%decidida_por IS NOT NULL%'))
  LOOP
    EXECUTE format('ALTER TABLE ordenes_correo DROP CONSTRAINT %I', r.conname);
  END LOOP;
END
$c$;
ALTER TABLE ordenes_correo
    ADD CONSTRAINT ck_ordenes_correo_cuatro_ojos CHECK (decidida_por IS NULL OR decidida_por <> solicitada_por OR aprobacion = 'DIRECTA'),
    ADD CONSTRAINT ck_ordenes_correo_liberar_decidida CHECK (tipo <> 'LIBERAR' OR estado IN ('SOLICITADA', 'CANCELADA') OR decidida_por IS NOT NULL),
    -- una liberación DIRECTA nace ya decidida y por la misma persona: no puede quedar «SOLICITADA» esperando a otra
    ADD CONSTRAINT ck_ordenes_correo_directa CHECK (aprobacion <> 'DIRECTA' OR (tipo = 'LIBERAR' AND decidida_por = solicitada_por AND decidida_at IS NOT NULL));

-- 4) Permiso explícito y separado: ni CORREO_LIBERAR_SOLICITAR ni CORREO_LIBERAR_APROBAR bastan para liberar directamente.
INSERT INTO permisos (codigo, descripcion) VALUES
  ('CORREO_LIBERAR_DIRECTO', 'Liberar un correo retenido sin segunda aprobacion cuando la politica de la organizacion lo permite')
ON CONFLICT (codigo) DO NOTHING;

COMMIT;
