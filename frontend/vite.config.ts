import react from '@vitejs/plugin-react'
import { defineConfig } from 'vitest/config'

const backend = { target: 'http://localhost:8080', changeOrigin: false }

export default defineConfig({
  plugins: [react()],
  server: { port: 5173, proxy: { '/api': backend, '/mcp': backend } },
  build: { target: 'es2023', assetsInlineLimit: 0, sourcemap: false },
  test: { environment: 'jsdom', include: ['src/**/*.test.{ts,tsx}'], setupFiles: ['test/setup.ts'], unstubGlobals: true },
})
