# 07_INTEGRACIONES — Hallazgos de arquitectura y seguridad

> **Sin corregir:** esta tarea no modifica código. Verificados contra `main` en `198693f` el 2026-11-24. Usan la misma escala que `../../ARQUITECTURA/01_AUDITORIA_Y_PLAN_DE_MEJORA.md`.
>
> **Verificación:** CONFIRMADO (visto en el código) o PLAUSIBLE (efecto deducido sin ejecución).

**No hay ningún hallazgo de severidad Alta.** Estos controles están presentes y verificados en el código:
- cadena de seguridad propia para máquinas, con autoridad por ámbito;
- secretos de 256 bits guardados solo como SHA-256, comparados en tiempo constante;
- el mismo 401 para cualquier fallo de credencial;
- organización tomada **siempre** de la credencial o de la sesión;
- cuerpo acotado antes de leerlo;
- ingesta parcial con deduplicación atómica e idempotencia del lote;
- cuatro ojos impuestos en la base;
- órdenes ligadas a la credencial que las toma;
- políticas con huella;
- operaciones Wazuh de solo lectura en una lista cerrada;
- anti-SSRF con IP fijada y TLS verificado contra el nombre;
- AES-256-GCM con AAD ligado al destino;
- contenido del correo solo en memoria.

## 1. Resumen

| Id | Severidad | Verificación | Hallazgo |
|---|---|---|---|
| **H-03** | Baja-media (arquitectura) | CONFIRMADO, **vigente** | Ciclo `agentes ↔ integraciones` |
| **H-04** | Baja (capas) | CONFIRMADO, **vigente** y ampliado | `WazuhPullService` usa `agentes.web.dto.AgenteDtos.AgenteResponse`; `FuenteController` devuelve records de `servicio` y `repositorio` |
| **H-06** | Media (mantenibilidad) | CONFIRMADO, **vigente** | SQL sobre tablas ajenas y la auditoría como fuente de estado |
| **H-07** | Baja | CONFIRMADO | Paquete heterogéneo: 53 archivos, 6991 líneas, 157 tipos y 462 métodos |
| **H-15** (= H-INT-05) | Baja (escalabilidad) | CONFIRMADO | Estado en memoria de una sola instancia |
| **H-27** (= H-INT-17) | Baja | CONFIRMADO, **vigente** y ampliado | `ReautenticacionRequest` duplicado; en este bloque conviven 128 y 200 |
| **H-ORG-03** (= H-INT-11) | Media (arquitectura) | CONFIRMADO, **vigente** | `OrdenCorreoRepositorio.fijarPolitica` escribe en `configuracion_organizacion` |
| H-INT-01 | Baja (privacidad) | CONFIRMADO (análisis estático) | `configuracion_no_secreta` no puede **garantizar** la ausencia de secretos en los valores |
| H-INT-02 | Baja | CONFIRMADO en el código; efecto PLAUSIBLE | El contenido bajo demanda no exige que el correo esté retenido |
| H-INT-03 | Baja | CONFIRMADO | La auditoría se escribe con el candado del mapa tomado, y el estado en memoria no se revierte con la transacción |
| H-INT-04 | Baja | CONFIRMADO | Revocar una clave `POLITICAS` u `ORDENES` no exige el permiso de su ámbito |
| H-INT-06 | Baja | CONFIRMADO | Secretos en `String` inmutables pese al borrado de los arreglos |
| H-INT-07 | Baja (documental) | CONFIRMADO | Javadoc desactualizados y redundancias menores |
| **H-INT-08** | **Media** (operación de seguridad) | CONFIRMADO | `recifrarPendientes` no tiene ninguna vía de ejecución; además, 7 métodos sin llamadores en producción |
| H-INT-09 | Baja | CONFIRMADO en el código; efecto PLAUSIBLE | Llenado del mapa de `LimitadorColector`; el cupo por IP no ahorra consultas |
| H-INT-10 | Baja | PLAUSIBLE | IP del socket detrás de un proxy (H-09) |
| H-INT-12 | Baja | CONFIRMADO | Reloj de la aplicación frente al reloj de la base en `atascada` y `gatewayRetrasado` |
| H-INT-13 | Baja | CONFIRMADO | El asistente del gateway cuenta credenciales de **cualquier** ámbito |
| H-INT-14 | Baja | CONFIRMADO | La confirmación de un despliegue de política no está ligada a la credencial que lo tomó |
| H-INT-15 | Baja (diseño) | CONFIRMADO | `GET` con efectos en los tres canales del gateway |
| **H-INT-16** | **Media** (operación) | CONFIRMADO en el código; estado de staging POR_VERIFICAR | El código exige V9; `incidesec_staging` figuraba **sin** V9 |
| H-INT-18 | Informativa | CONFIRMADO | Acoplamiento a Postfix y Rspamd para el futuro servidor SMTP propio |

