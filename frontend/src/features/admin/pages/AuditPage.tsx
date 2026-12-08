import { useEffect, useRef, useState } from 'react'
import { AyudaNexo } from '@/features/ia/components/AyudaNexo'
import { useTranslation } from 'react-i18next'
import { useSearchParams } from 'react-router-dom'
import { fechaHora } from '@/shared/lib/format'
import { mensajeDeError } from '@/shared/lib/errores'
import { Alert } from '@/shared/ui/Alert'
import { Button } from '@/shared/ui/Button'
import { accionAuditoria } from '@/shared/lib/accionAuditoria'
import { describirDetalle } from '@/shared/lib/detalleAuditoria'
import { TAMANO_AUDITORIA, useAuditoria } from '../hooks/useAdmin'

const ACCION = /^[A-Z][A-Z0-9_]{0,99}$/
const ENTIDAD = /^[a-z][a-z0-9_]{0,79}$/

/** datetime-local ("2026-11-08T10:30", hora local) -> instante ISO-8601 que exige el backend; invalido -> undefined. */
const aInstante = (v: string | null) => {
  if (!v) return undefined
  const d = new Date(v)
  return Number.isNaN(d.getTime()) ? undefined : d.toISOString()
}

export default function AuditPage() {
  const { t } = useTranslation()
  // Filtros y pagina en la URL (compartibles). Solo los filtros que el backend acepta; los valores se validan antes de enviarse.
  const [params, setParams] = useSearchParams()
  const accion = ACCION.test(params.get('accion') ?? '') ? params.get('accion')! : ''
  const entidad = ENTIDAD.test(params.get('entidad') ?? '') ? params.get('entidad')! : ''
  const desde = params.get('desde') ?? ''
  const hasta = params.get('hasta') ?? ''
  const texto = (params.get('q') ?? '').slice(0, 100)
  const pagina = Math.min(100_000, Math.max(0, Math.trunc(Number(params.get('pagina'))) || 0))
  const rango = aInstante(desde) && aInstante(hasta) && aInstante(desde)! > aInstante(hasta)!

  const q = useAuditoria({ pagina, tamano: TAMANO_AUDITORIA, accion: accion || undefined, entidad: entidad || undefined, q: texto || undefined, desde: rango ? undefined : aInstante(desde), hasta: rango ? undefined : aInstante(hasta) })
  const [borrador, setBorrador] = useState({ q: texto, accion, entidad, desde, hasta })
  const [errorFiltro, setErrorFiltro] = useState<string | null>(null)
  // Busqueda y filtros REACTIVOS: se aplican solos 300 ms despues de la ultima pulsacion (sin boton Buscar), vuelven a la primera pagina y los resultados viejos nunca pisan a los nuevos
  // (la clave de la consulta incluye el filtro: TanStack Query descarta las respuestas de claves anteriores).
  const primera = useRef(true)
  useEffect(() => {
    if (primera.current) { primera.current = false; return }
    const f = window.setTimeout(() => {
      if (borrador.accion.trim() && !ACCION.test(borrador.accion.trim())) return setErrorFiltro('admin.audit.badAction')
      if (borrador.entidad.trim() && !ENTIDAD.test(borrador.entidad.trim())) return setErrorFiltro('admin.audit.badEntity')
      setErrorFiltro(null)
      const p: Record<string, string> = {}
      for (const [k, v] of Object.entries(borrador)) if (v.trim()) p[k] = v.trim()
      setParams(p, { replace: true })
    }, 300)
    return () => window.clearTimeout(f)
  }, [borrador, setParams])
  const aplicar = (e: React.FormEvent) => e.preventDefault()
  const paginas = q.data ? Math.max(1, Math.ceil(q.data.total / TAMANO_AUDITORIA)) : 1
  const ir = (n: number) => setParams({ ...Object.fromEntries(params), pagina: String(n) })
  const campo = 'h-10 rounded-lg border border-line-strong bg-surface px-3 text-sm'

  return (
    <div className="space-y-6">
      <div>
        <h1 className="flex items-center gap-2 text-2xl font-semibold tracking-tight">{t('admin.audit.title')}<AyudaNexo tema="auditoria" /></h1>
        <p className="mt-1 text-fg-muted">{t('admin.audit.subtitle')}</p>
      </div>

      <form onSubmit={aplicar} className="flex flex-wrap items-end gap-3" aria-label={t('admin.audit.filters')}>
        <div className="space-y-1"><label htmlFor="a-q" className="block text-sm font-medium">{t('admin.audit.search')}</label>
          <input id="a-q" type="search" value={borrador.q} maxLength={100} onChange={(e) => setBorrador({ ...borrador, q: e.target.value })} placeholder={t('admin.audit.searchHint')} className={`${campo} w-full sm:w-72`} /></div>
        <div className="space-y-1"><label htmlFor="a-accion" className="block text-sm font-medium">{t('admin.audit.action')}</label>
          <input id="a-accion" value={borrador.accion} onChange={(e) => setBorrador({ ...borrador, accion: e.target.value.toUpperCase() })} placeholder="LOGIN_EXITOSO" className={`${campo} w-full font-mono sm:w-48`} /></div>
        <div className="space-y-1"><label htmlFor="a-entidad" className="block text-sm font-medium">{t('admin.audit.entity')}</label>
          <input id="a-entidad" value={borrador.entidad} onChange={(e) => setBorrador({ ...borrador, entidad: e.target.value.toLowerCase() })} placeholder="usuarios" className={`${campo} w-full font-mono sm:w-40`} /></div>
        <div className="space-y-1"><label htmlFor="a-desde" className="block text-sm font-medium">{t('admin.audit.from')}</label>
          <input id="a-desde" type="datetime-local" value={borrador.desde} onChange={(e) => setBorrador({ ...borrador, desde: e.target.value })} className={campo} /></div>
        <div className="space-y-1"><label htmlFor="a-hasta" className="block text-sm font-medium">{t('admin.audit.to')}</label>
          <input id="a-hasta" type="datetime-local" value={borrador.hasta} onChange={(e) => setBorrador({ ...borrador, hasta: e.target.value })} className={campo} /></div>
        <Button type="button" variante="secondary" onClick={() => setBorrador({ q: '', accion: '', entidad: '', desde: '', hasta: '' })}>{t('admin.audit.clear')}</Button>
      </form>
      {errorFiltro && <Alert tipo="error">{t(errorFiltro)}</Alert>}
      {rango && <Alert tipo="error">{t('admin.audit.badRange')}</Alert>}

      {q.isPending && <p className="text-fg-muted" role="status">{t('common.loading')}</p>}
      {q.isError && (
        <div className="space-y-3">
          <Alert tipo="error" referencia={mensajeDeError(q.error, t).referencia}>{mensajeDeError(q.error, t).texto}</Alert>
          <Button variante="secondary" onClick={() => void q.refetch()}>{t('common.retry')}</Button>
        </div>
      )}
      {q.data && <p className="text-sm text-fg-muted" aria-live="polite">{t('admin.audit.count', { count: q.data.total })}</p>}
      {q.data?.total === 0 && <p className="rounded-xl border border-dashed border-line py-12 text-center text-fg-muted">{t('admin.audit.empty')}</p>}
      {q.data && q.data.total > TAMANO_AUDITORIA && <Paginador pagina={pagina} paginas={paginas} ir={ir} />}
      {q.data && q.data.contenido.length > 0 && (
        <div className="overflow-x-auto rounded-xl border border-line bg-surface">
          <table className="w-full min-w-[46rem] text-left text-sm">
            <thead className="border-b border-line text-fg-muted">
              <tr>
                <th scope="col" className="px-4 py-3 font-medium">{t('admin.audit.when')}</th>
                <th scope="col" className="px-4 py-3 font-medium">{t('admin.audit.actor')}</th>
                <th scope="col" className="px-4 py-3 font-medium">{t('admin.audit.action')}</th>
                <th scope="col" className="px-4 py-3 font-medium">{t('admin.audit.entity')}</th>
                <th scope="col" className="px-4 py-3 font-medium">{t('admin.audit.detail')}</th>
              </tr>
            </thead>
            <tbody className="divide-y divide-line">
              {q.data.contenido.map((e) => (
                <tr key={e.id} className="align-top hover:bg-surface-2">
                  <td className="whitespace-nowrap px-4 py-3 text-fg-muted">{fechaHora(e.creadoAt)}</td>
                  <td className="px-4 py-3">
                    {e.actorNombre ? (
                      <>
                        <p className="font-medium">{e.actorNombre}</p>
                        {e.actorCorreo && <p className="break-all text-xs text-fg-muted">{e.actorCorreo}</p>}
                        {e.actorEstado && e.actorEstado !== 'ACTIVO' && <p className="text-xs text-fg-muted">{t(`admin.audit.estado.${e.actorEstado}`)}</p>}
                      </>
                    ) : e.actorId ? (
                      <p className="text-xs text-fg-muted">{t('admin.audit.estado.NO_DISPONIBLE')}</p>
                    ) : (
                      <p>{t(e.actorTipo === 'INTEGRACION' ? 'admin.audit.integration' : 'admin.audit.system')}</p>
                    )}
                    {e.actorId && (
                      <details className="mt-1">
                        <summary className="cursor-pointer text-xs text-accent">{t('admin.audit.technicalId')}</summary>
                        <code className="break-all text-xs text-fg-muted">{e.actorId}</code>
                      </details>
                    )}
                  </td>
                  <td className="px-4 py-3"><span>{accionAuditoria(e.accion, t)}</span><span className="block font-mono text-xs text-fg-muted" title={t('admin.audit.technicalId')}>{e.accion}</span></td>
                  <td className="px-4 py-3 font-mono text-xs">{e.entidad}</td>
                  <td className="px-4 py-3">
                    {e.detalle ? <DetalleEvento detalle={e.detalle} /> : <span className="text-fg-muted">{t('common.none')}</span>}
                  </td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      )}
      {q.data && q.data.total > TAMANO_AUDITORIA && <Paginador pagina={pagina} paginas={paginas} ir={ir} />}
    </div>
  )
}

/** Paginacion superior e inferior: los dos controles leen la misma pagina (parametro de la URL) y no pueden desincronizarse. */
function Paginador({ pagina, paginas, ir }: { pagina: number; paginas: number; ir: (n: number) => void }) {
  const { t } = useTranslation()
  return (
    <nav className="flex items-center justify-between" aria-label={t('incidents.pagination')}>
      <Button variante="secondary" disabled={pagina === 0} onClick={() => ir(pagina - 1)}>{t('incidents.prev')}</Button>
      <span className="text-sm text-fg-muted">{t('incidents.pageOf', { page: pagina + 1, total: paginas })}</span>
      <Button variante="secondary" disabled={pagina + 1 >= paginas} onClick={() => ir(pagina + 1)}>{t('incidents.next')}</Button>
    </nav>
  )
}

/** Detalle legible (sin JSON crudo en la vista ordinaria); los datos originales siguen disponibles aparte para la trazabilidad. */
function DetalleEvento({ detalle }: { detalle: string }) {
  const { t } = useTranslation()
  const d = describirDetalle(detalle, t)
  return (
    <details>
      <summary className="cursor-pointer text-accent">{t('admin.audit.show')}</summary>
      {d?.resumen && <p className="mt-1 text-sm">{d.resumen}</p>}
      {d && d.campos.length > 0 && (
        <dl className="mt-1 grid max-w-sm grid-cols-[auto_1fr] gap-x-3 gap-y-0.5 text-xs">
          {d.campos.map((c) => (
            <div key={c.etiqueta} className="contents">
              <dt className="text-fg-muted">{c.etiqueta}</dt>
              <dd className="break-all" title={c.completo}>{c.valor}</dd>
            </div>
          ))}
        </dl>
      )}
      <details className="mt-1">
        <summary className="cursor-pointer text-xs text-fg-muted">{t('admin.audit.original')}</summary>
        {/* Texto plano escapado por React; el backend decide que registra. */}
        <pre className="mt-1 max-w-sm overflow-x-auto whitespace-pre-wrap break-all text-xs text-fg-muted">{detalle}</pre>
      </details>
    </details>
  )
}
