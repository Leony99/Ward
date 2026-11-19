import type { EstiloSeta } from './status'

// A seta entre duas partes. "fluxo" tem um pulso ciano descendo; "quebrada" é tracejada em vermelho.
const LINHA: Record<EstiloSeta, string> = {
  fluxo: 'bg-linha',
  neutra: 'bg-linha',
  quebrada: 'bg-[repeating-linear-gradient(var(--color-fora)_0_3px,transparent_3px_6px)]',
}

export function Seta({ estilo }: { estilo: EstiloSeta }) {
  return (
    <div data-seta={estilo} aria-hidden="true" className={`relative mx-auto h-6 w-px ${LINHA[estilo]}`}>
      {estilo === 'fluxo' && (
        <span className="absolute -left-px h-2 w-[3px] animate-[fluxo_1.8s_linear_infinite] bg-ciano shadow-[0_0_8px_var(--color-ciano)]" />
      )}
      <span
        className={`absolute bottom-0 -left-1 size-[7px] rotate-45 border-r border-b ${estilo === 'quebrada' ? 'border-fora' : 'border-apagado'}`}
      />
    </div>
  )
}
