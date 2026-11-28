-- IncideSec: 02_DATOS_MAESTROS.sql - DATOS MAESTROS PERMANENTES de una instalación nueva (no son datos de demostración).
-- Se ejecuta DESPUÉS de 01_ESQUEMA_COMPLETO.sql. Copia de backend/sql/reconstruccion/01_DATOS_MAESTROS.sql: DatosMaestrosSqlTest exige que ambas coincidan con Permisos.CATALOGO.
-- Repetible: ON CONFLICT (codigo) DO NOTHING. No crea organizaciones, roles ni usuarios, ni contiene contraseñas, hashes, TOTP o tokens.
--
-- Qué es maestro y dónde vive (no se duplica aquí):
--   * Catálogo GLOBAL de permisos: este archivo. Debe coincidir con Permisos.CATALOGO (lo comprueba DatosMaestrosSqlTest).
--   * Estados de incidentes, señales, políticas, despliegues, órdenes, tipos de fuente, acciones SMTP y resultados SPF/DKIM/DMARC: son CHECK
--     del esquema (no tablas), así que no hay filas que cargar.
--   * Rol ADMIN de cada organización y su primer administrador: los crea el flujo de la aplicación (bootstrap de organización o alta de
--     organización por el SUPERADMIN con invitación), nunca un INSERT con contraseña fija.
--   * Categorías de incidente por organización: 02_DATOS_INICIALES_PROPUESTO.sql (taxonomía pendiente, H-07).
--   * Modelo de riesgo 5x5: backend/sql/riesgos/R01 y R02 (umbrales pendientes, H-02).
BEGIN;

DO $pre$
BEGIN
  IF to_regclass('public.permisos') IS NULL THEN RAISE EXCEPTION 'Datos maestros: falta el esquema (tabla permisos)'; END IF;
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
  ('CORREO_LIBERAR_APROBAR', 'Aprobar o rechazar la liberacion de un correo retenido solicitada por otra persona')
ON CONFLICT (codigo) DO NOTHING;

DO $post$
DECLARE n int;
BEGIN
  SELECT count(*) INTO n FROM permisos;
  IF n < 36 THEN RAISE EXCEPTION 'Datos maestros: se esperaban al menos 36 permisos y hay %', n; END IF;
  RAISE NOTICE 'Datos maestros cargados: % permisos en el catalogo.', n;
END
$post$;
COMMIT;
