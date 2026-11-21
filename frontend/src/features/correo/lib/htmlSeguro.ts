/**
 * HTML de un correo = contenido NO CONFIABLE. Defensa en capas (ninguna depende de otra):
 *  1. Este saneador por LISTA BLANCA con el analizador inerte del navegador (DOMParser: no ejecuta scripts ni carga recursos al analizar).
 *     Solo sobreviven etiquetas de texto y tablas, SIN ningun atributo: sin href, src, style, class ni eventos. Un enlace queda como texto;
 *     las imagenes se sustituyen por su texto alternativo (nunca se pide una imagen externa). script/style/iframe/object/form... se descartan
 *     con su contenido.
 *  2. El resultado va en un iframe con `sandbox=""` (sin scripts, sin mismo origen, sin formularios, sin ventanas) y
 *  3. una politica CSP `default-src 'none'` dentro del propio documento (ni imagenes, ni estilos, ni fuentes, ni conexiones).
 * Sin dependencias nuevas.
 */
const PERMITIDAS = new Set(['p', 'br', 'div', 'span', 'b', 'strong', 'i', 'em', 'u', 'ul', 'ol', 'li', 'table', 'thead', 'tbody', 'tfoot', 'tr', 'td', 'th',
  'h1', 'h2', 'h3', 'h4', 'h5', 'h6', 'blockquote', 'pre', 'code', 'hr', 'a', 'small', 'sub', 'sup'])
// su contenido tampoco es texto legible para la persona: se descarta entero
const DESCARTAR_CON_CONTENIDO = new Set(['script', 'style', 'iframe', 'frame', 'frameset', 'object', 'embed', 'applet', 'noscript', 'template', 'svg', 'math',
  'head', 'title', 'meta', 'link', 'base', 'form', 'input', 'button', 'select', 'textarea', 'audio', 'video', 'canvas', 'map'])

export const CSP_AISLADO = "default-src 'none'; style-src 'unsafe-inline'; base-uri 'none'; form-action 'none'"

function copiar(origen: Node, destino: Node, doc: Document): void {
  origen.childNodes.forEach((n) => {
    if (n.nodeType === Node.TEXT_NODE) {
      destino.appendChild(doc.createTextNode(n.textContent ?? ''))
    } else if (n.nodeType === Node.ELEMENT_NODE) {
      const el = n as Element
      const etiqueta = el.tagName.toLowerCase()
      if (etiqueta === 'img') {
        const alt = el.getAttribute('alt')
        if (alt) destino.appendChild(doc.createTextNode(`[imagen: ${alt}]`))
        else destino.appendChild(doc.createTextNode('[imagen]'))
      } else if (DESCARTAR_CON_CONTENIDO.has(etiqueta)) {
        // se omite
      } else if (PERMITIDAS.has(etiqueta)) {
        const nuevo = doc.createElement(etiqueta) // sin atributos
        copiar(el, nuevo, doc)
        destino.appendChild(nuevo)
      } else {
        copiar(el, destino, doc) // etiqueta desconocida: se conserva solo su texto
      }
    }
  })
}

/** Devuelve HTML saneado (cadena), nunca el original. */
export function sanearHtml(crudo: string): string {
  const entrada = new DOMParser().parseFromString(crudo, 'text/html')
  const salida = document.implementation.createHTMLDocument('')
  copiar(entrada.body, salida.body, salida)
  return salida.body.innerHTML
}

/** Documento completo para `srcdoc`: CSP restrictiva primero, estilo neutro propio y el cuerpo ya saneado. */
export function documentoAislado(crudo: string): string {
  return `<!doctype html><html><head><meta charset="utf-8"><meta http-equiv="Content-Security-Policy" content="${CSP_AISLADO}">`
    + '<style>body{font:14px/1.5 system-ui,sans-serif;margin:12px;color:#222;background:#fff;overflow-wrap:anywhere}table{border-collapse:collapse}td,th{border:1px solid #ccc;padding:4px}</style>'
    + `</head><body>${sanearHtml(crudo)}</body></html>`
}
