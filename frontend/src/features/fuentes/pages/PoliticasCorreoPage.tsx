import { useState } from 'react'
import { useTranslation } from 'react-i18next'
import { useAuth } from '@/features/auth/state/authContext'
import { mensajeDeError } from '@/shared/lib/errores'
import { Alert } from '@/shared/ui/Alert'
import { PoliticaLiberacionPanel } from '@/features/correo/components/PoliticaLiberacionPanel'
import { PoliticasCorreoPanel } from '../components/PoliticasCorreoPanel'
import { useFuentes } from '../hooks/useFuentes'

const select = 'h-11 w-full max-w-md rounded-lg border border-line-strong bg-surface px-3 text-[15px]'

/** Politicas de correo de la organizacion: elige una fuente CORREO y administra sus politicas (crear, simular, publicar, comprobar). Ruta /correo/politicas. */
export default function PoliticasCorreoPage() {
  const { t } = useTranslation()
  const { tienePermiso } = useAuth()
  const { data, isPending, isError, error } = useFuentes()
  const [elegida, setElegida] = useState<string>('')
  const correo = (data ?? []).filter((f) => f.tipo === 'CORREO')
  const fuente = correo.find((f) => f.id === elegida) ?? correo[0]

  return (
    <div className="space-y-5">
      <header>
        <h1 className="text-2xl font-semibold">{t('sources.policies.pageTitle')}</h1>
        <p className="mt-1 text-fg-muted">{t('sources.policies.pageSubtitle')}</p>
      </header>
      <PoliticaLiberacionPanel />
      {isPending && <p className="text-fg-muted" role="status">{t('common.loading')}</p>}
      {isError && <Alert tipo="error" referencia={mensajeDeError(error, t).referencia}>{mensajeDeError(error, t).texto}</Alert>}
      {data && correo.length === 0 && <p className="rounded-xl border border-dashed border-line py-10 text-center text-fg-muted">{t('sources.policies.noMailSource')}</p>}
      {fuente && (
        <>
          {correo.length > 1 && (
            <div className="space-y-1.5">
              <label htmlFor="pol-fuente" className="block text-sm font-medium">{t('sources.policies.source')}</label>
              <select id="pol-fuente" className={select} value={fuente.id} onChange={(e) => setElegida(e.target.value)}>
                {correo.map((f) => <option key={f.id} value={f.id}>{f.nombre}</option>)}
              </select>
            </div>
          )}
          <PoliticasCorreoPanel key={fuente.id} fuente={fuente} puedeGestionar={tienePermiso('CORREO_POLITICAS_GESTIONAR')} puedePublicar={tienePermiso('CORREO_POLITICAS_PUBLICAR')} />
        </>
      )}
    </div>
  )
}
