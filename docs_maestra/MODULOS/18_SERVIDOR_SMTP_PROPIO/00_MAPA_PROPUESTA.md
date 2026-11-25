# 18_SERVIDOR_SMTP_PROPIO — Mapa de la propuesta

> **Actualización del 2026-11-20: F1 IMPLEMENTADO y PROBADO EN WINDOWS** (receptor local en `smtp/`, sin persistencia, que responde 451 a todo DATA válido). **No validado en Ubuntu.** Detalle en `10_IMPLEMENTACION_F1.md`. El resto del bloque sigue siendo propuesta.
>
> **Actualización del 2026-11-25: F2, F3 y F4 IMPLEMENTADOS y PROBADOS EN WINDOWS** (`13`, `14` y `15`); **PENDIENTES DE VALIDACIÓN UBUNTU** (`16`). F5 a F9 siguen siendo propuesta.
>
> **ESTADO ANTERIOR: DISEÑO / PROPUESTA — NO IMPLEMENTADO.** El 18 es una **categoría documental adicional**, no un módulo del backend ni un componente existente. No hay código, servicio ni configuración. Ubuntu no está instalado en la laptop (2026-11-19).

## 1. Qué es este bloque

Estudia un servidor de correo **desarrollado por el proyecto** para la laptop Ubuntu (entorno B). Sustituiría, **si se aprueba y se valida**, las funciones que hoy cumplen Postfix y Rspamd en el gateway de Azure (entorno A).
- **En la arquitectura objetivo no están** Postfix ni Rspamd.
- **Sin decidir:** Dovecot, el lenguaje, las bibliotecas, la cola y la entrega.

Documento rector: `../../ARQUITECTURA/02_SERVIDOR_CORREO_PROPIO_UBUNTU.md`, con los fundamentos, la viabilidad y la arquitectura candidata. Este bloque no lo repite; lo desarrolla.

## 2. Qué NO es

- No es el gateway existente: está documentado en `../14_GATEWAY_SMTP_LINUX/`.
- No es evidencia de que nada funcione.
- No convierte el backend en microservicios. IncideSec sigue siendo un monolito modular, y el servidor sería un sistema externo, como hoy el adaptador.
- No autoriza instalar software, cambiar DNS ni MX ni tocar Azure o Cloudflare.

## 3. Documentos

| Documento | Contenido |
|---|---|
| `01_REQUISITOS_Y_ALCANCE.md` | Requisitos funcionales y no funcionales; los cuatro niveles (laboratorio, demostración, recepción externa, producción) y los criterios para pasar de uno a otro |
| `02_ALTERNATIVAS_ARQUITECTONICAS.md` | Lenguaje, bibliotecas frente a implementación manual, cola, entrega y buzones (Dovecot y alternativas), integración y aislamiento, cada una con ventajas, desventajas, riesgos y pruebas |
| `03_FLUJOS_COMPLETOS.md` | **Documento central de conexiones** del bloque: recorrido propuesto de un mensaje, con los mensajes SMTP, las llamadas internas, el SQL y el HTTP diferenciados |
| `04_PROTOCOLOS_Y_SEGURIDAD.md` | RFC aplicables (obligatorio u opcional), límites normativos, persistencia, idempotencia, recuperación y controles de seguridad |
| `05_PLAN_IMPLEMENTACION_Y_VALIDACION.md` | Fases, escenarios de prueba con la evidencia exigida, criterios de salida |
| `06_PREGUNTAS_DE_DEFENSA.md` | Preguntas del panel con respuestas honestas |
| `07_PROPUESTA_DECISIONES_DP_SMTP.md` | Recomendación fundada para DP-SMTP-01 a 09, con versiones y licencias verificadas (**pendiente de aprobación**) |
| `08_FASE_F0_Y_PRIMER_HITO.md` | Preparación F0 en Ubuntu y primer hito ejecutable F1 (tabla de la máquina de estados, pruebas, evidencia, criterios) |
| `10_IMPLEMENTACION_F1.md` | **Implementado (F1):** estado por pieza, arquitectura real, inventario, dependencias, limitaciones, procedimiento en Ubuntu y requisitos de F2 |
| `12_APAGADO_Y_REGISTRO_F1.md` | **Revisión del F1 implementado (2026-11-25):** *shutdown hook*, SIGINT y SIGTERM, cierre de sockets y sesiones, carrera con `java.util.logging`, qué prueba `ss`; confirmado frente a hipótesis |
| `11_ESTRATEGIA_DESPLIEGUE_UBUNTU_AZURE.md` | **PROPUESTA, no implementada:** laboratorio Ubuntu frente a recepción pública en Azure, alternativas (Java en Azure, túnel, mantener Postfix), `mayecy.com`, amenazas por fase, migración y reversión, Maildir frente a Dovecot (F6) |
| `13_IMPLEMENTACION_F2_COLA_DURABLE.md` | **Implementado (F2, 2026-11-25, `730c414`): IMPLEMENTADO y PROBADO EN WINDOWS; PENDIENTE DE VALIDACIÓN UBUNTU.** Cola durable en archivos: estado por pieza, diseño, orden de compromiso y punto de aceptación, `fsync` en Windows frente a ext4, recuperación, cuotas, concurrencia, garantías SMTP, apagado, seguridad, ajustes respecto a DP-SMTP-03, diagramas, las 31 pruebas de F2 y defensa |
| `14_IMPLEMENTACION_F3_ABUSO.md` | **Implementado (F3, 2026-11-25, `2081c45`): IMPLEMENTADO y PROBADO EN WINDOWS; PENDIENTE DE VALIDACIÓN UBUNTU.** Tabla de amenazas y controles (nuevos y existentes) con su código SMTP, lo no implementado (tasa de conexiones), hallazgos, 4 diagramas, las 12 pruebas `F3-*` y defensa |
| `15_IMPLEMENTACION_F4_ANALISIS_Y_POLITICAS.md` | **Implementado (F4, 2026-11-25, `c7b27fc`): IMPLEMENTADO y PROBADO EN WINDOWS; PENDIENTE DE VALIDACIÓN UBUNTU.** Análisis local (cabeceras, MIME, adjuntos y enlaces), indicadores y pesos, motor de políticas con esquema cerrado, D-SMTP-F4-01 (decidir antes del `250`), decisión frente a entrega, compatibilidad con IncideSec para F5, 6 diagramas, las 21 pruebas `F4-*`, los 9 escenarios con el JAR, hallazgos y defensa |
| `16_VALIDACION_UBUNTU_F2_F4.md` | **Guía para el estudiante (PENDIENTE DE VALIDACIÓN UBUNTU):** orden exacto, ficha de cada comando de `smtp/scripts/validar-f2-f4-ubuntu.sh`, riesgos del guion, evidencias esperadas y criterios UB-F2, UB-F3 y UB-F4 |
| `06_INDICE_METODOS_Y_COBERTURA.md` | Índice de los 19 tipos y los 50 métodos de F1 tras `6a1b793` (100 % con A–J); desde F2 (`730c414`), 31 tipos y 112 métodos; desde F3 (`2081c45`), 31 y 117; desde F4 (`c7b27fc`), 45 tipos y 175 métodos, verificados con `javap -p` (100 % documental con A–J; la cobertura de pruebas no se ha medido) |
| `ARCHIVOS/01` a `06` | Explicación por archivo y método (A–J) y pruebas ejecutadas |
| `ARCHIVOS/07_COLA.md` | **F2:** A–J de cada tipo, constructor y método de `cola/` (`IdCola`, `EstadoMensaje`, `SistemaArchivos`, `Metadatos`, `ColaDurable` y `BorradorDurable`); **F4:** `Clasificacion`, `Clasificador`, el segundo `abrir` y los cambios de `EstadoMensaje`, `Metadatos` y `confirmar` |
| `ARCHIVOS/08_ANALISIS.md` | **F4:** A–J de cada tipo, constructor y método de `analisis/` (`Indicador`, `Analisis` y `AnalizadorMensaje`) |
| `ARCHIVOS/09_POLITICAS.md` | **F4:** A–J de cada tipo, constructor y método de `politicas/` (`Accion`, `Politica` y `ClasificadorPoliticas`) |
| `09_COMPATIBILIDAD_CONTRATOS_INCIDESEC.md` | Contratos reutilizables, dependencias de Postfix y Rspamd y evolución compatible E0 a E3 |

