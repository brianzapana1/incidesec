import { act, render, screen, waitFor } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { afterEach, describe, expect, it, vi } from 'vitest'
import '@/i18n'
import { ApiError } from '@/shared/api/http'
import { contextualApi } from './api/contextualApi'
import { AyudaNexo } from './components/AyudaNexo'
import { cacheNexo } from './lib/cacheNexo'
import { TextoEscrito } from './components/TextoEscrito'
import { EVENTO_PREGUNTAR_NEXO } from './lib/preguntarNexo'

afterEach(() => { vi.useRealTimers(); vi.restoreAllMocks() })

/** Controla el flujo: el test decide cuando llega cada fragmento y cuando termina. */
function flujoControlado() {
  const captura: { frag?: (t: string) => void; fin?: (t: string) => void; error?: (e: unknown) => void; senal?: AbortSignal; cuerpo?: unknown; llamadas: number } = { llamadas: 0 }
  vi.spyOn(contextualApi, 'explicar').mockImplementation((cuerpo, alFragmento, signal) => {
    captura.llamadas++
    captura.cuerpo = cuerpo; captura.frag = alFragmento; captura.senal = signal
    return new Promise<string>((res, rej) => { captura.fin = res; captura.error = rej })
  })
  return captura
}

describe('Nexo contextual (popover)', () => {
  it('clic: pide UNA explicacion, muestra el progreso y el texto llegando por fragmentos; no abre el chat ni ofrece escribir', async () => {
    const c = flujoControlado()
    const preguntas: string[] = []
    const oir = (e: Event) => preguntas.push((e as CustomEvent<string>).detail)
    window.addEventListener(EVENTO_PREGUNTAR_NEXO, oir)
    const usuario = userEvent.setup()
    render(<AyudaNexo tema="correoTecnico" tipoRecurso="SENAL" recursoId="11111111-1111-1111-1111-111111111111" />)
    expect(c.llamadas).toBe(0) // renderizar o pasar por encima no consulta al modelo
    await usuario.click(screen.getByRole('button', { name: /Ayuda de Nexo: Detalle técnico del correo/ }))
    const dialogo = screen.getByRole('dialog', { name: /Nexo te explica/ })
    expect(c.llamadas).toBe(1)
    expect(c.cuerpo).toMatchObject({ tema: 'correoTecnico', tipoRecurso: 'SENAL', recursoId: '11111111-1111-1111-1111-111111111111', idioma: 'es' })
    expect(dialogo).toHaveTextContent('Nexo está preparando la explicación')
    act(() => c.frag!('El remitente '))
    expect(dialogo).toHaveTextContent('El remitente')
    expect(dialogo).not.toHaveTextContent('preparando')
    act(() => c.frag!('es un proveedor.'))
    expect(dialogo).toHaveTextContent('El remitente es un proveedor.')
    await act(async () => { c.fin!('El remitente es un proveedor.') })
    expect(dialogo).toHaveTextContent('Es una ayuda, no una decisión')
    expect(dialogo.querySelector('input, textarea')).toBeNull() // sin campo de escritura
    expect(screen.queryByRole('button', { name: /Preguntar a Nexo|Enviar/ })).toBeNull()
    expect(preguntas).toEqual([]) // no abre el asistente flotante
    window.removeEventListener(EVENTO_PREGUNTAR_NEXO, oir)
  })

  it('la X cierra y detiene la generacion; el foco vuelve al boton', async () => {
    const c = flujoControlado()
    const usuario = userEvent.setup()
    render(<AyudaNexo tema="senales" />)
    const boton = screen.getByRole('button', { name: /Ayuda de Nexo/ })
    await usuario.click(boton)
    await usuario.click(screen.getByRole('button', { name: 'Cerrar' }))
    expect(screen.queryByRole('dialog')).not.toBeInTheDocument()
    expect(c.senal!.aborted).toBe(true)
    expect(boton).toHaveFocus()
  })

  it('Escape cierra solo el popover (no llega al contenedor) y el clic exterior tambien', async () => {
    flujoControlado()
    const padre = vi.fn()
    const usuario = userEvent.setup()
    render(<div onKeyDown={padre}><AyudaNexo tema="senales" /><p>fuera</p></div>)
    await usuario.click(screen.getByRole('button', { name: /Ayuda de Nexo/ }))
    await usuario.keyboard('{Escape}')
    expect(screen.queryByRole('dialog')).not.toBeInTheDocument()
    expect(padre).not.toHaveBeenCalled()
    await usuario.click(screen.getByRole('button', { name: /Ayuda de Nexo/ }))
    await usuario.click(screen.getByText('fuera'))
    expect(screen.queryByRole('dialog')).not.toBeInTheDocument()
  })

  it('dentro de un dialog se monta en ese dialog y envia el estado ACTUAL del formulario en cada apertura', async () => {
    const c = flujoControlado()
    const usuario = userEvent.setup()
    const { rerender } = render(<dialog open><AyudaNexo tema="politicas" formulario={{ accion: 'RETENER', usarIa: 'false' }} /></dialog>)
    await usuario.click(screen.getByRole('button', { name: /Ayuda de Nexo/ }))
    expect(screen.getByRole('dialog', { name: /Nexo te explica/ }).parentElement?.tagName).toBe('DIALOG')
    expect(c.cuerpo).toMatchObject({ formulario: { accion: 'RETENER', usarIa: 'false' } })
    await usuario.keyboard('{Escape}')
    rerender(<dialog open><AyudaNexo tema="politicas" formulario={{ accion: 'RETENER', usarIa: 'true' }} /></dialog>)
    await usuario.click(screen.getByRole('button', { name: /Ayuda de Nexo/ }))
    expect(c.cuerpo).toMatchObject({ formulario: { accion: 'RETENER', usarIa: 'true' } })
    expect(c.llamadas).toBe(2)
  })

  it('si Nexo falla muestra el glosario con aviso explicito de que NO es personalizado y permite reintentar', async () => {
    const c = flujoControlado()
    const usuario = userEvent.setup()
    render(<AyudaNexo tema="autenticacionCorreo" />)
    await usuario.click(screen.getByRole('button', { name: /Ayuda de Nexo/ }))
    await act(async () => { c.error!(new ApiError(503, 'LLM_DESHABILITADO', '')) })
    const dialogo = await screen.findByRole('dialog', { name: /Nexo te explica/ })
    await waitFor(() => expect(dialogo).toHaveTextContent('no una explicación personalizada'))
    expect(dialogo).toHaveTextContent('basta uno') // DMARC: SPF o DKIM alineado, no ambos
    await usuario.click(screen.getByRole('button', { name: 'Reintentar' }))
    expect(c.llamadas).toBe(2)
  })
})

