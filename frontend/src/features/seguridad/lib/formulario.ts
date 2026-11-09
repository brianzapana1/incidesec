import type { TFunction } from 'i18next'
import type { Politica, PoliticaEditable, UnidadRotacion } from '../types'

export const UNIDADES: UnidadRotacion[] = ['DIAS', 'MESES', 'ANIOS']
/** Limites del intervalo por unidad (espejo de UX; el servidor decide con ROTACION_FUERA_DE_LIMITES). */
export const LIMITES: Record<UnidadRotacion, [number, number]> = { DIAS: [7, 1095], MESES: [1, 36], ANIOS: [1, 3] }
export const MIN_LONGITUD = 15
export const ROTACION_CORTA_DIAS = 30
/** Estado del formulario: los numericos son texto para poder escribirlos; se validan al enviar. */
export type FormPolitica = Omit<PoliticaEditable, 'rotacionIntervaloValor' | 'longitudMinima'> & { rotacionIntervaloValor: string; longitudMinima: string }

export const formDe = (p: Politica): FormPolitica => ({
  rotacionHabilitada: p.rotacionHabilitada, rotacionIntervaloValor: String(p.rotacionIntervaloValor), rotacionIntervaloUnidad: p.rotacionIntervaloUnidad,
  longitudMinima: String(p.longitudMinima), exigirMayusculas: p.exigirMayusculas, exigirMinusculas: p.exigirMinusculas, exigirNumeros: p.exigirNumeros,
  exigirSimbolos: p.exigirSimbolos, bloquearReutilizacion: p.bloquearReutilizacion, historialCantidad: p.historialCantidad, mfaObligatorio: p.mfaObligatorio,
  totpPermitido: p.totpPermitido, correoOtpPermitido: p.correoOtpPermitido,
})

const entero = (s: string, min: number, max: number) => /^\d+$/.test(s.trim()) && Number(s) >= min && Number(s) <= max

const intervaloValido = (f: FormPolitica) => entero(f.rotacionIntervaloValor, ...LIMITES[f.rotacionIntervaloUnidad])

/** Rotacion activa en DIAS con menos de 30: exige confirmacion reforzada explicita. */
export const rotacionCorta = (f: FormPolitica) =>
  f.rotacionHabilitada && f.rotacionIntervaloUnidad === 'DIAS' && intervaloValido(f) && Number(f.rotacionIntervaloValor) < ROTACION_CORTA_DIAS

/** Claves i18n de error por campo (vacio = valido). */
export function erroresDe(f: FormPolitica): { rotacionIntervaloValor?: string; longitudMinima?: string; rotacionConfirmacion?: string } {
  return {
    rotacionIntervaloValor: !f.rotacionHabilitada || intervaloValido(f) ? undefined : `security.errInterval.${f.rotacionIntervaloUnidad}`,
    longitudMinima: entero(f.longitudMinima, MIN_LONGITUD, 128) ? undefined : 'security.errLength',
    rotacionConfirmacion: rotacionCorta(f) && !f.confirmarRotacionCorta ? 'security.shortRotationRequired' : undefined,
  }
}

/** Cuerpo editable del PUT. Un metodo MFA no disponible en el servidor nunca se envia activado. */
export function cuerpoDe(f: FormPolitica, disp: Politica['metodosDisponibles']): PoliticaEditable {
  const totp = disp.totp && f.totpPermitido
  const correo = disp.correo && f.correoOtpPermitido
  return {
    ...f, rotacionIntervaloValor: Number(f.rotacionIntervaloValor), longitudMinima: Number(f.longitudMinima),
    totpPermitido: totp, correoOtpPermitido: correo, mfaObligatorio: (disp.totp || disp.correo) && f.mfaObligatorio,
    confirmarRotacionCorta: rotacionCorta(f) && f.confirmarRotacionCorta ? true : undefined, // solo viaja cuando hace falta
  }
}

/** Cambios respecto a la politica vigente, como [clave de etiqueta, antes, despues] ya traducidos. */
export function cambiosDe(p: Politica, c: PoliticaEditable, t: TFunction): [string, string, string][] {
  const si = (b: boolean) => t(b ? 'security.on' : 'security.off')
  const unidad = (u: UnidadRotacion) => t(`security.units.${u}`)
  const out: [string, string, string][] = []
  const dif = (clave: string, antes: string, despues: string) => antes !== despues && out.push([t(clave), antes, despues])
  dif('security.rotation', si(p.rotacionHabilitada), si(c.rotacionHabilitada))
  dif('security.interval', `${p.rotacionIntervaloValor} ${unidad(p.rotacionIntervaloUnidad)}`, `${c.rotacionIntervaloValor} ${unidad(c.rotacionIntervaloUnidad)}`)
  dif('security.minLength', String(p.longitudMinima), String(c.longitudMinima))
  dif('security.upper', si(p.exigirMayusculas), si(c.exigirMayusculas))
  dif('security.lower', si(p.exigirMinusculas), si(c.exigirMinusculas))
  dif('security.digits', si(p.exigirNumeros), si(c.exigirNumeros))
  dif('security.symbols', si(p.exigirSimbolos), si(c.exigirSimbolos))
  dif('security.reuse', si(p.bloquearReutilizacion), si(c.bloquearReutilizacion))
  dif('security.mfaRequired', si(p.mfaObligatorio), si(c.mfaObligatorio))
  dif('security.totp', si(p.totpPermitido), si(c.totpPermitido))
  dif('security.email', si(p.correoOtpPermitido), si(c.correoOtpPermitido))
  return out
}
