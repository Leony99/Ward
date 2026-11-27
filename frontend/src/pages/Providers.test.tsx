import { screen, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import type { ProviderInfo } from '../api/types'
import i18n from '../i18n'
import { renderApp } from '../test/app'
import { info } from '../test/data'

// The Providers page: one tab per provider Ward knows; the chosen one shows how it connects and what it watches,
// product by product — the status-page component (layer 1) and the checks inside the project (layer 2), each with its
// colour — with a search over its products.

const PROVIDERS: ProviderInfo[] = [
  info('cloudflare', 'Cloudflare', 'READ_ONLY_KEY', true, {
    statusPage: 'https://www.cloudflarestatus.com',
    everyProduct: [{ status: 'DOWN', code: 'catalog.cloudflare-gone' }],
    products: [
      {
        name: 'Cloudflare Workers',
        statusComponent: 'Workers',
        checks: [
          { status: 'DOWN', code: 'catalog.cloudflare-no-deployment' },
          { status: 'WARNING', code: 'catalog.cloudflare-limit-close' },
        ],
      },
      { name: 'Cloudflare R2', statusComponent: 'R2', checks: [{ status: 'UP', code: 'catalog.exists' }] },
    ],
  }),
  info('google-cloud', 'Google Cloud', 'READ_ONLY_KEY', false, {
    statusPage: 'https://status.cloud.google.com',
    everyProduct: [{ status: 'DOWN', code: 'catalog.google-billing-off' }],
    products: [
      { name: 'Secret Manager', statusComponent: 'Secret Manager', checks: [{ status: 'UP', code: 'catalog.exists' }], states: [] },
      { name: 'Cloud Logging', statusComponent: 'Cloud Logging', checks: [{ status: 'UP', code: 'catalog.exists' }], states: [] },
      {
        name: 'Cloud SQL',
        statusComponent: 'Google Cloud SQL',
        checks: [],
        states: [
          { value: 'RUNNABLE', status: 'UP' },
          { value: 'MAINTENANCE', status: 'WARNING' },
          { value: 'FAILED', status: 'DOWN' },
        ],
      },
    ],
  }),
  info('neon', 'Neon', 'DIRECT', false, {
    statusPage: 'https://neonstatus.com',
    everyProduct: [],
    products: [
      {
        name: 'Neon Postgres',
        statusComponent: 'Database Connectivity',
        checks: [{ status: 'WARNING', code: 'catalog.neon-close' }],
      },
    ],
  }),
]

function answerApi(locale = 'en') {
  vi.stubGlobal(
    'fetch',
    vi.fn(async (url: string) => {
      const body =
        url === '/api/me'
          ? { id: '1', email: 'leony@test.com', name: 'Leony', avatarUrl: null, locale }
          : url === '/api/providers'
            ? PROVIDERS
            : { projects: [] }
      return new Response(JSON.stringify(body), { status: 200, headers: { 'Content-Type': 'application/json' } })
    }),
  )
}

describe('Providers', () => {
  beforeEach(() => answerApi())
  afterEach(async () => {
    vi.unstubAllGlobals()
    await i18n.changeLanguage('en')
  })

  it('one tab per provider, with how many products; the first is open, with how Ward connects and its status page', async () => {
    renderApp('/providers')

    expect(await screen.findByRole('heading', { level: 1, name: 'Providers' })).toBeInTheDocument()
    const tabs = within(await screen.findByRole('tablist', { name: 'Providers' })).getAllByRole('tab')
    expect(tabs.map((t) => t.textContent)).toEqual(['Cloudflare2', 'Google Cloud3', 'Neon1'])
    expect(tabs[0]).toHaveAttribute('aria-selected', 'true')
    const cloudflare = screen.getByRole('tabpanel', { name: /Cloudflare/ })
    expect(within(cloudflare).getByText('Read-only key')).toBeInTheDocument()
    expect(within(cloudflare).getByRole('link', { name: 'cloudflarestatus.com' })).toHaveAttribute(
      'href',
      'https://www.cloudflarestatus.com',
    )
  })

  it('choosing another provider shows only its products', async () => {
    renderApp('/providers')

    await userEvent.click(await screen.findByRole('tab', { name: /Neon/ }))

    const neon = screen.getByRole('tabpanel', { name: /Neon/ })
    expect(within(neon).getByText('Direct connection')).toBeInTheDocument()
    expect(within(neon).getByRole('row', { name: /Neon Postgres/ })).toBeInTheDocument()
    expect(screen.queryByText('Cloudflare Workers')).not.toBeInTheDocument()
  })

  it('a table: product · layer 1 · layer 2, each check with its colour', async () => {
    renderApp('/providers')

    const cloudflare = await screen.findByRole('tabpanel', { name: /Cloudflare/ })
    const table = within(cloudflare).getByRole('table')
    expect(within(table).getAllByRole('columnheader').map((h) => h.textContent)).toEqual([
      'Product',
      'Layer 1 · status page',
      'Layer 2 · your project',
    ])
    const workers = within(table).getByRole('row', { name: /Cloudflare Workers/ })
    expect(within(workers).getByText('Workers')).toBeInTheDocument()
    expect(within(workers).getByText('nothing published (no active deployment)').closest('li')).toHaveAttribute('data-status', 'DOWN')
    expect(within(workers).getByText('free plan: 80 % of the daily requests used').closest('li')).toHaveAttribute(
      'data-status',
      'WARNING',
    )
    expect(within(within(table).getByRole('row', { name: /Cloudflare R2/ })).getByText('exists, with no incident = up')).toBeInTheDocument()
  })

  it('checks that apply to every product sit above the table', async () => {
    renderApp('/providers')

    await userEvent.click(await screen.findByRole('tab', { name: /Google Cloud/ }))
    const every = within(screen.getByRole('tabpanel', { name: /Google Cloud/ })).getByRole('list', { name: 'On every product' })
    expect(within(every).getByText(/billing turned off/)).toBeInTheDocument()

    await userEvent.click(screen.getByRole('tab', { name: /Neon/ }))
    expect(screen.queryByRole('list', { name: 'On every product' })).not.toBeInTheDocument()
  })

  it('explains the two layers above the tabs, for every provider', async () => {
    renderApp('/providers')

    const layers = await screen.findByRole('region', { name: 'How the two layers work' })
    const cards = within(layers).getAllByRole('heading', { level: 3 }).map((h) => h.textContent)
    expect(cards).toEqual(['Layer 1 · the provider', 'Layer 2 · your project'])
    expect(within(layers).getByText(/public status page/)).toBeInTheDocument()
    expect(within(layers).getByText(/With a state/)).toBeInTheDocument()
    expect(within(layers).getByText(/No state/)).toBeInTheDocument()
  })

  it('every provider tab says the same three things: how its products are found, layer 1 and layer 2', async () => {
    renderApp('/providers')

    for (const [name, found] of [
      ['Cloudflare', /you tick/],
      ['Google Cloud', /inventory/],
      ['Neon', /in the database/],
    ] as const) {
      await userEvent.click(await screen.findByRole('tab', { name: new RegExp(name) }))
      const how = within(screen.getByRole('tabpanel', { name: new RegExp(name) })).getByRole('list', { name: `How ${name} is checked` })
      expect(within(how).getAllByRole('heading', { level: 3 }).map((h) => h.textContent)).toEqual([
        'Finding the products',
        'Layer 1 · status page',
        'Layer 2 · your project',
      ])
      expect(within(how).getAllByText(found).length).toBeGreaterThan(0)
    }
  })

  it('the tab counts the products with and without a state', async () => {
    renderApp('/providers')

    await userEvent.click(await screen.findByRole('tab', { name: /Google Cloud/ }))

    expect(within(screen.getByRole('tabpanel', { name: /Google Cloud/ })).getByText('1 with a state · 2 without')).toBeInTheDocument()
  })

  it('layer 2 of Google says, product by product, whether it has a state: its values in their colours, or "no state"', async () => {
    renderApp('/providers')

    await userEvent.click(await screen.findByRole('tab', { name: /Google Cloud/ }))
    const table = screen.getByRole('table')
    const sql = within(table).getByRole('row', { name: /Cloud SQL/ })
    expect(within(sql).getByText('With a state')).toBeInTheDocument()
    expect(within(sql).getByText('RUNNABLE').closest('li')).toHaveAttribute('data-status', 'UP')
    expect(within(sql).getByText('MAINTENANCE').closest('li')).toHaveAttribute('data-status', 'WARNING')
    expect(within(sql).getByText('FAILED').closest('li')).toHaveAttribute('data-status', 'DOWN')
    const secrets = within(table).getByRole('row', { name: /Secret Manager/ })
    expect(within(secrets).getByText('No state')).toBeInTheDocument()
    expect(within(secrets).getByText('exists + no incident + billing on = up')).toBeInTheDocument()
    expect(within(sql).queryByText('No state')).not.toBeInTheDocument()
  })

  it('a provider whose catalog has no states (here the test data of Cloudflare) shows its checks with no state tag', async () => {
    renderApp('/providers')

    const table = within(await screen.findByRole('tabpanel', { name: /Cloudflare/ })).getByRole('table')
    expect(within(table).queryByText('With a state')).not.toBeInTheDocument()
    expect(within(table).queryByText('No state')).not.toBeInTheDocument()
  })

  it("the search keeps only the provider's products whose name or status-page component matches", async () => {
    renderApp('/providers')

    const search = await screen.findByRole('searchbox', { name: 'Search a product of Cloudflare' })
    await userEvent.type(search, 'r2')

    const table = screen.getByRole('table')
    expect(within(table).getByRole('row', { name: /Cloudflare R2/ })).toBeInTheDocument()
    expect(within(table).queryByRole('row', { name: /Cloudflare Workers/ })).not.toBeInTheDocument()
    expect(screen.getByText('1 of 2 products')).toBeInTheDocument()
  })

  it('a search with no match says so; another provider starts with the search empty', async () => {
    renderApp('/providers')

    await userEvent.type(await screen.findByRole('searchbox', { name: 'Search a product of Cloudflare' }), 'zzz')
    expect(screen.queryByRole('table')).not.toBeInTheDocument()
    expect(screen.getByText('No product matches “zzz”.')).toBeInTheDocument()

    await userEvent.click(screen.getByRole('tab', { name: /Google Cloud/ }))
    expect(screen.getByRole('searchbox', { name: 'Search a product of Google Cloud' })).toHaveValue('')
    expect(within(screen.getByRole('table')).getByRole('row', { name: /Secret Manager/ })).toBeInTheDocument()
  })

  it('explains background: what the provider creates by itself never turns a project red', async () => {
    renderApp('/providers')

    expect(await screen.findByText(/never turns a project red/)).toBeInTheDocument()
  })

  it('in Portuguese', async () => {
    vi.unstubAllGlobals()
    answerApi('pt-BR')
    await i18n.changeLanguage('pt-BR')
    renderApp('/providers')

    expect(await screen.findByRole('heading', { level: 1, name: 'Provedores' })).toBeInTheDocument()
    await userEvent.click(await screen.findByRole('tab', { name: /Neon/ }))
    expect(within(screen.getByRole('tabpanel', { name: /Neon/ })).getByText('Conexão direta')).toBeInTheDocument()
    expect(screen.getByRole('searchbox', { name: 'Buscar um produto de Neon' })).toBeInTheDocument()
  })
})
