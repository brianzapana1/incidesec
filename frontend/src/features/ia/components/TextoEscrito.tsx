import { useEffect, useState } from 'react'

const reducido = () => typeof window !== 'undefined' && typeof window.matchMedia === 'function' && window.matchMedia('(prefers-reduced-motion: reduce)').matches

/**
 * Muestra `texto` escribiendose letra por letra mientras `activo`; al desactivarse vuelve a vacio (la etiqueta se contrae). Con prefers-reduced-motion aparece completo.
 * Es solo animacion de interfaz: no consulta a ningun modelo. El texto completo queda en un span para lectores de pantalla.
 */
export function TextoEscrito({ texto, activo, ms = 38 }: { texto: string; activo: boolean; ms?: number }) {
  const [n, setN] = useState(0)
  useEffect(() => {
    if (!activo) { const r = setTimeout(() => setN(0), 0); return () => clearTimeout(r) }
    if (reducido()) { const r = setTimeout(() => setN(texto.length), 0); return () => clearTimeout(r) }
    let i = 0
    const id = setInterval(() => { i += 1; setN(i); if (i >= texto.length) clearInterval(id) }, ms)
    return () => clearInterval(id)
  }, [activo, texto, ms])
  return (
    <>
      <span className="sr-only">{texto}</span>
      <span aria-hidden>{texto.slice(0, n)}<span className={n < texto.length && activo ? 'ml-px inline-block w-px animate-pulse bg-current align-middle' : 'hidden'}>&nbsp;</span></span>
    </>
  )
}
