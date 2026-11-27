import { useTranslation } from 'react-i18next'
import { nothingTicked, type Resources } from './resources'

// Ticks the resources a provider's key reaches, by product (see resources.ts)
export function ResourcePicker({
  available,
  chosen,
  onChange,
}: {
  available: Resources
  chosen: Resources
  onChange: (chosen: Resources) => void
}) {
  const { t } = useTranslation()
  const toggle = (product: string, name: string) => {
    const names = chosen[product] ?? []
    onChange({ ...chosen, [product]: names.includes(name) ? names.filter((n) => n !== name) : [...names, name] })
  }

  return (
    <fieldset className="m-0 grid gap-3 rounded-lg border border-line/70 bg-night/50 p-3">
      <legend className="px-1 text-sm font-semibold text-ink">{t('resources.question')}</legend>
      {Object.entries(available).map(([product, names]) => (
        <div key={product} className="grid gap-1.5">
          <p className="text-[11px] tracking-[0.14em] text-muted uppercase">{t(`resources.products.${product}`, product)}</p>
          {names.map((name) => (
            <label key={name} className="flex items-center gap-2 text-sm text-soft">
              <input
                type="checkbox"
                checked={(chosen[product] ?? []).includes(name)}
                onChange={() => toggle(product, name)}
                className="accent-[var(--color-cyan)]"
              />
              {name}
            </label>
          ))}
        </div>
      ))}
      {Object.keys(available).length === 0 && <p className="text-xs text-muted">{t('resources.none')}</p>}
      {nothingTicked(chosen) && <p className="text-xs text-warn">{t('resources.tickOne')}</p>}
    </fieldset>
  )
}
