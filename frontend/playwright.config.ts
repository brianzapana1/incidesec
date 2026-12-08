import { defineConfig, devices } from '@playwright/test'

// Puerto real de vite.config.ts (strictPort: 5173). /api se reenvia al backend segun VITE_API_PROXY (por defecto localhost:8080).
const URL_FRONT = process.env.INCIDESEC_E2E_URL_FRONT ?? 'http://localhost:5173'

export default defineConfig({
  testDir: './e2e',
  // Un solo worker: el spec MFA comparte estado de cuenta y los codigos TOTP dependen del tiempo.
  workers: 1,
  fullyParallel: false,
  // Solo "list": el reporte HTML incluye los argumentos de cada paso (p. ej. codigos escritos) y no debe generarse con secretos.
  reporter: [['list']],
  outputDir: 'test-results',
  use: {
    baseURL: URL_FRONT,
    locale: 'es-BO',
    trace: 'retain-on-failure',
    screenshot: 'only-on-failure',
    video: 'off',
  },
  projects: [{ name: 'chromium', use: { ...devices['Desktop Chrome'] } }],
  webServer: {
    command: 'pnpm dev',
    url: URL_FRONT,
    reuseExistingServer: true,
    timeout: 60_000,
    env: { VITE_API_PROXY: process.env.INCIDESEC_E2E_URL_BACKEND ?? 'http://localhost:8080' },
  },
})
