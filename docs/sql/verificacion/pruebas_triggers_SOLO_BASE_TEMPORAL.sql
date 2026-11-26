-- Pruebas FUNCIONALES de triggers y restricciones. SOLO en incidesec_restore_tmp; todo termina en ROLLBACK.
\set ON_ERROR_STOP 1
DO $g$ BEGIN IF current_database() <> 'incidesec_restore_tmp' THEN RAISE EXCEPTION 'solo incidesec_restore_tmp'; END IF; END $g$;
BEGIN;
CREATE FUNCTION pg_temp.debe_fallar(caso text, sentencia text, patron text) RETURNS void LANGUAGE plpgsql AS $f$
BEGIN
  BEGIN
    EXECUTE sentencia;
  EXCEPTION WHEN OTHERS THEN
    IF SQLERRM ~* patron THEN RAISE NOTICE 'OK   % (rechazado: %)', caso, SQLERRM; RETURN; END IF;
    RAISE EXCEPTION 'FALLO % : error inesperado %', caso, SQLERRM;
  END;
  RAISE EXCEPTION 'FALLO % : la sentencia se acepto', caso;
END $f$;

-- Datos de ensayo (dos organizaciones; nada sale de esta transaccion)
INSERT INTO organizaciones (id, nombre, dominio) VALUES
  ('00000000-0000-4000-8000-00000000000a', 'Ensayo A', 'a.ensayo.invalid'),
  ('00000000-0000-4000-8000-00000000000b', 'Ensayo B', 'b.ensayo.invalid');
INSERT INTO usuarios (id, organizacion_id, correo, nombre, password_hash) VALUES
  ('00000000-0000-4000-8000-0000000000a1', '00000000-0000-4000-8000-00000000000a', 'u@a.ensayo.invalid', 'Usuario A', 'hash-ensayo'),
  ('00000000-0000-4000-8000-0000000000b1', '00000000-0000-4000-8000-00000000000b', 'u@b.ensayo.invalid', 'Usuario B', 'hash-ensayo');
INSERT INTO fuentes_integracion (id, organizacion_id, tipo, clave, nombre, modo) VALUES
  ('00000000-0000-4000-8000-0000000000f1', '00000000-0000-4000-8000-00000000000a', 'WAZUH', 'wazuh-a', 'Wazuh A', 'PULL'),
  ('00000000-0000-4000-8000-0000000000f2', '00000000-0000-4000-8000-00000000000a', 'CORREO', 'correo-a', 'Correo A', 'PUSH');
INSERT INTO eventos_auditoria (id, organizacion_id, actor_id, accion, entidad) VALUES
  ('00000000-0000-4000-8000-0000000000e1', '00000000-0000-4000-8000-00000000000a', '00000000-0000-4000-8000-0000000000a1', 'ENSAYO', 'ensayo');
INSERT INTO historial_contrasenas (organizacion_id, usuario_id, password_hash) VALUES
  ('00000000-0000-4000-8000-00000000000a', '00000000-0000-4000-8000-0000000000a1', 'hash-anterior');
INSERT INTO politicas_autenticacion (organizacion_id, updated_at) VALUES ('00000000-0000-4000-8000-00000000000a', '2000-01-01');

SELECT pg_temp.debe_fallar('T01 trg_proteger_auditoria UPDATE', $$UPDATE eventos_auditoria SET accion = 'X'$$, 'conserva registros historicos');
SELECT pg_temp.debe_fallar('T02 trg_proteger_auditoria DELETE', $$DELETE FROM eventos_auditoria$$, 'conserva registros historicos');
SELECT pg_temp.debe_fallar('T03 trg_proteger_historial_contrasenas (V2) UPDATE', $$UPDATE historial_contrasenas SET password_hash = 'otro'$$, 'conserva registros historicos');
SELECT pg_temp.debe_fallar('T04 trg_proteger_historial_contrasenas (V2) DELETE', $$DELETE FROM historial_contrasenas$$, 'conserva registros historicos');
UPDATE politicas_autenticacion SET exigir_numeros = TRUE;
DO $t$ BEGIN IF (SELECT updated_at FROM politicas_autenticacion) <= '2000-01-02' THEN RAISE EXCEPTION 'FALLO T05'; END IF;
  RAISE NOTICE 'OK   T05 trg_politicas_autenticacion_updated (V2) renueva updated_at'; END $t$;
-- Esquema OFICIAL (BD FINAL = Incidesec_test, sin V3): la columna admite 12..128 con default 12 y rotacion 90; el minimo del sistema (15)
-- lo impone la aplicacion (PoliticaAutenticacion.getLongitudMinima = max(15, valor)). V3 (CHECK 15..128, defaults 15/30) sigue sin aplicar:
-- decision pendiente del propietario (doc 03 de BD FINAL, limitaciones). Esta prueba describe lo que el esquema REAL garantiza.
SELECT pg_temp.debe_fallar('T06 CHECK longitud_minima 12..128 (esquema oficial sin V3)', $$UPDATE politicas_autenticacion SET longitud_minima = 11$$, 'check');
DO $t$ BEGIN IF (SELECT longitud_minima FROM politicas_autenticacion) <> 12 OR (SELECT rotacion_intervalo_valor FROM politicas_autenticacion) <> 90 THEN RAISE EXCEPTION 'FALLO T07'; END IF;
  RAISE NOTICE 'OK   T07 valores por defecto del esquema oficial: longitud_minima=12 (la aplicacion eleva a 15) y rotacion=90'; END $t$;

