-- ============================================================================
-- PROPUESTA V7 (NO APLICADA en ninguna base permanente, NO esta en db/migration): credenciales SALIENTES cifradas por fuente.
-- ENSAYADA el 2026-11-13 en una base temporal desechable (scripts/ensayo-v6-v7.ps1): 41 -> V6 46 -> V7 47 -> rollback 41 identico -> 47 identico;
-- PrecongelacionBdTemporalIT y PlataformaBdTemporalIT aprobadas en ambas aplicaciones. Evidencia: docs/pruebas/2026-11-13/ensayo-v6-v7/.
-- Diseno y justificacion: docs/arquitectura/CONSOLIDACION_FINAL_ARQUITECTURA_Y_ESQUEMA.md (seccion 8). Se aplica JUNTO con V6 en una sola
-- ventana de cambio (esquema final propuesto: 41 + 5 + 1 = 47 tablas). Requiere aprobacion expresa, respaldo verificable y ensayo en una
-- base temporal antes de tocar Incidesec_test.
--
-- Por que no alcanza el modelo actual:
--  - credenciales_fuente guarda solo la HUELLA SHA-256 de claves ENTRANTES (el colector se autentica ante IncideSec); no se puede
--    reconstruir el secreto, y las credenciales salientes (IncideSec ante Wazuh) necesitan el secreto para autenticarse.
--  - configuracion_no_secreta es, por contrato y por validacion, NO secreta.
--  - referencia_secreto es solo un identificador; hoy apunta a variables del OPERADOR (INCIDESEC_WAZUH_CRED_*), lo que obliga a editar la
--    configuracion del servidor por cada empresa nueva.
--
-- Cifrado (fuera del SQL): AES-256-GCM de la JCA (no criptografia propia); nonce aleatorio de 96 bits por cifrado; datos asociados =
-- organizacion_id|fuente_id|proposito|instancia de destino|clave_version: copiar el cifrado a otra empresa, fuente o proposito, o cambiar
-- el destino de la fuente, lo vuelve indescifrable. El usuario y la identidad de la fila los protege el trigger de inmutabilidad. La clave
-- maestra NO esta en la base: variable o archivo de secreto del servidor (Linux: systemd credentials o Docker secrets; laboratorio Windows:
-- DPAPI del lanzador). clave_version permite rotar la clave maestra re-cifrando por lotes.
-- Esta tabla no guarda claves de inscripcion de agentes ni secretos en claro (ninguna columna lo admite).
-- ============================================================================
BEGIN;

-- 47. Identidades de servicio con las que IncideSec CONSULTA un sistema externo (Wazuh Indexer o Manager API), por fuente.
CREATE TABLE credenciales_salientes_fuente (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    organizacion_id UUID NOT NULL REFERENCES organizaciones(id) ON DELETE RESTRICT,
    fuente_id UUID NOT NULL,
    proposito VARCHAR(10) NOT NULL CHECK (proposito IN ('INDEXER', 'MANAGER')),
    usuario VARCHAR(128) NOT NULL CHECK (usuario ~ '^[A-Za-z0-9._@-]{1,128}$'),       -- identificador de servicio (no secreto); sin ':' (Basic)
    secreto_cifrado BYTEA NOT NULL CHECK (octet_length(secreto_cifrado) BETWEEN 29 AND 2048),  -- nonce(12) || cifrado || etiqueta(16)
    clave_version VARCHAR(40) NOT NULL CHECK (clave_version ~ '^v[0-9]+:[0-9a-f]{12}$'), -- version + huella corta de la clave maestra
    estado VARCHAR(10) NOT NULL DEFAULT 'ACTIVA' CHECK (estado IN ('ACTIVA', 'REVOCADA')),
    creada_por UUID NOT NULL,
    creada_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    ultimo_uso_at TIMESTAMPTZ,
    revocada_por UUID,
    revocada_at TIMESTAMPTZ,
    FOREIGN KEY (organizacion_id, fuente_id) REFERENCES fuentes_integracion(organizacion_id, id) ON DELETE RESTRICT,
    FOREIGN KEY (organizacion_id, creada_por) REFERENCES usuarios(organizacion_id, id) ON DELETE RESTRICT,
    FOREIGN KEY (organizacion_id, revocada_por) REFERENCES usuarios(organizacion_id, id) ON DELETE RESTRICT,
    CHECK (estado <> 'REVOCADA' OR (revocada_at IS NOT NULL AND revocada_por IS NOT NULL)),
    CHECK (estado = 'REVOCADA' OR (revocada_at IS NULL AND revocada_por IS NULL))
);
-- Una sola credencial ACTIVA por fuente y proposito: rotar = revocar la anterior e insertar la nueva en la misma transaccion.
CREATE UNIQUE INDEX ux_credenciales_salientes_activa ON credenciales_salientes_fuente (fuente_id, proposito) WHERE estado = 'ACTIVA';
CREATE INDEX ix_credenciales_salientes_org ON credenciales_salientes_fuente (organizacion_id, fuente_id);

