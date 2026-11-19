import { AnimatePresence, motion } from 'motion/react'
import { useState } from 'react'
import { useExcluirProjeto, usePainel, useSalvarProjeto } from '../api/projetos'
import type { Projeto } from '../api/tipos'
import { BarraTopo } from '../componentes/BarraTopo'
import { CardProjeto } from '../componentes/CardProjeto'
import { ConfirmarExclusao } from '../componentes/ConfirmarExclusao'
import { MarcaStatus } from '../componentes/MarcaStatus'
import { ModalProjeto } from '../componentes/ModalProjeto'
import { NotificacoesDoProjeto } from '../componentes/NotificacoesDoProjeto'
import { tempoRelativo } from '../componentes/status'
import { Totais } from '../componentes/Totais'
import { useAgora } from '../componentes/useAgora'

// Qual modal está aberto
type Aberto =
  | { tipo: 'criar' }
  | { tipo: 'editar'; projeto: Projeto }
  | { tipo: 'notificacoes'; projeto: Projeto }
  | { tipo: 'excluir'; projeto: Projeto }
  | null

// O painel: um card por projeto, com as partes e o status de cada uma. Atualiza sozinho a cada 30 s.
export function Painel() {
  const painel = usePainel()
  const salvar = useSalvarProjeto()
  const excluir = useExcluirProjeto()
  const agora = useAgora()
  const [aberto, setAberto] = useState<Aberto>(null)
  const projetos = painel.data?.projetos ?? []
  const fechar = () => setAberto(null)

  return (
    <div className="relative z-10">
      <BarraTopo />

      <main className="mx-auto max-w-[1360px] px-[clamp(16px,4vw,56px)] pt-10 pb-24">
        <section aria-label="Resumo do painel" className="mb-7.5 flex flex-wrap items-end justify-between gap-5">
          <div>
            <p className="sobretitulo">
              <span>Painel</span>
              {painel.data?.ultimaVerificacao
                ? `verificado ${tempoRelativo(painel.data.ultimaVerificacao, agora)}`
                : 'aguardando a primeira verificação'}
            </p>
            <h1 className="mt-3.5 text-[clamp(30px,4vw,46px)] leading-none">Seus projetos</h1>
            {painel.data && <Totais projetos={projetos} />}
          </div>
          <button type="button" className="botao botao-cheio" onClick={() => setAberto({ tipo: 'criar' })}>
            + Novo projeto
          </button>
        </section>

        {painel.isPending && <p className="text-suave">Carregando…</p>}
        {painel.isError && (
          <p role="alert" className="text-fora">
            Não foi possível carregar os projetos: {painel.error.message}
          </p>
        )}

        {painel.data && (
          <>
            {projetos.length === 0 && (
              <p className="mb-5 text-suave">Nenhum projeto ainda. Adicione o primeiro para começar a vigiar.</p>
            )}
            <div className="grid grid-cols-[repeat(auto-fill,minmax(min(320px,100%),1fr))] items-start gap-4">
              {projetos.map((projeto, i) => (
                <motion.div
                  key={projeto.id}
                  initial={{ opacity: 0, y: 18, filter: 'blur(6px)' }}
                  animate={{ opacity: 1, y: 0, filter: 'blur(0px)' }}
                  transition={{ duration: 0.6, delay: i * 0.06, ease: [0.16, 1, 0.3, 1] }}
                >
                  <CardProjeto
                    projeto={projeto}
                    agora={agora}
                    onEditar={() => setAberto({ tipo: 'editar', projeto })}
                    onNotificacoes={() => setAberto({ tipo: 'notificacoes', projeto })}
                    onExcluir={() => setAberto({ tipo: 'excluir', projeto })}
                  />
                </motion.div>
              ))}
              <CardAdicionar onClick={() => setAberto({ tipo: 'criar' })} />
            </div>
            <Legenda />
          </>
        )}
      </main>

      <AnimatePresence>
        {(aberto?.tipo === 'criar' || aberto?.tipo === 'editar') && (
          <ModalProjeto
            key="projeto"
            projeto={aberto.tipo === 'editar' ? aberto.projeto : undefined}
            aoSalvar={async (pedido) => {
              await salvar.mutateAsync({ id: aberto.tipo === 'editar' ? aberto.projeto.id : undefined, pedido })
            }}
            aoFechar={fechar}
          />
        )}
        {aberto?.tipo === 'notificacoes' && (
          <NotificacoesDoProjeto key="notificacoes" projeto={aberto.projeto} aoFechar={fechar} />
        )}
        {aberto?.tipo === 'excluir' && (
          <ConfirmarExclusao
            key="excluir"
            projeto={aberto.projeto}
            aoConfirmar={async () => {
              await excluir.mutateAsync(aberto.projeto.id)
            }}
            aoFechar={fechar}
          />
        )}
      </AnimatePresence>
    </div>
  )
}

function CardAdicionar({ onClick }: { onClick: () => void }) {
  return (
    <button
      type="button"
      onClick={onClick}
      className="grid min-h-[300px] place-items-center content-center gap-3.5 border border-dashed border-ciano/30 bg-ciano/[0.02] text-suave transition-colors hover:border-ciano hover:bg-ciano/[0.05] hover:text-ciano"
    >
      <span aria-hidden="true" className="grid size-11.5 rotate-45 place-items-center border border-current">
        <span className="-rotate-45 text-[22px] leading-none">+</span>
      </span>
      Adicionar projeto
    </button>
  )
}

function Legenda() {
  return (
    <ul aria-label="Legenda" className="mt-8.5 flex flex-wrap gap-4.5 text-xs text-apagado">
      <li className="inline-flex items-center gap-2">
        <MarcaStatus status="NO_AR" /> no ar
      </li>
      <li className="inline-flex items-center gap-2">
        <MarcaStatus status="FORA" /> fora
      </li>
      <li className="inline-flex items-center gap-2">
        <MarcaStatus status="SEM_VERIFICACAO" /> sem verificação (sem endereço)
      </li>
      <li className="inline-flex items-center gap-2">
        <MarcaStatus status="VERIFICANDO" /> verificando
      </li>
    </ul>
  )
}
