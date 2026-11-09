import { useId, type ReactNode } from 'react'

/** Casilla con rol "switch": etiqueta, descripcion enlazada y estado accesible. */
export function Interruptor({ etiqueta, ayuda, marcado, alCambiar, deshabilitado }: {
  etiqueta: string
  ayuda?: ReactNode
  marcado: boolean
  alCambiar: (v: boolean) => void
  deshabilitado?: boolean
}) {
  const id = useId()
  return (
    <div className="flex items-start gap-3">
      <input id={id} type="checkbox" role="switch" checked={marcado} disabled={deshabilitado} aria-describedby={ayuda ? `${id}-d` : undefined}
        onChange={(e) => alCambiar(e.target.checked)} className="mt-0.5 size-5 shrink-0 accent-brand disabled:cursor-not-allowed disabled:opacity-60" />
      <div className="min-w-0 text-sm">
        <label htmlFor={id} className="font-medium">{etiqueta}</label>
        {ayuda && <div id={`${id}-d`} className="text-fg-muted">{ayuda}</div>}
      </div>
    </div>
  )
}
