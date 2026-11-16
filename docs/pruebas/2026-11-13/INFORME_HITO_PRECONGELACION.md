# Informe del hito «Precongelación del modelo de datos» (2026-11-13)

Fecha: 2026-11-13. Documento fuente: `docs/md_desactualizados/arquitectura/PRECONGELACION_MODELO_DATOS.md`. Estado vigente: `docs/estado/ESTADO_ACTUAL.md` §0.PREC.

**Aviso.** Este hito NO congela el esquema y NO aplica V6 ni V7 en ninguna base permanente (`Incidesec_test`, `incidesec_dev`, staging o producción). La decisión de aprobar el modelo corresponde al estudiante.

## 1. Alcance y commits locales

| Commit | Tipo | Contenido | Archivos |
|---|---|---|---|
| `7ee366f` | fix(ia) | Referencia verificada «Sobre [INC-n]:» en las respuestas sobre el incidente en pantalla de Nexo | 3 |
| `5eced53` | feat(integraciones) | V7 (credenciales salientes cifradas) y confirmación de instalaciones Wazuh dedicadas por el SUPERADMIN (V6) | 30 |
| `a47d9e2` | chore(db) | Ensayo aislado de V6+V7 (`scripts/ensayo-v6-v7.ps1`), guardas de rollback y evidencias | 12 |

Los tres commits son locales, sin `git push`. Los documentos de este informe, la colección Postman y el documento fuente aún no tienen commit.

## 2. Estado por componente

Leyenda: DISEÑADO (documento), IMPLEMENTADO (código), ENSAYADO (ejecución en base temporal desechable), VALIDADO (criterio académico y entorno real).

| Componente | Diseñado | Implementado | Ensayado / probado | Validado |
|---|---|---|---|---|
| V6 (5 tablas SUPERADMIN) | Sí | Sí (`backend/sql/propuestas/V6__plataforma_superadmin_PROPUESTA.sql`) | Ensayo en base temporal: 41→46; `PlataformaBdTemporalIT` 5/5 en dos aplicaciones | **No**: no aplicada en `Incidesec_test`; sin E2E con HTTP real |
| V7 (`credenciales_salientes_fuente`) | Sí | Sí (`V7__credenciales_salientes_fuente_PROPUESTA.sql`) | Ensayo: 46→47; `PrecongelacionBdTemporalIT` 2/2 en dos aplicaciones; `CifradoCredencialesTest` | **No**: no aplicada; sin Wazuh real |
| Confirmación SUPERADMIN de instalación Wazuh dedicada (6A) | Sí (`PROPUESTA_SUPERADMIN_PLATAFORMA.md` §9) | Sí | `PlataformaBdTemporalIT` 5/5 (base temporal); sin unitarias específicas citadas | **No**: requiere V6 en laboratorio; E2E NO EJECUTADO |
| Regla de descarte de acceso (6B) | Sí | Sí | `PrecongelacionBdTemporalIT` 2/2 (incluye 6B corregido) | **No** |
| Referencia en pantalla de Nexo | Sí | Sí (`ChatService.referenciaEnPantalla`) | `ChatEnVivoRealIT` 5/5 tras la corrección (antes 4/5) | **No**: prueba con modelo local; sin validación académica |
| Guardas de rollback V6 y V7 | Sí | Sí (`backend/sql/propuestas/*_ROLLBACK.sql`) | Ensayo: rechazo con datos; reversión forzada solo en la base desechable | **No** |
| Esquema de 47 tablas | Sí | No aplicado | Catálogo medido en el ensayo | **No**: NO congelado |

## 3. Archivos del hito

Según `git show --stat` de los tres commits.

