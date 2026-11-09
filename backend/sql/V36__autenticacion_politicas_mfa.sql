-- INCIDESEC | MIGRACION V36: POLITICAS DE AUTENTICACION, HISTORIAL DE CONTRASENAS, FACTORES MFA, DESAFIOS Y CODIGOS DE RECUPERACION
-- Origen: INCIDESEC_SEGURIDAD_MIGRACION_Y_DICCIONARIO/PROPUESTA_SEGURIDAD_AUTENTICACION_LAB_SOLO_REVISAR.sql, reconciliada con el esquema fisico
-- real de Incidesec_test (34 tablas / 394 columnas / 80 FK / 108 indices / 19 triggers, sin flyway_schema_history: el repositorio NO usa Flyway;
-- las migraciones son scripts controlados en backend/sql que la aplicacion nunca ejecuta, ver backend/sql/README.md).
-- SUSTITUYE a V35__desafios_verificacion.sql (nunca aplicada): desafios_verificacion se crea aqui con la forma definitiva (factor, finalidad,
-- reenvios maximos). Si V35 se hubiera aplicado, esta migracion se DETIENE (preflight) para reconciliar a mano.
-- Solo AGREGA: 2 columnas en usuarios y 5 tablas. No modifica ni elimina datos. No concede permisos ni activa MFA/rotacion en ninguna organizacion.
-- Sin guarda de nombre de base: la seleccion y verificacion de la base viven en el procedimiento de aplicacion (scripts/aplicar-sql.ps1).
-- Ejecutar con: psql -v ON_ERROR_STOP=1 -f V36__autenticacion_politicas_mfa.sql (el archivo ya incluye BEGIN/COMMIT).
-- ESTADO: APLICADA en Incidesec_test el 2026-11-09 (34/394/80/108 -> 39/453/92/118). No aplicada en incidesec_dev.
BEGIN;
SET LOCAL lock_timeout = '5s';
SET LOCAL statement_timeout = '45s';

DO $preflight$
BEGIN
  IF to_regclass('public.usuarios') IS NULL OR to_regclass('public.organizaciones') IS NULL OR to_regclass('public.sesiones') IS NULL THEN
    RAISE EXCEPTION 'BLOQUEADO: falta alguna tabla base (usuarios, organizaciones, sesiones)';
  END IF;
  IF NOT EXISTS (SELECT 1 FROM pg_constraint WHERE conrelid = 'public.usuarios'::regclass AND contype = 'u'
                  AND pg_get_constraintdef(oid) = 'UNIQUE (organizacion_id, id)') THEN
    RAISE EXCEPTION 'BLOQUEADO: usuarios no tiene UNIQUE (organizacion_id, id) (necesario para las FK compuestas)';
  END IF;
  IF to_regprocedure('public.fn_actualizar_updated_at()') IS NULL OR to_regprocedure('public.fn_impedir_modificacion_historial()') IS NULL THEN
    RAISE EXCEPTION 'BLOQUEADO: faltan las funciones de trigger fn_actualizar_updated_at / fn_impedir_modificacion_historial';
  END IF;
  IF EXISTS (SELECT 1 FROM information_schema.columns WHERE table_schema = 'public' AND table_name = 'usuarios'
              AND column_name IN ('password_cambiada_at', 'cambio_password_obligatorio')) THEN
    RAISE EXCEPTION 'BLOQUEADO: usuarios ya tiene columnas de credenciales; reconciliar el esquema';
  END IF;
  IF to_regclass('public.politicas_autenticacion') IS NOT NULL OR to_regclass('public.historial_contrasenas') IS NOT NULL
     OR to_regclass('public.factores_mfa') IS NOT NULL OR to_regclass('public.desafios_verificacion') IS NOT NULL
     OR to_regclass('public.codigos_recuperacion_mfa') IS NOT NULL THEN
    RAISE EXCEPTION 'BLOQUEADO: alguna tabla nueva ya existe (¿V35 aplicada?); reconciliar con el esquema real';
  END IF;
END;
$preflight$;

-- A. Extensiones no destructivas de usuarios. NULL en password_cambiada_at = cuenta migrada SIN fecha conocida del ultimo cambio
--    (no se inventa una fecha historica: la rotacion parte de politicas_autenticacion.rotacion_activada_at).
ALTER TABLE public.usuarios
  ADD COLUMN password_cambiada_at TIMESTAMPTZ,
  ADD COLUMN cambio_password_obligatorio BOOLEAN NOT NULL DEFAULT FALSE;

