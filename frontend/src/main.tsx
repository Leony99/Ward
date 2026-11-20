import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { RouterProvider } from '@tanstack/react-router'
import { MotionConfig } from 'motion/react'
import { StrictMode } from 'react'
import { createRoot } from 'react-dom/client'
// before any screen: picks the language (saved choice or the browser's) and loads the texts
import './i18n'
import { router } from './router'
import './styles.css'

// TanStack Query: keeps the API responses and calls again when needed (e.g. the dashboard every 30 s).
// No retry on error: a 401 already goes to sign-in, and a 400 does not get better by trying again.
const queries = new QueryClient({ defaultOptions: { queries: { retry: false } } })

createRoot(document.getElementById('root')!).render(
  <StrictMode>
    <QueryClientProvider client={queries}>
      {/* reducedMotion="user": with "reduce motion" on in the system, Motion does not animate */}
      <MotionConfig reducedMotion="user">
        <RouterProvider router={router} />
      </MotionConfig>
    </QueryClientProvider>
  </StrictMode>,
)