## 2. Detalle

### H-03. Ciclo `agentes ↔ integraciones` (reverificado)

- **Evidencia:**
  - `agentes/servicio/AgenteService.java`: usa `FuenteRepositorio` (líneas 35, 58, 62 y 103), `AsignacionesWazuh.instancia` (59 y 64) y `VinculacionWazuh` (38, 41 y 65);
  - `integraciones/servicio/WazuhPullService.java`: usa `AgenteRepositorio` (`listar` y `registrarConexion`) y `AgenteDtos.AgenteResponse` (línea 447);
  - `config/WazuhPullConfig.java` inyecta `AgenteRepositorio`.
- **Consecuencia:** un cambio en `agentes` puede romper la compilación de `integraciones` y al revés.
- **Corrección mínima propuesta:** ver `ARQUITECTURA/01` H-03. Sin cambios en esta tarea.

### H-04. Dependencias de capas (reverificado y ampliado)

- `WazuhPullService.aprobados` (444–451) recorre `List<AgenteResponse>`, un DTO de `web.dto` de otro módulo.
- `FuenteController` devuelve `VerificacionWazuhService.Resultado`, `VerificacionGatewayService.Resultado` (records de `servicio`) y `CredencialSalienteRepositorio.Metadatos` (record de `repositorio`). El JSON no expone secretos, pero el contrato HTTP queda definido fuera de `web.dto`.

### H-06. SQL sobre tablas ajenas y la auditoría como estado (reverificado)

- **Lecturas de `eventos_auditoria` como estado:**
  - `FuenteRepositorio.ultimoSondeo` (53–60);
  - `FuenteRepositorio.wazuhProgramables` (70–90): el **planificador** depende de ella;
  - `OrdenCorreoRepositorio.atascadasSinAlerta` (224–232).
- **Otras tablas ajenas:** `organizaciones` (JOIN en `buscarVigente`, `wazuhProgramables` y `dedicadasVerificadas`), `agentes_wazuh` (EXISTS en `wazuhProgramables`) y `configuracion_organizacion` (H-INT-11).
- **Riesgo:** si un día se resume o se purga la auditoría, el sondeo automático pierde su historial (sondearía todo de inmediato y reiniciaría el retroceso) y se repetirían las alertas de órdenes atascadas. Además, `AuditoriaService.registrar` **tolera fallos**: un fallo de auditoría hace que el planificador no vea ese intento.

### H-15 / H-INT-05. Estado en memoria (una sola instancia)

| Estado | Dónde | Efecto con varias réplicas o tras un reinicio |
|---|---|---|
| Cupos por credencial y por IP | `LimitadorColector.ventanas` | Límite N veces mayor; se reinicia |
| Solicitudes de contenido | `ContenidoCorreoService.abiertas` | Una solicitud creada en una réplica no la ve el gateway que consulta otra; se pierde al reiniciar |
| Sondeo en curso | `WazuhPullService.enCurso` | Dos réplicas podrían sondear la misma fuente a la vez (la deduplicación absorbe las señales; los cursores podrían pisarse) |
| Planificadores | `SondeoWazuhProgramado` y `OrdenesCorreoProgramado` | Cada réplica ejecuta el suyo (las órdenes usan `SKIP LOCKED`; el sondeo no tiene cerrojo) |

Están **documentados en el código** como atajos. El despliegue actual es de una instancia.

### H-27 / H-INT-17. Reautenticación con contratos distintos (reverificado)

- `FuentesDtos.ReautenticacionRequest` y `CredencialSalienteRequest.passwordActual`: `@Size(max = 200)`, sin `SIN_NUL`.
- `CredencialesDtos.*.passwordActual`: `@Size(max = 128)`.
- Dentro del mismo bloque, la misma operación acepta 128 o 200 caracteres según el endpoint.

### H-ORG-03 / H-INT-11. Escritura directa en `configuracion_organizacion` (reverificado)

- **Evidencia:** `OrdenCorreoRepositorio.fijarPolitica` (129–136) hace `INSERT … ON CONFLICT (organizacion_id) DO UPDATE` de `liberacion_correo`, `liberacion_directa_max_puntuacion` y `actualizada_por`. `politica` (123–126) la lee. El dueño de la tabla es `organizaciones` (`ConfiguracionOrganizacion`, que solo mapea sus propias columnas).
- **Consecuencia:**
  - **Efecto lateral:** si la fila no existía, `fijarPolitica` la crea con los valores por defecto del resto de columnas, y `ConfiguracionOrganizacionService` la mostrará como «personalizada» (H-ORG-04 de `02_ORGANIZACIONES/04_HALLAZGOS.md`);
  - la auditoría del cambio usa `entidad = configuracion_organizacion`, pero la registra otro módulo.
