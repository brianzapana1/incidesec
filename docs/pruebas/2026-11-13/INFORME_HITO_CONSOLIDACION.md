# Informe de pruebas: hito «Consolidación final de arquitectura, integraciones y base de datos»

Fecha: 2026-11-13. Base: commit `2caebd1`. **Sin commit:** los cambios del hito están en el árbol de trabajo; el hash se verá en `git log` tras el commit.

Entorno: equipo de desarrollo del estudiante (Windows 11 Pro) y base `Incidesec_test`. Java 21.0.9 y PostgreSQL 18.3 (verificado por `entorno-pruebas.ps1`). Código probado: commit local `d38d8f0`. Wazuh **simulado** (HTTPS) y DNS **simulado**. La VM de Azure está **apagada a propósito**: no hubo ninguna consulta a Wazuh real ni al gateway de correo real.

**Estado:** IMPLEMENTADO y PROBADO con simuladores. **La integración real no está VALIDADA.** El esquema final (47 tablas) está PROPUESTO: no se aplicó ninguna migración y el SQL no se ha ensayado.

Documento de diseño y decisiones: `docs/arquitectura/CONSOLIDACION_FINAL_ARQUITECTURA_Y_ESQUEMA.md`.

## 1. Alcance probado

| Área | Qué se probó | Cómo |
|---|---|---|
| Operaciones Wazuh de solo lectura (`OperacionesWazuh`) | Lista cerrada de 4 operaciones; otra operación falla con `OPERACION_NO_PERMITIDA`; el cliente solo admite GET y POST | `ConsolidacionIntegracionesTest` (4 pruebas), `VerificacionWazuhIT` |
| Modalidad dedicada frente a compartida (`VinculacionWazuh`, `AsignacionesWazuh`) | Estados; `DEDICADA_VERIFICADA` exige prueba vigente, sin otra organización con acceso y confirmación del operador; configuración contradictoria aborta el arranque | `ConsolidacionIntegracionesTest`, `VerificacionWazuhIT` (7), `MultiempresaWazuhIT` (5) |
| Asistente Wazuh (`POST /api/integraciones/fuentes/{id}/wazuh/verificar`) | Solo lectura; prueba guardada solo con `INDEXER_LECTURA` OK y `cluster_uuid`; el cliente no puede escribir la prueba; agentes ajenos no se listan; `CONFLICTO` se informa como `DEDICADA_SIN_CONFIRMAR` | `VerificacionWazuhIT` (7/7) |
| Asistente del gateway (`POST /api/integraciones/fuentes/{id}/correo/verificar`) | Estados derivados; registros MX; solo fuentes CORREO de la organización | `VerificacionGatewayServiceTest` (3), `VerificacionGatewayIT` (2/2) |
| Guías de Nexo (`GuiasIntegracion`, `guias-integraciones.json`) | 10 guías; solo dominios aprobados; selección por tema (máximo 3); sin guías en preguntas ajenas; salida que solo conserva enlaces aprobados | `GuiasIntegracionTest` (4) |
| Permisos de los endpoints nuevos | 403 sin `FUENTES_GESTIONAR` en ambos endpoints; 404 entre organizaciones | `VerificacionGatewayIT` (`losEndpointsDelAsistenteExigenGestionarYNoCruzanOrganizaciones`); `VerificacionWazuhIT` (`moduloDeshabilitadoYFuenteAjena`) |
| Frontend (`features/fuentes`) | Selector de modalidad, panel de verificación, guía de preparación, botón «Verificar conexión» | `fuentes.test.tsx` (+3), Vitest completo |

## 2. Comandos ejecutados y resultados

Los números son los de la ejecución real del hito. No se añadieron ejecuciones.

| Comando | Resultado | Cifras |
|---|---|---|
| `mvn -B -ntp test` (regresión final) | APROBADA | 357/357; 0 fallos |
| `mvn -B -ntp verify -Pintegracion` (regresión final, 04:31 min) | **Un fallo intermitente** | 401 ejecutadas, 400 aprobadas, 1 fallida |
| Repetición del caso fallido | APROBADA | 1/1 |
| `.\scripts\probar-arranque.ps1 -Puerto 18080` | ARRANQUE VERIFICADO | Código 0; 401 en 4 rutas; proceso detenido al terminar |
| Frontend `tsc -b` | APROBADA | 0 errores |
| Frontend `lint` | APROBADA | 0 hallazgos |
| Frontend `test` (Vitest) | APROBADA | 318/318 |
| Frontend `build` | APROBADA | Sin errores |

Una regresión anterior, realizada antes de las correcciones de la auditoría, dio 357/357 unitarias y 399/399 de integración.

### 2.1 Integración por clase (regresión final)

| Clase | Resultado |
|---|---|
| `VerificacionWazuhIT` | 7/7 |
| `VerificacionGatewayIT` | 2/2 |
| `MultiempresaWazuhIT` | 5/5 |
| `WazuhPullIT` | 8/8 |
| `AgentesIT` | 6/6 |
| `FuentesIT` | 7/7 |
| `ChatIT` | 32/32 |
| `AuthIT` | 24/24 |
| `SenalesIT` | 14/14 |
| `EmpaquetadoIT` | 3/3 |
| `PlataformaBdTemporalIT` | **NO EJECUTADA**: 0 casos (requiere base temporal, `INCIDESEC_PLATAFORMA_TMP_URL`). No cuenta como aprobada |

