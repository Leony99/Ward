import { useId, useState } from 'react'
import { useTranslation } from 'react-i18next'
import type { Product } from '../api/types'
import { detailText, relativeTime, warningParts } from './status'
import { StatusMark } from './StatusMark'

// A row of a box: the status mark, the product's name (never a resource name), the number of resources in cyan when
// there are several, and on the right a short detail. A row with resources or a warning lights up and opens on click:
// the warning on top ("Notice from the provider" when it comes from the provider's status page, layer 1; "Warning" when
// it is about the project inside the provider, layer 2), then the resources' names.
export function ProductRow({ product, now, dimmed }: { product: Product; now: Date; dimmed: boolean }) {
  const { t } = useTranslation()
  const [open, setOpen] = useState(false)
  const panelId = useId()
  const noteId = useId()
  const hasResources = product.resources.length > 0
  const warning = product.status === 'WARNING' && product.detail ? warningParts(product.detail, t) : null
  const opens = hasResources || warning !== null

  const content = (
    <>
      <StatusMark status={product.status} />
      <span className="min-w-0 flex-1 truncate text-left text-[14px] font-semibold">
        {product.name}
        {product.resources.length > 1 && <span className="ml-1.5 text-xs font-semibold text-cyan">{product.resources.length}</span>}
      </span>
      <RowDetail product={product} now={now} />
    </>
  )
  const row = `flex w-full items-center gap-2.5 border px-3 py-2 transition-colors duration-500 ${TONE[product.status]}`

  return (
    <li data-status={product.status} className={dimmed ? 'min-w-0 opacity-50' : 'min-w-0'}>
      {opens ? (
        <button
          type="button"
          aria-expanded={open}
          aria-controls={panelId}
          onClick={() => setOpen((o) => !o)}
          className={`${row} ${HOVER[product.status]}`}
        >
          {content}
        </button>
      ) : (
        <div className={row}>{content}</div>
      )}
      {opens && open && (
        <div id={panelId} className="border-x border-b border-line">
          {warning && (
            <div role="note" aria-labelledby={noteId} className="grid gap-0.5 border-b border-line px-3 py-2 last:border-b-0">
              <span id={noteId} className="text-[10px] font-semibold tracking-[0.14em] text-warn uppercase">
                {warning.title}
              </span>
              <span className="text-xs leading-snug text-soft">{warning.text}</span>
            </div>
          )}
          {hasResources && (
            <ul aria-label={t('box.resources', { name: product.name })} className="px-3 py-1.5 font-mono text-xs text-soft">
              {product.resources.map((r) => (
                <li key={r} className="py-0.5 break-all">
                  {r}
                </li>
              ))}
            </ul>
          )}
        </div>
      )}
    </li>
  )
}

const TONE = {
  UP: 'border-up/30',
  DOWN: 'border-down/55 bg-down/[0.07]',
  WARNING: 'border-warn/45 bg-warn/[0.05]',
  CHECKING: 'border-line',
} as const

// A row that opens its resources lights up under the pointer. Each colour gets its own, stronger tint: a yellow or red
// row already has a tint, and swapping it for a neutral one of the same strength would look like nothing happened.
const HOVER = {
  UP: 'hover:bg-ink/[0.05]',
  DOWN: 'hover:bg-down/[0.14]',
  WARNING: 'hover:bg-warn/[0.12]',
  CHECKING: 'hover:bg-ink/[0.05]',
} as const

function RowDetail({ product, now }: { product: Product; now: Date }) {
  const { t } = useTranslation()
  const base = 'max-w-36 shrink-0 truncate text-right text-[11px] whitespace-nowrap'
  const detail = product.detail ? detailText(product.detail, t) : undefined

  switch (product.status) {
    case 'DOWN':
      return (
        <span className={`${base} font-mono text-down`} title={detail}>
          {detail ?? relativeTime(product.checkedAt, now, t)}
        </span>
      )
    case 'UP':
      // the status, like the other rows; what is behind it (revision, last ok) on hover
      return (
        <span className={`${base} text-up`} title={detail ?? t('product.ok', { time: relativeTime(product.checkedAt, now, t) })}>
          {t('product.up')}
        </span>
      )
    case 'WARNING':
      // the status; the warning itself shows when the row is opened
      return (
        <span className={`${base} text-warn`}>{t('product.warning')}</span>
      )
    case 'CHECKING':
      return <span className={`${base} text-cyan`}>{t('product.checking')}</span>
  }
}