- **Corrección propuesta (no aplicada):** un método en `organizaciones` para leer y fijar la política de liberación, o mover esas columnas a una tabla del bloque de integraciones (requiere una migración aprobada).

### H-INT-01. ¿Puede `configuracion_no_secreta` almacenar secretos? (resuelve el POR_VERIFICAR de `11_PLATAFORMA`)

- **Resultado del análisis estático:**
  - lo que escribe **el servidor** (`verificacion` y `confirmacion`) **no** contiene secretos;
  - lo que escribe **el cliente** se limita a un esquema cerrado de claves y se rechaza todo valor con **forma** de credencial;
  - pero `ClavesSecretas` solo mira **nombres**, y la base solo comprueba que sea un objeto JSON.
- **Escenario:** un ADMIN pega una contraseña aleatoria en `etiqueta`, `gateway`, `version` o `managerReferencia`. Se guarda y la ve cualquier usuario de **su** organización con `FUENTES_LEER` en `FuenteResponse.configuracion`. **No** llega a la auditoría ni al SUPERADMIN.
- **Severidad Baja:** requiere un uso indebido por alguien con `FUENTES_GESTIONAR` de la misma organización, y el campo correcto (`referenciaSecreto`) no se devuelve nunca.
- **Corrección propuesta (no aplicada):** valores enumerados o con patrón estricto por clave (`gateway` y `version`), o una heurística de entropía con un aviso.
- Detalle: `ARCHIVOS/03_FUENTES.md` §1.4.

### H-INT-02. Contenido bajo demanda sin comprobar que el correo está retenido

- **Evidencia:** `ContenidoCorreoService.solicitar` (94–121) exige el mensaje, una cola válida y la fuente activa, pero **no** `accion_smtp = 'RETENER'`. La clase y la interfaz hablan de «un correo retenido».
- **Efecto PLAUSIBLE:** quien tiene `SENALES_LEER_CONTENIDO` puede pedir el contenido de cualquier correo registrado cuya cola siga en Postfix (por ejemplo, diferido). El adaptador ejecuta `postcat -q <cola>` y comprueba la cola y el destinatario (`gateway/adaptador/incidesec_adaptador.py`, líneas 923–925), así que un correo ya entregado y fuera de la cola da `COLA_NO_ENCONTRADA`.
- **Mitigación existente:** el permiso específico, la auditoría de la solicitud y de la lectura, y que solo lo vea quien lo pidió.
- **Corrección propuesta:** exigir `RETENER` (y quizá `ENTREGA` no confirmada) en `solicitar`.

### H-INT-03. Auditoría dentro del `synchronized` y estado fuera de la transacción

- **Evidencia:** `solicitar`, `consultar` y `resultado` llaman a `auditoria.registrarDetalle` (una escritura en la base con `saveAndFlush`) **dentro** de `synchronized (abiertas)`. En `solicitar`, `abiertas.put` ocurre **antes** de auditar.
- **Consecuencias:**
  1. todas las solicitudes de contenido de **todas** las organizaciones esperan a una escritura en la base;
  2. si la auditoría falla, la transacción se revierte pero la solicitud ya está en memoria: el gateway puede atenderla sin el evento `CORREO_CONTENIDO_SOLICITADO` (la lectura sí se audita después, en `consultar`).
- **Corrección propuesta:** auditar antes de publicar en el mapa, o publicar tras el commit (`TransactionSynchronization`).

### H-INT-04. Revocar no exige el permiso del ámbito

- **Evidencia:** `CredencialFuenteService.revocar` (143–154) no llama a `exigirPermisoDeAmbito`, mientras que `crear` y `rotar` sí.
- **Efecto:** quien solo tiene `FUENTES_GESTIONAR` puede **cortar** el canal de políticas u órdenes del gateway (una denegación de servicio interna), aunque no pueda emitir esas claves.
- **¿Defecto?** Es discutible: revocar reduce poder. Se registra para que la decisión sea explícita.

### H-INT-06. Secretos en cadenas inmutables

- **Evidencia:**
  - `FuentesDtos.CredencialSalienteRequest.secreto` es un `String`;
  - `FuenteController.registrarCredencial` hace `toCharArray()`;
  - `CredencialSalienteService.registrar` hace `new String(secreto)` antes de `getBytes`;
  - `WazuhPullService.Credencial.password` es un `String`;
  - `basic()` concatena `usuario:password`.
