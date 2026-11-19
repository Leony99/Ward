import { render, screen, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { describe, expect, it, vi } from 'vitest'
import { pack, parte, projeto } from '../teste/dados'
import { CardProjeto } from './CardProjeto'

// O card de um projeto: as partes empilhadas, ligadas por setas, cada uma com o seu status.
const agora = new Date('2026-11-19T13:00:00Z')

function renderizar(p = pack()) {
  const acoes = { onEditar: vi.fn(), onNotificacoes: vi.fn(), onExcluir: vi.fn() }
  const r = render(<CardProjeto projeto={p} agora={agora} {...acoes} />)
  return { ...r, acoes }
}

describe('CardProjeto', () => {
  it('mostra o nome, a descrição e o resumo', () => {
    renderizar()

    const card = screen.getByRole('article', { name: 'Pack' })
    expect(within(card).getByText('Loja de roupas')).toBeInTheDocument()
    expect(within(card).getByText('1 fora')).toBeInTheDocument()
  })

  it('card com parte fora fica marcado', () => {
    renderizar()

    expect(screen.getByRole('article', { name: 'Pack' })).toHaveAttribute('data-tem-fora', 'true')
  })

  it('card sem parte fora não fica marcado', () => {
    renderizar(projeto('Portfolio', [parte('Site', 'NO_AR')]))

    expect(screen.getByRole('article', { name: 'Portfolio' })).toHaveAttribute('data-tem-fora', 'false')
  })

  it('partes na ordem da posição, cada uma com o seu status', () => {
    const { container } = renderizar()

    const nos = container.querySelectorAll('[data-status]')
    expect([...nos].map((n) => n.getAttribute('data-status'))).toEqual(['NO_AR', 'FORA', 'SEM_VERIFICACAO'])
    expect([...nos].map((n) => within(n as HTMLElement).getByRole('heading').textContent)).toEqual([
      'Site',
      'Pack API',
      'PostgreSQL',
    ])
  })

  it('a seta antes da parte fora é quebrada', () => {
    const { container } = renderizar()

    const setas = container.querySelectorAll('[data-seta]')
    expect([...setas].map((s) => s.getAttribute('data-seta'))).toEqual(['quebrada', 'neutra'])
  })

  it('mostra latência no ar, código fora e "sem verificação" sem endereço', () => {
    renderizar()

    expect(screen.getByText('84 ms')).toBeInTheDocument()
    expect(screen.getByText('HTTP 503')).toBeInTheDocument()
    expect(screen.getAllByText('sem verificação').length).toBeGreaterThan(0)
  })

  it('parte fora sem código mostra o erro', () => {
    renderizar(projeto('X', [parte('API', 'FORA', { codigoHttp: null, erro: 'tempo esgotado' })]))

    expect(screen.getByText('tempo esgotado')).toBeInTheDocument()
  })

  it('parte ainda sem resultado mostra verificando', () => {
    renderizar(projeto('X', [parte('API', 'VERIFICANDO')]))

    expect(screen.getByText('verificando…')).toBeInTheDocument()
  })

  it('o menu chama editar, notificações e excluir', async () => {
    const usuario = userEvent.setup()
    const { acoes } = renderizar()

    await usuario.click(screen.getByRole('button', { name: 'Opções de Pack' }))
    await usuario.click(screen.getByRole('menuitem', { name: 'Editar' }))
    expect(acoes.onEditar).toHaveBeenCalledOnce()

    await usuario.click(screen.getByRole('button', { name: 'Opções de Pack' }))
    await usuario.click(screen.getByRole('menuitem', { name: 'Notificações' }))
    expect(acoes.onNotificacoes).toHaveBeenCalledOnce()

    await usuario.click(screen.getByRole('button', { name: 'Opções de Pack' }))
    await usuario.click(screen.getByRole('menuitem', { name: 'Excluir' }))
    expect(acoes.onExcluir).toHaveBeenCalledOnce()
  })

  it('o rodapé mostra quantas partes e a última verificação', () => {
    renderizar()

    expect(screen.getByText('3 partes')).toBeInTheDocument()
    expect(screen.getByText('verificado há 12 s')).toBeInTheDocument()
  })
})
