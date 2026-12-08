import clsx from 'clsx'
import { forwardRef, useId, type InputHTMLAttributes, type ReactNode } from 'react'

interface Props extends InputHTMLAttributes<HTMLInputElement> {
  etiqueta: string
  error?: string
  ayuda?: string
  /** Elemento junto a la etiqueta (p. ej. el boton de ayuda de Nexo). */
  etiquetaExtra?: ReactNode
  /** Contenido a la derecha dentro del campo (p. ej. boton mostrar contrasena). */
  derecha?: ReactNode
}

/** Etiqueta + input + mensajes, con ids enlazados (aria-describedby / aria-invalid) para lectores de pantalla. */
export const Field = forwardRef<HTMLInputElement, Props>(function Field({ etiqueta, error, ayuda, etiquetaExtra, derecha, className, ...resto }, ref) {
  const id = useId()
  const descr = error ? `${id}-err` : ayuda ? `${id}-ayuda` : undefined
  return (
    <div className="space-y-1.5">
      <div className="flex items-start gap-2">
        <label htmlFor={id} className="block text-sm font-medium">
          {etiqueta}
        </label>
        {etiquetaExtra}
      </div>
      <div className="relative">
        <input
          {...resto}
          id={id}
          ref={ref}
          aria-invalid={error ? true : undefined}
          aria-describedby={descr}
          className={clsx(
            'h-11 w-full rounded-lg border bg-surface px-3 text-[15px] text-fg placeholder:text-fg-muted/70 transition',
            'hover:border-fg-muted focus:border-focus disabled:cursor-not-allowed disabled:opacity-60',
            error ? 'border-danger' : 'border-line-strong',
            derecha && 'pr-11',
            className,
          )}
        />
        {derecha && <div className="absolute inset-y-0 right-1 flex items-center">{derecha}</div>}
      </div>
      {error ? (
        <p id={`${id}-err`} role="alert" className="text-sm text-danger">
          {error}
        </p>
      ) : ayuda ? (
        <p id={`${id}-ayuda`} className="text-sm text-fg-muted">
          {ayuda}
        </p>
      ) : null}
    </div>
  )
})