- **Backend, credenciales V7:** `integraciones/config/WazuhPullConfig.java`, `integraciones/repositorio/CredencialSalienteRepositorio.java`, `integraciones/repositorio/FuenteRepositorio.java`, `integraciones/servicio/CifradoCredenciales.java`, `integraciones/servicio/CredencialSalienteService.java`, `integraciones/servicio/FuenteService.java`, `integraciones/servicio/WazuhPullService.java`, `integraciones/servicio/VinculacionWazuh.java`, `integraciones/web/FuenteController.java`, `integraciones/web/dto/FuentesDtos.java`.
- **Backend, plataforma (6A/6B):** `plataforma/PlataformaConfig.java`, `plataforma/servicio/PlataformaWazuhService.java`, `plataforma/web/PlataformaWazuhController.java`.
- **Configuración:** `backend/src/main/resources/application.properties` (+6 líneas de credenciales).
- **Ensayo y SQL:** `backend/scripts/ensayo-v6-v7.ps1`, `backend/sql/propuestas/V6__plataforma_superadmin_ROLLBACK.sql`, `backend/sql/propuestas/V7__credenciales_salientes_fuente_PROPUESTA.sql` (modificado), `backend/sql/propuestas/V7__credenciales_salientes_fuente_ROLLBACK.sql`.
- **Pruebas:** `CifradoCredencialesTest`, `PrecongelacionBdTemporalIT`, `PlataformaBdTemporalIT` (ajuste), `MultiempresaWazuhIT`, `VerificacionWazuhIT`, `WazuhPullIT` (ajustes), `ChatEnVivoRealIT` y `GuiasIntegracionTest` (commit `7ee366f`).
- **Backend, Nexo:** `ia/servicio/ChatService.java` (commit `7ee366f`).
- **Frontend:** `features/fuentes/` (`api/fuentesApi.ts`, `components/CredencialesDialog.tsx`, `fuentes.test.tsx`, `pages/FuentesPage.tsx`, `types.ts`), `features/plataforma/` (`api/plataformaApi.ts`, `components/DedicadasWazuh.tsx`, `pages/PlataformaPage.tsx`), `i18n/locales/es.ts` y `en.ts`.
- **Evidencias:** `docs/pruebas/2026-11-13/chat-envivo-antes.txt`, `chat-envivo-despues.txt`, `ensayo-v6-v7/catalogo-*.txt` (6 archivos).

## 4. Credenciales salientes cifradas (V7)

- **Cifrado:** `CifradoCredenciales` usa `AES/GCM/NoPadding` de la JCA. Nonce de 96 bits de `SecureRandom` por cifrado. Datos asociados `organizacion|fuente|proposito|instancia|version`. Formato almacenado: nonce(12) || cifrado || etiqueta(16).
- **Clave maestra:** `INCIDESEC_CREDENCIALES_CLAVE` (base64 de 32 bytes) o `INCIDESEC_CREDENCIALES_CLAVE_ARCHIVO`. Sin clave, el registro responde 503 `CREDENCIALES_SALIENTES_NO_DISPONIBLE`. Claves anteriores para descifrar en `INCIDESEC_CREDENCIALES_CLAVES_ANTERIORES`.
- **Versión de clave:** `v1:` más 12 hex de SHA-256 (no reversible).
- **Endpoints** (solo metadatos en las respuestas):
  - `GET /api/integraciones/fuentes/{id}/credenciales-salientes` (`FUENTES_LEER`).
  - `POST /api/integraciones/fuentes/{id}/credenciales-salientes` con `{proposito, usuario, secreto, passwordActual}` (`FUENTES_GESTIONAR`; registrar una credencial de un propósito ya activo la rota).
  - `POST /api/integraciones/fuentes/{id}/credenciales-salientes/{proposito}/revocar` con `{passwordActual}` (`FUENTES_GESTIONAR`).
- **PULL:** `WazuhPullService` prefiere la credencial V7. Si la fuente tiene una credencial V7 de ese propósito, en cualquier estado, no vuelve a la referencia `env:` del operador (corrección A5).
- **Activación:** `FuenteService.activar` acepta una credencial V7 activa del Indexer en lugar de `referenciaSecreto`.
- **Interfaz:** diálogo «Credenciales de servicio» en Fuentes. No vuelve a mostrar el secreto.
- **Trigger de la tabla:** `fn_proteger_credencial_saliente` (sin DELETE; una REVOCADA no cambia; identidad inmutable; el secreto solo se recifra con otra `clave_version`) y `fn_validar_credencial_saliente` (solo fuentes WAZUH vigentes).

**Estado:** IMPLEMENTADO. Probado con unitarias y en la base temporal. NO VALIDADO con Wazuh real.

## 5. Confirmación SUPERADMIN y regla 6B

