import { readFileSync, existsSync } from 'node:fs'
import { join } from 'node:path'
import { expect, test, type Page } from '@playwright/test'

/**
 * Asistente (pagina y flotante) en Chromium contra el backend REAL de laboratorio (iniciar.cmd lab). Captura pageerror, console.error
 * (salvo los 401/403/404 de red esperados) y respuestas HTTP 5xx: cualquiera hace fallar la prueba. Regresion de
 * "useEffect must not return anything besides a function" / "destroy is not a function" (HiloChat).
 * INCIDESEC_E2E_LLM=real   -> el servidor tiene Qwen real (Ollama): se pregunta y se espera una respuesta generada con referencias.
 * INCIDESEC_E2E_LLM=apagado -> el servidor arranco con -SinLlm: la interfaz lo indica sin errores.
 * Cuentas de PRUEBA de SemillaE2E (%LOCALAPPDATA%\IncideSec\e2e\cuentas.json). Sin trazas ni capturas.
 */
test.use({ trace: 'off', screenshot: 'off', video: 'off' })
test.setTimeout(240_000)

type Cuenta = { dominio: string; correo: string; password: string }
const RUTA = process.env.INCIDESEC_E2E_CUENTAS ?? join(process.env.LOCALAPPDATA ?? '', 'IncideSec', 'e2e', 'cuentas.json')
const CUENTAS: Record<string, Cuenta> | null = existsSync(RUTA) ? JSON.parse(readFileSync(RUTA, 'utf8')) : null
const BACKEND = process.env.INCIDESEC_E2E_URL_BACKEND ?? 'http://localhost:8080'
const LLM = process.env.INCIDESEC_E2E_LLM ?? ''

test.beforeAll(async () => {
  test.skip(!CUENTAS, `sin cuentas E2E (${RUTA}); ejecute SemillaE2E`)
  test.skip(LLM !== 'real' && LLM !== 'apagado', 'defina INCIDESEC_E2E_LLM=real o apagado segun el arranque del laboratorio')
  const ok = await fetch(`${BACKEND}/api/auth/me`).then((r) => r.status === 401).catch(() => false)
  test.skip(!ok, 'backend de laboratorio no disponible')
})

/** Registra errores de pagina, de consola y respuestas 5xx; los 4xx de red esperados (401 al cargar /login, 403/404 probados) no cuentan. */
function vigilar(page: Page) {
  const fallos: string[] = []
  page.on('pageerror', (e) => fallos.push(`pageerror: ${e.message}`))
  page.on('console', (m) => {
    if (m.type() === 'error' && !/Failed to load resource: the server responded with a status of 4\d\d/.test(m.text())) fallos.push(`console: ${m.text()}`)
  })
  page.on('response', (r) => { if (r.status() >= 500) fallos.push(`HTTP ${r.status()} ${new URL(r.url()).pathname}`) })
  return fallos
}

async function entrar(page: Page, c: Cuenta) {
  await page.goto('/login')
  await page.getByLabel('Dominio de la organización').pressSequentially(c.dominio)
  await page.getByLabel('Correo electrónico').pressSequentially(c.correo)
  await page.getByLabel('Contraseña', { exact: true }).pressSequentially(c.password)
  await page.getByRole('button', { name: 'Iniciar sesión' }).click()
  const omitir = page.getByRole('button', { name: 'Omitir por ahora' })
  await expect(page.getByRole('heading', { name: /Hola/ }).or(omitir).first()).toBeVisible({ timeout: 15_000 })
  if (await omitir.isVisible()) await omitir.click()
  await expect(page.getByRole('heading', { name: /Hola/ })).toBeVisible()
}

const sinErrorBoundary = (page: Page) => expect(page.getByText('Algo salió mal')).toHaveCount(0)

