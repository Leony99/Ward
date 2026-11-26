import { render, screen, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { describe, expect, it, vi } from 'vitest'
import i18n from '../i18n'
import { pack, product, project, provider } from '../test/data'
import { ProjectCard } from './ProjectCard'

// A project's card: one box per connected provider, one row per product, each with its status.
const now = new Date('2026-11-19T13:00:00Z')

function renderCard(p = pack(), check: { checking?: boolean; checkError?: string } = {}) {
  const actions = { onEdit: vi.fn(), onNotifications: vi.fn(), onDelete: vi.fn(), onCheck: vi.fn() }
  const r = render(<ProjectCard project={p} now={now} checking={check.checking ?? false} checkError={check.checkError} {...actions} />)
  return { ...r, actions }
}

describe('ProjectCard', () => {
  it('the check button runs the check', async () => {
    const { actions } = renderCard()

    await userEvent.click(screen.getByRole('button', { name: 'Check Pack now' }))

    expect(actions.onCheck).toHaveBeenCalledOnce()
  })

  it('while checking, the button is disabled and says so', () => {
    renderCard(pack(), { checking: true })

    const button = screen.getByRole('button', { name: 'Checking Pack…' })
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
    renderCard(pack(), { checkError: 'Another check is still running.' })

    expect(screen.getByRole('alert')).toHaveTextContent('Another check is still running.')
  })

  it('shows the name, the description and the summary', () => {
    renderCard()

    const card = screen.getByRole('article', { name: 'Pack' })
    expect(within(card).getByText('Clothing store')).toBeInTheDocument()
    expect(within(card).getByText('1 down')).toBeInTheDocument()
  })

  it('a card with a product down is marked', () => {
    renderCard()

    expect(screen.getByRole('article', { name: 'Pack' })).toHaveAttribute('data-has-down', 'true')
  })

  it('one box per provider, in order, with the provider name and how many products', () => {
    renderCard()

    const boxes = screen.getAllByRole('region')
    expect(boxes.map((b) => b.getAttribute('aria-label'))).toEqual(['Cloudflare', 'Google Cloud', 'Neon'])
    expect(within(boxes[1]).getByText('3')).toBeInTheDocument()
  })

  it('one row per product, with its status and only the product name', () => {
    const { container } = renderCard()

    const rows = container.querySelectorAll('[data-status]')
    expect([...rows].map((r) => r.getAttribute('data-status'))).toEqual(['UP', 'DOWN', 'UP', 'SLEEPING'])
    expect(screen.getByText('Google Cloud Run')).toBeInTheDocument()
    expect(screen.queryByText('pack-api')).not.toBeInTheDocument()
  })

  it('the number of resources shows next to the name only when there are several', () => {
    renderCard()

    const scheduler = screen.getByRole('button', { name: /Cloud Scheduler/ })
    expect(within(scheduler).getByText('2')).toBeInTheDocument()
    expect(within(screen.getByRole('button', { name: /Google Cloud Run/ })).queryByText('1')).not.toBeInTheDocument()
  })

  it('clicking a row shows the names of its resources, and clicking again hides them', async () => {
    const user = userEvent.setup()
    renderCard()
    const scheduler = screen.getByRole('button', { name: /Cloud Scheduler/ })

    await user.click(scheduler)
    expect(scheduler).toHaveAttribute('aria-expanded', 'true')
    expect(screen.getByText('keep-alive')).toBeInTheDocument()
    expect(screen.getByText('cleanup')).toBeInTheDocument()

    await user.click(scheduler)
    expect(screen.queryByText('keep-alive')).not.toBeInTheDocument()
  })

  it('the detail on the right of each row', () => {
    renderCard()

    expect(screen.getByText('HTTP 503')).toBeInTheDocument()
    expect(screen.getByText('sleeping')).toBeInTheDocument()
  })

  it('a row up shows the status, with the detail only on hover', () => {
    renderCard(project('X', [provider('Google Cloud', [product('Google Cloud Run', 'UP', { detail: { code: 'detail.http-status', args: ['200'] } })])]))

    const status = within(screen.getByRole('list', { name: 'Products of Google Cloud' })).getByText('up')
    expect(status).toHaveAttribute('title', 'HTTP 200')
    expect(screen.queryByText('HTTP 200')).not.toBeInTheDocument()
  })

  it('products without a status are folded into one line at the end of the box, which opens them', async () => {
    const user = userEvent.setup()
    renderCard(
      project('X', [
        provider('Google Cloud', [
          product('Google Cloud Run', 'UP'),
          product('Cloud Storage', 'PRESENT', { resources: ['fotos', 'sources', 'uploads'] }),
          product('Secret Manager', 'PRESENT'),
        ]),
      ]),
    )
    const box = screen.getByRole('region', { name: 'Google Cloud' })
    const others = within(box).getByRole('button', { name: '+ 2 more: Cloud Storage, Secret Manager' })

    expect(others).toHaveAttribute('aria-expanded', 'false')
    expect(within(box).queryByText('exists')).not.toBeInTheDocument()
    // the box still counts every product
    expect(within(box).getByText('3')).toBeInTheDocument()

    await user.click(others)
    expect(others).toHaveAttribute('aria-expanded', 'true')
    const opened = within(box).getByRole('list', { name: 'Other products of Google Cloud' })
    expect(within(opened).getAllByText('exists')).toHaveLength(2)
    await user.click(within(opened).getByRole('button', { name: /Cloud Storage/ }))
    expect(within(opened).getByText('fotos')).toBeInTheDocument()

    await user.click(others)
    expect(within(box).queryByText('exists')).not.toBeInTheDocument()
  })

  it('a box with only products without a status shows just the folded line', () => {
    renderCard(project('X', [provider('Google Cloud', [product('Secret Manager', 'PRESENT')])]))

    const box = screen.getByRole('region', { name: 'Google Cloud' })
    expect(within(box).getByRole('button', { name: '+ 1 more: Secret Manager' })).toBeInTheDocument()
    expect(within(box).queryByRole('list', { name: 'Products of Google Cloud' })).not.toBeInTheDocument()
    expect(within(box).queryByText('no products found')).not.toBeInTheDocument()
  })

  it('a box with every product fine shows as up, in green; one with a product down does not', () => {
    renderCard(
      project('X', [
        provider('Google Cloud', [product('Google Cloud Run', 'UP'), product('Secret Manager', 'PRESENT')]),
        provider('Neon', [product('Neon', 'DOWN')]),
      ]),
    )

    const google = screen.getByRole('region', { name: 'Google Cloud' })
    expect(google).toHaveAttribute('data-up', 'true')
    expect(within(google).getByRole('heading', { name: 'Google Cloud' }).parentElement).toHaveTextContent('up')
    const neon = screen.getByRole('region', { name: 'Neon' })
    expect(neon).toHaveAttribute('data-up', 'false')
    expect(within(neon).getByRole('heading', { name: 'Neon' }).parentElement).not.toHaveTextContent('up')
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

    await user.click(screen.getByRole('button', { name: 'Options for Pack' }))
    await user.click(screen.getByRole('menuitem', { name: 'Edit' }))
    expect(actions.onEdit).toHaveBeenCalledOnce()

    await user.click(screen.getByRole('button', { name: 'Options for Pack' }))
    await user.click(screen.getByRole('menuitem', { name: 'Notifications' }))
    expect(actions.onNotifications).toHaveBeenCalledOnce()

    await user.click(screen.getByRole('button', { name: 'Options for Pack' }))
    await user.click(screen.getByRole('menuitem', { name: 'Delete' }))
    expect(actions.onDelete).toHaveBeenCalledOnce()
  })

  it('the footer shows how many providers and products, the last and the next check', () => {
    // last 4 min ago; next at 11:00 in São Paulo (14:00Z)
    renderCard({ ...pack(), lastCheckAt: '2026-11-19T12:56:00Z', nextCheckAt: '2026-11-19T14:00:00Z' })

    expect(screen.getByText('3 providers · 5 products')).toBeInTheDocument()
    expect(screen.getByText('last check 4 min ago · next at 11:00')).toBeInTheDocument()
  })

  it('before the first check it says so, with the next one', () => {
    renderCard({ ...pack(), lastCheckAt: null, nextCheckAt: '2026-11-20T09:00:00Z' })

    expect(screen.getByText('waiting for the first check · next at Nov 20, 06:00')).toBeInTheDocument()
  })

  it('in Portuguese', async () => {
    await i18n.changeLanguage('pt-BR')
    renderCard({ ...pack(), lastCheckAt: '2026-11-19T12:59:48Z', nextCheckAt: '2026-11-20T09:00:00Z' })

    expect(screen.getByText('1 fora')).toBeInTheDocument()
    expect(screen.getByRole('button', { name: '+ 1 outro: Secret Manager' })).toBeInTheDocument()
    expect(screen.getByText('dormindo')).toBeInTheDocument()
    expect(screen.getByText('3 provedores · 5 produtos')).toBeInTheDocument()
    expect(screen.getByText('última checagem há 12 s · próxima em 20 nov, 06:00')).toBeInTheDocument()
  })
})
