import { render, screen, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { describe, expect, it, vi } from 'vitest'
import { ApiError } from '../api/client'
import type { Channel, ChannelRequest, ChannelType, ReportMode } from '../api/types'
import i18n from '../i18n'
import { pack } from '../test/data'
import { NotificationsModal } from './NotificationsModal'

// Where the project sends alerts when a component goes down or comes back: e-mail and Discord; WhatsApp soon.

const off: Channel[] = [
  { type: 'EMAIL', active: false, maskedTarget: 'leony@test.com', available: true },
  { type: 'DISCORD', active: false, maskedTarget: null, available: true },
  { type: 'WHATSAPP', active: false, maskedTarget: null, available: false },
]

const on: Channel[] = [
  { type: 'EMAIL', active: true, maskedTarget: 'leony@test.com', available: true },
  { type: 'DISCORD', active: true, maskedTarget: '…/abc123', available: true },
  { type: 'WHATSAPP', active: false, maskedTarget: null, available: false },
]

function renderModal(channels: Channel[], extra: { onTest?: (t: ChannelType) => Promise<void> } = {}) {
  const onSave = vi.fn<(requests: ChannelRequest[]) => Promise<void>>().mockResolvedValue()
  const onTest = extra.onTest ?? vi.fn<(t: ChannelType) => Promise<void>>().mockResolvedValue()
  const onSaveReportMode = vi.fn<(mode: ReportMode) => Promise<void>>().mockResolvedValue()
  const onClose = vi.fn()
  render(
    <NotificationsModal
      project={pack()}
      channels={channels}
      onSave={onSave}
      onTest={onTest}
      onSaveReportMode={onSaveReportMode}
      onClose={onClose}
    />,
  )
  return { onSave, onTest, onSaveReportMode, onClose }
}

const requestFor = (requests: ChannelRequest[], type: ChannelType) => requests.find((r) => r.type === type)!

describe('NotificationsModal', () => {
  it('shows the three channels and WhatsApp disabled with "soon"', () => {
    renderModal(off)

    expect(screen.getByRole('dialog', { name: 'Notifications for Pack' })).toBeInTheDocument()
    expect(screen.getByRole('switch', { name: 'E-mail' })).not.toBeChecked()
    expect(screen.getByRole('switch', { name: 'Discord' })).not.toBeChecked()
    expect(screen.getByRole('switch', { name: 'WhatsApp' })).toBeDisabled()
    expect(within(screen.getByRole('group', { name: 'WhatsApp' })).getByText('soon')).toBeInTheDocument()
    expect(screen.getByText('The report lists every product of the project and goes to the channels below.')).toBeInTheDocument()
  })

  it('the e-mail starts with the current target', () => {
    renderModal(off)

    expect(screen.getByLabelText('Target e-mail')).toHaveValue('leony@test.com')
  })

  it('turning e-mail on without changing the target sends active and keeps the saved target', async () => {
    const user = userEvent.setup()
    const { onSave, onClose } = renderModal(off)

    await user.click(screen.getByRole('switch', { name: 'E-mail' }))
    await user.click(screen.getByRole('button', { name: 'Save' }))

    expect(requestFor(onSave.mock.calls[0][0], 'EMAIL')).toEqual({ type: 'EMAIL', active: true, target: null })
    expect(onClose).toHaveBeenCalled()
  })

  it('changing the e-mail sends the new target', async () => {
    const user = userEvent.setup()
    const { onSave } = renderModal(off)

    await user.clear(screen.getByLabelText('Target e-mail'))
    await user.type(screen.getByLabelText('Target e-mail'), 'alerts@test.com')
    await user.click(screen.getByRole('button', { name: 'Save' }))

    expect(requestFor(onSave.mock.calls[0][0], 'EMAIL').target).toBe('alerts@test.com')
  })

  it('an empty Discord field sends a null target (keeps the saved webhook)', async () => {
    const user = userEvent.setup()
    const { onSave } = renderModal(on)

    expect(screen.getByLabelText('Discord webhook')).toHaveValue('')
    expect(screen.getByLabelText('Discord webhook')).toHaveAttribute('placeholder', expect.stringContaining('…/abc123'))
    await user.click(screen.getByRole('button', { name: 'Save' }))

    expect(requestFor(onSave.mock.calls[0][0], 'DISCORD')).toEqual({ type: 'DISCORD', active: true, target: null })
  })

  it('WhatsApp always goes off', async () => {
    const user = userEvent.setup()
    const { onSave } = renderModal(on)

    await user.click(screen.getByRole('button', { name: 'Save' }))

    expect(requestFor(onSave.mock.calls[0][0], 'WHATSAPP')).toEqual({ type: 'WHATSAPP', active: false, target: null })
  })

  it('Send test only shows on channels already saved as active', () => {
    renderModal(off)

    expect(screen.queryByRole('button', { name: /send test/i })).toBeNull()
  })

  it('Send test shows "sent"', async () => {
    const user = userEvent.setup()
    const { onTest } = renderModal(on)

    await user.click(screen.getByRole('button', { name: 'Send test via Discord' }))

    expect(onTest).toHaveBeenCalledWith('DISCORD')
    expect(await within(screen.getByRole('group', { name: 'Discord' })).findByText('sent ✓')).toBeInTheDocument()
  })

  it('a failed test shows the message', async () => {
    const user = userEvent.setup()
    renderModal(on, { onTest: vi.fn().mockRejectedValue(new ApiError(502, 'Discord refused the message (HTTP 404).')) })

    await user.click(screen.getByRole('button', { name: 'Send test via Discord' }))

    expect(await screen.findByText('Discord refused the message (HTTP 404).')).toBeInTheDocument()
  })

  it('an error when saving shows up and the modal stays open', async () => {
    const user = userEvent.setup()
    const onSave = vi.fn().mockRejectedValue(new ApiError(400, 'Use a Discord webhook URL (https://discord.com/api/webhooks/...).'))
    const onClose = vi.fn()
    render(
      <NotificationsModal
        project={pack()}
        channels={off}
        onSave={onSave}
        onTest={vi.fn()}
        onSaveReportMode={vi.fn()}
        onClose={onClose}
      />,
    )

    await user.click(screen.getByRole('button', { name: 'Save' }))

    expect(await screen.findByRole('alert')).toHaveTextContent('Use a Discord webhook URL')
    expect(onClose).not.toHaveBeenCalled()
  })

  it('in Portuguese', async () => {
    await i18n.changeLanguage('pt-BR')
    renderModal(on)

    expect(screen.getByRole('dialog', { name: 'Notificações de Pack' })).toBeInTheDocument()
    expect(screen.getByLabelText('E-mail de destino')).toBeInTheDocument()
    expect(screen.getByRole('button', { name: 'Enviar teste por Discord' })).toBeInTheDocument()
    expect(screen.getByRole('button', { name: 'Salvar' })).toBeInTheDocument()
  })

  it('shows the two report choices, starting on the saved one', () => {
    renderModal(off)

    expect(screen.getByRole('radio', { name: 'Only when something goes down or comes back up' })).toBeChecked()
    expect(screen.getByRole('radio', { name: 'After every scheduled check' })).not.toBeChecked()
  })

  it('saves the report mode only when it changed', async () => {
    const user = userEvent.setup()
    const { onSaveReportMode, onSave } = renderModal(off)

    await user.click(screen.getByRole('radio', { name: 'After every scheduled check' }))
    await user.click(screen.getByRole('button', { name: 'Save' }))

    expect(onSaveReportMode).toHaveBeenCalledWith('ALWAYS')
    expect(onSave).toHaveBeenCalled()
  })

  it('an unchanged report mode is not sent', async () => {
    const user = userEvent.setup()
    const { onSaveReportMode } = renderModal(off)

    await user.click(screen.getByRole('button', { name: 'Save' }))

    expect(onSaveReportMode).not.toHaveBeenCalled()
  })

  it('the report choice in Portuguese', async () => {
    await i18n.changeLanguage('pt-BR')
    renderModal(off)

    expect(screen.getByRole('radio', { name: 'Só quando algo ficar fora do ar ou voltar ao ar' })).toBeChecked()
    expect(screen.getByRole('radio', { name: 'A cada checagem no horário' })).toBeInTheDocument()
  })
})
