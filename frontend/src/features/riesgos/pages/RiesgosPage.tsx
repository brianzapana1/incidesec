import { ClipboardList, FileText, Gauge } from 'lucide-react'
import { AyudaNexo } from '@/features/ia/components/AyudaNexo'
import { useTranslation } from 'react-i18next'
import { Link, useSearchParams } from 'react-router-dom'
import { useAuth } from '@/features/auth/state/authContext'
import { fechaHora } from '@/shared/lib/format'
import { Alert } from '@/shared/ui/Alert'
import { Button } from '@/shared/ui/Button'
import { MatrizRiesgo } from '../components/MatrizRiesgo'
import { RegistroRiesgos } from '../registro/RegistroRiesgos'
import { NivelBadge } from '../components/NivelBadge'
import { TAMANO_PAGINA, useMatriz, useModelo, useRiesgosPorNivel } from '../hooks/useRiesgos'
import { NIVELES, type ModeloRiesgo } from '../types'
import { criterios, mensajeRiesgo, sinModelo } from '../utils/riesgo'

// El backend exige `nivel` en la lista; por defecto se muestra el mas urgente.
const NIVEL_INICIAL = 'CRITICO'

export default function RiesgosPage() {
  const { t } = useTranslation()
  const { tienePermiso } = useAuth()
  const modelo = useModelo()
  const matriz = useMatriz()
  // Nivel y pagina viven en la URL (compartibles; atras/adelante funcionan).
  const [params, setParams] = useSearchParams()
  const nivel = NIVELES.includes(params.get('nivel') as never) ? (params.get('nivel') as string) : NIVEL_INICIAL
  const pagina = Math.max(0, Math.trunc(Number(params.get('pagina'))) || 0)
  const puedeIncidentes = tienePermiso('INCIDENTES_LEER')
  const noConfigurado = sinModelo(modelo.error) || sinModelo(matriz.error)
  const lista = useRiesgosPorNivel(nivel, pagina, puedeIncidentes && !noConfigurado && !!(modelo.data || matriz.data))
  const paginas = lista.data ? Math.max(1, Math.ceil(lista.data.total / TAMANO_PAGINA)) : 1
  const cambiar = (nuevo: Record<string, string>) => setParams({ nivel, ...nuevo })
  const fallo = modelo.isError ? modelo : matriz.isError ? matriz : null

  return (
    <div className="space-y-8">
      <div>
        <h1 className="flex items-center gap-2 text-2xl font-semibold tracking-tight">{t('risk.title')}<AyudaNexo tema="riesgos" /></h1>
        <p className="mt-1 text-fg-muted">{t('risk.subtitle')}</p>
        <div className="mt-4 flex flex-wrap gap-3">
          <Link to="/riesgos/consolidado" className="inline-flex h-10 items-center gap-2 rounded-lg bg-brand px-4 text-sm font-semibold text-brand-fg hover:brightness-110"><FileText className="size-4" aria-hidden />{t('risk.consolidated.title')}</Link>
          {tienePermiso('RIESGOS_EVALUAR') && <Link to="/riesgos/perfil" className="inline-flex h-10 items-center gap-2 rounded-lg border border-line-strong bg-surface px-4 text-sm font-semibold hover:bg-surface-2"><ClipboardList className="size-4" aria-hidden />{t('profile.title')}</Link>}
        </div>
      </div>

      {noConfigurado && (
        <div className="rounded-xl border border-dashed border-line py-14 text-center">
          <Gauge className="mx-auto size-8 text-fg-muted" aria-hidden />
          <p className="mt-3 font-medium">{t('risk.noModel.title')}</p>
          <p className="mt-1 text-fg-muted">{t('risk.noModel.help')}</p>
        </div>
      )}

      {!noConfigurado && fallo && (
        <div className="space-y-3">
          <Alert tipo="error" referencia={mensajeRiesgo(fallo.error, t).referencia}>{t('risk.loadError')} {mensajeRiesgo(fallo.error, t).texto}</Alert>
          <Button variante="secondary" onClick={() => { void modelo.refetch(); void matriz.refetch() }}>{t('common.retry')}</Button>
        </div>
      )}
      {!noConfigurado && !fallo && (modelo.isPending || matriz.isPending) && <p className="text-fg-muted" role="status">{t('common.loading')}</p>}

      {!noConfigurado && modelo.data && (
        <details className="rounded-xl border border-line bg-surface p-4">
          <summary className="cursor-pointer text-sm font-medium">{t('risk.model.criteriaTitle')}</summary>
          <div className="mt-3"><InfoModelo m={modelo.data} /></div>
        </details>
      )}

      {!noConfigurado && matriz.data && (
        <section aria-labelledby="matriz-titulo" className="space-y-3">
          <h2 id="matriz-titulo" className="flex items-center gap-2 font-semibold">{t('risk.matrix.title')}<AyudaNexo tema="matriz" /></h2>
          <MatrizRiesgo celdas={matriz.data.celdas} />
        </section>
      )}

      {!noConfigurado && (modelo.data || matriz.data) && <RegistroRiesgos />}

      {!noConfigurado && matriz.data && <Metodologia celdas={matriz.data.celdas} />}

      {!noConfigurado && (
        <section aria-labelledby="lista-titulo" className="space-y-3">
          <h2 id="lista-titulo" className="font-semibold">{t('risk.list.title')}</h2>
          {!puedeIncidentes ? (
            <p className="text-fg-muted">{t('risk.list.needIncidents')}</p>
          ) : (
            <>
              <div className="flex items-center gap-3">
                <label htmlFor="filtro-nivel" className="text-sm font-medium">{t('risk.list.filter')}</label>
                <select id="filtro-nivel" value={nivel} onChange={(e) => setParams({ nivel: e.target.value })} className="h-10 rounded-lg border border-line-strong bg-surface px-3 text-sm">
                  {NIVELES.map((n) => <option key={n} value={n}>{t(`risk.levels.${n}`)}</option>)}
                </select>
                {lista.data && <span className="text-sm text-fg-muted" aria-live="polite">{t('incidents.results', { count: lista.data.total })}</span>}
              </div>
              {lista.isError && (
                <div className="space-y-3">
                  <Alert tipo="error" referencia={mensajeRiesgo(lista.error, t).referencia}>{t('risk.loadError')} {mensajeRiesgo(lista.error, t).texto}</Alert>
                  <Button variante="secondary" onClick={() => void lista.refetch()} cargando={lista.isFetching}>{t('common.retry')}</Button>
                </div>
              )}
              {lista.isPending && !lista.isError && <p className="text-fg-muted" role="status">{t('common.loading')}</p>}
              {lista.data && lista.data.total === 0 && <p className="rounded-xl border border-dashed border-line py-10 text-center text-fg-muted">{t('risk.list.empty')}</p>}
              {lista.data && lista.data.contenido.length > 0 && (
                <div className="overflow-x-auto rounded-xl border border-line bg-surface">
                  <table className="w-full min-w-[40rem] text-left text-sm">
                    <thead className="border-b border-line text-fg-muted">
                      <tr>
                        <th scope="col" className="px-4 py-3 font-medium">{t('incidents.code')}</th>
                        <th scope="col" className="px-4 py-3 font-medium">{t('incidents.name')}</th>
                        <th scope="col" className="px-4 py-3 font-medium">{t('risk.list.level')}</th>
                        <th scope="col" className="px-4 py-3 font-medium">{t('risk.list.value')}</th>
                        <th scope="col" className="px-4 py-3 font-medium">{t('risk.list.evaluatedAt')}</th>
                      </tr>
                    </thead>
                    <tbody className="divide-y divide-line">
                      {lista.data.contenido.map((r) => (
                        <tr key={r.incidenteId} className="hover:bg-surface-2">
                          <td className="px-4 py-3 font-mono text-xs"><Link to={`/incidentes/${r.incidenteId}`} className="text-accent hover:underline">{r.codigo}</Link></td>
                          <td className="max-w-md truncate px-4 py-3">{r.titulo}</td>
                          <td className="px-4 py-3"><NivelBadge nivel={r.nivel} /></td>
                          <td className="px-4 py-3">{t('risk.panel.pi', { p: r.probabilidad, i: r.impacto, v: r.valor })}</td>
                          <td className="whitespace-nowrap px-4 py-3 text-fg-muted">{fechaHora(r.evaluadaAt)}</td>
                        </tr>
                      ))}
                    </tbody>
                  </table>
                </div>
              )}
              {lista.data && lista.data.total > TAMANO_PAGINA && (
                <nav className="flex items-center justify-between" aria-label={t('incidents.pagination')}>
                  <Button variante="secondary" disabled={pagina === 0} onClick={() => cambiar({ pagina: String(pagina - 1) })}>{t('incidents.prev')}</Button>
                  <span className="text-sm text-fg-muted">{t('incidents.pageOf', { page: pagina + 1, total: paginas })}</span>
                  <Button variante="secondary" disabled={pagina + 1 >= paginas} onClick={() => cambiar({ pagina: String(pagina + 1) })}>{t('incidents.next')}</Button>
                </nav>
              )}
            </>
          )}
        </section>
      )}
    </div>
  )
}

