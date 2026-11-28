import { type FormEvent, useEffect, useRef, useState } from 'react'
import { useTranslation } from 'react-i18next'
import type { KeyCheck, Project, ProjectRequest, ProviderInfo, Schedule } from '../api/types'
import { fieldStyle, labelStyle, legendStyle, Modal, panelStyle } from './Modal'
import { ProviderKeyGuide } from './ProviderKeyGuide'
import { ResourcePicker } from './ResourcePicker'
import { nothingTicked, type Resources, resourcesText, tickedOnly } from './resources'
import { ScheduleField } from './ScheduleField'

// Create or edit a project: name, description, the connected providers (in the order of the boxes on the card) and
// when it is checked. A provider is connected once; Ward finds its products by itself. A provider that needs a key
// (Google Cloud, Cloudflare) opens a guide and is only added with a key Ward checked; a connected one can get its key
// replaced. Keys only travel in the request (credentials) when new or replaced: otherwise the stored one stays.
// A provider whose key reaches a whole account (Cloudflare) also needs the project's resources ticked: in the guide
// after the check, and later with "Resources" (loaded with the stored key).
// The schedule's time zone is always the browser's, refreshed on every save.

interface Props {
  project?: Project
  // the providers Ward can connect to (GET /api/providers); undefined while they load
  available: ProviderInfo[] | undefined
  onSave: (request: ProjectRequest) => Promise<void>
  // checks a key without saving it (POST /api/providers/{key}/validate)
  onCheckKey: (provider: string, credentials: string) => Promise<KeyCheck>
  // editing: what a connected provider's stored key reaches now, to tick again
  // (GET /api/projects/{id}/providers/{provider}/resources)
  onLoadResources?: (provider: string) => Promise<Resources>
  onClose: () => void
}

// A connected provider in the form: its key, a new key to send (null = keep the stored one), whose key it is and, for
// providers that choose resources, the ticked ones (null for the others)
interface Connection {
  provider: string
  credentials: string | null
  account: string | null
  resources: Resources | null
}

// Editing the ticked resources of a connected provider: what its key reaches, and what is ticked now
type Picking = { provider: string; available: Resources | null; chosen: Resources } | null

// The guide is open for a provider being added, or for replacing the key of a connected one
type Guide = { provider: string; replacing: boolean } | null

const blankToNull = (text: string) => (text.trim() === '' ? null : text.trim())

const browserZone = () => Intl.DateTimeFormat().resolvedOptions().timeZone

// A new project: every hour
const NEW_SCHEDULE: Omit<Schedule, 'timeZone'> = { type: 'INTERVAL', intervalMinutes: 60, dailyTimes: [] }

