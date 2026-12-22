import { defineConfig } from '@playwright/test'

export default defineConfig({
  testDir: './tests/ui',
  outputDir: './.cache/playwright-results',
  workers: 1,
  use: { baseURL: 'http://127.0.0.1:4175', channel: 'chrome', screenshot: 'only-on-failure' },
  webServer: {
    command: 'node ./node_modules/vite/bin/vite.js --host 127.0.0.1 --port 4175 --strictPort',
    url: 'http://127.0.0.1:4175',
    env: { VITE_API_URL: 'http://127.0.0.1:4175/api/v1', VITE_WS_URL: 'ws://127.0.0.1:4175/ws/websocket' },
    reuseExistingServer: false,
  },
})
