import { useTranslation } from 'react-i18next'
import type { Schedule } from '../api/types'
import { fieldStyle, legendStyle, panelStyle } from './Modal'

// When the project is checked (the "Check" section of the project modal):
//
//   (•) Every [ 1 hour ▾ ]                15 min · 30 min · 1 h · 2 h · 6 h · 12 h
//   ( ) Every day at [06:00] [18:00] [+ time]
//
// Both choices keep their values while the other is picked, so switching back and forth loses nothing; the backend
// only reads the one of the chosen type. Times go in 5-minute steps (the tick comes every 5 minutes), 1 to 6 of them.

const INTERVALS = [15, 30, 60, 120, 360, 720] as const
const MAX_TIMES = 6

// the time a new one gets: the first of these not already in the list
const SUGGESTED_TIMES = ['06:00', '18:00', '12:00', '00:00', '09:00', '15:00', '21:00', '03:00']

interface Props {
  value: Schedule
  onChange: (schedule: Schedule) => void
}

export function ScheduleField({ value, onChange }: Props) {
  const { t } = useTranslation()
  const daily = value.type === 'DAILY'
  const times = value.dailyTimes

  const chooseInterval = () => onChange({ ...value, type: 'INTERVAL', intervalMinutes: value.intervalMinutes ?? 60 })
  const chooseDaily = () =>
    onChange({ ...value, type: 'DAILY', dailyTimes: times.length > 0 ? times : [SUGGESTED_TIMES[0]] })
  const setTime = (i: number, time: string) => onChange({ ...value, dailyTimes: times.map((x, j) => (j === i ? time : x)) })
  const addTime = () => {
    const next = SUGGESTED_TIMES.find((s) => !times.includes(s)) ?? '00:00'
    onChange({ ...value, dailyTimes: [...times, next] })
  }
  const removeTime = (i: number) => onChange({ ...value, dailyTimes: times.filter((_, j) => j !== i) })

  const radio = 'size-3.5 accent-[var(--color-cyan)]'
  const row = 'flex flex-wrap items-center gap-3 text-sm'

  return (
    <fieldset className={`m-0 grid gap-3 ${panelStyle}`}>
      <legend className={`${legendStyle} float-left w-full`}>{t('schedule.legend')}</legend>

      <div className={row}>
        <label className="inline-flex items-center gap-2">
          <input type="radio" name="schedule-type" className={radio} checked={!daily} onChange={chooseInterval} />
          {t('schedule.every')}
        </label>
        <select
          aria-label={t('schedule.interval')}
          className={`${fieldStyle} w-32 py-1 disabled:opacity-40`}
          value={value.intervalMinutes ?? 60}
          disabled={daily}
          onChange={(e) => onChange({ ...value, intervalMinutes: Number(e.target.value) })}
        >
          {INTERVALS.map((minutes) => (
            <option key={minutes} value={minutes} className="bg-night">
              {t(`schedule.intervals.${minutes}`)}
            </option>
          ))}
        </select>
      </div>

      <div className={row}>
        <label className="inline-flex items-center gap-2">
          <input type="radio" name="schedule-type" className={radio} checked={daily} onChange={chooseDaily} />
          {t('schedule.daily')}
        </label>
        {daily && (
          <>
            {times.map((time, i) => (
              <span key={i} className="inline-flex items-center gap-1">
                <input
                  type="time"
                  step={300}
                  required
                  aria-label={t('schedule.timeN', { n: i + 1 })}
                  className={`${fieldStyle} w-24 py-1`}
                  value={time}
                  onChange={(e) => setTime(i, e.target.value)}
                />
                {times.length > 1 && (
                  <button
                    type="button"
                    aria-label={t('schedule.removeTime', { time })}
                    className="grid size-6 place-items-center rounded-full text-muted hover:bg-ink/[0.06] hover:text-down"
                    onClick={() => removeTime(i)}
                  >
                    ×
                  </button>
                )}
              </span>
            ))}
            {times.length < MAX_TIMES && (
              <button type="button" className="btn px-3 py-1 text-xs" onClick={addTime}>
                {t('schedule.addTime')}
              </button>
            )}
          </>
        )}
      </div>

      <p className="text-xs text-muted">{t('schedule.hint', { zone: value.timeZone })}</p>
    </fieldset>
  )
}
