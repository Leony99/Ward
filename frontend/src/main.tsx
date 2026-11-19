import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { RouterProvider } from '@tanstack/react-router'
import { MotionConfig } from 'motion/react'
import { StrictMode } from 'react'
import { createRoot } from 'react-dom/client'
import { roteador } from './roteador'
import './estilos.css'

// TanStack Query: guarda as respostas da API e refaz as chamadas quando preciso (ex.: o painel a cada 30 s).
// Sem repetir em erro: um 401 já manda para o login, e um 400 não melhora tentando de novo.
const consultas = new QueryClient({ defaultOptions: { queries: { retry: false } } })

createRoot(document.getElementById('root')!).render(
  <StrictMode>
    <QueryClientProvider client={consultas}>
      {/* reducedMotion="user": com "reduzir movimento" ligado no sistema, o Motion não anima */}
      <MotionConfig reducedMotion="user">
        <RouterProvider router={roteador} />
      </MotionConfig>
    </QueryClientProvider>
  </StrictMode>,
)
