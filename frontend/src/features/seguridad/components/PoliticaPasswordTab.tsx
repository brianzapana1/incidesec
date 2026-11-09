import { useId } from 'react'
import { useTranslation } from 'react-i18next'
import { fechaHora } from '@/shared/lib/format'
import { Field } from '@/shared/ui/Field'
import { Alert } from '@/shared/ui/Alert'
import { LIMITES, MIN_LONGITUD, UNIDADES, erroresDe, rotacionCorta, type FormPolitica } from '../lib/formulario'
import type { Politica, UnidadRotacion } from '../types'
import { Interruptor } from './Interruptor'

const selector = 'h-11 w-full rounded-lg border border-line-strong bg-surface px-3 text-[15px] text-fg disabled:cursor-not-allowed disabled:opacity-60'

export function Impacto({ p }: { p: Politica }) {
  const id = useId()
  const { t } = useTranslation()
  return (
    <section aria-labelledby={id} className="space-y-2 rounded-xl border border-line bg-surface-2 p-4 text-sm">
      <h3 id={id} className="font-semibold">{t('security.impact')}</h3>
      <dl className="grid gap-x-6 gap-y-1 sm:grid-cols-[auto_1fr]">
        <dt className="text-fg-muted">{t('security.activeUsers')}</dt>
        <dd className="font-medium">{p.usuariosActivos}</dd>
        <dt className="text-fg-muted">{t('security.unknownDate')}</dt>
        <dd className="font-medium">{p.usuariosSinFechaDeCambio}</dd>
        <dt className="text-fg-muted">{t('security.activatedAt')}</dt>
        <dd className="font-medium">{p.rotacionActivadaAt ? fechaHora(p.rotacionActivadaAt) : t('security.notActivated')}</dd>
      </dl>
      <p className="text-fg-muted">{t('security.unknownDateNote')}</p>
    </section>
  )
}

export function PoliticaPasswordTab({ politica, form, poner, edita, ocupado }: {
  politica: Politica
  form: FormPolitica
  poner: (c: Partial<FormPolitica>) => void
  edita: boolean
  ocupado: boolean
}) {
  const { t } = useTranslation()
  const bloqueado = !edita || ocupado
  const err = erroresDe(form)
  const msg = (k?: string) => (k ? t(k) : undefined)
  return (
    <div className="space-y-6">
      <section aria-labelledby="seg-rot" className="space-y-4 rounded-xl border border-line bg-surface p-5">
        <h3 id="seg-rot" className="font-semibold">{t('security.rotationTitle')}</h3>
        <Interruptor etiqueta={t('security.rotation')} ayuda={t('security.rotationHelp')} marcado={form.rotacionHabilitada}
          alCambiar={(v) => poner({ rotacionHabilitada: v, confirmarRotacionCorta: false })} deshabilitado={bloqueado} />
        <div className="grid gap-4 sm:grid-cols-2">
          <Field etiqueta={t('security.intervalValue')} type="number" inputMode="numeric" min={LIMITES[form.rotacionIntervaloUnidad][0]} max={LIMITES[form.rotacionIntervaloUnidad][1]} value={form.rotacionIntervaloValor}
            onChange={(e) => poner({ rotacionIntervaloValor: e.target.value, confirmarRotacionCorta: false })} disabled={bloqueado || !form.rotacionHabilitada} error={msg(err.rotacionIntervaloValor)} />
          <label className="block space-y-1.5 text-sm font-medium">{t('security.intervalUnit')}
            <select className={selector} value={form.rotacionIntervaloUnidad} disabled={bloqueado || !form.rotacionHabilitada}
              onChange={(e) => poner({ rotacionIntervaloUnidad: e.target.value as UnidadRotacion, confirmarRotacionCorta: false })}>
              {UNIDADES.map((u) => <option key={u} value={u}>{t(`security.units.${u}`)}</option>)}
            </select>
          </label>
        </div>
        {rotacionCorta(form) && (
          <div className="space-y-3">
            <Alert tipo="info">{t('security.shortRotationWarn')}</Alert>
            <label className="flex items-start gap-2 text-sm font-medium">
              <input type="checkbox" className="mt-0.5 size-4 accent-brand" checked={!!form.confirmarRotacionCorta} disabled={bloqueado}
                onChange={(e) => poner({ confirmarRotacionCorta: e.target.checked })} />
              {t('security.shortRotationConfirm')}
            </label>
            {!form.confirmarRotacionCorta && <p className="text-sm text-fg-muted">{t('security.shortRotationRequired')}</p>}
          </div>
        )}
      </section>

      <section aria-labelledby="seg-comp" className="space-y-4 rounded-xl border border-line bg-surface p-5">
        <h3 id="seg-comp" className="font-semibold">{t('security.strengthTitle')}</h3>
        <Field etiqueta={t('security.minLength')} type="number" inputMode="numeric" min={MIN_LONGITUD} max={128} value={form.longitudMinima}
          onChange={(e) => poner({ longitudMinima: e.target.value })} disabled={bloqueado} error={msg(err.longitudMinima)} ayuda={t('security.minLengthHelp')} />
        <fieldset className="space-y-3">
          <legend className="text-sm font-medium">{t('security.composition')}</legend>
          <p className="text-sm text-fg-muted">{t('security.compositionHelp')}</p>
          <Interruptor etiqueta={t('security.upper')} marcado={form.exigirMayusculas} alCambiar={(v) => poner({ exigirMayusculas: v })} deshabilitado={bloqueado} />
          <Interruptor etiqueta={t('security.lower')} marcado={form.exigirMinusculas} alCambiar={(v) => poner({ exigirMinusculas: v })} deshabilitado={bloqueado} />
          <Interruptor etiqueta={t('security.digits')} marcado={form.exigirNumeros} alCambiar={(v) => poner({ exigirNumeros: v })} deshabilitado={bloqueado} />
          <Interruptor etiqueta={t('security.symbols')} marcado={form.exigirSimbolos} alCambiar={(v) => poner({ exigirSimbolos: v })} deshabilitado={bloqueado} />
        </fieldset>
        <Interruptor etiqueta={t('security.reuse')} ayuda={t('security.reuseHelp')} marcado={form.bloquearReutilizacion}
          alCambiar={(v) => poner({ bloquearReutilizacion: v })} deshabilitado={bloqueado} />
      </section>

      <Impacto p={politica} />
    </div>
  )
}
