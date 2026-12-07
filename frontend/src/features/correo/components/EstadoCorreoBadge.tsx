import clsx from 'clsx'
import { Ban, CircleAlert, CircleCheck, CircleHelp, CirclePause, Hourglass, LockOpen, Send, UserCheck, type LucideIcon } from 'lucide-react'
import { useTranslation } from 'react-i18next'
import type { EstadoCorreo } from '../lib/estadoCorreo'

// Paleta unica (solo tokens): entregado verde, retenido ambar, liberado azul, bloqueado rojo, pendiente de evaluacion violeta, error gris.
const ESTILO: Record<EstadoCorreo, { icono: LucideIcon; clase: string }> = {
  ENTREGADO: { icono: CircleCheck, clase: 'border-ok/50 bg-ok/10 text-ok' },
  RETENIDO: { icono: CirclePause, clase: 'border-warn/50 bg-warn/10 text-warn' },
  RETENIDO_POLITICA: { icono: CirclePause, clase: 'border-warn/50 bg-warn/10 text-warn' },
  SOLICITUD_PENDIENTE: { icono: UserCheck, clase: 'border-dashed border-warn bg-warn/15 text-warn' },
  LIBERACION_AUTORIZADA: { icono: Send, clase: 'border-dashed border-accent bg-accent/10 text-accent' },
  LIBERADO: { icono: LockOpen, clase: 'border-accent/50 bg-accent/10 text-accent' },
  BLOQUEADO: { icono: Ban, clase: 'border-danger/60 bg-danger/10 text-danger' },
  PENDIENTE_EVALUACION: { icono: Hourglass, clase: 'border-violet/50 bg-violet/10 text-violet' },
  INCIERTA_REVISION: { icono: CircleHelp, clase: 'border-dashed border-violet bg-violet/15 text-violet' },
  ERROR: { icono: CircleAlert, clase: 'border-line-strong bg-surface-2 text-fg-muted' },
}

/** Estado = icono + texto + color: el color nunca es la unica senal. `detalle` aclara el matiz (p. ej. entregado despues de una liberacion). */
export function EstadoCorreoBadge({ estado, detalle, entregado }: { estado: EstadoCorreo; detalle?: string; entregado?: boolean }) {
  const { t } = useTranslation()
  const { icono: Icono, clase: base } = ESTILO[estado]
  const clase = estado === 'LIBERADO' && entregado ? 'border-brand/60 bg-brand/10 text-brand' : base // liberado y ENTREGADO: verde azulado
  return (
    <span className={clsx('inline-flex items-center gap-1 rounded-md border px-2 py-0.5 text-xs font-semibold', clase)} data-estado={estado} title={detalle}>
      <Icono className="size-3.5" aria-hidden />
      {t(`mail.state.${estado}`)}
    </span>
  )
}
