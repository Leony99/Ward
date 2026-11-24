import { type FormEvent, type ReactNode, useState } from 'react'
import { useTranslation } from 'react-i18next'
import type { Channel, ChannelRequest, ChannelType, Project, ReportMode } from '../api/types'
import { fieldStyle, legendStyle, Modal, panelStyle } from './Modal'

// Where the project's report goes (the channels) and when (the report mode).
//
//   - Report: only when a component goes down or comes back up (CHANGES), or after every scheduled check (ALWAYS).
//     Saved through its own call, and only when it changed.
//   - E-mail: starts with the current target (the account's, if none was chosen). Unchanged, the saved target
//     is kept (null target in the request); empty goes back to the account e-mail.
//   - Discord: the screen never receives the whole webhook (it is a secret), only its end, as a hint.
//     Empty field = keep the saved webhook.
//   - WhatsApp: shown, but off and marked "soon".
//   - "Send test" uses what is already saved, so it only shows on channels saved as active.

interface Props {
  project: Project
  channels: Channel[]
  onSave: (requests: ChannelRequest[]) => Promise<void>
  onTest: (type: ChannelType) => Promise<void>
  onSaveReportMode: (mode: ReportMode) => Promise<void>
  onClose: () => void
}

type TestResult = { ok: true } | { ok: false; message: string } | 'sending'

export function NotificationsModal({ project, channels, onSave, onTest, onSaveReportMode, onClose }: Props) {
  const { t } = useTranslation()
  const saved = (type: ChannelType) => channels.find((c) => c.type === type)
  const initialEmail = saved('EMAIL')?.maskedTarget ?? ''

  const [active, setActive] = useState<Record<ChannelType, boolean>>({
    EMAIL: saved('EMAIL')?.active ?? false,
    DISCORD: saved('DISCORD')?.active ?? false,
    WHATSAPP: false,
  })
  const [reportMode, setReportMode] = useState<ReportMode>(project.reportMode)
  const [email, setEmail] = useState(initialEmail)
  const [webhook, setWebhook] = useState('')
  const [tests, setTests] = useState<Partial<Record<ChannelType, TestResult>>>({})
  const [error, setError] = useState<string | null>(null)
  const [saving, setSaving] = useState(false)

  const toggle = (type: ChannelType) => setActive((a) => ({ ...a, [type]: !a[type] }))

  async function test(type: ChannelType) {
    setTests((r) => ({ ...r, [type]: 'sending' }))
    try {
      await onTest(type)
      setTests((r) => ({ ...r, [type]: { ok: true } }))
    } catch (failure) {
      const message = failure instanceof Error ? failure.message : t('errors.couldNotSend')
      setTests((r) => ({ ...r, [type]: { ok: false, message } }))
    }
  }

  async function submit(e: FormEvent) {
    e.preventDefault()
    if (saving) return
    setError(null)
    setSaving(true)
    try {
      await onSave([
        { type: 'EMAIL', active: active.EMAIL, target: email.trim() === initialEmail ? null : email.trim() },
        { type: 'DISCORD', active: active.DISCORD, target: webhook.trim() === '' ? null : webhook.trim() },
        { type: 'WHATSAPP', active: false, target: null },
      ])
      if (reportMode !== project.reportMode) await onSaveReportMode(reportMode)
      onClose()
    } catch (failure) {
      setError(failure instanceof Error ? failure.message : t('errors.couldNotSave'))
      setSaving(false)
    }
  }

  const testButton = (type: ChannelType, name: string) =>
    saved(type)?.active ? (
      <div className="flex items-center gap-3">
        <button
          type="button"
          className="btn px-3.5 py-1.5 text-xs"
          aria-label={t('notifications.sendTestVia', { channel: name })}
          disabled={tests[type] === 'sending'}
          onClick={() => test(type)}
        >
          {tests[type] === 'sending' ? t('notifications.sending') : t('notifications.sendTest')}
        </button>
        <TestOutcome result={tests[type]} />
      </div>
    ) : null

  const maskedWebhook = saved('DISCORD')?.maskedTarget

  return (
    <Modal
      title={t('notifications.title', { name: project.name })}
      description={t('notifications.description')}
      onClose={onClose}
      width="max-w-[560px]"
    >
      <form onSubmit={submit} className="mt-5 grid gap-3">
        <fieldset className={`m-0 grid gap-2.5 ${panelStyle}`}>
          <legend className={`${legendStyle} float-left w-full`}>{t('report.legend')}</legend>
          {(['CHANGES', 'ALWAYS'] as const).map((mode) => (
            <label key={mode} className="inline-flex items-center gap-2 text-sm">
              <input
                type="radio"
                name="report-mode"
                className="size-3.5 accent-[var(--color-cyan)]"
                checked={reportMode === mode}
                onChange={() => setReportMode(mode)}
              />
              {mode === 'CHANGES' ? t('report.changes') : t('report.always')}
            </label>
          ))}
          <p className="text-xs text-muted">{t('report.hint')}</p>
        </fieldset>

        <ChannelRow
          name={t('notifications.email')}
          hint={t('notifications.emailHint')}
          on={active.EMAIL}
          onToggle={() => toggle('EMAIL')}
        >
          <input
            aria-label={t('notifications.emailTarget')}
            className={fieldStyle}
            type="email"
            value={email}
            onChange={(e) => setEmail(e.target.value)}
            placeholder={t('notifications.emailPlaceholder')}
          />
          {testButton('EMAIL', t('notifications.email'))}
        </ChannelRow>

        <ChannelRow
          name={t('notifications.discord')}
          hint={t('notifications.discordHint')}
          on={active.DISCORD}
          onToggle={() => toggle('DISCORD')}
        >
          <input
            aria-label={t('notifications.discordWebhook')}
            className={fieldStyle}
            type="url"
            value={webhook}
            onChange={(e) => setWebhook(e.target.value)}
            placeholder={
              maskedWebhook ? t('notifications.discordSaved', { masked: maskedWebhook }) : 'https://discord.com/api/webhooks/…'
            }
          />
          {testButton('DISCORD', t('notifications.discord'))}
        </ChannelRow>

        <ChannelRow name={t('notifications.whatsapp')} hint={t('notifications.whatsappHint')} on={false} disabled soon />

        {error && (
          <p role="alert" className="mt-1 rounded-lg border border-down/45 bg-down/10 px-3 py-2 text-sm text-down">
            {error}
          </p>
        )}

        <div className="mt-3 flex justify-end gap-2.5">
          <button type="button" className="btn" onClick={onClose}>
            {t('common.cancel')}
          </button>
          <button type="submit" className="btn btn-solid" disabled={saving}>
            {t('common.save')}
          </button>
        </div>
      </form>
    </Modal>
  )
}

