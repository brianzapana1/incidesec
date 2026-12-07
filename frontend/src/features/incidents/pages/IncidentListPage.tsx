import { Plus, Search } from 'lucide-react'
import { AyudaNexo } from '@/features/ia/components/AyudaNexo'
import { useEffect, useState } from 'react'
import { useTranslation } from 'react-i18next'
import { Link, useSearchParams } from 'react-router-dom'
import { useAuth } from '@/features/auth/state/authContext'
import { fechaHora } from '@/shared/lib/format'
import { mensajeDeError } from '@/shared/lib/errores'
import { Alert } from '@/shared/ui/Alert'
import { Actualizar } from '@/shared/ui/Actualizar'
import { Button } from '@/shared/ui/Button'
import { StateBadge } from '../components/StateBadge'
import { TAMANO_PAGINA, useIncidentList } from '../hooks/useIncidents'
import { ESTADOS } from '../utils/estados'

export default function IncidentListPage() {
  const { t } = useTranslation()
  const { tienePermiso } = useAuth()
  // El filtro y la pagina viven en la URL: se pueden compartir, y atras/adelante funcionan.
  const [params, setParams] = useSearchParams()
  const estado = ESTADOS.includes(params.get('estado') as never) ? (params.get('estado') as string) : ''
  const q = (params.get('q') ?? '').slice(0, 100)
  const pagina = Math.max(0, Math.trunc(Number(params.get('pagina'))) || 0)
  const { data, isPending, isError, error, refetch, isFetching, dataUpdatedAt } = useIncidentList(estado, q, pagina)

  // Busqueda en tiempo real: el texto se aplica a la URL tras una pausa (debounce) y el servidor busca en TODOS los incidentes autorizados.
  const [texto, setTexto] = useState(q)
  useEffect(() => {
    const limpio = texto.trim()
    if (limpio === q) return
    const id = setTimeout(() => setParams({ ...(estado ? { estado } : {}), ...(limpio ? { q: limpio } : {}) }), 350)
    return () => clearTimeout(id)
  }, [texto, q, estado, setParams])

  const base = { ...(estado ? { estado } : {}), ...(q ? { q } : {}) }
  const cambiar = (nuevo: Record<string, string>) => setParams({ ...base, ...nuevo })
  const paginas = data ? Math.max(1, Math.ceil(data.total / TAMANO_PAGINA)) : 1

  return (
    <div className="space-y-6">
      <div className="flex flex-wrap items-end justify-between gap-4">
        <div>
          <h1 className="flex items-center gap-2 text-2xl font-semibold tracking-tight">{t('incidents.title')}<AyudaNexo tema="incidentesLista" /></h1>
          <p className="mt-1 text-fg-muted">{t('incidents.subtitle')}</p>
        </div>
        <div className="flex flex-wrap items-center gap-3">
        <Actualizar alPulsar={() => void refetch()} cargando={isFetching} actualizadoEn={dataUpdatedAt} />
        {tienePermiso('INCIDENTES_CREAR') && (
          <Link to="/incidentes/nuevo" className="inline-flex h-10 items-center gap-2 rounded-lg bg-brand px-4 text-sm font-semibold text-brand-fg hover:brightness-110">
            <Plus className="size-4" aria-hidden />
            {t('incidents.new')}
          </Link>
        )}
        </div>
      </div>

      <div className="flex flex-wrap items-center gap-3">
        <div className="relative">
          <Search className="pointer-events-none absolute left-3 top-1/2 size-4 -translate-y-1/2 text-fg-muted" aria-hidden />
          <input type="search" aria-label={t('incidents.search')} placeholder={t('incidents.search')} maxLength={100} value={texto} onChange={(e) => setTexto(e.target.value)} className="h-10 w-64 rounded-lg border border-line-strong bg-surface pl-9 pr-3 text-sm" />
        </div>
        <label htmlFor="filtro-estado" className="text-sm font-medium">{t('incidents.filterState')}</label>
        <select
          id="filtro-estado"
          value={estado}
          onChange={(e) => setParams({ ...(e.target.value ? { estado: e.target.value } : {}), ...(q ? { q } : {}) })}
          className="h-10 rounded-lg border border-line-strong bg-surface px-3 text-sm"
        >
          <option value="">{t('incidents.allStates')}</option>
          {ESTADOS.map((e) => <option key={e} value={e}>{t(`incidents.states.${e}`)}</option>)}
        </select>
        {data && <span className="text-sm text-fg-muted" aria-live="polite">{t('incidents.results', { count: data.total })}</span>}
      </div>

      {isError && (
        <div className="space-y-3">
          <Alert tipo="error" referencia={mensajeDeError(error, t).referencia}>{t('incidents.loadError')} {mensajeDeError(error, t).texto}</Alert>
          <Button variante="secondary" onClick={() => void refetch()} cargando={isFetching}>{t('common.retry')}</Button>
        </div>
      )}
      {isPending && <p className="text-fg-muted" role="status">{t('common.loading')}</p>}

      {data && data.total === 0 && (
        <div className="rounded-xl border border-dashed border-line py-14 text-center">
          <p className="font-medium">{estado || q ? t('incidents.emptyFiltered') : t('incidents.emptyTitle')}</p>
          {!estado && !q && <p className="mt-1 text-fg-muted">{t('incidents.emptyText')}</p>}
        </div>
      )}

      {data && data.contenido.length > 0 && (
        <div className="overflow-x-auto rounded-xl border border-line bg-surface">
          <table className="w-full min-w-[40rem] text-left text-sm">
            <thead className="border-b border-line text-fg-muted">
              <tr>
                <th scope="col" className="px-4 py-3 font-medium">{t('incidents.code')}</th>
                <th scope="col" className="px-4 py-3 font-medium">{t('incidents.name')}</th>
                <th scope="col" className="px-4 py-3 font-medium">{t('incidents.state')}</th>
                <th scope="col" className="px-4 py-3 font-medium">{t('incidents.openedAt')}</th>
              </tr>
            </thead>
            <tbody className="divide-y divide-line">
              {data.contenido.map((i) => (
                <tr key={i.id} className="hover:bg-surface-2">
                  <td className="px-4 py-3 font-mono text-xs"><Link to={`/incidentes/${i.id}`} className="text-accent hover:underline">{i.codigo}</Link></td>
                  <td className="max-w-md truncate px-4 py-3">{i.titulo}</td>
                  <td className="px-4 py-3"><StateBadge estado={i.estado} /></td>
                  <td className="whitespace-nowrap px-4 py-3 text-fg-muted">{fechaHora(i.abiertoAt)}</td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      )}

      {data && data.total > TAMANO_PAGINA && (
        <nav className="flex items-center justify-between" aria-label={t('incidents.pagination')}>
          <Button variante="secondary" disabled={pagina === 0} onClick={() => cambiar({ pagina: String(pagina - 1) })}>{t('incidents.prev')}</Button>
          <span className="text-sm text-fg-muted">{t('incidents.pageOf', { page: pagina + 1, total: paginas })}</span>
          <Button variante="secondary" disabled={pagina + 1 >= paginas} onClick={() => cambiar({ pagina: String(pagina + 1) })}>{t('incidents.next')}</Button>
        </nav>
      )}
    </div>
  )
}
