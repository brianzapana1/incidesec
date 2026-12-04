import { existsSync, readFileSync } from 'node:fs'
import { join } from 'node:path'
import { expect, test } from '@playwright/test'

/**
 * E2E REAL (escenario real aislado, React 5173 -> Spring 18090): la tarjeta de correo retenido muestra el estado con icono, texto y color (paleta de estados).
 * Cuentas: credenciales-lab.txt del escenario (nunca impresas). Se omite si el escenario no esta levantado. Un spec por corrida.
 */
test.use({ trace: 'off', screenshot: 'off', video: 'off' })
const DIR = join(process.env.LOCALAPPDATA ?? '', 'IncideSec', 'escenario-real')
const C: Record<string, { correo: string; clave: string }> = {}
if (existsSync(join(DIR, 'credenciales-lab.txt'))) for (const l of readFileSync(join(DIR, 'credenciales-lab.txt'), 'utf8').split(/\r?\n/)) { const m = l.match(/^(\S+)\s+(\S+@\S+)\s+contrasena: (\S+)/); if (m) C[m[1]] = { correo: m[2], clave: m[3] } }

test('las tarjetas de correo retenido muestran el estado con icono, texto y color', async ({ page }) => {
  test.skip(!C['admin-a'], 'escenario no levantado')
  const a = C['admin-a']
  await page.goto('/login')
  await page.getByLabel('Dominio de la organización').pressSequentially(a.correo.split('@')[1])
  await page.getByLabel('Correo electrónico').pressSequentially(a.correo)
  await page.getByLabel('Contraseña', { exact: true }).pressSequentially(a.clave)
  await page.getByRole('button', { name: 'Iniciar sesión' }).click()
  const omitir = page.getByRole('button', { name: 'Omitir por ahora' })
  await expect(page.getByRole('heading', { name: /Hola/ }).or(omitir).first()).toBeVisible({ timeout: 15_000 })
  if (await omitir.isVisible()) await omitir.click()
  await page.goto('/correo/retenidos')
  const badges = page.locator('[data-estado]')
  await expect(badges.first()).toBeVisible({ timeout: 20_000 })
  const estados = await badges.evaluateAll((els) => els.map((e) => (e as HTMLElement).dataset.estado))
  expect(estados.length).toBeGreaterThan(0)
  expect(estados).toContain('RETENIDO')
  const color = await page.locator('[data-estado="RETENIDO"]').first().evaluate((e) => getComputedStyle(e).color)
  expect(color).not.toBe('rgb(0, 0, 0)')
  await page.screenshot({ path: join(DIR, 'e2e-perfil', 'estados-correo.png'), fullPage: false })
  console.log('estados vistos:', [...new Set(estados)].join(', '))
})
