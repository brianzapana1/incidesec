# Informe de cierre del HITO D (2026-11-10)

**Alcance:** aplicación de V4 y V5 en `Incidesec_test` (estrategia C), SQL integrado de instalación nueva de 41 tablas, fichas de anotación de IA, colector de señales por API y correo con claves de API, y actualización documental.
**Commits locales (sin push):** `4314345` (V4 y V5 aplicadas en `Incidesec_test`), `a20d4c1` (SQL integrado de 41 tablas y propuesta de esquema privado), `3a40d6e` (IA: fichas A/B con fases), `329c67d` (colector, permisos preparados y Postman). El hash de este informe y de la documentación se registra después de commitear, no antes.

Regla de lectura: DISEÑADO, IMPLEMENTADO, PROBADO y VALIDADO significan lo que indica `docs/estado/ESTADO_ACTUAL.md` §0. Nada de este informe es VALIDADO.

---

## 1. Estado por componente

| Componente | D | I | P | V | Evidencia |
|---|---|---|---|---|---|
| V4 `credenciales_fuente` en `Incidesec_test` | Sí | Sí (aplicada, estrategia C) | Sí (ensayo en base temporal y catálogo real) | No | `INFORME_APLICACION_V4_V5_ESTRATEGIA_C.md` |
| V5 `agentes_wazuh` en `Incidesec_test` | Sí | Sí (aplicada) | Sí (`AgentesIT` 6/6, `AgentesWazuhMigracionIT` 8/8) | No | ídem |
| V3 (longitud mínima 15) | Sí | **No** (819 de 1032 filas con longitud < 15) | No | No | D-DB-41 |
| SQL integrado 41 tablas (instalación nueva) | Sí | Sí (`docs/sql/`) | Sí (instalación limpia temporal) | No | `INFORME_SQL_INTEGRADO_41_TABLAS.md` |
| Colector por API (`POST /api/ingesta/eventos`) y por correo (`POST /api/ingesta/correo`), claves de API | Sí | Sí | Sí con MockMvc (`ColectorIngestaIT` 11/11, `ClaveApiTest` 3/3) | No | D-C2-05; `GUIA_COMPLETA_MODULO_INTEGRACIONES.md` §22 |
| Administración de credenciales (`/api/integraciones/fuentes/{id}/credenciales`) | Sí | Sí (backend) | Parcial: POR VERIFICAR qué casos de administración cubren `ColectorIngestaIT` y `ClaveApiTest` | No | `CredencialFuenteController` |
| Pantalla de credenciales en el frontend | No | No | No | No | Solo 4 códigos de error en i18n |
| Permisos `FUENTES_*`, `SENALES_*`, `AGENTES_*` a los ADMIN de A y B | Sí (script) | **No ejecutado** en `Incidesec_test` | Sí en restauración temporal (+18 filas en `rol_permisos`, idempotente) | No | `conceder_permisos_integraciones_lab.sql`; D-DB-43 |
| Fichas de anotación A/B con fases (IA) | Sí | Sí (sin etiquetas) | Sí (`pytest` 51 passed, incluye 6 de `anotacion`) | No | D-IA-11 |
| Taxonomía v2 de IA | Sí | — | — | — | DISEÑADA, **NO aprobada** |
| Rol `incidesec_app` y privilegios mínimos | Sí (SQL) | **No** | No | No | `backend/sql/privilegios_minimos_aplicacion.sql` (ampliado, no aplicado) |
| Propuesta de esquema privado `incidesec` | Sí | **No** | No | No | `docs/arquitectura/PROPUESTA_ESQUEMA_PRIVADO_INCIDESEC.md` (quitar `public.` no cambia de esquema) |

---

## 2. Catálogo de `Incidesec_test` tras la aplicación

Consulta de solo lectura posterior a la aplicación (agente principal, 2026-11-10): **41 tablas / 484 columnas / 102 FK / 127 índices / 24 triggers** (antes: 39 / 453 / 92 / 118 / 21). Tablas nuevas vacías al aplicar; las pruebas de integración han escrito filas de laboratorio después. `flyway_schema_history` no existe. Flyway sigue apagado. `incidesec_dev` no se modificó (34 tablas).

