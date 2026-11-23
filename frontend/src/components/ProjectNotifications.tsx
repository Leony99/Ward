import { useTranslation } from 'react-i18next'
import { useChannels, useSaveChannels, useSaveReportMode, useTestChannel } from '../api/queries'
import type { Project } from '../api/types'
import { Modal } from './Modal'
import { NotificationsModal } from './NotificationsModal'

// Fetches the project's channels from the API and opens the notifications modal when they arrive.
export function ProjectNotifications({ project, onClose }: { project: Project; onClose: () => void }) {
  const { t } = useTranslation()
  const channels = useChannels(project.id)
  const save = useSaveChannels(project.id)
  const test = useTestChannel(project.id)
  const saveReportMode = useSaveReportMode(project.id)

  if (!channels.data) {
    return (
      <Modal title={t('notifications.title', { name: project.name })} onClose={onClose} width="max-w-[560px]">
        {channels.isError ? (
          <p role="alert" className="mt-5 text-sm text-down">
            {t('notifications.loadError', { message: channels.error.message })}
          </p>
        ) : (
          <p className="mt-5 text-sm text-soft">{t('common.loading')}</p>
        )}
      </Modal>
    )
  }

  return (
    <NotificationsModal
      project={project}
      channels={channels.data}
      onSave={async (requests) => {
        await save.mutateAsync(requests)
      }}
      onTest={async (type) => {
        await test.mutateAsync(type)
      }}
      onSaveReportMode={async (mode) => {
        await saveReportMode.mutateAsync(mode)
      }}
      onClose={onClose}
    />
  )
}
