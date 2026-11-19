import { render, screen, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { describe, expect, it, vi } from 'vitest'
import { ErroApi } from '../api/cliente'
import type { Canal, CanalPedido, TipoCanal } from '../api/tipos'
import { pack } from '../teste/dados'
import { ModalNotificacoes } from './ModalNotificacoes'

// Por onde o projeto avisa quando uma parte cai ou volta: e-mail e Discord; WhatsApp em breve.

const desligados: Canal[] = [
  { tipo: 'EMAIL', ativo: false, destinoMascarado: 'leony@teste.com', disponivel: true },
  { tipo: 'DISCORD', ativo: false, destinoMascarado: null, disponivel: true },
  { tipo: 'WHATSAPP', ativo: false, destinoMascarado: null, disponivel: false },
]

const ligados: Canal[] = [
  { tipo: 'EMAIL', ativo: true, destinoMascarado: 'leony@teste.com', disponivel: true },
  { tipo: 'DISCORD', ativo: true, destinoMascarado: '…/abc123', disponivel: true },
  { tipo: 'WHATSAPP', ativo: false, destinoMascarado: null, disponivel: false },
]

function renderizar(canais: Canal[], extra: { aoTestar?: (t: TipoCanal) => Promise<void> } = {}) {
  const aoSalvar = vi.fn<(pedidos: CanalPedido[]) => Promise<void>>().mockResolvedValue()
  const aoTestar = extra.aoTestar ?? vi.fn<(t: TipoCanal) => Promise<void>>().mockResolvedValue()
  const aoFechar = vi.fn()
  render(<ModalNotificacoes projeto={pack()} canais={canais} aoSalvar={aoSalvar} aoTestar={aoTestar} aoFechar={aoFechar} />)
  return { aoSalvar, aoTestar, aoFechar }
}

const pedidoDe = (pedidos: CanalPedido[], tipo: TipoCanal) => pedidos.find((p) => p.tipo === tipo)!

describe('ModalNotificacoes', () => {
  it('mostra os três canais e o WhatsApp desativado com "em breve"', () => {
    renderizar(desligados)

    expect(screen.getByRole('dialog', { name: 'Notificações de Pack' })).toBeInTheDocument()
    expect(screen.getByRole('switch', { name: 'E-mail' })).not.toBeChecked()
    expect(screen.getByRole('switch', { name: 'Discord' })).not.toBeChecked()
    expect(screen.getByRole('switch', { name: 'WhatsApp' })).toBeDisabled()
    expect(within(screen.getByRole('group', { name: 'WhatsApp' })).getByText('em breve')).toBeInTheDocument()
  })

  it('o e-mail começa com o destino atual', () => {
    renderizar(desligados)

    expect(screen.getByLabelText('E-mail de destino')).toHaveValue('leony@teste.com')
  })

  it('ligar o e-mail sem mudar o destino envia ativo e mantém o destino salvo', async () => {
    const usuario = userEvent.setup()
    const { aoSalvar, aoFechar } = renderizar(desligados)

    await usuario.click(screen.getByRole('switch', { name: 'E-mail' }))
    await usuario.click(screen.getByRole('button', { name: 'Salvar' }))

    expect(pedidoDe(aoSalvar.mock.calls[0][0], 'EMAIL')).toEqual({ tipo: 'EMAIL', ativo: true, destino: null })
    expect(aoFechar).toHaveBeenCalled()
  })

  it('trocar o e-mail envia o novo destino', async () => {
    const usuario = userEvent.setup()
    const { aoSalvar } = renderizar(desligados)

    await usuario.clear(screen.getByLabelText('E-mail de destino'))
    await usuario.type(screen.getByLabelText('E-mail de destino'), 'alertas@teste.com')
    await usuario.click(screen.getByRole('button', { name: 'Salvar' }))

    expect(pedidoDe(aoSalvar.mock.calls[0][0], 'EMAIL').destino).toBe('alertas@teste.com')
  })

  it('discord vazio envia destino nulo (mantém o webhook salvo)', async () => {
    const usuario = userEvent.setup()
    const { aoSalvar } = renderizar(ligados)

    expect(screen.getByLabelText('Webhook do Discord')).toHaveValue('')
    expect(screen.getByLabelText('Webhook do Discord')).toHaveAttribute('placeholder', expect.stringContaining('…/abc123'))
    await usuario.click(screen.getByRole('button', { name: 'Salvar' }))

    expect(pedidoDe(aoSalvar.mock.calls[0][0], 'DISCORD')).toEqual({ tipo: 'DISCORD', ativo: true, destino: null })
  })

  it('o WhatsApp sempre vai desligado', async () => {
    const usuario = userEvent.setup()
    const { aoSalvar } = renderizar(ligados)

    await usuario.click(screen.getByRole('button', { name: 'Salvar' }))

    expect(pedidoDe(aoSalvar.mock.calls[0][0], 'WHATSAPP')).toEqual({ tipo: 'WHATSAPP', ativo: false, destino: null })
  })

  it('Enviar teste só aparece nos canais já salvos como ligados', () => {
    renderizar(desligados)

    expect(screen.queryByRole('button', { name: /enviar teste/i })).toBeNull()
  })

  it('Enviar teste mostra "enviado"', async () => {
    const usuario = userEvent.setup()
    const { aoTestar } = renderizar(ligados)

    await usuario.click(screen.getByRole('button', { name: 'Enviar teste por Discord' }))

    expect(aoTestar).toHaveBeenCalledWith('DISCORD')
    expect(await within(screen.getByRole('group', { name: 'Discord' })).findByText('enviado ✓')).toBeInTheDocument()
  })

  it('teste com erro mostra a mensagem', async () => {
    const usuario = userEvent.setup()
    renderizar(ligados, { aoTestar: vi.fn().mockRejectedValue(new ErroApi(502, 'O Discord recusou a mensagem (HTTP 404).')) })

    await usuario.click(screen.getByRole('button', { name: 'Enviar teste por Discord' }))

    expect(await screen.findByText('O Discord recusou a mensagem (HTTP 404).')).toBeInTheDocument()
  })

  it('erro ao salvar aparece e o modal continua aberto', async () => {
    const usuario = userEvent.setup()
    const aoSalvar = vi.fn().mockRejectedValue(new ErroApi(400, 'Use a URL de webhook do Discord (https://discord.com/api/webhooks/...).'))
    const aoFechar = vi.fn()
    render(<ModalNotificacoes projeto={pack()} canais={desligados} aoSalvar={aoSalvar} aoTestar={vi.fn()} aoFechar={aoFechar} />)

    await usuario.click(screen.getByRole('button', { name: 'Salvar' }))

    expect(await screen.findByRole('alert')).toHaveTextContent('Use a URL de webhook do Discord')
    expect(aoFechar).not.toHaveBeenCalled()
  })
})
