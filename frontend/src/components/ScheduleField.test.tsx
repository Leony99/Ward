import { render, screen, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { useState } from 'react'
import { describe, expect, it, vi } from 'vitest'
import type { Schedule } from '../api/types'
import i18n from '../i18n'
import { ScheduleField } from './ScheduleField'

// When the project is checked: every N minutes (15 min to 12 h), or at fixed times of day (1 to 6, in 5-min steps).

const hourly: Schedule = { type: 'INTERVAL', intervalMinutes: 60, dailyTimes: [], timeZone: 'America/Sao_Paulo' }

// The field inside a parent that keeps the value, as the project modal does
function renderField(start: Schedule = hourly) {
  const changes = vi.fn<(s: Schedule) => void>()
  function Parent() {
    const [value, setValue] = useState(start)
    return (
      <ScheduleField
        value={value}
        onChange={(s) => {
          changes(s)
          setValue(s)
        }}
      />
    )
  }
  render(<Parent />)
  return { changes, last: () => changes.mock.calls.at(-1)![0] }
}

const timeInputs = () => screen.queryAllByLabelText(/^Time \d$/)

describe('ScheduleField', () => {
  it('starts on the interval, with the six options', () => {
    renderField()

    expect(screen.getByRole('radio', { name: 'Every' })).toBeChecked()
    const select = screen.getByRole('combobox', { name: 'Interval' })
    expect(select).toHaveValue('60')
    expect(within(select).getAllByRole('option').map((o) => o.textContent)).toEqual([
      '15 min',
      '30 min',
      '1 hour',
      '2 hours',
      '6 hours',
      '12 hours',
    ])
    expect(timeInputs()).toHaveLength(0)
  })

  it('choosing another interval', async () => {
    const user = userEvent.setup()
    const { last } = renderField()

    await user.selectOptions(screen.getByRole('combobox', { name: 'Interval' }), '15')

    expect(last()).toEqual({ ...hourly, intervalMinutes: 15 })
  })

  it('switching to "every day" shows one time, 06:00, in 5-minute steps', async () => {
    const user = userEvent.setup()
    const { last } = renderField()

    await user.click(screen.getByRole('radio', { name: 'Every day at' }))

    expect(last()).toMatchObject({ type: 'DAILY', dailyTimes: ['06:00'] })
    expect(timeInputs()).toHaveLength(1)
    expect(timeInputs()[0]).toHaveValue('06:00')
    expect(timeInputs()[0]).toHaveAttribute('step', '300')
    expect(screen.queryByRole('combobox', { name: 'Interval' })).toBeDisabled()
  })

  it('"+ time" adds up to 6 times and then hides', async () => {
    const user = userEvent.setup()
    const { last } = renderField({ ...hourly, type: 'DAILY', dailyTimes: ['06:00'] })

    for (let i = 0; i < 5; i++) {
      await user.click(screen.getByRole('button', { name: '+ time' }))
    }

    expect(timeInputs()).toHaveLength(6)
    expect(new Set(last().dailyTimes).size).toBe(6)
    expect(screen.queryByRole('button', { name: '+ time' })).not.toBeInTheDocument()
  })

  it('a time can be removed, but at least one stays', async () => {
    const user = userEvent.setup()
    const { last } = renderField({ ...hourly, type: 'DAILY', dailyTimes: ['06:00', '18:00'] })

    await user.click(screen.getByRole('button', { name: 'Remove 06:00' }))

    expect(last().dailyTimes).toEqual(['18:00'])
    expect(screen.queryByRole('button', { name: /^Remove/ })).not.toBeInTheDocument()
  })

  it('in Portuguese', async () => {
    await i18n.changeLanguage('pt-BR')
    renderField()

    expect(screen.getByRole('radio', { name: 'A cada' })).toBeInTheDocument()
    expect(screen.getByRole('radio', { name: 'Todo dia às' })).toBeInTheDocument()
    expect(within(screen.getByRole('combobox', { name: 'Intervalo' })).getAllByRole('option').at(-1)).toHaveTextContent(
      '12 horas',
    )
  })
})
