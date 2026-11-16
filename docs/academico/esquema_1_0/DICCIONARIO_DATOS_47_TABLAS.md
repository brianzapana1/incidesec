# Diccionario de datos — IncideSec Esquema Académico 1.0 (47 tablas)

> **Generado del catálogo físico**, no redactado a mano: base temporal instalada con `docs/sql/IncideSec_Esquema_Academico_1_0_47_Tablas_DESDE_CERO.sql` en PostgreSQL 18.3 el 2026-11-13 y eliminada después. Tipos con `format_type`, valores por defecto con `pg_get_expr`, restricciones con `pg_get_constraintdef`, índices con `pg_indexes` y triggers con `pg_get_triggerdef`. El **propósito** es el comentario que precede a cada `CREATE TABLE` en el DDL (V4/V5: cabecera de su archivo). Las **consideraciones de seguridad** se derivan del catálogo (columna `organizacion_id`, FK compuestas, columnas de huella o cifrado, triggers).
>
> Catálogo verificado: **47 tablas, 547 columnas, 115 FK, 144 índices, 29 triggers**. Diferencia conocida con `Incidesec_test`: V3 no aplicada allí (`politicas_autenticacion.longitud_minima` DEFAULT 12 y CHECK 12..128, `rotacion_intervalo_valor` DEFAULT 90; aquí 15, 15..128 y 30). Origen de cada tabla: V1 (39), V4, V5, V6 (5) y V7.

## Índice por dominio funcional

