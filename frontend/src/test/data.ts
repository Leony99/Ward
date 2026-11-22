import type { Component, ComponentStatus, Project, Schedule } from '../api/types'

// Sample data for the screen tests.

// Every 60 min, São Paulo time (the default of a new project)
export const HOURLY: Schedule = { type: 'INTERVAL', intervalMinutes: 60, dailyTimes: [], timeZone: 'America/Sao_Paulo' }

export function component(name: string, status: ComponentStatus, extra: Partial<Component> = {}): Component {
  return {
    id: crypto.randomUUID(),
    name,
    providerLabel: null,
    url: status === 'UNMONITORED' ? null : 'https://' + name.toLowerCase().replace(/\s/g, '') + '.com',
    position: 0,
    status,
    httpStatus: status === 'UP' ? 200 : null,
    latencyMs: status === 'UP' ? 84 : null,
    error: null,
    checkedAt: status === 'UNMONITORED' || status === 'CHECKING' ? null : '2026-11-19T12:59:48Z',
    ...extra,
  }
}

export function project(
  name: string,
  components: Component[],
  description: string | null = null,
  extra: Partial<Project> = {},
): Project {
  return {
    id: crypto.randomUUID(),
    name,
    description,
    components: components.map((c, i) => ({ ...c, position: i })),
    schedule: HOURLY,
    reportMode: 'CHANGES',
    lastCheckAt: null,
    nextCheckAt: null,
    ...extra,
  }
}

// Pack with the API down, as in the sketch
export function pack(): Project {
  return project(
    'Pack',
    [
      component('Site', 'UP', { providerLabel: 'Cloudflare Workers' }),
      component('Pack API', 'DOWN', { providerLabel: 'Google Cloud Run', httpStatus: 503, latencyMs: 120 }),
      component('PostgreSQL', 'UNMONITORED', { providerLabel: 'Neon' }),
    ],
    'Clothing store',
  )
}
