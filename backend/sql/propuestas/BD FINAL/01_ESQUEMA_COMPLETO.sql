-- =====================================================================================================================
-- IncideSec - BD FINAL - 01_ESQUEMA_COMPLETO.sql - Esquema fisico OFICIAL (49 tablas; incluye V1 a V10) para una base NUEVA.
-- Origen: pg_dump 18.3 --schema-only --no-owner --no-privileges -n public de Incidesec_test tras aplicar V10
-- (2026-11-25, solo lectura). Sustituye a ejecutar V1..V10 por separado.
-- Catalogo esperado (verificado al final): 49 tablas / 596 columnas / 49 PK / 126 FK / 157 indices / 33 triggers / 13 funciones.
-- Requisitos: PostgreSQL 18 (generado y probado en 18.3); solo plpgsql; gen_random_uuid() nativo (sin pgcrypto).
-- Uso: psql -X -v ON_ERROR_STOP=1 -d <base_nueva> -f 01_ESQUEMA_COMPLETO.sql   (una sola transaccion: si falla, no deja nada)
-- Guardas: aborta en Incidesec_test e incidesec_dev, y en CUALQUIER base cuyo esquema public ya tenga tablas (p. ej. un staging existente).
-- Privilegios: no crea roles ni GRANT (ver 03_DOCUMENTACION_BASE_DE_DATOS.md: rol de aplicacion con privilegios minimos).
-- =====================================================================================================================
\set ON_ERROR_STOP on
BEGIN;
DO $$
BEGIN
    IF current_database() IN ('Incidesec_test', 'incidesec_dev') THEN
        RAISE EXCEPTION 'Base % protegida: este script solo se aplica a una base nueva.', current_database();
    END IF;
    IF EXISTS (SELECT 1 FROM pg_class WHERE relnamespace = 'public'::regnamespace AND relkind IN ('r','p')) THEN
        RAISE EXCEPTION 'El esquema public de % ya tiene tablas: no se aplica sobre una base existente.', current_database();
    END IF;
END
$$;
--
-- PostgreSQL database dump
--


-- Dumped from database version 18.3
-- Dumped by pg_dump version 18.3

SET statement_timeout = 0;
SET lock_timeout = 0;
SET idle_in_transaction_session_timeout = 0;
SET transaction_timeout = 0;
SET client_encoding = 'UTF8';
SET standard_conforming_strings = on;
SELECT pg_catalog.set_config('search_path', '', false);
SET check_function_bodies = false;
SET xmloption = content;
SET client_min_messages = warning;
SET row_security = off;

--
-- Name: public; Type: SCHEMA; Schema: -; Owner: -
--



--
-- Name: SCHEMA public; Type: COMMENT; Schema: -; Owner: -
--



--
-- Name: fn_actualizar_updated_at(); Type: FUNCTION; Schema: public; Owner: -
--

CREATE FUNCTION public.fn_actualizar_updated_at() RETURNS trigger
    LANGUAGE plpgsql
    AS $$
BEGIN
    NEW.updated_at := now();
    RETURN NEW;
END;
$$;


--
-- Name: fn_auditar_decision_ia(); Type: FUNCTION; Schema: public; Owner: -
--

CREATE FUNCTION public.fn_auditar_decision_ia() RETURNS trigger
    LANGUAGE plpgsql
    AS $$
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
$$;


--
-- Name: fn_controlar_resolucion_ia(); Type: FUNCTION; Schema: public; Owner: -
--

CREATE FUNCTION public.fn_controlar_resolucion_ia() RETURNS trigger
    LANGUAGE plpgsql
    AS $$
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
$$;


--
-- Name: fn_impedir_modificacion_historial(); Type: FUNCTION; Schema: public; Owner: -
--

CREATE FUNCTION public.fn_impedir_modificacion_historial() RETURNS trigger
    LANGUAGE plpgsql
    AS $$
BEGIN
    RAISE EXCEPTION 'La tabla % conserva registros historicos: no se permite %', TG_TABLE_NAME, TG_OP;
END;
$$;


--
-- Name: fn_proteger_agente_wazuh(); Type: FUNCTION; Schema: public; Owner: -
--

CREATE FUNCTION public.fn_proteger_agente_wazuh() RETURNS trigger
    LANGUAGE plpgsql
    AS $$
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
$$;


--
-- Name: fn_proteger_credencial_saliente(); Type: FUNCTION; Schema: public; Owner: -
--

CREATE FUNCTION public.fn_proteger_credencial_saliente() RETURNS trigger
    LANGUAGE plpgsql
    AS $$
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
$$;


--
-- Name: fn_proteger_evidencia_orden_correo(); Type: FUNCTION; Schema: public; Owner: -
--

CREATE FUNCTION public.fn_proteger_evidencia_orden_correo() RETURNS trigger
    LANGUAGE plpgsql
    AS $$
BEGIN
  IF NEW.aprobacion IS DISTINCT FROM OLD.aprobacion OR NEW.solicitada_por IS DISTINCT FROM OLD.solicitada_por
     OR (OLD.decidida_por IS NOT NULL AND NEW.decidida_por IS DISTINCT FROM OLD.decidida_por) THEN
    RAISE EXCEPTION 'ordenes_correo: la aprobacion, quien solicito y quien decidio no se modifican';
  END IF;
  RETURN NEW;
END
$$;


--
-- Name: fn_proteger_ultimo_superadmin(); Type: FUNCTION; Schema: public; Owner: -
--

CREATE FUNCTION public.fn_proteger_ultimo_superadmin() RETURNS trigger
    LANGUAGE plpgsql
    AS $$
BEGIN
    IF TG_OP = 'DELETE' THEN
        RAISE EXCEPTION 'administradores_plataforma no admite DELETE: suspenda la cuenta';
    END IF;
    -- Serializa suspensiones concurrentes: sin el bloqueo, dos transacciones veian cada una "otro activo" y ambas pasaban.
    IF OLD.estado = 'ACTIVO' AND NEW.estado <> 'ACTIVO' THEN
        PERFORM pg_advisory_xact_lock(hashtext('incidesec_ultimo_superadmin'));
    END IF;
    IF OLD.estado = 'ACTIVO' AND NEW.estado <> 'ACTIVO'
       AND (SELECT count(*) FROM administradores_plataforma WHERE estado = 'ACTIVO' AND id <> OLD.id) = 0 THEN
        RAISE EXCEPTION 'No se puede suspender al ultimo administrador de plataforma activo';
    END IF;
    RETURN NEW;
END;
$$;


--
-- Name: fn_proteger_veredicto_correo(); Type: FUNCTION; Schema: public; Owner: -
--

CREATE FUNCTION public.fn_proteger_veredicto_correo() RETURNS trigger
    LANGUAGE plpgsql
    AS $$
BEGIN
  IF OLD.veredicto IS NOT NULL AND (NEW.veredicto IS DISTINCT FROM OLD.veredicto OR NEW.categoria IS DISTINCT FROM OLD.categoria
      OR NEW.sha256 IS DISTINCT FROM OLD.sha256 OR NEW.smtp_queue_id IS DISTINCT FROM OLD.smtp_queue_id) THEN
    RAISE EXCEPTION 'evaluaciones_correo: el veredicto % ya decidido no se modifica', OLD.veredicto;
  END IF;
  IF NEW.sha256 IS DISTINCT FROM OLD.sha256 OR NEW.smtp_queue_id IS DISTINCT FROM OLD.smtp_queue_id OR NEW.fuente_id IS DISTINCT FROM OLD.fuente_id
      OR NEW.organizacion_id IS DISTINCT FROM OLD.organizacion_id THEN
    RAISE EXCEPTION 'evaluaciones_correo: la identidad del mensaje no se modifica';
  END IF;
  RETURN NEW;
END
$$;


--
-- Name: fn_validar_agente_wazuh(); Type: FUNCTION; Schema: public; Owner: -
--

CREATE FUNCTION public.fn_validar_agente_wazuh() RETURNS trigger
    LANGUAGE plpgsql
    AS $$
DECLARE
    v_tipo VARCHAR(15);
BEGIN
    SELECT tipo INTO v_tipo FROM fuentes_integracion WHERE organizacion_id = NEW.organizacion_id AND id = NEW.fuente_id;
    IF v_tipo IS DISTINCT FROM 'WAZUH' THEN
        RAISE EXCEPTION 'Un agente Wazuh requiere una fuente de tipo WAZUH (fuente % es %)', NEW.fuente_id, v_tipo;
    END IF;
    RETURN NEW;
END;
$$;


--
-- Name: fn_validar_credencial_saliente(); Type: FUNCTION; Schema: public; Owner: -
--

CREATE FUNCTION public.fn_validar_credencial_saliente() RETURNS trigger
    LANGUAGE plpgsql
    AS $$
DECLARE
    v_tipo VARCHAR(15);
BEGIN
    SELECT tipo INTO v_tipo FROM fuentes_integracion WHERE organizacion_id = NEW.organizacion_id AND id = NEW.fuente_id AND deleted_at IS NULL;
    IF v_tipo IS DISTINCT FROM 'WAZUH' THEN
        RAISE EXCEPTION 'Una credencial saliente requiere una fuente WAZUH (fuente % es %)', NEW.fuente_id, v_tipo;
    END IF;
    RETURN NEW;
END;
$$;


--
-- Name: fn_validar_extension_senal(); Type: FUNCTION; Schema: public; Owner: -
--

CREATE FUNCTION public.fn_validar_extension_senal() RETURNS trigger
    LANGUAGE plpgsql
    AS $$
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
$$;


--
-- Name: fn_validar_fuente_politica(); Type: FUNCTION; Schema: public; Owner: -
--

CREATE FUNCTION public.fn_validar_fuente_politica() RETURNS trigger
    LANGUAGE plpgsql
    AS $$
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
$$;


SET default_tablespace = '';

SET default_table_access_method = heap;

--
-- Name: acciones_seguimiento; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.acciones_seguimiento (
    id uuid DEFAULT gen_random_uuid() NOT NULL,
    organizacion_id uuid NOT NULL,
    incidente_id uuid NOT NULL,
    actor_id uuid NOT NULL,
    accion character varying(80) NOT NULL,
    detalle text,
    estado_anterior character varying(30),
    estado_nuevo character varying(30),
    creada_at timestamp with time zone DEFAULT now() NOT NULL,
    CONSTRAINT acciones_seguimiento_accion_check CHECK ((btrim((accion)::text) <> ''::text))
);


--
-- Name: activos; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.activos (
    id uuid DEFAULT gen_random_uuid() NOT NULL,
    organizacion_id uuid NOT NULL,
    nombre character varying(160) NOT NULL,
    tipo character varying(60) NOT NULL,
    ip inet,
    wazuh_agent_id character varying(100),
    created_at timestamp with time zone DEFAULT now() NOT NULL,
    updated_at timestamp with time zone DEFAULT now() NOT NULL,
    deleted_at timestamp with time zone,
    CONSTRAINT activos_nombre_check CHECK ((btrim((nombre)::text) <> ''::text))
);


--
-- Name: adjuntos_correo; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.adjuntos_correo (
    id uuid DEFAULT gen_random_uuid() NOT NULL,
    organizacion_id uuid NOT NULL,
    senal_id uuid NOT NULL,
    nombre_original character varying(255),
    mime character varying(120),
    tamano_bytes bigint,
    sha256 character(64),
    nombre_normalizado character varying(255),
    ruta_privada text,
    analisis jsonb DEFAULT '{}'::jsonb NOT NULL,
    detectado_at timestamp with time zone DEFAULT now() NOT NULL,
    CONSTRAINT adjuntos_correo_analisis_check CHECK ((jsonb_typeof(analisis) = 'object'::text)),
    CONSTRAINT adjuntos_correo_ruta_privada_check CHECK (((ruta_privada IS NULL) OR (btrim(ruta_privada) <> ''::text))),
    CONSTRAINT adjuntos_correo_sha256_check CHECK (((sha256 IS NULL) OR (sha256 ~ '^[0-9a-fA-F]{64}$'::text))),
    CONSTRAINT adjuntos_correo_tamano_bytes_check CHECK (((tamano_bytes IS NULL) OR (tamano_bytes >= 0)))
);


--
-- Name: administradores_plataforma; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.administradores_plataforma (
    id uuid DEFAULT gen_random_uuid() NOT NULL,
    correo character varying(320) NOT NULL,
    nombre character varying(160) NOT NULL,
    password_hash character varying(255) NOT NULL,
    totp_secreto_cifrado text,
    totp_confirmado_at timestamp with time zone,
    totp_ultimo_paso bigint DEFAULT 0 NOT NULL,
    estado character varying(15) DEFAULT 'PENDIENTE_MFA'::character varying NOT NULL,
    cambio_password_requerido boolean DEFAULT true NOT NULL,
    creado_por uuid,
    created_at timestamp with time zone DEFAULT now() NOT NULL,
    updated_at timestamp with time zone DEFAULT now() NOT NULL,
    version integer DEFAULT 0 NOT NULL,
    CONSTRAINT administradores_plataforma_check CHECK ((((estado)::text <> 'ACTIVO'::text) OR ((totp_secreto_cifrado IS NOT NULL) AND (totp_confirmado_at IS NOT NULL)))),
    CONSTRAINT administradores_plataforma_correo_check CHECK ((btrim((correo)::text) <> ''::text)),
    CONSTRAINT administradores_plataforma_estado_check CHECK (((estado)::text = ANY ((ARRAY['PENDIENTE_MFA'::character varying, 'ACTIVO'::character varying, 'SUSPENDIDO'::character varying])::text[]))),
    CONSTRAINT administradores_plataforma_nombre_check CHECK ((btrim((nombre)::text) <> ''::text)),
    CONSTRAINT administradores_plataforma_password_hash_check CHECK ((btrim((password_hash)::text) <> ''::text)),
    CONSTRAINT administradores_plataforma_version_check CHECK ((version >= 0))
);


--
-- Name: agentes_wazuh; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.agentes_wazuh (
    id uuid DEFAULT gen_random_uuid() NOT NULL,
    organizacion_id uuid NOT NULL,
    fuente_id uuid NOT NULL,
    activo_id uuid,
    wazuh_agent_id character varying(100),
    nombre_equipo character varying(200) NOT NULL,
    estado_vinculacion character varying(12) DEFAULT 'SOLICITADO'::character varying NOT NULL,
    estado_conexion character varying(15) DEFAULT 'DESCONOCIDO'::character varying NOT NULL,
    solicitado_por uuid NOT NULL,
    solicitado_at timestamp with time zone DEFAULT now() NOT NULL,
    aprobado_por uuid,
    aprobado_at timestamp with time zone,
    ultima_conexion_at timestamp with time zone,
    revocado_por uuid,
    revocado_at timestamp with time zone,
    motivo_revocacion text,
    created_at timestamp with time zone DEFAULT now() NOT NULL,
    updated_at timestamp with time zone DEFAULT now() NOT NULL,
    version integer DEFAULT 0 NOT NULL,
    CONSTRAINT agentes_wazuh_check CHECK ((((estado_vinculacion)::text <> 'SOLICITADO'::text) OR ((aprobado_por IS NULL) AND (aprobado_at IS NULL) AND (revocado_por IS NULL) AND (revocado_at IS NULL)))),
    CONSTRAINT agentes_wazuh_check1 CHECK ((((estado_vinculacion)::text <> 'APROBADO'::text) OR ((wazuh_agent_id IS NOT NULL) AND (aprobado_por IS NOT NULL) AND (aprobado_at IS NOT NULL) AND (revocado_por IS NULL) AND (revocado_at IS NULL)))),
    CONSTRAINT agentes_wazuh_check2 CHECK ((((estado_vinculacion)::text <> 'RECHAZADO'::text) OR ((aprobado_por IS NULL) AND (aprobado_at IS NULL) AND (revocado_por IS NOT NULL) AND (revocado_at IS NOT NULL) AND (btrim(COALESCE(motivo_revocacion, ''::text)) <> ''::text)))),
    CONSTRAINT agentes_wazuh_check3 CHECK ((((estado_vinculacion)::text <> 'REVOCADO'::text) OR ((aprobado_por IS NOT NULL) AND (aprobado_at IS NOT NULL) AND (revocado_por IS NOT NULL) AND (revocado_at IS NOT NULL) AND (btrim(COALESCE(motivo_revocacion, ''::text)) <> ''::text)))),
    CONSTRAINT agentes_wazuh_check4 CHECK (((revocado_at IS NULL) OR (revocado_at >= solicitado_at))),
    CONSTRAINT agentes_wazuh_check5 CHECK (((aprobado_at IS NULL) OR (aprobado_at >= solicitado_at))),
    CONSTRAINT agentes_wazuh_check6 CHECK ((((estado_conexion)::text <> ALL ((ARRAY['CONECTADO'::character varying, 'DESCONECTADO'::character varying])::text[])) OR (ultima_conexion_at IS NOT NULL))),
    CONSTRAINT agentes_wazuh_estado_conexion_check CHECK (((estado_conexion)::text = ANY ((ARRAY['DESCONOCIDO'::character varying, 'NUNCA_CONECTADO'::character varying, 'CONECTADO'::character varying, 'DESCONECTADO'::character varying])::text[]))),
    CONSTRAINT agentes_wazuh_estado_vinculacion_check CHECK (((estado_vinculacion)::text = ANY ((ARRAY['SOLICITADO'::character varying, 'APROBADO'::character varying, 'RECHAZADO'::character varying, 'REVOCADO'::character varying])::text[]))),
    CONSTRAINT agentes_wazuh_nombre_equipo_check CHECK ((btrim((nombre_equipo)::text) <> ''::text)),
    CONSTRAINT agentes_wazuh_version_check CHECK ((version >= 0)),
    CONSTRAINT agentes_wazuh_wazuh_agent_id_check CHECK (((wazuh_agent_id IS NULL) OR ((wazuh_agent_id)::text ~ '^[A-Za-z0-9._-]{1,100}$'::text)))
);


--
-- Name: categorias_incidente; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.categorias_incidente (
    id uuid DEFAULT gen_random_uuid() NOT NULL,
    organizacion_id uuid NOT NULL,
    codigo character varying(60) NOT NULL,
    nombre character varying(120) NOT NULL,
    deleted_at timestamp with time zone,
    CONSTRAINT categorias_incidente_codigo_check CHECK ((btrim((codigo)::text) <> ''::text)),
    CONSTRAINT categorias_incidente_nombre_check CHECK ((btrim((nombre)::text) <> ''::text))
);


--
-- Name: codigos_recuperacion_mfa; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.codigos_recuperacion_mfa (
    id uuid DEFAULT gen_random_uuid() NOT NULL,
    organizacion_id uuid NOT NULL,
    usuario_id uuid NOT NULL,
    factor_id uuid NOT NULL,
    codigo_hash character varying(255) NOT NULL,
    creado_at timestamp with time zone DEFAULT now() NOT NULL,
    usado_at timestamp with time zone,
    revocado_at timestamp with time zone,
    CONSTRAINT ck_recuperacion_mfa_revocado CHECK (((revocado_at IS NULL) OR (revocado_at >= creado_at))),
    CONSTRAINT ck_recuperacion_mfa_usado CHECK (((usado_at IS NULL) OR (usado_at >= creado_at))),
    CONSTRAINT codigos_recuperacion_mfa_codigo_hash_check CHECK ((btrim((codigo_hash)::text) <> ''::text))
);


--
-- Name: configuracion_organizacion; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.configuracion_organizacion (
    organizacion_id uuid NOT NULL,
    nombre_visible character varying(160),
    modelo_riesgo_predeterminado_id uuid,
    color_primario character(7) DEFAULT '#1769E0'::bpchar NOT NULL,
    color_secundario character(7) DEFAULT '#0FB5CE'::bpchar NOT NULL,
    modo_interfaz character varying(8) DEFAULT 'CLARO'::character varying NOT NULL,
    logo_ruta_privada text,
    logo_mime character varying(120),
    logo_sha256 character(64),
    idioma character varying(15) DEFAULT 'es-BO'::character varying NOT NULL,
    zona_horaria character varying(80) DEFAULT 'America/La_Paz'::character varying NOT NULL,
    preferencias jsonb DEFAULT '{}'::jsonb NOT NULL,
    updated_at timestamp with time zone DEFAULT now() NOT NULL,
    actualizada_por uuid,
    liberacion_correo character varying(10) DEFAULT 'DOBLE'::character varying NOT NULL,
    liberacion_directa_max_puntuacion numeric(6,2),
    CONSTRAINT configuracion_organizacion_color_primario_check CHECK ((color_primario ~ '^#[0-9a-fA-F]{6}$'::text)),
    CONSTRAINT configuracion_organizacion_color_secundario_check CHECK ((color_secundario ~ '^#[0-9a-fA-F]{6}$'::text)),
    CONSTRAINT configuracion_organizacion_liberacion_correo_check CHECK (((liberacion_correo)::text = ANY ((ARRAY['DOBLE'::character varying, 'DIRECTA'::character varying])::text[]))),
    CONSTRAINT configuracion_organizacion_liberacion_directa_max_puntuac_check CHECK (((liberacion_directa_max_puntuacion IS NULL) OR (liberacion_directa_max_puntuacion >= (0)::numeric))),
    CONSTRAINT configuracion_organizacion_logo_ruta_privada_check CHECK (((logo_ruta_privada IS NULL) OR (btrim(logo_ruta_privada) <> ''::text))),
    CONSTRAINT configuracion_organizacion_logo_sha256_check CHECK (((logo_sha256 IS NULL) OR (logo_sha256 ~ '^[0-9a-fA-F]{64}$'::text))),
    CONSTRAINT configuracion_organizacion_modo_interfaz_check CHECK (((modo_interfaz)::text = ANY ((ARRAY['CLARO'::character varying, 'OSCURO'::character varying, 'SISTEMA'::character varying])::text[]))),
    CONSTRAINT configuracion_organizacion_preferencias_check CHECK ((jsonb_typeof(preferencias) = 'object'::text))
);


--
-- Name: TABLE configuracion_organizacion; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON TABLE public.configuracion_organizacion IS 'Colores, logo y preferencias de UI por tenant.';


