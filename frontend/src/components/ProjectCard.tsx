import { useEffect, useId, useRef, useState } from 'react'
import { useTranslation } from 'react-i18next'
import type { Project } from '../api/types'
import { Arrow } from './Arrow'
import { ComponentNode } from './ComponentNode'
import { arrowStyle, nextCheckText, projectSummary, relativeTime } from './status'

// A project's card: name, summary, the "check now" button, the components stacked and linked by arrows, and an
// actions menu.
interface Props {
  project: Project
  now: Date
  checking: boolean
  checkError?: string
  onCheck: () => void
  onEdit: () => void
  onNotifications: () => void
  onDelete: () => void
}

const BADGE = {
  ok: 'border-up/35 text-up',
  bad: 'border-down/45 text-down',
  neutral: 'border-line text-soft',
} as const

export function ProjectCard({ project, now, checking, checkError, onCheck, onEdit, onNotifications, onDelete }: Props) {
  const { t, i18n } = useTranslation()
  const titleId = useId()
  const components = [...project.components].sort((a, b) => a.position - b.position)
  const summary = projectSummary(components, t)
  const hasDown = components.some((c) => c.status === 'DOWN')
  const canCheck = components.some((c) => c.url)
  // "last check 4 min ago · next at 07:00"; a project without addresses has nothing to check
  const checks = project.nextCheckAt
    ? [
        project.lastCheckAt ? t('card.lastCheck', { time: relativeTime(project.lastCheckAt, now, t) }) : t('card.waiting'),
        t('card.next', { time: nextCheckText(project.nextCheckAt, now, i18n.language, project.schedule.timeZone) }),
      ].join(' · ')
    : t('card.nothingToCheck')

  return (
    <article
      aria-labelledby={titleId}
      data-has-down={hasDown}
      className={`glass px-5.5 pt-5.5 pb-5 transition-[border-color,transform] duration-300 hover:-translate-y-0.5 ${
        hasDown
          ? 'border-down/40 bg-[linear-gradient(170deg,rgb(255_107_129/0.07),var(--color-glass)_45%)]'
          : 'hover:border-cyan/40'
      }`}
    >
      <header className="flex items-start justify-between gap-3">
        <div className="min-w-0">
          <h2 id={titleId} className="truncate text-2xl">
            {project.name}
          </h2>
          {project.description && <p className="mt-0.5 truncate text-[13px] text-muted">{project.description}</p>}
        </div>
        <div className="flex shrink-0 items-center gap-2">
          <span className={`rounded-full border px-2.5 py-1 text-xs font-semibold whitespace-nowrap ${BADGE[summary.tone]}`}>
            {summary.text}
          </span>
          {canCheck && <CheckButton name={project.name} checking={checking} onCheck={onCheck} />}
          <Menu name={project.name} onEdit={onEdit} onNotifications={onNotifications} onDelete={onDelete} />
        </div>
      </header>

      <div className="mt-5 grid">
        {components.map((component, i) => (
          <div key={component.id} className="grid">
            {i > 0 && <Arrow style={arrowStyle(components[i - 1].status, component.status)} />}
            <ComponentNode component={component} now={now} />
          </div>
        ))}
      </div>

      <footer className="mt-4.5 flex justify-between gap-2.5 border-t border-line pt-3.5 text-xs text-muted">
        <span>{t('card.components', { count: components.length })}</span>
        <span className="text-right">{checks}</span>
      </footer>
      {checkError && (
        <p role="alert" className="mt-2 text-right text-xs text-down">
          {checkError}
        </p>
      )}
    </article>
  )
}

// "Check now": a ↻ that spins while the project's checks run (the API answers when they are done)
function CheckButton({ name, checking, onCheck }: { name: string; checking: boolean; onCheck: () => void }) {
  const { t } = useTranslation()
  const label = checking ? t('card.checking', { name }) : t('card.check', { name })

  return (
    <button
      type="button"
      aria-label={label}
      title={label}
      aria-busy={checking}
      disabled={checking}
      onClick={onCheck}
      className="grid size-7 place-items-center rounded-full text-muted hover:bg-ink/[0.06] hover:text-ink disabled:cursor-progress disabled:hover:bg-transparent"
    >
      <svg
        aria-hidden="true"
        viewBox="0 0 24 24"
        className={`size-4 ${checking ? 'motion-safe:animate-spin text-cyan' : ''}`}
        fill="none"
        stroke="currentColor"
        strokeWidth="2"
        strokeLinecap="round"
        strokeLinejoin="round"
      >
        <path d="M21 12a9 9 0 1 1-2.64-6.36" />
        <path d="M21 3v6h-6" />
      </svg>
    </button>
  )
}

// The card's "⋯" menu: Edit, Notifications, Delete. Closes on choosing, with Esc or by clicking outside.
function Menu({ name, onEdit, onNotifications, onDelete }: Pick<Props, 'onEdit' | 'onNotifications' | 'onDelete'> & { name: string }) {
  const { t } = useTranslation()
  const [open, setOpen] = useState(false)
  const box = useRef<HTMLDivElement>(null)

  useEffect(() => {
    if (!open) return
    const outside = (e: MouseEvent) => {
      if (!box.current?.contains(e.target as Node)) setOpen(false)
    }
    const esc = (e: KeyboardEvent) => {
      if (e.key === 'Escape') setOpen(false)
    }
    document.addEventListener('mousedown', outside)
    document.addEventListener('keydown', esc)
    return () => {
      document.removeEventListener('mousedown', outside)
      document.removeEventListener('keydown', esc)
    }
  }, [open])

  const pick = (action: () => void) => () => {
    setOpen(false)
    action()
  }
  const item = 'block w-full px-4 py-2 text-left text-sm hover:bg-ink/[0.06]'

  return (
    <div ref={box} className="relative">
      <button
        type="button"
        aria-label={t('card.options', { name })}
        aria-haspopup="menu"
        aria-expanded={open}
        onClick={() => setOpen((o) => !o)}
        className="grid size-7 place-items-center rounded-full text-muted hover:bg-ink/[0.06] hover:text-ink"
      >
        <span aria-hidden="true" className="text-lg leading-none">
          ⋯
        </span>
      </button>
      {open && (
        <div role="menu" className="absolute top-8 right-0 z-20 min-w-40 border border-line bg-[#0b0b14]/[0.97] py-1.5 shadow-[0_12px_40px_rgb(0_0_0/0.5)] backdrop-blur-md">
          <button type="button" role="menuitem" className={item} onClick={pick(onEdit)}>
            {t('card.edit')}
          </button>
          <button type="button" role="menuitem" className={item} onClick={pick(onNotifications)}>
            {t('card.notifications')}
          </button>
          <button type="button" role="menuitem" className={`${item} text-down`} onClick={pick(onDelete)}>
            {t('card.delete')}
          </button>
        </div>
      )}
    </div>
  )
}
