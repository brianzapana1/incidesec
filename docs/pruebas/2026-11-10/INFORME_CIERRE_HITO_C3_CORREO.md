# Informe de cierre del hito C3: adaptador de señales de correo

Fecha de redacción: 2026-11-10 · Commit de referencia (último de código): `70d8cff` (C2) · Commit de C3: pendiente de registrar al commitear.

Estado: **IMPLEMENTADO y PROBADO a nivel de servicio (automatizado, con datos SINTÉTICOS). NO VALIDADO** con Postfix ni Rspamd reales. Sin endpoint HTTP. Sin autenticación del colector (bloqueada por la migración V4, pendiente de autorización).

Este informe lo redacta el documentador a partir de los hechos que comunicó el agente principal y de la lectura del código. **El documentador no ejecutó Maven, ni pruebas, ni PowerShell, ni accedió a PostgreSQL.** Las cifras de ejecución son comunicadas, no reproducidas aquí.

## 1. Resumen

C3 registra en IncideSec lo que un gateway de correo declara sobre cada mensaje (fase `FILTRADO` o `ENTREGA`). Por cada evento valida el contrato, correlaciona las entregas con su filtrado previo y guarda la señal `PENDIENTE` con su extensión de correo (`senales_correo`) y sus adjuntos como metadatos (`adjuntos_correo`), en una sola transacción. IncideSec no decide ni aplica el tratamiento SMTP.

El hito también refactoriza el núcleo de ingesta de C2: `IngestaService.procesarLote` es el flujo común; el genérico solo acepta fuentes `API` y el correo solo `CORREO`.

## 2. Archivos del hito

### 2.1 Código (no modificado por el documentador)
- Nuevos: `backend/src/main/java/com/incidesec/backend/integraciones/web/dto/CorreoDtos.java`, `servicio/CorreoNormalizador.java`, `servicio/CorreoIngestaService.java`, `repositorio/CorreoRepositorio.java`; tests `backend/src/test/java/com/incidesec/backend/integraciones/CorreoNormalizadorTest.java` y `CorreoIngestaIT.java`.
- Modificados: `integraciones/repositorio/IngestaRepositorio.java` (`insertarSiNueva` devuelve `Optional<UUID>`; nuevo `hashExistente`), `integraciones/servicio/IngestaService.java` (`procesarLote`), `FuenteValidador.java` (lista blanca de configuración), `FuenteService.java`, `ClavesSecretas.java`, `NormalizadorSenal.java`; tests `ClavesSecretasTest.java`, `FuenteValidadorTest.java`, `IngestaIT.java`, `NormalizadorSenalTest.java`.
- Sin cambios de esquema SQL ni de `pom.xml`. Sin endpoints nuevos.

### 2.2 Documentación actualizada en este hito
- `docs/arquitectura/GUIA_COMPLETA_MODULO_INTEGRACIONES.md`: cabecera, §1 a §3, §4, §5 (filas C3), §6, §7, §8.6 (flujo de correo), §9, §10, §11, §12, §14 (puntos 11 a 14), §15 (preguntas 16 a 19), §16 y nueva §18.
- `docs/estado/DECISIONES_TECNICAS.md`: filas D-C3-01 a D-C3-07 (nuevas); anotación en D-C2-04 («cerrada por D-C3-02»). Ninguna fila existente reescrita.
- `docs/estado/ESTADO_ACTUAL.md`: cabecera, §2, §3, §4, §5, §6, §8, §9, §10, §11 y §12.
- `docs/estado/PLAN_TRABAJO_PENDIENTE.md`: cabecera, §0 (filas C1, C3, C4 y C5) y §3.
- `docs/academico/MATRIZ_TRAZABILIDAD.md`: fecha de corte, fila de señales de correo, cifras de C1 y C2.
- Este informe.