## 4. Mapa de la propuesta

```mermaid
flowchart TB
  subgraph EXT["Internet o red de laboratorio"]
    R[MTA remitente o cliente de prueba]
  end
  subgraph LAP["Laptop Ubuntu, entorno B (PROPUESTA)"]
    direction TB
    D["daemon incidesec-smtp (un proceso modular)"]
    D --- C1[sesión SMTP]
    D --- C2[análisis y políticas]
    D --- C3[(cola)]
    D --- C4[entrega]
    D --- C5[integración]
    MB["buzón: opción por decidir"]
  end
  subgraph INC["IncideSec (monolito modular, existente)"]
    API["/api/ingesta/correo/**"]
    DB[(PostgreSQL)]
  end
  R -- "SMTP (TCP 25 o puerto de laboratorio)" --> C1
  C4 --> MB
  C5 -- HTTPS --> API --> DB
```

## 5. Estado de cada pieza

| Pieza | Estado |
|---|---|
| Análisis de viabilidad | Documentado (este bloque y `ARQUITECTURA/02`) |
| Arquitectura candidata | Documentada, **no aprobada** |
| Decisiones DP-SMTP-01 a 09 | **Pendientes del estudiante**. Recomendación en `07` (2026-11-19). |
| Código | **F1 en `smtp/`** (12 archivos, 960 líneas; sin confirmar en Git). F2 a F9 no existen. **Actualizado el 2026-11-25:** F1 a F4 **implementados y probados en Windows** en `smtp/` (`730c414` F2 cola durable, `2081c45` F3 controles de abuso, `c7b27fc` F4 análisis y políticas; 23 archivos de `main`). F5 a F9 no existen |
| Pruebas | F1: 56 ejecutadas en **Windows**, 56 correctas (2026-11-20). En Ubuntu, **no ejecutadas**. F2 a F9: diseñadas (`05`). **Actualizado el 2026-11-25:** F1 en Ubuntu, 68/68 **declaradas** por el estudiante (UB-F1-01); hasta F4, 132 registradas y 131 correctas en Windows (1 OMITIDA, `F2-RUT-01`). F2 a F4 **PENDIENTES DE VALIDACIÓN UBUNTU** (`16_VALIDACION_UBUNTU_F2_F4.md`) |
| Ubuntu en la laptop | 24.04.5 LTS instalado **según el estudiante**; JDK 21 y Maven declarados, con las versiones pendientes de su salida (OP-003) |

## 6. Regla de sincronización

Cuando empiece la implementación, `/doc-sync-incidesec` añadirá aquí `06_INDICE_METODOS_Y_COBERTURA.md` y `ARCHIVOS/`, como en el resto de bloques. El estado de cada documento cambiará de «PROPUESTA» a «IMPLEMENTADO» o «VALIDADO» **solo** con evidencia citada. Las secciones de diseño que queden descartadas se marcan como `DESCARTADO (fecha, decisión)` y no se borran.
