/* eslint-disable react-refresh/only-export-components -- constantes y fabrica del borrador junto a sus componentes */
import { useMutation, useQueries, useQuery } from '@tanstack/react-query'
import { useEffect, useState } from 'react'
import { useTranslation } from 'react-i18next'
import { mensajeDeError } from '@/shared/lib/errores'
import { Alert } from '@/shared/ui/Alert'
import { Button } from '@/shared/ui/Button'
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
/**
 * Borrador EN MEMORIA de la pestana (no se escribe en localStorage ni en el servidor: puede contener informacion sensible). Sobrevive a navegar dentro de la aplicacion y se separa por
 * usuario; se pierde al recargar o cerrar la pestana, y para eso el navegador avisa mientras haya texto sin imprimir. No hay persistencia en el servidor (requeriria tablas nuevas y autorizacion).
 */
let enMemoria: { usuario: string; b: Borrador } | null = null
export const limpiarBorrador = () => { enMemoria = null }
export const tieneTexto = (b: Borrador) => [b.referencia, b.titulo, b.destinatario, b.cargoDestinatario, b.cargoAutor, b.periodo, ...SECCIONES.map((k) => b[k]),
  ...Object.values(b.incidentes).flatMap((x) => Object.values(x))].some((x) => x.trim() !== '')
export function useBorrador(usuario: string, autor: string): [Borrador, (b: Borrador) => void] {
  const [b, setB] = useState<Borrador>(() => (enMemoria && enMemoria.usuario === usuario ? enMemoria.b : borradorVacio(autor)))
  const poner = (n: Borrador) => { enMemoria = { usuario, b: n }; setB(n) }
  const sucio = tieneTexto(b)
  useEffect(() => {
    if (!sucio) return
    const f = (e: BeforeUnloadEvent) => { e.preventDefault(); e.returnValue = '' }
    window.addEventListener('beforeunload', f)
    return () => window.removeEventListener('beforeunload', f)
  }, [sucio])
  return [b, poner]
}

export const SECCIONES = ['antecedentes', 'resumen', 'alcance', 'objetivos', 'marco', 'conclusiones', 'recomendaciones', 'anexos'] as const
export const CAMPOS_INCIDENTE = ['descripcion', 'analisis', 'solucion', 'medidas', 'pendientes', 'seguimiento'] as const
type CampoInc = (typeof CAMPOS_INCIDENTE)[number]

const area = 'w-full rounded-lg border border-line-strong bg-surface px-3 py-2 text-sm'

/**
 * Nexo propone el texto de UN apartado (Qwen local, a partir de los incidentes elegidos). Es una propuesta: se puede aceptar (si ya hay texto manual pide confirmar y ofrece AÑADIR o
 * REEMPLAZAR), editar en la caja o rechazar, y reintentar solo a peticion. No guarda nada, no modifica incidentes ni riesgos y no abre conversaciones.
 */
