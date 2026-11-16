# Notificaciones internas: implementación y pruebas

Fecha: 2026-11-14; actualizada el 2026-11-15 (sesión 2) · Estado: **IMPLEMENTADO y PROBADO de forma automatizada; NO VALIDADO** (sin prueba en navegador; el correo de avisos sin envío real). Cambios **sin commit**.

La guía técnica completa (archivos, métodos, flujo, tabla, configuración, seguridad, Postman y defensa) está en `docs/arquitectura/GUIA_COMPLETA_MODULO_NOTIFICACIONES.md`. Este documento solo resume el estado.

## Estado

- **Implementado:** campana con contador en la cabecera, página `/notificaciones`, API `GET /api/notificaciones`, `GET /api/notificaciones/conteo`, `POST /api/notificaciones/{id}/leer` y `POST /api/notificaciones/leer-todas`; regla `SENAL_RELEVANTE` (apagada por defecto).
- **Implementado y apagado por defecto (2026-11-15):** aviso urgente por correo (`CorreoAvisos`), cola sobre la misma tabla con canal `EMAIL`, con reintentos y revalidación al enviar. Encendido con `INCIDESEC_NOTIFICACIONES_CORREO=true`. Requiere el planificador (`incidesec.planificador.habilitado`, encendido por defecto).
- **Sin cambio de esquema.** Usa la tabla `notificaciones` de V1 (`canal = 'IN_APP'`; `PENDIENTE` = sin leer; `ENVIADA` = leída).
- **No implementado:** preferencias de correo por usuario, avisos de riesgo, asignación o estado, preincidentes.

## Pruebas (2026-11-14, base `Incidesec_test`)

| Prueba | Resultado |
|---|---|
| `NotificacionesIT` | 4/4 (2026-11-15; dentro de `verify -Pintegracion` 416/416). 3/3 el 2026-11-14, dentro de 417/417 |
| `PlanificadorTest` | 1/1 (2026-11-15; dentro de `mvn test` 368/368) |
| `ChatIT`, aviso sin leer en Nexo y avisos dentro de Nexo | incluido en 41/41 (2026-11-15) |
| `notificaciones.test.tsx` | 5 casos (dentro de Vitest 324/324) |

Detalle: `docs/pruebas/2026-11-15/INFORME_SESION_2_CORREO_PLANIFICADOR.md` (sesión 2) y `docs/pruebas/2026-11-14/INFORME_HITO_NEXO_NOTIFICACIONES.md` (sesión 1).

## Pendientes

1. Prueba manual en navegador: campana, página y marcar como leída (NO EJECUTADA).
2. Reimportar la colección Postman (311 peticiones) y ejecutar la carpeta `8q` (NO EJECUTADA).
2b. Prueba de correo con Mailpit en `lab` (captura local; requiere autorización). `MailpitRealIT` NO EJECUTADO. Envío real NO EJECUTADO.
3. Aprobar o rechazar el umbral 10 de `wazuh-nivel-minimo` (D-NOT-02) y el uso de `estado` para «leída» (D-NOT-01, o H-06).
4. Resuelto en código: los destinatarios necesitan `SENALES_REVISAR` y `SENALES_LEER` (guía §9).
5. [CERRADO 2026-11-15] El despachador de correo filtra `canal = 'EMAIL'` (B4).
6. [HECHO 2026-11-15, por consulta] `NotificacionesIT` no dejó avisos fuera de organizaciones `it-*`.
7. Commit: decisión del usuario.
