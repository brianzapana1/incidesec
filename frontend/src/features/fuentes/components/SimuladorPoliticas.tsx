import { useState, type FormEvent } from 'react'
import { useMutation, useQuery } from '@tanstack/react-query'
import { useTranslation } from 'react-i18next'
import { mensajeDeError } from '@/shared/lib/errores'
import { Alert } from '@/shared/ui/Alert'
import { Button } from '@/shared/ui/Button'
import { Field } from '@/shared/ui/Field'
import { fuentesApi } from '../api/fuentesApi'
import type { CandidataSimulacion, Fuente, PoliticaCorreo, Simulacion } from '../types'
import { Modal } from './Modal'
import { RESULTADOS_AUTENTICACION, lista } from './politicasModelo'

const select = 'h-11 w-full rounded-lg border border-line-strong bg-surface px-3 text-[15px]'

/** Revision de conflictos (GET .../conflictos), explicada con el nombre de cada regla. Se relee cuando cambia la lista de politicas. */
export function Conflictos({ fuenteId, clave, politicas }: { fuenteId: string; clave: unknown[]; politicas: PoliticaCorreo[] }) {
  const { t } = useTranslation()
  const q = useQuery({ queryKey: [...clave, 'conflictos'], queryFn: () => fuentesApi.conflictosPoliticas(fuenteId), retry: false })
  if (q.isPending) return null
  if (q.isError) return <Alert tipo="error" referencia={mensajeDeError(q.error, t).referencia}>{t('sources.protect.conflictsUnavailable')} {mensajeDeError(q.error, t).texto}</Alert>
  const nombre = (codigo: string) => politicas.find((p) => p.codigo === codigo)?.nombre ?? codigo
  if (q.data.length === 0) return null
  return (
    <section aria-label={t('sources.policies.conflicts.title')} className="space-y-1 rounded-lg border border-warn/50 px-3 py-2 text-sm">
      <h3 className="font-medium">{t('sources.policies.conflicts.title')}</h3>
      <ul className="space-y-1">
        {q.data.map((c) => (
          <li key={`${c.tipo}-${c.codigo}-${c.conOtra}`} className="text-warn">{t(`sources.policies.conflicts.${c.tipo}`, { codigo: nombre(c.codigo), otra: nombre(c.conOtra) })}</li>
        ))}
      </ul>
      <p className="text-xs text-fg-muted">{t('sources.policies.conflicts.help')}</p>
    </section>
  )
}

/**
 * «Probar regla»: SIMULACION con POST .../simular (la misma semantica del gateway sobre la definicion de IncideSec). No envia correo, no toca
 * Postfix ni Rspamd y no prueba que algo este instalado. La candidata (politica sin guardar) solo se incluye si el usuario lo deja marcado.
 */
