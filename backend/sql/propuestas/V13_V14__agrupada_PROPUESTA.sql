-- V13 + V14 AGRUPADA (PROPUESTA 2026-12-07). NO APLICAR a ninguna base sin autorizacion expresa, respaldo verificado y restauracion comprobada.
-- Una sola transaccion: o se aplica todo o no se aplica nada. Dependencia: V12 (perfiles_riesgo) ya presente (incidesec_recon_43r5oi3t y Incidesec_test la tienen).
-- V13 = registro de riesgos (3 tablas nuevas + 1 trigger + 1 funcion + 1 restriccion UNIQUE sobre evidencias(organizacion_id, id)); V14 = amplia evaluaciones_correo_check3.
-- Sin DELETE/UPDATE de datos existentes. Efecto esperado sobre 50/613/131/162/33/13: 53/669/149/176/34/14 (V14 no cambia el catalogo).
BEGIN;
SET LOCAL lock_timeout = '10s';

-- ===================== V13 =====================
-- V13 registro de riesgos (PROPUESTA 2026-12-06). NO APLICAR sin autorizacion expresa del propietario, respaldo pg_dump verificado y ensayo en una base desechable
-- incidesec_recon_xxxxxxxx con BEGIN ... ROLLBACK. ENSAYADA el 2026-12-07 en una copia desechable del esquema vigente (PostgreSQL 18.3): BEGIN...ROLLBACK, aplicacion (50/613/131/162/33/13 -> 53/669/149/176/34/14) y ROLLBACK (vuelve a 50/613/131/162/33/13), 15/15 pruebas de restricciones en V13__registro_riesgos_ENSAYO_restricciones.sql. NO aplicada a la base principal.
-- Objetivo: persistir lo que hoy solo vive en pantalla: riesgos de la organizacion con amenaza/vulnerabilidad/consecuencia, riesgo inherente, residual y objetivo,
-- controles con responsable, fechas, estado y EVIDENCIA, y plan de accion (los controles ya llevan responsable y fecha: no hay tabla aparte de planes).
-- Reglas que el esquema hace cumplir (no solo la aplicacion):
--   * valor = probabilidad x impacto (el backend calcula; la base rechaza lo incoherente). El nivel lo calcula el backend con la matriz vigente (matriz_riesgo_celdas).
--   * El riesgo residual solo existe si hay al menos un control VERIFICADO del riesgo (trigger); un control recomendado NO reduce el riesgo.
--   * Un control IMPLEMENTADO o VERIFICADO exige evidencia (FK a evidencias de la MISMA organizacion); VERIFICADO lo verifica una persona distinta del responsable.
--   * Residual y objetivo nunca superan al inherente.
--   * Todo con llave compuesta (organizacion_id, id): una fila de A no puede referenciar datos de B.
-- Privacidad: los textos son del registro de riesgos de la organizacion (no son las respuestas del cuestionario, que siguen cifradas en perfiles_riesgo). Si se
--   decidiera cifrarlos, usar el mismo AES-256-GCM de credenciales con una columna bytea adicional (no incluido para poder buscar y filtrar por titulo).
-- Auditoria: eventos_auditoria existente (RIESGO_REGISTRADO, RIESGO_APROBADO, CONTROL_ACTUALIZADO...); sin tabla nueva.
-- Efecto previsto sobre BD actual (50 tablas / 613 columnas / 131 FK / 162 indices / 33 triggers / 13 funciones / 37 permisos):
--   tablas 50 -> 53 | columnas 613 -> 669 (+56: 32 + 19 + 5) | FK 131 -> 149 (+18) | indices 162 -> 176 (+14: 13 + uq_evidencias_organizacion_id) | triggers 33 -> 34 | funciones 13 -> 14 | permisos 37 -> 39.
CREATE TABLE public.riesgos_registro (
    id uuid DEFAULT gen_random_uuid() NOT NULL,
    organizacion_id uuid NOT NULL,
    perfil_id uuid,
    codigo character varying(20) NOT NULL,
    titulo character varying(200) NOT NULL,
    amenaza text NOT NULL,
    vulnerabilidad text NOT NULL,
    consecuencia text NOT NULL,
    categoria_id uuid,
    modelo_riesgo_id uuid NOT NULL,
    probabilidad_inherente smallint NOT NULL,
    impacto_inherente smallint NOT NULL,
    valor_inherente smallint NOT NULL,
    nivel_inherente character varying(10) NOT NULL,
    probabilidad_residual smallint,
    impacto_residual smallint,
    valor_residual smallint,
    nivel_residual character varying(10),
    probabilidad_objetivo smallint,
    impacto_objetivo smallint,
    valor_objetivo smallint,
    nivel_objetivo character varying(10),
    origen character varying(6) NOT NULL,
    estado character varying(10) NOT NULL,
    justificacion text,
    creado_at timestamp with time zone DEFAULT now() NOT NULL,
    creado_por uuid NOT NULL,
    actualizado_at timestamp with time zone DEFAULT now() NOT NULL,
    actualizado_por uuid NOT NULL,
    aprobado_at timestamp with time zone,
    aprobado_por uuid,
    deleted_at timestamp with time zone,
    CONSTRAINT riesgos_registro_pkey PRIMARY KEY (id),
    CONSTRAINT uq_riesgos_registro_tenant_id UNIQUE (organizacion_id, id),
    CONSTRAINT uq_riesgos_registro_codigo UNIQUE (organizacion_id, codigo),
    CONSTRAINT riesgos_registro_origen_check CHECK (origen IN ('NEXO', 'MANUAL')),
    CONSTRAINT riesgos_registro_estado_check CHECK (estado IN ('PROPUESTO', 'APROBADO', 'RECHAZADO', 'OBSOLETO')),
    CONSTRAINT riesgos_registro_texto_check CHECK (btrim(titulo) <> '' AND btrim(amenaza) <> '' AND btrim(vulnerabilidad) <> '' AND btrim(consecuencia) <> ''),
    CONSTRAINT riesgos_registro_inherente_check CHECK (probabilidad_inherente BETWEEN 1 AND 5 AND impacto_inherente BETWEEN 1 AND 5 AND valor_inherente = probabilidad_inherente * impacto_inherente),
    CONSTRAINT riesgos_registro_residual_check CHECK ((probabilidad_residual IS NULL AND impacto_residual IS NULL AND valor_residual IS NULL AND nivel_residual IS NULL)
        OR (probabilidad_residual BETWEEN 1 AND 5 AND impacto_residual BETWEEN 1 AND 5 AND valor_residual = probabilidad_residual * impacto_residual
            AND nivel_residual IS NOT NULL AND valor_residual <= valor_inherente)),
    CONSTRAINT riesgos_registro_objetivo_check CHECK ((probabilidad_objetivo IS NULL AND impacto_objetivo IS NULL AND valor_objetivo IS NULL AND nivel_objetivo IS NULL)
        OR (probabilidad_objetivo BETWEEN 1 AND 5 AND impacto_objetivo BETWEEN 1 AND 5 AND valor_objetivo = probabilidad_objetivo * impacto_objetivo
            AND nivel_objetivo IS NOT NULL AND valor_objetivo <= valor_inherente)),
    CONSTRAINT riesgos_registro_aprobacion_check CHECK (estado = 'OBSOLETO' OR ((estado = 'APROBADO') = (aprobado_at IS NOT NULL AND aprobado_por IS NOT NULL))),
    CONSTRAINT riesgos_registro_residual_aprobado_check CHECK (valor_residual IS NULL OR estado IN ('APROBADO', 'OBSOLETO'))
);
ALTER TABLE ONLY public.riesgos_registro ADD CONSTRAINT riesgos_registro_organizacion_id_fkey FOREIGN KEY (organizacion_id) REFERENCES public.organizaciones(id) ON DELETE RESTRICT;
ALTER TABLE ONLY public.riesgos_registro ADD CONSTRAINT riesgos_registro_perfil_fkey FOREIGN KEY (organizacion_id, perfil_id) REFERENCES public.perfiles_riesgo(organizacion_id, id) ON DELETE RESTRICT;
ALTER TABLE ONLY public.riesgos_registro ADD CONSTRAINT riesgos_registro_categoria_fkey FOREIGN KEY (organizacion_id, categoria_id) REFERENCES public.categorias_incidente(organizacion_id, id) ON DELETE RESTRICT;
ALTER TABLE ONLY public.riesgos_registro ADD CONSTRAINT riesgos_registro_modelo_fkey FOREIGN KEY (organizacion_id, modelo_riesgo_id) REFERENCES public.modelos_riesgo(organizacion_id, id) ON DELETE RESTRICT;
ALTER TABLE ONLY public.riesgos_registro ADD CONSTRAINT riesgos_registro_creado_por_fkey FOREIGN KEY (organizacion_id, creado_por) REFERENCES public.usuarios(organizacion_id, id) ON DELETE RESTRICT;
ALTER TABLE ONLY public.riesgos_registro ADD CONSTRAINT riesgos_registro_actualizado_por_fkey FOREIGN KEY (organizacion_id, actualizado_por) REFERENCES public.usuarios(organizacion_id, id) ON DELETE RESTRICT;
ALTER TABLE ONLY public.riesgos_registro ADD CONSTRAINT riesgos_registro_aprobado_por_fkey FOREIGN KEY (organizacion_id, aprobado_por) REFERENCES public.usuarios(organizacion_id, id) ON DELETE RESTRICT;
CREATE INDEX ix_riesgos_registro_estado ON public.riesgos_registro (organizacion_id, estado) WHERE deleted_at IS NULL;
CREATE INDEX ix_riesgos_registro_perfil ON public.riesgos_registro (organizacion_id, perfil_id) WHERE perfil_id IS NOT NULL;