- **Endpoints** (`/api/plataforma/**`, cookie de plataforma, cabecera `X-Incidesec-Plataforma`, requiere `incidesec.plataforma.habilitada=true` y V6):
  - `GET /api/plataforma/wazuh/dedicadas`: fuentes WAZUH con prueba de acceso o confirmación, de cualquier modalidad, activas o no. Solo metadatos técnicos.
  - `POST /api/plataforma/wazuh/fuentes/{id}/confirmar` con `{instancia, clusterUuid}`: 204. Errores 409 `PRUEBA_CAMBIADA` e `INSTANCIA_COMPARTIDA`.
  - `POST /api/plataforma/wazuh/fuentes/{id}/retirar`: 204; 404 si no hay confirmación.
  - `POST /api/plataforma/wazuh/fuentes/{id}/descartar-acceso`: 204; 409 `FUENTE_ACTIVA` si la fuente está activa; 404 si no hay prueba.
- **Auditoría:** `eventos_plataforma` con `WAZUH_DEDICADA_CONFIRMADA`, `WAZUH_DEDICADA_RETIRADA` y `WAZUH_ACCESO_DESCARTADO`.
- **Modalidad:** `VinculacionWazuh` devuelve `DEDICADA_VERIFICADA` si hay confirmación con la misma instancia y `cluster_uuid` que la verificación, o si `INCIDESEC_WAZUH_ASIGNACIONES` tiene `=*`.
- **Organización:** `confirmadaPor` se quita antes de responder (`FuenteService`, línea 146). Además, `FuenteService` quita `verificacion` y `confirmacion` del JSON que envía el cliente (línea 136).
- **Regla 6B:** desactivar una fuente NO borra su prueba de acceso. Solo el SUPERADMIN puede descartarla, y solo con la fuente inactiva. El descarte queda auditado. Motivo: el hallazgo alto A1 de la auditoría (borrar la prueba permitía recuperar la propiedad en silencio).
- **Interfaz:** sección «Instalaciones Wazuh dedicadas» en Plataforma, con confirmación explícita.

**Estado:** IMPLEMENTADO y probado en la base temporal. E2E con HTTP real NO EJECUTADO.

## 6. Referencia en pantalla de Nexo (commit `7ee366f`)

