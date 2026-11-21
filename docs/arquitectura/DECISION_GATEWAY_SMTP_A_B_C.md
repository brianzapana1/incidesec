# Decisión de arquitectura del gateway SMTP: opciones A, B y C

Fecha: 2026-11-14. Fase 0 del plan maestro (`docs/estado/PLAN_MAESTRO_INCIDESEC_SMTP_IA_BD.md`).
Estado del documento: **propuesta para aprobación**. Ninguna de las tres opciones está desplegada.

Convención de estados usada en todo el documento:

| Estado | Significado |
|---|---|
| DISEÑADO | Existe una descripción técnica; no hay código. |
| IMPLEMENTADO | Existe código en el repositorio. |
| PROBADO | Pruebas automáticas ejecutadas y aprobadas (simulador o laboratorio). |
| VALIDADO | Funcionó con tráfico SMTP real en un entorno de laboratorio documentado. |

---

## 1. Objetivo y alcance

Objetivo: decidir cómo IncideSec participa en el tratamiento del correo entrante de una organización, de modo que las políticas críticas (retener, rechazar) se apliquen **antes** de la entrega al buzón y que cada decisión quede registrada, auditada y correlacionada con señales, incidentes y riesgo.

Alcance de esta fase: inventario del código existente, diseño comparado de tres opciones y criterios de elección. Fuera de alcance: desplegar infraestructura, abrir el puerto 25, modificar DNS o MX de `mayecy.com`, conectar con correo empresarial real.

Dominio autorizado para el piloto futuro: subdominio `incidesec.mayecy.com`. Los registros de `mayecy.com`, `www.mayecy.com` y `admin.mayecy.com` no se tocan.

---

## 2. Lo que existe hoy en el repositorio (auditado el 2026-11-14)

| Componente | Ubicación | Estado | Qué hace realmente |
|---|---|---|---|
| Ingesta de eventos de correo | `backend/.../integraciones/servicio/CorreoIngestaService.java`, `POST /api/ingesta/correo` (`IngestaController.java:43`) | IMPLEMENTADO, PROBADO (`CorreoIngestaIT`, `CorreoNormalizadorTest`) | Registra **después del hecho** lo que el gateway ya hizo: fase FILTRADO/ENTREGA, SPF/DKIM/DMARC, puntuación y símbolos de Rspamd, acción SMTP efectiva, metadatos de adjuntos. Idempotencia por lote, deduplicación y detección de conflicto de identidad. |
| Normalización con reglas de honestidad | `CorreoNormalizador.java` | IMPLEMENTADO, PROBADO | La acción SMTP nunca se deduce de la propuesta de Rspamd. Un mensaje rechazado o retenido no puede figurar como entregado. El código SMTP debe ser coherente con la acción. |
| Asistente del gateway (solo lectura) | `VerificacionGatewayService.java`, `POST /api/integraciones/fuentes/{id}/correo/verificar` | IMPLEMENTADO, PROBADO con DNS simulado | Comprueba configuración de la fuente CORREO, MX públicos, credencial del colector y recepción de eventos. Deriva un estado sin guardarlo. |
| Tablas de correo | `senales_correo`, `adjuntos_correo` | En uso | 915 filas en `Incidesec_test` (datos de pruebas). |
| Tablas de políticas | `politicas_correo`, `despliegues_politica_correo` (V1) | **En uso desde 2026-11-16** (D-GW-05; `PoliticaCorreoRepositorio`; sin cambio de esquema) | [HISTÓRICO 2026-11-14: 0 filas y sin código Java.] El propio DDL advierte: «almacenar NO equivale a aplicar en SMTP». |
| Colector del gateway (script que envía eventos) | `gateway/adaptador/incidesec_adaptador.py` (desde el 2026-11-15) | IMPLEMENTADO, PROBADO con muestras sintéticas (21 pruebas); **no validado** con Postfix ni Rspamd reales | Traduce el registro de Postfix y el JSON de `metadata_exporter` de Rspamd al contrato de ingesta y lo entrega con cola en disco, reintentos e idempotencia. No libera ni publica políticas. |
| Configuración de Postfix/Rspamd | — | **No existe** | No hay `main.cf`, `master.cf` ni configuración de Rspamd versionados. |
| Gestión de correos retenidos y liberación | — | **No existe** | Ni API, ni pantalla, ni proceso en el gateway. |

