-- PROPUESTA (NO APLICADA, NO esta en db/migration): registro de agentes Wazuh por organizacion y por fuente WAZUH.
-- Autorizado como diseno y codigo; su ejecucion sobre Incidesec_test/incidesec_dev requiere autorizacion expresa y respaldo verificable.
-- Probada solo en base temporal (AgentesWazuhMigracionIT). Orden versionado: V5 (tras V4__credenciales_fuente; no depende de ella).
-- Identidad CONFIABLE del agente = (fuente_id, wazuh_agent_id) con vinculacion APROBADA por un usuario de la organizacion.
-- Nombre, hostname, IP, dominio o grupo son informativos y nunca identifican ni atribuyen organizacion.
-- Esta tabla NO guarda claves de inscripcion, contrasenas ni tokens (ninguna columna lo admite).

CREATE TABLE agentes_wazuh (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    organizacion_id UUID NOT NULL REFERENCES organizaciones(id) ON DELETE RESTRICT,
    fuente_id UUID NOT NULL,
    activo_id UUID,
    wazuh_agent_id VARCHAR(100) CHECK (wazuh_agent_id IS NULL OR wazuh_agent_id ~ '^[A-Za-z0-9._-]{1,100}$'),  -- NULL hasta que el agente se inscribe
    nombre_equipo VARCHAR(200) NOT NULL CHECK (btrim(nombre_equipo) <> ''),                                      -- informativo
    estado_vinculacion VARCHAR(12) NOT NULL DEFAULT 'SOLICITADO'
        CHECK (estado_vinculacion IN ('SOLICITADO', 'APROBADO', 'RECHAZADO', 'REVOCADO')),                       -- decision administrativa de IncideSec
    estado_conexion VARCHAR(15) NOT NULL DEFAULT 'DESCONOCIDO'
        CHECK (estado_conexion IN ('DESCONOCIDO', 'NUNCA_CONECTADO', 'CONECTADO', 'DESCONECTADO')),              -- ultimo estado tecnico CONOCIDO (no implica aprobacion)
    solicitado_por UUID NOT NULL,
    solicitado_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    aprobado_por UUID,
    aprobado_at TIMESTAMPTZ,
    ultima_conexion_at TIMESTAMPTZ,
    revocado_por UUID,          -- tambien registra quien RECHAZO una solicitud
    revocado_at TIMESTAMPTZ,
    motivo_revocacion TEXT,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    version INTEGER NOT NULL DEFAULT 0 CHECK (version >= 0),
    CONSTRAINT uq_agentes_wazuh_tenant_id UNIQUE (organizacion_id, id),
    FOREIGN KEY (organizacion_id, fuente_id) REFERENCES fuentes_integracion(organizacion_id, id) ON DELETE RESTRICT,
    FOREIGN KEY (organizacion_id, activo_id) REFERENCES activos(organizacion_id, id) ON DELETE RESTRICT,
    FOREIGN KEY (organizacion_id, solicitado_por) REFERENCES usuarios(organizacion_id, id) ON DELETE RESTRICT,
    FOREIGN KEY (organizacion_id, aprobado_por) REFERENCES usuarios(organizacion_id, id) ON DELETE RESTRICT,
    FOREIGN KEY (organizacion_id, revocado_por) REFERENCES usuarios(organizacion_id, id) ON DELETE RESTRICT,
    -- coherencia del ciclo de vida
    CHECK (estado_vinculacion <> 'SOLICITADO' OR (aprobado_por IS NULL AND aprobado_at IS NULL AND revocado_por IS NULL AND revocado_at IS NULL)),
    CHECK (estado_vinculacion <> 'APROBADO' OR (wazuh_agent_id IS NOT NULL AND aprobado_por IS NOT NULL AND aprobado_at IS NOT NULL
                                               AND revocado_por IS NULL AND revocado_at IS NULL)),
    CHECK (estado_vinculacion <> 'RECHAZADO' OR (aprobado_por IS NULL AND aprobado_at IS NULL AND revocado_por IS NOT NULL
                                                AND revocado_at IS NOT NULL AND btrim(coalesce(motivo_revocacion, '')) <> '')),
    CHECK (estado_vinculacion <> 'REVOCADO' OR (aprobado_por IS NOT NULL AND aprobado_at IS NOT NULL AND revocado_por IS NOT NULL
                                               AND revocado_at IS NOT NULL AND btrim(coalesce(motivo_revocacion, '')) <> '')),
    CHECK (revocado_at IS NULL OR revocado_at >= solicitado_at),
    CHECK (aprobado_at IS NULL OR aprobado_at >= solicitado_at),
    -- una conexion "conocida" exige su fecha; nunca se inventa
    CHECK (estado_conexion NOT IN ('CONECTADO', 'DESCONECTADO') OR ultima_conexion_at IS NOT NULL)
);

