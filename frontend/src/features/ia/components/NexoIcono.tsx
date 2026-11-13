/**
 * Icono propio de Nexo (propuesta visual, dibujo original): un nodo central unido a tres nodos, la idea de "nexo" entre la persona,
 * sus datos y la plataforma. Usa currentColor: hereda los tokens de color del tema claro u oscuro. Decorativo (aria-hidden).
 */
export function NexoIcono({ className }: { className?: string }) {
  return (
    <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth={1.8} strokeLinecap="round" className={className} aria-hidden focusable="false">
      <path d="M12 12 6 6.5M12 12l6.5-4M12 12v6.5" />
      <circle cx="12" cy="12" r="3" fill="currentColor" stroke="none" />
      <circle cx="5.5" cy="6" r="2" />
      <circle cx="19" cy="7.5" r="2" />
      <circle cx="12" cy="20" r="2" />
    </svg>
  )
}
