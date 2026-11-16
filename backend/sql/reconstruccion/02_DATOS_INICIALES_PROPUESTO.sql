-- INCIDESEC | 02: DATOS INICIALES DE UNA ORGANIZACION (categorias de incidente)
-- ESTADO: PREPARADO, NO EJECUTADO. La taxonomia es una PROPUESTA pendiente de aprobacion academica
--         (docs/ia/TAXONOMIA_RECOMENDADA_V2.md, eje A; hallazgo H-07 del plan maestro). No ejecutar hasta que se apruebe.
-- Por que existe: ningun script ni el bootstrap crea categorias_incidente; una instalacion nueva queda sin categorias.
-- Solo INSERT en categorias_incidente de UNA organizacion. No crea tablas, no borra ni modifica filas. Repetirlo no duplica:
-- un codigo que ya existe vigente en esa organizacion se omite. Una sola transaccion.
-- El catalogo es por organizacion (no hay catalogo global): se ejecuta una vez por cada organizacion creada con el bootstrap.
--
-- Uso (nunca en incidesec_dev; respaldo previo segun backend/sql/README.md si la base tiene datos):
--   psql -X -h localhost -U <usuario> -d <base> -v ON_ERROR_STOP=1 -v org_id=<UUID de la organizacion> -f 02_DATOS_INICIALES_PROPUESTO.sql

\set ON_ERROR_STOP on
\if :{?org_id}
\else
  \echo 'Falta -v org_id=<UUID>. Abortado.'
  \quit
\endif

SELECT current_database() <> 'incidesec_dev' AS bd_ok \gset
\if :bd_ok
\else
  \echo 'incidesec_dev no se escribe. Abortado: no se escribio nada.'
  \quit
\endif

BEGIN;

-- psql no interpola variables dentro de $...$: se pasa por un parametro de sesion local a la transaccion.
SELECT set_config('datos_iniciales.org_id', :'org_id', true);

DO $$
BEGIN
    IF NOT EXISTS (SELECT 1 FROM organizaciones WHERE id = current_setting('datos_iniciales.org_id')::uuid AND deleted_at IS NULL) THEN
        RAISE EXCEPTION 'La organizacion % no existe o esta eliminada', current_setting('datos_iniciales.org_id');
    END IF;
END $$;

INSERT INTO categorias_incidente (organizacion_id, codigo, nombre)
SELECT :'org_id'::uuid, v.codigo, v.nombre
  FROM (VALUES
        ('PHISHING', 'Phishing o suplantacion de identidad'),
        ('MALWARE', 'Codigo malicioso'),
        ('ACCESO_NO_AUTORIZADO', 'Acceso no autorizado'),
        ('USO_INDEBIDO_DE_DATOS', 'Uso indebido de datos'),
        ('VULNERABILIDAD_CONFIGURACION', 'Vulnerabilidad o configuracion insegura'),
        ('EVENTO_BENIGNO', 'Evento benigno (falso positivo documentado)')
       ) AS v(codigo, nombre)
 WHERE NOT EXISTS (SELECT 1 FROM categorias_incidente c
                    WHERE c.organizacion_id = :'org_id'::uuid AND lower(c.codigo) = lower(v.codigo) AND c.deleted_at IS NULL);

SELECT codigo, nombre FROM categorias_incidente WHERE organizacion_id = :'org_id'::uuid AND deleted_at IS NULL ORDER BY codigo;

COMMIT;