-- evidencias solo tiene PK(id): para que la FK compuesta impida usar una evidencia de OTRA organizacion se anade la llave unica (organizacion_id, id), como en las demas tablas.
ALTER TABLE ONLY public.evidencias ADD CONSTRAINT uq_evidencias_organizacion_id UNIQUE (organizacion_id, id);

CREATE TABLE public.controles_riesgo (
    id uuid DEFAULT gen_random_uuid() NOT NULL,
    organizacion_id uuid NOT NULL,
    riesgo_id uuid NOT NULL,
    codigo character varying(20) NOT NULL,
    descripcion text NOT NULL,
    tipo character varying(12) NOT NULL,
    estado character varying(14) NOT NULL,
    responsable_id uuid,
    fecha_objetivo date,
    implementado_at timestamp with time zone,
    verificado_at timestamp with time zone,
    verificado_por uuid,
    evidencia_id uuid,
    origen character varying(6) NOT NULL,
    creado_at timestamp with time zone DEFAULT now() NOT NULL,
    creado_por uuid NOT NULL,
    actualizado_at timestamp with time zone DEFAULT now() NOT NULL,
    actualizado_por uuid NOT NULL,
    deleted_at timestamp with time zone,
    CONSTRAINT controles_riesgo_pkey PRIMARY KEY (id),
    CONSTRAINT uq_controles_riesgo_tenant_id UNIQUE (organizacion_id, id),
    CONSTRAINT uq_controles_riesgo_codigo UNIQUE (organizacion_id, riesgo_id, codigo),
    CONSTRAINT controles_riesgo_tipo_check CHECK (tipo IN ('PREVENTIVO', 'DETECTIVO', 'CORRECTIVO')),
    CONSTRAINT controles_riesgo_estado_check CHECK (estado IN ('RECOMENDADO', 'PLANIFICADO', 'EN_CURSO', 'IMPLEMENTADO', 'VERIFICADO', 'RECHAZADO')),
    CONSTRAINT controles_riesgo_origen_check CHECK (origen IN ('NEXO', 'MANUAL')),
    CONSTRAINT controles_riesgo_texto_check CHECK (btrim(descripcion) <> ''),
    CONSTRAINT controles_riesgo_plan_check CHECK (estado NOT IN ('PLANIFICADO', 'EN_CURSO', 'IMPLEMENTADO', 'VERIFICADO') OR (responsable_id IS NOT NULL AND fecha_objetivo IS NOT NULL)),
    CONSTRAINT controles_riesgo_implementado_check CHECK (estado NOT IN ('IMPLEMENTADO', 'VERIFICADO') OR (implementado_at IS NOT NULL AND evidencia_id IS NOT NULL)),
    CONSTRAINT controles_riesgo_verificado_check CHECK ((estado = 'VERIFICADO') = (verificado_at IS NOT NULL AND verificado_por IS NOT NULL)),
    CONSTRAINT controles_riesgo_separacion_check CHECK (verificado_por IS NULL OR verificado_por IS DISTINCT FROM responsable_id)
);
ALTER TABLE ONLY public.controles_riesgo ADD CONSTRAINT controles_riesgo_organizacion_id_fkey FOREIGN KEY (organizacion_id) REFERENCES public.organizaciones(id) ON DELETE RESTRICT;
ALTER TABLE ONLY public.controles_riesgo ADD CONSTRAINT controles_riesgo_riesgo_fkey FOREIGN KEY (organizacion_id, riesgo_id) REFERENCES public.riesgos_registro(organizacion_id, id) ON DELETE RESTRICT;
ALTER TABLE ONLY public.controles_riesgo ADD CONSTRAINT controles_riesgo_responsable_fkey FOREIGN KEY (organizacion_id, responsable_id) REFERENCES public.usuarios(organizacion_id, id) ON DELETE RESTRICT;
ALTER TABLE ONLY public.controles_riesgo ADD CONSTRAINT controles_riesgo_verificado_por_fkey FOREIGN KEY (organizacion_id, verificado_por) REFERENCES public.usuarios(organizacion_id, id) ON DELETE RESTRICT;
ALTER TABLE ONLY public.controles_riesgo ADD CONSTRAINT controles_riesgo_evidencia_fkey FOREIGN KEY (organizacion_id, evidencia_id) REFERENCES public.evidencias(organizacion_id, id) ON DELETE RESTRICT;
ALTER TABLE ONLY public.controles_riesgo ADD CONSTRAINT controles_riesgo_creado_por_fkey FOREIGN KEY (organizacion_id, creado_por) REFERENCES public.usuarios(organizacion_id, id) ON DELETE RESTRICT;
ALTER TABLE ONLY public.controles_riesgo ADD CONSTRAINT controles_riesgo_actualizado_por_fkey FOREIGN KEY (organizacion_id, actualizado_por) REFERENCES public.usuarios(organizacion_id, id) ON DELETE RESTRICT;
CREATE INDEX ix_controles_riesgo_riesgo ON public.controles_riesgo (organizacion_id, riesgo_id) WHERE deleted_at IS NULL;
CREATE INDEX ix_controles_riesgo_plan ON public.controles_riesgo (organizacion_id, responsable_id, fecha_objetivo) WHERE estado IN ('PLANIFICADO', 'EN_CURSO') AND deleted_at IS NULL;
CREATE INDEX ix_controles_riesgo_evidencia ON public.controles_riesgo (organizacion_id, evidencia_id) WHERE evidencia_id IS NOT NULL;

