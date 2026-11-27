import { useId, useState } from 'react'
import { useTranslation } from 'react-i18next'
import { useProviders } from '../api/queries'
import { KeyCli, KeyNotes, KeySteps } from '../components/KeyInstructions'
import { ProviderTabs } from '../components/ProviderTabs'
import { panelProps } from '../components/tabs'
import { hasCli, hasKeyInstructions, stepsTitle } from '../components/keys'

// "How to get a key": choose a provider (the same tabs as the Providers page), see how to create its read-only key, in
// its console and with its CLI. The key itself is sent in the project's window, which checks it.

export function GetAKey() {
  const { t } = useTranslation()
  const providers = useProviders()
  const withKey = (providers.data ?? []).filter((p) => hasKeyInstructions(p.key))
  const [chosen, setChosen] = useState<string | null>(null)
  const current = withKey.find((p) => p.key === chosen) ?? withKey[0]
  const baseId = useId()

  return (
    <main className="mx-auto max-w-[1100px] px-[clamp(16px,4vw,56px)] pt-10 pb-24">
      <p className="eyebrow">
        <span>{t('how.eyebrow')}</span>
      </p>
      <h1 className="mt-3.5 text-[clamp(30px,4vw,46px)] leading-none">{t('how.keys.title')}</h1>
      <p className="mt-4 max-w-[68ch] text-soft">{t('how.keys.intro')}</p>

      {providers.isPending && <p className="mt-4 text-sm text-muted">{t('common.loading')}</p>}

      {current && (
        <div className="mt-10">
          <ProviderTabs
            items={withKey.map((p) => ({ key: p.key, name: p.name }))}
            current={current.key}
            onChoose={setChosen}
            label={t('providers.tabs')}
            idBase={baseId}
          />
        </div>
      )}

      {current && (
        <section {...panelProps(baseId, current.key)} className="mt-8 grid gap-8 md:grid-cols-2">
          <div className="grid content-start gap-3">
            <h2 className="font-body text-[15px] font-bold tracking-normal">{t(stepsTitle(current.key), { name: current.name })}</h2>
            <KeySteps provider={current.key} name={current.name} onPage />
          </div>
          {hasCli(current.key) && (
            <div className="grid content-start gap-3">
              <h2 className="font-body text-[15px] font-bold tracking-normal">{t('keys.cli', { tool: 'gcloud' })}</h2>
              <KeyCli provider={current.key} />
            </div>
          )}
          <div className="grid gap-2 md:col-span-2">
            <KeyNotes provider={current.key} />
            <p className="text-sm text-soft">
              {t(current.connectionForm === 'DIRECT' ? 'how.keys.sendConnection' : 'how.keys.send', { name: current.name })}
            </p>
          </div>
        </section>
      )}
    </main>
  )
}
