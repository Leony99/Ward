import type { Parte, Projeto, StatusParte } from '../api/tipos'

// Regras do painel que não dependem de tela (testadas em status.test.ts).

export type EstiloSeta = 'quebrada' | 'fluxo' | 'neutra'

// A seta que liga duas partes:
//   - tracejada em vermelho se a parte de baixo está fora (a ligação quebrou);
//   - com um pulso ciano correndo se as duas estão no ar;
//   - cinza nos outros casos.
export function estiloSeta(acima: StatusParte, abaixo: StatusParte): EstiloSeta {
  if (abaixo === 'FORA') return 'quebrada'
  if (acima === 'NO_AR' && abaixo === 'NO_AR') return 'fluxo'
  return 'neutra'
}

export interface Resumo {
  texto: string
  tom: 'ok' | 'ruim' | 'neutro'
}

// O selo no canto do card: "2 fora", "tudo no ar", "verificando" ou "sem verificação"
export function resumoProjeto(partes: Parte[]): Resumo {
  const fora = partes.filter((p) => p.status === 'FORA').length
  if (fora > 0) return { texto: `${fora} fora`, tom: 'ruim' }

  const vigiadas = partes.filter((p) => p.url !== null)
  if (vigiadas.length === 0) return { texto: 'sem verificação', tom: 'neutro' }
  if (vigiadas.every((p) => p.status === 'NO_AR')) return { texto: 'tudo no ar', tom: 'ok' }
  return { texto: 'verificando', tom: 'neutro' }
}

export interface Totais {
  noAr: number
  fora: number
  semVerificacao: number
}

// Os números do topo do painel, somando as partes de todos os projetos
export function totais(projetos: Projeto[]): Totais {
  const partes = projetos.flatMap((p) => p.partes)
  return {
    noAr: partes.filter((p) => p.status === 'NO_AR').length,
    fora: partes.filter((p) => p.status === 'FORA').length,
    semVerificacao: partes.filter((p) => p.status === 'SEM_VERIFICACAO').length,
  }
}

// "há 12 s", "há 4 min", "há 2 h", "há 2 d"; "—" quando ainda não houve verificação
export function tempoRelativo(iso: string | null, agora: Date): string {
  if (!iso) return '—'
  // relógio do navegador um pouco atrás do servidor não pode dar tempo negativo
  const segundos = Math.max(0, Math.floor((agora.getTime() - new Date(iso).getTime()) / 1000))
  if (segundos < 60) return `há ${segundos} s`
  const minutos = Math.floor(segundos / 60)
  if (minutos < 60) return `há ${minutos} min`
  const horas = Math.floor(minutos / 60)
  if (horas < 24) return `há ${horas} h`
  return `há ${Math.floor(horas / 24)} d`
}
