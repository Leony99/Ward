import { useId, useState } from 'react'
import { useTranslation } from 'react-i18next'
import type { Product, Provider } from '../api/types'
import { detailText, providerTone, warningParts } from './status'

// A box of the map: a provider connected to the project (only its name: "Google Cloud") and its status. The products
// themselves never show as rows: a box all up is just the provider and "up". When a product is down or has a warning,
// only its name shows, on one line (red or yellow), and clicking the box itself (it lights up under the pointer, no
// arrow) opens it: each of those products with its warning ("Notice from the provider" for layer 1, "Notice in the
// provider" for layer 2) or its reason ("Down"), its resources, and "background" when the provider made it by itself;
// a second click closes it again. The click is a button stretched over the whole box (the content above it lets the
// pointer through), so the heading and the lists keep their meaning for screen readers. Before its first read it says
// "checking…"; read without products, "no products found". A provider that could not be read gets a red border, "no
// access" and the reason; its products keep their last status, dimmed. Its colour follows its products
// (providerTone): all up = green; a warning and nothing down = yellow; a product down = red; still checking = neutral.
const TONE = {
  up: { box: 'border-up/40 bg-up/[0.03]', label: 'text-up', text: 'box.up' },
  warn: { box: 'border-warn/45 bg-warn/[0.03]', label: 'text-warn', text: 'box.warning' },
  down: { box: 'border-down/55 bg-down/[0.04]', label: 'text-down', text: 'box.down' },
  neutral: { box: 'border-line', label: '', text: null },
} as const

export function ProviderBox({ provider }: { provider: Provider }) {
  const { t } = useTranslation()
  const [open, setOpen] = useState(false)
  const panelId = useId()
  const tone = providerTone(provider)
  const style = TONE[tone]
  const problems = provider.products.filter((p) => p.status === 'DOWN' || p.status === 'WARNING')
  const hover = problems.some((p) => p.status === 'DOWN') ? 'hover:bg-down/[0.08]' : 'hover:bg-warn/[0.08]'

  return (
    <section
      aria-label={provider.name}
      data-unreachable={provider.unreachable}
      data-tone={tone}
      className={`relative min-w-0 border bg-ink/[0.02] transition-colors duration-500 ${
        provider.unreachable ? 'border-down/55 bg-down/[0.04]' : style.box
      }`}
    >
      {problems.length > 0 && (
        <button
          type="button"
          aria-expanded={open}
          aria-controls={panelId}
          aria-label={t(open ? 'box.hideWarnings' : 'box.showWarnings', { name: provider.name })}
          onClick={() => setOpen((o) => !o)}
          className={`absolute inset-0 cursor-pointer transition-colors duration-200 focus-visible:outline-2 focus-visible:outline-cyan ${hover}`}
        />
      )}
      <div className="pointer-events-none relative p-2.5">
        <header className="flex items-center justify-between gap-2 px-0.5 text-[10px] tracking-[0.16em] uppercase">
          <h3 className="truncate font-body text-[10.5px] font-bold tracking-[0.14em] text-ink">{provider.name}</h3>
          <span className="flex shrink-0 items-center gap-1.5">
            {provider.unreachable ? (
              <span className="font-semibold text-down">{t('box.noAccess')}</span>
            ) : (
              style.text && <span className={`font-semibold ${style.label}`}>{t(style.text)}</span>
            )}
          </span>
        </header>

        {provider.unreachable && provider.error && (
          <p className="mt-2 px-0.5 text-xs text-down">{detailText(provider.error, t)}</p>
        )}

        {problems.length > 0 && !open && (
          <ul aria-label={t('box.problems', { name: provider.name })} className="mt-1.5 flex flex-wrap gap-x-3 gap-y-0.5 px-0.5 text-xs">
            {problems.map((product) => (
              <li key={product.id} data-problem={product.status} className={product.status === 'DOWN' ? 'text-down' : 'text-warn'}>
                {product.name}
              </li>
            ))}
          </ul>
        )}
        {problems.length > 0 && open && (
          <ul id={panelId} aria-label={t('box.problems', { name: provider.name })}
            className={`mt-2 grid gap-1.5 ${provider.unreachable ? 'opacity-50' : ''}`}>
            {problems.map((product) => (
              <Problem key={product.id} product={product} />
            ))}
          </ul>
        )}

        {provider.products.length === 0 &&
          (provider.inspectedAt === null ? (
            <p className="mt-2 px-0.5 pb-0.5 text-xs text-cyan">{t('box.checking')}</p>
          ) : (
            <p className="mt-2 px-0.5 pb-0.5 text-xs text-muted">{t('box.empty')}</p>
          ))}
      </div>
    </section>
  )
}

// A product with a problem, opened: its name, then the warning or the reason, then its resources
function Problem({ product }: { product: Product }) {
  const { t } = useTranslation()
  const noteId = useId()
  const down = product.status === 'DOWN'
  const note = down
    ? { title: t('box.downTitle'), text: product.detail ? detailText(product.detail, t) : null }
    : product.detail
      ? warningParts(product.detail, t)
      : { title: t('warningTitle.project'), text: null }

  return (
    <li data-problem={product.status} className={`border ${down ? 'border-down/55 bg-down/[0.07]' : 'border-warn/45 bg-warn/[0.05]'}`}>
      <p className={`px-3 pt-2 text-[14px] font-semibold ${down ? 'text-down' : 'text-warn'}`}>
        {product.name}
        {product.background && (
          <span className="ml-2 text-[10px] font-normal tracking-[0.14em] text-muted uppercase">{t('box.background')}</span>
        )}
      </p>
      <div role="note" aria-labelledby={noteId} className="grid gap-0.5 px-3 pt-1 pb-2">
        <span id={noteId} className={`text-[10px] font-semibold tracking-[0.14em] uppercase ${down ? 'text-down' : 'text-warn'}`}>
          {note.title}
        </span>
        {note.text && <span className="text-xs leading-snug text-soft">{note.text}</span>}
      </div>
      {product.resources.length > 0 && (
        <ul aria-label={t('box.resources', { name: product.name })} className="border-t border-line px-3 py-1.5 font-mono text-xs text-soft">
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
