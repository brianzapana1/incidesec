import { ArrowLeft } from 'lucide-react'
import { useLocation, useNavigate } from 'react-router-dom'

interface Props {
  /** Ruta de respaldo cuando no hay una pantalla anterior de la aplicacion. */
  fallback: string
  children: string
}

/**
 * Boton secundario "Volver". Retrocede en el historial solo si hay una entrada anterior dentro de la
 * aplicacion (location.key distinto de 'default'); si se abrio la URL directamente, va a `fallback`.
 */
export function BackButton({ fallback, children }: Props) {
  const navigate = useNavigate()
  const { key } = useLocation()
  return (
    <button
      type="button"
      onClick={() => (key !== 'default' ? navigate(-1) : navigate(fallback, { replace: true }))}
      className="inline-flex h-10 items-center gap-2 rounded-lg border border-line-strong bg-surface px-3.5 text-sm font-medium text-fg hover:bg-surface-2"
    >
      <ArrowLeft className="size-4" aria-hidden />
      {children}
    </button>
  )
}
