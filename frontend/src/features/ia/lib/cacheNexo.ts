/**
 * Memoria temporal de las explicaciones contextuales COMPLETAS de Nexo durante la sesion del navegador (solo en memoria de JavaScript: nada va a localStorage ni a sessionStorage).
 * La clave incluye usuario, organizacion, permisos, idioma, seccion, recurso, formulario y los datos visibles: si cualquiera cambia, no hay coincidencia y se genera de nuevo.
 * Solo se guarda un texto final y verificado por el servidor; una generacion cancelada o con error no entra. Se vacia al cerrar o perder la sesion. Un recargo completo de la pagina la vacia.
 */
const memoria = new Map<string, string>()

export const cacheNexo = {
  leer: (clave: string) => memoria.get(clave),
  guardar: (clave: string, texto: string) => { if (texto.trim()) memoria.set(clave, texto) },
  borrar: (clave: string) => { memoria.delete(clave) },
  limpiar: () => memoria.clear(),
}

export function claveCacheNexo(p: { usuarioId?: string; organizacionId?: string; permisos?: string[]; idioma: string; tema: string; tipoRecurso?: string; recursoId?: string; formulario?: unknown; datos?: unknown }): string {
  return JSON.stringify([p.usuarioId ?? '', p.organizacionId ?? '', [...(p.permisos ?? [])].sort(), p.idioma, p.tema, p.tipoRecurso ?? '', p.recursoId ?? '', p.formulario ?? null, p.datos ?? null])
}
