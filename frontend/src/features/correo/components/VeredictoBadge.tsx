import clsx from 'clsx'
import { CircleHelp, ShieldAlert, ShieldCheck, type LucideIcon } from 'lucide-react'
import { useTranslation } from 'react-i18next'
import type { VeredictoCorreo } from '../types'

const visual: Record<string, { icono: LucideIcon; clase: string }> = {
  ENTREGAR: { icono: ShieldCheck, clase: 'text-ok' },
  RETENER_LIBERABLE: { icono: ShieldCheck, clase: 'text-warn' },
  RETENER_NO_LIBERABLE: { icono: ShieldAlert, clase: 'text-danger' },
  BLOQUEAR: { icono: ShieldAlert, clase: 'text-danger' },
}

/** Veredicto = icono + texto + color. Sin veredicto (null) se dice «sin veredicto»: nunca se presenta como aprobado. */
/** porPolitica: sin veredicto pero retenido por una politica concluyente (IA 1 se abstuvo): se muestra como tal, no como «sin veredicto». */
export function VeredictoBadge({ veredicto, porPolitica }: { veredicto: VeredictoCorreo | null | undefined; porPolitica?: boolean }) {
  const { t } = useTranslation()
  const v = (veredicto && visual[veredicto]) || { icono: CircleHelp, clase: 'text-fg-muted' }
  const Icono = v.icono
  return (
    <span className={clsx('inline-flex items-center gap-1.5 whitespace-nowrap text-sm font-medium', v.clase)}>
      <Icono className="size-4" aria-hidden />
      {veredicto ? t(`mail.eval.verdicts.${veredicto}`, { defaultValue: veredicto }) : porPolitica ? t('mail.eval.heldByPolicy') : t('mail.eval.noVerdict')}
    </span>
  )
}