--
-- Name: conjuntos_datos_ia; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.conjuntos_datos_ia (
    id uuid DEFAULT gen_random_uuid() NOT NULL,
    organizacion_id uuid NOT NULL,
    codigo character varying(90) NOT NULL,
    version_dataset character varying(50) NOT NULL,
    proposito character varying(20) NOT NULL,
    descripcion text,
    procedencia text NOT NULL,
    licencia character varying(200),
    metodo_etiquetado text,
    etiquetas jsonb DEFAULT '[]'::jsonb NOT NULL,
    particiones jsonb DEFAULT '{}'::jsonb NOT NULL,
    total_registros integer NOT NULL,
    anonimizado boolean DEFAULT false NOT NULL,
    ruta_artefacto_privada text NOT NULL,
    sha256 character(64) NOT NULL,
    created_at timestamp with time zone DEFAULT now() NOT NULL,
    CONSTRAINT conjuntos_datos_ia_codigo_check CHECK ((btrim((codigo)::text) <> ''::text)),
    CONSTRAINT conjuntos_datos_ia_etiquetas_check CHECK ((jsonb_typeof(etiquetas) = 'array'::text)),
    CONSTRAINT conjuntos_datos_ia_particiones_check CHECK ((jsonb_typeof(particiones) = 'object'::text)),
    CONSTRAINT conjuntos_datos_ia_procedencia_check CHECK ((btrim(procedencia) <> ''::text)),
    CONSTRAINT conjuntos_datos_ia_proposito_check CHECK (((proposito)::text = ANY ((ARRAY['CLASIFICACION'::character varying, 'RECUPERACION'::character varying, 'RESUMEN'::character varying, 'ASISTENTE'::character varying])::text[]))),
    CONSTRAINT conjuntos_datos_ia_ruta_artefacto_privada_check CHECK ((btrim(ruta_artefacto_privada) <> ''::text)),
    CONSTRAINT conjuntos_datos_ia_sha256_check CHECK ((sha256 ~ '^[0-9a-fA-F]{64}$'::text)),
    CONSTRAINT conjuntos_datos_ia_total_registros_check CHECK ((total_registros >= 0))
);


--
-- Name: conversaciones_ia; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.conversaciones_ia (
    id uuid DEFAULT gen_random_uuid() NOT NULL,
    organizacion_id uuid NOT NULL,
    usuario_id uuid NOT NULL,
    titulo character varying(160),
    estado character varying(12) DEFAULT 'ACTIVA'::character varying NOT NULL,
    contexto_autorizado jsonb DEFAULT '{}'::jsonb NOT NULL,
    created_at timestamp with time zone DEFAULT now() NOT NULL,
    updated_at timestamp with time zone DEFAULT now() NOT NULL,
    cerrada_at timestamp with time zone,
    deleted_at timestamp with time zone,
    CONSTRAINT conversaciones_ia_contexto_autorizado_check CHECK ((jsonb_typeof(contexto_autorizado) = 'object'::text)),
    CONSTRAINT conversaciones_ia_estado_check CHECK (((estado)::text = ANY ((ARRAY['ACTIVA'::character varying, 'CERRADA'::character varying, 'ARCHIVADA'::character varying])::text[])))
);


--
-- Name: credenciales_fuente; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.credenciales_fuente (
    id uuid DEFAULT gen_random_uuid() NOT NULL,
    organizacion_id uuid NOT NULL,
    fuente_id uuid NOT NULL,
    identificador_publico character varying(32) NOT NULL,
    secreto_hash character(64) NOT NULL,
    estado character varying(10) DEFAULT 'ACTIVA'::character varying NOT NULL,
    creada_at timestamp with time zone DEFAULT now() NOT NULL,
    creada_por uuid NOT NULL,
    expira_at timestamp with time zone,
    revocada_at timestamp with time zone,
    revocada_por uuid,
    ultimo_uso_at timestamp with time zone,
    ambito character varying(12) DEFAULT 'INGESTA'::character varying NOT NULL,
    CONSTRAINT credenciales_fuente_ambito_check CHECK (((ambito)::text = ANY ((ARRAY['INGESTA'::character varying, 'POLITICAS'::character varying, 'ORDENES'::character varying])::text[]))),
    CONSTRAINT credenciales_fuente_check CHECK ((((estado)::text <> 'REVOCADA'::text) OR ((revocada_at IS NOT NULL) AND (revocada_por IS NOT NULL)))),
    CONSTRAINT credenciales_fuente_check1 CHECK ((((estado)::text = 'REVOCADA'::text) OR ((revocada_at IS NULL) AND (revocada_por IS NULL)))),
    CONSTRAINT credenciales_fuente_check2 CHECK (((expira_at IS NULL) OR (expira_at > creada_at))),
    CONSTRAINT credenciales_fuente_estado_check CHECK (((estado)::text = ANY ((ARRAY['ACTIVA'::character varying, 'REVOCADA'::character varying])::text[]))),
    CONSTRAINT credenciales_fuente_identificador_publico_check CHECK (((identificador_publico)::text ~ '^[A-Za-z0-9]{16,32}$'::text)),
    CONSTRAINT credenciales_fuente_secreto_hash_check CHECK ((secreto_hash ~ '^[0-9a-f]{64}$'::text))
);


--
-- Name: credenciales_salientes_fuente; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.credenciales_salientes_fuente (
    id uuid DEFAULT gen_random_uuid() NOT NULL,
    organizacion_id uuid NOT NULL,
    fuente_id uuid NOT NULL,
    proposito character varying(10) NOT NULL,
    usuario character varying(128) NOT NULL,
    secreto_cifrado bytea NOT NULL,
    clave_version character varying(40) NOT NULL,
    estado character varying(10) DEFAULT 'ACTIVA'::character varying NOT NULL,
    creada_por uuid NOT NULL,
    creada_at timestamp with time zone DEFAULT now() NOT NULL,
    ultimo_uso_at timestamp with time zone,
    revocada_por uuid,
    revocada_at timestamp with time zone,
    CONSTRAINT credenciales_salientes_fuente_check CHECK ((((estado)::text <> 'REVOCADA'::text) OR ((revocada_at IS NOT NULL) AND (revocada_por IS NOT NULL)))),
    CONSTRAINT credenciales_salientes_fuente_check1 CHECK ((((estado)::text = 'REVOCADA'::text) OR ((revocada_at IS NULL) AND (revocada_por IS NULL)))),
    CONSTRAINT credenciales_salientes_fuente_clave_version_check CHECK (((clave_version)::text ~ '^v[0-9]+:[0-9a-f]{12}$'::text)),
    CONSTRAINT credenciales_salientes_fuente_estado_check CHECK (((estado)::text = ANY ((ARRAY['ACTIVA'::character varying, 'REVOCADA'::character varying])::text[]))),
    CONSTRAINT credenciales_salientes_fuente_proposito_check CHECK (((proposito)::text = ANY ((ARRAY['INDEXER'::character varying, 'MANAGER'::character varying])::text[]))),
    CONSTRAINT credenciales_salientes_fuente_secreto_cifrado_check CHECK (((octet_length(secreto_cifrado) >= 29) AND (octet_length(secreto_cifrado) <= 2048))),
    CONSTRAINT credenciales_salientes_fuente_usuario_check CHECK (((usuario)::text ~ '^[A-Za-z0-9._@-]{1,128}$'::text))
);


--
-- Name: desafios_verificacion; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.desafios_verificacion (
    id uuid DEFAULT gen_random_uuid() NOT NULL,
    organizacion_id uuid NOT NULL,
    usuario_id uuid NOT NULL,
    factor_id uuid,
    finalidad character varying(24) NOT NULL,
    codigo_hash character varying(255) NOT NULL,
    expira_at timestamp with time zone NOT NULL,
    intentos smallint DEFAULT 0 NOT NULL,
    max_intentos smallint DEFAULT 5 NOT NULL,
    reenvios smallint DEFAULT 0 NOT NULL,
    max_reenvios smallint DEFAULT 3 NOT NULL,
    consumido_at timestamp with time zone,
    invalidado_at timestamp with time zone,
    creado_at timestamp with time zone DEFAULT now() NOT NULL,
    CONSTRAINT ck_desafios_consumido CHECK (((consumido_at IS NULL) OR (consumido_at >= creado_at))),
    CONSTRAINT ck_desafios_fechas CHECK ((expira_at > creado_at)),
    CONSTRAINT ck_desafios_intentos CHECK ((intentos <= max_intentos)),
    CONSTRAINT ck_desafios_invalidado CHECK (((invalidado_at IS NULL) OR (invalidado_at >= creado_at))),
    CONSTRAINT ck_desafios_reenvios CHECK ((reenvios <= max_reenvios)),
    CONSTRAINT desafios_verificacion_codigo_hash_check CHECK ((btrim((codigo_hash)::text) <> ''::text)),
    CONSTRAINT desafios_verificacion_finalidad_check CHECK (((finalidad)::text = ANY ((ARRAY['MFA_LOGIN'::character varying, 'MFA_ALTA'::character varying, 'CAMBIO_PASSWORD'::character varying, 'RECUPERACION'::character varying, 'VERIFICAR_CORREO'::character varying])::text[]))),
    CONSTRAINT desafios_verificacion_intentos_check CHECK ((intentos >= 0)),
    CONSTRAINT desafios_verificacion_max_intentos_check CHECK (((max_intentos >= 1) AND (max_intentos <= 20))),
    CONSTRAINT desafios_verificacion_max_reenvios_check CHECK (((max_reenvios >= 0) AND (max_reenvios <= 10))),
    CONSTRAINT desafios_verificacion_reenvios_check CHECK ((reenvios >= 0))
);


--
-- Name: despliegues_politica_correo; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.despliegues_politica_correo (
    id uuid DEFAULT gen_random_uuid() NOT NULL,
    organizacion_id uuid NOT NULL,
    politica_id uuid NOT NULL,
    solicitado_por uuid NOT NULL,
    tipo character varying(12) NOT NULL,
    ambiente character varying(12) DEFAULT 'LABORATORIO'::character varying NOT NULL,
    estado character varying(15) DEFAULT 'SOLICITADO'::character varying NOT NULL,
    idempotencia_clave character varying(180),
    config_solicitada jsonb DEFAULT '{}'::jsonb NOT NULL,
    respuesta_gateway jsonb DEFAULT '{}'::jsonb NOT NULL,
    hash_config_anterior character(64),
    hash_config_nueva character(64),
    referencia_gateway character varying(255),
    reversa_de_id uuid,
    error_redactado text,
    solicitada_at timestamp with time zone DEFAULT now() NOT NULL,
    finalizada_at timestamp with time zone,
    CONSTRAINT despliegues_politica_correo_ambiente_check CHECK (((ambiente)::text = ANY ((ARRAY['LABORATORIO'::character varying, 'PRODUCCION'::character varying])::text[]))),
    CONSTRAINT despliegues_politica_correo_check CHECK (((finalizada_at IS NULL) OR (finalizada_at >= solicitada_at))),
    CONSTRAINT despliegues_politica_correo_config_solicitada_check CHECK ((jsonb_typeof(config_solicitada) = 'object'::text)),
    CONSTRAINT despliegues_politica_correo_estado_check CHECK (((estado)::text = ANY ((ARRAY['SOLICITADO'::character varying, 'EN_PROCESO'::character varying, 'CONFIRMADO'::character varying, 'FALLIDO'::character varying, 'CANCELADO'::character varying])::text[]))),
    CONSTRAINT despliegues_politica_correo_hash_config_anterior_check CHECK (((hash_config_anterior IS NULL) OR (hash_config_anterior ~ '^[0-9a-fA-F]{64}$'::text))),
    CONSTRAINT despliegues_politica_correo_hash_config_nueva_check CHECK (((hash_config_nueva IS NULL) OR (hash_config_nueva ~ '^[0-9a-fA-F]{64}$'::text))),
    CONSTRAINT despliegues_politica_correo_respuesta_gateway_check CHECK ((jsonb_typeof(respuesta_gateway) = 'object'::text)),
    CONSTRAINT despliegues_politica_correo_tipo_check CHECK (((tipo)::text = ANY ((ARRAY['PROBAR'::character varying, 'PUBLICAR'::character varying, 'DESACTIVAR'::character varying, 'REVERTIR'::character varying])::text[])))
);


--
-- Name: ejecuciones_ingesta; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.ejecuciones_ingesta (
    id uuid DEFAULT gen_random_uuid() NOT NULL,
    organizacion_id uuid NOT NULL,
    fuente_id uuid NOT NULL,
    estado character varying(15) DEFAULT 'INICIADA'::character varying NOT NULL,
    cursor_inicio character varying(512),
    cursor_final character varying(512),
    idempotencia_clave character varying(180),
    correlacion_id uuid DEFAULT gen_random_uuid() NOT NULL,
    intento smallint DEFAULT 1 NOT NULL,
    recibidos integer DEFAULT 0 NOT NULL,
    registrados integer DEFAULT 0 NOT NULL,
    duplicados integer DEFAULT 0 NOT NULL,
    fallidos integer DEFAULT 0 NOT NULL,
    error_resumido text,
    iniciada_at timestamp with time zone DEFAULT now() NOT NULL,
    finalizada_at timestamp with time zone,
    proximo_reintento_at timestamp with time zone,
    CONSTRAINT ejecuciones_ingesta_check CHECK (((finalizada_at IS NULL) OR (finalizada_at >= iniciada_at))),
    CONSTRAINT ejecuciones_ingesta_duplicados_check CHECK ((duplicados >= 0)),
    CONSTRAINT ejecuciones_ingesta_estado_check CHECK (((estado)::text = ANY ((ARRAY['INICIADA'::character varying, 'COMPLETADA'::character varying, 'PARCIAL'::character varying, 'FALLIDA'::character varying])::text[]))),
    CONSTRAINT ejecuciones_ingesta_fallidos_check CHECK ((fallidos >= 0)),
    CONSTRAINT ejecuciones_ingesta_intento_check CHECK (((intento >= 1) AND (intento <= 100))),
    CONSTRAINT ejecuciones_ingesta_recibidos_check CHECK ((recibidos >= 0)),
    CONSTRAINT ejecuciones_ingesta_registrados_check CHECK ((registrados >= 0))
);


--
-- Name: evaluaciones_correo; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.evaluaciones_correo (
    id uuid DEFAULT gen_random_uuid() NOT NULL,
    organizacion_id uuid NOT NULL,
    fuente_id uuid NOT NULL,
    smtp_queue_id character varying(20) NOT NULL,
    sha256 character(64) NOT NULL,
    senal_id uuid,
    entrada jsonb NOT NULL,
    estado character varying(12) DEFAULT 'PENDIENTE'::character varying NOT NULL,
    intentos integer DEFAULT 0 NOT NULL,
    proximo_intento_at timestamp with time zone DEFAULT now() NOT NULL,
    resultado_clasificador jsonb,
    resultado_llm jsonb,
    categoria character varying(16),
    veredicto character varying(22),
    motivos jsonb DEFAULT '[]'::jsonb NOT NULL,
    version_motor character varying(40),
    version_politica character varying(80),
    modelo_validado boolean,
    incidente_id uuid,
    incidente_motivo character varying(60),
    gateway_estado character varying(10) DEFAULT 'NO_APLICA'::character varying NOT NULL,
    gateway_codigo character varying(60),
    tomada_por_credencial uuid,
    tomada_at timestamp with time zone,
    creada_at timestamp with time zone DEFAULT now() NOT NULL,
    decidida_at timestamp with time zone,
    aplicada_at timestamp with time zone,
    CONSTRAINT evaluaciones_correo_categoria_check CHECK (((categoria IS NULL) OR ((categoria)::text = ANY ((ARRAY['LEGITIMO'::character varying, 'SPAM'::character varying, 'PHISHING'::character varying, 'MALWARE_INDICIO'::character varying, 'INCIERTO'::character varying])::text[])))),
    CONSTRAINT evaluaciones_correo_check CHECK ((((estado)::text = 'DECIDIDA'::text) = (veredicto IS NOT NULL))),
    CONSTRAINT evaluaciones_correo_check1 CHECK ((((estado)::text <> 'DECIDIDA'::text) OR ((categoria IS NOT NULL) AND (version_motor IS NOT NULL) AND (decidida_at IS NOT NULL) AND (senal_id IS NOT NULL)))),
    CONSTRAINT evaluaciones_correo_check2 CHECK ((((estado)::text <> 'INCIERTA'::text) OR ((decidida_at IS NOT NULL) AND (version_motor IS NOT NULL)))),
    CONSTRAINT evaluaciones_correo_check3 CHECK (((veredicto IS NULL) OR (((veredicto)::text = ANY ((ARRAY['ENTREGAR'::character varying, 'RETENER_LIBERABLE'::character varying])::text[])) AND ((categoria)::text = 'LEGITIMO'::text)) OR (((veredicto)::text = 'RETENER_NO_LIBERABLE'::text) AND ((categoria)::text = 'SPAM'::text)) OR (((veredicto)::text = 'BLOQUEAR'::text) AND ((categoria)::text = ANY ((ARRAY['PHISHING'::character varying, 'MALWARE_INDICIO'::character varying])::text[]))))),
    CONSTRAINT evaluaciones_correo_check4 CHECK ((((gateway_estado)::text = 'NO_APLICA'::text) OR (veredicto IS NOT NULL))),
    CONSTRAINT evaluaciones_correo_check5 CHECK ((((gateway_estado)::text <> ALL ((ARRAY['EN_PROCESO'::character varying, 'APLICADO'::character varying, 'FALLIDO'::character varying])::text[])) OR ((tomada_at IS NOT NULL) AND (tomada_por_credencial IS NOT NULL)))),
    CONSTRAINT evaluaciones_correo_check6 CHECK ((((gateway_estado)::text <> ALL ((ARRAY['APLICADO'::character varying, 'FALLIDO'::character varying])::text[])) OR ((aplicada_at IS NOT NULL) AND (gateway_codigo IS NOT NULL)))),
    CONSTRAINT evaluaciones_correo_check7 CHECK (((incidente_id IS NULL) OR ((veredicto)::text = 'BLOQUEAR'::text))),
    CONSTRAINT evaluaciones_correo_check8 CHECK (((decidida_at IS NULL) OR (decidida_at >= creada_at))),
    CONSTRAINT evaluaciones_correo_entrada_check CHECK ((jsonb_typeof(entrada) = 'object'::text)),
    CONSTRAINT evaluaciones_correo_estado_check CHECK (((estado)::text = ANY ((ARRAY['PENDIENTE'::character varying, 'EN_PROCESO'::character varying, 'DECIDIDA'::character varying, 'INCIERTA'::character varying])::text[]))),
    CONSTRAINT evaluaciones_correo_gateway_codigo_check CHECK (((gateway_codigo IS NULL) OR ((gateway_codigo)::text ~ '^[A-Z0-9_]{1,60}$'::text))),
    CONSTRAINT evaluaciones_correo_gateway_estado_check CHECK (((gateway_estado)::text = ANY ((ARRAY['NO_APLICA'::character varying, 'PENDIENTE'::character varying, 'EN_PROCESO'::character varying, 'APLICADO'::character varying, 'FALLIDO'::character varying])::text[]))),
    CONSTRAINT evaluaciones_correo_incidente_motivo_check CHECK (((incidente_motivo IS NULL) OR ((incidente_motivo)::text ~ '^[A-Z0-9_]{1,60}$'::text))),
    CONSTRAINT evaluaciones_correo_intentos_check CHECK (((intentos >= 0) AND (intentos <= 100))),
    CONSTRAINT evaluaciones_correo_motivos_check CHECK ((jsonb_typeof(motivos) = 'array'::text)),
    CONSTRAINT evaluaciones_correo_resultado_clasificador_check CHECK (((resultado_clasificador IS NULL) OR (jsonb_typeof(resultado_clasificador) = 'object'::text))),
    CONSTRAINT evaluaciones_correo_resultado_llm_check CHECK (((resultado_llm IS NULL) OR (jsonb_typeof(resultado_llm) = 'object'::text))),
    CONSTRAINT evaluaciones_correo_sha256_check CHECK ((sha256 ~ '^[0-9a-f]{64}$'::text)),
    CONSTRAINT evaluaciones_correo_smtp_queue_id_check CHECK (((smtp_queue_id)::text ~ '^[0-9A-Za-z]{6,20}$'::text)),
    CONSTRAINT evaluaciones_correo_veredicto_check CHECK (((veredicto IS NULL) OR ((veredicto)::text = ANY ((ARRAY['ENTREGAR'::character varying, 'RETENER_LIBERABLE'::character varying, 'RETENER_NO_LIBERABLE'::character varying, 'BLOQUEAR'::character varying])::text[]))))
);


--
-- Name: evaluaciones_ia; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.evaluaciones_ia (
    id uuid DEFAULT gen_random_uuid() NOT NULL,
    organizacion_id uuid NOT NULL,
    modelo_id uuid NOT NULL,
    dataset_id uuid NOT NULL,
    evaluador_id uuid,
    tipo character varying(17) NOT NULL,
    particion_evaluada character varying(30) NOT NULL,
    semilla integer,
    baseline character varying(160),
    metricas jsonb DEFAULT '{}'::jsonb NOT NULL,
    matriz_confusion jsonb,
    parametros_prueba jsonb DEFAULT '{}'::jsonb NOT NULL,
    commit_codigo character varying(80),
    evidencia_ruta_privada text,
    evaluada_at timestamp with time zone DEFAULT now() NOT NULL,
    CONSTRAINT evaluaciones_ia_matriz_confusion_check CHECK (((matriz_confusion IS NULL) OR (jsonb_typeof(matriz_confusion) = 'array'::text))),
    CONSTRAINT evaluaciones_ia_metricas_check CHECK ((jsonb_typeof(metricas) = 'object'::text)),
    CONSTRAINT evaluaciones_ia_parametros_prueba_check CHECK ((jsonb_typeof(parametros_prueba) = 'object'::text)),
    CONSTRAINT evaluaciones_ia_particion_evaluada_check CHECK ((btrim((particion_evaluada)::text) <> ''::text)),
    CONSTRAINT evaluaciones_ia_tipo_check CHECK (((tipo)::text = ANY ((ARRAY['CLASIFICACION'::character varying, 'RECUPERACION'::character varying, 'RESUMEN'::character varying, 'ASISTENTE'::character varying])::text[])))
);


