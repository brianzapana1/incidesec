import { QueryClient } from '@tanstack/react-query'
import { ApiError } from '@/shared/api/http'

export function crearQueryClient() {
  const cliente = new QueryClient({
    defaultOptions: {
      queries: {
        staleTime: 15_000,
        refetchOnWindowFocus: false,
        // No se reintentan errores del cliente (4xx): solo fallos de red o 5xx, y una vez.
        retry: (n, e) => n < 1 && !(e instanceof ApiError && e.status < 500),
      },
    },
  })
  // El logotipo se guarda como URL de objeto (blob:): al salir de la cache (clear en logout/401, cambio de version o gc) se libera la memoria.
  cliente.getQueryCache().subscribe((ev) => {
    const { queryKey, state } = ev.query
    if (ev.type === 'removed' && queryKey[0] === 'organizacion' && queryKey[1] === 'logo' && typeof state.data === 'string') {
      URL.revokeObjectURL(state.data)
    }
  })
  return cliente
}
