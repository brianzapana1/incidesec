import clsx from 'clsx'
import { CheckCircle2, CircleDot, Eye, Wrench, XCircle, type LucideIcon } from 'lucide-react'
import { useTranslation } from 'react-i18next'
import type { EstadoIncidente } from '../types'

const visual: Record<EstadoIncidente, { icono: LucideIcon; clase: string }> = {
  NUEVO: { icono: CircleDot, clase: 'text-accent' },
  EN_REVISION: { icono: Eye, clase: 'text-warn' },
  EN_TRATAMIENTO: { icono: Wrench, clase: 'text-brand' },
  CERRADO: { icono: CheckCircle2, clase: 'text-ok' },
  FALSO_POSITIVO: { icono: XCircle, clase: 'text-fg-muted' },
}

/** Estado = icono + texto + color; el color nunca es la unica señal. */
export function StateBadge({ estado }: { estado: EstadoIncidente }) {
  const { t } = useTranslation()
  const { icono: Icono, clase } = visual[estado]
  return (
    <span className={clsx('inline-flex items-center gap-1.5 whitespace-nowrap text-sm font-medium', clase)}>
      <Icono className="size-4" aria-hidden />
      {t(`incidents.states.${estado}`)}
    </span>
  )
}
