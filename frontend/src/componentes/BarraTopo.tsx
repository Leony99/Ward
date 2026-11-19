import { chamar } from '../api/cliente'
import { useEu } from '../api/projetos'
import { Marca } from './Marca'

// Barra fixa no topo: o logo, quem está logado e o botão de sair.
export function BarraTopo() {
  const eu = useEu()
  const nome = eu.data?.nome ?? eu.data?.email ?? ''

  async function sair() {
    try {
      await chamar('POST', '/api/sair')
    } finally {
      window.location.assign('/entrar')
    }
  }

  return (
    <header className="sticky top-0 z-30 flex items-center justify-between gap-4 border-b border-linha bg-[linear-gradient(180deg,rgb(5_5_10/0.92),rgb(5_5_10/0.6))] px-[clamp(16px,4vw,56px)] py-4 backdrop-blur-md">
      <Marca />
      <div className="flex items-center gap-3 text-sm text-suave">
        <span className="hidden sm:inline">{nome}</span>
        {eu.data?.avatarUrl ? (
          <img src={eu.data.avatarUrl} alt="" className="size-7.5 rounded-full" />
        ) : (
          <span
            aria-hidden="true"
            className="grid size-7.5 place-items-center rounded-full bg-[linear-gradient(135deg,var(--color-ciano),var(--color-violeta))] text-xs font-bold text-fundo"
          >
            {nome.charAt(0).toUpperCase()}
          </span>
        )}
        <button type="button" onClick={sair} className="text-[13px] text-apagado hover:text-ciano">
          Sair
        </button>
      </div>
    </header>
  )
}
