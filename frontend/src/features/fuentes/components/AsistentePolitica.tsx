import { useState } from 'react'
import { AyudaNexo } from '@/features/ia/components/AyudaNexo'
import { useMutation } from '@tanstack/react-query'
import { useTranslation } from 'react-i18next'
import { mensajeDeError } from '@/shared/lib/errores'
import { Alert } from '@/shared/ui/Alert'
import { Button } from '@/shared/ui/Button'
import { Field } from '@/shared/ui/Field'
import { fuentesApi } from '../api/fuentesApi'
import { ACCIONES_POLITICA, type AccionPolitica, type CandidataSimulacion, type Fuente, type PoliticaCorreo } from '../types'
import { AyudaCampo } from './AyudaCampo'
import { Modal } from './Modal'
import {
  PRIORIDAD_DEFECTO, RESULTADOS_AUTENTICACION, admiteIa, aFormulario, condiciones, exigeDmarcPass, formularioVacio, generarCodigo, lista, sujeto, tieneCriterios, type FormPolitica,
} from './politicasModelo'

const select = 'h-11 w-full rounded-lg border border-line-strong bg-surface px-3 text-[15px]'
const TARJETAS: AccionPolitica[] = ['RETENER', 'RECHAZAR', 'ADVERTIR', 'ENTREGAR']
const AUTENTICACION = ['spf', 'dkim', 'dmarc'] as const

/**
 * Asistente para crear, editar o duplicar una politica en 3 pasos. El codigo se genera solo (unico en la fuente) y la prioridad tiene un valor
 * por defecto; ambos se pueden ver y la prioridad cambiar en «Configuracion avanzada». Guardar crea un BORRADOR; «Guardar y publicar» pide
 * confirmacion y solo SOLICITA la publicacion: la politica figura como aplicada unicamente cuando el gateway lo confirma.
 */
