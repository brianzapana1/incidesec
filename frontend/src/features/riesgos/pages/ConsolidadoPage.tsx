import { BackButton } from '@/shared/ui/BackButton'
import { useQueries } from '@tanstack/react-query'
import { Printer } from 'lucide-react'
import { useMemo, useState } from 'react'
import { useTranslation } from 'react-i18next'
import { useAuth } from '@/features/auth/state/authContext'
import { useConfiguracionOrg, useLogoOrg } from '@/features/organizacion/hooks/useOrganizacion'
import { fechaHora } from '@/shared/lib/format'
import { Alert } from '@/shared/ui/Alert'
import { Button } from '@/shared/ui/Button'
import { riesgosApi } from '../api/riesgosApi'
import { NivelBadge } from '../components/NivelBadge'
import { useMatriz } from '../hooks/useRiesgos'
import { NIVELES, type Evaluacion, type IncidenteRiesgo } from '../types'
import { CabeceraInforme, DesarrolloIncidente, FormularioInforme, MatrizYPlanes, NarrativaInforme, useBorrador } from './InformeGerencial'

const ESCALA = [1, 2, 3, 4, 5]
// shortcut: la lista oficial pagina de a 20 por nivel; el consolidado ofrece los 20 mas recientes de cada nivel, subir si hacen falta mas.
const POR_NIVEL = 20
const MAXIMO = 12

/**
 * Evaluacion consolidada de varios incidentes ya evaluados e informe imprimible (impresion del navegador). Solo usa endpoints existentes y el valor oficial del
 * servidor: no suma ni promedia puntuaciones, no calcula P e I y no muestra datos que el sistema no tiene (residual, objetivo, controles, planes). Nunca lee el
 * cuestionario organizacional.
 */