-- B. Politica de autenticacion por organizacion (separada de la marca visual: configuracion_organizacion).
--    Sin fila = valores por defecto del backend, equivalentes al comportamiento previo (longitud 12, sin rotacion, sin MFA).
CREATE TABLE public.politicas_autenticacion (
  organizacion_id UUID PRIMARY KEY,
  rotacion_habilitada BOOLEAN NOT NULL DEFAULT FALSE,
  rotacion_intervalo_valor SMALLINT NOT NULL DEFAULT 90
    CHECK (rotacion_intervalo_valor BETWEEN 1 AND 3650),
  rotacion_intervalo_unidad VARCHAR(6) NOT NULL DEFAULT 'DIAS'
    CHECK (rotacion_intervalo_unidad IN ('DIAS','MESES','ANIOS')),
  rotacion_activada_at TIMESTAMPTZ,
  -- Suelo de 12 = minimo vigente de la aplicacion (PoliticaPassword); NIST SP 800-63B-4 recomienda >= 15 si la contrasena es el unico factor.
  longitud_minima SMALLINT NOT NULL DEFAULT 12
    CHECK (longitud_minima BETWEEN 12 AND 128),
  exigir_mayusculas BOOLEAN NOT NULL DEFAULT FALSE,
  exigir_minusculas BOOLEAN NOT NULL DEFAULT FALSE,
  exigir_numeros BOOLEAN NOT NULL DEFAULT FALSE,
  exigir_simbolos BOOLEAN NOT NULL DEFAULT FALSE,
  bloquear_reutilizacion BOOLEAN NOT NULL DEFAULT FALSE,
  historial_cantidad SMALLINT NOT NULL DEFAULT 3
    CHECK (historial_cantidad BETWEEN 1 AND 10),
  mfa_obligatorio BOOLEAN NOT NULL DEFAULT FALSE,
  totp_permitido BOOLEAN NOT NULL DEFAULT FALSE,
  correo_otp_permitido BOOLEAN NOT NULL DEFAULT FALSE,
  created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
  updated_at TIMESTAMPTZ NOT NULL DEFAULT now(),
  actualizada_por UUID,
  CONSTRAINT fk_politicas_auth_organizacion FOREIGN KEY (organizacion_id)
    REFERENCES public.organizaciones(id) ON DELETE RESTRICT,
  CONSTRAINT fk_politicas_auth_editor FOREIGN KEY (organizacion_id, actualizada_por)
    REFERENCES public.usuarios(organizacion_id, id) ON DELETE RESTRICT,
  CONSTRAINT ck_politicas_auth_mfa_posible CHECK (NOT mfa_obligatorio OR totp_permitido OR correo_otp_permitido),
  CONSTRAINT ck_politicas_auth_rotacion_activada CHECK (NOT rotacion_habilitada OR rotacion_activada_at IS NOT NULL)
);
CREATE TRIGGER trg_politicas_autenticacion_updated BEFORE UPDATE ON public.politicas_autenticacion
  FOR EACH ROW EXECUTE FUNCTION public.fn_actualizar_updated_at();

-- C. Hashes reemplazados (nunca contrasenas en claro). Append-only: el trigger impide UPDATE/DELETE.
CREATE TABLE public.historial_contrasenas (
  id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
  organizacion_id UUID NOT NULL,
  usuario_id UUID NOT NULL,
  password_hash VARCHAR(255) NOT NULL CHECK (btrim(password_hash) <> ''),
  reemplazada_at TIMESTAMPTZ NOT NULL DEFAULT now(),
  CONSTRAINT fk_historial_password_org FOREIGN KEY (organizacion_id)
    REFERENCES public.organizaciones(id) ON DELETE RESTRICT,
  CONSTRAINT fk_historial_password_usuario FOREIGN KEY (organizacion_id, usuario_id)
    REFERENCES public.usuarios(organizacion_id, id) ON DELETE RESTRICT
);
CREATE INDEX ix_historial_password_usuario_fecha
  ON public.historial_contrasenas (organizacion_id, usuario_id, reemplazada_at DESC);
CREATE TRIGGER trg_proteger_historial_contrasenas BEFORE UPDATE OR DELETE ON public.historial_contrasenas
  FOR EACH ROW EXECUTE FUNCTION public.fn_impedir_modificacion_historial();

