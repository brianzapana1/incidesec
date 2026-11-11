"""Graficas SVG deterministas (solo biblioteca estandar) generadas a partir de los informes de una corrida real.
Mismos datos -> mismos bytes (se publica su SHA-256 en el informe)."""
from __future__ import annotations

from xml.sax.saxutils import escape


def _svg(ancho, alto, cuerpo) -> str:
    return (f'<svg xmlns="http://www.w3.org/2000/svg" width="{ancho}" height="{alto}" viewBox="0 0 {ancho} {alto}" '
            f'font-family="sans-serif" font-size="11">\n<rect width="100%" height="100%" fill="#ffffff"/>\n{cuerpo}</svg>\n')


def matriz_confusion(etiquetas, normalizada, cruda, titulo) -> str:
    """Celdas: proporcion por fila (recall) con el conteo crudo entre parentesis. Escala de un solo tono (azul)."""
    n = len(etiquetas)
    celda, izq, arriba = 46, 190, 150
    partes = [f'<text x="10" y="18" font-size="13" font-weight="bold">{escape(titulo)}</text>',
              '<text x="10" y="34">Filas = clase real; columnas = prediccion; valor = proporcion de la fila (conteo)</text>']
    for j, e in enumerate(etiquetas):
        x = izq + j * celda + celda / 2
        partes.append(f'<text transform="translate({x},{arriba - 6}) rotate(-55)">{escape(e)}</text>')
    for i, e in enumerate(etiquetas):
        y = arriba + i * celda
        partes.append(f'<text x="{izq - 6}" y="{y + celda / 2 + 4}" text-anchor="end">{escape(e)}</text>')
        for j in range(n):
            v = normalizada[i][j]
            luz = int(255 - 200 * v)
            color = f"rgb({luz},{luz + int(30 * (1 - v))},255)" if v > 0 else "#f4f4f4"
            tinta = "#ffffff" if v > 0.55 else "#111111"
            x = izq + j * celda
            partes.append(f'<rect x="{x}" y="{y}" width="{celda - 2}" height="{celda - 2}" fill="{color}"/>')
            partes.append(f'<text x="{x + celda / 2 - 1}" y="{y + celda / 2}" text-anchor="middle" fill="{tinta}">{v:.2f}</text>')
            partes.append(f'<text x="{x + celda / 2 - 1}" y="{y + celda / 2 + 13}" text-anchor="middle" fill="{tinta}">({cruda[i][j]})</text>')
    return _svg(izq + n * celda + 20, arriba + n * celda + 20, "\n".join(partes) + "\n")


def cobertura_riesgo(curva, umbral_elegido, titulo) -> str:
    """Curva riesgo (eje Y) frente a cobertura (eje X), con el punto del umbral elegido en validacion."""
    ancho, alto, m = 520, 340, 50
    pts = [(c["cobertura"], c["riesgo"]) for c in curva if c["riesgo"] is not None]
    pts.sort()

    def xy(cob, rie):
        return m + cob * (ancho - 2 * m), alto - m - rie * (alto - 2 * m)

    partes = [f'<text x="10" y="18" font-size="13" font-weight="bold">{escape(titulo)}</text>',
              f'<line x1="{m}" y1="{alto - m}" x2="{ancho - m}" y2="{alto - m}" stroke="#333"/>',
              f'<line x1="{m}" y1="{m}" x2="{m}" y2="{alto - m}" stroke="#333"/>',
              f'<text x="{ancho / 2}" y="{alto - 12}" text-anchor="middle">cobertura (fraccion sin abstencion)</text>',
              f'<text transform="translate(14,{alto / 2}) rotate(-90)" text-anchor="middle">riesgo (error entre cubiertos)</text>']
    for k in range(6):
        v = k / 5
        x, _ = xy(v, 0)
        _, y = xy(0, v)
        partes.append(f'<text x="{x}" y="{alto - m + 14}" text-anchor="middle">{v:.1f}</text>')
        partes.append(f'<text x="{m - 6}" y="{y + 4}" text-anchor="end">{v:.1f}</text>')
    if pts:
        partes.append('<polyline fill="none" stroke="#1f5fbf" stroke-width="2" points="'
                      + " ".join(f"{xy(c, r)[0]:.1f},{xy(c, r)[1]:.1f}" for c, r in pts) + '"/>')
    elegido = next((c for c in curva if c["umbral"] == umbral_elegido and c["riesgo"] is not None), None)
    if elegido:
        x, y = xy(elegido["cobertura"], elegido["riesgo"])
        partes.append(f'<circle cx="{x:.1f}" cy="{y:.1f}" r="5" fill="#c0392b"/>')
        partes.append(f'<text x="{x + 8:.1f}" y="{y - 8:.1f}">umbral {umbral_elegido:.3f}</text>')
    return _svg(ancho, alto, "\n".join(partes) + "\n")
