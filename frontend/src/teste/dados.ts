import type { Parte, Projeto, StatusParte } from '../api/tipos'

// Dados de exemplo para os testes das telas.

export function parte(nome: string, status: StatusParte, extra: Partial<Parte> = {}): Parte {
  return {
    id: crypto.randomUUID(),
    nome,
    provedorRotulo: null,
    url: status === 'SEM_VERIFICACAO' ? null : 'https://' + nome.toLowerCase().replace(/\s/g, '') + '.com',
    posicao: 0,
    status,
    codigoHttp: status === 'NO_AR' ? 200 : null,
    latenciaMs: status === 'NO_AR' ? 84 : null,
    erro: null,
    verificadoEm: status === 'SEM_VERIFICACAO' || status === 'VERIFICANDO' ? null : '2026-11-19T12:59:48Z',
    ...extra,
  }
}

export function projeto(nome: string, partes: Parte[], descricao: string | null = null): Projeto {
  return {
    id: crypto.randomUUID(),
    nome,
    descricao,
    partes: partes.map((p, i) => ({ ...p, posicao: i })),
  }
}

// O Pack com a API fora, como no rascunho
export function pack(): Projeto {
  return projeto(
    'Pack',
    [
      parte('Site', 'NO_AR', { provedorRotulo: 'Cloudflare Workers' }),
      parte('Pack API', 'FORA', { provedorRotulo: 'Google Cloud Run', codigoHttp: 503, latenciaMs: 120 }),
      parte('PostgreSQL', 'SEM_VERIFICACAO', { provedorRotulo: 'Neon' }),
    ],
    'Loja de roupas',
  )
}
