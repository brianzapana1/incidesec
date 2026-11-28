-- Catalogo canonico de SOLO LECTURA del esquema public (sin OIDs ni attnum: comparable entre bases).
\pset format unaligned
\pset tuples_only on
SELECT 'COL|' || c.relname || '|' || a.attname || '|' || format_type(a.atttypid, a.atttypmod) || '|' || a.attnotnull::text || '|' || coalesce(pg_get_expr(d.adbin, d.adrelid), '')
FROM pg_attribute a JOIN pg_class c ON c.oid = a.attrelid
LEFT JOIN pg_attrdef d ON d.adrelid = a.attrelid AND d.adnum = a.attnum
WHERE c.relnamespace = 'public'::regnamespace AND c.relkind IN ('r','p') AND a.attnum > 0 AND NOT a.attisdropped
UNION ALL
SELECT 'CON|' || c.relname || '|' || x.contype::text || '|' || pg_get_constraintdef(x.oid)
FROM pg_constraint x JOIN pg_class c ON c.oid = x.conrelid WHERE x.connamespace = 'public'::regnamespace
UNION ALL
SELECT 'IDX|' || regexp_replace(pg_get_indexdef(x.indexrelid), '^CREATE (UNIQUE )?INDEX \S+ ', 'CREATE \1INDEX ')
FROM pg_index x JOIN pg_class k ON k.oid = x.indrelid WHERE k.relnamespace = 'public'::regnamespace
UNION ALL
SELECT 'TRG|' || pg_get_triggerdef(t.oid) FROM pg_trigger t JOIN pg_class k ON k.oid = t.tgrelid
WHERE k.relnamespace = 'public'::regnamespace AND NOT t.tgisinternal
UNION ALL
SELECT 'FUN|' || p.proname || '|' || md5(p.prosrc) FROM pg_proc p WHERE p.pronamespace = 'public'::regnamespace
UNION ALL
SELECT 'EXT|' || extname FROM pg_extension
UNION ALL
SELECT 'CMT|' || c.relname || '|' || coalesce(a.attname, '') || '|' || md5(d.description)
FROM pg_description d JOIN pg_class c ON c.oid = d.objoid AND d.classoid = 'pg_class'::regclass
LEFT JOIN pg_attribute a ON a.attrelid = c.oid AND a.attnum = d.objsubid AND d.objsubid > 0
WHERE c.relnamespace = 'public'::regnamespace
ORDER BY 1;
