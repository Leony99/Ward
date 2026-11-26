import { useTranslation } from 'react-i18next'
import type { Project } from '../api/types'
import { totals } from './status'
import { StatusMark } from './StatusMark'

// "6 up · 1 down", adding up the products of every project (sleeping and existing count as up)
export function Totals({ projects }: { projects: Project[] }) {
  const { t } = useTranslation()
  const n = totals(projects)
  return (
    <ul aria-label={t('totals.label')} className="mt-3 flex flex-wrap gap-4.5 text-[13px] text-soft">
      <li className="inline-flex items-center gap-2">
        <StatusMark status="UP" />
        {t('totals.up', { count: n.up })}
      </li>
      <li className="inline-flex items-center gap-2">
        <StatusMark status="DOWN" />
        {t('totals.down', { count: n.down })}
      </li>
    </ul>
  )
}
