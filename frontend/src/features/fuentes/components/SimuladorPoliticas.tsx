import { useState, type FormEvent } from 'react'
import { useMutation, useQuery } from '@tanstack/react-query'
import { useTranslation } from 'react-i18next'
import { mensajeDeError } from '@/shared/lib/errores'
import { Alert } from '@/shared/ui/Alert'
import { Button } from '@/shared/ui/Button'
import { Field } from '@/shared/ui/Field'
import { fuentesApi } from '../api/fuentesApi'
import type { CandidataSimulacion, Fuente, Simulacion } from '../types'

const select = 'h-11 w-full rounded-lg border border-line-strong bg-surface px-3 text-[15px]'
const RESULTADOS = ['PASS', 'FAIL', 'SOFTFAIL', 'NEUTRAL', 'NONE', 'TEMPERROR', 'PERMERROR']
const lista = (s: string) => s.split(',').map((x) => x.trim()).filter(Boolean)

/** Revision de conflictos (GET .../conflictos). Se relee cuando cambia la lista de politicas (misma clave de consulta). */
export function Conflictos({ fuenteId, clave }: { fuenteId: string; clave: unknown[] }) {
  const { t } = useTranslation()
  const q = useQuery({ queryKey: [...clave, 'conflictos'], queryFn: () => fuentesApi.conflictosPoliticas(fuenteId), retry: false })
  if (q.isPending || q.isError) return null
  return (
    <section aria-label={t('sources.policies.conflicts.title')} className="space-y-1 rounded-lg border border-line px-3 py-2 text-sm">
      <h3 className="font-medium">{t('sources.policies.conflicts.title')}</h3>
      {q.data.length === 0 && <p className="text-fg-muted">{t('sources.policies.conflicts.none')}</p>}
      <ul className="space-y-1">
        {q.data.map((c) => (
          <li key={`${c.tipo}-${c.codigo}-${c.conOtra}`} className="text-warn">{t(`sources.policies.conflicts.${c.tipo}`, { codigo: c.codigo, otra: c.conOtra })}</li>
        ))}
      </ul>
      <p className="text-xs text-fg-muted">{t('sources.policies.conflicts.help')}</p>
    </section>
  )
}

/**
 * Simulador de una politica (POST .../simular). Es SIMULACION: evalua el mensaje de ejemplo con las reglas del gateway sobre la definicion
 * actual de IncideSec; no toca Postfix ni Rspamd y no prueba que algo este aplicado. Exige CORREO_POLITICAS_GESTIONAR (lo valida el servidor).
 */
export function SimuladorPoliticas({ fuente, puedeGestionar, candidata }: { fuente: Fuente; puedeGestionar: boolean; candidata?: CandidataSimulacion }) {
  const { t } = useTranslation()
  const [f, setF] = useState({ destinatarios: '', remitente: '', simbolos: '', puntuacion: '', spf: '', dkim: '', dmarc: '' })
  const [usarFormulario, setUsarFormulario] = useState(false)
  const [res, setRes] = useState<Simulacion | null>(null)
  const sim = useMutation({
    mutationFn: () => fuentesApi.simularPolitica(fuente.id, {
      mensaje: {
        destinatarios: lista(f.destinatarios), remitente: f.remitente.trim() || undefined, simbolos: lista(f.simbolos),
        puntuacion: f.puntuacion.trim() ? Number(f.puntuacion) : undefined, spf: f.spf || undefined, dkim: f.dkim || undefined, dmarc: f.dmarc || undefined,
      },
      candidata: usarFormulario ? candidata : undefined,
    }),
    onSuccess: setRes,
  })
  if (!puedeGestionar) return null
  const set = (k: keyof typeof f) => (e: { target: { value: string } }) => setF({ ...f, [k]: e.target.value })
  const enviar = (e: FormEvent) => { e.preventDefault(); setRes(null); sim.mutate() }
  return (
    <section aria-label={t('sources.policies.sim.title')} className="space-y-3 border-t border-line pt-4">
      <h3 className="font-medium">{t('sources.policies.sim.title')}</h3>
      <p className="text-sm text-fg-muted">{t('sources.policies.sim.help')}</p>
      <form onSubmit={enviar} noValidate className="space-y-3">
        <div className="grid gap-3 sm:grid-cols-2">
          <Field etiqueta={t('sources.policies.sim.recipients')} value={f.destinatarios} ayuda={t('sources.policies.listHelp')} onChange={set('destinatarios')} />
          <Field etiqueta={t('sources.policies.sim.sender')} value={f.remitente} onChange={set('remitente')} />
          <Field etiqueta={t('sources.policies.sim.symbols')} value={f.simbolos} onChange={set('simbolos')} />
          <Field etiqueta={t('sources.policies.sim.score')} type="number" step="0.1" value={f.puntuacion} onChange={set('puntuacion')} />
          {(['spf', 'dkim', 'dmarc'] as const).map((k) => (
            <div key={k} className="space-y-1.5">
              <label htmlFor={`sim-${k}`} className="block text-sm font-medium">{t(`sources.policies.${k}`)} {t('sources.policies.sim.ofMessage')}</label>
              <select id={`sim-${k}`} className={select} value={f[k]} onChange={set(k)}>
                <option value="">{t('sources.policies.any')}</option>
                {RESULTADOS.map((r) => <option key={r} value={r}>{r}</option>)}
              </select>
            </div>
          ))}
        </div>
        <label className="flex items-center gap-2 text-sm">
          <input type="checkbox" checked={usarFormulario} disabled={!candidata} onChange={(e) => setUsarFormulario(e.target.checked)} />
          {t('sources.policies.sim.useForm')}
        </label>
        <div className="flex justify-end"><Button type="submit" cargando={sim.isPending}>{t('sources.policies.sim.run')}</Button></div>
      </form>
      {sim.error != null && <Alert tipo="error" referencia={mensajeDeError(sim.error, t).referencia}>{mensajeDeError(sim.error, t).texto}</Alert>}
      {res && (
        <div className="space-y-2 rounded-lg border border-line px-3 py-2 text-sm" role="status">
          <p className="text-xs font-semibold uppercase tracking-wide text-warn">{t('sources.policies.sim.badge')}</p>
          <p className="font-medium">{t('sources.policies.sim.result', { accion: res.accionResultante === 'SIN_POLITICA' ? t('sources.policies.sim.SIN_POLITICA') : t(`sources.policies.actions.${res.accionResultante}`) })}</p>
          <p className="text-fg-muted">{res.codigoGanadora ? t('sources.policies.sim.winner', { codigo: res.codigoGanadora }) : t('sources.policies.sim.noMatch')}</p>
          {res.coincidentes.length > 0 && (
            <div>
              <p className="text-xs text-fg-muted">{t('sources.policies.sim.matches')}</p>
              <ol className="list-decimal pl-5">
                {res.coincidentes.map((c) => (
                  <li key={c.codigo}>
                    <span className="font-mono text-xs">{c.codigo}</span>{' · '}{t(`sources.policies.actions.${c.accion}`)}{' · '}{t('sources.policies.priority')} {c.prioridad}
                    {c.candidata ? ` · ${t('sources.policies.sim.candidate')}` : ''}
                  </li>
                ))}
              </ol>
            </div>
          )}
          {res.advertencias.map((a) => <p key={a} className="text-warn">{t('sources.policies.sim.notSynced', { codigo: a.split(':')[1] })}</p>)}
        </div>
      )}
    </section>
  )
}
