"""Servicio auxiliar FastAPI (contrato v1) que Spring Boot invoca para las tareas de IA. Justificacion: docs/ia/INTEGRACION_SPRING_PYTHON.md.

Limites de diseno: sin acceso a PostgreSQL, sin credenciales de BD, sin organizacion ni permisos (los decide Spring); recibe SOLO
datos ya autorizados; escucha unicamente en 127.0.0.1; no ejecuta acciones; no guarda estado entre llamadas; no registra textos.
Variables de entorno: INCIDESEC_IA_MODELO_DIR (opcional), INCIDESEC_IA_TOKEN (OBLIGATORIO; se exige en X-Incidesec-Ia-Token; sin el
todo responde 401 TOKEN_NO_CONFIGURADO),
INCIDESEC_IA_PERMITIR_MODELO_ENSAYO=1 (solo laboratorio: permite cargar un modelo entrenado con datos sinteticos de ensayo),
INCIDESEC_IA_MODELO_PHISHING_DIR, INCIDESEC_IA_MODELO_SPAM_DIR e INCIDESEC_IA_UMBRALES_CORREO (cascada correo-cascada-v1; sin los tres,
POST /v1/clasificar-correo responde 503).
Arranque: uvicorn servicio.app:app --host 127.0.0.1 --port 8090"""
from __future__ import annotations

import asyncio
import hmac
import logging
import os
import time
from typing import Annotated, Any

from fastapi import FastAPI, Request
from fastapi.exceptions import RequestValidationError
from fastapi.responses import JSONResponse
from pydantic import BaseModel, ConfigDict, Field, model_validator

from incidesec_ia.asistente import VERSION_ASISTENTE, consultar
from incidesec_ia.correo import VERSION_CASCADA, cargar_cascada, cargar_multiclase
from incidesec_ia.entrenar import cargar_modelo
from incidesec_ia.esquema import CATEGORIAS_V2
from incidesec_ia.evaluar import aportes, margenes
from incidesec_ia.recuperar import MECANISMOS, UMBRAL_PROVISIONAL, Recuperador, componer
from incidesec_ia.resumir import VERSION_RESUMEN, resumir_incidente

VERSION_CONTRATO = "1"
VERSION_SIMILARES = "similares-coseno-2"  # v2 (2026-11-30): sin palabras funcionales; v1 las contaba
MAX_TEXTO = 20_000
MAX_DOCS = 200
MAX_CUERPO = 5 * 1024 * 1024
CABECERA_TOKEN = "X-Incidesec-Ia-Token"
log = logging.getLogger("incidesec.ia")


class _Estricto(BaseModel):
    model_config = ConfigDict(extra="forbid")  # rechaza organizacion_id u otros campos no declarados


class ClasificarIn(_Estricto):
    texto: str = Field(min_length=1, max_length=MAX_TEXTO)


Campos = dict[str, str | None]


class Documento(_Estricto):
    id: str = Field(min_length=1, max_length=100)
    campos: Campos


class SimilaresIn(_Estricto):
    consulta: Campos
    documentos: list[Documento] = Field(min_length=1, max_length=MAX_DOCS)
    k: int = Field(default=5, ge=1, le=20)
    umbral: float | None = Field(default=None, ge=0.0, le=1.0)


class ResumenIn(_Estricto):
    contexto: dict[str, Any]


class AsistenteIn(_Estricto):
    consulta: str = Field(min_length=1, max_length=2000)
    contexto: dict[str, Any] = Field(default_factory=dict)


class CorreoIn(_Estricto):
    """POST /v1/clasificar-correo (docs_maestra 22_F8 §5.4). Las URLs se validan pero no alteran el texto que ven los modelos."""
    asunto: str = Field(max_length=998)
    texto: str = Field(max_length=MAX_TEXTO)
    urls: list[Annotated[str, Field(max_length=2048)]] = Field(default_factory=list, max_length=50)

    @model_validator(mode="after")
    def _con_contenido(self):
        if not (self.asunto.strip() or self.texto.strip()):
            raise ValueError("asunto y texto vacios")
        return self


def _error(estado: int, codigo: str, motivo: str | None = None) -> JSONResponse:
    return JSONResponse({"codigo": codigo, **({"motivo": motivo} if motivo else {})}, status_code=estado)


