import type { TFunction } from 'i18next'
import type { Detail, Project, Provider } from '../api/types'

// Dashboard rules that do not depend on a screen (tested in status.test.ts). Texts come from t (the language files).

export interface Summary {
  text: string
  tone: 'ok' | 'warn' | 'bad' | 'neutral'
}

// The badge in the card's corner: "2 down", else "1 warning", else "checking" or "all up" ("nothing to check" without
// providers). Down = products down plus boxes that could not be read.
export function projectSummary(providers: Provider[], t: TFunction): Summary {
  if (providers.length === 0) return { text: t('summary.nothing'), tone: 'neutral' }

  const products = providers.flatMap((p) => p.products)
  const down = products.filter((p) => p.status === 'DOWN').length + providers.filter((p) => p.unreachable).length
  if (down > 0) return { text: t('summary.down', { count: down }), tone: 'bad' }

  const warnings = products.filter((p) => p.status === 'WARNING').length
  if (warnings > 0) return { text: t('summary.warning', { count: warnings }), tone: 'warn' }

  const checking = providers.some((p) => p.inspectedAt === null) || products.some((p) => p.status === 'CHECKING')
  if (checking) return { text: t('summary.checking'), tone: 'neutral' }
  return { text: t('summary.allUp'), tone: 'ok' }
}

// The colour of a provider's box: 'up' (green) when it was read, has products and every one is UP; 'warn' (yellow) when
// one has a WARNING and none is DOWN; otherwise 'neutral' (still checking, a product down, no access, nothing found:
// the rows say what is wrong).
export function providerTone(provider: Provider): 'up' | 'warn' | 'down' | 'neutral' {
  if (provider.unreachable || provider.inspectedAt === null || provider.products.length === 0) return 'neutral'
  const statuses = provider.products.map((p) => p.status)
  if (statuses.includes('DOWN')) return 'down'
  if (statuses.every((s) => s === 'UP')) return 'up'
  if (statuses.includes('WARNING') && statuses.every((s) => s === 'UP' || s === 'WARNING')) return 'warn'
  return 'neutral'
}

export interface Totals {
  up: number
  warning: number
  down: number
}

// The numbers at the top of the dashboard, adding up the providers of every project by the colour of their box
// (providerTone): green = up, yellow = warning, red = down; a provider that could not be read counts as down, one still
// checking (or with nothing found) in none
export function totals(projects: Project[]): Totals {
  const tones = projects.flatMap((p) => p.providers).map((p) => (p.unreachable ? 'down' : providerTone(p)))
  return {
    up: tones.filter((t) => t === 'up').length,
    warning: tones.filter((t) => t === 'warn').length,
    down: tones.filter((t) => t === 'down').length,
  }
}

// A provider's explanation ("detail.http-status" with ["503"]) in the screen's language: "HTTP 503".
// The screen's JSON has the same keys as the backend; an unknown key shows as it is, with its arguments.
export function detailText(detail: Detail, t: TFunction): string {
  const args = Object.fromEntries(detail.args.map((arg, i) => [String(i), arg]))
  return t(detail.code, { ...args, defaultValue: [detail.code, ...detail.args].join(' ') })
}

// A warning as an opened row shows it: where it comes from on top — "Notice from the provider" for the provider's status
// page (layer 1), "Warning" for the project inside the provider (layer 2) — and the warning itself below. A provider's
// notice shows only its own words, since the title already says where it comes from.
export function warningParts(detail: Detail, t: TFunction): { title: string; text: string } {
  const fromProvider = detail.code === 'detail.provider-notice'
  return {
    title: t(fromProvider ? 'warningTitle.provider' : 'warningTitle.project'),
    text: fromProvider && detail.args[0] ? detail.args[0] : detailText(detail, t),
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
