import { type ChangeEvent, useId, useState } from 'react'
import { Trans, useTranslation } from 'react-i18next'
import type { KeyCheck } from '../api/types'
import { detailText } from './status'

// The guide shown when a provider needs a key (today, Google Cloud): how to create a read-only key in the person's own
// project, then the key itself (the downloaded file, or pasted) and "Check key". Ward's answer is the account the key
// belongs to, or why it was refused (translated). Only a checked key can be used. The key goes back to the modal only
// through onUse, and the backend checks it again when the project is saved.

// The same setup as commands (PROJECT is the person's project id)
const GCLOUD = `gcloud services enable cloudasset.googleapis.com cloudresourcemanager.googleapis.com cloudbilling.googleapis.com \\
  --project=PROJECT
gcloud iam service-accounts create ward-reader --project=PROJECT
for role in cloudasset.viewer run.viewer cloudscheduler.viewer browser; do
  gcloud projects add-iam-policy-binding PROJECT \\
    --member=serviceAccount:ward-reader@PROJECT.iam.gserviceaccount.com --role=roles/$role
done
gcloud iam service-accounts keys create ward-key.json \\
  --iam-account=ward-reader@PROJECT.iam.gserviceaccount.com`

const ASSET_API = 'https://console.cloud.google.com/apis/library/cloudasset.googleapis.com'
const RESOURCE_MANAGER_API = 'https://console.cloud.google.com/apis/library/cloudresourcemanager.googleapis.com'
const BILLING_API = 'https://console.cloud.google.com/apis/library/cloudbilling.googleapis.com'

interface Props {
  name: string
  provider: string
  // true when it replaces the key of a provider already connected
  replacing: boolean
  onCheck: (provider: string, credentials: string) => Promise<KeyCheck>
  onUse: (credentials: string, account: string) => void
  onCancel: () => void
}

export function ProviderKeyGuide({ name, provider, replacing, onCheck, onUse, onCancel }: Props) {
  const { t } = useTranslation()
  const titleId = useId()
  const [credentials, setCredentials] = useState('')
  const [checking, setChecking] = useState(false)
  const [result, setResult] = useState<KeyCheck | null>(null)
  const [failure, setFailure] = useState<string | null>(null)

  const changeKey = (text: string) => {
    setCredentials(text)
    setResult(null)
  }

  async function readFile(e: ChangeEvent<HTMLInputElement>) {
    const file = e.target.files?.[0]
    if (file) changeKey(await file.text())
  }

  async function check() {
    setChecking(true)
    setFailure(null)
    try {
      setResult(await onCheck(provider, credentials.trim()))
    } catch (error) {
      setFailure(error instanceof Error ? error.message : t('errors.generic'))
    } finally {
      setChecking(false)
    }
  }

  const accepted = result !== null && result.problems.length === 0 && result.account !== null
  const code = 'rounded bg-night/70 px-1 font-mono text-[12px] text-soft'
  const link = 'text-cyan underline underline-offset-2'

  return (
    <section aria-labelledby={titleId} className="grid gap-3 rounded-lg border border-cyan/35 bg-cyan/[0.03] p-4">
      <h3 id={titleId} className="font-body text-[15px] font-bold tracking-normal">
        {t('guide.title', { name })}
      </h3>
      <p className="text-sm text-soft">{t('guide.intro')}</p>

      <ol className="grid list-decimal gap-1.5 pl-5 text-sm text-soft marker:text-cyan">
        <li>
          {t('guide.step1')}{' '}
          <a href={ASSET_API} target="_blank" rel="noreferrer" className={link}>
            {t('guide.step1Asset')}
          </a>
          {' · '}
          <a href={RESOURCE_MANAGER_API} target="_blank" rel="noreferrer" className={link}>
            {t('guide.step1ResourceManager')}
          </a>
          {' · '}
          <a href={BILLING_API} target="_blank" rel="noreferrer" className={link}>
            {t('guide.step1Billing')}
          </a>
        </li>
        <li>
          <Trans i18nKey="guide.step2" components={{ code: <code className={code} /> }} />
        </li>
        <li>
          <Trans i18nKey="guide.step3" components={{ b: <strong className="font-semibold text-ink" /> }} />
        </li>
        <li>{t('guide.step4')}</li>
        <li>{t('guide.step5')}</li>
      </ol>

      <details className="text-xs text-muted">
        <summary className="text-soft">{t('guide.commands')}</summary>
        <pre className="mt-2 overflow-x-auto rounded bg-night/80 p-3 font-mono text-[11.5px] leading-relaxed text-soft">{GCLOUD}</pre>
      </details>
      <p className="text-xs text-muted">{t('guide.organization')}</p>

      <label className="grid gap-1.5 text-[11px] tracking-[0.14em] text-muted uppercase">
        {t('guide.file')}
        <input type="file" accept=".json,application/json" onChange={readFile} className="text-xs tracking-normal normal-case text-soft file:mr-3 file:rounded-full file:border file:border-line file:bg-transparent file:px-3 file:py-1 file:text-soft" />
      </label>
      <label className="grid gap-1.5 text-[11px] tracking-[0.14em] text-muted uppercase">
        {t('guide.paste')}
        <textarea
          value={credentials}
          onChange={(e) => changeKey(e.target.value)}
          rows={3}
          spellCheck={false}
          autoComplete="off"
          className="rounded border border-line bg-night/60 p-2 font-mono text-xs tracking-normal normal-case text-soft outline-none focus:border-cyan"
        />
      </label>
      <p className="text-xs text-muted">{t('guide.stored')}</p>

      {result && result.problems.length > 0 && (
        <ul role="alert" className="grid gap-1 rounded-lg border border-down/45 bg-down/10 px-3 py-2 text-sm text-down">
          {result.problems.map((p, i) => (
            <li key={i}>{detailText(p, t)}</li>
          ))}
        </ul>
      )}
      {failure && (
        <p role="alert" className="rounded-lg border border-down/45 bg-down/10 px-3 py-2 text-sm text-down">
          {failure}
        </p>
      )}
      {accepted && <p className="text-sm text-up">{t('guide.accepted', { account: result.account })}</p>}

      <div className="flex flex-wrap justify-end gap-2.5">
        <button type="button" className="btn" onClick={onCancel}>
          {t('common.cancel')}
        </button>
        {accepted ? (
          <button type="button" className="btn btn-solid" onClick={() => onUse(credentials.trim(), result.account!)}>
            {replacing ? t('guide.use') : t('guide.connect')}
          </button>
        ) : (
          <button type="button" className="btn btn-solid" disabled={checking || credentials.trim() === ''} onClick={check}>
            {checking ? t('guide.checking') : t('guide.check')}
          </button>
        )}
      </div>
    </section>
  )
}
