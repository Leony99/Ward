import { useTranslation } from 'react-i18next'
import { call } from '../api/client'
import { useMe, useSaveLanguage } from '../api/queries'
import { clearPendingChoice } from '../i18n/language'
import { Brand } from './Brand'
import { LanguageSwitch } from './LanguageSwitch'

// Fixed bar at the top: the logo, the PT | EN switch, who is signed in and the sign-out button.
export function TopBar() {
  const { t } = useTranslation()
  const me = useMe()
  const saveLanguage = useSaveLanguage()
  const name = me.data?.name ?? me.data?.email ?? ''

  async function signOut() {
    try {
      await call('POST', '/api/logout')
    } finally {
      window.location.assign('/sign-in')
    }
  }

  return (
    <header className="sticky top-0 z-30 flex items-center justify-between gap-4 border-b border-line bg-[linear-gradient(180deg,rgb(5_5_10/0.92),rgb(5_5_10/0.6))] px-[clamp(16px,4vw,56px)] py-4 backdrop-blur-md">
      <Brand />
      <div className="flex items-center gap-3 text-sm text-soft">
        <LanguageSwitch onChoose={(language) => saveLanguage.mutate(language, { onSuccess: clearPendingChoice })} />
        <span className="hidden sm:inline">{name}</span>
        {me.data?.avatarUrl ? (
          <img src={me.data.avatarUrl} alt="" className="size-7.5 rounded-full" />
        ) : (
          <span
            aria-hidden="true"
            className="grid size-7.5 place-items-center rounded-full bg-[linear-gradient(135deg,var(--color-cyan),var(--color-violet))] text-xs font-bold text-night"
          >
            {name.charAt(0).toUpperCase()}
          </span>
        )}
        <button type="button" onClick={signOut} className="text-[13px] text-muted hover:text-cyan">
          {t('topBar.signOut')}
        </button>
      </div>
    </header>
  )
}
