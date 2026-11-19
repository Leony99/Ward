// Os formatos que a API do Ward devolve e recebe (espelham os DTOs do backend).

export type StatusParte = 'NO_AR' | 'FORA' | 'SEM_VERIFICACAO' | 'VERIFICANDO'

export interface Parte {
  id: string
  nome: string
  provedorRotulo: string | null
  url: string | null
  posicao: number
  status: StatusParte
  codigoHttp: number | null
  latenciaMs: number | null
  erro: string | null
  verificadoEm: string | null
}

export interface Projeto {
  id: string
  nome: string
  descricao: string | null
  partes: Parte[]
}

// GET /api/projetos
export interface Painel {
  ultimaVerificacao: string | null
  projetos: Projeto[]
}

// POST e PUT /api/projetos. id nulo = parte nova; a ordem da lista é a ordem das caixas.
export interface PartePedido {
  id: string | null
  nome: string
  provedorRotulo: string | null
  url: string | null
}

export interface ProjetoPedido {
  nome: string
  descricao: string | null
  partes: PartePedido[]
}

export type TipoCanal = 'EMAIL' | 'DISCORD' | 'WHATSAPP'

// GET /api/projetos/{id}/alertas
export interface Canal {
  tipo: TipoCanal
  ativo: boolean
  destinoMascarado: string | null
  disponivel: boolean
}

// PUT /api/projetos/{id}/alertas. destino nulo = manter o que já está salvo.
export interface CanalPedido {
  tipo: TipoCanal
  ativo: boolean
  destino: string | null
}

// GET /api/eu
export interface Eu {
  id: string
  email: string
  nome: string | null
  avatarUrl: string | null
}
