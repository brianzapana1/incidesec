"""Compara resultados LOSO (mismo protocolo, SOLO train) entre corpus: por fuente excluida, recall de cada clase presente y el agregado.
  python comparar_loso.py <etiqueta>=<loso.json> [<etiqueta>=<loso.json> ...] [--variante neutral_pesos] [--minimo 0.60]
Imprime una tabla Markdown. El criterio P1 usado es el del protocolo: recall >= 0,60 por clase evaluable en cada fuente grande (n >= 100)."""
import argparse
import json


def main():
    p = argparse.ArgumentParser()
    p.add_argument("entradas", nargs="+")
    p.add_argument("--variante", default="neutral_pesos")
    p.add_argument("--minimo", type=float, default=0.60)
    p.add_argument("--n_min", type=int, default=100)
    a = p.parse_args()
    corridas = {}
    for e in a.entradas:
        nombre, ruta = e.split("=", 1)
        d = json.load(open(ruta, encoding="utf-8"))
        corridas[nombre] = next(r for r in d["resultados"] if r["variante"] == a.variante)
    fuentes = sorted({f for r in corridas.values() for f, v in r["pliegues"].items() if v["n"] >= a.n_min})
    print(f"Variante `{a.variante}`; fuentes con n >= {a.n_min}; cada celda = recall por clase presente (OK si todas >= {a.minimo}).\n")
    print("| Fuente | n | " + " | ".join(corridas) + " |")
    print("|---|---:|" + "|".join("---" for _ in corridas) + "|")
    cumple = {k: 0 for k in corridas}
    for f in fuentes:
        celdas, n = [], 0
        for k, r in corridas.items():
            v = r["pliegues"].get(f)
            if not v:
                celdas.append("—")
                continue
            n = v["n"]
            rc = v["recall_por_clase"]
            ok = all(x >= a.minimo for x in rc.values())
            cumple[k] += ok
            celdas.append(("OK " if ok else "NO ") + ", ".join(f"{c[:3]} {x:.2f}" for c, x in rc.items()))
        print(f"| {f} | {n} | " + " | ".join(celdas) + " |")
    print("\n| Corrida | fuentes que cumplen / evaluadas | exactitud balanceada media (pliegues multiclase) |\n|---|---:|---:|")
    for k, r in corridas.items():
        ev = [f for f in fuentes if f in r["pliegues"]]
        print(f"| {k} | {cumple[k]} / {len(ev)} | {r['agregado'].get('media_exactitud_balanceada_pliegues_multiclase')} |")


if __name__ == "__main__":
    main()
