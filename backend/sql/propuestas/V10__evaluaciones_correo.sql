-- V10 — Evaluación preentrega obligatoria del correo con las dos IA (F8, D-CORREO-IA-01). Contrato: docs_maestra/MODULOS/18_SERVIDOR_SMTP_PROPIO/22_F8_DECISION_PREENTREGA_DOS_IA.md
-- Se aplica con backend/scripts/aplicar-sql.ps1 (respaldo verificado, ensayo con ROLLBACK, -Aplicar SOLO con autorización expresa). No se aplica en staging ni en incidesec_dev.
--
-- POR QUÉ HACE FALTA UN CAMBIO DE ESQUEMA: la decisión preentrega es un registro propio con ciclo de vida (pendiente, en proceso, decidida, incierta, error),
-- resultados de dos IA, veredicto determinista, versión del motor y estado de entrega del veredicto al gateway. Ninguna tabla existente lo admite sin
-- relajar sus CHECK (ordenes_correo solo admite LIBERAR/RETENER; resultados_ia exige un modelo por organización y una decisión humana).
--
-- ADITIVA y reversible (V10__evaluaciones_correo_ROLLBACK.sql). Una sola transacción. No modifica ni borra datos. Sin permisos nuevos (ver: SENALES_LEER;
-- el gateway usa las credenciales INGESTA y ORDENES de su fuente). La configuración por fuente va en fuentes_integracion.configuracion_no_secreta.
BEGIN;

DO $pre$
DECLARE n int;
BEGIN
  IF to_regclass('public.evaluaciones_correo') IS NOT NULL THEN RAISE EXCEPTION 'V10: evaluaciones_correo ya existe'; END IF;
  IF NOT EXISTS (SELECT 1 FROM information_schema.columns WHERE table_schema = 'public' AND table_name = 'ordenes_correo' AND column_name = 'aprobacion') THEN
    RAISE EXCEPTION 'V10: falta V9 (ordenes_correo.aprobacion)';
  END IF;
  SELECT count(*) INTO n FROM pg_class WHERE relnamespace = 'public'::regnamespace AND relkind IN ('r','p');
  IF n <> 48 THEN RAISE EXCEPTION 'V10: se esperaban 48 tablas antes y hay %', n; END IF;
END
$pre$;

CREATE TABLE evaluaciones_correo (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    organizacion_id UUID NOT NULL REFERENCES organizaciones(id) ON DELETE RESTRICT,
    fuente_id UUID NOT NULL,
    smtp_queue_id VARCHAR(20) NOT NULL CHECK (smtp_queue_id ~ '^[0-9A-Za-z]{6,20}$'),
    sha256 CHAR(64) NOT NULL CHECK (sha256 ~ '^[0-9a-f]{64}$'),
    senal_id UUID,
    -- Entrada mínima (asunto, texto, urls, adjuntos, autenticación, ISC_*). Al decidir se eliminan texto y urls (privacidad); quedan hash y metadatos.
    entrada JSONB NOT NULL CHECK (jsonb_typeof(entrada) = 'object'),
    estado VARCHAR(12) NOT NULL DEFAULT 'PENDIENTE'
        CHECK (estado IN ('PENDIENTE', 'EN_PROCESO', 'DECIDIDA', 'INCIERTA')),
    intentos INTEGER NOT NULL DEFAULT 0 CHECK (intentos BETWEEN 0 AND 100),
    proximo_intento_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    resultado_clasificador JSONB CHECK (resultado_clasificador IS NULL OR jsonb_typeof(resultado_clasificador) = 'object'),
    resultado_llm JSONB CHECK (resultado_llm IS NULL OR jsonb_typeof(resultado_llm) = 'object'),
    categoria VARCHAR(16) CHECK (categoria IS NULL OR categoria IN ('LEGITIMO', 'SPAM', 'PHISHING', 'MALWARE_INDICIO', 'INCIERTO')),
    veredicto VARCHAR(22) CHECK (veredicto IS NULL OR veredicto IN ('ENTREGAR', 'RETENER_LIBERABLE', 'RETENER_NO_LIBERABLE', 'BLOQUEAR')),
    motivos JSONB NOT NULL DEFAULT '[]'::jsonb CHECK (jsonb_typeof(motivos) = 'array'),
    version_motor VARCHAR(40),
    version_politica VARCHAR(80),
    modelo_validado BOOLEAN,
    incidente_id UUID,
    incidente_motivo VARCHAR(60),
    gateway_estado VARCHAR(10) NOT NULL DEFAULT 'NO_APLICA'
        CHECK (gateway_estado IN ('NO_APLICA', 'PENDIENTE', 'EN_PROCESO', 'APLICADO', 'FALLIDO')),
    gateway_codigo VARCHAR(60) CHECK (gateway_codigo IS NULL OR gateway_codigo ~ '^[A-Z0-9_]{1,60}$'),
    tomada_por_credencial UUID REFERENCES credenciales_fuente(id) ON DELETE RESTRICT,
    tomada_at TIMESTAMPTZ,
    creada_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    decidida_at TIMESTAMPTZ,
    aplicada_at TIMESTAMPTZ,
    CONSTRAINT uq_evaluaciones_correo_tenant_id UNIQUE (organizacion_id, id),
    -- Una evaluación por mensaje de una fuente: la repetición con el mismo sha256 es idempotente; con otro, conflicto.
    CONSTRAINT uq_evaluaciones_correo_mensaje UNIQUE (organizacion_id, fuente_id, smtp_queue_id),
    -- Un incidente automático como máximo por evaluación (deduplicación ante reintentos).
    CONSTRAINT uq_evaluaciones_correo_incidente UNIQUE (organizacion_id, incidente_id),
    FOREIGN KEY (organizacion_id, fuente_id) REFERENCES fuentes_integracion(organizacion_id, id) ON DELETE RESTRICT,
    FOREIGN KEY (organizacion_id, senal_id) REFERENCES senales(organizacion_id, id) ON DELETE RESTRICT,
    FOREIGN KEY (organizacion_id, incidente_id) REFERENCES incidentes(organizacion_id, id) ON DELETE RESTRICT,
    -- Coherencia: solo una evaluación DECIDIDA tiene veredicto, categoría, motor y fecha; una INCIERTA nunca tiene veredicto.
    CHECK ((estado = 'DECIDIDA') = (veredicto IS NOT NULL)),
    CHECK (estado <> 'DECIDIDA' OR (categoria IS NOT NULL AND version_motor IS NOT NULL AND decidida_at IS NOT NULL AND senal_id IS NOT NULL)),
    CHECK (estado <> 'INCIERTA' OR (decidida_at IS NOT NULL AND version_motor IS NOT NULL)),
    -- El veredicto es coherente con la categoría (sin bypass: spam/phishing/malware nunca ENTREGAR ni RETENER_LIBERABLE).
    CHECK (veredicto IS NULL
        OR (veredicto IN ('ENTREGAR', 'RETENER_LIBERABLE') AND categoria = 'LEGITIMO')
        OR (veredicto = 'RETENER_NO_LIBERABLE' AND categoria = 'SPAM')
        OR (veredicto = 'BLOQUEAR' AND categoria IN ('PHISHING', 'MALWARE_INDICIO'))),
    -- Solo hay algo que entregar al gateway cuando hay veredicto.
    CHECK (gateway_estado = 'NO_APLICA' OR veredicto IS NOT NULL),
    CHECK (gateway_estado NOT IN ('EN_PROCESO', 'APLICADO', 'FALLIDO') OR (tomada_at IS NOT NULL AND tomada_por_credencial IS NOT NULL)),
    CHECK (gateway_estado NOT IN ('APLICADO', 'FALLIDO') OR (aplicada_at IS NOT NULL AND gateway_codigo IS NOT NULL)),
    CHECK (incidente_id IS NULL OR veredicto = 'BLOQUEAR'),
    CHECK (incidente_motivo IS NULL OR incidente_motivo ~ '^[A-Z0-9_]{1,60}$'),
    CHECK (decidida_at IS NULL OR decidida_at >= creada_at)
);
CREATE INDEX ix_evaluaciones_correo_trabajo ON evaluaciones_correo (proximo_intento_at) WHERE estado IN ('PENDIENTE', 'EN_PROCESO');
CREATE INDEX ix_evaluaciones_correo_gateway ON evaluaciones_correo (organizacion_id, fuente_id, gateway_estado, decidida_at)
    WHERE gateway_estado IN ('PENDIENTE', 'EN_PROCESO');
