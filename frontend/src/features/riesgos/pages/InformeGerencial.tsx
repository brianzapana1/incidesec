/* eslint-disable react-refresh/only-export-components -- constantes y fabrica del borrador junto a sus componentes */
import { useQueries, useQuery } from '@tanstack/react-query'
import { useTranslation } from 'react-i18next'
import { incidentsApi } from '@/features/incidents/api/incidentsApi'
import { fechaHora } from '@/shared/lib/format'
import { NivelBadge } from '../components/NivelBadge'
import { registroApi, registroExtra, type Informe, type Valor } from '../registro/registroApi'

/**
 * Informe gerencial editable (S101). SEPARA lo factual (datos que el servidor ya tiene para la organizacion de la sesion: incidentes, riesgos del registro, controles) de la narrativa
 * (texto que redacta la persona). Editar el informe NO modifica incidentes ni riesgos: todo el texto vive solo en esta pantalla y se pierde al salir (no se guarda en el navegador ni
 * en el servidor). Lo que no consta se dice «no registrado»; no se inventa. Estructura general institucional (antecedentes, resumen, alcance, objetivos, marco, desarrollo,
 * analisis, matriz, planes, conclusiones, recomendaciones, anexos); no copia ningun documento externo.
 */
export interface Borrador {
  referencia: string; titulo: string; destinatario: string; cargoDestinatario: string; autor: string; cargoAutor: string; fecha: string; periodo: string
  antecedentes: string; resumen: string; alcance: string; objetivos: string; marco: string; conclusiones: string; recomendaciones: string; anexos: string
  incidentes: Record<string, { descripcion: string; analisis: string; solucion: string; medidas: string; pendientes: string; seguimiento: string }>
}
export const borradorVacio = (autor: string): Borrador => ({
  referencia: '', titulo: '', destinatario: '', cargoDestinatario: '', autor, cargoAutor: '', fecha: new Date().toISOString().slice(0, 10), periodo: '',
  antecedentes: '', resumen: '', alcance: '', objetivos: '', marco: '', conclusiones: '', recomendaciones: '', anexos: '', incidentes: {},
})
export const SECCIONES = ['antecedentes', 'resumen', 'alcance', 'objetivos', 'marco', 'conclusiones', 'recomendaciones', 'anexos'] as const
export const CAMPOS_INCIDENTE = ['descripcion', 'analisis', 'solucion', 'medidas', 'pendientes', 'seguimiento'] as const
type CampoInc = (typeof CAMPOS_INCIDENTE)[number]

const area = 'w-full rounded-lg border border-line-strong bg-surface px-3 py-2 text-sm'

/** Formulario de elaboracion (no se imprime). Cada texto es editable y distinto de los datos oficiales. */
export function FormularioInforme({ b, onB, incidentes }: { b: Borrador; onB: (b: Borrador) => void; incidentes: { id: string; codigo: string }[] }) {
  const { t } = useTranslation()
  const set = <K extends keyof Borrador>(k: K, v: Borrador[K]) => onB({ ...b, [k]: v })
  const setInc = (id: string, k: CampoInc, v: string) => onB({ ...b, incidentes: { ...b.incidentes, [id]: { ...vacioInc, ...b.incidentes[id], [k]: v } } })
  const campo = (k: 'referencia' | 'titulo' | 'destinatario' | 'cargoDestinatario' | 'autor' | 'cargoAutor' | 'periodo') => (
    <label className="block text-sm">{t(`risk.report.f.${k}`)}<input value={b[k]} onChange={(e) => set(k, e.target.value)} maxLength={200} className="mt-1 h-10 w-full rounded-lg border border-line-strong bg-surface px-3" /></label>
  )
  return (
    <section aria-labelledby="inf-form" className="space-y-4 rounded-xl border border-line bg-surface p-4 print:hidden">
      <div><h2 id="inf-form" className="font-semibold">{t('risk.report.formTitle')}</h2><p className="text-sm text-fg-muted">{t('risk.report.formHelp')}</p></div>
      <div className="grid gap-3 sm:grid-cols-2">
        {campo('referencia')}{campo('titulo')}{campo('destinatario')}{campo('cargoDestinatario')}{campo('autor')}{campo('cargoAutor')}{campo('periodo')}
        <label className="block text-sm">{t('risk.report.f.fecha')}<input type="date" value={b.fecha} onChange={(e) => set('fecha', e.target.value)} className="mt-1 h-10 w-full rounded-lg border border-line-strong bg-surface px-3" /></label>
      </div>
      {SECCIONES.map((k) => (
        <label key={k} className="block text-sm font-medium">{t(`risk.report.s.${k}`)}{k === 'marco' ? ` ${t('risk.report.optional')}` : ''}
          <textarea value={b[k]} onChange={(e) => set(k, e.target.value)} rows={4} maxLength={8000} className={`${area} mt-1 font-normal`} /></label>
      ))}
      {incidentes.map((i) => (
        <fieldset key={i.id} className="space-y-2 rounded-lg border border-line p-3">
          <legend className="px-1 text-sm font-semibold">{t('risk.report.incidentLegend', { codigo: i.codigo })}</legend>
          {CAMPOS_INCIDENTE.map((k) => (
            <label key={k} className="block text-sm font-medium">{t(`risk.report.inc.${k}`)}
              <textarea value={b.incidentes[i.id]?.[k] ?? ''} onChange={(e) => setInc(i.id, k, e.target.value)} rows={3} maxLength={8000} className={`${area} mt-1 font-normal`} /></label>
          ))}
        </fieldset>
      ))}
    </section>
  )
}
const vacioInc = { descripcion: '', analisis: '', solucion: '', medidas: '', pendientes: '', seguimiento: '' }

