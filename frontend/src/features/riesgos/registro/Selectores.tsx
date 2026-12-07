import { useQuery } from '@tanstack/react-query'
import { useState } from 'react'
import { useTranslation } from 'react-i18next'
import { fechaHora } from '@/shared/lib/format'
import { registroExtra } from './registroApi'

const campo = 'h-10 rounded-lg border border-line-strong bg-surface px-3 text-sm'

/** Busca personas ACTIVAS de la organizacion de la sesion y devuelve su id: la persona nunca escribe un identificador. */
export function SelectorResponsable({ valor, onElegir }: { valor: string; onElegir: (id: string) => void }) {
  const { t } = useTranslation()
  const [q, setQ] = useState('')
  const lista = useQuery({ queryKey: ['riesgos', 'registro', 'responsables', q], queryFn: () => registroExtra.responsables(q), retry: false })
  return (
    <div className="space-y-1">
      <input aria-label={t('risk.registry.ownerSearch')} placeholder={t('risk.registry.ownerSearch')} value={q} onChange={(e) => setQ(e.target.value)} className={`${campo} w-full`} />
      <select aria-label={t('risk.registry.owner')} value={valor} onChange={(e) => onElegir(e.target.value)} className={`${campo} w-full`}>
        <option value="">{t('risk.registry.ownerNone')}</option>
        {lista.data?.map((p) => <option key={p.id} value={p.id}>{p.nombre} · {p.correo}</option>)}
      </select>
    </div>
  )
}

/** Evidencias VIGENTES o RETENIDAS de los incidentes vinculados al riesgo (las unicas aceptadas por el servidor). Exige EVIDENCIAS_LEER; sin el, lo explica. */
export function SelectorEvidencia({ riesgoId, valor, onElegir, permitido }: { riesgoId: string; valor: string; onElegir: (id: string) => void; permitido: boolean }) {
  const { t } = useTranslation()
  const lista = useQuery({ queryKey: ['riesgos', 'registro', 'evidencias', riesgoId], queryFn: () => registroExtra.evidencias(riesgoId), enabled: permitido, retry: false })
  if (!permitido) return <p className="text-xs text-fg-muted">{t('risk.registry.evidenceNoPermission')}</p>
  return (
    <div className="space-y-1">
      <select aria-label={t('risk.registry.evidence')} value={valor} onChange={(e) => onElegir(e.target.value)} className={`${campo} w-full`}>
        <option value="">{t('risk.registry.evidenceNone')}</option>
        {lista.data?.map((e) => <option key={e.id} value={e.id}>{e.incidenteCodigo} · {e.nombre} · {fechaHora(e.creadaAt)}</option>)}
      </select>
      {lista.data?.length === 0 && <p className="text-xs text-fg-muted">{t('risk.registry.evidenceEmpty')}</p>}
    </div>
  )
}
