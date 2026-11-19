import { type FormEvent, useState } from 'react'
import type { Projeto, ProjetoPedido } from '../api/tipos'
import { estiloCampo, estiloRotulo, Modal } from './Modal'

// Criar ou editar um projeto: nome, descrição e as partes, na ordem em que a requisição passa por elas.
// As partes que já existiam mantêm o id (o backend usa isso para não perder o histórico delas).

export const MAXIMO_DE_PARTES = 10

// Sugestões no campo de provedor (é texto livre: serve só para a tela)
const PROVEDORES = ['Cloudflare Workers', 'Cloudflare Pages', 'Google Cloud Run', 'Neon', 'Vercel', 'Render', 'Supabase', 'Netlify', 'Fly.io', 'Railway']

interface Linha {
  chave: string
  id: string | null
  nome: string
  provedorRotulo: string
  url: string
}

interface Props {
  projeto?: Projeto
  aoSalvar: (pedido: ProjetoPedido) => Promise<void>
  aoFechar: () => void
}

function linhaVazia(): Linha {
  return { chave: crypto.randomUUID(), id: null, nome: '', provedorRotulo: '', url: '' }
}

const vazioParaNulo = (texto: string) => (texto.trim() === '' ? null : texto.trim())

export function ModalProjeto({ projeto, aoSalvar, aoFechar }: Props) {
  const editando = projeto !== undefined
  const [nome, setNome] = useState(projeto?.nome ?? '')
  const [descricao, setDescricao] = useState(projeto?.descricao ?? '')
  const [linhas, setLinhas] = useState<Linha[]>(() =>
    projeto
      ? [...projeto.partes]
          .sort((a, b) => a.posicao - b.posicao)
          .map((p) => ({ chave: p.id, id: p.id, nome: p.nome, provedorRotulo: p.provedorRotulo ?? '', url: p.url ?? '' }))
      : [linhaVazia()],
  )
  const [erro, setErro] = useState<string | null>(null)
  const [salvando, setSalvando] = useState(false)

  const mudar = (chave: string, campo: 'nome' | 'provedorRotulo' | 'url', valor: string) =>
    setLinhas((ls) => ls.map((l) => (l.chave === chave ? { ...l, [campo]: valor } : l)))

  const mover = (de: number, para: number) =>
    setLinhas((ls) => {
      const nova = [...ls]
      ;[nova[de], nova[para]] = [nova[para], nova[de]]
      return nova
    })

  async function enviar(e: FormEvent) {
    e.preventDefault()
    if (salvando) return
    setErro(null)
    setSalvando(true)
    try {
      await aoSalvar({
        nome: nome.trim(),
        descricao: vazioParaNulo(descricao),
        partes: linhas.map((l) => ({
          id: l.id,
          nome: l.nome.trim(),
          provedorRotulo: vazioParaNulo(l.provedorRotulo),
          url: vazioParaNulo(l.url),
        })),
      })
      aoFechar()
    } catch (falha) {
      setErro(falha instanceof Error ? falha.message : 'Não foi possível salvar.')
      setSalvando(false)
    }
  }

  const botaoIcone = 'grid size-7 place-items-center rounded-full text-apagado hover:bg-tinta/[0.06] hover:text-tinta disabled:opacity-30 disabled:hover:bg-transparent'

  return (
    <Modal
      titulo={editando ? 'Editar projeto' : 'Novo projeto'}
      descricao="Dê um nome e liste as partes, na ordem em que a requisição passa por elas."
      aoFechar={aoFechar}
    >
      <form onSubmit={enviar} className="mt-5 grid gap-5">
        <label className={estiloRotulo}>
          Nome do projeto
          <input className={estiloCampo} value={nome} onChange={(e) => setNome(e.target.value)} maxLength={60} required />
        </label>
        <label className={estiloRotulo}>
          Descrição
          <input
            className={estiloCampo}
            value={descricao}
            onChange={(e) => setDescricao(e.target.value)}
            maxLength={160}
            placeholder="opcional"
          />
        </label>

        <fieldset className="m-0 border-0 p-0">
          <legend className="text-[11px] tracking-[0.14em] text-apagado uppercase">Partes da arquitetura</legend>
          <datalist id="provedores">
            {PROVEDORES.map((p) => (
              <option key={p} value={p} />
            ))}
          </datalist>

          <ol className="mt-2">
            {linhas.map((l, i) => {
              const n = i + 1
              return (
                <li key={l.chave} className="grid grid-cols-[22px_1fr_auto] items-start gap-3 border-b border-linha py-3">
                  <span className="pt-1 text-xs text-ciano">{String(n).padStart(2, '0')}</span>
                  <div className="grid gap-3 sm:grid-cols-[1fr_1fr]">
                    <label className={estiloRotulo}>
                      <span aria-hidden="true">Nome</span>
                      <input
                        aria-label={`Nome da parte ${n}`}
                        className={estiloCampo}
                        value={l.nome}
                        onChange={(e) => mudar(l.chave, 'nome', e.target.value)}
                        placeholder="ex.: API"
                        maxLength={60}
                        required
                      />
                    </label>
                    <label className={estiloRotulo}>
                      <span aria-hidden="true">Provedor</span>
                      <input
                        aria-label={`Provedor da parte ${n}`}
                        className={estiloCampo}
                        list="provedores"
                        value={l.provedorRotulo}
                        onChange={(e) => mudar(l.chave, 'provedorRotulo', e.target.value)}
                        placeholder="ex.: Google Cloud Run"
                        maxLength={60}
                      />
                    </label>
                    <label className={`${estiloRotulo} sm:col-span-2`}>
                      <span aria-hidden="true">Endereço verificado</span>
                      <input
                        aria-label={`Endereço da parte ${n}`}
                        className={estiloCampo}
                        type="url"
                        value={l.url}
                        onChange={(e) => mudar(l.chave, 'url', e.target.value)}
                        placeholder="https://… (vazio = sem verificação)"
                        maxLength={500}
                      />
                    </label>
                  </div>
                  <div className="flex flex-col gap-0.5 pt-4">
                    <button type="button" className={botaoIcone} aria-label={`Mover parte ${n} para cima`} disabled={i === 0} onClick={() => mover(i, i - 1)}>
                      ↑
                    </button>
                    <button
                      type="button"
                      className={botaoIcone}
                      aria-label={`Mover parte ${n} para baixo`}
                      disabled={i === linhas.length - 1}
                      onClick={() => mover(i, i + 1)}
                    >
                      ↓
                    </button>
                    <button
                      type="button"
                      className={`${botaoIcone} hover:text-fora`}
                      aria-label={`Remover parte ${n}`}
                      disabled={linhas.length === 1}
                      onClick={() => setLinhas((ls) => ls.filter((x) => x.chave !== l.chave))}
                    >
                      ×
                    </button>
                  </div>
                </li>
              )
            })}
          </ol>

          <button
            type="button"
            className="botao mt-3.5"
            disabled={linhas.length >= MAXIMO_DE_PARTES}
            onClick={() => setLinhas((ls) => [...ls, linhaVazia()])}
          >
            + Parte
          </button>
          <p className="mt-2.5 text-xs text-apagado">
            Cada parte com endereço é verificada a cada minuto. Sem endereço, ela aparece no mapa sem status. Até {MAXIMO_DE_PARTES} partes.
          </p>
        </fieldset>

        {erro && (
          <p role="alert" className="border border-fora/45 bg-fora/10 px-3 py-2 text-sm text-fora">
            {erro}
          </p>
        )}

        <div className="flex justify-end gap-2.5">
          <button type="button" className="botao" onClick={aoFechar}>
            Cancelar
          </button>
          <button type="submit" className="botao botao-cheio" disabled={salvando}>
            {editando ? 'Salvar' : 'Criar projeto'}
          </button>
        </div>
      </form>
    </Modal>
  )
}
