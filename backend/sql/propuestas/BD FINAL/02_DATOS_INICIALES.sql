-- =====================================================================================================================
-- IncideSec - BD FINAL - 02_DATOS_INICIALES.sql - DATOS MAESTROS de una instalacion nueva (no son datos de demostracion).
-- Se ejecuta DESPUES de 01_ESQUEMA_COMPLETO.sql. Repetible (ON CONFLICT (codigo) DO NOTHING) y en una sola transaccion.
-- Catalogo de permisos = Permisos.CATALOGO del backend (37; lo comprueba DatosMaestrosSqlTest). Incluye CORREO_LIBERAR_DIRECTO (V9).
-- NO crea organizaciones, roles, usuarios, categorias ni modelos de riesgo, y no contiene contrasenas, hashes, TOTP ni tokens.
--
-- Que se carga por SQL y que genera el backend (detalle en 03_DOCUMENTACION_BASE_DE_DATOS.md, secciones 6 y 7):
--   * SQL (este archivo): el catalogo GLOBAL de permisos. Es lo unico global que el backend necesita para arrancar.
--   * Estados, tipos de fuente, acciones SMTP, resultados SPF/DKIM/DMARC, categorias y veredictos de evaluaciones_correo:
--     son CHECK del esquema (01), no filas.
--   * SUPERADMIN: lo crea el bootstrap del backend (PlataformaConfig, -BootstrapSuperadmin) con contrasena temporal pedida en
--     pantalla y TOTP obligatorio; nunca un INSERT.
--   * Organizacion, rol ADMIN con todo el catalogo y su primer administrador: los crea el SUPERADMIN desde /plataforma
--     (invitacion de un solo uso, 72 h) o el bootstrap de organizacion de laboratorio; nunca un INSERT con contrasena fija.
--   * Categorias de incidente y modelo de riesgo 5x5: son POR ORGANIZACION (llevan organizacion_id). Los define cada
--     organizacion; plantillas en backend/sql/riesgos/ (umbrales pendientes de aprobacion academica) y la taxonomia propuesta.
--   * IA: los modelos (modelos_ia) se registran por organizacion al validarlos; no hay fila global obligatoria.
-- =====================================================================================================================
\set ON_ERROR_STOP on
BEGIN;

DO $pre$
BEGIN
  IF to_regclass('public.permisos') IS NULL OR to_regclass('public.evaluaciones_correo') IS NULL THEN
    RAISE EXCEPTION 'Datos iniciales: falta el esquema oficial (ejecute antes 01_ESQUEMA_COMPLETO.sql)';
  END IF;
END
$pre$;

INSERT INTO permisos (codigo, descripcion) VALUES
  ('USUARIOS_LEER', 'Listar usuarios de la organizacion'),
  ('USUARIOS_CREAR', 'Crear usuarios'),
  ('USUARIOS_EDITAR', 'Activar o desactivar usuarios'),
  ('ROLES_LEER', 'Listar roles y sus permisos'),
  ('ROLES_ASIGNAR', 'Asignar roles a usuarios'),
  ('ROLES_GESTIONAR', 'Crear roles y modificar sus permisos'),
  ('AUDITORIA_LEER', 'Consultar eventos de auditoria'),
  ('INCIDENTES_LEER', 'Listar y consultar incidentes de la organizacion'),
  ('INCIDENTES_CREAR', 'Registrar incidentes'),
  ('INCIDENTES_EDITAR', 'Modificar titulo, descripcion, categoria y activo de un incidente'),
  ('INCIDENTES_CAMBIAR_ESTADO', 'Cambiar el estado de un incidente'),
  ('INCIDENTES_ASIGNAR', 'Asignar el responsable de un incidente'),
  ('INCIDENTES_SEGUIMIENTO', 'Registrar acciones de seguimiento en un incidente'),
  ('RIESGOS_LEER', 'Consultar modelo, matriz y evaluaciones de riesgo'),
  ('RIESGOS_EVALUAR', 'Registrar evaluaciones de riesgo de incidentes'),
  ('ORGANIZACION_CONFIGURAR', 'Modificar nombre visible, colores, preferencias y logotipo de la organizacion'),
  ('EVIDENCIAS_LEER', 'Consultar y descargar evidencias de los incidentes'),
  ('EVIDENCIAS_GESTIONAR', 'Registrar evidencias y cambiar su estado de conservacion'),
  ('SEGURIDAD_LEER', 'Consultar la politica de autenticacion de la organizacion'),
  ('SEGURIDAD_CONFIGURAR', 'Modificar la politica de autenticacion de la organizacion'),
  ('FUENTES_LEER', 'Consultar las fuentes de integracion de la organizacion'),
  ('FUENTES_GESTIONAR', 'Registrar, modificar, activar y desactivar fuentes de integracion'),
  ('SENALES_LEER', 'Consultar la bandeja y el detalle tecnico de las senales de la organizacion'),
  ('SENALES_REVISAR', 'Marcar senales como revisadas, descartarlas, marcarlas como falso positivo o reabrirlas'),
  ('SENALES_ASOCIAR', 'Asociar y desasociar senales de incidentes de la organizacion'),
  ('SENALES_LEER_CONTENIDO', 'Ver el contenido sensible de las senales: remitentes, destinatarios, asuntos, payload y detalle tecnico completo'),
  ('AGENTES_LEER', 'Consultar los agentes Wazuh de la organizacion y su estado de vinculacion'),
  ('AGENTES_SOLICITAR', 'Solicitar la vinculacion de un agente Wazuh y asociarlo a un activo'),
  ('AGENTES_APROBAR', 'Aprobar, rechazar o revocar la vinculacion de agentes Wazuh'),
  ('IA_USAR', 'Solicitar sugerencias de IA (clasificacion, similares, resumen) y usar el asistente sobre datos autorizados'),
  ('IA_DECIDIR', 'Aceptar, modificar o rechazar sugerencias de IA con motivo registrado'),
  ('CORREO_POLITICAS_GESTIONAR', 'Crear y modificar politicas de correo del gateway (borradores)'),
  ('CORREO_POLITICAS_PUBLICAR', 'Publicar y desactivar politicas de correo en el gateway'),
  ('CORREO_RETENER', 'Ordenar la retencion de un correo en la cola del gateway'),
  ('CORREO_LIBERAR_SOLICITAR', 'Solicitar la liberacion de un correo retenido'),
  ('CORREO_LIBERAR_APROBAR', 'Aprobar o rechazar la liberacion de un correo retenido solicitada por otra persona'),
  ('CORREO_LIBERAR_DIRECTO', 'Liberar un correo retenido sin segunda aprobacion cuando la politica de la organizacion lo permite')
ON CONFLICT (codigo) DO NOTHING;

DO $post$
DECLARE n int;
BEGIN
  SELECT count(*) INTO n FROM permisos;
  IF n <> 37 THEN RAISE EXCEPTION 'Datos iniciales: se esperaban 37 permisos y hay %', n; END IF;
  RAISE NOTICE 'Datos iniciales cargados: 37 permisos en el catalogo. Siguiente paso: bootstrap del SUPERADMIN por el backend.';
END
$post$;
COMMIT;
