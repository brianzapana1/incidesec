/** Lee SOLO pares clave=valor del motivo tecnico que escribe el servidor de correo IncideSec ("motor=...; puntuacionIsc=2; indicadores=A,B"). No infiere nada. */
export interface MotivoTecnico { puntuacionIsc: string | null; indicadores: string[]; regla: string | null }

export function leerMotivoTecnico(motivo: string | null | undefined): MotivoTecnico {
  const m = new Map<string, string>()
  for (const parte of (motivo ?? '').split(';')) {
    const i = parte.indexOf('=')
    if (i > 0) m.set(parte.slice(0, i).trim(), parte.slice(i + 1).trim())
  }
  const ind = m.get('indicadores')
  return { puntuacionIsc: m.get('puntuacionIsc') ?? null, indicadores: ind ? ind.split(',').map((x) => x.trim()).filter(Boolean) : [], regla: m.get('regla') ?? null }
}