-- D. Factores inscritos. Solo TOTP guarda secreto CIFRADO (cifrado autenticado en la aplicacion; la clave nunca esta en la BD).
CREATE TABLE public.factores_mfa (
  id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
  organizacion_id UUID NOT NULL,
  usuario_id UUID NOT NULL,
  tipo VARCHAR(12) NOT NULL CHECK (tipo IN ('TOTP','CORREO')),
  secreto_cifrado BYTEA,
  clave_cifrado_version VARCHAR(80),
  estado VARCHAR(12) NOT NULL DEFAULT 'PENDIENTE' CHECK (estado IN ('PENDIENTE','ACTIVO','REVOCADO')),
  creado_at TIMESTAMPTZ NOT NULL DEFAULT now(),
  confirmado_at TIMESTAMPTZ,
  revocado_at TIMESTAMPTZ,
  ultimo_uso_at TIMESTAMPTZ,
  version INTEGER NOT NULL DEFAULT 0 CHECK (version >= 0),
  CONSTRAINT uq_factores_mfa_tenant_user_id UNIQUE (organizacion_id, usuario_id, id),
  CONSTRAINT fk_factores_mfa_org FOREIGN KEY (organizacion_id)
    REFERENCES public.organizaciones(id) ON DELETE RESTRICT,
  CONSTRAINT fk_factores_mfa_usuario FOREIGN KEY (organizacion_id, usuario_id)
    REFERENCES public.usuarios(organizacion_id, id) ON DELETE RESTRICT,
  CONSTRAINT ck_factores_mfa_secreto CHECK (
    (tipo = 'TOTP' AND secreto_cifrado IS NOT NULL AND clave_cifrado_version IS NOT NULL)
    OR (tipo = 'CORREO' AND secreto_cifrado IS NULL AND clave_cifrado_version IS NULL)),
  CONSTRAINT ck_factores_mfa_activo_confirmado CHECK (estado <> 'ACTIVO' OR confirmado_at IS NOT NULL)
);
CREATE UNIQUE INDEX ux_factores_mfa_usuario_tipo_vigente
  ON public.factores_mfa (organizacion_id, usuario_id, tipo) WHERE estado IN ('PENDIENTE','ACTIVO');

-- E. Desafios de verificacion con caducidad, intentos y reenvios acotados (sustituye a V35).
CREATE TABLE public.desafios_verificacion (
  id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
  organizacion_id UUID NOT NULL,
  usuario_id UUID NOT NULL,
  factor_id UUID,
  finalidad VARCHAR(24) NOT NULL CHECK (finalidad IN ('MFA_LOGIN','MFA_ALTA','CAMBIO_PASSWORD','RECUPERACION','VERIFICAR_CORREO')),
  codigo_hash VARCHAR(255) NOT NULL CHECK (btrim(codigo_hash) <> ''),
  expira_at TIMESTAMPTZ NOT NULL,
  intentos SMALLINT NOT NULL DEFAULT 0 CHECK (intentos >= 0),
  max_intentos SMALLINT NOT NULL DEFAULT 5 CHECK (max_intentos BETWEEN 1 AND 20),
  reenvios SMALLINT NOT NULL DEFAULT 0 CHECK (reenvios >= 0),
  max_reenvios SMALLINT NOT NULL DEFAULT 3 CHECK (max_reenvios BETWEEN 0 AND 10),
  consumido_at TIMESTAMPTZ,
  invalidado_at TIMESTAMPTZ,
  creado_at TIMESTAMPTZ NOT NULL DEFAULT now(),
  CONSTRAINT fk_desafios_org FOREIGN KEY (organizacion_id)
    REFERENCES public.organizaciones(id) ON DELETE RESTRICT,
  CONSTRAINT fk_desafios_usuario FOREIGN KEY (organizacion_id, usuario_id)
    REFERENCES public.usuarios(organizacion_id, id) ON DELETE RESTRICT,
  CONSTRAINT fk_desafios_factor FOREIGN KEY (organizacion_id, usuario_id, factor_id)
    REFERENCES public.factores_mfa(organizacion_id, usuario_id, id) ON DELETE RESTRICT,
  CONSTRAINT ck_desafios_fechas CHECK (expira_at > creado_at),
  CONSTRAINT ck_desafios_intentos CHECK (intentos <= max_intentos),
  CONSTRAINT ck_desafios_reenvios CHECK (reenvios <= max_reenvios),
  CONSTRAINT ck_desafios_consumido CHECK (consumido_at IS NULL OR consumido_at >= creado_at),
  CONSTRAINT ck_desafios_invalidado CHECK (invalidado_at IS NULL OR invalidado_at >= creado_at)
);
CREATE INDEX ix_desafios_usuario_pendientes
  ON public.desafios_verificacion (organizacion_id, usuario_id, expira_at DESC)
  WHERE consumido_at IS NULL AND invalidado_at IS NULL;

