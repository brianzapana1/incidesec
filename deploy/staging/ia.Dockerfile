# Servicio auxiliar de IA (contrato v1). Escucha SOLO en 127.0.0.1 (comparte red con el backend). Sin modelo = clasificacion NO DISPONIBLE.
FROM python:3.12-slim
RUN useradd --system --uid 10002 ia
WORKDIR /ia
COPY ia/requirements.txt ia/requirements-dev.txt ia/requirements-servicio.txt ./
RUN pip install --no-cache-dir -r requirements-servicio.txt
COPY ia/incidesec_ia ./incidesec_ia
COPY ia/servicio ./servicio
USER ia
CMD ["python", "-m", "uvicorn", "servicio.app:app", "--host", "127.0.0.1", "--port", "8090", "--no-access-log"]
