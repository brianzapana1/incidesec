-- V12 perfiles_riesgo (2026-12-03) | UNICA excepcion autorizada a D-DB-58: una tabla nueva para el cuestionario organizacional privado.
-- Sustituye el diseno de V12__perfiles_riesgo_PROPUESTA.sql (2026-11-26): sin permiso nuevo (se reutiliza ORGANIZACION_CONFIGURAR en la aplicacion), sin
-- acoplamiento a modelos_riesgo, con consentimiento versionado, borrador, finalizacion y versiones historicas. NO APLICAR en Incidesec_test ni en ninguna base
-- operativa sin revision del propietario; ensayada solo en bases desechables incidesec_recon_xxxxxxxx.
-- Aditiva: 1 tabla, 0 filas de catalogo, 0 triggers, 0 funciones. No modifica ninguna tabla, restriccion, indice, trigger ni funcion existente.
-- Efecto previsto sobre BD FINAL (49 tablas / 596 columnas / 126 FK / 157 indices / 37 permisos / 33 triggers / 13 funciones):
--   tablas 49 -> 50 | columnas 596 -> 613 (+17) | FK 126 -> 131 (+5) | indices 157 -> 162 (+5) | permisos, triggers y funciones sin cambio.
-- Privacidad: las respuestas, el recorrido exacto y los textos libres viajan JUNTOS en respuestas_cifradas (AES-256-GCM con la clave de credenciales existente;
-- la aplicacion liga el cifrado a organizacion + fila + version). La tabla nunca guarda respuestas en claro. Los metadatos (estado, versiones, fechas, autores)
-- no revelan las respuestas.
-- Requisito de aplicacion operativa: respaldo pg_dump verificado + ensayo con ROLLBACK + autorizacion expresa. Reversa: V12__perfiles_riesgo_ROLLBACK.sql.
SET LOCAL lock_timeout = '10s';

CREATE TABLE public.perfiles_riesgo (
    id uuid DEFAULT gen_random_uuid() NOT NULL,
    organizacion_id uuid NOT NULL,
    version_perfil integer NOT NULL,
    version_banco character varying(40) NOT NULL,
    estado character varying(12) NOT NULL,
    version_consentimiento character varying(40) NOT NULL,
    consentimiento_at timestamp with time zone NOT NULL,
    consentimiento_por uuid NOT NULL,
    respuestas_cifradas bytea,
    clave_version character varying(40),
    creado_at timestamp with time zone DEFAULT now() NOT NULL,
    creado_por uuid NOT NULL,
    actualizado_at timestamp with time zone DEFAULT now() NOT NULL,
    actualizado_por uuid NOT NULL,
    finalizado_at timestamp with time zone,
    finalizado_por uuid,
    reemplazado_at timestamp with time zone,
    CONSTRAINT perfiles_riesgo_pkey PRIMARY KEY (id),
    CONSTRAINT uq_perfiles_riesgo_tenant_id UNIQUE (organizacion_id, id),
    CONSTRAINT uq_perfiles_riesgo_version UNIQUE (organizacion_id, version_perfil),
    CONSTRAINT perfiles_riesgo_estado_check CHECK (estado IN ('EN_CURSO', 'FINALIZADO', 'REEMPLAZADO')),
    CONSTRAINT perfiles_riesgo_version_check CHECK (version_perfil > 0),
    CONSTRAINT perfiles_riesgo_banco_check CHECK (btrim(version_banco) <> ''),
    CONSTRAINT perfiles_riesgo_consentimiento_check CHECK (btrim(version_consentimiento) <> ''),
    CONSTRAINT perfiles_riesgo_tamano_check CHECK (respuestas_cifradas IS NULL OR octet_length(respuestas_cifradas) BETWEEN 29 AND 262144), -- 1 version + 12 nonce + 16 etiqueta como minimo
    CONSTRAINT perfiles_riesgo_cifrado_check CHECK ((respuestas_cifradas IS NULL) = (clave_version IS NULL)),
    CONSTRAINT perfiles_riesgo_finalizacion_par_check CHECK ((finalizado_at IS NULL) = (finalizado_por IS NULL)),
    CONSTRAINT perfiles_riesgo_en_curso_check CHECK (estado <> 'EN_CURSO' OR finalizado_at IS NULL),
    CONSTRAINT perfiles_riesgo_cerrado_check CHECK (estado = 'EN_CURSO' OR (respuestas_cifradas IS NOT NULL AND finalizado_at IS NOT NULL)),
    CONSTRAINT perfiles_riesgo_reemplazo_check CHECK ((estado = 'REEMPLAZADO') = (reemplazado_at IS NOT NULL))
);

ALTER TABLE ONLY public.perfiles_riesgo ADD CONSTRAINT perfiles_riesgo_organizacion_id_fkey
    FOREIGN KEY (organizacion_id) REFERENCES public.organizaciones(id) ON DELETE RESTRICT;
ALTER TABLE ONLY public.perfiles_riesgo ADD CONSTRAINT perfiles_riesgo_organizacion_id_creado_por_fkey
    FOREIGN KEY (organizacion_id, creado_por) REFERENCES public.usuarios(organizacion_id, id) ON DELETE RESTRICT;
ALTER TABLE ONLY public.perfiles_riesgo ADD CONSTRAINT perfiles_riesgo_organizacion_id_consentimiento_por_fkey
    FOREIGN KEY (organizacion_id, consentimiento_por) REFERENCES public.usuarios(organizacion_id, id) ON DELETE RESTRICT;
ALTER TABLE ONLY public.perfiles_riesgo ADD CONSTRAINT perfiles_riesgo_organizacion_id_actualizado_por_fkey
    FOREIGN KEY (organizacion_id, actualizado_por) REFERENCES public.usuarios(organizacion_id, id) ON DELETE RESTRICT;
ALTER TABLE ONLY public.perfiles_riesgo ADD CONSTRAINT perfiles_riesgo_organizacion_id_finalizado_por_fkey
    FOREIGN KEY (organizacion_id, finalizado_por) REFERENCES public.usuarios(organizacion_id, id) ON DELETE RESTRICT;

-- Como maximo UN perfil vigente (FINALIZADO) y UN borrador (EN_CURSO) por organizacion; los REEMPLAZADO son el historico y no tienen limite.
CREATE UNIQUE INDEX ux_perfiles_riesgo_vigente ON public.perfiles_riesgo (organizacion_id) WHERE estado = 'FINALIZADO';
CREATE UNIQUE INDEX ux_perfiles_riesgo_borrador ON public.perfiles_riesgo (organizacion_id) WHERE estado = 'EN_CURSO';