function Texto({ titulo, texto }: { titulo: string; texto: string }) {
  if (!texto.trim()) return null // lo no redactado no se inventa ni se imprime como seccion vacia
  return <section className="space-y-1 text-sm [break-inside:avoid-page]"><h3 className="font-semibold">{titulo}</h3><p className="whitespace-pre-wrap">{texto}</p></section>
}

/** Encabezado institucional del informe: referencia, destinatario, autor y fecha del formulario. */
export function CabeceraInforme({ b }: { b: Borrador }) {
  const { t } = useTranslation()
  const filas: [string, string][] = [['referencia', b.referencia], ['destinatario', [b.destinatario, b.cargoDestinatario].filter(Boolean).join(' — ')], ['autor', [b.autor, b.cargoAutor].filter(Boolean).join(' — ')], ['fecha', b.fecha], ['periodo', b.periodo]]
  return (
    <section className="space-y-1 text-sm">
      {b.titulo && <h2 className="text-xl font-semibold">{b.titulo}</h2>}
      <dl className="grid grid-cols-[9rem_1fr] gap-x-3 gap-y-0.5">
        {filas.filter(([, v]) => v).map(([k, v]) => <div key={k} className="contents"><dt className="text-fg-muted">{t(`risk.report.f.${k}`)}</dt><dd>{v}</dd></div>)}
      </dl>
    </section>
  )
}

export function NarrativaInforme({ b, clave }: { b: Borrador; clave: (typeof SECCIONES)[number] }) {
  const { t } = useTranslation()
  return <Texto titulo={t(`risk.report.s.${clave}`)} texto={b[clave]} />
}

/** Desarrollo de UN incidente: hechos registrados (solo lectura) + redaccion del autor. */
export function DesarrolloIncidente({ id, b, n }: { id: string; b: Borrador; n: number }) {
  const { t } = useTranslation()
  const q = useQuery({ queryKey: ['incidentes', 'informe', id], queryFn: () => incidentsApi.obtener(id), retry: false })
  const x = q.data
  const r = b.incidentes[id]
  const no = t('risk.report.notRecorded')
  return (
    <section className="space-y-2 text-sm [break-inside:avoid-page]">
      <h3 className="font-semibold">{n}. {x ? `${x.codigo} — ${x.titulo}` : t('common.loading')}</h3>
      {x && (
        <>
          <p className="text-xs text-fg-muted">{t('risk.report.facts')}</p>
          <dl className="grid grid-cols-[9rem_1fr] gap-x-3 gap-y-0.5">
            <dt className="text-fg-muted">{t('risk.report.inc.fecha')}</dt><dd>{fechaHora(x.abiertoAt)}</dd>
            <dt className="text-fg-muted">{t('risk.report.inc.estado')}</dt><dd>{t(`incidents.states.${x.estado}`, { defaultValue: x.estado })}</dd>
            <dt className="text-fg-muted">{t('risk.report.inc.responsable')}</dt><dd>{x.responsableId ? t('risk.report.assigned') : t('risk.report.unassigned')}</dd>
            <dt className="text-fg-muted">{t('risk.report.inc.registro')}</dt><dd className="whitespace-pre-wrap">{x.descripcion || no}</dd>
          </dl>
        </>
      )}
      {CAMPOS_INCIDENTE.filter((k) => r?.[k]?.trim()).map((k) => <div key={k}><h4 className="font-medium">{t(`risk.report.inc.${k}`)}</h4><p className="whitespace-pre-wrap">{r![k]}</p></div>)}
    </section>
  )
}

