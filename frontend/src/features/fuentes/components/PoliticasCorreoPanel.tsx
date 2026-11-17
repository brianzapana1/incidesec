import { useState, type FormEvent } from 'react'
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { useTranslation } from 'react-i18next'
import { fechaHora } from '@/shared/lib/format'
import { mensajeDeError } from '@/shared/lib/errores'
import { Alert } from '@/shared/ui/Alert'
import { Button } from '@/shared/ui/Button'
import { Field } from '@/shared/ui/Field'
import { Conflictos, SimuladorPoliticas } from './SimuladorPoliticas'
import { fuentesApi } from '../api/fuentesApi'
import { ACCIONES_POLITICA, type AccionPolitica, type CondicionesPolitica, type CandidataSimulacion, type Fuente, type PoliticaCorreo } from '../types'

const select = 'h-11 w-full rounded-lg border border-line-strong bg-surface px-3 text-[15px]'
const RESULTADOS = ['PASS', 'FAIL', 'SOFTFAIL', 'NEUTRAL', 'NONE', 'TEMPERROR', 'PERMERROR']
const AUTENTICACION = ['spf', 'dkim', 'dmarc'] as const

interface Formulario {
  codigo: string
  nombre: string
  prioridad: string
  accion: AccionPolitica
  dominios: string
  remitentes: string
  simbolos: string
  puntuacion: string
  spf: string
  dkim: string
  dmarc: string
}

/** Politica del formulario como candidata del simulador (sin guardar); el servidor valida y rechaza lo incompleto. */
function candidata(f: Formulario): CandidataSimulacion | undefined {
  const c = condiciones(f)
  if (Object.keys(c).length === 0 || !Number.isFinite(Number(f.prioridad))) return undefined
  return { codigo: f.codigo.trim() || undefined, prioridad: Number(f.prioridad), accion: f.accion, condiciones: c }
}

const vacio: Formulario = { codigo: '', nombre: '', prioridad: '100', accion: 'RETENER', dominios: '', remitentes: '', simbolos: '', puntuacion: '', spf: '', dkim: '', dmarc: '' }
const lista = (s: string) => s.split(',').map((x) => x.trim()).filter(Boolean)

/** Solo se envian las condiciones rellenadas; el servidor valida el esquema cerrado y devuelve la forma canonica. */
function condiciones(f: Formulario): CondicionesPolitica {
  const c: CondicionesPolitica = {}
  if (lista(f.dominios).length) c.dominiosDestino = lista(f.dominios)
  if (lista(f.remitentes).length) c.remitentes = lista(f.remitentes)
  if (lista(f.simbolos).length) c.simbolos = lista(f.simbolos)
  if (f.puntuacion.trim()) c.puntuacionMinima = Number(f.puntuacion)
  for (const k of AUTENTICACION) if (f[k]) c[k] = [f[k]]
  return c
}

function aFormulario(p: PoliticaCorreo): Formulario {
  const c = p.condiciones
  return {
    codigo: p.codigo, nombre: p.nombre, prioridad: String(p.prioridad), accion: p.accion, dominios: (c.dominiosDestino ?? []).join(', '),
    remitentes: (c.remitentes ?? []).join(', '), simbolos: (c.simbolos ?? []).join(', '),
    puntuacion: c.puntuacionMinima == null ? '' : String(c.puntuacionMinima), spf: c.spf?.[0] ?? '', dkim: c.dkim?.[0] ?? '', dmarc: c.dmarc?.[0] ?? '',
  }
}

/**
 * Politicas de correo de una fuente CORREO. El estado mostrado es el del servidor: PENDIENTE hasta que el gateway confirma; versionVigente es la
 * version que el gateway aplica de verdad. Borradores: CORREO_POLITICAS_GESTIONAR; publicar y desactivar: CORREO_POLITICAS_PUBLICAR (el servidor lo exige).
 */
