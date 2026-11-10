-- PROPUESTA (NO APLICADA, NO esta en db/migration): credenciales de maquina por fuente de integracion (D-C2-01).
-- Requiere aprobacion expresa y respaldo antes de aplicarse a Incidesec_test. Probada solo en base temporal (PropuestaCredencialesFuenteIT).
-- Solo guarda una huella SHA-256 del secreto (256 bits aleatorios): el secreto en claro se muestra una unica vez al crearlo.

CREATE TABLE credenciales_fuente (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    organizacion_id UUID NOT NULL REFERENCES organizaciones(id) ON DELETE RESTRICT,
    fuente_id UUID NOT NULL,
    identificador_publico VARCHAR(32) NOT NULL CHECK (identificador_publico ~ '^[A-Za-z0-9]{16,32}$'),
    secreto_hash CHAR(64) NOT NULL CHECK (secreto_hash ~ '^[0-9a-f]{64}$'),
    estado VARCHAR(10) NOT NULL DEFAULT 'ACTIVA' CHECK (estado IN ('ACTIVA', 'REVOCADA')),
    creada_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    creada_por UUID NOT NULL,
    expira_at TIMESTAMPTZ,
    revocada_at TIMESTAMPTZ,
    revocada_por UUID,
    ultimo_uso_at TIMESTAMPTZ,
    CONSTRAINT uq_credenciales_fuente_publico UNIQUE (identificador_publico),
    FOREIGN KEY (organizacion_id, fuente_id) REFERENCES fuentes_integracion(organizacion_id, id) ON DELETE RESTRICT,
    FOREIGN KEY (organizacion_id, creada_por) REFERENCES usuarios(organizacion_id, id) ON DELETE RESTRICT,
    FOREIGN KEY (organizacion_id, revocada_por) REFERENCES usuarios(organizacion_id, id) ON DELETE RESTRICT,
    CHECK (estado <> 'REVOCADA' OR (revocada_at IS NOT NULL AND revocada_por IS NOT NULL)),
    CHECK (estado = 'REVOCADA' OR (revocada_at IS NULL AND revocada_por IS NULL)),
    CHECK (expira_at IS NULL OR expira_at > creada_at)
);
CREATE INDEX ix_credenciales_fuente_activas ON credenciales_fuente (organizacion_id, fuente_id) WHERE estado = 'ACTIVA';
