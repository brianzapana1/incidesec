"""S114: regresion de los 40 correos fisicos del propietario contra uno o varios modelos (ninguno se usa para entrenar).
Entrada: CSV UTF-8 con columnas id, etiqueta (LEGITIMO|SPAM|PHISHING), asunto, cuerpo, satisfactorio (si|no: lo que anoto el propietario con el modelo actual).
Un candidato solo es aceptable si NINGUN caso 'satisfactorio=si' del modelo base deja de acertar (clase correcta, sin abstencion).
Uso (desde ia/): python datos/propio/regresion_40.py <entrada.csv> <salida.md> base=<ruta_modelo> candidato=<ruta_modelo> [...]"""
import csv
import sys
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parents[2]))
from incidesec_ia.correo import cargar_multiclase  # noqa: E402


def main():
    entrada, salida, *mods = sys.argv[1:]
    filas = list(csv.DictReader(open(entrada, encoding="utf-8", newline="")))
    modelos = {n: cargar_multiclase(r, permitir_ensayo=True) for n, r in (a.split("=", 1) for a in mods)}
    nombres = list(modelos)
    out = [f"# Regresion de {len(filas)} correos fisicos\n", "| id | etiqueta | satisfactorio | " + " | ".join(nombres) + " |", "|---|---|---|" + "---|" * len(nombres)]
    deterioros = {n: [] for n in nombres[1:]}
    aciertos = {n: 0 for n in nombres}
    for f in filas:
        res = {}
        for n, m in modelos.items():
            r = m.clasificar(f["asunto"], f["cuerpo"])
            c = r["categoria"] or "ABSTIENE"
            res[n] = f"{c[:3]} ({r['margenes']['top1_top2']:.2f})"
            aciertos[n] += c == f["etiqueta"]
            if n != nombres[0] and f["satisfactorio"].strip().lower() == "si" and c != f["etiqueta"]:
                deterioros[n].append(f["id"])
        out.append(f"| {f['id']} | {f['etiqueta'][:3]} | {f['satisfactorio']} | " + " | ".join(res[n] for n in nombres) + " |")
    out.append("\n## Resumen")
    for n in nombres:
        out.append(f"- {n}: {aciertos[n]}/{len(filas)} clasificados con la clase esperada" + (f"; DETERIORA {deterioros[n]}" if n in deterioros and deterioros[n] else "; sin deterioros" if n in deterioros else " (base)"))
    Path(salida).write_text("\n".join(out) + "\n", encoding="utf-8")
    print("\n".join(out))


if __name__ == "__main__":
    main()