-- Historial: no se borra; una REVOCADA no se reactiva y el cifrado de una fila no se reescribe (solo la rotacion de clave maestra,
-- que cambia clave_version y secreto_cifrado a la vez, y solo en filas ACTIVAS).
CREATE OR REPLACE FUNCTION fn_proteger_credencial_saliente()
RETURNS trigger LANGUAGE plpgsql AS $fn$
BEGIN
    IF TG_OP = 'DELETE' THEN
        RAISE EXCEPTION 'credenciales_salientes_fuente conserva el historial: no se permite DELETE';
    END IF;
    IF OLD.estado = 'REVOCADA' THEN
        RAISE EXCEPTION 'Una credencial saliente revocada no se modifica';
    END IF;
    IF NEW.organizacion_id <> OLD.organizacion_id OR NEW.fuente_id <> OLD.fuente_id OR NEW.proposito <> OLD.proposito OR NEW.usuario <> OLD.usuario
       OR NEW.creada_por <> OLD.creada_por OR NEW.creada_at <> OLD.creada_at THEN
        RAISE EXCEPTION 'La identidad de una credencial saliente no cambia: revoque y cree otra';
    END IF;
    IF NEW.secreto_cifrado <> OLD.secreto_cifrado AND NEW.clave_version = OLD.clave_version THEN
        RAISE EXCEPTION 'El secreto solo se re-cifra al rotar la clave maestra (clave_version distinta)';
    END IF;
    RETURN NEW;
END;
$fn$;
CREATE TRIGGER trg_proteger_credencial_saliente BEFORE UPDATE OR DELETE ON credenciales_salientes_fuente
FOR EACH ROW EXECUTE FUNCTION fn_proteger_credencial_saliente();

-- La fuente debe ser de tipo WAZUH y vigente (unico consumidor saliente hoy; la FK compuesta ya garantiza la misma organizacion). Basta en
-- INSERT: fuente_id y organizacion_id son inmutables (fn_proteger_credencial_saliente) y fuentes_integracion.tipo no se edita por la API.
CREATE OR REPLACE FUNCTION fn_validar_credencial_saliente()
RETURNS trigger LANGUAGE plpgsql AS $fn$
DECLARE
    v_tipo VARCHAR(15);
BEGIN
    SELECT tipo INTO v_tipo FROM fuentes_integracion WHERE organizacion_id = NEW.organizacion_id AND id = NEW.fuente_id AND deleted_at IS NULL;
    IF v_tipo IS DISTINCT FROM 'WAZUH' THEN
        RAISE EXCEPTION 'Una credencial saliente requiere una fuente WAZUH (fuente % es %)', NEW.fuente_id, v_tipo;
    END IF;
    RETURN NEW;
END;
$fn$;
CREATE TRIGGER trg_validar_credencial_saliente BEFORE INSERT ON credenciales_salientes_fuente
FOR EACH ROW EXECUTE FUNCTION fn_validar_credencial_saliente();

-- Comprobacion: se aplica despues de V6 (46 tablas) y deja 47.
DO $v7$
DECLARE t int;
BEGIN
  SELECT count(*) INTO t FROM pg_class WHERE relnamespace = 'public'::regnamespace AND relkind IN ('r','p');
  IF t <> 47 THEN RAISE EXCEPTION 'V7: se esperaban 47 tablas (V6 aplicada antes) y hay %', t; END IF;
END
$v7$;
COMMIT;