-- Un agente vigente (pendiente o aprobado) solo puede estar registrado una vez por fuente.
CREATE UNIQUE INDEX ux_agentes_wazuh_vigente ON agentes_wazuh (fuente_id, wazuh_agent_id)
    WHERE wazuh_agent_id IS NOT NULL AND estado_vinculacion IN ('SOLICITADO', 'APROBADO');
CREATE INDEX ix_agentes_wazuh_estado ON agentes_wazuh (organizacion_id, estado_vinculacion, created_at DESC);
CREATE INDEX ix_agentes_wazuh_fuente ON agentes_wazuh (organizacion_id, fuente_id);
CREATE INDEX ix_agentes_wazuh_activo ON agentes_wazuh (organizacion_id, activo_id) WHERE activo_id IS NOT NULL;

CREATE TRIGGER trg_agentes_wazuh_updated BEFORE UPDATE ON agentes_wazuh
FOR EACH ROW EXECUTE FUNCTION fn_actualizar_updated_at();

-- La fuente asociada debe ser de tipo WAZUH (la FK compuesta ya garantiza la misma organizacion).
CREATE OR REPLACE FUNCTION fn_validar_agente_wazuh()
RETURNS trigger LANGUAGE plpgsql AS $fn$
DECLARE
    v_tipo VARCHAR(15);
BEGIN
    SELECT tipo INTO v_tipo FROM fuentes_integracion WHERE organizacion_id = NEW.organizacion_id AND id = NEW.fuente_id;
    IF v_tipo IS DISTINCT FROM 'WAZUH' THEN
        RAISE EXCEPTION 'Un agente Wazuh requiere una fuente de tipo WAZUH (fuente % es %)', NEW.fuente_id, v_tipo;
    END IF;
    RETURN NEW;
END;
$fn$;
CREATE TRIGGER trg_validar_agente_wazuh BEFORE INSERT OR UPDATE OF organizacion_id, fuente_id ON agentes_wazuh
FOR EACH ROW EXECUTE FUNCTION fn_validar_agente_wazuh();

-- Historial y estados terminales: no se borra, RECHAZADO/REVOCADO no se reactivan y la identidad aprobada no cambia.
CREATE OR REPLACE FUNCTION fn_proteger_agente_wazuh()
RETURNS trigger LANGUAGE plpgsql AS $fn$
BEGIN
    IF TG_OP = 'DELETE' THEN
        RAISE EXCEPTION 'agentes_wazuh conserva el historial: no se permite DELETE';
    END IF;
    IF OLD.estado_vinculacion IN ('RECHAZADO', 'REVOCADO')
       AND (NEW.estado_vinculacion IS DISTINCT FROM OLD.estado_vinculacion OR NEW.wazuh_agent_id IS DISTINCT FROM OLD.wazuh_agent_id
            OR NEW.fuente_id IS DISTINCT FROM OLD.fuente_id OR NEW.organizacion_id IS DISTINCT FROM OLD.organizacion_id) THEN
        RAISE EXCEPTION 'Un agente % no puede modificarse: cree una nueva solicitud', OLD.estado_vinculacion;
    END IF;
    -- transiciones validas: SOLICITADO -> APROBADO | RECHAZADO; APROBADO -> REVOCADO; ninguna otra (no hay vuelta atras ni revocar lo no aprobado)
    IF NEW.estado_vinculacion IS DISTINCT FROM OLD.estado_vinculacion
       AND NOT ((OLD.estado_vinculacion = 'SOLICITADO' AND NEW.estado_vinculacion IN ('APROBADO', 'RECHAZADO'))
             OR (OLD.estado_vinculacion = 'APROBADO' AND NEW.estado_vinculacion = 'REVOCADO')) THEN
        RAISE EXCEPTION 'Transicion no permitida: % -> %', OLD.estado_vinculacion, NEW.estado_vinculacion;
    END IF;
    -- quien aprobo y cuando no se reescribe nunca
    IF OLD.aprobado_por IS NOT NULL AND (NEW.aprobado_por IS DISTINCT FROM OLD.aprobado_por OR NEW.aprobado_at IS DISTINCT FROM OLD.aprobado_at) THEN
        RAISE EXCEPTION 'La aprobacion registrada no puede modificarse';
    END IF;
    IF OLD.estado_vinculacion = 'APROBADO'
       AND (NEW.wazuh_agent_id IS DISTINCT FROM OLD.wazuh_agent_id OR NEW.fuente_id IS DISTINCT FROM OLD.fuente_id
            OR NEW.organizacion_id IS DISTINCT FROM OLD.organizacion_id) THEN
        RAISE EXCEPTION 'La identidad de un agente aprobado no puede cambiar: revoque y solicite de nuevo';
    END IF;
    RETURN NEW;
END;
$fn$;
CREATE TRIGGER trg_proteger_agente_wazuh BEFORE UPDATE OR DELETE ON agentes_wazuh
FOR EACH ROW EXECUTE FUNCTION fn_proteger_agente_wazuh();
