import { Mail, Smartphone } from 'lucide-react'
import { useState } from 'react'
import { useTranslation } from 'react-i18next'
import { Button } from '@/shared/ui/Button'
import { metodoOperativo } from '../metodos'
import type { Factores } from '../types'
import { AsistenteInscripcion } from './AsistenteInscripcion'

/**
 * Ofrece SOLO los metodos que el servidor declara disponibles (despliegue) Y permitidos (politica) y que aun no estan activos;
 * un metodo no operativo se explica en texto, sin controles. Reutilizado en la cuenta y en la inscripcion obligatoria.
 */
export function MetodosInscripcion({ datos, alTerminar }: { datos: Factores; alTerminar: () => void }) {
  const { t } = useTranslation()
  const [metodo, setMetodo] = useState<'TOTP' | 'CORREO' | null>(null)
  if (metodo) {
    return <AsistenteInscripcion metodo={metodo} alCancelar={() => setMetodo(null)} alTerminar={() => { setMetodo(null); alTerminar() }} />
  }
  const activo = (tipo: string) => datos.factores.some((f) => f.tipo === tipo && f.estado === 'ACTIVO')
  const fila = (tipo: 'TOTP' | 'CORREO', operativo: boolean) => {
    const Icono = tipo === 'TOTP' ? Smartphone : Mail
    const clave = tipo === 'TOTP' ? 'totp' : 'email'
    return (
      <li key={tipo} className="flex flex-wrap items-center justify-between gap-3 rounded-lg border border-line bg-surface-2 p-3">
        <div className="flex min-w-0 items-start gap-3">
          <Icono className="mt-0.5 size-5 shrink-0 text-fg-muted" aria-hidden />
          <div>
            <p className="font-medium">{t(`mfa.${clave}.title`)}</p>
            <p className="text-sm text-fg-muted">{operativo ? t(`mfa.${clave}.help`) : t(`mfa.${clave}.unavailable`)}</p>
          </div>
        </div>
        {operativo && <Button type="button" onClick={() => setMetodo(tipo)}>{t('mfa.enroll')}</Button>}
      </li>
    )
  }
  const totp = metodoOperativo(datos, 'totp')
  const correo = metodoOperativo(datos, 'correo')
  return (
    <ul className="space-y-3" aria-label={t('mfa.methods')}>
      {!activo('TOTP') && fila('TOTP', totp)}
      {!activo('CORREO') && fila('CORREO', correo)}
    </ul>
  )
}