function NexoApartado({ seccion, ids, actual, onTexto }: { seccion: string; ids: string[]; actual: string; onTexto: (t: string) => void }) {
  const { t, i18n } = useTranslation()
  const idioma = i18n.language?.startsWith('en') ? 'en' : 'es'
  const [propuesta, setPropuesta] = useState<{ texto: string; aviso: string } | null>(null)
  const m = useMutation({ mutationFn: () => registroExtra.redaccionNexo(ids, seccion, idioma), onSuccess: (r) => setPropuesta({ texto: r.texto, aviso: r.aviso }) })
  const aceptar = (modo: 'anadir' | 'reemplazar') => { if (propuesta) { onTexto(modo === 'anadir' && actual.trim() ? `${actual.trimEnd()}\n\n${propuesta.texto}` : propuesta.texto); setPropuesta(null) } }
  return (
    <div className="space-y-2">
      <Button type="button" variante="secondary" className="h-8 px-2 text-xs" cargando={m.isPending} disabled={ids.length === 0} onClick={() => { setPropuesta(null); m.mutate() }}>{t('risk.report.nexo.ask')}</Button>
      {m.isError && <Alert tipo="error" referencia={mensajeDeError(m.error, t).referencia}>{mensajeDeError(m.error, t).texto}</Alert>}
      {propuesta && (
        <div role="group" aria-label={t('risk.report.nexo.proposal')} className="space-y-2 rounded-lg border border-line bg-surface-2 p-3 text-sm">
          <p className="text-xs text-fg-muted">{propuesta.aviso}</p>
          <textarea value={propuesta.texto} onChange={(e) => setPropuesta({ ...propuesta, texto: e.target.value })} rows={5} maxLength={2500} className={area} aria-label={t('risk.report.nexo.proposal')} />
          <div className="flex flex-wrap gap-2">
            {actual.trim() ? (
              <>
                <Button type="button" className="h-8 px-2 text-xs" onClick={() => aceptar('anadir')}>{t('risk.report.nexo.append')}</Button>
                <Button type="button" variante="danger" className="h-8 px-2 text-xs" onClick={() => { if (window.confirm(t('risk.report.nexo.confirmReplace'))) aceptar('reemplazar') }}>{t('risk.report.nexo.replace')}</Button>
              </>
            ) : <Button type="button" className="h-8 px-2 text-xs" onClick={() => aceptar('reemplazar')}>{t('risk.report.nexo.accept')}</Button>}
            <Button type="button" variante="secondary" className="h-8 px-2 text-xs" onClick={() => { setPropuesta(null); m.mutate() }}>{t('risk.report.nexo.retry')}</Button>
            <Button type="button" variante="ghost" className="h-8 px-2 text-xs" onClick={() => setPropuesta(null)}>{t('risk.report.nexo.reject')}</Button>
          </div>
        </div>
      )}
    </div>
  )
}
const SECCION_NEXO: Record<string, string | undefined> = { antecedentes: 'antecedentes', resumen: 'resumen', alcance: 'alcance', objetivos: 'objetivos', conclusiones: 'conclusiones', recomendaciones: 'recomendaciones' }
const CAMPO_NEXO: Partial<Record<string, string>> = { descripcion: 'descripcion', analisis: 'analisis', solucion: 'solucion' }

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
          <textarea value={b[k]} onChange={(e) => set(k, e.target.value)} rows={4} maxLength={8000} className={`${area} mt-1 font-normal`} />
          {SECCION_NEXO[k] && <span className="mt-1 block font-normal"><NexoApartado seccion={SECCION_NEXO[k]!} ids={incidentes.map((x) => x.id)} actual={b[k]} onTexto={(x) => set(k, x)} /></span>}</label>
      ))}
      {incidentes.map((i) => (
        <fieldset key={i.id} className="space-y-2 rounded-lg border border-line p-3">
          <legend className="px-1 text-sm font-semibold">{t('risk.report.incidentLegend', { codigo: i.codigo })}</legend>
          {CAMPOS_INCIDENTE.map((k) => (
            <label key={k} className="block text-sm font-medium">{t(`risk.report.inc.${k}`)}
              <textarea value={b.incidentes[i.id]?.[k] ?? ''} onChange={(e) => setInc(i.id, k, e.target.value)} rows={3} maxLength={8000} className={`${area} mt-1 font-normal`} />
              {CAMPO_NEXO[k] && <span className="mt-1 block font-normal"><NexoApartado seccion={CAMPO_NEXO[k]!} ids={[i.id]} actual={b.incidentes[i.id]?.[k] ?? ''} onTexto={(x) => setInc(i.id, k, x)} /></span>}</label>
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

/** Mapa de calor 5x5 de los riesgos del registro: cada codigo aparece en la celda de su valoracion INHERENTE (I), RESIDUAL (R, solo si existe) y OBJETIVO (O, meta). No se inventan posiciones. */
function MapaCalorRegistro({ vinculados, celdas }: { vinculados: Informe[]; celdas: { probabilidad: number; impacto: number; valor: number; nivel: string }[] }) {
  const { t } = useTranslation()
  const escala = [1, 2, 3, 4, 5]
  const marcas = (p: number, i: number) => vinculados.flatMap((x) => ([['I', x.riesgo.inherente], ['R', x.riesgo.residual], ['O', x.riesgo.objetivo]] as const)
    .map(([m, v]) => (v && v.probabilidad === p && v.impacto === i ? `${x.riesgo.codigo} ${m}` : null)).filter((s): s is string => s !== null))
  return (
    <div>
      <table className="w-full border-collapse text-center" data-testid="mapa-registro">
        <caption className="pb-1 text-left text-sm font-medium">{t('risk.report.heatTitle')}</caption>
        <thead><tr><th scope="col" className="p-1 text-left font-medium text-fg-muted">{t('risk.matrix.corner')}</th>{escala.map((i) => <th key={i} scope="col" className="p-1 font-medium">{t('risk.matrix.impact', { n: i })}</th>)}</tr></thead>
        <tbody>
          {[...escala].reverse().map((p) => (
            <tr key={p}>
              <th scope="row" className="p-1 text-left font-medium">{t('risk.matrix.probability', { n: p })}</th>
              {escala.map((i) => {
                const c = celdas.find((x) => x.probabilidad === p && x.impacto === i)
                return (
                  <td key={i} data-celda={`${p}-${i}`} className="h-14 border border-line p-1 align-top">
                    <div className="text-fg-muted">{c ? `${c.valor} · ${t(`risk.levels.${c.nivel}`, { defaultValue: c.nivel })}` : ''}</div>
                    {marcas(p, i).map((s) => <div key={s} className="font-mono font-semibold">{s}</div>)}
                  </td>
                )
              })}
            </tr>
          ))}
        </tbody>
      </table>
      <p className="pt-1 text-fg-muted">{t('risk.report.heatLegend')}</p>
    </div>
  )
}

const V = ({ v }: { v: Valor | null }) => (v ? <span className="whitespace-nowrap font-mono">{v.probabilidad}×{v.impacto}={v.valor} <NivelBadge nivel={v.nivel} /></span> : <span className="text-fg-muted">—</span>)

/**
 * Matriz y planes de accion de los riesgos APROBADOS del registro vinculados a los incidentes elegidos. Dividida en dos tablas relacionadas (valoracion; controles y plan) para que
 * nada quede cortado. El residual solo aparece si existe (con control verificado) y el objetivo se rotula como meta; sin registros se dice, no se inventa.
 */
export function MatrizYPlanes({ ids, celdas }: { ids: string[]; celdas?: { probabilidad: number; impacto: number; valor: number; nivel: string }[] }) {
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
      <MapaCalorRegistro vinculados={vinculados} celdas={celdas ?? []} />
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
