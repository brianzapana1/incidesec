"""Modelo de datos de la sugerencia de IA: propuesta original INMUTABLE + decision humana separada.

Refleja resultados_ia (ver docs/ia/DISENO_COMPONENTE_IA.md): salida/version -> original; decision_* -> decision.
"""
from __future__ import annotations

import json
from dataclasses import dataclass
from datetime import datetime

DECISIONES = ("ACEPTADA", "MODIFICADA", "RECHAZADA")


@dataclass(frozen=True)
class PropuestaOriginal:
    id: str
    tipo: str                      # CLASIFICACION | RECUPERACION | RESUMEN | RECOMENDACION | RESPUESTA_CHAT
    modelo_codigo: str
    version_modelo: str
    salida_json: str               # JSON serializado: inmutable por construccion
    creada_at: datetime
    abstencion: bool = False       # sin columna propia en BD: viajaria dentro de salida (discrepancia registrada)
    confianza: float | None = None
    metodo_confianza: str | None = None

    @property
    def salida(self) -> dict:
        return json.loads(self.salida_json)

    @staticmethod
    def crear(id, tipo, modelo_codigo, version_modelo, salida: dict, creada_at, **kw) -> "PropuestaOriginal":
        if kw.get("confianza") is not None and not kw.get("metodo_confianza"):
            raise ValueError("si hay confianza se exige metodo_confianza")
        return PropuestaOriginal(id, tipo, modelo_codigo, version_modelo,
                                 json.dumps(salida, sort_keys=True, ensure_ascii=False), creada_at, **kw)


@dataclass(frozen=True)
class DecisionHumana:
    decision: str
    usuario: str
    fecha: datetime
    motivo: str | None = None
    salida_modificada_json: str | None = None


@dataclass(frozen=True)
class Sugerencia:
    propuesta: PropuestaOriginal
    decision: DecisionHumana | None = None

    @property
    def pendiente(self) -> bool:
        return self.decision is None

    def decidir(self, decision: str, usuario: str, fecha: datetime, motivo: str | None = None,
                salida_modificada: dict | None = None) -> "Sugerencia":
        """Devuelve una NUEVA Sugerencia; la propuesta original no cambia. Reglas espejo de los CHECK de resultados_ia."""
        if self.decision is not None:
            raise ValueError("la sugerencia ya fue resuelta")
        if decision not in DECISIONES:
            raise ValueError("decision invalida")
        if not usuario or not usuario.strip():
            raise ValueError("se exige usuario")
        if fecha < self.propuesta.creada_at:
            raise ValueError("la decision no puede ser anterior a la propuesta")
        if decision in ("MODIFICADA", "RECHAZADA") and not (motivo and motivo.strip()):
            raise ValueError("MODIFICADA y RECHAZADA exigen motivo")
        if decision == "MODIFICADA" and salida_modificada is None:
            raise ValueError("MODIFICADA exige salida_modificada")
        if decision != "MODIFICADA" and salida_modificada is not None:
            raise ValueError("solo MODIFICADA lleva salida_modificada")
        mod = json.dumps(salida_modificada, sort_keys=True, ensure_ascii=False) if salida_modificada is not None else None
        return Sugerencia(self.propuesta, DecisionHumana(decision, usuario, fecha, motivo, mod))
