# 08_AGENTES — Preguntas de defensa

> Respuestas verificadas contra el código el 2026-11-25 (`b4b71e8`). Las referencias apuntan a `ARCHIVOS/`, `03_FLUJOS_COMPLETOS.md` y `04_HALLAZGOS.md`. Ninguna afirma que una prueba se ejecutara en esta tarea.

**P1. ¿Qué hace el módulo `agentes`?**
Lleva el registro administrativo de qué agentes Wazuh acepta cada organización: solicitud, aprobación, rechazo, revocación y activo asociado. No instala agentes ni se conecta a Wazuh (`00_MAPA_DEL_MODULO.md` §1).

**P2. ¿Qué identifica a un agente de forma confiable?**
El par `(fuente_id, wazuh_agent_id)` con `estado_vinculacion = 'APROBADO'`. El nombre del equipo, la IP, el *hostname* o el grupo son informativos (`AgenteRepositorio.agenteAprobado`, Javadoc; `ColectorIngestaIT` comprueba que `"pc-contabilidad"` no atribuye nada).

**P3. ¿Cómo garantizas que una organización no vea ni modifique agentes de otra?**
- Ningún endpoint ni DTO recibe `organizacionId`; sale de `UsuarioAutenticado`.
- Todas las consultas filtran `organizacion_id = ?`; un ajeno es `404`.
- En la base, las FK compuestas `(organizacion_id, fuente_id | activo_id | *_por)` impiden mezclar organizaciones incluso por SQL directo.
- Pruebas: `AgentesIT.aislamientoEntreOrganizaciones…`, `AgentesWazuhMigracionIT.noPermiteAsociacionesCruzadas…`, `MultiempresaWazuhIT.cadaOrganizacionSoloIncorporaSuAgente…`.

**P4. ¿Qué es la regla A1?**
Solo se solicita (con id) o aprueba un agente que el operador de la plataforma asignó a esa organización en esa instancia Wazuh, o de una instancia `DEDICADA_VERIFICADA`; y la misma identidad no puede estar vigente en dos fuentes de la misma instancia. La aplica `AgenteService.exigirAsignado` con `VinculacionWazuh.autorizado` (`ARCHIVOS/02_SERVICIO.md` §2).

**P5. ¿Por qué no basta con que la organización tenga una credencial válida del Wazuh?**
Porque una credencial de un Wazuh **compartido** ve todos sus agentes, incluidos los de otras organizaciones. El acceso no prueba la propiedad; la decide el operador (`VinculacionWazuh`, Javadoc).

**P6. ¿Qué pasa si dos administradores aprueban el mismo agente a la vez?**
`AgenteRepositorio.bloquear` hace `SELECT … FOR UPDATE`: el segundo espera, ve `APROBADO` y recibe `409 ESTADO_INVALIDO`. Prueba: `AgentesIT.aprobacionesConcurrentesDelMismoAgenteSoloUnaTieneExito` (4 hilos: 1 × `200`, 3 × `409`, 1 evento).

**P7. ¿Y si aprueban el mismo id en dos fuentes que apuntan a la misma instancia?**
Son filas distintas: `bloquearIdentidad` (bloqueo consultivo por `instancia#agente`) serializa ambas aprobaciones, y `endpointsVigentes` detecta la segunda → `409 AGENTE_NO_ASIGNADO` con motivo auditado `DUPLICADO_EN_INSTANCIA` (`MultiempresaWazuhIT.aprobacionesSimultaneasDeLaMismaIdentidadSoloDejanUnaVigente`).

**P8. ¿Por qué aprobar exige la contraseña si el usuario ya inició sesión?**
Es una **reautenticación** para operaciones sensibles: si alguien roba una sesión abierta, no puede aprobar ni revocar sin conocer la contraseña. Falla con `403` (nunca `401`, para no cerrar la sesión) y está limitada por usuario (`429`).

**P9. ¿Puede una misma persona solicitar y aprobar?**
Sí. Es una decisión del estudiante registrada en `docs/estado/DECISIONES_TECNICAS.md` D-V5-06 y D-V5-07, y repetida en el Javadoc de `AgenteService`: no hay doble control obligatorio (queda como política opcional futura). A cambio, la aprobación exige contraseña y queda auditada con responsable (`AgenteServiceTest.unSoloAdministradorPuedeSolicitarYAprobar…`).

