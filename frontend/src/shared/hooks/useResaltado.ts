import { useCallback, useEffect, useRef, useState } from 'react'

/**
 * Resalta UN registro (por identificador estable, nunca por posicion) durante `ms` milisegundos y lo retira solo. Una segunda llamada reinicia el plazo; el temporizador
 * se limpia al desmontar, asi no queda ningun resaltado persistente ni estado actualizado sobre un componente ya desmontado.
 */
export function useResaltado(ms = 2000) {
  const [id, setId] = useState<string | null>(null)
  const temporizador = useRef<number | undefined>(undefined)
  const resaltar = useCallback((nuevo: string) => {
    window.clearTimeout(temporizador.current)
    setId(nuevo)
    temporizador.current = window.setTimeout(() => setId(null), ms)
  }, [ms])
  useEffect(() => () => window.clearTimeout(temporizador.current), [])
  return { id, resaltar }
}
