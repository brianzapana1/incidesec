import { useEffect, useMemo, useState, type ReactNode } from 'react'
import { CLAVE_TEMA, ThemeContext, normalizarTema, type PreferenciaTema, type ThemeContextValue } from './themeContext'

function leerPreferencia(): PreferenciaTema {
  try {
    return normalizarTema(localStorage.getItem(CLAVE_TEMA))
  } catch {
    return 'light' // sin persistencia
  }
}

/** El script de index.html ya aplico la clase antes del primer render; este proveedor la mantiene sincronizada. */
export function ThemeProvider({ children }: { children: ReactNode }) {
  const [preferencia, setPref] = useState<PreferenciaTema>(leerPreferencia)

  useEffect(() => {
    document.documentElement.classList.toggle('dark', preferencia === 'dark')
  }, [preferencia])

  const valor = useMemo<ThemeContextValue>(
    () => ({
      preferencia,
      setPreferencia: (p) => {
        setPref(p)
        try {
          localStorage.setItem(CLAVE_TEMA, p) // solo la preferencia, nada mas
        } catch {
          /* sin persistencia */
        }
      },
      aplicarPredeterminada: setPref, // no persiste: solo cambia el estado en memoria
    }),
    [preferencia],
  )

  return <ThemeContext.Provider value={valor}>{children}</ThemeContext.Provider>
}
