import { useId, useState } from 'react'
import { useTranslation } from 'react-i18next'
import type { Product } from '../api/types'
import { detailText, relativeTime } from './status'
import { StatusMark } from './StatusMark'

// A row of a box: the status mark, the product's name (never a resource name), the number of resources in cyan when
// there are several, and on the right a short detail. A row with resources opens their names on click.
export function ProductRow({ product, now, dimmed }: { product: Product; now: Date; dimmed: boolean }) {
  const { t } = useTranslation()
  const [open, setOpen] = useState(false)
  const listId = useId()
  const hasResources = product.resources.length > 0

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
  const row = `flex w-full items-center gap-2.5 border px-3 py-2 transition-colors duration-500 ${BORDER[product.status]}`

  return (
    <li data-status={product.status} className={dimmed ? 'min-w-0 opacity-50' : 'min-w-0'}>
      {hasResources ? (
        <button
          type="button"
          aria-expanded={open}
          aria-controls={listId}
          onClick={() => setOpen((o) => !o)}
          className={`${row} hover:bg-ink/[0.05]`}
        >
          {content}
        </button>
      ) : (
        <div className={row}>{content}</div>
      )}
      {hasResources && open && (
        <ul id={listId} aria-label={t('box.resources', { name: product.name })} className="border-x border-b border-line px-3 py-1.5 font-mono text-xs text-soft">
          {product.resources.map((r) => (
            <li key={r} className="py-0.5 break-all">
              {r}
            </li>
          ))}
        </ul>
      )}
    </li>
  )
}

const BORDER = {
  UP: 'border-up/30',
  DOWN: 'border-down/55 bg-down/[0.07]',
  WARNING: 'border-warn/45 bg-warn/[0.05]',
  CHECKING: 'border-line',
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
      // the status; the warning itself (from the provider) on hover
      return (
        <span className={`${base} text-warn`} title={detail}>
          {t('product.warning')}
        </span>
      )
    case 'CHECKING':
      return <span className={`${base} text-cyan`}>{t('product.checking')}</span>
  }
}
