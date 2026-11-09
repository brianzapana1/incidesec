import { createContext, useContext } from 'react'

export type PreferenciaTema = 'light' | 'dark' | 'system'

export interface ThemeContextValue {
  preferencia: PreferenciaTema
  /** Tema efectivamente aplicado (resuelve 'system' segun prefers-color-scheme). */
  efectivo: 'light' | 'dark'
  setPreferencia: (p: PreferenciaTema) => void
}

export const CLAVE_TEMA = 'incidesec.theme'
export const ThemeContext = createContext<ThemeContextValue | null>(null)

export function useTheme(): ThemeContextValue {
  const ctx = useContext(ThemeContext)
  if (!ctx) throw new Error('useTheme debe usarse dentro de ThemeProvider')
  return ctx
}
