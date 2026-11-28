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
      'Layer 2 · your project',
      'Up',
    ])
    expect(within(steps).getByText(/is there an incident on this product, in the region of the project's resources/)).toBeInTheDocument()
  })

  it('the two layers are the same cards as on Providers: layer 2 inside its step, with its two kinds of product', async () => {
    renderApp('/how-it-works')

    const check = await screen.findByRole('region', { name: 'How a provider is checked' })
    const steps = within(check).getByRole('list', { name: 'The steps of a check' })
    const layer2 = within(steps).getByRole('heading', { name: 'Layer 2 · your project' }).parentElement!
    expect(within(layer2).getByText('With a state')).toBeInTheDocument()
    expect(within(layer2).getByText(/the worst one decides/)).toBeInTheDocument()
    expect(within(layer2).getByText('No state')).toBeInTheDocument()
    expect(within(layer2).getByText(/exists \+ no incident \(\+ billing on, at Google\) = green/)).toBeInTheDocument()
    expect(within(check).queryByRole('list', { name: 'Layer 2: two kinds of product' })).not.toBeInTheDocument()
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

  it('has no table of what each provider covers (every product is on Providers)', async () => {
    renderApp('/how-it-works')

    await screen.findByRole('region', { name: 'When a check runs' })
    expect(screen.queryByRole('region', { name: 'What each provider covers' })).not.toBeInTheDocument()
    expect(screen.queryByRole('table')).not.toBeInTheDocument()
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
  })
})
