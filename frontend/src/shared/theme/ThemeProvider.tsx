import { useEffect, useMemo, useState, type ReactNode } from 'react'
import { CLAVE_TEMA, ThemeContext, type PreferenciaTema, type ThemeContextValue } from './themeContext'

const CONSULTA = '(prefers-color-scheme: dark)'

function leerPreferencia(): PreferenciaTema {
  try {
    const v = localStorage.getItem(CLAVE_TEMA)
    if (v === 'light' || v === 'dark' || v === 'system') return v
  } catch {
    /* sin persistencia */
  }
  return 'system'
}

/** El script de index.html ya aplico la clase antes del primer render; este proveedor la mantiene sincronizada. */
export function ThemeProvider({ children }: { children: ReactNode }) {
  const [preferencia, setPref] = useState<PreferenciaTema>(leerPreferencia)
  const [sistemaOscuro, setSistemaOscuro] = useState(() => window.matchMedia(CONSULTA).matches)

  useEffect(() => {
    const mq = window.matchMedia(CONSULTA)
    const alCambiar = (e: MediaQueryListEvent) => setSistemaOscuro(e.matches)
    mq.addEventListener('change', alCambiar)
    return () => mq.removeEventListener('change', alCambiar)
  }, [])

  const efectivo = preferencia === 'system' ? (sistemaOscuro ? 'dark' : 'light') : preferencia

  useEffect(() => {
    document.documentElement.classList.toggle('dark', efectivo === 'dark')
  }, [efectivo])

  const valor = useMemo<ThemeContextValue>(
    () => ({
      preferencia,
      efectivo,
      setPreferencia: (p) => {
        setPref(p)
        try {
          localStorage.setItem(CLAVE_TEMA, p) // solo la preferencia, nada mas
        } catch {
          /* sin persistencia */
        }
      },
    }),
    [preferencia, efectivo],
  )

  return <ThemeContext.Provider value={valor}>{children}</ThemeContext.Provider>
}