-- F. Codigos de recuperacion de MFA: aleatorios, un hash por codigo, de un solo uso.
CREATE TABLE public.codigos_recuperacion_mfa (
  id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
  organizacion_id UUID NOT NULL,
  usuario_id UUID NOT NULL,
  factor_id UUID NOT NULL,
  codigo_hash VARCHAR(255) NOT NULL CHECK (btrim(codigo_hash) <> ''),
  creado_at TIMESTAMPTZ NOT NULL DEFAULT now(),
  usado_at TIMESTAMPTZ,
  revocado_at TIMESTAMPTZ,
  CONSTRAINT fk_recuperacion_mfa_org FOREIGN KEY (organizacion_id)
    REFERENCES public.organizaciones(id) ON DELETE RESTRICT,
  CONSTRAINT fk_recuperacion_mfa_usuario FOREIGN KEY (organizacion_id, usuario_id)
    REFERENCES public.usuarios(organizacion_id, id) ON DELETE RESTRICT,
  CONSTRAINT fk_recuperacion_mfa_factor FOREIGN KEY (organizacion_id, usuario_id, factor_id)
    REFERENCES public.factores_mfa(organizacion_id, usuario_id, id) ON DELETE RESTRICT,
  CONSTRAINT ck_recuperacion_mfa_usado CHECK (usado_at IS NULL OR usado_at >= creado_at),
  CONSTRAINT ck_recuperacion_mfa_revocado CHECK (revocado_at IS NULL OR revocado_at >= creado_at)
);
CREATE INDEX ix_recuperacion_mfa_usuario ON public.codigos_recuperacion_mfa (organizacion_id, usuario_id, usado_at);

-- G. Privilegios del rol de aplicacion (solo si existe; ver privilegios_minimos_aplicacion.sql): sin DELETE ni TRUNCATE.
DO $privilegios$
BEGIN
  IF EXISTS (SELECT 1 FROM pg_roles WHERE rolname = 'incidesec_app') THEN
    GRANT SELECT, INSERT, UPDATE ON public.politicas_autenticacion, public.factores_mfa, public.desafios_verificacion,
      public.codigos_recuperacion_mfa TO incidesec_app;
    GRANT SELECT, INSERT ON public.historial_contrasenas TO incidesec_app;
  END IF;
END;
$privilegios$;

-- H. Verificacion estructural ANTES de confirmar: si algo no quedo como se espera, todo se revierte.
DO $verificacion$
DECLARE n_fk integer;
BEGIN
  IF (SELECT count(*) FROM information_schema.columns WHERE table_schema = 'public' AND table_name = 'usuarios'
        AND column_name IN ('password_cambiada_at', 'cambio_password_obligatorio')) <> 2 THEN
    RAISE EXCEPTION 'VERIFICACION: faltan columnas nuevas en usuarios';
  END IF;
  SELECT count(*) INTO n_fk FROM pg_constraint WHERE contype = 'f' AND connamespace = 'public'::regnamespace
    AND conrelid IN ('public.politicas_autenticacion'::regclass, 'public.historial_contrasenas'::regclass, 'public.factores_mfa'::regclass,
                     'public.desafios_verificacion'::regclass, 'public.codigos_recuperacion_mfa'::regclass);
  IF n_fk <> 12 THEN RAISE EXCEPTION 'VERIFICACION: se esperaban 12 FK en las tablas nuevas y hay %', n_fk; END IF;
  IF (SELECT count(*) FROM information_schema.tables WHERE table_schema = 'public' AND table_name IN
        ('politicas_autenticacion','historial_contrasenas','factores_mfa','desafios_verificacion','codigos_recuperacion_mfa')) <> 5 THEN
    RAISE EXCEPTION 'VERIFICACION: faltan tablas nuevas';
  END IF;
END;
$verificacion$;

COMMIT;
