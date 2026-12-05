# Escenario 3 — Demostración web académica

Para que panelista, tutor y relatora vean IncideSec sin instalar nada: **GitHub** (código), **PostgreSQL DEMO en Neon**, **backend en Render**, **frontend en un hosting por definir**. Mismo código y repositorio que los otros escenarios.

**Estado: preparado, NO desplegado.** No se ha creado ningún servicio, cuenta ni costo; el despliegue se coordina antes con el propietario. Preparaciones existentes (se conservan): `render.yaml`, `Dockerfile`, `DESPLIEGUE_CLOUD.md`, `deploy/cloud/` (`sembrar_demo.py`, `neon/cargar_modelo_riesgo_demo.sql`, empaquetado del modelo de IA1).

## Qué incluye y qué no (sin fingir)
| Sí (si se despliega) | No |
|---|---|
| Inicio de sesión, roles y permisos, auditoría | **Recepción de correo / gateway SMTP** (no hay servidor de correo en esta modalidad) |
| Incidentes, evidencias (temporales), riesgos y matriz 5×5 en **Riesgos**, informes | **Wazuh** (no hay Manager/Indexer ni alertas reales) |
| TOTP (no usa correo) | OTP, avisos y recuperación **por correo** (Render Free bloquea el SMTP saliente) |
| Datos **DEMO** identificados `[DEMO]` y aislados | Datos reales o de otras organizaciones |
| IA1 y Nexo: **por definir** (IA1 puede ir como segundo servicio; Nexo/Ollama no corre en Render Free) | Cualquier clasificación presentada como validada: los modelos son BORRADOR |

Las pantallas de **Conexiones**, **Correo retenido** y **Señales** mostrarán que no hay fuentes conectadas; no se simulan alertas ni correos externos.

## Limitaciones de plan gratuito (consultadas el 2026-11-30; verifique antes de depender de ellas)
Render Free se duerme a los 15 min (≈1 min en despertar), sin disco persistente; Neon Free suspende el cómputo a los 5 min. La primera visita es lenta. Detalle: `../../DESPLIEGUE_CLOUD.md`.

## Pasos pendientes (requieren autorización del propietario; no se ejecutan solos)
1. Crear el proyecto Neon y aplicar el esquema congelado; 2. crear el servicio en Render con `render.yaml`; 3. elegir hosting del frontend; 4. `deploy/cloud/sembrar_demo.py` (datos DEMO) y, opcional, `deploy/cloud/neon/cargar_modelo_riesgo_demo.sql`; 5. entregar credenciales de evaluador por un canal privado. Guía para evaluadores: [`GUIA_EVALUADORES.md`](GUIA_EVALUADORES.md).
