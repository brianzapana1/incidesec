import clsx from 'clsx'

/** Interruptor accesible (role=switch). No cambia nada por si solo: solo avisa al padre, que pide confirmacion antes de tocar el servidor. */
export function Interruptor({ marcado, etiqueta, texto, disabled, alCambiar }: { marcado: boolean; etiqueta: string; texto: string; disabled?: boolean; alCambiar: () => void }) {
  return (
    <span className="inline-flex items-center gap-2 text-sm">
      <button type="button" role="switch" aria-checked={marcado} aria-label={etiqueta} disabled={disabled} onClick={alCambiar}
        className={clsx('relative inline-flex h-6 w-11 shrink-0 items-center rounded-full border border-line-strong transition focus-visible:outline-2 focus-visible:outline-offset-2',
          'disabled:cursor-not-allowed disabled:opacity-55', marcado ? 'bg-brand' : 'bg-surface-2')}>
        <span aria-hidden className={clsx('inline-block size-4 rounded-full bg-surface shadow transition-transform', marcado ? 'translate-x-6' : 'translate-x-1')} />
      </button>
      <span aria-hidden>{texto}</span>
    </span>
  )
}
