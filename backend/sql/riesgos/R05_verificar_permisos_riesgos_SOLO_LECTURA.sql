-- INCIDESEC | R05: VERIFICACION DE SOLO LECTURA DE LOS PERMISOS RIESGOS_* (no modifica nada)
-- Uso:  psql -h localhost -U <usuario> -d Incidesec_test -f R05_verificar_permisos_riesgos_SOLO_LECTURA.sql

SELECT current_database() AS base;   -- esperado: Incidesec_test

-- 1) Permisos en el catalogo global: esperado RIESGOS_EVALUAR y RIESGOS_LEER (2 filas) tras el bootstrap
SELECT codigo FROM permisos WHERE codigo LIKE 'RIESGOS\_%' ORDER BY codigo;

-- 2) Por organizacion: cuantos permisos RIESGOS_* tiene su rol ADMIN (esperado 2; 0 = falta el bootstrap)
SELECT o.id AS organizacion_id, o.dominio, r.codigo AS rol,
       count(p.id) FILTER (WHERE p.codigo LIKE 'RIESGOS\_%') AS permisos_riesgos
  FROM organizaciones o
  JOIN roles r ON r.organizacion_id = o.id AND lower(r.codigo) = 'admin' AND r.deleted_at IS NULL
  LEFT JOIN rol_permisos rp ON rp.organizacion_id = o.id AND rp.rol_id = r.id
  LEFT JOIN permisos p ON p.id = rp.permiso_id
 WHERE o.deleted_at IS NULL
 GROUP BY o.id, o.dominio, r.codigo ORDER BY o.dominio;

-- 3) Organizaciones cuyo ADMIN no tiene ALGUNO de los dos permisos (el bootstrap debe ejecutarse para cada una)
SELECT o.id, o.dominio FROM organizaciones o
 WHERE o.deleted_at IS NULL AND (
   SELECT count(DISTINCT p.codigo)
     FROM roles r JOIN rol_permisos rp ON rp.organizacion_id = r.organizacion_id AND rp.rol_id = r.id
     JOIN permisos p ON p.id = rp.permiso_id AND p.codigo IN ('RIESGOS_LEER', 'RIESGOS_EVALUAR')
    WHERE r.organizacion_id = o.id AND lower(r.codigo) = 'admin' AND r.deleted_at IS NULL) < 2;
