SELECT 'COL|'||c.relname||'|'||a.attnum||'|'||a.attname||'|'||format_type(a.atttypid,a.atttypmod)||'|'||a.attnotnull||'|'||coalesce(pg_get_expr(d.adbin,d.adrelid),'')
 FROM pg_attribute a JOIN pg_class c ON c.oid=a.attrelid AND c.relkind='r' AND c.relnamespace='public'::regnamespace
 LEFT JOIN pg_attrdef d ON d.adrelid=a.attrelid AND d.adnum=a.attnum WHERE a.attnum>0 AND NOT a.attisdropped
UNION ALL SELECT 'CON|'||conrelid::regclass::text||'|'||conname||'|'||contype::text||'|'||pg_get_constraintdef(oid) FROM pg_constraint WHERE connamespace='public'::regnamespace
UNION ALL SELECT 'IDX|'||tablename||'|'||indexname||'|'||indexdef FROM pg_indexes WHERE schemaname='public'
UNION ALL SELECT 'TRG|'||tgrelid::regclass::text||'|'||tgname||'|'||pg_get_triggerdef(oid) FROM pg_trigger WHERE NOT tgisinternal AND tgrelid IN (SELECT oid FROM pg_class WHERE relnamespace='public'::regnamespace)
UNION ALL SELECT 'FUN|'||proname||'|'||md5(prosrc) FROM pg_proc WHERE pronamespace='public'::regnamespace
UNION ALL SELECT 'EXT|'||extname FROM pg_extension
ORDER BY 1;

