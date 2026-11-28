-- ============================================================================
-- INCIDESEC | ESQUEMA INTEGRADO DE 41 TABLAS | INSTALACION NUEVA (DESDE CERO)
-- Generado el 2026-11-10 a partir de las definiciones del repositorio, sin inventar atributos:
--   V1 (39 tablas, forma final de V36)  backend/src/main/resources/db/migration/V1__esquema_integrado_39_tablas.sql  SHA-256 a3413c086fca90c4a1461f33f7257d958f88fb1226eb46dba5c0671418da162a
--   V2 (2 triggers de la BD real)       backend/src/main/resources/db/migration/V2__triggers_historial_y_politicas.sql  SHA-256 2bff131f2ef39476129cb4e3171ee9d24bce8b65a1d7f7c622092995dbb08be3
--   V4 credenciales_fuente              backend/sql/propuestas/V4__credenciales_fuente.sql                              SHA-256 acfd496826239f93520140e70c2b68606ba4e435104b48e3564660919a47dca2
--   V5 agentes_wazuh                    backend/sql/propuestas/V5__agentes_wazuh.sql                                    SHA-256 16f7b177b0fceffba99af1fa8b1b86fd560d75c04d9e82da4dd64a2f5561a79f
-- V3 no se incluye porque V1 ya trae su forma final (longitud minima 15, rotacion 30 dias). Incidesec_test NO tiene V3 aplicada (CHECK 12..128, rotacion 90): esa es
-- la unica diferencia de catalogo (3 columnas/restricciones) frente a esa base; ademas las 2 columnas de V36 quedan antes en usuarios (orden fisico).
--
-- ESTO NO ES UNA MIGRACION. Solo para una base NUEVA y VACIA. No ejecutar en Incidesec_test, incidesec_dev ni en ninguna base con datos.
-- Se aborta (y se revierte todo) si: la base se llama Incidesec_test o incidesec_dev, public ya contiene tablas, o el catalogo final no es
-- 41 tablas / 484 columnas / 102 FK / 127 indices / 24 triggers.
-- Sobre "public": se retiraron los calificadores explicitos "public." del DDL, pero las tablas SIGUEN en el esquema public
-- (SET LOCAL search_path TO public). Quitar el prefijo NO cambia de esquema. Un esquema privado "incidesec" es una propuesta
-- separada (docs/arquitectura/PROPUESTA_ESQUEMA_PRIVADO_INCIDESEC.md) y no esta aplicada.
-- Estado: DE REFERENCIA hasta pasar la comparacion de catalogo (docs/pruebas/2026-11-10/INFORME_SQL_INTEGRADO_41_TABLAS.md).
-- Uso: psql -X -v ON_ERROR_STOP=1 -d <base_nueva_vacia> -f IncideSec_Esquema_Integrado_41_Tablas_DESDE_CERO.sql
-- ============================================================================
BEGIN;
DO $guardia_base$
BEGIN
  IF current_database() IN ('Incidesec_test', 'incidesec_dev') THEN
    RAISE EXCEPTION 'INCIDESEC: instalacion bloqueada. % es una base existente; este script es solo para una base NUEVA y VACIA.', current_database();
  END IF;
END
$guardia_base$;

-- ============================== PARTE 1: V1 (39 tablas) ==============================
-- ============================================================================
-- Derivado de 'DB definitivo.sql' (SHA-256 35c9512108d3ad9786995e1a3a9363f025ef59f9a92e224745611b9569efc14b).
-- Cambios respecto del consolidado (solo adaptacion a Flyway; el DDL no se altera): sin BEGIN/COMMIT propios
-- (Flyway abre la transaccion) y guardas que ignoran la tabla flyway_schema_history.
-- Instalaciones NUEVAS y vacias: Flyway lo ejecuta. Instalaciones EXISTENTES (Incidesec_test): baseline en la version 1,
-- nunca se ejecuta. Incluye la forma final de V36 (backend/sql); V35 es obsoleta y no esta incluida. Ambos scripts se conservan como historial.
-- NO editar tras su adopcion: cualquier cambio va en una migracion nueva.
-- ============================================================================
SET LOCAL search_path TO public;
SET LOCAL lock_timeout = '10s';
SET LOCAL statement_timeout = '120s';

-- Salvaguarda: abortar ANTES de crear objetos si public ya contiene tablas.
-- Si una BD tiene tablas en otro esquema, tambien debe inspeccionarse antes
-- de elegirla como destino: este archivo no realiza una auditoria de esquemas.
DO $incidesec_guard$
DECLARE v_existentes integer;
BEGIN
  SELECT count(*) INTO v_existentes
  FROM pg_catalog.pg_class c
  JOIN pg_catalog.pg_namespace n ON n.oid = c.relnamespace
  WHERE n.nspname = 'public' AND c.relkind IN ('r','p') AND c.relname <> 'flyway_schema_history';
  IF v_existentes <> 0 THEN
    RAISE EXCEPTION 'INCIDESEC: instalacion bloqueada. public ya contiene % tabla(s). Use solo una BD NUEVA y VACIA.', v_existentes;
  END IF;
END;
$incidesec_guard$;

-- ============================================================================
-- ENTIDADES 01-18: NUCLEO DEL MODELO INTEGRADO
-- ============================================================================

-- 1. ORGANIZACIONES
CREATE TABLE organizaciones (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    nombre VARCHAR(160) NOT NULL CHECK (btrim(nombre) <> ''),
    dominio VARCHAR(255),
    activa BOOLEAN NOT NULL DEFAULT TRUE,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    deleted_at TIMESTAMPTZ
);
CREATE UNIQUE INDEX ux_organizaciones_dominio_vigente
    ON organizaciones (lower(dominio))
    WHERE dominio IS NOT NULL AND deleted_at IS NULL;

-- 2. USUARIOS
CREATE TABLE usuarios (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    organizacion_id UUID NOT NULL REFERENCES organizaciones(id) ON DELETE RESTRICT,
    correo VARCHAR(320) NOT NULL CHECK (btrim(correo) <> ''),
    nombre VARCHAR(160) NOT NULL CHECK (btrim(nombre) <> ''),
    password_hash VARCHAR(255) NOT NULL CHECK (btrim(password_hash) <> ''),
    password_cambiada_at TIMESTAMPTZ,
    cambio_password_obligatorio BOOLEAN NOT NULL DEFAULT FALSE,
    activo BOOLEAN NOT NULL DEFAULT TRUE,
    version INTEGER NOT NULL DEFAULT 0 CHECK (version >= 0),
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    deleted_at TIMESTAMPTZ,
    deleted_by UUID,
    CONSTRAINT uq_usuarios_organizacion_id UNIQUE (organizacion_id, id),
    CONSTRAINT fk_usuarios_deleted_by FOREIGN KEY (organizacion_id, deleted_by)
        REFERENCES usuarios(organizacion_id, id) ON DELETE RESTRICT
);
CREATE UNIQUE INDEX ux_usuarios_correo_vigente
    ON usuarios (organizacion_id, lower(correo)) WHERE deleted_at IS NULL;

-- 3. ROLES
CREATE TABLE roles (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    organizacion_id UUID NOT NULL REFERENCES organizaciones(id) ON DELETE RESTRICT,
    codigo VARCHAR(60) NOT NULL CHECK (btrim(codigo) <> ''),
    nombre VARCHAR(100) NOT NULL CHECK (btrim(nombre) <> ''),
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    deleted_at TIMESTAMPTZ,
    CONSTRAINT uq_roles_organizacion_id UNIQUE (organizacion_id, id)
);
CREATE UNIQUE INDEX ux_roles_codigo_vigente
    ON roles (organizacion_id, lower(codigo)) WHERE deleted_at IS NULL;

-- 4. PERMISOS (catalogo global)
CREATE TABLE permisos (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    codigo VARCHAR(100) NOT NULL UNIQUE CHECK (btrim(codigo) <> ''),
    descripcion VARCHAR(300)
);

-- 5. USUARIO_ROLES
CREATE TABLE usuario_roles (
    organizacion_id UUID NOT NULL REFERENCES organizaciones(id) ON DELETE RESTRICT,
    usuario_id UUID NOT NULL,
    rol_id UUID NOT NULL,
    asignado_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    PRIMARY KEY (organizacion_id, usuario_id, rol_id),
    FOREIGN KEY (organizacion_id, usuario_id)
        REFERENCES usuarios(organizacion_id, id) ON DELETE RESTRICT,
    FOREIGN KEY (organizacion_id, rol_id)
        REFERENCES roles(organizacion_id, id) ON DELETE RESTRICT
);
CREATE INDEX ix_usuario_roles_rol ON usuario_roles (organizacion_id, rol_id);

-- 6. ROL_PERMISOS
CREATE TABLE rol_permisos (
    organizacion_id UUID NOT NULL REFERENCES organizaciones(id) ON DELETE RESTRICT,
    rol_id UUID NOT NULL,
    permiso_id UUID NOT NULL REFERENCES permisos(id) ON DELETE RESTRICT,
    PRIMARY KEY (organizacion_id, rol_id, permiso_id),
    FOREIGN KEY (organizacion_id, rol_id)
        REFERENCES roles(organizacion_id, id) ON DELETE RESTRICT
);

-- 7. SESIONES (guardar SOLO un hash del token)
CREATE TABLE sesiones (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    organizacion_id UUID NOT NULL REFERENCES organizaciones(id) ON DELETE RESTRICT,
    usuario_id UUID NOT NULL,
    token_hash VARCHAR(128) NOT NULL UNIQUE,
    creada_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    expira_at TIMESTAMPTZ NOT NULL,
    revocada_at TIMESTAMPTZ,
    FOREIGN KEY (organizacion_id, usuario_id)
        REFERENCES usuarios(organizacion_id, id) ON DELETE RESTRICT,
    CHECK (expira_at > creada_at),
    CHECK (revocada_at IS NULL OR revocada_at >= creada_at)
);
CREATE INDEX ix_sesiones_usuario ON sesiones (organizacion_id, usuario_id, expira_at DESC);

-- 8. ACTIVOS
CREATE TABLE activos (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    organizacion_id UUID NOT NULL REFERENCES organizaciones(id) ON DELETE RESTRICT,
    nombre VARCHAR(160) NOT NULL CHECK (btrim(nombre) <> ''),
    tipo VARCHAR(60) NOT NULL,
    ip INET,
    wazuh_agent_id VARCHAR(100),
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    deleted_at TIMESTAMPTZ,
    CONSTRAINT uq_activos_organizacion_id UNIQUE (organizacion_id, id)
);
CREATE INDEX ix_activos_wazuh_agent ON activos (organizacion_id, wazuh_agent_id)
    WHERE wazuh_agent_id IS NOT NULL AND deleted_at IS NULL;

