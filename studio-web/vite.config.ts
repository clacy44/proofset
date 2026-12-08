import { defineConfig } from 'vitest/config'
import react from '@vitejs/plugin-react'

// The studio server that "vite preview" forwards /api to; STUDIO_API overrides it (a server on another port, say).
// The development server (src/test/kotlin/studio/DevServer.kt) listens on 7070 unless it is told another port.
const api = process.env.STUDIO_API ?? 'http://127.0.0.1:7070'

// The built app is served by the studio itself, so the browser always sees one origin (contract G). "vite preview" serves it
// for the one drive script that needs no server (drive-found), and forwards /api to the studio server for the others if asked to.
export default defineConfig({
  plugins: [react()],
  server: {
    proxy: {
      '/api': { target: api, changeOrigin: false },
    },
  },
  build: { sourcemap: false },
  test: {
    environment: 'node',
    include: ['src/**/*.test.{ts,tsx}'],
  },
})
