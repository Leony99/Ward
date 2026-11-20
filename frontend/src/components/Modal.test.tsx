import { act, render, screen } from '@testing-library/react'
import { useEffect, useState } from 'react'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { Modal } from './Modal'

// The Dashboard renders again every second (the "12 s ago" moving) and passes a new onClose each time.
// The modal must not react to that by pulling focus back to the first field.
function RefreshingDashboard() {
  const [, setTick] = useState(0)
  useEffect(() => {
    const id = setInterval(() => setTick((t) => t + 1), 1000)
    return () => clearInterval(id)
  }, [])
  return (
    <Modal title="Test" onClose={() => {}}>
      <input aria-label="First" />
      <input aria-label="Second" />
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

  it('starts with focus on the first field', () => {
    render(<RefreshingDashboard />)

    expect(screen.getByLabelText('First')).toHaveFocus()
  })

  it('focus stays where the person is, even with the dashboard refreshing every second', () => {
    render(<RefreshingDashboard />)

    screen.getByLabelText('Second').focus()
    act(() => {
      vi.advanceTimersByTime(3000)
    })

    expect(screen.getByLabelText('Second')).toHaveFocus()
  })

  it('Esc calls the latest onClose', () => {
    const close = vi.fn()
    const { rerender } = render(
      <Modal title="Test" onClose={() => {}}>
        <input aria-label="Field" />
      </Modal>,
    )
    rerender(
      <Modal title="Test" onClose={close}>
        <input aria-label="Field" />
      </Modal>,
    )

    act(() => {
      document.dispatchEvent(new KeyboardEvent('keydown', { key: 'Escape' }))
    })

    expect(close).toHaveBeenCalledOnce()
  })
})
