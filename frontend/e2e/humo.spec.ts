import { expect, test, type Page } from '@playwright/test'

// Humo SIN backend: toda llamada /api/ se intercepta (por pathname: un glob "**/api/**" tambien atraparia modulos de src/**/api/). Sin sesion, /api/auth/me responde 401.
async function sinBackend(page: Page) {
  await page.route((u) => u.pathname.startsWith('/api/'), (r) => r.fulfill({ status: 401, contentType: 'application/json', body: '{}' }))
}

test.beforeEach(async ({ page }) => {
  await sinBackend(page)
})

test('el login renderiza', async ({ page }) => {
  await page.goto('/login')
  await expect(page.getByRole('heading', { name: 'Iniciar sesión', level: 1 })).toBeVisible()
  await expect(page.getByLabel('Dominio de la organización')).toBeVisible()
  await expect(page.getByLabel('Correo electrónico')).toBeVisible()
  await expect(page.getByLabel('Contraseña', { exact: true })).toBeVisible()
})

test('idioma y tema cambian sin recargar; el tema es solo preferencia', async ({ page }) => {
  await page.goto('/login')
  let recargas = 0
  page.on('load', () => recargas++)

  await page.getByRole('button', { name: /^Idioma:/ }).click()
  await page.getByRole('menuitemradio', { name: 'English' }).click()
  await expect(page.getByRole('heading', { name: 'Sign in', level: 1 })).toBeVisible()
  await expect(page.locator('html')).toHaveAttribute('lang', 'en')

  await page.getByRole('button', { name: /^Language:/ }).click()
  await page.getByRole('menuitemradio', { name: 'Español' }).click()
  await expect(page.getByRole('heading', { name: 'Iniciar sesión', level: 1 })).toBeVisible()

  await expect(page.locator('html')).not.toHaveClass(/dark/)
  await page.getByRole('button', { name: /^Tema:/ }).click()
  await page.getByRole('menuitemradio', { name: 'Oscuro' }).click()
  await expect(page.locator('html')).toHaveClass(/dark/)
  await page.getByRole('button', { name: /^Tema:/ }).click()
  await page.getByRole('menuitemradio', { name: 'Claro' }).click()
  await expect(page.locator('html')).not.toHaveClass(/dark/)

  await page.getByRole('button', { name: /^Tema:/ }).click()
  await page.getByRole('menuitemradio', { name: 'Oscuro' }).click()
  expect(await page.evaluate(() => localStorage.getItem('incidesec.theme'))).toBe('dark')

  expect(recargas).toBe(0)
})

test('sin tokens ni secretos en storage ni cookies legibles por JS', async ({ page }) => {
  await page.goto('/login')
  await expect(page.getByLabel('Contraseña', { exact: true })).toBeVisible()
  const { almacen, cookie } = await page.evaluate(() => ({
    almacen: [localStorage, sessionStorage].flatMap((s) => Object.keys(s).map((k) => [k, s.getItem(k) ?? ''])),
    cookie: document.cookie,
  }))
  const sensible = /token|jwt|secret|secreto|bearer|password|contrase|totp|otpauth|recovery|recuperacion|session|sesion/i
  for (const [k, v] of almacen) {
    expect(sensible.test(k), `clave de storage sensible: ${k}`).toBe(false)
    expect(sensible.test(v), `valor sensible en storage (clave ${k})`).toBe(false)
    expect(v).not.toMatch(/eyJ[\w-]+\.[\w-]+\./) // forma de JWT
  }
  expect(sensible.test(cookie)).toBe(false)
})

test('sin sesion una ruta protegida redirige a /login', async ({ page }) => {
  await page.goto('/incidentes')
  await expect(page).toHaveURL(/\/login$/)
  await expect(page.getByRole('heading', { name: 'Iniciar sesión', level: 1 })).toBeVisible()
})