CREATE TABLE public.riesgo_incidente (
    organizacion_id uuid NOT NULL,
    riesgo_id uuid NOT NULL,
    incidente_id uuid NOT NULL,
    vinculado_at timestamp with time zone DEFAULT now() NOT NULL,
    vinculado_por uuid NOT NULL,
    CONSTRAINT riesgo_incidente_pkey PRIMARY KEY (riesgo_id, incidente_id)
);
ALTER TABLE ONLY public.riesgo_incidente ADD CONSTRAINT riesgo_incidente_organizacion_id_fkey FOREIGN KEY (organizacion_id) REFERENCES public.organizaciones(id) ON DELETE RESTRICT;
ALTER TABLE ONLY public.riesgo_incidente ADD CONSTRAINT riesgo_incidente_riesgo_fkey FOREIGN KEY (organizacion_id, riesgo_id) REFERENCES public.riesgos_registro(organizacion_id, id) ON DELETE RESTRICT;
ALTER TABLE ONLY public.riesgo_incidente ADD CONSTRAINT riesgo_incidente_incidente_fkey FOREIGN KEY (organizacion_id, incidente_id) REFERENCES public.incidentes(organizacion_id, id) ON DELETE RESTRICT;
ALTER TABLE ONLY public.riesgo_incidente ADD CONSTRAINT riesgo_incidente_vinculado_por_fkey FOREIGN KEY (organizacion_id, vinculado_por) REFERENCES public.usuarios(organizacion_id, id) ON DELETE RESTRICT;
CREATE INDEX ix_riesgo_incidente_incidente ON public.riesgo_incidente (organizacion_id, incidente_id);