### 2.2 El fallo intermitente

- Caso: `ChatEnVivoRealIT.asistenteEmpresarialEnVivoConModeloReal`, línea 185 («N4 analiza el incidente de la pantalla»), con el modelo local real `qwen2.5:7b-instruct`.
- En la repetición: 1/1 aprobada.
- Lectura: la prueba depende de la salida de un LLM real. **La causa no está explicada**. Queda como pendiente y no se presenta como corregida.
- El hito no toca `ChatEnVivoRealIT`. Los cambios de `ChatService` se limitan al bloque de guías y al filtro de enlaces, y ese filtro está probado en `GuiasIntegracionTest`.

## 3. Auditoría (`auditor-incidesec`, solo lectura, 2026-11-13)

Resultado inicial: 0 críticos, 3 altos, 6 medios y 8 bajos.

| Hallazgo | Descripción breve | Estado |
|---|---|---|
| A-1 (alto) | Apropiación en modalidad dedicada solo por la verificación | Corregido: exige confirmación del operador |
| A-2 (alto) | Inventario de agentes ajenos expuesto | Corregido: solo se listan los incorporables; del resto, el número |
| A-3 (alto) | Prueba falsificable por proxy o `cluster_uuid` | Corregido en lo posible: confirmación del operador; límite documentado |
| M-1 | Prueba sin permiso de lectura | Corregido |
| M-2 | Revelar `CONFLICTO` al cliente | Corregido: se informa `DEDICADA_SIN_CONFIRMAR` |
| M-5 | Bloqueo de instancia al aprobar | Corregido |
| M-6 | Índice fuera de `wazuh-alerts-*` | Corregido |
| M-3 | Fuente desactivada sigue contando como acceso demostrado | Aceptado (falla cerrada) |
| M-4 | Aprobar sin endpoint no exige asignación | Aceptado: el sondeo es la barrera definitiva (decisión A1) |
| B-1, B-2 | Parámetros de `/agents`; código cerrado | Corregidos |
| B-3 | Filtro de enlaces | Parcial: sin distinción de mayúsculas y `//host` corregidos; un dominio sin esquema no se filtra, pero la interfaz nunca lo convierte en enlace (aceptado) |
| B-4 | Título remoto como texto | Aceptado: ya delimitado |
| B-5 | `verificacion` visible con `FUENTES_LEER` | Aceptado: identificadores internos, no secretos |
| B-6, B-7 | Textos i18n; V7 | Corregidos |
| B-8 | Distinguir «sin MX» de «DNS no disponible» | Aceptado; el resultado ya distingue ambos casos |

## 4. Lo que NO se ejecutó

- Wazuh real (VM apagada): contrato de búsqueda, `cluster_uuid` real, DLS por organización, E2E A↔B y Piloto 1.
- Gateway y correo real: VPS, Postfix, Rspamd, TLS, MX real, HOLD y colector con búfer.
- Postman (Newman) contra el servidor. La colección se validó como JSON y con un recorrido de estructura, no con ejecución.
- E2E en navegador (Playwright).
- Ensayo y aplicación de V6+V7. El SQL propuesto no se ha ejecutado en ninguna base.
- `PlataformaBdTemporalIT` (0 casos).

## 5. Discrepancias encontradas y corregidas

| Discrepancia | Corrección |
|---|---|
| El documento fuente decía que el asistente Wazuh tenía 10 pasos; el código tiene 9 (`INDEXER_*` ×4 y `MANAGER_*` ×5; si no hay `managerUrl`, `MANAGER` figura como `OMITIDO`) | Corregido en `CONSOLIDACION_FINAL_ARQUITECTURA_Y_ESQUEMA.md` §0 |
| El documento fuente indicaba que bastaban `cluster_uuid` y la autenticación del Indexer para guardar la prueba; el código además exige `INDEXER_LECTURA` OK y que la instancia coincida con el endpoint (auditoría M-1) | Corregido en §4.1, paso 5 |

## 6. Postman

- Se añadió la carpeta `8o. Asistente de verificacion de fuentes` con 2 peticiones (Wazuh y gateway) y la variable de colección `fuenteCorreoId` (vacía; se rellena a mano).
- La colección pasa de 290 a **292 peticiones**. No se añadió ningún secreto ni valor de credencial.
- Una colección importada antes no contiene estas peticiones: hay que reimportar `backend/postman/IncideSec.postman_collection.json`.
- Estado: preparada, **NO EJECUTADA** con Newman.

## 7. Límites conocidos

- Un servidor propio que responda con el `cluster_uuid` ajeno puede dejar en `CONFLICTO` la instancia de otra organización (denegación, no apropiación).
- Si el operador confirma por error una instancia ajena, la organización la verá completa: la confirmación es una decisión de confianza.
- Con dos organizaciones sobre el mismo Wazuh sin DLS en el Indexer, no hay aislamiento completo en el origen. El aislamiento dentro de IncideSec sí está probado con simulador.
- El sondeo del gateway no tiene latido del colector: un dominio con poco correo se verá `DEGRADADO` (anotado como `shortcut`).

## 8. Próximos pasos

Véase `docs/estado/PLAN_TRABAJO_PENDIENTE.md` §0.CONS. Resumen: aprobación expresa de V6+V7 con ensayo previo; autorizaciones de Azure, NSG, proxy y usuarios de servicio; piloto real; hito de correo real.