**Decisión vigente que este plan modifica.** `D-GW-01` (`docs/estado/DECISIONES_TECNICAS.md:270`) establece que IncideSec no ejecuta acciones remotas sobre el gateway: no libera, no borra, no retiene ni cambia políticas. La opción A requiere justamente liberar y publicar políticas. Por eso la opción A exige una **decisión nueva** que sustituya a D-GW-01 de forma explícita. Este documento propone esa decisión (sección 4.6); no la aplica.

Conclusión del inventario: hoy IncideSec **documenta** el correo, pero **no lo controla**. Una pantalla de políticas sin un canal hacia Postfix/Rspamd sería engañosa y no debe construirse sola.

---

## 3. Mecanismos de Postfix: qué puede hacer cada uno

Esta tabla limita lo que cada opción puede afirmar. Todo lo marcado «verificar en laboratorio» debe comprobarse antes de presentarse como hecho.

| Mecanismo | Momento | Ve el contenido | Puede retener (HOLD) | Riesgo principal |
|---|---|---|---|---|
| Policy delegation (`check_policy_service`) | Durante la sesión SMTP, antes de DATA | **No**: solo sobre, IP, HELO, remitente y destinatario | Sí, la acción `HOLD` de access(5), pero solo con datos del sobre | Una política de contenido no puede aplicarse aquí. Si el servicio no responde, Postfix difiere con 4xx (configurable). |
| Milter (`smtpd_milters`) | Durante la sesión, tras recibir el mensaje y antes de aceptarlo | Sí, cabeceras y cuerpo | Sí, la respuesta de cuarentena del milter coloca el mensaje en la cola `hold` (verificar en laboratorio con la versión instalada) | La latencia del milter alarga la sesión SMTP. `milter_default_action` decide qué pasa si el milter falla. |
| Filtro antes de cola (`smtpd_proxy_filter`) | Durante la sesión | Sí | Indirecto: el filtro decide si acepta | Un filtro lento bloquea la sesión. Poca tolerancia a fallos. |
| Filtro después de cola (`content_filter`) | Tras aceptar con 250 | Sí | Sí, reinyectando o no | El mensaje ya fue aceptado: un rechazo posterior obliga a generar rebote (riesgo de backscatter). |
| `header_checks` / `body_checks` | Limpieza (cleanup) | Parcial, por líneas | Sí, acción `HOLD` | Expresiones regulares simples. Que se apliquen a cabeceras añadidas por un milter debe verificarse en laboratorio. |
| Cola `hold` y `postsuper -H` / `-d` | Administración | — | Liberar (`-H`) o borrar (`-d`) un identificador de cola | Exige acceso local al gateway: IncideSec no debe tener una shell remota. |

Regla que se deriva: **una retención basada en contenido solo es honesta si la decide un milter o un filtro de contenido**, nunca la policy delegation.

---

## 4. Opción A — Postfix + Rspamd + adaptador IncideSec (PRIORIDAD)

### 4.1 Diagrama

```mermaid
flowchart LR
  Remitente[MTA remitente] -->|SMTP 25| PF[Postfix]
  PF -->|milter| RS[Rspamd]
  RS -->|accion: entregar / advertir / retener / rechazar| PF
  PF -->|entrega| BZ[Servidor de buzones o proveedor]
  PF -->|cuarentena| HQ[(Cola hold)]
  subgraph Gateway
    PF
    RS
    HQ
    AD[Adaptador IncideSec\nspool local + reintentos]
  end
  AD -->|lee logs e historial| PF
  AD -->|lee historial| RS
  AD -->|POST /api/ingesta/correo\nclave del colector, idempotencia| IS[IncideSec]
  AD -->|GET ordenes pendientes\npolitica publicada y liberaciones| IS
  AD -->|postsuper -H / -d\nsolo ordenes firmadas y autorizadas| HQ
  AD -->|escribe configuracion de politicas\nvalidada y con hash| RS
```