--
-- Name: evaluaciones_riesgo; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.evaluaciones_riesgo (
    id uuid DEFAULT gen_random_uuid() NOT NULL,
    organizacion_id uuid NOT NULL,
    incidente_id uuid NOT NULL,
    modelo_id uuid NOT NULL,
    evaluador_id uuid NOT NULL,
    probabilidad smallint NOT NULL,
    impacto smallint NOT NULL,
    valor smallint NOT NULL,
    nivel character varying(12) NOT NULL,
    justificacion text NOT NULL,
    evaluada_at timestamp with time zone DEFAULT now() NOT NULL,
    CONSTRAINT evaluaciones_riesgo_justificacion_check CHECK ((btrim(justificacion) <> ''::text))
);


--
-- Name: eventos_auditoria; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.eventos_auditoria (
    id uuid DEFAULT gen_random_uuid() NOT NULL,
    organizacion_id uuid NOT NULL,
    actor_id uuid,
    accion character varying(100) NOT NULL,
    entidad character varying(80) NOT NULL,
    entidad_id uuid,
    antes jsonb,
    despues jsonb,
    creado_at timestamp with time zone DEFAULT now() NOT NULL,
    correlacion_id uuid,
    CONSTRAINT eventos_auditoria_accion_check CHECK ((btrim((accion)::text) <> ''::text)),
    CONSTRAINT eventos_auditoria_entidad_check CHECK ((btrim((entidad)::text) <> ''::text))
);


--
-- Name: eventos_plataforma; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.eventos_plataforma (
    id uuid DEFAULT gen_random_uuid() NOT NULL,
    administrador_id uuid,
    accion character varying(80) NOT NULL,
    organizacion_id uuid,
    detalle jsonb DEFAULT '{}'::jsonb NOT NULL,
    creado_at timestamp with time zone DEFAULT now() NOT NULL,
    correlacion_id uuid,
    CONSTRAINT eventos_plataforma_accion_check CHECK ((btrim((accion)::text) <> ''::text)),
    CONSTRAINT eventos_plataforma_detalle_check CHECK ((jsonb_typeof(detalle) = 'object'::text))
);


--
-- Name: evidencias; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.evidencias (
    id uuid DEFAULT gen_random_uuid() NOT NULL,
    organizacion_id uuid NOT NULL,
    incidente_id uuid NOT NULL,
    subida_por uuid NOT NULL,
    nombre_original character varying(255) NOT NULL,
    ruta_privada text NOT NULL,
    mime character varying(120),
    tamano_bytes bigint NOT NULL,
    sha256 character(64) NOT NULL,
    estado character varying(30) DEFAULT 'VIGENTE'::character varying NOT NULL,
    creada_at timestamp with time zone DEFAULT now() NOT NULL,
    retencion_hasta timestamp with time zone,
    CONSTRAINT evidencias_check CHECK (((retencion_hasta IS NULL) OR (retencion_hasta >= creada_at))),
    CONSTRAINT evidencias_estado_check CHECK (((estado)::text = ANY ((ARRAY['VIGENTE'::character varying, 'RETENIDA'::character varying, 'ARCHIVADA'::character varying])::text[]))),
    CONSTRAINT evidencias_ruta_privada_check CHECK ((btrim(ruta_privada) <> ''::text)),
    CONSTRAINT evidencias_sha256_check CHECK ((sha256 ~ '^[0-9a-fA-F]{64}$'::text)),
    CONSTRAINT evidencias_tamano_bytes_check CHECK ((tamano_bytes >= 0))
);


--
-- Name: factores_mfa; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.factores_mfa (
    id uuid DEFAULT gen_random_uuid() NOT NULL,
    organizacion_id uuid NOT NULL,
    usuario_id uuid NOT NULL,
    tipo character varying(12) NOT NULL,
    secreto_cifrado bytea,
    clave_cifrado_version character varying(80),
    estado character varying(12) DEFAULT 'PENDIENTE'::character varying NOT NULL,
    creado_at timestamp with time zone DEFAULT now() NOT NULL,
    confirmado_at timestamp with time zone,
    revocado_at timestamp with time zone,
    ultimo_uso_at timestamp with time zone,
    version integer DEFAULT 0 NOT NULL,
    CONSTRAINT ck_factores_mfa_activo_confirmado CHECK ((((estado)::text <> 'ACTIVO'::text) OR (confirmado_at IS NOT NULL))),
    CONSTRAINT ck_factores_mfa_secreto CHECK (((((tipo)::text = 'TOTP'::text) AND (secreto_cifrado IS NOT NULL) AND (clave_cifrado_version IS NOT NULL)) OR (((tipo)::text = 'CORREO'::text) AND (secreto_cifrado IS NULL) AND (clave_cifrado_version IS NULL)))),
    CONSTRAINT factores_mfa_estado_check CHECK (((estado)::text = ANY ((ARRAY['PENDIENTE'::character varying, 'ACTIVO'::character varying, 'REVOCADO'::character varying])::text[]))),
    CONSTRAINT factores_mfa_tipo_check CHECK (((tipo)::text = ANY ((ARRAY['TOTP'::character varying, 'CORREO'::character varying])::text[]))),
    CONSTRAINT factores_mfa_version_check CHECK ((version >= 0))
);


--
-- Name: fuentes_integracion; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.fuentes_integracion (
    id uuid DEFAULT gen_random_uuid() NOT NULL,
    organizacion_id uuid NOT NULL,
    tipo character varying(15) NOT NULL,
    clave character varying(100) NOT NULL,
    nombre character varying(160) NOT NULL,
    modo character varying(10) NOT NULL,
    endpoint_publico text,
    configuracion_no_secreta jsonb DEFAULT '{}'::jsonb NOT NULL,
    referencia_secreto character varying(250),
    activa boolean DEFAULT false NOT NULL,
    intervalo_segundos integer,
    creada_at timestamp with time zone DEFAULT now() NOT NULL,
    updated_at timestamp with time zone DEFAULT now() NOT NULL,
    deleted_at timestamp with time zone,
    CONSTRAINT fuentes_integracion_clave_check CHECK ((btrim((clave)::text) <> ''::text)),
    CONSTRAINT fuentes_integracion_configuracion_no_secreta_check CHECK ((jsonb_typeof(configuracion_no_secreta) = 'object'::text)),
    CONSTRAINT fuentes_integracion_endpoint_publico_check CHECK (((endpoint_publico IS NULL) OR (btrim(endpoint_publico) <> ''::text))),
    CONSTRAINT fuentes_integracion_intervalo_segundos_check CHECK (((intervalo_segundos IS NULL) OR (intervalo_segundos >= 30))),
    CONSTRAINT fuentes_integracion_modo_check CHECK (((modo)::text = ANY ((ARRAY['PUSH'::character varying, 'PULL'::character varying])::text[]))),
    CONSTRAINT fuentes_integracion_nombre_check CHECK ((btrim((nombre)::text) <> ''::text)),
    CONSTRAINT fuentes_integracion_tipo_check CHECK (((tipo)::text = ANY ((ARRAY['CORREO'::character varying, 'WAZUH'::character varying, 'API'::character varying])::text[])))
);


--
-- Name: historial_contrasenas; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.historial_contrasenas (
    id uuid DEFAULT gen_random_uuid() NOT NULL,
    organizacion_id uuid NOT NULL,
    usuario_id uuid NOT NULL,
    password_hash character varying(255) NOT NULL,
    reemplazada_at timestamp with time zone DEFAULT now() NOT NULL,
    CONSTRAINT historial_contrasenas_password_hash_check CHECK ((btrim((password_hash)::text) <> ''::text))
);


--
-- Name: incidente_senal; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.incidente_senal (
    organizacion_id uuid NOT NULL,
    incidente_id uuid NOT NULL,
    senal_id uuid NOT NULL,
    vinculada_por uuid NOT NULL,
    vinculada_at timestamp with time zone DEFAULT now() NOT NULL,
    motivo text
);


--
-- Name: incidentes; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.incidentes (
    id uuid DEFAULT gen_random_uuid() NOT NULL,
    organizacion_id uuid NOT NULL,
    codigo character varying(45) NOT NULL,
    titulo character varying(250) NOT NULL,
    descripcion text NOT NULL,
    categoria_id uuid,
    activo_principal_id uuid,
    responsable_id uuid,
    creado_por uuid NOT NULL,
    estado character varying(30) DEFAULT 'NUEVO'::character varying NOT NULL,
    abierto_at timestamp with time zone DEFAULT now() NOT NULL,
    cerrado_at timestamp with time zone,
    updated_at timestamp with time zone DEFAULT now() NOT NULL,
    version integer DEFAULT 0 NOT NULL,
    deleted_at timestamp with time zone,
    deleted_by uuid,
    motivo_eliminacion text,
    CONSTRAINT incidentes_check CHECK (((cerrado_at IS NULL) OR (cerrado_at >= abierto_at))),
    CONSTRAINT incidentes_check1 CHECK (((deleted_at IS NULL) OR (btrim(COALESCE(motivo_eliminacion, ''::text)) <> ''::text))),
    CONSTRAINT incidentes_codigo_check CHECK ((btrim((codigo)::text) <> ''::text)),
    CONSTRAINT incidentes_descripcion_check CHECK ((btrim(descripcion) <> ''::text)),
    CONSTRAINT incidentes_estado_check CHECK (((estado)::text = ANY ((ARRAY['NUEVO'::character varying, 'EN_REVISION'::character varying, 'EN_TRATAMIENTO'::character varying, 'CERRADO'::character varying, 'FALSO_POSITIVO'::character varying])::text[]))),
    CONSTRAINT incidentes_titulo_check CHECK ((btrim((titulo)::text) <> ''::text)),
    CONSTRAINT incidentes_version_check CHECK ((version >= 0))
);


--
-- Name: invitaciones_admin; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.invitaciones_admin (
    id uuid DEFAULT gen_random_uuid() NOT NULL,
    organizacion_id uuid NOT NULL,
    usuario_id uuid NOT NULL,
    correo character varying(320) NOT NULL,
    token_hash character(64) NOT NULL,
    estado character varying(10) DEFAULT 'PENDIENTE'::character varying NOT NULL,
    envio_estado character varying(10) DEFAULT 'PENDIENTE'::character varying NOT NULL,
    creada_por uuid,
    creada_at timestamp with time zone DEFAULT now() NOT NULL,
    expira_at timestamp with time zone NOT NULL,
    usada_at timestamp with time zone,
    CONSTRAINT invitaciones_admin_check CHECK ((expira_at > creada_at)),
    CONSTRAINT invitaciones_admin_check1 CHECK ((((estado)::text <> 'USADA'::text) OR (usada_at IS NOT NULL))),
    CONSTRAINT invitaciones_admin_correo_check CHECK ((btrim((correo)::text) <> ''::text)),
    CONSTRAINT invitaciones_admin_envio_estado_check CHECK (((envio_estado)::text = ANY ((ARRAY['PENDIENTE'::character varying, 'ENVIADO'::character varying, 'FALLIDO'::character varying])::text[]))),
    CONSTRAINT invitaciones_admin_estado_check CHECK (((estado)::text = ANY ((ARRAY['PENDIENTE'::character varying, 'USADA'::character varying, 'REVOCADA'::character varying])::text[]))),
    CONSTRAINT invitaciones_admin_token_hash_check CHECK ((token_hash ~ '^[0-9a-f]{64}$'::text))
);


--
-- Name: matriz_riesgo_celdas; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.matriz_riesgo_celdas (
    modelo_id uuid NOT NULL,
    probabilidad smallint NOT NULL,
    impacto smallint NOT NULL,
    valor smallint NOT NULL,
    nivel character varying(12) NOT NULL,
    prioridad smallint NOT NULL,
    CONSTRAINT matriz_riesgo_celdas_check CHECK ((valor = (probabilidad * impacto))),
    CONSTRAINT matriz_riesgo_celdas_impacto_check CHECK (((impacto >= 1) AND (impacto <= 5))),
    CONSTRAINT matriz_riesgo_celdas_nivel_check CHECK (((nivel)::text = ANY ((ARRAY['BAJO'::character varying, 'MEDIO'::character varying, 'ALTO'::character varying, 'CRITICO'::character varying])::text[]))),
    CONSTRAINT matriz_riesgo_celdas_prioridad_check CHECK (((prioridad >= 1) AND (prioridad <= 4))),
    CONSTRAINT matriz_riesgo_celdas_probabilidad_check CHECK (((probabilidad >= 1) AND (probabilidad <= 5)))
);


--
-- Name: mensajes_ia; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.mensajes_ia (
    id uuid DEFAULT gen_random_uuid() NOT NULL,
    organizacion_id uuid NOT NULL,
    conversacion_id uuid NOT NULL,
    resultado_ia_id uuid,
    rol character varying(12) NOT NULL,
    contenido text NOT NULL,
    referencias jsonb DEFAULT '[]'::jsonb NOT NULL,
    tokens_estimados integer,
    creada_at timestamp with time zone DEFAULT now() NOT NULL,
    oculta_at timestamp with time zone,
    CONSTRAINT mensajes_ia_contenido_check CHECK ((btrim(contenido) <> ''::text)),
    CONSTRAINT mensajes_ia_referencias_check CHECK ((jsonb_typeof(referencias) = 'array'::text)),
    CONSTRAINT mensajes_ia_rol_check CHECK (((rol)::text = ANY ((ARRAY['USUARIO'::character varying, 'ASISTENTE'::character varying, 'HERRAMIENTA'::character varying])::text[]))),
    CONSTRAINT mensajes_ia_tokens_estimados_check CHECK (((tokens_estimados IS NULL) OR (tokens_estimados >= 0)))
);


--
-- Name: modelos_ia; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.modelos_ia (
    id uuid DEFAULT gen_random_uuid() NOT NULL,
    organizacion_id uuid NOT NULL,
    dataset_id uuid,
    codigo character varying(90) NOT NULL,
    version_modelo character varying(50) NOT NULL,
    tipo character varying(17) NOT NULL,
    algoritmo character varying(90) NOT NULL,
    parametros jsonb DEFAULT '{}'::jsonb NOT NULL,
    ruta_artefacto_privada text,
    sha256 character(64),
    proveedor_referencia character varying(160),
    estado character varying(12) DEFAULT 'BORRADOR'::character varying NOT NULL,
    activo boolean DEFAULT false NOT NULL,
    created_at timestamp with time zone DEFAULT now() NOT NULL,
    validado_at timestamp with time zone,
    CONSTRAINT modelos_ia_algoritmo_check CHECK ((btrim((algoritmo)::text) <> ''::text)),
    CONSTRAINT modelos_ia_check CHECK (((NOT activo) OR ((estado)::text = 'VALIDADO'::text))),
    CONSTRAINT modelos_ia_codigo_check CHECK ((btrim((codigo)::text) <> ''::text)),
    CONSTRAINT modelos_ia_estado_check CHECK (((estado)::text = ANY ((ARRAY['BORRADOR'::character varying, 'VALIDADO'::character varying, 'RETIRADO'::character varying])::text[]))),
    CONSTRAINT modelos_ia_parametros_check CHECK ((jsonb_typeof(parametros) = 'object'::text)),
    CONSTRAINT modelos_ia_sha256_check CHECK (((sha256 IS NULL) OR (sha256 ~ '^[0-9a-fA-F]{64}$'::text))),
    CONSTRAINT modelos_ia_tipo_check CHECK (((tipo)::text = ANY ((ARRAY['CLASIFICACION'::character varying, 'RECUPERACION'::character varying, 'RESUMEN'::character varying, 'ASISTENTE'::character varying])::text[])))
);


--
-- Name: modelos_riesgo; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.modelos_riesgo (
    id uuid DEFAULT gen_random_uuid() NOT NULL,
    organizacion_id uuid NOT NULL,
    codigo character varying(60) NOT NULL,
    version_modelo integer NOT NULL,
    descripcion text,
    criterios_probabilidad jsonb DEFAULT '{}'::jsonb NOT NULL,
    criterios_impacto jsonb DEFAULT '{}'::jsonb NOT NULL,
    vigente boolean DEFAULT false NOT NULL,
    vigente_desde timestamp with time zone DEFAULT now() NOT NULL,
    CONSTRAINT modelos_riesgo_criterios_impacto_check CHECK ((jsonb_typeof(criterios_impacto) = 'object'::text)),
    CONSTRAINT modelos_riesgo_criterios_probabilidad_check CHECK ((jsonb_typeof(criterios_probabilidad) = 'object'::text)),
    CONSTRAINT modelos_riesgo_version_modelo_check CHECK ((version_modelo > 0))
);


--
-- Name: notificaciones; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.notificaciones (
    id uuid DEFAULT gen_random_uuid() NOT NULL,
    organizacion_id uuid NOT NULL,
    incidente_id uuid,
    usuario_destino_id uuid,
    tipo character varying(20) NOT NULL,
    canal character varying(12) NOT NULL,
    estado character varying(15) DEFAULT 'PENDIENTE'::character varying NOT NULL,
    idempotencia_clave character varying(180),
    contenido jsonb DEFAULT '{}'::jsonb NOT NULL,
    intentos integer DEFAULT 0 NOT NULL,
    max_intentos integer DEFAULT 5 NOT NULL,
    programada_at timestamp with time zone DEFAULT now() NOT NULL,
    proximo_intento_at timestamp with time zone,
    tomada_por character varying(120),
    tomada_at timestamp with time zone,
    ultimo_error_redactado text,
    enviada_at timestamp with time zone,
    created_at timestamp with time zone DEFAULT now() NOT NULL,
    updated_at timestamp with time zone DEFAULT now() NOT NULL,
    CONSTRAINT notificaciones_canal_check CHECK (((canal)::text = ANY ((ARRAY['IN_APP'::character varying, 'EMAIL'::character varying, 'WEBHOOK'::character varying])::text[]))),
    CONSTRAINT notificaciones_check CHECK ((intentos <= max_intentos)),
    CONSTRAINT notificaciones_check1 CHECK (((enviada_at IS NULL) OR (enviada_at >= created_at))),
    CONSTRAINT notificaciones_contenido_check CHECK ((jsonb_typeof(contenido) = 'object'::text)),
    CONSTRAINT notificaciones_estado_check CHECK (((estado)::text = ANY ((ARRAY['PENDIENTE'::character varying, 'PROCESANDO'::character varying, 'ENVIADA'::character varying, 'FALLIDA'::character varying, 'CANCELADA'::character varying])::text[]))),
    CONSTRAINT notificaciones_intentos_check CHECK ((intentos >= 0)),
    CONSTRAINT notificaciones_max_intentos_check CHECK (((max_intentos >= 1) AND (max_intentos <= 100))),
    CONSTRAINT notificaciones_tipo_check CHECK (((tipo)::text = ANY ((ARRAY['ASIGNACION'::character varying, 'RIESGO'::character varying, 'ESTADO'::character varying, 'RECORDATORIO'::character varying, 'OTRA'::character varying])::text[])))
);


--
-- Name: ordenes_correo; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.ordenes_correo (
    id uuid DEFAULT gen_random_uuid() NOT NULL,
    organizacion_id uuid NOT NULL,
    fuente_id uuid NOT NULL,
    senal_id uuid NOT NULL,
    tipo character varying(10) NOT NULL,
    smtp_queue_id character varying(20) NOT NULL,
    destinatario character varying(320),
    estado character varying(12) DEFAULT 'SOLICITADA'::character varying NOT NULL,
    motivo text NOT NULL,
    solicitada_por uuid NOT NULL,
    solicitada_at timestamp with time zone DEFAULT now() NOT NULL,
    decidida_por uuid,
    decidida_at timestamp with time zone,
    motivo_decision text,
    tomada_por_credencial uuid,
    tomada_at timestamp with time zone,
    resultado_codigo character varying(60),
    finalizada_at timestamp with time zone,
    aprobacion character varying(8) DEFAULT 'DOBLE'::character varying NOT NULL,
    CONSTRAINT ck_ordenes_correo_cuatro_ojos CHECK (((decidida_por IS NULL) OR (decidida_por <> solicitada_por) OR ((aprobacion)::text = 'DIRECTA'::text))),
    CONSTRAINT ck_ordenes_correo_directa CHECK ((((aprobacion)::text <> 'DIRECTA'::text) OR (((tipo)::text = 'LIBERAR'::text) AND ((estado)::text = ANY ((ARRAY['APROBADA'::character varying, 'EN_PROCESO'::character varying, 'EJECUTADA'::character varying, 'FALLIDA'::character varying, 'CANCELADA'::character varying])::text[])) AND (decidida_por = solicitada_por) AND (decidida_at IS NOT NULL)))),
    CONSTRAINT ck_ordenes_correo_liberar_decidida CHECK ((((tipo)::text <> 'LIBERAR'::text) OR ((estado)::text = ANY ((ARRAY['SOLICITADA'::character varying, 'CANCELADA'::character varying])::text[])) OR (decidida_por IS NOT NULL))),
    CONSTRAINT ordenes_correo_aprobacion_check CHECK (((aprobacion)::text = ANY ((ARRAY['DOBLE'::character varying, 'DIRECTA'::character varying])::text[]))),
    CONSTRAINT ordenes_correo_check2 CHECK ((((estado)::text <> ALL ((ARRAY['EN_PROCESO'::character varying, 'EJECUTADA'::character varying, 'FALLIDA'::character varying])::text[])) OR ((tomada_at IS NOT NULL) AND (tomada_por_credencial IS NOT NULL)))),
    CONSTRAINT ordenes_correo_check3 CHECK ((((estado)::text <> ALL ((ARRAY['EJECUTADA'::character varying, 'FALLIDA'::character varying, 'RECHAZADA'::character varying, 'CANCELADA'::character varying])::text[])) OR (finalizada_at IS NOT NULL))),
    CONSTRAINT ordenes_correo_check4 CHECK (((finalizada_at IS NULL) OR (finalizada_at >= solicitada_at))),
    CONSTRAINT ordenes_correo_estado_check CHECK (((estado)::text = ANY ((ARRAY['SOLICITADA'::character varying, 'APROBADA'::character varying, 'EN_PROCESO'::character varying, 'EJECUTADA'::character varying, 'FALLIDA'::character varying, 'RECHAZADA'::character varying, 'CANCELADA'::character varying])::text[]))),
    CONSTRAINT ordenes_correo_motivo_check CHECK (((btrim(motivo) <> ''::text) AND (length(motivo) <= 1000))),
    CONSTRAINT ordenes_correo_motivo_decision_check CHECK (((motivo_decision IS NULL) OR (length(motivo_decision) <= 1000))),
    CONSTRAINT ordenes_correo_resultado_codigo_check CHECK (((resultado_codigo IS NULL) OR ((resultado_codigo)::text ~ '^[A-Za-z0-9_.:/ -]{1,60}$'::text))),
    CONSTRAINT ordenes_correo_smtp_queue_id_check CHECK (((smtp_queue_id)::text ~ '^[0-9A-Za-z]{6,20}$'::text)),
    CONSTRAINT ordenes_correo_tipo_check CHECK (((tipo)::text = ANY ((ARRAY['LIBERAR'::character varying, 'RETENER'::character varying])::text[])))
);