def _cargar(modelo_dir: str | None, permitir_ensayo: bool) -> dict:
    """Nunca lanza: un modelo ausente, alterado o de ensayo no permitido deja el clasificador NO DISPONIBLE y el resto funciona."""
    if not modelo_dir:
        return {"disponible": False, "motivo": "SIN_MODELO"}
    try:
        pipe, man = cargar_modelo(modelo_dir)
    except Exception as e:  # pickle corrupto, EOF, import ausente...: el servicio arranca y el clasificador queda NO DISPONIBLE

        log.warning("modelo no cargado: %s", type(e).__name__)
        return {"disponible": False, "motivo": "MODELO_INVALIDO"}
    if man.get("datos_ensayo") and not permitir_ensayo:
        return {"disponible": False, "motivo": "MODELO_ENSAYO_NO_PERMITIDO"}
    if man.get("version_taxonomia") is None or "umbral_abstencion" not in man:
        return {"disponible": False, "motivo": "MANIFIESTO_INCOMPLETO"}
    # El cliente Java solo acepta las categorias de la taxonomia v2 (IaService.CATEGORIAS): un modelo con etiquetas de otra tarea (acciones VERIS, fases de
    # ataque, tacticas) no se carga como clasificador de incidentes aunque tenga manifiesto valido (no se presentan etiquetas ajenas como categorias de IncideSec).
    if not set(man.get("etiquetas") or []) <= set(CATEGORIAS_V2):
        return {"disponible": False, "motivo": "TAXONOMIA_NO_COMPATIBLE"}
    info = {k: man.get(k) for k in ("version_modelo", "sha256_modelo", "estado", "datos_ensayo", "version_taxonomia", "etiquetas",
                                    "umbral_abstencion", "algoritmo", "sha256_dataset", "metrica_confianza")}
    return {"disponible": True, "motivo": None, "pipe": pipe, **info}


def _cargar_cascada(dir_phishing: str | None, dir_spam: str | None, umbrales: str | None, permitir_ensayo: bool) -> dict:
    """Nunca lanza: sin los dos modelos y los umbrales, /v1/clasificar-correo responde 503 y el resto del servicio sigue."""
    if not (dir_phishing and dir_spam and umbrales):
        return {"disponible": False, "motivo": "SIN_MODELO"}
    try:
        return {"disponible": True, "motivo": None, "cascada": cargar_cascada(dir_phishing, dir_spam, umbrales, permitir_ensayo)}
    except Exception as e:  # hash distinto, pickle corrupto, umbrales de otros modelos, modelo de ensayo no permitido...
        log.warning("cascada de correo no cargada: %s", type(e).__name__)
        return {"disponible": False, "motivo": "MODELO_INVALIDO"}


def _cargar_multiclase(directorio: str | None, permitir_ensayo: bool) -> dict:
    """Nunca lanza: sin modelo o con un artefacto invalido, /v1/clasificar-correo responde 503 y el resto del servicio sigue."""
    if not directorio:
        return {"disponible": False, "motivo": "SIN_MODELO"}
    try:
        return {"disponible": True, "motivo": None, "cascada": cargar_multiclase(directorio, permitir_ensayo)}
    except Exception as e:
        log.warning("modelo multiclase de correo no cargado: %s", type(e).__name__)
        return {"disponible": False, "motivo": "MODELO_INVALIDO"}


