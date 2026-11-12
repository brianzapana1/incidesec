-- ============================================================================
-- PROPUESTA V6 (NO APLICADA, NO esta en db/migration): plano de administracion de la PLATAFORMA (SUPERADMIN).
-- Diseno: docs/arquitectura/PROPUESTA_SUPERADMIN_PLATAFORMA.md. Requiere revision del estudiante, respaldo verificable y autorizacion
-- expresa antes de ejecutarse en cualquier base. Tras aplicarla el esquema pasaria de 41 a 45 tablas.
-- Identidad global SEPARADA de usuarios/roles por organizacion: no se agrega ningun rol global a rol_permisos (romperia su invariante
-- organizacion_id NOT NULL) y un administrador de plataforma NO tiene sesion organizacional: no puede leer incidentes, evidencias,
-- correos, senales ni conversaciones de IA de ninguna empresa.
-- Este archivo NO contiene cuentas, contrasenas ni secretos: el primer SUPERADMIN se crea con un bootstrap de un solo uso (ver diseno).
-- ============================================================================
BEGIN;

-- 42. Administradores de la plataforma (no pertenecen a ninguna organizacion)
CREATE TABLE administradores_plataforma (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    correo VARCHAR(320) NOT NULL CHECK (btrim(correo) <> ''),
    nombre VARCHAR(160) NOT NULL CHECK (btrim(nombre) <> ''),
    password_hash VARCHAR(255) NOT NULL CHECK (btrim(password_hash) <> ''),
    -- MFA obligatorio: secreto TOTP cifrado con la misma clave de cifrado MFA del servidor (nunca en claro); NULL solo antes de inscribirse
    totp_secreto_cifrado TEXT,
    totp_confirmado_at TIMESTAMPTZ,
    estado VARCHAR(12) NOT NULL DEFAULT 'PENDIENTE_MFA' CHECK (estado IN ('PENDIENTE_MFA', 'ACTIVO', 'SUSPENDIDO')),
    cambio_password_requerido BOOLEAN NOT NULL DEFAULT TRUE,
    creado_por UUID REFERENCES administradores_plataforma(id) ON DELETE RESTRICT,  -- NULL solo para el creado por bootstrap
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    version INTEGER NOT NULL DEFAULT 0 CHECK (version >= 0),
    CHECK (estado <> 'ACTIVO' OR (totp_secreto_cifrado IS NOT NULL AND totp_confirmado_at IS NOT NULL))
);
CREATE UNIQUE INDEX ux_administradores_plataforma_correo ON administradores_plataforma (lower(correo));

-- 43. Sesiones de plataforma (opacas, solo hash; separadas de sesiones organizacionales)
CREATE TABLE sesiones_plataforma (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    administrador_id UUID NOT NULL REFERENCES administradores_plataforma(id) ON DELETE RESTRICT,
    token_hash VARCHAR(128) NOT NULL UNIQUE,
    mfa_verificado_at TIMESTAMPTZ NOT NULL,          -- no existe sesion de plataforma sin segundo factor
    creada_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    ultimo_uso_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    expira_at TIMESTAMPTZ NOT NULL,
    revocada_at TIMESTAMPTZ,
    ip_origen INET,
    CHECK (expira_at > creada_at)
);
CREATE INDEX ix_sesiones_plataforma_admin ON sesiones_plataforma (administrador_id, expira_at DESC);

