# ia/datos

- `ejemplo_sintetico_prueba.csv`: 24 filas escritas a mano, todas con `tipo_ejemplo=SINTETICO_PRUEBA`. **Solo sirve para probar la logica del codigo** (formato, no-fuga, determinismo, abstencion). No es un dataset, no representa incidentes reales, no se usa para entrenar ni evaluar un modelo y NO produce resultados citables. Sin datos personales; dominios `.invalid`.
- Datasets reales o aprobados: colocarlos en `ia/datos/reales/` (ignorado por git). Nunca versionarlos. Requieren autorizacion documentada (`--autorizado-por`) y manifiesto (ver `docs/ia/PROTOCOLO_DATASET_Y_EVALUACION.md`).
- Los modelos entrenados (`*.joblib`) tampoco se versionan; se identifican por el hash SHA-256 de su manifiesto.