### 4.2 Responsabilidades

| Componente | Responsabilidad |
|---|---|
| Postfix | Recepción SMTP, colas persistentes, reintentos de entrega, restricciones anti open relay (`smtpd_relay_restrictions = permit_mynetworks, reject_unauth_destination`), cola `hold`. |
| Rspamd | SPF/DKIM/DMARC, reputación, reglas, puntuación y acción. Aplica las políticas de la organización publicadas como configuración local (por ejemplo multimap o reglas Lua generadas desde una plantilla cerrada). |
| Adaptador (nuevo, en el gateway) | 1) Envía eventos a IncideSec con spool en disco, reintentos con backoff e idempotencia (la API ya la soporta). 2) **Tira** (pull) de IncideSec la versión de política aprobada y las órdenes de liberación o borrado. 3) Valida, aplica localmente y confirma el resultado. |
| IncideSec | Define y versiona políticas (`politicas_correo`), registra cada intento de publicación (`despliegues_politica_correo`), autoriza liberaciones con RBAC y auditoría, registra resultados reales y los correlaciona con señales, incidentes y riesgo. |

### 4.3 Por qué el adaptador tira y no recibe

- IncideSec no necesita llegar al gateway: no hay puerto de administración expuesto, no hay credenciales del gateway en IncideSec y se conserva la protección SSRF existente (`DestinoSaliente`).
- Una caída de IncideSec no detiene el correo: Rspamd sigue aplicando la última política publicada.
- El gateway nunca ejecuta una orden que no pueda verificar: orden con identificador, organización, identificador de cola, hash y expiración.

### 4.4 Comportamiento ante fallos (explícito por tipo de política)

| Situación | Comportamiento propuesto | Justificación |
|---|---|---|
| IncideSec no disponible | El correo sigue fluyendo con la última política publicada. Los eventos quedan en el spool local y se reenvían. | La decisión nunca depende de una llamada en línea a IncideSec. |
| Rspamd no responde | `milter_default_action = tempfail` (4xx). El remitente reintenta. | Nunca entregar sin inspección. Nunca rechazar de forma definitiva por un fallo propio. |
| Política crítica RETENER no se pudo cargar | El gateway mantiene la versión anterior y reporta `FALLIDO` en `despliegues_politica_correo`. | Una retención crítica nunca se convierte en entrega silenciosa. |
| Orden de liberación duplicada | Idempotencia por identificador de orden. | Evitar entregas dobles. |
| El identificador de cola ya no existe | Resultado `FALLIDO` con motivo; no se reintenta. | Postfix puede reutilizar identificadores: la orden lleva también Message-ID y destinatario. |
| IA lenta o caída | No interviene en la sesión SMTP. La IA solo trabaja sobre eventos ya registrados. | Evita bloquear la sesión SMTP. |

### 4.5 Datos registrados

Se guardan Message-ID, identificador de cola, identificador de sesión, fuente, organización, fecha, acción efectiva, código SMTP, resultados SPF/DKIM/DMARC, símbolos y puntuación (ya existen en `senales_correo`). **Un mensaje rechazado no conserva el cuerpo**: solo metadatos. Un mensaje retenido existe en la cola `hold` del gateway; IncideSec solo guarda sus metadatos salvo decisión expresa sobre evidencias.

### 4.6 Decisión nueva que se propone (sustituye a D-GW-01)

> D-GW-02 (PROPUESTA): IncideSec publica políticas y órdenes de liberación o borrado; el adaptador del gateway las **tira**, las valida y confirma su resultado. IncideSec nunca abre conexiones hacia el gateway ni guarda credenciales de administración del gateway. Liberar o borrar exige un permiso nuevo (propuesto: `CORREO_LIBERAR`), auditoría y misma organización. Sin la confirmación del gateway, la política o la orden no figura como aplicada.

