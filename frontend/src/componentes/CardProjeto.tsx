import { useEffect, useId, useRef, useState } from 'react'
import type { Projeto } from '../api/tipos'
import { ParteNo } from './ParteNo'
import { Seta } from './Seta'
import { estiloSeta, resumoProjeto, tempoRelativo } from './status'

// O card de um projeto: nome, resumo, as partes empilhadas e ligadas por setas, e um menu de ações.
interface Props {
  projeto: Projeto
  agora: Date
  onEditar: () => void
  onNotificacoes: () => void
  onExcluir: () => void
}

const SELO = {
  ok: 'border-no-ar/35 text-no-ar',
  ruim: 'border-fora/45 text-fora',
  neutro: 'border-linha text-suave',
} as const

export function CardProjeto({ projeto, agora, onEditar, onNotificacoes, onExcluir }: Props) {
  const idTitulo = useId()
  const partes = [...projeto.partes].sort((a, b) => a.posicao - b.posicao)
  const resumo = resumoProjeto(partes)
  const temFora = partes.some((p) => p.status === 'FORA')
  const ultima = partes
    .map((p) => p.verificadoEm)
    .filter((v): v is string => v !== null)
    .sort()
    .at(-1)

  return (
    <article
      aria-labelledby={idTitulo}
      data-tem-fora={temFora}
      className={`vidro px-5.5 pt-5.5 pb-5 transition-[border-color,transform] duration-300 hover:-translate-y-0.5 ${
        temFora
          ? 'border-fora/40 bg-[linear-gradient(170deg,rgb(255_107_129/0.07),var(--color-vidro)_45%)]'
          : 'hover:border-ciano/40'
      }`}
    >
      <header className="flex items-start justify-between gap-3">
        <div className="min-w-0">
          <h2 id={idTitulo} className="truncate text-2xl">
            {projeto.nome}
          </h2>
          {projeto.descricao && <p className="mt-0.5 truncate text-[13px] text-apagado">{projeto.descricao}</p>}
        </div>
        <div className="flex shrink-0 items-center gap-2">
          <span className={`rounded-full border px-2.5 py-1 text-xs font-semibold whitespace-nowrap ${SELO[resumo.tom]}`}>
            {resumo.texto}
          </span>
          <Menu nome={projeto.nome} onEditar={onEditar} onNotificacoes={onNotificacoes} onExcluir={onExcluir} />
        </div>
      </header>

      <div className="mt-5 grid">
        {partes.map((parte, i) => (
          <div key={parte.id} className="grid">
            {i > 0 && <Seta estilo={estiloSeta(partes[i - 1].status, parte.status)} />}
            <ParteNo parte={parte} agora={agora} />
          </div>
        ))}
      </div>

      <footer className="mt-4.5 flex justify-between gap-2.5 border-t border-linha pt-3.5 text-xs text-apagado">
        <span>{partes.length === 1 ? '1 parte' : `${partes.length} partes`}</span>
        <span>{ultima ? `verificado ${tempoRelativo(ultima, agora)}` : 'aguardando verificação'}</span>
      </footer>
    </article>
  )
}

// Menu "⋯" do card: Editar, Notificações, Excluir. Fecha ao escolher, com Esc ou clicando fora.
function Menu({ nome, onEditar, onNotificacoes, onExcluir }: Omit<Props, 'projeto' | 'agora'> & { nome: string }) {
  const [aberto, setAberto] = useState(false)
  const caixa = useRef<HTMLDivElement>(null)

  useEffect(() => {
    if (!aberto) return
    const fora = (e: MouseEvent) => {
      if (!caixa.current?.contains(e.target as Node)) setAberto(false)
    }
    const esc = (e: KeyboardEvent) => {
      if (e.key === 'Escape') setAberto(false)
    }
    document.addEventListener('mousedown', fora)
    document.addEventListener('keydown', esc)
    return () => {
      document.removeEventListener('mousedown', fora)
      document.removeEventListener('keydown', esc)
    }
  }, [aberto])

  const escolher = (acao: () => void) => () => {
    setAberto(false)
    acao()
  }
  const item = 'block w-full px-4 py-2 text-left text-sm hover:bg-tinta/[0.06]'

  return (
    <div ref={caixa} className="relative">
      <button
        type="button"
        aria-label={`Opções de ${nome}`}
        aria-haspopup="menu"
        aria-expanded={aberto}
        onClick={() => setAberto((a) => !a)}
        className="grid size-7 place-items-center rounded-full text-apagado hover:bg-tinta/[0.06] hover:text-tinta"
      >
        <span aria-hidden="true" className="text-lg leading-none">
          ⋯
        </span>
      </button>
      {aberto && (
        <div role="menu" className="absolute top-8 right-0 z-20 min-w-40 border border-linha bg-[#0b0b14]/[0.97] py-1.5 shadow-[0_12px_40px_rgb(0_0_0/0.5)] backdrop-blur-md">
          <button type="button" role="menuitem" className={item} onClick={escolher(onEditar)}>
            Editar
          </button>
          <button type="button" role="menuitem" className={item} onClick={escolher(onNotificacoes)}>
            Notificações
          </button>
          <button type="button" role="menuitem" className={`${item} text-fora`} onClick={escolher(onExcluir)}>
            Excluir
          </button>
        </div>
      )}
    </div>
  )
}
