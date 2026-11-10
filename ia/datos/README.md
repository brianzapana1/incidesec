# ia/datos

- `ejemplo_sintetico_prueba.csv`: 24 filas escritas a mano, todas con `tipo_ejemplo=SINTETICO_PRUEBA`. **Solo sirve para probar la logica del codigo** (formato, no-fuga, determinismo, abstencion). No es un dataset, no representa incidentes reales, no se usa para entrenar ni evaluar un modelo y NO produce resultados citables. Sin datos personales; dominios `.invalid`.
- Datasets reales o aprobados: colocarlos en `ia/datos/reales/` (ignorado por git). Nunca versionarlos. Requieren autorizacion documentada (`--autorizado-por`) y manifiesto (ver `docs/ia/PROTOCOLO_DATASET_Y_EVALUACION.md`).
- `vcdb_piloto/`: piloto de 200 resumenes PUBLICOS de VCDB (CC BY-SA 4.0), etiquetas vacias. **No versionado** (solo `manifiesto_vcdb_piloto.json`); se regenera con `python -m incidesec_ia.vcdb_piloto` (ver `docs/ia/MANIFIESTO_PROCEDENCIA_VCDB_PILOTO.md`).
- `plantilla_anotaciones.csv`: cabecera para el registro de dos evaluadores (`id,evaluador,etiqueta,confianza,comentario,fecha`); las anotaciones reales (`anotaciones_*.csv`) no se versionan.
- Los modelos entrenados (`*.joblib`) tampoco se versionan; se identifican por el hash SHA-256 de su manifiesto.
