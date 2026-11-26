import { AnimatePresence, motion } from 'motion/react'
import { useState } from 'react'
import { useTranslation } from 'react-i18next'
import {
  useCheckingProjects,
  useCheckKey,
  useCheckProject,
  useDashboard,
  useDeleteProject,
  useProviders,
  useSaveOrder,
  useSaveProject,
} from '../api/queries'
import type { Project } from '../api/types'
import { ConfirmDelete } from '../components/ConfirmDelete'
import { ProjectCard } from '../components/ProjectCard'
import { ProjectModal } from '../components/ProjectModal'
import { ProjectNotifications } from '../components/ProjectNotifications'
import { SortableProjects } from '../components/SortableProjects'
import { StatusMark } from '../components/StatusMark'
import { TopBar } from '../components/TopBar'
import { Totals } from '../components/Totals'
import { useNow } from '../components/useNow'
import { useAccountLanguage } from '../i18n/useAccountLanguage'

// Which modal is open
type Open =
  | { kind: 'create' }
  | { kind: 'edit'; project: Project }
  | { kind: 'notifications'; project: Project }
  | { kind: 'delete'; project: Project }
  | null

// The dashboard: one card per project, with its providers, their products and the status of each. Refreshes by itself every 30 s.
export function Dashboard() {
  const { t } = useTranslation()
  const dashboard = useDashboard()
  const save = useSaveProject()
  const remove = useDeleteProject()
  const now = useNow()
  const [open, setOpen] = useState<Open>(null)
  // the last "check now" error of each project, until it is checked again
  const [checkErrors, setCheckErrors] = useState<Record<string, string>>({})
  const check = useCheckProject((id, message) => setCheckErrors((errors) => ({ ...errors, [id]: message })))
  const checking = useCheckingProjects()
  const checkNow = (id: string) => {
    setCheckErrors((errors) => Object.fromEntries(Object.entries(errors).filter(([key]) => key !== id)))
    check.mutate(id)
  }
  const [orderError, setOrderError] = useState<string | null>(null)
  const saveOrder = useSaveOrder(setOrderError)
  const providers = useProviders()
  const checkKey = useCheckKey()
  const projects = dashboard.data?.projects ?? []
  const close = () => setOpen(null)
  useAccountLanguage()

  return (
    <div className="relative z-10">
      <TopBar />

      <main className="mx-auto max-w-[1360px] px-[clamp(16px,4vw,56px)] pt-10 pb-24">
        <section aria-label={t('dashboard.summary')} className="mb-7.5 flex flex-wrap items-end justify-between gap-5">
          <div>
            <p className="eyebrow">
              <span>{t('dashboard.eyebrow')}</span>
            </p>
            <h1 className="mt-3.5 text-[clamp(30px,4vw,46px)] leading-none">{t('dashboard.title')}</h1>
            {dashboard.data && <Totals projects={projects} />}
          </div>
          <button type="button" className="btn btn-solid" onClick={() => setOpen({ kind: 'create' })}>
            {t('dashboard.newProject')}
          </button>
        </section>

        {dashboard.isPending && <p className="text-soft">{t('common.loading')}</p>}
        {dashboard.isError && (
          <p role="alert" className="text-down">
            {t('dashboard.loadError', { message: dashboard.error.message })}
          </p>
        )}

        {dashboard.data && (
          <>
            {projects.length === 0 && <p className="mb-5 text-soft">{t('dashboard.empty')}</p>}
            {orderError && (
              <p role="alert" className="mb-4 text-sm text-down">
                {t('order.error', { message: orderError })}
              </p>
            )}
            <div className="grid grid-cols-[repeat(auto-fill,minmax(min(320px,100%),1fr))] items-start gap-4">
              <SortableProjects
                projects={projects}
                onReorder={(ids) => {
                  setOrderError(null)
                  saveOrder.mutate(ids)
                }}
              >
                {(project, i) => (
                  <motion.div
                    initial={{ opacity: 0, y: 18, filter: 'blur(6px)' }}
                    animate={{ opacity: 1, y: 0, filter: 'blur(0px)' }}
                    transition={{ duration: 0.6, delay: i * 0.06, ease: [0.16, 1, 0.3, 1] }}
                  >
                    <ProjectCard
                      project={project}
                      now={now}
                      onEdit={() => setOpen({ kind: 'edit', project })}
                      onNotifications={() => setOpen({ kind: 'notifications', project })}
                      onDelete={() => setOpen({ kind: 'delete', project })}
                      onCheck={() => checkNow(project.id)}
                      checking={checking.includes(project.id)}
                      checkError={checkErrors[project.id]}
                    />
                  </motion.div>
                )}
              </SortableProjects>
              <AddCard onClick={() => setOpen({ kind: 'create' })} />
            </div>
            <Legend />
          </>
        )}
      </main>

      <AnimatePresence>
        {(open?.kind === 'create' || open?.kind === 'edit') && (
          <ProjectModal
            key="project"
            project={open.kind === 'edit' ? open.project : undefined}
            available={providers.data}
            onCheckKey={(provider, credentials) => checkKey.mutateAsync({ provider, credentials })}
            onSave={async (request) => {
              await save.mutateAsync({ id: open.kind === 'edit' ? open.project.id : undefined, request })
            }}
            onClose={close}
          />
        )}
        {open?.kind === 'notifications' && (
          <ProjectNotifications key="notifications" project={open.project} onClose={close} />
        )}
        {open?.kind === 'delete' && (
          <ConfirmDelete
            key="delete"
            project={open.project}
            onConfirm={async () => {
              await remove.mutateAsync(open.project.id)
            }}
            onClose={close}
          />
        )}
      </AnimatePresence>
    </div>
  )
}

function AddCard({ onClick }: { onClick: () => void }) {
  const { t } = useTranslation()
  return (
    <button
      type="button"
      onClick={onClick}
      className="grid min-h-[300px] place-items-center content-center gap-3.5 border border-dashed border-cyan/30 bg-cyan/[0.02] text-soft transition-colors hover:border-cyan hover:bg-cyan/[0.05] hover:text-cyan"
    >
      <span aria-hidden="true" className="grid size-11.5 rotate-45 place-items-center border border-current">
        <span className="-rotate-45 text-[22px] leading-none">+</span>
      </span>
      {t('dashboard.addProject')}
    </button>
  )
}

function Legend() {
  const { t } = useTranslation()
  return (
    <ul aria-label={t('dashboard.legend')} className="mt-8.5 flex flex-wrap gap-4.5 text-xs text-muted">
      <li className="inline-flex items-center gap-2">
        <StatusMark status="UP" /> {t('dashboard.legendUp')}
      </li>
      <li className="inline-flex items-center gap-2">
        <StatusMark status="DOWN" /> {t('dashboard.legendDown')}
      </li>
      <li className="inline-flex items-center gap-2">
        <StatusMark status="SLEEPING" /> {t('dashboard.legendSleeping')}
      </li>
      <li className="inline-flex items-center gap-2">
        <StatusMark status="PRESENT" /> {t('dashboard.legendPresent')}
      </li>
      <li className="inline-flex items-center gap-2">
        <StatusMark status="CHECKING" /> {t('dashboard.legendChecking')}
      </li>
    </ul>
  )
}
