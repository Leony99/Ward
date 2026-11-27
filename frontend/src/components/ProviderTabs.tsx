import { useRef, type KeyboardEvent } from 'react'
import { tabId } from './tabs'

// One tab per provider, the same on every page of the "How" group (Providers, How to get a key): the provider's name
// and, when given, a count; ← → move between them (and choose), as in any tab list. The page renders the chosen
// provider's panel with panelProps(idBase, key) from tabs.ts, so the panel is named by its tab.
export interface TabItem {
  key: string
  name: string
  count?: number
}

export function ProviderTabs({ items, current, onChoose, label, idBase }: {
  items: TabItem[]
  current: string
  onChoose: (key: string) => void
  label: string
  idBase: string
}) {
  const tabs = useRef<(HTMLButtonElement | null)[]>([])

  function onKey(e: KeyboardEvent, index: number) {
    const step = e.key === 'ArrowRight' ? 1 : e.key === 'ArrowLeft' ? -1 : 0
    if (step === 0) return
    e.preventDefault()
    const next = (index + step + items.length) % items.length
    onChoose(items[next].key)
    tabs.current[next]?.focus()
  }

  return (
    <div role="tablist" aria-label={label} className="flex gap-1 overflow-x-auto border-b border-line">
      {items.map((item, i) => {
        const selected = item.key === current
        return (
          <button
            key={item.key}
            ref={(el) => {
              tabs.current[i] = el
            }}
            type="button"
            role="tab"
            id={tabId(idBase, item.key)}
            aria-selected={selected}
            aria-controls={`${idBase}-panel`}
            tabIndex={selected ? 0 : -1}
            onClick={() => onChoose(item.key)}
            onKeyDown={(e) => onKey(e, i)}
            className={`-mb-px flex shrink-0 items-baseline gap-2 border-b-2 px-4 py-2.5 text-sm font-semibold whitespace-nowrap transition-colors ${
              selected ? 'border-cyan text-ink' : 'border-transparent text-muted hover:text-ink'
            }`}
          >
            <span>{item.name}</span>
            {item.count !== undefined && <span className={`text-xs font-normal ${selected ? 'text-cyan' : ''}`}>{item.count}</span>}
          </button>
        )
      })}
    </div>
  )
}
