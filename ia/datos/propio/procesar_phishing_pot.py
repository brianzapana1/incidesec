"""Procesa SOLO TEXTO de Phishing Pot (rf-peixoto/phishing_pot, CC BY-NC 4.0) para investigacion academica NO comercial (autorizado por el propietario, S99).

Seguridad: los .eml se LEEN como datos (modulo email de la libreria estandar); no se ejecuta nada, no se abre ningun enlace, no se decodifican ni se guardan adjuntos
(se ignoran todas las partes que no sean text/plain o text/html, y las marcadas como attachment). Las direcciones de correo y los enlaces se sustituyen por [EMAIL] y [URL]
(minimiza datos personales, como pide la ficha del dataset). El CSV de salida contiene texto de correos reales: SE QUEDA FUERA DEL REPOSITORIO y no se publica.

Reglas de etiqueta (limites declarados): la fuente se presenta como coleccion de phishing, pero su ficha dice que las direcciones reciben tambien spam, fraude y otros mensajes y NO
describe como se etiqueta: la etiqueta PHISHING es la DE LA FUENTE, SIN REVISION HUMANA de IncideSec, y no hay ejemplos LEGITIMOS. Se informa por separado.

Particion: las familias de plantilla (huella de los primeros 120 caracteres con cifras, [URL] y [EMAIL] normalizados) se asignan ENTERAS a train (80 %) o validacion (20 %)
por hash estable: una plantilla nunca esta en ambas. NO se crea ni se toca ninguna particion de TEST (el test sellado de F no se lee).

  python procesar_phishing_pot.py <carpeta_eml> <corpus_v4_dev.csv> <salida_dir> [--semilla 20261207] [--tope 6000]
Salida: phishing_pot_texto.csv (mismas columnas que el corpus), particion_phishing_pot.json (train/val), manifiesto_phishing_pot.json."""
import argparse
import csv
import hashlib
import json
import random
import re
import sys
from collections import Counter
from email import policy
from email.parser import BytesParser
from pathlib import Path

CAMPOS = ["id_ejemplo", "texto", "etiqueta", "fuente", "tipo_ejemplo", "procedencia", "grupo_escenario", "estado", "corpus"]
RE_URL = re.compile(r"(?:https?://|www\.)\S+", re.I)
RE_MAIL = re.compile(r"[A-Za-z0-9._%+\-]+@[A-Za-z0-9.\-]+\.[A-Za-z]{2,}")
RE_TAG = re.compile(r"<[^>]{0,2000}>")
RE_SCRIPT = re.compile(r"(?is)<(script|style)\b.*?</\1>")
RE_ESP = re.compile(r"\s+")
LIM_PARTE = 2_000_000
LIM_TEXTO = 30_000
STOP = {
    "en": "the and you your for with this that have are from will not our please account click information we is to of in".split(),
    "es": "el la los las de que y en un una por para con su sus es no se le lo al del su usted cuenta favor haga clic informacion".split(),
    "pt": "o a os as de que e em um uma para com seu sua voce nao conta por favor clique informacoes".split(),
    "fr": "le la les de des et en un une pour avec votre vous est pas que compte veuillez cliquez".split(),
    "de": "der die das und ist nicht sie ihr ihre fur mit auf ein eine konto bitte klicken".split(),
    "it": "il lo la gli le di che e in un una per con suo sua voi non conto prego clicca".split(),
}


def norm(t):
    return re.sub(r"[^a-z0-9 ]+", "", RE_ESP.sub(" ", t.lower())).strip()


def h300(t):
    return hashlib.sha1(norm(t)[:300].encode()).hexdigest()


def familia(t):
    x = RE_URL.sub(" ", t.lower())
    x = re.sub(r"\[(?:url|email)\]", " ", x)
    x = re.sub(r"\d+", "0", x)
    return hashlib.sha1(RE_ESP.sub(" ", x).strip()[:120].encode()).hexdigest()[:10]


def idioma(t):
    pal = re.findall(r"[a-zà-ÿ]+", t.lower()[:4000])
    if len(pal) < 8:
        return "otro"
    c = {k: sum(1 for w in pal if w in set(v)) for k, v in STOP.items()}
    (k1, v1), (k2, v2) = sorted(c.items(), key=lambda kv: -kv[1])[:2]
    return k1 if v1 >= 3 and v1 >= 1.5 * max(v2, 1) else "otro"


def extraer(ruta):
    """(asunto, texto) usando solo text/plain o text/html; sin adjuntos; None si no se puede."""
    with open(ruta, "rb") as f:
        msg = BytesParser(policy=policy.default).parse(f)
    asunto = str(msg.get("subject") or "").strip()
    plano, html = [], []
    for parte in msg.walk():
        if parte.is_multipart() or (parte.get_content_disposition() or "").lower() == "attachment":
            continue
        tipo = parte.get_content_type()
        if tipo not in ("text/plain", "text/html"):
            continue
        try:
            carga = parte.get_payload(decode=True) or b""
            if len(carga) > LIM_PARTE:
                continue
            cs = parte.get_content_charset() or "utf-8"
            s = carga.decode(cs, errors="replace")
        except Exception:
            continue
        (plano if tipo == "text/plain" else html).append(s)
    cuerpo = "\n".join(plano)
    if not cuerpo.strip() and html:
        cuerpo = RE_TAG.sub(" ", RE_SCRIPT.sub(" ", "\n".join(html)))
    return asunto, cuerpo


