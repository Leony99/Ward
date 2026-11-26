import { type FormEvent, useState } from 'react'
import { useTranslation } from 'react-i18next'
import type { Project } from '../api/types'
import { fieldStyle, labelStyle, Modal } from './Modal'

// Deleting removes the project, its providers, products, history and channels, for good.
// That is why it asks for the project name to be typed before enabling the button.
interface Props {
  project: Project
  onConfirm: () => Promise<void>
  onClose: () => void
}

export function ConfirmDelete({ project, onConfirm, onClose }: Props) {
  const { t } = useTranslation()
  const [typed, setTyped] = useState('')
  const [error, setError] = useState<string | null>(null)
  const [deleting, setDeleting] = useState(false)
  const matches = typed.trim() === project.name

  async function submit(e: FormEvent) {
    e.preventDefault()
    if (!matches || deleting) return
    setError(null)
    setDeleting(true)
    try {
      await onConfirm()
      onClose()
    } catch (failure) {
      setError(failure instanceof Error ? failure.message : t('errors.couldNotDelete'))
      setDeleting(false)
    }
  }

  return (
    <Modal
      title={t('confirmDelete.title', { name: project.name })}
      description={t('confirmDelete.description')}
      onClose={onClose}
      width="max-w-[460px]"
    >
      <form onSubmit={submit} className="mt-5 grid gap-5">
        <label className={labelStyle}>
          {t('confirmDelete.typeToConfirm', { name: project.name })}
          <input className={fieldStyle} value={typed} onChange={(e) => setTyped(e.target.value)} autoComplete="off" />
        </label>

        {error && (
          <p role="alert" className="border border-down/45 bg-down/10 px-3 py-2 text-sm text-down">
            {error}
          </p>
        )}

        <div className="flex justify-end gap-2.5">
          <button type="button" className="btn" onClick={onClose}>
            {t('common.cancel')}
          </button>
          <button
            type="submit"
            className="btn border-down/60 text-down hover:border-down hover:bg-down hover:text-night"
            disabled={!matches || deleting}
          >
            {t('confirmDelete.submit')}
          </button>
        </div>
      </form>
    </Modal>
  )
}
