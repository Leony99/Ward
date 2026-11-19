import { type FormEvent, useState } from 'react'
import type { Canal, CanalPedido, Projeto, TipoCanal } from '../api/tipos'
import { estiloCampo, Modal } from './Modal'

// Por onde o projeto avisa quando uma parte cai ou volta.
//
//   - E-mail: começa com o destino atual (o da conta, se nenhum foi escolhido). Sem mudança, o destino salvo
//     é mantido (destino nulo no pedido); vazio volta a usar o e-mail da conta.
//   - Discord: a tela nunca recebe o webhook inteiro (ele é um segredo), só o final dele, como dica.
//     Campo vazio = manter o webhook salvo.
//   - WhatsApp: aparece, mas desligado e com "em breve".
//   - "Enviar teste" usa o que já está salvo, por isso só aparece nos canais salvos como ligados.

interface Props {
  projeto: Projeto
  canais: Canal[]
  aoSalvar: (pedidos: CanalPedido[]) => Promise<void>
  aoTestar: (tipo: TipoCanal) => Promise<void>
  aoFechar: () => void
}

type ResultadoTeste = { ok: true } | { ok: false; mensagem: string } | 'enviando'

export function ModalNotificacoes({ projeto, canais, aoSalvar, aoTestar, aoFechar }: Props) {
  const salvo = (tipo: TipoCanal) => canais.find((c) => c.tipo === tipo)
  const emailInicial = salvo('EMAIL')?.destinoMascarado ?? ''

  const [ativo, setAtivo] = useState<Record<TipoCanal, boolean>>({
    EMAIL: salvo('EMAIL')?.ativo ?? false,
    DISCORD: salvo('DISCORD')?.ativo ?? false,
    WHATSAPP: false,
  })
  const [email, setEmail] = useState(emailInicial)
  const [webhook, setWebhook] = useState('')
  const [testes, setTestes] = useState<Partial<Record<TipoCanal, ResultadoTeste>>>({})
  const [erro, setErro] = useState<string | null>(null)
  const [salvando, setSalvando] = useState(false)

  const alternar = (tipo: TipoCanal) => setAtivo((a) => ({ ...a, [tipo]: !a[tipo] }))

  async function testar(tipo: TipoCanal) {
    setTestes((t) => ({ ...t, [tipo]: 'enviando' }))
    try {
      await aoTestar(tipo)
      setTestes((t) => ({ ...t, [tipo]: { ok: true } }))
    } catch (falha) {
      const mensagem = falha instanceof Error ? falha.message : 'Não foi possível enviar.'
      setTestes((t) => ({ ...t, [tipo]: { ok: false, mensagem } }))
    }
  }

  async function enviar(e: FormEvent) {
    e.preventDefault()
    if (salvando) return
    setErro(null)
    setSalvando(true)
    try {
      await aoSalvar([
        { tipo: 'EMAIL', ativo: ativo.EMAIL, destino: email.trim() === emailInicial ? null : email.trim() },
        { tipo: 'DISCORD', ativo: ativo.DISCORD, destino: webhook.trim() === '' ? null : webhook.trim() },
        { tipo: 'WHATSAPP', ativo: false, destino: null },
      ])
      aoFechar()
    } catch (falha) {
      setErro(falha instanceof Error ? falha.message : 'Não foi possível salvar.')
      setSalvando(false)
    }
  }

  const botaoTeste = (tipo: TipoCanal, nome: string) =>
    salvo(tipo)?.ativo ? (
      <div className="flex items-center gap-3">
        <button
          type="button"
          className="botao px-3.5 py-1.5 text-xs"
          aria-label={`Enviar teste por ${nome}`}
          disabled={testes[tipo] === 'enviando'}
          onClick={() => testar(tipo)}
        >
          {testes[tipo] === 'enviando' ? 'Enviando…' : 'Enviar teste'}
        </button>
        <ResultadoDoTeste resultado={testes[tipo]} />
      </div>
    ) : null

  return (
    <Modal
      titulo={`Notificações de ${projeto.nome}`}
      descricao="Quando uma parte cair (2 falhas seguidas) e quando ela voltar, o Ward avisa por aqui."
      aoFechar={aoFechar}
      largura="max-w-[560px]"
    >
      <form onSubmit={enviar} className="mt-5 grid">
        <LinhaCanal
          nome="E-mail"
          detalhe="Vazio = o e-mail da sua conta."
          ligado={ativo.EMAIL}
          aoAlternar={() => alternar('EMAIL')}
        >
          <input
            aria-label="E-mail de destino"
            className={estiloCampo}
            type="email"
            value={email}
            onChange={(e) => setEmail(e.target.value)}
            placeholder="voce@email.com"
          />
          {botaoTeste('EMAIL', 'E-mail')}
        </LinhaCanal>

        <LinhaCanal
          nome="Discord"
          detalhe="No canal do Discord: Editar canal → Integrações → Webhooks → Copiar URL."
          ligado={ativo.DISCORD}
          aoAlternar={() => alternar('DISCORD')}
        >
          <input
            aria-label="Webhook do Discord"
            className={estiloCampo}
            type="url"
            value={webhook}
            onChange={(e) => setWebhook(e.target.value)}
            placeholder={
              salvo('DISCORD')?.destinoMascarado
                ? `salvo: ${salvo('DISCORD')?.destinoMascarado} (vazio = manter)`
                : 'https://discord.com/api/webhooks/…'
            }
          />
          {botaoTeste('DISCORD', 'Discord')}
        </LinhaCanal>

        <LinhaCanal nome="WhatsApp" detalhe="Chega numa próxima versão." ligado={false} desativado emBreve />

        {erro && (
          <p role="alert" className="mt-4 border border-fora/45 bg-fora/10 px-3 py-2 text-sm text-fora">
            {erro}
          </p>
        )}

        <div className="mt-6 flex justify-end gap-2.5">
          <button type="button" className="botao" onClick={aoFechar}>
            Cancelar
          </button>
          <button type="submit" className="botao botao-cheio" disabled={salvando}>
            Salvar
          </button>
        </div>
      </form>
    </Modal>
  )
}

