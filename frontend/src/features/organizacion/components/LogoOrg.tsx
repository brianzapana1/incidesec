import clsx from 'clsx'
import { useLogoOrg } from '../hooks/useOrganizacion'

/**
 * Logotipo autorizado de la organizacion (se pide con Bearer y se muestra desde un blob local, ver useLogoOrg).
 * Decorativo (alt vacio): el nombre de la organizacion siempre va como texto al lado. Sin logo o ante error no renderiza nada.
 */
export function LogoOrg({ version, className }: { version: string | null | undefined; className?: string }) {
  const q = useLogoOrg(version)
  if (!version || !q.data) return null
  return <img src={q.data} alt="" className={clsx('shrink-0 rounded object-contain', className)} />
}