def main():
    p = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    p.add_argument("eml")
    p.add_argument("corpus_v4")
    p.add_argument("salida")
    p.add_argument("--semilla", type=int, default=20261207)
    p.add_argument("--tope", type=int, default=6000)
    a = p.parse_args()
    csv.field_size_limit(10**9)
    existentes = {h300(r["texto"]) for r in csv.DictReader(open(a.corpus_v4, encoding="utf-8", newline=""))}
    rnd = random.Random(a.semilla)
    cont = Counter()
    candidatos, vistos = [], set()
    archivos = sorted(Path(a.eml).glob("*.eml"))
    for i, ruta in enumerate(archivos):
        cont["archivos"] += 1
        try:
            asunto, cuerpo = extraer(ruta)
        except Exception:
            cont["ilegibles"] += 1
            continue
        t = (asunto + "\n" + cuerpo).strip()
        t = RE_MAIL.sub("[EMAIL]", RE_URL.sub("[URL]", t))
        t = re.sub(r"[ \t]+", " ", re.sub(r"\n{3,}", "\n\n", t))[:LIM_TEXTO]
        if len(t) < 30:
            cont["sin_texto_o_corto"] += 1
            continue
        h = h300(t)
        if h in existentes:
            cont["duplicado_de_otra_fuente"] += 1
            continue
        if h in vistos:
            cont["duplicado_interno"] += 1
            continue
        vistos.add(h)
        candidatos.append((ruta.name, t, idioma(t), familia(t)))
        if (i + 1) % 2000 == 0:
            print(f"  {i + 1}/{len(archivos)}", file=sys.stderr)
    fam = Counter(f for _, _, _, f in candidatos)
    cont["candidatos_unicos"] = len(candidatos)
    cont["familias_de_plantilla"] = len(fam)
    cont["familia_mayor"] = max(fam.values()) if fam else 0
    # tope con semilla fija; se prefiere repartir entre familias (maximo 25 por familia) para que una plantilla no domine
    rnd.shuffle(candidatos)
    por_fam, elegidos = Counter(), []
    for c in candidatos:
        if por_fam[c[3]] < 25 and len(elegidos) < a.tope:
            por_fam[c[3]] += 1
            elegidos.append(c)
    cont["usados"] = len(elegidos)
    idi = Counter(c[2] for c in elegidos)
    salida = Path(a.salida)
    salida.mkdir(parents=True, exist_ok=True)
    train, val = [], []
    with open(salida / "phishing_pot_texto.csv", "w", encoding="utf-8", newline="") as f:
        w = csv.DictWriter(f, fieldnames=CAMPOS)
        w.writeheader()
        for n, (nombre, t, lang, fm) in enumerate(elegidos, 1):
            id_ = f"PP{n:05d}"
            w.writerow({"id_ejemplo": id_, "texto": t, "etiqueta": "PHISHING", "fuente": "CORREO", "tipo_ejemplo": "PUBLICO",
                        "procedencia": f"ETIQUETA_DE_LA_FUENTE_NO_REVISADA_POR_INCIDESEC; origen=PHISHINGPOT; idioma={lang}; Phishing Pot (rf-peixoto) CC BY-NC 4.0 https://github.com/rf-peixoto/phishing_pot",
                        "grupo_escenario": f"PHISHINGPOT:{fm}", "estado": "CATEGORIA_CONOCIDA", "corpus": "PP"})
            # la familia entera va a un solo lado (hash estable)
            (val if int(hashlib.sha1((fm + str(a.semilla)).encode()).hexdigest(), 16) % 5 == 0 else train).append(id_)
    (salida / "particion_phishing_pot.json").write_text(json.dumps({"train": train, "val": val}, indent=1), encoding="utf-8")
    man = {"fuente": "Phishing Pot (rf-peixoto/phishing_pot)", "licencia": "CC BY-NC 4.0 (solo investigacion academica no comercial; atribucion obligatoria)",
           "semilla": a.semilla, "tope": a.tope, "conteos": dict(cont), "idioma_heuristico_de_los_usados": dict(idi),
           "n_train": len(train), "n_val": len(val), "familias_train_val_disjuntas": True,
           "limites": ["etiqueta PHISHING de la fuente, sin revision humana", "no hay ejemplos legitimos", "idioma por heuristica de palabras funcionales (no un detector entrenado)",
                       "solo texto: adjuntos ignorados; correos reales: no publicar el CSV"]}
    (salida / "manifiesto_phishing_pot.json").write_text(json.dumps(man, indent=1, ensure_ascii=False), encoding="utf-8")
    print(json.dumps(man, indent=1, ensure_ascii=False))


if __name__ == "__main__":
    main()
