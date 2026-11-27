import { Trans, useTranslation } from 'react-i18next'
import { stepsTitle } from './keys'

// How to create a provider's read-only key: in the provider's console (KeySteps) and with its CLI (KeyCli), each
// command explained. Used by the guide in the project's window and by the "How it works" page, so both say the same.
// Today only Google Cloud has a key; a provider without instructions here shows nothing.

// Google Cloud's commands, one per step (PROJECT is the person's project id)
const GCLOUD = [
  {
    command: `gcloud services enable cloudasset.googleapis.com cloudresourcemanager.googleapis.com cloudbilling.googleapis.com \\
  --project=PROJECT`,
    explains: 'keys.google.cli.apis',
  },
  { command: 'gcloud iam service-accounts create ward-reader --project=PROJECT', explains: 'keys.google.cli.account' },
  {
    command: `for role in cloudasset.viewer run.viewer cloudscheduler.viewer browser; do
  gcloud projects add-iam-policy-binding PROJECT \\
    --member=serviceAccount:ward-reader@PROJECT.iam.gserviceaccount.com --role=roles/$role
done`,
    explains: 'keys.google.cli.roles',
  },
  {
    command: `gcloud iam service-accounts keys create ward-key.json \\
  --iam-account=ward-reader@PROJECT.iam.gserviceaccount.com`,
    explains: 'keys.google.cli.key',
  },
] as const

const ASSET_API = 'https://console.cloud.google.com/apis/library/cloudasset.googleapis.com'
const RESOURCE_MANAGER_API = 'https://console.cloud.google.com/apis/library/cloudresourcemanager.googleapis.com'
const BILLING_API = 'https://console.cloud.google.com/apis/library/cloudbilling.googleapis.com'

// Neon: a user that can only read, created with SQL in the database the app uses
const NEON_CONSOLE = 'https://console.neon.tech'
const NEON_SQL = `CREATE ROLE ward_reader WITH LOGIN PASSWORD 'PASSWORD';
GRANT SELECT ON flyway_schema_history TO ward_reader;`
const NEON_STRING = 'postgresql://ward_reader:PASSWORD@HOST/DATABASE'

const link = 'text-cyan underline underline-offset-2'
const block = 'mt-1.5 overflow-x-auto rounded bg-night/80 p-3 font-mono text-[11.5px] leading-relaxed text-soft'
const code = 'rounded bg-night/70 px-1 font-mono text-[12px] text-soft'

// Cloudflare's token: a custom token with only Read permissions, on one account
const CLOUDFLARE_TOKENS = 'https://dash.cloudflare.com/profile/api-tokens'

// The steps in the provider's console. onPage: on the "How to get a key" page, where there is nowhere to send the key,
// the last step says where it goes instead of "send it here".
export function KeySteps({ provider, name, onPage = false }: { provider: string; name: string; onPage?: boolean }) {
  const { t } = useTranslation()
  if (provider === 'cloudflare') return <CloudflareSteps name={name} onPage={onPage} />
  if (provider === 'neon') return <NeonSteps name={name} onPage={onPage} />
  if (provider !== 'google-cloud') return null
  return (
    <ol aria-label={t('keys.console', { name })} className="grid list-decimal gap-1.5 pl-5 text-sm text-soft marker:text-cyan">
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
      <li>{t(onPage ? 'keys.step5Page' : 'guide.step5')}</li>
    </ol>
  )
}

function CloudflareSteps({ name, onPage }: { name: string; onPage: boolean }) {
  const { t } = useTranslation()
  const strong = <strong className="font-semibold text-ink" />
  return (
    <ol aria-label={t(stepsTitle('cloudflare'), { name })} className="grid list-decimal gap-1.5 pl-5 text-sm text-soft marker:text-cyan">
      <li>
        {t('keys.cloudflare.step1')}{' '}
        <a href={CLOUDFLARE_TOKENS} target="_blank" rel="noreferrer" className={link}>
          {t('keys.cloudflare.step1Link')}
        </a>
      </li>
      <li>
        <Trans i18nKey="keys.cloudflare.step2" components={{ b: strong, br: <br /> }} />
      </li>
      <li>
        <Trans i18nKey="keys.cloudflare.step3" components={{ b: strong }} />
      </li>
      <li>
        <Trans i18nKey="keys.cloudflare.step4" components={{ b: strong }} />
      </li>
      <li>{t(onPage ? 'keys.cloudflare.step5Page' : 'keys.cloudflare.step5')}</li>
    </ol>
  )
}

function NeonSteps({ name, onPage }: { name: string; onPage: boolean }) {
  const { t } = useTranslation()
  const strong = <strong className="font-semibold text-ink" />
  return (
    <ol aria-label={t(stepsTitle('neon'), { name })} className="grid list-decimal gap-1.5 pl-5 text-sm text-soft marker:text-cyan">
      <li>
        {t('keys.neon.step1')}{' '}
        <a href={NEON_CONSOLE} target="_blank" rel="noreferrer" className={link}>
          {t('keys.neon.step1Link')}
        </a>
      </li>
      <li>
        <Trans i18nKey="keys.neon.step2" components={{ b: strong }} />
        <pre className={block}>
          <code>{NEON_SQL}</code>
        </pre>
        <p className="mt-1.5">
          <Trans i18nKey="keys.neon.step2Note" components={{ b: strong }} />
        </p>
      </li>
      <li>{t('keys.neon.step3')}</li>
      <li>
        {t(onPage ? 'keys.neon.step4Page' : 'keys.neon.step4')}
        <pre className={block}>
          <code>{NEON_STRING}</code>
        </pre>
      </li>
    </ol>
  )
}

// The same with the provider's CLI: where to run it, then each command with what it does
export function KeyCli({ provider }: { provider: string }) {
  const { t } = useTranslation()
  if (provider !== 'google-cloud') return null
  return (
    <div className="grid gap-3">
      <p className="text-sm text-soft">{t('keys.google.cli.where')}</p>
      <ol aria-label={t('keys.cli', { tool: 'gcloud' })} className="grid list-decimal gap-3 pl-5 text-sm text-soft marker:text-cyan">
        {GCLOUD.map((step) => (
          <li key={step.explains} className="grid gap-1.5">
            <p>{t(step.explains)}</p>
            <pre className="overflow-x-auto rounded bg-night/80 p-3 font-mono text-[11.5px] leading-relaxed text-soft">
              <code>{step.command}</code>
            </pre>
          </li>
        ))}
      </ol>
    </div>
  )
}

// A note that applies whichever way the key is made
export function KeyNotes({ provider }: { provider: string }) {
  const { t } = useTranslation()
  if (provider === 'cloudflare') return <p className="text-xs text-muted">{t('keys.cloudflare.note')}</p>
  if (provider === 'neon') return <p className="text-xs text-muted">{t('keys.neon.note')}</p>
  if (provider !== 'google-cloud') return null
  return <p className="text-xs text-muted">{t('guide.organization')}</p>
}
