import { useTranslation } from 'react-i18next'

// What goes inside a layer's card (where it comes from, its title, what it does; layer 2 also lists its two kinds of
// product), the same on Providers ("How the two layers work") and on How Ward works ("How a provider is checked")
export function LayerCard({ layer }: { layer: 'layer1' | 'layer2' }) {
  const { t } = useTranslation()
  return (
    <>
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
    </>
  )
}
