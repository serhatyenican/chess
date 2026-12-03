import react from '@vitejs/plugin-react'
import { defineConfig } from 'vitest/config'

// https://vite.dev/config/
export default defineConfig({
  plugins: [react()],
  server: {
    // The browser talks only to Vite's origin, so Spring needs no CORS setup.
    // Keeping the original Host header makes Spring build links (such as Location) for that origin too.
    // `ws: true` passes WebSockets on as well, so the game page's live connection to /api/ws reaches Spring (ADR 0016).
    proxy: {
      '/api': { target: 'http://localhost:8080', changeOrigin: false, ws: true },
    },
  },
  test: {
    environment: 'jsdom',
    setupFiles: ['./src/test/setup.ts'],
    // Every test runs in UTC, so a test can expect an exact time of day, such as "09:11" for a game of today (#253),
    // on any computer: a laptop in Europe and CI in UTC would otherwise show different times. The app itself uses the
    // browser's time zone.
    env: { TZ: 'UTC' },
  },
})
