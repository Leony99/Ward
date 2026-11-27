import { useId, useState } from 'react'
import { useTranslation } from 'react-i18next'
import { useProviders } from '../api/queries'
import type { CatalogCheck, CatalogProduct, ProviderInfo } from '../api/types'
import { ProviderTabs } from '../components/ProviderTabs'
import { panelProps } from '../components/tabs'

// "Providers": first how the two layers work, for every provider (layer 1 the provider's public status page; layer 2
// the project, products with a state or without). Then one tab per provider Ward knows (with how many products it has;
// the same tabs as "How to get a key"). Every tab is laid out the same way: how it connects and its status page; how
// that provider is checked, in three steps (how its products are found, layer 1, layer 2); how many products have a
// state; the checks on every product; and a table of what Ward watches, product by product — the status-page component
// it follows (layer 1) and layer 2: "with a state" (its values, in their colours) or "no state" (exists + no incident).
// A search keeps only the products whose name or component matches; it starts empty for each provider. A note says
// what "background" is. It all comes from the backend's catalog (GET /api/providers), so a new provider shows up by
// itself.

export function Providers() {
  const { t } = useTranslation()
  const providers = useProviders()
  const list = providers.data ?? []
  const [chosen, setChosen] = useState<string | null>(null)
  const current = list.find((p) => p.key === chosen) ?? list[0]
  const baseId = useId()

  return (
    <main className="mx-auto max-w-[1100px] px-[clamp(16px,4vw,56px)] pt-10 pb-24">
      <p className="eyebrow">
        <span>{t('how.eyebrow')}</span>
      </p>
      <h1 className="mt-3.5 text-[clamp(30px,4vw,46px)] leading-none">{t('providers.title')}</h1>
      <p className="mt-4 max-w-[68ch] text-soft">{t('providers.intro')}</p>

      <LayersSection />

      {providers.isPending && <p className="mt-4 text-sm text-muted">{t('common.loading')}</p>}

      {current && (
        <div className="mt-12">
          <ProviderTabs
            items={list.map((p) => ({ key: p.key, name: p.name, count: p.catalog.products.length }))}
            current={current.key}
            onChoose={setChosen}
            label={t('providers.tabs')}
            idBase={baseId}
          />
          <ProviderPanel key={current.key} provider={current} idBase={baseId} />
        </div>
      )}
    </main>
  )
}

// The two layers, the same for every provider
function LayersSection() {
  const { t } = useTranslation()
  const titleId = useId()
  return (
    <section aria-labelledby={titleId} className="mt-10">
      <h2 id={titleId} className="text-2xl">
        {t('providers.layers.title')}
      </h2>
      <div className="mt-4 grid gap-2 md:grid-cols-2">
        {(['layer1', 'layer2'] as const).map((layer) => (
          <div key={layer} className="grid content-start gap-2 border border-line bg-glass p-4">
            <p className="text-[11px] tracking-[0.14em] text-muted uppercase">{t(`providers.layers.${layer}.source`)}</p>
            <h3 className="font-body text-[15px] font-bold tracking-normal">{t(`providers.layers.${layer}.title`)}</h3>
            <p className="text-sm text-soft">{t(`providers.layers.${layer}.text`)}</p>
            {layer === 'layer2' && (
              <ul className="grid gap-1 text-sm text-soft">
                <li>
                  <span className="mr-2 text-[10px] font-semibold tracking-[0.14em] text-cyan uppercase">{t('providers.withState')}</span>
                  {t('providers.layers.withState')}
                </li>
                <li>
                  <span className="mr-2 text-[10px] font-semibold tracking-[0.14em] text-muted uppercase">{t('providers.noState')}</span>
                  {t('providers.layers.noState')}
                </li>
              </ul>
            )}
          </div>
        ))}
      </div>
      <p className="mt-3 max-w-[68ch] text-sm text-muted">{t('providers.backgroundNote')}</p>
    </section>
  )
}

const STEPS = ['find', 'layer1', 'layer2'] as const

// How one provider is checked, in the same three steps for every provider
function HowChecked({ provider }: { provider: ProviderInfo }) {
  const { t } = useTranslation()
  return (
    <ol aria-label={t('providers.how.label', { name: provider.name })} className="grid gap-2 md:grid-cols-3">
      {STEPS.map((step, i) => (
        <li key={step} className="grid content-start gap-1.5 border border-line p-4">
          <p className="font-mono text-xs text-cyan">{String(i + 1).padStart(2, '0')}</p>
          <h3 className="font-body text-[15px] font-bold tracking-normal">{t(`providers.how.${step}`)}</h3>
          <p className="text-sm text-soft">{t(`providers.byProvider.${provider.key}.${step}`, { defaultValue: '' })}</p>
        </li>
      ))}
    </ol>
  )
}

// "cloud sql" finds "Cloud SQL"; "clóud" finds "Cloud"
function plain(text: string) {
  return text.normalize('NFD').replace(/\p{Diacritic}/gu, '').toLowerCase()
}

