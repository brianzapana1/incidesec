import type { ReactNode } from 'react'

/**
 * Markdown MINIMO y seguro para las respuestas del asistente: parrafos, titulos (#), listas (- * 1.), **negrita** y `codigo`.
 * Solo crea elementos React con texto (React escapa): nunca HTML crudo, enlaces ni imagenes del modelo.
 */
function enLinea(texto: string, clave: string): ReactNode[] {
  return texto.split(/(\*\*[^*\n]+\*\*|`[^`\n]+`)/g).map((t, i) => {
    if (t.startsWith('**') && t.endsWith('**') && t.length > 4) return <strong key={`${clave}-${i}`}>{t.slice(2, -2)}</strong>
    if (t.startsWith('`') && t.endsWith('`') && t.length > 2) return <code key={`${clave}-${i}`} className="rounded bg-surface-2 px-1 font-mono text-[0.85em]">{t.slice(1, -1)}</code>
    return t
  })
}

type Bloque = { tipo: 'p' | 'h'; texto: string } | { tipo: 'ul' | 'ol'; items: string[] }

function bloques(texto: string): Bloque[] {
  const out: Bloque[] = []
  let parrafo: string[] = []
  const cerrar = () => {
    if (parrafo.length) out.push({ tipo: 'p', texto: parrafo.join('\n') })
    parrafo = []
  }
  for (const linea of texto.replace(/\r\n/g, '\n').split('\n')) {
    const l = linea.trimEnd()
    const h = /^#{1,4}\s+(.+)$/.exec(l)
    const ul = /^\s*[-*•]\s+(.+)$/.exec(l)
    const ol = /^\s*\d{1,2}[.)]\s+(.+)$/.exec(l)
    const ultimo = out[out.length - 1]
    if (!l.trim()) cerrar()
    else if (h) { cerrar(); out.push({ tipo: 'h', texto: h[1] }) }
    else if (ul || ol) {
      cerrar()
      const tipo = ul ? 'ul' : 'ol'
      const item = (ul ?? ol)![1]
      if (ultimo && ultimo.tipo === tipo && 'items' in ultimo) ultimo.items.push(item)
      else out.push({ tipo, items: [item] })
    } else parrafo.push(l)
  }
  cerrar()
  return out
}

export function TextoMarkdown({ texto }: { texto: string }) {
  return (
    <div className="space-y-2 break-words">
      {bloques(texto).map((b, i) => {
        if (b.tipo === 'h') return <p key={i} className="font-semibold">{enLinea(b.texto, `h${i}`)}</p>
        if (b.tipo === 'p') return <p key={i} className="whitespace-pre-wrap">{enLinea(b.texto, `p${i}`)}</p>
        if (!('items' in b)) return null
        const Lista = b.tipo === 'ul' ? 'ul' : 'ol'
        return (
          <Lista key={i} className={b.tipo === 'ul' ? 'list-disc space-y-1 pl-5' : 'list-decimal space-y-1 pl-5'}>
            {b.items.map((it, j) => <li key={j}>{enLinea(it, `l${i}-${j}`)}</li>)}
          </Lista>
        )
      })}
    </div>
  )
}
