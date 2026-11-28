# Guia de etiquetado del piloto VCDB (dos evaluadores independientes)

> **Alcance (2026-11-28):** esta guía es la del piloto **VCDB de INCIDENTES** (taxonomía de incidentes, texto en inglés). **NO** sirve para etiquetar correo LEGITIMO/SPAM/PHISHING: para eso use `GUIA_ETIQUETADO_CORREO.md`.

Secciones 3.8 y 3.6. Taxonomia: **propuesta** (`TAXONOMIA_PROPUESTA.md`). Los ids de ejemplo son reales del piloto (`ia/datos/vcdb_piloto/vcdb_piloto.csv`); son ejemplos orientativos, **no etiquetas aprobadas**: el estudiante debe confirmarlos. Cada evaluador etiqueta solo con la columna `texto`, **sin ver** `veris_referencia.csv`, sin consultar al otro evaluador y sin buscar el incidente en internet.

## Reglas generales
1. Una etiqueta por caso, la mas especifica que **el texto** sustente (no lo que paso despues ni lo que sabes del caso).
2. Si dos etiquetas son igual de plausibles y el texto no permite decidir: `DESCONOCIDA`. No es "otras" (ver tratamiento de fuera de alcance mas abajo).
3. `confianza`: `ALTA` (el texto lo dice explicitamente), `MEDIA` (se infiere con una frase), `BAJA` (suposicion). `comentario`: una frase con la frase del texto que justifica; obligatorio si `confianza=BAJA`, si hay varias acciones o si usas `DESCONOCIDA`.
4. No traducir ni corregir el texto. El idioma es ingles; si no se entiende una frase, anotarlo en `comentario`.
5. Registrar cada anotacion en el CSV `id,evaluador,etiqueta,confianza,comentario,fecha` (plantilla `ia/datos/plantilla_anotaciones.csv`; copiar a `ia/datos/anotaciones_<evaluador>.csv`, ignorado por git). Una fila por (caso, evaluador). `fecha` ISO `AAAA-MM-DD`.

## Por categoria
| Etiqueta | Marcala cuando el texto dice... | Ejemplo del piloto | No la uses si... |
|---|---|---|---|
| PHISHING | Un mensaje enganoso (correo, enlace, adjunto) para obtener credenciales, pagos o datos. | `VCDB-7f2db7b6-b3b7-4779-8ffd-33f870a7a568` ("hackers used phishing techniques to break into the email system"); `VCDB-3862DD36-B118-4946-821E-17AF12130E61` | El phishing es solo contexto de una recomendacion y el evento descrito es otro. |
| MALWARE | Codigo malicioso: ransomware, virus, spyware, instalacion en el sistema de pagos. | `VCDB-0CE4D1F7-FB16-43CE-8FE8-2D50B6C9C63C` (ransomware "crypto locker"); `VCDB-ed4018b6-4926-485d-8707-2f0c7e174d31` | Solo se dice "ciberataque" sin mencionar codigo malicioso. |
| ACCESO_NO_AUTORIZADO | Alguien accede a sistemas, cuentas o registros sin permiso (hackeo, credenciales robadas, ex-empleado que accede). | `VCDB-bc38a96d-b721-48f0-8cbd-edca7eb0ca51` (acceso indebido a datos de pacientes); `VCDB-34AD1419-31BD-4BA7-A37A-473AA663F532` (ex-empleado accede a registros) | El acceso fue legitimo y el dato se envio/divulgo despues (USO_INDEBIDO_DE_DATOS). |
| VULNERABILIDAD_CONFIGURACION | Debilidad o configuracion insegura **sin** evidencia de explotacion. | (Probablemente ninguno en el piloto; VCDB describe incidentes, no hallazgos.) | Hubo explotacion o perdida de datos: eso es otro tipo. |
| USO_INDEBIDO_DE_DATOS | Una persona o proceso legitimo envia, publica, copia o usa datos indebidamente (por error o a proposito). | `VCDB-feb863ac-9e7b-4b07-a781-9a56f7941b04` (formularios enviados a empleados equivocados); `VCDB-12E745DE-AC54-4DE0-9D67-5D5D16616B3A` (empleado usa la base para fraude); `VCDB-56206A9B-9CC4-4534-A428-06BD67A01576` | La causa es un atacante externo (ACCESO_NO_AUTORIZADO/MALWARE). |
| EVENTO_BENIGNO | Revisado y sin riesgo. **VCDB casi no lo contiene** (solo incidentes). | Ninguno esperado; si aparece, justificalo. | Nunca por "poco grave". |
| DESCONOCIDA | El texto no sustenta ninguna categoria o hay empate real. | `VCDB-016F24DF-547E-43B0-BBC7-2F44885F8537` (filtracion de documentos, sin metodo); `VCDB-104CE2CF-D39D-41EB-B073-24393FFE9E85` (brecha sin causa) | Hay una frase que decide: busca primero esa frase. |

## Fuera de alcance de IncideSec (robo fisico, incendio, huracan)
Aun sin decision del estudiante/tutor. Provisional: etiquetar `DESCONOCIDA` y escribir `FUERA_DE_ALCANCE` en `comentario`, asi se puede contar despues sin haber inventado una clase. Ejemplos: `VCDB-37509C2A-6998-4C25-9AC7-4858EE0DC463` (laptops robadas), `VCDB-0ef0cb25-ff81-4f87-a853-1692e8d0eb9a` (robo en oficina), `VCDB-7005b870-53d7-4250-a4d8-4e05dcc2f5a6` (incendio), `VCDB-1756b702-6634-4e8a-8ab1-f8a4dc3ea748` (huracan).

## Casos con varias acciones
Una sola etiqueta: la del **vector de entrada que el texto menciona primero en la cadena** (correo -> descarga -> ransomware se etiqueta PHISHING si el texto enfatiza el correo, MALWARE si enfatiza el codigo; si el texto enfatiza ambos por igual, ver paso 2). Pasos: (1) identificar las acciones citadas en el texto; (2) si hay empate real, `DESCONOCIDA` con `confianza=BAJA`; (3) en `comentario` escribir la cadena, p. ej. `phishing -> malware`. Ejemplos: `VCDB-0DF5FC98-ADDB-48BF-8104-D20188692336` (correo malicioso -> credenciales -> acceso), `VCDB-24567c97-1638-4e9f-82e9-06ccb2fc2d62` (archivo descargado -> ransomware), `VCDB-C4B41244-7B89-4829-B16F-A362CD791445` (phishing de credenciales -> control de computadoras). Las dos etiquetas plausibles se registran en `comentario` para analisis posterior; el protocolo de desacuerdos decide la final.

## Casos ambiguos o mal formados
- Texto que cuenta una demanda o una multa en vez del incidente (`VCDB-016F24DF-547E-43B0-BBC7-2F44885F8537`): `DESCONOCIDA` salvo que el texto de igual modo diga como ocurrio.
- Resumen con texto cortado o ruido: `DESCONOCIDA`, comentario `TEXTO_INSUFICIENTE`.
- Casos vinculados (mismo grupo de escenario, p. ej. los 22 del Department of Veterans Affairs): etiquetar cada uno **por su texto**, sin copiar la etiqueta del vecino.

## Antes de empezar
Calibracion opcional: ambos evaluadores etiquetan juntos 5 casos fuera de la muestra (no los de arriba) para alinear criterios, y se anota que se hizo. Luego etiquetan por separado los 200 casos (o una muestra aleatoria de al menos 50 para el calculo de kappa y el resto a un evaluador, decision del estudiante registrada).
