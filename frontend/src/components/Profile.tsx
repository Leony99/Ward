import { useEffect, useRef, useState } from 'react'
import { useTranslation } from 'react-i18next'
import { call } from '../api/client'
import { useMe } from '../api/queries'

// The user's photo (or the first letter of the name) at the foot of the side panel; a click opens the profile menu
// above it: the name, Sign out and Sign out everywhere (every session of the person, on every device). Closes with Esc or a click outside. The menu lines up with the photo's right edge
// (inside the open panel) or, from the collapsed panel, its left edge (over the page).
export function Profile({ align = 'right' }: { align?: 'left' | 'right' }) {
  const { t } = useTranslation()
  const me = useMe()
  const [open, setOpen] = useState(false)
  const box = useRef<HTMLDivElement>(null)
  const name = me.data?.name ?? me.data?.email ?? ''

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

  async function signOut(path: string) {
    try {
      await call('POST', path)
    } finally {
      window.location.assign('/sign-in')
    }
  }

  return (
    <div ref={box} className="relative">
      <button
        type="button"
        aria-label={t('profile.of', { name })}
        aria-haspopup="menu"
        aria-expanded={open}
        onClick={() => setOpen((o) => !o)}
        className="block rounded-full ring-offset-2 ring-offset-night transition-shadow hover:ring-1 hover:ring-cyan aria-expanded:ring-1 aria-expanded:ring-cyan"
      >
        {me.data?.avatarUrl ? (
          <img src={me.data.avatarUrl} alt="" className="size-8 rounded-full" />
        ) : (
          <span
            aria-hidden="true"
            className="grid size-8 place-items-center rounded-full bg-[linear-gradient(135deg,var(--color-cyan),var(--color-violet))] text-xs font-bold text-night"
          >
            {name.charAt(0).toUpperCase()}
          </span>
        )}
      </button>
      {open && (
        <div
          role="menu"
          aria-label={t('profile.label')}
          className={`absolute bottom-11 z-40 ${align === 'right' ? 'right-0' : 'left-0'} min-w-52 border border-line bg-[#0b0b14]/[0.97] py-1.5 shadow-[0_12px_40px_rgb(0_0_0/0.5)] backdrop-blur-md`}
        >
          <p className="truncate border-b border-line px-4 pt-1.5 pb-2.5 text-sm text-ink">{name}</p>
          <button
            type="button"
            role="menuitem"
            onClick={() => signOut('/api/logout')}
            className="mt-1.5 block w-full px-4 py-2 text-left text-sm text-soft hover:bg-ink/[0.06] hover:text-cyan"
          >
            {t('profile.signOut')}
          </button>
          <button
            type="button"
            role="menuitem"
            onClick={() => signOut('/api/sessions/sign-out-everywhere')}
            className="block w-full px-4 py-2 text-left text-sm text-soft hover:bg-ink/[0.06] hover:text-cyan"
          >
            {t('profile.signOutEverywhere')}
          </button>
        </div>
      )}
    </div>
  )
}
