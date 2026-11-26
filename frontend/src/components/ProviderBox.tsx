import { useId, useState } from 'react'
import { useTranslation } from 'react-i18next'
import type { Product, Provider } from '../api/types'
import { ProductRow } from './ProductRow'
import { detailText, providerUp } from './status'

// A box of the map: a provider connected to the project (only its name: "Google Cloud") and its products as rows.
// Only products with a status (they can go down) show as rows; those Ward only knows exist (Secret Manager, a
// bucket…) are folded into one line at the end, "+ 2 more: Cloud Storage, Secret Manager", which opens them.
// Before its first read it says "checking…"; read without products, "no products found". A provider that could not
// be read gets a red border, "no access" and the reason; its products keep their last status, dimmed. One read with
// every product fine shows as up: a green border and "up" beside the count.
export function ProviderBox({ provider, now }: { provider: Provider; now: Date }) {
  const { t } = useTranslation()
  const watched = provider.products.filter((p) => p.status !== 'PRESENT')
  const others = provider.products.filter((p) => p.status === 'PRESENT')
  const up = providerUp(provider)

  return (
    <section
      aria-label={provider.name}
      data-unreachable={provider.unreachable}
      data-up={up}
      className={`min-w-0 border bg-ink/[0.02] p-2.5 transition-colors duration-500 ${
        provider.unreachable ? 'border-down/55 bg-down/[0.04]' : up ? 'border-up/40 bg-up/[0.03]' : 'border-line'
      }`}
    >
      <header className="mb-2 flex items-center justify-between gap-2 px-0.5 text-[10px] tracking-[0.16em] uppercase">
        <h3 className="truncate font-body text-[10.5px] font-bold tracking-[0.14em] text-ink">{provider.name}</h3>
        {provider.unreachable ? (
          <span className="font-semibold text-down">{t('box.noAccess')}</span>
        ) : (
          <span className="flex shrink-0 items-center gap-2">
            {up && <span className="font-semibold text-up">{t('box.up')}</span>}
            <span className="text-muted">{provider.products.length}</span>
          </span>
        )}
      </header>

      {provider.unreachable && provider.error && (
        <p className="mb-2 px-0.5 text-xs text-down">{detailText(provider.error, t)}</p>
      )}

      {provider.products.length > 0 ? (
        <>
          {watched.length > 0 && (
            <ul aria-label={t('box.products', { name: provider.name })} className="grid grid-cols-1 gap-1.5">
              {watched.map((product) => (
                <ProductRow key={product.id} product={product} now={now} dimmed={provider.unreachable} />
              ))}
            </ul>
          )}
          {others.length > 0 && (
            <OtherProducts provider={provider.name} products={others} now={now} dimmed={provider.unreachable} spaced={watched.length > 0} />
          )}
        </>
      ) : provider.inspectedAt === null ? (
        <p className="px-0.5 pb-0.5 text-xs text-cyan">{t('box.checking')}</p>
      ) : (
        <p className="px-0.5 pb-0.5 text-xs text-muted">{t('box.empty')}</p>
      )}
    </section>
  )
}

// "+ 2 more: Cloud Storage, Secret Manager": the products without a status, closed until clicked
function OtherProducts({ provider, products, now, dimmed, spaced }: {
  provider: string
  products: Product[]
  now: Date
  dimmed: boolean
  spaced: boolean
}) {
  const { t } = useTranslation()
  const [open, setOpen] = useState(false)
  const listId = useId()

  return (
    <div className={spaced ? 'mt-1.5' : undefined}>
      <button
        type="button"
        aria-expanded={open}
        aria-controls={listId}
        onClick={() => setOpen((o) => !o)}
        className="flex w-full items-center gap-2 px-1 py-1 text-left text-xs text-muted hover:text-soft"
      >
        <span aria-hidden="true" className={`inline-block transition-transform ${open ? 'rotate-90' : ''}`}>
          ›
        </span>
        <span className="min-w-0 truncate">
          {t('box.others', { count: products.length, names: products.map((p) => p.name).join(', ') })}
        </span>
      </button>
      {open && (
        <ul id={listId} aria-label={t('box.othersList', { name: provider })} className="mt-1 grid grid-cols-1 gap-1.5">
          {products.map((product) => (
            <ProductRow key={product.id} product={product} now={now} dimmed={dimmed} />
          ))}
        </ul>
      )}
    </div>
  )
}
