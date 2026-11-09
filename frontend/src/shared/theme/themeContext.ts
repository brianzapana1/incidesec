import { createContext, useContext } from 'react'

/** El usuario solo elige claro u oscuro. */
export type PreferenciaTema = 'light' | 'dark'

export interface ThemeContextValue {
  preferencia: PreferenciaTema
  setPreferencia: (p: PreferenciaTema) => void
  /** Aplica un tema predeterminado (p. ej. el de la organizacion) SIN guardarlo: la eleccion del usuario siempre prevalece. */
  aplicarPredeterminada: (p: PreferenciaTema) => void
}

export const CLAVE_TEMA = 'incidesec.theme'
export const ThemeContext = createContext<ThemeContextValue | null>(null)

/**
 * Normaliza un valor guardado. 'system' / 'SISTEMA' (valor historico, admitido por
 * configuracion_organizacion.modo_interfaz) se resuelve UNA vez con el esquema del SO al cargar:
 * no hay escucha posterior, asi el tema nunca cambia solo mientras el usuario trabaja.
 * Cualquier otro valor desconocido o ausente cae en claro.
 */
export function normalizarTema(v: string | null | undefined): PreferenciaTema {
  const s = (v ?? '').toLowerCase()
  if (s === 'light' || s === 'claro') return 'light'
  if (s === 'dark' || s === 'oscuro') return 'dark'
  if (s === 'system' || s === 'sistema') {
    try {
      return window.matchMedia('(prefers-color-scheme: dark)').matches ? 'dark' : 'light'
    } catch {
      return 'light'
    }
  }
  return 'light'
}

export function useTheme(): ThemeContextValue {
  const ctx = useContext(ThemeContext)
  if (!ctx) throw new Error('useTheme debe usarse dentro de ThemeProvider')
  return ctx
}
