import { motion } from 'motion/react'
import { type ReactNode, useEffect, useId, useRef } from 'react'

// A base de todos os modais: fundo escuro, cartão de vidro, título, Esc ou clique fora fecham,
// o foco começa no primeiro campo e não escapa do modal com Tab.
interface Props {
  titulo: string
  descricao?: string
  aoFechar: () => void
  children: ReactNode
  largura?: string
}

const FOCAVEIS = 'a[href], button:not([disabled]), input:not([disabled]), select, textarea, [tabindex]:not([tabindex="-1"])'

export function Modal({ titulo, descricao, aoFechar, children, largura = 'max-w-[620px]' }: Props) {
  const idTitulo = useId()
  const caixa = useRef<HTMLDivElement>(null)
  // O Painel desenha de novo a cada segundo e passa um aoFechar novo a cada vez. O efeito abaixo roda só
  // ao abrir (senão puxaria o foco de volta para o primeiro campo todo segundo); o Esc usa sempre o mais recente.
  const fecharAtual = useRef(aoFechar)
  useEffect(() => {
    fecharAtual.current = aoFechar
  })

  useEffect(() => {
    const anterior = document.activeElement as HTMLElement | null
    const primeiro = caixa.current?.querySelector<HTMLElement>('input, textarea, select') ??
      caixa.current?.querySelector<HTMLElement>(FOCAVEIS)
    primeiro?.focus()

    function teclas(e: KeyboardEvent) {
      if (e.key === 'Escape') {
        fecharAtual.current()
        return
      }
      if (e.key !== 'Tab' || !caixa.current) return
      const focaveis = [...caixa.current.querySelectorAll<HTMLElement>(FOCAVEIS)]
      if (focaveis.length === 0) return
      const [inicio, fim] = [focaveis[0], focaveis[focaveis.length - 1]]
      if (e.shiftKey && document.activeElement === inicio) {
        e.preventDefault()
        fim.focus()
      } else if (!e.shiftKey && document.activeElement === fim) {
        e.preventDefault()
        inicio.focus()
      }
    }
    document.addEventListener('keydown', teclas)
    return () => {
      document.removeEventListener('keydown', teclas)
      anterior?.focus()
    }
  }, [])

  return (
    <motion.div
      className="fixed inset-0 z-40 grid place-items-center bg-fundo/70 p-4 backdrop-blur-sm"
      initial={{ opacity: 0 }}
      animate={{ opacity: 1 }}
      onMouseDown={(e) => {
        if (e.target === e.currentTarget) fecharAtual.current()
      }}
    >
      <motion.div
        ref={caixa}
        role="dialog"
        aria-modal="true"
        aria-labelledby={idTitulo}
        className={`vidro max-h-[calc(100vh-32px)] w-full overflow-auto bg-[#0b0b14]/90 p-7 ${largura}`}
        initial={{ opacity: 0, y: 18, filter: 'blur(6px)' }}
        animate={{ opacity: 1, y: 0, filter: 'blur(0px)' }}
        transition={{ duration: 0.45, ease: [0.16, 1, 0.3, 1] }}
      >
        <h2 id={idTitulo} className="text-[26px]">
          {titulo}
        </h2>
        {descricao && <p className="mt-1 text-sm text-suave">{descricao}</p>}
        {children}
      </motion.div>
    </motion.div>
  )
}

// Rótulo pequeno em maiúsculas sobre um campo com linha embaixo (como no rascunho).
// No campo, o foco aparece na linha que fica ciano (por isso sem o contorno padrão).
export const estiloRotulo = 'grid gap-1.5 text-[11px] tracking-[0.14em] text-apagado uppercase'
export const estiloCampo =
  'border-0 border-b border-linha bg-transparent py-2 text-base tracking-normal text-tinta normal-case outline-none transition-colors placeholder:text-apagado/60 focus:border-ciano focus-visible:outline-none'
