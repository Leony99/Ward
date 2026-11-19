import type { StatusParte } from '../api/tipos'

// O losango de status (como os marcadores do Tesseract):
//   no ar = menta cheio · fora = vermelho cheio, pulsando · sem verificação = contorno cinza · verificando = contorno ciano
const ESTILO: Record<StatusParte, string> = {
  NO_AR: 'border-no-ar bg-no-ar shadow-[0_0_12px_rgb(156_255_200/0.55)]',
  FORA: 'border-fora bg-fora shadow-[0_0_14px_rgb(255_107_129/0.7)]',
  SEM_VERIFICACAO: 'border-dormindo bg-transparent',
  VERIFICANDO: 'border-ciano bg-transparent animate-pulse',
}

export function MarcaStatus({ status }: { status: StatusParte }) {
  return (
    <span aria-hidden="true" className={`relative inline-block size-2.5 shrink-0 rotate-45 border transition-colors duration-500 ${ESTILO[status]}`}>
      {status === 'FORA' && <span className="absolute -inset-px animate-ping border border-fora" />}
    </span>
  )
}