-- El residual solo existe con evidencia: al guardar un riesgo con residual debe haber al menos un control VERIFICADO (y el control exige evidencia por CHECK).
CREATE FUNCTION public.fn_riesgos_registro_residual_con_control() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    IF NEW.valor_residual IS NOT NULL AND NOT EXISTS (
        SELECT 1 FROM public.controles_riesgo c
         WHERE c.organizacion_id = NEW.organizacion_id AND c.riesgo_id = NEW.id AND c.estado = 'VERIFICADO' AND c.deleted_at IS NULL) THEN
        RAISE EXCEPTION 'El riesgo residual exige al menos un control verificado con evidencia' USING ERRCODE = '23514';
    END IF;
    RETURN NEW;
END $$;
CREATE TRIGGER trg_riesgos_registro_residual BEFORE INSERT OR UPDATE ON public.riesgos_registro FOR EACH ROW EXECUTE FUNCTION public.fn_riesgos_registro_residual_con_control();

-- Permisos nuevos (datos, por script al estilo conceder_permisos_*.sql, no en este DDL): RIESGOS_REGISTRO_GESTIONAR (crear/editar, aceptar o editar propuestas de Nexo,
-- gestionar controles) y RIESGOS_REGISTRO_APROBAR (aprobar el riesgo y verificar controles; distinto del responsable). Lectura: RIESGOS_LEER existente.

