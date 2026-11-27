import { useId, useRef, useState, type KeyboardEvent } from 'react'
import { useTranslation } from 'react-i18next'
import { useProviders } from '../api/queries'
import type { CatalogCheck, ProviderInfo } from '../api/types'

// "Providers": one tab per provider Ward knows (with how many products it has). The chosen one shows how it connects
// (status page only, a read-only key or a direct connection), its status page, the checks on every product, and a
// table of what Ward watches, product by product: the status-page component it follows (layer 1) and the checks inside
// the project (layer 2), each with its colour. A search keeps only the products whose name or component matches; it
// starts empty for each provider. A note says what "background" is: what the provider creates by itself never turns
// a project red. It all comes from the backend's catalog (GET /api/providers), so a new provider shows up by itself.

export function Providers() {
  const { t } = useTranslation()
  const providers = useProviders()
  const list = providers.data ?? []
  const [chosen, setChosen] = useState<string | null>(null)
  const current = list.find((p) => p.key === chosen) ?? list[0]
  const tabs = useRef<(HTMLButtonElement | null)[]>([])
  const baseId = useId()

  // the arrows move between the tabs (and choose), as in any tab list
  function onKey(e: KeyboardEvent, index: number) {
    const step = e.key === 'ArrowRight' ? 1 : e.key === 'ArrowLeft' ? -1 : 0
    if (step === 0) return
    e.preventDefault()
    const next = (index + step + list.length) % list.length
    setChosen(list[next].key)
    tabs.current[next]?.focus()
  }

  return (
    <main className="mx-auto max-w-[1100px] px-[clamp(16px,4vw,56px)] pt-10 pb-24">
      <p className="eyebrow">
        <span>{t('how.eyebrow')}</span>
      </p>
      <h1 className="mt-3.5 text-[clamp(30px,4vw,46px)] leading-none">{t('providers.title')}</h1>
      <p className="mt-4 max-w-[68ch] text-soft">{t('providers.intro')}</p>
      <p className="mt-2 max-w-[68ch] text-sm text-muted">{t('providers.backgroundNote')}</p>

      {providers.isPending && <p className="mt-4 text-sm text-muted">{t('common.loading')}</p>}

      {current && (
        <>
          <div role="tablist" aria-label={t('providers.tabs')} className="mt-10 flex gap-1 overflow-x-auto border-b border-line">
            {list.map((p, i) => {
              const selected = p.key === current.key
              return (
                <button
                  key={p.key}
                  ref={(el) => {
                    tabs.current[i] = el
                  }}
                  type="button"
                  role="tab"
                  id={`${baseId}-tab-${p.key}`}
                  aria-selected={selected}
                  aria-controls={`${baseId}-panel`}
                  tabIndex={selected ? 0 : -1}
                  onClick={() => setChosen(p.key)}
                  onKeyDown={(e) => onKey(e, i)}
                  className={`-mb-px flex shrink-0 items-baseline gap-2 border-b-2 px-4 py-2.5 text-sm font-semibold whitespace-nowrap transition-colors ${
                    selected ? 'border-cyan text-ink' : 'border-transparent text-muted hover:text-ink'
                  }`}
                >
                  <span>{p.name}</span>
                  <span className={`text-xs font-normal ${selected ? 'text-cyan' : ''}`}>{p.catalog.products.length}</span>
                </button>
              )
            })}
          </div>
          <ProviderPanel key={current.key} provider={current} id={`${baseId}-panel`} labelledBy={`${baseId}-tab-${current.key}`} />
        </>
      )}
    </main>
  )
}

// "cloud sql" finds "Cloud SQL"; "clóud" finds "Cloud"
function plain(text: string) {
  return text.normalize('NFD').replace(/\p{Diacritic}/gu, '').toLowerCase()
}

function ProviderPanel({ provider, id, labelledBy }: { provider: ProviderInfo; id: string; labelledBy: string }) {
  const { t } = useTranslation()
  const everyId = useId()
  const [query, setQuery] = useState('')
  const { catalog } = provider
  const q = plain(query.trim())
  const shown = q
    ? catalog.products.filter((p) => plain(p.name).includes(q) || plain(p.statusComponent ?? '').includes(q))
    : catalog.products

  return (
    <section role="tabpanel" id={id} aria-labelledby={labelledBy} className="mt-6 grid gap-5">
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
                        <Checks checks={product.checks} />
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