-- 9. CATEGORIAS_INCIDENTE
CREATE TABLE categorias_incidente (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    organizacion_id UUID NOT NULL REFERENCES organizaciones(id) ON DELETE RESTRICT,
    codigo VARCHAR(60) NOT NULL CHECK (btrim(codigo) <> ''),
    nombre VARCHAR(120) NOT NULL CHECK (btrim(nombre) <> ''),
    deleted_at TIMESTAMPTZ,
    CONSTRAINT uq_categorias_organizacion_id UNIQUE (organizacion_id, id)
);
CREATE UNIQUE INDEX ux_categoria_codigo_vigente
    ON categorias_incidente (organizacion_id, lower(codigo)) WHERE deleted_at IS NULL;

-- 10. INCIDENTES
CREATE TABLE incidentes (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    organizacion_id UUID NOT NULL REFERENCES organizaciones(id) ON DELETE RESTRICT,
    codigo VARCHAR(45) NOT NULL CHECK (btrim(codigo) <> ''),
    titulo VARCHAR(250) NOT NULL CHECK (btrim(titulo) <> ''),
    descripcion TEXT NOT NULL CHECK (btrim(descripcion) <> ''),
    categoria_id UUID,
    activo_principal_id UUID,
    responsable_id UUID,
    creado_por UUID NOT NULL,
    estado VARCHAR(30) NOT NULL DEFAULT 'NUEVO',
    abierto_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    cerrado_at TIMESTAMPTZ,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    version INTEGER NOT NULL DEFAULT 0 CHECK (version >= 0),
    deleted_at TIMESTAMPTZ,
    deleted_by UUID,
    motivo_eliminacion TEXT,
    CONSTRAINT uq_incidentes_organizacion_id UNIQUE (organizacion_id, id),
    CONSTRAINT uq_incidentes_codigo UNIQUE (organizacion_id, codigo),
    FOREIGN KEY (organizacion_id, categoria_id)
        REFERENCES categorias_incidente(organizacion_id, id) ON DELETE RESTRICT,
    FOREIGN KEY (organizacion_id, activo_principal_id)
        REFERENCES activos(organizacion_id, id) ON DELETE RESTRICT,
    FOREIGN KEY (organizacion_id, responsable_id)
        REFERENCES usuarios(organizacion_id, id) ON DELETE RESTRICT,
    FOREIGN KEY (organizacion_id, creado_por)
        REFERENCES usuarios(organizacion_id, id) ON DELETE RESTRICT,
    FOREIGN KEY (organizacion_id, deleted_by)
        REFERENCES usuarios(organizacion_id, id) ON DELETE RESTRICT,
    CHECK (estado IN ('NUEVO', 'EN_REVISION', 'EN_TRATAMIENTO', 'CERRADO', 'FALSO_POSITIVO')),
    CHECK (cerrado_at IS NULL OR cerrado_at >= abierto_at),
    CHECK (deleted_at IS NULL OR btrim(coalesce(motivo_eliminacion, '')) <> '')
);
CREATE INDEX ix_incidentes_estado_fecha
    ON incidentes (organizacion_id, estado, abierto_at DESC)
    WHERE deleted_at IS NULL;
CREATE INDEX ix_incidentes_responsable
    ON incidentes (organizacion_id, responsable_id) WHERE deleted_at IS NULL;

-- 11. SENALES NORMALIZADAS (correo, Wazuh, API o reporte manual)
CREATE TABLE senales (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    organizacion_id UUID NOT NULL REFERENCES organizaciones(id) ON DELETE RESTRICT,
    fuente_tipo VARCHAR(20) NOT NULL,
    fuente_clave VARCHAR(100) NOT NULL DEFAULT 'PRINCIPAL',
    identificador_externo VARCHAR(255),
    titulo VARCHAR(250) NOT NULL CHECK (btrim(titulo) <> ''),
    descripcion TEXT,
    fecha_evento TIMESTAMPTZ NOT NULL,
    recibida_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    severidad_tecnica SMALLINT,
    estado VARCHAR(30) NOT NULL DEFAULT 'PENDIENTE',
    hash_origen CHAR(64),
    payload_original JSONB,
    deleted_at TIMESTAMPTZ,
    CONSTRAINT uq_senales_organizacion_id UNIQUE (organizacion_id, id),
    CHECK (fuente_tipo IN ('CORREO', 'WAZUH', 'MANUAL', 'API')),
    CHECK (estado IN ('PENDIENTE', 'REVISADA', 'DESCARTADA', 'FALSO_POSITIVO', 'ASOCIADA')),
    CHECK (severidad_tecnica IS NULL OR severidad_tecnica BETWEEN 0 AND 100),
    CHECK (hash_origen IS NULL OR hash_origen ~ '^[0-9a-fA-F]{64}$'),
    CHECK (payload_original IS NULL OR jsonb_typeof(payload_original) = 'object')
);
CREATE UNIQUE INDEX ux_senales_externas
    ON senales (organizacion_id, fuente_tipo, fuente_clave, identificador_externo)
    WHERE identificador_externo IS NOT NULL;
CREATE INDEX ix_senales_pendientes
    ON senales (organizacion_id, estado, fecha_evento DESC)
    WHERE deleted_at IS NULL;

-- 12. INCIDENTE_SENAL (N:M)
CREATE TABLE incidente_senal (
    organizacion_id UUID NOT NULL REFERENCES organizaciones(id) ON DELETE RESTRICT,
    incidente_id UUID NOT NULL,
    senal_id UUID NOT NULL,
    vinculada_por UUID NOT NULL,
    vinculada_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    motivo TEXT,
    PRIMARY KEY (organizacion_id, incidente_id, senal_id),
    FOREIGN KEY (organizacion_id, incidente_id)
        REFERENCES incidentes(organizacion_id, id) ON DELETE RESTRICT,
    FOREIGN KEY (organizacion_id, senal_id)
        REFERENCES senales(organizacion_id, id) ON DELETE RESTRICT,
    FOREIGN KEY (organizacion_id, vinculada_por)
        REFERENCES usuarios(organizacion_id, id) ON DELETE RESTRICT
);
CREATE INDEX ix_incidente_senal_senal ON incidente_senal (organizacion_id, senal_id);

-- 13. MODELOS_RIESGO (versionados, criterios configurables)
CREATE TABLE modelos_riesgo (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    organizacion_id UUID NOT NULL REFERENCES organizaciones(id) ON DELETE RESTRICT,
    codigo VARCHAR(60) NOT NULL,
    version_modelo INTEGER NOT NULL CHECK (version_modelo > 0),
    descripcion TEXT,
    criterios_probabilidad JSONB NOT NULL DEFAULT '{}'::jsonb,
    criterios_impacto JSONB NOT NULL DEFAULT '{}'::jsonb,
    vigente BOOLEAN NOT NULL DEFAULT FALSE,
    vigente_desde TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT uq_modelos_riesgo_organizacion_id UNIQUE (organizacion_id, id),
    CONSTRAINT uq_modelos_riesgo_version UNIQUE (organizacion_id, codigo, version_modelo),
    CHECK (jsonb_typeof(criterios_probabilidad) = 'object'),
    CHECK (jsonb_typeof(criterios_impacto) = 'object')
);
CREATE UNIQUE INDEX ux_modelos_riesgo_vigente
    ON modelos_riesgo (organizacion_id, codigo) WHERE vigente;

-- 14. MATRIZ_RIESGO_CELDAS (la regla depende del modelo escogido)
CREATE TABLE matriz_riesgo_celdas (
    modelo_id UUID NOT NULL REFERENCES modelos_riesgo(id) ON DELETE RESTRICT,
    probabilidad SMALLINT NOT NULL CHECK (probabilidad BETWEEN 1 AND 5),
    impacto SMALLINT NOT NULL CHECK (impacto BETWEEN 1 AND 5),
    valor SMALLINT NOT NULL,
    nivel VARCHAR(12) NOT NULL,
    prioridad SMALLINT NOT NULL CHECK (prioridad BETWEEN 1 AND 4),
    PRIMARY KEY (modelo_id, probabilidad, impacto),
    CONSTRAINT uq_matriz_riesgo_resultado
        UNIQUE (modelo_id, probabilidad, impacto, valor, nivel),
    CHECK (valor = probabilidad * impacto),
    CHECK (nivel IN ('BAJO', 'MEDIO', 'ALTO', 'CRITICO'))
);

-- 15. EVALUACIONES_RIESGO (historial, no se sobrescriben valoraciones)
CREATE TABLE evaluaciones_riesgo (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    organizacion_id UUID NOT NULL REFERENCES organizaciones(id) ON DELETE RESTRICT,
    incidente_id UUID NOT NULL,
    modelo_id UUID NOT NULL,
    evaluador_id UUID NOT NULL,
    probabilidad SMALLINT NOT NULL,
    impacto SMALLINT NOT NULL,
    valor SMALLINT NOT NULL,
    nivel VARCHAR(12) NOT NULL,
    justificacion TEXT NOT NULL CHECK (btrim(justificacion) <> ''),
    evaluada_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    FOREIGN KEY (organizacion_id, incidente_id)
        REFERENCES incidentes(organizacion_id, id) ON DELETE RESTRICT,
    FOREIGN KEY (organizacion_id, modelo_id)
        REFERENCES modelos_riesgo(organizacion_id, id) ON DELETE RESTRICT,
    FOREIGN KEY (organizacion_id, evaluador_id)
        REFERENCES usuarios(organizacion_id, id) ON DELETE RESTRICT,
    FOREIGN KEY (modelo_id, probabilidad, impacto, valor, nivel)
        REFERENCES matriz_riesgo_celdas(modelo_id, probabilidad, impacto, valor, nivel)
        ON DELETE RESTRICT
);
CREATE INDEX ix_evaluaciones_incidente_fecha
    ON evaluaciones_riesgo (organizacion_id, incidente_id, evaluada_at DESC);

