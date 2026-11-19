import { type FormEvent, useState } from 'react'
import type { Projeto } from '../api/tipos'
import { estiloCampo, estiloRotulo, Modal } from './Modal'

// Excluir apaga o projeto, as partes, o histórico e os canais, sem volta.
// Por isso pede o nome do projeto digitado antes de liberar o botão.
interface Props {
  projeto: Projeto
  aoConfirmar: () => Promise<void>
  aoFechar: () => void
}

export function ConfirmarExclusao({ projeto, aoConfirmar, aoFechar }: Props) {
  const [digitado, setDigitado] = useState('')
  const [erro, setErro] = useState<string | null>(null)
  const [excluindo, setExcluindo] = useState(false)
  const confere = digitado.trim() === projeto.nome

  async function enviar(e: FormEvent) {
    e.preventDefault()
    if (!confere || excluindo) return
    setErro(null)
    setExcluindo(true)
    try {
      await aoConfirmar()
      aoFechar()
    } catch (falha) {
      setErro(falha instanceof Error ? falha.message : 'Não foi possível excluir.')
      setExcluindo(false)
    }
  }

  return (
    <Modal
      titulo={`Excluir ${projeto.nome}?`}
      descricao="O projeto, as partes, o histórico e os canais de alerta serão apagados. Não dá para desfazer."
      aoFechar={aoFechar}
      largura="max-w-[460px]"
    >
      <form onSubmit={enviar} className="mt-5 grid gap-5">
        <label className={estiloRotulo}>
          Digite {projeto.nome} para confirmar
          <input className={estiloCampo} value={digitado} onChange={(e) => setDigitado(e.target.value)} autoComplete="off" />
        </label>

        {erro && (
          <p role="alert" className="border border-fora/45 bg-fora/10 px-3 py-2 text-sm text-fora">
            {erro}
          </p>
        )}

        <div className="flex justify-end gap-2.5">
          <button type="button" className="botao" onClick={aoFechar}>
            Cancelar
          </button>
          <button
            type="submit"
            className="botao border-fora/60 text-fora hover:border-fora hover:bg-fora hover:text-fundo"
            disabled={!confere || excluindo}
          >
            Excluir projeto
          </button>
        </div>
      </form>
    </Modal>
  )
}
