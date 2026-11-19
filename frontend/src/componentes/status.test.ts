import { describe, expect, it } from 'vitest'
import type { Parte, Projeto, StatusParte } from '../api/tipos'
import { estiloSeta, resumoProjeto, tempoRelativo, totais } from './status'

function parte(status: StatusParte, url: string | null = 'https://x.com'): Parte {
  return {
    id: crypto.randomUUID(),
    nome: 'Parte',
    provedorRotulo: null,
    url,
    posicao: 0,
    status,
    codigoHttp: null,
    latenciaMs: null,
    erro: null,
    verificadoEm: null,
  }
}

function projeto(...partes: Parte[]): Projeto {
  return { id: crypto.randomUUID(), nome: 'P', descricao: null, partes }
}

describe('estiloSeta', () => {
  it.each<[StatusParte, StatusParte, string]>([
    ['NO_AR', 'FORA', 'quebrada'],
    ['FORA', 'FORA', 'quebrada'],
    ['SEM_VERIFICACAO', 'FORA', 'quebrada'],
    ['NO_AR', 'NO_AR', 'fluxo'],
    ['FORA', 'NO_AR', 'neutra'],
    ['NO_AR', 'SEM_VERIFICACAO', 'neutra'],
    ['VERIFICANDO', 'NO_AR', 'neutra'],
  ])('%s → %s fica %s', (acima, abaixo, esperado) => {
    expect(estiloSeta(acima, abaixo)).toBe(esperado)
  })
})

describe('resumoProjeto', () => {
  it('conta as partes fora', () => {
    expect(resumoProjeto([parte('NO_AR'), parte('FORA'), parte('FORA')])).toEqual({ texto: '2 fora', tom: 'ruim' })
  })

  it('tudo no ar ignora as partes sem endereço', () => {
    expect(resumoProjeto([parte('NO_AR'), parte('SEM_VERIFICACAO', null)])).toEqual({ texto: 'tudo no ar', tom: 'ok' })
  })

  it('sem nenhuma parte com endereço', () => {
    expect(resumoProjeto([parte('SEM_VERIFICACAO', null)])).toEqual({ texto: 'sem verificação', tom: 'neutro' })
    expect(resumoProjeto([])).toEqual({ texto: 'sem verificação', tom: 'neutro' })
  })

  it('ainda verificando', () => {
    expect(resumoProjeto([parte('NO_AR'), parte('VERIFICANDO')])).toEqual({ texto: 'verificando', tom: 'neutro' })
  })
})

describe('totais', () => {
  it('soma as partes de todos os projetos', () => {
    const projetos = [
      projeto(parte('NO_AR'), parte('FORA'), parte('SEM_VERIFICACAO', null)),
      projeto(parte('NO_AR'), parte('VERIFICANDO')),
    ]

    expect(totais(projetos)).toEqual({ noAr: 2, fora: 1, semVerificacao: 1 })
  })
})

describe('tempoRelativo', () => {
  const agora = new Date('2026-11-19T13:00:00Z')

  it.each<[string | null, string]>([
    ['2026-11-19T12:59:48Z', 'há 12 s'],
    ['2026-11-19T12:59:59.700Z', 'há 0 s'],
    ['2026-11-19T12:56:00Z', 'há 4 min'],
    ['2026-11-19T11:00:00Z', 'há 2 h'],
    ['2026-11-17T13:00:00Z', 'há 2 d'],
    [null, '—'],
  ])('%s → %s', (iso, esperado) => {
    expect(tempoRelativo(iso, agora)).toBe(esperado)
  })

  it('relógio do navegador um pouco atrasado não mostra tempo negativo', () => {
    expect(tempoRelativo('2026-11-19T13:00:05Z', agora)).toBe('há 0 s')
  })
})
