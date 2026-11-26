import type { ProductStatus } from '../api/types'

// The status mark (like Tesseract's markers):
//   up = solid mint diamond · down = solid red diamond, pulsing · sleeping = grey diamond, half filled ·
//   exists = grey circle (no status read) · checking = cyan outline, pulsing
const STYLE: Record<ProductStatus, string> = {
  UP: 'rotate-45 border-up bg-up shadow-[0_0_12px_rgb(156_255_200/0.55)]',
  DOWN: 'rotate-45 border-down bg-down shadow-[0_0_14px_rgb(255_107_129/0.7)]',
  SLEEPING: 'rotate-45 border-idle bg-idle/35',
  PRESENT: 'rounded-full border-idle bg-transparent',
  CHECKING: 'rotate-45 border-cyan bg-transparent animate-pulse',
}

export function StatusMark({ status }: { status: ProductStatus }) {
  return (
    <span aria-hidden="true" className={`relative inline-block size-2.5 shrink-0 border transition-colors duration-500 ${STYLE[status]}`}>
      {status === 'DOWN' && <span className="absolute -inset-px animate-ping border border-down" />}
    </span>
  )
}
