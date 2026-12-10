/* eslint-disable react-refresh/only-export-components -- constantes y fabrica del borrador junto a sus componentes */
import { useMutation, useQueries, useQuery } from '@tanstack/react-query'
import { useEffect, useRef, useState } from 'react'
import type { TFunction } from 'i18next'
import { useTranslation } from 'react-i18next'
import { mensajeDeError } from '@/shared/lib/errores'
import { Alert } from '@/shared/ui/Alert'
import { Button } from '@/shared/ui/Button'
import { incidentsApi } from '@/features/incidents/api/incidentsApi'
import { fechaHora } from '@/shared/lib/format'
import { NivelBadge } from '../components/NivelBadge'
import { registroApi, registroExtra, type Informe, type Valor } from '../registro/registroApi'

/**
 * Informe gerencial (S105). SEPARA lo factual (cabecera, incidentes, riesgos y controles: datos del servidor) de la narrativa, que Nexo (Qwen local) REDACTA AUTOMATICAMENTE a partir
 * de los incidentes elegidos y que la persona revisa y edita antes de imprimir. Editar NO modifica incidentes ni riesgos. Nada se guarda en el navegador ni en el servidor: el borrador vive
 * en la memoria de la pestana (sobrevive a navegar dentro de la aplicacion; el navegador avisa antes de perderlo al recargar). Lo que no consta no se inventa.
 * Estructura: antecedentes, alcance, objetivo, desarrollo por incidente (un parrafo integrado y su solucion propuesta), matriz y evaluacion de riesgos, planes de tratamiento y recomendaciones.
 */
export interface Borrador {
  antecedentes: string; alcance: string; objetivo: string; recomendaciones: string
  incidentes: Record<string, { parrafo: string; solucion: string }>
}
export const borradorVacio = (): Borrador => ({ antecedentes: '', alcance: '', objetivo: '', recomendaciones: '', incidentes: {} })
/**
 * Borrador EN MEMORIA de la pestana (no se escribe en localStorage ni en el servidor: puede contener informacion sensible), separado por usuario. Persistirlo en el servidor requeriria
 * tablas nuevas y autorizacion expresa.
 */
let enMemoria: { usuario: string; b: Borrador } | null = null
/** true si la persona escribio o acepto texto a mano en este borrador: descartarlo exige confirmacion. */
let manual = false
export const hayEdicionManual = () => manual
export const marcarManual = () => { manual = true }
export const limpiarBorrador = () => { enMemoria = null; manual = false }
export const SECCIONES = ['antecedentes', 'alcance', 'objetivo', 'recomendaciones'] as const
export const CAMPOS_INCIDENTE = ['parrafo', 'solucion'] as const
type CampoInc = (typeof CAMPOS_INCIDENTE)[number]
export const tieneTexto = (b: Borrador) => [...SECCIONES.map((k) => b[k]), ...Object.values(b.incidentes).flatMap((x) => Object.values(x))].some((x) => x.trim() !== '')
export function useBorrador(usuario: string): [Borrador, (f: (prev: Borrador) => Borrador) => void, () => void] {
  const [b, setB] = useState<Borrador>(() => (enMemoria && enMemoria.usuario === usuario ? enMemoria.b : borradorVacio()))
  const poner = (f: (prev: Borrador) => Borrador) => setB((prev) => { const n = f(prev); enMemoria = { usuario, b: n }; return n })
  const descartar = () => { manual = false; enMemoria = { usuario, b: borradorVacio() }; setB(borradorVacio()) }
  const sucio = tieneTexto(b)
  useEffect(() => {
    if (!sucio) return
    const f = (e: BeforeUnloadEvent) => { e.preventDefault(); e.returnValue = '' }
    window.addEventListener('beforeunload', f)
    return () => window.removeEventListener('beforeunload', f)
  }, [sucio])
  return [b, poner, descartar]
}