-- V5 agentes_wazuh
SELECT pg_temp.debe_fallar('T08 trg_validar_agente_wazuh: fuente de tipo CORREO', $$INSERT INTO agentes_wazuh (organizacion_id, fuente_id, nombre_equipo, solicitado_por)
  VALUES ('00000000-0000-4000-8000-00000000000a', '00000000-0000-4000-8000-0000000000f2', 'PC-01', '00000000-0000-4000-8000-0000000000a1')$$, 'requiere una fuente de tipo WAZUH');
SELECT pg_temp.debe_fallar('T09 FK compuesta: organizacion B con la fuente de A', $$INSERT INTO agentes_wazuh (organizacion_id, fuente_id, nombre_equipo, solicitado_por)
  VALUES ('00000000-0000-4000-8000-00000000000b', '00000000-0000-4000-8000-0000000000f1', 'PC-B', '00000000-0000-4000-8000-0000000000b1')$$, 'foreign key|llave foranea|clave for|WAZUH');
INSERT INTO agentes_wazuh (id, organizacion_id, fuente_id, wazuh_agent_id, nombre_equipo, solicitado_por, updated_at)
  VALUES ('00000000-0000-4000-8000-0000000000c1', '00000000-0000-4000-8000-00000000000a', '00000000-0000-4000-8000-0000000000f1', '001', 'PC-01', '00000000-0000-4000-8000-0000000000a1', '2000-01-01');
DO $t$ BEGIN RAISE NOTICE 'OK   T10 alta valida de agente (fuente WAZUH de la misma organizacion)'; END $t$;
SELECT pg_temp.debe_fallar('T11 trg_proteger_agente_wazuh: SOLICITADO -> REVOCADO', $$UPDATE agentes_wazuh SET estado_vinculacion = 'REVOCADO', aprobado_por = '00000000-0000-4000-8000-0000000000a1', aprobado_at = now(),
  revocado_por = '00000000-0000-4000-8000-0000000000a1', revocado_at = now(), motivo_revocacion = 'x'$$, 'Transicion no permitida');
UPDATE agentes_wazuh SET estado_vinculacion = 'APROBADO', aprobado_por = '00000000-0000-4000-8000-0000000000a1', aprobado_at = now();
DO $t$ BEGIN IF (SELECT updated_at FROM agentes_wazuh) <= '2000-01-02' THEN RAISE EXCEPTION 'FALLO T12'; END IF;
  RAISE NOTICE 'OK   T12 SOLICITADO -> APROBADO aceptado y trg_agentes_wazuh_updated renueva updated_at'; END $t$;
SELECT pg_temp.debe_fallar('T13 trg_proteger_agente_wazuh: identidad aprobada inmutable', $$UPDATE agentes_wazuh SET wazuh_agent_id = '002'$$, 'no puede cambiar');
SELECT pg_temp.debe_fallar('T14 trg_proteger_agente_wazuh: DELETE', $$DELETE FROM agentes_wazuh$$, 'no se permite DELETE');
SELECT pg_temp.debe_fallar('T15 indice unico de agente vigente por fuente', $$INSERT INTO agentes_wazuh (organizacion_id, fuente_id, wazuh_agent_id, nombre_equipo, solicitado_por)
  VALUES ('00000000-0000-4000-8000-00000000000a', '00000000-0000-4000-8000-0000000000f1', '001', 'PC-01bis', '00000000-0000-4000-8000-0000000000a1')$$, 'ux_agentes_wazuh_vigente');

-- V4 credenciales_fuente
INSERT INTO credenciales_fuente (organizacion_id, fuente_id, identificador_publico, secreto_hash, creada_por)
  VALUES ('00000000-0000-4000-8000-00000000000a', '00000000-0000-4000-8000-0000000000f2', 'AbCdEf0123456789', repeat('a', 64), '00000000-0000-4000-8000-0000000000a1');
DO $t$ BEGIN RAISE NOTICE 'OK   T16 alta valida de credencial (solo huella SHA-256)'; END $t$;
SELECT pg_temp.debe_fallar('T17 CHECK secreto_hash hexadecimal de 64', $$INSERT INTO credenciales_fuente (organizacion_id, fuente_id, identificador_publico, secreto_hash, creada_por)
  VALUES ('00000000-0000-4000-8000-00000000000a', '00000000-0000-4000-8000-0000000000f2', 'AbCdEf0123456780', 'secreto-en-claro', '00000000-0000-4000-8000-0000000000a1')$$, 'check');
