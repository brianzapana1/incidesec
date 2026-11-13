import type { ReactNode } from 'react'
import { useTranslation } from 'react-i18next'
import { Link } from 'react-router-dom'

/**
 * Markdown MINIMO y seguro para las respuestas del asistente: parrafos, titulos (#), listas (- * 1.), **negrita**, `codigo` y bloques
 * ``` (el servidor solo los deja si el usuario pidio un ejemplo; uno sin cerrar se cierra al final del texto).
 * Solo crea elementos React con texto (React escapa): nunca HTML crudo, enlaces ni imagenes del modelo. Una cita [INC-n] solo se vuelve
 * enlace si el SERVIDOR la verifico (enlaces = referencias de la respuesta): la ruta la arma la interfaz, nunca el modelo.
 */
type Enlaces = Record<string, string>

function enLinea(texto: string, clave: string, enlaces: Enlaces = {}): ReactNode[] {
  return texto.split(/(\*\*[^*\n]+\*\*|`[^`\n]+`|\[INC-\d{1,12}\])/g).map((t, i) => {
    const cita = /^\[(INC-\d{1,12})\]$/.exec(t)
    if (cita && enlaces[cita[1]]) {
      return <Link key={`${clave}-${i}`} to={`/incidentes/${encodeURIComponent(enlaces[cita[1]])}`} className="font-mono underline underline-offset-2">{cita[1]}</Link>
    }
    if (t.startsWith('**') && t.endsWith('**') && t.length > 4) return <strong key={`${clave}-${i}`}>{t.slice(2, -2)}</strong>
    if (t.startsWith('`') && t.endsWith('`') && t.length > 2) return <code key={`${clave}-${i}`} className="rounded bg-surface-2 px-1 font-mono text-[0.85em]">{t.slice(1, -1)}</code>
    return t
  })
}

type Bloque = { tipo: 'p' | 'h' | 'pre'; texto: string } | { tipo: 'ul' | 'ol'; items: string[]; inicio?: number }

function bloques(texto: string): Bloque[] {
  const out: Bloque[] = []
  let parrafo: string[] = []
  let codigo: string[] | null = null
  const cerrar = () => {
    if (parrafo.length) out.push({ tipo: 'p', texto: parrafo.join('\n') })
    parrafo = []
  }
  for (const linea of texto.replace(/\r\n/g, '\n').split('\n')) {
    if (/^\s*```/.test(linea)) {
      if (codigo) { out.push({ tipo: 'pre', texto: codigo.join('\n') }); codigo = null } else { cerrar(); codigo = [] }
      continue
    }
    if (codigo) { codigo.push(linea); continue }
    const l = linea.trimEnd()
    const h = /^#{1,4}\s+(.+)$/.exec(l)
    const ul = /^\s*[-*•]\s+(.+)$/.exec(l)
    const ol = /^\s*(\d{1,2})[.)]\s+(.+)$/.exec(l)
    if (!l.trim()) cerrar()
    else if (h) { cerrar(); out.push({ tipo: 'h', texto: h[1] }) }
    else if (ul || ol) {
      const habiaParrafo = parrafo.length > 0
      cerrar()
      const tipo = ul ? 'ul' : 'ol'
      const item = ul ? ul[1] : ol![2]
      const ultimo = out[out.length - 1] // despues de cerrar(): un parrafo o titulo intermedio corta la lista (no se reordena)
      if (!habiaParrafo && ultimo && ultimo.tipo === tipo && 'items' in ultimo) ultimo.items.push(item)
      else out.push({ tipo, items: [item], inicio: ol ? Number(ol[1]) : undefined })
    } else parrafo.push(l)
  }
  if (codigo) out.push({ tipo: 'pre', texto: codigo.join('\n') })
  cerrar()
  return out
}

export function TextoMarkdown({ texto, enlaces }: { texto: string; enlaces?: Enlaces }) {
  const { t } = useTranslation()
  return (
    <div className="space-y-2 break-words">
      {bloques(texto).map((b, i) => {
        if (b.tipo === 'h') return <h3 key={i} className="text-sm font-semibold">{enLinea(b.texto, `h${i}`, enlaces)}</h3>
        if (b.tipo === 'p') return <p key={i} className="whitespace-pre-wrap">{enLinea(b.texto, `p${i}`, enlaces)}</p>
        if (b.tipo === 'pre') return <pre key={i} tabIndex={0} aria-label={t('chat.codeBlock')} className="overflow-x-auto rounded-lg bg-surface-2 p-3 font-mono text-xs"><code>{b.texto}</code></pre>
        if (!('items' in b)) return null
        const Lista = b.tipo === 'ul' ? 'ul' : 'ol'
        return (
          <Lista key={i} start={b.tipo === 'ol' && b.inicio && b.inicio > 1 ? b.inicio : undefined} className={b.tipo === 'ul' ? 'list-disc space-y-1 pl-5' : 'list-decimal space-y-1 pl-5'}>
            {b.items.map((it, j) => <li key={j}>{enLinea(it, `l${i}-${j}`, enlaces)}</li>)}
          </Lista>
        )
      })}
    </div>
  )
}
