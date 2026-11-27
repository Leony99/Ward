import { screen, waitFor, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { renderApp } from '../test/app'

// The shell around the signed-in pages: the top bar and the side menu, in groups (Monitoring: Projects; How: How Ward
// works, How to get a key), which can be collapsed to its icons.

function answerApi() {
  vi.stubGlobal(
    'fetch',
    vi.fn(async (url: string) => {
      const body =
        url === '/api/me'
          ? { id: '1', email: 'leony@test.com', name: 'Leony', avatarUrl: null, locale: 'en' }
          : url === '/api/providers'
            ? [{ key: 'google-cloud', name: 'Google Cloud', needsCredentials: true }]
            : { projects: [] }
      return new Response(JSON.stringify(body), { status: 200, headers: { 'Content-Type': 'application/json' } })
    }),
  )
}

describe('Shell', () => {
  beforeEach(answerApi)
  afterEach(() => {
    vi.unstubAllGlobals()
    localStorage.clear()
  })

  it('the side menu has its pages in two groups, with the current one marked', async () => {
    renderApp('/')

    const menu = await screen.findByRole('navigation', { name: 'Menu' })
    const monitoring = within(menu).getByRole('list', { name: 'Monitoring' })
    expect(within(monitoring).getAllByRole('link').map((l) => l.textContent)).toEqual(['Projects'])
    const how = within(menu).getByRole('list', { name: 'How' })
    expect(within(how).getAllByRole('link').map((l) => l.textContent)).toEqual(['How Ward works', 'Providers', 'How to get a key'])

    const projects = within(menu).getByRole('link', { name: 'Projects' })
    expect(projects).toHaveAttribute('href', '/')
    expect(projects).toHaveAttribute('aria-current', 'page')
    expect(within(menu).getByRole('link', { name: 'How Ward works' })).toHaveAttribute('href', '/how-it-works')
    expect(within(menu).getByRole('link', { name: 'How to get a key' })).toHaveAttribute('href', '/how-to-get-a-key')
    expect(within(menu).getByRole('link', { name: 'How Ward works' })).not.toHaveAttribute('aria-current')
  })

  it('there is no top bar: the side panel has the logo, the menu, PT | EN and the profile photo', async () => {
    renderApp('/')

    const side = await screen.findByRole('complementary', { name: 'Side panel' })
    expect(within(side).getByText('Ward')).toBeInTheDocument()
    expect(within(side).getByRole('navigation', { name: 'Menu' })).toBeInTheDocument()
    expect(within(side).getByRole('group', { name: 'Language' })).toBeInTheDocument()
    expect(await within(side).findByRole('button', { name: 'Profile of Leony' })).toBeInTheDocument()
    expect(screen.queryByRole('banner')).not.toBeInTheDocument()
  })

  it('the menu goes to the other pages, keeping the side panel', async () => {
    const user = userEvent.setup()
    const { router } = renderApp('/')

    const menu = await screen.findByRole('navigation', { name: 'Menu' })
    await user.click(within(menu).getByRole('link', { name: 'How Ward works' }))
    expect(await screen.findByRole('heading', { level: 1, name: 'How Ward works' })).toBeInTheDocument()
    expect(router.state.location.pathname).toBe('/how-it-works')

    await user.click(within(menu).getByRole('link', { name: 'How to get a key' }))
    expect(await screen.findByRole('heading', { level: 1, name: 'How to get a key' })).toBeInTheDocument()
    expect(router.state.location.pathname).toBe('/how-to-get-a-key')
    expect(within(menu).getByRole('link', { name: 'How to get a key' })).toHaveAttribute('aria-current', 'page')
    expect(screen.getByRole('button', { name: 'Profile of Leony' })).toBeInTheDocument()
  })

  it('the menu collapses to its icons and expands again, and remembers it', async () => {
    const user = userEvent.setup()
    const { unmount } = renderApp('/')

    const collapse = await screen.findByRole('button', { name: 'Collapse the menu' })
    expect(collapse).toHaveAttribute('aria-expanded', 'true')
    await user.click(collapse)

    const expand = screen.getByRole('button', { name: 'Expand the menu' })
    expect(expand).toHaveAttribute('aria-expanded', 'false')
    // the pages are still there, named (the name shows on hover)
    const menu = screen.getByRole('navigation', { name: 'Menu' })
    const key = within(menu).getByRole('link', { name: 'How to get a key' })
    expect(key).toHaveAttribute('title', 'How to get a key')

    // next time the menu opens collapsed
    unmount()
    renderApp('/')
    await user.click(await screen.findByRole('button', { name: 'Expand the menu' }))
    expect(screen.getByRole('button', { name: 'Collapse the menu' })).toBeInTheDocument()
  })

  it('on a phone, the menu button opens and closes the menu', async () => {
    const user = userEvent.setup()
    renderApp('/')

    const button = await screen.findByRole('button', { name: 'Open the menu' })
    expect(button).toHaveAttribute('aria-expanded', 'false')

    await user.click(button)
    expect(button).toHaveAttribute('aria-expanded', 'true')
    const drawer = screen.getByRole('dialog', { name: 'Menu' })

    // choosing a page closes it (after its exit animation)
    await user.click(within(drawer).getByRole('link', { name: 'How Ward works' }))
    await waitFor(() => expect(screen.queryByRole('dialog', { name: 'Menu' })).not.toBeInTheDocument())
    expect(button).toHaveAttribute('aria-expanded', 'false')
  })
})