function ProviderPanel({ provider, idBase }: { provider: ProviderInfo; idBase: string }) {
  const { t } = useTranslation()
  const everyId = useId()
  const [query, setQuery] = useState('')
  const { catalog } = provider
  const q = plain(query.trim())
  const shown = q
    ? catalog.products.filter((p) => plain(p.name).includes(q) || plain(p.statusComponent ?? '').includes(q))
    : catalog.products
  const withState = catalog.products.filter((p) => (p.states ?? []).length > 0).length

  return (
    <section {...panelProps(idBase, provider.key)} className="mt-6 grid gap-5">
      <div className="flex flex-wrap items-baseline gap-x-4 gap-y-1">
        <span className="text-[11px] tracking-[0.14em] text-cyan uppercase">{t(`providers.form.${provider.connectionForm}`)}</span>
        {catalog.statusPage && (
          <span className="text-sm text-muted">
            {t('providers.statusPage')}{' '}
            <a href={catalog.statusPage} target="_blank" rel="noreferrer" className="text-cyan underline underline-offset-2">
              {new URL(catalog.statusPage).hostname.replace(/^www\./, '')}
            </a>
          </span>
        )}
      </div>

      <HowChecked provider={provider} />

      {catalog.products.some((p) => p.states != null) && (
        <p className="text-sm text-soft">
          {t('providers.stateCount', { with: withState, without: catalog.products.length - withState })}
        </p>
      )}

      {catalog.everyProduct.length > 0 && (
        <div className="grid gap-1.5">
          <p id={everyId} className="text-[11px] tracking-[0.14em] text-muted uppercase">
            {t('providers.everyProduct')}
          </p>
          <Checks checks={catalog.everyProduct} labelledBy={everyId} />
        </div>
      )}

      {catalog.products.length > 0 && (
        <div className="grid gap-3">
          <div className="flex flex-wrap items-center justify-between gap-3">
            <input
              type="search"
              value={query}
              onChange={(e) => setQuery(e.target.value)}
              aria-label={t('providers.search', { name: provider.name })}
              placeholder={t('providers.searchPlaceholder')}
              className="w-full max-w-xs border border-line bg-transparent px-3 py-2 text-sm placeholder:text-muted focus:border-cyan focus:outline-none"
            />
            {q && (
              <span className="text-xs text-muted" aria-live="polite">
                {t('providers.count', { shown: shown.length, total: catalog.products.length })}
              </span>
            )}
          </div>

          {shown.length === 0 ? (
            <p className="py-4 text-sm text-muted">{t('providers.noMatch', { query: query.trim() })}</p>
          ) : (
            <div className="overflow-x-auto">
              <table className="w-full min-w-[560px] border-collapse text-left text-sm">
                <thead>
                  <tr className="border-b border-line text-[11px] tracking-[0.14em] text-muted uppercase">
                    <th scope="col" className="py-2 pr-4 font-normal">
                      {t('providers.columns.product')}
                    </th>
                    <th scope="col" className="py-2 pr-4 font-normal">
                      {t('providers.columns.layer1')}
                    </th>
                    <th scope="col" className="py-2 font-normal">
                      {t('providers.columns.layer2')}
                    </th>
                  </tr>
                </thead>
                <tbody>
                  {shown.map((product) => (
                    <tr key={product.name} className="border-b border-line/60 align-top">
                      <th scope="row" className="py-2.5 pr-4 font-semibold whitespace-nowrap">
                        {product.name}
                      </th>
                      <td className="py-2.5 pr-4 text-soft">{product.statusComponent}</td>
                      <td className="py-2.5">
                        <Layer2 product={product} />
                      </td>
                    </tr>
                  ))}
                </tbody>
              </table>
            </div>
          )}
        </div>
      )}
    </section>
  )
}

// Layer 2 of a product: its checks; or, where the provider splits its products by state, "with a state" and the
// values its resources can be in (each in its colour), or "no state" and what makes it up
function Layer2({ product }: { product: CatalogProduct }) {
  const { t } = useTranslation()
  if (product.states == null) {
    return <Checks checks={product.checks} />
  }
  const tag = 'text-[10px] font-semibold tracking-[0.14em] uppercase'
  if (product.states.length === 0) {
    return (
      <div className="grid gap-1">
        <span className={`${tag} text-muted`}>{t('providers.noState')}</span>
        <span className="text-soft">{t('providers.noStateText')}</span>
      </div>
    )
  }
  return (
    <div className="grid gap-1.5">
      <span className={`${tag} text-cyan`}>{t('providers.withState')}</span>
      <ul aria-label={t('providers.statesOf', { name: product.name })} className="flex flex-wrap gap-x-3 gap-y-1">
        {product.states.map((s) => (
          <li key={s.value} data-status={s.status} className="flex items-baseline gap-1.5 font-mono text-xs text-soft">
            <span aria-hidden="true" className={`inline-block size-2 shrink-0 translate-y-[-1px] rotate-45 ${MARK[s.status]}`} />
            <span>{s.value}</span>
          </li>
        ))}
      </ul>
    </div>
  )
}

// Each check with a small diamond in its colour (red: it stops the project; yellow: a warning; green: up)
const MARK = {
  DOWN: 'bg-down',
  WARNING: 'bg-warn',
  UP: 'bg-up',
} as const

function Checks({ checks, labelledBy }: { checks: CatalogCheck[]; labelledBy?: string }) {
  const { t } = useTranslation()
  return (
    <ul aria-labelledby={labelledBy} className="grid gap-1">
      {checks.map((check) => (
        <li key={check.code} data-status={check.status} className="flex items-baseline gap-2 text-soft">
          <span aria-hidden="true" className={`inline-block size-2 shrink-0 translate-y-[-1px] rotate-45 ${MARK[check.status]}`} />
          <span>{t(check.code)}</span>
        </li>
      ))}
    </ul>
  )
}
