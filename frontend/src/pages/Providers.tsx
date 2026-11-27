import { useId } from 'react'
import { useTranslation } from 'react-i18next'
import { useProviders } from '../api/queries'
import type { CatalogCheck, ProviderInfo } from '../api/types'

// "Providers": for each provider Ward knows, how it connects (status page only, a read-only key or a direct
// connection), its status page, and what Ward watches, product by product: the status-page component it follows
// (layer 1) and the checks inside the project (layer 2), each with its colour. It all comes from the backend's catalog
// (GET /api/providers), so a new provider shows up here by itself.

export function Providers() {
  const { t } = useTranslation()
  const providers = useProviders()

  return (
    <main className="mx-auto max-w-[1100px] px-[clamp(16px,4vw,56px)] pt-10 pb-24">
      <p className="eyebrow">
        <span>{t('how.eyebrow')}</span>
      </p>
      <h1 className="mt-3.5 text-[clamp(30px,4vw,46px)] leading-none">{t('providers.title')}</h1>
      <p className="mt-4 max-w-[68ch] text-soft">{t('providers.intro')}</p>

      {providers.isPending && <p className="mt-4 text-sm text-muted">{t('common.loading')}</p>}

      <div className="mt-10 grid gap-12">
        {(providers.data ?? []).map((p) => (
          <ProviderSection key={p.key} provider={p} />
        ))}
      </div>
    </main>
  )
}

function ProviderSection({ provider }: { provider: ProviderInfo }) {
  const { t } = useTranslation()
  const titleId = useId()
  const everyId = useId()
  const { catalog } = provider

  return (
    <section aria-labelledby={titleId} className="grid gap-4">
      <div className="flex flex-wrap items-baseline gap-x-4 gap-y-1">
        <h2 id={titleId} className="text-2xl">
          {provider.name}
        </h2>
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
              {catalog.products.map((product) => (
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
