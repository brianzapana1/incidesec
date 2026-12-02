"""Hojas de etiquetado para DOS revisores independientes y su union en la entrada de `unir_etiquetas_humanas.py`.

  dividir  corpus.csv  carpeta_salida   -> hoja_revisor1.csv y hoja_revisor2.csv (SIN la etiqueta del otro; mismas filas, orden distinto por revisor)
  combinar hoja_revisor1.csv hoja_revisor2.csv corpus.csv entrada_union.csv [--arbitraje arbitraje.csv]

corpus.csv (UTF-8): id_ejemplo, texto, procedencia, tipo_ejemplo (REAL_AUTORIZADO|SINTETICO), idioma[, grupo_escenario]. NO se inventa ninguna etiqueta: las hojas salen
con `etiqueta` vacia y `combinar` rechaza filas sin etiqueta (el que no etiqueta no vota). Los textos pueden ser correo real autorizado: trabaje FUERA del repositorio
y no versione nada de lo que produce este script. El orden distinto evita que un revisor copie el patron del otro; la independencia la garantiza el procedimiento
(docs/ia/PROCEDIMIENTO_ETIQUETADO_Y_ENTRENAMIENTO_IA1.md): cada revisor recibe SOLO su hoja.
"""
import argparse
import csv
import random
import re
import sys
from pathlib import Path

CLASES = ("LEGITIMO", "SPAM", "PHISHING")
ENTRADA = ["id_ejemplo", "texto", "procedencia", "tipo_ejemplo", "idioma", "grupo_escenario"]


def _leer(ruta):
    csv.field_size_limit(10**9)
    with open(ruta, encoding="utf-8", newline="") as fh:
        return list(csv.DictReader(fh))


def _escribir(ruta, campos, filas):
    with open(ruta, "w", encoding="utf-8", newline="") as fh:
        w = csv.DictWriter(fh, fieldnames=campos, extrasaction="ignore")
        w.writeheader()
        w.writerows(filas)


_NOMBRE = re.compile(r"\b(Hola|Estimad[oa]s?|Dear|Hello|Hi)\s+(?:(?:[A-ZÁÉÍÓÚÑ][\wáéíóúñ'-]+|de|del|la|las|los|y)\s+){1,4}[A-ZÁÉÍÓÚÑ][\wáéíóúñ'-]+(?=\s*[,:\n])")
_NUMERO = re.compile(r"\+?\(?\d[\d\s().-]{7,}\d")
_DOMINIO = re.compile(r"(?<![\w@.\[])((?:[a-z0-9-]+\.)+(?:com|net|org|info|biz|xyz|top|site|online|app|edu|gob|gov|mx|bo|es|ru|co|io|au|cl|ar|pe|cc|tk|ly|me|us|uk|br|de|fr|it)(?:\.[a-z]{2})?)\b", re.I)


_TITULO = re.compile(r"\b(Sr\.|Sra\.|Srta\.|Lic\.|Ing\.|Dr\.|Dra\.|Mtro\.|Mtra\.|Prof\.|Mr\.|Mrs\.|Ms\.)[ \t]+(?:[A-ZÁÉÍÓÚÑ][\wáéíóúñ.'-]*[ \t]*){1,5}")
_FIRMA = re.compile(r"(?im)^([ \t]*(?:atentamente|saludos(?: cordiales)?|cordialmente|regards|sincerely|best regards|gracias)[,.]?[ \t]*\n+[ \t]*)(?:[A-ZÁÉÍÓÚÑ][\wáéíóúñ.'-]*[ \t]+){1,3}[A-ZÁÉÍÓÚÑ][\wáéíóúñ.'-]*[ \t]*$")
_DIRECCION = re.compile(r"(?i)\b(?:calle|avenida|av\.|colonia|col\.|c\.p\.|cp)[ \t]+[^\n.|]{0,60}|\b(?:n[uú]mero|n[uú]m\.|no\.)[ \t]*\d+")


def _sin_formula(texto):
    """Una celda que empieza por = + - @ (o tabulador/retorno) la ejecuta como formula Excel/LibreOffice al abrir el CSV: se antepone una comilla simple."""
    return "'" + texto if texto[:1] in ("=", "+", "-", "@", "\t", "\r") else texto


