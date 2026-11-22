import type { TFunction } from 'i18next'
import type { Component, ComponentStatus, Project } from '../api/types'

// Dashboard rules that do not depend on a screen (tested in status.test.ts). Texts come from t (the language files).

export type ArrowStyle = 'broken' | 'flow' | 'neutral'

// The arrow linking two components:
//   - dashed red if the component below is down (the link broke);
//   - with a cyan pulse running if both are up;
//   - grey otherwise.
export function arrowStyle(above: ComponentStatus, below: ComponentStatus): ArrowStyle {
  if (below === 'DOWN') return 'broken'
  if (above === 'UP' && below === 'UP') return 'flow'
  return 'neutral'
}

export interface Summary {
  text: string
  tone: 'ok' | 'bad' | 'neutral'
}

// The badge in the card's corner: "2 down", "all up", "checking" or "unmonitored"
export function projectSummary(components: Component[], t: TFunction): Summary {
  const down = components.filter((c) => c.status === 'DOWN').length
  if (down > 0) return { text: t('summary.down', { count: down }), tone: 'bad' }

  const monitored = components.filter((c) => c.url !== null)
  if (monitored.length === 0) return { text: t('summary.unmonitored'), tone: 'neutral' }
  if (monitored.every((c) => c.status === 'UP')) return { text: t('summary.allUp'), tone: 'ok' }
  return { text: t('summary.checking'), tone: 'neutral' }
}

export interface Totals {
  up: number
  down: number
  unmonitored: number
}

// The numbers at the top of the dashboard, adding up the components of every project
export function totals(projects: Project[]): Totals {
  const components = projects.flatMap((p) => p.components)
  return {
    up: components.filter((c) => c.status === 'UP').length,
    down: components.filter((c) => c.status === 'DOWN').length,
    unmonitored: components.filter((c) => c.status === 'UNMONITORED').length,
  }
}

// "12 s ago", "4 min ago", "2 h ago", "2 d ago" (or "há 12 s"...); "—" when there was no check yet
export function relativeTime(iso: string | null, now: Date, t: TFunction): string {
  if (!iso) return '—'
  // a browser clock slightly behind the server must not give a negative time
  const seconds = Math.max(0, Math.floor((now.getTime() - new Date(iso).getTime()) / 1000))
  if (seconds < 60) return t('time.seconds', { count: seconds })
  const minutes = Math.floor(seconds / 60)
  if (minutes < 60) return t('time.minutes', { count: minutes })
  const hours = Math.floor(minutes / 60)
  if (hours < 24) return t('time.hours', { count: hours })
  return t('time.days', { count: Math.floor(hours / 24) })
}

// The checker writes short English reasons ("timed out", "host not found"...): checkError.* translates them.
// An unknown reason (e.g. a raw network error) shows as it is.
export function checkErrorText(error: string, t: TFunction): string {
  return t(`checkError.${error.replaceAll(' ', '-')}`, { defaultValue: error })
}

// The next check on the card: "07:00" if it is today, otherwise "Nov 22, 06:00" / "22 nov, 06:00".
// Shown in the project's time zone, the one its times were chosen in.
export function nextCheckText(iso: string, now: Date, language: string, timeZone: string): string {
  const at = new Date(iso)
  const day = (d: Date) => d.toLocaleDateString('en-CA', { timeZone })
  const time = at.toLocaleTimeString('en-GB', { timeZone, hour: '2-digit', minute: '2-digit', hourCycle: 'h23' })
  if (day(at) === day(now)) return time
  const parts = new Intl.DateTimeFormat(language, { timeZone, day: 'numeric', month: 'short' }).formatToParts(at)
  const dayOfMonth = parts.find((p) => p.type === 'day')?.value ?? ''
  // "nov." → "nov"
  const month = (parts.find((p) => p.type === 'month')?.value ?? '').replace('.', '')
  return language.startsWith('pt') ? `${dayOfMonth} ${month}, ${time}` : `${month} ${dayOfMonth}, ${time}`
}