const V = ({ v }: { v: Valor | null }) => (v ? <span className="whitespace-nowrap font-mono">{v.probabilidad}×{v.impacto}={v.valor} <NivelBadge nivel={v.nivel} /></span> : <span className="text-fg-muted">—</span>)

/**
 * Matriz y planes de accion de los riesgos APROBADOS del registro vinculados a los incidentes elegidos. Dividida en dos tablas relacionadas (valoracion; controles y plan) para que
 * nada quede cortado. El residual solo aparece si existe (con control verificado) y el objetivo se rotula como meta; sin registros se dice, no se inventa.
 */
export function MatrizYPlanes({ ids }: { ids: string[] }) {
  const { t } = useTranslation()
  const lista = useQuery({ queryKey: ['riesgos', 'registro', 'lista', 0, 'informe'], queryFn: () => registroApi.listar(0, 50), retry: false })
  const aprobados = (lista.data?.contenido ?? []).filter((r) => r.estado === 'APROBADO')
  const informes = useQueries({ queries: aprobados.map((r) => ({ queryKey: ['riesgos', 'registro', 'informe', r.id], queryFn: () => registroExtra.informe(r.id), retry: false })) })
  const vinculados: Informe[] = informes.flatMap((q) => (q.data && q.data.incidentes.some((i) => ids.includes(i.id)) ? [q.data] : []))
  if (lista.isPending || informes.some((q) => q.isPending)) return <p className="text-sm text-fg-muted">{t('common.loading')}</p>
  if (vinculados.length === 0) return <p className="text-sm text-fg-muted">{t('risk.report.noRegistry')}</p>
  return (
    <div className="space-y-4 text-xs">
      <table className="w-full text-left">
        <caption className="pb-1 text-left text-sm font-medium">{t('risk.report.tableRating')}</caption>
        <thead className="border-b border-line text-fg-muted"><tr>{['id', 'incident', 'threat', 'vuln', 'inherent', 'residual', 'target'].map((k) => <th key={k} scope="col" className="px-1 py-1 font-medium">{t(`risk.report.col.${k}`)}</th>)}</tr></thead>
        <tbody className="divide-y divide-line">
          {vinculados.map((i) => (
            <tr key={i.riesgo.id} className="align-top [break-inside:avoid]">
              <td className="px-1 py-1 font-mono">{i.riesgo.codigo}</td>
              <td className="px-1 py-1">{i.incidentes.filter((x) => ids.includes(x.id)).map((x) => x.codigo).join(', ')}</td>
              <td className="px-1 py-1">{i.riesgo.amenaza}</td><td className="px-1 py-1">{i.riesgo.vulnerabilidad}</td>
              <td className="px-1 py-1"><V v={i.riesgo.inherente} /></td><td className="px-1 py-1"><V v={i.riesgo.residual} /></td><td className="px-1 py-1"><V v={i.riesgo.objetivo} /></td>
            </tr>
          ))}
        </tbody>
      </table>
      <p className="text-fg-muted">{t('risk.report.targetNote')}</p>
      <table className="w-full text-left">
        <caption className="pb-1 text-left text-sm font-medium">{t('risk.report.tablePlans')}</caption>
        <thead className="border-b border-line text-fg-muted"><tr>{['id', 'control', 'owner', 'due', 'status', 'evidence'].map((k) => <th key={k} scope="col" className="px-1 py-1 font-medium">{t(`risk.report.col.${k}`)}</th>)}</tr></thead>
        <tbody className="divide-y divide-line">
          {vinculados.flatMap((i) => i.controles.map((c) => (
            <tr key={c.control.id} className="align-top [break-inside:avoid]">
              <td className="px-1 py-1 font-mono">{i.riesgo.codigo}</td><td className="px-1 py-1">{c.control.codigo} · {c.control.descripcion}</td>
              <td className="px-1 py-1">{c.responsable ?? '—'}</td><td className="px-1 py-1">{c.control.fechaObjetivo ?? '—'}</td>
              <td className="px-1 py-1">{t(`risk.registry.controlStates.${c.control.estado}`, { defaultValue: c.control.estado })}</td><td className="px-1 py-1">{c.evidencia ?? '—'}</td>
            </tr>
          )))}
        </tbody>
      </table>
    </div>
  )
}