- **Problema:** `ChatEnVivoRealIT` fallaba 1 de 5 (corrida 2, N4 «analiza el incidente de la pantalla»). El modelo (`qwen2.5:7b-instruct`, temperatura 0.3) respondió sin citar el código del incidente. Evidencia: `docs/pruebas/2026-11-13/chat-envivo-antes.txt`.
- **Causa:** la identificación dependía de que el modelo citara el incidente. No era un fallo de la prueba.
- **Corrección:** `ChatService.referenciaEnPantalla` antepone «Sobre [INC-n]:» (en inglés, «About [») cuando la pregunta trata del incidente en pantalla y ese incidente está en el contexto autorizado.
- **Resultado:** 5/5 (`chat-envivo-despues.txt`). La aserción de la prueba no se debilitó.
- **Evidencia del texto:** la primera línea de la respuesta N4 de cada corrida está en `docs/pruebas/2026-11-13/chat-envivo-N4-despues.txt` (las 5 empiezan con «Sobre [INC-n]:»).

## 7. Ensayo V6+V7 y guardas de rollback

Script: `backend/scripts/ensayo-v6-v7.ps1`. Base temporal de nombre único (`incidesec_ensayo_v67_<8>`), comprobada con expresión regular y lista de bases prohibidas. Se registra el OID al crear y el DROP solo se hace con ese OID. `current_database()` se comprueba antes de cada paso. Contraseña por DPAPI, sin imprimirla. Servidor `localhost:5432`.

**Catálogo medido** (`docs/pruebas/2026-11-13/ensayo-v6-v7/catalogo-*.txt`):

| Etapa | Tablas | Columnas | FK | Únicas | CHECK | Índices | Triggers | Funciones |
|---|---|---|---|---|---|---|---|---|
| Base (41) | 41 | 484 | 102 | 30 | 188 | 127 | 24 | 8 |
| + V6 | 46 | 534 | 111 | 32 | 208 | 141 | 27 | 9 |
| + V6 + V7 | **47** | **547** | **115** | **32** | **215** | **144** | **29** | **11** |

**Secuencia:** 41 → V6 → V7 → intento de ROLLBACK de V7 con datos (rechazado por la guarda, correcto) → ROLLBACK forzado solo en la base desechable (`SET incidesec.rollback_destructivo = 'si'`) → ROLLBACK de V6 → catálogo idéntico a 41 → reaplicación V6+V7 → catálogo idéntico a 47 → pruebas otra vez → eliminación (`queda=0`).

**Pruebas en el ensayo:** `PlataformaBdTemporalIT` 5/5 y `PrecongelacionBdTemporalIT` 2/2 en las dos aplicaciones. Se completaron tres ciclos; el último se hizo después de las correcciones de la auditoría. Base del último ensayo: `incidesec_ensayo_v67_n6igd69x`.

**Defectos encontrados y corregidos en el ensayo:**
1. El operador JSONB `?` choca con los marcadores de parámetro de JDBC. Se usa `-> 'x' IS NOT NULL`.
2. Una fuente con credencial V7 no podía activarse sin referencia del operador. Ahora `FuenteService.activar` acepta la credencial V7.

**Guardas de rollback** (`V6__..._ROLLBACK.sql`, `V7__..._ROLLBACK.sql`): hacen `DROP TABLE`. Con filas, se niegan («ROLLBACK rechazado: hay datos; restaure el respaldo»). En una base con datos, el rollback real es restaurar el respaldo. Los scripts solo valen si las tablas nuevas siguen vacías.

**Estado:** ENSAYADO en base temporal desechable. NO aplicado en bases permanentes.

## 8. Auditoría (`auditor-incidesec`) y correcciones

Resultado: 1 alto (A1), medios A2 a A6, bajos B1 a B12.

- **Corregidos:** A1 (recuperación silenciosa en 6B: desactivar ya no borra la prueba); A2 (la lista incluye fuentes inactivas y de cualquier modalidad); A4 (`confirmadaPor` no se devuelve a la organización); A5 (la credencial V7 revocada no vuelve a la referencia del operador); A6 (guardas de rollback); B1 (límite en bytes del secreto); B2 (documentación de los datos asociados); B10 (OID en todos los pasos del ensayo); B11 parcial (confirmación explícita en la interfaz); B12.
- **Aceptados y registrados:** A3 (DoS por `cluster_uuid` ajeno; falla cerrada); B3; B4 (editar una fuente borra la confirmación sin evento de plataforma); B5; B6; B7 (un `String` con el secreto queda en el heap de la JVM); B8 (las acciones de plataforma no piden reautenticación; la sesión exige TOTP); B9; B11 (resto: `autocomplete="new-password"`).

## 9. Colección Postman

- `backend/postman/IncideSec.postman_collection.json`: carpeta nueva **`8p`** con 7 peticiones (3 de credenciales salientes y 4 de plataforma Wazuh). Pasa de **292 a 299** peticiones. Verificado con `python -m json.tool` y con recuento por script. La inserción no modifica las peticiones existentes (370 líneas añadidas, 0 eliminadas).
- Variables nuevas vacías: `credUsuario`, `credSecreto`, `wazuhInstancia`, `wazuhClusterUuid`. `passwordActual` y `fuenteId` ya existían. No hay secretos.
- Las peticiones de plataforma usan la cabecera `X-Incidesec-Plataforma: 1` y `Origin`, igual que `8m`.
- **Ejecución:** NO EJECUTADA con Newman. Quien importó la colección antes debe reimportarla.

## 10. Discrepancias código ↔ documentos (registradas)

| # | Discrepancia | Tratamiento |
|---|---|---|
| D1 | `CifradoCredenciales.java` cita la decisión `D-SEC-V7`, que no existía en `DECISIONES_TECNICAS.md` | Creada la fila `D-SEC-V7` |
| D2 | `CONSOLIDACION_FINAL_ARQUITECTURA_Y_ESQUEMA.md` §8.6 decía `POST/DELETE` para credenciales. El código tiene `GET`, `POST` y `POST .../revocar`; no hay `DELETE` | §8.6 corregida como implementado |
| D3 | `D-DB-50` dice «sin ensayar» y «propuesta» | Superada por `D-DB-51`; la fila original no se reescribió (regla de DECISIONES) |
| D4 | Los archivos V6 y V7 se llaman `*_PROPUESTA.sql` y están en `backend/sql/propuestas/`, no en `db/migration` | Se documenta la ruta; nombre sin cambio hasta la aprobación |
| D5 | `docs/md_desactualizados/arquitectura/PRECONGELACION_MODELO_DATOS.md` §8 afirma que las 5 respuestas N4 empiezan con la referencia. La evidencia solo muestra 5 corridas aprobadas | VERIFICADO: `docs/pruebas/2026-11-13/chat-envivo-N4-despues.txt` |
| D6 | `docs/md_desactualizados/arquitectura/PRECONGELACION_MODELO_DATOS.md` §10 remite a «§11 del informe» | Este informe tiene la sección 11 |
| D7 | `verificaciones_dominio` figura en V6 y en el ensayo (46 tablas), pero ningún código la usa | Se mantiene «solo diseñada» como dice el documento fuente |
| D8 | El fallo intermitente de `ChatEnVivoRealIT` quedó en `ESTADO_ACTUAL` §0.CONS como causa NO explicada | Explicada en §6 y `ESTADO_ACTUAL` §0.PREC |
| D9 | La colección Postman pasaba de 292 a 299 peticiones; `GUIA_POSTMAN_WINDOWS.md` citaba 292 | Actualizada a 299 |

## 11. Regresión y pruebas (cifras reales)

Entorno: Java 21.0.9, PostgreSQL 18.3, base `Incidesec_test` salvo donde se indica. Fecha: 2026-11-13.

| Comando o prueba | Momento | Resultado |
|---|---|---|
| `mvn -B -ntp test` | Antes de las correcciones de auditoría | 362/362 |
| `mvn -B -ntp test` | Tras las correcciones | **363/363** |
| `mvn -B -ntp verify -Pintegracion` | Antes de las correcciones | 401/401, incluido `ChatEnVivoRealIT` 1/1 |
| `PlataformaBdTemporalIT` y `PrecongelacionBdTemporalIT` | Corrida de regresión anterior | 0 casos (NO EJECUTADAS: sin base temporal) |
| Integración afectada | Tras las correcciones | **91/91**: `FuentesIT` 7, `VerificacionWazuhIT` 7, `VerificacionGatewayIT` 2, `WazuhPullIT` 8, `MultiempresaWazuhIT` 5, `AgentesIT` 6, `ChatIT` 32, `AuthIT` 24 |
| Integración completa tras las correcciones (`mvn -B -ntp verify -Pintegracion`, 2026-11-13 18:5x) | APROBADA | **401/401**, 0 fallos, 0 errores, 0 omitidas; `EmpaquetadoIT` 3/3, `ChatEnVivoRealIT` 1/1; `PlataformaBdTemporalIT` y `PrecongelacionBdTemporalIT` 0 casos (sin base temporal: NO EJECUTADAS en esa corrida; aprobadas en el ensayo) |
| `PlataformaBdTemporalIT` y `PrecongelacionBdTemporalIT` | Ensayo en base temporal, dos aplicaciones | 5/5 y 2/2 en cada aplicación |
| `ChatEnVivoRealIT` | Antes de la corrección | 4/5 (corrida 2 falló en N4) |
| `ChatEnVivoRealIT` | Después de la corrección | **5/5** |
| `.\scripts\probar-arranque.ps1` | Tras las correcciones | ARRANQUE VERIFICADO: código 0; 0 procesos vivos al terminar |
| Frontend `tsc -b`, `pnpm lint`, `pnpm build` | Tras las correcciones | Sin errores ni hallazgos |
| Frontend Vitest | Tras las correcciones | **319/319** |

**Hueco cerrado:** la regresión integral completa se ejecutó después de las correcciones de auditoría: 401/401 (fila anterior), y el arranque real quedó verificado (código 0, 0 procesos vivos).

## 12. No ejecutado y riesgos

- **NO EJECUTADO:** Wazuh real (VM de Azure apagada); gateway de correo real; Newman; Playwright (incluido `plataforma.spec.ts`); aplicación de V6 o V7 en bases permanentes; `EmpaquetadoIT` no citado en la corrida posterior a las correcciones.
- **Riesgos residuales** (del documento fuente §11): clave maestra V7 como punto único (respaldarla fuera de línea); límite de volumen del nonce aleatorio (~2^32 cifrados por clave); aislamiento en el Indexer compartido sin DLS; la confirmación del SUPERADMIN es una decisión de confianza; `verificaciones_dominio` solo diseñada.

## 13. Veredicto y siguiente paso

- **GO técnico** para presentar el modelo a aprobación. **NO-GO** para declararlo congelado.
- **Siguiente paso:** aprobación expresa del estudiante sobre V6+V7 (47 tablas) o una alternativa (`PLAN_TRABAJO_PENDIENTE.md` §0.PREC, puntos 1 a 4). Después, respaldo verificable, aplicación en `Incidesec_test` y regresión integral.