--
-- Name: organizaciones; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.organizaciones (
    id uuid DEFAULT gen_random_uuid() NOT NULL,
    nombre character varying(160) NOT NULL,
    dominio character varying(255),
    activa boolean DEFAULT true NOT NULL,
    created_at timestamp with time zone DEFAULT now() NOT NULL,
    updated_at timestamp with time zone DEFAULT now() NOT NULL,
    deleted_at timestamp with time zone,
    CONSTRAINT organizaciones_nombre_check CHECK ((btrim((nombre)::text) <> ''::text))
);


--
-- Name: permisos; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.permisos (
    id uuid DEFAULT gen_random_uuid() NOT NULL,
    codigo character varying(100) NOT NULL,
    descripcion character varying(300),
    CONSTRAINT permisos_codigo_check CHECK ((btrim((codigo)::text) <> ''::text))
);


--
-- Name: politicas_autenticacion; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.politicas_autenticacion (
    organizacion_id uuid NOT NULL,
    rotacion_habilitada boolean DEFAULT false NOT NULL,
    rotacion_intervalo_valor smallint DEFAULT 90 NOT NULL,
    rotacion_intervalo_unidad character varying(6) DEFAULT 'DIAS'::character varying NOT NULL,
    rotacion_activada_at timestamp with time zone,
    longitud_minima smallint DEFAULT 12 NOT NULL,
    exigir_mayusculas boolean DEFAULT false NOT NULL,
    exigir_minusculas boolean DEFAULT false NOT NULL,
    exigir_numeros boolean DEFAULT false NOT NULL,
    exigir_simbolos boolean DEFAULT false NOT NULL,
    bloquear_reutilizacion boolean DEFAULT false NOT NULL,
    historial_cantidad smallint DEFAULT 3 NOT NULL,
    mfa_obligatorio boolean DEFAULT false NOT NULL,
    totp_permitido boolean DEFAULT false NOT NULL,
    correo_otp_permitido boolean DEFAULT false NOT NULL,
    created_at timestamp with time zone DEFAULT now() NOT NULL,
    updated_at timestamp with time zone DEFAULT now() NOT NULL,
    actualizada_por uuid,
    CONSTRAINT ck_politicas_auth_mfa_posible CHECK (((NOT mfa_obligatorio) OR totp_permitido OR correo_otp_permitido)),
    CONSTRAINT ck_politicas_auth_rotacion_activada CHECK (((NOT rotacion_habilitada) OR (rotacion_activada_at IS NOT NULL))),
    CONSTRAINT politicas_autenticacion_historial_cantidad_check CHECK (((historial_cantidad >= 1) AND (historial_cantidad <= 10))),
    CONSTRAINT politicas_autenticacion_longitud_minima_check CHECK (((longitud_minima >= 12) AND (longitud_minima <= 128))),
    CONSTRAINT politicas_autenticacion_rotacion_intervalo_unidad_check CHECK (((rotacion_intervalo_unidad)::text = ANY ((ARRAY['DIAS'::character varying, 'MESES'::character varying, 'ANIOS'::character varying])::text[]))),
    CONSTRAINT politicas_autenticacion_rotacion_intervalo_valor_check CHECK (((rotacion_intervalo_valor >= 1) AND (rotacion_intervalo_valor <= 3650)))
);


--
-- Name: politicas_correo; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.politicas_correo (
    id uuid DEFAULT gen_random_uuid() NOT NULL,
    organizacion_id uuid NOT NULL,
    fuente_id uuid NOT NULL,
    codigo character varying(80) NOT NULL,
    nombre character varying(160) NOT NULL,
    descripcion text,
    prioridad integer NOT NULL,
    condiciones jsonb DEFAULT '{}'::jsonb NOT NULL,
    accion_deseada character varying(15) NOT NULL,
    crear_alerta_interna boolean DEFAULT false NOT NULL,
    activa_deseada boolean DEFAULT false NOT NULL,
    estado_aplicacion character varying(16) DEFAULT 'BORRADOR'::character varying NOT NULL,
    version_politica integer DEFAULT 1 NOT NULL,
    regla_externa_id character varying(150),
    hash_configuracion character(64),
    creada_por uuid NOT NULL,
    created_at timestamp with time zone DEFAULT now() NOT NULL,
    updated_at timestamp with time zone DEFAULT now() NOT NULL,
    aplicada_confirmada_at timestamp with time zone,
    deleted_at timestamp with time zone,
    CONSTRAINT politicas_correo_accion_deseada_check CHECK (((accion_deseada)::text = ANY ((ARRAY['ENTREGAR'::character varying, 'ADVERTIR'::character varying, 'RETENER'::character varying, 'RECHAZAR'::character varying, 'DIFERIR'::character varying])::text[]))),
    CONSTRAINT politicas_correo_check CHECK ((((estado_aplicacion)::text <> 'APLICADA'::text) OR (aplicada_confirmada_at IS NOT NULL))),
    CONSTRAINT politicas_correo_codigo_check CHECK ((btrim((codigo)::text) <> ''::text)),
    CONSTRAINT politicas_correo_condiciones_check CHECK ((jsonb_typeof(condiciones) = 'object'::text)),
    CONSTRAINT politicas_correo_estado_aplicacion_check CHECK (((estado_aplicacion)::text = ANY ((ARRAY['BORRADOR'::character varying, 'PENDIENTE'::character varying, 'APLICADA'::character varying, 'ERROR'::character varying, 'INACTIVA'::character varying])::text[]))),
    CONSTRAINT politicas_correo_hash_configuracion_check CHECK (((hash_configuracion IS NULL) OR (hash_configuracion ~ '^[0-9a-fA-F]{64}$'::text))),
    CONSTRAINT politicas_correo_nombre_check CHECK ((btrim((nombre)::text) <> ''::text)),
    CONSTRAINT politicas_correo_prioridad_check CHECK (((prioridad >= 1) AND (prioridad <= 100000))),
    CONSTRAINT politicas_correo_version_politica_check CHECK ((version_politica > 0))
);


--
-- Name: TABLE politicas_correo; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON TABLE public.politicas_correo IS 'Políticas documentadas; su vigencia real exige confirmación del gateway.';


--
-- Name: politicas_retencion; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.politicas_retencion (
    id uuid DEFAULT gen_random_uuid() NOT NULL,
    organizacion_id uuid NOT NULL,
    recurso character varying(25) NOT NULL,
    dias_retencion integer NOT NULL,
    accion character varying(14) NOT NULL,
    motivo text,
    activa boolean DEFAULT true NOT NULL,
    creada_por uuid,
    created_at timestamp with time zone DEFAULT now() NOT NULL,
    updated_at timestamp with time zone DEFAULT now() NOT NULL,
    CONSTRAINT politicas_retencion_accion_check CHECK (((accion)::text = ANY ((ARRAY['ARCHIVAR'::character varying, 'ANONIMIZAR'::character varying, 'PURGAR'::character varying])::text[]))),
    CONSTRAINT politicas_retencion_check CHECK ((((recurso)::text <> 'AUDITORIA'::text) OR ((accion)::text <> 'PURGAR'::text))),
    CONSTRAINT politicas_retencion_dias_retencion_check CHECK (((dias_retencion >= 1) AND (dias_retencion <= 36500))),
    CONSTRAINT politicas_retencion_recurso_check CHECK (((recurso)::text = ANY ((ARRAY['INCIDENTES'::character varying, 'SENALES'::character varying, 'EVIDENCIAS'::character varying, 'INGESTAS'::character varying, 'RESULTADOS_IA'::character varying, 'CONVERSACIONES_IA'::character varying, 'AUDITORIA'::character varying])::text[])))
);


--
-- Name: resultados_ia; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.resultados_ia (
    id uuid DEFAULT gen_random_uuid() NOT NULL,
    organizacion_id uuid NOT NULL,
    modelo_id uuid NOT NULL,
    incidente_id uuid,
    senal_id uuid,
    solicitado_por uuid,
    tipo character varying(18) NOT NULL,
    salida jsonb DEFAULT '{}'::jsonb NOT NULL,
    referencias jsonb DEFAULT '[]'::jsonb NOT NULL,
    hash_contexto character(64),
    confianza numeric(7,6),
    metodo_confianza character varying(120),
    decision character varying(12) DEFAULT 'PENDIENTE'::character varying NOT NULL,
    decision_por uuid,
    decision_at timestamp with time zone,
    justificacion_decision text,
    salida_modificada jsonb,
    creada_at timestamp with time zone DEFAULT now() NOT NULL,
    CONSTRAINT resultados_ia_check CHECK (((confianza IS NULL) OR (NULLIF(btrim((metodo_confianza)::text), ''::text) IS NOT NULL))),
    CONSTRAINT resultados_ia_check1 CHECK (((((decision)::text = ANY ((ARRAY['PENDIENTE'::character varying, 'NO_APLICA'::character varying])::text[])) AND (decision_por IS NULL) AND (decision_at IS NULL) AND (salida_modificada IS NULL)) OR (((decision)::text = ANY ((ARRAY['ACEPTADA'::character varying, 'MODIFICADA'::character varying, 'RECHAZADA'::character varying])::text[])) AND (decision_por IS NOT NULL) AND (decision_at IS NOT NULL) AND (decision_at >= creada_at)))),
    CONSTRAINT resultados_ia_check2 CHECK ((((decision)::text <> 'MODIFICADA'::text) OR (salida_modificada IS NOT NULL))),
    CONSTRAINT resultados_ia_check3 CHECK ((((decision)::text <> ALL ((ARRAY['MODIFICADA'::character varying, 'RECHAZADA'::character varying])::text[])) OR (NULLIF(btrim(justificacion_decision), ''::text) IS NOT NULL))),
    CONSTRAINT resultados_ia_confianza_check CHECK (((confianza IS NULL) OR ((confianza >= (0)::numeric) AND (confianza <= (1)::numeric)))),
    CONSTRAINT resultados_ia_decision_check CHECK (((decision)::text = ANY ((ARRAY['PENDIENTE'::character varying, 'ACEPTADA'::character varying, 'MODIFICADA'::character varying, 'RECHAZADA'::character varying, 'NO_APLICA'::character varying])::text[]))),
    CONSTRAINT resultados_ia_hash_contexto_check CHECK (((hash_contexto IS NULL) OR (hash_contexto ~ '^[0-9a-fA-F]{64}$'::text))),
    CONSTRAINT resultados_ia_referencias_check CHECK ((jsonb_typeof(referencias) = 'array'::text)),
    CONSTRAINT resultados_ia_salida_check CHECK ((jsonb_typeof(salida) = 'object'::text)),
    CONSTRAINT resultados_ia_salida_modificada_check CHECK (((salida_modificada IS NULL) OR (jsonb_typeof(salida_modificada) = 'object'::text))),
    CONSTRAINT resultados_ia_tipo_check CHECK (((tipo)::text = ANY ((ARRAY['CLASIFICACION'::character varying, 'RECUPERACION'::character varying, 'RESUMEN'::character varying, 'RECOMENDACION'::character varying, 'RESPUESTA_CHAT'::character varying])::text[])))
);


--
-- Name: TABLE resultados_ia; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON TABLE public.resultados_ia IS 'Salida original inmutable y una decisión humana auditable sobre sugerencias operativas.';


--
-- Name: rol_permisos; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.rol_permisos (
    organizacion_id uuid NOT NULL,
    rol_id uuid NOT NULL,
    permiso_id uuid NOT NULL
);


--
-- Name: roles; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.roles (
    id uuid DEFAULT gen_random_uuid() NOT NULL,
    organizacion_id uuid NOT NULL,
    codigo character varying(60) NOT NULL,
    nombre character varying(100) NOT NULL,
    created_at timestamp with time zone DEFAULT now() NOT NULL,
    updated_at timestamp with time zone DEFAULT now() NOT NULL,
    deleted_at timestamp with time zone,
    CONSTRAINT roles_codigo_check CHECK ((btrim((codigo)::text) <> ''::text)),
    CONSTRAINT roles_nombre_check CHECK ((btrim((nombre)::text) <> ''::text))
);


--
-- Name: senales; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.senales (
    id uuid DEFAULT gen_random_uuid() NOT NULL,
    organizacion_id uuid NOT NULL,
    fuente_tipo character varying(20) NOT NULL,
    fuente_clave character varying(100) DEFAULT 'PRINCIPAL'::character varying NOT NULL,
    identificador_externo character varying(255),
    titulo character varying(250) NOT NULL,
    descripcion text,
    fecha_evento timestamp with time zone NOT NULL,
    recibida_at timestamp with time zone DEFAULT now() NOT NULL,
    severidad_tecnica smallint,
    estado character varying(30) DEFAULT 'PENDIENTE'::character varying NOT NULL,
    hash_origen character(64),
    payload_original jsonb,
    deleted_at timestamp with time zone,
    CONSTRAINT senales_estado_check CHECK (((estado)::text = ANY ((ARRAY['PENDIENTE'::character varying, 'REVISADA'::character varying, 'DESCARTADA'::character varying, 'FALSO_POSITIVO'::character varying, 'ASOCIADA'::character varying])::text[]))),
    CONSTRAINT senales_fuente_tipo_check CHECK (((fuente_tipo)::text = ANY ((ARRAY['CORREO'::character varying, 'WAZUH'::character varying, 'MANUAL'::character varying, 'API'::character varying])::text[]))),
    CONSTRAINT senales_hash_origen_check CHECK (((hash_origen IS NULL) OR (hash_origen ~ '^[0-9a-fA-F]{64}$'::text))),
    CONSTRAINT senales_payload_original_check CHECK (((payload_original IS NULL) OR (jsonb_typeof(payload_original) = 'object'::text))),
    CONSTRAINT senales_severidad_tecnica_check CHECK (((severidad_tecnica IS NULL) OR ((severidad_tecnica >= 0) AND (severidad_tecnica <= 100)))),
    CONSTRAINT senales_titulo_check CHECK ((btrim((titulo)::text) <> ''::text))
);


--
-- Name: senales_correo; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.senales_correo (
    organizacion_id uuid NOT NULL,
    senal_id uuid NOT NULL,
    fuente_id uuid,
    smtp_queue_id character varying(160),
    smtp_sesion_id character varying(160),
    message_id character varying(998),
    remitente character varying(320),
    destinatario character varying(320),
    asunto character varying(998),
    resultado_spf character varying(12),
    resultado_dkim character varying(12),
    resultado_dmarc character varying(12),
    puntuacion_rspamd numeric(9,3),
    simbolos_rspamd jsonb DEFAULT '[]'::jsonb NOT NULL,
    accion_rspamd character varying(80),
    accion_smtp character varying(15) DEFAULT 'DESCONOCIDA'::character varying NOT NULL,
    codigo_respuesta_smtp smallint,
    estado_relay character varying(15) DEFAULT 'NO_APLICA'::character varying NOT NULL,
    motivo_tecnico text,
    referencia_log character varying(500),
    procesada_at timestamp with time zone,
    registrada_at timestamp with time zone DEFAULT now() NOT NULL,
    CONSTRAINT senales_correo_accion_smtp_check CHECK (((accion_smtp)::text = ANY ((ARRAY['ENTREGAR'::character varying, 'ADVERTIR'::character varying, 'RETENER'::character varying, 'RECHAZAR'::character varying, 'DIFERIR'::character varying, 'DESCARTAR'::character varying, 'DESCONOCIDA'::character varying])::text[]))),
    CONSTRAINT senales_correo_check CHECK ((((accion_smtp)::text <> 'RECHAZAR'::text) OR (codigo_respuesta_smtp IS NULL) OR ((codigo_respuesta_smtp >= 500) AND (codigo_respuesta_smtp <= 599)))),
    CONSTRAINT senales_correo_check1 CHECK ((((accion_smtp)::text <> 'DIFERIR'::text) OR (codigo_respuesta_smtp IS NULL) OR ((codigo_respuesta_smtp >= 400) AND (codigo_respuesta_smtp <= 499)))),
    CONSTRAINT senales_correo_codigo_respuesta_smtp_check CHECK (((codigo_respuesta_smtp IS NULL) OR ((codigo_respuesta_smtp >= 200) AND (codigo_respuesta_smtp <= 599)))),
    CONSTRAINT senales_correo_estado_relay_check CHECK (((estado_relay)::text = ANY ((ARRAY['NO_APLICA'::character varying, 'PENDIENTE'::character varying, 'ENTREGADO'::character varying, 'FALLIDO'::character varying])::text[]))),
    CONSTRAINT senales_correo_resultado_dkim_check CHECK (((resultado_dkim IS NULL) OR ((resultado_dkim)::text = ANY ((ARRAY['PASS'::character varying, 'FAIL'::character varying, 'SOFTFAIL'::character varying, 'NEUTRAL'::character varying, 'NONE'::character varying, 'TEMPERROR'::character varying, 'PERMERROR'::character varying])::text[])))),
    CONSTRAINT senales_correo_resultado_dmarc_check CHECK (((resultado_dmarc IS NULL) OR ((resultado_dmarc)::text = ANY ((ARRAY['PASS'::character varying, 'FAIL'::character varying, 'SOFTFAIL'::character varying, 'NEUTRAL'::character varying, 'NONE'::character varying, 'TEMPERROR'::character varying, 'PERMERROR'::character varying])::text[])))),
    CONSTRAINT senales_correo_resultado_spf_check CHECK (((resultado_spf IS NULL) OR ((resultado_spf)::text = ANY ((ARRAY['PASS'::character varying, 'FAIL'::character varying, 'SOFTFAIL'::character varying, 'NEUTRAL'::character varying, 'NONE'::character varying, 'TEMPERROR'::character varying, 'PERMERROR'::character varying])::text[])))),
    CONSTRAINT senales_correo_simbolos_rspamd_check CHECK ((jsonb_typeof(simbolos_rspamd) = 'array'::text))
);


--
-- Name: TABLE senales_correo; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON TABLE public.senales_correo IS 'Detalle de resultado SMTP del gateway; no implementa filtrado ni decisiones síncronas.';


--
-- Name: senales_wazuh; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.senales_wazuh (
    organizacion_id uuid NOT NULL,
    senal_id uuid NOT NULL,
    fuente_id uuid,
    wazuh_alert_id character varying(255),
    wazuh_rule_id character varying(80),
    wazuh_rule_level smallint,
    wazuh_agent_id character varying(100),
    wazuh_agent_name character varying(200),
    windows_event_id character varying(80),
    windows_channel character varying(250),
    defender_amenaza character varying(255),
    ip_origen inet,
    indexer_documento_id character varying(512),
    indexada_at timestamp with time zone,
    detalle_tecnico jsonb DEFAULT '{}'::jsonb NOT NULL,
    registrada_at timestamp with time zone DEFAULT now() NOT NULL,
    CONSTRAINT senales_wazuh_detalle_tecnico_check CHECK ((jsonb_typeof(detalle_tecnico) = 'object'::text)),
    CONSTRAINT senales_wazuh_wazuh_rule_level_check CHECK (((wazuh_rule_level IS NULL) OR ((wazuh_rule_level >= 0) AND (wazuh_rule_level <= 15))))
);


--
-- Name: sesiones; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.sesiones (
    id uuid DEFAULT gen_random_uuid() NOT NULL,
    organizacion_id uuid NOT NULL,
    usuario_id uuid NOT NULL,
    token_hash character varying(128) NOT NULL,
    creada_at timestamp with time zone DEFAULT now() NOT NULL,
    expira_at timestamp with time zone NOT NULL,
    revocada_at timestamp with time zone,
    CONSTRAINT sesiones_check CHECK ((expira_at > creada_at)),
    CONSTRAINT sesiones_check1 CHECK (((revocada_at IS NULL) OR (revocada_at >= creada_at)))
);


--
-- Name: sesiones_plataforma; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.sesiones_plataforma (
    id uuid DEFAULT gen_random_uuid() NOT NULL,
    administrador_id uuid NOT NULL,
    token_hash character varying(128) NOT NULL,
    mfa_verificado_at timestamp with time zone NOT NULL,
    creada_at timestamp with time zone DEFAULT now() NOT NULL,
    ultimo_uso_at timestamp with time zone DEFAULT now() NOT NULL,
    expira_at timestamp with time zone NOT NULL,
    revocada_at timestamp with time zone,
    ip_origen inet,
    CONSTRAINT sesiones_plataforma_check CHECK ((expira_at > creada_at))
);


--
-- Name: usuario_roles; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.usuario_roles (
    organizacion_id uuid NOT NULL,
    usuario_id uuid NOT NULL,
    rol_id uuid NOT NULL,
    asignado_at timestamp with time zone DEFAULT now() NOT NULL
);


--
-- Name: usuarios; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.usuarios (
    id uuid DEFAULT gen_random_uuid() NOT NULL,
    organizacion_id uuid NOT NULL,
    correo character varying(320) NOT NULL,
    nombre character varying(160) NOT NULL,
    password_hash character varying(255) NOT NULL,
    activo boolean DEFAULT true NOT NULL,
    version integer DEFAULT 0 NOT NULL,
    created_at timestamp with time zone DEFAULT now() NOT NULL,
    updated_at timestamp with time zone DEFAULT now() NOT NULL,
    deleted_at timestamp with time zone,
    deleted_by uuid,
    password_cambiada_at timestamp with time zone,
    cambio_password_obligatorio boolean DEFAULT false NOT NULL,
    CONSTRAINT usuarios_correo_check CHECK ((btrim((correo)::text) <> ''::text)),
    CONSTRAINT usuarios_nombre_check CHECK ((btrim((nombre)::text) <> ''::text)),
    CONSTRAINT usuarios_password_hash_check CHECK ((btrim((password_hash)::text) <> ''::text)),
    CONSTRAINT usuarios_version_check CHECK ((version >= 0))
);