-- 16. ACCIONES_SEGUIMIENTO (historial de actividades)
CREATE TABLE acciones_seguimiento (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    organizacion_id UUID NOT NULL REFERENCES organizaciones(id) ON DELETE RESTRICT,
    incidente_id UUID NOT NULL,
    actor_id UUID NOT NULL,
    accion VARCHAR(80) NOT NULL CHECK (btrim(accion) <> ''),
    detalle TEXT,
    estado_anterior VARCHAR(30),
    estado_nuevo VARCHAR(30),
    creada_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    FOREIGN KEY (organizacion_id, incidente_id)
        REFERENCES incidentes(organizacion_id, id) ON DELETE RESTRICT,
    FOREIGN KEY (organizacion_id, actor_id)
        REFERENCES usuarios(organizacion_id, id) ON DELETE RESTRICT
);
CREATE INDEX ix_acciones_incidente_fecha
    ON acciones_seguimiento (organizacion_id, incidente_id, creada_at DESC);

-- 17. EVIDENCIAS (metadata; los archivos van a almacenamiento privado)
CREATE TABLE evidencias (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    organizacion_id UUID NOT NULL REFERENCES organizaciones(id) ON DELETE RESTRICT,
    incidente_id UUID NOT NULL,
    subida_por UUID NOT NULL,
    nombre_original VARCHAR(255) NOT NULL,
    ruta_privada TEXT NOT NULL CHECK (btrim(ruta_privada) <> ''),
    mime VARCHAR(120),
    tamano_bytes BIGINT NOT NULL CHECK (tamano_bytes >= 0),
    sha256 CHAR(64) NOT NULL CHECK (sha256 ~ '^[0-9a-fA-F]{64}$'),
    estado VARCHAR(30) NOT NULL DEFAULT 'VIGENTE',
    creada_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    retencion_hasta TIMESTAMPTZ,
    FOREIGN KEY (organizacion_id, incidente_id)
        REFERENCES incidentes(organizacion_id, id) ON DELETE RESTRICT,
    FOREIGN KEY (organizacion_id, subida_por)
        REFERENCES usuarios(organizacion_id, id) ON DELETE RESTRICT,
    CHECK (estado IN ('VIGENTE', 'RETENIDA', 'ARCHIVADA')),
    CHECK (retencion_hasta IS NULL OR retencion_hasta >= creada_at)
);
CREATE INDEX ix_evidencias_incidente ON evidencias (organizacion_id, incidente_id, creada_at DESC);

-- 18. EVENTOS_AUDITORIA (append-only para usuarios de aplicacion)
CREATE TABLE eventos_auditoria (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    organizacion_id UUID NOT NULL REFERENCES organizaciones(id) ON DELETE RESTRICT,
    actor_id UUID,
    accion VARCHAR(100) NOT NULL CHECK (btrim(accion) <> ''),
    entidad VARCHAR(80) NOT NULL CHECK (btrim(entidad) <> ''),
    entidad_id UUID,
    antes JSONB,
    despues JSONB,
    creado_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    correlacion_id UUID,
    FOREIGN KEY (organizacion_id, actor_id)
        REFERENCES usuarios(organizacion_id, id) ON DELETE RESTRICT
);
CREATE INDEX ix_auditoria_entidad
    ON eventos_auditoria (organizacion_id, entidad, entidad_id, creado_at DESC);
CREATE INDEX ix_auditoria_correlacion
    ON eventos_auditoria (correlacion_id) WHERE correlacion_id IS NOT NULL;

-- Proteccion defensiva de registros historicos: NO UPDATE/DELETE.
-- Complementar con permisos SQL y escritura atomica desde Spring Boot.
CREATE OR REPLACE FUNCTION fn_impedir_modificacion_historial()
RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    RAISE EXCEPTION 'La tabla % conserva registros historicos: no se permite %', TG_TABLE_NAME, TG_OP;
END;
$$;
CREATE TRIGGER trg_proteger_auditoria
BEFORE UPDATE OR DELETE ON eventos_auditoria
FOR EACH ROW EXECUTE FUNCTION fn_impedir_modificacion_historial();
CREATE TRIGGER trg_proteger_evaluaciones
BEFORE UPDATE OR DELETE ON evaluaciones_riesgo
FOR EACH ROW EXECUTE FUNCTION fn_impedir_modificacion_historial();
CREATE TRIGGER trg_proteger_acciones
BEFORE UPDATE OR DELETE ON acciones_seguimiento
FOR EACH ROW EXECUTE FUNCTION fn_impedir_modificacion_historial();

-- Mantener updated_at de las entidades editables desde el servidor.
CREATE OR REPLACE FUNCTION fn_actualizar_updated_at()
RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    NEW.updated_at := now();
    RETURN NEW;
END;
$$;
CREATE TRIGGER trg_org_updated BEFORE UPDATE ON organizaciones
FOR EACH ROW EXECUTE FUNCTION fn_actualizar_updated_at();
CREATE TRIGGER trg_usuarios_updated BEFORE UPDATE ON usuarios
FOR EACH ROW EXECUTE FUNCTION fn_actualizar_updated_at();
CREATE TRIGGER trg_roles_updated BEFORE UPDATE ON roles
FOR EACH ROW EXECUTE FUNCTION fn_actualizar_updated_at();
CREATE TRIGGER trg_activos_updated BEFORE UPDATE ON activos
FOR EACH ROW EXECUTE FUNCTION fn_actualizar_updated_at();
CREATE TRIGGER trg_incidentes_updated BEFORE UPDATE ON incidentes
FOR EACH ROW EXECUTE FUNCTION fn_actualizar_updated_at();

-- ============================================================================
-- ENTIDADES 19-34: FUENTES, CORREO, WAZUH, IA Y CONFIGURACION
-- ============================================================================

-- 19. Fuentes técnicas autorizadas por organización.
CREATE TABLE fuentes_integracion (
  id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
  organizacion_id UUID NOT NULL REFERENCES organizaciones(id) ON DELETE RESTRICT,
  tipo VARCHAR(15) NOT NULL CHECK (tipo IN ('CORREO','WAZUH','API')),
  clave VARCHAR(100) NOT NULL CHECK (btrim(clave) <> ''),
  nombre VARCHAR(160) NOT NULL CHECK (btrim(nombre) <> ''),
  modo VARCHAR(10) NOT NULL CHECK (modo IN ('PUSH','PULL')),
  endpoint_publico TEXT,                    -- sin contraseñas/tokens ni URL con secretos
  configuracion_no_secreta JSONB NOT NULL DEFAULT '{}'::jsonb,
  referencia_secreto VARCHAR(250),          -- identificador en secret manager
  activa BOOLEAN NOT NULL DEFAULT FALSE,
  intervalo_segundos INTEGER CHECK (intervalo_segundos IS NULL OR intervalo_segundos >= 30),
  creada_at TIMESTAMPTZ NOT NULL DEFAULT now(),
  updated_at TIMESTAMPTZ NOT NULL DEFAULT now(),
  deleted_at TIMESTAMPTZ,
  CONSTRAINT uq_fuentes_integracion_tenant_id UNIQUE (organizacion_id, id),
  CHECK (jsonb_typeof(configuracion_no_secreta) = 'object'),
  CHECK (endpoint_publico IS NULL OR btrim(endpoint_publico) <> '')
);
CREATE UNIQUE INDEX ux_fuentes_clave_vigente
  ON fuentes_integracion (organizacion_id, tipo, lower(clave)) WHERE deleted_at IS NULL;
CREATE INDEX ix_fuentes_activas ON fuentes_integracion (organizacion_id, tipo)
  WHERE activa AND deleted_at IS NULL;

-- 20. Registro de ingestas, cursors, reintentos y fallos.
CREATE TABLE ejecuciones_ingesta (
  id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
  organizacion_id UUID NOT NULL REFERENCES organizaciones(id) ON DELETE RESTRICT,
  fuente_id UUID NOT NULL,
  estado VARCHAR(15) NOT NULL DEFAULT 'INICIADA'
    CHECK (estado IN ('INICIADA','COMPLETADA','PARCIAL','FALLIDA')),
  cursor_inicio VARCHAR(512),
  cursor_final VARCHAR(512),
  idempotencia_clave VARCHAR(180),
  correlacion_id UUID NOT NULL DEFAULT gen_random_uuid(),
  intento SMALLINT NOT NULL DEFAULT 1 CHECK (intento BETWEEN 1 AND 100),
  recibidos INTEGER NOT NULL DEFAULT 0 CHECK (recibidos >= 0),
  registrados INTEGER NOT NULL DEFAULT 0 CHECK (registrados >= 0),
  duplicados INTEGER NOT NULL DEFAULT 0 CHECK (duplicados >= 0),
  fallidos INTEGER NOT NULL DEFAULT 0 CHECK (fallidos >= 0),
  error_resumido TEXT,                      -- sin payload sensible ni secretos
  iniciada_at TIMESTAMPTZ NOT NULL DEFAULT now(),
  finalizada_at TIMESTAMPTZ,
  proximo_reintento_at TIMESTAMPTZ,
  CONSTRAINT uq_ejecuciones_ingesta_tenant_id UNIQUE (organizacion_id, id),
  FOREIGN KEY (organizacion_id, fuente_id)
    REFERENCES fuentes_integracion(organizacion_id, id) ON DELETE RESTRICT,
  CHECK (finalizada_at IS NULL OR finalizada_at >= iniciada_at)
);
CREATE INDEX ix_ingestas_fuente_fecha
  ON ejecuciones_ingesta (organizacion_id, fuente_id, iniciada_at DESC);
CREATE INDEX ix_ingestas_fallidas
  ON ejecuciones_ingesta (estado, proximo_reintento_at)
  WHERE estado IN ('FALLIDA','PARCIAL');
CREATE UNIQUE INDEX ux_ingestas_idempotencia
  ON ejecuciones_ingesta (organizacion_id, fuente_id, idempotencia_clave)
  WHERE idempotencia_clave IS NOT NULL;

