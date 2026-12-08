import { useEffect, useRef, useState, type ReactNode } from 'react'
import { useTranslation } from 'react-i18next'
import { Button } from './Button'

interface Props {
  /** Total REAL de registros (del servidor, o de la lista completa si la pagina se corta en el cliente). */
  total: number
  /** Pagina actual, base 0. */
  pagina: number
  porPagina: number
  onPagina: (pagina: number) => void
  /** Alto minimo estimado de UN elemento (rem), solo hasta medir una pagina completa; despues se usa la medida real. */
  remPorElemento: number
  /** Texto accesible de la paginacion. */
  etiqueta: string
  /** true = la altura SE ADAPTA al contenido real (sin reservar el alto de una pagina completa): p. ej. «Mensajes retenidos» (decision del propietario, S105). */
  alturaAdaptable?: boolean
  children: ReactNode
}

/**
 * Listado con paginacion ARRIBA y ABAJO (ambos controles leen el mismo estado: no pueden desincronizarse) y altura estable: el contenedor conserva el alto de una pagina
 * completa para que la ultima pagina, mas corta, no encoja la seccion ni mueva los controles inferiores. No se insertan elementos ficticios ni se recorta nada: si el contenido
 * crece (detalles abiertos, pantalla pequena), el contenedor crece. Sin mas de una pagina no se muestran controles ni se reserva altura.
 */
export function ListaPaginada({ total, pagina, porPagina, onPagina, remPorElemento, etiqueta, alturaAdaptable = false, children }: Props) {
  const { t } = useTranslation()
  const paginas = Math.max(1, Math.ceil(total / porPagina))
  const actual = Math.min(Math.max(0, pagina), paginas - 1)
  const desde = total === 0 ? 0 : actual * porPagina + 1
  const hasta = Math.min(total, (actual + 1) * porPagina)
  const completa = hasta - desde + 1 === porPagina
  const interior = useRef<HTMLDivElement>(null)
  const [medida, setMedida] = useState<number | null>(null)

  useEffect(() => {
    const el = interior.current
    if (!el || !completa || paginas <= 1) return
    const leer = () => { if (el.offsetHeight > 0) setMedida(el.offsetHeight) }
    leer()
    if (typeof ResizeObserver === 'undefined') return
    const ro = new ResizeObserver(leer)
    ro.observe(el)
    return () => ro.disconnect()
  }, [completa, paginas, actual])

  const controles = (
    <nav aria-label={`${etiqueta} · ${t('mail.pager.range', { desde, hasta, total })}`} className="flex flex-wrap items-center justify-between gap-2 text-sm">
      <span className="text-fg-muted">{t('mail.pager.range', { desde, hasta, total })} · {t('mail.pager.page', { n: actual + 1, total: paginas })}</span>
      <span className="flex gap-2">
        <Button variante="secondary" className="h-8 px-2" disabled={actual <= 0} onClick={() => onPagina(actual - 1)}>{t('mail.pager.prev')}</Button>
        <Button variante="secondary" className="h-8 px-2" disabled={actual >= paginas - 1} onClick={() => onPagina(actual + 1)}>{t('mail.pager.next')}</Button>
      </span>
    </nav>
  )
  if (paginas <= 1) return <>{children}</>
  const minimo = medida != null ? `${medida}px` : `${remPorElemento * porPagina}rem`
  return (
    <div className="space-y-2">
      {controles}
      <div style={{ minHeight: completa || alturaAdaptable ? undefined : minimo }}>
        <div ref={interior}>{children}</div>
      </div>
      {controles}
    </div>
  )
}
