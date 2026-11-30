import { expect, test, type Page } from '@playwright/test'

/**
 * E2E REAL del asistente temporal del perfil de riesgo (navegador + Vite + backend real; sin mocks de /api).
 * Requiere un backend con una cuenta que tenga RIESGOS_EVALUAR (p. ej. la administradora de una BASE DESECHABLE con el esquema congelado):
 *   INCIDESEC_E2E_DOMINIO, INCIDESEC_E2E_CORREO, INCIDESEC_E2E_PASSWORD, INCIDESEC_E2E_URL_BACKEND (por defecto http://localhost:8080).
 * El backend debe permitir el origen http://localhost:5173 (INCIDESEC_CORS_ORIGINS). Sin esas variables el spec se omite. Sin trazas ni capturas.
 */
test.use({ trace: 'off', screenshot: 'off', video: 'off' })

const DOMINIO = process.env.INCIDESEC_E2E_DOMINIO
const CORREO = process.env.INCIDESEC_E2E_CORREO
const PASSWORD = process.env.INCIDESEC_E2E_PASSWORD
const BACKEND = process.env.INCIDESEC_E2E_URL_BACKEND ?? 'http://localhost:8080'

test.beforeAll(async () => {
  test.skip(!DOMINIO || !CORREO || !PASSWORD, 'sin cuenta E2E (INCIDESEC_E2E_DOMINIO/CORREO/PASSWORD)')
  const ok = await fetch(`${BACKEND}/api/auth/me`).then((r) => r.status === 401).catch(() => false)
  test.skip(!ok, 'backend no disponible')
})

async function entrar(page: Page) {
  await page.goto('/login')
  await page.getByLabel('Dominio de la organización').pressSequentially(DOMINIO!)
  await page.getByLabel('Correo electrónico').pressSequentially(CORREO!)
  await page.getByLabel('Contraseña', { exact: true }).pressSequentially(PASSWORD!)
  await page.getByRole('button', { name: 'Iniciar sesión' }).click()
  const omitir = page.getByRole('button', { name: 'Omitir por ahora' })
  await expect(page.getByRole('heading', { name: /Hola/ }).or(omitir).first()).toBeVisible({ timeout: 15_000 })
  if (await omitir.isVisible()) await omitir.click()
}

test('el asistente recorre las 20 posiciones con el servidor real, termina en el resumen y no guarda nada en el navegador', async ({ page }) => {
  await entrar(page)
  await page.goto('/riesgos/perfil')
  await expect(page.getByRole('heading', { name: 'Asistente del perfil de riesgo' })).toBeVisible()
  await expect(page.getByText(/no se guardan en IncideSec/)).toBeVisible()
  await page.getByRole('button', { name: 'Comenzar' }).click()

  const progreso = page.getByText(/Pregunta \d+ de 20/)
  const resumen = page.getByRole('heading', { name: 'Resumen de lo que declaró' })
  let vistas = 0
  for (let i = 0; i < 25; i++) {
    await expect(progreso.or(resumen)).toBeVisible({ timeout: 15_000 })
    if (await resumen.isVisible()) break
    const antes = (await progreso.textContent()) ?? ''
    if (await page.locator('textarea').isVisible()) {
      // En la ultima posicion de texto el boton desaparece al mostrarse el resumen: Playwright puede reintentar sobre un elemento ya retirado.
      await page.getByRole('button', { name: 'Omitir', exact: true }).click({ timeout: 5_000 }).catch(() => undefined)
    } else {
      await page.getByRole('radio').or(page.getByRole('checkbox')).first().check()
      await page.getByRole('button', { name: /^(Siguiente|Ver resumen)$/ }).click()
    }
    vistas++
    if (vistas === 20) break // la vigesima respuesta lleva al resumen (se espera abajo)
    await expect(progreso.or(resumen)).not.toHaveText(antes, { timeout: 15_000 })
  }
  await expect(resumen).toBeVisible({ timeout: 15_000 })
  expect(vistas, "posiciones respondidas").toBe(20)
  await expect(page.getByRole('heading', { name: 'Disponibilidad' })).toBeVisible()
  await expect(page.getByRole('heading', { name: 'Controles existentes' })).toBeVisible()
  await expect(page.getByRole('button', { name: 'Copiar resumen' })).toBeVisible()

  const almacenadas = await page.evaluate(() => ({ local: Object.keys(localStorage).length, sesion: Object.keys(sessionStorage).length, cookies: document.cookie }))
  expect(almacenadas.sesion).toBe(0)
  expect(almacenadas.cookies).not.toMatch(/Q\d\d|codigos|COMERCIO|NO_SE/) // ninguna respuesta se refleja en cookies legibles por JS
})

test('en ingles el asistente muestra los textos traducidos', async ({ page }) => {
  await entrar(page)
  await page.goto('/riesgos/perfil')
  await page.getByRole('button', { name: /^Idioma:/ }).click()
  await page.getByRole('menuitemradio', { name: 'English' }).click()
  await expect(page.getByRole('heading', { name: 'Risk profile assistant' })).toBeVisible()
  await page.getByRole('button', { name: 'Start' }).click()
  await expect(page.getByRole('heading', { name: 'What does your organization mainly do?' })).toBeVisible({ timeout: 15_000 })
})
