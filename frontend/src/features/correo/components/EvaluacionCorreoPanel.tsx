import { useQuery } from '@tanstack/react-query'
import { useTranslation } from 'react-i18next'
import { Link } from 'react-router-dom'
import { ApiError } from '@/shared/api/http'
import { mensajeDeError } from '@/shared/lib/errores'
import { fechaHora } from '@/shared/lib/format'
import { Alert } from '@/shared/ui/Alert'
import { correoApi } from '../api/correoApi'
import { sospechaDe } from '../lib/sospechaIa'
import { textoMotivo } from '../lib/motivos'
import { VeredictoBadge } from './VeredictoBadge'

function Fila({ k, children }: { k: string; children: React.ReactNode }) {
  return <div className="grid gap-x-4 sm:grid-cols-[12rem_1fr]"><dt className="text-fg-muted">{k}</dt><dd className="min-w-0 break-words">{children}</dd></div>
}

/** Cuerpo de la seccion «Evaluacion automatica». Todo es texto plano: las citas del LLM provienen del correo y son NO CONFIABLES (nunca HTML ni enlaces). */
export function EvaluacionCorreoPanel({ senalId, puedeVerIncidente }: { senalId: string; puedeVerIncidente: boolean }) {
  const { t } = useTranslation()
  const q = useQuery({ queryKey: ['correo', 'evaluacion', senalId], queryFn: () => correoApi.evaluacion(senalId) })
  if (q.isPending) return <p className="text-sm text-fg-muted" role="status">{t('common.loading')}</p>
  if (q.error instanceof ApiError && q.error.status === 404) return <p className="text-sm text-fg-muted">{t('mail.eval.none')}</p>
  if (q.isError) return <Alert tipo="error" referencia={mensajeDeError(q.error, t).referencia}>{mensajeDeError(q.error, t).texto}</Alert>
  const e = q.data
  const c = e.clasificador
  const l = e.llm
  const cat = (x: string | null) => (x ? t(`mail.eval.categories.${x}`, { defaultValue: x }) : t('common.none'))
  // categoria persistida INCIERTO + lo que IA 1 predijo realmente: se muestra la SOSPECHA (nunca una amenaza confirmada); la categoria tecnica sigue en los detalles
  const sospecha = sospechaDe(e.categoria, e.motivos, c ? (c.abstencion ? 'ABSTIENE' : c.categoria) : null)
  return (
    <div className="space-y-3 text-sm">
      <p className="text-fg-muted">{t(e.versionMotor === 'motor-correo-v1' ? 'mail.eval.noteV1' : 'mail.eval.note')}</p>
      <dl className="space-y-1.5">
        <Fila k={t('mail.eval.verdict')}><VeredictoBadge veredicto={e.veredicto} porPolitica={!e.veredicto && e.motivos.includes('POLITICA_RETENER')} /></Fila>
        <Fila k={t('mail.eval.category')}>{sospecha ? <span data-testid="sospecha">{t(`mail.eval.suspicion.${sospecha}`)}</span> : cat(e.categoria)}</Fila>
        <Fila k={t('mail.eval.state')}>{t(`mail.eval.states.${e.estado}`, { defaultValue: e.estado })}</Fila>
        <Fila k={t('mail.eval.reasons')}>
          {e.motivos.length ? e.motivos.map((m) => textoMotivo(t, 'mail.eval.reasonNames', m)).join(' · ') : t('common.none')}
        </Fila>
        <Fila k={t('mail.eval.engine')}><span className="font-mono text-xs">{e.versionMotor ?? '—'}</span></Fila>
        <Fila k={t('mail.eval.modelStatus')}>{e.modeloValidado === true ? t('mail.eval.validated') : t('mail.eval.notValidatedShort')}</Fila>
        {e.decididaAt && <Fila k={t('mail.eval.decidedAt')}>{fechaHora(e.decididaAt)}</Fila>}
        {e.incidenteId && (
          <Fila k={t('mail.eval.incident')}>
            {puedeVerIncidente ? <Link to={`/incidentes/${e.incidenteId}`} className="text-accent hover:underline">{t('mail.eval.openIncident')}</Link> : t('mail.eval.incidentCreated')}
          </Fila>
        )}
      </dl>
      <div className="rounded-lg border border-line p-3">
        <h3 className="font-medium">{t('mail.eval.ia1')}</h3>
        {c ? (
          <dl className="mt-1.5 space-y-1.5">
            <Fila k={t('mail.eval.category')}>{cat(c.categoria)}</Fila>
            <Fila k={t('mail.eval.abstention')}>{c.abstencion ? t('mail.eval.yes') : t('mail.eval.no')}</Fila>
            {typeof c.margen === 'number' && <Fila k={t('mail.eval.margin')}>{c.margen} <span className="text-xs text-fg-muted">({t('mail.eval.marginNote')})</span></Fila>}
            <Fila k={t('mail.eval.engine')}><span className="font-mono text-xs">{[c.versionCascada, ...c.versionesModelo].filter(Boolean).join(' · ') || '—'}</span></Fila>
          </dl>
        ) : <p className="text-fg-muted">{t('mail.eval.noData')}</p>}
      </div>
      {l?.explicacionEstado ? (
        <div className="rounded-lg border border-line p-3">
          <h3 className="font-medium">{t('mail.eval.nexo')}</h3>
          {e.decididaAt && <p className="mt-1 text-xs text-fg-muted">{t('mail.eval.explainTime', { fecha: fechaHora(e.decididaAt), veredicto: e.veredicto ? t(`mail.eval.verdicts.${e.veredicto}`, { defaultValue: e.veredicto }) : t('common.none') })}</p>}
          {l.explicacionEstado === 'GENERADA' && l.explicacion ? (
            <div className="mt-1.5 space-y-2">
              <p className="whitespace-pre-wrap">{l.explicacion}</p>
              {l.recomendaciones.length > 0 && (
                <div>
                  <h4 className="text-fg-muted">{t('mail.eval.recommendations')}</h4>
                  <ul className="mt-1 list-disc space-y-1 pl-5">{l.recomendaciones.map((x, n) => <li key={n}>{x}</li>)}</ul>
                </div>
              )}
              {l.modelo && <p className="text-xs text-fg-muted">{t('mail.eval.model')}: <span className="font-mono">{l.modelo}</span></p>}
            </div>
          ) : <p className="mt-1.5 text-fg-muted" role="status">{t(l.explicacionEstado === 'PENDIENTE' ? 'mail.eval.explainPending' : 'mail.eval.explainExpired')}</p>}
        </div>
      ) : e.versionMotor === 'motor-correo-v1' && (
      <div className="rounded-lg border border-line p-3">
        <h3 className="font-medium">{t('mail.eval.ia2')}</h3>
        {l ? (
          <div className="mt-1.5 space-y-2">
            <dl className="space-y-1.5">
              <Fila k={t('mail.eval.category')}>{cat(l.categoria)}</Fila>
              {l.modelo && <Fila k={t('mail.eval.model')}><span className="font-mono text-xs">{l.modelo}</span></Fila>}
              {l.explicacion && <Fila k={t('mail.eval.explanation')}><span className="whitespace-pre-wrap">{l.explicacion}</span></Fila>}
            </dl>
            <div>
              <h4 className="text-fg-muted">{t('mail.eval.indicators')}</h4>
              {l.indicadores.length === 0 ? <p>{t('common.none')}</p> : (
                <ul className="mt-1 space-y-1">
                  {l.indicadores.map((i, n) => (
                    <li key={n} className="break-all">
                      <span className="font-medium">{t(`mail.eval.indicatorTypes.${i.tipo}`, { defaultValue: i.tipo })}:</span>{' '}
                      <span className="font-mono text-xs" data-testid="cita">{i.cita}</span>
                    </li>
                  ))}
                </ul>
              )}
              <p className="mt-1 text-xs text-fg-muted">{t('mail.eval.quotesNote')}</p>
            </div>
          </div>
        ) : <p className="text-fg-muted">{t('mail.eval.noData')}</p>}
      </div>
      )}
    </div>
  )
}