/** Identificador del informe generado por el cliente a partir de la fecha y de los codigos elegidos (FNV-1a): reproducible y sin consecutivo persistente (no existe un registro que lo garantice). */
export function referenciaInforme(codigos: string[], fecha: Date): string {
  let h = 0x811c9dc5
  for (const c of [...codigos].sort().join('|')) { h ^= c.charCodeAt(0); h = Math.imul(h, 0x01000193) >>> 0 }
  const d = `${fecha.getFullYear()}${String(fecha.getMonth() + 1).padStart(2, '0')}${String(fecha.getDate()).padStart(2, '0')}`
  return `INF-${d}-${h.toString(16).toUpperCase().padStart(8, '0').slice(0, 6)}`
}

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
      {actual.trim() !== '' && <Button type="button" variante="secondary" className="h-8 px-2 text-xs" cargando={m.isPending} disabled={ids.length === 0} onClick={() => { setPropuesta(null); m.mutate() }}>{t('risk.report.nexo.regenerate')}</Button>}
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
/** Preferencia de interfaz NO sensible: la persona autorizo una vez el borrador automatico con Nexo (Ollama local). */
const CLAVE_INFORME_AUTO = 'incidesec.nexo.informe.auto'
/** Secciones y campos que Nexo redacta (clave del apartado del backend). */
const SECCION_NEXO: Record<string, string | undefined> = { antecedentes: 'antecedentes', alcance: 'alcance', objetivo: 'objetivos', recomendaciones: 'recomendaciones' }
const CAMPO_NEXO: Record<CampoInc, string> = { parrafo: 'parrafo', solucion: 'solucion' }

type Tarea = { clave: string; etiqueta: string; seccion: string; ids: string[]; vacio: (b: Borrador) => boolean; poner: (prev: Borrador, texto: string) => Borrador }

/** Plan de generacion: antecedentes, alcance, objetivo, por incidente parrafo y solucion, y recomendaciones. Solo se rellenan los campos VACIOS (no se pisa texto manual). */
function plan(incidentes: { id: string; codigo: string }[], t: TFunction): Tarea[] {
  const todos = incidentes.map((x) => x.id)
  const campo = (k: (typeof SECCIONES)[number], seccion: string): Tarea => ({ clave: k, etiqueta: t(`risk.report.s.${k}`), seccion, ids: todos, vacio: (b) => !b[k].trim(), poner: (p, x) => ({ ...p, [k]: x }) })
  const porInc = incidentes.flatMap((i) => CAMPOS_INCIDENTE.map((k): Tarea => ({ clave: `${i.id}:${k}`, etiqueta: `${i.codigo} · ${t(`risk.report.inc.${k}`)}`, seccion: CAMPO_NEXO[k], ids: [i.id],
    vacio: (b) => !(b.incidentes[i.id]?.[k] ?? '').trim(), poner: (p, x) => ({ ...p, incidentes: { ...p.incidentes, [i.id]: { ...(p.incidentes[i.id] ?? { parrafo: '', solucion: '' }), [k]: x } } }) })))
  return [campo('antecedentes', 'antecedentes'), campo('alcance', 'alcance'), campo('objetivo', 'objetivos'), ...porInc, campo('recomendaciones', 'recomendaciones')]
}

/**
 * Elaboracion del informe: un boton genera TODO el borrador con Nexo, UNA seccion a la vez (nunca varias inferencias simultaneas a Ollama), con progreso por seccion y sin pisar texto ya
 * escrito. Si una seccion falla, el resto continua y solo esa se reintenta. Debajo, cada texto es editable y puede regenerarse (aceptar, añadir, reemplazar con confirmacion o rechazar).
 */