def sanear_texto(texto):
    """Anonimiza y desactiva enlaces SOLO en la copia que ve el revisor (el corpus no cambia): nombres tras el saludo, con titulo (Dr., Lic., ...) o en la firma -> [NOMBRE]; direcciones -> [DIRECCION]; celda que empiece por = + - @ -> comilla simple (sin formulas); numeros de >= 9 digitos
    (telefonos, folios) -> [NUMERO]; dominios con los puntos entre corchetes (`ejemplo[.]com`: no clicable, la pista de dominio se conserva)."""
    t = _NOMBRE.sub(lambda m: m.group(1) + " [NOMBRE]", texto)
    t = _TITULO.sub(lambda m: m.group(1) + " [NOMBRE]", t)
    t = _FIRMA.sub(lambda m: m.group(1) + "[NOMBRE]", t)
    t = _DIRECCION.sub("[DIRECCION]", t)
    t = _NUMERO.sub(lambda m: "[NUMERO]" if len(re.sub(r"\D", "", m.group(0))) >= 9 else m.group(0), t)
    return _sin_formula(_DOMINIO.sub(lambda m: m.group(1).replace(".", "[.]"), t))


def dividir(corpus, salida):
    filas = _leer(corpus)
    ids = [f["id_ejemplo"] for f in filas]
    if len(set(ids)) != len(ids):
        raise SystemExit("id_ejemplo repetido en el corpus")
    for f in filas:
        if f.get("tipo_ejemplo") not in ("REAL_AUTORIZADO", "SINTETICO"):
            raise SystemExit(f"tipo_ejemplo invalido en {f['id_ejemplo']}: use REAL_AUTORIZADO o SINTETICO")
    Path(salida).mkdir(parents=True, exist_ok=True)
    for n, semilla in ((1, 1), (2, 2)):
        orden = filas[:]
        random.Random(semilla).shuffle(orden)
        _escribir(Path(salida) / f"hoja_revisor{n}.csv", ["id_ejemplo", "texto", "idioma", "etiqueta", "dudoso", "notas"],
                  [{"id_ejemplo": f["id_ejemplo"], "texto": sanear_texto(f["texto"]), "idioma": f.get("idioma", ""), "etiqueta": "", "dudoso": "", "notas": ""} for f in orden])
    print(f"{len(filas)} mensajes; hojas escritas en {salida}. Entregue a cada revisor SOLO su hoja.")


def combinar(h1, h2, corpus, salida, arbitraje=None):
    base = {f["id_ejemplo"]: f for f in _leer(corpus)}
    e1 = {f["id_ejemplo"]: f["etiqueta"].strip().upper() for f in _leer(h1)}
    e2 = {f["id_ejemplo"]: f["etiqueta"].strip().upper() for f in _leer(h2)}
    arb = {f["id_ejemplo"]: f["etiqueta"].strip().upper() for f in _leer(arbitraje)} if arbitraje else {}
    filas, sin = [], []
    for i, f in base.items():
        if e1.get(i) not in CLASES or e2.get(i) not in CLASES:
            sin.append(i)  # no se inventa: sin las dos etiquetas no entra
            continue
        filas.append({**f, "revisor1": e1[i], "revisor2": e2[i], "arbitraje": arb.get(i, "")})
    _escribir(salida, ENTRADA + ["revisor1", "revisor2", "arbitraje"], filas)
    print(f"{len(filas)} mensajes con las dos etiquetas; {len(sin)} sin etiquetar por alguno (excluidos): {sin[:10]}{'...' if len(sin) > 10 else ''}")


def main(argv=None):
    p = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    s = p.add_subparsers(dest="orden", required=True)
    d = s.add_parser("dividir")
    d.add_argument("corpus")
    d.add_argument("salida")
    c = s.add_parser("combinar")
    c.add_argument("hoja1")
    c.add_argument("hoja2")
    c.add_argument("corpus")
    c.add_argument("salida")
    c.add_argument("--arbitraje")
    a = p.parse_args(argv)
    if a.orden == "dividir":
        dividir(a.corpus, a.salida)
    else:
        combinar(a.hoja1, a.hoja2, a.corpus, a.salida, a.arbitraje)
    return 0


if __name__ == "__main__":
    sys.exit(main())
