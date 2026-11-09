import clsx from 'clsx'
import { AlertCircle, CheckCircle2, Info } from 'lucide-react'
import type { ReactNode } from 'react'
import { useTranslation } from 'react-i18next'

type Tipo = 'error' | 'info' | 'ok'
const iconos = { error: AlertCircle, info: Info, ok: CheckCircle2 }
const estilos: Record<Tipo, string> = {
  error: 'border-danger/40 bg-danger-bg text-danger',
  info: 'border-line bg-surface-2 text-fg',
  ok: 'border-ok/40 bg-surface-2 text-ok',
}

/** El icono acompaña siempre al color: el significado no depende solo del tono. role=alert solo para errores. */
export function Alert({ tipo = 'info', children, referencia }: { tipo?: Tipo; children: ReactNode; referencia?: string }) {
  const { t } = useTranslation()
  const Icono = iconos[tipo]
  return (
    <div role={tipo === 'error' ? 'alert' : 'status'} className={clsx('flex gap-3 rounded-lg border px-3.5 py-3 text-sm', estilos[tipo])}>
      <Icono className="mt-0.5 size-4 shrink-0" aria-hidden />
      <div className="min-w-0">
        <p>{children}</p>
        {referencia && <p className="mt-1 font-mono text-xs opacity-80">{t('errors.reference', { id: referencia })}</p>}
      </div>
    </div>
  )
}