- **Efecto:** el borrado de los `char[]` y los `byte[]` es **parcial**: quedan copias en el *heap* hasta la recolección. Solo afecta a un volcado de memoria del proceso.
- **Severidad:** Baja (defensa en profundidad).

### H-INT-07. Comentarios desactualizados y redundancias

| Ubicación | Discrepancia |
|---|---|
| `DestinoSaliente.java:14` | «Todavía no hay cliente HTTP»: `ClienteHttpsFijado` existe |
| `IngestaController.java:22` | «El cliente [Wazuh] aún no existe»: existe `WazuhPullService` |
| `AsignacionesWazuh.java:20` | «Sustituye a la tabla … del SUPERADMIN (V6, no autorizada)»: la V6 se aplicó el 2026-11-13 |
| `LimitadorColector.java:56` | «True si…» en un método que devuelve `long` |
| `ContenidoCorreoService.java:86` | «Devuelve la solicitud (o null)» en un método `void` |
| `CredencialSalienteService.java:165–167` | La misma frase repetida dos veces en el Javadoc |
| `FuenteValidador.java:27` | `PROFUNDIDAD_MAXIMA` sin uso en el archivo |
| `FuenteValidador.java:107` | `verificarTls` se acepta pero **no tiene efecto** (declarado en el comentario; puede confundir a quien lo configure) |
| `CredencialFuenteService.rotar` (125 y 129) | Bloquea y lee **dos veces** la misma fila |

### H-INT-08. `recifrarPendientes` sin vía de ejecución y métodos sin llamadores

- **Parte principal (Media):**
  - `CredencialSalienteService.recifrarPendientes` (165–189) es el paso que completa la **rotación de la clave maestra** V7. Su Javadoc dice «procedimiento del OPERADOR, sin endpoint», pero en producción **no hay** endpoint, tarea programada, `ApplicationRunner` ni *script* que lo invoque (solo `PrecongelacionBdTemporalIT`).
  - **Consecuencia:** el operador puede añadir una clave nueva y dejar la anterior en `claves-anteriores` (todo sigue descifrándose), pero **no puede retirar** la clave anterior sin modificar código. Ante una sospecha de compromiso de la clave maestra, no hay procedimiento ejecutable.
- **Métodos sin llamadores en producción (Muy baja):**
  - `LimitadorColector.esperaPorIp`, `DestinoSaliente.validarRedireccion` y `PoliticaCorreoSimulador.primera` (solo en pruebas);
  - `CredencialFuenteRepositorio.insertar` de 6 argumentos (solo en `VerificacionGatewayIT`);
  - `CredencialFuenteService.crear` de 4 argumentos y `rotar` de 6 (ni en producción ni en pruebas);
  - `CredencialSalienteRepositorio.revocarTodas` (ningún llamador).
- **Corrección propuesta:** un comando o *runner* del operador para `recifrarPendientes`, protegido por una propiedad; retirar o documentar los demás.

### H-INT-09. Limitador del colector: llenado del mapa y orden de las comprobaciones

- **Evidencia:** `LimitadorColector.reservar` (69–85) y `AutenticadorColector.autenticar` (48–71).
- **Escenario PLAUSIBLE:**
  - con el backend expuesto sin proxy y alcanzable por IPv6, un atacante con muchas direcciones distintas genera más de 20 000 claves `i:` vigentes en un minuto;
  - a partir de ahí, cada credencial **cuya ventana ya venció** recibe 429 (falla cerrada) hasta que esas entradas caducan.
  - Detrás de Cloudflare o Caddy no aplica, porque todas comparten la IP del proxy (H-INT-10).
- **Segundo punto:** el cupo por IP se comprueba **después** de consultar la base, así que no reduce la carga de un atacante; solo cambia la respuesta a 429.
- **Corrección propuesta:** contar por prefijo IPv6 (/64), comprobar `esperaPorIp` antes de la consulta, o separar los mapas de credenciales y de IP.

### H-INT-10. IP del socket detrás de un proxy

- `ColectorFilter` usa `getRemoteAddr()`. Sin `forward-headers-strategy`, todos los colectores comparten la IP del proxy: 20 fallos de **cualquiera** bloquean el cupo de fallos de **todos** durante un minuto.
- Es la misma causa que H-09 de `ARQUITECTURA/01` y H-PLA-05 de Plataforma.

### H-INT-12. Dos relojes