-- 21. Extensión 1:1 de senales cuando su origen es correo.
CREATE TABLE senales_correo (
  organizacion_id UUID NOT NULL,
  senal_id UUID NOT NULL,
  fuente_id UUID,
  smtp_queue_id VARCHAR(160),
  smtp_sesion_id VARCHAR(160),
  message_id VARCHAR(998),
  remitente VARCHAR(320),
  destinatario VARCHAR(320),
  asunto VARCHAR(998),                      -- puede no estar disponible
  resultado_spf VARCHAR(12),
  resultado_dkim VARCHAR(12),
  resultado_dmarc VARCHAR(12),
  puntuacion_rspamd NUMERIC(9,3),
  simbolos_rspamd JSONB NOT NULL DEFAULT '[]'::jsonb,
  accion_rspamd VARCHAR(80),
  accion_smtp VARCHAR(15) NOT NULL DEFAULT 'DESCONOCIDA'
    CHECK (accion_smtp IN ('ENTREGAR','ADVERTIR','RETENER','RECHAZAR',
                          'DIFERIR','DESCARTAR','DESCONOCIDA')),
  codigo_respuesta_smtp SMALLINT CHECK
    (codigo_respuesta_smtp IS NULL OR codigo_respuesta_smtp BETWEEN 200 AND 599),
  estado_relay VARCHAR(15) NOT NULL DEFAULT 'NO_APLICA'
    CHECK (estado_relay IN ('NO_APLICA','PENDIENTE','ENTREGADO','FALLIDO')),
  motivo_tecnico TEXT,
  referencia_log VARCHAR(500),
  procesada_at TIMESTAMPTZ,
  registrada_at TIMESTAMPTZ NOT NULL DEFAULT now(),
  PRIMARY KEY (organizacion_id, senal_id),
  FOREIGN KEY (organizacion_id, senal_id)
    REFERENCES senales(organizacion_id, id) ON DELETE RESTRICT,
  FOREIGN KEY (organizacion_id, fuente_id)
    REFERENCES fuentes_integracion(organizacion_id, id) ON DELETE RESTRICT,
  CHECK (jsonb_typeof(simbolos_rspamd) = 'array'),
  CHECK (resultado_spf IS NULL OR resultado_spf IN
    ('PASS','FAIL','SOFTFAIL','NEUTRAL','NONE','TEMPERROR','PERMERROR')),
  CHECK (resultado_dkim IS NULL OR resultado_dkim IN
    ('PASS','FAIL','SOFTFAIL','NEUTRAL','NONE','TEMPERROR','PERMERROR')),
  CHECK (resultado_dmarc IS NULL OR resultado_dmarc IN
    ('PASS','FAIL','SOFTFAIL','NEUTRAL','NONE','TEMPERROR','PERMERROR')),
  CHECK (accion_smtp <> 'RECHAZAR' OR codigo_respuesta_smtp IS NULL
    OR codigo_respuesta_smtp BETWEEN 500 AND 599),
  CHECK (accion_smtp <> 'DIFERIR' OR codigo_respuesta_smtp IS NULL
    OR codigo_respuesta_smtp BETWEEN 400 AND 499)
);
CREATE INDEX ix_correo_messageid ON senales_correo (organizacion_id, message_id)
  WHERE message_id IS NOT NULL;
CREATE INDEX ix_correo_queue ON senales_correo (organizacion_id, smtp_queue_id)
  WHERE smtp_queue_id IS NOT NULL;
CREATE INDEX ix_correo_accion_fecha ON senales_correo (organizacion_id, accion_smtp, registrada_at DESC);

-- 22. Adjuntos: metadatos únicamente, sin presuponer contenido completo.
CREATE TABLE adjuntos_correo (
  id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
  organizacion_id UUID NOT NULL,
  senal_id UUID NOT NULL,
  nombre_original VARCHAR(255),
  mime VARCHAR(120),
  tamano_bytes BIGINT CHECK (tamano_bytes IS NULL OR tamano_bytes >= 0),
  sha256 CHAR(64),
  nombre_normalizado VARCHAR(255),
  ruta_privada TEXT,                         -- opcional, solo si fue preservado
  analisis JSONB NOT NULL DEFAULT '{}'::jsonb,
  detectado_at TIMESTAMPTZ NOT NULL DEFAULT now(),
  CONSTRAINT uq_adjuntos_correo_tenant_id UNIQUE (organizacion_id, id),
  FOREIGN KEY (organizacion_id, senal_id)
    REFERENCES senales_correo(organizacion_id, senal_id) ON DELETE RESTRICT,
  CHECK (sha256 IS NULL OR sha256 ~ '^[0-9a-fA-F]{64}$'),
  CHECK (jsonb_typeof(analisis) = 'object'),
  CHECK (ruta_privada IS NULL OR btrim(ruta_privada) <> '')
);
CREATE INDEX ix_adjuntos_correo_senal ON adjuntos_correo (organizacion_id, senal_id);
CREATE INDEX ix_adjuntos_correo_hash ON adjuntos_correo (organizacion_id, sha256)
  WHERE sha256 IS NOT NULL;

-- 23. Extensión 1:1 de senales cuando su origen es Wazuh.
CREATE TABLE senales_wazuh (
  organizacion_id UUID NOT NULL,
  senal_id UUID NOT NULL,
  fuente_id UUID,
  wazuh_alert_id VARCHAR(255),
  wazuh_rule_id VARCHAR(80),
  wazuh_rule_level SMALLINT CHECK (wazuh_rule_level IS NULL OR wazuh_rule_level BETWEEN 0 AND 15),
  wazuh_agent_id VARCHAR(100),
  wazuh_agent_name VARCHAR(200),
  windows_event_id VARCHAR(80),
  windows_channel VARCHAR(250),
  defender_amenaza VARCHAR(255),
  ip_origen INET,
  indexer_documento_id VARCHAR(512),
  indexada_at TIMESTAMPTZ,
  detalle_tecnico JSONB NOT NULL DEFAULT '{}'::jsonb,
  registrada_at TIMESTAMPTZ NOT NULL DEFAULT now(),
  PRIMARY KEY (organizacion_id, senal_id),
  FOREIGN KEY (organizacion_id, senal_id)
    REFERENCES senales(organizacion_id, id) ON DELETE RESTRICT,
  FOREIGN KEY (organizacion_id, fuente_id)
    REFERENCES fuentes_integracion(organizacion_id, id) ON DELETE RESTRICT,
  CHECK (jsonb_typeof(detalle_tecnico) = 'object')
);
CREATE INDEX ix_wazuh_alerta ON senales_wazuh (organizacion_id, wazuh_alert_id)
  WHERE wazuh_alert_id IS NOT NULL;
CREATE INDEX ix_wazuh_agente_fecha ON senales_wazuh (organizacion_id, wazuh_agent_id, registrada_at DESC);
CREATE INDEX ix_wazuh_regla ON senales_wazuh (organizacion_id, wazuh_rule_id);

-- 24. Políticas propuestas/gestionadas: almacenar NO equivale a aplicar en SMTP.
CREATE TABLE politicas_correo (
  id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
  organizacion_id UUID NOT NULL REFERENCES organizaciones(id) ON DELETE RESTRICT,
  fuente_id UUID NOT NULL,
  codigo VARCHAR(80) NOT NULL CHECK (btrim(codigo) <> ''),
  nombre VARCHAR(160) NOT NULL CHECK (btrim(nombre) <> ''),
  descripcion TEXT,
  prioridad INTEGER NOT NULL CHECK (prioridad BETWEEN 1 AND 100000),
  condiciones JSONB NOT NULL DEFAULT '{}'::jsonb,
  accion_deseada VARCHAR(15) NOT NULL CHECK
    (accion_deseada IN ('ENTREGAR','ADVERTIR','RETENER','RECHAZAR','DIFERIR')),
  crear_alerta_interna BOOLEAN NOT NULL DEFAULT FALSE,  -- registro, no acción SMTP
  activa_deseada BOOLEAN NOT NULL DEFAULT FALSE,
  estado_aplicacion VARCHAR(16) NOT NULL DEFAULT 'BORRADOR' CHECK
    (estado_aplicacion IN ('BORRADOR','PENDIENTE','APLICADA','ERROR','INACTIVA')),
  version_politica INTEGER NOT NULL DEFAULT 1 CHECK (version_politica > 0),
  regla_externa_id VARCHAR(150),
  hash_configuracion CHAR(64),
  creada_por UUID NOT NULL,
  created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
  updated_at TIMESTAMPTZ NOT NULL DEFAULT now(),
  aplicada_confirmada_at TIMESTAMPTZ,
  deleted_at TIMESTAMPTZ,
  CONSTRAINT uq_politicas_correo_tenant_id UNIQUE (organizacion_id, id),
  FOREIGN KEY (organizacion_id, fuente_id)
    REFERENCES fuentes_integracion(organizacion_id, id) ON DELETE RESTRICT,
  FOREIGN KEY (organizacion_id, creada_por)
    REFERENCES usuarios(organizacion_id, id) ON DELETE RESTRICT,
  CHECK (jsonb_typeof(condiciones) = 'object'),
  CHECK (hash_configuracion IS NULL OR hash_configuracion ~ '^[0-9a-fA-F]{64}$'),
  CHECK (estado_aplicacion <> 'APLICADA' OR aplicada_confirmada_at IS NOT NULL)
);
CREATE UNIQUE INDEX ux_politicas_codigo_vigente
  ON politicas_correo (organizacion_id, fuente_id, lower(codigo)) WHERE deleted_at IS NULL;
CREATE INDEX ix_politicas_prioridad
  ON politicas_correo (organizacion_id, fuente_id, activa_deseada, prioridad)
  WHERE deleted_at IS NULL;

-- 25. Intentos de prueba/publicación/reversión con confirmación del gateway.
CREATE TABLE despliegues_politica_correo (
  id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
  organizacion_id UUID NOT NULL REFERENCES organizaciones(id) ON DELETE RESTRICT,
  politica_id UUID NOT NULL,
  solicitado_por UUID NOT NULL,
  tipo VARCHAR(12) NOT NULL CHECK (tipo IN ('PROBAR','PUBLICAR','DESACTIVAR','REVERTIR')),
  ambiente VARCHAR(12) NOT NULL DEFAULT 'LABORATORIO'
    CHECK (ambiente IN ('LABORATORIO','PRODUCCION')),
  estado VARCHAR(15) NOT NULL DEFAULT 'SOLICITADO'
    CHECK (estado IN ('SOLICITADO','EN_PROCESO','CONFIRMADO','FALLIDO','CANCELADO')),
  idempotencia_clave VARCHAR(180),
  config_solicitada JSONB NOT NULL DEFAULT '{}'::jsonb,
  respuesta_gateway JSONB NOT NULL DEFAULT '{}'::jsonb,
  hash_config_anterior CHAR(64),
  hash_config_nueva CHAR(64),
  referencia_gateway VARCHAR(255),
  reversa_de_id UUID,
  error_redactado TEXT,
  solicitada_at TIMESTAMPTZ NOT NULL DEFAULT now(),
  finalizada_at TIMESTAMPTZ,
  CONSTRAINT uq_despliegues_tenant_id UNIQUE (organizacion_id, id),
  FOREIGN KEY (organizacion_id, politica_id)
    REFERENCES politicas_correo(organizacion_id, id) ON DELETE RESTRICT,
  FOREIGN KEY (organizacion_id, solicitado_por)
    REFERENCES usuarios(organizacion_id, id) ON DELETE RESTRICT,
  FOREIGN KEY (organizacion_id, reversa_de_id)
    REFERENCES despliegues_politica_correo(organizacion_id, id) ON DELETE RESTRICT,
  CHECK (jsonb_typeof(config_solicitada) = 'object'),
  CHECK (jsonb_typeof(respuesta_gateway) = 'object'),
  CHECK (hash_config_anterior IS NULL OR hash_config_anterior ~ '^[0-9a-fA-F]{64}$'),
  CHECK (hash_config_nueva IS NULL OR hash_config_nueva ~ '^[0-9a-fA-F]{64}$'),
  CHECK (finalizada_at IS NULL OR finalizada_at >= solicitada_at)
);
CREATE UNIQUE INDEX ux_despliegues_idempotencia
  ON despliegues_politica_correo (organizacion_id, politica_id, idempotencia_clave)
  WHERE idempotencia_clave IS NOT NULL;
