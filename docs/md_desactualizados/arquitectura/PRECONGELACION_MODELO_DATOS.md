> **ARCHIVADO el 2026-11-16 (histórico).** Sustituido por la línea base congelada docs/arquitectura/ESQUEMA_ACADEMICO_1_0.md (47 tablas, 2026-11-13). Índice: `docs/md_desactualizados/INDICE_ARCHIVOS_ARCHIVADOS.md`.

# Precongelación del modelo de datos (47 tablas): versión académica para aprobación

Fecha: 2026-11-13. Base: commits `d38d8f0` y `e8323aa`. Antecedente: `CONSOLIDACION_FINAL_ARQUITECTURA_Y_ESQUEMA.md`.

> **Nota de actualización (2026-11-13, cierre de BD):** V6 y V7 están **APLICADAS en `Incidesec_test`** desde el 2026-11-13 (47 tablas). El estado de este documento es histórico. Vigente: `docs/arquitectura/ESQUEMA_ACADEMICO_1_0.md`.

**Estado (histórico):** V6 y V7 estaban **propuestas, implementadas en código y ensayadas** en una base temporal desechable. **No están aplicadas** en `Incidesec_test`, `incidesec_dev`, staging ni producción.

**El esquema no está congelado: requiere la aprobación expresa del estudiante (§10).**

## 1. Alcance congelado (requisitos aprobados)

| Requisito | Persistencia |
|---|---|
| Gateway SMTP obligatorio, configurable desde IncideSec | `fuentes_integracion` (CORREO + JSONB), `credenciales_fuente`, `ejecuciones_ingesta`, `senales_correo`, `adjuntos_correo` |
| Wazuh opcional por organización | `fuentes_integracion` (WAZUH + JSONB `modalidad`, `verificacion`, `confirmacion`), `agentes_wazuh`, `senales_wazuh` |
| Solo lectura hacia sistemas externos | Código (`OperacionesWazuh`); no requiere tablas |
| Incidentes, riesgos, evidencias y auditoría | 41 tablas existentes |
| SUPERADMIN, organizaciones e invitaciones | V6: `administradores_plataforma`, `sesiones_plataforma`, `eventos_plataforma`, `verificaciones_dominio`, `invitaciones_admin` |
| Aislamiento multiempresa | `organizacion_id` + FK compuestas en todas las tablas de empresa |
| Nexo con documentación aprobada | `conversaciones_ia`, `mensajes_ia` + recurso `ia/guias-integraciones.json` |
| Credenciales de integración cifradas, sin cuentas personales | V7: `credenciales_salientes_fuente` |

No se agregó ninguna tabla para los dos controles de Wazuh (§6): ambos caben en las 47.

## 2. Inventario actual (físico, solo lectura, 2026-11-13)

`Incidesec_test` tiene 41 tablas, 484 columnas, 102 FK, 127 índices y 24 triggers. No tiene tablas de V6 ni `flyway_schema_history`.

Las tablas son:

```
acciones_seguimiento, activos, adjuntos_correo, agentes_wazuh, categorias_incidente, codigos_recuperacion_mfa,
configuracion_organizacion, conjuntos_datos_ia, conversaciones_ia, credenciales_fuente, desafios_verificacion,
despliegues_politica_correo, ejecuciones_ingesta, evaluaciones_ia, evaluaciones_riesgo, eventos_auditoria, evidencias,
factores_mfa, fuentes_integracion, historial_contrasenas, incidente_senal, incidentes, matriz_riesgo_celdas, mensajes_ia,
modelos_ia, modelos_riesgo, notificaciones, organizaciones, permisos, politicas_autenticacion, politicas_correo,
politicas_retencion, resultados_ia, rol_permisos, roles, senales, senales_correo, senales_wazuh, sesiones, usuario_roles,
usuarios
```

## 3. Inventario propuesto y comparación (medido en el ensayo, no estimado)

