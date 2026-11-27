import { useTranslation } from 'react-i18next'
import type { Provider } from '../api/types'
import { ProductRow } from './ProductRow'
import { detailText, providerTone } from './status'

// A box of the map: a provider connected to the project (only its name: "Google Cloud") and its products, each a row
// with its status. Before its first read it says "checking…"; read without products, "no products found". A provider
// that could not be read gets a red border, "no access" and the reason; its products keep their last status, dimmed.
// Otherwise its colour follows its products (providerTone): every one up = green border and "up" beside the count; a
// warning and nothing down = yellow border and "warning"; anything else stays neutral (the rows say what is wrong).
const TONE = {
  up: { box: 'border-up/40 bg-up/[0.03]', label: 'text-up', text: 'box.up' },
  warn: { box: 'border-warn/45 bg-warn/[0.03]', label: 'text-warn', text: 'box.warning' },
  neutral: { box: 'border-line', label: '', text: null },
} as const

export function ProviderBox({ provider, now }: { provider: Provider; now: Date }) {
  const { t } = useTranslation()
  const tone = providerTone(provider)
  const style = TONE[tone]

  return (
    <section
      aria-label={provider.name}
      data-unreachable={provider.unreachable}
      data-tone={tone}
      className={`min-w-0 border bg-ink/[0.02] p-2.5 transition-colors duration-500 ${
        provider.unreachable ? 'border-down/55 bg-down/[0.04]' : style.box
      }`}
    >
      <header className="mb-2 flex items-center justify-between gap-2 px-0.5 text-[10px] tracking-[0.16em] uppercase">
        <h3 className="truncate font-body text-[10.5px] font-bold tracking-[0.14em] text-ink">{provider.name}</h3>
        {provider.unreachable ? (
          <span className="font-semibold text-down">{t('box.noAccess')}</span>
        ) : (
          <span className="flex shrink-0 items-center gap-2">
            {style.text && <span className={`font-semibold ${style.label}`}>{t(style.text)}</span>}
            <span className="text-muted">{provider.products.length}</span>
          </span>
        )}
      </header>

      {provider.unreachable && provider.error && (
        <p className="mb-2 px-0.5 text-xs text-down">{detailText(provider.error, t)}</p>
      )}

      {provider.products.length > 0 ? (
        <ul aria-label={t('box.products', { name: provider.name })} className="grid grid-cols-1 gap-1.5">
          {provider.products.map((product) => (
            <ProductRow key={product.id} product={product} now={now} dimmed={provider.unreachable} />
          ))}
        </ul>
      ) : provider.inspectedAt === null ? (
        <p className="px-0.5 pb-0.5 text-xs text-cyan">{t('box.checking')}</p>
      ) : (
        <p className="px-0.5 pb-0.5 text-xs text-muted">{t('box.empty')}</p>
      )}
    </section>
  )
}
