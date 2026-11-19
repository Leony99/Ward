import { render, screen } from '@testing-library/react'
import { describe, expect, it } from 'vitest'
import { Entrar } from './Entrar'

// A tela de login: só GitHub e Google, sem e-mail e senha.
describe('Entrar', () => {
  it('mostra os dois botões apontando para o login do Spring', () => {
    render(<Entrar erro={undefined} />)

    expect(screen.getByRole('link', { name: /entrar com github/i })).toHaveAttribute(
      'href',
      '/oauth2/authorization/github',
    )
    expect(screen.getByRole('link', { name: /entrar com google/i })).toHaveAttribute(
      'href',
      '/oauth2/authorization/google',
    )
  })

  it('não tem campo de e-mail nem de senha', () => {
    const { container } = render(<Entrar erro={undefined} />)

    expect(container.querySelector('input')).toBeNull()
  })

  it('mostra o título do Ward', () => {
    render(<Entrar erro={undefined} />)

    expect(screen.getByRole('heading', { level: 1 })).toHaveTextContent(/sua arquitetura/i)
  })

  it('avisa quando a conta não tem acesso', () => {
    render(<Entrar erro="nao-autorizado" />)

    expect(screen.getByRole('alert')).toHaveTextContent('Esta conta não tem acesso ao Ward.')
  })

  it('falha no login (ex.: cancelou no GitHub) não diz que a conta não tem acesso', () => {
    render(<Entrar erro="falha-no-login" />)

    expect(screen.getByRole('alert')).toHaveTextContent('Não foi possível entrar. Tente de novo.')
    expect(screen.getByRole('alert')).not.toHaveTextContent('não tem acesso')
  })

  it('sem erro não mostra aviso', () => {
    render(<Entrar erro={undefined} />)

    expect(screen.queryByRole('alert')).toBeNull()
  })
})