--
-- Name: verificaciones_dominio; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.verificaciones_dominio (
    id uuid DEFAULT gen_random_uuid() NOT NULL,
    organizacion_id uuid NOT NULL,
    dominio character varying(255) NOT NULL,
    token_hash character(64) NOT NULL,
    estado character varying(12) DEFAULT 'PENDIENTE'::character varying NOT NULL,
    solicitado_por uuid,
    creado_at timestamp with time zone DEFAULT now() NOT NULL,
    expira_at timestamp with time zone NOT NULL,
    verificado_at timestamp with time zone,
    ultima_comprobacion_at timestamp with time zone,
    CONSTRAINT verificaciones_dominio_check CHECK ((((estado)::text <> 'VERIFICADO'::text) OR (verificado_at IS NOT NULL))),
    CONSTRAINT verificaciones_dominio_check1 CHECK ((expira_at > creado_at)),
    CONSTRAINT verificaciones_dominio_dominio_check CHECK (((dominio)::text ~ '^[a-z0-9]([a-z0-9-]{0,61}[a-z0-9])?(\.[a-z0-9]([a-z0-9-]{0,61}[a-z0-9])?)+$'::text)),
    CONSTRAINT verificaciones_dominio_estado_check CHECK (((estado)::text = ANY ((ARRAY['PENDIENTE'::character varying, 'VERIFICADO'::character varying, 'VENCIDO'::character varying, 'REVOCADO'::character varying])::text[]))),
    CONSTRAINT verificaciones_dominio_token_hash_check CHECK ((token_hash ~ '^[0-9a-f]{64}$'::text))
);


--
-- Name: acciones_seguimiento acciones_seguimiento_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.acciones_seguimiento
    ADD CONSTRAINT acciones_seguimiento_pkey PRIMARY KEY (id);


--
-- Name: activos activos_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.activos
    ADD CONSTRAINT activos_pkey PRIMARY KEY (id);


--
-- Name: adjuntos_correo adjuntos_correo_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.adjuntos_correo
    ADD CONSTRAINT adjuntos_correo_pkey PRIMARY KEY (id);


--
-- Name: administradores_plataforma administradores_plataforma_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.administradores_plataforma
    ADD CONSTRAINT administradores_plataforma_pkey PRIMARY KEY (id);


--
-- Name: agentes_wazuh agentes_wazuh_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.agentes_wazuh
    ADD CONSTRAINT agentes_wazuh_pkey PRIMARY KEY (id);


--
-- Name: categorias_incidente categorias_incidente_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.categorias_incidente
    ADD CONSTRAINT categorias_incidente_pkey PRIMARY KEY (id);


--
-- Name: codigos_recuperacion_mfa codigos_recuperacion_mfa_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.codigos_recuperacion_mfa
    ADD CONSTRAINT codigos_recuperacion_mfa_pkey PRIMARY KEY (id);


--
-- Name: configuracion_organizacion configuracion_organizacion_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.configuracion_organizacion
    ADD CONSTRAINT configuracion_organizacion_pkey PRIMARY KEY (organizacion_id);


--
-- Name: conjuntos_datos_ia conjuntos_datos_ia_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.conjuntos_datos_ia
    ADD CONSTRAINT conjuntos_datos_ia_pkey PRIMARY KEY (id);


--
-- Name: conversaciones_ia conversaciones_ia_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.conversaciones_ia
    ADD CONSTRAINT conversaciones_ia_pkey PRIMARY KEY (id);


--
-- Name: credenciales_fuente credenciales_fuente_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.credenciales_fuente
    ADD CONSTRAINT credenciales_fuente_pkey PRIMARY KEY (id);


--
-- Name: credenciales_salientes_fuente credenciales_salientes_fuente_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.credenciales_salientes_fuente
    ADD CONSTRAINT credenciales_salientes_fuente_pkey PRIMARY KEY (id);


--
-- Name: desafios_verificacion desafios_verificacion_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.desafios_verificacion
    ADD CONSTRAINT desafios_verificacion_pkey PRIMARY KEY (id);


--
-- Name: despliegues_politica_correo despliegues_politica_correo_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.despliegues_politica_correo
    ADD CONSTRAINT despliegues_politica_correo_pkey PRIMARY KEY (id);


--
-- Name: ejecuciones_ingesta ejecuciones_ingesta_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.ejecuciones_ingesta
    ADD CONSTRAINT ejecuciones_ingesta_pkey PRIMARY KEY (id);


--
-- Name: evaluaciones_correo evaluaciones_correo_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.evaluaciones_correo
    ADD CONSTRAINT evaluaciones_correo_pkey PRIMARY KEY (id);


--
-- Name: evaluaciones_ia evaluaciones_ia_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.evaluaciones_ia
    ADD CONSTRAINT evaluaciones_ia_pkey PRIMARY KEY (id);


--
-- Name: evaluaciones_riesgo evaluaciones_riesgo_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.evaluaciones_riesgo
    ADD CONSTRAINT evaluaciones_riesgo_pkey PRIMARY KEY (id);


--
-- Name: eventos_auditoria eventos_auditoria_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.eventos_auditoria
    ADD CONSTRAINT eventos_auditoria_pkey PRIMARY KEY (id);


--
-- Name: eventos_plataforma eventos_plataforma_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.eventos_plataforma
    ADD CONSTRAINT eventos_plataforma_pkey PRIMARY KEY (id);


--
-- Name: evidencias evidencias_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.evidencias
    ADD CONSTRAINT evidencias_pkey PRIMARY KEY (id);


--
-- Name: factores_mfa factores_mfa_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.factores_mfa
    ADD CONSTRAINT factores_mfa_pkey PRIMARY KEY (id);


--
-- Name: fuentes_integracion fuentes_integracion_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.fuentes_integracion
    ADD CONSTRAINT fuentes_integracion_pkey PRIMARY KEY (id);


--
-- Name: historial_contrasenas historial_contrasenas_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.historial_contrasenas
    ADD CONSTRAINT historial_contrasenas_pkey PRIMARY KEY (id);


--
-- Name: incidente_senal incidente_senal_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.incidente_senal
    ADD CONSTRAINT incidente_senal_pkey PRIMARY KEY (organizacion_id, incidente_id, senal_id);


--
-- Name: incidentes incidentes_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.incidentes
    ADD CONSTRAINT incidentes_pkey PRIMARY KEY (id);


--
-- Name: invitaciones_admin invitaciones_admin_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.invitaciones_admin
    ADD CONSTRAINT invitaciones_admin_pkey PRIMARY KEY (id);


--
-- Name: invitaciones_admin invitaciones_admin_token_hash_key; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.invitaciones_admin
    ADD CONSTRAINT invitaciones_admin_token_hash_key UNIQUE (token_hash);


--
-- Name: matriz_riesgo_celdas matriz_riesgo_celdas_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.matriz_riesgo_celdas
    ADD CONSTRAINT matriz_riesgo_celdas_pkey PRIMARY KEY (modelo_id, probabilidad, impacto);


--
-- Name: mensajes_ia mensajes_ia_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.mensajes_ia
    ADD CONSTRAINT mensajes_ia_pkey PRIMARY KEY (id);


--
-- Name: modelos_ia modelos_ia_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.modelos_ia
    ADD CONSTRAINT modelos_ia_pkey PRIMARY KEY (id);


--
-- Name: modelos_riesgo modelos_riesgo_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.modelos_riesgo
    ADD CONSTRAINT modelos_riesgo_pkey PRIMARY KEY (id);


--
-- Name: notificaciones notificaciones_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.notificaciones
    ADD CONSTRAINT notificaciones_pkey PRIMARY KEY (id);


--
-- Name: ordenes_correo ordenes_correo_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.ordenes_correo
    ADD CONSTRAINT ordenes_correo_pkey PRIMARY KEY (id);


--
-- Name: organizaciones organizaciones_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.organizaciones
    ADD CONSTRAINT organizaciones_pkey PRIMARY KEY (id);


--
-- Name: permisos permisos_codigo_key; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.permisos
    ADD CONSTRAINT permisos_codigo_key UNIQUE (codigo);


--
-- Name: permisos permisos_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.permisos
    ADD CONSTRAINT permisos_pkey PRIMARY KEY (id);


--
-- Name: politicas_autenticacion politicas_autenticacion_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.politicas_autenticacion
    ADD CONSTRAINT politicas_autenticacion_pkey PRIMARY KEY (organizacion_id);


--
-- Name: politicas_correo politicas_correo_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.politicas_correo
    ADD CONSTRAINT politicas_correo_pkey PRIMARY KEY (id);


--
-- Name: politicas_retencion politicas_retencion_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.politicas_retencion
    ADD CONSTRAINT politicas_retencion_pkey PRIMARY KEY (id);


--
-- Name: resultados_ia resultados_ia_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.resultados_ia
    ADD CONSTRAINT resultados_ia_pkey PRIMARY KEY (id);


--
-- Name: rol_permisos rol_permisos_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.rol_permisos
    ADD CONSTRAINT rol_permisos_pkey PRIMARY KEY (organizacion_id, rol_id, permiso_id);


--
-- Name: roles roles_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.roles
    ADD CONSTRAINT roles_pkey PRIMARY KEY (id);


--
-- Name: senales_correo senales_correo_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.senales_correo
    ADD CONSTRAINT senales_correo_pkey PRIMARY KEY (organizacion_id, senal_id);


--
-- Name: senales senales_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.senales
    ADD CONSTRAINT senales_pkey PRIMARY KEY (id);


--
-- Name: senales_wazuh senales_wazuh_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.senales_wazuh
    ADD CONSTRAINT senales_wazuh_pkey PRIMARY KEY (organizacion_id, senal_id);


--
-- Name: sesiones sesiones_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.sesiones
    ADD CONSTRAINT sesiones_pkey PRIMARY KEY (id);


--
-- Name: sesiones_plataforma sesiones_plataforma_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.sesiones_plataforma
    ADD CONSTRAINT sesiones_plataforma_pkey PRIMARY KEY (id);


--
-- Name: sesiones_plataforma sesiones_plataforma_token_hash_key; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.sesiones_plataforma
    ADD CONSTRAINT sesiones_plataforma_token_hash_key UNIQUE (token_hash);


--
-- Name: sesiones sesiones_token_hash_key; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.sesiones
    ADD CONSTRAINT sesiones_token_hash_key UNIQUE (token_hash);


--
-- Name: activos uq_activos_organizacion_id; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.activos
    ADD CONSTRAINT uq_activos_organizacion_id UNIQUE (organizacion_id, id);


--
-- Name: adjuntos_correo uq_adjuntos_correo_tenant_id; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.adjuntos_correo
    ADD CONSTRAINT uq_adjuntos_correo_tenant_id UNIQUE (organizacion_id, id);


--
-- Name: agentes_wazuh uq_agentes_wazuh_tenant_id; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.agentes_wazuh
    ADD CONSTRAINT uq_agentes_wazuh_tenant_id UNIQUE (organizacion_id, id);


--
-- Name: categorias_incidente uq_categorias_organizacion_id; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.categorias_incidente
    ADD CONSTRAINT uq_categorias_organizacion_id UNIQUE (organizacion_id, id);


--
-- Name: conversaciones_ia uq_conversaciones_ia_tenant_id; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.conversaciones_ia
    ADD CONSTRAINT uq_conversaciones_ia_tenant_id UNIQUE (organizacion_id, id);


--
-- Name: credenciales_fuente uq_credenciales_fuente_publico; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.credenciales_fuente
    ADD CONSTRAINT uq_credenciales_fuente_publico UNIQUE (identificador_publico);


--
-- Name: conjuntos_datos_ia uq_datasets_ia_tenant_id; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.conjuntos_datos_ia
    ADD CONSTRAINT uq_datasets_ia_tenant_id UNIQUE (organizacion_id, id);


--
-- Name: conjuntos_datos_ia uq_datasets_ia_version; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.conjuntos_datos_ia
    ADD CONSTRAINT uq_datasets_ia_version UNIQUE (organizacion_id, codigo, version_dataset);


--
-- Name: despliegues_politica_correo uq_despliegues_tenant_id; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.despliegues_politica_correo
    ADD CONSTRAINT uq_despliegues_tenant_id UNIQUE (organizacion_id, id);


--
-- Name: ejecuciones_ingesta uq_ejecuciones_ingesta_tenant_id; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.ejecuciones_ingesta
    ADD CONSTRAINT uq_ejecuciones_ingesta_tenant_id UNIQUE (organizacion_id, id);


--
-- Name: evaluaciones_correo uq_evaluaciones_correo_incidente; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.evaluaciones_correo
    ADD CONSTRAINT uq_evaluaciones_correo_incidente UNIQUE (organizacion_id, incidente_id);


--
-- Name: evaluaciones_correo uq_evaluaciones_correo_mensaje; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.evaluaciones_correo
    ADD CONSTRAINT uq_evaluaciones_correo_mensaje UNIQUE (organizacion_id, fuente_id, smtp_queue_id);


--
-- Name: evaluaciones_correo uq_evaluaciones_correo_tenant_id; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.evaluaciones_correo
    ADD CONSTRAINT uq_evaluaciones_correo_tenant_id UNIQUE (organizacion_id, id);


--
-- Name: evaluaciones_ia uq_evaluaciones_ia_tenant_id; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.evaluaciones_ia
    ADD CONSTRAINT uq_evaluaciones_ia_tenant_id UNIQUE (organizacion_id, id);


--
-- Name: factores_mfa uq_factores_mfa_tenant_user_id; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.factores_mfa
    ADD CONSTRAINT uq_factores_mfa_tenant_user_id UNIQUE (organizacion_id, usuario_id, id);


--
-- Name: fuentes_integracion uq_fuentes_integracion_tenant_id; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.fuentes_integracion
    ADD CONSTRAINT uq_fuentes_integracion_tenant_id UNIQUE (organizacion_id, id);


--
-- Name: incidentes uq_incidentes_codigo; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.incidentes
    ADD CONSTRAINT uq_incidentes_codigo UNIQUE (organizacion_id, codigo);


--
-- Name: incidentes uq_incidentes_organizacion_id; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.incidentes
    ADD CONSTRAINT uq_incidentes_organizacion_id UNIQUE (organizacion_id, id);


--
-- Name: matriz_riesgo_celdas uq_matriz_riesgo_resultado; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.matriz_riesgo_celdas
    ADD CONSTRAINT uq_matriz_riesgo_resultado UNIQUE (modelo_id, probabilidad, impacto, valor, nivel);


--
-- Name: mensajes_ia uq_mensajes_ia_tenant_id; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.mensajes_ia
    ADD CONSTRAINT uq_mensajes_ia_tenant_id UNIQUE (organizacion_id, id);


--
-- Name: modelos_ia uq_modelos_ia_tenant_id; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.modelos_ia
    ADD CONSTRAINT uq_modelos_ia_tenant_id UNIQUE (organizacion_id, id);


--
-- Name: modelos_ia uq_modelos_ia_version; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.modelos_ia
    ADD CONSTRAINT uq_modelos_ia_version UNIQUE (organizacion_id, codigo, version_modelo);


--
-- Name: modelos_riesgo uq_modelos_riesgo_organizacion_id; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.modelos_riesgo
    ADD CONSTRAINT uq_modelos_riesgo_organizacion_id UNIQUE (organizacion_id, id);


--
-- Name: modelos_riesgo uq_modelos_riesgo_version; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.modelos_riesgo
    ADD CONSTRAINT uq_modelos_riesgo_version UNIQUE (organizacion_id, codigo, version_modelo);


--
-- Name: notificaciones uq_notificaciones_tenant_id; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.notificaciones
    ADD CONSTRAINT uq_notificaciones_tenant_id UNIQUE (organizacion_id, id);


--
-- Name: ordenes_correo uq_ordenes_correo_tenant_id; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.ordenes_correo
    ADD CONSTRAINT uq_ordenes_correo_tenant_id UNIQUE (organizacion_id, id);


--
-- Name: politicas_correo uq_politicas_correo_tenant_id; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.politicas_correo
    ADD CONSTRAINT uq_politicas_correo_tenant_id UNIQUE (organizacion_id, id);


--
-- Name: politicas_retencion uq_politicas_retencion_tenant_id; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.politicas_retencion
    ADD CONSTRAINT uq_politicas_retencion_tenant_id UNIQUE (organizacion_id, id);


--
-- Name: resultados_ia uq_resultados_ia_tenant_id; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.resultados_ia
    ADD CONSTRAINT uq_resultados_ia_tenant_id UNIQUE (organizacion_id, id);


--
-- Name: roles uq_roles_organizacion_id; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.roles
    ADD CONSTRAINT uq_roles_organizacion_id UNIQUE (organizacion_id, id);


--
-- Name: senales uq_senales_organizacion_id; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.senales
    ADD CONSTRAINT uq_senales_organizacion_id UNIQUE (organizacion_id, id);


--
-- Name: usuarios uq_usuarios_organizacion_id; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.usuarios
    ADD CONSTRAINT uq_usuarios_organizacion_id UNIQUE (organizacion_id, id);


--
-- Name: usuario_roles usuario_roles_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.usuario_roles
    ADD CONSTRAINT usuario_roles_pkey PRIMARY KEY (organizacion_id, usuario_id, rol_id);


--
-- Name: usuarios usuarios_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.usuarios
    ADD CONSTRAINT usuarios_pkey PRIMARY KEY (id);


--
-- Name: verificaciones_dominio verificaciones_dominio_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.verificaciones_dominio
    ADD CONSTRAINT verificaciones_dominio_pkey PRIMARY KEY (id);


--
-- Name: ix_acciones_incidente_fecha; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX ix_acciones_incidente_fecha ON public.acciones_seguimiento USING btree (organizacion_id, incidente_id, creada_at DESC);


--
-- Name: ix_activos_wazuh_agent; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX ix_activos_wazuh_agent ON public.activos USING btree (organizacion_id, wazuh_agent_id) WHERE ((wazuh_agent_id IS NOT NULL) AND (deleted_at IS NULL));


--
-- Name: ix_adjuntos_correo_hash; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX ix_adjuntos_correo_hash ON public.adjuntos_correo USING btree (organizacion_id, sha256) WHERE (sha256 IS NOT NULL);


--
-- Name: ix_adjuntos_correo_senal; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX ix_adjuntos_correo_senal ON public.adjuntos_correo USING btree (organizacion_id, senal_id);


--
-- Name: ix_agentes_wazuh_activo; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX ix_agentes_wazuh_activo ON public.agentes_wazuh USING btree (organizacion_id, activo_id) WHERE (activo_id IS NOT NULL);


--
-- Name: ix_agentes_wazuh_estado; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX ix_agentes_wazuh_estado ON public.agentes_wazuh USING btree (organizacion_id, estado_vinculacion, created_at DESC);


--
-- Name: ix_agentes_wazuh_fuente; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX ix_agentes_wazuh_fuente ON public.agentes_wazuh USING btree (organizacion_id, fuente_id);


--
-- Name: ix_auditoria_correlacion; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX ix_auditoria_correlacion ON public.eventos_auditoria USING btree (correlacion_id) WHERE (correlacion_id IS NOT NULL);


--
-- Name: ix_auditoria_entidad; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX ix_auditoria_entidad ON public.eventos_auditoria USING btree (organizacion_id, entidad, entidad_id, creado_at DESC);


--
-- Name: ix_conversaciones_ia_usuario; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX ix_conversaciones_ia_usuario ON public.conversaciones_ia USING btree (organizacion_id, usuario_id, created_at DESC) WHERE (deleted_at IS NULL);


--
-- Name: ix_correo_accion_fecha; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX ix_correo_accion_fecha ON public.senales_correo USING btree (organizacion_id, accion_smtp, registrada_at DESC);


--
-- Name: ix_correo_messageid; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX ix_correo_messageid ON public.senales_correo USING btree (organizacion_id, message_id) WHERE (message_id IS NOT NULL);


--
-- Name: ix_correo_queue; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX ix_correo_queue ON public.senales_correo USING btree (organizacion_id, smtp_queue_id) WHERE (smtp_queue_id IS NOT NULL);


--
-- Name: ix_credenciales_fuente_activas; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX ix_credenciales_fuente_activas ON public.credenciales_fuente USING btree (organizacion_id, fuente_id) WHERE ((estado)::text = 'ACTIVA'::text);


--
-- Name: ix_credenciales_fuente_ambito; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX ix_credenciales_fuente_ambito ON public.credenciales_fuente USING btree (organizacion_id, fuente_id, ambito) WHERE ((estado)::text = 'ACTIVA'::text);


--
-- Name: ix_credenciales_salientes_org; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX ix_credenciales_salientes_org ON public.credenciales_salientes_fuente USING btree (organizacion_id, fuente_id);


--
-- Name: ix_datasets_proposito; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX ix_datasets_proposito ON public.conjuntos_datos_ia USING btree (organizacion_id, proposito, created_at DESC);


--
-- Name: ix_desafios_usuario_pendientes; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX ix_desafios_usuario_pendientes ON public.desafios_verificacion USING btree (organizacion_id, usuario_id, expira_at DESC) WHERE ((consumido_at IS NULL) AND (invalidado_at IS NULL));


--
-- Name: ix_despliegues_fecha; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX ix_despliegues_fecha ON public.despliegues_politica_correo USING btree (organizacion_id, politica_id, solicitada_at DESC);


--
-- Name: ix_evaluaciones_correo_gateway; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX ix_evaluaciones_correo_gateway ON public.evaluaciones_correo USING btree (organizacion_id, fuente_id, gateway_estado, decidida_at) WHERE ((gateway_estado)::text = ANY ((ARRAY['PENDIENTE'::character varying, 'EN_PROCESO'::character varying])::text[]));


