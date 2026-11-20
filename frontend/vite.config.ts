/// <reference types="vitest/config" />
import tailwindcss from '@tailwindcss/vite'
import react from '@vitejs/plugin-react'
import { defineConfig } from 'vite'

// Spring runs on 8080. In development the screen is on 5173 and Vite forwards the calls to Spring,
// so the browser sees a single origin (session cookies and CSRF work without CORS).
// changeOrigin: false keeps the Host "localhost:5173": Spring builds the sign-in callback address with it
// (http://localhost:5173/login/oauth2/code/github), the same one registered on GitHub and Google.
const spring = { target: 'http://localhost:8080', changeOrigin: false }

export default defineConfig({
  plugins: [react(), tailwindcss()],
  server: {
    port: 5173,
    proxy: {
      '/api': spring,
      '/oauth2': spring,
      '/login/oauth2': spring,
      '/actuator': spring,
    },
  },
  test: {
    environment: 'jsdom',
    // global afterEach: Testing Library uses it to clean the screen between tests
    globals: true,
    setupFiles: ['./src/test/setup.ts'],
    css: false,
  },
})
