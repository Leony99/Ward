import { screen, within } from '@testing-library/react'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import type { ProviderInfo } from '../api/types'
import i18n from '../i18n'
import { renderApp } from '../test/app'
import { info } from '../test/data'

// The Providers page: for each provider Ward knows, how it connects and what it watches, product by product — the
// status-page component (layer 1) and the checks inside the project (layer 2), each with its colour.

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
    products: [{ name: 'Secret Manager', statusComponent: 'Secret Manager', checks: [{ status: 'UP', code: 'catalog.exists' }] }],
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

  it('one section per provider, with how Ward connects and its status page', async () => {
    renderApp('/providers')

    expect(await screen.findByRole('heading', { level: 1, name: 'Providers' })).toBeInTheDocument()
    const cloudflare = await screen.findByRole('region', { name: 'Cloudflare' })
    expect(within(cloudflare).getByText('Read-only key')).toBeInTheDocument()
    expect(within(cloudflare).getByRole('link', { name: 'cloudflarestatus.com' })).toHaveAttribute(
      'href',
      'https://www.cloudflarestatus.com',
    )
    expect(within(screen.getByRole('region', { name: 'Neon' })).getByText('Direct connection')).toBeInTheDocument()
  })

  it('a table per provider: product · layer 1 · layer 2, each check with its colour', async () => {
    renderApp('/providers')

    const cloudflare = await screen.findByRole('region', { name: 'Cloudflare' })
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

    const google = await screen.findByRole('region', { name: 'Google Cloud' })
    const every = within(google).getByRole('list', { name: 'On every product' })
    expect(within(every).getByText(/billing turned off/)).toBeInTheDocument()
    expect(within(screen.getByRole('region', { name: 'Neon' })).queryByRole('list', { name: 'On every product' })).not.toBeInTheDocument()
  })

  it('in Portuguese', async () => {
    vi.unstubAllGlobals()
    answerApi('pt-BR')
    await i18n.changeLanguage('pt-BR')
    renderApp('/providers')

    expect(await screen.findByRole('heading', { level: 1, name: 'Provedores' })).toBeInTheDocument()
    expect(within(await screen.findByRole('region', { name: 'Neon' })).getByText('Conexão direta')).toBeInTheDocument()
  })
})
