import { keepPreviousData, useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { useState, type FormEvent } from 'react'
import { useTranslation } from 'react-i18next'
import { useAuth } from '@/features/auth/state/authContext'
import { mensajeDeError } from '@/shared/lib/errores'
import { fechaHora } from '@/shared/lib/format'
import { Alert } from '@/shared/ui/Alert'
import { Button } from '@/shared/ui/Button'
import { NivelBadge } from '../components/NivelBadge'
import { incidentsApi } from '@/features/incidents/api/incidentsApi'
import { InformeRiesgo } from './InformeRiesgo'
import { SelectorEvidencia, SelectorResponsable } from './Selectores'
import { registroApi, registroExtra, type ControlRiesgo, type PropuestaNexo, type RiesgoRegistro, type Valor } from './registroApi'

const POR_PAGINA = 7
const campo = 'h-10 rounded-lg border border-line-strong bg-surface px-3 text-sm'
const area = 'min-h-16 w-full rounded-lg border border-line-strong bg-surface px-3 py-2 text-sm'

function Cadena({ v, etiqueta }: { v: Valor | null; etiqueta: string }) {
  return (
    <span className="inline-flex items-center gap-1.5 text-sm"><span className="text-fg-muted">{etiqueta}</span>
      {v ? <><span className="font-mono">{v.probabilidad}×{v.impacto}={v.valor}</span><NivelBadge nivel={v.nivel} /></> : <span className="text-fg-muted">—</span>}
    </span>
  )
}

/**
 * Registro persistente de riesgos (V13). El riesgo inherente, residual y objetivo se calculan en el SERVIDOR (P × I con la matriz vigente); aqui solo se eligen probabilidad e impacto.
 * Un riesgo lo propone una persona y lo aprueba OTRA; el residual exige un control VERIFICADO con evidencia. Los permisos solo muestran u ocultan botones: decide el backend.
 */
export function RegistroRiesgos() {
  const { t, i18n } = useTranslation()
  const { tienePermiso, perfil } = useAuth()
  const qc = useQueryClient()
  const puedeEscribir = tienePermiso('RIESGOS_EVALUAR')
  const [pagina, setPagina] = useState(0)
  const [abierto, setAbierto] = useState<string | null>(null)
  const [nuevo, setNuevo] = useState(false)
  const [aviso, setAviso] = useState<string | null>(null)
  const [informe, setInforme] = useState<string | null>(null)
  const [incNexo, setIncNexo] = useState('')
  const [sug, setSug] = useState<PropuestaNexo | null>(null)
  const [marcados, setMarcados] = useState<number[]>([])
  const puedeNexo = puedeEscribir && tienePermiso('IA_USAR') && tienePermiso('INCIDENTES_LEER')
  const incidentes = useQuery({ queryKey: ['riesgos', 'registro', 'incidentes-elegibles'], queryFn: () => incidentsApi.listar({ pagina: 0, tamano: 20 }), enabled: puedeEscribir && tienePermiso('INCIDENTES_LEER'), retry: false })
  const proponer = useMutation({ mutationFn: (id: string) => registroExtra.propuestaNexo(id, i18n.language.startsWith('en') ? 'en' : 'es'), onSuccess: (r) => { setSug(r); setMarcados(r.controles.map((_, n) => n)); setAviso(null) } })
  const vincular = useMutation({ mutationFn: (a: { id: string; inc: string }) => registroExtra.vincular(a.id, a.inc), onSuccess: () => { setAviso(t('risk.registry.linked')); refrescar() } })
  const lista = useQuery({ queryKey: ['riesgos', 'registro', pagina], queryFn: () => registroApi.listar(pagina, POR_PAGINA), placeholderData: keepPreviousData, retry: false })
  const detalle = useQuery({ queryKey: ['riesgos', 'registro', 'detalle', abierto], queryFn: () => registroApi.detalle(abierto!), enabled: abierto !== null, retry: false })
  const refrescar = () => { void qc.invalidateQueries({ queryKey: ['riesgos', 'registro'] }) }
  const mut = <A,>(fn: (a: A) => Promise<unknown>, msg?: string) => useMutation({ mutationFn: fn, onSuccess: () => { setAviso(msg ? t(msg) : null); refrescar() } }) // eslint-disable-line react-hooks/rules-of-hooks
  const crear = mut(registroApi.crear, 'risk.registry.createdMsg')
  const aprobar = mut((id: string) => registroApi.aprobar(id), 'risk.registry.approved')
  const rechazar = mut((id: string) => registroApi.rechazar(id), 'risk.registry.rejected')
  const residual = mut((a: { id: string; p: number; i: number }) => registroApi.residual(a.id, a.p, a.i), 'risk.registry.residualSet')
  const objetivo = mut((a: { id: string; p: number; i: number }) => registroApi.objetivo(a.id, a.p, a.i), 'risk.registry.targetSet')
  const nuevoControl = mut((a: { id: string; descripcion: string; tipo: string }) => registroApi.crearControl(a.id, { descripcion: a.descripcion, tipo: a.tipo }), 'risk.registry.controlAdded')
  const estadoControl = mut((a: { id: string; cid: string; estado: string; responsableId?: string; fechaObjetivo?: string; evidenciaId?: string }) =>
    registroApi.estadoControl(a.id, a.cid, { estado: a.estado, responsableId: a.responsableId || undefined, fechaObjetivo: a.fechaObjetivo || undefined, evidenciaId: a.evidenciaId || undefined }), 'risk.registry.controlUpdated')
  const fallo = proponer.error ?? vincular.error ?? crear.error ?? aprobar.error ?? rechazar.error ?? residual.error ?? objetivo.error ?? nuevoControl.error ?? estadoControl.error
  const total = lista.data?.total ?? 0
  const paginas = Math.max(1, Math.ceil(total / POR_PAGINA))

  if (lista.isError) return <section aria-labelledby="rr-titulo" className="space-y-2"><h2 id="rr-titulo" className="font-semibold">{t('risk.registry.title')}</h2><p className="text-sm text-fg-muted">{mensajeDeError(lista.error, t).texto}</p></section>

  const enviar = (e: FormEvent<HTMLFormElement>) => {
    e.preventDefault()
    const f = new FormData(e.currentTarget)
    crear.mutate({ titulo: String(f.get('titulo')), amenaza: String(f.get('amenaza')), vulnerabilidad: String(f.get('vulnerabilidad')), consecuencia: String(f.get('consecuencia')),
      probabilidad: Number(f.get('probabilidad')), impacto: Number(f.get('impacto')), justificacion: String(f.get('justificacion') ?? '') || undefined, sugeridoPorNexo: sug !== null || undefined },
    { onSuccess: async (nuevoRiesgo) => {
      // la persona ya reviso la sugerencia: se vincula el incidente y se agregan como RECOMENDADOS (no reducen el riesgo) los controles que dejo marcados
      const id = (nuevoRiesgo as RiesgoRegistro).id
      if (incNexo) await registroExtra.vincular(id, incNexo).catch(() => undefined)
      for (const n of marcados) { const c = sug?.controles[n]; if (c) await registroApi.crearControl(id, c).catch(() => undefined) }
      setNuevo(false); setSug(null); setIncNexo(''); setMarcados([]); refrescar()
    } })
  }
  const d = detalle.data

  return (
    <section aria-labelledby="rr-titulo" className="space-y-3">
      <div className="flex flex-wrap items-center justify-between gap-3">
        <div>
          <h2 id="rr-titulo" className="font-semibold">{t('risk.registry.title')}</h2>
          <p className="text-sm text-fg-muted">{t('risk.registry.help')}</p>
        </div>
        {puedeEscribir && <Button onClick={() => { setAviso(null); setNuevo(!nuevo) }}>{t('risk.registry.new')}</Button>}
      </div>
      {aviso && <Alert tipo="ok">{aviso}</Alert>}
      {fallo && <Alert tipo="error" referencia={mensajeDeError(fallo, t).referencia}>{mensajeDeError(fallo, t).texto}</Alert>}

      {nuevo && (
        <form key={sug ? `${sug.titulo}-${sug.probabilidad}-${sug.impacto}` : 'manual'} onSubmit={enviar} className="grid gap-3 rounded-xl border border-line bg-surface p-4 sm:grid-cols-2" aria-label={t('risk.registry.new')}>
          {puedeEscribir && tienePermiso('INCIDENTES_LEER') && (
            <div className="space-y-2 rounded-lg border border-line p-3 sm:col-span-2">
              <label className="block text-sm font-medium">{t('risk.registry.nexo.incident')}
                <select aria-label={t('risk.registry.nexo.incident')} value={incNexo} onChange={(e) => setIncNexo(e.target.value)} className={`${campo} mt-1 w-full`}>
                  <option value="">{t('risk.registry.nexo.noIncident')}</option>
                  {incidentes.data?.contenido.map((i) => <option key={i.id} value={i.id}>{i.codigo} · {i.titulo}</option>)}
                </select></label>
              {puedeNexo && <div className="flex flex-wrap items-center gap-2"><Button type="button" variante="secondary" disabled={!incNexo} cargando={proponer.isPending} onClick={() => proponer.mutate(incNexo)}>{t('risk.registry.nexo.suggest')}</Button>
                <span className="text-xs text-fg-muted">{t('risk.registry.nexo.consent')}</span></div>}
              {sug && (
                <div className="space-y-1 text-sm" role="status">
                  <p className="font-medium">{t('risk.registry.nexo.title', { p: sug.probabilidad, i: sug.impacto })}</p>
                  <p className="text-fg-muted">{sug.justificacion}</p>
                  <p className="text-xs text-fg-muted">{t('risk.registry.nexo.review')}</p>
                  {sug.controles.length > 0 && <fieldset className="space-y-1"><legend className="text-xs font-medium">{t('risk.registry.nexo.controls')}</legend>
                    {sug.controles.map((c, n) => <label key={n} className="flex items-start gap-2 text-xs"><input type="checkbox" checked={marcados.includes(n)} onChange={(e) => setMarcados(e.target.checked ? [...marcados, n] : marcados.filter((x) => x !== n))} /> <span>{c.descripcion} · {t(`risk.registry.types.${c.tipo}`)}</span></label>)}</fieldset>}
                </div>
              )}
            </div>
          )}
          <label className="block text-sm font-medium sm:col-span-2">{t('risk.registry.f.title')}<input name="titulo" required maxLength={200} defaultValue={sug?.titulo} className={`${campo} mt-1 w-full`} /></label>
          <label className="block text-sm font-medium">{t('risk.registry.f.threat')}<textarea name="amenaza" required maxLength={2000} defaultValue={sug?.amenaza} className={`${area} mt-1`} /></label>
          <label className="block text-sm font-medium">{t('risk.registry.f.vulnerability')}<textarea name="vulnerabilidad" required maxLength={2000} defaultValue={sug?.vulnerabilidad} className={`${area} mt-1`} /></label>
          <label className="block text-sm font-medium">{t('risk.registry.f.consequence')}<textarea name="consecuencia" required maxLength={2000} defaultValue={sug?.consecuencia} className={`${area} mt-1`} /></label>
          <label className="block text-sm font-medium">{t('risk.registry.f.justification')}<textarea name="justificacion" maxLength={2000} defaultValue={sug?.justificacion} className={`${area} mt-1`} /></label>
          <label className="block text-sm font-medium">{t('risk.registry.f.probability')}<select name="probabilidad" defaultValue={String(sug?.probabilidad ?? 3)} className={`${campo} mt-1 w-full`}>{[1, 2, 3, 4, 5].map((n) => <option key={n}>{n}</option>)}</select></label>
          <label className="block text-sm font-medium">{t('risk.registry.f.impact')}<select name="impacto" defaultValue={String(sug?.impacto ?? 3)} className={`${campo} mt-1 w-full`}>{[1, 2, 3, 4, 5].map((n) => <option key={n}>{n}</option>)}</select></label>
          <p className="text-xs text-fg-muted sm:col-span-2">{t('risk.registry.officialNote')}</p>
          <div className="sm:col-span-2"><Button type="submit" cargando={crear.isPending}>{t('risk.registry.save')}</Button></div>
        </form>
      )}

      {lista.data?.total === 0 && <p className="text-sm text-fg-muted">{t('risk.registry.empty')}</p>}
      <ul className="space-y-2">
        {lista.data?.contenido.map((r: RiesgoRegistro) => (
          <li key={r.id} className="rounded-xl border border-line bg-surface p-3">
            <div className="flex flex-wrap items-center justify-between gap-2">
              <div className="min-w-0"><span className="font-mono text-xs text-fg-muted">{r.codigo}</span> <span className="font-medium">{r.titulo}</span>
                <span className="ml-2 rounded-md border border-line px-1.5 py-0.5 text-xs">{t(`risk.registry.states.${r.estado}`)}</span></div>
              <Button variante="secondary" className="h-8 px-2" aria-expanded={abierto === r.id} onClick={() => setAbierto(abierto === r.id ? null : r.id)}>{abierto === r.id ? t('risk.registry.hide') : t('risk.registry.view')}</Button>
            </div>
            <div className="mt-1 flex flex-wrap gap-x-4 gap-y-1">
              <Cadena etiqueta={t('risk.registry.inherent')} v={r.inherente} /><Cadena etiqueta={t('risk.registry.residual')} v={r.residual} /><Cadena etiqueta={t('risk.registry.target')} v={r.objetivo} />
              <span className="text-xs text-fg-muted">{t('risk.registry.controls', { n: r.controles, v: r.controlesVerificados })}</span>
            </div>
            {abierto === r.id && d && d.riesgo.id === r.id && (
              <div className="mt-3 space-y-3 border-t border-line pt-3 text-sm">
                <dl className="grid gap-1 sm:grid-cols-[10rem_1fr]">
                  <dt className="text-fg-muted">{t('risk.registry.f.threat')}</dt><dd>{d.riesgo.amenaza}</dd>
                  <dt className="text-fg-muted">{t('risk.registry.f.vulnerability')}</dt><dd>{d.riesgo.vulnerabilidad}</dd>
                  <dt className="text-fg-muted">{t('risk.registry.f.consequence')}</dt><dd>{d.riesgo.consecuencia}</dd>
                  <dt className="text-fg-muted">{t('risk.registry.created')}</dt><dd>{fechaHora(d.riesgo.creadoAt)}{d.riesgo.aprobadoAt ? ` · ${t('risk.registry.approvedAt', { fecha: fechaHora(d.riesgo.aprobadoAt) })}` : ''}</dd>
                  <dt className="text-fg-muted">{t('risk.registry.incidents')}</dt><dd>{d.incidentes.length}</dd>
                </dl>
                <div className="flex flex-wrap items-center gap-2">
                  <Button variante="secondary" className="h-8 px-2" aria-expanded={informe === r.id} onClick={() => setInforme(informe === r.id ? null : r.id)}>{informe === r.id ? t('risk.registry.report.hide') : t('risk.registry.report.show')}</Button>
                  {puedeEscribir && incidentes.data && incidentes.data.contenido.length > 0 && <VincularIncidente opciones={incidentes.data.contenido} onVincular={(inc) => vincular.mutate({ id: r.id, inc })} />}
                </div>
                {informe === r.id && <InformeRiesgo id={r.id} />}
                {puedeEscribir && r.estado === 'PROPUESTO' && (
                  <div className="flex flex-wrap items-center gap-2">
                    <Button disabled={r.creadoPor === perfil?.usuarioId} onClick={() => aprobar.mutate(r.id)}>{t('risk.registry.approve')}</Button>
                    <Button variante="danger" onClick={() => rechazar.mutate(r.id)}>{t('risk.registry.reject')}</Button>
                    {r.creadoPor === perfil?.usuarioId && <span className="text-xs text-fg-muted">{t('risk.registry.otherApproves')}</span>}
                  </div>
                )}
                <div className="space-y-2">
                  <h3 className="font-medium">{t('risk.registry.controlsTitle')}</h3>
                  {d.controles.length === 0 && <p className="text-fg-muted">{t('risk.registry.noControls')}</p>}
                  <ul className="space-y-2">{d.controles.map((c: ControlRiesgo) => <Control key={c.id} c={c} riesgoId={r.id} puede={puedeEscribir} evidencias={tienePermiso('EVIDENCIAS_LEER')} onCambiar={(a) => estadoControl.mutate({ id: r.id, cid: c.id, ...a })} />)}</ul>
                  {puedeEscribir && r.estado !== 'RECHAZADO' && r.estado !== 'OBSOLETO' && <NuevoControl onCrear={(descripcion, tipo) => nuevoControl.mutate({ id: r.id, descripcion, tipo })} />}
                </div>
                {puedeEscribir && r.estado === 'APROBADO' && (
                  <div className="grid gap-3 sm:grid-cols-2">
                    <Valoracion titulo={t('risk.registry.setResidual')} ayuda={r.controlesVerificados < 1 ? t('risk.registry.residualNeedsControl') : undefined} deshabilitado={r.controlesVerificados < 1} onFijar={(p, i) => residual.mutate({ id: r.id, p, i })} />
                    <Valoracion titulo={t('risk.registry.setTarget')} onFijar={(p, i) => objetivo.mutate({ id: r.id, p, i })} />
                  </div>
                )}
              </div>
            )}
          </li>
        ))}
      </ul>
      {total > POR_PAGINA && (
        <nav aria-label={t('risk.registry.pager')} className="flex flex-wrap items-center justify-between gap-2 text-sm">
          <span className="text-fg-muted">{t('mail.pager.range', { desde: pagina * POR_PAGINA + 1, hasta: Math.min(total, (pagina + 1) * POR_PAGINA), total })} · {t('mail.pager.page', { n: pagina + 1, total: paginas })}</span>
          <span className="flex gap-2">
            <Button variante="secondary" className="h-8 px-2" disabled={pagina <= 0} onClick={() => setPagina(pagina - 1)}>{t('mail.pager.prev')}</Button>
            <Button variante="secondary" className="h-8 px-2" disabled={pagina >= paginas - 1} onClick={() => setPagina(pagina + 1)}>{t('mail.pager.next')}</Button>
          </span>
        </nav>
      )}
    </section>
  )
}

function Valoracion({ titulo, ayuda, deshabilitado, onFijar }: { titulo: string; ayuda?: string; deshabilitado?: boolean; onFijar: (p: number, i: number) => void }) {
  const { t } = useTranslation()
  const [p, setP] = useState(2)
  const [i, setI] = useState(2)
  return (
    <div className="space-y-1 rounded-lg border border-line p-3">
      <p className="font-medium">{titulo}</p>
      <div className="flex flex-wrap items-center gap-2">
        <select aria-label={t('risk.registry.f.probability')} value={p} onChange={(e) => setP(Number(e.target.value))} className={campo}>{[1, 2, 3, 4, 5].map((n) => <option key={n}>{n}</option>)}</select>
        <select aria-label={t('risk.registry.f.impact')} value={i} onChange={(e) => setI(Number(e.target.value))} className={campo}>{[1, 2, 3, 4, 5].map((n) => <option key={n}>{n}</option>)}</select>
        <Button variante="secondary" disabled={deshabilitado} onClick={() => onFijar(p, i)}>{t('risk.registry.apply')}</Button>
      </div>
      {ayuda && <p className="text-xs text-fg-muted">{ayuda}</p>}
    </div>
  )
}

function NuevoControl({ onCrear }: { onCrear: (descripcion: string, tipo: string) => void }) {
  const { t } = useTranslation()
  const [d, setD] = useState('')
  const [tipo, setTipo] = useState('PREVENTIVO')
  return (
    <div className="flex flex-wrap items-end gap-2">
      <label className="min-w-0 flex-1 text-xs font-medium">{t('risk.registry.controlDescription')}<input value={d} maxLength={1000} onChange={(e) => setD(e.target.value)} className={`${campo} mt-1 w-full`} /></label>
      <select aria-label={t('risk.registry.controlType')} value={tipo} onChange={(e) => setTipo(e.target.value)} className={campo}>{['PREVENTIVO', 'DETECTIVO', 'CORRECTIVO'].map((x) => <option key={x} value={x}>{t(`risk.registry.types.${x}`)}</option>)}</select>
      <Button variante="secondary" disabled={d.trim().length === 0} onClick={() => { onCrear(d.trim(), tipo); setD('') }}>{t('risk.registry.addControl')}</Button>
    </div>
  )
}

const ESTADOS = ['RECOMENDADO', 'PLANIFICADO', 'EN_CURSO', 'IMPLEMENTADO', 'VERIFICADO', 'RECHAZADO']

function Control({ c, riesgoId, puede, evidencias, onCambiar }: { c: ControlRiesgo; riesgoId: string; puede: boolean; evidencias: boolean; onCambiar: (a: { estado: string; responsableId?: string; fechaObjetivo?: string; evidenciaId?: string }) => void }) {
  const { t } = useTranslation()
  const [editar, setEditar] = useState(false)
  const [estado, setEstado] = useState(c.estado)
  const [resp, setResp] = useState('')
  const [fecha, setFecha] = useState('')
  const [evid, setEvid] = useState('')
  return (
    <li className="rounded-lg border border-line p-2">
      <div className="flex flex-wrap items-center justify-between gap-2">
        <span><span className="font-mono text-xs text-fg-muted">{c.codigo}</span> {c.descripcion} <span className="text-xs text-fg-muted">· {t(`risk.registry.types.${c.tipo}`)}</span></span>
        <span className="flex items-center gap-2"><span className="rounded-md border border-line px-1.5 py-0.5 text-xs">{t(`risk.registry.controlStates.${c.estado}`)}</span>
          {puede && <Button variante="ghost" className="h-7 px-2 text-xs" onClick={() => setEditar(!editar)}>{t('risk.registry.change')}</Button>}</span>
      </div>
      {c.fechaObjetivo && <p className="text-xs text-fg-muted">{t('risk.registry.dueDate', { fecha: c.fechaObjetivo })}</p>}
      {editar && (
        <div className="mt-2 grid gap-2 sm:grid-cols-4">
          <select aria-label={t('risk.registry.controlState')} value={estado} onChange={(e) => setEstado(e.target.value as ControlRiesgo['estado'])} className={campo}>{ESTADOS.map((x) => <option key={x} value={x}>{t(`risk.registry.controlStates.${x}`)}</option>)}</select>
          <SelectorResponsable valor={resp} onElegir={setResp} />
          <input aria-label={t('risk.registry.dueDateLabel')} type="date" value={fecha} onChange={(e) => setFecha(e.target.value)} className={campo} />
          <SelectorEvidencia riesgoId={riesgoId} valor={evid} onElegir={setEvid} permitido={evidencias} />
          <div className="sm:col-span-4"><Button variante="secondary" onClick={() => { onCambiar({ estado, responsableId: resp.trim() || undefined, fechaObjetivo: fecha || undefined, evidenciaId: evid.trim() || undefined }); setEditar(false) }}>{t('risk.registry.apply')}</Button></div>
        </div>
      )}
    </li>
  )
}

function VincularIncidente({ opciones, onVincular }: { opciones: { id: string; codigo: string; titulo: string }[]; onVincular: (id: string) => void }) {
  const { t } = useTranslation()
  const [inc, setInc] = useState('')
  return (
    <span className="flex items-center gap-1">
      <select aria-label={t('risk.registry.linkIncident')} value={inc} onChange={(e) => setInc(e.target.value)} className={`${campo} h-8 text-xs`}>
        <option value="">{t('risk.registry.linkIncident')}</option>
        {opciones.map((i) => <option key={i.id} value={i.id}>{i.codigo} · {i.titulo}</option>)}
      </select>
      <Button variante="secondary" className="h-8 px-2" disabled={!inc} onClick={() => { onVincular(inc); setInc('') }}>{t('risk.registry.link')}</Button>
    </span>
  )
}