-- ===================== V14 =====================
-- V14 (PROPUESTA 2026-12-07): permitir que una evaluacion con IA 1 ABSTENIDA y una politica concluyente de RETENER quede DECIDIDA / RETENER_LIBERABLE con categoria INCIERTO (sin falsear la categoria).
-- Hoy evaluaciones_correo_check3 solo admite RETENER_LIBERABLE con categoria LEGITIMO. V14 la AMPLIA de forma estricta (no se elimina): RETENER_LIBERABLE tambien con categoria INCIERTO,
-- unicamente si los motivos incluyen ABSTENCION y POLITICA_RETENER. ENTREGAR sigue exigiendo LEGITIMO; RETENER_NO_LIBERABLE, SPAM; BLOQUEAR, PHISHING o MALWARE_INDICIO.
-- Compatibilidad: es un SUPERCONJUNTO de la restriccion actual (las filas existentes siguen validas) y el codigo solo emite la combinacion nueva con la propiedad
-- incidesec.correo.evaluacion.retencion-por-politica-decide=true. NO APLICAR a ninguna base sin autorizacion expresa, respaldo verificado y ensayo con ROLLBACK.
-- Sin cambios de tablas, columnas, indices, triggers, funciones ni permisos (50/613/131/162/33/13/37 -> iguales; con V12+V13: 53/669/149/176/34/14/37 iguales).
ALTER TABLE public.evaluaciones_correo DROP CONSTRAINT evaluaciones_correo_check3;
ALTER TABLE public.evaluaciones_correo ADD CONSTRAINT evaluaciones_correo_check3 CHECK (
    veredicto IS NULL
    OR (veredicto::text = 'ENTREGAR' AND categoria::text = 'LEGITIMO')
    OR (veredicto::text = 'RETENER_LIBERABLE' AND (categoria::text = 'LEGITIMO'
         OR (categoria::text = 'INCIERTO' AND motivos @> '["ABSTENCION"]'::jsonb AND motivos @> '["POLITICA_RETENER"]'::jsonb)))
    OR (veredicto::text = 'RETENER_NO_LIBERABLE' AND categoria::text = 'SPAM')
    OR (veredicto::text = 'BLOQUEAR' AND categoria::text IN ('PHISHING', 'MALWARE_INDICIO'))
);

COMMIT;
