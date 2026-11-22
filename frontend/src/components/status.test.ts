import { describe, expect, it } from 'vitest'
import type { Component, ComponentStatus, Project } from '../api/types'
import i18n from '../i18n'
import { arrowStyle, checkErrorText, nextCheckText, projectSummary, relativeTime, totals } from './status'

const t = i18n.t.bind(i18n)

function component(status: ComponentStatus, url: string | null = 'https://x.com'): Component {
  return {
    id: crypto.randomUUID(),
    name: 'Component',
    providerLabel: null,
    url,
    position: 0,
    status,
    httpStatus: null,
    latencyMs: null,
    error: null,
    checkedAt: null,
  }
}

function project(...components: Component[]): Project {
  return {
    id: crypto.randomUUID(),
    name: 'P',
    description: null,
    components,
    schedule: { type: 'INTERVAL', intervalMinutes: 60, dailyTimes: [], timeZone: 'America/Sao_Paulo' },
    reportMode: 'CHANGES',
    lastCheckAt: null,
    nextCheckAt: null,
  }
}

describe('arrowStyle', () => {
  it.each<[ComponentStatus, ComponentStatus, string]>([
    ['UP', 'DOWN', 'broken'],
    ['DOWN', 'DOWN', 'broken'],
    ['UNMONITORED', 'DOWN', 'broken'],
    ['UP', 'UP', 'flow'],
    ['DOWN', 'UP', 'neutral'],
    ['UP', 'UNMONITORED', 'neutral'],
    ['CHECKING', 'UP', 'neutral'],
  ])('%s → %s is %s', (above, below, expected) => {
    expect(arrowStyle(above, below)).toBe(expected)
  })
})

describe('projectSummary', () => {
  it('counts the components down', () => {
    expect(projectSummary([component('UP'), component('DOWN'), component('DOWN')], t)).toEqual({ text: '2 down', tone: 'bad' })
  })

  it('all up ignores components without an address', () => {
    expect(projectSummary([component('UP'), component('UNMONITORED', null)], t)).toEqual({ text: 'all up', tone: 'ok' })
  })

  it('without any component with an address', () => {
    expect(projectSummary([component('UNMONITORED', null)], t)).toEqual({ text: 'unmonitored', tone: 'neutral' })
    expect(projectSummary([], t)).toEqual({ text: 'unmonitored', tone: 'neutral' })
  })

  it('still checking', () => {
    expect(projectSummary([component('UP'), component('CHECKING')], t)).toEqual({ text: 'checking', tone: 'neutral' })
  })

  it('in Portuguese', async () => {
    await i18n.changeLanguage('pt-BR')

    expect(projectSummary([component('DOWN')], t).text).toBe('1 fora')
    expect(projectSummary([component('UP')], t).text).toBe('tudo no ar')
  })
})

describe('totals', () => {
  it('adds up the components of every project', () => {
    const projects = [
      project(component('UP'), component('DOWN'), component('UNMONITORED', null)),
      project(component('UP'), component('CHECKING')),
    ]

    expect(totals(projects)).toEqual({ up: 2, down: 1, unmonitored: 1 })
  })
})

describe('relativeTime', () => {
  const now = new Date('2026-11-19T13:00:00Z')

  it.each<[string | null, string]>([
    ['2026-11-19T12:59:48Z', '12 s ago'],
    ['2026-11-19T12:59:59.700Z', '0 s ago'],
    ['2026-11-19T12:56:00Z', '4 min ago'],
    ['2026-11-19T11:00:00Z', '2 h ago'],
    ['2026-11-17T13:00:00Z', '2 d ago'],
    [null, '—'],
  ])('%s → %s', (iso, expected) => {
    expect(relativeTime(iso, now, t)).toBe(expected)
  })

  it('a browser clock slightly behind does not show a negative time', () => {
    expect(relativeTime('2026-11-19T13:00:05Z', now, t)).toBe('0 s ago')
  })

  it('in Portuguese', async () => {
    await i18n.changeLanguage('pt-BR')

    expect(relativeTime('2026-11-19T12:59:48Z', now, t)).toBe('há 12 s')
    expect(relativeTime('2026-11-19T11:00:00Z', now, t)).toBe('há 2 h')
  })
})

describe('checkErrorText', () => {
  it('translates the checker reasons', async () => {
    expect(checkErrorText('timed out', t)).toBe('timed out')
    await i18n.changeLanguage('pt-BR')
    expect(checkErrorText('timed out', t)).toBe('tempo esgotado')
    expect(checkErrorText('host not found', t)).toBe('host não encontrado')
  })

  it('an unknown reason shows as it is', async () => {
    await i18n.changeLanguage('pt-BR')

    expect(checkErrorText('Connection reset by peer.', t)).toBe('Connection reset by peer.')
  })
})

describe('nextCheckText', () => {
  // 10:00 in São Paulo
  const now = new Date('2026-11-19T13:00:00Z')
  const zone = 'America/Sao_Paulo'

  it('the same day shows only the time', () => {
    expect(nextCheckText('2026-11-19T14:00:00Z', now, 'en', zone)).toBe('11:00')
  })

  it('another day shows the date too', () => {
    expect(nextCheckText('2026-11-20T09:00:00Z', now, 'en', zone)).toBe('Nov 20, 06:00')
    expect(nextCheckText('2026-11-20T09:00:00Z', now, 'pt-BR', zone)).toBe('20 nov, 06:00')
  })

  it('in the project zone, not in UTC', () => {
    // 23:30 in São Paulo is still the 19th there
    expect(nextCheckText('2026-11-20T02:30:00Z', now, 'en', zone)).toBe('23:30')
  })
})
