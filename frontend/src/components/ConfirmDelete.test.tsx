import { render, screen } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { describe, expect, it, vi } from 'vitest'
import { ApiError } from '../api/client'
import { shop } from '../test/data'
import { ConfirmDelete } from './ConfirmDelete'

// Deleting removes the project, its history and channels: only after typing the project name.
describe('ConfirmDelete', () => {
  it('Delete is only enabled with the name typed exactly', async () => {
    const user = userEvent.setup()
    const onConfirm = vi.fn().mockResolvedValue(undefined)
    const onClose = vi.fn()
    render(<ConfirmDelete project={shop()} onConfirm={onConfirm} onClose={onClose} />)

    const button = screen.getByRole('button', { name: 'Delete project' })
    expect(button).toBeDisabled()
    await user.type(screen.getByLabelText(/type shop to confirm/i), 'Sho')
    expect(button).toBeDisabled()
    await user.type(screen.getByLabelText(/type shop to confirm/i), 'p')
    expect(button).toBeEnabled()

    await user.click(button)

    expect(onConfirm).toHaveBeenCalledOnce()
    expect(onClose).toHaveBeenCalled()
  })

  it('an error when deleting shows up and does not close', async () => {
    const user = userEvent.setup()
    const onClose = vi.fn()
    render(
      <ConfirmDelete
        project={shop()}
        onConfirm={vi.fn().mockRejectedValue(new ApiError(404, 'Project not found.'))}
        onClose={onClose}
      />,
    )

    await user.type(screen.getByLabelText(/type shop to confirm/i), 'Shop')
    await user.click(screen.getByRole('button', { name: 'Delete project' }))

    expect(await screen.findByRole('alert')).toHaveTextContent('Project not found.')
    expect(onClose).not.toHaveBeenCalled()
  })
})
