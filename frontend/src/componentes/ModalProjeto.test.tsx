import { render, screen } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { describe, expect, it, vi } from 'vitest'
import { ErroApi } from '../api/cliente'
import type { ProjetoPedido } from '../api/tipos'
import { pack } from '../teste/dados'
import { ModalProjeto } from './ModalProjeto'

// Criar e editar um projeto: nome, descrição e as partes, na ordem em que a requisição passa por elas.

function renderizar(props: Partial<Parameters<typeof ModalProjeto>[0]> = {}) {
  const aoSalvar = vi.fn<(pedido: ProjetoPedido) => Promise<void>>().mockResolvedValue()
  const aoFechar = vi.fn()
  render(<ModalProjeto aoSalvar={aoSalvar} aoFechar={aoFechar} {...props} />)
  return { aoSalvar: (props.aoSalvar as typeof aoSalvar) ?? aoSalvar, aoFechar }
}

describe('ModalProjeto', () => {
  it('criar envia o pedido com as partes na ordem da tela', async () => {
    const usuario = userEvent.setup()
    const { aoSalvar, aoFechar } = renderizar()

    expect(screen.getByRole('dialog', { name: 'Novo projeto' })).toBeInTheDocument()
    await usuario.type(screen.getByLabelText('Nome do projeto'), 'Pack')
    await usuario.type(screen.getByLabelText('Descrição'), 'Loja de roupas')
    await usuario.type(screen.getByLabelText('Nome da parte 1'), 'Site')
    await usuario.type(screen.getByLabelText('Provedor da parte 1'), 'Cloudflare Workers')
    await usuario.type(screen.getByLabelText('Endereço da parte 1'), 'https://pack.com')
    await usuario.click(screen.getByRole('button', { name: '+ Parte' }))
    await usuario.type(screen.getByLabelText('Nome da parte 2'), 'Banco')
    await usuario.click(screen.getByRole('button', { name: 'Criar projeto' }))

    expect(aoSalvar).toHaveBeenCalledWith({
      nome: 'Pack',
      descricao: 'Loja de roupas',
      partes: [
        { id: null, nome: 'Site', provedorRotulo: 'Cloudflare Workers', url: 'https://pack.com' },
        { id: null, nome: 'Banco', provedorRotulo: null, url: null },
      ],
    })
    expect(aoFechar).toHaveBeenCalled()
  })

  it('editar começa preenchido e mantém o id das partes', async () => {
    const usuario = userEvent.setup()
    const projeto = pack()
    const { aoSalvar } = renderizar({ projeto })

    expect(screen.getByRole('dialog', { name: 'Editar projeto' })).toBeInTheDocument()
    expect(screen.getByLabelText('Nome do projeto')).toHaveValue('Pack')
    await usuario.clear(screen.getByLabelText('Nome da parte 1'))
    await usuario.type(screen.getByLabelText('Nome da parte 1'), 'Loja')
    await usuario.click(screen.getByRole('button', { name: 'Salvar' }))

    const pedido = aoSalvar.mock.calls[0][0]
    expect(pedido.partes.map((p) => p.id)).toEqual(projeto.partes.map((p) => p.id))
    expect(pedido.partes[0].nome).toBe('Loja')
    expect(pedido.partes[2].url).toBeNull()
  })

  it('mover para cima troca a ordem', async () => {
    const usuario = userEvent.setup()
    const projeto = pack()
    const { aoSalvar } = renderizar({ projeto })

    await usuario.click(screen.getByRole('button', { name: 'Mover parte 2 para cima' }))
    await usuario.click(screen.getByRole('button', { name: 'Salvar' }))

    expect(aoSalvar.mock.calls[0][0].partes.map((p) => p.nome)).toEqual(['Pack API', 'Site', 'PostgreSQL'])
  })

  it('remover tira a parte do pedido', async () => {
    const usuario = userEvent.setup()
    const { aoSalvar } = renderizar({ projeto: pack() })

    await usuario.click(screen.getByRole('button', { name: 'Remover parte 3' }))
    await usuario.click(screen.getByRole('button', { name: 'Salvar' }))

    expect(aoSalvar.mock.calls[0][0].partes.map((p) => p.nome)).toEqual(['Site', 'Pack API'])
  })

  it('o botão + Parte desativa com 10 partes', async () => {
    const usuario = userEvent.setup()
    renderizar()

    for (let i = 0; i < 9; i++) {
      await usuario.click(screen.getByRole('button', { name: '+ Parte' }))
    }

    expect(screen.getByLabelText('Nome da parte 10')).toBeInTheDocument()
    expect(screen.getByRole('button', { name: '+ Parte' })).toBeDisabled()
  })

  it('erro 400 do backend aparece no modal, que continua aberto', async () => {
    const usuario = userEvent.setup()
    const aoSalvar = vi.fn().mockRejectedValue(new ErroApi(400, 'Parte "Site": endereço inválido ou bloqueado.'))
    const { aoFechar } = renderizar({ projeto: pack(), aoSalvar })

    await usuario.click(screen.getByRole('button', { name: 'Salvar' }))

    expect(await screen.findByRole('alert')).toHaveTextContent('Parte "Site": endereço inválido ou bloqueado.')
    expect(aoFechar).not.toHaveBeenCalled()
  })

  it('nome vazio não envia', async () => {
    const usuario = userEvent.setup()
    const { aoSalvar } = renderizar()

    await usuario.click(screen.getByRole('button', { name: 'Criar projeto' }))

    expect(aoSalvar).not.toHaveBeenCalled()
  })

  it('Esc fecha', async () => {
    const usuario = userEvent.setup()
    const { aoFechar } = renderizar()

    await usuario.keyboard('{Escape}')

    expect(aoFechar).toHaveBeenCalled()
  })

  it('Cancelar fecha sem salvar', async () => {
    const usuario = userEvent.setup()
    const { aoSalvar, aoFechar } = renderizar({ projeto: pack() })

    await usuario.click(screen.getByRole('button', { name: 'Cancelar' }))

    expect(aoFechar).toHaveBeenCalled()
    expect(aoSalvar).not.toHaveBeenCalled()
  })
})