CREATE INDEX ix_despliegues_fecha
  ON despliegues_politica_correo (organizacion_id, politica_id, solicitada_at DESC);

-- 26. Datasets versionados para entrenamiento y evaluación reproducible.
CREATE TABLE conjuntos_datos_ia (
  id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
  organizacion_id UUID NOT NULL REFERENCES organizaciones(id) ON DELETE RESTRICT,
  codigo VARCHAR(90) NOT NULL CHECK (btrim(codigo) <> ''),
  version_dataset VARCHAR(50) NOT NULL,
  proposito VARCHAR(20) NOT NULL CHECK
    (proposito IN ('CLASIFICACION','RECUPERACION','RESUMEN','ASISTENTE')),
  descripcion TEXT,
  procedencia TEXT NOT NULL CHECK (btrim(procedencia) <> ''),
  licencia VARCHAR(200),
  metodo_etiquetado TEXT,
  etiquetas JSONB NOT NULL DEFAULT '[]'::jsonb,
  particiones JSONB NOT NULL DEFAULT '{}'::jsonb,
  total_registros INTEGER NOT NULL CHECK (total_registros >= 0),
  anonimizado BOOLEAN NOT NULL DEFAULT FALSE,
  ruta_artefacto_privada TEXT NOT NULL CHECK (btrim(ruta_artefacto_privada) <> ''),
  sha256 CHAR(64) NOT NULL CHECK (sha256 ~ '^[0-9a-fA-F]{64}$'),
  created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
  CONSTRAINT uq_datasets_ia_tenant_id UNIQUE (organizacion_id, id),
  CONSTRAINT uq_datasets_ia_version UNIQUE (organizacion_id, codigo, version_dataset),
  CHECK (jsonb_typeof(etiquetas) = 'array'),
  CHECK (jsonb_typeof(particiones) = 'object')
);
CREATE INDEX ix_datasets_proposito ON conjuntos_datos_ia (organizacion_id, proposito, created_at DESC);

-- 27. Inventario de modelos o mecanismos de asistencia realmente versionados.
CREATE TABLE modelos_ia (
  id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
  organizacion_id UUID NOT NULL REFERENCES organizaciones(id) ON DELETE RESTRICT,
  dataset_id UUID,
  codigo VARCHAR(90) NOT NULL CHECK (btrim(codigo) <> ''),
  version_modelo VARCHAR(50) NOT NULL,
  tipo VARCHAR(17) NOT NULL CHECK
    (tipo IN ('CLASIFICACION','RECUPERACION','RESUMEN','ASISTENTE')),
  algoritmo VARCHAR(90) NOT NULL CHECK (btrim(algoritmo) <> ''),
  parametros JSONB NOT NULL DEFAULT '{}'::jsonb,
  ruta_artefacto_privada TEXT,             -- no aplica a modelos remotos sin artefacto local
  sha256 CHAR(64),
  proveedor_referencia VARCHAR(160),
  estado VARCHAR(12) NOT NULL DEFAULT 'BORRADOR'
    CHECK (estado IN ('BORRADOR','VALIDADO','RETIRADO')),
  activo BOOLEAN NOT NULL DEFAULT FALSE,
  created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
  validado_at TIMESTAMPTZ,
  CONSTRAINT uq_modelos_ia_tenant_id UNIQUE (organizacion_id, id),
  CONSTRAINT uq_modelos_ia_version UNIQUE (organizacion_id, codigo, version_modelo),
  FOREIGN KEY (organizacion_id, dataset_id)
    REFERENCES conjuntos_datos_ia(organizacion_id, id) ON DELETE RESTRICT,
  CHECK (jsonb_typeof(parametros) = 'object'),
  CHECK (sha256 IS NULL OR sha256 ~ '^[0-9a-fA-F]{64}$'),
  CHECK (NOT activo OR estado = 'VALIDADO')
);
CREATE UNIQUE INDEX ux_modelos_ia_activo_tipo
  ON modelos_ia (organizacion_id, tipo) WHERE activo;

-- 28. Evaluaciones experimentales reproducibles, anexos y métricas.
CREATE TABLE evaluaciones_ia (
  id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
  organizacion_id UUID NOT NULL REFERENCES organizaciones(id) ON DELETE RESTRICT,
  modelo_id UUID NOT NULL,
  dataset_id UUID NOT NULL,
  evaluador_id UUID,
  tipo VARCHAR(17) NOT NULL CHECK
    (tipo IN ('CLASIFICACION','RECUPERACION','RESUMEN','ASISTENTE')),
  particion_evaluada VARCHAR(30) NOT NULL CHECK (btrim(particion_evaluada) <> ''),
  semilla INTEGER,
  baseline VARCHAR(160),
  metricas JSONB NOT NULL DEFAULT '{}'::jsonb,
  matriz_confusion JSONB,
  parametros_prueba JSONB NOT NULL DEFAULT '{}'::jsonb,
  commit_codigo VARCHAR(80),
  evidencia_ruta_privada TEXT,
  evaluada_at TIMESTAMPTZ NOT NULL DEFAULT now(),
  CONSTRAINT uq_evaluaciones_ia_tenant_id UNIQUE (organizacion_id, id),
  FOREIGN KEY (organizacion_id, modelo_id)
    REFERENCES modelos_ia(organizacion_id, id) ON DELETE RESTRICT,
  FOREIGN KEY (organizacion_id, dataset_id)
    REFERENCES conjuntos_datos_ia(organizacion_id, id) ON DELETE RESTRICT,
  FOREIGN KEY (organizacion_id, evaluador_id)
    REFERENCES usuarios(organizacion_id, id) ON DELETE RESTRICT,
  CHECK (jsonb_typeof(metricas) = 'object'),
  CHECK (matriz_confusion IS NULL OR jsonb_typeof(matriz_confusion) = 'array'),
  CHECK (jsonb_typeof(parametros_prueba) = 'object')
);
CREATE INDEX ix_evaluaciones_ia_modelo
  ON evaluaciones_ia (organizacion_id, modelo_id, evaluada_at DESC);

-- 29. Resultados inferenciales y UNICA decisión humana documentada.
-- No hay tabla decisiones_ia adicional: cada resolucion se audita en eventos_auditoria.
CREATE TABLE resultados_ia (
  id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
  organizacion_id UUID NOT NULL REFERENCES organizaciones(id) ON DELETE RESTRICT,
  modelo_id UUID NOT NULL,
  incidente_id UUID,
  senal_id UUID,
  solicitado_por UUID,
  tipo VARCHAR(18) NOT NULL CHECK
    (tipo IN ('CLASIFICACION','RECUPERACION','RESUMEN','RECOMENDACION','RESPUESTA_CHAT')),
  salida JSONB NOT NULL DEFAULT '{}'::jsonb,
  referencias JSONB NOT NULL DEFAULT '[]'::jsonb,
  hash_contexto CHAR(64),
  confianza NUMERIC(7,6),
  metodo_confianza VARCHAR(120),
  decision VARCHAR(12) NOT NULL DEFAULT 'PENDIENTE'
    CHECK (decision IN ('PENDIENTE','ACEPTADA','MODIFICADA','RECHAZADA','NO_APLICA')),
  decision_por UUID,
  decision_at TIMESTAMPTZ,
  justificacion_decision TEXT,
  salida_modificada JSONB,
  creada_at TIMESTAMPTZ NOT NULL DEFAULT now(),
  CONSTRAINT uq_resultados_ia_tenant_id UNIQUE (organizacion_id, id),
  FOREIGN KEY (organizacion_id, modelo_id)
    REFERENCES modelos_ia(organizacion_id, id) ON DELETE RESTRICT,
  FOREIGN KEY (organizacion_id, incidente_id)
    REFERENCES incidentes(organizacion_id, id) ON DELETE RESTRICT,
  FOREIGN KEY (organizacion_id, senal_id)
    REFERENCES senales(organizacion_id, id) ON DELETE RESTRICT,
  FOREIGN KEY (organizacion_id, solicitado_por)
    REFERENCES usuarios(organizacion_id, id) ON DELETE RESTRICT,
  FOREIGN KEY (organizacion_id, decision_por)
    REFERENCES usuarios(organizacion_id, id) ON DELETE RESTRICT,
  CHECK (jsonb_typeof(salida) = 'object'),
  CHECK (jsonb_typeof(referencias) = 'array'),
  CHECK (salida_modificada IS NULL OR jsonb_typeof(salida_modificada) = 'object'),
  CHECK (hash_contexto IS NULL OR hash_contexto ~ '^[0-9a-fA-F]{64}$'),
  CHECK (confianza IS NULL OR confianza BETWEEN 0 AND 1),
  CHECK (confianza IS NULL OR nullif(btrim(metodo_confianza), '') IS NOT NULL),
  CHECK (
    (decision IN ('PENDIENTE','NO_APLICA') AND decision_por IS NULL
      AND decision_at IS NULL AND salida_modificada IS NULL)
    OR
    (decision IN ('ACEPTADA','MODIFICADA','RECHAZADA') AND decision_por IS NOT NULL
      AND decision_at IS NOT NULL AND decision_at >= creada_at)
  ),
  CHECK (decision <> 'MODIFICADA' OR salida_modificada IS NOT NULL),
  CHECK (decision NOT IN ('MODIFICADA','RECHAZADA')
    OR nullif(btrim(justificacion_decision), '') IS NOT NULL)
);
CREATE INDEX ix_resultados_ia_incidente
  ON resultados_ia (organizacion_id, incidente_id, creada_at DESC)
  WHERE incidente_id IS NOT NULL;
