-- PROPUESTA V12 (2026-11-26) | perfiles_riesgo + permiso RIESGOS_GESTIONAR. NO APLICAR: no autorizada (V11 sigue reservada a la reevaluacion de correo, tambien no autorizada).
-- Aditiva: 1 tabla, 1 fila de catalogo. No modifica ninguna tabla existente. Sin triggers ni funciones nuevas. Flyway apagado.
-- Efecto fisico previsto sobre BD FINAL (49 tablas / 596 columnas / 37 permisos):
--   tablas 49 -> 50 | columnas 596 -> 612 (+16) | permisos 37 -> 38 | PK 49 -> 50 | FK 126 -> 131 (+5) | UNIQUE (constraints) 36 -> 38 (+2)
--   CHECK 253 -> 264 (+11) | indices 157 -> 162 (+5: pkey, 2 unique, 2 parciales unicos) | triggers 33 y funciones 13 sin cambio.
-- Requisito: respaldo pg_dump verificado + ensayo con ROLLBACK (backend/scripts/aplicar-sql.ps1) + autorizacion expresa. Solo Incidesec_test.
SET LOCAL lock_timeout = '10s';

CREATE TABLE public.perfiles_riesgo (
    id uuid DEFAULT gen_random_uuid() NOT NULL,
    organizacion_id uuid NOT NULL,
    version_perfil integer NOT NULL,
    version_banco character varying(40) NOT NULL,
    estado character varying(12) NOT NULL,
    aviso_version character varying(40) NOT NULL,
    aviso_aceptado_at timestamp with time zone,
    aviso_aceptado_por uuid,
    respuestas_cifradas bytea,
    clave_version character varying(40),
    modelo_id uuid,
    creado_at timestamp with time zone DEFAULT now() NOT NULL,
    creado_por uuid NOT NULL,
    actualizado_at timestamp with time zone DEFAULT now() NOT NULL,
    aprobado_at timestamp with time zone,
    aprobado_por uuid,
    CONSTRAINT perfiles_riesgo_pkey PRIMARY KEY (id),
    CONSTRAINT uq_perfiles_riesgo_tenant_id UNIQUE (organizacion_id, id),
    CONSTRAINT uq_perfiles_riesgo_version UNIQUE (organizacion_id, version_perfil),
    CONSTRAINT perfiles_riesgo_estado_check CHECK (estado IN ('DECLINADO', 'EN_CURSO', 'FINALIZADO', 'APROBADO', 'REEMPLAZADO')),
    CONSTRAINT perfiles_riesgo_version_check CHECK (version_perfil > 0),
    CONSTRAINT perfiles_riesgo_banco_check CHECK (btrim(version_banco) <> ''),
    CONSTRAINT perfiles_riesgo_aviso_check CHECK (btrim(aviso_version) <> ''),
    CONSTRAINT perfiles_riesgo_tamano_check CHECK (respuestas_cifradas IS NULL OR octet_length(respuestas_cifradas) BETWEEN 29 AND 65536), -- 1 + 12 nonce + 16 etiqueta
    CONSTRAINT perfiles_riesgo_aceptacion_check CHECK (estado = 'DECLINADO' OR (aviso_aceptado_at IS NOT NULL AND aviso_aceptado_por IS NOT NULL)),
    CONSTRAINT perfiles_riesgo_declinado_check CHECK (estado <> 'DECLINADO' OR (respuestas_cifradas IS NULL AND clave_version IS NULL AND modelo_id IS NULL)),
    CONSTRAINT perfiles_riesgo_cifrado_check CHECK ((respuestas_cifradas IS NULL) = (clave_version IS NULL)),
    CONSTRAINT perfiles_riesgo_finalizado_check CHECK (estado NOT IN ('FINALIZADO', 'APROBADO') OR respuestas_cifradas IS NOT NULL),
    CONSTRAINT perfiles_riesgo_aprobacion_par_check CHECK ((aprobado_at IS NULL) = (aprobado_por IS NULL)),
    CONSTRAINT perfiles_riesgo_aprobado_check CHECK (estado <> 'APROBADO' OR (aprobado_at IS NOT NULL AND modelo_id IS NOT NULL))
);

ALTER TABLE ONLY public.perfiles_riesgo ADD CONSTRAINT perfiles_riesgo_organizacion_id_fkey
    FOREIGN KEY (organizacion_id) REFERENCES public.organizaciones(id) ON DELETE RESTRICT;
ALTER TABLE ONLY public.perfiles_riesgo ADD CONSTRAINT perfiles_riesgo_organizacion_id_creado_por_fkey
    FOREIGN KEY (organizacion_id, creado_por) REFERENCES public.usuarios(organizacion_id, id) ON DELETE RESTRICT;
ALTER TABLE ONLY public.perfiles_riesgo ADD CONSTRAINT perfiles_riesgo_organizacion_id_aviso_aceptado_por_fkey
    FOREIGN KEY (organizacion_id, aviso_aceptado_por) REFERENCES public.usuarios(organizacion_id, id) ON DELETE RESTRICT;
ALTER TABLE ONLY public.perfiles_riesgo ADD CONSTRAINT perfiles_riesgo_organizacion_id_aprobado_por_fkey
    FOREIGN KEY (organizacion_id, aprobado_por) REFERENCES public.usuarios(organizacion_id, id) ON DELETE RESTRICT;
ALTER TABLE ONLY public.perfiles_riesgo ADD CONSTRAINT perfiles_riesgo_organizacion_id_modelo_id_fkey
    FOREIGN KEY (organizacion_id, modelo_id) REFERENCES public.modelos_riesgo(organizacion_id, id) ON DELETE RESTRICT;

-- Como maximo un perfil APROBADO y un perfil «en trabajo» (DECLINADO, EN_CURSO o FINALIZADO) por organizacion.
CREATE UNIQUE INDEX ux_perfiles_riesgo_aprobado ON public.perfiles_riesgo (organizacion_id) WHERE estado = 'APROBADO';
CREATE UNIQUE INDEX ux_perfiles_riesgo_trabajo ON public.perfiles_riesgo (organizacion_id) WHERE estado IN ('DECLINADO', 'EN_CURSO', 'FINALIZADO');

INSERT INTO public.permisos (codigo, descripcion)
SELECT 'RIESGOS_GESTIONAR', 'Configurar, aprobar y rehacer el perfil de riesgo organizacional y su modelo 5x5'
 WHERE NOT EXISTS (SELECT 1 FROM public.permisos WHERE codigo = 'RIESGOS_GESTIONAR');
-- El permiso NO se concede a ningun rol aqui: en organizaciones nuevas lo recibe el ADMIN (Permisos.CATALOGO); en las existentes, por el mecanismo de
-- «sincronizar permisos nuevos» o por un script acotado como conceder_permisos_correo_f8_admin.sql (techo de privilegios).