| Etapa | Tablas | Columnas | FK | Únicas | CHECK | Índices | Triggers | Funciones |
|---|---|---|---|---|---|---|---|---|
| Base (41) | 41 | 484 | 102 | 30 | 188 | 127 | 24 | 8 |
| + V6 | 46 | 534 | 111 | 32 | 208 | 141 | 27 | 9 |
| + V6 + V7 | **47** | **547** | **115** | **32** | **215** | **144** | **29** | **11** |

Archivos: `docs/pruebas/2026-11-13/ensayo-v6-v7/catalogo-*.txt`. Cada archivo incluye la lista de tablas de esa etapa.

## 4. Diccionario técnico preliminar de las 6 tablas nuevas

Las 41 existentes están documentadas columna por columna en `docs/sql/IncideSec_Esquema_Integrado_41_Tablas_DESDE_CERO.sql`.

### 4.1 `administradores_plataforma` (V6)

No pertenece a ninguna organización.

| Columna | Tipo | Reglas |
|---|---|---|
| `id` | UUID PK | `gen_random_uuid()` |
| `correo` | VARCHAR(320) | No vacío; único en minúsculas |
| `nombre` | VARCHAR(160) | No vacío |
| `password_hash` | VARCHAR(255) | No vacío |
| `totp_secreto_cifrado` | TEXT | Cifrado con la clave MFA; NULL solo antes de inscribirse |
| `totp_confirmado_at` | TIMESTAMPTZ | — |
| `totp_ultimo_paso` | BIGINT | Un código TOTP no se reutiliza |
| `estado` | VARCHAR(15) | `PENDIENTE_MFA`, `ACTIVO` o `SUSPENDIDO`; ACTIVO exige TOTP confirmado |
| `cambio_password_requerido` | BOOLEAN | — |
| `creado_por` | UUID | FK a sí misma; NULL solo en el bootstrap |
| `created_at`, `updated_at`, `version` | — | — |

Triggers: no admite DELETE, no se puede suspender al último SUPERADMIN activo (con bloqueo de concurrencia) y actualiza `updated_at`.

### 4.2 `sesiones_plataforma` (V6)

| Columna | Tipo | Reglas |
|---|---|---|
| `id` | UUID PK | — |
| `administrador_id` | UUID | FK |
| `token_hash` | VARCHAR(128) | Único; solo la huella del token |
| `mfa_verificado_at` | TIMESTAMPTZ | NOT NULL: no hay sesión sin segundo factor |
| `creada_at`, `ultimo_uso_at` | TIMESTAMPTZ | — |
| `expira_at` | TIMESTAMPTZ | Posterior a `creada_at` |
| `revocada_at` | TIMESTAMPTZ | — |
| `ip_origen` | INET | — |

### 4.3 `eventos_plataforma` (V6)

Solo admite INSERT (trigger `fn_impedir_modificacion_historial`).

| Columna | Tipo | Reglas |
|---|---|---|
| `id` | UUID PK | — |
| `administrador_id` | UUID | FK; NULL = bootstrap |
| `accion` | VARCHAR(80) | Por ejemplo `ORGANIZACION_SUSPENDIDA`, `WAZUH_DEDICADA_CONFIRMADA`, `WAZUH_DEDICADA_RETIRADA` |
| `organizacion_id` | UUID | FK opcional |
| `detalle` | JSONB | Objeto, sin contenido de la empresa |
| `creado_at` | TIMESTAMPTZ | — |
| `correlacion_id` | UUID | — |

### 4.4 `verificaciones_dominio` (V6, solo diseñada en el código)

| Columna | Tipo | Reglas |
|---|---|---|
| `organizacion_id` | UUID | FK |
| `dominio` | VARCHAR(255) | Expresión regular DNS |
| `token_hash` | CHAR(64) | Huella del valor TXT |
| `estado` | VARCHAR | `PENDIENTE`, `VERIFICADO`, `VENCIDO` o `REVOCADO` |
| `solicitado_por` | UUID | — |
| `expira_at`, `verificado_at`, `ultima_comprobacion_at` | TIMESTAMPTZ | — |

Índice único de dominio con estado VERIFICADO.

### 4.5 `invitaciones_admin` (V6)

