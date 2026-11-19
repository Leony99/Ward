import { createRootRoute, createRoute, createRouter, Outlet } from '@tanstack/react-router'
import { Fundo } from './componentes/Fundo'
import { Entrar } from './paginas/Entrar'
import { Painel } from './paginas/Painel'

// As telas do Ward. São só duas: o login (/entrar) e o painel (/). O Spring devolve o index.html para as duas.

const raiz = createRootRoute({
  component: () => (
    <>
      <Fundo />
      <Outlet />
    </>
  ),
})

const rotaEntrar = createRoute({
  getParentRoute: () => raiz,
  path: '/entrar',
  // /entrar?erro=nao-autorizado: o Spring manda para cá quando a conta não pode entrar
  validateSearch: (busca: Record<string, unknown>): { erro?: string } => ({
    erro: typeof busca.erro === 'string' ? busca.erro : undefined,
  }),
  component: function TelaEntrar() {
    const { erro } = rotaEntrar.useSearch()
    return <Entrar erro={erro} />
  },
})

const rotaPainel = createRoute({
  getParentRoute: () => raiz,
  path: '/',
  component: Painel,
})

export const roteador = createRouter({ routeTree: raiz.addChildren([rotaEntrar, rotaPainel]) })

declare module '@tanstack/react-router' {
  interface Register {
    router: typeof roteador
  }
}
