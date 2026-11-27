import { describe, expect, it } from 'vitest'
import i18n from '../i18n'
import { product, project, provider } from '../test/data'
import { detailText, nextCheckText, projectSummary, providerTone, relativeTime, totals } from './status'

const t = i18n.t.bind(i18n)

describe('providerTone', () => {
  it('a provider read with every product up is up', () => {
    expect(providerTone(provider('A', [product('Run', 'UP'), product('Key', 'UP')]))).toBe('up')
  })

  it('a warning and nothing down makes it a warning', () => {
    expect(providerTone(provider('A', [product('Run', 'UP'), product('Db', 'WARNING')]))).toBe('warn')
  })

  it('down: any product down (the box starts closed, so its colour says it)', () => {
    expect(providerTone(provider('A', [product('Db', 'WARNING'), product('Sql', 'DOWN')]))).toBe('down')
    expect(providerTone(provider('A', [product('Run', 'UP'), product('Sql', 'DOWN'), product('Fn', 'CHECKING')]))).toBe('down')
  })

  it('neutral: still checking, no access, not read yet, or no products', () => {
    expect(providerTone(provider('A', [product('Run', 'CHECKING')]))).toBe('neutral')
    expect(providerTone(provider('A', [product('Run', 'UP')], { unreachable: true }))).toBe('neutral')
    expect(providerTone(provider('A', [], { inspectedAt: null }))).toBe('neutral')
    expect(providerTone(provider('A', []))).toBe('neutral')
  })
})

describe('projectSummary', () => {
  it('counts the products down', () => {
    const boxes = [provider('A', [product('Run', 'UP'), product('Sql', 'DOWN'), product('Fn', 'DOWN')])]

    expect(projectSummary(boxes, t)).toEqual({ text: '2 down', tone: 'bad' })
  })

  it('everything up is all up', () => {
    expect(projectSummary([provider('A', [product('Run', 'UP'), product('Key', 'UP')])], t)).toEqual({
      text: 'all up',
      tone: 'ok',
    })
  })

  it('warnings count when nothing is down', () => {
    const warned = [provider('A', [product('Run', 'UP'), product('Db', 'WARNING')])]
    expect(projectSummary(warned, t)).toEqual({ text: '1 warning', tone: 'warn' })

    const both = [provider('A', [product('Db', 'WARNING'), product('Sql', 'DOWN')])]
    expect(projectSummary(both, t)).toEqual({ text: '1 down', tone: 'bad' })
  })

  it('a box that could not be read counts as one down', () => {
    const boxes = [provider('A', [product('Run', 'UP')], { unreachable: true }), provider('B', [product('Fn', 'DOWN')])]

    expect(projectSummary(boxes, t)).toEqual({ text: '2 down', tone: 'bad' })
  })

  it('without providers there is nothing to check', () => {
    expect(projectSummary([], t)).toEqual({ text: 'nothing to check', tone: 'neutral' })
  })

  it('still checking: a product without status, or a box not read yet', () => {
    expect(projectSummary([provider('A', [product('Run', 'UP'), product('Fn', 'CHECKING')])], t)).toEqual({
      text: 'checking',
      tone: 'neutral',
    })
    expect(projectSummary([provider('A', [], { inspectedAt: null })], t).text).toBe('checking')
  })

  it('in Portuguese', async () => {
    await i18n.changeLanguage('pt-BR')

    expect(projectSummary([provider('A', [product('Run', 'DOWN')])], t).text).toBe('1 fora')
    expect(projectSummary([provider('A', [product('Run', 'UP')])], t).text).toBe('tudo no ar')
    expect(projectSummary([provider('A', [product('Run', 'WARNING'), product('Db', 'WARNING')])], t).text).toBe('2 avisos')
  })
})

describe('totals', () => {
  it('adds up the providers of every project by their colour: up, warning and down (checking in none)', () => {
    const projects = [
      project('A', [
        provider('X', [product('Run', 'UP'), product('Fn', 'DOWN'), product('Db', 'WARNING')]),
        provider('W', [product('Workers', 'UP'), product('R2', 'WARNING')]),
        provider('V', [product('Db', 'UP'), product('Key', 'UP')]),
      ]),
      project('B', [
        provider('Y', [product('Key', 'UP')]),
        provider('Z', [], { inspectedAt: null }),
        provider('G', [product('Run', 'UP')], { unreachable: true }),
      ]),
    ]

    expect(totals(projects)).toEqual({ up: 2, warning: 1, down: 2 })
  })
})

describe('detailText', () => {
  it('translates a provider detail with its arguments', async () => {
    expect(detailText({ code: 'detail.http-status', args: ['503'] }, t)).toBe('HTTP 503')
    expect(detailText({ code: 'detail.provider-error', args: ['permission denied'] }, t)).toBe(
      'could not read the provider: permission denied',
    )
    await i18n.changeLanguage('pt-BR')
    expect(detailText({ code: 'detail.timed-out', args: [] }, t)).toBe('tempo esgotado')
  })

  it('an unknown key shows as it is, with its arguments', () => {
    expect(detailText({ code: 'detail.nope', args: ['x'] }, t)).toBe('detail.nope x')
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
