import type { Projeto } from '../api/tipos'
import { MarcaStatus } from './MarcaStatus'
import { totais } from './status'

// "6 no ar · 1 fora · 1 sem verificação", somando todos os projetos
export function Totais({ projetos }: { projetos: Projeto[] }) {
  const t = totais(projetos)
  return (
    <ul aria-label="Totais" className="mt-3 flex flex-wrap gap-4.5 text-[13px] text-suave">
      <li className="inline-flex items-center gap-2">
        <MarcaStatus status="NO_AR" />
        {t.noAr} no ar
      </li>
      <li className="inline-flex items-center gap-2">
        <MarcaStatus status="FORA" />
        {t.fora} fora
      </li>
      <li className="inline-flex items-center gap-2">
        <MarcaStatus status="SEM_VERIFICACAO" />
        {t.semVerificacao} sem verificação
      </li>
    </ul>
  )
}
