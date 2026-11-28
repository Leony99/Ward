import { screen, waitFor, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import type { Dashboard as DashboardData, Me } from '../api/types'
import i18n from '../i18n'
import { hasPendingChoice, remember } from '../i18n/language'
import { shop, product, project, provider } from '../test/data'
import { renderApp } from '../test/app'

// The dashboard: fetches the projects and the user from the API and shows one card per project.

const CHANNELS = [
  { type: 'EMAIL', active: true, maskedTarget: 'leony@test.com', available: true },
  { type: 'DISCORD', active: false, maskedTarget: null, available: true },
  { type: 'WHATSAPP', active: false, maskedTarget: null, available: false },
]

const ME: Me = { id: '1', email: 'leony@test.com', name: 'Leony', avatarUrl: null, locale: 'en' }

// Answers like the API: GET of the dashboard and of the user; POST, PUT and DELETE are only recorded
function answerWith(dashboard: DashboardData, me: Me = ME) {
  const fakeFetch = vi.fn(async (url: string, options?: RequestInit) => {
    const method = options?.method ?? 'GET'
    if (method === 'DELETE') return new Response(null, { status: 204 })
    if (url.endsWith('/test') || url.endsWith('/check')) return new Response(null, { status: 204 })
    const body =
      url === '/api/providers'
        ? [{ key: 'google-cloud', name: 'Google Cloud' }]
        : url === '/api/me/locale'
        ? { ...me, locale: JSON.parse(options!.body as string).locale }
        : url.endsWith('/channels')
          ? CHANNELS
          : method !== 'GET'
            ? { id: 'new', name: 'x', description: null, providers: [] }
            : url === '/api/me'
              ? me
              : dashboard
    return new Response(JSON.stringify(body), { status: 200, headers: { 'Content-Type': 'application/json' } })
  })
  vi.stubGlobal('fetch', fakeFetch)
  return fakeFetch
}

function calls(fakeFetch: ReturnType<typeof answerWith>, method: string) {
  return fakeFetch.mock.calls.filter(([, options]) => (options?.method ?? 'GET') === method)
}

function localeSaves(fakeFetch: ReturnType<typeof answerWith>) {
  return calls(fakeFetch, 'PUT')
    .filter(([url]) => url === '/api/me/locale')
    .map(([, options]) => JSON.parse(options!.body as string).locale)
}

// The dashboard inside the shell (the top bar, with who is signed in and PT | EN, is part of it)
function renderDashboard() {
  return renderApp('/')
}

describe('Dashboard', () => {
  beforeEach(() => {
    vi.useFakeTimers({ shouldAdvanceTime: true, now: new Date('2026-11-19T13:00:00Z') })
  })

  afterEach(() => {
    vi.useRealTimers()
    vi.unstubAllGlobals()
  })

  it('shows one card per project and the add card', async () => {
    answerWith({
      projects: [shop(), project('Portfolio', [provider('Cloudflare', [product('Cloudflare Workers', 'UP')])])],
    })

    renderDashboard()

    expect(await screen.findByRole('article', { name: 'Shop' })).toBeInTheDocument()
    expect(screen.getByRole('article', { name: 'Portfolio' })).toBeInTheDocument()
    expect(screen.getByRole('button', { name: /add project/i })).toBeInTheDocument()
  })

  it('shows the totals, and no global "checked" line (each card has its own)', async () => {
    answerWith({
      projects: [shop(), project('Portfolio', [provider('Cloudflare', [product('Cloudflare Workers', 'UP')])])],
    })

    renderDashboard()

    const summary = await screen.findByRole('region', { name: 'Dashboard summary' })
    // by provider — Shop: Cloudflare up, Google Cloud down (Cloud Run), Neon with a warning; Portfolio: Cloudflare up
    expect(await within(summary).findByText('2 up')).toBeInTheDocument()
    expect(within(summary).getByText('1 warning')).toBeInTheDocument()
    expect(within(summary).getByText('1 down')).toBeInTheDocument()
    expect(within(summary).queryByText(/checked|waiting/)).not.toBeInTheDocument()
  })

  it('the top bar shows only the photo; clicking it opens the profile menu, with the name and Sign out', async () => {
    const user = userEvent.setup({ advanceTimers: vi.advanceTimersByTime })
    const fakeFetch = answerWith({ projects: [] })
    renderDashboard()

    const avatar = await screen.findByRole('button', { name: 'Profile of Leony' })
    expect(screen.queryByText('Leony')).not.toBeInTheDocument()
    expect(screen.queryByRole('button', { name: 'Sign out' })).not.toBeInTheDocument()
    expect(avatar).toHaveAttribute('aria-expanded', 'false')

    await user.click(avatar)
    const menu = screen.getByRole('menu', { name: 'Profile' })
    expect(within(menu).getByText('Leony')).toBeInTheDocument()

    // Escape closes it
    await user.keyboard('{Escape}')
    expect(screen.queryByRole('menu')).not.toBeInTheDocument()

    await user.click(avatar)
    await user.click(within(screen.getByRole('menu', { name: 'Profile' })).getByRole('menuitem', { name: 'Sign out' }))
    await waitFor(() => expect(calls(fakeFetch, 'POST').map(([url]) => url)).toContain('/api/logout'))
  })

  it('the profile menu can also sign out everywhere, ending the sessions on every device', async () => {
    const user = userEvent.setup({ advanceTimers: vi.advanceTimersByTime })
    const fakeFetch = answerWith({ projects: [] })
    renderDashboard()

    await user.click(await screen.findByRole('button', { name: 'Profile of Leony' }))
    await user.click(within(screen.getByRole('menu', { name: 'Profile' })).getByRole('menuitem', { name: 'Sign out everywhere' }))

    await waitFor(() =>
      expect(calls(fakeFetch, 'POST').map(([url]) => url)).toContain('/api/sessions/sign-out-everywhere'),
    )
  })

  it('the legend has the three statuses and checking', async () => {
    answerWith({ projects: [shop()] })

    renderDashboard()

    const legend = await screen.findByRole('list', { name: 'Legend' })
    expect(within(legend).getAllByRole('listitem').map((l) => l.textContent?.trim())).toEqual([
      'up',
      'warning',
      'down',
      'checking',
    ])
  })

  it('without projects shows only the add card, with an invitation', async () => {
    answerWith({ projects: [] })

    renderDashboard()

    expect(await screen.findByText(/no projects yet/i)).toBeInTheDocument()
    expect(screen.queryAllByRole('article')).toHaveLength(0)
    expect(screen.getByRole('button', { name: /add project/i })).toBeInTheDocument()
  })

  it('+ New project opens the modal, creates via POST and reloads the dashboard', async () => {
    const user = userEvent.setup({ advanceTimers: vi.advanceTimersByTime })
    const fakeFetch = answerWith({ projects: [] })
    renderDashboard()

    await user.click(await screen.findByRole('button', { name: '+ New project' }))
    await user.type(screen.getByLabelText('Project name'), 'Shop')
    await user.click(screen.getByRole('button', { name: '+ Provider' }))
    await user.click(screen.getByRole('menuitem', { name: 'Google Cloud' }))
    const getsBefore = calls(fakeFetch, 'GET').filter(([url]) => url === '/api/projects').length
    await user.click(screen.getByRole('button', { name: 'Create project' }))

    await waitFor(() => expect(screen.queryByRole('dialog')).toBeNull())
    const [url, options] = calls(fakeFetch, 'POST')[0]
    expect(url).toBe('/api/projects')
    expect(JSON.parse(options!.body as string)).toMatchObject({
      name: 'Shop',
      providers: [{ provider: 'google-cloud', credentials: null }],
    })
    await waitFor(() =>
      expect(calls(fakeFetch, 'GET').filter(([u]) => u === '/api/projects').length).toBeGreaterThan(getsBefore),
    )
  })

  it('the Add project card also opens the modal', async () => {
    const user = userEvent.setup({ advanceTimers: vi.advanceTimersByTime })
    answerWith({ projects: [] })
    renderDashboard()

    await user.click(await screen.findByRole('button', { name: /add project/i }))

    expect(screen.getByRole('dialog', { name: 'New project' })).toBeInTheDocument()
  })

  it('Edit from the menu opens the modal filled in and saves via PUT', async () => {
    const user = userEvent.setup({ advanceTimers: vi.advanceTimersByTime })
    const p = shop()
    const fakeFetch = answerWith({ projects: [p] })
    renderDashboard()

    await user.click(await screen.findByRole('button', { name: 'Options for Shop' }))
    await user.click(screen.getByRole('menuitem', { name: 'Edit' }))
    expect(screen.getByLabelText('Project name')).toHaveValue('Shop')
    await user.click(screen.getByRole('button', { name: 'Save' }))

    await waitFor(() => expect(calls(fakeFetch, 'PUT').filter(([u]) => u !== '/api/me/locale')).toHaveLength(1))
    expect(calls(fakeFetch, 'PUT').map(([u]) => u)).toContain('/api/projects/' + p.id)
  })

  it('Delete from the menu asks for confirmation and deletes via DELETE', async () => {
    const user = userEvent.setup({ advanceTimers: vi.advanceTimersByTime })
    const p = shop()
    const fakeFetch = answerWith({ projects: [p] })
    renderDashboard()

    await user.click(await screen.findByRole('button', { name: 'Options for Shop' }))
    await user.click(screen.getByRole('menuitem', { name: 'Delete' }))
    await user.type(screen.getByLabelText(/type shop to confirm/i), 'Shop')
    await user.click(screen.getByRole('button', { name: 'Delete project' }))

    await waitFor(() => expect(calls(fakeFetch, 'DELETE')).toHaveLength(1))
    expect(calls(fakeFetch, 'DELETE')[0][0]).toBe('/api/projects/' + p.id)
  })

  it('the check button runs the project via POST and reloads the dashboard', async () => {
    const user = userEvent.setup({ advanceTimers: vi.advanceTimersByTime })
    const p = shop()
    const fakeFetch = answerWith({ projects: [p] })
    renderDashboard()

    await user.click(await screen.findByRole('button', { name: 'Check Shop now' }))

    await waitFor(() => expect(calls(fakeFetch, 'POST')).toHaveLength(1))
    expect(calls(fakeFetch, 'POST')[0][0]).toBe('/api/projects/' + p.id + '/check')
    await waitFor(() => expect(calls(fakeFetch, 'GET').filter(([url]) => url === '/api/projects')).toHaveLength(2))
  })

  it('Notifications from the menu loads the channels, saves via PUT and tests via POST', async () => {
    const user = userEvent.setup({ advanceTimers: vi.advanceTimersByTime })
    const p = shop()
    const fakeFetch = answerWith({ projects: [p] })
    renderDashboard()

    await user.click(await screen.findByRole('button', { name: 'Options for Shop' }))
    await user.click(screen.getByRole('menuitem', { name: 'Notifications' }))
    expect(await screen.findByRole('switch', { name: 'E-mail' })).toBeChecked()

    await user.click(screen.getByRole('button', { name: 'Send test via E-mail' }))
    await waitFor(() =>
      expect(calls(fakeFetch, 'POST').map(([u]) => u)).toContain(`/api/projects/${p.id}/channels/EMAIL/test`),
    )

    await user.click(screen.getByRole('switch', { name: 'Discord' }))
    await user.type(screen.getByLabelText('Discord webhook'), 'https://discord.com/api/webhooks/1/abc')
    await user.click(screen.getByRole('button', { name: 'Save' }))

    await waitFor(() => expect(calls(fakeFetch, 'PUT').filter(([u]) => u !== '/api/me/locale')).toHaveLength(1))
    const [url, options] = calls(fakeFetch, 'PUT').find(([u]) => u !== '/api/me/locale')!
    expect(url).toBe(`/api/projects/${p.id}/channels`)
    expect(JSON.parse(options!.body as string)).toContainEqual({
      type: 'DISCORD',
      active: true,
      target: 'https://discord.com/api/webhooks/1/abc',
    })
    await waitFor(() => expect(screen.queryByRole('dialog')).toBeNull())
  })

  describe('language', () => {
    it('an account without a language saves the one the screen uses', async () => {
      await i18n.changeLanguage('pt-BR')
      const fakeFetch = answerWith({ projects: [] }, { ...ME, locale: null })

      renderDashboard()

      await waitFor(() => expect(localeSaves(fakeFetch)).toEqual(['pt-BR']))
      expect(await screen.findByText('Seus projetos')).toBeInTheDocument()
    })

    it('a choice made before sign-in is saved to the account', async () => {
      remember('pt-BR', true)
      await i18n.changeLanguage('pt-BR')
      const fakeFetch = answerWith({ projects: [] }, { ...ME, locale: 'en' })

      renderDashboard()

      await waitFor(() => expect(localeSaves(fakeFetch)).toEqual(['pt-BR']))
      await waitFor(() => expect(hasPendingChoice()).toBe(false))
      expect(screen.getByText('Seus projetos')).toBeInTheDocument()
    })

    it('without a choice in this browser, the screen follows the account', async () => {
      const fakeFetch = answerWith({ projects: [] }, { ...ME, locale: 'pt-BR' })

      renderDashboard()

      expect(await screen.findByText('Seus projetos')).toBeInTheDocument()
      expect(localeSaves(fakeFetch)).toEqual([])
    })

    it('the PT | EN switch on the top bar changes the screen and saves to the account', async () => {
      const user = userEvent.setup({ advanceTimers: vi.advanceTimersByTime })
      const fakeFetch = answerWith({ projects: [] })
      renderDashboard()
      expect(await screen.findByText('Your projects')).toBeInTheDocument()

      await user.click(screen.getByRole('button', { name: 'Português' }))

      expect(await screen.findByText('Seus projetos')).toBeInTheDocument()
      await waitFor(() => expect(localeSaves(fakeFetch)).toEqual(['pt-BR']))
      await waitFor(() => expect(hasPendingChoice()).toBe(false))
    })
  })
})