**P10. ¿Se puede reactivar un agente revocado?**
No. El servicio solo revoca desde `APROBADO` y el trigger `fn_proteger_agente_wazuh` impide salir de `RECHAZADO` o `REVOCADO`. Se crea una solicitud nueva; el índice único parcial lo permite porque ignora las filas terminales.

**P11. ¿Qué pasa si la base no tiene la tabla V5?**
`AgenteRepositorio.disponible()` (`to_regclass`) devuelve `false` y todas las operaciones responden `503 AGENTES_NO_DISPONIBLE`, antes de pedir la contraseña. Nunca se simula un éxito (`AgenteServiceTest.sinLaTablaV5…`).

**P12. ¿Por qué no usaron JPA para esta tabla?**
El código usa `JdbcTemplate` y dice que la tabla «puede NO existir en la base». Con `ddl-auto=validate`, una entidad JPA sobre una tabla ausente impediría arrancar en una base sin V5. No hay una decisión específica para `agentes` en `docs/estado/DECISIONES_TECNICAS.md`; la más cercana es D32 (riesgos con `JdbcTemplate`, sin JPA, por `FOR UPDATE` y claves compuestas, con el coste de que `ddl-auto=validate` no revisa esas tablas). Que la razón en `agentes` sea la misma es una interpretación: POR_VERIFICAR.

**P13. ¿Por qué se borra el historial al rechazar o revocar?**
No se borra. `DELETE` está prohibido por el trigger y por el `REVOKE DELETE` propuesto. Rechazo y revocación son `UPDATE` que conservan quién solicitó, quién aprobó y quién cerró, con fecha y motivo.

**P14. ¿Un agente aprobado ya está enviando alertas?**
No necesariamente. «Aprobado» es una autorización. Para importar alertas, además: la fuente debe tener endpoint, estar activa en modo `PULL`, el sondeo debe estar habilitado (`incidesec.integraciones.wazuh.pull-habilitado`, `false` por defecto) y A1 debe cumplirse en ese momento. La interfaz lo advierte (`agents.notConnected`).

**P15. ¿Qué diferencia hay entre `estado_vinculacion` y `estado_conexion`?**
El primero es una decisión humana de IncideSec; el segundo, el último dato técnico conocido que informó el Wazuh Manager a través de `WazuhPullService.registrarEstados`. Un agente puede estar `SOLICITADO/CONECTADO` (`AgentesWazuhMigracionIT.laConexionConocidaExigeFechaYNoImplicaAprobacion`).

**P16. ¿Cómo evitan la inyección SQL si `listar` construye el SQL en tiempo de ejecución?**
Solo concatena fragmentos constantes del código; todos los valores van como parámetros `?` de una sentencia preparada. Además, el id técnico tiene un alfabeto cerrado `[A-Za-z0-9._-]` en el DTO y en el `CHECK`.

**P17. ¿Qué limitaciones conocidas tiene el módulo?**
H-03 (ciclo con `integraciones`), A1 diferido sin endpoint (H-AGE-07), código `409` genérico ante espacios Unicode (H-AGE-06, PLAUSIBLE), comentarios desactualizados (H-AGE-03) y una interfaz sin paginación ni asociación de activos (H-AGE-09). Ver `04_HALLAZGOS.md`.

## Cierre

**Explicación oral (~1 minuto).** «Si el tribunal pregunta por los agentes, la idea central es: IncideSec no confía en el nombre ni en la IP de un equipo, sino en una autorización humana, auditada y con contraseña, de un id técnico concreto en una fuente concreta, y solo si el operador asignó ese agente a la organización. Esa regla está en Java y en PostgreSQL, y la vuelve a aplicar el sondeo antes de importar cualquier alerta.»

**Preguntas difíciles adicionales.**
1. *¿Por qué `404` y no `403` ante un agente ajeno?* Un `403` confirmaría que el recurso existe; `404` no revela nada.
2. *¿Qué audita exactamente un rechazo A1?* `AGENTE_NO_ASIGNADO_RECHAZADO`, con entidad `agente_wazuh`, el id del registro (o `NULL` al solicitar) y el motivo `SIN_ASIGNACION` o `DUPLICADO_EN_INSTANCIA`, en transacción propia.
3. *¿Qué valida el frontend?* Solo usabilidad (`required`, `maxLength`, `pattern`); la validación real es del backend.

**Errores conceptuales a evitar.**
- Decir «la IA o el sistema aprueba los agentes»: aprueba una persona.
- Decir que la revocación corta un sondeo en curso: rige desde el siguiente.
- Decir que V5 se aplica con Flyway.