CREATE INDEX ix_evaluaciones_correo_senal ON evaluaciones_correo (organizacion_id, senal_id) WHERE senal_id IS NOT NULL;
-- Historial: una evaluación cambia de estado pero nunca se borra.
CREATE TRIGGER trg_proteger_evaluaciones_correo BEFORE DELETE ON evaluaciones_correo
FOR EACH ROW EXECUTE FUNCTION fn_impedir_modificacion_historial();

-- Un veredicto ya decidido no se reescribe (evita convertir un BLOQUEAR en ENTREGAR por una actualización posterior).
CREATE FUNCTION fn_proteger_veredicto_correo() RETURNS trigger LANGUAGE plpgsql AS $f$
BEGIN
  IF OLD.veredicto IS NOT NULL AND (NEW.veredicto IS DISTINCT FROM OLD.veredicto OR NEW.categoria IS DISTINCT FROM OLD.categoria
      OR NEW.sha256 IS DISTINCT FROM OLD.sha256 OR NEW.smtp_queue_id IS DISTINCT FROM OLD.smtp_queue_id) THEN
    RAISE EXCEPTION 'evaluaciones_correo: el veredicto % ya decidido no se modifica', OLD.veredicto;
  END IF;
  IF NEW.sha256 IS DISTINCT FROM OLD.sha256 OR NEW.smtp_queue_id IS DISTINCT FROM OLD.smtp_queue_id OR NEW.fuente_id IS DISTINCT FROM OLD.fuente_id
      OR NEW.organizacion_id IS DISTINCT FROM OLD.organizacion_id THEN
    RAISE EXCEPTION 'evaluaciones_correo: la identidad del mensaje no se modifica';
  END IF;
  RETURN NEW;
END
$f$;
CREATE TRIGGER trg_proteger_veredicto_correo BEFORE UPDATE ON evaluaciones_correo
FOR EACH ROW EXECUTE FUNCTION fn_proteger_veredicto_correo();

DO $post$
DECLARE t int;
BEGIN
  SELECT count(*) INTO t FROM pg_class WHERE relnamespace = 'public'::regnamespace AND relkind IN ('r','p');
  IF t <> 49 THEN RAISE EXCEPTION 'V10: se esperaban 49 tablas al terminar y hay %', t; END IF;
  IF (SELECT count(*) FROM pg_trigger WHERE tgrelid = 'public.evaluaciones_correo'::regclass AND NOT tgisinternal) <> 2 THEN
    RAISE EXCEPTION 'V10: faltan los triggers de evaluaciones_correo';
  END IF;
  RAISE NOTICE 'V10 aplicada: evaluaciones_correo (49 tablas), 2 triggers, sin permisos nuevos.';
END
$post$;
COMMIT;
