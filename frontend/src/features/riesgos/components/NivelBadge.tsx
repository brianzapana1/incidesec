import clsx from 'clsx'
import { CircleAlert, CircleCheck, CircleDot, CircleHelp, OctagonAlert, type LucideIcon } from 'lucide-react'
import { useTranslation } from 'react-i18next'

const ESTILO: Record<string, { icono: LucideIcon; clase: string }> = {
  BAJO: { icono: CircleCheck, clase: 'border-ok/50 text-ok' },
  MEDIO: { icono: CircleDot, clase: 'border-warn/50 text-warn' },
  ALTO: { icono: CircleAlert, clase: 'border-danger/50 text-danger' },
  CRITICO: { icono: OctagonAlert, clase: 'border-danger bg-danger text-brand-fg' },
}

/** El nivel va siempre como texto (traducido por codigo, con el codigo como respaldo) + icono: el color nunca es la unica senal. */
export function NivelBadge({ nivel }: { nivel: string }) {
  const { t } = useTranslation()
  const { icono: Icono, clase } = ESTILO[nivel] ?? { icono: CircleHelp, clase: 'border-line-strong text-fg' }
  return (
    <span className={clsx('inline-flex items-center gap-1 rounded-md border px-2 py-0.5 text-xs font-semibold', clase)}>
      <Icono className="size-3.5" aria-hidden />
      {t(`risk.levels.${nivel}`, { defaultValue: nivel })}
    </span>
  )
}
