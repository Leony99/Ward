import { type ChangeEvent, useId, useState } from 'react'
import { useTranslation } from 'react-i18next'
import type { ConnectionForm, KeyCheck } from '../api/types'
import { KeyCli, KeyNotes, KeySteps } from './KeyInstructions'
import { guideWords, hasCli } from './keys'
import { ResourcePicker } from './ResourcePicker'
import { nothingTicked, type Resources, tickedOnly } from './resources'
import { detailText } from './status'

// The guide shown when a provider needs a key (Google Cloud, Cloudflare) or a connection string (Neon): how to create
// it, read-only, in the person's own project, account or database, then the key itself (Google's downloaded file, or
// pasted) and "Check key" — or, for a direct connection, "Check connection" (the words follow the connection form). Ward's answer is
// the account the key belongs to, or why it was refused (translated). Only a checked key can be used; for a provider
// whose key reaches a whole account (Cloudflare), at least one of its resources must also be ticked. The key goes back to the modal only
// through onUse, and the backend checks it again when the project is saved. The steps themselves are KeyInstructions',
// shared with the "How it works" page.

interface Props {
  name: string
  provider: string
  // true when it replaces the key of a provider already connected
  replacing: boolean
  // the key reaches more than the project (Cloudflare): after the check, its resources are ticked
  choosesResources?: boolean
  // a key, or a direct connection (a connection string): only the words change
  form?: ConnectionForm
  // the resources ticked before (replacing a key), kept when they still exist
  chosenBefore?: Resources | null
  onCheck: (provider: string, credentials: string) => Promise<KeyCheck>
  onUse: (credentials: string, account: string, resources: Resources | null) => void
  onCancel: () => void
}

export function ProviderKeyGuide({
  name,
  provider,
  replacing,
  choosesResources = false,
  form,
  chosenBefore = null,
  onCheck,
  onUse,
  onCancel,
}: Props) {
  const { t } = useTranslation()
  const titleId = useId()
  const [credentials, setCredentials] = useState('')
  const [checking, setChecking] = useState(false)
  const [result, setResult] = useState<KeyCheck | null>(null)
  const [failure, setFailure] = useState<string | null>(null)
  const [chosen, setChosen] = useState<Resources>({})
  const words = guideWords(form)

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
      const answer = await onCheck(provider, credentials.trim())
      setResult(answer)
      // a replaced key keeps the resources ticked before that it still reaches
      const before = chosenBefore ?? {}
      setChosen(
        Object.fromEntries(
          Object.entries(answer.resources ?? {}).map(([product, names]) => [
            product,
            names.filter((n) => (before[product] ?? []).includes(n)),
          ]),
        ),
      )
    } catch (error) {
      setFailure(error instanceof Error ? error.message : t('errors.generic'))
    } finally {
      setChecking(false)
    }
  }

  const accepted = result !== null && result.problems.length === 0 && result.account !== null
  const mustTick = accepted && choosesResources && nothingTicked(chosen)

  return (
    <section aria-labelledby={titleId} className="grid min-w-0 grid-cols-1 gap-3 rounded-lg border border-cyan/35 bg-cyan/[0.03] p-4">
      <h3 id={titleId} className="font-body text-[15px] font-bold tracking-normal">
        {t('guide.title', { name })}
      </h3>
      <p className="text-sm text-soft">{t(`${words}.intro`)}</p>

      <KeySteps provider={provider} name={name} />

      {hasCli(provider) && (
        <details className="text-xs text-muted">
          <summary className="text-soft">{t('guide.commands')}</summary>
          <div className="mt-2">
            <KeyCli provider={provider} />
          </div>
        </details>
      )}
      <KeyNotes provider={provider} />

      {/* Google's key is a downloaded JSON file; a Cloudflare token is only pasted */}
      {provider === 'google-cloud' && (
        <label className="grid gap-1.5 text-[11px] tracking-[0.14em] text-muted uppercase">
          {t('guide.file')}
          <input type="file" accept=".json,application/json" onChange={readFile} className="w-full min-w-0 text-xs tracking-normal normal-case text-soft file:mr-3 file:rounded-full file:border file:border-line file:bg-transparent file:px-3 file:py-1 file:text-soft" />
        </label>
      )}
      <label className="grid gap-1.5 text-[11px] tracking-[0.14em] text-muted uppercase">
        {t(`${words}.paste`)}
        <textarea
          value={credentials}
          onChange={(e) => changeKey(e.target.value)}
          rows={3}
          spellCheck={false}
          autoComplete="off"
          className="rounded border border-line bg-night/60 p-2 font-mono text-xs tracking-normal normal-case text-soft outline-none focus:border-cyan"
        />
      </label>
      <p className="text-xs text-muted">{t(`${words}.stored`)}</p>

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
      {accepted && <p className="text-sm text-up">{t(`${words}.accepted`, { account: result.account })}</p>}
      {accepted && choosesResources && (
        <ResourcePicker available={result.resources ?? {}} chosen={chosen} onChange={setChosen} />
      )}

      <div className="flex flex-wrap justify-end gap-2.5">
        <button type="button" className="btn" onClick={onCancel}>
          {t('common.cancel')}
        </button>
        {accepted ? (
          <button
            type="button"
            className="btn btn-solid"
            disabled={mustTick}
            onClick={() => onUse(credentials.trim(), result.account!, choosesResources ? tickedOnly(chosen) : null)}
          >
            {replacing ? t(`${words}.use`) : t('guide.connect')}
          </button>
        ) : (
          <button type="button" className="btn btn-solid" disabled={checking || credentials.trim() === ''} onClick={check}>
            {checking ? t('guide.checking') : t(`${words}.check`)}
          </button>
        )}
      </div>
    </section>
  )
}
