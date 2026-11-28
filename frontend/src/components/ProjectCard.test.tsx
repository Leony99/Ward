import { render, screen, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { describe, expect, it, vi } from 'vitest'
import i18n from '../i18n'
import { shop, product, project, provider } from '../test/data'
import { ProjectCard } from './ProjectCard'

// A project's card: one box per connected provider, with its status; only the products with a problem show, and
// opening the box shows their warnings.
const now = new Date('2026-11-19T13:00:00Z')

// opens a box (closed by default: only the names of the products with a problem show)
async function openBox(name: string) {
  await userEvent.click(screen.getByRole('button', { name: `Show the warnings of ${name}` }))
}

function renderCard(p = shop(), check: { checking?: boolean; checkError?: string } = {}) {
  const actions = { onEdit: vi.fn(), onNotifications: vi.fn(), onDelete: vi.fn(), onCheck: vi.fn() }
  const r = render(<ProjectCard project={p} now={now} checking={check.checking ?? false} checkError={check.checkError} {...actions} />)
  return { ...r, actions }
}

describe('ProjectCard', () => {
  it('the check button runs the check', async () => {
    const { actions } = renderCard()

    await userEvent.click(screen.getByRole('button', { name: 'Check Shop now' }))

    expect(actions.onCheck).toHaveBeenCalledOnce()
  })

  it('while checking, the button is disabled and says so', () => {
    renderCard(shop(), { checking: true })

    const button = screen.getByRole('button', { name: 'Checking Shop…' })
    expect(button).toBeDisabled()
    expect(button).toHaveAttribute('aria-busy', 'true')
  })

  it('a project without providers has no check button and nothing to check', () => {
    renderCard(project('Docs', []))

    expect(screen.queryByRole('button', { name: /check docs now/i })).not.toBeInTheDocument()
    // in the badge and in the footer
    expect(screen.getAllByText('nothing to check')).toHaveLength(2)
  })

  it('a failed check shows its message on the card', () => {
    renderCard(shop(), { checkError: 'Another check is still running.' })

    expect(screen.getByRole('alert')).toHaveTextContent('Another check is still running.')
  })

  it('shows the name, the description and the summary', () => {
    renderCard()

    const card = screen.getByRole('article', { name: 'Shop' })
    expect(within(card).getByText('Clothing store')).toBeInTheDocument()
    expect(within(card).getByText('1 down')).toBeInTheDocument()
  })

  it('a card with a product down is marked', () => {
    renderCard()

    expect(screen.getByRole('article', { name: 'Shop' })).toHaveAttribute('data-has-down', 'true')
  })

  it('one box per provider, in order, with only the provider name and its status', () => {
    renderCard()

    const boxes = screen.getAllByRole('region')
    expect(boxes.map((b) => b.getAttribute('aria-label'))).toEqual(['Cloudflare', 'Google Cloud', 'Neon'])
    expect(within(boxes[1]).queryByText('3')).not.toBeInTheDocument()
  })

  it('a box starts closed: only the names of the products with a problem, in their colour', () => {
    renderCard()

    const google = screen.getByRole('region', { name: 'Google Cloud' })
    const problems = within(google).getByRole('list', { name: 'Problems in Google Cloud' })
    expect(within(problems).getByText('Google Cloud Run')).toHaveAttribute('data-problem', 'DOWN')
    expect(within(google).queryByText('Cloud Scheduler')).not.toBeInTheDocument()
    expect(within(screen.getByRole('region', { name: 'Neon' })).getByText('Neon Postgres')).toHaveAttribute('data-problem', 'WARNING')
    expect(screen.queryByText('shop-api')).not.toBeInTheDocument()
    expect(screen.queryByText('slow queries')).not.toBeInTheDocument()
  })

  it('a box with a problem opens by clicking the box itself: no arrow, and it lights up under the pointer', () => {
    renderCard()

    const box = screen.getByRole('region', { name: 'Neon' })
    expect(box.querySelector('svg')).toBeNull()
    const button = within(box).getByRole('button', { name: 'Show the warnings of Neon' })
    expect(button.className).toMatch(/inset-0/)
    expect(button.className).toMatch(/hover:bg-warn\//)
  })

  it('a box all up shows only the provider and "up", with nothing to open', () => {
    renderCard(project('X', [provider('Google Cloud', [product('Google Cloud Run', 'UP'), product('Secret Manager', 'UP')])]))

    const box = screen.getByRole('region', { name: 'Google Cloud' })
    expect(within(box).queryByRole('list')).not.toBeInTheDocument()
    expect(within(box).getByText('up')).toBeInTheDocument()
    expect(within(box).queryByRole('button')).not.toBeInTheDocument()
  })

  it("opening a box shows the provider's notice (layer 1) and the resources; closing leaves only the name", async () => {
    renderCard(
      project('X', [
        provider('Cloudflare', [
          product('Cloudflare Workers', 'WARNING', {
            resources: ['shop-loja'],
            detail: { code: 'detail.provider-notice', args: ['Workers: degraded performance'] },
          }),
          product('Cloudflare R2', 'UP'),
        ]),
      ]),
    )
    const box = screen.getByRole('region', { name: 'Cloudflare' })
    expect(within(box).queryByText('Workers: degraded performance')).not.toBeInTheDocument()

    await openBox('Cloudflare')
    expect(within(box).getByRole('note', { name: 'Notice from the provider' })).toHaveTextContent('Workers: degraded performance')
    expect(within(box).getByText('shop-loja')).toBeInTheDocument()
    expect(within(box).queryByText('Cloudflare R2')).not.toBeInTheDocument()

    await userEvent.click(within(box).getByRole('button', { name: 'Hide the warnings of Cloudflare' }))
    expect(within(box).queryByText('Workers: degraded performance')).not.toBeInTheDocument()
    expect(within(box).getByText('Cloudflare Workers')).toBeInTheDocument()
  })

  it('a warning about the project (layer 2) shows under "Notice in the provider"', async () => {
    renderCard(
      project('X', [
        provider('Cloudflare', [
          product('Cloudflare Workers', 'WARNING', { detail: { code: 'detail.cloudflare-limit-close', args: ['85', '100000'] } }),
        ]),
      ]),
    )

    await openBox('Cloudflare')

    expect(screen.getByRole('note', { name: 'Notice in the provider' })).toHaveTextContent("85 % of the free plan's 100000 daily requests used")
  })

  it('a product down shows its reason when the box opens', async () => {
    renderCard(
      project('X', [
        provider('Google Cloud', [
          product('Google Cloud Run', 'DOWN', { resources: ['shop-api'], detail: { code: 'detail.http-status', args: ['503'] } }),
          product('Secret Manager', 'UP'),
        ]),
      ]),
    )

    await openBox('Google Cloud')

    const box = screen.getByRole('region', { name: 'Google Cloud' })
    expect(within(box).getByRole('note', { name: 'Down' })).toHaveTextContent('HTTP 503')
    expect(within(box).getByText('shop-api')).toBeInTheDocument()
  })

  it('a background product with a warning says it is background', async () => {
    renderCard(
      project('X', [
        provider('Google Cloud', [
          product('Cloud Logging', 'WARNING', { background: true, detail: { code: 'detail.provider-notice', args: ['slow'] } }),
        ]),
      ]),
    )

    await openBox('Google Cloud')

    expect(within(screen.getByRole('region', { name: 'Google Cloud' })).getByText('background')).toBeInTheDocument()
  })

  it('a box all up is green; one with a warning and nothing down is yellow; one with a product down is red', () => {
    renderCard(
      project('X', [
        provider('Google Cloud', [product('Google Cloud Run', 'UP'), product('Secret Manager', 'UP')]),
        provider('Cloudflare', [product('Workers', 'UP'), product('R2', 'WARNING')]),
        provider('Neon', [product('Neon', 'DOWN')]),
      ]),
    )

    const header = (name: string) =>
      within(screen.getByRole('region', { name })).getByRole('heading', { name }).parentElement
    expect(screen.getByRole('region', { name: 'Google Cloud' })).toHaveAttribute('data-tone', 'up')
    expect(header('Google Cloud')).toHaveTextContent('up')
    expect(screen.getByRole('region', { name: 'Cloudflare' })).toHaveAttribute('data-tone', 'warn')
    expect(header('Cloudflare')).toHaveTextContent('warning')
    expect(screen.getByRole('region', { name: 'Neon' })).toHaveAttribute('data-tone', 'down')
    expect(header('Neon')).toHaveTextContent('down')
  })

  it('a box not read yet says checking; one read without products says so', () => {
    renderCard(
      project('X', [
        provider('Google Cloud', [], { inspectedAt: null }),
        provider('Neon', []),
      ]),
    )

    expect(within(screen.getByRole('region', { name: 'Google Cloud' })).getByText('checking…')).toBeInTheDocument()
    expect(within(screen.getByRole('region', { name: 'Neon' })).getByText('no products found')).toBeInTheDocument()
  })

  it('a box that could not be read is marked, with the reason, and counts as down', () => {
    renderCard(
      project('X', [
        provider('Google Cloud', [product('Google Cloud Run', 'UP')], {
          unreachable: true,
          error: { code: 'detail.provider-error', args: ['permission denied'] },
        }),
      ]),
    )

    const box = screen.getByRole('region', { name: 'Google Cloud' })
    expect(box).toHaveAttribute('data-unreachable', 'true')
    expect(within(box).getByText('no access')).toBeInTheDocument()
    expect(within(box).getByText('could not read the provider: permission denied')).toBeInTheDocument()
    expect(screen.getByText('1 down')).toBeInTheDocument()
  })

  it('the menu calls edit, notifications and delete', async () => {
    const user = userEvent.setup()
    const { actions } = renderCard()

    await user.click(screen.getByRole('button', { name: 'Options for Shop' }))
    await user.click(screen.getByRole('menuitem', { name: 'Edit' }))
    expect(actions.onEdit).toHaveBeenCalledOnce()

    await user.click(screen.getByRole('button', { name: 'Options for Shop' }))
    await user.click(screen.getByRole('menuitem', { name: 'Notifications' }))
    expect(actions.onNotifications).toHaveBeenCalledOnce()

    await user.click(screen.getByRole('button', { name: 'Options for Shop' }))
    await user.click(screen.getByRole('menuitem', { name: 'Delete' }))
    expect(actions.onDelete).toHaveBeenCalledOnce()
  })

  it('the footer shows how many providers and products, the last and the next check', () => {
    // last 4 min ago; next at 11:00 in São Paulo (14:00Z)
    renderCard({ ...shop(), lastCheckAt: '2026-11-19T12:56:00Z', nextCheckAt: '2026-11-19T14:00:00Z' })

    expect(screen.getByText('3 providers · 5 products')).toBeInTheDocument()
    expect(screen.getByText('last check 4 min ago · next at 11:00')).toBeInTheDocument()
  })

  it('before the first check it says so, with the next one', () => {
    renderCard({ ...shop(), lastCheckAt: null, nextCheckAt: '2026-11-20T09:00:00Z' })

    expect(screen.getByText('waiting for the first check · next at Nov 20, 06:00')).toBeInTheDocument()
  })

  it('in Portuguese', async () => {
    await i18n.changeLanguage('pt-BR')
    renderCard({ ...shop(), lastCheckAt: '2026-11-19T12:59:48Z', nextCheckAt: '2026-11-20T09:00:00Z' })

    expect(screen.getByText('1 fora')).toBeInTheDocument()
    expect(screen.getAllByText('aviso').length).toBeGreaterThan(0)
    expect(screen.getByText('3 provedores · 5 produtos')).toBeInTheDocument()
    expect(screen.getByText('última checagem há 12 s · próxima em 20 nov, 06:00')).toBeInTheDocument()
  })
})