### 2.3 No tocados (por encargo)
- `docs/academico/REFERENCIA_ACADEMICA_INCIDESEC.md`, el documento Word y los diagramas.
- `backend/postman/IncideSec.postman_collection.json` y `docs/pruebas/GUIA_POSTMAN_WINDOWS.md` (C3 no añade endpoints).
- `CLAUDE.md` (no cambió ninguna regla permanente).
- Ningún SQL, ningún Java y ninguna base de datos.

## 3. Contrato y reglas (resumen; detalle en la guía §18 y en D-C3-01 a D-C3-07)

- **Evento**: `smtpQueueId` o `smtpSesionId`, `fase` (`FILTRADO`/`ENTREGA`), `fechaEvento`, resultados SPF/DKIM/DMARC, `puntuacionRspamd` (|x| ≤ 1000), `simbolosRspamd` (≤ 100), `accionRspamd` (solo texto), `accionSmtp` (ausente = `DESCONOCIDA`), `codigoRespuestaSmtp` (200 a 599), `estadoRelay` (ausente = `NO_APLICA`), `motivoTecnico`, `referenciaLog`, `severidadTecnica`, `adjuntos` (≤ 20, solo metadatos). Lote de 1 a 100 eventos.
- **Honestidad**: no se deduce la acción SMTP de la propuesta de Rspamd. RECHAZAR, DESCARTAR y RETENER no admiten relay distinto de `NO_APLICA`. ENTREGADO exige ENTREGAR o ADVERTIR y fase ENTREGA. Código SMTP coherente con la acción.
- **Identidad**: instancia de la fuente + cola o sesión + huella SHA-256 del destinatario (32 hex, o `*`) + fase + epoch en segundos. `DUPLICADA` si la huella coincide; `CONFLICTO_IDENTIDAD` si difiere (no sobrescribe).
- **Correlación**: una ENTREGA exige FILTRADO previo (`SIN_FILTRADO_PREVIO`); si el FILTRADO fue RECHAZAR o DESCARTAR, `CONTRADICE_FILTRADO`. RETENER permite entrega posterior.
- **Datos personales**: título `Correo <ACCION> (<FASE>)` sin asunto; direcciones en `motivoTecnico` y `referenciaLog` → `[direccion]`; motivo de una línea; caracteres de control, Cf y Zl/Zp rechazados; payload técnico sin direcciones ni asunto.
- **Configuración de fuentes (ajuste del estudiante)**: lista blanca por tipo (`WAZUH`: `indice`, `verificarTls`; `CORREO`: `gateway`; `API`: `version`; común: `etiqueta`); escalares; valores ≤ 200 caracteres.
- **Clave secreta (ajuste del estudiante)**: `ClavesSecretas` conservador (cierra la discrepancia de D-C2-04).

## 4. Pruebas

| Qué | Cifra comunicada | Fecha | Observación |
|---|---|---|---|
| `mvn -B -ntp verify -Pintegracion` contra `Incidesec_test` | BUILD SUCCESS, **274** de integración, **0 fallos** | POR VERIFICAR (comunicado 2026-11-10) | Incluye unitarias y empaquetado (`EmpaquetadoIT` 3) |
| `CorreoIngestaIT` | 10 | Ídem | Servicio con `Incidesec_test` |
| `IngestaIT` | 13 | Ídem | La guía de C2 decía 12 (discrepancia cerrada) |
| `FuentesIT` | 7 | Ídem | — |
| `PropuestaCredencialesFuenteIT` | 3 | Ídem | Base temporal `incidesec_fw_it_*` |
| `CorreoNormalizadorTest` | 12 `@Test` (recuento estático) | Ídem | Sin base de datos |
| `ClavesSecretasTest` | 2 `@Test` (recuento estático) | Ídem | — |
| `FuenteValidadorTest` | 9 `@Test` (recuento estático) | Ídem | — |
| Unitarias totales | 246, del último `mvn test` **previo** a las correcciones de auditoría | — | **La cifra final no se reconto por separado** |
| `backend\scripts\probar-arranque.ps1` | ARRANQUE VERIFICADO tras las correcciones: proceso vivo, HTTP 401 en 4 endpoints sondeados | POR VERIFICAR (comunicado 2026-11-10) | No sondea ingesta: no hay endpoint |

