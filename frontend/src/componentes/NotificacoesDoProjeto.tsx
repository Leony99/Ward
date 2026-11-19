import { useCanais, useSalvarCanais, useTestarCanal } from '../api/projetos'
import type { Projeto } from '../api/tipos'
import { Modal } from './Modal'
import { ModalNotificacoes } from './ModalNotificacoes'

// Busca os canais do projeto na API e abre o modal de notificações quando eles chegam.
export function NotificacoesDoProjeto({ projeto, aoFechar }: { projeto: Projeto; aoFechar: () => void }) {
  const canais = useCanais(projeto.id)
  const salvar = useSalvarCanais(projeto.id)
  const testar = useTestarCanal(projeto.id)

  if (!canais.data) {
    return (
      <Modal titulo={`Notificações de ${projeto.nome}`} aoFechar={aoFechar} largura="max-w-[560px]">
        {canais.isError ? (
          <p role="alert" className="mt-5 text-sm text-fora">
            Não foi possível carregar os canais: {canais.error.message}
          </p>
        ) : (
          <p className="mt-5 text-sm text-suave">Carregando…</p>
        )}
      </Modal>
    )
  }

  return (
    <ModalNotificacoes
      projeto={projeto}
      canais={canais.data}
      aoSalvar={async (pedidos) => {
        await salvar.mutateAsync(pedidos)
      }}
      aoTestar={async (tipo) => {
        await testar.mutateAsync(tipo)
      }}
      aoFechar={aoFechar}
    />
  )
}
