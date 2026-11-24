import { render, screen, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { describe, expect, it, vi } from 'vitest'
import i18n from '../i18n'
import { component, pack, project } from '../test/data'
import { ProjectCard } from './ProjectCard'

// A project's card: the components stacked, linked by arrows, each with its status.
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

  it('a project without addresses has no check button', () => {
    renderCard(project('Docs', [component('Database', 'UNMONITORED')]))

    expect(screen.queryByRole('button', { name: /check docs now/i })).not.toBeInTheDocument()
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

  it('a card with a component down is marked', () => {
    renderCard()

    expect(screen.getByRole('article', { name: 'Pack' })).toHaveAttribute('data-has-down', 'true')
  })

  it('a card without a component down is not marked', () => {
    renderCard(project('Portfolio', [component('Site', 'UP')]))

    expect(screen.getByRole('article', { name: 'Portfolio' })).toHaveAttribute('data-has-down', 'false')
  })

  it('components in position order, each with its status', () => {
    const { container } = renderCard()

    const nodes = container.querySelectorAll('[data-status]')
    expect([...nodes].map((n) => n.getAttribute('data-status'))).toEqual(['UP', 'DOWN', 'UNMONITORED'])
    expect([...nodes].map((n) => within(n as HTMLElement).getByRole('heading').textContent)).toEqual([
      'Site',
      'Pack API',
      'PostgreSQL',
    ])
  })

  it('the arrow before the component that is down is broken', () => {
    const { container } = renderCard()

    const arrows = container.querySelectorAll('[data-arrow]')
    expect([...arrows].map((a) => a.getAttribute('data-arrow'))).toEqual(['broken', 'neutral'])
  })

  it('shows latency when up, the code when down and "unmonitored" without an address', () => {
    renderCard()

    expect(screen.getByText('84 ms')).toBeInTheDocument()
    expect(screen.getByText('HTTP 503')).toBeInTheDocument()
    expect(screen.getAllByText('unmonitored').length).toBeGreaterThan(0)
  })

  it('a component down without a code shows the error', () => {
    renderCard(
      project('X', [component('API', 'DOWN', { httpStatus: null, error: 'timed out' })], null, {
        lastCheckAt: '2026-11-19T12:59:48Z',
        nextCheckAt: '2026-11-20T09:00:00Z',
      }),
    )

    expect(screen.getByText('timed out')).toBeInTheDocument()
  })

  it('a component still without a result shows checking', () => {
    renderCard(project('X', [component('API', 'CHECKING')]))

    expect(screen.getByText('checking…')).toBeInTheDocument()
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

  it('the footer shows how many components, the last and the next check', () => {
    // last 4 min ago; next at 11:00 in São Paulo (14:00Z)
    renderCard({ ...pack(), lastCheckAt: '2026-11-19T12:56:00Z', nextCheckAt: '2026-11-19T14:00:00Z' })

    expect(screen.getByText('3 components')).toBeInTheDocument()
    expect(screen.getByText('last check 4 min ago · next at 11:00')).toBeInTheDocument()
  })

  it('before the first check it says so, with the next one', () => {
    renderCard({ ...pack(), lastCheckAt: null, nextCheckAt: '2026-11-20T09:00:00Z' })

    expect(screen.getByText('waiting for the first check · next at Nov 20, 06:00')).toBeInTheDocument()
  })

  it('nothing to check: no next check', () => {
    renderCard(project('Docs', [component('Database', 'UNMONITORED')]))

    expect(screen.getByText('nothing to check')).toBeInTheDocument()
  })

  it('in Portuguese, including the check reason', async () => {
    await i18n.changeLanguage('pt-BR')
    renderCard(
      project('X', [component('API', 'DOWN', { httpStatus: null, error: 'timed out' })], null, {
        lastCheckAt: '2026-11-19T12:59:48Z',
        nextCheckAt: '2026-11-20T09:00:00Z',
      }),
    )

    expect(screen.getByText('1 fora')).toBeInTheDocument()
    expect(screen.getByText('tempo esgotado')).toBeInTheDocument()
    expect(screen.getByText('1 parte')).toBeInTheDocument()
    expect(screen.getByText('última checagem há 12 s · próxima em 20 nov, 06:00')).toBeInTheDocument()
  })
})