interface RowProps {
  name: string
  hint: string
  on: boolean
  onToggle?: () => void
  disabled?: boolean
  soon?: boolean
  children?: ReactNode
}

// A channel: name, explanation, the switch and the target (visible even when off, to fill in before turning it on)
function ChannelRow({ name, hint, on, onToggle, disabled, soon, children }: RowProps) {
  const { t } = useTranslation()
  return (
    <fieldset
      aria-label={name}
      className={`m-0 grid gap-3 rounded-xl border p-4 transition-colors sm:p-5 ${
        on ? 'border-cyan/40 bg-cyan/[0.035]' : 'border-line bg-ink/[0.025]'
      } ${disabled ? 'opacity-55' : ''}`}
    >
      <div className="flex items-start justify-between gap-4">
        <div>
          <p className="flex items-center gap-2 font-semibold">
            {name}
            {soon && (
              <span className="rounded-full border border-violet/50 px-2 py-0.5 text-[10px] font-semibold tracking-[0.12em] text-violet uppercase">
                {t('notifications.soon')}
              </span>
            )}
          </p>
          <p className="mt-0.5 text-xs text-muted">{hint}</p>
        </div>
        <Toggle name={name} on={on} disabled={disabled} onToggle={onToggle} />
      </div>
      {children && <div className="grid gap-3">{children}</div>}
    </fieldset>
  )
}

function Toggle({ name, on, disabled, onToggle }: { name: string; on: boolean; disabled?: boolean; onToggle?: () => void }) {
  return (
    <button
      type="button"
      role="switch"
      aria-label={name}
      aria-checked={on}
      disabled={disabled}
      onClick={onToggle}
      className={`relative h-6 w-11 shrink-0 rounded-full border transition-colors disabled:cursor-not-allowed ${
        on ? 'border-cyan bg-cyan/25' : 'border-line bg-ink/[0.04]'
      }`}
    >
      <span
        aria-hidden="true"
        className={`absolute top-1/2 size-4 -translate-y-1/2 rounded-full transition-[left,background-color] ${
          on ? 'left-[22px] bg-cyan' : 'left-[3px] bg-muted'
        }`}
      />
    </button>
  )
}

function TestOutcome({ result }: { result: TestResult | undefined }) {
  const { t } = useTranslation()
  if (result === undefined || result === 'sending') return null
  return result.ok ? (
    <span className="text-xs text-up">{t('notifications.sent')}</span>
  ) : (
    <span className="text-xs text-down">{result.message}</span>
  )
}
