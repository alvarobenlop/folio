import { defineConfig } from '@playwright/test'

/** Requiere la aplicación local en marcha (backend/dev.sh) y Microsoft Edge instalado. */
export default defineConfig({
  testDir: './e2e',
  globalSetup: './e2e/setup.ts',
  outputDir: './e2e/.results',
  timeout: 60_000,
  expect: { timeout: 8_000 },
  workers: 6,
  fullyParallel: true,
  reporter: [['list'], ['json', { outputFile: 'e2e/.results/report.json' }]],
  use: { actionTimeout: 10_000, baseURL: process.env.BASE_URL ?? 'http://localhost:8080', // Solo para el certificado propio de https://localhost.
    ignoreHTTPSErrors: process.env.BASE_URL === 'https://localhost', channel: process.env.PW_CHANNEL ?? 'msedge', locale: 'es-ES', timezoneId: 'Europe/Madrid', screenshot: 'only-on-failure', trace: 'retain-on-failure', viewport: { width: 1360, height: 850 } },
})