Requiere aprobación del usuario. Implica permisos nuevos (catálogo `Permisos.CATALOGO`) pero **no** tablas nuevas para la parte de políticas: `politicas_correo` y `despliegues_politica_correo` ya existen. Las órdenes de liberación sí necesitan una estructura; antes de proponer una tabla se evaluará reutilizar `despliegues_politica_correo` o una tabla nueva bajo el procedimiento de la §7 de la línea base del esquema.

### 4.7 Estado

| Parte | Estado |
|---|---|
| Registro de eventos de correo | IMPLEMENTADO, PROBADO |
| Asistente de verificación del gateway | IMPLEMENTADO, PROBADO (DNS simulado) |
| Adaptador del gateway, parte 1 (informar eventos) | IMPLEMENTADO, PROBADO con muestras sintéticas (`gateway/`, 2026-11-15). 2026-11-16: el archivo tiene 28 `def test_`; 28/28 con `-v` el 2026-11-16 |
| Colisión propuesta/efectiva (H-12, D-GW-04; 2026-11-16) | IMPLEMENTADO, PROBADO con datos sintéticos (`CorreoNormalizadorTest`, `CorreoIngestaIT` 12/12); NO VALIDADO con Postfix y Rspamd reales |
| Adaptador del gateway, parte 2, políticas (tirar y confirmar; D-GW-05; 2026-11-16) | IMPLEMENTADO, PROBADO con muestras sintéticas (orden `politicas`); NO VALIDADO. [HISTÓRICO: «DISEÑADO; depende de D-GW-02».] |
| Procedimiento de laboratorio en Azure | PREPARADO, NO EJECUTADO (`docs/integraciones/PROCEDIMIENTO_GATEWAY_SMTP_AZURE.md`); guía de validación con IncideSec GW-01 a GW-13 PREPARADA, NO EJECUTADA (`docs/integraciones/GUIA_VALIDACION_MANUAL_GATEWAY_SMTP.md`) |
| Validación manual sin IncideSec (Azure, SMTP-01 a SMTP-05) | EVIDENCIA MANUAL REPORTADA POR EL ESTUDIANTE, aprobada por él (2026-11-16): Postfix 3.8.6 y Rspamd 4.3.0 en la VM; sin adaptador. Gateway sin IncideSec, V parcial |
| Publicación de políticas hacia Rspamd | IMPLEMENTADO (`PoliticaCorreoService`, `incidesec_politicas.lua`); **Lua NO PROBADO**; NO VALIDADO (D-GW-05). [HISTÓRICO: «DISEÑADO».] |
| Retenidos y liberación desde IncideSec | DISEÑADO (H-13): requiere tabla de órdenes del gateway (cambio de esquema con aprobación). Hoy, liberación manual con `postsuper -H`. |
| Postfix/Rspamd de laboratorio | INSTALADOS en la VM de Azure (2026-11-16; Postfix 3.8.6, Rspamd 4.3.0). [HISTÓRICO: «NO INSTALADO».] |

---

## 5. Opción B — Postfix + motor de decisión propio en Java 21 (EXPERIMENTAL)

### 5.1 Diagrama

```mermaid
flowchart LR
  R[MTA remitente] -->|SMTP 25| PF[Postfix]
  PF -->|milter| RS[Rspamd: SPF, DKIM, DMARC, reputacion]
  PF -->|content_filter 10025| JM[Motor Java\nreglas deterministas]
  JM -->|reinyeccion 10026| PF
  JM -->|decision y justificacion| IS[IncideSec]
  PF --> BZ[Buzones]
```

### 5.2 Qué hace el motor Java y qué no

