import type { Parte } from '../api/tipos'
import { MarcaStatus } from './MarcaStatus'
import { tempoRelativo } from './status'

// Uma caixa do mapa: o losango de status, o provedor e o nome, e à direita o que a última verificação disse.
const BORDA = {
  NO_AR: 'border-no-ar/30',
  FORA: 'border-fora/55 bg-fora/[0.07]',
  SEM_VERIFICACAO: 'border-dashed border-linha',
  VERIFICANDO: 'border-linha',
} as const

export function ParteNo({ parte, agora }: { parte: Parte; agora: Date }) {
  return (
    <div
      data-status={parte.status}
      className={`grid grid-cols-[auto_1fr_auto] items-center gap-3 border bg-tinta/[0.03] px-3.5 py-3 transition-colors duration-500 ${BORDA[parte.status]}`}
    >
      <MarcaStatus status={parte.status} />
      <div className="min-w-0">
        {parte.provedorRotulo && (
          <p className="truncate text-[10px] tracking-[0.16em] text-apagado uppercase">{parte.provedorRotulo}</p>
        )}
        <h3 className="truncate font-texto text-[15px] font-semibold tracking-normal">{parte.nome}</h3>
      </div>
      <Detalhe parte={parte} agora={agora} />
    </div>
  )
}

function Detalhe({ parte, agora }: { parte: Parte; agora: Date }) {
  const base = 'text-right font-mono text-xs whitespace-nowrap'
  const pequeno = 'block font-texto text-[11px] text-apagado'

  switch (parte.status) {
    case 'NO_AR':
      return (
        <p className={`${base} text-suave`}>
          <span>{parte.latenciaMs} ms</span>
          <span className={pequeno}>HTTP {parte.codigoHttp}</span>
        </p>
      )
    case 'FORA':
      return (
        <p className={`${base} text-fora`} title={parte.erro ?? undefined}>
          {/* o erro pode ser longo ("conexão recusada"): corta com "…" e mostra inteiro ao passar o mouse */}
          <span className="block max-w-36 truncate">{parte.codigoHttp ? `HTTP ${parte.codigoHttp}` : parte.erro}</span>
          <span className={pequeno}>{tempoRelativo(parte.verificadoEm, agora)}</span>
        </p>
      )
    case 'SEM_VERIFICACAO':
      return <p className="text-right text-xs whitespace-nowrap text-apagado">sem verificação</p>
    case 'VERIFICANDO':
      return <p className="text-right text-xs whitespace-nowrap text-ciano">verificando…</p>
  }
}