- `OrdenCorreoService.atascada` y `gatewayRetrasado` usan `Instant.now()` de la JVM.
- `OrdenCorreoRepositorio.atascadasSinAlerta` y `expirar` usan `now()` de PostgreSQL.
- Con un desfase entre los dos relojes, el barrido puede alertar una orden que `reconciliar` todavía rechaza como «no atascada», o al revés.
- **Corrección propuesta:** decidir la condición en SQL o inyectar un `Clock`.

### H-INT-13. El asistente del gateway acepta cualquier ámbito como «credencial del colector»

- **Evidencia:** `VerificacionGatewayService.verificar` (línea 101) usa `contarVigentes(org, fuenteId)` sin ámbito.
- **Efecto:** con solo una clave `ORDENES` o `POLITICAS`, el paso `CREDENCIAL_COLECTOR` sale `OK`, aunque la ingesta exige `INGESTA`. El estado final no llega a `OPERATIVO` sin eventos, pero la pantalla muestra `ESPERANDO_EVENTOS` en lugar de `PENDIENTE_CONFIGURACION`.
- **Corrección propuesta:** `contarVigentes(org, f, "INGESTA")`.

### H-INT-14. La confirmación de una política no está ligada a la credencial

- **Evidencia:** `PoliticaCorreoService.resultado` (248–273) valida la organización, la fuente y el estado, pero `despliegues_politica_correo` no registra qué credencial lo tomó (a diferencia de `ordenes_correo.tomada_por_credencial`).
- **Efecto:** durante el solapamiento de una rotación, cualquiera de las dos claves `POLITICAS` vigentes puede confirmar. La regla de un gateway por fuente (`GATEWAY_YA_REGISTRADO`) limita el caso a ese solapamiento. La huella sigue exigiéndose.

### H-INT-15. `GET` con efectos

- `GET /api/ingesta/correo/ordenes` (`tomar`: `APROBADA` → `EN_PROCESO`), `GET /api/ingesta/correo/politicas` (`SOLICITADO` → `EN_PROCESO`) y `GET /api/ingesta/correo/ordenes/contenido` (`PENDIENTE` → `EN_PROCESO`) cambian el estado.
- **Riesgo:** HTTP considera `GET` seguro e idempotente; un proxy o un cliente que reintente puede «tomar» trabajo. Está mitigado: las órdenes y las políticas se reentregan a la misma credencial, aunque **no** el contenido (una solicitud ya tomada no vuelve a entregarse).
- Es un compromiso de diseño del modelo de extracción del gateway.

### H-INT-16. El código exige V9 y staging figuraba sin V9

- **Evidencia:** `OrdenCorreoRepositorio` lee `configuracion_organizacion.liberacion_correo` y `liberacion_directa_max_puntuacion` (`politica`) y `ordenes_correo.aprobacion` (`SELECT`, `insertarDirecta`). `docs/estado/ESTADO_ACTUAL.md` §0.S20 (2026-11-18): «`incidesec_staging` sin V9», con la aplicación pendiente de autorización. Ningún bloque posterior de `ESTADO_ACTUAL` registra que se aplicara.
- **Efecto PLAUSIBLE:** con este código sobre una base sin V9, `GET /api/correo/retenidos`, `liberar`, `ordenes` y `politica` fallan con un error de SQL (500).
- **Acción propuesta:** verificar el estado real de `incidesec_staging` y aplicar V9 con el procedimiento autorizado antes de usar esta versión allí. **No** se ejecutó nada en esta tarea.

### H-INT-18. Acoplamiento a Postfix y Rspamd (informativo, servidor SMTP propio)

- La forma de la cola (`[0-9A-Za-z]{6,20}`, también un CHECK de V8), la semántica de `puntuacionRspamd`/`accionRspamd` y el esquema de las políticas (el del Lua de Rspamd) son de Postfix y Rspamd.
- El futuro servidor propio deberá respetarlos o ampliar el contrato con una decisión aprobada (DP-SMTP-05).
- **Hoy no hay integración.** Análisis completo: `../18_SERVIDOR_SMTP_PROPIO/09_COMPATIBILIDAD_CONTRATOS_INCIDESEC.md`.

## 3. Prioridad sugerida (pendiente de la autorización del estudiante)

1. **H-INT-16:** verificar staging antes de cualquier demostración con esta versión.
2. **H-INT-08:** dar al operador una vía para `recifrarPendientes`.
3. **H-INT-13, H-INT-02 y H-INT-04:** cambios de una línea en el servicio, con sus pruebas.
4. **H-INT-03 y H-INT-12:** consistencia (reordenar la auditoría y unificar el reloj).
5. **H-INT-07:** solo comentarios.
6. **H-03, H-04, H-06, H-ORG-03 y H-INT-11:** arquitectura, después de la defensa.
