-- V8 — Control del gateway de correo (H-13 retención/liberación y H-14 credenciales por función). APROBADA por el usuario el 2026-11-16.
-- ADITIVA: una columna nueva, una tabla nueva, 5 permisos nuevos. No modifica ni borra datos existentes. Una sola transacción.
-- Se aplica DESPUÉS del Esquema Académico 1.0 (47 tablas) y deja 48. Aplicación controlada en Incidesec_test: backend/scripts/aplicar-sql.ps1
-- (respaldo verificado, ensayo con ROLLBACK, -Aplicar). En una instalación nueva: después de
-- docs/sql/IncideSec_Esquema_Academico_1_0_47_Tablas_DESDE_CERO.sql (ver docs/arquitectura/GUIA_BASE_DATOS_RECONSTRUCCION.md).
-- Reutiliza: credenciales_fuente (V4) para las credenciales por función, senales_correo para identificar el mensaje, eventos_auditoria
-- para el historial (no se crea una tabla de auditoría propia) y fn_impedir_modificacion_historial (V1) para impedir borrados.
BEGIN;

DO $pre$
DECLARE t int;
BEGIN
  SELECT count(*) INTO t FROM pg_class WHERE relnamespace = 'public'::regnamespace AND relkind IN ('r','p');
  IF t <> 47 THEN RAISE EXCEPTION 'V8: se esperaban 47 tablas (Esquema Academico 1.0) y hay %', t; END IF;
  IF to_regclass('public.ordenes_correo') IS NOT NULL THEN RAISE EXCEPTION 'V8: ordenes_correo ya existe'; END IF;
  IF EXISTS (SELECT 1 FROM information_schema.columns WHERE table_schema = 'public' AND table_name = 'credenciales_fuente' AND column_name = 'ambito') THEN
    RAISE EXCEPTION 'V8: credenciales_fuente.ambito ya existe';
  END IF;
END
$pre$;

-- H-14. Función de cada clave técnica: INGESTA (enviar eventos), POLITICAS (tirar y confirmar políticas), ORDENES (tirar y confirmar órdenes
-- de retención o liberación). Las claves existentes quedan como INGESTA: siguen sirviendo exactamente para lo que servían.
ALTER TABLE credenciales_fuente ADD COLUMN ambito VARCHAR(12) NOT NULL DEFAULT 'INGESTA'
    CHECK (ambito IN ('INGESTA', 'POLITICAS', 'ORDENES'));
CREATE INDEX ix_credenciales_fuente_ambito ON credenciales_fuente (organizacion_id, fuente_id, ambito) WHERE estado = 'ACTIVA';

