import type { TFunction } from 'i18next'
import type { Detail, Project, Provider } from '../api/types'

// Dashboard rules that do not depend on a screen (tested in status.test.ts). Texts come from t (the language files).

export interface Summary {
  text: string
  tone: 'ok' | 'bad' | 'neutral'
}

// The badge in the card's corner: "2 down", "all up", "checking" or "nothing to check".
// Down = products down plus boxes that could not be read; sleeping and existing products count as fine.
export function projectSummary(providers: Provider[], t: TFunction): Summary {
  if (providers.length === 0) return { text: t('summary.nothing'), tone: 'neutral' }

  const products = providers.flatMap((p) => p.products)
  const down = products.filter((p) => p.status === 'DOWN').length + providers.filter((p) => p.unreachable).length
  if (down > 0) return { text: t('summary.down', { count: down }), tone: 'bad' }

  const checking = providers.some((p) => p.inspectedAt === null) || products.some((p) => p.status === 'CHECKING')
  if (checking) return { text: t('summary.checking'), tone: 'neutral' }
  return { text: t('summary.allUp'), tone: 'ok' }
}

// A provider box shows as up (green) when it was read, has products and every one of them is fine: up, sleeping or
// existing. Down, still checking, no access or nothing found keep the box neutral (the rows say what is wrong).
export function providerUp(provider: Provider): boolean {
  return (
    !provider.unreachable &&
    provider.inspectedAt !== null &&
    provider.products.length > 0 &&
    provider.products.every((p) => p.status === 'UP' || p.status === 'SLEEPING' || p.status === 'PRESENT')
  )
}

export interface Totals {
  up: number
  down: number
}

// The numbers at the top of the dashboard, adding up the products of every project ("checking" counts in neither)
export function totals(projects: Project[]): Totals {
  const products = projects.flatMap((p) => p.providers).flatMap((p) => p.products)
  return {
    up: products.filter((p) => p.status === 'UP' || p.status === 'SLEEPING' || p.status === 'PRESENT').length,
    down: products.filter((p) => p.status === 'DOWN').length,
  }
}

// A provider's explanation ("detail.http-status" with ["503"]) in the screen's language: "HTTP 503".
// The screen's JSON has the same keys as the backend; an unknown key shows as it is, with its arguments.
export function detailText(detail: Detail, t: TFunction): string {
  const args = Object.fromEntries(detail.args.map((arg, i) => [String(i), arg]))
  return t(detail.code, { ...args, defaultValue: [detail.code, ...detail.args].join(' ') })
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