/** Metodologia operativa: la formula y los rangos salen de las celdas REALES de la matriz del servidor (no se escriben a mano); el codigo y la version del modelo siguen en el historico y la auditoria. */
function Metodologia({ celdas }: { celdas: { valor: number; nivel: string }[] }) {
  const { t } = useTranslation()
  const rangos = new Map<string, [number, number]>()
  for (const c of celdas) {
    const r = rangos.get(c.nivel)
    rangos.set(c.nivel, r ? [Math.min(r[0], c.valor), Math.max(r[1], c.valor)] : [c.valor, c.valor])
  }
  const orden = [...rangos.entries()].sort((a, b) => a[1][0] - b[1][0])
  return (
    <section aria-labelledby="metodologia-titulo" className="space-y-1 rounded-xl border border-line bg-surface p-4 text-sm">
      <h2 id="metodologia-titulo" className="font-semibold">{t('risk.method.title')}</h2>
      <p>{t('risk.method.formula')}</p>
      <ul className="flex flex-wrap gap-x-4 gap-y-1 text-fg-muted">
        {orden.map(([nivel, [a, b]]) => <li key={nivel}><span className="font-medium text-fg">{t(`risk.levels.${nivel}`, { defaultValue: nivel })}</span>: {a === b ? a : `${a}–${b}`}</li>)}
      </ul>
      <p className="text-fg-muted">{t('risk.method.status')}</p>
    </section>
  )
}

function InfoModelo({ m }: { m: ModeloRiesgo }) {
  const { t } = useTranslation()
  const bloque = (titulo: string, json: unknown) => {
    const lista = criterios(json)
    if (lista.length === 0) return null
    return (
      <div>
        <h3 className="text-sm font-medium">{titulo}</h3>
        <ul className="mt-1 space-y-0.5 text-sm text-fg-muted">
          {lista.map((c, i) => <li key={`${c.valor}-${i}`}>{c.valor ? `${c.valor}: ` : ''}{c.texto}</li>)}
        </ul>
      </div>
    )
  }
  return (
    <section aria-labelledby="modelo-titulo" className="space-y-3">
      <h2 id="modelo-titulo" className="font-semibold">{t('risk.model.criteriaTitle')}</h2>
      <div className="grid gap-4 sm:grid-cols-2">
        {bloque(t('risk.model.probabilityCriteria'), m.criteriosProbabilidad)}
        {bloque(t('risk.model.impactCriteria'), m.criteriosImpacto)}
      </div>
    </section>
  )
}