describe('cache temporal de explicaciones (S91)', () => {
  const ID = '22222222-2222-2222-2222-222222222222'
  it('el segundo clic con los mismos datos reutiliza el texto completo y no consulta al modelo; cambiar los datos regenera; una generacion cancelada no se guarda', async () => {
    cacheNexo.limpiar()
    const c = flujoControlado()
    const reut = vi.spyOn(contextualApi, 'reutilizada').mockResolvedValue(undefined)
    const usuario = userEvent.setup()
    const { rerender } = render(<AyudaNexo tema="datosOriginales" tipoRecurso="SENAL" recursoId={ID} datos={{ spf: 'NONE', fase: 'FILTRADO' }} />)
    const boton = () => screen.getByRole('button', { name: /Ayuda de Nexo/ })
    await usuario.click(boton())
    expect(c.llamadas).toBe(1)
    expect(c.cuerpo).toMatchObject({ campos: [{ clave: 'spf', etiqueta: expect.any(String) }, { clave: 'fase', etiqueta: expect.any(String) }] })
    expect(JSON.stringify(c.cuerpo)).not.toContain('FILTRADO') // los valores NO viajan: los relee el servidor
    act(() => c.frag!('**SPF — NONE** parcial'))
    await usuario.click(boton()) // cierra en plena generacion: se cancela y no se guarda como completa
    expect(c.senal!.aborted).toBe(true)
    await usuario.click(boton())
    expect(c.llamadas).toBe(2)
    await act(async () => { c.fin!('**SPF — NONE** completo') })
    await usuario.click(boton()) // cerrar
    await usuario.click(boton()) // reabrir: reutiliza
    expect(c.llamadas).toBe(2)
    expect(await screen.findByText(/completo/)).toBeInTheDocument()
    expect(reut).toHaveBeenCalledTimes(1) // la reutilizacion se revalida y audita en el servidor (sin ejecutar el modelo)
    await usuario.click(boton())
    rerender(<AyudaNexo tema="datosOriginales" tipoRecurso="SENAL" recursoId={ID} datos={{ spf: 'PASS', fase: 'FILTRADO' }} />) // cambian los datos
    await usuario.click(boton())
    expect(c.llamadas).toBe(3)
    cacheNexo.limpiar() // cierre de sesion
    await usuario.click(boton())
    await usuario.click(boton())
    expect(c.llamadas).toBe(4)
  })

  it('403/NO_ENCONTRADO al revalidar: la entrada se descarta y NO se regenera sola; un servidor sin el endpoint (404 generico) o una caida NO obliga a regenerar: se muestra lo ya generado', async () => {
    cacheNexo.limpiar()
    const c = flujoControlado()
    const reut = vi.spyOn(contextualApi, 'reutilizada').mockResolvedValueOnce(undefined)
      .mockRejectedValueOnce(new ApiError(404, 'ERROR_INTERNO', '')) // backend antiguo: la ruta no existe
      .mockRejectedValueOnce(new ApiError(403, 'SIN_PERMISO', ''))
    const usuario = userEvent.setup()
    render(<AyudaNexo tema="procedencia" tipoRecurso="SENAL" recursoId="33333333-3333-3333-3333-333333333333" datos={{ hashOrigen: 'b'.repeat(64) }} />)
    const boton = () => screen.getByRole('button', { name: /Ayuda de Nexo/ })
    await usuario.click(boton())
    await act(async () => { c.fin!('**Huella — b** explicacion guardada') })
    await usuario.click(boton()); await usuario.click(boton()) // 1.a reutilizacion: autorizada
    expect(await screen.findByText(/explicacion guardada/)).toBeInTheDocument()
    await usuario.click(boton()); await usuario.click(boton()) // 2.a: la ruta no existe en el servidor -> se muestra lo ya generado
    expect(await screen.findByText(/explicacion guardada/)).toBeInTheDocument()
    expect(c.llamadas).toBe(1)
    await usuario.click(boton()); await usuario.click(boton()) // 3.a: 403 -> no se muestra, se descarta y NO se regenera
    await waitFor(() => expect(screen.getByRole('alert')).toBeInTheDocument())
    expect(screen.queryByText(/explicacion guardada/)).toBeNull()
    expect(c.llamadas).toBe(1)
    expect(reut).toHaveBeenCalledTimes(3)
    expect(cacheNexo.leer(JSON.stringify([]))).toBeUndefined()
  })

  it('no guarda errores: tras un fallo, reabrir vuelve a consultar', async () => {
    cacheNexo.limpiar()
    const c = flujoControlado()
    const usuario = userEvent.setup()
    render(<AyudaNexo tema="procedencia" tipoRecurso="SENAL" recursoId={ID} datos={{ hashOrigen: 'a'.repeat(64) }} />)
    const boton = () => screen.getByRole('button', { name: /Ayuda de Nexo/ })
    await usuario.click(boton())
    await act(async () => { c.error!(new ApiError(503, 'LLM_NO_DISPONIBLE', '')) })
    await usuario.click(boton())
    await usuario.click(boton())
    expect(c.llamadas).toBe(2)
  })
})

describe('texto escrito letra por letra', () => {
  it('escribe progresivamente mientras esta activo y se contrae al desactivarse', () => {
    vi.useFakeTimers()
    const { rerender, container } = render(<TextoEscrito texto="Hola" activo={false} ms={10} />)
    const visible = () => container.querySelector('span[aria-hidden]')!.textContent!.replace(/\u00a0/g, '')
    expect(visible()).toBe('')
    rerender(<TextoEscrito texto="Hola" activo ms={10} />)
    act(() => { vi.advanceTimersByTime(25) })
    expect(visible()).toBe('Ho')
    act(() => { vi.advanceTimersByTime(100) })
    expect(visible()).toBe('Hola')
    rerender(<TextoEscrito texto="Hola" activo={false} ms={10} />)
    act(() => { vi.advanceTimersByTime(5) })
    expect(visible()).toBe('')
    expect(container.querySelector('.sr-only')!.textContent).toBe('Hola')
  })
})
