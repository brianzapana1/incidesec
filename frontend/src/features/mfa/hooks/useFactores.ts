import { useQuery, useQueryClient } from '@tanstack/react-query'
import { mfaApi } from '../api/mfaApi'

/** Estado MFA real del servidor (sin secretos). Se invalida tras inscribir, confirmar, regenerar o revocar. */
export const useFactores = () => useQuery({ queryKey: ['mfa', 'factores'], queryFn: mfaApi.factores })
export const useInvalidarFactores = () => {
  const qc = useQueryClient()
  return () => qc.invalidateQueries({ queryKey: ['mfa', 'factores'] })
}
