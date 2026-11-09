import { QueryClientProvider } from '@tanstack/react-query'
import { useState, type ReactNode } from 'react'
import { I18nextProvider } from 'react-i18next'
import { AuthProvider } from '@/features/auth/state/AuthProvider'
import i18n from '@/i18n'
import { crearQueryClient } from './queryClient'
import { ThemeProvider } from '@/shared/theme/ThemeProvider'

/** Orden: idioma -> tema -> cache de consultas -> autenticacion. Cambiar idioma/tema no remonta ninguno. */
export function Providers({ children }: { children: ReactNode }) {
  const [cliente] = useState(crearQueryClient)
  return (
    <I18nextProvider i18n={i18n}>
      <ThemeProvider>
        <QueryClientProvider client={cliente}>
          <AuthProvider>{children}</AuthProvider>
        </QueryClientProvider>
      </ThemeProvider>
    </I18nextProvider>
  )
}