--
-- Name: ix_evaluaciones_correo_senal; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX ix_evaluaciones_correo_senal ON public.evaluaciones_correo USING btree (organizacion_id, senal_id) WHERE (senal_id IS NOT NULL);


--
-- Name: ix_evaluaciones_correo_trabajo; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX ix_evaluaciones_correo_trabajo ON public.evaluaciones_correo USING btree (proximo_intento_at) WHERE ((estado)::text = ANY ((ARRAY['PENDIENTE'::character varying, 'EN_PROCESO'::character varying])::text[]));


--
-- Name: ix_evaluaciones_ia_modelo; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX ix_evaluaciones_ia_modelo ON public.evaluaciones_ia USING btree (organizacion_id, modelo_id, evaluada_at DESC);


--
-- Name: ix_evaluaciones_incidente_fecha; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX ix_evaluaciones_incidente_fecha ON public.evaluaciones_riesgo USING btree (organizacion_id, incidente_id, evaluada_at DESC);


--
-- Name: ix_eventos_plataforma_fecha; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX ix_eventos_plataforma_fecha ON public.eventos_plataforma USING btree (creado_at DESC);


--
-- Name: ix_eventos_plataforma_org; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX ix_eventos_plataforma_org ON public.eventos_plataforma USING btree (organizacion_id, creado_at DESC) WHERE (organizacion_id IS NOT NULL);


--
-- Name: ix_evidencias_incidente; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX ix_evidencias_incidente ON public.evidencias USING btree (organizacion_id, incidente_id, creada_at DESC);


--
-- Name: ix_fuentes_activas; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX ix_fuentes_activas ON public.fuentes_integracion USING btree (organizacion_id, tipo) WHERE (activa AND (deleted_at IS NULL));


--
-- Name: ix_historial_password_usuario_fecha; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX ix_historial_password_usuario_fecha ON public.historial_contrasenas USING btree (organizacion_id, usuario_id, reemplazada_at DESC);


--
-- Name: ix_incidente_senal_senal; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX ix_incidente_senal_senal ON public.incidente_senal USING btree (organizacion_id, senal_id);


--
-- Name: ix_incidentes_estado_fecha; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX ix_incidentes_estado_fecha ON public.incidentes USING btree (organizacion_id, estado, abierto_at DESC) WHERE (deleted_at IS NULL);


--
-- Name: ix_incidentes_responsable; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX ix_incidentes_responsable ON public.incidentes USING btree (organizacion_id, responsable_id) WHERE (deleted_at IS NULL);


--
-- Name: ix_ingestas_fallidas; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX ix_ingestas_fallidas ON public.ejecuciones_ingesta USING btree (estado, proximo_reintento_at) WHERE ((estado)::text = ANY ((ARRAY['FALLIDA'::character varying, 'PARCIAL'::character varying])::text[]));


--
-- Name: ix_ingestas_fuente_fecha; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX ix_ingestas_fuente_fecha ON public.ejecuciones_ingesta USING btree (organizacion_id, fuente_id, iniciada_at DESC);


--
-- Name: ix_mensajes_ia_conversacion; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX ix_mensajes_ia_conversacion ON public.mensajes_ia USING btree (organizacion_id, conversacion_id, creada_at, id);


--
-- Name: ix_notificaciones_cola; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX ix_notificaciones_cola ON public.notificaciones USING btree (estado, programada_at, proximo_intento_at) WHERE ((estado)::text = ANY ((ARRAY['PENDIENTE'::character varying, 'FALLIDA'::character varying, 'PROCESANDO'::character varying])::text[]));


--
-- Name: ix_notificaciones_destino; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX ix_notificaciones_destino ON public.notificaciones USING btree (organizacion_id, usuario_destino_id, created_at DESC);


--
-- Name: ix_ordenes_correo_fecha; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX ix_ordenes_correo_fecha ON public.ordenes_correo USING btree (organizacion_id, solicitada_at DESC);


--
-- Name: ix_ordenes_correo_gateway; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX ix_ordenes_correo_gateway ON public.ordenes_correo USING btree (organizacion_id, fuente_id, estado, solicitada_at) WHERE ((estado)::text = ANY ((ARRAY['APROBADA'::character varying, 'EN_PROCESO'::character varying])::text[]));


--
-- Name: ix_politicas_prioridad; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX ix_politicas_prioridad ON public.politicas_correo USING btree (organizacion_id, fuente_id, activa_deseada, prioridad) WHERE (deleted_at IS NULL);


--
-- Name: ix_recuperacion_mfa_usuario; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX ix_recuperacion_mfa_usuario ON public.codigos_recuperacion_mfa USING btree (organizacion_id, usuario_id, usado_at);


--
-- Name: ix_resultados_ia_incidente; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX ix_resultados_ia_incidente ON public.resultados_ia USING btree (organizacion_id, incidente_id, creada_at DESC) WHERE (incidente_id IS NOT NULL);


--
-- Name: ix_resultados_ia_pendientes; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX ix_resultados_ia_pendientes ON public.resultados_ia USING btree (organizacion_id, decision, creada_at DESC) WHERE ((decision)::text = 'PENDIENTE'::text);


--
-- Name: ix_resultados_ia_senal; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX ix_resultados_ia_senal ON public.resultados_ia USING btree (organizacion_id, senal_id, creada_at DESC) WHERE (senal_id IS NOT NULL);


--
-- Name: ix_senales_pendientes; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX ix_senales_pendientes ON public.senales USING btree (organizacion_id, estado, fecha_evento DESC) WHERE (deleted_at IS NULL);


--
-- Name: ix_sesiones_plataforma_admin; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX ix_sesiones_plataforma_admin ON public.sesiones_plataforma USING btree (administrador_id, expira_at DESC);


--
-- Name: ix_sesiones_usuario; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX ix_sesiones_usuario ON public.sesiones USING btree (organizacion_id, usuario_id, expira_at DESC);


--
-- Name: ix_usuario_roles_rol; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX ix_usuario_roles_rol ON public.usuario_roles USING btree (organizacion_id, rol_id);


--
-- Name: ix_verificaciones_dominio_org; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX ix_verificaciones_dominio_org ON public.verificaciones_dominio USING btree (organizacion_id, creado_at DESC);


--
-- Name: ix_wazuh_agente_fecha; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX ix_wazuh_agente_fecha ON public.senales_wazuh USING btree (organizacion_id, wazuh_agent_id, registrada_at DESC);


--
-- Name: ix_wazuh_alerta; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX ix_wazuh_alerta ON public.senales_wazuh USING btree (organizacion_id, wazuh_alert_id) WHERE (wazuh_alert_id IS NOT NULL);


--
-- Name: ix_wazuh_regla; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX ix_wazuh_regla ON public.senales_wazuh USING btree (organizacion_id, wazuh_rule_id);


--
-- Name: ux_administradores_plataforma_correo; Type: INDEX; Schema: public; Owner: -
--

CREATE UNIQUE INDEX ux_administradores_plataforma_correo ON public.administradores_plataforma USING btree (lower((correo)::text));


--
-- Name: ux_agentes_wazuh_vigente; Type: INDEX; Schema: public; Owner: -
--

CREATE UNIQUE INDEX ux_agentes_wazuh_vigente ON public.agentes_wazuh USING btree (fuente_id, wazuh_agent_id) WHERE ((wazuh_agent_id IS NOT NULL) AND ((estado_vinculacion)::text = ANY ((ARRAY['SOLICITADO'::character varying, 'APROBADO'::character varying])::text[])));


--
-- Name: ux_categoria_codigo_vigente; Type: INDEX; Schema: public; Owner: -
--

CREATE UNIQUE INDEX ux_categoria_codigo_vigente ON public.categorias_incidente USING btree (organizacion_id, lower((codigo)::text)) WHERE (deleted_at IS NULL);


--
-- Name: ux_credenciales_salientes_activa; Type: INDEX; Schema: public; Owner: -
--

CREATE UNIQUE INDEX ux_credenciales_salientes_activa ON public.credenciales_salientes_fuente USING btree (fuente_id, proposito) WHERE ((estado)::text = 'ACTIVA'::text);


--
-- Name: ux_despliegues_idempotencia; Type: INDEX; Schema: public; Owner: -
--

CREATE UNIQUE INDEX ux_despliegues_idempotencia ON public.despliegues_politica_correo USING btree (organizacion_id, politica_id, idempotencia_clave) WHERE (idempotencia_clave IS NOT NULL);


--
-- Name: ux_factores_mfa_usuario_tipo_vigente; Type: INDEX; Schema: public; Owner: -
--

CREATE UNIQUE INDEX ux_factores_mfa_usuario_tipo_vigente ON public.factores_mfa USING btree (organizacion_id, usuario_id, tipo) WHERE ((estado)::text = ANY ((ARRAY['PENDIENTE'::character varying, 'ACTIVO'::character varying])::text[]));


--
-- Name: ux_fuentes_clave_vigente; Type: INDEX; Schema: public; Owner: -
--

CREATE UNIQUE INDEX ux_fuentes_clave_vigente ON public.fuentes_integracion USING btree (organizacion_id, tipo, lower((clave)::text)) WHERE (deleted_at IS NULL);


--
-- Name: ux_ingestas_idempotencia; Type: INDEX; Schema: public; Owner: -
--

CREATE UNIQUE INDEX ux_ingestas_idempotencia ON public.ejecuciones_ingesta USING btree (organizacion_id, fuente_id, idempotencia_clave) WHERE (idempotencia_clave IS NOT NULL);


--
-- Name: ux_invitaciones_admin_pendiente; Type: INDEX; Schema: public; Owner: -
--

CREATE UNIQUE INDEX ux_invitaciones_admin_pendiente ON public.invitaciones_admin USING btree (organizacion_id) WHERE ((estado)::text = 'PENDIENTE'::text);


--
-- Name: ux_modelos_ia_activo_tipo; Type: INDEX; Schema: public; Owner: -
--

CREATE UNIQUE INDEX ux_modelos_ia_activo_tipo ON public.modelos_ia USING btree (organizacion_id, tipo) WHERE activo;


--
-- Name: ux_modelos_riesgo_vigente; Type: INDEX; Schema: public; Owner: -
--

CREATE UNIQUE INDEX ux_modelos_riesgo_vigente ON public.modelos_riesgo USING btree (organizacion_id, codigo) WHERE vigente;


--
-- Name: ux_notificaciones_idempotencia; Type: INDEX; Schema: public; Owner: -
--

CREATE UNIQUE INDEX ux_notificaciones_idempotencia ON public.notificaciones USING btree (organizacion_id, idempotencia_clave) WHERE (idempotencia_clave IS NOT NULL);


--
-- Name: ux_ordenes_correo_abierta; Type: INDEX; Schema: public; Owner: -
--

CREATE UNIQUE INDEX ux_ordenes_correo_abierta ON public.ordenes_correo USING btree (organizacion_id, senal_id, tipo) WHERE ((estado)::text = ANY ((ARRAY['SOLICITADA'::character varying, 'APROBADA'::character varying, 'EN_PROCESO'::character varying])::text[]));


--
-- Name: ux_organizaciones_dominio_vigente; Type: INDEX; Schema: public; Owner: -
--

CREATE UNIQUE INDEX ux_organizaciones_dominio_vigente ON public.organizaciones USING btree (lower((dominio)::text)) WHERE ((dominio IS NOT NULL) AND (deleted_at IS NULL));


--
-- Name: ux_politicas_codigo_vigente; Type: INDEX; Schema: public; Owner: -
--

CREATE UNIQUE INDEX ux_politicas_codigo_vigente ON public.politicas_correo USING btree (organizacion_id, fuente_id, lower((codigo)::text)) WHERE (deleted_at IS NULL);


--
-- Name: ux_retencion_recurso_activa; Type: INDEX; Schema: public; Owner: -
--

CREATE UNIQUE INDEX ux_retencion_recurso_activa ON public.politicas_retencion USING btree (organizacion_id, recurso) WHERE activa;


--
-- Name: ux_roles_codigo_vigente; Type: INDEX; Schema: public; Owner: -
--

CREATE UNIQUE INDEX ux_roles_codigo_vigente ON public.roles USING btree (organizacion_id, lower((codigo)::text)) WHERE (deleted_at IS NULL);


--
-- Name: ux_senales_externas; Type: INDEX; Schema: public; Owner: -
--

CREATE UNIQUE INDEX ux_senales_externas ON public.senales USING btree (organizacion_id, fuente_tipo, fuente_clave, identificador_externo) WHERE (identificador_externo IS NOT NULL);


--
-- Name: ux_usuarios_correo_vigente; Type: INDEX; Schema: public; Owner: -
--

CREATE UNIQUE INDEX ux_usuarios_correo_vigente ON public.usuarios USING btree (organizacion_id, lower((correo)::text)) WHERE (deleted_at IS NULL);


--
-- Name: ux_verificaciones_dominio_vigente; Type: INDEX; Schema: public; Owner: -
--

CREATE UNIQUE INDEX ux_verificaciones_dominio_vigente ON public.verificaciones_dominio USING btree (lower((dominio)::text)) WHERE ((estado)::text = 'VERIFICADO'::text);


--
-- Name: activos trg_activos_updated; Type: TRIGGER; Schema: public; Owner: -
--

CREATE TRIGGER trg_activos_updated BEFORE UPDATE ON public.activos FOR EACH ROW EXECUTE FUNCTION public.fn_actualizar_updated_at();


--
-- Name: administradores_plataforma trg_administradores_plataforma_updated; Type: TRIGGER; Schema: public; Owner: -
--

CREATE TRIGGER trg_administradores_plataforma_updated BEFORE UPDATE ON public.administradores_plataforma FOR EACH ROW EXECUTE FUNCTION public.fn_actualizar_updated_at();


--
-- Name: agentes_wazuh trg_agentes_wazuh_updated; Type: TRIGGER; Schema: public; Owner: -
--

CREATE TRIGGER trg_agentes_wazuh_updated BEFORE UPDATE ON public.agentes_wazuh FOR EACH ROW EXECUTE FUNCTION public.fn_actualizar_updated_at();


--
-- Name: resultados_ia trg_auditar_decision_ia; Type: TRIGGER; Schema: public; Owner: -
--

CREATE TRIGGER trg_auditar_decision_ia AFTER UPDATE ON public.resultados_ia FOR EACH ROW EXECUTE FUNCTION public.fn_auditar_decision_ia();


--
-- Name: configuracion_organizacion trg_configuracion_organizacion_updated; Type: TRIGGER; Schema: public; Owner: -
--

CREATE TRIGGER trg_configuracion_organizacion_updated BEFORE UPDATE ON public.configuracion_organizacion FOR EACH ROW EXECUTE FUNCTION public.fn_actualizar_updated_at();


--
-- Name: conversaciones_ia trg_conversaciones_ia_updated; Type: TRIGGER; Schema: public; Owner: -
--

CREATE TRIGGER trg_conversaciones_ia_updated BEFORE UPDATE ON public.conversaciones_ia FOR EACH ROW EXECUTE FUNCTION public.fn_actualizar_updated_at();


--
-- Name: fuentes_integracion trg_fuentes_updated; Type: TRIGGER; Schema: public; Owner: -
--

CREATE TRIGGER trg_fuentes_updated BEFORE UPDATE ON public.fuentes_integracion FOR EACH ROW EXECUTE FUNCTION public.fn_actualizar_updated_at();


--
-- Name: incidentes trg_incidentes_updated; Type: TRIGGER; Schema: public; Owner: -
--

CREATE TRIGGER trg_incidentes_updated BEFORE UPDATE ON public.incidentes FOR EACH ROW EXECUTE FUNCTION public.fn_actualizar_updated_at();


--
-- Name: notificaciones trg_notificaciones_updated; Type: TRIGGER; Schema: public; Owner: -
--

CREATE TRIGGER trg_notificaciones_updated BEFORE UPDATE ON public.notificaciones FOR EACH ROW EXECUTE FUNCTION public.fn_actualizar_updated_at();


--
-- Name: organizaciones trg_org_updated; Type: TRIGGER; Schema: public; Owner: -
--

CREATE TRIGGER trg_org_updated BEFORE UPDATE ON public.organizaciones FOR EACH ROW EXECUTE FUNCTION public.fn_actualizar_updated_at();


--
-- Name: politicas_autenticacion trg_politicas_autenticacion_updated; Type: TRIGGER; Schema: public; Owner: -
--

CREATE TRIGGER trg_politicas_autenticacion_updated BEFORE UPDATE ON public.politicas_autenticacion FOR EACH ROW EXECUTE FUNCTION public.fn_actualizar_updated_at();


--
-- Name: politicas_correo trg_politicas_correo_updated; Type: TRIGGER; Schema: public; Owner: -
--

CREATE TRIGGER trg_politicas_correo_updated BEFORE UPDATE ON public.politicas_correo FOR EACH ROW EXECUTE FUNCTION public.fn_actualizar_updated_at();


--
-- Name: politicas_retencion trg_politicas_retencion_updated; Type: TRIGGER; Schema: public; Owner: -
--

CREATE TRIGGER trg_politicas_retencion_updated BEFORE UPDATE ON public.politicas_retencion FOR EACH ROW EXECUTE FUNCTION public.fn_actualizar_updated_at();


--
-- Name: acciones_seguimiento trg_proteger_acciones; Type: TRIGGER; Schema: public; Owner: -
--

CREATE TRIGGER trg_proteger_acciones BEFORE DELETE OR UPDATE ON public.acciones_seguimiento FOR EACH ROW EXECUTE FUNCTION public.fn_impedir_modificacion_historial();


--
-- Name: agentes_wazuh trg_proteger_agente_wazuh; Type: TRIGGER; Schema: public; Owner: -
--

CREATE TRIGGER trg_proteger_agente_wazuh BEFORE DELETE OR UPDATE ON public.agentes_wazuh FOR EACH ROW EXECUTE FUNCTION public.fn_proteger_agente_wazuh();


--
-- Name: eventos_auditoria trg_proteger_auditoria; Type: TRIGGER; Schema: public; Owner: -
--

CREATE TRIGGER trg_proteger_auditoria BEFORE DELETE OR UPDATE ON public.eventos_auditoria FOR EACH ROW EXECUTE FUNCTION public.fn_impedir_modificacion_historial();


--
-- Name: credenciales_salientes_fuente trg_proteger_credencial_saliente; Type: TRIGGER; Schema: public; Owner: -
--

CREATE TRIGGER trg_proteger_credencial_saliente BEFORE DELETE OR UPDATE ON public.credenciales_salientes_fuente FOR EACH ROW EXECUTE FUNCTION public.fn_proteger_credencial_saliente();


--
-- Name: evaluaciones_riesgo trg_proteger_evaluaciones; Type: TRIGGER; Schema: public; Owner: -
--

CREATE TRIGGER trg_proteger_evaluaciones BEFORE DELETE OR UPDATE ON public.evaluaciones_riesgo FOR EACH ROW EXECUTE FUNCTION public.fn_impedir_modificacion_historial();


--
-- Name: evaluaciones_correo trg_proteger_evaluaciones_correo; Type: TRIGGER; Schema: public; Owner: -
--

CREATE TRIGGER trg_proteger_evaluaciones_correo BEFORE DELETE ON public.evaluaciones_correo FOR EACH ROW EXECUTE FUNCTION public.fn_impedir_modificacion_historial();


--
-- Name: eventos_plataforma trg_proteger_eventos_plataforma; Type: TRIGGER; Schema: public; Owner: -
--

CREATE TRIGGER trg_proteger_eventos_plataforma BEFORE DELETE OR UPDATE ON public.eventos_plataforma FOR EACH ROW EXECUTE FUNCTION public.fn_impedir_modificacion_historial();


--
-- Name: ordenes_correo trg_proteger_evidencia_ordenes_correo; Type: TRIGGER; Schema: public; Owner: -
--

CREATE TRIGGER trg_proteger_evidencia_ordenes_correo BEFORE UPDATE ON public.ordenes_correo FOR EACH ROW EXECUTE FUNCTION public.fn_proteger_evidencia_orden_correo();


--
-- Name: historial_contrasenas trg_proteger_historial_contrasenas; Type: TRIGGER; Schema: public; Owner: -
--

CREATE TRIGGER trg_proteger_historial_contrasenas BEFORE DELETE OR UPDATE ON public.historial_contrasenas FOR EACH ROW EXECUTE FUNCTION public.fn_impedir_modificacion_historial();


--
-- Name: ordenes_correo trg_proteger_ordenes_correo; Type: TRIGGER; Schema: public; Owner: -
--

CREATE TRIGGER trg_proteger_ordenes_correo BEFORE DELETE ON public.ordenes_correo FOR EACH ROW EXECUTE FUNCTION public.fn_impedir_modificacion_historial();


--
-- Name: administradores_plataforma trg_proteger_ultimo_superadmin; Type: TRIGGER; Schema: public; Owner: -
--

CREATE TRIGGER trg_proteger_ultimo_superadmin BEFORE DELETE OR UPDATE ON public.administradores_plataforma FOR EACH ROW EXECUTE FUNCTION public.fn_proteger_ultimo_superadmin();


--
-- Name: evaluaciones_correo trg_proteger_veredicto_correo; Type: TRIGGER; Schema: public; Owner: -
--

CREATE TRIGGER trg_proteger_veredicto_correo BEFORE UPDATE ON public.evaluaciones_correo FOR EACH ROW EXECUTE FUNCTION public.fn_proteger_veredicto_correo();


--
-- Name: resultados_ia trg_resultado_ia_resolucion; Type: TRIGGER; Schema: public; Owner: -
--

CREATE TRIGGER trg_resultado_ia_resolucion BEFORE DELETE OR UPDATE ON public.resultados_ia FOR EACH ROW EXECUTE FUNCTION public.fn_controlar_resolucion_ia();


--
-- Name: roles trg_roles_updated; Type: TRIGGER; Schema: public; Owner: -
--

CREATE TRIGGER trg_roles_updated BEFORE UPDATE ON public.roles FOR EACH ROW EXECUTE FUNCTION public.fn_actualizar_updated_at();


--
-- Name: usuarios trg_usuarios_updated; Type: TRIGGER; Schema: public; Owner: -
--