| Columna | Tipo | Reglas |
|---|---|---|
| `organizacion_id`, `usuario_id` | UUID | FK compuesta a `usuarios` |
| `correo` | VARCHAR(320) | — |
| `token_hash` | CHAR(64) | Único |
| `estado` | VARCHAR | `PENDIENTE`, `USADA` o `REVOCADA` |
| `envio_estado` | VARCHAR | `PENDIENTE`, `ENVIADO` o `FALLIDO` |
| `creada_por` | UUID | — |
| `expira_at`, `usada_at` | TIMESTAMPTZ | — |

Una sola invitación pendiente por organización (índice único parcial).

### 4.6 `credenciales_salientes_fuente` (V7)

| Columna | Tipo | Reglas |
|---|---|---|
| `id` | UUID PK | — |
| `organizacion_id`, `fuente_id` | UUID | FK compuesta a `fuentes_integracion` (misma organización); la fuente debe ser WAZUH y vigente |
| `proposito` | VARCHAR(10) | `INDEXER` o `MANAGER` |
| `usuario` | VARCHAR(128) | `^[A-Za-z0-9._@-]{1,128}$` (identidad de servicio, no secreta) |
| `secreto_cifrado` | BYTEA | 29 a 2048 bytes: nonce(12) + cifrado + etiqueta(16) |
| `clave_version` | VARCHAR(40) | `v<n>:<12 hex>` |
| `estado` | VARCHAR(10) | `ACTIVA` o `REVOCADA`, coherente con `revocada_at` y `revocada_por` |
| `creada_por`, `revocada_por` | UUID | FK compuesta a `usuarios` |
| `creada_at`, `ultimo_uso_at`, `revocada_at` | TIMESTAMPTZ | — |

Índices: único parcial con una sola ACTIVA por `(fuente_id, proposito)`, e `(organizacion_id, fuente_id)`.

Triggers:
- `fn_proteger_credencial_saliente`: sin DELETE; una REVOCADA no cambia; la identidad es inmutable; el secreto solo se vuelve a cifrar con otra `clave_version`.
- `fn_validar_credencial_saliente`: solo fuentes WAZUH vigentes.

## 5. Estado del cifrado de credenciales (V7 en código)

| Requisito | Cómo se cumple | Prueba |
|---|---|---|
| AES-256-GCM | `CifradoCredenciales` con la JCA (`AES/GCM/NoPadding`), sin criptografía propia | `CifradoCredencialesTest` |
| Nonce único por cifrado | 96 bits de `SecureRandom` por cifrado. Límite documentado: unos 2^32 cifrados por clave; con ese volumen, rotar | Dos cifrados del mismo secreto difieren |
| Clave maestra fuera de la BD y del repositorio | `INCIDESEC_CREDENCIALES_CLAVE` (base64 de 32 bytes) o `INCIDESEC_CREDENCIALES_CLAVE_ARCHIVO` (Linux: systemd credentials o Docker secrets). Sin clave: 503 | Una clave inválida aborta el arranque |
| Versión de clave y rotación | `v1:` + 12 hex de SHA-256. `INCIDESEC_CREDENCIALES_CLAVES_ANTERIORES` solo descifra. `recifrarPendientes()` vuelve a cifrar con la clave vigente | Unitaria + temporal (la clave retirada deja de servir) |
| Asociación con organización, fuente, propósito y destino | Datos asociados `org\|fuente\|propósito\|instancia\|versión` | Sustitución entre organizaciones = ilegible; destino cambiado = ilegible |
| Autorización en el servidor | GET con `FUENTES_LEER`; POST y revocar con `FUENTES_GESTIONAR` + reautenticación; fuente ajena 404 | Temporal (404 entre organizaciones) |
| Rotación y revocación | Registrar otra del mismo propósito revoca la anterior en la misma transacción; revocar exige reautenticación | Temporal |
| Sin secretos expuestos | Respuestas solo con metadatos; `toString` enmascarado; la auditoría solo registra el propósito; el log de un cifrado ilegible no incluye el secreto | Unitaria + revisión |
| JWT no persistidos | El JWT del Manager se pide en cada consulta y vive en memoria | Código |

