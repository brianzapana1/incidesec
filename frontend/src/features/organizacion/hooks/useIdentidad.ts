import { useEffect, useRef } from 'react'
import i18n, { CLAVE as CLAVE_IDIOMA } from '@/i18n'
import { useAuth } from '@/features/auth/state/authContext'
import { CLAVE_TEMA, useTheme, type PreferenciaTema } from '@/shared/theme/themeContext'
import { colorAplicable, idiomaDeOrg, temaDeOrg, textoSobre } from '../lib/identidad'
import { useConfiguracionOrg } from './useOrganizacion'

const hayGuardado = (clave: string) => {
  try {
    return localStorage.getItem(clave) !== null
  } catch {
    return false
  }
}

/**
 * Identidad visual de la organizacion para la zona autenticada:
 * - Colores: solo `--brand`, `--brand-fg` y `--accent` (acentos de marca), y solo si cumplen contraste AA en el tema actual;
 *   si no, quedan los tokens de IncideSec. Riesgo, error, advertencia y exito NO se tocan.
 * - Idioma y tema de la organizacion se aplican UNA vez por sesion y solo si el usuario no eligio los suyos; nunca se guardan.
 * Sin configuracion (o con error) la apariencia es la estandar.
 */
export function useIdentidad() {
  const { perfil } = useAuth()
  const q = useConfiguracionOrg(!!perfil)
  const { preferencia, aplicarPredeterminada } = useTheme()
  const cfg = q.data
  const predeterminadosAplicados = useRef(false)
  // Valores vigentes ANTES de aplicar los de la organizacion (solo si realmente se cambiaron).
  const previos = useRef<{ idioma?: string; tema?: PreferenciaTema }>({})

  useEffect(() => {
    if (!cfg || predeterminadosAplicados.current) return
    predeterminadosAplicados.current = true
    if (!cfg.personalizada) return
    if (!hayGuardado(CLAVE_IDIOMA)) {
      const idioma = idiomaDeOrg(cfg.idioma)
      if (i18n.language !== idioma) {
        previos.current.idioma = i18n.language
        void i18n.changeLanguage(idioma)
        document.documentElement.lang = idioma
      }
    }
    if (!hayGuardado(CLAVE_TEMA)) {
      const tema = temaDeOrg(cfg.modoInterfaz)
      if (tema !== preferencia) {
        previos.current.tema = preferencia
        aplicarPredeterminada(tema)
      }
    }
  }, [cfg, aplicarPredeterminada, preferencia])

  // Al salir (logout/401) se revierte lo aplicado por defecto, salvo que la persona haya elegido el suyo entretanto:
  // el idioma y el tema de una organizacion no deben pasar a la siguiente sesion.
  useEffect(
    () => () => {
      const { idioma, tema } = previos.current
      if (idioma && !hayGuardado(CLAVE_IDIOMA)) {
        void i18n.changeLanguage(idioma)
        document.documentElement.lang = idioma
      }
      if (tema && !hayGuardado(CLAVE_TEMA)) aplicarPredeterminada(tema)
    },
    [aplicarPredeterminada],
  )

  useEffect(() => {
    const raiz = document.documentElement.style
    const limpiar = () => ['--brand', '--brand-fg', '--accent'].forEach((v) => raiz.removeProperty(v))
    limpiar()
    if (cfg?.personalizada) {
      if (colorAplicable(cfg.colorPrimario, preferencia)) {
        raiz.setProperty('--brand', cfg.colorPrimario)
        raiz.setProperty('--brand-fg', textoSobre(cfg.colorPrimario)!)
      }
      if (colorAplicable(cfg.colorSecundario, preferencia)) raiz.setProperty('--accent', cfg.colorSecundario)
    }
    return limpiar
  }, [cfg, preferencia])

  return { config: cfg, nombre: cfg?.nombreVisible || perfil?.organizacion || '', logoVersion: cfg?.tieneLogo ? cfg.logoVersion : null }
}