CREATE TRIGGER trg_usuarios_updated BEFORE UPDATE ON public.usuarios FOR EACH ROW EXECUTE FUNCTION public.fn_actualizar_updated_at();


--
-- Name: agentes_wazuh trg_validar_agente_wazuh; Type: TRIGGER; Schema: public; Owner: -
--

CREATE TRIGGER trg_validar_agente_wazuh BEFORE INSERT OR UPDATE OF organizacion_id, fuente_id ON public.agentes_wazuh FOR EACH ROW EXECUTE FUNCTION public.fn_validar_agente_wazuh();


--
-- Name: senales_correo trg_validar_correo_senal; Type: TRIGGER; Schema: public; Owner: -
--

CREATE TRIGGER trg_validar_correo_senal BEFORE INSERT OR UPDATE OF organizacion_id, senal_id, fuente_id ON public.senales_correo FOR EACH ROW EXECUTE FUNCTION public.fn_validar_extension_senal();


--
-- Name: credenciales_salientes_fuente trg_validar_credencial_saliente; Type: TRIGGER; Schema: public; Owner: -
--

CREATE TRIGGER trg_validar_credencial_saliente BEFORE INSERT ON public.credenciales_salientes_fuente FOR EACH ROW EXECUTE FUNCTION public.fn_validar_credencial_saliente();


--
-- Name: politicas_correo trg_validar_fuente_politica; Type: TRIGGER; Schema: public; Owner: -
--

CREATE TRIGGER trg_validar_fuente_politica BEFORE INSERT OR UPDATE OF organizacion_id, fuente_id ON public.politicas_correo FOR EACH ROW EXECUTE FUNCTION public.fn_validar_fuente_politica();


--
-- Name: senales_wazuh trg_validar_wazuh_senal; Type: TRIGGER; Schema: public; Owner: -
--

CREATE TRIGGER trg_validar_wazuh_senal BEFORE INSERT OR UPDATE OF organizacion_id, senal_id, fuente_id ON public.senales_wazuh FOR EACH ROW EXECUTE FUNCTION public.fn_validar_extension_senal();


--
-- Name: acciones_seguimiento acciones_seguimiento_organizacion_id_actor_id_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.acciones_seguimiento
    ADD CONSTRAINT acciones_seguimiento_organizacion_id_actor_id_fkey FOREIGN KEY (organizacion_id, actor_id) REFERENCES public.usuarios(organizacion_id, id) ON DELETE RESTRICT;


--
-- Name: acciones_seguimiento acciones_seguimiento_organizacion_id_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.acciones_seguimiento
    ADD CONSTRAINT acciones_seguimiento_organizacion_id_fkey FOREIGN KEY (organizacion_id) REFERENCES public.organizaciones(id) ON DELETE RESTRICT;


--
-- Name: acciones_seguimiento acciones_seguimiento_organizacion_id_incidente_id_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.acciones_seguimiento
    ADD CONSTRAINT acciones_seguimiento_organizacion_id_incidente_id_fkey FOREIGN KEY (organizacion_id, incidente_id) REFERENCES public.incidentes(organizacion_id, id) ON DELETE RESTRICT;


--
-- Name: activos activos_organizacion_id_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.activos
    ADD CONSTRAINT activos_organizacion_id_fkey FOREIGN KEY (organizacion_id) REFERENCES public.organizaciones(id) ON DELETE RESTRICT;


--
-- Name: adjuntos_correo adjuntos_correo_organizacion_id_senal_id_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.adjuntos_correo
    ADD CONSTRAINT adjuntos_correo_organizacion_id_senal_id_fkey FOREIGN KEY (organizacion_id, senal_id) REFERENCES public.senales_correo(organizacion_id, senal_id) ON DELETE RESTRICT;


--
-- Name: administradores_plataforma administradores_plataforma_creado_por_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.administradores_plataforma
    ADD CONSTRAINT administradores_plataforma_creado_por_fkey FOREIGN KEY (creado_por) REFERENCES public.administradores_plataforma(id) ON DELETE RESTRICT;


--
-- Name: agentes_wazuh agentes_wazuh_organizacion_id_activo_id_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.agentes_wazuh
    ADD CONSTRAINT agentes_wazuh_organizacion_id_activo_id_fkey FOREIGN KEY (organizacion_id, activo_id) REFERENCES public.activos(organizacion_id, id) ON DELETE RESTRICT;


--
-- Name: agentes_wazuh agentes_wazuh_organizacion_id_aprobado_por_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.agentes_wazuh
    ADD CONSTRAINT agentes_wazuh_organizacion_id_aprobado_por_fkey FOREIGN KEY (organizacion_id, aprobado_por) REFERENCES public.usuarios(organizacion_id, id) ON DELETE RESTRICT;


--
-- Name: agentes_wazuh agentes_wazuh_organizacion_id_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.agentes_wazuh
    ADD CONSTRAINT agentes_wazuh_organizacion_id_fkey FOREIGN KEY (organizacion_id) REFERENCES public.organizaciones(id) ON DELETE RESTRICT;


--
-- Name: agentes_wazuh agentes_wazuh_organizacion_id_fuente_id_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.agentes_wazuh
    ADD CONSTRAINT agentes_wazuh_organizacion_id_fuente_id_fkey FOREIGN KEY (organizacion_id, fuente_id) REFERENCES public.fuentes_integracion(organizacion_id, id) ON DELETE RESTRICT;


--
-- Name: agentes_wazuh agentes_wazuh_organizacion_id_revocado_por_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.agentes_wazuh
    ADD CONSTRAINT agentes_wazuh_organizacion_id_revocado_por_fkey FOREIGN KEY (organizacion_id, revocado_por) REFERENCES public.usuarios(organizacion_id, id) ON DELETE RESTRICT;


--
-- Name: agentes_wazuh agentes_wazuh_organizacion_id_solicitado_por_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.agentes_wazuh
    ADD CONSTRAINT agentes_wazuh_organizacion_id_solicitado_por_fkey FOREIGN KEY (organizacion_id, solicitado_por) REFERENCES public.usuarios(organizacion_id, id) ON DELETE RESTRICT;


--
-- Name: categorias_incidente categorias_incidente_organizacion_id_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.categorias_incidente
    ADD CONSTRAINT categorias_incidente_organizacion_id_fkey FOREIGN KEY (organizacion_id) REFERENCES public.organizaciones(id) ON DELETE RESTRICT;


--
-- Name: configuracion_organizacion configuracion_organizacion_organizacion_id_actualizada_por_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.configuracion_organizacion
    ADD CONSTRAINT configuracion_organizacion_organizacion_id_actualizada_por_fkey FOREIGN KEY (organizacion_id, actualizada_por) REFERENCES public.usuarios(organizacion_id, id) ON DELETE RESTRICT;


--
-- Name: configuracion_organizacion configuracion_organizacion_organizacion_id_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.configuracion_organizacion
    ADD CONSTRAINT configuracion_organizacion_organizacion_id_fkey FOREIGN KEY (organizacion_id) REFERENCES public.organizaciones(id) ON DELETE RESTRICT;


--
-- Name: configuracion_organizacion configuracion_organizacion_organizacion_id_modelo_riesgo_p_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.configuracion_organizacion
    ADD CONSTRAINT configuracion_organizacion_organizacion_id_modelo_riesgo_p_fkey FOREIGN KEY (organizacion_id, modelo_riesgo_predeterminado_id) REFERENCES public.modelos_riesgo(organizacion_id, id) ON DELETE RESTRICT;


--
-- Name: conjuntos_datos_ia conjuntos_datos_ia_organizacion_id_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.conjuntos_datos_ia
    ADD CONSTRAINT conjuntos_datos_ia_organizacion_id_fkey FOREIGN KEY (organizacion_id) REFERENCES public.organizaciones(id) ON DELETE RESTRICT;


--
-- Name: conversaciones_ia conversaciones_ia_organizacion_id_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.conversaciones_ia
    ADD CONSTRAINT conversaciones_ia_organizacion_id_fkey FOREIGN KEY (organizacion_id) REFERENCES public.organizaciones(id) ON DELETE RESTRICT;


--
-- Name: conversaciones_ia conversaciones_ia_organizacion_id_usuario_id_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.conversaciones_ia
    ADD CONSTRAINT conversaciones_ia_organizacion_id_usuario_id_fkey FOREIGN KEY (organizacion_id, usuario_id) REFERENCES public.usuarios(organizacion_id, id) ON DELETE RESTRICT;


--
-- Name: credenciales_fuente credenciales_fuente_organizacion_id_creada_por_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.credenciales_fuente
    ADD CONSTRAINT credenciales_fuente_organizacion_id_creada_por_fkey FOREIGN KEY (organizacion_id, creada_por) REFERENCES public.usuarios(organizacion_id, id) ON DELETE RESTRICT;


--
-- Name: credenciales_fuente credenciales_fuente_organizacion_id_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.credenciales_fuente
    ADD CONSTRAINT credenciales_fuente_organizacion_id_fkey FOREIGN KEY (organizacion_id) REFERENCES public.organizaciones(id) ON DELETE RESTRICT;


--
-- Name: credenciales_fuente credenciales_fuente_organizacion_id_fuente_id_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.credenciales_fuente
    ADD CONSTRAINT credenciales_fuente_organizacion_id_fuente_id_fkey FOREIGN KEY (organizacion_id, fuente_id) REFERENCES public.fuentes_integracion(organizacion_id, id) ON DELETE RESTRICT;


--
-- Name: credenciales_fuente credenciales_fuente_organizacion_id_revocada_por_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.credenciales_fuente
    ADD CONSTRAINT credenciales_fuente_organizacion_id_revocada_por_fkey FOREIGN KEY (organizacion_id, revocada_por) REFERENCES public.usuarios(organizacion_id, id) ON DELETE RESTRICT;


--
-- Name: credenciales_salientes_fuente credenciales_salientes_fuente_organizacion_id_creada_por_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.credenciales_salientes_fuente
    ADD CONSTRAINT credenciales_salientes_fuente_organizacion_id_creada_por_fkey FOREIGN KEY (organizacion_id, creada_por) REFERENCES public.usuarios(organizacion_id, id) ON DELETE RESTRICT;


--
-- Name: credenciales_salientes_fuente credenciales_salientes_fuente_organizacion_id_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.credenciales_salientes_fuente
    ADD CONSTRAINT credenciales_salientes_fuente_organizacion_id_fkey FOREIGN KEY (organizacion_id) REFERENCES public.organizaciones(id) ON DELETE RESTRICT;


--
-- Name: credenciales_salientes_fuente credenciales_salientes_fuente_organizacion_id_fuente_id_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.credenciales_salientes_fuente
    ADD CONSTRAINT credenciales_salientes_fuente_organizacion_id_fuente_id_fkey FOREIGN KEY (organizacion_id, fuente_id) REFERENCES public.fuentes_integracion(organizacion_id, id) ON DELETE RESTRICT;


--
-- Name: credenciales_salientes_fuente credenciales_salientes_fuente_organizacion_id_revocada_por_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.credenciales_salientes_fuente
    ADD CONSTRAINT credenciales_salientes_fuente_organizacion_id_revocada_por_fkey FOREIGN KEY (organizacion_id, revocada_por) REFERENCES public.usuarios(organizacion_id, id) ON DELETE RESTRICT;


--
-- Name: despliegues_politica_correo despliegues_politica_correo_organizacion_id_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.despliegues_politica_correo
    ADD CONSTRAINT despliegues_politica_correo_organizacion_id_fkey FOREIGN KEY (organizacion_id) REFERENCES public.organizaciones(id) ON DELETE RESTRICT;


--
-- Name: despliegues_politica_correo despliegues_politica_correo_organizacion_id_politica_id_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.despliegues_politica_correo
    ADD CONSTRAINT despliegues_politica_correo_organizacion_id_politica_id_fkey FOREIGN KEY (organizacion_id, politica_id) REFERENCES public.politicas_correo(organizacion_id, id) ON DELETE RESTRICT;


--
-- Name: despliegues_politica_correo despliegues_politica_correo_organizacion_id_reversa_de_id_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.despliegues_politica_correo
    ADD CONSTRAINT despliegues_politica_correo_organizacion_id_reversa_de_id_fkey FOREIGN KEY (organizacion_id, reversa_de_id) REFERENCES public.despliegues_politica_correo(organizacion_id, id) ON DELETE RESTRICT;


--
-- Name: despliegues_politica_correo despliegues_politica_correo_organizacion_id_solicitado_por_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.despliegues_politica_correo
    ADD CONSTRAINT despliegues_politica_correo_organizacion_id_solicitado_por_fkey FOREIGN KEY (organizacion_id, solicitado_por) REFERENCES public.usuarios(organizacion_id, id) ON DELETE RESTRICT;


--
-- Name: ejecuciones_ingesta ejecuciones_ingesta_organizacion_id_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.ejecuciones_ingesta
    ADD CONSTRAINT ejecuciones_ingesta_organizacion_id_fkey FOREIGN KEY (organizacion_id) REFERENCES public.organizaciones(id) ON DELETE RESTRICT;


--
-- Name: ejecuciones_ingesta ejecuciones_ingesta_organizacion_id_fuente_id_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.ejecuciones_ingesta
    ADD CONSTRAINT ejecuciones_ingesta_organizacion_id_fuente_id_fkey FOREIGN KEY (organizacion_id, fuente_id) REFERENCES public.fuentes_integracion(organizacion_id, id) ON DELETE RESTRICT;


--
-- Name: evaluaciones_correo evaluaciones_correo_organizacion_id_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.evaluaciones_correo
    ADD CONSTRAINT evaluaciones_correo_organizacion_id_fkey FOREIGN KEY (organizacion_id) REFERENCES public.organizaciones(id) ON DELETE RESTRICT;


--
-- Name: evaluaciones_correo evaluaciones_correo_organizacion_id_fuente_id_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.evaluaciones_correo
    ADD CONSTRAINT evaluaciones_correo_organizacion_id_fuente_id_fkey FOREIGN KEY (organizacion_id, fuente_id) REFERENCES public.fuentes_integracion(organizacion_id, id) ON DELETE RESTRICT;


--
-- Name: evaluaciones_correo evaluaciones_correo_organizacion_id_incidente_id_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.evaluaciones_correo
    ADD CONSTRAINT evaluaciones_correo_organizacion_id_incidente_id_fkey FOREIGN KEY (organizacion_id, incidente_id) REFERENCES public.incidentes(organizacion_id, id) ON DELETE RESTRICT;


--
-- Name: evaluaciones_correo evaluaciones_correo_organizacion_id_senal_id_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.evaluaciones_correo
    ADD CONSTRAINT evaluaciones_correo_organizacion_id_senal_id_fkey FOREIGN KEY (organizacion_id, senal_id) REFERENCES public.senales(organizacion_id, id) ON DELETE RESTRICT;


--
-- Name: evaluaciones_correo evaluaciones_correo_tomada_por_credencial_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.evaluaciones_correo
    ADD CONSTRAINT evaluaciones_correo_tomada_por_credencial_fkey FOREIGN KEY (tomada_por_credencial) REFERENCES public.credenciales_fuente(id) ON DELETE RESTRICT;


--
-- Name: evaluaciones_ia evaluaciones_ia_organizacion_id_dataset_id_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.evaluaciones_ia
    ADD CONSTRAINT evaluaciones_ia_organizacion_id_dataset_id_fkey FOREIGN KEY (organizacion_id, dataset_id) REFERENCES public.conjuntos_datos_ia(organizacion_id, id) ON DELETE RESTRICT;


--
-- Name: evaluaciones_ia evaluaciones_ia_organizacion_id_evaluador_id_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.evaluaciones_ia
    ADD CONSTRAINT evaluaciones_ia_organizacion_id_evaluador_id_fkey FOREIGN KEY (organizacion_id, evaluador_id) REFERENCES public.usuarios(organizacion_id, id) ON DELETE RESTRICT;


--
-- Name: evaluaciones_ia evaluaciones_ia_organizacion_id_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.evaluaciones_ia
    ADD CONSTRAINT evaluaciones_ia_organizacion_id_fkey FOREIGN KEY (organizacion_id) REFERENCES public.organizaciones(id) ON DELETE RESTRICT;


--
-- Name: evaluaciones_ia evaluaciones_ia_organizacion_id_modelo_id_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.evaluaciones_ia
    ADD CONSTRAINT evaluaciones_ia_organizacion_id_modelo_id_fkey FOREIGN KEY (organizacion_id, modelo_id) REFERENCES public.modelos_ia(organizacion_id, id) ON DELETE RESTRICT;


--
-- Name: evaluaciones_riesgo evaluaciones_riesgo_modelo_id_probabilidad_impacto_valor_n_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.evaluaciones_riesgo
    ADD CONSTRAINT evaluaciones_riesgo_modelo_id_probabilidad_impacto_valor_n_fkey FOREIGN KEY (modelo_id, probabilidad, impacto, valor, nivel) REFERENCES public.matriz_riesgo_celdas(modelo_id, probabilidad, impacto, valor, nivel) ON DELETE RESTRICT;


--
-- Name: evaluaciones_riesgo evaluaciones_riesgo_organizacion_id_evaluador_id_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.evaluaciones_riesgo
    ADD CONSTRAINT evaluaciones_riesgo_organizacion_id_evaluador_id_fkey FOREIGN KEY (organizacion_id, evaluador_id) REFERENCES public.usuarios(organizacion_id, id) ON DELETE RESTRICT;


--
-- Name: evaluaciones_riesgo evaluaciones_riesgo_organizacion_id_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.evaluaciones_riesgo
    ADD CONSTRAINT evaluaciones_riesgo_organizacion_id_fkey FOREIGN KEY (organizacion_id) REFERENCES public.organizaciones(id) ON DELETE RESTRICT;


--
-- Name: evaluaciones_riesgo evaluaciones_riesgo_organizacion_id_incidente_id_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.evaluaciones_riesgo
    ADD CONSTRAINT evaluaciones_riesgo_organizacion_id_incidente_id_fkey FOREIGN KEY (organizacion_id, incidente_id) REFERENCES public.incidentes(organizacion_id, id) ON DELETE RESTRICT;


--
-- Name: evaluaciones_riesgo evaluaciones_riesgo_organizacion_id_modelo_id_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.evaluaciones_riesgo
    ADD CONSTRAINT evaluaciones_riesgo_organizacion_id_modelo_id_fkey FOREIGN KEY (organizacion_id, modelo_id) REFERENCES public.modelos_riesgo(organizacion_id, id) ON DELETE RESTRICT;


--
-- Name: eventos_auditoria eventos_auditoria_organizacion_id_actor_id_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.eventos_auditoria
    ADD CONSTRAINT eventos_auditoria_organizacion_id_actor_id_fkey FOREIGN KEY (organizacion_id, actor_id) REFERENCES public.usuarios(organizacion_id, id) ON DELETE RESTRICT;


--
-- Name: eventos_auditoria eventos_auditoria_organizacion_id_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.eventos_auditoria
    ADD CONSTRAINT eventos_auditoria_organizacion_id_fkey FOREIGN KEY (organizacion_id) REFERENCES public.organizaciones(id) ON DELETE RESTRICT;


--
-- Name: eventos_plataforma eventos_plataforma_administrador_id_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.eventos_plataforma
    ADD CONSTRAINT eventos_plataforma_administrador_id_fkey FOREIGN KEY (administrador_id) REFERENCES public.administradores_plataforma(id) ON DELETE RESTRICT;


--
-- Name: eventos_plataforma eventos_plataforma_organizacion_id_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.eventos_plataforma
    ADD CONSTRAINT eventos_plataforma_organizacion_id_fkey FOREIGN KEY (organizacion_id) REFERENCES public.organizaciones(id) ON DELETE RESTRICT;


--
-- Name: evidencias evidencias_organizacion_id_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.evidencias
    ADD CONSTRAINT evidencias_organizacion_id_fkey FOREIGN KEY (organizacion_id) REFERENCES public.organizaciones(id) ON DELETE RESTRICT;


--
-- Name: evidencias evidencias_organizacion_id_incidente_id_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.evidencias
    ADD CONSTRAINT evidencias_organizacion_id_incidente_id_fkey FOREIGN KEY (organizacion_id, incidente_id) REFERENCES public.incidentes(organizacion_id, id) ON DELETE RESTRICT;


--
-- Name: evidencias evidencias_organizacion_id_subida_por_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.evidencias
    ADD CONSTRAINT evidencias_organizacion_id_subida_por_fkey FOREIGN KEY (organizacion_id, subida_por) REFERENCES public.usuarios(organizacion_id, id) ON DELETE RESTRICT;


--
-- Name: desafios_verificacion fk_desafios_factor; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.desafios_verificacion
    ADD CONSTRAINT fk_desafios_factor FOREIGN KEY (organizacion_id, usuario_id, factor_id) REFERENCES public.factores_mfa(organizacion_id, usuario_id, id) ON DELETE RESTRICT;


--
-- Name: desafios_verificacion fk_desafios_org; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.desafios_verificacion
    ADD CONSTRAINT fk_desafios_org FOREIGN KEY (organizacion_id) REFERENCES public.organizaciones(id) ON DELETE RESTRICT;


--
-- Name: desafios_verificacion fk_desafios_usuario; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.desafios_verificacion
    ADD CONSTRAINT fk_desafios_usuario FOREIGN KEY (organizacion_id, usuario_id) REFERENCES public.usuarios(organizacion_id, id) ON DELETE RESTRICT;


--
-- Name: factores_mfa fk_factores_mfa_org; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.factores_mfa
    ADD CONSTRAINT fk_factores_mfa_org FOREIGN KEY (organizacion_id) REFERENCES public.organizaciones(id) ON DELETE RESTRICT;


--
-- Name: factores_mfa fk_factores_mfa_usuario; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.factores_mfa
    ADD CONSTRAINT fk_factores_mfa_usuario FOREIGN KEY (organizacion_id, usuario_id) REFERENCES public.usuarios(organizacion_id, id) ON DELETE RESTRICT;


--
-- Name: historial_contrasenas fk_historial_password_org; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.historial_contrasenas
    ADD CONSTRAINT fk_historial_password_org FOREIGN KEY (organizacion_id) REFERENCES public.organizaciones(id) ON DELETE RESTRICT;