Comando para reproducir (desde `backend\`, PowerShell, con `INCIDESEC_TEST_DB_URL`, `INCIDESEC_TEST_DB_USER` e `INCIDESEC_TEST_DB_PASSWORD` en la sesión; nunca `incidesec_dev`):
```powershell
mvn -B -ntp test
mvn -B -ntp verify -Pintegracion
.\scripts\probar-arranque.ps1 -Puerto 18080
```

Datos: **sintéticos**, con prefijo `SINT` y dominio `lab.invalid`. Ningún evento proviene de Postfix ni de Rspamd reales.

## 5. Estado por niveles

| Nivel | C3 |
|---|---|
| Diseñado | Sí (contrato, reglas, identidad, correlación; decisiones D-C3-01 a D-C3-07) |
| Implementado | Sí, a nivel de servicio. Sin controlador, sin endpoint |
| Probado | Sí, automatizado a nivel de servicio, con datos sintéticos |
| Validado | **No**. Falta Postfix y Rspamd reales, y el criterio académico confirmado |

## 6. Auditoría estática de C3

Corregidos (con pruebas): A1 conflicto de identidad (`CONFLICTO_IDENTIDAD`), A2 correlación ENTREGA/FILTRADO, A3 `ClavesSecretas` (concatenados, mayúsculas, homoglifos, ancho completo, caracteres de ancho cero), M1 motivo multilínea, M2 asunto en el título, M3 secretos en valores de configuración, M4 direcciones en texto libre, M6 orden de validación y coste, B1, B2 y B5.

Pendientes (registrados, no corregidos):
- **M5**: coherencia entre `estado_relay` y `accion_smtp`, `ENTREGADO` y `ENTREGA` con cola, solo en Java. V1 **sí** tiene CHECK de dominio de `accion_smtp` y `estado_relay`, de rango de código y de códigos 5xx con RECHAZAR y 4xx con DIFERIR. Añadir el CHECK que falta exige migración aprobada.
- **B4**: `ENTREGADO` sin `codigoRespuestaSmtp` se acepta. Decisión de contrato por confirmar.
- **B6**: dirección sin `@` aceptada. Por confirmar.
- **B7**: identidad y `ux_senales_externas` por `fuente_clave` (texto), no por `fuente_id`.
- **B8**: `CLAUDE.md` y D2 dicen 34 tablas; V1 tiene 39. Requiere decisión del usuario.
- **B9**: SSRF de `endpointPublico`, antes de C4.
- Límite del cuerpo JSON (requisito del futuro controlador); `ContextoFuente` público; hash del destinatario truncado a 128 bits.

## 7. Lo que NO se probó

- Ningún gateway Postfix ni Rspamd real; ninguna entrega a buzón; ningún correo real.
- Ningún endpoint HTTP de correo ni autenticación del colector.
- Navegador y E2E (no hay interfaz de C3). Postman (sin cambios).
- Concurrencia entre procesos (solo hilos en las pruebas de C2).
- Adjuntos: no hay análisis antivirus ni de contenido (`analisis` queda `{}`).
- La huella no cubre asunto, remitente ni adjuntos: un reenvío que solo cambie esos campos se cuenta como `DUPLICADA`.

## 8. Discrepancias código ↔ documentos (registradas, no ocultadas)

1. **Commit de C2**: la documentación decía «sin commit». El historial muestra `70d8cff` (C2). Corregido en los documentos de estado.
2. **Recuento de `IngestaIT`**: la guía de C2 decía 12; hay 13 `@Test` y la cifra comunicada es 13. Corregido.
3. **Recuento de `FuenteValidadorTest`**: la guía de C1 decía 7; hay 9 `@Test`. Corregido con la advertencia de recuento estático.
4. **Arranque de C2**: la guía de C2 (§17) dice que `probar-arranque` no se repitió tras sus correcciones; `ESTADO_ACTUAL.md` (§5, C2) dice que sí. **POR VERIFICAR** con el informe de C2 (`docs/pruebas/2026-11-09/INFORME_CIERRE_HITO_C2_NUCLEO_INGESTA.md`).
5. **M5 y CHECK**: el resumen de auditoría hablaba de «sin CHECK en `senales_correo`». V1 sí tiene CHECK parciales (ver §6). Se documenta la situación exacta.
6. **Trabajo de C4 sin commit**: durante la sesión aparecieron en el árbol de trabajo `backend/src/main/java/com/incidesec/backend/integraciones/servicio/WazuhNormalizador.java` y `DestinoSaliente.java`, sus pruebas (`WazuhNormalizadorTest.java`, `DestinoSalienteTest.java`; el número de `@Test` cambió durante la revisión) y `docs/md_desactualizados/arquitectura/ANALISIS_AGENTES_WAZUH.md`. Están fuera del encargo de C3, sin seguimiento en git, y **no se documentan como implementados**. Requiere decisión de Claude principal: si es C4 en curso y si se commitea aparte.
7. **Procedimientos de otro agente (2026-11-09)**: sus cifras de solo lectura de `Incidesec_test` (39/453/92/118/21; 20 permisos en cada ADMIN de laboratorio; 22 permisos en `permisos`) **no se han reverificado** porque el documentador no accede a PostgreSQL. Los hashes sí se comprobaron: V4 `acfd496826239f93520140e70c2b68606ba4e435104b48e3564660919a47dca2` y `conceder_permisos_fuentes.sql` `d4caa0262a6fe0e4d6adeeb43c4f49922e1e8dd9c385fc00c171e3d27a14be1e`.

## 9. Procedimientos preparados, NO ejecutados (requieren decisión del usuario)

- **V4 `credenciales_fuente`** (`docs/md_desactualizados/arquitectura/PROCEDIMIENTO_APLICAR_V4_CREDENCIALES.md`): opción A (baseline 1 y migrate de V2, V3 y V4; incluye el `UPDATE` de V3 sobre unas 405 filas de `politicas_autenticacion`) u opción C (V4 manual con Flyway apagado). La opción B se descarta en el procedimiento.
- **Permisos `FUENTES_LEER` y `FUENTES_GESTIONAR`** (`docs/arquitectura/PROCEDIMIENTO_CONCEDER_PERMISOS_FUENTES.md`, `backend/sql/propuestas/conceder_permisos_fuentes.sql`): el SQL concede 4 filas en `rol_permisos` y registra 2 eventos de auditoría. El bootstrap existente no audita y tiene efectos laterales (login, arranque).
- Requisitos comunes: autorización explícita, respaldo verificable fuera del repositorio, backend y pruebas detenidos. Un trigger opcional de anti-reactivación de credenciales revocadas está propuesto, no decidido.

## 10. Siguientes pasos

1. El usuario decide sobre §9 (opción A o C; permisos `FUENTES_*`).
2. Verificar los Markdown con el agente principal y **commitear C3** (código, pruebas, auditoría y documentación). Registrar el hash en la documentación en el momento del commit.
3. Decidir B4, B6 y B7; decidir el CHECK de M5 (con migración aprobada).
4. Decidir B8 (`CLAUDE.md` y D2) con el usuario.
5. Decidir el trabajo de C4 sin commit (§8, punto 6; incluye `DestinoSaliente`, relevante para B9) y el SSRF (B9) antes de C4.
6. Validar con Postfix y Rspamd reales en laboratorio, si el plazo lo permite. Sin eso, C3 no pasa a VALIDADO.