SELECT pg_temp.debe_fallar('T18 FK compuesta: credencial de B sobre la fuente de A', $$INSERT INTO credenciales_fuente (organizacion_id, fuente_id, identificador_publico, secreto_hash, creada_por)
  VALUES ('00000000-0000-4000-8000-00000000000b', '00000000-0000-4000-8000-0000000000f2', 'AbCdEf0123456781', repeat('b', 64), '00000000-0000-4000-8000-0000000000b1')$$, 'foreign key|llave foranea|clave for');
SELECT pg_temp.debe_fallar('T19 CHECK REVOCADA exige revocada_at/por', $$UPDATE credenciales_fuente SET estado = 'REVOCADA'$$, 'check');

-- Trigger updated_at de V1 (muestra) y append-only de acciones
UPDATE organizaciones SET updated_at = '2000-01-01' WHERE id = '00000000-0000-4000-8000-00000000000a';
DO $t$ BEGIN IF (SELECT updated_at FROM organizaciones WHERE id = '00000000-0000-4000-8000-00000000000a') <= '2000-01-02' THEN RAISE EXCEPTION 'FALLO T20'; END IF;
  RAISE NOTICE 'OK   T20 trg_org_updated fuerza updated_at = now() (incluso si se intenta fijar otro valor)'; END $t$;

-- V10 evaluaciones_correo (esquema OFICIAL de 49 tablas, BD FINAL): la decision preentrega no se borra, no se reescribe y es coherente
INSERT INTO senales (id, organizacion_id, fuente_tipo, titulo, fecha_evento) VALUES
  ('00000000-0000-4000-8000-0000000000d1', '00000000-0000-4000-8000-00000000000a', 'CORREO', 'Correo ENTREGAR (FILTRADO)', now());
INSERT INTO evaluaciones_correo (id, organizacion_id, fuente_id, smtp_queue_id, sha256, senal_id, entrada) VALUES
  ('00000000-0000-4000-8000-0000000000e2', '00000000-0000-4000-8000-00000000000a', '00000000-0000-4000-8000-0000000000f2',
   'ABCDEFGHIJ0123456789', repeat('c', 64), '00000000-0000-4000-8000-0000000000d1', '{}');
DO $t$ BEGIN RAISE NOTICE 'OK   T21 alta valida de evaluacion PENDIENTE'; END $t$;
SELECT pg_temp.debe_fallar('T22 CHECK veredicto coherente: ENTREGAR un PHISHING', $$UPDATE evaluaciones_correo SET estado = 'DECIDIDA', categoria = 'PHISHING',
  veredicto = 'ENTREGAR', version_motor = 'motor-correo-v1', decidida_at = now()$$, 'check');
SELECT pg_temp.debe_fallar('T23 CHECK DECIDIDA sin veredicto', $$UPDATE evaluaciones_correo SET estado = 'DECIDIDA'$$, 'check');
UPDATE evaluaciones_correo SET estado = 'DECIDIDA', categoria = 'PHISHING', veredicto = 'BLOQUEAR', version_motor = 'motor-correo-v1',
  decidida_at = now(), gateway_estado = 'PENDIENTE';
DO $t$ BEGIN RAISE NOTICE 'OK   T24 veredicto BLOQUEAR coherente aceptado'; END $t$;
SELECT pg_temp.debe_fallar('T25 trg_proteger_veredicto_correo: BLOQUEAR no pasa a ENTREGAR', $$UPDATE evaluaciones_correo SET veredicto = 'ENTREGAR', categoria = 'LEGITIMO'$$, 'no se modifica');
SELECT pg_temp.debe_fallar('T26 trg_proteger_veredicto_correo: identidad del mensaje inmutable', $$UPDATE evaluaciones_correo SET sha256 = repeat('d', 64)$$, 'no se modifica');
SELECT pg_temp.debe_fallar('T27 trg_proteger_evaluaciones_correo: DELETE', $$DELETE FROM evaluaciones_correo$$, 'conserva registros historicos');
SELECT pg_temp.debe_fallar('T28 FK compuesta: evaluacion de B con la fuente de A', $$INSERT INTO evaluaciones_correo (organizacion_id, fuente_id, smtp_queue_id, sha256, entrada)
  VALUES ('00000000-0000-4000-8000-00000000000b', '00000000-0000-4000-8000-0000000000f2', 'ZZZZZZZZZZ0123456789', repeat('e', 64), '{}')$$, 'foreign key|llave foranea|clave for');
SELECT pg_temp.debe_fallar('T29 unica evaluacion por mensaje de una fuente', $$INSERT INTO evaluaciones_correo (organizacion_id, fuente_id, smtp_queue_id, sha256, entrada)
  VALUES ('00000000-0000-4000-8000-00000000000a', '00000000-0000-4000-8000-0000000000f2', 'ABCDEFGHIJ0123456789', repeat('f', 64), '{}')$$, 'uq_evaluaciones_correo_mensaje');
ROLLBACK;
SELECT 'filas tras ROLLBACK: organizaciones=' || (SELECT count(*) FROM organizaciones) || ' agentes=' || (SELECT count(*) FROM agentes_wazuh);
