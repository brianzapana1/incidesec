import { describe, expect, it } from 'vitest'
import { CSP_AISLADO, documentoAislado, sanearHtml } from './htmlSeguro'

/** Vectores de ataque habituales con dominios reservados .invalid (no hay paginas reales). */
describe('sanearHtml (contenido no confiable)', () => {
  it('descarta scripts, estilos, iframes, formularios y objetos con su contenido', () => {
    const s = sanearHtml('<p>Hola</p><script>alert(1)</script><style>body{background:url(https://x.invalid/a)}</style><iframe src="https://x.invalid"></iframe>'
      + '<form action="https://x.invalid"><input name="pass"><button>Enviar</button></form><object data="x.swf"></object><svg><script>1</script></svg>')
    expect(s).toBe('<p>Hola</p>')
  })

  it('no conserva ningun atributo: sin eventos, href, src, style ni class', () => {
    const s = sanearHtml('<p onclick="x()" style="color:red" class="a" id="i">Texto</p><a href="javascript:alert(1)" onmouseover="x()">enlace</a>'
      + '<img src="https://track.invalid/p.gif" onerror="x()" alt="logo"><div data-x="1"><b>negrita</b></div>')
    expect(s).not.toMatch(/onclick|onmouseover|onerror|href|src=|style=|class=|id=|data-x|javascript:|track\.invalid/i)
    expect(s).toContain('<a>enlace</a>')
    expect(s).toContain('[imagen: logo]')
    expect(s).toContain('<b>negrita</b>')
  })

  it('un enlace con texto distinto del destino no deja navegar: solo queda el texto', () => {
    const s = sanearHtml('<a href="https://malo.invalid/robo">https://banco.invalid</a>')
    expect(s).toBe('<a>https://banco.invalid</a>')
  })

  it('conserva tablas y texto, y descarta etiquetas desconocidas dejando su texto', () => {
    expect(sanearHtml('<table><tr><td>1</td></tr></table><marquee>aviso</marquee>')).toBe('<table><tbody><tr><td>1</td></tr></tbody></table>aviso')
  })

  it('un mensaje roto o vacio no lanza', () => {
    expect(sanearHtml('')).toBe('')
    expect(() => sanearHtml('<<<<p><div><b>')).not.toThrow()
  })

  it('el documento aislado lleva la CSP restrictiva antes del contenido y nada del HTML original', () => {
    const d = documentoAislado('<img src="https://track.invalid/p.gif"><script>x()</script>texto')
    expect(d.indexOf(CSP_AISLADO)).toBeGreaterThan(0)
    expect(d.indexOf('Content-Security-Policy')).toBeLessThan(d.indexOf('<body>'))
    expect(d).not.toMatch(/track\.invalid|<script|<img/)
    expect(CSP_AISLADO).toContain("default-src 'none'")
    expect(CSP_AISLADO).not.toMatch(/img-src|script-src|connect-src/)
  })
})
