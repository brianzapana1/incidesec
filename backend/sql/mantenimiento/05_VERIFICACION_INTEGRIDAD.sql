-- =====================================================================================================================
-- IncideSec - 05_VERIFICACION_INTEGRIDAD.sql (mantenimiento, esquema OFICIAL de 49 tablas: backend/sql/propuestas/BD FINAL)
-- Comprobaciones de SOLO LECTURA de una instalacion (cualquier base, tambien Incidesec_test). Version anterior (48 tablas): historica, en
-- docs/sql/BASE DE DATOS FINAL 48 TABLAS/.
-- Uso: psql -X -d <base> -f 05_VERIFICACION_INTEGRIDAD.sql
-- Cada fila muestra: comprobacion | resultado | esperado. "OK" o "FALLA" en la ultima columna. No escribe nada (transaccion de solo lectura).
-- =====================================================================================================================
\pset format aligned
BEGIN TRANSACTION READ ONLY;

WITH c AS (
  SELECT
    (SELECT count(*) FROM pg_class WHERE relnamespace='public'::regnamespace AND relkind IN ('r','p')) AS tablas,
    (SELECT count(*) FROM pg_attribute a JOIN pg_class k ON k.oid=a.attrelid
       WHERE k.relnamespace='public'::regnamespace AND k.relkind IN ('r','p') AND a.attnum>0 AND NOT a.attisdropped) AS columnas,
    (SELECT count(*) FROM pg_constraint WHERE connamespace='public'::regnamespace AND contype='f') AS fk,
    (SELECT count(*) FROM pg_index x JOIN pg_class k ON k.oid=x.indrelid WHERE k.relnamespace='public'::regnamespace) AS indices,
    (SELECT count(*) FROM pg_trigger x JOIN pg_class k ON k.oid=x.tgrelid WHERE k.relnamespace='public'::regnamespace AND NOT x.tgisinternal) AS triggers,
    (SELECT count(*) FROM pg_proc WHERE pronamespace='public'::regnamespace) AS funciones
)
-- 09 y 12 son AVISO, no FALLA: en una instalacion nueva deben dar 0, pero las pruebas de integracion crean organizaciones y usuarios sin rol en
-- Incidesec_test (comprobado el 2026-11-16: 25760 y 8748), y la aplicacion lo permite (un usuario sin rol no tiene permisos).
SELECT comprobacion, resultado, esperado,
       CASE WHEN resultado = esperado THEN 'OK' WHEN comprobacion LIKE '09%' OR comprobacion LIKE '12%' THEN 'AVISO' ELSE 'FALLA' END AS estado FROM (
  -- 1. Objetos (staging agrega trg_proteger_auditoria_truncate: 34 triggers es correcto alli)
  SELECT '01 catalogo tablas/columnas/FK/indices/triggers/funciones' AS comprobacion,
         tablas||'/'||columnas||'/'||fk||'/'||indices||'/'||triggers||'/'||funciones AS resultado,
         -- con 06_ROL_APLICACION.sql (trigger contra TRUNCATE de la auditoria) se esperan 34 triggers
         '49/596/126/157/' || CASE WHEN EXISTS (SELECT 1 FROM pg_trigger WHERE tgname = 'trg_proteger_auditoria_truncate') THEN 34 ELSE 33 END || '/13' AS esperado FROM c
  UNION ALL
  SELECT '02 restricciones NOT VALID (deben estar validadas)', count(*)::text, '0'
    FROM pg_constraint WHERE connamespace='public'::regnamespace AND NOT convalidated
  UNION ALL
  SELECT '03 triggers deshabilitados', count(*)::text, '0'
    FROM pg_trigger x JOIN pg_class k ON k.oid=x.tgrelid WHERE k.relnamespace='public'::regnamespace AND NOT x.tgisinternal AND x.tgenabled='D'
  UNION ALL
  -- 2. Catalogo global
  SELECT '04 permisos en el catalogo (exactamente 37 = Permisos.CATALOGO)', count(*)::text, '37' FROM permisos
  UNION ALL
  SELECT '05 permisos de correo (V8 + V9)', count(*)::text, '6' FROM permisos WHERE codigo LIKE 'CORREO\_%'
  UNION ALL
  -- V10: decision preentrega (los CHECK la hacen imposible; esto lo confirma sobre los datos existentes)
  SELECT '05b triggers de evaluaciones_correo (borrado y veredicto inmutable)', count(*)::text, '2'
    FROM pg_trigger WHERE tgrelid = to_regclass('public.evaluaciones_correo') AND NOT tgisinternal
  UNION ALL
  SELECT '05c veredictos incoherentes (spam/phishing/malware entregable)', count(*)::text, '0'
    FROM evaluaciones_correo WHERE veredicto IN ('ENTREGAR','RETENER_LIBERABLE') AND categoria <> 'LEGITIMO'
  UNION ALL
  SELECT '05d evaluaciones con senal de otra organizacion', count(*)::text, '0'
    FROM evaluaciones_correo e JOIN senales s ON s.id = e.senal_id WHERE s.organizacion_id <> e.organizacion_id
  UNION ALL
  -- 3. Aislamiento entre organizaciones: ninguna asignacion cruza organizaciones
  SELECT '06 usuario_roles con usuario de otra organizacion', count(*)::text, '0'
    FROM usuario_roles ur JOIN usuarios u ON u.id = ur.usuario_id WHERE u.organizacion_id <> ur.organizacion_id
  UNION ALL
  SELECT '07 usuario_roles con rol de otra organizacion', count(*)::text, '0'
    FROM usuario_roles ur JOIN roles r ON r.id = ur.rol_id WHERE r.organizacion_id <> ur.organizacion_id
  UNION ALL
  SELECT '08 rol_permisos con rol de otra organizacion', count(*)::text, '0'
    FROM rol_permisos rp JOIN roles r ON r.id = rp.rol_id WHERE r.organizacion_id <> rp.organizacion_id
  UNION ALL
  -- 4. Bootstrap y plataforma
  SELECT '09 organizaciones activas sin rol ADMIN', count(*)::text, '0'
    FROM organizaciones o WHERE o.activa AND o.deleted_at IS NULL
     AND NOT EXISTS (SELECT 1 FROM roles r WHERE r.organizacion_id = o.id AND r.codigo = 'ADMIN' AND r.deleted_at IS NULL)
  UNION ALL
  SELECT '10 dominios de organizacion duplicados (sin distinguir mayusculas)', count(*)::text, '0'
    FROM (SELECT lower(dominio) FROM organizaciones WHERE dominio IS NOT NULL GROUP BY 1 HAVING count(*) > 1) d
  UNION ALL
  SELECT '11 SUPERADMIN ACTIVO sin TOTP confirmado', count(*)::text, '0'
    FROM administradores_plataforma WHERE estado = 'ACTIVO' AND (totp_secreto_cifrado IS NULL OR totp_confirmado_at IS NULL)
  UNION ALL
  SELECT '12 usuarios activos sin ningun rol', count(*)::text, '0'
    FROM usuarios u WHERE u.activo AND u.deleted_at IS NULL AND NOT EXISTS (SELECT 1 FROM usuario_roles ur WHERE ur.usuario_id = u.id)
) t ORDER BY 1;

-- Informativo (no es fallo): cuantas organizaciones, usuarios y SUPERADMIN hay. Una instalacion nueva sin bootstrap da 0/0/0.
SELECT (SELECT count(*) FROM organizaciones) AS organizaciones, (SELECT count(*) FROM usuarios) AS usuarios,
       (SELECT count(*) FROM administradores_plataforma) AS superadmin,
       (SELECT string_agg(estado || '=' || n, ', ') FROM (SELECT estado, count(*) n FROM administradores_plataforma GROUP BY estado) s) AS superadmin_por_estado;

-- Compatibilidad con el backend: lo confirma el arranque real (ddl-auto=validate) en backend/scripts/reconstruir-bd.ps1 -BdFinal.
ROLLBACK;
