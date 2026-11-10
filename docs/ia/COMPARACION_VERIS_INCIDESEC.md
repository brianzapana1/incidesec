# Comparacion VERIS (VCDB) vs. taxonomia propuesta de IncideSec

Seccion 3.8 (dataset). Estado: **correspondencias CANDIDATAS, no aprobadas**. Ninguna etiqueta VERIS se convierte automaticamente: `etiqueta` queda vacia en el piloto y las categorias de VERIS viven en `veris_referencia.csv`, un archivo aparte que **no se entrega a quien anota** (para no anclar su juicio). Sirven para elegir muestras, analizar sesgos y, despues del etiquetado humano, comparar y estudiar discrepancias.

VERIS clasifica *eventos de seguridad con perdida de datos* por actor, accion, activo y atributo (lo que ocurrio, vista del analista). IncideSec clasifica *alertas y correos que llegan a una MYPE* (lo que se ve al inicio). Son tareas distintas: esta comparacion es una referencia, no una equivalencia.

## Tabla de correspondencias candidatas
| Etiqueta IncideSec (propuesta) | Categoria/variedad VERIS candidata | Justificacion | Riesgo de desajuste |
|---|---|---|---|
| PHISHING | `action.social` con variedad Phishing (y a veces Pretexting/Spam) | Ambos describen engano por mensaje para obtener credenciales o accion de la victima. | `Social` incluye pretexting telefonico y presencial, que no es correo. El resumen puede nombrar el phishing solo como causa de otro evento. |
| MALWARE | `action.malware` (Ransomware, C2, Spyware/Keylogger, Export data...) | Codigo malicioso en un equipo/servidor. | Muchos casos `Malware` + `Hacking` + `Social` a la vez (ej. ransomware entrado por phishing). |
| ACCESO_NO_AUTORIZADO | `action.hacking` (Use of stolen creds, Brute force, SQLi...), `action.misuse` con Privilege abuse (candidato) | Acceso indebido por fuerza bruta, credenciales robadas o abuso de privilegios. | `Hacking` abarca mucho (SQLi, DDoS, defacement) que no son "acceso" en el sentido de Wazuh. |
| VULNERABILIDAD_CONFIGURACION | `action.error` con Misconfiguration; `action.hacking` Exploit vuln (debil) | IncideSec lo define como hallazgo **sin evidencia de explotacion**. | VERIS casi no tiene "hallazgos sin incidente": cualquier `Exploit vuln` ya implica explotacion. Cobertura esperada muy baja en VCDB. |
| USO_INDEBIDO_DE_DATOS | `action.misuse` (Data mishandling, Unapproved...), `action.error` Misdelivery/Publishing error | Persona legitima que expone o envia datos indebidamente. | Distinguir intencion (Misuse) de error (Error) es de VERIS; IncideSec no los separa. |
| EVENTO_BENIGNO | **Sin correspondencia** | VCDB solo contiene incidentes (`security_incident` casi siempre `Confirmed`). Los falsos positivos y eventos sin riesgo no aparecen. | No se puede estudiar esta clase con VCDB; hace falta otra fuente (sintetica rotulada o real autorizada). |
| DESCONOCIDA (abstencion) | `action.unknown`, resumenes insuficientes o ambiguos | Es la salida cuando el texto no sustenta una categoria. | No equivale a "Unknown" de VERIS: este indica que el analista de VCDB no pudo codificar, no que el texto deba abstenerse. |

## No mapeables
- `action.physical` (robo/perdida de laptops, documentos, irrupcion): 24 de 200 casos del piloto son solo `Physical`. IncideSec trabaja con correo (Postfix/Rspamd) y alertas Wazuh/Defender; no hay categoria. Ejemplos: `VCDB-37509C2A-6998-4C25-9AC7-4858EE0DC463` (laptops robadas), `VCDB-0ef0cb25-ff81-4f87-a853-1692e8d0eb9a` (robo en oficina).
- `action.environmental` (incendio, falla electrica, huracan): 5 casos. Ejemplos: `VCDB-7005b870-53d7-4250-a4d8-4e05dcc2f5a6`, `VCDB-1756b702-6634-4e8a-8ab1-f8a4dc3ea748`.
- Error humano puro de entrega/papel (`Error`: correo o carta al destinatario equivocado) esta en el borde de USO_INDEBIDO_DE_DATOS. Ejemplos: `VCDB-feb863ac-9e7b-4b07-a781-9a56f7941b04`, `VCDB-0C987EFE-031E-4880-BC6C-BB053877835B`.
- Decision pendiente del estudiante/tutor: para lo no mapeable se usa provisionalmente `DESCONOCIDA` con el comentario `FUERA_DE_ALCANCE`, o se crea una clase nueva `FUERA_DE_ALCANCE`. **No se invento la clase.** `TAXONOMIA_PROPUESTA.md` regla 4 dice que `DESCONOCIDA` no es "otras"; por eso esta decision debe tomarse antes de entrenar.

## Incidentes con multiples acciones
VERIS permite varias acciones por incidente; IncideSec pide **una** etiqueta. En el piloto, 24 de 200 casos (estrato `Multiple`) y ademas combinaciones como `Hacking|Social`, `Hacking|Malware`, `Malware|Social` o `Hacking|Malware|Social` (cantidades exactas en `veris_referencia.csv`; ver `GUIA_ETIQUETADO.md` para la regla). Ejemplos:
- `VCDB-0DF5FC98-ADDB-48BF-8104-D20188692336`: correo malicioso -> credenciales -> acceso (Hacking+Malware+Social). Etiqueta por la **primera** accion que el texto permite identificar en la cadena y anotar la cadena en el comentario.
- `VCDB-24567c97-1638-4e9f-82e9-06ccb2fc2d62`: archivo malicioso descargado por un empleado -> ransomware (Malware+Social).

## Registros ambiguos
- Resumenes de noticia donde la causa no se dice (`VCDB-016F24DF-547E-43B0-BBC7-2F44885F8537`, filtracion de documentos; `VCDB-104CE2CF-D39D-41EB-B073-24393FFE9E85`, brecha de datos sin metodo). Candidatos naturales a `DESCONOCIDA`.
- Casos donde VERIS marca una accion que el texto no menciona (el analista uso otra fuente). Se etiqueta solo con el texto (regla 2 de la taxonomia); el desajuste con VERIS es un hallazgo, no un error del anotador.
- Casos vinculados (misma victima/escenario): ver `MANIFIESTO_PROCEDENCIA_VCDB_PILOTO.md`.

## Uso de la comparacion despues del etiquetado humano
1. Congelar etiquetas (kappa + resolucion, `PROTOCOLO_DESACUERDOS.md`).
2. Cruzar etiqueta humana vs. `acciones_veris` y reportar la tabla de coincidencias como **hallazgo descriptivo**; no como precision del modelo.
3. Cualquier mapeo definitivo VERIS -> IncideSec lo decide el estudiante/tutor y se versiona como nueva `version_dataset`.
