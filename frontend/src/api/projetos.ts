import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { chamar } from './cliente'
import type { Canal, CanalPedido, Eu, Painel, Projeto, ProjetoPedido, TipoCanal } from './tipos'

// As consultas do painel. O TanStack Query guarda o resultado e refaz a chamada sozinho.

// O painel inteiro, atualizado a cada 30 s (o Ward verifica a cada 1 min)
export function usePainel() {
  return useQuery({
    queryKey: ['painel'],
    queryFn: () => chamar<Painel>('GET', '/api/projetos'),
    refetchInterval: 30_000,
  })
}

export function useEu() {
  return useQuery({ queryKey: ['eu'], queryFn: () => chamar<Eu>('GET', '/api/eu'), staleTime: Infinity })
}

// Criar (sem id) ou editar (com id). Depois, o painel é buscado de novo.
export function useSalvarProjeto() {
  const consultas = useQueryClient()
  return useMutation({
    mutationFn: ({ id, pedido }: { id?: string; pedido: ProjetoPedido }) =>
      id ? chamar<Projeto>('PUT', `/api/projetos/${id}`, pedido) : chamar<Projeto>('POST', '/api/projetos', pedido),
    onSuccess: () => consultas.invalidateQueries({ queryKey: ['painel'] }),
  })
}

export function useExcluirProjeto() {
  const consultas = useQueryClient()
  return useMutation({
    mutationFn: (id: string) => chamar<void>('DELETE', `/api/projetos/${id}`),
    onSuccess: () => consultas.invalidateQueries({ queryKey: ['painel'] }),
  })
}

// Os canais de alerta de um projeto (e-mail, Discord, WhatsApp)
export function useCanais(projetoId: string) {
  return useQuery({
    queryKey: ['canais', projetoId],
    queryFn: () => chamar<Canal[]>('GET', `/api/projetos/${projetoId}/alertas`),
  })
}

export function useSalvarCanais(projetoId: string) {
  const consultas = useQueryClient()
  return useMutation({
    mutationFn: (pedidos: CanalPedido[]) => chamar<Canal[]>('PUT', `/api/projetos/${projetoId}/alertas`, pedidos),
    onSuccess: (canais) => consultas.setQueryData(['canais', projetoId], canais),
  })
}

// "Enviar teste": manda uma mensagem pelo canal, usando o que já está salvo
export function useTestarCanal(projetoId: string) {
  return useMutation({
    mutationFn: (tipo: TipoCanal) => chamar<void>('POST', `/api/projetos/${projetoId}/alertas/${tipo}/teste`),
  })
}
