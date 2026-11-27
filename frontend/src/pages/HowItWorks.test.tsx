import { screen, within } from '@testing-library/react'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import i18n from '../i18n'
import { renderApp } from '../test/app'

// How Ward works: how to use it, how a provider is checked (the key first: it says which products the project uses),
// when a check runs and what follows, and what each provider covers. The key itself is on its own page.

function answerApi(locale = 'en') {
  vi.stubGlobal(
    'fetch',
    vi.fn(async (url: string) => {
      const body =
        url === '/api/me'
          ? { id: '1', email: 'leony@test.com', name: 'Leony', avatarUrl: null, locale }
          : url === '/api/providers'
            ? [{ key: 'google-cloud', name: 'Google Cloud', needsCredentials: true }]
            : { projects: [] }
      return new Response(JSON.stringify(body), { status: 200, headers: { 'Content-Type': 'application/json' } })
    }),
  )
}

describe('HowItWorks', () => {
  beforeEach(() => answerApi())
  afterEach(async () => {
    vi.unstubAllGlobals()
    await i18n.changeLanguage('en')
  })

  it('explains how to use Ward, step by step: key, project, provider, notifications, the card', async () => {
    renderApp('/how-it-works')

    const use = await screen.findByRole('region', { name: 'How to use Ward' })
    const steps = within(use).getByRole('list', { name: 'Using Ward, step by step' })
    expect(within(steps).getAllByRole('heading', { level: 3 }).map((h) => h.textContent)).toEqual([
      'Create a read-only key',
      'Create the project',
      'Connect the providers',
      'Choose where the report goes',
      'Read the card',
    ])
    expect(within(use).getByRole('link', { name: 'How to get a key' })).toHaveAttribute('href', '/how-to-get-a-key')
  })

  it('explains the check: inventory, layer 1 (the provider), layer 2 (the project), up — in order', async () => {
    renderApp('/how-it-works')

    const check = await screen.findByRole('region', { name: 'How a provider is checked' })
    const steps = within(check).getByRole('list', { name: 'The steps of a check' })
    expect(within(steps).getAllByRole('heading', { level: 3 }).map((h) => h.textContent)).toEqual([
      'Inventory',
      'Layer 1 · the provider',
      'Layer 2 · the project',
      'Up',
    ])
    expect(within(check).getByText(/open incident on this product, in the region of its resources/)).toBeInTheDocument()
    expect(within(check).getByText(/billing is off/)).toBeInTheDocument()
  })

  it('layer 2 splits the products: with a state (read from the inventory) and without (exists + no incident + billing on)', async () => {
    renderApp('/how-it-works')

    const check = await screen.findByRole('region', { name: 'How a provider is checked' })
    const groups = within(check).getByRole('list', { name: 'Layer 2: two kinds of product' })
    expect(within(groups).getByText('With a state')).toBeInTheDocument()
    expect(within(groups).getByText(/the state of each resource/)).toBeInTheDocument()
    expect(within(groups).getByText('No state')).toBeInTheDocument()
    expect(within(groups).getByText(/exists \+ no incident \(\+ billing on, at Google\) = up/)).toBeInTheDocument()
    expect(within(check).getByText(/an API turned on/)).toBeInTheDocument()
  })

  it('says the key comes first: without it Ward cannot know which products, and so which incidents, matter', async () => {
    renderApp('/how-it-works')

    const check = await screen.findByRole('region', { name: 'How a provider is checked' })
    expect(within(check).getByText(/Without the key, Ward cannot know/)).toBeInTheDocument()
    expect(within(check).getByText(/only an incident on a product the project uses/)).toBeInTheDocument()
  })

  it('explains when a check runs, the second try, what is recorded and when a report goes out', async () => {
    renderApp('/how-it-works')

    const run = await screen.findByRole('region', { name: 'When a check runs' })
    expect(within(run).getByText(/every 5 minutes/)).toBeInTheDocument()
    expect(within(run).getByText(/asks once more/)).toBeInTheDocument()
    expect(within(run).getByText(/only the changes/)).toBeInTheDocument()
  })

  it('a table of what each provider covers: which products enter and what layer 2 reads', async () => {
    renderApp('/how-it-works')

    const coverage = await screen.findByRole('region', { name: 'What each provider covers' })
    const table = within(coverage).getByRole('table')
    expect(within(table).getAllByRole('rowheader').map((h) => h.textContent)).toEqual(['Google Cloud', 'Cloudflare', 'Neon'])
    const cloudflare = within(table).getByRole('row', { name: /Cloudflare/ })
    expect(within(cloudflare).getByText(/Only the resources you ticked/)).toBeInTheDocument()
    expect(within(cloudflare).getByText(/a Tunnel/)).toBeInTheDocument()
    const neon = within(table).getByRole('row', { name: /Neon/ })
    expect(within(neon).getByText(/Neon Auth \(its neon_auth schema\)/)).toBeInTheDocument()
    expect(within(neon).getByText(/connected = up/)).toBeInTheDocument()
    expect(within(coverage).getByRole('link', { name: 'Providers' })).toHaveAttribute('href', '/providers')
  })

  it('in Portuguese', async () => {
    vi.unstubAllGlobals()
    answerApi('pt-BR')
    await i18n.changeLanguage('pt-BR')
    renderApp('/how-it-works')

    expect(await screen.findByRole('heading', { level: 1, name: 'Como o Ward funciona' })).toBeInTheDocument()
    expect(screen.getByRole('region', { name: 'Como usar o Ward' })).toBeInTheDocument()
    expect(screen.getByRole('region', { name: 'Como um provedor é checado' })).toBeInTheDocument()
    expect(screen.getByRole('region', { name: 'Quando a checagem roda' })).toBeInTheDocument()
    expect(screen.getByRole('region', { name: 'O que cada provedor cobre' })).toBeInTheDocument()
  })
})
