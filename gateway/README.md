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

Sin red ni dependencias (Python 3.11 o superior). Usa dominios `.invalid` y `.test` y direcciones IP de documentación.
