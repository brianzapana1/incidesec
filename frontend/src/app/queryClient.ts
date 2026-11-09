import { QueryClient } from '@tanstack/react-query'
import { ApiError } from '@/shared/api/http'

export function crearQueryClient() {
  return new QueryClient({
    defaultOptions: {
      queries: {
        staleTime: 15_000,
        refetchOnWindowFocus: false,
        // No se reintentan errores del cliente (4xx): solo fallos de red o 5xx, y una vez.
        retry: (n, e) => n < 1 && !(e instanceof ApiError && e.status < 500),
      },
    },
  })
}
