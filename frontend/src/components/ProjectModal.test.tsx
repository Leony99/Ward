import { render, screen, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { describe, expect, it, vi } from 'vitest'
import { ApiError } from '../api/client'
import type { KeyCheck, ProjectRequest, ProviderInfo } from '../api/types'
import i18n from '../i18n'
import { info, shop, project, provider } from '../test/data'
import { ProjectModal } from './ProjectModal'

// Create and edit a project: name, description, the connected providers (in the order of the boxes) and the schedule.

const AVAILABLE: ProviderInfo[] = [
  info('cloudflare', 'Cloudflare', 'STATUS_PAGE'),
  info('google-cloud', 'Google Cloud', 'READ_ONLY_KEY'),
  info('neon', 'Neon', 'STATUS_PAGE'),
]

// Cloudflare as Ward offers it: a token that reaches the whole account, so the project's resources are ticked
const WITH_CLOUDFLARE: ProviderInfo[] = [
  info('cloudflare', 'Cloudflare', 'READ_ONLY_KEY', true),
  info('google-cloud', 'Google Cloud', 'READ_ONLY_KEY'),
]

// Neon as Ward offers it: a direct connection to the database, with a user that can only read
const WITH_NEON: ProviderInfo[] = [info('neon', 'Neon', 'DIRECT')]

const NEON = 'postgresql://ward_reader:pw@ep-cool-1.sa-east-1.aws.neon.tech/neondb'

const CLOUDFLARE_ACCEPTED: KeyCheck = {
  account: 'Shop · ward-reader',
  problems: [],
  resources: { workers: ['shop-loja', 'blog'], r2: ['fotos'] },
}

const ACCEPTED: KeyCheck = { account: 'shop-prod · ward-reader@shop-prod.iam.gserviceaccount.com', problems: [], resources: {} }

function renderModal(props: Partial<Parameters<typeof ProjectModal>[0]> = {}) {
  const onSave = vi.fn<(request: ProjectRequest) => Promise<void>>().mockResolvedValue()
  const onCheckKey = vi.fn<(provider: string, credentials: string) => Promise<KeyCheck>>().mockResolvedValue(ACCEPTED)
  const onClose = vi.fn()
  render(<ProjectModal available={AVAILABLE} onSave={onSave} onCheckKey={onCheckKey} onClose={onClose} {...props} />)
  return {
    onSave: (props.onSave as typeof onSave) ?? onSave,
    onCheckKey: (props.onCheckKey as typeof onCheckKey) ?? onCheckKey,
    onClose,
  }
}

const plain = (...keys: string[]) => keys.map((provider) => ({ provider, credentials: null, resources: null }))

const connected = () => screen.getByRole('list', { name: 'Connected providers' })

const BROWSER_ZONE = Intl.DateTimeFormat().resolvedOptions().timeZone

describe('ProjectModal', () => {
  it('create sends the providers in the order they were added', async () => {
    const user = userEvent.setup()
    const { onSave, onClose } = renderModal()

    expect(screen.getByRole('dialog', { name: 'New project' })).toBeInTheDocument()
    await user.type(screen.getByLabelText('Project name'), 'Shop')
    await user.type(screen.getByLabelText('Description'), 'Clothing store')
    await user.click(screen.getByRole('button', { name: '+ Provider' }))
    await user.click(screen.getByRole('menuitem', { name: 'Neon' }))
    await user.click(screen.getByRole('button', { name: '+ Provider' }))
    await user.click(screen.getByRole('menuitem', { name: 'Cloudflare' }))
    await user.click(screen.getByRole('button', { name: 'Create project' }))

    expect(onSave).toHaveBeenCalledWith({
      name: 'Shop',
      description: 'Clothing store',
      providers: plain('neon', 'cloudflare'),
      // a new project: every hour, in the browser's time zone
      schedule: { type: 'INTERVAL', intervalMinutes: 60, dailyTimes: [], timeZone: BROWSER_ZONE },
    })
    expect(onClose).toHaveBeenCalled()
  })

  it('edit starts with the connected providers, in order', async () => {
    const user = userEvent.setup()
    const { onSave } = renderModal({ project: shop() })

    expect(within(connected()).getAllByRole('listitem').map((li) => li.textContent)).toEqual([
      expect.stringContaining('Cloudflare'),
      expect.stringContaining('Google Cloud'),
      expect.stringContaining('Neon'),
    ])
    await user.click(screen.getByRole('button', { name: 'Save' }))

    expect(onSave.mock.calls[0][0].providers).toEqual(plain('cloudflare', 'google-cloud', 'neon'))
  })

  it('↑ and ↓ change the order, × removes', async () => {
    const user = userEvent.setup()
    const { onSave } = renderModal({ project: shop() })

    await user.click(screen.getByRole('button', { name: 'Move Google Cloud up' }))
    await user.click(screen.getByRole('button', { name: 'Remove Neon' }))
    await user.click(screen.getByRole('button', { name: 'Save' }))

    expect(onSave.mock.calls[0][0].providers).toEqual(plain('google-cloud', 'cloudflare'))
  })

  it('+ Provider only offers the ones not connected yet, and turns off when all are', async () => {
    const user = userEvent.setup()
    renderModal({ project: project('Shop', [provider('Google Cloud', [], { provider: 'google-cloud' })]) })

    await user.click(screen.getByRole('button', { name: '+ Provider' }))
    expect(screen.getAllByRole('menuitem').map((m) => m.textContent)).toEqual(['Cloudflare', 'Neon'])
    await user.click(screen.getByRole('menuitem', { name: 'Cloudflare' }))
    await user.click(screen.getByRole('button', { name: '+ Provider' }))
    await user.click(screen.getByRole('menuitem', { name: 'Neon' }))

    expect(screen.getByRole('button', { name: '+ Provider' })).toBeDisabled()
  })

  it('without providers available it says they arrive soon', () => {
    renderModal({ available: [] })

    expect(screen.getByText('Providers arrive soon — Google Cloud is the first.')).toBeInTheDocument()
    expect(screen.queryByRole('button', { name: '+ Provider' })).not.toBeInTheDocument()
  })

  it('a connected provider Ward no longer offers still shows, and can be removed', async () => {
    const user = userEvent.setup()
    const old = project('Shop', [provider('Ghost', [], { provider: 'ghost' })])
    const { onSave } = renderModal({ project: old })

    expect(within(connected()).getByText('Ghost')).toBeInTheDocument()
    await user.click(screen.getByRole('button', { name: 'Remove Ghost' }))
    await user.click(screen.getByRole('button', { name: 'Save' }))

    expect(onSave.mock.calls[0][0].providers).toEqual([])
  })

  // ------------------------------------------------------------------ a provider that needs a key (Google Cloud)

  async function openGuide(user: ReturnType<typeof userEvent.setup>) {
    await user.click(screen.getByRole('button', { name: '+ Provider' }))
    await user.click(screen.getByRole('menuitem', { name: 'Google Cloud' }))
  }

  it('choosing Google Cloud opens the guide instead of adding it', async () => {
    const user = userEvent.setup()
    renderModal()

    await openGuide(user)

    const guide = screen.getByRole('region', { name: 'Connect Google Cloud' })
    expect(within(within(guide).getByRole('list', { name: 'In the Google Cloud console' })).getAllByRole('listitem')).toHaveLength(5)
    expect(within(guide).getByText(/only these roles: Cloud Asset Viewer and Browser/)).toBeInTheDocument()
    expect(within(guide).getByText('Not Admin, Developer or Editor')).toBeInTheDocument()
    expect(within(guide).getByRole('link', { name: 'Open the Cloud Asset API' })).toBeInTheDocument()
    expect(within(guide).getByRole('link', { name: 'Open the Cloud Resource Manager API' })).toHaveAttribute(
      'href',
      'https://console.cloud.google.com/apis/library/cloudresourcemanager.googleapis.com',
    )
    expect(within(guide).getByRole('link', { name: 'Open the Cloud Billing API' })).toHaveAttribute(
      'href',
      'https://console.cloud.google.com/apis/library/cloudbilling.googleapis.com',
    )
    expect(within(guide).getByText(/cloudasset.googleapis.com cloudresourcemanager.googleapis.com cloudbilling.googleapis.com/)).toBeInTheDocument()
    expect(within(guide).getByText(/for role in cloudasset.viewer browser/)).toBeInTheDocument()
    expect(within(guide).getByText(/gcloud iam service-accounts keys create/)).toBeInTheDocument()
    expect(within(guide).getByText(/new organizations block key creation by default/)).toBeInTheDocument()
    expect(screen.queryByRole('list', { name: 'Connected providers' })).not.toBeInTheDocument()
  })

  it('a refused key shows why, translated, and cannot be connected', async () => {
    const user = userEvent.setup()
    const onCheckKey = vi.fn().mockResolvedValue({
      account: null,
      problems: [
        { code: 'key.missing', args: ['resourcemanager.projects.get', 'Browser'] },
        { code: 'key.too-much', args: ['run.services.delete'] },
      ],
    })
    renderModal({ onCheckKey })
    await openGuide(user)

    await user.type(screen.getByLabelText('Or paste the key'), 'bad key')
    await user.click(screen.getByRole('button', { name: 'Check key' }))

    expect(onCheckKey).toHaveBeenCalledWith('google-cloud', 'bad key')
    const problems = await screen.findByRole('alert')
    expect(problems).toHaveTextContent('the key lacks resourcemanager.projects.get: give the account the role Browser')
    expect(problems).toHaveTextContent('the key can do more than read (run.services.delete)')
    expect(screen.queryByRole('button', { name: 'Connect' })).not.toBeInTheDocument()
  })

  it('an accepted key shows its account; Connect adds the provider and saving sends the key', async () => {
    const user = userEvent.setup()
    const { onSave } = renderModal()
    await user.type(screen.getByLabelText('Project name'), 'Shop')
    await openGuide(user)

    await user.type(screen.getByLabelText('Or paste the key'), 'good key')
    await user.click(screen.getByRole('button', { name: 'Check key' }))
    expect(await screen.findByText(`Key accepted: ${ACCEPTED.account}`)).toBeInTheDocument()
    await user.click(screen.getByRole('button', { name: 'Connect' }))

    expect(within(screen.getByRole('list', { name: 'Connected providers' })).getByText(ACCEPTED.account!)).toBeInTheDocument()
    await user.click(screen.getByRole('button', { name: 'Create project' }))
    expect(onSave.mock.calls[0][0].providers).toEqual([{ provider: 'google-cloud', credentials: 'good key', resources: null }])
  })

  it('the key can also come from the downloaded file', async () => {
    const user = userEvent.setup()
    const { onCheckKey } = renderModal()
    await openGuide(user)

    const file = new File(['{"type":"service_account"}'], 'ward-key.json', { type: 'application/json' })
    await user.upload(screen.getByLabelText('Key file (JSON)'), file)
    await user.click(screen.getByRole('button', { name: 'Check key' }))

    expect(onCheckKey).toHaveBeenCalledWith('google-cloud', '{"type":"service_account"}')
  })

  it('editing keeps the stored key when it is not replaced', async () => {
    const user = userEvent.setup()
    const connected = project('Shop', [
      provider('Google Cloud', [], { provider: 'google-cloud', account: 'shop-prod · old@x' }),
    ])
    const { onSave } = renderModal({ project: connected })

    expect(screen.getByText('shop-prod · old@x')).toBeInTheDocument()
    await user.click(screen.getByRole('button', { name: 'Save' }))
    expect(onSave.mock.calls[0][0].providers).toEqual([{ provider: 'google-cloud', credentials: null, resources: null }])
  })

  it('Replace key sends the new key, checked', async () => {
    const user = userEvent.setup()
    const connected = project('Shop', [
      provider('Google Cloud', [], { provider: 'google-cloud', account: 'shop-prod · old@x' }),
    ])
    const { onSave } = renderModal({ project: connected })

    await user.click(screen.getByRole('button', { name: 'Replace key for Google Cloud' }))
    await user.type(screen.getByLabelText('Or paste the key'), 'new key')
    await user.click(screen.getByRole('button', { name: 'Check key' }))
    await user.click(await screen.findByRole('button', { name: 'Use this key' }))
    await user.click(screen.getByRole('button', { name: 'Save' }))

    expect(onSave.mock.calls[0][0].providers).toEqual([{ provider: 'google-cloud', credentials: 'new key', resources: null }])
    expect(screen.queryByText('shop-prod · old@x')).not.toBeInTheDocument()
  })

  it('Cloudflare: after the token is checked, the account resources are ticked; Connect needs one, and saving sends them', async () => {
    const user = userEvent.setup()
    const onCheckKey = vi.fn<(provider: string, credentials: string) => Promise<KeyCheck>>().mockResolvedValue(CLOUDFLARE_ACCEPTED)
    const { onSave } = renderModal({ available: WITH_CLOUDFLARE, onCheckKey })

    await user.type(screen.getByLabelText('Project name'), 'Shop')
    await user.click(screen.getByRole('button', { name: '+ Provider' }))
    await user.click(screen.getByRole('menuitem', { name: 'Cloudflare' }))
    const guide = screen.getByRole('region', { name: 'Connect Cloudflare' })
    expect(within(guide).getByRole('list', { name: 'In the Cloudflare dashboard' })).toBeInTheDocument()
    expect(within(guide).queryByText(/gcloud/)).not.toBeInTheDocument()
    await user.type(within(guide).getByLabelText('Or paste the key'), 'cf-token')
    await user.click(within(guide).getByRole('button', { name: 'Check key' }))

    const choice = within(guide).getByRole('group', { name: 'Which resources does this project use?' })
    const connect = within(guide).getByRole('button', { name: 'Connect' })
    expect(connect).toBeDisabled()
    expect(within(guide).getByText('Tick at least one.')).toBeInTheDocument()
    expect(within(choice).getByRole('checkbox', { name: 'blog' })).not.toBeChecked()
    await user.click(within(choice).getByRole('checkbox', { name: 'shop-loja' }))
    await user.click(connect)

    expect(within(connected()).getByText('Cloudflare')).toBeInTheDocument()
    expect(within(connected()).getByText('Cloudflare Workers: shop-loja')).toBeInTheDocument()
    await user.click(screen.getByRole('button', { name: 'Create project' }))
    expect(onSave.mock.calls[0][0].providers).toEqual([
      { provider: 'cloudflare', credentials: 'cf-token', resources: { workers: ['shop-loja'] } },
    ])
  })

  it('Cloudflare: editing shows the saved choice ticked, loaded with the stored token, and can change it', async () => {
    const user = userEvent.setup()
    const saved = project('Shop', [
      provider('Cloudflare', [], { provider: 'cloudflare', account: 'Shop · ward-reader', resources: { workers: ['shop-loja'] } }),
    ])
    const onLoadResources = vi.fn().mockResolvedValue({ workers: ['shop-loja', 'blog'] })
    const { onSave } = renderModal({ project: saved, available: WITH_CLOUDFLARE, onLoadResources })

    await user.click(screen.getByRole('button', { name: 'Resources of Cloudflare' }))
    expect(onLoadResources).toHaveBeenCalledWith('cloudflare')
    const choice = await screen.findByRole('group', { name: 'Which resources does this project use?' })
    expect(within(choice).getByRole('checkbox', { name: 'shop-loja' })).toBeChecked()
    await user.click(within(choice).getByRole('checkbox', { name: 'blog' }))
    await user.click(screen.getByRole('button', { name: 'Use these' }))
    await user.click(screen.getByRole('button', { name: 'Save' }))

    expect(onSave.mock.calls[0][0].providers).toEqual([
      { provider: 'cloudflare', credentials: null, resources: { workers: ['shop-loja', 'blog'] } },
    ])
  })

  it('Neon: the guide asks for a connection string, shows the SQL and no file, and saving sends the string', async () => {
    const user = userEvent.setup()
    const onCheckKey = vi
      .fn<(provider: string, credentials: string) => Promise<KeyCheck>>()
      .mockResolvedValue({ account: 'neondb · ward_reader · sa-east-1', problems: [], resources: {} })
    const { onSave } = renderModal({ available: WITH_NEON, onCheckKey })

    await user.type(screen.getByLabelText('Project name'), 'Shop')
    await user.click(screen.getByRole('button', { name: '+ Provider' }))
    await user.click(screen.getByRole('menuitem', { name: 'Neon' }))
    const guide = screen.getByRole('region', { name: 'Connect Neon' })
    const steps = within(guide).getByRole('list', { name: 'In the Neon console' })
    expect(within(steps).getByText(/CREATE ROLE ward_reader/)).toBeInTheDocument()
    expect(within(guide).queryByLabelText('Key file (JSON)')).not.toBeInTheDocument()
    expect(within(guide).queryByText(/gcloud/)).not.toBeInTheDocument()

    await user.type(within(guide).getByLabelText('Paste the connection string'), NEON)
    await user.click(within(guide).getByRole('button', { name: 'Check connection' }))
    expect(onCheckKey).toHaveBeenCalledWith('neon', NEON)
    expect(within(guide).getByText('Connection accepted: neondb · ward_reader · sa-east-1')).toBeInTheDocument()
    expect(within(guide).queryByRole('group', { name: 'Which resources does this project use?' })).not.toBeInTheDocument()
    await user.click(within(guide).getByRole('button', { name: 'Connect' }))
    await user.click(screen.getByRole('button', { name: 'Create project' }))

    expect(onSave.mock.calls[0][0].providers).toEqual([{ provider: 'neon', credentials: NEON, resources: null }])
  })

  it('is wide, and its panels can shrink, so a long account never makes it scroll sideways', () => {
    renderModal({ project: shop() })

    // a fieldset is as wide as its widest content unless told otherwise; min-w-0 lets the long account truncate
    expect(screen.getByRole('group', { name: 'Providers' })).toHaveClass('min-w-0')
    expect(screen.getByRole('dialog')).toHaveClass('max-w-[760px]')
  })

  it('a 400 from the backend shows in the modal, which stays open', async () => {
    const user = userEvent.setup()
    const onSave = vi.fn().mockRejectedValue(new ApiError(400, 'Unknown provider: nope.'))
    const { onClose } = renderModal({ project: shop(), onSave })

    await user.click(screen.getByRole('button', { name: 'Save' }))

    expect(await screen.findByRole('alert')).toHaveTextContent('Unknown provider: nope.')
    expect(onClose).not.toHaveBeenCalled()
  })

  it('an empty name does not send', async () => {
    const user = userEvent.setup()
    const { onSave } = renderModal()

    await user.click(screen.getByRole('button', { name: 'Create project' }))

    expect(onSave).not.toHaveBeenCalled()
  })

  it('Esc closes', async () => {
    const user = userEvent.setup()
    const { onClose } = renderModal()

    await user.keyboard('{Escape}')

    expect(onClose).toHaveBeenCalled()
  })

  it('Cancel closes without saving', async () => {
    const user = userEvent.setup()
    const { onSave, onClose } = renderModal({ project: shop() })

    await user.click(screen.getByRole('button', { name: 'Cancel' }))

    expect(onClose).toHaveBeenCalled()
    expect(onSave).not.toHaveBeenCalled()
  })

  it('in Portuguese', async () => {
    await i18n.changeLanguage('pt-BR')
    renderModal({ project: shop() })

    expect(screen.getByRole('dialog', { name: 'Editar projeto' })).toBeInTheDocument()
    expect(screen.getByRole('button', { name: '+ Provedor' })).toBeInTheDocument()
    expect(screen.getByRole('button', { name: 'Remover Neon' })).toBeInTheDocument()
    expect(screen.getByRole('list', { name: 'Provedores conectados' })).toBeInTheDocument()
  })

  it('edit keeps the schedule and refreshes the time zone from the browser', async () => {
    const user = userEvent.setup()
    const project = {
      ...shop(),
      schedule: { type: 'DAILY' as const, intervalMinutes: null, dailyTimes: ['06:00', '18:00'], timeZone: 'Asia/Tokyo' },
    }
    const { onSave } = renderModal({ project })

    expect(screen.getByRole('radio', { name: 'Every day at' })).toBeChecked()
    await user.click(screen.getByRole('button', { name: 'Save' }))

    expect(onSave.mock.calls[0][0].schedule).toEqual({
      type: 'DAILY',
      intervalMinutes: null,
      dailyTimes: ['06:00', '18:00'],
      timeZone: BROWSER_ZONE,
    })
  })

  it('choosing a daily time sends it', async () => {
    const user = userEvent.setup()
    const { onSave } = renderModal({ project: shop() })

    await user.click(screen.getByRole('radio', { name: 'Every day at' }))
    await user.click(screen.getByRole('button', { name: 'Save' }))

    expect(onSave.mock.calls[0][0].schedule).toMatchObject({ type: 'DAILY', dailyTimes: ['06:00'] })
  })
})