- Recibe el mensaje ya analizado por Rspamd (cabeceras `Authentication-Results` y de puntuación) y aplica reglas deterministas versionadas: remitente, dominio, resultado DMARC, tipo de adjunto, palabras clave y umbrales.
- Rspamd **se conserva** para SPF, DKIM, DMARC y reputación: reimplementar esa parte en Java no aporta valor académico y añade riesgo de seguridad.
- La IA solo interviene si hay un modelo con métricas aprobadas (hoy no lo hay; ver plan maestro §6), y nunca en línea dentro de la sesión SMTP.
- La integración más segura es un filtro **después de cola** con reinyección: no alarga la sesión SMTP, pero un rechazo tardío obliga a rebote. Por eso el motor B solo debería **retener o marcar**, no rechazar.
- Biblioteca candidata para el receptor SMTP local del filtro: SubEthaSMTP (fork mantenido). Debe verificarse su mantenimiento y licencia antes de añadirla.

### 5.3 Prueba comparativa A frente a B (diseño)

Mismo corpus sintético de laboratorio (dominios `.invalid` y `.test`, sin terceros reales), mismas políticas. Se mide: acción por mensaje, coincidencia entre A y B, latencia por mensaje, comportamiento con Rspamd caído y con IncideSec caído, y pérdida de mensajes (debe ser cero).

### 5.4 Estado

DISEÑADO. Va en un módulo o proyecto separado; nunca en el camino de producción mientras no supere la comparación.

---

## 6. Opción C — servidor SMTP propio (INVESTIGACIÓN)

### 6.1 Comparación de tecnologías

| Criterio | Java 21 (SubEthaSMTP u otro) | Python 3 (aiosmtpd) |
|---|---|---|
| Recepción SMTP | Sí | Sí |
| Cola persistente, entrega y reintentos | No incluidos: hay que construirlos | No incluidos: hay que construirlos |
| TLS (STARTTLS) | JSSE, reutiliza la configuración TLS del backend | `ssl` de la biblioteca estándar |
| Autenticación y límites | Programables | Programables |
| Varios destinatarios y respuestas por destinatario | Soportado por la biblioteca | Soportado |
| MIME y adjuntos | `jakarta.mail` (ya presente por Spring Mail) | `email` de la biblioteca estándar |
| Coherencia con el proyecto | Alta: mismo lenguaje, pruebas y despliegue que el backend | Media: ya existe un servicio Python para IA, pero es otro proceso |
| Interoperabilidad con otros MTA | Depende de lo que se implemente; sin entrega propia no interopera como MTA | Igual |

Recomendación técnica para el prototipo: **Java 21**, por reutilizar TLS, `jakarta.mail`, pruebas y empaquetado existentes. aiosmtpd queda como referencia ligera para pruebas.

### 6.2 Límites declarados

- Un prototipo que solo recibe y guarda **no es un MTA**: no entrega, no reintenta, no gestiona rebotes.
- Escucha solo en `127.0.0.1` o en la red de laboratorio. Sin relay: solo acepta dominios de destino configurados, rechaza el resto con 554.
- Nunca se conecta al MX público ni recibe correo empresarial real.
- No sustituye a la opción A mientras no supere una matriz de seguridad (relay, TLS, límites, inyección SMTP, smuggling), de entrega y de recuperación tras caída.

### 6.3 Estado

DISEÑADO (solo investigación).

---

## 7. Comparación

| Criterio | A: Postfix + Rspamd + adaptador | B: Postfix + motor Java | C: SMTP propio |
|---|---|---|---|
| Madurez del transporte | Alta (Postfix) | Alta (Postfix) | Baja |
| Análisis SPF/DKIM/DMARC | Rspamd | Rspamd (se conserva) | Hay que integrarlo |
| Retención antes de entregar | Sí, por milter (verificar cuarentena en laboratorio) | Sí, por filtro después de cola | Solo si se construye la cola |
| Riesgo de pérdida de mensajes | Bajo | Medio (reinyección) | Alto |
| Riesgo de open relay | Bajo (configuración estándar) | Bajo | Alto si hay error propio |
| Código nuevo | Adaptador y API de políticas y retenidos | Lo de A más el motor | Servidor completo |
| Costo de software | 0 (software libre) | 0 | 0 |
| Costo de infraestructura en laboratorio | 0 (VM local) | 0 | 0 |
| Tiempo relativo | 1× | 1,5×–2× | 3× o más |
| Valor académico | Integración segura y trazable | Motor de decisión propio y comparación medida | Investigación de protocolo |
| Recomendación | **Principal** | Experimental paralela | Solo investigación |