export function FormularioInforme({ b, onB, descartar, incidentes }: { b: Borrador; onB: (f: (prev: Borrador) => Borrador) => void; descartar: () => void; incidentes: { id: string; codigo: string }[] }) {
  const { t, i18n } = useTranslation()
  const idioma = i18n.language?.startsWith('en') ? 'en' : 'es'
  const [estado, setEstado] = useState<Record<string, 'pendiente' | 'generando' | 'hecho' | 'omitido' | 'error'>>({})
  const [corriendo, setCorriendo] = useState(false)
  const [tiempos, setTiempos] = useState<Record<string, number>>({})
  const [total, setTotal] = useState<number | null>(null)
  const [autorizada, setAutorizada] = useState(() => { try { return localStorage.getItem(CLAVE_INFORME_AUTO) === '1' } catch { return false } })
  const iniciado = useRef(false)
  /** Ronda de generacion: borrar, regenerar, cambiar la seleccion o salir la invalidan y las respuestas tardias de la ronda anterior se ignoran. */
  const ronda = useRef(0)
  const enCurso = useRef(false)
  const set = (k: (typeof SECCIONES)[number], v: string) => { marcarManual(); onB((p) => ({ ...p, [k]: v })) }
  const setInc = (id: string, k: CampoInc, v: string) => { marcarManual(); onB((p) => ({ ...p, incidentes: { ...p.incidentes, [id]: { ...(p.incidentes[id] ?? { parrafo: '', solucion: '' }), [k]: v } } })) }
  const invalidar = () => { ronda.current++; enCurso.current = false; setCorriendo(false); setEstado({}); setTiempos({}); setTotal(null) }

  const generar = async (soloErrores: boolean, desdeVacio = false) => {
    if (enCurso.current) return
    enCurso.current = true
    const mi = ronda.current
    const vigente = () => ronda.current === mi
    setCorriendo(true)
    const inicioTotal = performance.now()
    const tareas = plan(incidentes, t)
    for (const tarea of tareas) {
      if (!vigente()) return
      if (soloErrores && estado[tarea.clave] !== 'error') continue
      if (!desdeVacio && !tarea.vacio(b)) { setEstado((e) => ({ ...e, [tarea.clave]: 'omitido' })); continue }
      setEstado((e) => ({ ...e, [tarea.clave]: 'generando' }))
      const inicio = performance.now()
      try {
        const r = await registroExtra.redaccionNexo(tarea.ids, tarea.seccion, idioma)
        if (!vigente()) return // respuesta tardia de un borrador descartado o de otra seleccion: se ignora
        onB((p) => (tarea.vacio(p) ? tarea.poner(p, r.texto) : p)) // si la persona escribio mientras tanto, se respeta
        setTiempos((x) => ({ ...x, [tarea.clave]: (performance.now() - inicio) / 1000 }))
        setEstado((e) => ({ ...e, [tarea.clave]: 'hecho' }))
      } catch {
        if (!vigente()) return
        setEstado((e) => ({ ...e, [tarea.clave]: 'error' }))
      }
    }
    if (!vigente()) return
    setTotal((performance.now() - inicioTotal) / 1000)
    enCurso.current = false
    setCorriendo(false)
  }
  const borrar = () => {
    if (hayEdicionManual() && !window.confirm(t('risk.report.confirmDiscard'))) return
    invalidar()
    iniciado.current = true // no se regenera solo despues de borrar: la persona decide
    descartar()
  }
  const regenerar = () => {
    if (hayEdicionManual() && !window.confirm(t('risk.report.confirmDiscard'))) return
    invalidar()
    iniciado.current = true
    descartar()
    void generar(false, true)
  }
  // Borrador inicial AUTOMATICO: informe nuevo (sin texto alguno) con incidentes elegidos y autorizacion unica de la persona. Una sola vez por montaje; nunca sobre texto existente.
  useEffect(() => {
    // temporizador: el montaje doble de React StrictMode (desarrollo) cancela el primero y no se envian solicitudes duplicadas
    const h = setTimeout(() => {
      if (iniciado.current || !autorizada || incidentes.length === 0 || tieneTexto(b)) return
      iniciado.current = true
      void generar(false)
    }, 0)
    // eslint-disable-next-line react-hooks/exhaustive-deps -- ronda es un contador, no un nodo del DOM
    return () => { clearTimeout(h); ronda.current++; enCurso.current = false; iniciado.current = false }
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [autorizada])
  const tareas = plan(incidentes, t)
  const hechas = tareas.filter((x) => ['hecho', 'omitido'].includes(estado[x.clave])).length
  const hayError = tareas.some((x) => estado[x.clave] === 'error')
  const marca = (clave: string) => (estado[clave] === 'generando' ? t('risk.report.auto.generating') : estado[clave] === 'error' ? t('risk.report.auto.failed') : estado[clave] === 'hecho' ? t('risk.report.auto.done') + (tiempos[clave] !== undefined ? ` (${tiempos[clave].toFixed(1)} s)` : '') : '')
  return (
    <section aria-labelledby="inf-form" className="space-y-4 rounded-xl border border-line bg-surface p-4 print:hidden">
      <div><h2 id="inf-form" className="font-semibold">{t('risk.report.formTitle')}</h2><p className="text-sm text-fg-muted">{t('risk.report.formHelp')}</p></div>
      <div className="flex flex-wrap items-center gap-3">
        <Button type="button" cargando={corriendo} disabled={incidentes.length === 0} onClick={() => void generar(false)}>{t('risk.report.auto.generate')}</Button>
        <Button type="button" variante="secondary" disabled={incidentes.length === 0} onClick={regenerar}>{t('risk.report.auto.regenerate')}</Button>
        <Button type="button" variante="danger" disabled={!tieneTexto(b) && !corriendo} onClick={borrar}>{t('risk.report.auto.clear')}</Button>
        {hayError && !corriendo && <Button type="button" variante="secondary" onClick={() => void generar(true)}>{t('risk.report.auto.retryFailed')}</Button>}
        {(corriendo || hechas > 0) && <span role="status" aria-live="polite" className="text-sm text-fg-muted">{t('risk.report.auto.progress', { hechas, total: tareas.length })}{total !== null ? ` · ${total.toFixed(1)} s` : ''}</span>}
      </div>
      {!autorizada && incidentes.length > 0 && !tieneTexto(b) && (
        <Alert tipo="info">{t('risk.report.auto.consent')}{' '}<Button type="button" variante="secondary" onClick={() => { try { localStorage.setItem(CLAVE_INFORME_AUTO, '1') } catch { /* solo esta sesion */ } setAutorizada(true) }}>{t('risk.report.auto.consentAccept')}</Button></Alert>
      )}
      {SECCIONES.map((k) => (
        <label key={k} className="block text-sm font-medium">{t(`risk.report.s.${k}`)} <span className="font-normal text-fg-muted">{marca(k)}</span>
          <textarea value={b[k]} onChange={(e) => set(k, e.target.value)} rows={4} maxLength={8000} className={`${area} mt-1 font-normal`} />
          <span className="mt-1 block font-normal"><NexoApartado seccion={SECCION_NEXO[k]!} ids={incidentes.map((x) => x.id)} actual={b[k]} onTexto={(x) => set(k, x)} /></span></label>
      ))}
      {incidentes.map((i) => (
        <fieldset key={i.id} className="space-y-2 rounded-lg border border-line p-3">
          <legend className="px-1 text-sm font-semibold">{t('risk.report.incidentLegend', { codigo: i.codigo })}</legend>
          {CAMPOS_INCIDENTE.map((k) => (
            <label key={k} className="block text-sm font-medium">{t(`risk.report.inc.${k}`)} <span className="font-normal text-fg-muted">{marca(`${i.id}:${k}`)}</span>
              <textarea value={b.incidentes[i.id]?.[k] ?? ''} onChange={(e) => setInc(i.id, k, e.target.value)} rows={k === 'parrafo' ? 6 : 4} maxLength={8000} className={`${area} mt-1 font-normal`} />
              <span className="mt-1 block font-normal"><NexoApartado seccion={CAMPO_NEXO[k]} ids={[i.id]} actual={b.incidentes[i.id]?.[k] ?? ''} onTexto={(x) => setInc(i.id, k, x)} /></span></label>
          ))}
        </fieldset>
      ))}
    </section>
  )
}

function Texto({ titulo, texto }: { titulo: string; texto: string }) {
  if (!texto.trim()) return null // lo no redactado no se inventa ni se imprime como seccion vacia
  return <section className="space-y-1 text-sm [break-inside:avoid-page]"><h3 className="font-semibold">{titulo}</h3><p className="whitespace-pre-wrap">{texto}</p></section>
}

/** Cabecera AUTOMATICA: referencia, titulo, autor (sesion), fecha y organizacion salen del sistema, no de campos que haya que escribir. */
export function CabeceraInforme({ referencia, titulo, autor, fecha, organizacion }: { referencia: string; titulo: string; autor: string; fecha: string; organizacion: string }) {
  const { t } = useTranslation()
  const filas: [string, string][] = [['referencia', referencia], ['organizacion', organizacion], ['autor', autor], ['fecha', fecha]]
  return (
    <section className="space-y-1 text-sm">
      <h2 className="text-xl font-semibold">{titulo}</h2>
      <dl className="grid grid-cols-[9rem_1fr] gap-x-3 gap-y-0.5">
        {filas.filter(([, v]) => v).map(([k, v]) => <div key={k} className="contents"><dt className="text-fg-muted">{t(`risk.report.f.${k}`)}</dt><dd>{v}</dd></div>)}
      </dl>
    </section>
  )
}

export function NarrativaInforme({ b, clave, numero }: { b: Borrador; clave: (typeof SECCIONES)[number]; numero: number }) {
  const { t } = useTranslation()
  return <Texto titulo={`${numero}. ${t(`risk.report.s.${clave}`)}`} texto={b[clave]} />
}

/** Desarrollo de UN incidente: codigo y titulo (hechos del servidor) y, redactados por Nexo y editables, un PARRAFO integrado y la solucion propuesta. */
export function DesarrolloIncidente({ id, b, n }: { id: string; b: Borrador; n: string }) {
  const { t } = useTranslation()
  const q = useQuery({ queryKey: ['incidentes', 'informe', id], queryFn: () => incidentsApi.obtener(id), retry: false })
  const x = q.data
  const r = b.incidentes[id]
  return (
    <section className="space-y-2 text-sm [break-inside:avoid-page]">
      <h3 className="font-semibold [break-after:avoid]">{n} {x ? `${x.codigo} — ${x.titulo}` : t('common.loading')}</h3>
      {x && <p className="text-xs text-fg-muted">{fechaHora(x.abiertoAt)} · {t(`incidents.states.${x.estado}`, { defaultValue: x.estado })}</p>}
      {r?.parrafo?.trim() && <p className="whitespace-pre-wrap text-justify">{r.parrafo}</p>}
      {r?.solucion?.trim() && <div><h4 className="font-medium">{t('risk.report.inc.solucion')}</h4><p className="whitespace-pre-wrap text-justify">{r.solucion}</p></div>}
    </section>
  )
}

/** Mapa de calor 5x5 de los riesgos del registro: cada codigo aparece en la celda de su valoracion INHERENTE (I), RESIDUAL (R, solo si existe) y OBJETIVO (O, meta). No se inventan posiciones. */
const CLASE_NIVEL_REG: Record<string, string> = { BAJO: 'bg-ok/25', MEDIO: 'bg-warn/30', ALTO: 'bg-danger/25', CRITICO: 'bg-danger/50' }
function MapaCalorRegistro({ vinculados, celdas }: { vinculados: Informe[]; celdas: { probabilidad: number; impacto: number; valor: number; nivel: string }[] }) {
  const { t } = useTranslation()
  const escala = [1, 2, 3, 4, 5]
  const marcas = (p: number, i: number) => vinculados.flatMap((x) => ([['I', x.riesgo.inherente], ['R', x.riesgo.residual], ['O', x.riesgo.objetivo]] as const)
    .map(([m, v]) => (v && v.probabilidad === p && v.impacto === i ? `${x.riesgo.codigo} ${m}` : null)).filter((s): s is string => s !== null))
  return (
    <div>
      <table className="heat w-full table-fixed border-collapse text-center" data-testid="mapa-registro">
        <caption className="pb-1 text-left text-sm font-medium">{t('risk.report.heatTitle')}</caption>
        <thead><tr><th scope="col" className="p-1 text-left font-medium text-fg-muted">{t('risk.matrix.corner')}</th>{escala.map((i) => <th key={i} scope="col" className="p-1 font-medium">{t('risk.matrix.impact', { n: i })}</th>)}</tr></thead>
        <tbody>
          {[...escala].reverse().map((p) => (
            <tr key={p}>
              <th scope="row" className="p-1 text-left font-medium">{t('risk.matrix.probability', { n: p })}</th>
              {escala.map((i) => {
                const c = celdas.find((x) => x.probabilidad === p && x.impacto === i)
                return (
                  <td key={i} data-celda={`${p}-${i}`} data-nivel={c?.nivel} className={`h-14 border border-line p-1 align-top ${c ? CLASE_NIVEL_REG[c.nivel] ?? '' : ''}`} style={{ printColorAdjust: 'exact', WebkitPrintColorAdjust: 'exact' } as React.CSSProperties}>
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
