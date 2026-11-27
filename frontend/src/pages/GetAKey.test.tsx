import { screen, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import i18n from '../i18n'
import { renderApp } from '../test/app'
import { info } from '../test/data'

// How to get a key: choose a provider, see how to create its read-only key (in the console or with its CLI).

function answerApi(locale = 'en') {
  vi.stubGlobal(
    'fetch',
    vi.fn(async (url: string) => {
      const body =
        url === '/api/me'
          ? { id: '1', email: 'leony@test.com', name: 'Leony', avatarUrl: null, locale }
          : url === '/api/providers'
            ? [
                info('cloudflare', 'Cloudflare', 'READ_ONLY_KEY', true),
                info('google-cloud', 'Google Cloud', 'READ_ONLY_KEY'),
                info('neon', 'Neon', 'DIRECT'),
              ]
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

  it('lists the providers, Neon among them, with nothing left "soon"', async () => {
    renderApp('/how-to-get-a-key')

    expect(await screen.findByRole('heading', { level: 1, name: 'How to get a key' })).toBeInTheDocument()
    const main = screen.getByRole('main')
    // the same tabs as the Providers page
    const tabs = within(await within(main).findByRole('tablist', { name: 'Providers' })).getAllByRole('tab')
    expect(tabs.map((t) => t.textContent)).toEqual(['Cloudflare', 'Google Cloud', 'Neon'])
    expect(tabs[0]).toHaveAttribute('aria-selected', 'true')
    expect(within(main).getByRole('tabpanel', { name: 'Cloudflare' })).toBeInTheDocument()
    expect(within(main).queryByRole('tab', { name: /soon/ })).not.toBeInTheDocument()
  })

  it('Neon shows the console steps with the SQL that creates the read-only user, and no CLI', async () => {
    const user = userEvent.setup()
    renderApp('/how-to-get-a-key')

    const main = await screen.findByRole('main')
    await user.click(await within(main).findByRole('tab', { name: 'Neon' }))

    const steps = within(main).getByRole('list', { name: 'In the Neon console' })
    expect(within(steps).getByText(/CREATE ROLE ward_reader WITH LOGIN PASSWORD/)).toBeInTheDocument()
    // only the user: Ward reads nothing but the connection and the catalogs every user can read
    expect(within(steps).queryByText(/GRANT/)).not.toBeInTheDocument()
    expect(within(steps).getByText(/postgresql:\/\/ward_reader:/)).toBeInTheDocument()
    expect(within(main).queryByRole('list', { name: /^With / })).not.toBeInTheDocument()
  })

  it('Cloudflare shows the dashboard steps, naming each Read permission, and no CLI', async () => {
    const user = userEvent.setup()
    renderApp('/how-to-get-a-key')

    const main = await screen.findByRole('main')
    await user.click(await within(main).findByRole('tab', { name: 'Cloudflare' }))

    const steps = within(main).getByRole('list', { name: 'In the Cloudflare dashboard' })
    // only Zone Read is required; each product's own Read permission is optional (without it, it just does not show)
    expect(within(steps).getByText(/Required: Zone Read/)).toBeInTheDocument()
    for (const permission of ['Workers Scripts Read', 'Pages Read', 'Cloudflare Tunnel Read', 'SSL and Certificates Read', 'Health Checks Read']) {
      expect(within(steps).getAllByText(new RegExp(permission)).length).toBeGreaterThan(0)
    }
    // a token made in My Profile (a user token) needs the user-level permission to read its own details
    expect(within(steps).getByText('User → API Tokens Read')).toBeInTheDocument()
    expect(within(main).queryByRole('heading', { name: /^With / })).not.toBeInTheDocument()
    expect(within(main).queryByRole('list', { name: /^With / })).not.toBeInTheDocument()
  })

  it('the chosen provider shows its console steps and its CLI commands, each explained', async () => {
    const user = userEvent.setup()
    renderApp('/how-to-get-a-key')

    const main = await screen.findByRole('main')
    await user.click(await within(main).findByRole('tab', { name: 'Google Cloud' }))

    const consoleSteps = within(main).getByRole('list', { name: 'In the Google Cloud console' })
    expect(within(consoleSteps).getAllByRole('listitem')).toHaveLength(5)
    expect(within(consoleSteps).getByRole('link', { name: 'Open the Cloud Billing API' })).toBeInTheDocument()
    // there is nowhere to send the key on this page: the last step says where it goes
    expect(within(consoleSteps).getAllByRole('listitem')[4]).toHaveTextContent("Keep the file: you send it in the project's window")

    const cli = within(main).getByRole('list', { name: 'With gcloud' })
    expect(within(cli).getAllByRole('listitem')).toHaveLength(4)
    expect(within(cli).getByText(/cloudbilling.googleapis.com/)).toBeInTheDocument()
    expect(within(cli).getByText(/for role in cloudasset.viewer browser/)).toBeInTheDocument()
    expect(within(cli).getByText('Gives the account only the two read roles.')).toBeInTheDocument()
    // the key itself is sent in the project's window, not here
    expect(within(main).queryByRole('button', { name: 'Check key' })).not.toBeInTheDocument()
  })

  it('in Portuguese', async () => {
    vi.unstubAllGlobals()
    answerApi('pt-BR')
    await i18n.changeLanguage('pt-BR')
    renderApp('/how-to-get-a-key')

    expect(await screen.findByRole('heading', { level: 1, name: 'Como pegar a chave' })).toBeInTheDocument()
    expect(await screen.findByRole('tab', { name: 'Neon' })).toBeEnabled()
    expect(screen.getByRole('list', { name: 'No painel da Cloudflare' })).toBeInTheDocument()
  })
})