Resultados de pruebas: **ninguna de las tres opciones tiene pruebas SMTP ejecutadas**. Solo están probados la ingesta de eventos y la verificación del gateway (con simulador y DNS simulado).

---

## 8. Escenarios de despliegue

### 8.1 Definiciones

| Término | Qué es |
|---|---|
| MTA | Programa que recibe y entrega correo por SMTP (Postfix). |
| Gateway de correo | MTA situado delante del servidor de buzones, que filtra y decide antes de entregar. |
| Servidor de buzones | Guarda el correo y lo sirve por IMAP o webmail (Dovecot, Microsoft 365, Google Workspace). |
| VM | Máquina virtual en un equipo propio o en la nube. |
| VPS | VM alquilada a un proveedor, con IP pública. |
| Servidor físico | Equipo de la empresa que puede alojar varias VM aisladas. |

### 8.2 Escenarios

| N.º | Escenario | Componentes | Requisitos | Observaciones |
|---|---|---|---|---|
| 1 | Laboratorio local gratuito | Windows + VM Ubuntu con Postfix y Rspamd; destino de prueba (Dovecot o un receptor SMTP controlado) | Sin IP pública ni cambios de MX | Un receptor SMTP controlado no prueba IMAP ni buzones; Dovecot sí. Es el primer paso de la Fase 5. |
| 2 | Gateway público del laboratorio | VPS con IP pública, TCP 25 entrante, registros A/MX para `incidesec.mayecy.com` | Aprobación de costo y de cambio DNS por el usuario | Varios proveedores de nube bloquean el puerto 25 saliente; debe verificarse antes de contratar. Solo se prepara el procedimiento. |
| 3 | PYME con Microsoft 365 o Google Workspace | Gateway delante del proveedor por conectores autorizados | Conector de entrada restringido a la IP del gateway | Sin Dovecot. Hay que impedir el bypass: el proveedor solo debe aceptar correo del gateway. Riesgo de bucle si el conector de salida apunta al gateway sin control. |
| 4 | PYME con correo propio | Gateway delante del servidor local de buzones | Firewall, respaldo y administración local | Un servidor físico puede alojar VM aisladas de Wazuh, SMTP y el resto. |
| 5 | PYME sin servidor de correo | Contratar buzones administrados o alojar Dovecot propio | Capacidad operativa de la empresa | No se asume que toda PYME usa Microsoft 365 o Google Workspace. |

### 8.3 Laboratorio IncideSec frente a PYME real

| Aspecto | Laboratorio IncideSec | PYME real |
|---|---|---|
| Wazuh | VM Ubuntu en Azure con Tailscale y Nginx | Instalación propia o compartida, en local o en la nube |
| Gateway de correo | VM local (escenario 1) | Gateway delante de su proveedor o servidor |
| DNS y MX | No se modifican | Los gestiona la empresa |
| Buzones | Dovecot de laboratorio o receptor controlado | Microsoft 365, Google Workspace, servidor propio o buzones contratados |
| Requisito de Azure, Tailscale, Nginx o VPS | Solo para este laboratorio | **No son requisitos** para usar IncideSec |

---

## 9. Criterios de elección y recomendación

Criterios, en orden: 1) ninguna pérdida silenciosa de mensajes; 2) política crítica aplicada antes de la entrega; 3) sin open relay; 4) IncideSec no se convierte en un punto único de fallo del correo; 5) aislamiento entre organizaciones; 6) menor código nuevo con el mismo resultado.

**Recomendación:** opción A como camino principal, con el adaptador en modo pull y la decisión D-GW-02 aprobada antes de implementar la liberación. Opción B como prototipo comparativo separado. Opción C como investigación sin despliegue.
