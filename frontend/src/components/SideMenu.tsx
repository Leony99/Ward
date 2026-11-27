import { Link } from '@tanstack/react-router'
import { useId, type ReactNode } from 'react'
import { useTranslation } from 'react-i18next'

// The side menu: the pages in groups, each with an icon. The current page is marked (aria-current, a cyan bar on the
// left). The icons have 1 px lines, the straight ones on whole pixels (thin and sharp). Collapsed, only the icons
// show: the page's name stays for screen readers and shows on hover.

const icon = (path: ReactNode) => (
  <svg viewBox="0 0 16 16" width="18" height="18" fill="none" stroke="currentColor" strokeWidth="1" aria-hidden="true" className="shrink-0">
    {path}
  </svg>
)

const GROUPS = [
  {
    label: 'menu.groups.monitoring',
    pages: [
      {
        to: '/',
        label: 'menu.projects',
        exact: true,
        // four boxes: the projects' cards
        icon: icon(
          <g shapeRendering="crispEdges">
            <rect x="2.5" y="2.5" width="4" height="4" />
            <rect x="9.5" y="2.5" width="4" height="4" />
            <rect x="2.5" y="9.5" width="4" height="4" />
            <rect x="9.5" y="9.5" width="4" height="4" />
          </g>,
        ),
      },
    ],
  },
  {
    label: 'menu.groups.how',
    pages: [
      {
        to: '/how-it-works',
        label: 'menu.howWorks',
        exact: false,
        // boxes joined by arrows: the steps of a check
        icon: icon(
          <>
            <g shapeRendering="crispEdges">
              <rect x="1.5" y="5.5" width="4" height="5" />
              <rect x="10.5" y="5.5" width="4" height="5" />
              <path d="M5.5 8.5h5" />
            </g>
            <path d="M8.5 6.5l2 2-2 2" />
          </>,
        ),
      },
      {
        to: '/providers',
        label: 'menu.providers',
        exact: false,
        // stacked layers: what Ward watches at each provider, layer by layer
        icon: icon(
          <>
            <path d="M2.5 5.5 8 3l5.5 2.5L8 8z" />
            <path d="M2.5 8.5 8 11l5.5-2.5M2.5 11 8 13.5l5.5-2.5" />
          </>,
        ),
      },
      {
        to: '/how-to-get-a-key',
        label: 'menu.getKey',
        exact: false,
        // a key
        icon: icon(
          <>
            <circle cx="5" cy="8.5" r="2.5" />
            <path d="M7.5 8.5h7M12.5 8.5v2M14.5 8.5v2.5" shapeRendering="crispEdges" />
          </>,
        ),
      },
    ],
  },
] as const

export function SideMenu({ onNavigate, collapsed = false }: { onNavigate?: () => void; collapsed?: boolean }) {
  const { t } = useTranslation()
  const id = useId()
  return (
    <nav aria-label={t('menu.label')} className="grid gap-6">
      {GROUPS.map((group, g) => (
        <div key={group.label} className="grid gap-1">
          <p
            id={`${id}-${g}`}
            className={
              collapsed
                ? 'sr-only'
                : 'px-3 pb-1 text-[11px] tracking-[0.14em] text-muted uppercase'
            }
          >
            {t(group.label)}
          </p>
          {collapsed && g > 0 && <hr aria-hidden="true" className="mx-2 mb-1 border-line" />}
          <ul aria-labelledby={`${id}-${g}`} className="grid gap-1">
            {group.pages.map((page) => (
              <li key={page.to}>
                <Link
                  to={page.to}
                  activeOptions={{ exact: page.exact }}
                  onClick={onNavigate}
                  title={collapsed ? t(page.label) : undefined}
                  className={`flex items-center gap-2.5 border-l-2 border-transparent py-2 text-sm text-soft transition-colors hover:text-ink data-[status=active]:border-cyan data-[status=active]:bg-cyan/[0.05] data-[status=active]:text-ink ${collapsed ? 'justify-center px-0' : 'px-3'}`}
                >
                  {page.icon}
                  <span className={collapsed ? 'sr-only' : 'truncate'}>{t(page.label)}</span>
                </Link>
              </li>
            ))}
          </ul>
        </div>
      ))}
    </nav>
  )
}
