import { createRootRoute, createRoute, createRouter, Outlet, type RouterHistory } from '@tanstack/react-router'
import { Background } from './components/Background'
import { Shell } from './components/Shell'
import { Dashboard } from './pages/Dashboard'
import { GetAKey } from './pages/GetAKey'
import { HowItWorks } from './pages/HowItWorks'
import { Providers } from './pages/Providers'
import { SignIn } from './pages/SignIn'

// Ward's screens: sign-in (/sign-in) and, inside the shell (top bar + side menu), the projects (/), how Ward works
// (/how-it-works), the providers and what Ward watches at each (/providers) and how to get a key (/how-to-get-a-key). Spring returns index.html for all of them.

const root = createRootRoute({
  component: () => (
    <>
      <Background />
      <Outlet />
    </>
  ),
})

const signInRoute = createRoute({
  getParentRoute: () => root,
  path: '/sign-in',
  // /sign-in?error=unauthorized: Spring sends the browser here when the account may not sign in
  validateSearch: (search: Record<string, unknown>): { error?: string } => ({
    error: typeof search.error === 'string' ? search.error : undefined,
  }),
  component: function SignInScreen() {
    const { error } = signInRoute.useSearch()
    return <SignIn error={error} />
  },
})

// The pages of a signed-in person share the top bar and the side menu
const shellRoute = createRoute({
  getParentRoute: () => root,
  id: 'shell',
  component: Shell,
})

const dashboardRoute = createRoute({
  getParentRoute: () => shellRoute,
  path: '/',
  component: Dashboard,
})

const howItWorksRoute = createRoute({
  getParentRoute: () => shellRoute,
  path: '/how-it-works',
  component: HowItWorks,
})

const providersRoute = createRoute({
  getParentRoute: () => shellRoute,
  path: '/providers',
  component: Providers,
})

const getAKeyRoute = createRoute({
  getParentRoute: () => shellRoute,
  path: '/how-to-get-a-key',
  component: GetAKey,
})

const routeTree = root.addChildren([
  signInRoute,
  shellRoute.addChildren([dashboardRoute, howItWorksRoute, providersRoute, getAKeyRoute]),
])

// The tests make their own, with a memory history
export function createAppRouter(history?: RouterHistory) {
  return createRouter({ routeTree, history })
}

export const router = createAppRouter()

declare module '@tanstack/react-router' {
  interface Register {
    router: typeof router
  }
}
