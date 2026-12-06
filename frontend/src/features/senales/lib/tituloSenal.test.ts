import { describe, expect, it } from 'vitest'
import i18n from '@/i18n'
import { tituloSenal } from './tituloSenal'

const t = i18n.t.bind(i18n)

describe('tituloSenal', () => {
  it('aclara que ENTREGAR (FILTRADO) es la decision tecnica inicial y no una entrega fisica', async () => {
    await i18n.changeLanguage('es')
    expect(tituloSenal('Correo ENTREGAR (FILTRADO)', 'CORREO', t)).toBe('Correo recibido: decisión técnica inicial «entregar» (aún no es una entrega)')
    expect(tituloSenal('Correo RETENER (FILTRADO)', 'CORREO', t)).toContain('«retener»')
    expect(tituloSenal('Correo ENTREGAR (ENTREGA)', 'CORREO', t)).toBe('Correo: evento de entrega al buzón («entregar»)')
  })
  it('deja intacto cualquier otro titulo y los que no son de correo', async () => {
    await i18n.changeLanguage('es')
    expect(tituloSenal('Wazuh regla 60122: Inicio de sesion fallido', 'WAZUH', t)).toBe('Wazuh regla 60122: Inicio de sesion fallido')
    expect(tituloSenal('Correo ENTREGAR (FILTRADO)', 'WAZUH', t)).toBe('Correo ENTREGAR (FILTRADO)')
    expect(tituloSenal('Mensaje a mano', 'CORREO', t)).toBe('Mensaje a mano')
  })
  it('en ingles', async () => {
    await i18n.changeLanguage('en')
    expect(tituloSenal('Correo RECHAZAR (FILTRADO)', 'CORREO', t)).toContain('reject')
    await i18n.changeLanguage('es')
  })
})
