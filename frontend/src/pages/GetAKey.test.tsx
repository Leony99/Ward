import { screen, within } from '@testing-library/react'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import i18n from '../i18n'
import { renderApp } from '../test/app'

// How to get a key: choose a provider, see how to create its read-only key (in the console or with its CLI).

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

describe('GetAKey', () => {
  beforeEach(() => answerApi())
  afterEach(async () => {
    vi.unstubAllGlobals()
    await i18n.changeLanguage('en')
  })

  it('lists the providers; the ones not ready yet say "soon" and cannot be chosen', async () => {
    renderApp('/how-to-get-a-key')

    expect(await screen.findByRole('heading', { level: 1, name: 'How to get a key' })).toBeInTheDocument()
    const main = screen.getByRole('main')
    const google = await within(main).findByRole('button', { name: 'Google Cloud' })
    expect(google).toHaveAttribute('aria-pressed', 'true')
    for (const name of ['Cloudflare', 'Neon']) {
      expect(within(main).getByRole('button', { name: `${name} soon` })).toBeDisabled()
    }
  })

  it('the chosen provider shows its console steps and its CLI commands, each explained', async () => {
    renderApp('/how-to-get-a-key')

    const main = await screen.findByRole('main')
    await within(main).findByRole('button', { name: 'Google Cloud' })

    const consoleSteps = within(main).getByRole('list', { name: 'In the Google Cloud console' })
    expect(within(consoleSteps).getAllByRole('listitem')).toHaveLength(5)
    expect(within(consoleSteps).getByRole('link', { name: 'Open the Cloud Billing API' })).toBeInTheDocument()
    // there is nowhere to send the key on this page: the last step says where it goes
    expect(within(consoleSteps).getAllByRole('listitem')[4]).toHaveTextContent("Keep the file: you send it in the project's window")

    const cli = within(main).getByRole('list', { name: 'With gcloud' })
    expect(within(cli).getAllByRole('listitem')).toHaveLength(4)
    expect(within(cli).getByText(/cloudbilling.googleapis.com/)).toBeInTheDocument()
    expect(within(cli).getByText(/cloudscheduler.viewer browser/)).toBeInTheDocument()
    expect(within(cli).getByText('Gives the account only the four read roles.')).toBeInTheDocument()
    // the key itself is sent in the project's window, not here
    expect(within(main).queryByRole('button', { name: 'Check key' })).not.toBeInTheDocument()
  })

  it('in Portuguese', async () => {
    vi.unstubAllGlobals()
    answerApi('pt-BR')
    await i18n.changeLanguage('pt-BR')
    renderApp('/how-to-get-a-key')

    expect(await screen.findByRole('heading', { level: 1, name: 'Como pegar a chave' })).toBeInTheDocument()
    expect(await screen.findByRole('button', { name: 'Neon em breve' })).toBeDisabled()
    expect(screen.getByRole('list', { name: 'Pelo gcloud' })).toBeInTheDocument()
  })
})
