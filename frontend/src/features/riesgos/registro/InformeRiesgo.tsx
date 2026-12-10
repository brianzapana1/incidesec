import { useQuery } from '@tanstack/react-query'
import { Printer } from 'lucide-react'
import { useTranslation } from 'react-i18next'
import { useConfiguracionOrg, useLogoOrg } from '@/features/organizacion/hooks/useOrganizacion'
import { mensajeDeError } from '@/shared/lib/errores'
import { fechaHora } from '@/shared/lib/format'
import { Alert } from '@/shared/ui/Alert'
import { Button } from '@/shared/ui/Button'
import { NivelBadge } from '../components/NivelBadge'
import { registroExtra, type Valor } from './registroApi'

function Celda({ v }: { v: Valor | null }) {
  return v ? <span className="inline-flex items-center gap-1.5"><span className="font-mono">{v.probabilidad}×{v.impacto}={v.valor}</span><NivelBadge nivel={v.nivel} /></span> : <span className="text-fg-muted">—</span>
}

/**
 * Informe consolidado de UN riesgo del registro: incidente(s) vinculados, valoracion inherente/residual/objetivo (calculadas por el servidor), controles con responsable,
 * fechas y evidencia, aprobacion e historial de auditoria. Reutiliza el mecanismo de informe imprimible del consolidado de incidentes (encabezado con logo y nombre de la
 * organizacion + impresion del navegador): no agrega infraestructura. Solo muestra lo que el servidor devuelve para la organizacion de la sesion.
 */
export function InformeRiesgo({ id }: { id: string }) {
  const { t } = useTranslation()
  const org = useConfiguracionOrg()
  const logo = useLogoOrg(org.data?.logoVersion)
  const q = useQuery({ queryKey: ['riesgos', 'registro', 'informe', id], queryFn: () => registroExtra.informe(id), retry: false })
  if (q.isError) return <Alert tipo="error">{mensajeDeError(q.error, t).texto}</Alert>
  const i = q.data
  if (!i) return <p className="text-sm text-fg-muted">{t('common.loading')}</p>
  const r = i.riesgo
  return (
    <article aria-label={t('risk.registry.report.title')} className="informe-impresion space-y-4 rounded-xl border border-line bg-surface p-4 text-sm print:border-0 print:p-0">
      <header className="flex items-center justify-between gap-3 border-b border-line pb-3">
        <div className="flex items-center gap-3">
          {logo.data && <img src={logo.data} alt="" className="h-10 w-auto" />}
          <div><p className="font-semibold">{org.data?.nombreVisible ?? ''}</p><h3 className="text-base font-semibold">{t('risk.registry.report.title')} · {r.codigo}</h3></div>
        </div>
        <Button variante="secondary" className="print:hidden" onClick={() => window.print()}><Printer className="size-4" aria-hidden /> {t('risk.consolidated.print')}</Button>
      </header>
      <p className="text-xs text-fg-muted">{t('risk.registry.report.generated', { fecha: fechaHora(i.generadoAt) })}</p>
      <section className="space-y-1">
        <h4 className="font-semibold">{r.titulo}</h4>
        <p>{t(`risk.registry.states.${r.estado}`)} · {t('risk.registry.report.origin', { origen: r.origen })}</p>
        <p>{r.amenaza} — {r.vulnerabilidad} — {r.consecuencia}</p>
        {r.justificacion && <p className="text-fg-muted">{r.justificacion}</p>}
      </section>
      <section className="space-y-1">
        <h4 className="font-semibold">{t('risk.registry.report.rating')}</h4>
        <dl className="grid grid-cols-[8rem_1fr] gap-1">
          <dt className="text-fg-muted">{t('risk.registry.inherent')}</dt><dd><Celda v={r.inherente} /></dd>
          <dt className="text-fg-muted">{t('risk.registry.residual')}</dt><dd><Celda v={r.residual} /></dd>
          <dt className="text-fg-muted">{t('risk.registry.target')}</dt><dd><Celda v={r.objetivo} /></dd>
        </dl>
      </section>
      <section className="space-y-1">
        <h4 className="font-semibold">{t('risk.registry.report.people')}</h4>
        <p>{t('risk.registry.report.proposedBy', { nombre: i.creadoPorNombre ?? '—', fecha: fechaHora(r.creadoAt) })}</p>
        <p>{r.aprobadoAt ? t('risk.registry.report.approvedBy', { nombre: i.aprobadoPorNombre ?? '—', fecha: fechaHora(r.aprobadoAt) }) : t('risk.registry.report.notApproved')}</p>
      </section>
      <section className="space-y-1">
        <h4 className="font-semibold">{t('risk.registry.incidents')}</h4>
        {i.incidentes.length === 0 ? <p className="text-fg-muted">{t('risk.registry.report.noIncidents')}</p>
          : <ul className="list-disc pl-5">{i.incidentes.map((x) => <li key={x.id}><span className="font-mono text-xs">{x.codigo}</span> {x.titulo} · {x.estado}</li>)}</ul>}
      </section>
      <section className="space-y-1">
        <h4 className="font-semibold">{t('risk.registry.controlsTitle')}</h4>
        {i.controles.length === 0 ? <p className="text-fg-muted">{t('risk.registry.noControls')}</p> : (
          <ul className="space-y-1">{i.controles.map((c) => (
            <li key={c.control.id} className="rounded-lg border border-line p-2">
              <span className="font-mono text-xs">{c.control.codigo}</span> {c.control.descripcion} · {t(`risk.registry.types.${c.control.tipo}`)} · {t(`risk.registry.controlStates.${c.control.estado}`)}
              <div className="text-xs text-fg-muted">
                {t('risk.registry.report.owner', { nombre: c.responsable ?? '—' })} · {c.control.fechaObjetivo ? t('risk.registry.dueDate', { fecha: c.control.fechaObjetivo }) : t('risk.registry.report.noDate')}
                {c.evidencia ? ` · ${t('risk.registry.report.evidence', { nombre: c.evidencia })}` : ''}
                {c.control.verificadoAt ? ` · ${t('risk.registry.report.verifiedBy', { nombre: c.verificadoPorNombre ?? '—', fecha: fechaHora(c.control.verificadoAt) })}` : ''}
              </div>
            </li>
          ))}</ul>
        )}
      </section>
      <section className="space-y-1">
        <h4 className="font-semibold">{t('risk.registry.report.history')}</h4>
        <ul className="space-y-0.5 text-xs">{i.historial.map((e, n) => <li key={n}><span className="font-mono">{fechaHora(e.at, true)}</span> · {e.actor ?? t('risk.registry.report.system')} · {e.accion}</li>)}</ul>
      </section>
    </article>
  )
}