interface LinhaProps {
  nome: string
  detalhe: string
  ligado: boolean
  aoAlternar?: () => void
  desativado?: boolean
  emBreve?: boolean
  children?: React.ReactNode
}

// Um canal: nome, explicação, o interruptor e o destino (visível mesmo desligado, para preencher antes de ligar)
function LinhaCanal({ nome, detalhe, ligado, aoAlternar, desativado, emBreve, children }: LinhaProps) {
  return (
    <fieldset aria-label={nome} className={`m-0 grid gap-3 border-0 border-b border-linha px-0 py-4 ${desativado ? 'opacity-55' : ''}`}>
      <div className="flex items-start justify-between gap-4">
        <div>
          <p className="flex items-center gap-2 font-semibold">
            {nome}
            {emBreve && (
              <span className="rounded-full border border-violeta/50 px-2 py-0.5 text-[10px] font-semibold tracking-[0.12em] text-violeta uppercase">
                em breve
              </span>
            )}
          </p>
          <p className="mt-0.5 text-xs text-apagado">{detalhe}</p>
        </div>
        <Interruptor nome={nome} ligado={ligado} desativado={desativado} aoAlternar={aoAlternar} />
      </div>
      {children && <div className="grid gap-3">{children}</div>}
    </fieldset>
  )
}

function Interruptor({
  nome,
  ligado,
  desativado,
  aoAlternar,
}: {
  nome: string
  ligado: boolean
  desativado?: boolean
  aoAlternar?: () => void
}) {
  return (
    <button
      type="button"
      role="switch"
      aria-label={nome}
      aria-checked={ligado}
      disabled={desativado}
      onClick={aoAlternar}
      className={`relative h-6 w-11 shrink-0 rounded-full border transition-colors disabled:cursor-not-allowed ${
        ligado ? 'border-ciano bg-ciano/25' : 'border-linha bg-tinta/[0.04]'
      }`}
    >
      <span
        aria-hidden="true"
        className={`absolute top-1/2 size-4 -translate-y-1/2 rounded-full transition-[left,background-color] ${
          ligado ? 'left-[22px] bg-ciano' : 'left-[3px] bg-apagado'
        }`}
      />
    </button>
  )
}

function ResultadoDoTeste({ resultado }: { resultado: ResultadoTeste | undefined }) {
  if (resultado === undefined || resultado === 'enviando') return null
  return resultado.ok ? (
    <span className="text-xs text-no-ar">enviado ✓</span>
  ) : (
    <span className="text-xs text-fora">{resultado.mensagem}</span>
  )
}
