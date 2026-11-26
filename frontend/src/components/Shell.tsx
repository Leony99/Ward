import { Outlet } from '@tanstack/react-router'
import { AnimatePresence, motion } from 'motion/react'
import { useEffect, useState } from 'react'
import { useTranslation } from 'react-i18next'
import { useSaveLanguage } from '../api/queries'
import { clearPendingChoice } from '../i18n/language'
import { useAccountLanguage } from '../i18n/useAccountLanguage'
import { Brand, Logo } from './Brand'
import { LanguageSwitch } from './LanguageSwitch'
import { Profile } from './Profile'
import { SideMenu } from './SideMenu'

// Around every signed-in page: the side panel and the page; there is no top bar. The side panel has the logo, the menu
// and, at its foot, PT | EN and the profile photo. On a computer it stays on the left and can be collapsed to its icons
// (remembered in this browser); on a phone a thin bar (☰ and the logo) opens it over the page (Escape or a page
// closes it).

const COLLAPSED = 'ward.menu.collapsed'

// The browser may refuse its storage (private window, blocked site data): then the menu just starts expanded
function remembered() {
  try {
    return localStorage.getItem(COLLAPSED) === '1'
  } catch {
    return false
  }
}

function remember(collapsed: boolean) {
  try {
    localStorage.setItem(COLLAPSED, collapsed ? '1' : '0')
  } catch {
    // not remembered; it still works for this visit
  }
}

export function Shell() {
  const { t } = useTranslation()
  const [menuOpen, setMenuOpen] = useState(false)
  const [collapsed, setCollapsed] = useState(remembered)
  const toggle = () => {
    remember(!collapsed)
    setCollapsed(!collapsed)
  }
  const close = () => setMenuOpen(false)
  useAccountLanguage()

  useEffect(() => {
    if (!menuOpen) return
    const onKey = (e: KeyboardEvent) => e.key === 'Escape' && setMenuOpen(false)
    window.addEventListener('keydown', onKey)
    return () => window.removeEventListener('keydown', onKey)
  }, [menuOpen])

  return (
    <div className="relative z-10">
      {/* phone only: the way to open the side panel */}
      <div className="sticky top-0 z-30 flex items-center gap-3 border-b border-line bg-night/90 px-4 py-3 backdrop-blur-md md:hidden">
        <button
          type="button"
          aria-label={t('menu.open')}
          aria-expanded={menuOpen}
          onClick={() => setMenuOpen((o) => !o)}
          className="grid size-8 place-items-center border border-line text-soft hover:border-cyan hover:text-cyan"
        >
          <svg width="16" height="16" viewBox="0 0 16 16" aria-hidden="true" stroke="currentColor" strokeWidth="1.5">
            <path d="M2 4h12M2 8h12M2 12h12" />
          </svg>
        </button>
        <Brand />
      </div>

      <div
        className={`transition-[grid-template-columns] duration-200 ease-out motion-reduce:transition-none md:grid ${
          collapsed ? 'md:grid-cols-[64px_minmax(0,1fr)]' : 'md:grid-cols-[230px_minmax(0,1fr)]'
        }`}
      >
        <aside
          aria-label={t('menu.panel')}
          className={`group/panel sticky top-0 z-20 hidden h-screen flex-col border-r border-line py-5 md:flex ${collapsed ? 'px-2' : 'px-3'}`}
        >
          <div className={`mb-8 flex items-center ${collapsed ? 'justify-center' : 'px-2'}`}>
            {collapsed ? (
              <span title="Ward">
                <Logo />
                <span className="sr-only">Ward</span>
              </span>
            ) : (
              <Brand />
            )}
          </div>
          {/* the handle on the panel's edge, halfway down: collapses and expands it */}
          <button
            type="button"
            onClick={toggle}
            aria-expanded={!collapsed}
            aria-label={t(collapsed ? 'menu.expand' : 'menu.collapse')}
            title={t(collapsed ? 'menu.expand' : 'menu.collapse')}
            className="absolute top-1/2 -right-3 grid size-6 -translate-y-1/2 place-items-center rounded-full border border-line bg-night text-muted transition-colors group-hover/panel:border-cyan/60 group-hover/panel:text-soft hover:!border-cyan hover:!text-cyan"
          >
            <svg
              width="10"
              height="10"
              viewBox="0 0 10 10"
              fill="none"
              stroke="currentColor"
              strokeWidth="1.5"
              aria-hidden="true"
              className={`transition-transform duration-200 ${collapsed ? 'rotate-180' : ''}`}
            >
              <path d="M6.5 2 3.5 5l3 3" />
            </svg>
          </button>
          <SideMenu collapsed={collapsed} />
          <PanelFoot collapsed={collapsed} />
        </aside>
        <div className="min-w-0">
          <Outlet />
        </div>
      </div>

      <AnimatePresence>
        {menuOpen && (
          <div role="dialog" aria-modal="true" aria-label={t('menu.label')} className="fixed inset-0 z-40 md:hidden">
            <motion.button
              type="button"
              aria-label={t('menu.close')}
              onClick={close}
              className="absolute inset-0 bg-night/70"
              initial={{ opacity: 0 }}
              animate={{ opacity: 1 }}
              exit={{ opacity: 0 }}
            />
            <motion.div
              className="absolute top-0 bottom-0 left-0 flex w-64 flex-col border-r border-line bg-night px-3 py-5"
              initial={{ x: -24, opacity: 0 }}
              animate={{ x: 0, opacity: 1 }}
              exit={{ x: -24, opacity: 0 }}
              transition={{ duration: 0.2 }}
            >
              <div className="mb-8 px-2">
                <Brand />
              </div>
              <SideMenu onNavigate={close} />
              <PanelFoot collapsed={false} />
            </motion.div>
          </div>
        )}
      </AnimatePresence>
    </div>
  )
}

// The foot of the side panel: PT | EN (stacked when collapsed) and the profile photo
function PanelFoot({ collapsed }: { collapsed: boolean }) {
  const saveLanguage = useSaveLanguage()
  return (
    <div
      className={`mt-auto flex border-t border-line pt-4 text-sm text-soft ${
        collapsed ? 'flex-col items-center gap-4' : 'items-center justify-between px-2'
      }`}
    >
      <LanguageSwitch
        vertical={collapsed}
        onChoose={(language) => saveLanguage.mutate(language, { onSuccess: clearPendingChoice })}
      />
      <Profile align={collapsed ? 'left' : 'right'} />
    </div>
  )
}
