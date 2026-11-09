import clsx from 'clsx'
import { Check, ChevronDown } from 'lucide-react'
import { useEffect, useId, useRef, useState, type ComponentType } from 'react'

export interface OpcionMenu<T extends string> {
  valor: T
  etiqueta: string
  /** Idioma del texto de la opcion (para lectores de pantalla). */
  lang?: string
}

interface Props<T extends string> {
  /** Nombre del control, p. ej. "Idioma". El nombre accesible del boton es "Idioma: Espanol". */
  nombre: string
  icono: ComponentType<{ className?: string; 'aria-hidden'?: boolean }>
  valor: T
  opciones: OpcionMenu<T>[]
  alElegir: (v: T) => void
  /** Ancho fijo del boton (clase Tailwind): evita que el encabezado se mueva al cambiar de idioma. */
  ancho: string
}

/** Boton con menu desplegable de seleccion unica (patron menu button + menuitemradio). */
export function MenuSelector<T extends string>({ nombre, icono: Icono, valor, opciones, alElegir, ancho }: Props<T>) {
  const [abierto, setAbierto] = useState(false)
  const raiz = useRef<HTMLDivElement>(null)
  const boton = useRef<HTMLButtonElement>(null)
  const id = useId()
  const actual = opciones.find((o) => o.valor === valor)

  useEffect(() => {
    if (!abierto) return
    raiz.current?.querySelector<HTMLElement>('[aria-checked="true"]')?.focus()
    const fuera = (e: PointerEvent) => !raiz.current?.contains(e.target as Node) && setAbierto(false)
    document.addEventListener('pointerdown', fuera)
    return () => document.removeEventListener('pointerdown', fuera)
  }, [abierto])

  const cerrar = () => {
    setAbierto(false)
    boton.current?.focus()
  }
  const alTeclear = (e: React.KeyboardEvent) => {
    const items = Array.from(raiz.current?.querySelectorAll<HTMLElement>('[role="menuitemradio"]') ?? [])
    const i = items.indexOf(document.activeElement as HTMLElement)
    if (e.key === 'Escape') { e.preventDefault(); cerrar() }
    else if (e.key === 'Tab') setAbierto(false)
    else if (e.key === 'ArrowDown') { e.preventDefault(); items[(i + 1) % items.length]?.focus() }
    else if (e.key === 'ArrowUp') { e.preventDefault(); items[(i - 1 + items.length) % items.length]?.focus() }
    else if (e.key === 'Home') { e.preventDefault(); items[0]?.focus() }
    else if (e.key === 'End') { e.preventDefault(); items[items.length - 1]?.focus() }
  }

  return (
    <div ref={raiz} className="relative" onKeyDown={alTeclear}>
      <button
        ref={boton}
        type="button"
        aria-haspopup="menu"
        aria-expanded={abierto}
        aria-controls={abierto ? id : undefined}
        aria-label={`${nombre}: ${actual?.etiqueta ?? ''}`}
        onClick={() => setAbierto((a) => !a)}
        className={clsx('inline-flex h-9 items-center justify-between gap-2 rounded-lg border border-line-strong bg-surface px-2.5 text-sm font-medium text-fg hover:bg-surface-2', ancho)}
      >
        <span className="flex min-w-0 items-center gap-2">
          <Icono className="size-4 shrink-0 text-fg-muted" aria-hidden />
          <span className="truncate">{actual?.etiqueta}</span>
        </span>
        <ChevronDown className={clsx('size-4 shrink-0 text-fg-muted', abierto && 'rotate-180')} aria-hidden />
      </button>
      {abierto && (
        <div id={id} role="menu" aria-label={nombre} className="absolute right-0 z-50 mt-1 min-w-full rounded-lg border border-line-strong bg-surface p-1 shadow-lg">
          {opciones.map((o) => (
            <button
              key={o.valor}
              type="button"
              role="menuitemradio"
              aria-checked={o.valor === valor}
              lang={o.lang}
              tabIndex={-1}
              onClick={() => { alElegir(o.valor); cerrar() }}
              className="flex h-9 w-full items-center justify-between gap-3 whitespace-nowrap rounded-md px-2.5 text-left text-sm text-fg hover:bg-surface-2"
            >
              {o.etiqueta}
              {o.valor === valor && <Check className="size-4 text-accent" aria-hidden />}
            </button>
          ))}
        </div>
      )}
    </div>
  )
}