export function PoliticasCorreoPanel({ fuente, puedeGestionar, puedePublicar }: { fuente: Fuente; puedeGestionar: boolean; puedePublicar: boolean }) {
  const { t } = useTranslation()
  const qc = useQueryClient()
  const clave = ['fuentes', fuente.id, 'politicas']
  const politicas = useQuery({ queryKey: clave, queryFn: () => fuentesApi.politicas(fuente.id), retry: false })
  const [form, setForm] = useState<Formulario>(vacio)
  const [editando, setEditando] = useState<PoliticaCorreo | null>(null)
  const [historial, setHistorial] = useState<string | null>(null)
  const [aviso, setAviso] = useState<string | null>(null)
  const despliegues = useQuery({ queryKey: [...clave, historial], queryFn: () => fuentesApi.desplieguesPolitica(fuente.id, historial!), enabled: historial != null })
  const refrescar = () => void qc.invalidateQueries({ queryKey: clave })
  const guardar = useMutation({
    mutationFn: () => {
      const datos = { nombre: form.nombre.trim(), prioridad: Number(form.prioridad), accion: form.accion, condiciones: condiciones(form) }
      return editando ? fuentesApi.actualizarPolitica(fuente.id, editando.id, datos) : fuentesApi.crearPolitica(fuente.id, { ...datos, codigo: form.codigo.trim() })
    },
    onSuccess: () => { setAviso(t('sources.policies.created')); setForm(vacio); setEditando(null); refrescar() },
  })
  const accion = useMutation({
    mutationFn: (v: { id: string; tipo: 'publicar' | 'desactivar' }) =>
      v.tipo === 'publicar' ? fuentesApi.publicarPolitica(fuente.id, v.id) : fuentesApi.desactivarPolitica(fuente.id, v.id),
    onSuccess: (_, v) => { setAviso(t(v.tipo === 'publicar' ? 'sources.policies.published' : 'sources.policies.deactivated')); refrescar() },
  })
  const ocupado = guardar.isPending || accion.isPending
  const fallo = guardar.error ?? accion.error ?? politicas.error
  const set = (k: keyof Formulario) => (e: { target: { value: string } }) => setForm({ ...form, [k]: e.target.value })
  const enviar = (e: FormEvent) => { e.preventDefault(); setAviso(null); guardar.mutate() }

  return (
      <div className="space-y-4">
        <p className="text-sm text-fg-muted">{t('sources.policies.help')}</p>
        {fallo != null && <Alert tipo="error" referencia={mensajeDeError(fallo, t).referencia}>{mensajeDeError(fallo, t).texto}</Alert>}
        {aviso && <Alert tipo="ok">{aviso}</Alert>}
        {politicas.isPending && <p className="text-fg-muted" role="status">{t('common.loading')}</p>}
        {politicas.data?.length === 0 && <p className="text-sm text-fg-muted">{t('sources.policies.empty')}</p>}
        <Conflictos fuenteId={fuente.id} clave={clave} />
        <ul className="space-y-2 text-sm">
          {politicas.data?.map((p) => (
            <li key={p.id} className="space-y-2 rounded-lg border border-line px-3 py-2">
              <div className="flex flex-wrap items-start justify-between gap-2">
                <span>
                  <span className="font-medium">{p.nombre}</span>{' · '}<span className="font-mono text-xs">{p.codigo}</span>{' · '}
                  {t(`sources.policies.actions.${p.accion}`)}{' · '}{t('sources.policies.priority')} {p.prioridad}
                  <span className="block text-xs text-fg-muted">
                    {t(`sources.policies.states.${p.estado}`)}{' · '}<span className={p.sincronizacion === 'SINCRONIZADA' ? 'font-medium text-ok' : p.sincronizacion === 'DESINCRONIZADA' || p.sincronizacion === 'ERROR' ? 'font-medium text-danger' : ''}>{t(`sources.policies.sync.${p.sincronizacion}`)}</span>{' · '}{t('sources.policies.version', { version: p.version })}{' · '}
                    {p.versionVigente != null ? t('sources.policies.inGateway', { version: p.versionVigente }) : t('sources.policies.notInGateway')}
                    {p.aplicadaConfirmadaAt ? ` · ${fechaHora(p.aplicadaConfirmadaAt)}` : ''}
                  </span>
                  <span className="block break-all font-mono text-xs text-fg-muted">{JSON.stringify(p.condiciones)}</span>
                </span>
                <span className="flex flex-wrap gap-2">
                  <Button type="button" variante="secondary" className="h-8 px-2" onClick={() => setHistorial(historial === p.id ? null : p.id)}>{t('sources.policies.history')}</Button>
                  {puedeGestionar && (
                    <Button type="button" variante="secondary" className="h-8 px-2" disabled={ocupado || p.estado === 'PENDIENTE'}
                      onClick={() => { setAviso(null); setEditando(p); setForm(aFormulario(p)) }}>{t('sources.policies.edit')}</Button>
                  )}
                  {puedePublicar && (
                    <>
                      <Button type="button" className="h-8 px-2" disabled={ocupado || p.estado === 'PENDIENTE'}
                        onClick={() => { setAviso(null); accion.mutate({ id: p.id, tipo: 'publicar' }) }}>{t('sources.policies.publish')}</Button>
                      <Button type="button" variante="danger" className="h-8 px-2" disabled={ocupado || p.estado === 'PENDIENTE' || p.estado === 'INACTIVA'}
                        onClick={() => { setAviso(null); accion.mutate({ id: p.id, tipo: 'desactivar' }) }}>{t('sources.policies.deactivate')}</Button>
                    </>
                  )}
                </span>
              </div>
              {historial === p.id && (
                <ul className="space-y-1 border-t border-line pt-2 text-xs text-fg-muted">
                  {despliegues.data?.length === 0 && <li>{t('sources.policies.noHistory')}</li>}
                  {despliegues.data?.map((d) => (
                    <li key={d.id}>
                      {t(`sources.policies.deployment.${d.tipo}`)}{' · '}{t('sources.policies.version', { version: d.version })}{' · '}
                      {t(`sources.policies.deployment.${d.estado}`)}{' · '}{fechaHora(d.solicitadaAt)}{d.error ? ` · ${d.error}` : ''}
                    </li>
                  ))}
                </ul>
              )}
            </li>
          ))}
        </ul>

        {puedeGestionar && (
          <form onSubmit={enviar} noValidate className="space-y-3 border-t border-line pt-4">
            <div className="grid gap-3 sm:grid-cols-2">
              <Field etiqueta={t('sources.policies.code')} value={form.codigo} maxLength={80} disabled={ocupado || editando != null} onChange={set('codigo')} />
              <Field etiqueta={t('sources.policies.name')} value={form.nombre} maxLength={160} disabled={ocupado} onChange={set('nombre')} />
              <Field etiqueta={t('sources.policies.priority')} type="number" min={1} max={100000} value={form.prioridad} disabled={ocupado}
                ayuda={t('sources.policies.priorityHelp')} onChange={set('prioridad')} />
              <div className="space-y-1.5">
                <label htmlFor="pc-accion" className="block text-sm font-medium">{t('sources.policies.actionLabel')}</label>
                <select id="pc-accion" className={select} value={form.accion} disabled={ocupado} onChange={set('accion')}>
                  {ACCIONES_POLITICA.map((a) => <option key={a} value={a}>{t(`sources.policies.actions.${a}`)}</option>)}
                </select>
              </div>
              <Field etiqueta={t('sources.policies.domains')} value={form.dominios} disabled={ocupado} ayuda={t('sources.policies.listHelp')} onChange={set('dominios')} />
              <Field etiqueta={t('sources.policies.senders')} value={form.remitentes} disabled={ocupado} onChange={set('remitentes')} />
              <Field etiqueta={t('sources.policies.symbols')} value={form.simbolos} disabled={ocupado} onChange={set('simbolos')} />
              <Field etiqueta={t('sources.policies.minScore')} type="number" step="0.1" value={form.puntuacion} disabled={ocupado} onChange={set('puntuacion')} />
              {AUTENTICACION.map((k) => (
                <div key={k} className="space-y-1.5">
                  <label htmlFor={`pc-${k}`} className="block text-sm font-medium">{t(`sources.policies.${k}`)}</label>
                  <select id={`pc-${k}`} className={select} value={form[k]} disabled={ocupado} onChange={set(k)}>
                    <option value="">{t('sources.policies.any')}</option>
                    {RESULTADOS.map((r) => <option key={r} value={r}>{r}</option>)}
                  </select>
                </div>
              ))}
            </div>
            <div className="flex flex-wrap justify-end gap-2">
              {editando && <Button type="button" variante="secondary" disabled={ocupado} onClick={() => { setEditando(null); setForm(vacio) }}>{t('sources.policies.cancelEdit')}</Button>}
              <Button type="submit" cargando={guardar.isPending} disabled={!form.nombre.trim() || (!editando && !form.codigo.trim())}>
                {editando ? t('sources.policies.save') : t('sources.policies.create')}
              </Button>
            </div>
          </form>
        )}
        <SimuladorPoliticas fuente={fuente} puedeGestionar={puedeGestionar} candidata={puedeGestionar ? candidata(form) : undefined} />
      </div>
  )
}
