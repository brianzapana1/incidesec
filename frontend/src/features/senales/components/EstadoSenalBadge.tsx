import clsx from 'clsx'
import { CircleDot, Eye, Link2, XCircle, type LucideIcon } from 'lucide-react'
import { useTranslation } from 'react-i18next'
import type { EstadoSenal } from '../types'

const visual: Record<EstadoSenal, { icono: LucideIcon; clase: string }> = {
  PENDIENTE: { icono: CircleDot, clase: 'text-accent' },
  REVISADA: { icono: Eye, clase: 'text-warn' },
  DESCARTADA: { icono: XCircle, clase: 'text-fg-muted' },
  FALSO_POSITIVO: { icono: XCircle, clase: 'text-fg-muted' },
  ASOCIADA: { icono: Link2, clase: 'text-ok' },
}

/** Estado = icono + texto + color; el color nunca es la unica señal. */
export function EstadoSenalBadge({ estado }: { estado: EstadoSenal }) {
  const { t } = useTranslation()
  const v = visual[estado] ?? { icono: CircleDot, clase: 'text-fg-muted' }
  const Icono = v.icono
  return (
    <span className={clsx('inline-flex items-center gap-1.5 whitespace-nowrap text-sm font-medium', v.clase)}>
      <Icono className="size-4" aria-hidden />
      {t(`senales.states.${estado}`, { defaultValue: estado })}
    </span>
  )
}
