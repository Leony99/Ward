import { type FormEvent, useState } from 'react'
import { useTranslation } from 'react-i18next'
import type { Project, ProjectRequest, Schedule } from '../api/types'
import { fieldStyle, labelStyle, legendStyle, Modal, panelStyle } from './Modal'
import { ScheduleField } from './ScheduleField'

// Create or edit a project: name, description, the components (in the order a request goes through them) and when
// it is checked. Components that already existed keep their id (the backend uses it so their history is not lost).
// The schedule's time zone is always the browser's, refreshed on every save.

export const MAX_COMPONENTS = 10

// Suggestions for the provider field (free text: it is only for the screen)
const PROVIDERS = ['Cloudflare Workers', 'Cloudflare Pages', 'Google Cloud Run', 'Neon', 'Vercel', 'Render', 'Supabase', 'Netlify', 'Fly.io', 'Railway']

interface Row {
  key: string
  id: string | null
  name: string
  providerLabel: string
  url: string
}

interface Props {
  project?: Project
  onSave: (request: ProjectRequest) => Promise<void>
  onClose: () => void
}

function emptyRow(): Row {
  return { key: crypto.randomUUID(), id: null, name: '', providerLabel: '', url: '' }
}

const blankToNull = (text: string) => (text.trim() === '' ? null : text.trim())

const browserZone = () => Intl.DateTimeFormat().resolvedOptions().timeZone

// A new project: every hour
const NEW_SCHEDULE: Omit<Schedule, 'timeZone'> = { type: 'INTERVAL', intervalMinutes: 60, dailyTimes: [] }

