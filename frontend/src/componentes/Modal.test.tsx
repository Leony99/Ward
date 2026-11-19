import { act, render, screen } from '@testing-library/react'
import { useEffect, useState } from 'react'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { Modal } from './Modal'

// O Painel desenha de novo a cada segundo (o "há 12 s" andando) e, a cada vez, passa um aoFechar novo.
// O modal não pode reagir a isso puxando o foco de volta para o primeiro campo.
function PainelQueAtualiza() {
  const [, setTique] = useState(0)
  useEffect(() => {
    const id = setInterval(() => setTique((t) => t + 1), 1000)
    return () => clearInterval(id)
  }, [])
  return (
    <Modal titulo="Teste" aoFechar={() => {}}>
      <input aria-label="Primeiro" />
      <input aria-label="Segundo" />
    </Modal>
  )
}

describe('Modal', () => {
  beforeEach(() => {
    vi.useFakeTimers()
  })

  afterEach(() => {
    vi.useRealTimers()
  })

  it('começa com o foco no primeiro campo', () => {
    render(<PainelQueAtualiza />)

    expect(screen.getByLabelText('Primeiro')).toHaveFocus()
  })

  it('o foco fica onde a pessoa está, mesmo com o painel atualizando a cada segundo', () => {
    render(<PainelQueAtualiza />)

    screen.getByLabelText('Segundo').focus()
    act(() => {
      vi.advanceTimersByTime(3000)
    })

    expect(screen.getByLabelText('Segundo')).toHaveFocus()
  })

  it('Esc chama o aoFechar mais recente', () => {
    const fechar = vi.fn()
    const { rerender } = render(
      <Modal titulo="Teste" aoFechar={() => {}}>
        <input aria-label="Campo" />
      </Modal>,
    )
    rerender(
      <Modal titulo="Teste" aoFechar={fechar}>
        <input aria-label="Campo" />
      </Modal>,
    )

    act(() => {
      document.dispatchEvent(new KeyboardEvent('keydown', { key: 'Escape' }))
    })

    expect(fechar).toHaveBeenCalledOnce()
  })
})
