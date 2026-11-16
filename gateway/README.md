# Gateway de correo: adaptador IncideSec (opción A)

Componente que corre **dentro del gateway** (Postfix + Rspamd), no en el servidor de IncideSec. Decisión de arquitectura: `docs/arquitectura/DECISION_GATEWAY_SMTP_A_B_C.md`. Procedimiento de laboratorio: `docs/integraciones/PROCEDIMIENTO_GATEWAY_SMTP_AZURE.md`.

## Qué hace hoy (parte 1 del adaptador)

`adaptador/incidesec_adaptador.py` informa a IncideSec lo que el gateway **ya hizo**, por `POST /api/ingesta/correo` con la clave de la fuente CORREO:

| Orden | Entrada | Produce |
|---|---|---|
| `postfix` | Líneas del registro de Postfix (entrada estándar) | Eventos ENTREGA (`sent`, `deferred`, `bounced`) y FILTRADO con la acción efectiva (`milter-reject`, `milter-hold`, `hold`) |
| `escuchar` | JSON de `metadata_exporter` de Rspamd en `127.0.0.1` | Eventos FILTRADO con puntuación, símbolos, SPF/DKIM/DMARC y la acción **propuesta** |
| `enviar` | Cola en disco | Lotes de hasta 100 eventos, con idempotencia, espera creciente y sin pérdida si IncideSec no responde |

Reglas que cumple: solo metadatos; la acción SMTP nunca se deduce de la propuesta de Rspamd; no inventa códigos SMTP; la clave llega por variable de entorno; solo acepta `https://`.

## Qué no hace

- No decide sobre el correo ni participa en la sesión SMTP: la decisión es de Rspamd (milter) y Postfix.
- No libera ni borra retenidos y no publica políticas (parte 2, pendiente de aprobar D-GW-02).
- No informa los rechazos previos a la cola (`NOQUEUE`), que no tienen identificador.

## Límites conocidos (auditoría del 2026-11-15)

| Límite | Consecuencia | Qué hacer |
|---|---|---|
| **Colisión de identidad (CORREGIDO 2026-11-16, D-GW-04).** La propuesta de Rspamd y la acción efectiva de Postfix son dos eventos FILTRADO del mismo mensaje y suelen caer en el mismo segundo (SMTP-04: `no action` y HOLD) | Antes el segundo se rechazaba con `CONFLICTO_IDENTIDAD`. Ahora `CorreoNormalizador` añade `\|P` a la identidad del FILTRADO sin acción efectiva: ambos se registran, en cualquier orden, y el reintento sigue deduplicando | Sin cambio en el adaptador. Pendiente validar con Postfix y Rspamd reales |
| Identificador de cola reutilizado | Una ENTREGA solo se contrasta con el último FILTRADO de esa cola y destinatario (ventana de 5 min), no con el rechazo de un mensaje antiguo con la misma cola | Probado en `CorreoIngestaIT` |
| Una ENTREGA exige un FILTRADO previo de la misma cola y destinatario | Sin `metadata_exporter` en marcha, las entregas se reintentan una hora y después se apartan (`SIN_FILTRADO_PREVIO`) | Vigilar `rechazados/` |
| Una sola instancia de `enviar` | Dos ejecuciones simultáneas reenviarían los mismos archivos (IncideSec los deduplica) | Lanzarlo solo desde la unidad de systemd, que no se solapa |
| El receptor de `escuchar` no autentica | Cualquier proceso local puede encolar eventos FILTRADO | Gateway en una máquina dedicada, sin usuarios ajenos |
| La cola y `rechazados/` guardan remitente, destinatario y asunto en claro y no se depuran solos | Datos personales en disco; el disco puede llenarse si IncideSec no responde durante días | Directorio `0750` del usuario del servicio; alerta por número de pendientes y depuración periódica de `rechazados/` |
| Reinicio del proceso `postfix` | Se pierden el Message-ID y el remitente recordados de los mensajes en curso (el evento se envía sin ellos) y las líneas escritas mientras estuvo detenido | Aceptado en el laboratorio |

Cada campo se sanea antes de encolar (sin caracteres de control ni de formato, con tope de longitud) para que un remitente no pueda provocar que IncideSec descarte el evento de su propio mensaje.

## Estado

| Parte | Estado |
|---|---|
| Cola, envío, reintentos, idempotencia | PROBADO con pruebas sintéticas |
| Traducción del registro de Postfix y del JSON de Rspamd | PROBADO con muestras sintéticas; **NO VALIDADO** con Postfix ni Rspamd reales |
| Instalación en una VM | NO EJECUTADA |

## Pruebas

```bash
cd gateway/adaptador && python -m unittest -v test_adaptador
```

21 pruebas, sin dependencias (Python 3.11 o superior); la red se limita a `127.0.0.1`. Usa dominios `.invalid` y `.test` y direcciones IP de documentación.