export function ProbarRegla({ fuente, politicas, candidata, alCerrar }: { fuente: Fuente; politicas: PoliticaCorreo[]; candidata?: CandidataSimulacion; alCerrar: () => void }) {
  const { t } = useTranslation()
  const [f, setF] = useState({ remitente: '', destinatario: '', simbolos: '', puntuacion: '', spf: '', dkim: '', dmarc: '' })
  const [usarCandidata, setUsarCandidata] = useState(candidata != null)
  const [res, setRes] = useState<Simulacion | null>(null)
  const sim = useMutation({
    mutationFn: () => fuentesApi.simularPolitica(fuente.id, {
      mensaje: {
        destinatarios: f.destinatario.trim() ? [f.destinatario.trim()] : [], remitente: f.remitente.trim() || undefined, simbolos: lista(f.simbolos),
        puntuacion: f.puntuacion.trim() ? Number(f.puntuacion) : undefined, spf: f.spf || undefined, dkim: f.dkim || undefined, dmarc: f.dmarc || undefined,
      },
      candidata: usarCandidata ? candidata : undefined,
    }),
    onSuccess: setRes,
  })
  const set = (k: keyof typeof f) => (e: { target: { value: string } }) => setF({ ...f, [k]: e.target.value })
  const enviar = (e: FormEvent) => { e.preventDefault(); setRes(null); sim.mutate() }
  const nombre = (codigo: string) => politicas.find((p) => p.codigo === codigo)?.nombre ?? (candidata && codigo === (candidata.codigo ?? 'CANDIDATA') ? t('sources.protect.test.unsaved') : codigo)
  return (
    <Modal titulo={t('sources.protect.test.title')} ocupado={sim.isPending} alCerrar={alCerrar}>
      <p role="note" className="rounded-lg border border-warn/50 bg-surface-2 px-3 py-2 text-sm font-medium text-warn">{t('sources.protect.test.disclaimer')}</p>
      <form onSubmit={enviar} noValidate className="space-y-3">
        <div className="grid gap-3 sm:grid-cols-2">
          <Field etiqueta={t('sources.protect.test.sender')} value={f.remitente} placeholder="persona@empresa.com" onChange={set('remitente')} />
          <Field etiqueta={t('sources.protect.test.recipient')} value={f.destinatario} placeholder="buzon@mayecy.com" onChange={set('destinatario')} />
        </div>
        <details className="rounded-lg border border-line px-3 py-2">
          <summary className="cursor-pointer text-sm font-medium">{t('sources.protect.test.extra')}</summary>
          <div className="mt-3 grid gap-3 sm:grid-cols-2">
            <Field etiqueta={t('sources.policies.sim.symbols')} value={f.simbolos} ayuda={t('sources.policies.listHelp')} onChange={set('simbolos')} />
            <Field etiqueta={t('sources.policies.sim.score')} type="number" step="0.1" value={f.puntuacion} onChange={set('puntuacion')} />
            {(['spf', 'dkim', 'dmarc'] as const).map((k) => (
              <div key={k} className="space-y-1.5">
                <label htmlFor={`sim-${k}`} className="block text-sm font-medium">{t(`sources.policies.${k}`)} {t('sources.policies.sim.ofMessage')}</label>
                <select id={`sim-${k}`} className={select} value={f[k]} onChange={set(k)}>
                  <option value="">{t('sources.policies.any')}</option>
                  {RESULTADOS_AUTENTICACION.map((r) => <option key={r} value={r}>{r}</option>)}
                </select>
              </div>
            ))}
          </div>
        </details>
        {candidata && (
          <label className="flex items-center gap-2 text-sm">
            <input type="checkbox" checked={usarCandidata} onChange={(e) => setUsarCandidata(e.target.checked)} />
            {t('sources.protect.test.useDraft')}
          </label>
        )}
        <div className="flex flex-wrap justify-end gap-2">
          <Button type="button" variante="secondary" disabled={sim.isPending} onClick={alCerrar}>{t('sources.gw.close')}</Button>
          <Button type="submit" cargando={sim.isPending}>{t('sources.policies.sim.run')}</Button>
        </div>
      </form>
      {sim.error != null && <Alert tipo="error" referencia={mensajeDeError(sim.error, t).referencia}>{mensajeDeError(sim.error, t).texto}</Alert>}
      {res && (
        <div className="space-y-2 rounded-lg border border-line px-3 py-2 text-sm" role="status">
          <p className="text-xs font-semibold uppercase tracking-wide text-warn">{t('sources.policies.sim.badge')}</p>
          <p className="text-base font-semibold">{t(`sources.protect.test.result.${res.accionResultante}`)}</p>
          <p className="text-fg-muted">{res.codigoGanadora ? t('sources.protect.test.winner', { nombre: nombre(res.codigoGanadora) }) : t('sources.policies.sim.noMatch')}</p>
          {res.coincidentes.length > 1 && (
            <div>
              <p className="text-xs text-fg-muted">{t('sources.protect.test.others')}</p>
              <ol className="list-decimal pl-5">
                {res.coincidentes.map((c) => (
                  <li key={c.codigo}>{nombre(c.codigo)}{' · '}{t(`sources.protect.actionName.${c.accion}`)}{' · '}{t('sources.policies.priority')} {c.prioridad}</li>
                ))}
              </ol>
            </div>
          )}
          {res.advertencias.map((a) => <p key={a} className="text-warn">{t('sources.policies.sim.notSynced', { codigo: nombre(a.split(':')[1]) })}</p>)}
        </div>
      )}
    </Modal>
  )
}
