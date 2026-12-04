import { useAuth } from '@/features/auth/state/authContext'
import InicioDashboard from '@/features/dashboard/InicioDashboard'
import { BienvenidaPrimerAcceso } from '../components/BienvenidaPrimerAcceso'

/** Inicio: dashboard de la organizacion (datos reales de PostgreSQL). La disponibilidad tecnica de integraciones vive en Conexiones, no aqui. */
export default function HomePage() {
  const { perfil } = useAuth()
  if (!perfil) return null
  return (
    <div className="space-y-6">
      <BienvenidaPrimerAcceso />
      <InicioDashboard />
    </div>
  )
}
