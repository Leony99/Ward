import type { ComponentStatus } from '../api/types'

// The status diamond (like Tesseract's markers):
//   up = solid mint · down = solid red, pulsing · unmonitored = grey outline · checking = cyan outline
const STYLE: Record<ComponentStatus, string> = {
  UP: 'border-up bg-up shadow-[0_0_12px_rgb(156_255_200/0.55)]',
  DOWN: 'border-down bg-down shadow-[0_0_14px_rgb(255_107_129/0.7)]',
  UNMONITORED: 'border-idle bg-transparent',
  CHECKING: 'border-cyan bg-transparent animate-pulse',
}

export function StatusMark({ status }: { status: ComponentStatus }) {
  return (
    <span aria-hidden="true" className={`relative inline-block size-2.5 shrink-0 rotate-45 border transition-colors duration-500 ${STYLE[status]}`}>
      {status === 'DOWN' && <span className="absolute -inset-px animate-ping border border-down" />}
    </span>
  )
}
