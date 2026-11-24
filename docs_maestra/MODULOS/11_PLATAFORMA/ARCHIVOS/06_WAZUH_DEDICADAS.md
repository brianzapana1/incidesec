# 11_PLATAFORMA — `PlataformaWazuhService`: instalaciones Wazuh dedicadas

> Código: `servicio/PlataformaWazuhService.java` (120 líneas, 7 métodos). Verificado el 2026-11-24. La semántica de las fuentes Wazuh (verificación de acceso, modalidad `DEDICADA` o `COMPARTIDA`, `AsignacionesWazuh`) pertenece a `integraciones` y no se repite aquí.

## 0. La clase (líneas 24–44)

- **A.** `public class PlataformaWazuhService`. Campos:
  - un `JsonMapper` estático (Jackson 3, paquete `tools.jackson`);
  - `fuentes` (`integraciones.FuenteRepositorio`);
  - `repo`;
  - `tx`.

  Constructor (40–44): trivial.
- **B.** Que el SUPERADMIN **confirme** que una instalación Wazuh («instancia» = `host:puerto` más `cluster_uuid`) pertenece **en exclusiva** a una organización, o retire esa confirmación. Esto reemplaza la edición manual de la variable `INCIDESEC_WAZUH_ASIGNACIONES` con `=*` por empresa (Javadoc, 6A, 2026-11-13).
- **Por qué existe:** una instalación Wazuh **compartida** entre empresas no puede entregar todas sus alertas a una sola. La exclusividad la decide una persona con visión global, nunca una organización sobre sí misma.
- **H. Lo que ve el SUPERADMIN:** solo metadatos técnicos de la fuente (organización, instancia, `cluster_uuid` y fecha de verificación). **Nunca** incidentes, señales, credenciales ni secretos.

## 1. `public List<Dedicada> dedicadas()` (líneas 46–48)

Trivial: `fuentes.dedicadasVerificadas(200)`, con un máximo de 200 filas.

## 2. `public void confirmar(Admin actor, UUID fuenteId, String instancia, String clusterUuid)` (líneas 50–78)

- **B.** Confirmar **exactamente** la instancia y el cluster que el SUPERADMIN vio en la lista.
- **D.** Dentro de `tx.executeWithoutResult`:
  1. Si `instancia` o `clusterUuid` son `null`, `400 PARAMETRO_INVALIDO`. Es redundante con `@NotBlank`, pero protege llamadas desde fuera del controlador.
  2. `fuentes.bloquearInstancia(instancia)`: bloqueo *advisory* por instancia, el mismo orden que la verificación y la aprobación de fuentes en `integraciones`.
  3. `fuentes.bloquearGlobal(fuenteId)`: la fila de la fuente bloqueada, de **cualquier** organización. Si no existe, `404`.
  4. `cfg = cfg(fila)` (JSON de configuración) y `v = cfg.verificacion`.
  5. Si **alguna** de estas condiciones falla, `409 PRUEBA_CAMBIADA` («actualice la lista»):
     - el tipo es `WAZUH`;
     - la modalidad es `DEDICADA`;
     - `v.instancia == instancia` y `v.clusterUuid == clusterUuid`;
     - `AsignacionesWazuh.instancia(endpointPublico) == instancia`.
  6. `otras` = las organizaciones verificadas **o** confirmadas para esa instancia y ese cluster, menos la propia. Si hay alguna, `409 INSTANCIA_COMPARTIDA`.
  7. Escribe `cfg.confirmacion = {instancia, clusterUuid, confirmadaPor, confirmadaAt}`.
  8. `fuentes.fijarConfiguracion(org, fuenteId, json)` y el evento `WAZUH_DEDICADA_CONFIRMADA` con `detalle(…)`.
- **F.** `204`. Un fallo revierte la transacción.
- **H.**
  - **Sin transferencias silenciosas:** si otra organización demostró acceso a la instancia o la tiene confirmada, hay que retirar primero la suya.
  - El `409 PRUEBA_CAMBIADA` evita confirmar sobre datos que el SUPERADMIN no vio (condición de carrera entre ver la lista y confirmar).
  - Los dos bloqueos, en orden fijo, evitan los interbloqueos con `integraciones`.
- **I.** Sin una prueba propia en el paquete `plataforma`. Las reglas de asignación tienen pruebas en `integraciones` (no revisadas en esta tarea).

## 3. `public void retirar(Admin actor, UUID fuenteId)` (líneas 80–89)

- **D.** Dentro de la transacción:
  1. `bloquearGlobal(fuenteId)`, o `404`.
  2. Quita `confirmacion` del JSON. Si no existía, `404 Confirmacion`.
  3. `fijarConfiguracion` y el evento `WAZUH_DEDICADA_RETIRADA`, con la instancia y el cluster retirados.
- **H.** **No** borra la verificación: la organización conserva su prueba de acceso, y la instancia vuelve a figurar como compartida si otra también la demostró.

## 4. `public void descartarAcceso(Admin actor, UUID fuenteId)` (líneas 91–106)

- **D.** Dentro de la transacción:
  1. `bloquearGlobal`, o `404`.
  2. Si la fuente está **activa**, `409 FUENTE_ACTIVA`: la organización debe desactivarla antes.
  3. Quita `verificacion`. Si no había, `404`.
  4. `fijarConfiguracion` y el evento `WAZUH_ACCESO_DESCARTADO`.
- **H.** Es la **única** forma de que una prueba de acceso antigua deje de contar (6B): desactivar la fuente no la borra. Exigir una fuente inactiva impide que el SUPERADMIN interrumpa una integración en uso.

## 5. Auxiliares

| Método (líneas) | Qué hace |
|---|---|
| `private static ObjectNode cfg(Fila f)` (108–111) | Interpreta `configuracion` (o `{}`). Si no es un objeto, devuelve uno vacío |
| `private static String detalle(UUID fuente, String instancia, String cluster)` (113–119) | JSON con `fuenteId`, `instancia` y `clusterUuid`, generado por Jackson (escapado correcto) para `eventos_plataforma.detalle` |

- **J.** «¿El SUPERADMIN puede leer las credenciales de Wazuh de una empresa?» No por este servicio: solo lee y modifica el JSON de `configuracion` de la fuente, con las claves `verificacion`, `confirmacion` y `modalidad`. Las credenciales viven cifradas en `credenciales_fuente` (V4), que este servicio no toca. Que `configuracion` nunca contenga secretos lo garantiza la validación de `integraciones`; queda POR_VERIFICAR en el bloque de Integraciones.
