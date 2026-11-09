import { useState, type KeyboardEvent } from 'react'
import { useTranslation } from 'react-i18next'
import { useAuth } from '@/features/auth/state/authContext'
import { mensajeDeError } from '@/shared/lib/errores'
import { Alert } from '@/shared/ui/Alert'
import { Button } from '@/shared/ui/Button'
import { ConfirmarGuardado } from '../components/ConfirmarGuardado'
import { MfaTab } from '../components/MfaTab'
import { PoliticaPasswordTab } from '../components/PoliticaPasswordTab'
import { useGuardarPolitica, usePolitica } from '../hooks/useSeguridad'
import { cambiosDe, cuerpoDe, erroresDe, formDe, type FormPolitica } from '../lib/formulario'
import type { Politica } from '../types'

// La pestana "Sesiones y seguridad de acceso" no existe en el servidor: no se muestra (no se anuncian funciones inexistentes).
const PESTANAS = ['password', 'mfa'] as const
type Pestana = (typeof PESTANAS)[number]

export default function SeguridadPage() {
  const { t } = useTranslation()
  const q = usePolitica()
  return (
    <div className="space-y-6">
      <div>
        <h1 className="text-2xl font-semibold tracking-tight">{t('security.title')}</h1>
        <p className="mt-1 text-fg-muted">{t('security.subtitle')}</p>
      </div>
      {q.isPending && <p className="text-fg-muted" role="status">{t('common.loading')}</p>}
      {q.isError && (
        <div className="space-y-3">
          <Alert tipo="error" referencia={mensajeDeError(q.error, t).referencia}>{mensajeDeError(q.error, t).texto}</Alert>
          <Button variante="secondary" onClick={() => void q.refetch()}>{t('common.retry')}</Button>
        </div>
      )}
      {q.data && <Editor politica={q.data} />}
    </div>
  )
}

function Editor({ politica }: { politica: Politica }) {
  const { t } = useTranslation()
  const { tienePermiso } = useAuth()
  const edita = tienePermiso('SEGURIDAD_CONFIGURAR')
  const guardar = useGuardarPolitica()
  const [form, setForm] = useState<FormPolitica>(() => formDe(politica))
  const [pestana, setPestana] = useState<Pestana>('password')
  const [confirmando, setConfirmando] = useState(false)
  const [error, setError] = useState<{ texto: string; referencia?: string } | null>(null)
  const [aviso, setAviso] = useState(false)

  const poner = (c: Partial<FormPolitica>) => { setForm((f) => ({ ...f, ...c })); setAviso(false) }
  const sucio = JSON.stringify(form) !== JSON.stringify(formDe(politica))
  const valido = !Object.values(erroresDe(form)).some(Boolean)
  const cuerpo = cuerpoDe(form, politica.metodosDisponibles)

  const confirmar = async (passwordActual: string) => {
    setError(null)
    try {
      const nueva = await guardar.mutateAsync({ ...cuerpo, passwordActual })
      setForm(formDe(nueva))
      setConfirmando(false)
      setAviso(true)
    } catch (e) {
      setError(mensajeDeError(e, t)) // el dialogo sigue abierto: la persona puede corregir la contrasena
    }
  }

  const alTeclear = (e: KeyboardEvent<HTMLElement>) => {
    const i = PESTANAS.indexOf(pestana)
    const n = e.key === 'ArrowRight' ? (i + 1) % PESTANAS.length : e.key === 'ArrowLeft' ? (i + PESTANAS.length - 1) % PESTANAS.length
      : e.key === 'Home' ? 0 : e.key === 'End' ? PESTANAS.length - 1 : -1
    if (n < 0) return
    e.preventDefault()
    setPestana(PESTANAS[n])
    document.getElementById(`seg-tab-${PESTANAS[n]}`)?.focus()
  }

  const props = { politica, form, poner, edita, ocupado: guardar.isPending }

  return (
    <div className="space-y-5">
      {!edita && <Alert tipo="info">{t('security.readOnly')}</Alert>}
      {!politica.personalizada && <Alert tipo="info">{t('security.notCustomized')}</Alert>}
      {aviso && <Alert tipo="ok">{t('security.saved')}</Alert>}

      <div role="tablist" aria-label={t('security.tabs')} onKeyDown={alTeclear} className="flex gap-1 overflow-x-auto border-b border-line">
        {PESTANAS.map((p) => (
          <button key={p} id={`seg-tab-${p}`} type="button" role="tab" aria-selected={pestana === p} aria-controls={`seg-panel-${p}`}
            tabIndex={pestana === p ? 0 : -1} onClick={() => setPestana(p)}
            className={`-mb-px whitespace-nowrap border-b-2 px-4 py-2 text-sm font-medium ${pestana === p ? 'border-brand text-fg' : 'border-transparent text-fg-muted hover:text-fg'}`}>
            {t(`security.tab.${p}`)}
          </button>
        ))}
      </div>
      <div role="tabpanel" id={`seg-panel-${pestana}`} aria-labelledby={`seg-tab-${pestana}`} tabIndex={0}>
        {pestana === 'password' ? <PoliticaPasswordTab {...props} /> : <MfaTab {...props} />}
      </div>

      {edita && (
        <div className="flex flex-wrap items-center gap-3">
          <Button type="button" disabled={!sucio || !valido || guardar.isPending} onClick={() => { setError(null); setConfirmando(true) }}>{t('security.save')}</Button>
          <Button type="button" variante="secondary" disabled={!sucio || guardar.isPending} onClick={() => { setForm(formDe(politica)); setAviso(false) }}>{t('security.discard')}</Button>
          {sucio && <span className="text-sm text-fg-muted" role="status">{t('security.unsaved')}</span>}
        </div>
      )}

      {confirmando && (
        <ConfirmarGuardado politica={politica} cambios={cambiosDe(politica, cuerpo, t)} enviando={guardar.isPending} error={error}
          alConfirmar={(p) => void confirmar(p)} alCancelar={() => setConfirmando(false)} />
      )}
    </div>
  )
}
