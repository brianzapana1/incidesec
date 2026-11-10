import tailwindcss from '@tailwindcss/vite'
import react from '@vitejs/plugin-react'
import { fileURLToPath, URL } from 'node:url'
import { defineConfig } from 'vitest/config'

// En desarrollo, /api se reenvia al backend de laboratorio: mismo origen, sin tocar CORS ni Spring Security.
// VITE_API_PROXY permite apuntar a otro puerto (por defecto el backend local en 8080).
const backend = process.env.VITE_API_PROXY ?? 'http://localhost:8080'

export default defineConfig({
  plugins: [react(), tailwindcss()],
  resolve: { alias: { '@': fileURLToPath(new URL('./src', import.meta.url)) } },
  server: { port: 5173, strictPort: true, proxy: { '/api': { target: backend, changeOrigin: false } } },
  test: { environment: 'jsdom', globals: true, setupFiles: ['./src/test/setup.ts'], css: { include: /tokens.css/ }, restoreMocks: true, exclude: ['e2e/**', 'node_modules/**', 'dist/**'] },
})
