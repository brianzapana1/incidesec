import { useState } from 'react'
import { useTranslation } from 'react-i18next'
import { mensajeDeError } from '@/shared/lib/errores'
import { fechaHora } from '@/shared/lib/format'
import { Alert } from '@/shared/ui/Alert'
import { Button } from '@/shared/ui/Button'
import { useFactores, useInvalidarFactores } from '../hooks/useFactores'
import { metodoOperativo } from '../metodos'
import { ConfirmarMfaDialog, type AccionMfa } from './ConfirmarMfaDialog'
import { MetodosInscripcion } from './MetodosInscripcion'

/** "Verificacion en dos pasos" de Mi cuenta: estado real de GET /api/auth/mfa/factores, inscripcion, codigos de recuperacion y revocacion. */
export function SeccionMfa() {
  const { t } = useTranslation()
  const factores = useFactores()
  const invalidar = useInvalidarFactores()
  const [accion, setAccion] = useState<AccionMfa | null>(null)

  if (factores.isPending) return <p className="text-sm text-fg-muted" role="status">{t('common.loading')}</p>
  if (factores.isError) {
    const d = mensajeDeError(factores.error, t)
    return (
      <div className="space-y-3">
        <Alert tipo="error" referencia={d.referencia}>{d.texto}</Alert>
        <Button variante="secondary" onClick={() => void factores.refetch()}>{t('common.retry')}</Button>
      </div>
    )
  }

  const datos = factores.data
  const activos = datos.factores.filter((f) => f.estado === 'ACTIVO')
  const hayTotp = activos.some((f) => f.tipo === 'TOTP')
  const nadaDisponible = !metodoOperativo(datos, 'totp') && !metodoOperativo(datos, 'correo')
  const porOfrecer = (['TOTP', 'CORREO'] as const).some((m) => !activos.some((f) => f.tipo === m))

  return (
    <div className="space-y-4">
      <p className="text-sm font-medium" role="status">{activos.length > 0 ? t('mfa.statusOn') : t('mfa.statusOff')}</p>
      {datos.mfaObligatorio && <Alert tipo="info">{t('mfa.requiredByOrg')}</Alert>}

      {datos.factores.length > 0 && (
        <ul className="divide-y divide-line rounded-lg border border-line" aria-label={t('mfa.factorsList')}>
          {datos.factores.map((f) => (
            <li key={f.id} className="flex flex-wrap items-center justify-between gap-3 p-3">
              <div className="min-w-0 text-sm">
                <p className="font-medium">{t(`mfa.type.${f.tipo}`, { defaultValue: f.tipo })} <span className={f.estado === 'ACTIVO' ? 'text-ok' : 'text-fg-muted'}>· {t(`mfa.state.${f.estado}`, { defaultValue: f.estado })}</span></p>
                <p className="text-fg-muted">
                  {t('mfa.createdAt', { date: f.creadoAt ? fechaHora(f.creadoAt) : t('common.none') })}
                  {f.confirmadoAt && ` · ${t('mfa.confirmedAt', { date: fechaHora(f.confirmadoAt) })}`}
                  {` · ${t('mfa.lastUsed', { date: f.ultimoUsoAt ? fechaHora(f.ultimoUsoAt) : t('mfa.never') })}`}
                </p>
              </div>
              {f.estado === 'ACTIVO' && (
                <Button variante="secondary" className="h-9" onClick={() => setAccion({ tipo: 'revocar', factor: f })}
                  aria-label={`${t('mfa.revoke.action')}: ${t(`mfa.type.${f.tipo}`, { defaultValue: f.tipo })}`}>{t('mfa.revoke.action')}</Button>
              )}
            </li>
          ))}
        </ul>
      )}
      {datos.factores.length === 0 && <p className="rounded-lg border border-dashed border-line p-4 text-sm text-fg-muted">{t('mfa.empty')}</p>}

      {hayTotp && (
        <div className="flex flex-wrap items-center justify-between gap-3 rounded-lg border border-line bg-surface-2 p-3">
          <p className="text-sm">{t('mfa.recoveryAvailable', { count: datos.codigosRecuperacionDisponibles })}</p>
          <Button variante="secondary" className="h-9" onClick={() => setAccion({ tipo: 'regenerar' })}>{t('mfa.regen.action')}</Button>
        </div>
      )}

      {nadaDisponible && activos.length === 0 && <Alert tipo="info">{t('mfa.unavailable')}</Alert>}
      {porOfrecer && <MetodosInscripcion datos={datos} alTerminar={() => void invalidar()} />}

      {accion && <ConfirmarMfaDialog accion={accion} alCerrar={(cambio) => { setAccion(null); if (cambio) void invalidar() }} />}
    </div>
  )
}
