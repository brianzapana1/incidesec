# Servicio de IA (FastAPI + TF-IDF/LinearSVC) para Render. Contexto de build: ./ia. SOLO inferencia: el modelo NO va en la imagen; se descarga al arrancar
# (servicio/arranque_cloud.py) y se acepta solo si su SHA-256 coincide con INCIDESEC_IA_ARTEFACTO_SHA256.
FROM python:3.12-slim
ENV PYTHONDONTWRITEBYTECODE=1 PYTHONUNBUFFERED=1 PIP_NO_CACHE_DIR=1 OMP_NUM_THREADS=1 OPENBLAS_NUM_THREADS=1
WORKDIR /app
COPY requirements.txt requirements-cloud.txt ./
RUN pip install -r requirements-cloud.txt
COPY incidesec_ia ./incidesec_ia
COPY servicio ./servicio
RUN useradd --system --uid 10001 ia && mkdir -p /tmp/incidesec-modelos && chown ia /tmp/incidesec-modelos
USER ia
EXPOSE 10000
CMD ["python", "-m", "servicio.arranque_cloud"]