def create_app(modelo_dir: str | None = None, token: str | None = None, permitir_ensayo: bool | None = None,
               permitir_sin_token: bool = False, modelo_phishing_dir: str | None = None, modelo_spam_dir: str | None = None,
               umbrales_correo: str | None = None, correo_modo: str | None = None, modelo_correo_multiclase_dir: str | None = None, version_similares: str | None = None,
               modelo_correo_sombra_dir: str | None = None) -> FastAPI:
    """Sin token configurado el servicio rechaza todo (401 TOKEN_NO_CONFIGURADO), salvo permitir_sin_token (solo pruebas)."""
    app = FastAPI(title="IncideSec IA (auxiliar)", docs_url=None, redoc_url=None, openapi_url=None)
    # Mecanismo de similitud: coseno-2 por defecto; coseno-3 (candidato que conserva negaciones) solo si se pide expresamente (parametro o INCIDESEC_IA_SIMILARES_VERSION).
    version_sim = (version_similares or os.environ.get("INCIDESEC_IA_SIMILARES_VERSION") or VERSION_SIMILARES).strip()
    if version_sim not in MECANISMOS:
        raise ValueError("INCIDESEC_IA_SIMILARES_VERSION desconocida: " + version_sim)
    modelo_dir = modelo_dir or os.environ.get("INCIDESEC_IA_MODELO_DIR")
    token = token if token is not None else os.environ.get("INCIDESEC_IA_TOKEN") or None
    permitir_ensayo = permitir_ensayo if permitir_ensayo is not None else os.environ.get("INCIDESEC_IA_PERMITIR_MODELO_ENSAYO") == "1"
    clasificador = _cargar(modelo_dir, permitir_ensayo)
    # Seleccion del clasificador de correo (rollback = quitar INCIDESEC_IA_CORREO_MODO y reiniciar): "cascada" (por defecto, correo-cascada-v1) o "multiclase" (candidato BORRADOR).
    correo_modo = (correo_modo or os.environ.get("INCIDESEC_IA_CORREO_MODO") or "cascada").strip().lower()
    if correo_modo == "multiclase":
        correo = _cargar_multiclase(modelo_correo_multiclase_dir or os.environ.get("INCIDESEC_IA_MODELO_CORREO_MULTICLASE_DIR"), permitir_ensayo)
    elif correo_modo == "cascada":
        correo = _cargar_cascada(modelo_phishing_dir or os.environ.get("INCIDESEC_IA_MODELO_PHISHING_DIR"),
                                 modelo_spam_dir or os.environ.get("INCIDESEC_IA_MODELO_SPAM_DIR"),
                                 umbrales_correo or os.environ.get("INCIDESEC_IA_UMBRALES_CORREO"), permitir_ensayo)
    else:
        correo = {"disponible": False, "motivo": "MODO_CORREO_INVALIDO"}
    # MODO SOMBRA (opcional): un SEGUNDO modelo multiclase evalua el mismo correo y su resultado viaja como `sombra`, sin influir en la decision. Rollback = quitar
    # INCIDESEC_IA_MODELO_CORREO_SOMBRA_DIR. Un artefacto invalido solo deja la sombra apagada (el modelo principal y el resto siguen).
    sombra = _cargar_multiclase(modelo_correo_sombra_dir or os.environ.get("INCIDESEC_IA_MODELO_CORREO_SOMBRA_DIR"), permitir_ensayo)

    @app.middleware("http")
    async def frontera(request: Request, call_next):
        if request.method == "GET" and request.url.path == "/salud":  # sonda de la plataforma (Render): sin datos, sin modelo, sin token
            return JSONResponse({"estado": "UP"})
        if not token and not permitir_sin_token:
            return _error(401, "TOKEN_NO_CONFIGURADO")
        if token and not hmac.compare_digest(request.headers.get(CABECERA_TOKEN, "").encode(), token.encode()):
            await asyncio.sleep(0.25)  # frena la adivinacion del token desde Internet (el despliegue cloud lo exige de 32+ caracteres)
            return _error(401, "TOKEN_INVALIDO")
        if request.method == "POST":
            largo = request.headers.get("content-length")
            if largo is None or "transfer-encoding" in request.headers:
                return _error(411, "LONGITUD_REQUERIDA")
            if not largo.isdigit() or int(largo) > MAX_CUERPO:
                return _error(413, "CUERPO_DEMASIADO_GRANDE")
        return await call_next(request)

    @app.exception_handler(RequestValidationError)
    async def invalida(request, exc):  # sin eco de la entrada (podria contener texto de incidentes)
        return _error(422, "SOLICITUD_INVALIDA", f"{len(exc.errors())} errores de validacion")

    @app.exception_handler(Exception)
    async def interna(request, exc):
        log.error("error interno: %s", type(exc).__name__)
        return _error(500, "ERROR_INTERNO")

    publico = {k: v for k, v in clasificador.items() if k != "pipe"}

    @app.get("/v1/estado")
    def estado():
        # "clasificador" es SOLO el clasificador de INCIDENTES (taxonomia v2, INCIDESEC_IA_MODELO_DIR). El de CORREO (cascada SpaPhish + MeAJOR, tres variables
        # INCIDESEC_IA_MODELO_PHISHING_DIR/_SPAM_DIR/UMBRALES_CORREO) es otro y antes no figuraba aqui: SIN_MODELO no implicaba que el correo no se clasificara.
        return {"version_contrato": VERSION_CONTRATO, "clasificador": publico,
                "clasificador_correo": {"disponible": correo["disponible"], "motivo": correo["motivo"], "modo": correo_modo,
                                        **({"version_cascada": correo["cascada"].version, "modelos": correo["cascada"].modelos} if correo["disponible"] else {}),
                                        "sombra": {"disponible": sombra["disponible"], "motivo": sombra["motivo"],
                                                   **({"version": sombra["cascada"].version, "modelos": sombra["cascada"].modelos} if sombra["disponible"] else {})}},
                "mecanismos": {"similares": {"version": version_sim, "umbral_por_defecto": UMBRAL_PROVISIONAL, "umbral_validado": False},
                               "resumen": {"version": VERSION_RESUMEN, "generativo": False},
                               "asistente": {"version": VERSION_ASISTENTE, "generativo": False}}}

    @app.post("/v1/clasificar")
    def clasificar(e: ClasificarIn):
        if not clasificador["disponible"]:
            return _error(503, "MODELO_NO_DISPONIBLE", clasificador["motivo"])
        pred, marg = margenes(clasificador["pipe"], [e.texto])
        umbral = float(clasificador["umbral_abstencion"])
        abst = marg[0] < umbral
        # aportes: explicacion lineal exacta del margen (solo sin abstencion: sin categoria no hay a que atribuirlos)
        return {"version_contrato": VERSION_CONTRATO, "categoria": None if abst else str(pred[0]), "abstencion": abst,
                "margen": round(float(marg[0]), 6), "umbral": umbral, "modelo": publico,
                # solo termino y sentido, ordenados: los valores numericos permitirian reconstruir pesos del modelo (auditoria MEDIO-3)
                "aportes": [] if abst else [{"termino": x["termino"], "sentido": "+" if x["aporte"] >= 0 else "-"}
                                            for x in aportes(clasificador["pipe"], e.texto, k=5)]}

    @app.post("/v1/clasificar-correo")
    def clasificar_correo(e: CorreoIn):
        if not correo["disponible"]:
            return _error(503, "MODELO_NO_DISPONIBLE", correo["motivo"])
        res = correo["cascada"].clasificar(e.asunto, e.texto, e.urls)
        if sombra["disponible"]:
            t0 = time.perf_counter()
            try:  # la sombra nunca rompe ni retrasa la decision: un fallo solo la omite
                s = sombra["cascada"].clasificar(e.asunto, e.texto, e.urls)
                res["sombra"] = {"categoria": s["categoria"], "abstencion": s["abstencion"], "margenes": s["margenes"], "umbrales": s["umbrales"],
                                 "modelos": sombra["cascada"].modelos, "version": sombra["cascada"].version,
                                 "latencia_ms": round((time.perf_counter() - t0) * 1000, 2)}
            except Exception as ex:
                log.warning("sombra de correo fallida: %s", type(ex).__name__)
        return res

    @app.post("/v1/similares")
    def similares(e: SimilaresIn):
        umbral = UMBRAL_PROVISIONAL if e.umbral is None else e.umbral
        textos = {d.id: componer(d.campos) for d in e.documentos}
        textos = {i: t for i, t in textos.items() if t and len(t) <= 3 * MAX_TEXTO}
        q = componer(e.consulta)
        res = Recuperador(textos, version_sim).consultar(q, e.k, umbral=umbral) if textos and q else []
        return {"version_contrato": VERSION_CONTRATO, "version_mecanismo": version_sim, "umbral": umbral, "umbral_validado": False,
                "resultados": [{"id": i, "similitud": round(s, 6)} for i, s in res], "sin_antecedentes": not res}

    @app.post("/v1/resumen")
    def resumen(e: ResumenIn):
        return {"version_contrato": VERSION_CONTRATO, **resumir_incidente(e.contexto)}

    @app.post("/v1/asistente")
    def asistente(e: AsistenteIn):
        return {"version_contrato": VERSION_CONTRATO, **consultar(e.consulta, e.contexto)}

    return app


app = create_app()
