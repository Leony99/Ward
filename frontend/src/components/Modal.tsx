import { motion } from 'motion/react'
import { type ReactNode, useEffect, useId, useRef } from 'react'

// The base of every modal: dark backdrop, glass card, title; Esc or a click outside closes it,
// focus starts on the first field and does not leave the modal with Tab.
interface Props {
  title: string
  description?: string
  onClose: () => void
  children: ReactNode
  width?: string
}

const FOCUSABLE = 'a[href], button:not([disabled]), input:not([disabled]), select, textarea, [tabindex]:not([tabindex="-1"])'

export function Modal({ title, description, onClose, children, width = 'max-w-[620px]' }: Props) {
  const titleId = useId()
  const box = useRef<HTMLDivElement>(null)
  // The Dashboard renders again every second and passes a new onClose each time. The effect below runs only on
  // open (otherwise it would pull focus back to the first field every second); Esc always uses the latest one.
  const latestClose = useRef(onClose)
  useEffect(() => {
    latestClose.current = onClose
  })

  useEffect(() => {
    const previous = document.activeElement as HTMLElement | null
    const first = box.current?.querySelector<HTMLElement>('input, textarea, select') ??
      box.current?.querySelector<HTMLElement>(FOCUSABLE)
    first?.focus()

    function keys(e: KeyboardEvent) {
      if (e.key === 'Escape') {
        latestClose.current()
        return
      }
      if (e.key !== 'Tab' || !box.current) return
      const focusable = [...box.current.querySelectorAll<HTMLElement>(FOCUSABLE)]
      if (focusable.length === 0) return
      const [start, end] = [focusable[0], focusable[focusable.length - 1]]
      if (e.shiftKey && document.activeElement === start) {
        e.preventDefault()
        end.focus()
      } else if (!e.shiftKey && document.activeElement === end) {
        e.preventDefault()
        start.focus()
      }
    }
    document.addEventListener('keydown', keys)
    return () => {
      document.removeEventListener('keydown', keys)
      previous?.focus()
    }
  }, [])

  return (
    <motion.div
      className="fixed inset-0 z-40 grid place-items-center bg-night/70 p-4 backdrop-blur-sm"
      initial={{ opacity: 0 }}
      animate={{ opacity: 1 }}
      onMouseDown={(e) => {
        if (e.target === e.currentTarget) latestClose.current()
      }}
    >
      <motion.div
        ref={box}
        role="dialog"
        aria-modal="true"
        aria-labelledby={titleId}
        className={`glass max-h-[calc(100vh-32px)] w-full overflow-auto bg-[#0b0b14]/90 p-7 ${width}`}
        initial={{ opacity: 0, y: 18, filter: 'blur(6px)' }}
        animate={{ opacity: 1, y: 0, filter: 'blur(0px)' }}
        transition={{ duration: 0.45, ease: [0.16, 1, 0.3, 1] }}
      >
        <h2 id={titleId} className="text-[26px]">
          {title}
        </h2>
        {description && <p className="mt-1 text-sm text-soft">{description}</p>}
        {children}
      </motion.div>
    </motion.div>
  )
}

// A form section: a soft panel instead of a dividing line, so sections never look like the fields (which are lines).
// (A channel in NotificationsModal uses the same shape, with a cyan border while it is on.)
// min-w-0: a fieldset is otherwise as wide as its widest content, so a long line inside (an account) would not truncate
// and the modal would scroll sideways.
export const panelStyle = 'min-w-0 rounded-xl border border-line bg-ink/[0.025] p-4 sm:p-5'
// The section's title, marked by a cyan dot
export const legendStyle =
  "mb-3 flex items-center gap-2 p-0 text-[11px] font-semibold tracking-[0.14em] text-soft uppercase before:size-1.5 before:rounded-full before:bg-cyan before:content-['']"

// Small uppercase label above a field with a line underneath (as in the sketch).
// On the field, focus shows as the line turning cyan (hence no default outline).
export const labelStyle = 'grid gap-1.5 text-[11px] tracking-[0.14em] text-muted uppercase'
export const fieldStyle =
  'border-0 border-b border-line bg-transparent py-2 text-base tracking-normal text-ink normal-case outline-none transition-colors placeholder:text-muted/60 focus:border-cyan focus-visible:outline-none'
