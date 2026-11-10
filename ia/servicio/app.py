"""OPCIONAL. Servicio auxiliar FastAPI para que Spring Boot invoque la logica de IA.

Limites de diseno: sin acceso a PostgreSQL, sin credenciales, sin organizacion ni permisos (los decide Spring);
recibe SOLO textos ya autorizados; escuchar unicamente en 127.0.0.1. No ejecuta acciones.
"""
from __future__ import annotations

import os

from fastapi import FastAPI, HTTPException
from pydantic import BaseModel, ConfigDict, Field

from incidesec_ia.entrenar import cargar_modelo
from incidesec_ia.esquema import ABSTENCION
from incidesec_ia.evaluar import margenes
from incidesec_ia.recuperar import Recuperador
from incidesec_ia.resumir import resumir

MAX_TEXTO = 20_000
MAX_DOCS = 200


class _Estricto(BaseModel):
    model_config = ConfigDict(extra="forbid")  # rechaza organizacion_id u otros campos no declarados


class ClasificarIn(_Estricto):
    texto: str = Field(min_length=1, max_length=MAX_TEXTO)


class Documento(_Estricto):
    id: str = Field(min_length=1, max_length=100)
    texto: str = Field(min_length=1, max_length=MAX_TEXTO)


class SimilaresIn(_Estricto):
    consulta: str = Field(min_length=1, max_length=MAX_TEXTO)
    documentos: list[Documento] = Field(min_length=1, max_length=MAX_DOCS)
    k: int = Field(default=5, ge=1, le=20)


class ResumenIn(_Estricto):
    campos: dict[str, str | int | float | None]


def create_app(modelo_dir: str | None = None, umbral_margen: float = 0.0) -> FastAPI:
    app = FastAPI(title="IncideSec IA (auxiliar)", docs_url=None, redoc_url=None)
    modelo_dir = modelo_dir or os.environ.get("INCIDESEC_IA_MODELO_DIR")
    cargado = cargar_modelo(modelo_dir) if modelo_dir else None

    @app.post("/clasificar")
    def clasificar(e: ClasificarIn):
        if cargado is None:
            raise HTTPException(503, "no hay modelo cargado")
        pipe, man = cargado
        pred, marg = margenes(pipe, [e.texto])
        abst = marg[0] < umbral_margen
        return {"etiqueta": ABSTENCION if abst else pred[0], "abstencion": abst, "margen": marg[0],
                "version_modelo": man["version_modelo"], "estado_modelo": man["estado"]}

    @app.post("/similares")
    def similares(e: SimilaresIn):
        rec = Recuperador({d.id: d.texto for d in e.documentos})  # solo lo que envia el llamador
        return {"resultados": [{"id": i, "similitud": s} for i, s in rec.consultar(e.consulta, e.k)]}

    @app.post("/resumen")
    def resumen(e: ResumenIn):
        return resumir(e.campos)

    return app


app = create_app()
