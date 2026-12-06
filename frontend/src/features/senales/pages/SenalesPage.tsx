import { useState, type FormEvent } from 'react'
import { useTranslation } from 'react-i18next'
import { Link, useSearchParams } from 'react-router-dom'
import { fechaHora } from '@/shared/lib/format'
import { mensajeDeError } from '@/shared/lib/errores'
import { Alert } from '@/shared/ui/Alert'
import { Actualizar } from '@/shared/ui/Actualizar'
import { Button } from '@/shared/ui/Button'
import { useAuth } from '@/features/auth/state/authContext'
import { EstadoSenalBadge } from '../components/EstadoSenalBadge'
import { tituloSenal } from '../lib/tituloSenal'
import { TAMANO_SENALES, useSenales } from '../hooks/useSenales'
import { ESTADOS_SENAL, ORIGENES, type FiltroSenales } from '../types'

const campo = 'h-10 rounded-lg border border-line-strong bg-surface px-3 text-sm'
const entero = (v: string | null) => (v !== null && /^\d{1,3}$/.test(v) ? Number(v) : undefined)
const fechaValida = (v: string | null) => (v && /^\d{4}-\d{2}-\d{2}$/.test(v) ? v : '')

/** Bandeja de señales: los filtros y la pagina viven en la URL (compartibles; atras/adelante funcionan). */
export default function SenalesPage() {
  const { t } = useTranslation()
  const [params, setParams] = useSearchParams()
  const { tienePermiso } = useAuth()
  const puedeRutina = tienePermiso('SENALES_LEER_CONTENIDO')
  const motivoRutina = (params.get('finalidad') ?? '').slice(0, 300)
  const rutina = puedeRutina && params.get('rutina') === '1' && motivoRutina.trim().length >= 10
  const q = (params.get('q') ?? '').slice(0, 100)
  const origen = ORIGENES.includes(params.get('origen') as never) ? (params.get('origen') as string) : ''
  const estado = ESTADOS_SENAL.includes(params.get('estado') as never) ? (params.get('estado') as string) : ''
  const desde = fechaValida(params.get('desde'))
  const hasta = fechaValida(params.get('hasta'))
  const sevMin = entero(params.get('sevMin'))
  const sevMax = entero(params.get('sevMax'))
  const pagina = Math.min(1000, Math.max(0, Math.trunc(Number(params.get('pagina'))) || 0))

  const filtro: FiltroSenales = {
    q: q || undefined, fuenteTipo: origen || undefined, estado: estado || undefined,
    desde: desde ? `${desde}T00:00:00Z` : undefined, hasta: hasta ? `${hasta}T23:59:59Z` : undefined,
    severidadMin: sevMin, severidadMax: sevMax, pagina, tamano: TAMANO_SENALES, relevancia: rutina ? 'TODAS' : 'RELEVANTES', motivo: rutina ? motivoRutina.trim() : undefined,
  }
  const { data, isPending, isError, error, refetch, isFetching, dataUpdatedAt } = useSenales(filtro)

  // Borrador del formulario: solo se aplica al enviar (no consulta en cada tecla).
  const [b, setB] = useState({ q, origen, estado, desde, hasta, sevMin: sevMin?.toString() ?? '', sevMax: sevMax?.toString() ?? '', rutina: rutina || params.get('rutina') === '1', finalidad: motivoRutina })
  const aplicar = (e: FormEvent) => {
    e.preventDefault()
    const n: Record<string, string> = {}
    if (b.q.trim()) n.q = b.q.trim().slice(0, 100)
    if (b.origen) n.origen = b.origen
    if (b.estado) n.estado = b.estado
    if (b.desde) n.desde = b.desde
    if (b.hasta) n.hasta = b.hasta
    if (b.sevMin !== '') n.sevMin = b.sevMin
    if (b.sevMax !== '') n.sevMax = b.sevMax
    if (puedeRutina && b.rutina) { n.rutina = '1'; if (b.finalidad.trim()) n.finalidad = b.finalidad.trim().slice(0, 300) }
    setParams(n)
  }
  const limpiar = () => { setB({ q: '', origen: '', estado: '', desde: '', hasta: '', sevMin: '', sevMax: '', rutina: false, finalidad: '' }); setParams({}) }
  const hayFiltro = Boolean(q || origen || estado || desde || hasta || sevMin !== undefined || sevMax !== undefined || rutina)
  const irA = (p: number) => { const n = new URLSearchParams(params); n.set('pagina', String(p)); setParams(n) }
  const paginas = data ? Math.max(1, Math.ceil(data.total / TAMANO_SENALES)) : 1

  return (
    <div className="space-y-6">
      <div className="flex flex-wrap items-end justify-between gap-4">
        <div>
          <h1 className="text-2xl font-semibold tracking-tight">{t('senales.title')}</h1>
          <p className="mt-1 text-fg-muted">{t('senales.subtitle')}</p>
        </div>
        <Actualizar alPulsar={() => void refetch()} cargando={isFetching} actualizadoEn={dataUpdatedAt} />
      </div>

      <form onSubmit={aplicar} className="grid gap-3 rounded-xl border border-line bg-surface p-4 sm:grid-cols-2 lg:grid-cols-4">
        <div className="space-y-1.5 sm:col-span-2">
          <label htmlFor="f-q" className="block text-sm font-medium">{t('senales.search')}</label>
          <input id="f-q" type="search" maxLength={100} value={b.q} onChange={(e) => setB({ ...b, q: e.target.value })} aria-describedby="f-q-ayuda" className={`${campo} w-full`} />
          <p id="f-q-ayuda" className="text-xs text-fg-muted">{t('senales.searchHelp')}</p>
        </div>
        <div className="space-y-1.5">
          <label htmlFor="f-origen" className="block text-sm font-medium">{t('senales.origin')}</label>
          <select id="f-origen" value={b.origen} onChange={(e) => setB({ ...b, origen: e.target.value })} className={`${campo} w-full`}>
            <option value="">{t('senales.allOrigins')}</option>
            {ORIGENES.map((o) => <option key={o} value={o}>{t(`senales.types.${o}`)}</option>)}
          </select>
        </div>
        <div className="space-y-1.5">
          <label htmlFor="f-estado" className="block text-sm font-medium">{t('senales.state')}</label>
          <select id="f-estado" value={b.estado} onChange={(e) => setB({ ...b, estado: e.target.value })} className={`${campo} w-full`}>
            <option value="">{t('senales.allStates')}</option>
            {ESTADOS_SENAL.map((s) => <option key={s} value={s}>{t(`senales.states.${s}`)}</option>)}
          </select>
        </div>
        <div className="space-y-1.5">
          <label htmlFor="f-desde" className="block text-sm font-medium">{t('senales.dateFrom')}</label>
          <input id="f-desde" type="date" value={b.desde} onChange={(e) => setB({ ...b, desde: e.target.value })} className={`${campo} w-full`} />
        </div>
        <div className="space-y-1.5">
          <label htmlFor="f-hasta" className="block text-sm font-medium">{t('senales.dateTo')}</label>
          <input id="f-hasta" type="date" value={b.hasta} onChange={(e) => setB({ ...b, hasta: e.target.value })} className={`${campo} w-full`} />
        </div>
        <div className="space-y-1.5">
          <label htmlFor="f-smin" className="block text-sm font-medium">{t('senales.severityMin')}</label>
          <input id="f-smin" type="number" min={0} max={100} value={b.sevMin} onChange={(e) => setB({ ...b, sevMin: e.target.value })} className={`${campo} w-full`} />
        </div>
        <div className="space-y-1.5">
          <label htmlFor="f-smax" className="block text-sm font-medium">{t('senales.severityMax')}</label>
          <input id="f-smax" type="number" min={0} max={100} value={b.sevMax} onChange={(e) => setB({ ...b, sevMax: e.target.value })} className={`${campo} w-full`} />
        </div>
        {puedeRutina && (
          <div className="flex items-center gap-2 sm:col-span-2 lg:col-span-4">
            <input id="f-rutina" type="checkbox" checked={b.rutina} onChange={(e) => setB({ ...b, rutina: e.target.checked })} className="size-4" />
            <label htmlFor="f-rutina" className="text-sm">{t('senales.includeRoutine')}</label>
            <span className="text-xs text-fg-muted">{t('senales.includeRoutineHelp')}</span>
            {b.rutina && (
              <div className="w-full space-y-1">
                <label htmlFor="f-finalidad" className="block text-sm font-medium">{t('senales.purpose')}</label>
                <input id="f-finalidad" type="text" maxLength={300} value={b.finalidad} onChange={(e) => setB({ ...b, finalidad: e.target.value })} aria-describedby="f-finalidad-ayuda" className={`${campo} w-full`} />
                <p id="f-finalidad-ayuda" className="text-xs text-fg-muted">{t('senales.purposeHelp')}</p>
              </div>
            )}
          </div>
        )}
        <div className="flex items-end gap-2 sm:col-span-2 lg:col-span-4">
          <Button type="submit">{t('senales.apply')}</Button>
          <Button type="button" variante="secondary" onClick={limpiar} disabled={!hayFiltro && !b.q && !b.origen && !b.estado}>{t('senales.clear')}</Button>
          {data && <span className="ml-2 text-sm text-fg-muted" aria-live="polite">{t('senales.results', { count: data.total })}</span>}
        </div>
      </form>

      {isError && (
        <div className="space-y-3">
          <Alert tipo="error" referencia={mensajeDeError(error, t).referencia}>{t('senales.loadError')} {mensajeDeError(error, t).texto}</Alert>
          <Button variante="secondary" onClick={() => void refetch()} cargando={isFetching}>{t('common.retry')}</Button>
        </div>
      )}
      {isPending && <p className="text-fg-muted" role="status">{t('common.loading')}</p>}

      {data && data.total === 0 && (
        <div className="rounded-xl border border-dashed border-line py-14 text-center">
          <p className="font-medium">{hayFiltro ? t('senales.emptyFiltered') : t('senales.emptyTitle')}</p>
          {!hayFiltro && <p className="mt-1 text-fg-muted">{t('senales.emptyText')}</p>}
        </div>
      )}

      {data && data.contenido.length > 0 && (
        <div className="overflow-x-auto rounded-xl border border-line bg-surface">
          <table className="w-full min-w-[48rem] text-left text-sm">
            <thead className="border-b border-line text-fg-muted">
              <tr>
                <th scope="col" className="px-4 py-3 font-medium">{t('senales.colTitle')}</th>
                <th scope="col" className="px-4 py-3 font-medium">{t('senales.colOrigin')}</th>
                <th scope="col" className="px-4 py-3 font-medium">{t('senales.colEvent')}</th>
                <th scope="col" className="px-4 py-3 font-medium">{t('senales.colSeverity')}</th>
                <th scope="col" className="px-4 py-3 font-medium">{t('senales.colState')}</th>
                <th scope="col" className="px-4 py-3 font-medium">{t('senales.colLinks')}</th>
              </tr>
            </thead>
            <tbody className="divide-y divide-line">
              {data.contenido.map((s) => (
                <tr key={s.id} className="hover:bg-surface-2">
                  <td className="max-w-md truncate px-4 py-3"><Link to={`/senales/${s.id}`} className="text-accent hover:underline">{tituloSenal(s.titulo, s.fuenteTipo, t)}</Link>{!s.relevante && <span className="ml-2 rounded border border-line px-1.5 py-0.5 text-xs text-fg-muted">{t('senales.routine')}</span>}</td>
                  <td className="whitespace-nowrap px-4 py-3">{t(`senales.types.${s.fuenteTipo}`, { defaultValue: s.fuenteTipo })} <span className="font-mono text-xs text-fg-muted">{s.fuenteClave}</span></td>
                  <td className="whitespace-nowrap px-4 py-3 text-fg-muted">{fechaHora(s.fechaEvento)}</td>
                  <td className="px-4 py-3">{s.severidadTecnica ?? t('common.none')}</td>
                  <td className="px-4 py-3"><EstadoSenalBadge estado={s.estado} /></td>
                  <td className="px-4 py-3">{s.asociaciones}</td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      )}

      {data && data.total > TAMANO_SENALES && (
        <nav className="flex items-center justify-between" aria-label={t('senales.pagination')}>
          <Button variante="secondary" disabled={pagina === 0} onClick={() => irA(pagina - 1)}>{t('senales.prev')}</Button>
          <span className="text-sm text-fg-muted">{t('senales.pageOf', { page: pagina + 1, total: paginas })}</span>
          <Button variante="secondary" disabled={pagina + 1 >= paginas || pagina >= 1000} onClick={() => irA(pagina + 1)}>{t('senales.next')}</Button>
        </nav>
      )}
    </div>
  )
}
