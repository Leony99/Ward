import { screen, within } from '@testing-library/react'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import i18n from '../i18n'
import { renderApp } from '../test/app'

// How Ward works: how a provider is checked. The key is on its own page (How to get a key).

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

  it('points to the key page instead of explaining the key here', async () => {
    renderApp('/how-it-works')

    const main = await screen.findByRole('main')
    expect(within(main).getByRole('link', { name: 'How to get a key' })).toHaveAttribute('href', '/how-to-get-a-key')
    expect(within(main).queryByRole('button', { name: 'Google Cloud' })).not.toBeInTheDocument()
  })

  it('in Portuguese', async () => {
    vi.unstubAllGlobals()
    answerApi('pt-BR')
    await i18n.changeLanguage('pt-BR')
    renderApp('/how-it-works')

    expect(await screen.findByRole('heading', { level: 1, name: 'Como o Ward funciona' })).toBeInTheDocument()
    expect(screen.getByRole('region', { name: 'Como um provedor é checado' })).toBeInTheDocument()
  })
})