export function ProjectModal({ project, onSave, onClose }: Props) {
  const { t } = useTranslation()
  const editing = project !== undefined
  const [name, setName] = useState(project?.name ?? '')
  const [description, setDescription] = useState(project?.description ?? '')
  const [rows, setRows] = useState<Row[]>(() =>
    project
      ? [...project.components]
          .sort((a, b) => a.position - b.position)
          .map((c) => ({ key: c.id, id: c.id, name: c.name, providerLabel: c.providerLabel ?? '', url: c.url ?? '' }))
      : [emptyRow()],
  )
  const [schedule, setSchedule] = useState<Schedule>(() => ({ ...(project?.schedule ?? NEW_SCHEDULE), timeZone: browserZone() }))
  const [error, setError] = useState<string | null>(null)
  const [saving, setSaving] = useState(false)

  const change = (key: string, field: 'name' | 'providerLabel' | 'url', value: string) =>
    setRows((rs) => rs.map((r) => (r.key === key ? { ...r, [field]: value } : r)))

  const move = (from: number, to: number) =>
    setRows((rs) => {
      const next = [...rs]
      ;[next[from], next[to]] = [next[to], next[from]]
      return next
    })

  async function submit(e: FormEvent) {
    e.preventDefault()
    if (saving) return
    setError(null)
    setSaving(true)
    try {
      await onSave({
        name: name.trim(),
        description: blankToNull(description),
        components: rows.map((r) => ({
          id: r.id,
          name: r.name.trim(),
          providerLabel: blankToNull(r.providerLabel),
          url: blankToNull(r.url),
        })),
        schedule: { ...schedule, timeZone: browserZone() },
      })
      onClose()
    } catch (failure) {
      setError(failure instanceof Error ? failure.message : t('errors.couldNotSave'))
      setSaving(false)
    }
  }

  const iconButton = 'grid size-7 place-items-center rounded-full text-muted hover:bg-ink/[0.06] hover:text-ink disabled:opacity-30 disabled:hover:bg-transparent'

  return (
    <Modal
      title={editing ? t('projectModal.editTitle') : t('projectModal.newTitle')}
      description={t('projectModal.description')}
      onClose={onClose}
    >
      <form onSubmit={submit} className="mt-5 grid gap-4">
        <div className={`${panelStyle} grid gap-5`}>
          <label className={labelStyle}>
            {t('projectModal.name')}
            <input className={fieldStyle} value={name} onChange={(e) => setName(e.target.value)} maxLength={60} required />
          </label>
          <label className={labelStyle}>
            {t('projectModal.descriptionLabel')}
            <input
              className={fieldStyle}
              value={description}
              onChange={(e) => setDescription(e.target.value)}
              maxLength={160}
              placeholder={t('projectModal.optional')}
            />
          </label>
        </div>

        <fieldset className={`m-0 ${panelStyle}`}>
          <legend className={`${legendStyle} float-left w-full`}>{t('projectModal.components')}</legend>
          <datalist id="providers">
            {PROVIDERS.map((p) => (
              <option key={p} value={p} />
            ))}
          </datalist>

          <ol className="clear-both grid gap-2.5">
            {rows.map((r, i) => {
              const n = i + 1
              return (
                <li
                  key={r.key}
                  className="grid grid-cols-[22px_1fr_auto] items-start gap-3 rounded-lg border border-line/70 bg-night/50 py-3 pr-2 pl-3"
                >
                  <span className="pt-1 font-display text-xs font-bold text-cyan">{String(n).padStart(2, '0')}</span>
                  <div className="grid gap-3 sm:grid-cols-[1fr_1fr]">
                    <label className={labelStyle}>
                      <span aria-hidden="true">{t('projectModal.componentName')}</span>
                      <input
                        aria-label={t('projectModal.componentNameN', { n })}
                        className={fieldStyle}
                        value={r.name}
                        onChange={(e) => change(r.key, 'name', e.target.value)}
                        placeholder={t('projectModal.namePlaceholder')}
                        maxLength={60}
                        required
                      />
                    </label>
                    <label className={labelStyle}>
                      <span aria-hidden="true">{t('projectModal.provider')}</span>
                      <input
                        aria-label={t('projectModal.providerN', { n })}
                        className={fieldStyle}
                        list="providers"
                        value={r.providerLabel}
                        onChange={(e) => change(r.key, 'providerLabel', e.target.value)}
                        placeholder={t('projectModal.providerPlaceholder')}
                        maxLength={60}
                      />
                    </label>
                    <label className={`${labelStyle} sm:col-span-2`}>
                      <span aria-hidden="true">{t('projectModal.address')}</span>
                      <input
                        aria-label={t('projectModal.addressN', { n })}
                        className={fieldStyle}
                        type="url"
                        value={r.url}
                        onChange={(e) => change(r.key, 'url', e.target.value)}
                        placeholder={t('projectModal.addressPlaceholder')}
                        maxLength={500}
                      />
                    </label>
                  </div>
                  <div className="flex flex-col gap-0.5 pt-4">
                    <button type="button" className={iconButton} aria-label={t('projectModal.moveUp', { n })} disabled={i === 0} onClick={() => move(i, i - 1)}>
                      ↑
                    </button>
                    <button
                      type="button"
                      className={iconButton}
                      aria-label={t('projectModal.moveDown', { n })}
                      disabled={i === rows.length - 1}
                      onClick={() => move(i, i + 1)}
                    >
                      ↓
                    </button>
                    <button
                      type="button"
                      className={`${iconButton} hover:text-down`}
                      aria-label={t('projectModal.remove', { n })}
                      disabled={rows.length === 1}
                      onClick={() => setRows((rs) => rs.filter((x) => x.key !== r.key))}
                    >
                      ×
                    </button>
                  </div>
                </li>
              )
            })}
          </ol>

          <button
            type="button"
            className="btn mt-3.5"
            disabled={rows.length >= MAX_COMPONENTS}
            onClick={() => setRows((rs) => [...rs, emptyRow()])}
          >
            {t('projectModal.add')}
          </button>
          <p className="mt-2.5 text-xs text-muted">{t('projectModal.hint', { max: MAX_COMPONENTS })}</p>
        </fieldset>

        <ScheduleField value={schedule} onChange={setSchedule} />

        {error && (
          <p role="alert" className="rounded-lg border border-down/45 bg-down/10 px-3 py-2 text-sm text-down">
            {error}
          </p>
        )}

        <div className="flex justify-end gap-2.5">
          <button type="button" className="btn" onClick={onClose}>
            {t('common.cancel')}
          </button>
          <button type="submit" className="btn btn-solid" disabled={saving}>
            {editing ? t('common.save') : t('projectModal.create')}
          </button>
        </div>
      </form>
    </Modal>
  )
}