export default function ConsolidadoPage() {
  const { t } = useTranslation()
  const { tienePermiso, perfil } = useAuth()
  const puedeIncidentes = tienePermiso('INCIDENTES_LEER')
  const org = useConfiguracionOrg()
  const logo = useLogoOrg(org.data?.logoVersion)
  const matriz = useMatriz()
  const listas = useQueries({
    queries: NIVELES.map((n) => ({ queryKey: ['riesgos', 'lista', n, 0, 'consolidado'], queryFn: () => riesgosApi.porNivel(n, 0, POR_NIVEL), enabled: puedeIncidentes, retry: false })),
  })
  const [marcados, setMarcados] = useState<string[]>([])
  const [borrador, setBorrador] = useBorrador(perfil?.usuarioId ?? '', perfil?.nombre ?? '')
  const disponibles = useMemo(
    () => listas.flatMap((l) => l.data?.contenido ?? []).sort((a, b) => b.valor - a.valor || a.codigo.localeCompare(b.codigo)),
    [listas],
  )
  const evals = useQueries({
    queries: marcados.map((id) => ({ queryKey: ['riesgos', 'vigente', id], queryFn: () => riesgosApi.vigente(id), retry: false })),
  })
  const vigentes = new Map<string, Evaluacion>(evals.flatMap((e) => (e.data ? [[e.data.incidenteId, e.data] as const] : [])))
  const elegidos: IncidenteRiesgo[] = disponibles.filter((d) => marcados.includes(d.incidenteId))
  const nivelCelda = (p: number, i: number) => matriz.data?.celdas.find((c) => c.probabilidad === p && c.impacto === i)
  const modelos = [...new Set([...vigentes.values()].map((e) => `${e.modeloCodigo} v${e.versionModelo}`))]
  const alternar = (id: string) => setMarcados((m) => (m.includes(id) ? m.filter((x) => x !== id) : m.length < MAXIMO ? [...m, id] : m))
  const porNivel = NIVELES.map((n) => ({ n, c: elegidos.filter((e) => e.nivel === n).length })).reverse()

  return (
    <div className="space-y-8">
      <div className="print:hidden">
        <h1 className="text-2xl font-semibold tracking-tight">{t('risk.consolidated.title')}</h1>
        <p className="mt-1 text-fg-muted">{t('risk.consolidated.subtitle', { max: MAXIMO })}</p>
        <div className="mt-3"><BackButton fallback="/riesgos">{t('risk.backToRisks')}</BackButton></div>
      </div>

      {!puedeIncidentes && <p className="text-fg-muted">{t('risk.list.needIncidents')}</p>}
      {listas.some((l) => l.isError) && <Alert tipo="error">{t('risk.loadError')}</Alert>}

      {puedeIncidentes && (
        <section aria-labelledby="sel-titulo" className="space-y-3 print:hidden">
          <h2 id="sel-titulo" className="font-semibold">{t('risk.consolidated.select')}</h2>
          {disponibles.length === 0 && !listas.some((l) => l.isPending) && <p className="text-fg-muted">{t('risk.list.empty')}</p>}
          <ul className="grid gap-2 sm:grid-cols-2">
            {disponibles.map((d) => (
              <li key={d.incidenteId}>
                <label className="flex cursor-pointer items-start gap-3 rounded-lg border border-line bg-surface p-3 text-sm">
                  <input type="checkbox" className="mt-1" checked={marcados.includes(d.incidenteId)} onChange={() => alternar(d.incidenteId)}
                    disabled={!marcados.includes(d.incidenteId) && marcados.length >= MAXIMO} />
                  <span className="min-w-0 flex-1">
                    <span className="font-mono text-xs">{d.codigo}</span> <NivelBadge nivel={d.nivel} />
                    <span className="block truncate">{d.titulo}</span>
                  </span>
                </label>
              </li>
            ))}
          </ul>
          <div className="flex items-center gap-3">
            <Button onClick={() => window.print()} disabled={elegidos.length === 0 || evals.some((e) => e.isPending)}><Printer className="size-4" aria-hidden /> {t('risk.consolidated.print')}</Button>
            <span className="text-sm text-fg-muted" aria-live="polite">{t('risk.consolidated.selected', { count: marcados.length })}</span>
          </div>
        </section>
      )}

      {elegidos.length > 0 && <FormularioInforme b={borrador} onB={setBorrador} incidentes={elegidos.map((e) => ({ id: e.incidenteId, codigo: e.codigo }))} />}

      {elegidos.length > 0 && (
        <article aria-label={t('risk.consolidated.report')} className="space-y-6 rounded-xl border border-line bg-surface p-6 print:border-0 print:p-0">
          <header className="flex items-center gap-4 border-b border-line pb-4">
            {logo.data && <img src={logo.data} alt="" className="h-12 w-auto" />}
            <div>
              <p className="text-lg font-semibold">{org.data?.nombreVisible ?? ''}</p>
              <h2 className="text-xl font-semibold">{t('risk.consolidated.report')}</h2>
            </div>
          </header>

          <CabeceraInforme b={borrador} />
          <NarrativaInforme b={borrador} clave="antecedentes" />
          <NarrativaInforme b={borrador} clave="resumen" />
          <NarrativaInforme b={borrador} clave="alcance" />
          <NarrativaInforme b={borrador} clave="objetivos" />
          <NarrativaInforme b={borrador} clave="marco" />

          <section className="space-y-1 text-sm">
            <h3 className="font-semibold">{t('risk.consolidated.s.id')}</h3>
            <p>{t('risk.consolidated.generated', { fecha: fechaHora(new Date().toISOString()), usuario: perfil?.nombre ?? '' })}</p>
            <p>{t('risk.consolidated.model', { modelos: modelos.join(', ') || t('common.none') })}</p>
          </section>

          <section className="space-y-1 text-sm">
            <h3 className="font-semibold">{t('risk.consolidated.s.scope')}</h3>
            <p>{t('risk.consolidated.scope', { count: elegidos.length })}</p>
          </section>

          <section className="space-y-1 text-sm">
            <h3 className="font-semibold">{t('risk.consolidated.s.method')}</h3>
            <p>{t('risk.consolidated.method')}</p>
          </section>

          <section className="space-y-3">
            <h3 className="font-semibold">{t('risk.report.development')}</h3>
            {elegidos.map((e, n) => <DesarrolloIncidente key={e.incidenteId} id={e.incidenteId} b={borrador} n={n + 1} />)}
          </section>

          <section className="space-y-2">
            <h3 className="font-semibold">{t('risk.consolidated.s.matrix')}</h3>
            <div className="overflow-x-auto">
              <table className="w-full min-w-[40rem] text-left text-sm">
                <thead className="border-b border-line text-fg-muted">
                  <tr>
                    {['code', 'name', 'state', 'prob', 'imp', 'value', 'level', 'when', 'just'].map((k) => <th key={k} scope="col" className="px-2 py-2 font-medium">{t(`risk.consolidated.col.${k}`)}</th>)}
                  </tr>
                </thead>
                <tbody className="divide-y divide-line">
                  {elegidos.map((e) => (
                    <tr key={e.incidenteId} className="align-top">
                      <td className="px-2 py-2 font-mono text-xs">{e.codigo}</td>
                      <td className="px-2 py-2">{e.titulo}</td>
                      <td className="px-2 py-2">{t(`incidents.states.${e.estado}`, { defaultValue: e.estado })}</td>
                      <td className="px-2 py-2">{e.probabilidad}</td>
                      <td className="px-2 py-2">{e.impacto}</td>
                      <td className="px-2 py-2 font-semibold">{e.valor}</td>
                      <td className="px-2 py-2"><NivelBadge nivel={e.nivel} /></td>
                      <td className="whitespace-nowrap px-2 py-2">{fechaHora(e.evaluadaAt)}</td>
                      <td className="px-2 py-2">{vigentes.get(e.incidenteId)?.justificacion ?? ''}</td>
                    </tr>
                  ))}
                </tbody>
              </table>
            </div>
          </section>

          <section className="space-y-2">
            <h3 className="font-semibold">{t('risk.consolidated.s.heat')}</h3>
            <table className="w-full border-collapse text-center text-xs">
              <caption className="pb-2 text-left text-fg-muted">{t('risk.consolidated.heatNote')}</caption>
              <thead>
                <tr>
                  <th scope="col" className="p-1 text-left font-medium text-fg-muted">{t('risk.matrix.corner')}</th>
                  {ESCALA.map((i) => <th key={i} scope="col" className="p-1 font-medium">{t('risk.matrix.impact', { n: i })}</th>)}
                </tr>
              </thead>
              <tbody>
                {[...ESCALA].reverse().map((p) => (
                  <tr key={p}>
                    <th scope="row" className="p-1 text-left font-medium">{t('risk.matrix.probability', { n: p })}</th>
                    {ESCALA.map((i) => {
                      const aqui = elegidos.filter((e) => e.probabilidad === p && e.impacto === i)
                      const c = nivelCelda(p, i)
                      return (
                        <td key={i} data-celda={`${p}-${i}`} className="h-16 border border-line p-1 align-top">
                          <div className="text-fg-muted">{c ? `${c.valor} · ${t(`risk.levels.${c.nivel}`, { defaultValue: c.nivel })}` : ''}</div>
                          {aqui.map((e) => <div key={e.incidenteId} className="font-mono font-semibold">{e.codigo}</div>)}
                        </td>
                      )
                    })}
                  </tr>
                ))}
              </tbody>
            </table>
          </section>

          <section className="space-y-1 text-sm">
            <h3 className="font-semibold">{t('risk.consolidated.s.controls')}</h3>
            <MatrizYPlanes ids={elegidos.map((e) => e.incidenteId)} celdas={matriz.data?.celdas} />
          </section>

          <section className="space-y-1 text-sm">
            <h3 className="font-semibold">{t('risk.consolidated.s.conclusions')}</h3>
            <p>{porNivel.filter((x) => x.c > 0).map((x) => `${t(`risk.levels.${x.n}`)}: ${x.c}`).join(' · ')}</p>
            <p>{t('risk.consolidated.top', { codigos: elegidos.filter((e) => e.valor === elegidos[0].valor).map((e) => e.codigo).join(', '), valor: elegidos[0].valor })}</p>
            <p className="text-fg-muted">{t('risk.consolidated.noAdvice')}</p>
          </section>
          <NarrativaInforme b={borrador} clave="conclusiones" />
          <NarrativaInforme b={borrador} clave="recomendaciones" />
          <NarrativaInforme b={borrador} clave="anexos" />
        </article>
      )}
    </div>
  )
}
