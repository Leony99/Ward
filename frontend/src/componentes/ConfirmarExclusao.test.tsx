import { render, screen } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { describe, expect, it, vi } from 'vitest'
import { ErroApi } from '../api/cliente'
import { pack } from '../teste/dados'
import { ConfirmarExclusao } from './ConfirmarExclusao'

// Excluir apaga o projeto, o histórico e os canais: só depois de digitar o nome do projeto.
describe('ConfirmarExclusao', () => {
  it('Excluir só habilita com o nome digitado igual', async () => {
    const usuario = userEvent.setup()
    const aoConfirmar = vi.fn().mockResolvedValue(undefined)
    const aoFechar = vi.fn()
    render(<ConfirmarExclusao projeto={pack()} aoConfirmar={aoConfirmar} aoFechar={aoFechar} />)

    const botao = screen.getByRole('button', { name: 'Excluir projeto' })
    expect(botao).toBeDisabled()
    await usuario.type(screen.getByLabelText(/digite pack para confirmar/i), 'Pac')
    expect(botao).toBeDisabled()
    await usuario.type(screen.getByLabelText(/digite pack para confirmar/i), 'k')
    expect(botao).toBeEnabled()

    await usuario.click(botao)

    expect(aoConfirmar).toHaveBeenCalledOnce()
    expect(aoFechar).toHaveBeenCalled()
  })

  it('erro ao excluir aparece e não fecha', async () => {
    const usuario = userEvent.setup()
    const aoFechar = vi.fn()
    render(
      <ConfirmarExclusao
        projeto={pack()}
        aoConfirmar={vi.fn().mockRejectedValue(new ErroApi(404, 'Projeto não encontrado.'))}
        aoFechar={aoFechar}
      />,
    )

    await usuario.type(screen.getByLabelText(/digite pack para confirmar/i), 'Pack')
    await usuario.click(screen.getByRole('button', { name: 'Excluir projeto' }))

    expect(await screen.findByRole('alert')).toHaveTextContent('Projeto não encontrado.')
    expect(aoFechar).not.toHaveBeenCalled()
  })
})