CREATE INDEX ix_resultados_ia_senal
  ON resultados_ia (organizacion_id, senal_id, creada_at DESC)
  WHERE senal_id IS NOT NULL;
CREATE INDEX ix_resultados_ia_pendientes
  ON resultados_ia (organizacion_id, decision, creada_at DESC)
  WHERE decision = 'PENDIENTE';

-- Impedir que la evidencia original de IA sea sobrescrita cuando se decida.
CREATE OR REPLACE FUNCTION fn_controlar_resolucion_ia()
RETURNS trigger LANGUAGE plpgsql AS $fn$
BEGIN
  IF TG_OP = 'DELETE' THEN
    RAISE EXCEPTION 'No se permite borrar directamente resultados de IA; aplicar retención autorizada';
  END IF;
  IF OLD.decision <> 'PENDIENTE' THEN
    RAISE EXCEPTION 'Una sugerencia de IA ya resuelta no se puede modificar';
  END IF;
  IF NEW.organizacion_id IS DISTINCT FROM OLD.organizacion_id
     OR NEW.modelo_id IS DISTINCT FROM OLD.modelo_id
     OR NEW.incidente_id IS DISTINCT FROM OLD.incidente_id
     OR NEW.senal_id IS DISTINCT FROM OLD.senal_id
     OR NEW.solicitado_por IS DISTINCT FROM OLD.solicitado_por
     OR NEW.tipo IS DISTINCT FROM OLD.tipo
     OR NEW.salida IS DISTINCT FROM OLD.salida
     OR NEW.referencias IS DISTINCT FROM OLD.referencias
     OR NEW.hash_contexto IS DISTINCT FROM OLD.hash_contexto
     OR NEW.confianza IS DISTINCT FROM OLD.confianza
     OR NEW.metodo_confianza IS DISTINCT FROM OLD.metodo_confianza
     OR NEW.creada_at IS DISTINCT FROM OLD.creada_at THEN
    RAISE EXCEPTION 'El resultado original de IA es inmutable';
  END IF;
  IF NEW.decision = 'PENDIENTE' THEN
    RAISE EXCEPTION 'Solo se permiten transiciones a una decisión definitiva';
  END IF;
  RETURN NEW;
END;
$fn$;
CREATE TRIGGER trg_resultado_ia_resolucion
BEFORE UPDATE OR DELETE ON resultados_ia
FOR EACH ROW EXECUTE FUNCTION fn_controlar_resolucion_ia();

-- Registrar en eventos_auditoria las decisiones sobre sugerencias de IA.
CREATE OR REPLACE FUNCTION fn_auditar_decision_ia()
RETURNS trigger LANGUAGE plpgsql AS $fn$
BEGIN
  IF OLD.decision = 'PENDIENTE'
     AND NEW.decision IN ('ACEPTADA','MODIFICADA','RECHAZADA') THEN
    INSERT INTO eventos_auditoria
      (organizacion_id, actor_id, accion, entidad, entidad_id, antes, despues)
    VALUES
      (NEW.organizacion_id, NEW.decision_por, 'DECISION_IA', 'resultados_ia', NEW.id,
       jsonb_build_object('decision', OLD.decision),
       jsonb_build_object('decision', NEW.decision));
  END IF;
  RETURN NULL;
END;
$fn$;
CREATE TRIGGER trg_auditar_decision_ia
AFTER UPDATE ON resultados_ia
FOR EACH ROW EXECUTE FUNCTION fn_auditar_decision_ia();

-- 30. Conversación del asistente, siempre asociada a un usuario/organización.
CREATE TABLE conversaciones_ia (
  id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
  organizacion_id UUID NOT NULL REFERENCES organizaciones(id) ON DELETE RESTRICT,
  usuario_id UUID NOT NULL,
  titulo VARCHAR(160),
  estado VARCHAR(12) NOT NULL DEFAULT 'ACTIVA' CHECK
    (estado IN ('ACTIVA','CERRADA','ARCHIVADA')),
  contexto_autorizado JSONB NOT NULL DEFAULT '{}'::jsonb,
  created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
  updated_at TIMESTAMPTZ NOT NULL DEFAULT now(),
  cerrada_at TIMESTAMPTZ,
  deleted_at TIMESTAMPTZ,
  CONSTRAINT uq_conversaciones_ia_tenant_id UNIQUE (organizacion_id, id),
  FOREIGN KEY (organizacion_id, usuario_id)
    REFERENCES usuarios(organizacion_id, id) ON DELETE RESTRICT,
  CHECK (jsonb_typeof(contexto_autorizado) = 'object')
);
CREATE INDEX ix_conversaciones_ia_usuario
  ON conversaciones_ia (organizacion_id, usuario_id, created_at DESC)
  WHERE deleted_at IS NULL;

-- 31. Mensajes; referencias a la procedencia sin replicar archivos completos.
CREATE TABLE mensajes_ia (
  id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
  organizacion_id UUID NOT NULL REFERENCES organizaciones(id) ON DELETE RESTRICT,
  conversacion_id UUID NOT NULL,
  resultado_ia_id UUID,
  rol VARCHAR(12) NOT NULL CHECK (rol IN ('USUARIO','ASISTENTE','HERRAMIENTA')),
  contenido TEXT NOT NULL CHECK (btrim(contenido) <> ''),
  referencias JSONB NOT NULL DEFAULT '[]'::jsonb,
  tokens_estimados INTEGER CHECK (tokens_estimados IS NULL OR tokens_estimados >= 0),
  creada_at TIMESTAMPTZ NOT NULL DEFAULT now(),
  oculta_at TIMESTAMPTZ,
  CONSTRAINT uq_mensajes_ia_tenant_id UNIQUE (organizacion_id, id),
  FOREIGN KEY (organizacion_id, conversacion_id)
    REFERENCES conversaciones_ia(organizacion_id, id) ON DELETE RESTRICT,
  FOREIGN KEY (organizacion_id, resultado_ia_id)
    REFERENCES resultados_ia(organizacion_id, id) ON DELETE RESTRICT,
  CHECK (jsonb_typeof(referencias) = 'array')
);
CREATE INDEX ix_mensajes_ia_conversacion
  ON mensajes_ia (organizacion_id, conversacion_id, creada_at, id);

-- 32. Cola de salida persistente: avisos y recordatorios sin perder eventos.
CREATE TABLE notificaciones (
  id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
  organizacion_id UUID NOT NULL REFERENCES organizaciones(id) ON DELETE RESTRICT,
  incidente_id UUID,
  usuario_destino_id UUID,
  tipo VARCHAR(20) NOT NULL CHECK
    (tipo IN ('ASIGNACION','RIESGO','ESTADO','RECORDATORIO','OTRA')),
  canal VARCHAR(12) NOT NULL CHECK (canal IN ('IN_APP','EMAIL','WEBHOOK')),
  estado VARCHAR(15) NOT NULL DEFAULT 'PENDIENTE' CHECK
    (estado IN ('PENDIENTE','PROCESANDO','ENVIADA','FALLIDA','CANCELADA')),
  idempotencia_clave VARCHAR(180),
  contenido JSONB NOT NULL DEFAULT '{}'::jsonb,
  intentos INTEGER NOT NULL DEFAULT 0 CHECK (intentos >= 0),
  max_intentos INTEGER NOT NULL DEFAULT 5 CHECK (max_intentos BETWEEN 1 AND 100),
  programada_at TIMESTAMPTZ NOT NULL DEFAULT now(),
  proximo_intento_at TIMESTAMPTZ,
  tomada_por VARCHAR(120),
  tomada_at TIMESTAMPTZ,
  ultimo_error_redactado TEXT,
  enviada_at TIMESTAMPTZ,
  created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
  updated_at TIMESTAMPTZ NOT NULL DEFAULT now(),
  CONSTRAINT uq_notificaciones_tenant_id UNIQUE (organizacion_id, id),
  FOREIGN KEY (organizacion_id, incidente_id)
    REFERENCES incidentes(organizacion_id, id) ON DELETE RESTRICT,
  FOREIGN KEY (organizacion_id, usuario_destino_id)
    REFERENCES usuarios(organizacion_id, id) ON DELETE RESTRICT,
  CHECK (jsonb_typeof(contenido) = 'object'),
  CHECK (intentos <= max_intentos),
  CHECK (enviada_at IS NULL OR enviada_at >= created_at)
);
CREATE UNIQUE INDEX ux_notificaciones_idempotencia
  ON notificaciones (organizacion_id, idempotencia_clave)
  WHERE idempotencia_clave IS NOT NULL;
CREATE INDEX ix_notificaciones_cola
  ON notificaciones (estado, programada_at, proximo_intento_at)
  WHERE estado IN ('PENDIENTE','FALLIDA','PROCESANDO');
CREATE INDEX ix_notificaciones_destino
  ON notificaciones (organizacion_id, usuario_destino_id, created_at DESC);

-- 33. Políticas declarativas; la aplicación efectiva se hace por un proceso.
CREATE TABLE politicas_retencion (
  id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
  organizacion_id UUID NOT NULL REFERENCES organizaciones(id) ON DELETE RESTRICT,
  recurso VARCHAR(25) NOT NULL CHECK (recurso IN
    ('INCIDENTES','SENALES','EVIDENCIAS','INGESTAS','RESULTADOS_IA',
     'CONVERSACIONES_IA','AUDITORIA')),
  dias_retencion INTEGER NOT NULL CHECK (dias_retencion BETWEEN 1 AND 36500),
  accion VARCHAR(14) NOT NULL CHECK (accion IN ('ARCHIVAR','ANONIMIZAR','PURGAR')),
  motivo TEXT,
  activa BOOLEAN NOT NULL DEFAULT TRUE,
  creada_por UUID,
  created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
  updated_at TIMESTAMPTZ NOT NULL DEFAULT now(),
  CONSTRAINT uq_politicas_retencion_tenant_id UNIQUE (organizacion_id, id),
  FOREIGN KEY (organizacion_id, creada_por)
    REFERENCES usuarios(organizacion_id, id) ON DELETE RESTRICT,
  CHECK (recurso <> 'AUDITORIA' OR accion <> 'PURGAR')
);
CREATE UNIQUE INDEX ux_retencion_recurso_activa
  ON politicas_retencion (organizacion_id, recurso) WHERE activa;