| Dominio | Tablas |
|---|---|
| Identidad, acceso y MFA | [`organizaciones`](#organizaciones), [`usuarios`](#usuarios), [`roles`](#roles), [`permisos`](#permisos), [`usuario_roles`](#usuario_roles), [`rol_permisos`](#rol_permisos), [`sesiones`](#sesiones), [`politicas_autenticacion`](#politicas_autenticacion), [`historial_contrasenas`](#historial_contrasenas), [`factores_mfa`](#factores_mfa), [`desafios_verificacion`](#desafios_verificacion), [`codigos_recuperacion_mfa`](#codigos_recuperacion_mfa) |
| Incidentes, riesgo y evidencias | [`activos`](#activos), [`categorias_incidente`](#categorias_incidente), [`incidentes`](#incidentes), [`modelos_riesgo`](#modelos_riesgo), [`matriz_riesgo_celdas`](#matriz_riesgo_celdas), [`evaluaciones_riesgo`](#evaluaciones_riesgo), [`acciones_seguimiento`](#acciones_seguimiento), [`evidencias`](#evidencias) |
| Senales e integraciones | [`fuentes_integracion`](#fuentes_integracion), [`ejecuciones_ingesta`](#ejecuciones_ingesta), [`senales`](#senales), [`incidente_senal`](#incidente_senal), [`senales_correo`](#senales_correo), [`adjuntos_correo`](#adjuntos_correo), [`senales_wazuh`](#senales_wazuh), [`politicas_correo`](#politicas_correo), [`despliegues_politica_correo`](#despliegues_politica_correo), [`credenciales_fuente`](#credenciales_fuente), [`agentes_wazuh`](#agentes_wazuh), [`credenciales_salientes_fuente`](#credenciales_salientes_fuente) |
| Inteligencia artificial (Nexo) | [`conjuntos_datos_ia`](#conjuntos_datos_ia), [`modelos_ia`](#modelos_ia), [`evaluaciones_ia`](#evaluaciones_ia), [`resultados_ia`](#resultados_ia), [`conversaciones_ia`](#conversaciones_ia), [`mensajes_ia`](#mensajes_ia) |
| Transversal | [`eventos_auditoria`](#eventos_auditoria), [`notificaciones`](#notificaciones), [`politicas_retencion`](#politicas_retencion), [`configuracion_organizacion`](#configuracion_organizacion) |
| Plataforma (SUPERADMIN) | [`administradores_plataforma`](#administradores_plataforma), [`sesiones_plataforma`](#sesiones_plataforma), [`eventos_plataforma`](#eventos_plataforma), [`verificaciones_dominio`](#verificaciones_dominio), [`invitaciones_admin`](#invitaciones_admin) |

## Identidad, acceso y MFA

### organizaciones

**Propósito:** ORGANIZACIONES  
**Origen:** V1 · **Columnas:** 7 · **FK:** 0 · **Índices:** 2 · **Triggers:** 1

| # | Columna | Tipo | Nulo | Predeterminado | Clave |
|---:|---|---|:---:|---|---|
| 1 | `id` | `uuid` | NO | `gen_random_uuid()` | PK |
| 2 | `nombre` | `character varying(160)` | NO |  |  |
| 3 | `dominio` | `character varying(255)` | sí |  |  |
| 4 | `activa` | `boolean` | NO | `true` |  |
| 5 | `created_at` | `timestamp with time zone` | NO | `now()` |  |
| 6 | `updated_at` | `timestamp with time zone` | NO | `now()` |  |
| 7 | `deleted_at` | `timestamp with time zone` | sí |  |  |

**Restricciones**

- PK `organizaciones_pkey`: `PRIMARY KEY (id)`
- CHECK `organizaciones_nombre_check`: `CHECK ((btrim((nombre)::text) <> ''::text))`

**Relaciones:** referencia a ninguna tabla; es referenciada por `acciones_seguimiento`(organizacion_id), `activos`(organizacion_id), `agentes_wazuh`(organizacion_id), `categorias_incidente`(organizacion_id), `codigos_recuperacion_mfa`(organizacion_id), `configuracion_organizacion`(organizacion_id), `conjuntos_datos_ia`(organizacion_id), `conversaciones_ia`(organizacion_id), `credenciales_fuente`(organizacion_id), `credenciales_salientes_fuente`(organizacion_id), `desafios_verificacion`(organizacion_id), `despliegues_politica_correo`(organizacion_id), `ejecuciones_ingesta`(organizacion_id), `evaluaciones_ia`(organizacion_id), `evaluaciones_riesgo`(organizacion_id), `eventos_auditoria`(organizacion_id), `eventos_plataforma`(organizacion_id), `evidencias`(organizacion_id), `factores_mfa`(organizacion_id), `fuentes_integracion`(organizacion_id), `historial_contrasenas`(organizacion_id), `incidente_senal`(organizacion_id), `incidentes`(organizacion_id), `invitaciones_admin`(organizacion_id), `mensajes_ia`(organizacion_id), `modelos_ia`(organizacion_id), `modelos_riesgo`(organizacion_id), `notificaciones`(organizacion_id), `politicas_autenticacion`(organizacion_id), `politicas_correo`(organizacion_id), `politicas_retencion`(organizacion_id), `resultados_ia`(organizacion_id), `rol_permisos`(organizacion_id), `roles`(organizacion_id), `senales`(organizacion_id), `sesiones`(organizacion_id), `usuario_roles`(organizacion_id), `usuarios`(organizacion_id), `verificaciones_dominio`(organizacion_id).

**Índices**

- `organizaciones_pkey`: `CREATE UNIQUE INDEX organizaciones_pkey ON organizaciones USING btree (id)`
- `ux_organizaciones_dominio_vigente`: `CREATE UNIQUE INDEX ux_organizaciones_dominio_vigente ON organizaciones USING btree (lower((dominio)::text)) WHERE ((dominio IS NOT NULL) AND (deleted_at IS NULL))`

**Triggers**

- `trg_org_updated` (función `fn_actualizar_updated_at`): `CREATE TRIGGER trg_org_updated BEFORE UPDATE ON organizaciones FOR EACH ROW EXECUTE FUNCTION fn_actualizar_updated_at()`

**Consideraciones de seguridad:** Catálogo global o de referencia, sin datos de una organización.

### usuarios

**Propósito:** USUARIOS  
**Origen:** V1 · **Columnas:** 13 · **FK:** 2 · **Índices:** 3 · **Triggers:** 1

| # | Columna | Tipo | Nulo | Predeterminado | Clave |
|---:|---|---|:---:|---|---|
| 1 | `id` | `uuid` | NO | `gen_random_uuid()` | PK |
| 2 | `organizacion_id` | `uuid` | NO |  | FK |
| 3 | `correo` | `character varying(320)` | NO |  |  |
| 4 | `nombre` | `character varying(160)` | NO |  |  |
| 5 | `password_hash` | `character varying(255)` | NO |  |  |
| 6 | `password_cambiada_at` | `timestamp with time zone` | sí |  |  |
| 7 | `cambio_password_obligatorio` | `boolean` | NO | `false` |  |
| 8 | `activo` | `boolean` | NO | `true` |  |
| 9 | `version` | `integer` | NO | `0` |  |
| 10 | `created_at` | `timestamp with time zone` | NO | `now()` |  |
| 11 | `updated_at` | `timestamp with time zone` | NO | `now()` |  |
| 12 | `deleted_at` | `timestamp with time zone` | sí |  |  |
| 13 | `deleted_by` | `uuid` | sí |  | FK |

**Restricciones**

- UNIQUE `uq_usuarios_organizacion_id`: `UNIQUE (organizacion_id, id)`
- PK `usuarios_pkey`: `PRIMARY KEY (id)`
- FK `fk_usuarios_deleted_by`: `FOREIGN KEY (organizacion_id, deleted_by) REFERENCES usuarios(organizacion_id, id) ON DELETE RESTRICT`
- FK `usuarios_organizacion_id_fkey`: `FOREIGN KEY (organizacion_id) REFERENCES organizaciones(id) ON DELETE RESTRICT`
- CHECK `usuarios_correo_check`: `CHECK ((btrim((correo)::text) <> ''::text))`
- CHECK `usuarios_nombre_check`: `CHECK ((btrim((nombre)::text) <> ''::text))`
- CHECK `usuarios_password_hash_check`: `CHECK ((btrim((password_hash)::text) <> ''::text))`
- CHECK `usuarios_version_check`: `CHECK ((version >= 0))`

**Relaciones:** referencia a `organizaciones`, `usuarios`; es referenciada por `acciones_seguimiento`(organizacion_id,actor_id), `agentes_wazuh`(organizacion_id,aprobado_por), `agentes_wazuh`(organizacion_id,revocado_por), `agentes_wazuh`(organizacion_id,solicitado_por), `codigos_recuperacion_mfa`(organizacion_id,usuario_id), `configuracion_organizacion`(organizacion_id,actualizada_por), `conversaciones_ia`(organizacion_id,usuario_id), `credenciales_fuente`(organizacion_id,creada_por), `credenciales_fuente`(organizacion_id,revocada_por), `credenciales_salientes_fuente`(organizacion_id,creada_por), `credenciales_salientes_fuente`(organizacion_id,revocada_por), `desafios_verificacion`(organizacion_id,usuario_id), `despliegues_politica_correo`(organizacion_id,solicitado_por), `evaluaciones_ia`(organizacion_id,evaluador_id), `evaluaciones_riesgo`(organizacion_id,evaluador_id), `eventos_auditoria`(organizacion_id,actor_id), `evidencias`(organizacion_id,subida_por), `factores_mfa`(organizacion_id,usuario_id), `historial_contrasenas`(organizacion_id,usuario_id), `incidente_senal`(organizacion_id,vinculada_por), `incidentes`(organizacion_id,creado_por), `incidentes`(organizacion_id,deleted_by), `incidentes`(organizacion_id,responsable_id), `invitaciones_admin`(organizacion_id,usuario_id), `notificaciones`(organizacion_id,usuario_destino_id), `politicas_autenticacion`(organizacion_id,actualizada_por), `politicas_correo`(organizacion_id,creada_por), `politicas_retencion`(organizacion_id,creada_por), `resultados_ia`(organizacion_id,decision_por), `resultados_ia`(organizacion_id,solicitado_por), `sesiones`(organizacion_id,usuario_id), `usuario_roles`(organizacion_id,usuario_id).

**Índices**

- `uq_usuarios_organizacion_id`: `CREATE UNIQUE INDEX uq_usuarios_organizacion_id ON usuarios USING btree (organizacion_id, id)`
- `usuarios_pkey`: `CREATE UNIQUE INDEX usuarios_pkey ON usuarios USING btree (id)`
- `ux_usuarios_correo_vigente`: `CREATE UNIQUE INDEX ux_usuarios_correo_vigente ON usuarios USING btree (organizacion_id, lower((correo)::text)) WHERE (deleted_at IS NULL)`

**Triggers**

- `trg_usuarios_updated` (función `fn_actualizar_updated_at`): `CREATE TRIGGER trg_usuarios_updated BEFORE UPDATE ON usuarios FOR EACH ROW EXECUTE FUNCTION fn_actualizar_updated_at()`

**Consideraciones de seguridad:** Pertenece a una organización (`organizacion_id`): la organización efectiva sale de la sesión; recurso ajeno = 404. FK compuestas con `organizacion_id` (`fk_usuarios_deleted_by`): impiden referenciar filas de otra organización. Guarda solo huellas/hash, nunca el valor en claro: `password_hash`.

### roles

**Propósito:** ROLES  
**Origen:** V1 · **Columnas:** 7 · **FK:** 1 · **Índices:** 3 · **Triggers:** 1

| # | Columna | Tipo | Nulo | Predeterminado | Clave |
|---:|---|---|:---:|---|---|
| 1 | `id` | `uuid` | NO | `gen_random_uuid()` | PK |
| 2 | `organizacion_id` | `uuid` | NO |  | FK |
| 3 | `codigo` | `character varying(60)` | NO |  |  |
| 4 | `nombre` | `character varying(100)` | NO |  |  |
| 5 | `created_at` | `timestamp with time zone` | NO | `now()` |  |
| 6 | `updated_at` | `timestamp with time zone` | NO | `now()` |  |
| 7 | `deleted_at` | `timestamp with time zone` | sí |  |  |

**Restricciones**

- UNIQUE `uq_roles_organizacion_id`: `UNIQUE (organizacion_id, id)`
- PK `roles_pkey`: `PRIMARY KEY (id)`
- FK `roles_organizacion_id_fkey`: `FOREIGN KEY (organizacion_id) REFERENCES organizaciones(id) ON DELETE RESTRICT`
- CHECK `roles_codigo_check`: `CHECK ((btrim((codigo)::text) <> ''::text))`
- CHECK `roles_nombre_check`: `CHECK ((btrim((nombre)::text) <> ''::text))`

**Relaciones:** referencia a `organizaciones`; es referenciada por `rol_permisos`(organizacion_id,rol_id), `usuario_roles`(organizacion_id,rol_id).

**Índices**

- `roles_pkey`: `CREATE UNIQUE INDEX roles_pkey ON roles USING btree (id)`
- `uq_roles_organizacion_id`: `CREATE UNIQUE INDEX uq_roles_organizacion_id ON roles USING btree (organizacion_id, id)`
- `ux_roles_codigo_vigente`: `CREATE UNIQUE INDEX ux_roles_codigo_vigente ON roles USING btree (organizacion_id, lower((codigo)::text)) WHERE (deleted_at IS NULL)`

**Triggers**

- `trg_roles_updated` (función `fn_actualizar_updated_at`): `CREATE TRIGGER trg_roles_updated BEFORE UPDATE ON roles FOR EACH ROW EXECUTE FUNCTION fn_actualizar_updated_at()`

**Consideraciones de seguridad:** Pertenece a una organización (`organizacion_id`): la organización efectiva sale de la sesión; recurso ajeno = 404.

### permisos

**Propósito:** PERMISOS (catalogo global)  
**Origen:** V1 · **Columnas:** 3 · **FK:** 0 · **Índices:** 2 · **Triggers:** 0

| # | Columna | Tipo | Nulo | Predeterminado | Clave |
|---:|---|---|:---:|---|---|
| 1 | `id` | `uuid` | NO | `gen_random_uuid()` | PK |
| 2 | `codigo` | `character varying(100)` | NO |  |  |
| 3 | `descripcion` | `character varying(300)` | sí |  |  |

**Restricciones**

- UNIQUE `permisos_codigo_key`: `UNIQUE (codigo)`
- PK `permisos_pkey`: `PRIMARY KEY (id)`
- CHECK `permisos_codigo_check`: `CHECK ((btrim((codigo)::text) <> ''::text))`

**Relaciones:** referencia a ninguna tabla; es referenciada por `rol_permisos`(permiso_id).

**Índices**

- `permisos_codigo_key`: `CREATE UNIQUE INDEX permisos_codigo_key ON permisos USING btree (codigo)`
- `permisos_pkey`: `CREATE UNIQUE INDEX permisos_pkey ON permisos USING btree (id)`

**Consideraciones de seguridad:** Catálogo global o de referencia, sin datos de una organización.

### usuario_roles

**Propósito:** USUARIO_ROLES  
**Origen:** V1 · **Columnas:** 4 · **FK:** 3 · **Índices:** 2 · **Triggers:** 0

| # | Columna | Tipo | Nulo | Predeterminado | Clave |
|---:|---|---|:---:|---|---|
| 1 | `organizacion_id` | `uuid` | NO |  | PK, FK |
| 2 | `usuario_id` | `uuid` | NO |  | PK, FK |
| 3 | `rol_id` | `uuid` | NO |  | PK, FK |
| 4 | `asignado_at` | `timestamp with time zone` | NO | `now()` |  |

**Restricciones**

- PK `usuario_roles_pkey`: `PRIMARY KEY (organizacion_id, usuario_id, rol_id)`
- FK `usuario_roles_organizacion_id_fkey`: `FOREIGN KEY (organizacion_id) REFERENCES organizaciones(id) ON DELETE RESTRICT`
- FK `usuario_roles_organizacion_id_rol_id_fkey`: `FOREIGN KEY (organizacion_id, rol_id) REFERENCES roles(organizacion_id, id) ON DELETE RESTRICT`
- FK `usuario_roles_organizacion_id_usuario_id_fkey`: `FOREIGN KEY (organizacion_id, usuario_id) REFERENCES usuarios(organizacion_id, id) ON DELETE RESTRICT`

**Relaciones:** referencia a `organizaciones`, `roles`, `usuarios`; es referenciada por ninguna.

**Índices**

- `ix_usuario_roles_rol`: `CREATE INDEX ix_usuario_roles_rol ON usuario_roles USING btree (organizacion_id, rol_id)`
- `usuario_roles_pkey`: `CREATE UNIQUE INDEX usuario_roles_pkey ON usuario_roles USING btree (organizacion_id, usuario_id, rol_id)`

**Consideraciones de seguridad:** Pertenece a una organización (`organizacion_id`): la organización efectiva sale de la sesión; recurso ajeno = 404. FK compuestas con `organizacion_id` (`usuario_roles_organizacion_id_rol_id_fkey`, `usuario_roles_organizacion_id_usuario_id_fkey`): impiden referenciar filas de otra organización.

### rol_permisos

**Propósito:** ROL_PERMISOS  
**Origen:** V1 · **Columnas:** 3 · **FK:** 3 · **Índices:** 1 · **Triggers:** 0

| # | Columna | Tipo | Nulo | Predeterminado | Clave |
|---:|---|---|:---:|---|---|
| 1 | `organizacion_id` | `uuid` | NO |  | PK, FK |
| 2 | `rol_id` | `uuid` | NO |  | PK, FK |
| 3 | `permiso_id` | `uuid` | NO |  | PK, FK |

**Restricciones**

- PK `rol_permisos_pkey`: `PRIMARY KEY (organizacion_id, rol_id, permiso_id)`
- FK `rol_permisos_organizacion_id_fkey`: `FOREIGN KEY (organizacion_id) REFERENCES organizaciones(id) ON DELETE RESTRICT`
- FK `rol_permisos_organizacion_id_rol_id_fkey`: `FOREIGN KEY (organizacion_id, rol_id) REFERENCES roles(organizacion_id, id) ON DELETE RESTRICT`
- FK `rol_permisos_permiso_id_fkey`: `FOREIGN KEY (permiso_id) REFERENCES permisos(id) ON DELETE RESTRICT`

**Relaciones:** referencia a `organizaciones`, `permisos`, `roles`; es referenciada por ninguna.

**Índices**

- `rol_permisos_pkey`: `CREATE UNIQUE INDEX rol_permisos_pkey ON rol_permisos USING btree (organizacion_id, rol_id, permiso_id)`

**Consideraciones de seguridad:** Pertenece a una organización (`organizacion_id`): la organización efectiva sale de la sesión; recurso ajeno = 404. FK compuestas con `organizacion_id` (`rol_permisos_organizacion_id_rol_id_fkey`): impiden referenciar filas de otra organización.

### sesiones

**Propósito:** SESIONES (guardar SOLO un hash del token)  
**Origen:** V1 · **Columnas:** 7 · **FK:** 2 · **Índices:** 3 · **Triggers:** 0

| # | Columna | Tipo | Nulo | Predeterminado | Clave |
|---:|---|---|:---:|---|---|
| 1 | `id` | `uuid` | NO | `gen_random_uuid()` | PK |
| 2 | `organizacion_id` | `uuid` | NO |  | FK |
| 3 | `usuario_id` | `uuid` | NO |  | FK |
| 4 | `token_hash` | `character varying(128)` | NO |  |  |
| 5 | `creada_at` | `timestamp with time zone` | NO | `now()` |  |
| 6 | `expira_at` | `timestamp with time zone` | NO |  |  |
| 7 | `revocada_at` | `timestamp with time zone` | sí |  |  |

**Restricciones**

- UNIQUE `sesiones_token_hash_key`: `UNIQUE (token_hash)`
- PK `sesiones_pkey`: `PRIMARY KEY (id)`
- FK `sesiones_organizacion_id_fkey`: `FOREIGN KEY (organizacion_id) REFERENCES organizaciones(id) ON DELETE RESTRICT`
- FK `sesiones_organizacion_id_usuario_id_fkey`: `FOREIGN KEY (organizacion_id, usuario_id) REFERENCES usuarios(organizacion_id, id) ON DELETE RESTRICT`
- CHECK `sesiones_check`: `CHECK ((expira_at > creada_at))`
- CHECK `sesiones_check1`: `CHECK (((revocada_at IS NULL) OR (revocada_at >= creada_at)))`

**Relaciones:** referencia a `organizaciones`, `usuarios`; es referenciada por ninguna.

**Índices**

- `ix_sesiones_usuario`: `CREATE INDEX ix_sesiones_usuario ON sesiones USING btree (organizacion_id, usuario_id, expira_at DESC)`
- `sesiones_pkey`: `CREATE UNIQUE INDEX sesiones_pkey ON sesiones USING btree (id)`
- `sesiones_token_hash_key`: `CREATE UNIQUE INDEX sesiones_token_hash_key ON sesiones USING btree (token_hash)`

**Consideraciones de seguridad:** Pertenece a una organización (`organizacion_id`): la organización efectiva sale de la sesión; recurso ajeno = 404. FK compuestas con `organizacion_id` (`sesiones_organizacion_id_usuario_id_fkey`): impiden referenciar filas de otra organización. Guarda solo huellas/hash, nunca el valor en claro: `token_hash`.

### politicas_autenticacion

**Propósito:** Politicas de autenticacion por organizacion (configurables).  
**Origen:** V1 · **Columnas:** 18 · **FK:** 2 · **Índices:** 1 · **Triggers:** 1

| # | Columna | Tipo | Nulo | Predeterminado | Clave |
|---:|---|---|:---:|---|---|
| 1 | `organizacion_id` | `uuid` | NO |  | PK, FK |
| 2 | `rotacion_habilitada` | `boolean` | NO | `false` |  |
| 3 | `rotacion_intervalo_valor` | `smallint` | NO | `30` |  |
| 4 | `rotacion_intervalo_unidad` | `character varying(6)` | NO | `'DIAS'::character varying` |  |
| 5 | `rotacion_activada_at` | `timestamp with time zone` | sí |  |  |
| 6 | `longitud_minima` | `smallint` | NO | `15` |  |
| 7 | `exigir_mayusculas` | `boolean` | NO | `false` |  |
| 8 | `exigir_minusculas` | `boolean` | NO | `false` |  |
| 9 | `exigir_numeros` | `boolean` | NO | `false` |  |
| 10 | `exigir_simbolos` | `boolean` | NO | `false` |  |
| 11 | `bloquear_reutilizacion` | `boolean` | NO | `false` |  |
| 12 | `historial_cantidad` | `smallint` | NO | `3` |  |
| 13 | `mfa_obligatorio` | `boolean` | NO | `false` |  |
| 14 | `totp_permitido` | `boolean` | NO | `false` |  |
| 15 | `correo_otp_permitido` | `boolean` | NO | `false` |  |
| 16 | `created_at` | `timestamp with time zone` | NO | `now()` |  |
| 17 | `updated_at` | `timestamp with time zone` | NO | `now()` |  |
| 18 | `actualizada_por` | `uuid` | sí |  | FK |

**Restricciones**

- PK `politicas_autenticacion_pkey`: `PRIMARY KEY (organizacion_id)`
- FK `fk_politicas_auth_editor`: `FOREIGN KEY (organizacion_id, actualizada_por) REFERENCES usuarios(organizacion_id, id) ON DELETE RESTRICT`
- FK `fk_politicas_auth_organizacion`: `FOREIGN KEY (organizacion_id) REFERENCES organizaciones(id) ON DELETE RESTRICT`
- CHECK `ck_politicas_auth_mfa_posible`: `CHECK (((NOT mfa_obligatorio) OR totp_permitido OR correo_otp_permitido))`
- CHECK `ck_politicas_auth_rotacion_activada`: `CHECK (((NOT rotacion_habilitada) OR (rotacion_activada_at IS NOT NULL)))`
- CHECK `politicas_autenticacion_historial_cantidad_check`: `CHECK (((historial_cantidad >= 1) AND (historial_cantidad <= 10)))`
- CHECK `politicas_autenticacion_longitud_minima_check`: `CHECK (((longitud_minima >= 15) AND (longitud_minima <= 128)))`
- CHECK `politicas_autenticacion_rotacion_intervalo_unidad_check`: `CHECK (((rotacion_intervalo_unidad)::text = ANY ((ARRAY['DIAS'::character varying, 'MESES'::character varying, 'ANIOS'::character varying])::text[])))`
- CHECK `politicas_autenticacion_rotacion_intervalo_valor_check`: `CHECK (((rotacion_intervalo_valor >= 1) AND (rotacion_intervalo_valor <= 3650)))`

**Relaciones:** referencia a `organizaciones`, `usuarios`; es referenciada por ninguna.

**Índices**

- `politicas_autenticacion_pkey`: `CREATE UNIQUE INDEX politicas_autenticacion_pkey ON politicas_autenticacion USING btree (organizacion_id)`

**Triggers**

- `trg_politicas_autenticacion_updated` (función `fn_actualizar_updated_at`): `CREATE TRIGGER trg_politicas_autenticacion_updated BEFORE UPDATE ON politicas_autenticacion FOR EACH ROW EXECUTE FUNCTION fn_actualizar_updated_at()`

**Consideraciones de seguridad:** Pertenece a una organización (`organizacion_id`): la organización efectiva sale de la sesión; recurso ajeno = 404. FK compuestas con `organizacion_id` (`fk_politicas_auth_editor`): impiden referenciar filas de otra organización.

### historial_contrasenas

**Propósito:** Historial de contrasenas: conservar hashes reemplazados, nunca contrasenas en claro.  
**Origen:** V1 · **Columnas:** 5 · **FK:** 2 · **Índices:** 2 · **Triggers:** 1

| # | Columna | Tipo | Nulo | Predeterminado | Clave |
|---:|---|---|:---:|---|---|
| 1 | `id` | `uuid` | NO | `gen_random_uuid()` | PK |
| 2 | `organizacion_id` | `uuid` | NO |  | FK |
| 3 | `usuario_id` | `uuid` | NO |  | FK |
| 4 | `password_hash` | `character varying(255)` | NO |  |  |
| 5 | `reemplazada_at` | `timestamp with time zone` | NO | `now()` |  |

**Restricciones**

- PK `historial_contrasenas_pkey`: `PRIMARY KEY (id)`
- FK `fk_historial_password_org`: `FOREIGN KEY (organizacion_id) REFERENCES organizaciones(id) ON DELETE RESTRICT`
- FK `fk_historial_password_usuario`: `FOREIGN KEY (organizacion_id, usuario_id) REFERENCES usuarios(organizacion_id, id) ON DELETE RESTRICT`
- CHECK `historial_contrasenas_password_hash_check`: `CHECK ((btrim((password_hash)::text) <> ''::text))`

**Relaciones:** referencia a `organizaciones`, `usuarios`; es referenciada por ninguna.

**Índices**

- `historial_contrasenas_pkey`: `CREATE UNIQUE INDEX historial_contrasenas_pkey ON historial_contrasenas USING btree (id)`
- `ix_historial_password_usuario_fecha`: `CREATE INDEX ix_historial_password_usuario_fecha ON historial_contrasenas USING btree (organizacion_id, usuario_id, reemplazada_at DESC)`

**Triggers**

- `trg_proteger_historial_contrasenas` (función `fn_impedir_modificacion_historial`): `CREATE TRIGGER trg_proteger_historial_contrasenas BEFORE DELETE OR UPDATE ON historial_contrasenas FOR EACH ROW EXECUTE FUNCTION fn_impedir_modificacion_historial()`

**Consideraciones de seguridad:** Pertenece a una organización (`organizacion_id`): la organización efectiva sale de la sesión; recurso ajeno = 404. FK compuestas con `organizacion_id` (`fk_historial_password_usuario`): impiden referenciar filas de otra organización. Guarda solo huellas/hash, nunca el valor en claro: `password_hash`. Protección de historial o integridad por trigger: `trg_proteger_historial_contrasenas`.

### factores_mfa

**Propósito:** Factores MFA inscritos. Solo TOTP exige secreto cifrado; correo usa direccion verificada.  
**Origen:** V1 · **Columnas:** 12 · **FK:** 2 · **Índices:** 3 · **Triggers:** 0

| # | Columna | Tipo | Nulo | Predeterminado | Clave |
|---:|---|---|:---:|---|---|
| 1 | `id` | `uuid` | NO | `gen_random_uuid()` | PK |
| 2 | `organizacion_id` | `uuid` | NO |  | FK |
| 3 | `usuario_id` | `uuid` | NO |  | FK |
| 4 | `tipo` | `character varying(12)` | NO |  |  |
| 5 | `secreto_cifrado` | `bytea` | sí |  |  |
| 6 | `clave_cifrado_version` | `character varying(80)` | sí |  |  |
| 7 | `estado` | `character varying(12)` | NO | `'PENDIENTE'::character varying` |  |
| 8 | `creado_at` | `timestamp with time zone` | NO | `now()` |  |
| 9 | `confirmado_at` | `timestamp with time zone` | sí |  |  |
| 10 | `revocado_at` | `timestamp with time zone` | sí |  |  |
| 11 | `ultimo_uso_at` | `timestamp with time zone` | sí |  |  |
| 12 | `version` | `integer` | NO | `0` |  |

**Restricciones**

- UNIQUE `uq_factores_mfa_tenant_user_id`: `UNIQUE (organizacion_id, usuario_id, id)`
- PK `factores_mfa_pkey`: `PRIMARY KEY (id)`
- FK `fk_factores_mfa_org`: `FOREIGN KEY (organizacion_id) REFERENCES organizaciones(id) ON DELETE RESTRICT`
- FK `fk_factores_mfa_usuario`: `FOREIGN KEY (organizacion_id, usuario_id) REFERENCES usuarios(organizacion_id, id) ON DELETE RESTRICT`
- CHECK `ck_factores_mfa_activo_confirmado`: `CHECK ((((estado)::text <> 'ACTIVO'::text) OR (confirmado_at IS NOT NULL)))`
- CHECK `ck_factores_mfa_secreto`: `CHECK (((((tipo)::text = 'TOTP'::text) AND (secreto_cifrado IS NOT NULL) AND (clave_cifrado_version IS NOT NULL)) OR (((tipo)::text = 'CORREO'::text) AND (secreto_cifrado IS NULL) AND (clave_cifrado_version IS NULL))))`
- CHECK `factores_mfa_estado_check`: `CHECK (((estado)::text = ANY ((ARRAY['PENDIENTE'::character varying, 'ACTIVO'::character varying, 'REVOCADO'::character varying])::text[])))`
- CHECK `factores_mfa_tipo_check`: `CHECK (((tipo)::text = ANY ((ARRAY['TOTP'::character varying, 'CORREO'::character varying])::text[])))`
- CHECK `factores_mfa_version_check`: `CHECK ((version >= 0))`

**Relaciones:** referencia a `organizaciones`, `usuarios`; es referenciada por `codigos_recuperacion_mfa`(organizacion_id,usuario_id,factor_id), `desafios_verificacion`(organizacion_id,usuario_id,factor_id).

**Índices**

- `factores_mfa_pkey`: `CREATE UNIQUE INDEX factores_mfa_pkey ON factores_mfa USING btree (id)`
- `uq_factores_mfa_tenant_user_id`: `CREATE UNIQUE INDEX uq_factores_mfa_tenant_user_id ON factores_mfa USING btree (organizacion_id, usuario_id, id)`
- `ux_factores_mfa_usuario_tipo_vigente`: `CREATE UNIQUE INDEX ux_factores_mfa_usuario_tipo_vigente ON factores_mfa USING btree (organizacion_id, usuario_id, tipo) WHERE ((estado)::text = ANY ((ARRAY['PENDIENTE'::character varying, 'ACTIVO'::character varying])::text[]))`

**Consideraciones de seguridad:** Pertenece a una organización (`organizacion_id`): la organización efectiva sale de la sesión; recurso ajeno = 404. FK compuestas con `organizacion_id` (`fk_factores_mfa_usuario`): impiden referenciar filas de otra organización. Guarda solo cifrado (la clave está fuera de la base): `secreto_cifrado`, `clave_cifrado_version`.

### desafios_verificacion

**Propósito:** Desafios de verificacion: caducidad e intentos controlados.  
**Origen:** V1 · **Columnas:** 14 · **FK:** 3 · **Índices:** 2 · **Triggers:** 0

| # | Columna | Tipo | Nulo | Predeterminado | Clave |
|---:|---|---|:---:|---|---|
| 1 | `id` | `uuid` | NO | `gen_random_uuid()` | PK |
| 2 | `organizacion_id` | `uuid` | NO |  | FK |
| 3 | `usuario_id` | `uuid` | NO |  | FK |
| 4 | `factor_id` | `uuid` | sí |  | FK |
| 5 | `finalidad` | `character varying(24)` | NO |  |  |
| 6 | `codigo_hash` | `character varying(255)` | NO |  |  |
| 7 | `expira_at` | `timestamp with time zone` | NO |  |  |
| 8 | `intentos` | `smallint` | NO | `0` |  |
| 9 | `max_intentos` | `smallint` | NO | `5` |  |
| 10 | `reenvios` | `smallint` | NO | `0` |  |
| 11 | `max_reenvios` | `smallint` | NO | `3` |  |
| 12 | `consumido_at` | `timestamp with time zone` | sí |  |  |
| 13 | `invalidado_at` | `timestamp with time zone` | sí |  |  |
| 14 | `creado_at` | `timestamp with time zone` | NO | `now()` |  |

**Restricciones**

- PK `desafios_verificacion_pkey`: `PRIMARY KEY (id)`
- FK `fk_desafios_factor`: `FOREIGN KEY (organizacion_id, usuario_id, factor_id) REFERENCES factores_mfa(organizacion_id, usuario_id, id) ON DELETE RESTRICT`
- FK `fk_desafios_org`: `FOREIGN KEY (organizacion_id) REFERENCES organizaciones(id) ON DELETE RESTRICT`
- FK `fk_desafios_usuario`: `FOREIGN KEY (organizacion_id, usuario_id) REFERENCES usuarios(organizacion_id, id) ON DELETE RESTRICT`
- CHECK `ck_desafios_consumido`: `CHECK (((consumido_at IS NULL) OR (consumido_at >= creado_at)))`
- CHECK `ck_desafios_fechas`: `CHECK ((expira_at > creado_at))`
- CHECK `ck_desafios_intentos`: `CHECK ((intentos <= max_intentos))`
- CHECK `ck_desafios_invalidado`: `CHECK (((invalidado_at IS NULL) OR (invalidado_at >= creado_at)))`
- CHECK `ck_desafios_reenvios`: `CHECK ((reenvios <= max_reenvios))`
- CHECK `desafios_verificacion_codigo_hash_check`: `CHECK ((btrim((codigo_hash)::text) <> ''::text))`
- CHECK `desafios_verificacion_finalidad_check`: `CHECK (((finalidad)::text = ANY ((ARRAY['MFA_LOGIN'::character varying, 'MFA_ALTA'::character varying, 'CAMBIO_PASSWORD'::character varying, 'RECUPERACION'::character varying, 'VERIFICAR_CORREO'::character varying])::text[])))`
- CHECK `desafios_verificacion_intentos_check`: `CHECK ((intentos >= 0))`
- CHECK `desafios_verificacion_max_intentos_check`: `CHECK (((max_intentos >= 1) AND (max_intentos <= 20)))`
- CHECK `desafios_verificacion_max_reenvios_check`: `CHECK (((max_reenvios >= 0) AND (max_reenvios <= 10)))`
- CHECK `desafios_verificacion_reenvios_check`: `CHECK ((reenvios >= 0))`

**Relaciones:** referencia a `factores_mfa`, `organizaciones`, `usuarios`; es referenciada por ninguna.

**Índices**

- `desafios_verificacion_pkey`: `CREATE UNIQUE INDEX desafios_verificacion_pkey ON desafios_verificacion USING btree (id)`
- `ix_desafios_usuario_pendientes`: `CREATE INDEX ix_desafios_usuario_pendientes ON desafios_verificacion USING btree (organizacion_id, usuario_id, expira_at DESC) WHERE ((consumido_at IS NULL) AND (invalidado_at IS NULL))`

**Consideraciones de seguridad:** Pertenece a una organización (`organizacion_id`): la organización efectiva sale de la sesión; recurso ajeno = 404. FK compuestas con `organizacion_id` (`fk_desafios_factor`, `fk_desafios_usuario`): impiden referenciar filas de otra organización. Guarda solo huellas/hash, nunca el valor en claro: `codigo_hash`.

### codigos_recuperacion_mfa

**Propósito:** Codigos de recuperacion de MFA: hash por codigo y uso unico.  
**Origen:** V1 · **Columnas:** 8 · **FK:** 3 · **Índices:** 2 · **Triggers:** 0

| # | Columna | Tipo | Nulo | Predeterminado | Clave |
|---:|---|---|:---:|---|---|
| 1 | `id` | `uuid` | NO | `gen_random_uuid()` | PK |
| 2 | `organizacion_id` | `uuid` | NO |  | FK |
| 3 | `usuario_id` | `uuid` | NO |  | FK |
| 4 | `factor_id` | `uuid` | NO |  | FK |
| 5 | `codigo_hash` | `character varying(255)` | NO |  |  |
| 6 | `creado_at` | `timestamp with time zone` | NO | `now()` |  |
| 7 | `usado_at` | `timestamp with time zone` | sí |  |  |
| 8 | `revocado_at` | `timestamp with time zone` | sí |  |  |

**Restricciones**

- PK `codigos_recuperacion_mfa_pkey`: `PRIMARY KEY (id)`
- FK `fk_recuperacion_mfa_factor`: `FOREIGN KEY (organizacion_id, usuario_id, factor_id) REFERENCES factores_mfa(organizacion_id, usuario_id, id) ON DELETE RESTRICT`
- FK `fk_recuperacion_mfa_org`: `FOREIGN KEY (organizacion_id) REFERENCES organizaciones(id) ON DELETE RESTRICT`
- FK `fk_recuperacion_mfa_usuario`: `FOREIGN KEY (organizacion_id, usuario_id) REFERENCES usuarios(organizacion_id, id) ON DELETE RESTRICT`
- CHECK `ck_recuperacion_mfa_revocado`: `CHECK (((revocado_at IS NULL) OR (revocado_at >= creado_at)))`
- CHECK `ck_recuperacion_mfa_usado`: `CHECK (((usado_at IS NULL) OR (usado_at >= creado_at)))`
- CHECK `codigos_recuperacion_mfa_codigo_hash_check`: `CHECK ((btrim((codigo_hash)::text) <> ''::text))`

**Relaciones:** referencia a `factores_mfa`, `organizaciones`, `usuarios`; es referenciada por ninguna.

**Índices**

- `codigos_recuperacion_mfa_pkey`: `CREATE UNIQUE INDEX codigos_recuperacion_mfa_pkey ON codigos_recuperacion_mfa USING btree (id)`
- `ix_recuperacion_mfa_usuario`: `CREATE INDEX ix_recuperacion_mfa_usuario ON codigos_recuperacion_mfa USING btree (organizacion_id, usuario_id, usado_at)`

**Consideraciones de seguridad:** Pertenece a una organización (`organizacion_id`): la organización efectiva sale de la sesión; recurso ajeno = 404. FK compuestas con `organizacion_id` (`fk_recuperacion_mfa_factor`, `fk_recuperacion_mfa_usuario`): impiden referenciar filas de otra organización. Guarda solo huellas/hash, nunca el valor en claro: `codigo_hash`.

## Incidentes, riesgo y evidencias

### activos

**Propósito:** ACTIVOS  
**Origen:** V1 · **Columnas:** 9 · **FK:** 1 · **Índices:** 3 · **Triggers:** 1

| # | Columna | Tipo | Nulo | Predeterminado | Clave |
|---:|---|---|:---:|---|---|
| 1 | `id` | `uuid` | NO | `gen_random_uuid()` | PK |
| 2 | `organizacion_id` | `uuid` | NO |  | FK |
| 3 | `nombre` | `character varying(160)` | NO |  |  |
| 4 | `tipo` | `character varying(60)` | NO |  |  |
| 5 | `ip` | `inet` | sí |  |  |
| 6 | `wazuh_agent_id` | `character varying(100)` | sí |  |  |
| 7 | `created_at` | `timestamp with time zone` | NO | `now()` |  |
| 8 | `updated_at` | `timestamp with time zone` | NO | `now()` |  |
| 9 | `deleted_at` | `timestamp with time zone` | sí |  |  |

**Restricciones**

- UNIQUE `uq_activos_organizacion_id`: `UNIQUE (organizacion_id, id)`
- PK `activos_pkey`: `PRIMARY KEY (id)`
- FK `activos_organizacion_id_fkey`: `FOREIGN KEY (organizacion_id) REFERENCES organizaciones(id) ON DELETE RESTRICT`
- CHECK `activos_nombre_check`: `CHECK ((btrim((nombre)::text) <> ''::text))`

**Relaciones:** referencia a `organizaciones`; es referenciada por `agentes_wazuh`(organizacion_id,activo_id), `incidentes`(organizacion_id,activo_principal_id).

**Índices**

- `activos_pkey`: `CREATE UNIQUE INDEX activos_pkey ON activos USING btree (id)`
- `ix_activos_wazuh_agent`: `CREATE INDEX ix_activos_wazuh_agent ON activos USING btree (organizacion_id, wazuh_agent_id) WHERE ((wazuh_agent_id IS NOT NULL) AND (deleted_at IS NULL))`
- `uq_activos_organizacion_id`: `CREATE UNIQUE INDEX uq_activos_organizacion_id ON activos USING btree (organizacion_id, id)`

**Triggers**

- `trg_activos_updated` (función `fn_actualizar_updated_at`): `CREATE TRIGGER trg_activos_updated BEFORE UPDATE ON activos FOR EACH ROW EXECUTE FUNCTION fn_actualizar_updated_at()`

**Consideraciones de seguridad:** Pertenece a una organización (`organizacion_id`): la organización efectiva sale de la sesión; recurso ajeno = 404.

### categorias_incidente

**Propósito:** CATEGORIAS_INCIDENTE  
**Origen:** V1 · **Columnas:** 5 · **FK:** 1 · **Índices:** 3 · **Triggers:** 0

| # | Columna | Tipo | Nulo | Predeterminado | Clave |
|---:|---|---|:---:|---|---|
| 1 | `id` | `uuid` | NO | `gen_random_uuid()` | PK |
| 2 | `organizacion_id` | `uuid` | NO |  | FK |
| 3 | `codigo` | `character varying(60)` | NO |  |  |
| 4 | `nombre` | `character varying(120)` | NO |  |  |
| 5 | `deleted_at` | `timestamp with time zone` | sí |  |  |

**Restricciones**

- UNIQUE `uq_categorias_organizacion_id`: `UNIQUE (organizacion_id, id)`
- PK `categorias_incidente_pkey`: `PRIMARY KEY (id)`
- FK `categorias_incidente_organizacion_id_fkey`: `FOREIGN KEY (organizacion_id) REFERENCES organizaciones(id) ON DELETE RESTRICT`
- CHECK `categorias_incidente_codigo_check`: `CHECK ((btrim((codigo)::text) <> ''::text))`
- CHECK `categorias_incidente_nombre_check`: `CHECK ((btrim((nombre)::text) <> ''::text))`

**Relaciones:** referencia a `organizaciones`; es referenciada por `incidentes`(organizacion_id,categoria_id).

**Índices**

- `categorias_incidente_pkey`: `CREATE UNIQUE INDEX categorias_incidente_pkey ON categorias_incidente USING btree (id)`
- `uq_categorias_organizacion_id`: `CREATE UNIQUE INDEX uq_categorias_organizacion_id ON categorias_incidente USING btree (organizacion_id, id)`
- `ux_categoria_codigo_vigente`: `CREATE UNIQUE INDEX ux_categoria_codigo_vigente ON categorias_incidente USING btree (organizacion_id, lower((codigo)::text)) WHERE (deleted_at IS NULL)`

**Consideraciones de seguridad:** Pertenece a una organización (`organizacion_id`): la organización efectiva sale de la sesión; recurso ajeno = 404.

### incidentes

**Propósito:** INCIDENTES  
**Origen:** V1 · **Columnas:** 17 · **FK:** 6 · **Índices:** 5 · **Triggers:** 1

| # | Columna | Tipo | Nulo | Predeterminado | Clave |
|---:|---|---|:---:|---|---|
| 1 | `id` | `uuid` | NO | `gen_random_uuid()` | PK |
| 2 | `organizacion_id` | `uuid` | NO |  | FK |
| 3 | `codigo` | `character varying(45)` | NO |  |  |
| 4 | `titulo` | `character varying(250)` | NO |  |  |
| 5 | `descripcion` | `text` | NO |  |  |
| 6 | `categoria_id` | `uuid` | sí |  | FK |
| 7 | `activo_principal_id` | `uuid` | sí |  | FK |
| 8 | `responsable_id` | `uuid` | sí |  | FK |
| 9 | `creado_por` | `uuid` | NO |  | FK |
| 10 | `estado` | `character varying(30)` | NO | `'NUEVO'::character varying` |  |
| 11 | `abierto_at` | `timestamp with time zone` | NO | `now()` |  |
| 12 | `cerrado_at` | `timestamp with time zone` | sí |  |  |
| 13 | `updated_at` | `timestamp with time zone` | NO | `now()` |  |
| 14 | `version` | `integer` | NO | `0` |  |
| 15 | `deleted_at` | `timestamp with time zone` | sí |  |  |
| 16 | `deleted_by` | `uuid` | sí |  | FK |
| 17 | `motivo_eliminacion` | `text` | sí |  |  |

**Restricciones**

- UNIQUE `uq_incidentes_codigo`: `UNIQUE (organizacion_id, codigo)`
- UNIQUE `uq_incidentes_organizacion_id`: `UNIQUE (organizacion_id, id)`
- PK `incidentes_pkey`: `PRIMARY KEY (id)`
- FK `incidentes_organizacion_id_activo_principal_id_fkey`: `FOREIGN KEY (organizacion_id, activo_principal_id) REFERENCES activos(organizacion_id, id) ON DELETE RESTRICT`
- FK `incidentes_organizacion_id_categoria_id_fkey`: `FOREIGN KEY (organizacion_id, categoria_id) REFERENCES categorias_incidente(organizacion_id, id) ON DELETE RESTRICT`
- FK `incidentes_organizacion_id_creado_por_fkey`: `FOREIGN KEY (organizacion_id, creado_por) REFERENCES usuarios(organizacion_id, id) ON DELETE RESTRICT`
- FK `incidentes_organizacion_id_deleted_by_fkey`: `FOREIGN KEY (organizacion_id, deleted_by) REFERENCES usuarios(organizacion_id, id) ON DELETE RESTRICT`
- FK `incidentes_organizacion_id_fkey`: `FOREIGN KEY (organizacion_id) REFERENCES organizaciones(id) ON DELETE RESTRICT`
- FK `incidentes_organizacion_id_responsable_id_fkey`: `FOREIGN KEY (organizacion_id, responsable_id) REFERENCES usuarios(organizacion_id, id) ON DELETE RESTRICT`
- CHECK `incidentes_check`: `CHECK (((cerrado_at IS NULL) OR (cerrado_at >= abierto_at)))`
- CHECK `incidentes_check1`: `CHECK (((deleted_at IS NULL) OR (btrim(COALESCE(motivo_eliminacion, ''::text)) <> ''::text)))`
- CHECK `incidentes_codigo_check`: `CHECK ((btrim((codigo)::text) <> ''::text))`
- CHECK `incidentes_descripcion_check`: `CHECK ((btrim(descripcion) <> ''::text))`
- CHECK `incidentes_estado_check`: `CHECK (((estado)::text = ANY ((ARRAY['NUEVO'::character varying, 'EN_REVISION'::character varying, 'EN_TRATAMIENTO'::character varying, 'CERRADO'::character varying, 'FALSO_POSITIVO'::character varying])::text[])))`
- CHECK `incidentes_titulo_check`: `CHECK ((btrim((titulo)::text) <> ''::text))`
- CHECK `incidentes_version_check`: `CHECK ((version >= 0))`

**Relaciones:** referencia a `activos`, `categorias_incidente`, `organizaciones`, `usuarios`; es referenciada por `acciones_seguimiento`(organizacion_id,incidente_id), `evaluaciones_riesgo`(organizacion_id,incidente_id), `evidencias`(organizacion_id,incidente_id), `incidente_senal`(organizacion_id,incidente_id), `notificaciones`(organizacion_id,incidente_id), `resultados_ia`(organizacion_id,incidente_id).

**Índices**

- `incidentes_pkey`: `CREATE UNIQUE INDEX incidentes_pkey ON incidentes USING btree (id)`
- `ix_incidentes_estado_fecha`: `CREATE INDEX ix_incidentes_estado_fecha ON incidentes USING btree (organizacion_id, estado, abierto_at DESC) WHERE (deleted_at IS NULL)`
- `ix_incidentes_responsable`: `CREATE INDEX ix_incidentes_responsable ON incidentes USING btree (organizacion_id, responsable_id) WHERE (deleted_at IS NULL)`
- `uq_incidentes_codigo`: `CREATE UNIQUE INDEX uq_incidentes_codigo ON incidentes USING btree (organizacion_id, codigo)`
- `uq_incidentes_organizacion_id`: `CREATE UNIQUE INDEX uq_incidentes_organizacion_id ON incidentes USING btree (organizacion_id, id)`

**Triggers**

- `trg_incidentes_updated` (función `fn_actualizar_updated_at`): `CREATE TRIGGER trg_incidentes_updated BEFORE UPDATE ON incidentes FOR EACH ROW EXECUTE FUNCTION fn_actualizar_updated_at()`

**Consideraciones de seguridad:** Pertenece a una organización (`organizacion_id`): la organización efectiva sale de la sesión; recurso ajeno = 404. FK compuestas con `organizacion_id` (`incidentes_organizacion_id_activo_principal_id_fkey`, `incidentes_organizacion_id_categoria_id_fkey`, `incidentes_organizacion_id_creado_por_fkey`, `incidentes_organizacion_id_deleted_by_fkey`, `incidentes_organizacion_id_responsable_id_fkey`): impiden referenciar filas de otra organización.

### modelos_riesgo

**Propósito:** MODELOS_RIESGO (versionados, criterios configurables)  
**Origen:** V1 · **Columnas:** 9 · **FK:** 1 · **Índices:** 4 · **Triggers:** 0

| # | Columna | Tipo | Nulo | Predeterminado | Clave |
|---:|---|---|:---:|---|---|
| 1 | `id` | `uuid` | NO | `gen_random_uuid()` | PK |
| 2 | `organizacion_id` | `uuid` | NO |  | FK |
| 3 | `codigo` | `character varying(60)` | NO |  |  |
| 4 | `version_modelo` | `integer` | NO |  |  |
| 5 | `descripcion` | `text` | sí |  |  |
| 6 | `criterios_probabilidad` | `jsonb` | NO | `'{}'::jsonb` |  |
| 7 | `criterios_impacto` | `jsonb` | NO | `'{}'::jsonb` |  |
| 8 | `vigente` | `boolean` | NO | `false` |  |
| 9 | `vigente_desde` | `timestamp with time zone` | NO | `now()` |  |

**Restricciones**

- UNIQUE `uq_modelos_riesgo_organizacion_id`: `UNIQUE (organizacion_id, id)`
- UNIQUE `uq_modelos_riesgo_version`: `UNIQUE (organizacion_id, codigo, version_modelo)`
- PK `modelos_riesgo_pkey`: `PRIMARY KEY (id)`
- FK `modelos_riesgo_organizacion_id_fkey`: `FOREIGN KEY (organizacion_id) REFERENCES organizaciones(id) ON DELETE RESTRICT`
- CHECK `modelos_riesgo_criterios_impacto_check`: `CHECK ((jsonb_typeof(criterios_impacto) = 'object'::text))`
- CHECK `modelos_riesgo_criterios_probabilidad_check`: `CHECK ((jsonb_typeof(criterios_probabilidad) = 'object'::text))`
- CHECK `modelos_riesgo_version_modelo_check`: `CHECK ((version_modelo > 0))`

**Relaciones:** referencia a `organizaciones`; es referenciada por `configuracion_organizacion`(organizacion_id,modelo_riesgo_predeterminado_id), `evaluaciones_riesgo`(organizacion_id,modelo_id), `matriz_riesgo_celdas`(modelo_id).

**Índices**

- `modelos_riesgo_pkey`: `CREATE UNIQUE INDEX modelos_riesgo_pkey ON modelos_riesgo USING btree (id)`
- `uq_modelos_riesgo_organizacion_id`: `CREATE UNIQUE INDEX uq_modelos_riesgo_organizacion_id ON modelos_riesgo USING btree (organizacion_id, id)`
- `uq_modelos_riesgo_version`: `CREATE UNIQUE INDEX uq_modelos_riesgo_version ON modelos_riesgo USING btree (organizacion_id, codigo, version_modelo)`
- `ux_modelos_riesgo_vigente`: `CREATE UNIQUE INDEX ux_modelos_riesgo_vigente ON modelos_riesgo USING btree (organizacion_id, codigo) WHERE vigente`

**Consideraciones de seguridad:** Pertenece a una organización (`organizacion_id`): la organización efectiva sale de la sesión; recurso ajeno = 404.

### matriz_riesgo_celdas

**Propósito:** MATRIZ_RIESGO_CELDAS (la regla depende del modelo escogido)  
**Origen:** V1 · **Columnas:** 6 · **FK:** 1 · **Índices:** 2 · **Triggers:** 0

| # | Columna | Tipo | Nulo | Predeterminado | Clave |
|---:|---|---|:---:|---|---|
| 1 | `modelo_id` | `uuid` | NO |  | PK, FK |
| 2 | `probabilidad` | `smallint` | NO |  | PK |
| 3 | `impacto` | `smallint` | NO |  | PK |
| 4 | `valor` | `smallint` | NO |  |  |
| 5 | `nivel` | `character varying(12)` | NO |  |  |
| 6 | `prioridad` | `smallint` | NO |  |  |

**Restricciones**

- UNIQUE `uq_matriz_riesgo_resultado`: `UNIQUE (modelo_id, probabilidad, impacto, valor, nivel)`
- PK `matriz_riesgo_celdas_pkey`: `PRIMARY KEY (modelo_id, probabilidad, impacto)`
- FK `matriz_riesgo_celdas_modelo_id_fkey`: `FOREIGN KEY (modelo_id) REFERENCES modelos_riesgo(id) ON DELETE RESTRICT`
- CHECK `matriz_riesgo_celdas_check`: `CHECK ((valor = (probabilidad * impacto)))`
- CHECK `matriz_riesgo_celdas_impacto_check`: `CHECK (((impacto >= 1) AND (impacto <= 5)))`
- CHECK `matriz_riesgo_celdas_nivel_check`: `CHECK (((nivel)::text = ANY ((ARRAY['BAJO'::character varying, 'MEDIO'::character varying, 'ALTO'::character varying, 'CRITICO'::character varying])::text[])))`
- CHECK `matriz_riesgo_celdas_prioridad_check`: `CHECK (((prioridad >= 1) AND (prioridad <= 4)))`
- CHECK `matriz_riesgo_celdas_probabilidad_check`: `CHECK (((probabilidad >= 1) AND (probabilidad <= 5)))`

**Relaciones:** referencia a `modelos_riesgo`; es referenciada por `evaluaciones_riesgo`(modelo_id,probabilidad,impacto,valor,nivel).

**Índices**

- `matriz_riesgo_celdas_pkey`: `CREATE UNIQUE INDEX matriz_riesgo_celdas_pkey ON matriz_riesgo_celdas USING btree (modelo_id, probabilidad, impacto)`
- `uq_matriz_riesgo_resultado`: `CREATE UNIQUE INDEX uq_matriz_riesgo_resultado ON matriz_riesgo_celdas USING btree (modelo_id, probabilidad, impacto, valor, nivel)`

**Consideraciones de seguridad:** Catálogo global o de referencia, sin datos de una organización.

### evaluaciones_riesgo

**Propósito:** EVALUACIONES_RIESGO (historial, no se sobrescriben valoraciones)  
**Origen:** V1 · **Columnas:** 11 · **FK:** 5 · **Índices:** 2 · **Triggers:** 1

| # | Columna | Tipo | Nulo | Predeterminado | Clave |
|---:|---|---|:---:|---|---|
| 1 | `id` | `uuid` | NO | `gen_random_uuid()` | PK |
| 2 | `organizacion_id` | `uuid` | NO |  | FK |
| 3 | `incidente_id` | `uuid` | NO |  | FK |
| 4 | `modelo_id` | `uuid` | NO |  | FK |
| 5 | `evaluador_id` | `uuid` | NO |  | FK |
| 6 | `probabilidad` | `smallint` | NO |  | FK |
| 7 | `impacto` | `smallint` | NO |  | FK |
| 8 | `valor` | `smallint` | NO |  | FK |
| 9 | `nivel` | `character varying(12)` | NO |  | FK |
| 10 | `justificacion` | `text` | NO |  |  |
| 11 | `evaluada_at` | `timestamp with time zone` | NO | `now()` |  |

**Restricciones**

- PK `evaluaciones_riesgo_pkey`: `PRIMARY KEY (id)`
- FK `evaluaciones_riesgo_modelo_id_probabilidad_impacto_valor_n_fkey`: `FOREIGN KEY (modelo_id, probabilidad, impacto, valor, nivel) REFERENCES matriz_riesgo_celdas(modelo_id, probabilidad, impacto, valor, nivel) ON DELETE RESTRICT`
- FK `evaluaciones_riesgo_organizacion_id_evaluador_id_fkey`: `FOREIGN KEY (organizacion_id, evaluador_id) REFERENCES usuarios(organizacion_id, id) ON DELETE RESTRICT`
- FK `evaluaciones_riesgo_organizacion_id_fkey`: `FOREIGN KEY (organizacion_id) REFERENCES organizaciones(id) ON DELETE RESTRICT`
- FK `evaluaciones_riesgo_organizacion_id_incidente_id_fkey`: `FOREIGN KEY (organizacion_id, incidente_id) REFERENCES incidentes(organizacion_id, id) ON DELETE RESTRICT`
- FK `evaluaciones_riesgo_organizacion_id_modelo_id_fkey`: `FOREIGN KEY (organizacion_id, modelo_id) REFERENCES modelos_riesgo(organizacion_id, id) ON DELETE RESTRICT`
- CHECK `evaluaciones_riesgo_justificacion_check`: `CHECK ((btrim(justificacion) <> ''::text))`

**Relaciones:** referencia a `incidentes`, `matriz_riesgo_celdas`, `modelos_riesgo`, `organizaciones`, `usuarios`; es referenciada por ninguna.

**Índices**

- `evaluaciones_riesgo_pkey`: `CREATE UNIQUE INDEX evaluaciones_riesgo_pkey ON evaluaciones_riesgo USING btree (id)`
- `ix_evaluaciones_incidente_fecha`: `CREATE INDEX ix_evaluaciones_incidente_fecha ON evaluaciones_riesgo USING btree (organizacion_id, incidente_id, evaluada_at DESC)`

**Triggers**

- `trg_proteger_evaluaciones` (función `fn_impedir_modificacion_historial`): `CREATE TRIGGER trg_proteger_evaluaciones BEFORE DELETE OR UPDATE ON evaluaciones_riesgo FOR EACH ROW EXECUTE FUNCTION fn_impedir_modificacion_historial()`

**Consideraciones de seguridad:** Pertenece a una organización (`organizacion_id`): la organización efectiva sale de la sesión; recurso ajeno = 404. FK compuestas con `organizacion_id` (`evaluaciones_riesgo_organizacion_id_evaluador_id_fkey`, `evaluaciones_riesgo_organizacion_id_incidente_id_fkey`, `evaluaciones_riesgo_organizacion_id_modelo_id_fkey`): impiden referenciar filas de otra organización. Protección de historial o integridad por trigger: `trg_proteger_evaluaciones`.

### acciones_seguimiento

**Propósito:** ACCIONES_SEGUIMIENTO (historial de actividades)  
**Origen:** V1 · **Columnas:** 9 · **FK:** 3 · **Índices:** 2 · **Triggers:** 1

| # | Columna | Tipo | Nulo | Predeterminado | Clave |
|---:|---|---|:---:|---|---|
| 1 | `id` | `uuid` | NO | `gen_random_uuid()` | PK |
| 2 | `organizacion_id` | `uuid` | NO |  | FK |
| 3 | `incidente_id` | `uuid` | NO |  | FK |
| 4 | `actor_id` | `uuid` | NO |  | FK |
| 5 | `accion` | `character varying(80)` | NO |  |  |
| 6 | `detalle` | `text` | sí |  |  |
| 7 | `estado_anterior` | `character varying(30)` | sí |  |  |
| 8 | `estado_nuevo` | `character varying(30)` | sí |  |  |
| 9 | `creada_at` | `timestamp with time zone` | NO | `now()` |  |

**Restricciones**

- PK `acciones_seguimiento_pkey`: `PRIMARY KEY (id)`
- FK `acciones_seguimiento_organizacion_id_actor_id_fkey`: `FOREIGN KEY (organizacion_id, actor_id) REFERENCES usuarios(organizacion_id, id) ON DELETE RESTRICT`
- FK `acciones_seguimiento_organizacion_id_fkey`: `FOREIGN KEY (organizacion_id) REFERENCES organizaciones(id) ON DELETE RESTRICT`
- FK `acciones_seguimiento_organizacion_id_incidente_id_fkey`: `FOREIGN KEY (organizacion_id, incidente_id) REFERENCES incidentes(organizacion_id, id) ON DELETE RESTRICT`
- CHECK `acciones_seguimiento_accion_check`: `CHECK ((btrim((accion)::text) <> ''::text))`

**Relaciones:** referencia a `incidentes`, `organizaciones`, `usuarios`; es referenciada por ninguna.

**Índices**

- `acciones_seguimiento_pkey`: `CREATE UNIQUE INDEX acciones_seguimiento_pkey ON acciones_seguimiento USING btree (id)`
- `ix_acciones_incidente_fecha`: `CREATE INDEX ix_acciones_incidente_fecha ON acciones_seguimiento USING btree (organizacion_id, incidente_id, creada_at DESC)`

**Triggers**

- `trg_proteger_acciones` (función `fn_impedir_modificacion_historial`): `CREATE TRIGGER trg_proteger_acciones BEFORE DELETE OR UPDATE ON acciones_seguimiento FOR EACH ROW EXECUTE FUNCTION fn_impedir_modificacion_historial()`

**Consideraciones de seguridad:** Pertenece a una organización (`organizacion_id`): la organización efectiva sale de la sesión; recurso ajeno = 404. FK compuestas con `organizacion_id` (`acciones_seguimiento_organizacion_id_actor_id_fkey`, `acciones_seguimiento_organizacion_id_incidente_id_fkey`): impiden referenciar filas de otra organización. Protección de historial o integridad por trigger: `trg_proteger_acciones`.

### evidencias

**Propósito:** EVIDENCIAS (metadata; los archivos van a almacenamiento privado)  
**Origen:** V1 · **Columnas:** 12 · **FK:** 3 · **Índices:** 2 · **Triggers:** 0

| # | Columna | Tipo | Nulo | Predeterminado | Clave |
|---:|---|---|:---:|---|---|
| 1 | `id` | `uuid` | NO | `gen_random_uuid()` | PK |
| 2 | `organizacion_id` | `uuid` | NO |  | FK |
| 3 | `incidente_id` | `uuid` | NO |  | FK |
| 4 | `subida_por` | `uuid` | NO |  | FK |
| 5 | `nombre_original` | `character varying(255)` | NO |  |  |
| 6 | `ruta_privada` | `text` | NO |  |  |
| 7 | `mime` | `character varying(120)` | sí |  |  |
| 8 | `tamano_bytes` | `bigint` | NO |  |  |
| 9 | `sha256` | `character(64)` | NO |  |  |
| 10 | `estado` | `character varying(30)` | NO | `'VIGENTE'::character varying` |  |
| 11 | `creada_at` | `timestamp with time zone` | NO | `now()` |  |
| 12 | `retencion_hasta` | `timestamp with time zone` | sí |  |  |

**Restricciones**

- PK `evidencias_pkey`: `PRIMARY KEY (id)`
- FK `evidencias_organizacion_id_fkey`: `FOREIGN KEY (organizacion_id) REFERENCES organizaciones(id) ON DELETE RESTRICT`
- FK `evidencias_organizacion_id_incidente_id_fkey`: `FOREIGN KEY (organizacion_id, incidente_id) REFERENCES incidentes(organizacion_id, id) ON DELETE RESTRICT`
- FK `evidencias_organizacion_id_subida_por_fkey`: `FOREIGN KEY (organizacion_id, subida_por) REFERENCES usuarios(organizacion_id, id) ON DELETE RESTRICT`
- CHECK `evidencias_check`: `CHECK (((retencion_hasta IS NULL) OR (retencion_hasta >= creada_at)))`
- CHECK `evidencias_estado_check`: `CHECK (((estado)::text = ANY ((ARRAY['VIGENTE'::character varying, 'RETENIDA'::character varying, 'ARCHIVADA'::character varying])::text[])))`
- CHECK `evidencias_ruta_privada_check`: `CHECK ((btrim(ruta_privada) <> ''::text))`
- CHECK `evidencias_sha256_check`: `CHECK ((sha256 ~ '^[0-9a-fA-F]{64}$'::text))`
- CHECK `evidencias_tamano_bytes_check`: `CHECK ((tamano_bytes >= 0))`

**Relaciones:** referencia a `incidentes`, `organizaciones`, `usuarios`; es referenciada por ninguna.

**Índices**

- `evidencias_pkey`: `CREATE UNIQUE INDEX evidencias_pkey ON evidencias USING btree (id)`
- `ix_evidencias_incidente`: `CREATE INDEX ix_evidencias_incidente ON evidencias USING btree (organizacion_id, incidente_id, creada_at DESC)`

**Consideraciones de seguridad:** Pertenece a una organización (`organizacion_id`): la organización efectiva sale de la sesión; recurso ajeno = 404. FK compuestas con `organizacion_id` (`evidencias_organizacion_id_incidente_id_fkey`, `evidencias_organizacion_id_subida_por_fkey`): impiden referenciar filas de otra organización.

## Senales e integraciones

### senales

**Propósito:** SENALES NORMALIZADAS (correo, Wazuh, API o reporte manual)  
**Origen:** V1 · **Columnas:** 14 · **FK:** 1 · **Índices:** 4 · **Triggers:** 0

| # | Columna | Tipo | Nulo | Predeterminado | Clave |
|---:|---|---|:---:|---|---|
| 1 | `id` | `uuid` | NO | `gen_random_uuid()` | PK |
| 2 | `organizacion_id` | `uuid` | NO |  | FK |
| 3 | `fuente_tipo` | `character varying(20)` | NO |  |  |
| 4 | `fuente_clave` | `character varying(100)` | NO | `'PRINCIPAL'::character varying` |  |
| 5 | `identificador_externo` | `character varying(255)` | sí |  |  |
| 6 | `titulo` | `character varying(250)` | NO |  |  |
| 7 | `descripcion` | `text` | sí |  |  |
| 8 | `fecha_evento` | `timestamp with time zone` | NO |  |  |
| 9 | `recibida_at` | `timestamp with time zone` | NO | `now()` |  |
| 10 | `severidad_tecnica` | `smallint` | sí |  |  |
| 11 | `estado` | `character varying(30)` | NO | `'PENDIENTE'::character varying` |  |
| 12 | `hash_origen` | `character(64)` | sí |  |  |
| 13 | `payload_original` | `jsonb` | sí |  |  |
| 14 | `deleted_at` | `timestamp with time zone` | sí |  |  |

**Restricciones**

- UNIQUE `uq_senales_organizacion_id`: `UNIQUE (organizacion_id, id)`
- PK `senales_pkey`: `PRIMARY KEY (id)`
- FK `senales_organizacion_id_fkey`: `FOREIGN KEY (organizacion_id) REFERENCES organizaciones(id) ON DELETE RESTRICT`
- CHECK `senales_estado_check`: `CHECK (((estado)::text = ANY ((ARRAY['PENDIENTE'::character varying, 'REVISADA'::character varying, 'DESCARTADA'::character varying, 'FALSO_POSITIVO'::character varying, 'ASOCIADA'::character varying])::text[])))`
- CHECK `senales_fuente_tipo_check`: `CHECK (((fuente_tipo)::text = ANY ((ARRAY['CORREO'::character varying, 'WAZUH'::character varying, 'MANUAL'::character varying, 'API'::character varying])::text[])))`
- CHECK `senales_hash_origen_check`: `CHECK (((hash_origen IS NULL) OR (hash_origen ~ '^[0-9a-fA-F]{64}$'::text)))`
- CHECK `senales_payload_original_check`: `CHECK (((payload_original IS NULL) OR (jsonb_typeof(payload_original) = 'object'::text)))`
- CHECK `senales_severidad_tecnica_check`: `CHECK (((severidad_tecnica IS NULL) OR ((severidad_tecnica >= 0) AND (severidad_tecnica <= 100))))`
- CHECK `senales_titulo_check`: `CHECK ((btrim((titulo)::text) <> ''::text))`

**Relaciones:** referencia a `organizaciones`; es referenciada por `incidente_senal`(organizacion_id,senal_id), `resultados_ia`(organizacion_id,senal_id), `senales_correo`(organizacion_id,senal_id), `senales_wazuh`(organizacion_id,senal_id).

**Índices**

- `ix_senales_pendientes`: `CREATE INDEX ix_senales_pendientes ON senales USING btree (organizacion_id, estado, fecha_evento DESC) WHERE (deleted_at IS NULL)`
- `senales_pkey`: `CREATE UNIQUE INDEX senales_pkey ON senales USING btree (id)`
- `uq_senales_organizacion_id`: `CREATE UNIQUE INDEX uq_senales_organizacion_id ON senales USING btree (organizacion_id, id)`
- `ux_senales_externas`: `CREATE UNIQUE INDEX ux_senales_externas ON senales USING btree (organizacion_id, fuente_tipo, fuente_clave, identificador_externo) WHERE (identificador_externo IS NOT NULL)`

**Consideraciones de seguridad:** Pertenece a una organización (`organizacion_id`): la organización efectiva sale de la sesión; recurso ajeno = 404. Guarda solo huellas/hash, nunca el valor en claro: `hash_origen`.

### incidente_senal

**Propósito:** INCIDENTE_SENAL (N:M)  
**Origen:** V1 · **Columnas:** 6 · **FK:** 4 · **Índices:** 2 · **Triggers:** 0

| # | Columna | Tipo | Nulo | Predeterminado | Clave |
|---:|---|---|:---:|---|---|
| 1 | `organizacion_id` | `uuid` | NO |  | PK, FK |
| 2 | `incidente_id` | `uuid` | NO |  | PK, FK |
| 3 | `senal_id` | `uuid` | NO |  | PK, FK |
| 4 | `vinculada_por` | `uuid` | NO |  | FK |
| 5 | `vinculada_at` | `timestamp with time zone` | NO | `now()` |  |
| 6 | `motivo` | `text` | sí |  |  |

**Restricciones**

- PK `incidente_senal_pkey`: `PRIMARY KEY (organizacion_id, incidente_id, senal_id)`
- FK `incidente_senal_organizacion_id_fkey`: `FOREIGN KEY (organizacion_id) REFERENCES organizaciones(id) ON DELETE RESTRICT`
- FK `incidente_senal_organizacion_id_incidente_id_fkey`: `FOREIGN KEY (organizacion_id, incidente_id) REFERENCES incidentes(organizacion_id, id) ON DELETE RESTRICT`
- FK `incidente_senal_organizacion_id_senal_id_fkey`: `FOREIGN KEY (organizacion_id, senal_id) REFERENCES senales(organizacion_id, id) ON DELETE RESTRICT`
- FK `incidente_senal_organizacion_id_vinculada_por_fkey`: `FOREIGN KEY (organizacion_id, vinculada_por) REFERENCES usuarios(organizacion_id, id) ON DELETE RESTRICT`

**Relaciones:** referencia a `incidentes`, `organizaciones`, `senales`, `usuarios`; es referenciada por ninguna.

**Índices**

- `incidente_senal_pkey`: `CREATE UNIQUE INDEX incidente_senal_pkey ON incidente_senal USING btree (organizacion_id, incidente_id, senal_id)`
- `ix_incidente_senal_senal`: `CREATE INDEX ix_incidente_senal_senal ON incidente_senal USING btree (organizacion_id, senal_id)`

**Consideraciones de seguridad:** Pertenece a una organización (`organizacion_id`): la organización efectiva sale de la sesión; recurso ajeno = 404. FK compuestas con `organizacion_id` (`incidente_senal_organizacion_id_incidente_id_fkey`, `incidente_senal_organizacion_id_senal_id_fkey`, `incidente_senal_organizacion_id_vinculada_por_fkey`): impiden referenciar filas de otra organización.

### fuentes_integracion

**Propósito:** Fuentes técnicas autorizadas por organización.  
**Origen:** V1 · **Columnas:** 14 · **FK:** 1 · **Índices:** 4 · **Triggers:** 1

| # | Columna | Tipo | Nulo | Predeterminado | Clave |
|---:|---|---|:---:|---|---|
| 1 | `id` | `uuid` | NO | `gen_random_uuid()` | PK |
| 2 | `organizacion_id` | `uuid` | NO |  | FK |
| 3 | `tipo` | `character varying(15)` | NO |  |  |
| 4 | `clave` | `character varying(100)` | NO |  |  |
| 5 | `nombre` | `character varying(160)` | NO |  |  |
| 6 | `modo` | `character varying(10)` | NO |  |  |
| 7 | `endpoint_publico` | `text` | sí |  |  |
| 8 | `configuracion_no_secreta` | `jsonb` | NO | `'{}'::jsonb` |  |
| 9 | `referencia_secreto` | `character varying(250)` | sí |  |  |
| 10 | `activa` | `boolean` | NO | `false` |  |
| 11 | `intervalo_segundos` | `integer` | sí |  |  |
| 12 | `creada_at` | `timestamp with time zone` | NO | `now()` |  |
| 13 | `updated_at` | `timestamp with time zone` | NO | `now()` |  |
| 14 | `deleted_at` | `timestamp with time zone` | sí |  |  |

**Restricciones**

- UNIQUE `uq_fuentes_integracion_tenant_id`: `UNIQUE (organizacion_id, id)`
- PK `fuentes_integracion_pkey`: `PRIMARY KEY (id)`
- FK `fuentes_integracion_organizacion_id_fkey`: `FOREIGN KEY (organizacion_id) REFERENCES organizaciones(id) ON DELETE RESTRICT`
- CHECK `fuentes_integracion_clave_check`: `CHECK ((btrim((clave)::text) <> ''::text))`
- CHECK `fuentes_integracion_configuracion_no_secreta_check`: `CHECK ((jsonb_typeof(configuracion_no_secreta) = 'object'::text))`
- CHECK `fuentes_integracion_endpoint_publico_check`: `CHECK (((endpoint_publico IS NULL) OR (btrim(endpoint_publico) <> ''::text)))`
- CHECK `fuentes_integracion_intervalo_segundos_check`: `CHECK (((intervalo_segundos IS NULL) OR (intervalo_segundos >= 30)))`
- CHECK `fuentes_integracion_modo_check`: `CHECK (((modo)::text = ANY ((ARRAY['PUSH'::character varying, 'PULL'::character varying])::text[])))`
- CHECK `fuentes_integracion_nombre_check`: `CHECK ((btrim((nombre)::text) <> ''::text))`
- CHECK `fuentes_integracion_tipo_check`: `CHECK (((tipo)::text = ANY ((ARRAY['CORREO'::character varying, 'WAZUH'::character varying, 'API'::character varying])::text[])))`

**Relaciones:** referencia a `organizaciones`; es referenciada por `agentes_wazuh`(organizacion_id,fuente_id), `credenciales_fuente`(organizacion_id,fuente_id), `credenciales_salientes_fuente`(organizacion_id,fuente_id), `ejecuciones_ingesta`(organizacion_id,fuente_id), `politicas_correo`(organizacion_id,fuente_id), `senales_correo`(organizacion_id,fuente_id), `senales_wazuh`(organizacion_id,fuente_id).

**Índices**

- `fuentes_integracion_pkey`: `CREATE UNIQUE INDEX fuentes_integracion_pkey ON fuentes_integracion USING btree (id)`
- `ix_fuentes_activas`: `CREATE INDEX ix_fuentes_activas ON fuentes_integracion USING btree (organizacion_id, tipo) WHERE (activa AND (deleted_at IS NULL))`
- `uq_fuentes_integracion_tenant_id`: `CREATE UNIQUE INDEX uq_fuentes_integracion_tenant_id ON fuentes_integracion USING btree (organizacion_id, id)`
- `ux_fuentes_clave_vigente`: `CREATE UNIQUE INDEX ux_fuentes_clave_vigente ON fuentes_integracion USING btree (organizacion_id, tipo, lower((clave)::text)) WHERE (deleted_at IS NULL)`

**Triggers**

- `trg_fuentes_updated` (función `fn_actualizar_updated_at`): `CREATE TRIGGER trg_fuentes_updated BEFORE UPDATE ON fuentes_integracion FOR EACH ROW EXECUTE FUNCTION fn_actualizar_updated_at()`

**Consideraciones de seguridad:** Pertenece a una organización (`organizacion_id`): la organización efectiva sale de la sesión; recurso ajeno = 404.

### ejecuciones_ingesta

**Propósito:** Registro de ingestas, cursors, reintentos y fallos.  
**Origen:** V1 · **Columnas:** 17 · **FK:** 2 · **Índices:** 5 · **Triggers:** 0

| # | Columna | Tipo | Nulo | Predeterminado | Clave |
|---:|---|---|:---:|---|---|
| 1 | `id` | `uuid` | NO | `gen_random_uuid()` | PK |
| 2 | `organizacion_id` | `uuid` | NO |  | FK |
| 3 | `fuente_id` | `uuid` | NO |  | FK |
| 4 | `estado` | `character varying(15)` | NO | `'INICIADA'::character varying` |  |
| 5 | `cursor_inicio` | `character varying(512)` | sí |  |  |
| 6 | `cursor_final` | `character varying(512)` | sí |  |  |
| 7 | `idempotencia_clave` | `character varying(180)` | sí |  |  |
| 8 | `correlacion_id` | `uuid` | NO | `gen_random_uuid()` |  |
| 9 | `intento` | `smallint` | NO | `1` |  |
| 10 | `recibidos` | `integer` | NO | `0` |  |
| 11 | `registrados` | `integer` | NO | `0` |  |
| 12 | `duplicados` | `integer` | NO | `0` |  |
| 13 | `fallidos` | `integer` | NO | `0` |  |
| 14 | `error_resumido` | `text` | sí |  |  |
| 15 | `iniciada_at` | `timestamp with time zone` | NO | `now()` |  |
| 16 | `finalizada_at` | `timestamp with time zone` | sí |  |  |
| 17 | `proximo_reintento_at` | `timestamp with time zone` | sí |  |  |

**Restricciones**

- UNIQUE `uq_ejecuciones_ingesta_tenant_id`: `UNIQUE (organizacion_id, id)`
- PK `ejecuciones_ingesta_pkey`: `PRIMARY KEY (id)`
- FK `ejecuciones_ingesta_organizacion_id_fkey`: `FOREIGN KEY (organizacion_id) REFERENCES organizaciones(id) ON DELETE RESTRICT`
- FK `ejecuciones_ingesta_organizacion_id_fuente_id_fkey`: `FOREIGN KEY (organizacion_id, fuente_id) REFERENCES fuentes_integracion(organizacion_id, id) ON DELETE RESTRICT`
- CHECK `ejecuciones_ingesta_check`: `CHECK (((finalizada_at IS NULL) OR (finalizada_at >= iniciada_at)))`
- CHECK `ejecuciones_ingesta_duplicados_check`: `CHECK ((duplicados >= 0))`
- CHECK `ejecuciones_ingesta_estado_check`: `CHECK (((estado)::text = ANY ((ARRAY['INICIADA'::character varying, 'COMPLETADA'::character varying, 'PARCIAL'::character varying, 'FALLIDA'::character varying])::text[])))`
- CHECK `ejecuciones_ingesta_fallidos_check`: `CHECK ((fallidos >= 0))`
- CHECK `ejecuciones_ingesta_intento_check`: `CHECK (((intento >= 1) AND (intento <= 100)))`
- CHECK `ejecuciones_ingesta_recibidos_check`: `CHECK ((recibidos >= 0))`
- CHECK `ejecuciones_ingesta_registrados_check`: `CHECK ((registrados >= 0))`

**Relaciones:** referencia a `fuentes_integracion`, `organizaciones`; es referenciada por ninguna.

**Índices**

- `ejecuciones_ingesta_pkey`: `CREATE UNIQUE INDEX ejecuciones_ingesta_pkey ON ejecuciones_ingesta USING btree (id)`
- `ix_ingestas_fallidas`: `CREATE INDEX ix_ingestas_fallidas ON ejecuciones_ingesta USING btree (estado, proximo_reintento_at) WHERE ((estado)::text = ANY ((ARRAY['FALLIDA'::character varying, 'PARCIAL'::character varying])::text[]))`
- `ix_ingestas_fuente_fecha`: `CREATE INDEX ix_ingestas_fuente_fecha ON ejecuciones_ingesta USING btree (organizacion_id, fuente_id, iniciada_at DESC)`
- `uq_ejecuciones_ingesta_tenant_id`: `CREATE UNIQUE INDEX uq_ejecuciones_ingesta_tenant_id ON ejecuciones_ingesta USING btree (organizacion_id, id)`
- `ux_ingestas_idempotencia`: `CREATE UNIQUE INDEX ux_ingestas_idempotencia ON ejecuciones_ingesta USING btree (organizacion_id, fuente_id, idempotencia_clave) WHERE (idempotencia_clave IS NOT NULL)`

**Consideraciones de seguridad:** Pertenece a una organización (`organizacion_id`): la organización efectiva sale de la sesión; recurso ajeno = 404. FK compuestas con `organizacion_id` (`ejecuciones_ingesta_organizacion_id_fuente_id_fkey`): impiden referenciar filas de otra organización.

### senales_correo

**Propósito:** Extensión 1:1 de senales cuando su origen es correo.  
**Origen:** V1 · **Columnas:** 22 · **FK:** 2 · **Índices:** 4 · **Triggers:** 1
  
**Comentario en la base:** Detalle de resultado SMTP del gateway; no implementa filtrado ni decisiones síncronas.

| # | Columna | Tipo | Nulo | Predeterminado | Clave |
|---:|---|---|:---:|---|---|
| 1 | `organizacion_id` | `uuid` | NO |  | PK, FK |
| 2 | `senal_id` | `uuid` | NO |  | PK, FK |
| 3 | `fuente_id` | `uuid` | sí |  | FK |
| 4 | `smtp_queue_id` | `character varying(160)` | sí |  |  |
| 5 | `smtp_sesion_id` | `character varying(160)` | sí |  |  |
| 6 | `message_id` | `character varying(998)` | sí |  |  |
| 7 | `remitente` | `character varying(320)` | sí |  |  |
| 8 | `destinatario` | `character varying(320)` | sí |  |  |
| 9 | `asunto` | `character varying(998)` | sí |  |  |
| 10 | `resultado_spf` | `character varying(12)` | sí |  |  |
| 11 | `resultado_dkim` | `character varying(12)` | sí |  |  |
| 12 | `resultado_dmarc` | `character varying(12)` | sí |  |  |
| 13 | `puntuacion_rspamd` | `numeric(9,3)` | sí |  |  |
| 14 | `simbolos_rspamd` | `jsonb` | NO | `'[]'::jsonb` |  |
| 15 | `accion_rspamd` | `character varying(80)` | sí |  |  |
| 16 | `accion_smtp` | `character varying(15)` | NO | `'DESCONOCIDA'::character varying` |  |
| 17 | `codigo_respuesta_smtp` | `smallint` | sí |  |  |
| 18 | `estado_relay` | `character varying(15)` | NO | `'NO_APLICA'::character varying` |  |
| 19 | `motivo_tecnico` | `text` | sí |  |  |
| 20 | `referencia_log` | `character varying(500)` | sí |  |  |
| 21 | `procesada_at` | `timestamp with time zone` | sí |  |  |
| 22 | `registrada_at` | `timestamp with time zone` | NO | `now()` |  |

**Restricciones**

- PK `senales_correo_pkey`: `PRIMARY KEY (organizacion_id, senal_id)`
- FK `senales_correo_organizacion_id_fuente_id_fkey`: `FOREIGN KEY (organizacion_id, fuente_id) REFERENCES fuentes_integracion(organizacion_id, id) ON DELETE RESTRICT`
- FK `senales_correo_organizacion_id_senal_id_fkey`: `FOREIGN KEY (organizacion_id, senal_id) REFERENCES senales(organizacion_id, id) ON DELETE RESTRICT`
- CHECK `senales_correo_accion_smtp_check`: `CHECK (((accion_smtp)::text = ANY ((ARRAY['ENTREGAR'::character varying, 'ADVERTIR'::character varying, 'RETENER'::character varying, 'RECHAZAR'::character varying, 'DIFERIR'::character varying, 'DESCARTAR'::character varying, 'DESCONOCIDA'::character varying])::text[])))`
- CHECK `senales_correo_check`: `CHECK ((((accion_smtp)::text <> 'RECHAZAR'::text) OR (codigo_respuesta_smtp IS NULL) OR ((codigo_respuesta_smtp >= 500) AND (codigo_respuesta_smtp <= 599))))`
- CHECK `senales_correo_check1`: `CHECK ((((accion_smtp)::text <> 'DIFERIR'::text) OR (codigo_respuesta_smtp IS NULL) OR ((codigo_respuesta_smtp >= 400) AND (codigo_respuesta_smtp <= 499))))`
- CHECK `senales_correo_codigo_respuesta_smtp_check`: `CHECK (((codigo_respuesta_smtp IS NULL) OR ((codigo_respuesta_smtp >= 200) AND (codigo_respuesta_smtp <= 599))))`
- CHECK `senales_correo_estado_relay_check`: `CHECK (((estado_relay)::text = ANY ((ARRAY['NO_APLICA'::character varying, 'PENDIENTE'::character varying, 'ENTREGADO'::character varying, 'FALLIDO'::character varying])::text[])))`
- CHECK `senales_correo_resultado_dkim_check`: `CHECK (((resultado_dkim IS NULL) OR ((resultado_dkim)::text = ANY ((ARRAY['PASS'::character varying, 'FAIL'::character varying, 'SOFTFAIL'::character varying, 'NEUTRAL'::character varying, 'NONE'::character varying, 'TEMPERROR'::character varying, 'PERMERROR'::character varying])::text[]))))`
- CHECK `senales_correo_resultado_dmarc_check`: `CHECK (((resultado_dmarc IS NULL) OR ((resultado_dmarc)::text = ANY ((ARRAY['PASS'::character varying, 'FAIL'::character varying, 'SOFTFAIL'::character varying, 'NEUTRAL'::character varying, 'NONE'::character varying, 'TEMPERROR'::character varying, 'PERMERROR'::character varying])::text[]))))`
- CHECK `senales_correo_resultado_spf_check`: `CHECK (((resultado_spf IS NULL) OR ((resultado_spf)::text = ANY ((ARRAY['PASS'::character varying, 'FAIL'::character varying, 'SOFTFAIL'::character varying, 'NEUTRAL'::character varying, 'NONE'::character varying, 'TEMPERROR'::character varying, 'PERMERROR'::character varying])::text[]))))`
- CHECK `senales_correo_simbolos_rspamd_check`: `CHECK ((jsonb_typeof(simbolos_rspamd) = 'array'::text))`

**Relaciones:** referencia a `fuentes_integracion`, `senales`; es referenciada por `adjuntos_correo`(organizacion_id,senal_id).

**Índices**

- `ix_correo_accion_fecha`: `CREATE INDEX ix_correo_accion_fecha ON senales_correo USING btree (organizacion_id, accion_smtp, registrada_at DESC)`
- `ix_correo_messageid`: `CREATE INDEX ix_correo_messageid ON senales_correo USING btree (organizacion_id, message_id) WHERE (message_id IS NOT NULL)`
- `ix_correo_queue`: `CREATE INDEX ix_correo_queue ON senales_correo USING btree (organizacion_id, smtp_queue_id) WHERE (smtp_queue_id IS NOT NULL)`
- `senales_correo_pkey`: `CREATE UNIQUE INDEX senales_correo_pkey ON senales_correo USING btree (organizacion_id, senal_id)`

**Triggers**

- `trg_validar_correo_senal` (función `fn_validar_extension_senal`): `CREATE TRIGGER trg_validar_correo_senal BEFORE INSERT OR UPDATE OF organizacion_id, senal_id, fuente_id ON senales_correo FOR EACH ROW EXECUTE FUNCTION fn_validar_extension_senal()`

**Consideraciones de seguridad:** Pertenece a una organización (`organizacion_id`): la organización efectiva sale de la sesión; recurso ajeno = 404. FK compuestas con `organizacion_id` (`senales_correo_organizacion_id_fuente_id_fkey`, `senales_correo_organizacion_id_senal_id_fkey`): impiden referenciar filas de otra organización.

### adjuntos_correo

**Propósito:** Adjuntos: metadatos únicamente, sin presuponer contenido completo.  
**Origen:** V1 · **Columnas:** 11 · **FK:** 1 · **Índices:** 4 · **Triggers:** 0

| # | Columna | Tipo | Nulo | Predeterminado | Clave |
|---:|---|---|:---:|---|---|
| 1 | `id` | `uuid` | NO | `gen_random_uuid()` | PK |
| 2 | `organizacion_id` | `uuid` | NO |  | FK |
| 3 | `senal_id` | `uuid` | NO |  | FK |
| 4 | `nombre_original` | `character varying(255)` | sí |  |  |
| 5 | `mime` | `character varying(120)` | sí |  |  |
| 6 | `tamano_bytes` | `bigint` | sí |  |  |
| 7 | `sha256` | `character(64)` | sí |  |  |
| 8 | `nombre_normalizado` | `character varying(255)` | sí |  |  |
| 9 | `ruta_privada` | `text` | sí |  |  |
| 10 | `analisis` | `jsonb` | NO | `'{}'::jsonb` |  |
| 11 | `detectado_at` | `timestamp with time zone` | NO | `now()` |  |

**Restricciones**

- UNIQUE `uq_adjuntos_correo_tenant_id`: `UNIQUE (organizacion_id, id)`
- PK `adjuntos_correo_pkey`: `PRIMARY KEY (id)`
- FK `adjuntos_correo_organizacion_id_senal_id_fkey`: `FOREIGN KEY (organizacion_id, senal_id) REFERENCES senales_correo(organizacion_id, senal_id) ON DELETE RESTRICT`
- CHECK `adjuntos_correo_analisis_check`: `CHECK ((jsonb_typeof(analisis) = 'object'::text))`
- CHECK `adjuntos_correo_ruta_privada_check`: `CHECK (((ruta_privada IS NULL) OR (btrim(ruta_privada) <> ''::text)))`
- CHECK `adjuntos_correo_sha256_check`: `CHECK (((sha256 IS NULL) OR (sha256 ~ '^[0-9a-fA-F]{64}$'::text)))`
- CHECK `adjuntos_correo_tamano_bytes_check`: `CHECK (((tamano_bytes IS NULL) OR (tamano_bytes >= 0)))`

**Relaciones:** referencia a `senales_correo`; es referenciada por ninguna.

**Índices**

- `adjuntos_correo_pkey`: `CREATE UNIQUE INDEX adjuntos_correo_pkey ON adjuntos_correo USING btree (id)`
- `ix_adjuntos_correo_hash`: `CREATE INDEX ix_adjuntos_correo_hash ON adjuntos_correo USING btree (organizacion_id, sha256) WHERE (sha256 IS NOT NULL)`
- `ix_adjuntos_correo_senal`: `CREATE INDEX ix_adjuntos_correo_senal ON adjuntos_correo USING btree (organizacion_id, senal_id)`
- `uq_adjuntos_correo_tenant_id`: `CREATE UNIQUE INDEX uq_adjuntos_correo_tenant_id ON adjuntos_correo USING btree (organizacion_id, id)`

**Consideraciones de seguridad:** Pertenece a una organización (`organizacion_id`): la organización efectiva sale de la sesión; recurso ajeno = 404. FK compuestas con `organizacion_id` (`adjuntos_correo_organizacion_id_senal_id_fkey`): impiden referenciar filas de otra organización.

### senales_wazuh

**Propósito:** Extensión 1:1 de senales cuando su origen es Wazuh.  
**Origen:** V1 · **Columnas:** 16 · **FK:** 2 · **Índices:** 4 · **Triggers:** 1

| # | Columna | Tipo | Nulo | Predeterminado | Clave |
|---:|---|---|:---:|---|---|
| 1 | `organizacion_id` | `uuid` | NO |  | PK, FK |
| 2 | `senal_id` | `uuid` | NO |  | PK, FK |
| 3 | `fuente_id` | `uuid` | sí |  | FK |
| 4 | `wazuh_alert_id` | `character varying(255)` | sí |  |  |
| 5 | `wazuh_rule_id` | `character varying(80)` | sí |  |  |
| 6 | `wazuh_rule_level` | `smallint` | sí |  |  |
| 7 | `wazuh_agent_id` | `character varying(100)` | sí |  |  |
| 8 | `wazuh_agent_name` | `character varying(200)` | sí |  |  |
| 9 | `windows_event_id` | `character varying(80)` | sí |  |  |
| 10 | `windows_channel` | `character varying(250)` | sí |  |  |
| 11 | `defender_amenaza` | `character varying(255)` | sí |  |  |
| 12 | `ip_origen` | `inet` | sí |  |  |
| 13 | `indexer_documento_id` | `character varying(512)` | sí |  |  |
| 14 | `indexada_at` | `timestamp with time zone` | sí |  |  |
| 15 | `detalle_tecnico` | `jsonb` | NO | `'{}'::jsonb` |  |
| 16 | `registrada_at` | `timestamp with time zone` | NO | `now()` |  |

**Restricciones**

- PK `senales_wazuh_pkey`: `PRIMARY KEY (organizacion_id, senal_id)`
- FK `senales_wazuh_organizacion_id_fuente_id_fkey`: `FOREIGN KEY (organizacion_id, fuente_id) REFERENCES fuentes_integracion(organizacion_id, id) ON DELETE RESTRICT`
- FK `senales_wazuh_organizacion_id_senal_id_fkey`: `FOREIGN KEY (organizacion_id, senal_id) REFERENCES senales(organizacion_id, id) ON DELETE RESTRICT`
- CHECK `senales_wazuh_detalle_tecnico_check`: `CHECK ((jsonb_typeof(detalle_tecnico) = 'object'::text))`
- CHECK `senales_wazuh_wazuh_rule_level_check`: `CHECK (((wazuh_rule_level IS NULL) OR ((wazuh_rule_level >= 0) AND (wazuh_rule_level <= 15))))`

**Relaciones:** referencia a `fuentes_integracion`, `senales`; es referenciada por ninguna.

**Índices**

- `ix_wazuh_agente_fecha`: `CREATE INDEX ix_wazuh_agente_fecha ON senales_wazuh USING btree (organizacion_id, wazuh_agent_id, registrada_at DESC)`
- `ix_wazuh_alerta`: `CREATE INDEX ix_wazuh_alerta ON senales_wazuh USING btree (organizacion_id, wazuh_alert_id) WHERE (wazuh_alert_id IS NOT NULL)`
- `ix_wazuh_regla`: `CREATE INDEX ix_wazuh_regla ON senales_wazuh USING btree (organizacion_id, wazuh_rule_id)`
- `senales_wazuh_pkey`: `CREATE UNIQUE INDEX senales_wazuh_pkey ON senales_wazuh USING btree (organizacion_id, senal_id)`

**Triggers**

- `trg_validar_wazuh_senal` (función `fn_validar_extension_senal`): `CREATE TRIGGER trg_validar_wazuh_senal BEFORE INSERT OR UPDATE OF organizacion_id, senal_id, fuente_id ON senales_wazuh FOR EACH ROW EXECUTE FUNCTION fn_validar_extension_senal()`

**Consideraciones de seguridad:** Pertenece a una organización (`organizacion_id`): la organización efectiva sale de la sesión; recurso ajeno = 404. FK compuestas con `organizacion_id` (`senales_wazuh_organizacion_id_fuente_id_fkey`, `senales_wazuh_organizacion_id_senal_id_fkey`): impiden referenciar filas de otra organización.

### politicas_correo

**Propósito:** Políticas propuestas/gestionadas: almacenar NO equivale a aplicar en SMTP.  
**Origen:** V1 · **Columnas:** 20 · **FK:** 3 · **Índices:** 4 · **Triggers:** 2
  
**Comentario en la base:** Políticas documentadas; su vigencia real exige confirmación del gateway.

| # | Columna | Tipo | Nulo | Predeterminado | Clave |
|---:|---|---|:---:|---|---|
| 1 | `id` | `uuid` | NO | `gen_random_uuid()` | PK |
| 2 | `organizacion_id` | `uuid` | NO |  | FK |
| 3 | `fuente_id` | `uuid` | NO |  | FK |
| 4 | `codigo` | `character varying(80)` | NO |  |  |
| 5 | `nombre` | `character varying(160)` | NO |  |  |
| 6 | `descripcion` | `text` | sí |  |  |
| 7 | `prioridad` | `integer` | NO |  |  |
| 8 | `condiciones` | `jsonb` | NO | `'{}'::jsonb` |  |
| 9 | `accion_deseada` | `character varying(15)` | NO |  |  |
| 10 | `crear_alerta_interna` | `boolean` | NO | `false` |  |
| 11 | `activa_deseada` | `boolean` | NO | `false` |  |
| 12 | `estado_aplicacion` | `character varying(16)` | NO | `'BORRADOR'::character varying` |  |
| 13 | `version_politica` | `integer` | NO | `1` |  |
| 14 | `regla_externa_id` | `character varying(150)` | sí |  |  |
| 15 | `hash_configuracion` | `character(64)` | sí |  |  |
| 16 | `creada_por` | `uuid` | NO |  | FK |
| 17 | `created_at` | `timestamp with time zone` | NO | `now()` |  |
| 18 | `updated_at` | `timestamp with time zone` | NO | `now()` |  |
| 19 | `aplicada_confirmada_at` | `timestamp with time zone` | sí |  |  |
| 20 | `deleted_at` | `timestamp with time zone` | sí |  |  |

**Restricciones**

- UNIQUE `uq_politicas_correo_tenant_id`: `UNIQUE (organizacion_id, id)`
- PK `politicas_correo_pkey`: `PRIMARY KEY (id)`
- FK `politicas_correo_organizacion_id_creada_por_fkey`: `FOREIGN KEY (organizacion_id, creada_por) REFERENCES usuarios(organizacion_id, id) ON DELETE RESTRICT`
- FK `politicas_correo_organizacion_id_fkey`: `FOREIGN KEY (organizacion_id) REFERENCES organizaciones(id) ON DELETE RESTRICT`
- FK `politicas_correo_organizacion_id_fuente_id_fkey`: `FOREIGN KEY (organizacion_id, fuente_id) REFERENCES fuentes_integracion(organizacion_id, id) ON DELETE RESTRICT`
- CHECK `politicas_correo_accion_deseada_check`: `CHECK (((accion_deseada)::text = ANY ((ARRAY['ENTREGAR'::character varying, 'ADVERTIR'::character varying, 'RETENER'::character varying, 'RECHAZAR'::character varying, 'DIFERIR'::character varying])::text[])))`
- CHECK `politicas_correo_check`: `CHECK ((((estado_aplicacion)::text <> 'APLICADA'::text) OR (aplicada_confirmada_at IS NOT NULL)))`
- CHECK `politicas_correo_codigo_check`: `CHECK ((btrim((codigo)::text) <> ''::text))`
- CHECK `politicas_correo_condiciones_check`: `CHECK ((jsonb_typeof(condiciones) = 'object'::text))`
- CHECK `politicas_correo_estado_aplicacion_check`: `CHECK (((estado_aplicacion)::text = ANY ((ARRAY['BORRADOR'::character varying, 'PENDIENTE'::character varying, 'APLICADA'::character varying, 'ERROR'::character varying, 'INACTIVA'::character varying])::text[])))`
- CHECK `politicas_correo_hash_configuracion_check`: `CHECK (((hash_configuracion IS NULL) OR (hash_configuracion ~ '^[0-9a-fA-F]{64}$'::text)))`
- CHECK `politicas_correo_nombre_check`: `CHECK ((btrim((nombre)::text) <> ''::text))`
- CHECK `politicas_correo_prioridad_check`: `CHECK (((prioridad >= 1) AND (prioridad <= 100000)))`
- CHECK `politicas_correo_version_politica_check`: `CHECK ((version_politica > 0))`

**Relaciones:** referencia a `fuentes_integracion`, `organizaciones`, `usuarios`; es referenciada por `despliegues_politica_correo`(organizacion_id,politica_id).

**Índices**

- `ix_politicas_prioridad`: `CREATE INDEX ix_politicas_prioridad ON politicas_correo USING btree (organizacion_id, fuente_id, activa_deseada, prioridad) WHERE (deleted_at IS NULL)`
- `politicas_correo_pkey`: `CREATE UNIQUE INDEX politicas_correo_pkey ON politicas_correo USING btree (id)`
- `uq_politicas_correo_tenant_id`: `CREATE UNIQUE INDEX uq_politicas_correo_tenant_id ON politicas_correo USING btree (organizacion_id, id)`
- `ux_politicas_codigo_vigente`: `CREATE UNIQUE INDEX ux_politicas_codigo_vigente ON politicas_correo USING btree (organizacion_id, fuente_id, lower((codigo)::text)) WHERE (deleted_at IS NULL)`

**Triggers**

- `trg_politicas_correo_updated` (función `fn_actualizar_updated_at`): `CREATE TRIGGER trg_politicas_correo_updated BEFORE UPDATE ON politicas_correo FOR EACH ROW EXECUTE FUNCTION fn_actualizar_updated_at()`
- `trg_validar_fuente_politica` (función `fn_validar_fuente_politica`): `CREATE TRIGGER trg_validar_fuente_politica BEFORE INSERT OR UPDATE OF organizacion_id, fuente_id ON politicas_correo FOR EACH ROW EXECUTE FUNCTION fn_validar_fuente_politica()`

**Consideraciones de seguridad:** Pertenece a una organización (`organizacion_id`): la organización efectiva sale de la sesión; recurso ajeno = 404. FK compuestas con `organizacion_id` (`politicas_correo_organizacion_id_creada_por_fkey`, `politicas_correo_organizacion_id_fuente_id_fkey`): impiden referenciar filas de otra organización. Guarda solo huellas/hash, nunca el valor en claro: `hash_configuracion`.

### despliegues_politica_correo

**Propósito:** Intentos de prueba/publicación/reversión con confirmación del gateway.  
**Origen:** V1 · **Columnas:** 17 · **FK:** 4 · **Índices:** 4 · **Triggers:** 0

| # | Columna | Tipo | Nulo | Predeterminado | Clave |
|---:|---|---|:---:|---|---|
| 1 | `id` | `uuid` | NO | `gen_random_uuid()` | PK |
| 2 | `organizacion_id` | `uuid` | NO |  | FK |
| 3 | `politica_id` | `uuid` | NO |  | FK |
| 4 | `solicitado_por` | `uuid` | NO |  | FK |
| 5 | `tipo` | `character varying(12)` | NO |  |  |
| 6 | `ambiente` | `character varying(12)` | NO | `'LABORATORIO'::character varying` |  |
| 7 | `estado` | `character varying(15)` | NO | `'SOLICITADO'::character varying` |  |
| 8 | `idempotencia_clave` | `character varying(180)` | sí |  |  |
| 9 | `config_solicitada` | `jsonb` | NO | `'{}'::jsonb` |  |
| 10 | `respuesta_gateway` | `jsonb` | NO | `'{}'::jsonb` |  |
| 11 | `hash_config_anterior` | `character(64)` | sí |  |  |
| 12 | `hash_config_nueva` | `character(64)` | sí |  |  |
| 13 | `referencia_gateway` | `character varying(255)` | sí |  |  |
| 14 | `reversa_de_id` | `uuid` | sí |  | FK |
| 15 | `error_redactado` | `text` | sí |  |  |
| 16 | `solicitada_at` | `timestamp with time zone` | NO | `now()` |  |
| 17 | `finalizada_at` | `timestamp with time zone` | sí |  |  |

**Restricciones**

- UNIQUE `uq_despliegues_tenant_id`: `UNIQUE (organizacion_id, id)`
- PK `despliegues_politica_correo_pkey`: `PRIMARY KEY (id)`
- FK `despliegues_politica_correo_organizacion_id_fkey`: `FOREIGN KEY (organizacion_id) REFERENCES organizaciones(id) ON DELETE RESTRICT`
- FK `despliegues_politica_correo_organizacion_id_politica_id_fkey`: `FOREIGN KEY (organizacion_id, politica_id) REFERENCES politicas_correo(organizacion_id, id) ON DELETE RESTRICT`
- FK `despliegues_politica_correo_organizacion_id_reversa_de_id_fkey`: `FOREIGN KEY (organizacion_id, reversa_de_id) REFERENCES despliegues_politica_correo(organizacion_id, id) ON DELETE RESTRICT`
- FK `despliegues_politica_correo_organizacion_id_solicitado_por_fkey`: `FOREIGN KEY (organizacion_id, solicitado_por) REFERENCES usuarios(organizacion_id, id) ON DELETE RESTRICT`
- CHECK `despliegues_politica_correo_ambiente_check`: `CHECK (((ambiente)::text = ANY ((ARRAY['LABORATORIO'::character varying, 'PRODUCCION'::character varying])::text[])))`
- CHECK `despliegues_politica_correo_check`: `CHECK (((finalizada_at IS NULL) OR (finalizada_at >= solicitada_at)))`
- CHECK `despliegues_politica_correo_config_solicitada_check`: `CHECK ((jsonb_typeof(config_solicitada) = 'object'::text))`
- CHECK `despliegues_politica_correo_estado_check`: `CHECK (((estado)::text = ANY ((ARRAY['SOLICITADO'::character varying, 'EN_PROCESO'::character varying, 'CONFIRMADO'::character varying, 'FALLIDO'::character varying, 'CANCELADO'::character varying])::text[])))`
- CHECK `despliegues_politica_correo_hash_config_anterior_check`: `CHECK (((hash_config_anterior IS NULL) OR (hash_config_anterior ~ '^[0-9a-fA-F]{64}$'::text)))`
- CHECK `despliegues_politica_correo_hash_config_nueva_check`: `CHECK (((hash_config_nueva IS NULL) OR (hash_config_nueva ~ '^[0-9a-fA-F]{64}$'::text)))`
- CHECK `despliegues_politica_correo_respuesta_gateway_check`: `CHECK ((jsonb_typeof(respuesta_gateway) = 'object'::text))`
- CHECK `despliegues_politica_correo_tipo_check`: `CHECK (((tipo)::text = ANY ((ARRAY['PROBAR'::character varying, 'PUBLICAR'::character varying, 'DESACTIVAR'::character varying, 'REVERTIR'::character varying])::text[])))`

**Relaciones:** referencia a `despliegues_politica_correo`, `organizaciones`, `politicas_correo`, `usuarios`; es referenciada por ninguna.

**Índices**

- `despliegues_politica_correo_pkey`: `CREATE UNIQUE INDEX despliegues_politica_correo_pkey ON despliegues_politica_correo USING btree (id)`
- `ix_despliegues_fecha`: `CREATE INDEX ix_despliegues_fecha ON despliegues_politica_correo USING btree (organizacion_id, politica_id, solicitada_at DESC)`
- `uq_despliegues_tenant_id`: `CREATE UNIQUE INDEX uq_despliegues_tenant_id ON despliegues_politica_correo USING btree (organizacion_id, id)`
- `ux_despliegues_idempotencia`: `CREATE UNIQUE INDEX ux_despliegues_idempotencia ON despliegues_politica_correo USING btree (organizacion_id, politica_id, idempotencia_clave) WHERE (idempotencia_clave IS NOT NULL)`

**Consideraciones de seguridad:** Pertenece a una organización (`organizacion_id`): la organización efectiva sale de la sesión; recurso ajeno = 404. FK compuestas con `organizacion_id` (`despliegues_politica_correo_organizacion_id_politica_id_fkey`, `despliegues_politica_correo_organizacion_id_reversa_de_id_fkey`, `despliegues_politica_correo_organizacion_id_solicitado_por_fkey`): impiden referenciar filas de otra organización. Guarda solo huellas/hash, nunca el valor en claro: `hash_config_anterior`, `hash_config_nueva`.

### credenciales_fuente

**Propósito:** Credenciales de maquina por fuente de integracion (D-C2-01): solo guarda una huella SHA-256 del secreto (256 bits aleatorios); el secreto en claro se muestra una unica vez al crearlo. (Cabecera de V4__credenciales_fuente.sql)  
**Origen:** V4 · **Columnas:** 12 · **FK:** 4 · **Índices:** 3 · **Triggers:** 0

| # | Columna | Tipo | Nulo | Predeterminado | Clave |
|---:|---|---|:---:|---|---|
| 1 | `id` | `uuid` | NO | `gen_random_uuid()` | PK |
| 2 | `organizacion_id` | `uuid` | NO |  | FK |
| 3 | `fuente_id` | `uuid` | NO |  | FK |
| 4 | `identificador_publico` | `character varying(32)` | NO |  |  |
| 5 | `secreto_hash` | `character(64)` | NO |  |  |
| 6 | `estado` | `character varying(10)` | NO | `'ACTIVA'::character varying` |  |
| 7 | `creada_at` | `timestamp with time zone` | NO | `now()` |  |
| 8 | `creada_por` | `uuid` | NO |  | FK |
| 9 | `expira_at` | `timestamp with time zone` | sí |  |  |
| 10 | `revocada_at` | `timestamp with time zone` | sí |  |  |
| 11 | `revocada_por` | `uuid` | sí |  | FK |
| 12 | `ultimo_uso_at` | `timestamp with time zone` | sí |  |  |

**Restricciones**

- UNIQUE `uq_credenciales_fuente_publico`: `UNIQUE (identificador_publico)`
- PK `credenciales_fuente_pkey`: `PRIMARY KEY (id)`
- FK `credenciales_fuente_organizacion_id_creada_por_fkey`: `FOREIGN KEY (organizacion_id, creada_por) REFERENCES usuarios(organizacion_id, id) ON DELETE RESTRICT`
- FK `credenciales_fuente_organizacion_id_fkey`: `FOREIGN KEY (organizacion_id) REFERENCES organizaciones(id) ON DELETE RESTRICT`
- FK `credenciales_fuente_organizacion_id_fuente_id_fkey`: `FOREIGN KEY (organizacion_id, fuente_id) REFERENCES fuentes_integracion(organizacion_id, id) ON DELETE RESTRICT`
- FK `credenciales_fuente_organizacion_id_revocada_por_fkey`: `FOREIGN KEY (organizacion_id, revocada_por) REFERENCES usuarios(organizacion_id, id) ON DELETE RESTRICT`
- CHECK `credenciales_fuente_check`: `CHECK ((((estado)::text <> 'REVOCADA'::text) OR ((revocada_at IS NOT NULL) AND (revocada_por IS NOT NULL))))`
- CHECK `credenciales_fuente_check1`: `CHECK ((((estado)::text = 'REVOCADA'::text) OR ((revocada_at IS NULL) AND (revocada_por IS NULL))))`
- CHECK `credenciales_fuente_check2`: `CHECK (((expira_at IS NULL) OR (expira_at > creada_at)))`
- CHECK `credenciales_fuente_estado_check`: `CHECK (((estado)::text = ANY ((ARRAY['ACTIVA'::character varying, 'REVOCADA'::character varying])::text[])))`
- CHECK `credenciales_fuente_identificador_publico_check`: `CHECK (((identificador_publico)::text ~ '^[A-Za-z0-9]{16,32}$'::text))`
- CHECK `credenciales_fuente_secreto_hash_check`: `CHECK ((secreto_hash ~ '^[0-9a-f]{64}$'::text))`

**Relaciones:** referencia a `fuentes_integracion`, `organizaciones`, `usuarios`; es referenciada por ninguna.

**Índices**

- `credenciales_fuente_pkey`: `CREATE UNIQUE INDEX credenciales_fuente_pkey ON credenciales_fuente USING btree (id)`
- `ix_credenciales_fuente_activas`: `CREATE INDEX ix_credenciales_fuente_activas ON credenciales_fuente USING btree (organizacion_id, fuente_id) WHERE ((estado)::text = 'ACTIVA'::text)`
- `uq_credenciales_fuente_publico`: `CREATE UNIQUE INDEX uq_credenciales_fuente_publico ON credenciales_fuente USING btree (identificador_publico)`

**Consideraciones de seguridad:** Pertenece a una organización (`organizacion_id`): la organización efectiva sale de la sesión; recurso ajeno = 404. FK compuestas con `organizacion_id` (`credenciales_fuente_organizacion_id_creada_por_fkey`, `credenciales_fuente_organizacion_id_fuente_id_fkey`, `credenciales_fuente_organizacion_id_revocada_por_fkey`): impiden referenciar filas de otra organización. Guarda solo huellas/hash, nunca el valor en claro: `secreto_hash`.

### agentes_wazuh

**Propósito:** Registro de agentes Wazuh por organizacion y por fuente WAZUH. (Cabecera de V5__agentes_wazuh.sql)  
**Origen:** V5 · **Columnas:** 19 · **FK:** 6 · **Índices:** 6 · **Triggers:** 3

| # | Columna | Tipo | Nulo | Predeterminado | Clave |
|---:|---|---|:---:|---|---|
| 1 | `id` | `uuid` | NO | `gen_random_uuid()` | PK |
| 2 | `organizacion_id` | `uuid` | NO |  | FK |
| 3 | `fuente_id` | `uuid` | NO |  | FK |
| 4 | `activo_id` | `uuid` | sí |  | FK |
| 5 | `wazuh_agent_id` | `character varying(100)` | sí |  |  |
| 6 | `nombre_equipo` | `character varying(200)` | NO |  |  |
| 7 | `estado_vinculacion` | `character varying(12)` | NO | `'SOLICITADO'::character varying` |  |
| 8 | `estado_conexion` | `character varying(15)` | NO | `'DESCONOCIDO'::character varying` |  |
| 9 | `solicitado_por` | `uuid` | NO |  | FK |
| 10 | `solicitado_at` | `timestamp with time zone` | NO | `now()` |  |
| 11 | `aprobado_por` | `uuid` | sí |  | FK |
| 12 | `aprobado_at` | `timestamp with time zone` | sí |  |  |
| 13 | `ultima_conexion_at` | `timestamp with time zone` | sí |  |  |
| 14 | `revocado_por` | `uuid` | sí |  | FK |
| 15 | `revocado_at` | `timestamp with time zone` | sí |  |  |
| 16 | `motivo_revocacion` | `text` | sí |  |  |
| 17 | `created_at` | `timestamp with time zone` | NO | `now()` |  |
| 18 | `updated_at` | `timestamp with time zone` | NO | `now()` |  |
| 19 | `version` | `integer` | NO | `0` |  |

**Restricciones**

- UNIQUE `uq_agentes_wazuh_tenant_id`: `UNIQUE (organizacion_id, id)`
- PK `agentes_wazuh_pkey`: `PRIMARY KEY (id)`
- FK `agentes_wazuh_organizacion_id_activo_id_fkey`: `FOREIGN KEY (organizacion_id, activo_id) REFERENCES activos(organizacion_id, id) ON DELETE RESTRICT`
- FK `agentes_wazuh_organizacion_id_aprobado_por_fkey`: `FOREIGN KEY (organizacion_id, aprobado_por) REFERENCES usuarios(organizacion_id, id) ON DELETE RESTRICT`
- FK `agentes_wazuh_organizacion_id_fkey`: `FOREIGN KEY (organizacion_id) REFERENCES organizaciones(id) ON DELETE RESTRICT`
- FK `agentes_wazuh_organizacion_id_fuente_id_fkey`: `FOREIGN KEY (organizacion_id, fuente_id) REFERENCES fuentes_integracion(organizacion_id, id) ON DELETE RESTRICT`
- FK `agentes_wazuh_organizacion_id_revocado_por_fkey`: `FOREIGN KEY (organizacion_id, revocado_por) REFERENCES usuarios(organizacion_id, id) ON DELETE RESTRICT`
- FK `agentes_wazuh_organizacion_id_solicitado_por_fkey`: `FOREIGN KEY (organizacion_id, solicitado_por) REFERENCES usuarios(organizacion_id, id) ON DELETE RESTRICT`
- CHECK `agentes_wazuh_check`: `CHECK ((((estado_vinculacion)::text <> 'SOLICITADO'::text) OR ((aprobado_por IS NULL) AND (aprobado_at IS NULL) AND (revocado_por IS NULL) AND (revocado_at IS NULL))))`
- CHECK `agentes_wazuh_check1`: `CHECK ((((estado_vinculacion)::text <> 'APROBADO'::text) OR ((wazuh_agent_id IS NOT NULL) AND (aprobado_por IS NOT NULL) AND (aprobado_at IS NOT NULL) AND (revocado_por IS NULL) AND (revocado_at IS NULL))))`
- CHECK `agentes_wazuh_check2`: `CHECK ((((estado_vinculacion)::text <> 'RECHAZADO'::text) OR ((aprobado_por IS NULL) AND (aprobado_at IS NULL) AND (revocado_por IS NOT NULL) AND (revocado_at IS NOT NULL) AND (btrim(COALESCE(motivo_revocacion, ''::text)) <> ''::text))))`
- CHECK `agentes_wazuh_check3`: `CHECK ((((estado_vinculacion)::text <> 'REVOCADO'::text) OR ((aprobado_por IS NOT NULL) AND (aprobado_at IS NOT NULL) AND (revocado_por IS NOT NULL) AND (revocado_at IS NOT NULL) AND (btrim(COALESCE(motivo_revocacion, ''::text)) <> ''::text))))`
- CHECK `agentes_wazuh_check4`: `CHECK (((revocado_at IS NULL) OR (revocado_at >= solicitado_at)))`
- CHECK `agentes_wazuh_check5`: `CHECK (((aprobado_at IS NULL) OR (aprobado_at >= solicitado_at)))`
- CHECK `agentes_wazuh_check6`: `CHECK ((((estado_conexion)::text <> ALL ((ARRAY['CONECTADO'::character varying, 'DESCONECTADO'::character varying])::text[])) OR (ultima_conexion_at IS NOT NULL)))`
- CHECK `agentes_wazuh_estado_conexion_check`: `CHECK (((estado_conexion)::text = ANY ((ARRAY['DESCONOCIDO'::character varying, 'NUNCA_CONECTADO'::character varying, 'CONECTADO'::character varying, 'DESCONECTADO'::character varying])::text[])))`
- CHECK `agentes_wazuh_estado_vinculacion_check`: `CHECK (((estado_vinculacion)::text = ANY ((ARRAY['SOLICITADO'::character varying, 'APROBADO'::character varying, 'RECHAZADO'::character varying, 'REVOCADO'::character varying])::text[])))`
- CHECK `agentes_wazuh_nombre_equipo_check`: `CHECK ((btrim((nombre_equipo)::text) <> ''::text))`
- CHECK `agentes_wazuh_version_check`: `CHECK ((version >= 0))`
- CHECK `agentes_wazuh_wazuh_agent_id_check`: `CHECK (((wazuh_agent_id IS NULL) OR ((wazuh_agent_id)::text ~ '^[A-Za-z0-9._-]{1,100}$'::text)))`

**Relaciones:** referencia a `activos`, `fuentes_integracion`, `organizaciones`, `usuarios`; es referenciada por ninguna.

**Índices**

- `agentes_wazuh_pkey`: `CREATE UNIQUE INDEX agentes_wazuh_pkey ON agentes_wazuh USING btree (id)`
- `ix_agentes_wazuh_activo`: `CREATE INDEX ix_agentes_wazuh_activo ON agentes_wazuh USING btree (organizacion_id, activo_id) WHERE (activo_id IS NOT NULL)`
- `ix_agentes_wazuh_estado`: `CREATE INDEX ix_agentes_wazuh_estado ON agentes_wazuh USING btree (organizacion_id, estado_vinculacion, created_at DESC)`
- `ix_agentes_wazuh_fuente`: `CREATE INDEX ix_agentes_wazuh_fuente ON agentes_wazuh USING btree (organizacion_id, fuente_id)`
- `uq_agentes_wazuh_tenant_id`: `CREATE UNIQUE INDEX uq_agentes_wazuh_tenant_id ON agentes_wazuh USING btree (organizacion_id, id)`
- `ux_agentes_wazuh_vigente`: `CREATE UNIQUE INDEX ux_agentes_wazuh_vigente ON agentes_wazuh USING btree (fuente_id, wazuh_agent_id) WHERE ((wazuh_agent_id IS NOT NULL) AND ((estado_vinculacion)::text = ANY ((ARRAY['SOLICITADO'::character varying, 'APROBADO'::character varying])::text[])))`

**Triggers**

- `trg_agentes_wazuh_updated` (función `fn_actualizar_updated_at`): `CREATE TRIGGER trg_agentes_wazuh_updated BEFORE UPDATE ON agentes_wazuh FOR EACH ROW EXECUTE FUNCTION fn_actualizar_updated_at()`
- `trg_proteger_agente_wazuh` (función `fn_proteger_agente_wazuh`): `CREATE TRIGGER trg_proteger_agente_wazuh BEFORE DELETE OR UPDATE ON agentes_wazuh FOR EACH ROW EXECUTE FUNCTION fn_proteger_agente_wazuh()`
- `trg_validar_agente_wazuh` (función `fn_validar_agente_wazuh`): `CREATE TRIGGER trg_validar_agente_wazuh BEFORE INSERT OR UPDATE OF organizacion_id, fuente_id ON agentes_wazuh FOR EACH ROW EXECUTE FUNCTION fn_validar_agente_wazuh()`

**Consideraciones de seguridad:** Pertenece a una organización (`organizacion_id`): la organización efectiva sale de la sesión; recurso ajeno = 404. FK compuestas con `organizacion_id` (`agentes_wazuh_organizacion_id_activo_id_fkey`, `agentes_wazuh_organizacion_id_aprobado_por_fkey`, `agentes_wazuh_organizacion_id_fuente_id_fkey`, `agentes_wazuh_organizacion_id_revocado_por_fkey`, `agentes_wazuh_organizacion_id_solicitado_por_fkey`): impiden referenciar filas de otra organización. Protección de historial o integridad por trigger: `trg_proteger_agente_wazuh`.

### credenciales_salientes_fuente

**Propósito:** Identidades de servicio con las que IncideSec CONSULTA un sistema externo (Wazuh Indexer o Manager API), por fuente.  
**Origen:** V7 · **Columnas:** 13 · **FK:** 4 · **Índices:** 3 · **Triggers:** 2

| # | Columna | Tipo | Nulo | Predeterminado | Clave |
|---:|---|---|:---:|---|---|
| 1 | `id` | `uuid` | NO | `gen_random_uuid()` | PK |
| 2 | `organizacion_id` | `uuid` | NO |  | FK |
| 3 | `fuente_id` | `uuid` | NO |  | FK |
| 4 | `proposito` | `character varying(10)` | NO |  |  |
| 5 | `usuario` | `character varying(128)` | NO |  |  |
| 6 | `secreto_cifrado` | `bytea` | NO |  |  |
| 7 | `clave_version` | `character varying(40)` | NO |  |  |
| 8 | `estado` | `character varying(10)` | NO | `'ACTIVA'::character varying` |  |
| 9 | `creada_por` | `uuid` | NO |  | FK |
| 10 | `creada_at` | `timestamp with time zone` | NO | `now()` |  |
| 11 | `ultimo_uso_at` | `timestamp with time zone` | sí |  |  |
| 12 | `revocada_por` | `uuid` | sí |  | FK |
| 13 | `revocada_at` | `timestamp with time zone` | sí |  |  |

**Restricciones**

- PK `credenciales_salientes_fuente_pkey`: `PRIMARY KEY (id)`
- FK `credenciales_salientes_fuente_organizacion_id_creada_por_fkey`: `FOREIGN KEY (organizacion_id, creada_por) REFERENCES usuarios(organizacion_id, id) ON DELETE RESTRICT`
- FK `credenciales_salientes_fuente_organizacion_id_fkey`: `FOREIGN KEY (organizacion_id) REFERENCES organizaciones(id) ON DELETE RESTRICT`
- FK `credenciales_salientes_fuente_organizacion_id_fuente_id_fkey`: `FOREIGN KEY (organizacion_id, fuente_id) REFERENCES fuentes_integracion(organizacion_id, id) ON DELETE RESTRICT`
- FK `credenciales_salientes_fuente_organizacion_id_revocada_por_fkey`: `FOREIGN KEY (organizacion_id, revocada_por) REFERENCES usuarios(organizacion_id, id) ON DELETE RESTRICT`
- CHECK `credenciales_salientes_fuente_check`: `CHECK ((((estado)::text <> 'REVOCADA'::text) OR ((revocada_at IS NOT NULL) AND (revocada_por IS NOT NULL))))`
- CHECK `credenciales_salientes_fuente_check1`: `CHECK ((((estado)::text = 'REVOCADA'::text) OR ((revocada_at IS NULL) AND (revocada_por IS NULL))))`
- CHECK `credenciales_salientes_fuente_clave_version_check`: `CHECK (((clave_version)::text ~ '^v[0-9]+:[0-9a-f]{12}$'::text))`
- CHECK `credenciales_salientes_fuente_estado_check`: `CHECK (((estado)::text = ANY ((ARRAY['ACTIVA'::character varying, 'REVOCADA'::character varying])::text[])))`
- CHECK `credenciales_salientes_fuente_proposito_check`: `CHECK (((proposito)::text = ANY ((ARRAY['INDEXER'::character varying, 'MANAGER'::character varying])::text[])))`
- CHECK `credenciales_salientes_fuente_secreto_cifrado_check`: `CHECK (((octet_length(secreto_cifrado) >= 29) AND (octet_length(secreto_cifrado) <= 2048)))`
- CHECK `credenciales_salientes_fuente_usuario_check`: `CHECK (((usuario)::text ~ '^[A-Za-z0-9._@-]{1,128}$'::text))`

**Relaciones:** referencia a `fuentes_integracion`, `organizaciones`, `usuarios`; es referenciada por ninguna.

**Índices**

- `credenciales_salientes_fuente_pkey`: `CREATE UNIQUE INDEX credenciales_salientes_fuente_pkey ON credenciales_salientes_fuente USING btree (id)`
- `ix_credenciales_salientes_org`: `CREATE INDEX ix_credenciales_salientes_org ON credenciales_salientes_fuente USING btree (organizacion_id, fuente_id)`
- `ux_credenciales_salientes_activa`: `CREATE UNIQUE INDEX ux_credenciales_salientes_activa ON credenciales_salientes_fuente USING btree (fuente_id, proposito) WHERE ((estado)::text = 'ACTIVA'::text)`

**Triggers**

- `trg_proteger_credencial_saliente` (función `fn_proteger_credencial_saliente`): `CREATE TRIGGER trg_proteger_credencial_saliente BEFORE DELETE OR UPDATE ON credenciales_salientes_fuente FOR EACH ROW EXECUTE FUNCTION fn_proteger_credencial_saliente()`
- `trg_validar_credencial_saliente` (función `fn_validar_credencial_saliente`): `CREATE TRIGGER trg_validar_credencial_saliente BEFORE INSERT ON credenciales_salientes_fuente FOR EACH ROW EXECUTE FUNCTION fn_validar_credencial_saliente()`

**Consideraciones de seguridad:** Pertenece a una organización (`organizacion_id`): la organización efectiva sale de la sesión; recurso ajeno = 404. FK compuestas con `organizacion_id` (`credenciales_salientes_fuente_organizacion_id_creada_por_fkey`, `credenciales_salientes_fuente_organizacion_id_fuente_id_fkey`, `credenciales_salientes_fuente_organizacion_id_revocada_por_fkey`): impiden referenciar filas de otra organización. Guarda solo cifrado (la clave está fuera de la base): `secreto_cifrado`. Protección de historial o integridad por trigger: `trg_proteger_credencial_saliente`.

## Inteligencia artificial (Nexo)

### conjuntos_datos_ia

**Propósito:** Datasets versionados para entrenamiento y evaluación reproducible.  
**Origen:** V1 · **Columnas:** 16 · **FK:** 1 · **Índices:** 4 · **Triggers:** 0

| # | Columna | Tipo | Nulo | Predeterminado | Clave |
|---:|---|---|:---:|---|---|
| 1 | `id` | `uuid` | NO | `gen_random_uuid()` | PK |
| 2 | `organizacion_id` | `uuid` | NO |  | FK |
| 3 | `codigo` | `character varying(90)` | NO |  |  |
| 4 | `version_dataset` | `character varying(50)` | NO |  |  |
| 5 | `proposito` | `character varying(20)` | NO |  |  |
| 6 | `descripcion` | `text` | sí |  |  |
| 7 | `procedencia` | `text` | NO |  |  |
| 8 | `licencia` | `character varying(200)` | sí |  |  |
| 9 | `metodo_etiquetado` | `text` | sí |  |  |
| 10 | `etiquetas` | `jsonb` | NO | `'[]'::jsonb` |  |
| 11 | `particiones` | `jsonb` | NO | `'{}'::jsonb` |  |
| 12 | `total_registros` | `integer` | NO |  |  |
| 13 | `anonimizado` | `boolean` | NO | `false` |  |
| 14 | `ruta_artefacto_privada` | `text` | NO |  |  |
| 15 | `sha256` | `character(64)` | NO |  |  |
| 16 | `created_at` | `timestamp with time zone` | NO | `now()` |  |

**Restricciones**

- UNIQUE `uq_datasets_ia_tenant_id`: `UNIQUE (organizacion_id, id)`
- UNIQUE `uq_datasets_ia_version`: `UNIQUE (organizacion_id, codigo, version_dataset)`
- PK `conjuntos_datos_ia_pkey`: `PRIMARY KEY (id)`
- FK `conjuntos_datos_ia_organizacion_id_fkey`: `FOREIGN KEY (organizacion_id) REFERENCES organizaciones(id) ON DELETE RESTRICT`
- CHECK `conjuntos_datos_ia_codigo_check`: `CHECK ((btrim((codigo)::text) <> ''::text))`
- CHECK `conjuntos_datos_ia_etiquetas_check`: `CHECK ((jsonb_typeof(etiquetas) = 'array'::text))`
- CHECK `conjuntos_datos_ia_particiones_check`: `CHECK ((jsonb_typeof(particiones) = 'object'::text))`
- CHECK `conjuntos_datos_ia_procedencia_check`: `CHECK ((btrim(procedencia) <> ''::text))`
- CHECK `conjuntos_datos_ia_proposito_check`: `CHECK (((proposito)::text = ANY ((ARRAY['CLASIFICACION'::character varying, 'RECUPERACION'::character varying, 'RESUMEN'::character varying, 'ASISTENTE'::character varying])::text[])))`
- CHECK `conjuntos_datos_ia_ruta_artefacto_privada_check`: `CHECK ((btrim(ruta_artefacto_privada) <> ''::text))`
- CHECK `conjuntos_datos_ia_sha256_check`: `CHECK ((sha256 ~ '^[0-9a-fA-F]{64}$'::text))`
- CHECK `conjuntos_datos_ia_total_registros_check`: `CHECK ((total_registros >= 0))`

**Relaciones:** referencia a `organizaciones`; es referenciada por `evaluaciones_ia`(organizacion_id,dataset_id), `modelos_ia`(organizacion_id,dataset_id).

**Índices**

- `conjuntos_datos_ia_pkey`: `CREATE UNIQUE INDEX conjuntos_datos_ia_pkey ON conjuntos_datos_ia USING btree (id)`
- `ix_datasets_proposito`: `CREATE INDEX ix_datasets_proposito ON conjuntos_datos_ia USING btree (organizacion_id, proposito, created_at DESC)`
- `uq_datasets_ia_tenant_id`: `CREATE UNIQUE INDEX uq_datasets_ia_tenant_id ON conjuntos_datos_ia USING btree (organizacion_id, id)`
- `uq_datasets_ia_version`: `CREATE UNIQUE INDEX uq_datasets_ia_version ON conjuntos_datos_ia USING btree (organizacion_id, codigo, version_dataset)`

**Consideraciones de seguridad:** Pertenece a una organización (`organizacion_id`): la organización efectiva sale de la sesión; recurso ajeno = 404.

### modelos_ia

**Propósito:** Inventario de modelos o mecanismos de asistencia realmente versionados.  
**Origen:** V1 · **Columnas:** 15 · **FK:** 2 · **Índices:** 4 · **Triggers:** 0

| # | Columna | Tipo | Nulo | Predeterminado | Clave |
|---:|---|---|:---:|---|---|
| 1 | `id` | `uuid` | NO | `gen_random_uuid()` | PK |
| 2 | `organizacion_id` | `uuid` | NO |  | FK |
| 3 | `dataset_id` | `uuid` | sí |  | FK |
| 4 | `codigo` | `character varying(90)` | NO |  |  |
| 5 | `version_modelo` | `character varying(50)` | NO |  |  |
| 6 | `tipo` | `character varying(17)` | NO |  |  |
| 7 | `algoritmo` | `character varying(90)` | NO |  |  |
| 8 | `parametros` | `jsonb` | NO | `'{}'::jsonb` |  |
| 9 | `ruta_artefacto_privada` | `text` | sí |  |  |
| 10 | `sha256` | `character(64)` | sí |  |  |
| 11 | `proveedor_referencia` | `character varying(160)` | sí |  |  |
| 12 | `estado` | `character varying(12)` | NO | `'BORRADOR'::character varying` |  |
| 13 | `activo` | `boolean` | NO | `false` |  |
| 14 | `created_at` | `timestamp with time zone` | NO | `now()` |  |
| 15 | `validado_at` | `timestamp with time zone` | sí |  |  |

**Restricciones**

- UNIQUE `uq_modelos_ia_tenant_id`: `UNIQUE (organizacion_id, id)`
- UNIQUE `uq_modelos_ia_version`: `UNIQUE (organizacion_id, codigo, version_modelo)`
- PK `modelos_ia_pkey`: `PRIMARY KEY (id)`
- FK `modelos_ia_organizacion_id_dataset_id_fkey`: `FOREIGN KEY (organizacion_id, dataset_id) REFERENCES conjuntos_datos_ia(organizacion_id, id) ON DELETE RESTRICT`
- FK `modelos_ia_organizacion_id_fkey`: `FOREIGN KEY (organizacion_id) REFERENCES organizaciones(id) ON DELETE RESTRICT`
- CHECK `modelos_ia_algoritmo_check`: `CHECK ((btrim((algoritmo)::text) <> ''::text))`
- CHECK `modelos_ia_check`: `CHECK (((NOT activo) OR ((estado)::text = 'VALIDADO'::text)))`
- CHECK `modelos_ia_codigo_check`: `CHECK ((btrim((codigo)::text) <> ''::text))`
- CHECK `modelos_ia_estado_check`: `CHECK (((estado)::text = ANY ((ARRAY['BORRADOR'::character varying, 'VALIDADO'::character varying, 'RETIRADO'::character varying])::text[])))`
- CHECK `modelos_ia_parametros_check`: `CHECK ((jsonb_typeof(parametros) = 'object'::text))`
- CHECK `modelos_ia_sha256_check`: `CHECK (((sha256 IS NULL) OR (sha256 ~ '^[0-9a-fA-F]{64}$'::text)))`
- CHECK `modelos_ia_tipo_check`: `CHECK (((tipo)::text = ANY ((ARRAY['CLASIFICACION'::character varying, 'RECUPERACION'::character varying, 'RESUMEN'::character varying, 'ASISTENTE'::character varying])::text[])))`

**Relaciones:** referencia a `conjuntos_datos_ia`, `organizaciones`; es referenciada por `evaluaciones_ia`(organizacion_id,modelo_id), `resultados_ia`(organizacion_id,modelo_id).

**Índices**

- `modelos_ia_pkey`: `CREATE UNIQUE INDEX modelos_ia_pkey ON modelos_ia USING btree (id)`
- `uq_modelos_ia_tenant_id`: `CREATE UNIQUE INDEX uq_modelos_ia_tenant_id ON modelos_ia USING btree (organizacion_id, id)`
- `uq_modelos_ia_version`: `CREATE UNIQUE INDEX uq_modelos_ia_version ON modelos_ia USING btree (organizacion_id, codigo, version_modelo)`
- `ux_modelos_ia_activo_tipo`: `CREATE UNIQUE INDEX ux_modelos_ia_activo_tipo ON modelos_ia USING btree (organizacion_id, tipo) WHERE activo`

**Consideraciones de seguridad:** Pertenece a una organización (`organizacion_id`): la organización efectiva sale de la sesión; recurso ajeno = 404. FK compuestas con `organizacion_id` (`modelos_ia_organizacion_id_dataset_id_fkey`): impiden referenciar filas de otra organización.

### evaluaciones_ia

**Propósito:** Evaluaciones experimentales reproducibles, anexos y métricas.  
**Origen:** V1 · **Columnas:** 15 · **FK:** 4 · **Índices:** 3 · **Triggers:** 0

| # | Columna | Tipo | Nulo | Predeterminado | Clave |
|---:|---|---|:---:|---|---|
| 1 | `id` | `uuid` | NO | `gen_random_uuid()` | PK |
| 2 | `organizacion_id` | `uuid` | NO |  | FK |
| 3 | `modelo_id` | `uuid` | NO |  | FK |
| 4 | `dataset_id` | `uuid` | NO |  | FK |
| 5 | `evaluador_id` | `uuid` | sí |  | FK |
| 6 | `tipo` | `character varying(17)` | NO |  |  |
| 7 | `particion_evaluada` | `character varying(30)` | NO |  |  |
| 8 | `semilla` | `integer` | sí |  |  |
| 9 | `baseline` | `character varying(160)` | sí |  |  |
| 10 | `metricas` | `jsonb` | NO | `'{}'::jsonb` |  |
| 11 | `matriz_confusion` | `jsonb` | sí |  |  |
| 12 | `parametros_prueba` | `jsonb` | NO | `'{}'::jsonb` |  |
| 13 | `commit_codigo` | `character varying(80)` | sí |  |  |
| 14 | `evidencia_ruta_privada` | `text` | sí |  |  |
| 15 | `evaluada_at` | `timestamp with time zone` | NO | `now()` |  |

**Restricciones**

- UNIQUE `uq_evaluaciones_ia_tenant_id`: `UNIQUE (organizacion_id, id)`
- PK `evaluaciones_ia_pkey`: `PRIMARY KEY (id)`
- FK `evaluaciones_ia_organizacion_id_dataset_id_fkey`: `FOREIGN KEY (organizacion_id, dataset_id) REFERENCES conjuntos_datos_ia(organizacion_id, id) ON DELETE RESTRICT`
- FK `evaluaciones_ia_organizacion_id_evaluador_id_fkey`: `FOREIGN KEY (organizacion_id, evaluador_id) REFERENCES usuarios(organizacion_id, id) ON DELETE RESTRICT`
- FK `evaluaciones_ia_organizacion_id_fkey`: `FOREIGN KEY (organizacion_id) REFERENCES organizaciones(id) ON DELETE RESTRICT`
- FK `evaluaciones_ia_organizacion_id_modelo_id_fkey`: `FOREIGN KEY (organizacion_id, modelo_id) REFERENCES modelos_ia(organizacion_id, id) ON DELETE RESTRICT`
- CHECK `evaluaciones_ia_matriz_confusion_check`: `CHECK (((matriz_confusion IS NULL) OR (jsonb_typeof(matriz_confusion) = 'array'::text)))`
- CHECK `evaluaciones_ia_metricas_check`: `CHECK ((jsonb_typeof(metricas) = 'object'::text))`
- CHECK `evaluaciones_ia_parametros_prueba_check`: `CHECK ((jsonb_typeof(parametros_prueba) = 'object'::text))`
- CHECK `evaluaciones_ia_particion_evaluada_check`: `CHECK ((btrim((particion_evaluada)::text) <> ''::text))`
- CHECK `evaluaciones_ia_tipo_check`: `CHECK (((tipo)::text = ANY ((ARRAY['CLASIFICACION'::character varying, 'RECUPERACION'::character varying, 'RESUMEN'::character varying, 'ASISTENTE'::character varying])::text[])))`

**Relaciones:** referencia a `conjuntos_datos_ia`, `modelos_ia`, `organizaciones`, `usuarios`; es referenciada por ninguna.

**Índices**

- `evaluaciones_ia_pkey`: `CREATE UNIQUE INDEX evaluaciones_ia_pkey ON evaluaciones_ia USING btree (id)`
- `ix_evaluaciones_ia_modelo`: `CREATE INDEX ix_evaluaciones_ia_modelo ON evaluaciones_ia USING btree (organizacion_id, modelo_id, evaluada_at DESC)`
- `uq_evaluaciones_ia_tenant_id`: `CREATE UNIQUE INDEX uq_evaluaciones_ia_tenant_id ON evaluaciones_ia USING btree (organizacion_id, id)`

**Consideraciones de seguridad:** Pertenece a una organización (`organizacion_id`): la organización efectiva sale de la sesión; recurso ajeno = 404. FK compuestas con `organizacion_id` (`evaluaciones_ia_organizacion_id_dataset_id_fkey`, `evaluaciones_ia_organizacion_id_evaluador_id_fkey`, `evaluaciones_ia_organizacion_id_modelo_id_fkey`): impiden referenciar filas de otra organización.

### resultados_ia

**Propósito:** Resultados inferenciales y UNICA decisión humana documentada. No hay tabla decisiones_ia adicional: cada resolucion se audita en eventos_auditoria.  
**Origen:** V1 · **Columnas:** 18 · **FK:** 6 · **Índices:** 5 · **Triggers:** 2
  
**Comentario en la base:** Salida original inmutable y una decisión humana auditable sobre sugerencias operativas.

| # | Columna | Tipo | Nulo | Predeterminado | Clave |
|---:|---|---|:---:|---|---|
| 1 | `id` | `uuid` | NO | `gen_random_uuid()` | PK |
| 2 | `organizacion_id` | `uuid` | NO |  | FK |
| 3 | `modelo_id` | `uuid` | NO |  | FK |
| 4 | `incidente_id` | `uuid` | sí |  | FK |
| 5 | `senal_id` | `uuid` | sí |  | FK |
| 6 | `solicitado_por` | `uuid` | sí |  | FK |
| 7 | `tipo` | `character varying(18)` | NO |  |  |
| 8 | `salida` | `jsonb` | NO | `'{}'::jsonb` |  |
| 9 | `referencias` | `jsonb` | NO | `'[]'::jsonb` |  |
| 10 | `hash_contexto` | `character(64)` | sí |  |  |
| 11 | `confianza` | `numeric(7,6)` | sí |  |  |
| 12 | `metodo_confianza` | `character varying(120)` | sí |  |  |
| 13 | `decision` | `character varying(12)` | NO | `'PENDIENTE'::character varying` |  |
| 14 | `decision_por` | `uuid` | sí |  | FK |
| 15 | `decision_at` | `timestamp with time zone` | sí |  |  |
| 16 | `justificacion_decision` | `text` | sí |  |  |
| 17 | `salida_modificada` | `jsonb` | sí |  |  |
| 18 | `creada_at` | `timestamp with time zone` | NO | `now()` |  |

**Restricciones**

- UNIQUE `uq_resultados_ia_tenant_id`: `UNIQUE (organizacion_id, id)`
- PK `resultados_ia_pkey`: `PRIMARY KEY (id)`
- FK `resultados_ia_organizacion_id_decision_por_fkey`: `FOREIGN KEY (organizacion_id, decision_por) REFERENCES usuarios(organizacion_id, id) ON DELETE RESTRICT`
- FK `resultados_ia_organizacion_id_fkey`: `FOREIGN KEY (organizacion_id) REFERENCES organizaciones(id) ON DELETE RESTRICT`
- FK `resultados_ia_organizacion_id_incidente_id_fkey`: `FOREIGN KEY (organizacion_id, incidente_id) REFERENCES incidentes(organizacion_id, id) ON DELETE RESTRICT`
- FK `resultados_ia_organizacion_id_modelo_id_fkey`: `FOREIGN KEY (organizacion_id, modelo_id) REFERENCES modelos_ia(organizacion_id, id) ON DELETE RESTRICT`
- FK `resultados_ia_organizacion_id_senal_id_fkey`: `FOREIGN KEY (organizacion_id, senal_id) REFERENCES senales(organizacion_id, id) ON DELETE RESTRICT`
- FK `resultados_ia_organizacion_id_solicitado_por_fkey`: `FOREIGN KEY (organizacion_id, solicitado_por) REFERENCES usuarios(organizacion_id, id) ON DELETE RESTRICT`
- CHECK `resultados_ia_check`: `CHECK (((confianza IS NULL) OR (NULLIF(btrim((metodo_confianza)::text), ''::text) IS NOT NULL)))`
- CHECK `resultados_ia_check1`: `CHECK (((((decision)::text = ANY ((ARRAY['PENDIENTE'::character varying, 'NO_APLICA'::character varying])::text[])) AND (decision_por IS NULL) AND (decision_at IS NULL) AND (salida_modificada IS NULL)) OR (((decision)::text = ANY ((ARRAY['ACEPTADA'::character varying, 'MODIFICADA'::character varying, 'RECHAZADA'::character varying])::text[])) AND (decision_por IS NOT NULL) AND (decision_at IS NOT NULL) AND (decision_at >= creada_at))))`
- CHECK `resultados_ia_check2`: `CHECK ((((decision)::text <> 'MODIFICADA'::text) OR (salida_modificada IS NOT NULL)))`
- CHECK `resultados_ia_check3`: `CHECK ((((decision)::text <> ALL ((ARRAY['MODIFICADA'::character varying, 'RECHAZADA'::character varying])::text[])) OR (NULLIF(btrim(justificacion_decision), ''::text) IS NOT NULL)))`
- CHECK `resultados_ia_confianza_check`: `CHECK (((confianza IS NULL) OR ((confianza >= (0)::numeric) AND (confianza <= (1)::numeric))))`
- CHECK `resultados_ia_decision_check`: `CHECK (((decision)::text = ANY ((ARRAY['PENDIENTE'::character varying, 'ACEPTADA'::character varying, 'MODIFICADA'::character varying, 'RECHAZADA'::character varying, 'NO_APLICA'::character varying])::text[])))`
- CHECK `resultados_ia_hash_contexto_check`: `CHECK (((hash_contexto IS NULL) OR (hash_contexto ~ '^[0-9a-fA-F]{64}$'::text)))`
- CHECK `resultados_ia_referencias_check`: `CHECK ((jsonb_typeof(referencias) = 'array'::text))`
- CHECK `resultados_ia_salida_check`: `CHECK ((jsonb_typeof(salida) = 'object'::text))`
- CHECK `resultados_ia_salida_modificada_check`: `CHECK (((salida_modificada IS NULL) OR (jsonb_typeof(salida_modificada) = 'object'::text)))`
- CHECK `resultados_ia_tipo_check`: `CHECK (((tipo)::text = ANY ((ARRAY['CLASIFICACION'::character varying, 'RECUPERACION'::character varying, 'RESUMEN'::character varying, 'RECOMENDACION'::character varying, 'RESPUESTA_CHAT'::character varying])::text[])))`

**Relaciones:** referencia a `incidentes`, `modelos_ia`, `organizaciones`, `senales`, `usuarios`; es referenciada por `mensajes_ia`(organizacion_id,resultado_ia_id).

**Índices**

- `ix_resultados_ia_incidente`: `CREATE INDEX ix_resultados_ia_incidente ON resultados_ia USING btree (organizacion_id, incidente_id, creada_at DESC) WHERE (incidente_id IS NOT NULL)`
- `ix_resultados_ia_pendientes`: `CREATE INDEX ix_resultados_ia_pendientes ON resultados_ia USING btree (organizacion_id, decision, creada_at DESC) WHERE ((decision)::text = 'PENDIENTE'::text)`
- `ix_resultados_ia_senal`: `CREATE INDEX ix_resultados_ia_senal ON resultados_ia USING btree (organizacion_id, senal_id, creada_at DESC) WHERE (senal_id IS NOT NULL)`
- `resultados_ia_pkey`: `CREATE UNIQUE INDEX resultados_ia_pkey ON resultados_ia USING btree (id)`
- `uq_resultados_ia_tenant_id`: `CREATE UNIQUE INDEX uq_resultados_ia_tenant_id ON resultados_ia USING btree (organizacion_id, id)`

**Triggers**

- `trg_auditar_decision_ia` (función `fn_auditar_decision_ia`): `CREATE TRIGGER trg_auditar_decision_ia AFTER UPDATE ON resultados_ia FOR EACH ROW EXECUTE FUNCTION fn_auditar_decision_ia()`
- `trg_resultado_ia_resolucion` (función `fn_controlar_resolucion_ia`): `CREATE TRIGGER trg_resultado_ia_resolucion BEFORE DELETE OR UPDATE ON resultados_ia FOR EACH ROW EXECUTE FUNCTION fn_controlar_resolucion_ia()`

**Consideraciones de seguridad:** Pertenece a una organización (`organizacion_id`): la organización efectiva sale de la sesión; recurso ajeno = 404. FK compuestas con `organizacion_id` (`resultados_ia_organizacion_id_decision_por_fkey`, `resultados_ia_organizacion_id_incidente_id_fkey`, `resultados_ia_organizacion_id_modelo_id_fkey`, `resultados_ia_organizacion_id_senal_id_fkey`, `resultados_ia_organizacion_id_solicitado_por_fkey`): impiden referenciar filas de otra organización. Guarda solo huellas/hash, nunca el valor en claro: `hash_contexto`.

### conversaciones_ia

**Propósito:** Conversación del asistente, siempre asociada a un usuario/organización.  
**Origen:** V1 · **Columnas:** 10 · **FK:** 2 · **Índices:** 3 · **Triggers:** 1

| # | Columna | Tipo | Nulo | Predeterminado | Clave |
|---:|---|---|:---:|---|---|
| 1 | `id` | `uuid` | NO | `gen_random_uuid()` | PK |
| 2 | `organizacion_id` | `uuid` | NO |  | FK |
| 3 | `usuario_id` | `uuid` | NO |  | FK |
| 4 | `titulo` | `character varying(160)` | sí |  |  |
| 5 | `estado` | `character varying(12)` | NO | `'ACTIVA'::character varying` |  |
| 6 | `contexto_autorizado` | `jsonb` | NO | `'{}'::jsonb` |  |
| 7 | `created_at` | `timestamp with time zone` | NO | `now()` |  |
| 8 | `updated_at` | `timestamp with time zone` | NO | `now()` |  |
| 9 | `cerrada_at` | `timestamp with time zone` | sí |  |  |
| 10 | `deleted_at` | `timestamp with time zone` | sí |  |  |

**Restricciones**

- UNIQUE `uq_conversaciones_ia_tenant_id`: `UNIQUE (organizacion_id, id)`
- PK `conversaciones_ia_pkey`: `PRIMARY KEY (id)`
- FK `conversaciones_ia_organizacion_id_fkey`: `FOREIGN KEY (organizacion_id) REFERENCES organizaciones(id) ON DELETE RESTRICT`
- FK `conversaciones_ia_organizacion_id_usuario_id_fkey`: `FOREIGN KEY (organizacion_id, usuario_id) REFERENCES usuarios(organizacion_id, id) ON DELETE RESTRICT`
- CHECK `conversaciones_ia_contexto_autorizado_check`: `CHECK ((jsonb_typeof(contexto_autorizado) = 'object'::text))`
- CHECK `conversaciones_ia_estado_check`: `CHECK (((estado)::text = ANY ((ARRAY['ACTIVA'::character varying, 'CERRADA'::character varying, 'ARCHIVADA'::character varying])::text[])))`

**Relaciones:** referencia a `organizaciones`, `usuarios`; es referenciada por `mensajes_ia`(organizacion_id,conversacion_id).

**Índices**

- `conversaciones_ia_pkey`: `CREATE UNIQUE INDEX conversaciones_ia_pkey ON conversaciones_ia USING btree (id)`
- `ix_conversaciones_ia_usuario`: `CREATE INDEX ix_conversaciones_ia_usuario ON conversaciones_ia USING btree (organizacion_id, usuario_id, created_at DESC) WHERE (deleted_at IS NULL)`
- `uq_conversaciones_ia_tenant_id`: `CREATE UNIQUE INDEX uq_conversaciones_ia_tenant_id ON conversaciones_ia USING btree (organizacion_id, id)`

**Triggers**

- `trg_conversaciones_ia_updated` (función `fn_actualizar_updated_at`): `CREATE TRIGGER trg_conversaciones_ia_updated BEFORE UPDATE ON conversaciones_ia FOR EACH ROW EXECUTE FUNCTION fn_actualizar_updated_at()`

**Consideraciones de seguridad:** Pertenece a una organización (`organizacion_id`): la organización efectiva sale de la sesión; recurso ajeno = 404. FK compuestas con `organizacion_id` (`conversaciones_ia_organizacion_id_usuario_id_fkey`): impiden referenciar filas de otra organización.

### mensajes_ia

**Propósito:** Mensajes; referencias a la procedencia sin replicar archivos completos.  
**Origen:** V1 · **Columnas:** 10 · **FK:** 3 · **Índices:** 3 · **Triggers:** 0

| # | Columna | Tipo | Nulo | Predeterminado | Clave |
|---:|---|---|:---:|---|---|
| 1 | `id` | `uuid` | NO | `gen_random_uuid()` | PK |
| 2 | `organizacion_id` | `uuid` | NO |  | FK |
| 3 | `conversacion_id` | `uuid` | NO |  | FK |
| 4 | `resultado_ia_id` | `uuid` | sí |  | FK |
| 5 | `rol` | `character varying(12)` | NO |  |  |
| 6 | `contenido` | `text` | NO |  |  |
| 7 | `referencias` | `jsonb` | NO | `'[]'::jsonb` |  |
| 8 | `tokens_estimados` | `integer` | sí |  |  |
| 9 | `creada_at` | `timestamp with time zone` | NO | `now()` |  |
| 10 | `oculta_at` | `timestamp with time zone` | sí |  |  |

**Restricciones**

- UNIQUE `uq_mensajes_ia_tenant_id`: `UNIQUE (organizacion_id, id)`
- PK `mensajes_ia_pkey`: `PRIMARY KEY (id)`
- FK `mensajes_ia_organizacion_id_conversacion_id_fkey`: `FOREIGN KEY (organizacion_id, conversacion_id) REFERENCES conversaciones_ia(organizacion_id, id) ON DELETE RESTRICT`
- FK `mensajes_ia_organizacion_id_fkey`: `FOREIGN KEY (organizacion_id) REFERENCES organizaciones(id) ON DELETE RESTRICT`
- FK `mensajes_ia_organizacion_id_resultado_ia_id_fkey`: `FOREIGN KEY (organizacion_id, resultado_ia_id) REFERENCES resultados_ia(organizacion_id, id) ON DELETE RESTRICT`
- CHECK `mensajes_ia_contenido_check`: `CHECK ((btrim(contenido) <> ''::text))`
- CHECK `mensajes_ia_referencias_check`: `CHECK ((jsonb_typeof(referencias) = 'array'::text))`
- CHECK `mensajes_ia_rol_check`: `CHECK (((rol)::text = ANY ((ARRAY['USUARIO'::character varying, 'ASISTENTE'::character varying, 'HERRAMIENTA'::character varying])::text[])))`
- CHECK `mensajes_ia_tokens_estimados_check`: `CHECK (((tokens_estimados IS NULL) OR (tokens_estimados >= 0)))`

**Relaciones:** referencia a `conversaciones_ia`, `organizaciones`, `resultados_ia`; es referenciada por ninguna.

**Índices**

- `ix_mensajes_ia_conversacion`: `CREATE INDEX ix_mensajes_ia_conversacion ON mensajes_ia USING btree (organizacion_id, conversacion_id, creada_at, id)`
- `mensajes_ia_pkey`: `CREATE UNIQUE INDEX mensajes_ia_pkey ON mensajes_ia USING btree (id)`
- `uq_mensajes_ia_tenant_id`: `CREATE UNIQUE INDEX uq_mensajes_ia_tenant_id ON mensajes_ia USING btree (organizacion_id, id)`

**Consideraciones de seguridad:** Pertenece a una organización (`organizacion_id`): la organización efectiva sale de la sesión; recurso ajeno = 404. FK compuestas con `organizacion_id` (`mensajes_ia_organizacion_id_conversacion_id_fkey`, `mensajes_ia_organizacion_id_resultado_ia_id_fkey`): impiden referenciar filas de otra organización.

## Transversal

### eventos_auditoria

**Propósito:** EVENTOS_AUDITORIA (append-only para usuarios de aplicacion)  
**Origen:** V1 · **Columnas:** 10 · **FK:** 2 · **Índices:** 3 · **Triggers:** 1

| # | Columna | Tipo | Nulo | Predeterminado | Clave |
|---:|---|---|:---:|---|---|
| 1 | `id` | `uuid` | NO | `gen_random_uuid()` | PK |
| 2 | `organizacion_id` | `uuid` | NO |  | FK |
| 3 | `actor_id` | `uuid` | sí |  | FK |
| 4 | `accion` | `character varying(100)` | NO |  |  |
| 5 | `entidad` | `character varying(80)` | NO |  |  |
| 6 | `entidad_id` | `uuid` | sí |  |  |
| 7 | `antes` | `jsonb` | sí |  |  |
| 8 | `despues` | `jsonb` | sí |  |  |
| 9 | `creado_at` | `timestamp with time zone` | NO | `now()` |  |
| 10 | `correlacion_id` | `uuid` | sí |  |  |

**Restricciones**

- PK `eventos_auditoria_pkey`: `PRIMARY KEY (id)`
- FK `eventos_auditoria_organizacion_id_actor_id_fkey`: `FOREIGN KEY (organizacion_id, actor_id) REFERENCES usuarios(organizacion_id, id) ON DELETE RESTRICT`
- FK `eventos_auditoria_organizacion_id_fkey`: `FOREIGN KEY (organizacion_id) REFERENCES organizaciones(id) ON DELETE RESTRICT`
- CHECK `eventos_auditoria_accion_check`: `CHECK ((btrim((accion)::text) <> ''::text))`
- CHECK `eventos_auditoria_entidad_check`: `CHECK ((btrim((entidad)::text) <> ''::text))`

**Relaciones:** referencia a `organizaciones`, `usuarios`; es referenciada por ninguna.

**Índices**

- `eventos_auditoria_pkey`: `CREATE UNIQUE INDEX eventos_auditoria_pkey ON eventos_auditoria USING btree (id)`
- `ix_auditoria_correlacion`: `CREATE INDEX ix_auditoria_correlacion ON eventos_auditoria USING btree (correlacion_id) WHERE (correlacion_id IS NOT NULL)`
- `ix_auditoria_entidad`: `CREATE INDEX ix_auditoria_entidad ON eventos_auditoria USING btree (organizacion_id, entidad, entidad_id, creado_at DESC)`

**Triggers**

- `trg_proteger_auditoria` (función `fn_impedir_modificacion_historial`): `CREATE TRIGGER trg_proteger_auditoria BEFORE DELETE OR UPDATE ON eventos_auditoria FOR EACH ROW EXECUTE FUNCTION fn_impedir_modificacion_historial()`

**Consideraciones de seguridad:** Pertenece a una organización (`organizacion_id`): la organización efectiva sale de la sesión; recurso ajeno = 404. FK compuestas con `organizacion_id` (`eventos_auditoria_organizacion_id_actor_id_fkey`): impiden referenciar filas de otra organización. Protección de historial o integridad por trigger: `trg_proteger_auditoria`.

### notificaciones

**Propósito:** Cola de salida persistente: avisos y recordatorios sin perder eventos.  
**Origen:** V1 · **Columnas:** 19 · **FK:** 3 · **Índices:** 5 · **Triggers:** 1

| # | Columna | Tipo | Nulo | Predeterminado | Clave |
|---:|---|---|:---:|---|---|
| 1 | `id` | `uuid` | NO | `gen_random_uuid()` | PK |
| 2 | `organizacion_id` | `uuid` | NO |  | FK |
| 3 | `incidente_id` | `uuid` | sí |  | FK |
| 4 | `usuario_destino_id` | `uuid` | sí |  | FK |
| 5 | `tipo` | `character varying(20)` | NO |  |  |
| 6 | `canal` | `character varying(12)` | NO |  |  |
| 7 | `estado` | `character varying(15)` | NO | `'PENDIENTE'::character varying` |  |
| 8 | `idempotencia_clave` | `character varying(180)` | sí |  |  |
| 9 | `contenido` | `jsonb` | NO | `'{}'::jsonb` |  |
| 10 | `intentos` | `integer` | NO | `0` |  |
| 11 | `max_intentos` | `integer` | NO | `5` |  |
| 12 | `programada_at` | `timestamp with time zone` | NO | `now()` |  |
| 13 | `proximo_intento_at` | `timestamp with time zone` | sí |  |  |
| 14 | `tomada_por` | `character varying(120)` | sí |  |  |
| 15 | `tomada_at` | `timestamp with time zone` | sí |  |  |
| 16 | `ultimo_error_redactado` | `text` | sí |  |  |
| 17 | `enviada_at` | `timestamp with time zone` | sí |  |  |
| 18 | `created_at` | `timestamp with time zone` | NO | `now()` |  |
| 19 | `updated_at` | `timestamp with time zone` | NO | `now()` |  |

**Restricciones**

- UNIQUE `uq_notificaciones_tenant_id`: `UNIQUE (organizacion_id, id)`
- PK `notificaciones_pkey`: `PRIMARY KEY (id)`
- FK `notificaciones_organizacion_id_fkey`: `FOREIGN KEY (organizacion_id) REFERENCES organizaciones(id) ON DELETE RESTRICT`
- FK `notificaciones_organizacion_id_incidente_id_fkey`: `FOREIGN KEY (organizacion_id, incidente_id) REFERENCES incidentes(organizacion_id, id) ON DELETE RESTRICT`
- FK `notificaciones_organizacion_id_usuario_destino_id_fkey`: `FOREIGN KEY (organizacion_id, usuario_destino_id) REFERENCES usuarios(organizacion_id, id) ON DELETE RESTRICT`
- CHECK `notificaciones_canal_check`: `CHECK (((canal)::text = ANY ((ARRAY['IN_APP'::character varying, 'EMAIL'::character varying, 'WEBHOOK'::character varying])::text[])))`
- CHECK `notificaciones_check`: `CHECK ((intentos <= max_intentos))`
- CHECK `notificaciones_check1`: `CHECK (((enviada_at IS NULL) OR (enviada_at >= created_at)))`
- CHECK `notificaciones_contenido_check`: `CHECK ((jsonb_typeof(contenido) = 'object'::text))`
- CHECK `notificaciones_estado_check`: `CHECK (((estado)::text = ANY ((ARRAY['PENDIENTE'::character varying, 'PROCESANDO'::character varying, 'ENVIADA'::character varying, 'FALLIDA'::character varying, 'CANCELADA'::character varying])::text[])))`
- CHECK `notificaciones_intentos_check`: `CHECK ((intentos >= 0))`
- CHECK `notificaciones_max_intentos_check`: `CHECK (((max_intentos >= 1) AND (max_intentos <= 100)))`
- CHECK `notificaciones_tipo_check`: `CHECK (((tipo)::text = ANY ((ARRAY['ASIGNACION'::character varying, 'RIESGO'::character varying, 'ESTADO'::character varying, 'RECORDATORIO'::character varying, 'OTRA'::character varying])::text[])))`

**Relaciones:** referencia a `incidentes`, `organizaciones`, `usuarios`; es referenciada por ninguna.

**Índices**

- `ix_notificaciones_cola`: `CREATE INDEX ix_notificaciones_cola ON notificaciones USING btree (estado, programada_at, proximo_intento_at) WHERE ((estado)::text = ANY ((ARRAY['PENDIENTE'::character varying, 'FALLIDA'::character varying, 'PROCESANDO'::character varying])::text[]))`
- `ix_notificaciones_destino`: `CREATE INDEX ix_notificaciones_destino ON notificaciones USING btree (organizacion_id, usuario_destino_id, created_at DESC)`
- `notificaciones_pkey`: `CREATE UNIQUE INDEX notificaciones_pkey ON notificaciones USING btree (id)`
- `uq_notificaciones_tenant_id`: `CREATE UNIQUE INDEX uq_notificaciones_tenant_id ON notificaciones USING btree (organizacion_id, id)`
- `ux_notificaciones_idempotencia`: `CREATE UNIQUE INDEX ux_notificaciones_idempotencia ON notificaciones USING btree (organizacion_id, idempotencia_clave) WHERE (idempotencia_clave IS NOT NULL)`

**Triggers**

- `trg_notificaciones_updated` (función `fn_actualizar_updated_at`): `CREATE TRIGGER trg_notificaciones_updated BEFORE UPDATE ON notificaciones FOR EACH ROW EXECUTE FUNCTION fn_actualizar_updated_at()`

**Consideraciones de seguridad:** Pertenece a una organización (`organizacion_id`): la organización efectiva sale de la sesión; recurso ajeno = 404. FK compuestas con `organizacion_id` (`notificaciones_organizacion_id_incidente_id_fkey`, `notificaciones_organizacion_id_usuario_destino_id_fkey`): impiden referenciar filas de otra organización.

### politicas_retencion

**Propósito:** Políticas declarativas; la aplicación efectiva se hace por un proceso.  
**Origen:** V1 · **Columnas:** 10 · **FK:** 2 · **Índices:** 3 · **Triggers:** 1

| # | Columna | Tipo | Nulo | Predeterminado | Clave |
|---:|---|---|:---:|---|---|
| 1 | `id` | `uuid` | NO | `gen_random_uuid()` | PK |
| 2 | `organizacion_id` | `uuid` | NO |  | FK |
| 3 | `recurso` | `character varying(25)` | NO |  |  |
| 4 | `dias_retencion` | `integer` | NO |  |  |
| 5 | `accion` | `character varying(14)` | NO |  |  |
| 6 | `motivo` | `text` | sí |  |  |
| 7 | `activa` | `boolean` | NO | `true` |  |
| 8 | `creada_por` | `uuid` | sí |  | FK |
| 9 | `created_at` | `timestamp with time zone` | NO | `now()` |  |
| 10 | `updated_at` | `timestamp with time zone` | NO | `now()` |  |

**Restricciones**

- UNIQUE `uq_politicas_retencion_tenant_id`: `UNIQUE (organizacion_id, id)`
- PK `politicas_retencion_pkey`: `PRIMARY KEY (id)`
- FK `politicas_retencion_organizacion_id_creada_por_fkey`: `FOREIGN KEY (organizacion_id, creada_por) REFERENCES usuarios(organizacion_id, id) ON DELETE RESTRICT`
- FK `politicas_retencion_organizacion_id_fkey`: `FOREIGN KEY (organizacion_id) REFERENCES organizaciones(id) ON DELETE RESTRICT`
- CHECK `politicas_retencion_accion_check`: `CHECK (((accion)::text = ANY ((ARRAY['ARCHIVAR'::character varying, 'ANONIMIZAR'::character varying, 'PURGAR'::character varying])::text[])))`
- CHECK `politicas_retencion_check`: `CHECK ((((recurso)::text <> 'AUDITORIA'::text) OR ((accion)::text <> 'PURGAR'::text)))`
- CHECK `politicas_retencion_dias_retencion_check`: `CHECK (((dias_retencion >= 1) AND (dias_retencion <= 36500)))`
- CHECK `politicas_retencion_recurso_check`: `CHECK (((recurso)::text = ANY ((ARRAY['INCIDENTES'::character varying, 'SENALES'::character varying, 'EVIDENCIAS'::character varying, 'INGESTAS'::character varying, 'RESULTADOS_IA'::character varying, 'CONVERSACIONES_IA'::character varying, 'AUDITORIA'::character varying])::text[])))`

**Relaciones:** referencia a `organizaciones`, `usuarios`; es referenciada por ninguna.

**Índices**

- `politicas_retencion_pkey`: `CREATE UNIQUE INDEX politicas_retencion_pkey ON politicas_retencion USING btree (id)`
- `uq_politicas_retencion_tenant_id`: `CREATE UNIQUE INDEX uq_politicas_retencion_tenant_id ON politicas_retencion USING btree (organizacion_id, id)`
- `ux_retencion_recurso_activa`: `CREATE UNIQUE INDEX ux_retencion_recurso_activa ON politicas_retencion USING btree (organizacion_id, recurso) WHERE activa`

**Triggers**

- `trg_politicas_retencion_updated` (función `fn_actualizar_updated_at`): `CREATE TRIGGER trg_politicas_retencion_updated BEFORE UPDATE ON politicas_retencion FOR EACH ROW EXECUTE FUNCTION fn_actualizar_updated_at()`

**Consideraciones de seguridad:** Pertenece a una organización (`organizacion_id`): la organización efectiva sale de la sesión; recurso ajeno = 404. FK compuestas con `organizacion_id` (`politicas_retencion_organizacion_id_creada_por_fkey`): impiden referenciar filas de otra organización.

### configuracion_organizacion

**Propósito:** Identidad visual y preferencias aisladas por organización.  
**Origen:** V1 · **Columnas:** 14 · **FK:** 3 · **Índices:** 1 · **Triggers:** 1
  
**Comentario en la base:** Colores, logo y preferencias de UI por tenant.

| # | Columna | Tipo | Nulo | Predeterminado | Clave |
|---:|---|---|:---:|---|---|
| 1 | `organizacion_id` | `uuid` | NO |  | PK, FK |
| 2 | `nombre_visible` | `character varying(160)` | sí |  |  |
| 3 | `modelo_riesgo_predeterminado_id` | `uuid` | sí |  | FK |
| 4 | `color_primario` | `character(7)` | NO | `'#1769E0'::bpchar` |  |
| 5 | `color_secundario` | `character(7)` | NO | `'#0FB5CE'::bpchar` |  |
| 6 | `modo_interfaz` | `character varying(8)` | NO | `'CLARO'::character varying` |  |
| 7 | `logo_ruta_privada` | `text` | sí |  |  |
| 8 | `logo_mime` | `character varying(120)` | sí |  |  |
| 9 | `logo_sha256` | `character(64)` | sí |  |  |
| 10 | `idioma` | `character varying(15)` | NO | `'es-BO'::character varying` |  |
| 11 | `zona_horaria` | `character varying(80)` | NO | `'America/La_Paz'::character varying` |  |
| 12 | `preferencias` | `jsonb` | NO | `'{}'::jsonb` |  |
| 13 | `updated_at` | `timestamp with time zone` | NO | `now()` |  |
| 14 | `actualizada_por` | `uuid` | sí |  | FK |

**Restricciones**

- PK `configuracion_organizacion_pkey`: `PRIMARY KEY (organizacion_id)`
- FK `configuracion_organizacion_organizacion_id_actualizada_por_fkey`: `FOREIGN KEY (organizacion_id, actualizada_por) REFERENCES usuarios(organizacion_id, id) ON DELETE RESTRICT`
- FK `configuracion_organizacion_organizacion_id_fkey`: `FOREIGN KEY (organizacion_id) REFERENCES organizaciones(id) ON DELETE RESTRICT`
- FK `configuracion_organizacion_organizacion_id_modelo_riesgo_p_fkey`: `FOREIGN KEY (organizacion_id, modelo_riesgo_predeterminado_id) REFERENCES modelos_riesgo(organizacion_id, id) ON DELETE RESTRICT`
- CHECK `configuracion_organizacion_color_primario_check`: `CHECK ((color_primario ~ '^#[0-9a-fA-F]{6}$'::text))`
- CHECK `configuracion_organizacion_color_secundario_check`: `CHECK ((color_secundario ~ '^#[0-9a-fA-F]{6}$'::text))`
- CHECK `configuracion_organizacion_logo_ruta_privada_check`: `CHECK (((logo_ruta_privada IS NULL) OR (btrim(logo_ruta_privada) <> ''::text)))`
- CHECK `configuracion_organizacion_logo_sha256_check`: `CHECK (((logo_sha256 IS NULL) OR (logo_sha256 ~ '^[0-9a-fA-F]{64}$'::text)))`
- CHECK `configuracion_organizacion_modo_interfaz_check`: `CHECK (((modo_interfaz)::text = ANY ((ARRAY['CLARO'::character varying, 'OSCURO'::character varying, 'SISTEMA'::character varying])::text[])))`
- CHECK `configuracion_organizacion_preferencias_check`: `CHECK ((jsonb_typeof(preferencias) = 'object'::text))`

**Relaciones:** referencia a `modelos_riesgo`, `organizaciones`, `usuarios`; es referenciada por ninguna.

**Índices**

- `configuracion_organizacion_pkey`: `CREATE UNIQUE INDEX configuracion_organizacion_pkey ON configuracion_organizacion USING btree (organizacion_id)`

**Triggers**

- `trg_configuracion_organizacion_updated` (función `fn_actualizar_updated_at`): `CREATE TRIGGER trg_configuracion_organizacion_updated BEFORE UPDATE ON configuracion_organizacion FOR EACH ROW EXECUTE FUNCTION fn_actualizar_updated_at()`

**Consideraciones de seguridad:** Pertenece a una organización (`organizacion_id`): la organización efectiva sale de la sesión; recurso ajeno = 404. FK compuestas con `organizacion_id` (`configuracion_organizacion_organizacion_id_actualizada_por_fkey`, `configuracion_organizacion_organizacion_id_modelo_riesgo_p_fkey`): impiden referenciar filas de otra organización.

## Plataforma (SUPERADMIN)

### administradores_plataforma

**Propósito:** Administradores de la plataforma (no pertenecen a ninguna organizacion)  
**Origen:** V6 · **Columnas:** 13 · **FK:** 1 · **Índices:** 2 · **Triggers:** 2

| # | Columna | Tipo | Nulo | Predeterminado | Clave |
|---:|---|---|:---:|---|---|
| 1 | `id` | `uuid` | NO | `gen_random_uuid()` | PK |
| 2 | `correo` | `character varying(320)` | NO |  |  |
| 3 | `nombre` | `character varying(160)` | NO |  |  |
| 4 | `password_hash` | `character varying(255)` | NO |  |  |
| 5 | `totp_secreto_cifrado` | `text` | sí |  |  |
| 6 | `totp_confirmado_at` | `timestamp with time zone` | sí |  |  |
| 7 | `totp_ultimo_paso` | `bigint` | NO | `0` |  |
| 8 | `estado` | `character varying(15)` | NO | `'PENDIENTE_MFA'::character varying` |  |
| 9 | `cambio_password_requerido` | `boolean` | NO | `true` |  |
| 10 | `creado_por` | `uuid` | sí |  | FK |
| 11 | `created_at` | `timestamp with time zone` | NO | `now()` |  |
| 12 | `updated_at` | `timestamp with time zone` | NO | `now()` |  |
| 13 | `version` | `integer` | NO | `0` |  |

**Restricciones**

- PK `administradores_plataforma_pkey`: `PRIMARY KEY (id)`
- FK `administradores_plataforma_creado_por_fkey`: `FOREIGN KEY (creado_por) REFERENCES administradores_plataforma(id) ON DELETE RESTRICT`
- CHECK `administradores_plataforma_check`: `CHECK ((((estado)::text <> 'ACTIVO'::text) OR ((totp_secreto_cifrado IS NOT NULL) AND (totp_confirmado_at IS NOT NULL))))`
- CHECK `administradores_plataforma_correo_check`: `CHECK ((btrim((correo)::text) <> ''::text))`
- CHECK `administradores_plataforma_estado_check`: `CHECK (((estado)::text = ANY ((ARRAY['PENDIENTE_MFA'::character varying, 'ACTIVO'::character varying, 'SUSPENDIDO'::character varying])::text[])))`
- CHECK `administradores_plataforma_nombre_check`: `CHECK ((btrim((nombre)::text) <> ''::text))`
- CHECK `administradores_plataforma_password_hash_check`: `CHECK ((btrim((password_hash)::text) <> ''::text))`
- CHECK `administradores_plataforma_version_check`: `CHECK ((version >= 0))`

**Relaciones:** referencia a `administradores_plataforma`; es referenciada por `eventos_plataforma`(administrador_id), `invitaciones_admin`(creada_por), `sesiones_plataforma`(administrador_id), `verificaciones_dominio`(solicitado_por).

**Índices**

- `administradores_plataforma_pkey`: `CREATE UNIQUE INDEX administradores_plataforma_pkey ON administradores_plataforma USING btree (id)`
- `ux_administradores_plataforma_correo`: `CREATE UNIQUE INDEX ux_administradores_plataforma_correo ON administradores_plataforma USING btree (lower((correo)::text))`

**Triggers**

- `trg_administradores_plataforma_updated` (función `fn_actualizar_updated_at`): `CREATE TRIGGER trg_administradores_plataforma_updated BEFORE UPDATE ON administradores_plataforma FOR EACH ROW EXECUTE FUNCTION fn_actualizar_updated_at()`
- `trg_proteger_ultimo_superadmin` (función `fn_proteger_ultimo_superadmin`): `CREATE TRIGGER trg_proteger_ultimo_superadmin BEFORE DELETE OR UPDATE ON administradores_plataforma FOR EACH ROW EXECUTE FUNCTION fn_proteger_ultimo_superadmin()`

**Consideraciones de seguridad:** Plano de plataforma: sin organización; separado de usuarios, roles y sesiones organizacionales (sin acceso a datos empresariales). Guarda solo huellas/hash, nunca el valor en claro: `password_hash`. Guarda solo cifrado (la clave está fuera de la base): `totp_secreto_cifrado`. Protección de historial o integridad por trigger: `trg_proteger_ultimo_superadmin`.

### sesiones_plataforma

**Propósito:** Sesiones de plataforma (opacas, solo hash; separadas de sesiones organizacionales)  
**Origen:** V6 · **Columnas:** 9 · **FK:** 1 · **Índices:** 3 · **Triggers:** 0

| # | Columna | Tipo | Nulo | Predeterminado | Clave |
|---:|---|---|:---:|---|---|
| 1 | `id` | `uuid` | NO | `gen_random_uuid()` | PK |
| 2 | `administrador_id` | `uuid` | NO |  | FK |
| 3 | `token_hash` | `character varying(128)` | NO |  |  |
| 4 | `mfa_verificado_at` | `timestamp with time zone` | NO |  |  |
| 5 | `creada_at` | `timestamp with time zone` | NO | `now()` |  |
| 6 | `ultimo_uso_at` | `timestamp with time zone` | NO | `now()` |  |
| 7 | `expira_at` | `timestamp with time zone` | NO |  |  |
| 8 | `revocada_at` | `timestamp with time zone` | sí |  |  |
| 9 | `ip_origen` | `inet` | sí |  |  |

**Restricciones**

- UNIQUE `sesiones_plataforma_token_hash_key`: `UNIQUE (token_hash)`
- PK `sesiones_plataforma_pkey`: `PRIMARY KEY (id)`
- FK `sesiones_plataforma_administrador_id_fkey`: `FOREIGN KEY (administrador_id) REFERENCES administradores_plataforma(id) ON DELETE RESTRICT`
- CHECK `sesiones_plataforma_check`: `CHECK ((expira_at > creada_at))`

**Relaciones:** referencia a `administradores_plataforma`; es referenciada por ninguna.

**Índices**

- `ix_sesiones_plataforma_admin`: `CREATE INDEX ix_sesiones_plataforma_admin ON sesiones_plataforma USING btree (administrador_id, expira_at DESC)`
- `sesiones_plataforma_pkey`: `CREATE UNIQUE INDEX sesiones_plataforma_pkey ON sesiones_plataforma USING btree (id)`
- `sesiones_plataforma_token_hash_key`: `CREATE UNIQUE INDEX sesiones_plataforma_token_hash_key ON sesiones_plataforma USING btree (token_hash)`

**Consideraciones de seguridad:** Plano de plataforma: sin organización; separado de usuarios, roles y sesiones organizacionales (sin acceso a datos empresariales). Guarda solo huellas/hash, nunca el valor en claro: `token_hash`.

### eventos_plataforma

**Propósito:** Auditoria global de operaciones de plataforma (solo INSERT; sin contenido empresarial)  
**Origen:** V6 · **Columnas:** 7 · **FK:** 2 · **Índices:** 3 · **Triggers:** 1

| # | Columna | Tipo | Nulo | Predeterminado | Clave |
|---:|---|---|:---:|---|---|
| 1 | `id` | `uuid` | NO | `gen_random_uuid()` | PK |
| 2 | `administrador_id` | `uuid` | sí |  | FK |
| 3 | `accion` | `character varying(80)` | NO |  |  |
| 4 | `organizacion_id` | `uuid` | sí |  | FK |
| 5 | `detalle` | `jsonb` | NO | `'{}'::jsonb` |  |
| 6 | `creado_at` | `timestamp with time zone` | NO | `now()` |  |
| 7 | `correlacion_id` | `uuid` | sí |  |  |

**Restricciones**

- PK `eventos_plataforma_pkey`: `PRIMARY KEY (id)`
- FK `eventos_plataforma_administrador_id_fkey`: `FOREIGN KEY (administrador_id) REFERENCES administradores_plataforma(id) ON DELETE RESTRICT`
- FK `eventos_plataforma_organizacion_id_fkey`: `FOREIGN KEY (organizacion_id) REFERENCES organizaciones(id) ON DELETE RESTRICT`
- CHECK `eventos_plataforma_accion_check`: `CHECK ((btrim((accion)::text) <> ''::text))`
- CHECK `eventos_plataforma_detalle_check`: `CHECK ((jsonb_typeof(detalle) = 'object'::text))`

**Relaciones:** referencia a `administradores_plataforma`, `organizaciones`; es referenciada por ninguna.

**Índices**

- `eventos_plataforma_pkey`: `CREATE UNIQUE INDEX eventos_plataforma_pkey ON eventos_plataforma USING btree (id)`
- `ix_eventos_plataforma_fecha`: `CREATE INDEX ix_eventos_plataforma_fecha ON eventos_plataforma USING btree (creado_at DESC)`
- `ix_eventos_plataforma_org`: `CREATE INDEX ix_eventos_plataforma_org ON eventos_plataforma USING btree (organizacion_id, creado_at DESC) WHERE (organizacion_id IS NOT NULL)`

**Triggers**

- `trg_proteger_eventos_plataforma` (función `fn_impedir_modificacion_historial`): `CREATE TRIGGER trg_proteger_eventos_plataforma BEFORE DELETE OR UPDATE ON eventos_plataforma FOR EACH ROW EXECUTE FUNCTION fn_impedir_modificacion_historial()`

**Consideraciones de seguridad:** Pertenece a una organización (`organizacion_id`): la organización efectiva sale de la sesión; recurso ajeno = 404. Protección de historial o integridad por trigger: `trg_proteger_eventos_plataforma`.

### verificaciones_dominio

**Propósito:** Verificacion de control del dominio de una organizacion (registro DNS TXT)  
**Origen:** V6 · **Columnas:** 10 · **FK:** 2 · **Índices:** 3 · **Triggers:** 0

| # | Columna | Tipo | Nulo | Predeterminado | Clave |
|---:|---|---|:---:|---|---|
| 1 | `id` | `uuid` | NO | `gen_random_uuid()` | PK |
| 2 | `organizacion_id` | `uuid` | NO |  | FK |
| 3 | `dominio` | `character varying(255)` | NO |  |  |
| 4 | `token_hash` | `character(64)` | NO |  |  |
| 5 | `estado` | `character varying(12)` | NO | `'PENDIENTE'::character varying` |  |
| 6 | `solicitado_por` | `uuid` | sí |  | FK |
| 7 | `creado_at` | `timestamp with time zone` | NO | `now()` |  |
| 8 | `expira_at` | `timestamp with time zone` | NO |  |  |
| 9 | `verificado_at` | `timestamp with time zone` | sí |  |  |
| 10 | `ultima_comprobacion_at` | `timestamp with time zone` | sí |  |  |

**Restricciones**

- PK `verificaciones_dominio_pkey`: `PRIMARY KEY (id)`
- FK `verificaciones_dominio_organizacion_id_fkey`: `FOREIGN KEY (organizacion_id) REFERENCES organizaciones(id) ON DELETE RESTRICT`
- FK `verificaciones_dominio_solicitado_por_fkey`: `FOREIGN KEY (solicitado_por) REFERENCES administradores_plataforma(id) ON DELETE RESTRICT`
- CHECK `verificaciones_dominio_check`: `CHECK ((((estado)::text <> 'VERIFICADO'::text) OR (verificado_at IS NOT NULL)))`
- CHECK `verificaciones_dominio_check1`: `CHECK ((expira_at > creado_at))`
- CHECK `verificaciones_dominio_dominio_check`: `CHECK (((dominio)::text ~ '^[a-z0-9]([a-z0-9-]{0,61}[a-z0-9])?(\.[a-z0-9]([a-z0-9-]{0,61}[a-z0-9])?)+$'::text))`
- CHECK `verificaciones_dominio_estado_check`: `CHECK (((estado)::text = ANY ((ARRAY['PENDIENTE'::character varying, 'VERIFICADO'::character varying, 'VENCIDO'::character varying, 'REVOCADO'::character varying])::text[])))`
- CHECK `verificaciones_dominio_token_hash_check`: `CHECK ((token_hash ~ '^[0-9a-f]{64}$'::text))`

**Relaciones:** referencia a `administradores_plataforma`, `organizaciones`; es referenciada por ninguna.

**Índices**

- `ix_verificaciones_dominio_org`: `CREATE INDEX ix_verificaciones_dominio_org ON verificaciones_dominio USING btree (organizacion_id, creado_at DESC)`
- `ux_verificaciones_dominio_vigente`: `CREATE UNIQUE INDEX ux_verificaciones_dominio_vigente ON verificaciones_dominio USING btree (lower((dominio)::text)) WHERE ((estado)::text = 'VERIFICADO'::text)`
- `verificaciones_dominio_pkey`: `CREATE UNIQUE INDEX verificaciones_dominio_pkey ON verificaciones_dominio USING btree (id)`

**Consideraciones de seguridad:** Pertenece a una organización (`organizacion_id`): la organización efectiva sale de la sesión; recurso ajeno = 404. Guarda solo huellas/hash, nunca el valor en claro: `token_hash`.

### invitaciones_admin

**Propósito:** Invitacion del ADMIN inicial de una organizacion creada por el SUPERADMIN (verificacion del correo, NO del dominio) El token viaja solo en el fragmento (#) del enlace y aqui se guarda su SHA-256. Un solo uso, vencimiento, una pendiente por organizacion.  
**Origen:** V6 · **Columnas:** 11 · **FK:** 3 · **Índices:** 3 · **Triggers:** 0

| # | Columna | Tipo | Nulo | Predeterminado | Clave |
|---:|---|---|:---:|---|---|
| 1 | `id` | `uuid` | NO | `gen_random_uuid()` | PK |
| 2 | `organizacion_id` | `uuid` | NO |  | FK |
| 3 | `usuario_id` | `uuid` | NO |  | FK |
| 4 | `correo` | `character varying(320)` | NO |  |  |
| 5 | `token_hash` | `character(64)` | NO |  |  |
| 6 | `estado` | `character varying(10)` | NO | `'PENDIENTE'::character varying` |  |
| 7 | `envio_estado` | `character varying(10)` | NO | `'PENDIENTE'::character varying` |  |
| 8 | `creada_por` | `uuid` | sí |  | FK |
| 9 | `creada_at` | `timestamp with time zone` | NO | `now()` |  |
| 10 | `expira_at` | `timestamp with time zone` | NO |  |  |
| 11 | `usada_at` | `timestamp with time zone` | sí |  |  |

**Restricciones**

- UNIQUE `invitaciones_admin_token_hash_key`: `UNIQUE (token_hash)`
- PK `invitaciones_admin_pkey`: `PRIMARY KEY (id)`
- FK `invitaciones_admin_creada_por_fkey`: `FOREIGN KEY (creada_por) REFERENCES administradores_plataforma(id) ON DELETE RESTRICT`
- FK `invitaciones_admin_organizacion_id_fkey`: `FOREIGN KEY (organizacion_id) REFERENCES organizaciones(id) ON DELETE RESTRICT`
- FK `invitaciones_admin_organizacion_id_usuario_id_fkey`: `FOREIGN KEY (organizacion_id, usuario_id) REFERENCES usuarios(organizacion_id, id) ON DELETE RESTRICT`
- CHECK `invitaciones_admin_check`: `CHECK ((expira_at > creada_at))`
- CHECK `invitaciones_admin_check1`: `CHECK ((((estado)::text <> 'USADA'::text) OR (usada_at IS NOT NULL)))`
- CHECK `invitaciones_admin_correo_check`: `CHECK ((btrim((correo)::text) <> ''::text))`
- CHECK `invitaciones_admin_envio_estado_check`: `CHECK (((envio_estado)::text = ANY ((ARRAY['PENDIENTE'::character varying, 'ENVIADO'::character varying, 'FALLIDO'::character varying])::text[])))`
- CHECK `invitaciones_admin_estado_check`: `CHECK (((estado)::text = ANY ((ARRAY['PENDIENTE'::character varying, 'USADA'::character varying, 'REVOCADA'::character varying])::text[])))`
- CHECK `invitaciones_admin_token_hash_check`: `CHECK ((token_hash ~ '^[0-9a-f]{64}$'::text))`

**Relaciones:** referencia a `administradores_plataforma`, `organizaciones`, `usuarios`; es referenciada por ninguna.

**Índices**

- `invitaciones_admin_pkey`: `CREATE UNIQUE INDEX invitaciones_admin_pkey ON invitaciones_admin USING btree (id)`
- `invitaciones_admin_token_hash_key`: `CREATE UNIQUE INDEX invitaciones_admin_token_hash_key ON invitaciones_admin USING btree (token_hash)`
- `ux_invitaciones_admin_pendiente`: `CREATE UNIQUE INDEX ux_invitaciones_admin_pendiente ON invitaciones_admin USING btree (organizacion_id) WHERE ((estado)::text = 'PENDIENTE'::text)`

**Consideraciones de seguridad:** Pertenece a una organización (`organizacion_id`): la organización efectiva sale de la sesión; recurso ajeno = 404. FK compuestas con `organizacion_id` (`invitaciones_admin_organizacion_id_usuario_id_fkey`): impiden referenciar filas de otra organización. Guarda solo huellas/hash, nunca el valor en claro: `token_hash`.

---

## Adenda V8 (2026-11-16): `credenciales_fuente.ambito` y `ordenes_correo`

> Adenda manual, no generada del catálogo. Columnas, tipos, restricciones e índices leídos del DDL de `backend/sql/propuestas/V8__control_gateway_correo.sql` (H-13 y H-14, aprobadas por el usuario; D-DB-54). Catálogo tras V8: **48 tablas, 566 columnas, 121 FK, 150 índices, 30 triggers, 11 funciones** (cifras del informe de aplicación). La cabecera del diccionario (47 tablas) y el índice por dominio no se han reescrito. POR VERIFICAR contra un `pg_dump` o consulta al catálogo; no se regeneró el diccionario.

### credenciales_fuente (columna nueva)

| Columna | Tipo | Nulo | Predeterminado | Restricción |
|---|---|:---:|---|---|
| `ambito` | `character varying(12)` | NO | `'INGESTA'` | CHECK `ambito IN ('INGESTA', 'POLITICAS', 'ORDENES')` |

Índice nuevo: `ix_credenciales_fuente_ambito` (`organizacion_id`, `fuente_id`, `ambito`) parcial `WHERE estado = 'ACTIVA'`. Las claves existentes quedan como INGESTA.

### ordenes_correo (tabla nueva)

**Propósito:** orden de tratamiento de UN mensaje retenido o en cola (RETENER o LIBERAR), sobre la señal de correo que lo identifica. IncideSec la autoriza; el gateway la toma con su clave ORDENES, comprueba el estado real de la cola y ejecuta solo `postsuper -H|-h` sobre ese mensaje. `EJECUTADA` significa que Postfix aceptó la orden: la entrega se demuestra con el evento ENTREGA posterior.

| # | Columna | Tipo | Nulo | Predeterminado | Clave |
|---:|---|---|:---:|---|---|
| 1 | `id` | `uuid` | NO | `gen_random_uuid()` | PK |
| 2 | `organizacion_id` | `uuid` | NO |  | FK (organizaciones) |
| 3 | `fuente_id` | `uuid` | NO |  | FK compuesta (fuentes_integracion) |
| 4 | `senal_id` | `uuid` | NO |  | FK compuesta (senales_correo) |
| 5 | `tipo` | `character varying(10)` | NO |  | CHECK `IN ('LIBERAR', 'RETENER')` |
| 6 | `smtp_queue_id` | `character varying(20)` | NO |  | CHECK `~ '^[0-9A-Za-z]{6,20}$'` |
| 7 | `destinatario` | `character varying(320)` | sí |  |  |
| 8 | `estado` | `character varying(12)` | NO | `'SOLICITADA'` | CHECK `IN ('SOLICITADA', 'APROBADA', 'EN_PROCESO', 'EJECUTADA', 'FALLIDA', 'RECHAZADA', 'CANCELADA')` |
| 9 | `motivo` | `text` | NO |  | CHECK no vacío y `length <= 1000` |
| 10 | `solicitada_por` | `uuid` | NO |  | FK compuesta (usuarios) |
| 11 | `solicitada_at` | `timestamp with time zone` | NO | `now()` |  |
| 12 | `decidida_por` | `uuid` | sí |  | FK compuesta (usuarios) |
| 13 | `decidida_at` | `timestamp with time zone` | sí |  |  |
| 14 | `motivo_decision` | `text` | sí |  | CHECK `length <= 1000` |
| 15 | `tomada_por_credencial` | `uuid` | sí |  | FK (credenciales_fuente) |
| 16 | `tomada_at` | `timestamp with time zone` | sí |  |  |
| 17 | `resultado_codigo` | `character varying(60)` | sí |  | CHECK `~ '^[A-Za-z0-9_.:/ -]{1,60}$'` |
| 18 | `finalizada_at` | `timestamp with time zone` | sí |  |  |

**Restricciones (del DDL):** `uq_ordenes_correo_tenant_id` UNIQUE (`organizacion_id`, `id`); FK compuestas que impiden referenciar filas de otra organización; CHECK: `decidida_por <> solicitada_por` (cuatro ojos); LIBERAR solo sin decidir en SOLICITADA o CANCELADA; EN_PROCESO, EJECUTADA y FALLIDA exigen `tomada_at` y `tomada_por_credencial`; EJECUTADA, FALLIDA, RECHAZADA y CANCELADA exigen `finalizada_at`; `finalizada_at >= solicitada_at`.

**Índices:** `ux_ordenes_correo_abierta` (UNIQUE parcial sobre `organizacion_id`, `senal_id`, `tipo` en SOLICITADA, APROBADA y EN_PROCESO: a lo sumo una orden abierta por mensaje y tipo); `ix_ordenes_correo_gateway` (`organizacion_id`, `fuente_id`, `estado`, `solicitada_at`) parcial en APROBADA y EN_PROCESO; `ix_ordenes_correo_fecha` (`organizacion_id`, `solicitada_at DESC`); índices de la PK y del UNIQUE.

**Triggers:** `trg_proteger_ordenes_correo` BEFORE DELETE, con `fn_impedir_modificacion_historial` (V1): las filas cambian de estado y nunca se borran.

**Consideraciones de seguridad:** organización efectiva desde la sesión o la clave del gateway; orden ajena = 404. El motivo y la resolución son texto libre acotado (1000 caracteres). No guarda secretos: la credencial se referencia por `id`.