export function AsistentePolitica({ fuente, politicas, editar, duplicar, puedePublicar, alProbar, alCerrar, alGuardar }: {
  fuente: Fuente; politicas: PoliticaCorreo[]; editar?: PoliticaCorreo; duplicar?: PoliticaCorreo; puedePublicar: boolean
  alProbar: (c: CandidataSimulacion) => void; alCerrar: () => void; alGuardar: (aviso: string) => void
}) {
  const { t } = useTranslation()
  const base = editar ?? duplicar
  const [f, setF] = useState<FormPolitica>(() => (base ? { ...aFormulario(base), nombre: duplicar ? t('sources.protect.wizard.copyOf', { nombre: base.nombre }) : base.nombre } : formularioVacio()))
  const [paso, setPaso] = useState(editar ? 2 : 1)
  const [confirmando, setConfirmando] = useState(false)
  const [parcial, setParcial] = useState(false)
  const set = <K extends keyof FormPolitica>(k: K, v: FormPolitica[K]) => setF((x) => ({ ...x, [k]: v }))

  const sujetoTexto = sujeto(f)
  const sugerido = t(`sources.protect.wizard.autoName.${sujetoTexto ? 'withSubject' : 'none'}.${f.accion}`, { sujeto: sujetoTexto })
  const nombre = f.nombreManual ? f.nombre : sugerido
  const prioridad = f.prioridadManual ? f.prioridad : String(PRIORIDAD_DEFECTO[f.accion])
  const cond = condiciones(f)
  const prioridadValida = Number.isInteger(Number(prioridad)) && Number(prioridad) >= 1 && Number(prioridad) <= 100000
  const antes = politicas.filter((p) => p.id !== editar?.id && p.estado !== 'INACTIVA' && p.prioridad <= Number(prioridad)).sort((a, b) => a.prioridad - b.prioridad)
  // la simulacion no evalua condiciones de IA (dependen de la clasificacion de cada mensaje real): el servidor la rechazaria
  const candidata: CandidataSimulacion | undefined = tieneCriterios(f) && prioridadValida && !f.usarIa
    ? { codigo: editar?.codigo, prioridad: Number(prioridad), accion: f.accion, condiciones: cond } : undefined

  const guardar = useMutation({
    mutationFn: async (publicar: boolean) => {
      const datos = { nombre: nombre.trim(), prioridad: Number(prioridad), accion: f.accion, condiciones: cond }
      const p = editar ? await fuentesApi.actualizarPolitica(fuente.id, editar.id, datos)
        : await fuentesApi.crearPolitica(fuente.id, { ...datos, codigo: generarCodigo(f, politicas.map((x) => x.codigo)) })
      if (publicar) {
        try { await fuentesApi.publicarPolitica(fuente.id, p.id) } catch (e) { setParcial(true); throw e }
      }
      return publicar
    },
    onSuccess: (publicada) => { alGuardar(t(publicada ? 'sources.protect.wizard.savedPublished' : 'sources.protect.wizard.saved')); alCerrar() },
  })
  const ocupado = guardar.isPending
  // Seleccion PROVISIONAL del formulario (aun no guardada) que Nexo explica; solo conteos y opciones, nunca las direcciones escritas.
  const formularioNexo = { modo: editar ? 'editar' : duplicar ? 'duplicar' : 'crear', paso: String(paso), accion: f.accion, casillaIaMarcada: f.usarIa ? 'sí' : 'no', iaAdmitidaParaEstaAccion: admiteIa(f.accion) ? 'sí' : 'no',
    retenerSospechosos: f.sospechosos ? 'sí' : 'no', retenerAltos: f.altos ? 'sí' : 'no', remitentesIndicados: String(lista(f.remitentes).length), estado: 'borrador sin guardar' }
  const puedeSeguir = paso === 1 || (paso === 2 && tieneCriterios(f) && prioridadValida) || paso === 3
  const listo = nombre.trim().length > 0 && tieneCriterios(f) && prioridadValida

  return (
    <Modal titulo={t(editar ? 'sources.protect.wizard.editTitle' : 'sources.protect.wizard.title')} ancho="46rem" ocupado={ocupado} alCerrar={alCerrar}>
      <p className="flex items-center gap-2 text-sm text-fg-muted" aria-live="polite">{t('sources.protect.wizard.step', { n: paso })} · {t(`sources.protect.wizard.s${paso}`)}<AyudaNexo tema="politicas" formulario={formularioNexo} /></p>
      {guardar.error != null && <Alert tipo="error" referencia={mensajeDeError(guardar.error, t).referencia}>{mensajeDeError(guardar.error, t).texto}</Alert>}
      {parcial && <Alert tipo="info">{t('sources.protect.wizard.partial')}</Alert>}

      {paso === 1 && (
        <fieldset className="space-y-2">
          <legend className="sr-only">{t('sources.protect.wizard.s1')}</legend>
          <p className="flex items-center gap-2 text-sm font-medium">{t('sources.policies.actionLabel')}<AyudaCampo campo="accion" /></p>
          <div className="grid gap-2 sm:grid-cols-2">
            {TARJETAS.map((a) => (
              <label key={a} className={`flex cursor-pointer flex-col gap-1 rounded-lg border p-3 text-sm has-[:checked]:border-brand has-[:checked]:bg-surface-2 has-[:focus-visible]:outline-2 ${f.accion === a ? 'border-brand' : 'border-line'}`}>
                <span className="flex items-center gap-2 font-semibold">
                  <input type="radio" name="accion" value={a} checked={f.accion === a} onChange={() => set('accion', a)} />
                  {t(`sources.protect.actionName.${a}`)}
                </span>
                <span className="text-fg-muted">{t(`sources.protect.actionDesc.${a}`)}</span>
              </label>
            ))}
          </div>
          <p className="text-xs text-fg-muted">{t('sources.protect.wizard.rejectVsHold')}</p>
          {admiteIa(f.accion) && (
            <fieldset className="space-y-2 rounded-lg border border-line p-3">
              <legend className="flex items-center gap-2 px-1 text-sm font-medium">{t('sources.protect.ia.title')}<AyudaCampo campo="ia" /></legend>
              <label className="flex items-start gap-2 text-sm">
                <input type="checkbox" className="mt-0.5" checked={f.usarIa} disabled={ocupado} onChange={(e) => set('usarIa', e.target.checked)} />
                <span><span className="block font-medium">{t('sources.protect.ia.use')}</span><span className="block text-fg-muted">{t(`sources.protect.ia.help.${f.accion}`)}</span></span>
              </label>
              {f.usarIa && f.accion === 'RETENER' && (
                <div className="space-y-1 pl-6 text-sm">
                  <p className="flex items-center gap-2 text-xs text-fg-muted">{t('sources.fieldHelp.iaNiveles.title')}<AyudaCampo campo="iaNiveles" /></p>
                  <label className="flex items-center gap-2"><input type="checkbox" checked={f.sospechosos} disabled={ocupado} onChange={(e) => set('sospechosos', e.target.checked)} />{t('sources.protect.ia.levels.SOSPECHOSO')}</label>
                  <label className="flex items-center gap-2"><input type="checkbox" checked={f.altos} disabled={ocupado} onChange={(e) => set('altos', e.target.checked)} />{t('sources.protect.ia.levels.ALTA')}</label>
                </div>
              )}
              {f.usarIa && <p className="text-xs text-fg-muted">{t('sources.protect.ia.scope')}</p>}
              {f.usarIa && f.accion === 'ENTREGAR' && lista(f.remitentes).length === 0 && <p role="status" className="text-sm text-warn">{t('sources.protect.ia.needSenders')}</p>}
            </fieldset>
          )}
        </fieldset>
      )}

      {paso === 2 && (
        <div className="space-y-4">
          <Field etiqueta={t('sources.protect.wizard.senders')} etiquetaExtra={<AyudaCampo campo="remitentes" />} value={f.remitentes} ayuda={t('sources.protect.wizard.sendersHelp')} disabled={ocupado}
            placeholder="empresa.com, persona@gmail.com" onChange={(e) => set('remitentes', e.target.value)} />
          {f.usarIa && admiteIa(f.accion) && <Alert tipo="info">{t('sources.protect.ia.step2')}</Alert>}
          {exigeDmarcPass(f) && <Alert tipo="info">{t('sources.protect.wizard.dmarcAuto')}</Alert>}
          {!f.usarIa && <Field etiqueta={t('sources.protect.wizard.recipients')} etiquetaExtra={<AyudaCampo campo="destinos" />} value={f.destinos} ayuda={t('sources.protect.wizard.recipientsHelp')} disabled={ocupado}
            placeholder="mayecy.com" onChange={(e) => set('destinos', e.target.value)} />}
          {!f.usarIa && <fieldset className="space-y-1.5">
            <legend className="flex items-center gap-2 text-sm font-medium">{t('sources.protect.wizard.risk')}<AyudaCampo campo="condiciones" /></legend>
            <p className="text-xs text-fg-muted">{t('sources.protect.wizard.riskHelp')}</p>
            {AUTENTICACION.map((k) => (
              <label key={k} className="flex items-center gap-2 text-sm">
                <input type="checkbox" checked={f[k] === 'FAIL'} disabled={ocupado || (k === 'dmarc' && exigeDmarcPass(f))} onChange={(e) => set(k, e.target.checked ? 'FAIL' : '')} />
                {t(`sources.protect.wizard.riskFail.${k}`)}<AyudaCampo campo={k} />
              </label>
            ))}
          </fieldset>}
          {!tieneCriterios(f) && <p role="status" className="text-sm text-warn">{t('sources.protect.wizard.needCriteria')}</p>}

          {!f.usarIa && <details className="rounded-lg border border-line px-3 py-2">
            <summary className="cursor-pointer text-sm font-medium">{t('sources.protect.wizard.advanced')}</summary>
            <div className="mt-2"><AyudaCampo campo="avanzada" /></div>
            <p className="mt-2 text-xs text-fg-muted">{t('sources.protect.wizard.advancedHelp')}</p>
            <div className="mt-3 grid gap-3 sm:grid-cols-2">
              <Field etiqueta={t('sources.policies.priority')} etiquetaExtra={<AyudaCampo campo="prioridad" />} type="number" min={1} max={100000} value={prioridad} disabled={ocupado}
                ayuda={f.prioridadManual ? t('sources.policies.priorityHelp') : t('sources.protect.wizard.priorityAuto')}
                error={prioridadValida ? undefined : t('sources.protect.wizard.priorityInvalid')}
                onChange={(e) => setF((x) => ({ ...x, prioridad: e.target.value, prioridadManual: true }))} />
              <div className="space-y-1.5">
                <div className="flex items-start gap-2"><label htmlFor="as-accion" className="block text-sm font-medium">{t('sources.policies.actionLabel')}</label><AyudaCampo campo="accion" /></div>
                <select id="as-accion" className={select} value={f.accion} disabled={ocupado} onChange={(e) => set('accion', e.target.value as AccionPolitica)}>
                  {ACCIONES_POLITICA.map((a) => <option key={a} value={a}>{t(`sources.policies.actions.${a}`)}</option>)}
                </select>
              </div>
              <Field etiqueta={t('sources.policies.symbols')} etiquetaExtra={<AyudaCampo campo="simbolos" />} value={f.simbolos} ayuda={t('sources.policies.symbolsHelp')} disabled={ocupado} onChange={(e) => set('simbolos', e.target.value)} />
              {AUTENTICACION.map((k) => (
                <div key={k} className="space-y-1.5">
                  <div className="flex items-start gap-2"><label htmlFor={`as-${k}`} className="block text-sm font-medium">{t(`sources.policies.${k}`)}</label><AyudaCampo campo={k} /><AyudaCampo campo="resultadoAuth" /></div>
                  <select id={`as-${k}`} className={select} value={exigeDmarcPass(f) && k === 'dmarc' ? 'PASS' : f[k]} disabled={ocupado || (k === 'dmarc' && exigeDmarcPass(f))}
                    aria-describedby={`as-${k}-ayuda`} onChange={(e) => set(k, e.target.value)}>
                    <option value="">{t('sources.policies.any')}</option>
                    {RESULTADOS_AUTENTICACION.map((r) => <option key={r} value={r}>{r}</option>)}
                  </select>
                  <p id={`as-${k}-ayuda`} className="text-xs text-fg-muted">{t(`sources.protect.wizard.authHelp.${k}`)}</p>
                </div>
              ))}
            </div>
            <p className="mt-3 text-xs text-fg-muted">{t('sources.protect.wizard.engineHelp')}</p>
          </details>}
        </div>
      )}

      {paso === 3 && (
        <div className="space-y-4">
          <Field etiqueta={t('sources.protect.wizard.name')} value={nombre} maxLength={160} disabled={ocupado}
            onChange={(e) => setF((x) => ({ ...x, nombre: e.target.value, nombreManual: true }))} />
          <section aria-label={t('sources.protect.wizard.summary')} className="space-y-1.5 rounded-lg border border-line bg-surface-2 px-3 py-2 text-sm">
            <h3 className="font-medium">{t('sources.protect.wizard.summary')}</h3>
            <p>{t(`sources.protect.wizard.sumAction.${f.accion}`)}</p>
            <ul className="list-disc pl-5 text-fg-muted">
              {cond.remitentes && <li>{t('sources.protect.criteria.senders', { v: cond.remitentes.join(', ') })}</li>}
              {cond.sospechaIa && <li>{t('sources.protect.criteria.ia', { v: cond.sospechaIa.map((n) => t(`sources.protect.ia.levelName.${n}`)).join(', ') })}</li>}
              {cond.dominiosDestino && <li>{t('sources.protect.criteria.recipients', { v: cond.dominiosDestino.join(', ') })}</li>}
              {cond.simbolos && <li>{t('sources.protect.criteria.symbols', { v: cond.simbolos.join(', ') })}</li>}
              {cond.puntuacionMinima != null && <li>{t('sources.protect.criteria.score', { v: cond.puntuacionMinima })}</li>}
              {AUTENTICACION.map((k) => cond[k] && <li key={k}>{t(`sources.protect.criteria.${k}`, { v: cond[k]!.join(', ') })}</li>)}
            </ul>
            <p className="text-fg-muted">{t('sources.protect.wizard.priorityLine', { p: prioridad })}{' '}
              {antes.length > 0 ? t('sources.protect.wizard.after', { nombres: antes.map((p) => p.nombre).join(', ') }) : t('sources.protect.wizard.first')}</p>
            <p className="font-mono text-xs text-fg-muted">{editar ? t('sources.protect.wizard.codeFixed', { codigo: editar.codigo }) : t('sources.protect.wizard.codeAuto')}</p>
          </section>
          <p className="flex items-center gap-2 text-xs text-fg-muted">{t('sources.fieldHelp.publicar.title')}<AyudaCampo campo="publicar" /></p>
          {confirmando && (
            <Alert tipo="info">{t('sources.protect.wizard.confirmPublish', { efecto: t(`sources.protect.effect.${f.accion}`) })}</Alert>
          )}
        </div>
      )}

      <div className="flex flex-wrap items-center justify-between gap-2">
        <Button type="button" variante="ghost" disabled={ocupado} onClick={alCerrar}>{t('sources.gw.cancel')}</Button>
        <div className="flex flex-wrap justify-end gap-2">
          {paso > 1 && <Button type="button" variante="secondary" disabled={ocupado} onClick={() => { setConfirmando(false); setPaso(paso - 1) }}>{t('sources.protect.wizard.back')}</Button>}
          {paso < 3 && <Button type="button" disabled={!puedeSeguir || ocupado} onClick={() => setPaso(paso + 1)}>{t('sources.protect.wizard.next')}</Button>}
          {paso === 3 && !confirmando && (
            <>
              <Button type="button" variante="secondary" disabled={!candidata || ocupado} onClick={() => candidata && alProbar(candidata)}>{t('sources.protect.test.open')}</Button>
              <Button type="button" variante="secondary" disabled={!listo || ocupado} cargando={ocupado} onClick={() => guardar.mutate(false)}>{t('sources.protect.wizard.saveDraft')}</Button>
              {puedePublicar && <Button type="button" disabled={!listo || ocupado} onClick={() => setConfirmando(true)}>{t('sources.protect.wizard.saveAndPublish')}</Button>}
            </>
          )}
          {paso === 3 && confirmando && (
            <>
              <Button type="button" variante="secondary" disabled={ocupado} onClick={() => setConfirmando(false)}>{t('sources.gw.cancel')}</Button>
              <Button type="button" cargando={ocupado} onClick={() => guardar.mutate(true)}>{t('sources.protect.wizard.confirmBtn')}</Button>
            </>
          )}
        </div>
      </div>
    </Modal>
  )
}