**Dependencia de producción:** un gestor de secretos que entregue la clave maestra como archivo de solo lectura para el servicio (systemd `LoadCredential=` o Docker `secrets:`).

**Desarrollo:** clave en una variable de la sesión, guardada con DPAPI. **Pendiente:** `iniciar.ps1` hoy no la carga ni la guarda con DPAPI; hay que extenderlo. Nunca va en el repositorio.

## 6. Controles de Wazuh revisados

**A. Confirmación del operador desde la interfaz.**
- El SUPERADMIN ve, en `Plataforma → Instalaciones Wazuh dedicadas`, solo metadatos técnicos: organización, fuente, instancia, `cluster_uuid` y fecha de verificación.
- Confirma o retira la propiedad. Se guarda en `configuracion.confirmacion`, que el cliente no puede escribir, y en `eventos_plataforma`.
- El servidor exige:
  - la misma instancia y el mismo `cluster_uuid` que la prueba vigente (si cambió, `PRUEBA_CAMBIADA`);
  - que ninguna otra organización haya demostrado acceso a la instancia ni la tenga confirmada (`INSTANCIA_COMPARTIDA`).
- No hay transferencias silenciosas: para pasar una instancia a otra organización, primero se retira la confirmación existente.
- `INCIDESEC_WAZUH_ASIGNACIONES "=*"` queda como alternativa sin V6.

**B. Revocación** (corregido tras la auditoría del 2026-11-13, hallazgo alto A1).
- Desactivar una fuente **no** borra su prueba de acceso. Si la borrara, otra organización confirmada sobre la misma instancia recuperaría en silencio la modalidad dedicada aunque la primera siga teniendo credenciales: falla cerrada.
- Para evitar un bloqueo permanente, el SUPERADMIN ve todas las fuentes con acceso o confirmación (de cualquier modalidad, activas o no). Puede **descartar** la prueba de acceso de una fuente **inactiva**: es una decisión explícita, auditada como `WAZUH_ACCESO_DESCARTADO`.
- La confirmación queda ligada a la misma instancia y al mismo `cluster_uuid`.
- La organización no ve qué administrador confirmó (`confirmadaPor` se omite).
- Revocar una credencial V7 corta el acceso: ya no se usa la referencia del operador como respaldo.
- Revocar un agente impide importar sus alertas (A1 sin cambios).
- Cambiar el destino de una fuente invalida sus credenciales V7.

## 7. Ensayo aislado de V6+V7

Script: `backend/scripts/ensayo-v6-v7.ps1`.

**Guardas:**
- Servidor `localhost:5432` del laboratorio.
- Nombre único `incidesec_ensayo_v67_<8>`, comprobado con una expresión regular y una lista de bases prohibidas.
- `current_database()` verificada antes de cada paso.
- DROP solo con el OID registrado al crear.
- Contraseña por DPAPI, sin imprimirse.

| Paso | Resultado |
|---|---|
| Crear la base y aplicar las 41 tablas | 41 / 484 / 102 FK |
| V6 | 46 tablas |
| V7 | 47 tablas |
| `PlataformaBdTemporalIT` | 5/5 |
| `PrecongelacionBdTemporalIT` | 2/2 (V7 y confirmación del SUPERADMIN, incluido 6B corregido) |
| ROLLBACK V7 y luego V6 | **Catálogo idéntico** a la línea base de 41 |
| Reaplicar V6 + V7 | **Catálogo idéntico** a la primera aplicación |
| Pruebas otra vez | 5/5 y 2/2 |
| Eliminar | `queda=0` |

Durante el ensayo se encontraron y corrigieron dos defectos:
1. El operador JSONB `?` choca con los marcadores de parámetro de JDBC. Se reemplazó por `-> 'x' IS NOT NULL`.
2. Una fuente con credencial V7 no se podía activar sin referencia del operador. Ahora la activación acepta la credencial V7 activa del Indexer.

Después de la auditoría se repitió el ensayo completo (base `incidesec_ensayo_v67_n6igd69x`) con las correcciones, con el mismo catálogo y las mismas pruebas aprobadas.