-- 44. Auditoria global de operaciones de plataforma (solo INSERT; sin contenido empresarial)
CREATE TABLE eventos_plataforma (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    administrador_id UUID REFERENCES administradores_plataforma(id) ON DELETE RESTRICT,  -- NULL: bootstrap o procedimiento de recuperacion
    accion VARCHAR(80) NOT NULL CHECK (btrim(accion) <> ''),
    organizacion_id UUID REFERENCES organizaciones(id) ON DELETE RESTRICT,
    detalle JSONB NOT NULL DEFAULT '{}'::jsonb CHECK (jsonb_typeof(detalle) = 'object'),
    creado_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    correlacion_id UUID
);
CREATE INDEX ix_eventos_plataforma_fecha ON eventos_plataforma (creado_at DESC);
CREATE INDEX ix_eventos_plataforma_org ON eventos_plataforma (organizacion_id, creado_at DESC) WHERE organizacion_id IS NOT NULL;
CREATE TRIGGER trg_proteger_eventos_plataforma BEFORE UPDATE OR DELETE ON eventos_plataforma
FOR EACH ROW EXECUTE FUNCTION fn_impedir_modificacion_historial();

-- 45. Verificacion de control del dominio de una organizacion (registro DNS TXT)
CREATE TABLE verificaciones_dominio (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    organizacion_id UUID NOT NULL REFERENCES organizaciones(id) ON DELETE RESTRICT,
    dominio VARCHAR(255) NOT NULL CHECK (dominio ~ '^[a-z0-9]([a-z0-9-]{0,61}[a-z0-9])?(\.[a-z0-9]([a-z0-9-]{0,61}[a-z0-9])?)+$'),
    token_hash CHAR(64) NOT NULL CHECK (token_hash ~ '^[0-9a-f]{64}$'),   -- huella del valor TXT esperado; el valor se muestra una vez
    estado VARCHAR(12) NOT NULL DEFAULT 'PENDIENTE' CHECK (estado IN ('PENDIENTE', 'VERIFICADO', 'VENCIDO', 'REVOCADO')),
    solicitado_por UUID REFERENCES administradores_plataforma(id) ON DELETE RESTRICT,
    creado_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    expira_at TIMESTAMPTZ NOT NULL,
    verificado_at TIMESTAMPTZ,
    ultima_comprobacion_at TIMESTAMPTZ,
    CHECK (estado <> 'VERIFICADO' OR verificado_at IS NOT NULL),
    CHECK (expira_at > creado_at)
);
CREATE UNIQUE INDEX ux_verificaciones_dominio_vigente ON verificaciones_dominio (lower(dominio)) WHERE estado = 'VERIFICADO';
CREATE INDEX ix_verificaciones_dominio_org ON verificaciones_dominio (organizacion_id, creado_at DESC);

-- Proteccion: siempre debe quedar al menos un administrador de plataforma ACTIVO (no se puede suspender al ultimo ni borrarlo)
CREATE OR REPLACE FUNCTION fn_proteger_ultimo_superadmin()
RETURNS trigger LANGUAGE plpgsql AS $fn$
BEGIN
    IF TG_OP = 'DELETE' THEN
        RAISE EXCEPTION 'administradores_plataforma no admite DELETE: suspenda la cuenta';
    END IF;
    IF OLD.estado = 'ACTIVO' AND NEW.estado <> 'ACTIVO'
       AND (SELECT count(*) FROM administradores_plataforma WHERE estado = 'ACTIVO' AND id <> OLD.id) = 0 THEN
        RAISE EXCEPTION 'No se puede suspender al ultimo administrador de plataforma activo';
    END IF;
    RETURN NEW;
END;
$fn$;
CREATE TRIGGER trg_proteger_ultimo_superadmin BEFORE UPDATE OR DELETE ON administradores_plataforma
FOR EACH ROW EXECUTE FUNCTION fn_proteger_ultimo_superadmin();
CREATE TRIGGER trg_administradores_plataforma_updated BEFORE UPDATE ON administradores_plataforma
FOR EACH ROW EXECUTE FUNCTION fn_actualizar_updated_at();

-- Comprobacion: 45 tablas en public
DO $v6$
DECLARE t int;
BEGIN
  SELECT count(*) INTO t FROM pg_class WHERE relnamespace = 'public'::regnamespace AND relkind IN ('r','p');
  IF t <> 45 THEN RAISE EXCEPTION 'V6: se esperaban 45 tablas y hay %', t; END IF;
END
$v6$;
COMMIT;
