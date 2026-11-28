# Guía de etiquetado de correo (LEGITIMO / SPAM / PHISHING)

Para IA 1 (TF-IDF + LinearSVC) del módulo de correo. No es la guía del piloto VCDB de incidentes (`GUIA_ETIQUETADO.md`). Fecha: 2026-11-28.

## Reglas
1. Una etiqueta por mensaje, según **el texto del mensaje** (no según lo que sepas del remitente fuera del texto).
2. `LEGITIMO`: comunicación esperable de trabajo (pedidos, facturas reales, cotizaciones, soporte, administración, avisos internos), aunque tenga enlaces o adjuntos normales.
3. `SPAM`: publicidad o correo masivo no solicitado **sin** intento de engañar sobre una cuenta, un pago o una identidad.
4. `PHISHING`: intenta engañar para obtener credenciales, datos o pagos (suplantación de banco, empresa o persona; urgencia; enlaces que piden iniciar sesión; facturas o entregas falsas).
5. Un mensaje legítimo que parece sospechoso (alerta de seguridad real, factura inesperada) se etiqueta por su **contenido y señales dentro del texto**; si no se puede decidir, es **dudoso** (no se fuerza).
6. Idioma: se etiqueta igual en español e inglés. El idioma lo trae el corpus; no se corrige ni se traduce el texto.

## Dudosos y sin etiqueta
- Un mensaje dudoso o sin etiqueta **se excluye** del dataset hasta que una persona lo revise y lo apruebe (`aprobaciones.csv`: `id_ejemplo, etiqueta_final, revisor`). No se rellena para completar cupos.
- Cuando la etiqueta venga de un asistente, el dataset lo dice en `procedencia` (`ETIQUETA_ASISTIDA_SIN_REVISION_HUMANA`) hasta que una persona la apruebe.

## Dos caminos (no se mezclan ni se simulan)
- **Dos revisores independientes** (`ia/datos/propio/hojas_revisores.py` + `unir_etiquetas_humanas.py`): cada uno recibe solo su hoja, kappa ≥ 0,6, arbitraje de desacuerdos. Es el único camino que puede sustentar la validación de un modelo.
- **Etiquetado asistido con revisión humana opcional** (`ia/datos/propio/preparar_dataset_asistido.py`): dataset **experimental**; sin kappa, sin dos revisores, `apto_para_validar_un_modelo = false`. No se duplican etiquetas para fingir un segundo revisor.
