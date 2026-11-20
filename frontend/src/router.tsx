import { createRootRoute, createRoute, createRouter, Outlet } from '@tanstack/react-router'
import { Background } from './components/Background'
import { Dashboard } from './pages/Dashboard'
import { SignIn } from './pages/SignIn'

// Ward's screens. There are only two: sign-in (/sign-in) and the dashboard (/). Spring returns index.html for both.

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

const dashboardRoute = createRoute({
  getParentRoute: () => root,
  path: '/',
  component: Dashboard,
})

export const router = createRouter({ routeTree: root.addChildren([signInRoute, dashboardRoute]) })

declare module '@tanstack/react-router' {
  interface Register {
    router: typeof router
  }
}