-- H-13. Orden de tratamiento de UN mensaje retenido o en cola, sobre la señal de correo que lo identifica. IncideSec la autoriza; el adaptador
-- del gateway la tira con una clave ORDENES, comprueba el estado real de la cola y ejecuta solo `postsuper -H|-h <cola>` de ese mensaje.
-- EJECUTADA = Postfix aceptó la orden; la ENTREGA se demuestra después con el evento de entrega (status=sent), nunca con esta fila.
CREATE TABLE ordenes_correo (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    organizacion_id UUID NOT NULL REFERENCES organizaciones(id) ON DELETE RESTRICT,
    fuente_id UUID NOT NULL,
    senal_id UUID NOT NULL,
    tipo VARCHAR(10) NOT NULL CHECK (tipo IN ('LIBERAR', 'RETENER')),
    smtp_queue_id VARCHAR(20) NOT NULL CHECK (smtp_queue_id ~ '^[0-9A-Za-z]{6,20}$'),
    destinatario VARCHAR(320),
    estado VARCHAR(12) NOT NULL DEFAULT 'SOLICITADA'
        CHECK (estado IN ('SOLICITADA', 'APROBADA', 'EN_PROCESO', 'EJECUTADA', 'FALLIDA', 'RECHAZADA', 'CANCELADA')),
    motivo TEXT NOT NULL CHECK (btrim(motivo) <> '' AND length(motivo) <= 1000),
    solicitada_por UUID NOT NULL,
    solicitada_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    decidida_por UUID,
    decidida_at TIMESTAMPTZ,
    motivo_decision TEXT CHECK (motivo_decision IS NULL OR length(motivo_decision) <= 1000),
    tomada_por_credencial UUID REFERENCES credenciales_fuente(id) ON DELETE RESTRICT,
    tomada_at TIMESTAMPTZ,
    resultado_codigo VARCHAR(60) CHECK (resultado_codigo IS NULL OR resultado_codigo ~ '^[A-Za-z0-9_.:/ -]{1,60}$'),
    finalizada_at TIMESTAMPTZ,
    CONSTRAINT uq_ordenes_correo_tenant_id UNIQUE (organizacion_id, id),
    FOREIGN KEY (organizacion_id, fuente_id) REFERENCES fuentes_integracion(organizacion_id, id) ON DELETE RESTRICT,
    FOREIGN KEY (organizacion_id, senal_id) REFERENCES senales_correo(organizacion_id, senal_id) ON DELETE RESTRICT,
    FOREIGN KEY (organizacion_id, solicitada_por) REFERENCES usuarios(organizacion_id, id) ON DELETE RESTRICT,
    FOREIGN KEY (organizacion_id, decidida_por) REFERENCES usuarios(organizacion_id, id) ON DELETE RESTRICT,
    -- liberar exige la aprobación de OTRA persona (cuatro ojos); retener no necesita aprobación
    CHECK (decidida_por IS NULL OR decidida_por <> solicitada_por),
    CHECK (tipo <> 'LIBERAR' OR estado IN ('SOLICITADA', 'CANCELADA') OR decidida_por IS NOT NULL),
    CHECK (estado NOT IN ('EN_PROCESO', 'EJECUTADA', 'FALLIDA') OR (tomada_at IS NOT NULL AND tomada_por_credencial IS NOT NULL)),
    CHECK (estado NOT IN ('EJECUTADA', 'FALLIDA', 'RECHAZADA', 'CANCELADA') OR finalizada_at IS NOT NULL),
    CHECK (finalizada_at IS NULL OR finalizada_at >= solicitada_at)
);
-- Prevención de doble orden: a lo sumo una orden abierta del mismo tipo por mensaje (señal).
CREATE UNIQUE INDEX ux_ordenes_correo_abierta ON ordenes_correo (organizacion_id, senal_id, tipo)
    WHERE estado IN ('SOLICITADA', 'APROBADA', 'EN_PROCESO');
CREATE INDEX ix_ordenes_correo_gateway ON ordenes_correo (organizacion_id, fuente_id, estado, solicitada_at)
    WHERE estado IN ('APROBADA', 'EN_PROCESO');
CREATE INDEX ix_ordenes_correo_fecha ON ordenes_correo (organizacion_id, solicitada_at DESC);
-- Historial: las órdenes cambian de estado pero nunca se borran.
CREATE TRIGGER trg_proteger_ordenes_correo BEFORE DELETE ON ordenes_correo
FOR EACH ROW EXECUTE FUNCTION fn_impedir_modificacion_historial();

-- Permisos nuevos (catálogo global; mismo texto que Permisos.CATALOGO). Repetible.
INSERT INTO permisos (codigo, descripcion) VALUES
  ('CORREO_POLITICAS_GESTIONAR', 'Crear y modificar politicas de correo del gateway (borradores)'),
  ('CORREO_POLITICAS_PUBLICAR', 'Publicar y desactivar politicas de correo en el gateway'),
  ('CORREO_RETENER', 'Ordenar la retencion de un correo en la cola del gateway'),
  ('CORREO_LIBERAR_SOLICITAR', 'Solicitar la liberacion de un correo retenido'),
  ('CORREO_LIBERAR_APROBAR', 'Aprobar o rechazar la liberacion de un correo retenido solicitada por otra persona')
ON CONFLICT (codigo) DO NOTHING;

DO $post$
DECLARE t int;
BEGIN
  SELECT count(*) INTO t FROM pg_class WHERE relnamespace = 'public'::regnamespace AND relkind IN ('r','p');
  IF t <> 48 THEN RAISE EXCEPTION 'V8: se esperaban 48 tablas al terminar y hay %', t; END IF;
  RAISE NOTICE 'V8 aplicada: 48 tablas; credenciales_fuente.ambito y ordenes_correo creadas.';
END
$post$;
COMMIT;