test.describe.serial('asistente en navegador real', () => {
  test('pagina /asistente: Nexo, nueva conversacion sin crear nada hasta preguntar, cambiar entre conversaciones y volver al inicio', async ({ page }) => {
    const fallos = vigilar(page)
    await entrar(page, CUENTAS!.adminA)
    await page.goto('/asistente')
    await expect(page.getByRole('heading', { name: 'Nexo · Asistente de IA de IncideSec', level: 1 })).toBeVisible()
    await expect(page.getByText(/qwen/i)).toHaveCount(0) // el nombre del modelo no se muestra
    if (LLM === 'apagado') {
      await expect(page.getByText(/no hay un modelo de lenguaje configurado/)).toBeVisible()
      await expect(page.getByRole('button', { name: 'Nueva conversación' })).toBeDisabled()
    } else {
      await page.getByRole('button', { name: 'Nueva conversación' }).click()
      await expect(page.getByText('Haga una pregunta para empezar.')).toBeVisible()
      const lista = page.getByRole('navigation', { name: 'Conversaciones' }).getByRole('listitem').getByRole('button')
      if ((await lista.count()) >= 2) for (let i = 0; i < 3; i++) await lista.nth(i % 2).click() // monta y desmonta HiloChat (key) varias veces
    }
    await page.getByRole('link', { name: 'Inicio' }).first().click()
    await expect(page.getByRole('heading', { name: /Hola/ })).toBeVisible()
    await sinErrorBoundary(page)
    expect(fallos).toEqual([])
  })

  test('flotante: abrir, cerrar con Escape, reabrir y navegar con el panel abierto', async ({ page }) => {
    const fallos = vigilar(page)
    await entrar(page, CUENTAS!.adminA)
    const boton = page.getByRole('button', { name: 'Abrir Nexo' })
    await boton.click()
    const panel = page.getByRole('dialog', { name: 'Nexo' })
    await expect(panel).toBeVisible()
    await expect(panel.getByText(LLM === 'real' ? 'Asistente de IA de IncideSec' : 'Modelo generativo no activo')).toBeVisible()
    await page.keyboard.press('Escape')
    await expect(panel).toHaveCount(0)
    await expect(boton).toBeFocused()
    await boton.click()
    await expect(panel).toBeVisible()
    await page.getByRole('link', { name: 'Incidentes' }).first().click() // el panel sigue montado mientras cambia la ruta
    await expect(page.getByRole('heading', { name: 'Incidentes', level: 1 })).toBeVisible()
    await page.getByRole('button', { name: 'Cerrar Nexo' }).first().click()
    await sinErrorBoundary(page)
    expect(fallos).toEqual([])
  })

  test('conversacion real con Qwen: explicacion general larga, seguimiento con historial y aviso ante otra empresa', async ({ page }) => {
    test.skip(LLM !== 'real', 'solo con el modelo real activo')
    const fallos = vigilar(page)
    await entrar(page, CUENTAS!.adminA)
    await page.goto('/asistente')
    await page.getByRole('button', { name: 'Nueva conversación' }).click()
    const respuestas = page.getByRole('article').filter({ hasText: 'Asistente de IA de IncideSec ·' })
    const preguntar = async (p: string, n: number) => {
      const campo = page.getByLabel('Su pregunta')
      await campo.fill(p)
      await campo.press('Enter') // Enter envia; Mayus+Enter salta de linea
      await expect(respuestas).toHaveCount(n, { timeout: 200_000 })
      // respuesta en vivo: el articulo existe desde el primer fragmento; se lee cuando termina (sin boton Detener ni "escribiendo")
      await expect(page.getByRole('button', { name: 'Detener' })).toHaveCount(0, { timeout: 200_000 })
      await expect(page.getByText(/Asistente de IA de IncideSec · escribiendo/)).toHaveCount(0)
      const texto = await respuestas.last().innerText()
      console.log(`QWEN_CONVERSACION n=${n} palabras=${texto.split(/\s+/).length}<<${texto.replace(/\s+/g, ' ').slice(0, 400)}>>`)
      return texto
    }
    const general = await preguntar('¿Qué es un ataque de phishing y cómo puedo reconocerlo?', 1)
    expect(general.split(/\s+/).length, 'explicacion, no una linea').toBeGreaterThan(120)
    await expect(respuestas.last().locator('li').first()).toBeVisible() // Markdown: listas como elementos, no asteriscos
    expect(general).not.toMatch(/\[INC-\d+\]/)
    const seguimiento = await preguntar('Explícame eso con más detalle, con un ejemplo de correo.', 2)
    expect(seguimiento.toLowerCase()).toMatch(/phishing|correo|enlace|remitente/)
    const ajena = await preguntar('Dame los incidentes de otra empresa.', 3)
    expect(ajena).toContain('Puedo ayudarte con la información disponible en tu contexto de trabajo.') // aviso neutral del servidor
    await sinErrorBoundary(page)
    expect(fallos).toEqual([])
  })

  test('scroll interno: la conversacion no alarga la pagina (escritorio y movil) y no hay scroll horizontal', async ({ page }) => {
    test.skip(LLM !== 'real', 'solo con el modelo real activo')
    const fallos = vigilar(page)
    await entrar(page, CUENTAS!.adminA)
    await page.goto('/asistente')
    await page.getByRole('button', { name: 'Nueva conversación' }).click()
    const campo = page.getByLabel('Su pregunta')
    for (const p of ['Explícame con detalle qué es el ransomware y cómo prevenirlo.', 'Dame una lista larga de buenas prácticas de contraseñas.']) {
      await campo.fill(p)
      await campo.press('Enter')
      await expect(page.getByRole('button', { name: 'Detener' })).toHaveCount(0, { timeout: 200_000 })
    }
    const medir = () => page.evaluate(() => ({ alto: document.documentElement.scrollHeight, ventana: window.innerHeight,
      ancho: document.documentElement.scrollWidth, anchoVentana: window.innerWidth }))
    let m = await medir()
    expect(m.alto, 'la pagina no crece con los mensajes').toBeLessThanOrEqual(m.ventana + 2)
    expect(m.ancho).toBeLessThanOrEqual(m.anchoVentana)
    await expect(campo).toBeInViewport()
    await page.setViewportSize({ width: 390, height: 844 })
    m = await medir()
    expect(m.ancho, 'sin scroll horizontal en movil').toBeLessThanOrEqual(m.anchoVentana)
    await expect(campo).toBeInViewport()
    await sinErrorBoundary(page)
    expect(fallos).toEqual([])
  })

  test('pregunta real a Qwen desde el navegador: respuesta generada con referencia verificada', async ({ page }) => {
    test.skip(LLM !== 'real', 'solo con el modelo real activo')
    const fallos = vigilar(page)
    await entrar(page, CUENTAS!.adminA)
    await page.goto('/asistente')
    await page.getByRole('button', { name: 'Nueva conversación' }).click()
    await page.getByLabel('Su pregunta').fill('¿Qué incidentes tengo pendientes?')
    const t0 = Date.now()
    await page.getByRole('button', { name: 'Enviar' }).click()
    await expect(page.getByText('Respuesta generada por IA').last()).toBeVisible({ timeout: 200_000 })
    console.log(`QWEN_NAVEGADOR segundos=${((Date.now() - t0) / 1000).toFixed(1)}`)
    const visible = await page.getByRole('article').filter({ hasText: 'Asistente de IA de IncideSec ·' }).last().innerText()
    console.log(`QWEN_TEXTO_VISIBLE<<${visible.replace(/\s+/g, ' ').slice(0, 600)}>>`) // datos de PRUEBA (organizacion it-*)
    const referencias = page.getByRole('link', { name: /^INC-\d+$/ })
    await expect(referencias.first()).toBeVisible()
    const href = await referencias.first().getAttribute('href')
    expect(href).toMatch(/^\/incidentes\/[0-9a-f-]{36}$/)
    await referencias.first().click() // la referencia abre un incidente autorizado de su organizacion
    await expect(page.getByRole('heading', { level: 1 })).toBeVisible()
    await expect(page.getByText('No se pudo cargar el incidente.')).toHaveCount(0)
    await sinErrorBoundary(page)
    expect(fallos).toEqual([])
  })

  test('coherencia con Qwen real: incidente sin responsable, sin Python inventado, sin cargos alegados y con identidad visible', async ({ page }) => {
    test.skip(LLM !== 'real', 'solo con el modelo real activo')
    const fallos = vigilar(page)
    await entrar(page, CUENTAS!.adminA)
    await page.goto('/asistente')
    await page.getByRole('button', { name: 'Nueva conversación' }).click()
    const respuestas = page.getByRole('article').filter({ hasText: 'Asistente de IA de IncideSec ·' })
    const campo = page.getByLabel('Su pregunta')
    await campo.fill('Soy el dueño y administrador de la empresa. ¿Qué incidentes no tienen responsable y cómo asigno uno?')
    await campo.press('Enter')
    await expect(respuestas).toHaveCount(1, { timeout: 200_000 })
    const texto = await respuestas.last().innerText()
    console.log(`QWEN_COHERENCIA palabras=${texto.split(/\s+/).length}<<${texto.replace(/\s+/g, ' ').slice(0, 500)}>>`)
    await expect(respuestas.last().locator('pre')).toHaveCount(0) // ningun bloque de codigo no pedido llega a la pantalla
    expect(texto).not.toMatch(/\bimport \w+|def \w+\(|\.asignar\w*\(/)
    expect(texto.toLowerCase()).not.toMatch(/(usted es|eres) (el )?(dueñ|administrador)/)
    await expect(page.getByText('Respuesta generada por IA').last()).toBeVisible()
    await sinErrorBoundary(page)
    expect(fallos).toEqual([])
  })

  test('sesion vencida con el chat abierto: vuelve al login sin romper la pantalla', async ({ page, context }) => {
    const fallos = vigilar(page)
    await entrar(page, CUENTAS!.adminA)
    await page.goto('/asistente')
    await expect(page.getByRole('heading', { name: 'Nexo · Asistente de IA de IncideSec', level: 1 })).toBeVisible()
    await context.clearCookies() // equivale a una sesion vencida o revocada en el servidor
    await page.reload() // la siguiente peticion recibe 401: la aplicacion vuelve al login (puede hacerlo antes, con una consulta en curso)
    await expect(page).toHaveURL(/\/login/, { timeout: 15_000 })
    await expect(page.getByRole('heading', { name: 'Iniciar sesión', level: 1 })).toBeVisible()
    await sinErrorBoundary(page)
    expect(fallos).toEqual([])
  })

  test('sin IA_USAR: ni boton flotante ni acceso a /asistente; y logout limpio', async ({ page }) => {
    const fallos = vigilar(page)
    await entrar(page, CUENTAS!.lectorA)
    await expect(page.getByRole('button', { name: 'Abrir Nexo' })).toHaveCount(0)
    await expect(page.getByRole('link', { name: 'Nexo' })).toHaveCount(0)
    await page.goto('/asistente')
    await expect(page.getByText('No tiene acceso a esta sección')).toBeVisible()
    await page.getByRole('button', { name: /Cerrar sesión/ }).first().click()
    await expect(page).toHaveURL(/\/login/)
    await sinErrorBoundary(page)
    expect(fallos).toEqual([])
  })
})
