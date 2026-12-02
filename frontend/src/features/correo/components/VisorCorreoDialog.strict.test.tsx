import { StrictMode } from 'react'
import { render, screen, within } from '@testing-library/react'
import { describe, expect, it } from 'vitest'
import { Providers } from '@/app/providers'
import { respuesta, simularApi } from '@/test/helpers'
import { VisorCorreoDialog } from './VisorCorreoDialog'

/** Regresion hallada en el escenario real (2026-12-02): bajo StrictMode (pnpm dev) el visor se quedaba en «Pidiendo el mensaje al gateway…» para siempre. */
describe('VisorCorreoDialog bajo StrictMode', () => {
  it('muestra el contenido y pide el mensaje UNA sola vez', async () => {
    const api = simularApi({
      'POST /api/correo/senales/s-1/contenido': () => respuesta(202, { id: 'c-1', senalId: 's-1', estado: 'PENDIENTE', codigo: null, expiraAt: '2026-11-17T10:00:00Z', contenido: null }),
      'GET /api/correo/contenido/c-1': () => respuesta(200, { id: 'c-1', senalId: 's-1', estado: 'LISTO', codigo: 'LEIDO', expiraAt: '2026-11-17T10:05:00Z',
        contenido: { cabeceras: { subject: 'Prueba' }, texto: 'Texto de prueba del visor', html: null, urls: [], adjuntos: [], truncado: false } }),
    })
    const retenido = { senalId: 's-1', fuenteId: 'g-1', smtpQueueId: '497B4405AE', fechaEvento: '2026-11-16T10:00:00Z', puntuacionRspamd: null, accionRspamd: null, remitente: null,
      destinatario: null, asunto: null, ordenId: null, ordenTipo: null, ordenEstado: null, entregaConfirmada: false, fuenteNombre: null, motivoTecnico: null, politica: null }
    render(<StrictMode><Providers><VisorCorreoDialog retenido={retenido as never} alCerrar={() => undefined} /></Providers></StrictMode>)
    const d = await screen.findByRole('dialog')
    expect(await within(d).findByText('Texto de prueba del visor')).toBeInTheDocument()
    expect(api.cuenta('POST /api/correo/senales/s-1/contenido')).toBe(1)
  })
})
