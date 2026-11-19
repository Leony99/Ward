/// <reference types="vitest/config" />
import tailwindcss from '@tailwindcss/vite'
import react from '@vitejs/plugin-react'
import { defineConfig } from 'vite'

// O Spring roda na 8080. No desenvolvimento a tela fica na 5173 e o Vite repassa as chamadas para o Spring,
// então o navegador vê uma origem só (cookies de sessão e CSRF funcionam sem CORS).
// changeOrigin: false mantém o Host "localhost:5173": é com ele que o Spring monta o endereço de retorno
// do login (http://localhost:5173/login/oauth2/code/github), o mesmo cadastrado no GitHub e no Google.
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
    // afterEach global: o Testing Library usa para limpar a tela entre os testes
    globals: true,
    setupFiles: ['./src/teste/setup.ts'],
    css: false,
  },
})