--
-- Name: historial_contrasenas fk_historial_password_usuario; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.historial_contrasenas
    ADD CONSTRAINT fk_historial_password_usuario FOREIGN KEY (organizacion_id, usuario_id) REFERENCES public.usuarios(organizacion_id, id) ON DELETE RESTRICT;


--
-- Name: politicas_autenticacion fk_politicas_auth_editor; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.politicas_autenticacion
    ADD CONSTRAINT fk_politicas_auth_editor FOREIGN KEY (organizacion_id, actualizada_por) REFERENCES public.usuarios(organizacion_id, id) ON DELETE RESTRICT;


--
-- Name: politicas_autenticacion fk_politicas_auth_organizacion; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.politicas_autenticacion
    ADD CONSTRAINT fk_politicas_auth_organizacion FOREIGN KEY (organizacion_id) REFERENCES public.organizaciones(id) ON DELETE RESTRICT;


--
-- Name: codigos_recuperacion_mfa fk_recuperacion_mfa_factor; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.codigos_recuperacion_mfa
    ADD CONSTRAINT fk_recuperacion_mfa_factor FOREIGN KEY (organizacion_id, usuario_id, factor_id) REFERENCES public.factores_mfa(organizacion_id, usuario_id, id) ON DELETE RESTRICT;


--
-- Name: codigos_recuperacion_mfa fk_recuperacion_mfa_org; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.codigos_recuperacion_mfa
    ADD CONSTRAINT fk_recuperacion_mfa_org FOREIGN KEY (organizacion_id) REFERENCES public.organizaciones(id) ON DELETE RESTRICT;


--
-- Name: codigos_recuperacion_mfa fk_recuperacion_mfa_usuario; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.codigos_recuperacion_mfa
    ADD CONSTRAINT fk_recuperacion_mfa_usuario FOREIGN KEY (organizacion_id, usuario_id) REFERENCES public.usuarios(organizacion_id, id) ON DELETE RESTRICT;


--
-- Name: usuarios fk_usuarios_deleted_by; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.usuarios
    ADD CONSTRAINT fk_usuarios_deleted_by FOREIGN KEY (organizacion_id, deleted_by) REFERENCES public.usuarios(organizacion_id, id) ON DELETE RESTRICT;


--
-- Name: fuentes_integracion fuentes_integracion_organizacion_id_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.fuentes_integracion
    ADD CONSTRAINT fuentes_integracion_organizacion_id_fkey FOREIGN KEY (organizacion_id) REFERENCES public.organizaciones(id) ON DELETE RESTRICT;


--
-- Name: incidente_senal incidente_senal_organizacion_id_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.incidente_senal
    ADD CONSTRAINT incidente_senal_organizacion_id_fkey FOREIGN KEY (organizacion_id) REFERENCES public.organizaciones(id) ON DELETE RESTRICT;


--
-- Name: incidente_senal incidente_senal_organizacion_id_incidente_id_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.incidente_senal
    ADD CONSTRAINT incidente_senal_organizacion_id_incidente_id_fkey FOREIGN KEY (organizacion_id, incidente_id) REFERENCES public.incidentes(organizacion_id, id) ON DELETE RESTRICT;


--
-- Name: incidente_senal incidente_senal_organizacion_id_senal_id_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.incidente_senal
    ADD CONSTRAINT incidente_senal_organizacion_id_senal_id_fkey FOREIGN KEY (organizacion_id, senal_id) REFERENCES public.senales(organizacion_id, id) ON DELETE RESTRICT;


--
-- Name: incidente_senal incidente_senal_organizacion_id_vinculada_por_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.incidente_senal
    ADD CONSTRAINT incidente_senal_organizacion_id_vinculada_por_fkey FOREIGN KEY (organizacion_id, vinculada_por) REFERENCES public.usuarios(organizacion_id, id) ON DELETE RESTRICT;


--
-- Name: incidentes incidentes_organizacion_id_activo_principal_id_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.incidentes
    ADD CONSTRAINT incidentes_organizacion_id_activo_principal_id_fkey FOREIGN KEY (organizacion_id, activo_principal_id) REFERENCES public.activos(organizacion_id, id) ON DELETE RESTRICT;


--
-- Name: incidentes incidentes_organizacion_id_categoria_id_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.incidentes
    ADD CONSTRAINT incidentes_organizacion_id_categoria_id_fkey FOREIGN KEY (organizacion_id, categoria_id) REFERENCES public.categorias_incidente(organizacion_id, id) ON DELETE RESTRICT;


--
-- Name: incidentes incidentes_organizacion_id_creado_por_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.incidentes
    ADD CONSTRAINT incidentes_organizacion_id_creado_por_fkey FOREIGN KEY (organizacion_id, creado_por) REFERENCES public.usuarios(organizacion_id, id) ON DELETE RESTRICT;


--
-- Name: incidentes incidentes_organizacion_id_deleted_by_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.incidentes
    ADD CONSTRAINT incidentes_organizacion_id_deleted_by_fkey FOREIGN KEY (organizacion_id, deleted_by) REFERENCES public.usuarios(organizacion_id, id) ON DELETE RESTRICT;


--
-- Name: incidentes incidentes_organizacion_id_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.incidentes
    ADD CONSTRAINT incidentes_organizacion_id_fkey FOREIGN KEY (organizacion_id) REFERENCES public.organizaciones(id) ON DELETE RESTRICT;


--
-- Name: incidentes incidentes_organizacion_id_responsable_id_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.incidentes
    ADD CONSTRAINT incidentes_organizacion_id_responsable_id_fkey FOREIGN KEY (organizacion_id, responsable_id) REFERENCES public.usuarios(organizacion_id, id) ON DELETE RESTRICT;


--
-- Name: invitaciones_admin invitaciones_admin_creada_por_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.invitaciones_admin
    ADD CONSTRAINT invitaciones_admin_creada_por_fkey FOREIGN KEY (creada_por) REFERENCES public.administradores_plataforma(id) ON DELETE RESTRICT;


--
-- Name: invitaciones_admin invitaciones_admin_organizacion_id_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.invitaciones_admin
    ADD CONSTRAINT invitaciones_admin_organizacion_id_fkey FOREIGN KEY (organizacion_id) REFERENCES public.organizaciones(id) ON DELETE RESTRICT;


--
-- Name: invitaciones_admin invitaciones_admin_organizacion_id_usuario_id_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.invitaciones_admin
    ADD CONSTRAINT invitaciones_admin_organizacion_id_usuario_id_fkey FOREIGN KEY (organizacion_id, usuario_id) REFERENCES public.usuarios(organizacion_id, id) ON DELETE RESTRICT;


--
-- Name: matriz_riesgo_celdas matriz_riesgo_celdas_modelo_id_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.matriz_riesgo_celdas
    ADD CONSTRAINT matriz_riesgo_celdas_modelo_id_fkey FOREIGN KEY (modelo_id) REFERENCES public.modelos_riesgo(id) ON DELETE RESTRICT;


--
-- Name: mensajes_ia mensajes_ia_organizacion_id_conversacion_id_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.mensajes_ia
    ADD CONSTRAINT mensajes_ia_organizacion_id_conversacion_id_fkey FOREIGN KEY (organizacion_id, conversacion_id) REFERENCES public.conversaciones_ia(organizacion_id, id) ON DELETE RESTRICT;


--
-- Name: mensajes_ia mensajes_ia_organizacion_id_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.mensajes_ia
    ADD CONSTRAINT mensajes_ia_organizacion_id_fkey FOREIGN KEY (organizacion_id) REFERENCES public.organizaciones(id) ON DELETE RESTRICT;


--
-- Name: mensajes_ia mensajes_ia_organizacion_id_resultado_ia_id_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.mensajes_ia
    ADD CONSTRAINT mensajes_ia_organizacion_id_resultado_ia_id_fkey FOREIGN KEY (organizacion_id, resultado_ia_id) REFERENCES public.resultados_ia(organizacion_id, id) ON DELETE RESTRICT;


--
-- Name: modelos_ia modelos_ia_organizacion_id_dataset_id_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.modelos_ia
    ADD CONSTRAINT modelos_ia_organizacion_id_dataset_id_fkey FOREIGN KEY (organizacion_id, dataset_id) REFERENCES public.conjuntos_datos_ia(organizacion_id, id) ON DELETE RESTRICT;


--
-- Name: modelos_ia modelos_ia_organizacion_id_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.modelos_ia
    ADD CONSTRAINT modelos_ia_organizacion_id_fkey FOREIGN KEY (organizacion_id) REFERENCES public.organizaciones(id) ON DELETE RESTRICT;


--
-- Name: modelos_riesgo modelos_riesgo_organizacion_id_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.modelos_riesgo
    ADD CONSTRAINT modelos_riesgo_organizacion_id_fkey FOREIGN KEY (organizacion_id) REFERENCES public.organizaciones(id) ON DELETE RESTRICT;


--
-- Name: notificaciones notificaciones_organizacion_id_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.notificaciones
    ADD CONSTRAINT notificaciones_organizacion_id_fkey FOREIGN KEY (organizacion_id) REFERENCES public.organizaciones(id) ON DELETE RESTRICT;


--
-- Name: notificaciones notificaciones_organizacion_id_incidente_id_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.notificaciones
    ADD CONSTRAINT notificaciones_organizacion_id_incidente_id_fkey FOREIGN KEY (organizacion_id, incidente_id) REFERENCES public.incidentes(organizacion_id, id) ON DELETE RESTRICT;


--
-- Name: notificaciones notificaciones_organizacion_id_usuario_destino_id_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.notificaciones
    ADD CONSTRAINT notificaciones_organizacion_id_usuario_destino_id_fkey FOREIGN KEY (organizacion_id, usuario_destino_id) REFERENCES public.usuarios(organizacion_id, id) ON DELETE RESTRICT;


--
-- Name: ordenes_correo ordenes_correo_organizacion_id_decidida_por_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.ordenes_correo
    ADD CONSTRAINT ordenes_correo_organizacion_id_decidida_por_fkey FOREIGN KEY (organizacion_id, decidida_por) REFERENCES public.usuarios(organizacion_id, id) ON DELETE RESTRICT;


--
-- Name: ordenes_correo ordenes_correo_organizacion_id_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.ordenes_correo
    ADD CONSTRAINT ordenes_correo_organizacion_id_fkey FOREIGN KEY (organizacion_id) REFERENCES public.organizaciones(id) ON DELETE RESTRICT;


--
-- Name: ordenes_correo ordenes_correo_organizacion_id_fuente_id_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.ordenes_correo
    ADD CONSTRAINT ordenes_correo_organizacion_id_fuente_id_fkey FOREIGN KEY (organizacion_id, fuente_id) REFERENCES public.fuentes_integracion(organizacion_id, id) ON DELETE RESTRICT;


--
-- Name: ordenes_correo ordenes_correo_organizacion_id_senal_id_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.ordenes_correo
    ADD CONSTRAINT ordenes_correo_organizacion_id_senal_id_fkey FOREIGN KEY (organizacion_id, senal_id) REFERENCES public.senales_correo(organizacion_id, senal_id) ON DELETE RESTRICT;


--
-- Name: ordenes_correo ordenes_correo_organizacion_id_solicitada_por_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.ordenes_correo
    ADD CONSTRAINT ordenes_correo_organizacion_id_solicitada_por_fkey FOREIGN KEY (organizacion_id, solicitada_por) REFERENCES public.usuarios(organizacion_id, id) ON DELETE RESTRICT;


--
-- Name: ordenes_correo ordenes_correo_tomada_por_credencial_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.ordenes_correo
    ADD CONSTRAINT ordenes_correo_tomada_por_credencial_fkey FOREIGN KEY (tomada_por_credencial) REFERENCES public.credenciales_fuente(id) ON DELETE RESTRICT;


--
-- Name: politicas_correo politicas_correo_organizacion_id_creada_por_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.politicas_correo
    ADD CONSTRAINT politicas_correo_organizacion_id_creada_por_fkey FOREIGN KEY (organizacion_id, creada_por) REFERENCES public.usuarios(organizacion_id, id) ON DELETE RESTRICT;


--
-- Name: politicas_correo politicas_correo_organizacion_id_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.politicas_correo
    ADD CONSTRAINT politicas_correo_organizacion_id_fkey FOREIGN KEY (organizacion_id) REFERENCES public.organizaciones(id) ON DELETE RESTRICT;


--
-- Name: politicas_correo politicas_correo_organizacion_id_fuente_id_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.politicas_correo
    ADD CONSTRAINT politicas_correo_organizacion_id_fuente_id_fkey FOREIGN KEY (organizacion_id, fuente_id) REFERENCES public.fuentes_integracion(organizacion_id, id) ON DELETE RESTRICT;


--
-- Name: politicas_retencion politicas_retencion_organizacion_id_creada_por_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.politicas_retencion
    ADD CONSTRAINT politicas_retencion_organizacion_id_creada_por_fkey FOREIGN KEY (organizacion_id, creada_por) REFERENCES public.usuarios(organizacion_id, id) ON DELETE RESTRICT;


--
-- Name: politicas_retencion politicas_retencion_organizacion_id_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.politicas_retencion
    ADD CONSTRAINT politicas_retencion_organizacion_id_fkey FOREIGN KEY (organizacion_id) REFERENCES public.organizaciones(id) ON DELETE RESTRICT;


--
-- Name: resultados_ia resultados_ia_organizacion_id_decision_por_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.resultados_ia
    ADD CONSTRAINT resultados_ia_organizacion_id_decision_por_fkey FOREIGN KEY (organizacion_id, decision_por) REFERENCES public.usuarios(organizacion_id, id) ON DELETE RESTRICT;


--
-- Name: resultados_ia resultados_ia_organizacion_id_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.resultados_ia
    ADD CONSTRAINT resultados_ia_organizacion_id_fkey FOREIGN KEY (organizacion_id) REFERENCES public.organizaciones(id) ON DELETE RESTRICT;


--
-- Name: resultados_ia resultados_ia_organizacion_id_incidente_id_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.resultados_ia
    ADD CONSTRAINT resultados_ia_organizacion_id_incidente_id_fkey FOREIGN KEY (organizacion_id, incidente_id) REFERENCES public.incidentes(organizacion_id, id) ON DELETE RESTRICT;


--
-- Name: resultados_ia resultados_ia_organizacion_id_modelo_id_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.resultados_ia
    ADD CONSTRAINT resultados_ia_organizacion_id_modelo_id_fkey FOREIGN KEY (organizacion_id, modelo_id) REFERENCES public.modelos_ia(organizacion_id, id) ON DELETE RESTRICT;


--
-- Name: resultados_ia resultados_ia_organizacion_id_senal_id_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.resultados_ia
    ADD CONSTRAINT resultados_ia_organizacion_id_senal_id_fkey FOREIGN KEY (organizacion_id, senal_id) REFERENCES public.senales(organizacion_id, id) ON DELETE RESTRICT;


--
-- Name: resultados_ia resultados_ia_organizacion_id_solicitado_por_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.resultados_ia
    ADD CONSTRAINT resultados_ia_organizacion_id_solicitado_por_fkey FOREIGN KEY (organizacion_id, solicitado_por) REFERENCES public.usuarios(organizacion_id, id) ON DELETE RESTRICT;


--
-- Name: rol_permisos rol_permisos_organizacion_id_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.rol_permisos
    ADD CONSTRAINT rol_permisos_organizacion_id_fkey FOREIGN KEY (organizacion_id) REFERENCES public.organizaciones(id) ON DELETE RESTRICT;


--
-- Name: rol_permisos rol_permisos_organizacion_id_rol_id_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.rol_permisos
    ADD CONSTRAINT rol_permisos_organizacion_id_rol_id_fkey FOREIGN KEY (organizacion_id, rol_id) REFERENCES public.roles(organizacion_id, id) ON DELETE RESTRICT;


--
-- Name: rol_permisos rol_permisos_permiso_id_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.rol_permisos
    ADD CONSTRAINT rol_permisos_permiso_id_fkey FOREIGN KEY (permiso_id) REFERENCES public.permisos(id) ON DELETE RESTRICT;


--
-- Name: roles roles_organizacion_id_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.roles
    ADD CONSTRAINT roles_organizacion_id_fkey FOREIGN KEY (organizacion_id) REFERENCES public.organizaciones(id) ON DELETE RESTRICT;


--
-- Name: senales_correo senales_correo_organizacion_id_fuente_id_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.senales_correo
    ADD CONSTRAINT senales_correo_organizacion_id_fuente_id_fkey FOREIGN KEY (organizacion_id, fuente_id) REFERENCES public.fuentes_integracion(organizacion_id, id) ON DELETE RESTRICT;


--
-- Name: senales_correo senales_correo_organizacion_id_senal_id_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.senales_correo
    ADD CONSTRAINT senales_correo_organizacion_id_senal_id_fkey FOREIGN KEY (organizacion_id, senal_id) REFERENCES public.senales(organizacion_id, id) ON DELETE RESTRICT;


--
-- Name: senales senales_organizacion_id_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.senales
    ADD CONSTRAINT senales_organizacion_id_fkey FOREIGN KEY (organizacion_id) REFERENCES public.organizaciones(id) ON DELETE RESTRICT;


--
-- Name: senales_wazuh senales_wazuh_organizacion_id_fuente_id_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.senales_wazuh
    ADD CONSTRAINT senales_wazuh_organizacion_id_fuente_id_fkey FOREIGN KEY (organizacion_id, fuente_id) REFERENCES public.fuentes_integracion(organizacion_id, id) ON DELETE RESTRICT;


--
-- Name: senales_wazuh senales_wazuh_organizacion_id_senal_id_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.senales_wazuh
    ADD CONSTRAINT senales_wazuh_organizacion_id_senal_id_fkey FOREIGN KEY (organizacion_id, senal_id) REFERENCES public.senales(organizacion_id, id) ON DELETE RESTRICT;


--
-- Name: sesiones sesiones_organizacion_id_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.sesiones
    ADD CONSTRAINT sesiones_organizacion_id_fkey FOREIGN KEY (organizacion_id) REFERENCES public.organizaciones(id) ON DELETE RESTRICT;


--
-- Name: sesiones sesiones_organizacion_id_usuario_id_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.sesiones
    ADD CONSTRAINT sesiones_organizacion_id_usuario_id_fkey FOREIGN KEY (organizacion_id, usuario_id) REFERENCES public.usuarios(organizacion_id, id) ON DELETE RESTRICT;


--
-- Name: sesiones_plataforma sesiones_plataforma_administrador_id_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.sesiones_plataforma
    ADD CONSTRAINT sesiones_plataforma_administrador_id_fkey FOREIGN KEY (administrador_id) REFERENCES public.administradores_plataforma(id) ON DELETE RESTRICT;


--
-- Name: usuario_roles usuario_roles_organizacion_id_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.usuario_roles
    ADD CONSTRAINT usuario_roles_organizacion_id_fkey FOREIGN KEY (organizacion_id) REFERENCES public.organizaciones(id) ON DELETE RESTRICT;


--
-- Name: usuario_roles usuario_roles_organizacion_id_rol_id_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.usuario_roles
    ADD CONSTRAINT usuario_roles_organizacion_id_rol_id_fkey FOREIGN KEY (organizacion_id, rol_id) REFERENCES public.roles(organizacion_id, id) ON DELETE RESTRICT;


--
-- Name: usuario_roles usuario_roles_organizacion_id_usuario_id_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.usuario_roles
    ADD CONSTRAINT usuario_roles_organizacion_id_usuario_id_fkey FOREIGN KEY (organizacion_id, usuario_id) REFERENCES public.usuarios(organizacion_id, id) ON DELETE RESTRICT;


--
-- Name: usuarios usuarios_organizacion_id_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.usuarios
    ADD CONSTRAINT usuarios_organizacion_id_fkey FOREIGN KEY (organizacion_id) REFERENCES public.organizaciones(id) ON DELETE RESTRICT;


--
-- Name: verificaciones_dominio verificaciones_dominio_organizacion_id_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.verificaciones_dominio
    ADD CONSTRAINT verificaciones_dominio_organizacion_id_fkey FOREIGN KEY (organizacion_id) REFERENCES public.organizaciones(id) ON DELETE RESTRICT;


--
-- Name: verificaciones_dominio verificaciones_dominio_solicitado_por_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.verificaciones_dominio
    ADD CONSTRAINT verificaciones_dominio_solicitado_por_fkey FOREIGN KEY (solicitado_por) REFERENCES public.administradores_plataforma(id) ON DELETE RESTRICT;


--
-- PostgreSQL database dump complete
--



SET client_min_messages = notice;
-- Verificacion del catalogo (misma consulta que backend/scripts/reconstruir-bd.ps1, mas las PK)
DO $$
DECLARE r text;
BEGIN
    SELECT (SELECT count(*) FROM pg_class WHERE relnamespace='public'::regnamespace AND relkind IN ('r','p')) || '/' ||
           (SELECT count(*) FROM pg_attribute a JOIN pg_class k ON k.oid=a.attrelid WHERE k.relnamespace='public'::regnamespace AND k.relkind IN ('r','p') AND a.attnum>0 AND NOT a.attisdropped) || '/' ||
           (SELECT count(*) FROM pg_constraint WHERE connamespace='public'::regnamespace AND contype='p') || '/' ||
           (SELECT count(*) FROM pg_constraint WHERE connamespace='public'::regnamespace AND contype='f') || '/' ||
           (SELECT count(*) FROM pg_index x JOIN pg_class k ON k.oid=x.indrelid WHERE k.relnamespace='public'::regnamespace) || '/' ||
           (SELECT count(*) FROM pg_trigger x JOIN pg_class k ON k.oid=x.tgrelid WHERE k.relnamespace='public'::regnamespace AND NOT x.tgisinternal) || '/' ||
           (SELECT count(*) FROM pg_proc WHERE pronamespace='public'::regnamespace)
      INTO r;
    IF r <> '49/596/49/126/157/33/13' THEN
        RAISE EXCEPTION 'Catalogo inesperado % (esperado 49/596/49/126/157/33/13)', r;
    END IF;
    RAISE NOTICE 'IncideSec esquema OFICIAL validado: 49 tablas, 596 columnas, 49 PK, 126 FK, 157 indices, 33 triggers, 13 funciones';
END
$$;
COMMIT;
