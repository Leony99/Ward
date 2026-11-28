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

    // behind "See …": what Ward checks for each product
    const open = within(steps).getByText('See what Ward checks')
    expect(open.closest('details')).not.toHaveAttribute('open')
    await user.click(open)
    expect(open.closest('details')).toHaveAttribute('open')
    const table = within(steps).getByRole('table', { name: 'What Ward checks' })
    const auth = within(table).getByRole('rowheader', { name: 'Neon Auth' }).closest('tr')!
    expect(within(auth).getByText('That the neon_auth schema exists.')).toBeInTheDocument()
  })

  it('Cloudflare shows the dashboard steps, naming each Read permission, and no CLI', async () => {
    const user = userEvent.setup()
    renderApp('/how-to-get-a-key')

    const main = await screen.findByRole('main')
    await user.click(await within(main).findByRole('tab', { name: 'Cloudflare' }))

    const steps = within(main).getByRole('list', { name: 'In the Cloudflare dashboard' })
    // step 2: first, which products the project uses; step 3: the permissions, then a table product → permission
    const items = within(steps).getAllByRole('listitem').filter((li) => li.parentElement === steps)
    expect(within(items[1]).getByText('Check which products the project uses.')).toBeInTheDocument()
    expect(within(items[1]).getByText(/see which products have something in them/)).toBeInTheDocument()
    expect(within(items[2]).getByText("Add these permissions in 'Policies', all Read:")).toBeInTheDocument()
    expect(items[2]).toHaveTextContent('User policy if the token is in My Profile, Account policy if it is in Manage Account: API Tokens Read.')
    expect(items[2]).toHaveTextContent('Zone policy: Zone Read.')
    expect(items[3]).toHaveTextContent("Account policy: include this project's account. Zone policy: include its sites.")
    // the table is closed until "See which permission each product needs" is clicked
    const open = within(items[2]).getByText('See which permission each product needs')
    expect(open.closest('details')).not.toHaveAttribute('open')
    await user.click(open)
    expect(open.closest('details')).toHaveAttribute('open')
    const table = within(items[2]).getByRole('table', { name: 'Which permission each product needs' })
    const row = (product: string) => within(table).getByRole('rowheader', { name: product }).closest('tr')!
    expect(within(row('Workers')).getByText('Workers Scripts Read')).toBeInTheDocument()
    expect(within(row('Durable Objects')).getByText('Workers Scripts Read')).toBeInTheDocument()
    expect(within(row('Tunnel')).getByText('Cloudflare Tunnel Read')).toBeInTheDocument()
    expect(within(row('SSL/TLS')).getByText('SSL and Certificates Read')).toBeInTheDocument()
    expect(within(row('SSL/TLS')).getByText('Zone')).toBeInTheDocument()
    expect(within(row('R2')).getByText('Account')).toBeInTheDocument()
    expect(within(steps).getByText(/no Edit, no Write/)).toBeInTheDocument()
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
    // behind "See …": what each of the two roles is for
    await user.click(within(consoleSteps).getByText('See what each role is for'))
    const roles = within(consoleSteps).getByRole('table', { name: 'What each role is for' })
    expect(within(roles).getAllByRole('rowheader').map((h) => h.textContent)).toEqual([
      'Cloud Asset Viewerroles/cloudasset.viewer',
      'Browserroles/browser',
    ])
    expect(within(roles).getByText('Checks that billing is on.')).toBeInTheDocument()

    const cli = within(main).getByRole('list', { name: 'With gcloud' })
    expect(within(cli).getAllByRole('listitem')).toHaveLength(4)
    expect(within(cli).getByText(/cloudbilling.googleapis.com/)).toBeInTheDocument()
    expect(within(cli).getByText(/for role in cloudasset.viewer browser/)).toBeInTheDocument()
    expect(within(cli).getByText('Gives it the 2 read roles.')).toBeInTheDocument()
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