export function ProjectModal({ project, available, onSave, onCheckKey, onLoadResources, onClose }: Props) {
  const { t } = useTranslation()
  const editing = project !== undefined
  const [name, setName] = useState(project?.name ?? '')
  const [description, setDescription] = useState(project?.description ?? '')
  const [connections, setConnections] = useState<Connection[]>(
    () =>
      project?.providers.map((p) => ({
        provider: p.provider,
        credentials: null,
        account: p.account,
        resources: p.resources ?? null,
      })) ?? [],
  )
  const [picking, setPicking] = useState<Picking>(null)
  const [guide, setGuide] = useState<Guide>(null)
  const [schedule, setSchedule] = useState<Schedule>(() => ({ ...(project?.schedule ?? NEW_SCHEDULE), timeZone: browserZone() }))
  const [error, setError] = useState<string | null>(null)
  const [saving, setSaving] = useState(false)

  const info = (key: string) => available?.find((p) => p.key === key)
  // a connected provider shows by the name Ward offers, or the one the project carries, or its key
  const nameOf = (key: string) => info(key)?.name ?? project?.providers.find((p) => p.provider === key)?.name ?? key
  const connected = connections.map((c) => c.provider)
  const addable = (available ?? []).filter((p) => !connected.includes(p.key))

  const move = (from: number, to: number) =>
    setConnections((cs) => {
      const next = [...cs]
      ;[next[from], next[to]] = [next[to], next[from]]
      return next
    })

  const add = (key: string) => {
    if (info(key)?.needsCredentials) {
      setGuide({ provider: key, replacing: false })
    } else {
      setConnections((cs) => [...cs, { provider: key, credentials: null, account: null, resources: null }])
    }
  }

  // the guide hands over a checked key: a new connection, or a replaced key
  const useKey = (credentials: string, account: string, resources: Resources | null) => {
    if (!guide) return
    const key = guide.provider
    setConnections((cs) =>
      guide.replacing
        ? cs.map((c) => (c.provider === key ? { ...c, credentials, account, resources: resources ?? c.resources } : c))
        : [...cs, { provider: key, credentials, account, resources }],
    )
    setGuide(null)
  }

  // editing the ticked resources: loads what the stored key reaches (a key not saved yet has none to load)
  async function pick(c: Connection) {
    setPicking({ provider: c.provider, available: null, chosen: c.resources ?? {} })
    try {
      const reach = onLoadResources ? await onLoadResources(c.provider) : {}
      setPicking((p) => (p && p.provider === c.provider ? { ...p, available: reach } : p))
    } catch (failure) {
      setPicking(null)
      setError(failure instanceof Error ? failure.message : t('errors.generic'))
    }
  }

  const usePicked = () => {
    if (!picking) return
    setConnections((cs) => cs.map((c) => (c.provider === picking.provider ? { ...c, resources: tickedOnly(picking.chosen) } : c)))
    setPicking(null)
  }

  const productName = (key: string) => t(`resources.products.${key}`, key)

  async function submit(e: FormEvent) {
    e.preventDefault()
    if (saving) return
    setError(null)
    setSaving(true)
    try {
      await onSave({
        name: name.trim(),
        description: blankToNull(description),
        providers: connections.map((c) => ({ provider: c.provider, credentials: c.credentials, resources: c.resources })),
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
      width="max-w-[760px]"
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
          <legend className={`${legendStyle} float-left w-full`}>{t('projectModal.providers')}</legend>

          <div className="clear-both grid grid-cols-1 gap-2.5">
            {connections.length > 0 && (
              <ol aria-label={t('projectModal.connected')} className="grid grid-cols-1 gap-2">
                {connections.map((c, i) => {
                  const label = nameOf(c.provider)
                  return (
                    <li
                      key={c.provider}
                      className="flex items-center gap-3 rounded-lg border border-line/70 bg-night/50 py-2 pr-2 pl-3"
                    >
                      <span className="font-display text-xs font-bold text-cyan">{String(i + 1).padStart(2, '0')}</span>
                      <span className="min-w-0 flex-1">
                        <span className="block truncate text-[15px] font-semibold">{label}</span>
                        {c.account && <span className="block truncate text-xs text-muted">{c.account}</span>}
                        {c.resources && <span className="block truncate text-xs text-soft">{resourcesText(c.resources, productName)}</span>}
                      </span>
                      {info(c.provider)?.choosesResources && c.account && (
                        <button
                          type="button"
                          className="rounded-full px-2.5 py-1 text-xs text-muted hover:bg-ink/[0.06] hover:text-ink"
                          aria-label={t('projectModal.resourcesOf', { name: label })}
                          onClick={() => pick(c)}
                        >
                          {t('projectModal.resources')}
                        </button>
                      )}
                      {info(c.provider)?.needsCredentials && (
                        <button
                          type="button"
                          className="rounded-full px-2.5 py-1 text-xs text-muted hover:bg-ink/[0.06] hover:text-ink"
                          aria-label={t('projectModal.replaceKeyFor', { name: label })}
                          onClick={() => setGuide({ provider: c.provider, replacing: true })}
                        >
                          {t('projectModal.replaceKey')}
                        </button>
                      )}
                      <button type="button" className={iconButton} aria-label={t('projectModal.moveUp', { name: label })} disabled={i === 0} onClick={() => move(i, i - 1)}>
                        ↑
                      </button>
                      <button
                        type="button"
                        className={iconButton}
                        aria-label={t('projectModal.moveDown', { name: label })}
                        disabled={i === connections.length - 1}
                        onClick={() => move(i, i + 1)}
                      >
                        ↓
                      </button>
                      <button
                        type="button"
                        className={`${iconButton} hover:text-down`}
                        aria-label={t('projectModal.remove', { name: label })}
                        onClick={() => setConnections((cs) => cs.filter((x) => x.provider !== c.provider))}
                      >
                        ×
                      </button>
                    </li>
                  )
                })}
              </ol>
            )}

            {picking && (
              <div className="grid gap-2">
                {picking.available === null ? (
                  <p className="text-xs text-muted">{t('common.loading')}</p>
                ) : (
                  <ResourcePicker
                    available={picking.available}
                    chosen={picking.chosen}
                    onChange={(chosen) => setPicking({ ...picking, chosen })}
                  />
                )}
                <div className="flex justify-end gap-2.5">
                  <button type="button" className="btn" onClick={() => setPicking(null)}>
                    {t('common.cancel')}
                  </button>
                  <button
                    type="button"
                    className="btn btn-solid"
                    disabled={picking.available === null || nothingTicked(picking.chosen)}
                    onClick={usePicked}
                  >
                    {t('resources.use')}
                  </button>
                </div>
              </div>
            )}

            {guide ? (
              <ProviderKeyGuide
                name={nameOf(guide.provider)}
                provider={guide.provider}
                replacing={guide.replacing}
                choosesResources={info(guide.provider)?.choosesResources ?? false}
                form={info(guide.provider)?.connectionForm}
                chosenBefore={connections.find((c) => c.provider === guide.provider)?.resources ?? null}
                onCheck={onCheckKey}
                onUse={useKey}
                onCancel={() => setGuide(null)}
              />
            ) : available === undefined ? (
              <p className="text-xs text-muted">{t('common.loading')}</p>
            ) : available.length === 0 ? (
              <p className="text-xs text-muted">{t('projectModal.soon')}</p>
            ) : (
              <AddProvider options={addable} onAdd={add} />
            )}
            <p className="text-xs text-muted">{t('projectModal.hint')}</p>
          </div>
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
          <button type="submit" className="btn btn-solid" disabled={saving || guide !== null}>
            {editing ? t('common.save') : t('projectModal.create')}
          </button>
        </div>
      </form>
    </Modal>
  )
}

// "+ Provider": a small menu with the providers not connected yet. Closes on choosing, with Esc or a click outside.
// Esc here must not close the whole modal, hence stopPropagation.
function AddProvider({ options, onAdd }: { options: ProviderInfo[]; onAdd: (key: string) => void }) {
  const { t } = useTranslation()
  const [open, setOpen] = useState(false)
  const box = useRef<HTMLDivElement>(null)

  useEffect(() => {
    if (!open) return
    const outside = (e: MouseEvent) => {
      if (!box.current?.contains(e.target as Node)) setOpen(false)
    }
    document.addEventListener('mousedown', outside)
    return () => document.removeEventListener('mousedown', outside)
  }, [open])

  return (
    <div
      ref={box}
      className="relative justify-self-start"
      onKeyDown={(e) => {
        if (e.key === 'Escape' && open) {
          e.stopPropagation()
          setOpen(false)
        }
      }}
    >
      <button
        type="button"
        className="btn"
        aria-haspopup="menu"
        aria-expanded={open}
        disabled={options.length === 0}
        onClick={() => setOpen((o) => !o)}
      >
        {t('projectModal.add')}
      </button>
      {open && (
        <div role="menu" className="absolute top-12 left-0 z-20 min-w-48 border border-line bg-[#0b0b14]/[0.97] py-1.5 shadow-[0_12px_40px_rgb(0_0_0/0.5)]">
          {options.map((p) => (
            <button
              key={p.key}
              type="button"
              role="menuitem"
              className="block w-full px-4 py-2 text-left text-sm hover:bg-ink/[0.06]"
              onClick={() => {
                setOpen(false)
                onAdd(p.key)
              }}
            >
              {p.name}
            </button>
          ))}
        </div>
      )}
    </div>
  )
}