**Rollback:** los scripts `_ROLLBACK` hacen `DROP TABLE` y tienen una **guarda**: con filas, se niegan («ROLLBACK rechazado: hay datos; restaure el respaldo»).
- En el ensayo se comprobó que la guarda rechaza la reversión de V7 con datos.
- Después se forzó la reversión con `SET incidesec.rollback_destructivo = 'si'`, solo en la base desechable.
- **En una base con datos, el rollback es la restauración del respaldo.** Los scripts solo valen si las tablas nuevas siguen vacías.

## 8. ChatEnVivoRealIT

| | Corridas | Resultado |
|---|---|---|
| Antes | 5 | **4/5**. Falló N4: Qwen (temperatura 0.3) analizó el incidente en pantalla sin citar su código |
| Causa | — | Del producto, no de la prueba: que la respuesta identificara el incidente dependía del modelo |
| Corrección | — | El servidor antepone «Sobre [INC-n]:» cuando la pregunta trata del incidente en pantalla y ese incidente está en el contexto autorizado. La cita pasa la misma verificación |
| Después | 5 | **5/5** (las 5 respuestas N4 empiezan con «Sobre [INC-n]:»; evidencia: `docs/pruebas/2026-11-13/chat-envivo-N4-despues.txt`) |

No se debilitó la aserción. Solo se añadió la respuesta al mensaje de fallo para diagnosticar.

Evidencia: `docs/pruebas/2026-11-13/chat-envivo-antes.txt` y `chat-envivo-despues.txt`.

Descartados: carreras, timeouts (respuestas de 9 a 11 s, límite de 180 s), recursos, cancelación y sesión. El fallo fue el contenido.

## 9. Estrategia de aplicación, respaldo y rollback (requiere autorización)

1. Respaldo verificable de `Incidesec_test`: `pg_dump -Fc` + `pg_restore --list` + SHA-256, justo antes.
2. Aplicar V6 y luego V7 con `aplicar-sql.ps1`, en una sola ventana (estrategia C).
3. Comprobar el catálogo: debe coincidir con la fila «+ V6 + V7» de §3.
4. Regresión completa y arranque real.
5. Habilitar la plataforma en el laboratorio y ejecutar el E2E `plataforma.spec.ts`.
6. Configurar la clave maestra V7 del laboratorio.
7. **Rollback:** restaurar el respaldo. Los scripts `_ROLLBACK` solo valen si las tablas nuevas siguen vacías.

`incidesec_dev` no se toca. Flyway sigue apagado.

## 10. GO/NO-GO para congelar el esquema

| Criterio | Estado |
|---|---|
| Las 47 tablas cubren el alcance aprobado sin estructuras redundantes | **OK** (§1; ningún control nuevo exigió tablas) |
| V6 y V7 ensayadas con ida, vuelta e ida en una base temporal | **OK** (§7) |
| V7 implementada y probada en código | **OK** (unitarias + temporal; regresión en §11 del informe) |
| SUPERADMIN probado en la base temporal | **OK** (`PlataformaBdTemporalIT` 5/5 ×2) |
| E2E de la plataforma con HTTP real | **NO** (requiere V6 en el laboratorio) |
| Respaldo verificable inmediatamente anterior | **PENDIENTE** (en el momento de aplicar) |
| Aprobación expresa del estudiante | **PENDIENTE** |
| Aplicación en `Incidesec_test` + conteos + regresión | **PENDIENTE** (tras la aprobación) |

**Veredicto: GO técnico para presentar a aprobación; NO-GO para declarar congelado** hasta cumplir las filas pendientes.

## 11. Riesgos residuales

- Wazuh real y gateway real no validados (VM apagada; hito de correo pendiente).
- El aislamiento en el Indexer compartido depende de DLS, que no está aplicado.
- La clave maestra V7 es un punto único: si se pierde, se pierden las credenciales cifradas (hay que volver a registrarlas). Respaldarla fuera de línea.
- El nonce aleatorio tiene un límite de volumen por clave (§5).
- `verificaciones_dominio` está solo diseñada.
- La confirmación del SUPERADMIN es una decisión de confianza: si confirma por error, la organización ve toda la instancia.