Aplicación: `backend/sql/propuestas/aplicar_v4_v5_estrategia_c.psql`, una transacción, 0,295 s, código 0. Respaldo previo verificado fuera del repositorio: `pg_dump -Fc` con SHA-256 `7d5e3f9fb43f1acc696e374ae33cad7d3f34e8223265d005a87cb1814d40a7f1`; respaldo posterior con SHA-256 `5d70805cef74857d8956a3db7d381044b563b3e1b4e28cbfafbca9625b6fccab`. Ninguno de los dos archivos se versiona. Contienen hashes de contraseña.

---

## 3. Resultados reales de pruebas

Todas las cifras son las comunicadas por el agente principal o citadas en los informes del hito. El documentador **no reejecutó** ninguna prueba.

| Prueba | Comando o método | Resultado | Fecha | Estado |
|---|---|---|---|---|
| Backend unitarias | `mvn -B -ntp test` (desde `backend\`) | 291 pruebas, 0 fallos | 2026-11-10 | PROBADO |
| Backend integración (antes de las correcciones del auditor) | `mvn -B -ntp verify -Pintegracion` contra `Incidesec_test` | 317 pruebas, 0 fallos, 0 omitidas | 2026-11-10 | PROBADO |
| Colector tras correcciones | `ColectorIngestaIT` y `ClaveApiTest` | 11/11 y 3/3 | 2026-11-10 | PROBADO (MockMvc) |
| Agentes con la tabla real | `AgentesIT` | 6/6 | 2026-11-10 | PROBADO |
| Agentes, migración V5 en base temporal | `AgentesWazuhMigracionIT` | 8/8 | 2026-11-10 | PROBADO |
| Empaquetado | `EmpaquetadoIT` | 3/3 | 2026-11-10 (antes de las correcciones del auditor) | PROBADO |
| Arranque del JAR | `.\scripts\probar-arranque.ps1` | ARRANQUE VERIFICADO | 2026-11-10 (antes de las correcciones del auditor) | PROBADO; **se repetirá** |
| Ensayo de aplicación V4+V5 | Base temporal: guardas, rollback, segunda aplicación rechazada, transiciones de agentes | Resultados según `INFORME_APLICACION_V4_V5_ESTRATEGIA_C.md` §3 | 2026-11-10 | PROBADO |
| Permisos de laboratorio | Restauración temporal de `conceder_permisos_integraciones_lab.sql` | +18 filas en `rol_permisos`, idempotente, otras organizaciones intactas | 2026-11-10 | PROBADO (temporal) |
| SQL integrado 41 tablas | Instalación limpia temporal | 41/484/102/127/24; diferencias con `Incidesec_test`: solo V3 y el orden físico de dos columnas | 2026-11-10 | PROBADO (temporal) |
| Frontend tipos | `pnpm exec tsc -b` | OK | 2026-11-10 | PROBADO |
| Frontend lint | `pnpm lint` | OK | 2026-11-10 | PROBADO |
| Frontend unitarias | `pnpm test` (Vitest, API simulada) | 274/274 | 2026-11-10 | PROBADO |
| Frontend build | `pnpm build` | OK | 2026-11-10 | PROBADO |
| Python | `pytest -q` en `ia\` | 51 passed | 2026-11-10 | PROBADO (lógica con datos sintéticos) |

**NO EJECUTADO en este hito:**
- Newman y Postman: ninguna carpeta de la colección (242 peticiones) se ha ejecutado.
- HTTP real del colector (Tomcat, framing, rutas con barra final o mayúsculas).
- Playwright E2E del flujo MFA real (`e2e/mfa-totp.spec.ts`).
- `EmpaquetadoIT` y `probar-arranque.ps1` **después** de las correcciones del auditor del colector. La regresión de integración completa tampoco se repitió tras esas correcciones.
- Pruebas de rendimiento, de carga y de usabilidad con usuarios.
- Prueba manual en navegador de MFA, de credenciales y de agentes.
- QR TOTP escaneado con teléfono real; SMTP real del estudiante y buzón externo.
- Postfix, Rspamd y Wazuh reales. No hay cliente PULL de Wazuh ni endpoint push de Wazuh.
- `incidesec_dev`: no se ejecutó ninguna prueba en ella ni se escribió en ella.

---

## 4. Hallazgos del auditor del colector (`auditor-incidesec`)

**Corregidos antes del cierre:** organización inactiva que seguía ingiriendo; bloqueo por IP que afectaba a claves válidas; `Transfer-Encoding` no tratado; limitador fail-open; `toString` con secretos; excepción de BD sin tratar.

**Pendientes (no corregidos):**
1. Pruebas con HTTP real (framing de Tomcat, rutas con barra final o mayúsculas).
2. IP tras proxy: `server.forward-headers-strategy` no configurado.
3. Listado de credenciales sin paginar.
4. Dos cabeceras `X-Incidesec-Api-Key` no rechazadas explícitamente (POR VERIFICAR el comportamiento real).
5. Concurrencia de crear y rotar sin prueba.
6. Claves no ligadas al usuario creador.

---

## 5. Discrepancias código ↔ documentos halladas en este hito

Corregidas en esta documentación:
1. `CLAUDE.md` decía 39 tablas y «V4 y V5 son propuestas, no aplicadas»; `backend/README.md` decía 39 tablas. Corregidos a 41 tablas y V4/V5 aplicadas (en `CLAUDE.md` solo esas líneas de Base de datos).
2. `GUIA_ARRANQUE_LOCAL.md` §3: el lanzador «genera la clave JWT si falta». `iniciar.ps1` no genera ninguna clave; solo borra un `jwt.key` antiguo. Corregido.
3. `GUIA_COMPLETA_MODULO_SENALES.md` §: pedía definir `INCIDESEC_JWT_SECRET`. Corregido (la variable ya no existe).
4. `ESTADO_ACTUAL.md` §10 decía que `CLAUDE.md` aún mencionaba JWT. La búsqueda del 2026-11-10 no encuentra ninguna mención en `CLAUDE.md`.
5. `docs/md_desactualizados/arquitectura/PROPUESTA_AGENTES_WAZUH_V5.md` y la guía de agentes: D1 abierta con causa POR VERIFICAR. Resuelta por `trg_proteger_agente_wazuh` (D-V5-09).
6. `GUIA_COMPLETA_MODULO_AGENTES.md` y `GUIA_POSTMAN_WINDOWS.md` §4.12 esperaban 503. Corregido: con V5 aplicada, 503 solo si falta la tabla.
7. `CONTINUIDAD_FINAL_INCIDESEC.md` §11 decía «Que V4 o V5 están aplicadas. Ninguna base las tiene.» Contradicho por el hito. Corregido.
8. `PLAN_TRABAJO_PENDIENTE.md` §0 V8 pedía ampliar `conceder_permisos_fuentes.sql` a `AGENTES_*`. Superado por `conceder_permisos_integraciones_lab.sql` (9 permisos).

Abiertas (no corregidas aquí, requieren decisión o son fuera del alcance de la lista de archivos):
- `CLAUDE.md`, línea «Último informe de pruebas», cita `docs/pruebas/2026-11-07/...`. Es una regla permanente; decisión del estudiante.
- Documentos de IA fuera de la lista de este hito (`docs/ia/ESTADO_IA.md`, `docs/ia/ENTORNO_Y_RESULTADOS_PRUEBAS.md`, `docs/ia/METODOLOGIA_OBSERVACION_5.md`) citan 45 pruebas Python. La cifra vigente es 51 (HITO D). No editados: pendiente de decisión.
- `backend/sql/organizacion/O02_…PROPUESTO.sql`: encabezado «PREPARADO, NO EJECUTADO» obsoleto (ya ejecutado el 2026-11-09). No se editó el SQL.
- `docs/arquitectura/GUIA_COMPLETA_MODULO_SEGURIDAD.md` y `GUIA_COMPLETA_RBAC_PERMISOS.md`: referencias históricas a JWT. Se conservan como historial.
- `agenteAprobado` (`AgenteRepositorio`) no tiene llamadas en el código de producción. La documentación lo dice así; POR VERIFICAR su uso en C4.
- Recuento de permisos: `docs/estado/ESTADO_ACTUAL.md` §4 dice 25; `CONTINUIDAD` dice 26 en `Incidesec_test`; el script de permisos dice «catálogo final de 29». POR VERIFICAR con un SELECT de solo lectura.
- Recuento de `AgentesWazuhMigracionIT`: 7 en documentos previos, 8 en el informe de HITO D. Se usa 8, la cifra del informe.

---

## 6. Pruebas manuales que debe hacer el estudiante en su laptop

Ninguna de estas pruebas está ejecutada. No registrar resultados sin ejecutarlas. No escribir contraseñas, claves, códigos TOTP ni tokens en documentos ni capturas.

1. **Arranque y pruebas de versión** (con el servidor `lab` detenido en el puerto 8080): `mvn -B -ntp verify -Pintegracion` completo desde `backend\` (incluye `EmpaquetadoIT`) y `.\scripts\probar-arranque.ps1`. Anotar el resultado real.
2. **Login y sesión en el navegador** con una cuenta de laboratorio de `Incidesec_test`. Cerrar sesión y volver a entrar.
3. **Colector con Postman** (solo si autoriza el paso de permisos): reimportar `backend/postman/IncideSec.postman_collection.json` (242 peticiones, reemplazando la anterior); ejecutar `8j` tras crear una fuente API activa en modo PUSH (`8h`). Guardar el resumen sin tokens ni claves.
4. **Concesión de permisos** (decisión del estudiante, con respaldo verificable justo antes y el servidor detenido): ejecutar `backend/sql/propuestas/conceder_permisos_integraciones_lab.sql` sobre `Incidesec_test` solo si lo autoriza. Verificar por SELECT de solo lectura: 9 permisos adicionales a cada ADMIN de A y B.
5. **MFA** según `docs/pruebas/GUIA_PRUEBA_MFA_LABORATORIO.md` y el QR con teléfono según `docs/pruebas/GUIA_PRUEBA_QR_TOTP_CON_TELEFONO.md`. Evidencias en `docs/pruebas/plantillas/EVIDENCIA_MFA_3_6.md`.
6. **Correo** solo con Mailpit local (`iniciar.cmd lab -Correo`). El SMTP real y el buzón externo siguen sin verificar y requieren decisión expresa.
7. **Frontend E2E** (opcional, requiere variables `INCIDESEC_E2E_*` de una cuenta de prueba): `pnpm exec playwright test e2e/mfa-totp.spec.ts`. Deja TOTP activo en la cuenta usada.

---

## 7. Decisiones pendientes del estudiante

1. V3 (longitud mínima 15): aplicar exige un `UPDATE` sobre 819 filas de `politicas_autenticacion` y un respaldo justo antes.
2. Concesión de permisos a los ADMIN de A y B (`conceder_permisos_integraciones_lab.sql`).
3. Pantalla de credenciales de fuente en el frontend (hoy no existe).
4. Listados paginados de credenciales y de agentes.
5. Atribución de claves de API al usuario creador (hoy no ligadas).
6. Doble control de agentes (D-V5-06; opcional).
7. Instantánea inmutable del actor en auditoría (D-AUD-02; propuesta, no aplicada).
8. Aprobación de la taxonomía v2 de IA (D-IA-10) antes de etiquetar.
9. Rol `incidesec_app` y privilegios mínimos: plan pendiente, no creado.
10. Esquema privado `incidesec`: propuesta no ejecutada (`PROPUESTA_ESQUEMA_PRIVADO_INCIDESEC.md`).
11. Push: no autorizado. Los cuatro commits del hito son locales.

---

## 8. Archivos documentales de este cierre

`docs/estado/ESTADO_ACTUAL.md`, `docs/estado/CONTINUIDAD_FINAL_INCIDESEC.md`, `docs/estado/PLAN_TRABAJO_PENDIENTE.md`, `docs/estado/DECISIONES_TECNICAS.md`, `docs/academico/MATRIZ_TRAZABILIDAD.md`, `docs/arquitectura/INFORME_DB_V4_V5_ADOPCION.md`, `docs/md_desactualizados/arquitectura/PROPUESTA_CREDENCIALES_FUENTE.md`, `docs/md_desactualizados/arquitectura/PROPUESTA_AGENTES_WAZUH_V5.md`, `docs/arquitectura/GUIA_COMPLETA_MODULO_INTEGRACIONES.md`, `docs/arquitectura/GUIA_COMPLETA_MODULO_AGENTES.md`, `docs/arquitectura/GUIA_ARRANQUE_LOCAL.md`, `docs/arquitectura/GUIA_COMPLETA_MODULO_SENALES.md`, `docs/pruebas/GUIA_POSTMAN_WINDOWS.md`, `backend/postman/README.md`, `backend/README.md`, `CLAUDE.md` (solo el dato de 41 tablas y la línea de V4/V5), y este informe.

No se tocó `docs/academico/REFERENCIA_ACADEMICA_INCIDESEC.md` ni el documento Word.
