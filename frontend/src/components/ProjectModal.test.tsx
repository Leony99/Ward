import { render, screen } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { describe, expect, it, vi } from 'vitest'
import { ApiError } from '../api/client'
import type { ProjectRequest } from '../api/types'
import i18n from '../i18n'
import { pack } from '../test/data'
import { ProjectModal } from './ProjectModal'

// Create and edit a project: name, description and the components, in the order a request goes through them.

function renderModal(props: Partial<Parameters<typeof ProjectModal>[0]> = {}) {
  const onSave = vi.fn<(request: ProjectRequest) => Promise<void>>().mockResolvedValue()
  const onClose = vi.fn()
  render(<ProjectModal onSave={onSave} onClose={onClose} {...props} />)
  return { onSave: (props.onSave as typeof onSave) ?? onSave, onClose }
}

const BROWSER_ZONE = Intl.DateTimeFormat().resolvedOptions().timeZone

describe('ProjectModal', () => {
  it('create sends the request with the components in screen order', async () => {
    const user = userEvent.setup()
    const { onSave, onClose } = renderModal()

    expect(screen.getByRole('dialog', { name: 'New project' })).toBeInTheDocument()
    await user.type(screen.getByLabelText('Project name'), 'Pack')
    await user.type(screen.getByLabelText('Description'), 'Clothing store')
    await user.type(screen.getByLabelText('Name of component 1'), 'Site')
    await user.type(screen.getByLabelText('Provider of component 1'), 'Cloudflare Workers')
    await user.type(screen.getByLabelText('Address of component 1'), 'https://pack.com')
    await user.click(screen.getByRole('button', { name: '+ Component' }))
    await user.type(screen.getByLabelText('Name of component 2'), 'Database')
    await user.click(screen.getByRole('button', { name: 'Create project' }))

    expect(onSave).toHaveBeenCalledWith({
      name: 'Pack',
      description: 'Clothing store',
      components: [
        { id: null, name: 'Site', providerLabel: 'Cloudflare Workers', url: 'https://pack.com' },
        { id: null, name: 'Database', providerLabel: null, url: null },
      ],
      // a new project: every hour, in the browser's time zone
      schedule: { type: 'INTERVAL', intervalMinutes: 60, dailyTimes: [], timeZone: BROWSER_ZONE },
    })
    expect(onClose).toHaveBeenCalled()
  })

  it('edit starts filled in and keeps the component ids', async () => {
    const user = userEvent.setup()
    const project = pack()
    const { onSave } = renderModal({ project })

    expect(screen.getByRole('dialog', { name: 'Edit project' })).toBeInTheDocument()
    expect(screen.getByLabelText('Project name')).toHaveValue('Pack')
    await user.clear(screen.getByLabelText('Name of component 1'))
    await user.type(screen.getByLabelText('Name of component 1'), 'Store')
    await user.click(screen.getByRole('button', { name: 'Save' }))

    const request = onSave.mock.calls[0][0]
    expect(request.components.map((c) => c.id)).toEqual(project.components.map((c) => c.id))
    expect(request.components[0].name).toBe('Store')
    expect(request.components[2].url).toBeNull()
  })

  it('move up swaps the order', async () => {
    const user = userEvent.setup()
    const { onSave } = renderModal({ project: pack() })

    await user.click(screen.getByRole('button', { name: 'Move component 2 up' }))
    await user.click(screen.getByRole('button', { name: 'Save' }))

    expect(onSave.mock.calls[0][0].components.map((c) => c.name)).toEqual(['Pack API', 'Site', 'PostgreSQL'])
  })

  it('remove takes the component out of the request', async () => {
    const user = userEvent.setup()
    const { onSave } = renderModal({ project: pack() })

    await user.click(screen.getByRole('button', { name: 'Remove component 3' }))
    await user.click(screen.getByRole('button', { name: 'Save' }))

    expect(onSave.mock.calls[0][0].components.map((c) => c.name)).toEqual(['Site', 'Pack API'])
  })

  it('the + Component button turns off at 10 components', async () => {
    const user = userEvent.setup()
    renderModal()

    for (let i = 0; i < 9; i++) {
      await user.click(screen.getByRole('button', { name: '+ Component' }))
    }

    expect(screen.getByLabelText('Name of component 10')).toBeInTheDocument()
    expect(screen.getByRole('button', { name: '+ Component' })).toBeDisabled()
  })

  it('a 400 from the backend shows in the modal, which stays open', async () => {
    const user = userEvent.setup()
    const onSave = vi.fn().mockRejectedValue(new ApiError(400, 'Component "Site": invalid or blocked address.'))
    const { onClose } = renderModal({ project: pack(), onSave })

    await user.click(screen.getByRole('button', { name: 'Save' }))

    expect(await screen.findByRole('alert')).toHaveTextContent('Component "Site": invalid or blocked address.')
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
    const { onSave, onClose } = renderModal({ project: pack() })

    await user.click(screen.getByRole('button', { name: 'Cancel' }))

    expect(onClose).toHaveBeenCalled()
    expect(onSave).not.toHaveBeenCalled()
  })

  it('in Portuguese', async () => {
    await i18n.changeLanguage('pt-BR')
    renderModal()

    expect(screen.getByRole('dialog', { name: 'Novo projeto' })).toBeInTheDocument()
    expect(screen.getByLabelText('Nome da parte 1')).toBeInTheDocument()
    expect(screen.getByRole('button', { name: '+ Parte' })).toBeInTheDocument()
    expect(screen.getByRole('button', { name: 'Criar projeto' })).toBeInTheDocument()
  })

  it('edit keeps the schedule and refreshes the time zone from the browser', async () => {
    const user = userEvent.setup()
    const project = {
      ...pack(),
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
    const { onSave } = renderModal({ project: pack() })

    await user.click(screen.getByRole('radio', { name: 'Every day at' }))
    await user.click(screen.getByRole('button', { name: 'Save' }))

    expect(onSave.mock.calls[0][0].schedule).toMatchObject({ type: 'DAILY', dailyTimes: ['06:00'] })
  })
})