-- 34. Identidad visual y preferencias aisladas por organización.
CREATE TABLE configuracion_organizacion (
  organizacion_id UUID PRIMARY KEY REFERENCES organizaciones(id) ON DELETE RESTRICT,
  nombre_visible VARCHAR(160),
  modelo_riesgo_predeterminado_id UUID,
  color_primario CHAR(7) NOT NULL DEFAULT '#1769E0',
  color_secundario CHAR(7) NOT NULL DEFAULT '#0FB5CE',
  modo_interfaz VARCHAR(8) NOT NULL DEFAULT 'CLARO'
    CHECK (modo_interfaz IN ('CLARO','OSCURO','SISTEMA')),
  logo_ruta_privada TEXT,
  logo_mime VARCHAR(120),
  logo_sha256 CHAR(64),
  idioma VARCHAR(15) NOT NULL DEFAULT 'es-BO',
  zona_horaria VARCHAR(80) NOT NULL DEFAULT 'America/La_Paz',
  preferencias JSONB NOT NULL DEFAULT '{}'::jsonb,
  updated_at TIMESTAMPTZ NOT NULL DEFAULT now(),
  actualizada_por UUID,
  FOREIGN KEY (organizacion_id, actualizada_por)
    REFERENCES usuarios(organizacion_id, id) ON DELETE RESTRICT,
  FOREIGN KEY (organizacion_id, modelo_riesgo_predeterminado_id)
    REFERENCES modelos_riesgo(organizacion_id, id) ON DELETE RESTRICT,
  CHECK (color_primario ~ '^#[0-9a-fA-F]{6}$'),
  CHECK (color_secundario ~ '^#[0-9a-fA-F]{6}$'),
  CHECK (logo_sha256 IS NULL OR logo_sha256 ~ '^[0-9a-fA-F]{64}$'),
  CHECK (logo_ruta_privada IS NULL OR btrim(logo_ruta_privada) <> ''),
  CHECK (jsonb_typeof(preferencias) = 'object')
);

-- Validación cruzada: una extensión CORREO/WAZUH no puede apuntar a otro tipo.
-- Los tipos de senal deben validarse tambien en el backend.
CREATE OR REPLACE FUNCTION fn_validar_extension_senal()
RETURNS trigger LANGUAGE plpgsql AS $fn$
DECLARE
  v_tipo_senal VARCHAR(20);
  v_tipo_fuente VARCHAR(15);
  v_esperado VARCHAR(15);
BEGIN
  v_esperado := CASE WHEN TG_TABLE_NAME = 'senales_correo'
                     THEN 'CORREO' ELSE 'WAZUH' END;

  SELECT fuente_tipo INTO v_tipo_senal FROM senales
    WHERE organizacion_id=NEW.organizacion_id AND id=NEW.senal_id;
  IF v_tipo_senal IS DISTINCT FROM v_esperado THEN
    RAISE EXCEPTION 'Detalle % incompatible con senal % de tipo %',
      TG_TABLE_NAME, NEW.senal_id, v_tipo_senal;
  END IF;

  IF NEW.fuente_id IS NOT NULL THEN
    SELECT tipo INTO v_tipo_fuente FROM fuentes_integracion
      WHERE organizacion_id=NEW.organizacion_id AND id=NEW.fuente_id;
    IF v_tipo_fuente IS DISTINCT FROM v_esperado THEN
      RAISE EXCEPTION 'Tipo de fuente % incompatible con detalle %',
        v_tipo_fuente, TG_TABLE_NAME;
    END IF;
  END IF;
  RETURN NEW;
END;
$fn$;
CREATE TRIGGER trg_validar_correo_senal
BEFORE INSERT OR UPDATE OF organizacion_id, senal_id, fuente_id ON senales_correo
FOR EACH ROW EXECUTE FUNCTION fn_validar_extension_senal();
CREATE TRIGGER trg_validar_wazuh_senal
BEFORE INSERT OR UPDATE OF organizacion_id, senal_id, fuente_id ON senales_wazuh
FOR EACH ROW EXECUTE FUNCTION fn_validar_extension_senal();

CREATE OR REPLACE FUNCTION fn_validar_fuente_politica()
RETURNS trigger LANGUAGE plpgsql AS $fn$
DECLARE
  v_tipo VARCHAR(15);
BEGIN
  SELECT tipo INTO v_tipo FROM fuentes_integracion
    WHERE organizacion_id=NEW.organizacion_id AND id=NEW.fuente_id;
  IF v_tipo IS DISTINCT FROM 'CORREO' THEN
    RAISE EXCEPTION 'Una politica de correo requiere una fuente de tipo CORREO';
  END IF;
  RETURN NEW;
END;
$fn$;
CREATE TRIGGER trg_validar_fuente_politica
BEFORE INSERT OR UPDATE OF organizacion_id, fuente_id ON politicas_correo
FOR EACH ROW EXECUTE FUNCTION fn_validar_fuente_politica();

-- Reutiliza la funcion de actualizacion definida previamente en este archivo.
CREATE TRIGGER trg_fuentes_updated BEFORE UPDATE ON fuentes_integracion
  FOR EACH ROW EXECUTE FUNCTION fn_actualizar_updated_at();
CREATE TRIGGER trg_politicas_correo_updated BEFORE UPDATE ON politicas_correo
  FOR EACH ROW EXECUTE FUNCTION fn_actualizar_updated_at();
CREATE TRIGGER trg_conversaciones_ia_updated BEFORE UPDATE ON conversaciones_ia
  FOR EACH ROW EXECUTE FUNCTION fn_actualizar_updated_at();
CREATE TRIGGER trg_notificaciones_updated BEFORE UPDATE ON notificaciones
  FOR EACH ROW EXECUTE FUNCTION fn_actualizar_updated_at();
CREATE TRIGGER trg_politicas_retencion_updated BEFORE UPDATE ON politicas_retencion
  FOR EACH ROW EXECUTE FUNCTION fn_actualizar_updated_at();
CREATE TRIGGER trg_configuracion_organizacion_updated BEFORE UPDATE ON configuracion_organizacion
  FOR EACH ROW EXECUTE FUNCTION fn_actualizar_updated_at();

COMMENT ON TABLE senales_correo IS 'Detalle de resultado SMTP del gateway; no implementa filtrado ni decisiones síncronas.';
COMMENT ON TABLE politicas_correo IS 'Políticas documentadas; su vigencia real exige confirmación del gateway.';
COMMENT ON TABLE resultados_ia IS 'Salida original inmutable y una decisión humana auditable sobre sugerencias operativas.';
COMMENT ON TABLE configuracion_organizacion IS 'Colores, logo y preferencias de UI por tenant.';

-- ============================================================================
-- ENTIDADES 35-39: SEGURIDAD CONFIGURABLE, HISTORIAL Y MFA
-- Las dos columnas nuevas de usuarios ya estan en CREATE TABLE usuarios.
-- ============================================================================

-- 35. Politicas de autenticacion por organizacion (configurables).
CREATE TABLE politicas_autenticacion (
  organizacion_id UUID PRIMARY KEY,
  rotacion_habilitada BOOLEAN NOT NULL DEFAULT FALSE,
  rotacion_intervalo_valor SMALLINT NOT NULL DEFAULT 30
    CHECK (rotacion_intervalo_valor BETWEEN 1 AND 3650),
  rotacion_intervalo_unidad VARCHAR(6) NOT NULL DEFAULT 'DIAS'
    CHECK (rotacion_intervalo_unidad IN ('DIAS','MESES','ANIOS')),
  rotacion_activada_at TIMESTAMPTZ,
  longitud_minima SMALLINT NOT NULL DEFAULT 15
    CHECK (longitud_minima BETWEEN 15 AND 128),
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
    REFERENCES organizaciones(id) ON DELETE RESTRICT,
  CONSTRAINT fk_politicas_auth_editor FOREIGN KEY (organizacion_id, actualizada_por)
    REFERENCES usuarios(organizacion_id,id) ON DELETE RESTRICT,
  CONSTRAINT ck_politicas_auth_mfa_posible CHECK (
    NOT mfa_obligatorio OR totp_permitido OR correo_otp_permitido
  ),
  CONSTRAINT ck_politicas_auth_rotacion_activada CHECK (
    NOT rotacion_habilitada OR rotacion_activada_at IS NOT NULL
  )
);

-- 36. Historial de contrasenas: conservar hashes reemplazados, nunca contrasenas en claro.
CREATE TABLE historial_contrasenas (
  id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
  organizacion_id UUID NOT NULL,
  usuario_id UUID NOT NULL,
  password_hash VARCHAR(255) NOT NULL CHECK (btrim(password_hash) <> ''),
  reemplazada_at TIMESTAMPTZ NOT NULL DEFAULT now(),
  CONSTRAINT fk_historial_password_org FOREIGN KEY (organizacion_id)
    REFERENCES organizaciones(id) ON DELETE RESTRICT,
  CONSTRAINT fk_historial_password_usuario FOREIGN KEY (organizacion_id,usuario_id)
    REFERENCES usuarios(organizacion_id,id) ON DELETE RESTRICT
);
CREATE INDEX ix_historial_password_usuario_fecha
  ON historial_contrasenas(organizacion_id,usuario_id,reemplazada_at DESC);

-- 37. Factores MFA inscritos. Solo TOTP exige secreto cifrado; correo usa direccion verificada.
CREATE TABLE factores_mfa (
  id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
  organizacion_id UUID NOT NULL,
  usuario_id UUID NOT NULL,
  tipo VARCHAR(12) NOT NULL CHECK (tipo IN ('TOTP','CORREO')),
  secreto_cifrado BYTEA,
  clave_cifrado_version VARCHAR(80),
  estado VARCHAR(12) NOT NULL DEFAULT 'PENDIENTE'
    CHECK (estado IN ('PENDIENTE','ACTIVO','REVOCADO')),
  creado_at TIMESTAMPTZ NOT NULL DEFAULT now(),
  confirmado_at TIMESTAMPTZ,
  revocado_at TIMESTAMPTZ,
  ultimo_uso_at TIMESTAMPTZ,
  version INTEGER NOT NULL DEFAULT 0 CHECK (version >= 0),
  CONSTRAINT uq_factores_mfa_tenant_user_id UNIQUE (organizacion_id,usuario_id,id),
  CONSTRAINT fk_factores_mfa_org FOREIGN KEY (organizacion_id)
    REFERENCES organizaciones(id) ON DELETE RESTRICT,
  CONSTRAINT fk_factores_mfa_usuario FOREIGN KEY (organizacion_id,usuario_id)
    REFERENCES usuarios(organizacion_id,id) ON DELETE RESTRICT,
  CONSTRAINT ck_factores_mfa_secreto CHECK (
    (tipo = 'TOTP' AND secreto_cifrado IS NOT NULL AND clave_cifrado_version IS NOT NULL)
    OR
    (tipo = 'CORREO' AND secreto_cifrado IS NULL AND clave_cifrado_version IS NULL)
  ),
  CONSTRAINT ck_factores_mfa_activo_confirmado CHECK (
    estado <> 'ACTIVO' OR confirmado_at IS NOT NULL
  )
);
CREATE UNIQUE INDEX ux_factores_mfa_usuario_tipo_vigente
  ON factores_mfa (organizacion_id,usuario_id,tipo)
  WHERE estado IN ('PENDIENTE','ACTIVO');

