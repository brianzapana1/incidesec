import { useTranslation } from 'react-i18next'
import { Alert } from '@/shared/ui/Alert'
import type { FormPolitica } from '../lib/formulario'
import type { Politica } from '../types'
import { Interruptor } from './Interruptor'

/** MFA: ningun metodo se presenta como operativo si el servidor no lo declara disponible (metodosDisponibles). */
export function MfaTab({ politica, form, poner, edita, ocupado }: {
  politica: Politica
  form: FormPolitica
  poner: (c: Partial<FormPolitica>) => void
  edita: boolean
  ocupado: boolean
}) {
  const { t } = useTranslation()
  const { totp, correo } = politica.metodosDisponibles
  const bloqueado = !edita || ocupado
  const metodo = (clave: 'totp' | 'email', disponible: boolean, activo: boolean, cambiar: (v: boolean) => void) => (
    <Interruptor etiqueta={t(`security.${clave}`)} marcado={disponible && activo} alCambiar={cambiar} deshabilitado={bloqueado || !disponible}
      ayuda={<>{t(`security.${clave}Help`)} <strong className="font-medium">{disponible ? t(activo ? 'security.allowed' : 'security.notAllowed') : t('security.notAvailable')}</strong></>} />
  )
  return (
    <div className="space-y-6">
      {!totp && !correo && <Alert tipo="info">{t('security.mfaUnavailable')}</Alert>}
      <section aria-labelledby="seg-mfa" className="space-y-4 rounded-xl border border-line bg-surface p-5">
        <h3 id="seg-mfa" className="font-semibold">{t('security.mfaMethods')}</h3>
        {metodo('totp', totp, form.totpPermitido, (v) => poner({ totpPermitido: v }))}
        {metodo('email', correo, form.correoOtpPermitido, (v) => poner({ correoOtpPermitido: v }))}
      </section>
      <section aria-labelledby="seg-mfa-req" className="space-y-3 rounded-xl border border-line bg-surface p-5">
        <h3 id="seg-mfa-req" className="font-semibold">{t('security.mfaPolicy')}</h3>
        <Interruptor etiqueta={t('security.mfaRequired')} marcado={(totp || correo) && form.mfaObligatorio} alCambiar={(v) => poner({ mfaObligatorio: v })}
          deshabilitado={bloqueado || (!totp && !correo)} ayuda={(totp || correo) ? t('security.mfaRequiredHelp') : t('security.mfaRequiredBlocked')} />
      </section>
    </div>
  )
}
