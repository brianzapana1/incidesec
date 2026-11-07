-- INCIDESEC | MIGRACION ADITIVA V35: DESAFIOS DE VERIFICACION (segundo factor por correo)
-- ESTADO: PREPARADA, NO EJECUTADA. Requiere aprobacion explicita y respaldo verificable (ver README.md).
-- Solo AGREGA una tabla y un indice. No modifica ni elimina ninguna de las 34 tablas existentes.
-- Despues de aplicarla el esquema pasa de 34 a 35 tablas (y de 394 a 406 columnas).
-- Ejecutar conectado a la base de pruebas Incidesec_test; en incidesec_dev solo con aprobacion independiente.
-- Comprobacion previa obligatoria:  SELECT current_database();
BEGIN;

CREATE TABLE desafios_verificacion (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    organizacion_id UUID NOT NULL REFERENCES organizaciones(id) ON DELETE RESTRICT,
    usuario_id UUID NOT NULL,
    -- HMAC-SHA256 en hex del codigo (clave del servidor): nunca el codigo en claro.
    codigo_hash VARCHAR(128) NOT NULL CHECK (btrim(codigo_hash) <> ''),
    creado_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    enviado_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    expira_at TIMESTAMPTZ NOT NULL,
    intentos INTEGER NOT NULL DEFAULT 0 CHECK (intentos >= 0),
    max_intentos INTEGER NOT NULL DEFAULT 5 CHECK (max_intentos > 0),
    reenvios INTEGER NOT NULL DEFAULT 0 CHECK (reenvios >= 0),
    consumido_at TIMESTAMPTZ,
    invalidado_at TIMESTAMPTZ,
    FOREIGN KEY (organizacion_id, usuario_id)
        REFERENCES usuarios(organizacion_id, id) ON DELETE RESTRICT,
    CHECK (expira_at > creado_at),
    CHECK (NOT (consumido_at IS NOT NULL AND invalidado_at IS NOT NULL))
);

-- Busqueda de desafios vivos de un usuario (invalidacion de los anteriores).
CREATE INDEX ix_desafios_usuario_vivos
    ON desafios_verificacion (organizacion_id, usuario_id, creado_at DESC)
    WHERE consumido_at IS NULL AND invalidado_at IS NULL;

-- Privilegios para el rol de aplicacion (solo si existe; ver privilegios_minimos_aplicacion.sql): sin DELETE ni TRUNCATE.
DO $$
BEGIN
    IF EXISTS (SELECT 1 FROM pg_roles WHERE rolname = 'incidesec_app') THEN
        GRANT SELECT, INSERT, UPDATE ON desafios_verificacion TO incidesec_app;
    END IF;
END
$$;

COMMIT;