-- 38. Desafios de verificacion: caducidad e intentos controlados.
CREATE TABLE desafios_verificacion (
  id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
  organizacion_id UUID NOT NULL,
  usuario_id UUID NOT NULL,
  factor_id UUID,
  finalidad VARCHAR(24) NOT NULL CHECK (finalidad IN (
    'MFA_LOGIN','MFA_ALTA','CAMBIO_PASSWORD','RECUPERACION','VERIFICAR_CORREO'
  )),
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
    REFERENCES organizaciones(id) ON DELETE RESTRICT,
  CONSTRAINT fk_desafios_usuario FOREIGN KEY (organizacion_id,usuario_id)
    REFERENCES usuarios(organizacion_id,id) ON DELETE RESTRICT,
  CONSTRAINT fk_desafios_factor FOREIGN KEY (organizacion_id,usuario_id,factor_id)
    REFERENCES factores_mfa(organizacion_id,usuario_id,id) ON DELETE RESTRICT,
  CONSTRAINT ck_desafios_fechas CHECK (expira_at > creado_at),
  CONSTRAINT ck_desafios_intentos CHECK (intentos <= max_intentos),
  CONSTRAINT ck_desafios_reenvios CHECK (reenvios <= max_reenvios),
  CONSTRAINT ck_desafios_consumido CHECK (consumido_at IS NULL OR consumido_at >= creado_at),
  CONSTRAINT ck_desafios_invalidado CHECK (invalidado_at IS NULL OR invalidado_at >= creado_at)
);
CREATE INDEX ix_desafios_usuario_pendientes
  ON desafios_verificacion (organizacion_id,usuario_id,expira_at DESC)
  WHERE consumido_at IS NULL AND invalidado_at IS NULL;

-- 39. Codigos de recuperacion de MFA: hash por codigo y uso unico.
CREATE TABLE codigos_recuperacion_mfa (
  id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
  organizacion_id UUID NOT NULL,
  usuario_id UUID NOT NULL,
  factor_id UUID NOT NULL,
  codigo_hash VARCHAR(255) NOT NULL CHECK (btrim(codigo_hash) <> ''),
  creado_at TIMESTAMPTZ NOT NULL DEFAULT now(),
  usado_at TIMESTAMPTZ,
  revocado_at TIMESTAMPTZ,
  CONSTRAINT fk_recuperacion_mfa_org FOREIGN KEY (organizacion_id)
    REFERENCES organizaciones(id) ON DELETE RESTRICT,
  CONSTRAINT fk_recuperacion_mfa_usuario FOREIGN KEY (organizacion_id,usuario_id)
    REFERENCES usuarios(organizacion_id,id) ON DELETE RESTRICT,
  CONSTRAINT fk_recuperacion_mfa_factor FOREIGN KEY (organizacion_id,usuario_id,factor_id)
    REFERENCES factores_mfa(organizacion_id,usuario_id,id) ON DELETE RESTRICT,
  CONSTRAINT ck_recuperacion_mfa_usado CHECK (usado_at IS NULL OR usado_at >= creado_at),
  CONSTRAINT ck_recuperacion_mfa_revocado CHECK (revocado_at IS NULL OR revocado_at >= creado_at)
);
CREATE INDEX ix_recuperacion_mfa_usuario
  ON codigos_recuperacion_mfa (organizacion_id,usuario_id,usado_at);

-- ============================================================================
-- COMPROBACION DEL ESQUEMA FISICO, ANTES DE COMMIT
-- ============================================================================
DO $incidesec_postflight$
DECLARE
  v_tablas integer;
  v_atributos integer;
  v_fks integer;
  v_indices integer;
  v_triggers integer;
BEGIN
  SELECT count(*) INTO v_tablas
  FROM pg_catalog.pg_class c
  JOIN pg_catalog.pg_namespace n ON n.oid = c.relnamespace
  WHERE n.nspname = 'public' AND c.relkind IN ('r','p') AND c.relname <> 'flyway_schema_history';

  SELECT count(*) INTO v_atributos
  FROM pg_catalog.pg_attribute a
  JOIN pg_catalog.pg_class c ON c.oid = a.attrelid
  JOIN pg_catalog.pg_namespace n ON n.oid = c.relnamespace
  WHERE n.nspname = 'public' AND c.relkind IN ('r','p') AND c.relname <> 'flyway_schema_history'
    AND a.attnum > 0 AND NOT a.attisdropped;

  SELECT count(*) INTO v_fks
  FROM pg_catalog.pg_constraint co
  JOIN pg_catalog.pg_class c ON c.oid = co.conrelid
  JOIN pg_catalog.pg_namespace n ON n.oid = c.relnamespace
  WHERE n.nspname = 'public' AND co.contype = 'f';

  SELECT count(*) INTO v_indices
  FROM pg_catalog.pg_class idx
  JOIN pg_catalog.pg_namespace n ON n.oid = idx.relnamespace
  WHERE n.nspname = 'public' AND idx.relkind IN ('i','I') AND idx.relname NOT LIKE 'flyway_schema_history%';

  SELECT count(*) INTO v_triggers
  FROM pg_catalog.pg_trigger t
  JOIN pg_catalog.pg_class c ON c.oid = t.tgrelid
  JOIN pg_catalog.pg_namespace n ON n.oid = c.relnamespace
  WHERE n.nspname = 'public' AND NOT t.tgisinternal;

  IF v_tablas <> 39 OR v_atributos <> 453 OR v_fks <> 92
     OR v_indices <> 118 OR v_triggers <> 19 THEN
    RAISE EXCEPTION
      'INCIDESEC: catalogo inesperado: % tablas, % columnas, % FK, % indices, % triggers (esperado 39/453/92/118/19). Se revertira la transaccion.',
      v_tablas, v_atributos, v_fks, v_indices, v_triggers;
  END IF;
  RAISE NOTICE 'IncideSec modelo integrado validado: % tablas, % columnas, % FK, % indices, % triggers.',
    v_tablas, v_atributos, v_fks, v_indices, v_triggers;
END;
$incidesec_postflight$;


-- ============================== PARTE 2: V2 (2 triggers) ==============================
-- FLYWAY V2 | Triggers presentes en la BD real (V36 aplicada) y ausentes del consolidado de referencia.
-- Hallazgo de la comparacion de catalogos (2026-11-09): sin ellos una instalacion nueva dejaria el historial de
-- contrasenas modificable (append-only) y sin updated_at automatico en politicas_autenticacion.
-- Idempotente: en una BD existente que ya los tiene no cambia nada.
SET LOCAL lock_timeout = '10s';
DO $v2$
BEGIN
  IF NOT EXISTS (SELECT 1 FROM pg_trigger WHERE tgname = 'trg_proteger_historial_contrasenas'
                   AND tgrelid = 'historial_contrasenas'::regclass) THEN
    CREATE TRIGGER trg_proteger_historial_contrasenas BEFORE DELETE OR UPDATE ON historial_contrasenas
      FOR EACH ROW EXECUTE FUNCTION fn_impedir_modificacion_historial();
  END IF;
  IF NOT EXISTS (SELECT 1 FROM pg_trigger WHERE tgname = 'trg_politicas_autenticacion_updated'
                   AND tgrelid = 'politicas_autenticacion'::regclass) THEN
    CREATE TRIGGER trg_politicas_autenticacion_updated BEFORE UPDATE ON politicas_autenticacion
      FOR EACH ROW EXECUTE FUNCTION fn_actualizar_updated_at();
  END IF;
END
$v2$;

-- ============================== PARTE 3: V4 credenciales_fuente ==============================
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

-- ============================== PARTE 4: V5 agentes_wazuh ==============================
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

-- ============================== COMPROBACION FINAL DEL ESQUEMA FISICO ==============================
DO $incidesec_final$
DECLARE t int; c int; f int; i int; g int; fn int;
BEGIN
  SELECT count(*) INTO t FROM pg_class WHERE relnamespace = 'public'::regnamespace AND relkind IN ('r','p');
  SELECT count(*) INTO c FROM pg_attribute a JOIN pg_class k ON k.oid = a.attrelid WHERE k.relnamespace = 'public'::regnamespace AND k.relkind IN ('r','p') AND a.attnum > 0 AND NOT a.attisdropped;
  SELECT count(*) INTO f FROM pg_constraint WHERE connamespace = 'public'::regnamespace AND contype = 'f';
  SELECT count(*) INTO i FROM pg_index x JOIN pg_class k ON k.oid = x.indrelid WHERE k.relnamespace = 'public'::regnamespace;
  SELECT count(*) INTO g FROM pg_trigger x JOIN pg_class k ON k.oid = x.tgrelid WHERE k.relnamespace = 'public'::regnamespace AND NOT x.tgisinternal;
  IF (t, c, f, i, g) <> (41, 484, 102, 127, 24) THEN
    RAISE EXCEPTION 'INCIDESEC: catalogo final inesperado % tablas, % columnas, % FK, % indices, % triggers (esperado 41/484/102/127/24). Se revierte.', t, c, f, i, g;
  END IF;
  IF to_regclass('public.credenciales_fuente') IS NULL OR to_regclass('public.agentes_wazuh') IS NULL THEN RAISE EXCEPTION 'INCIDESEC: faltan las tablas de V4/V5'; END IF;
  IF (SELECT count(*) FROM agentes_wazuh) + (SELECT count(*) FROM credenciales_fuente) <> 0 THEN RAISE EXCEPTION 'INCIDESEC: las tablas nuevas deben estar vacias'; END IF;
  RAISE NOTICE 'IncideSec 41 tablas validado: % tablas, % columnas, % FK, % indices, % triggers.', t, c, f, i, g;
END
$incidesec_final$;
COMMIT;
