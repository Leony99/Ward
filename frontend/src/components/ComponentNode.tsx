import { useTranslation } from 'react-i18next'
import type { Component } from '../api/types'
import { checkErrorText, relativeTime } from './status'
import { StatusMark } from './StatusMark'

// A box on the map: the status diamond, the provider and the name, and on the right what the last check said.
const BORDER = {
  UP: 'border-up/30',
  DOWN: 'border-down/55 bg-down/[0.07]',
  UNMONITORED: 'border-dashed border-line',
  CHECKING: 'border-line',
} as const

export function ComponentNode({ component, now }: { component: Component; now: Date }) {
  return (
    <div
      data-status={component.status}
      className={`grid grid-cols-[auto_1fr_auto] items-center gap-3 border bg-ink/[0.03] px-3.5 py-3 transition-colors duration-500 ${BORDER[component.status]}`}
    >
      <StatusMark status={component.status} />
      <div className="min-w-0">
        {component.providerLabel && (
          <p className="truncate text-[10px] tracking-[0.16em] text-muted uppercase">{component.providerLabel}</p>
        )}
        <h3 className="truncate font-body text-[15px] font-semibold tracking-normal">{component.name}</h3>
      </div>
      <Detail component={component} now={now} />
    </div>
  )
}

function Detail({ component, now }: { component: Component; now: Date }) {
  const { t } = useTranslation()
  const base = 'text-right font-mono text-xs whitespace-nowrap'
  const small = 'block font-body text-[11px] text-muted'

  switch (component.status) {
    case 'UP':
      return (
        <p className={`${base} text-soft`}>
          <span>{component.latencyMs} ms</span>
          <span className={small}>HTTP {component.httpStatus}</span>
        </p>
      )
    case 'DOWN': {
      const error = component.error ? checkErrorText(component.error, t) : undefined
      return (
        <p className={`${base} text-down`} title={error}>
          {/* the error may be long ("connection refused"): cut with "…" and shown in full on hover */}
          <span className="block max-w-36 truncate">{component.httpStatus ? `HTTP ${component.httpStatus}` : error}</span>
          <span className={small}>{relativeTime(component.checkedAt, now, t)}</span>
        </p>
      )
    }
    case 'UNMONITORED':
      return <p className="text-right text-xs whitespace-nowrap text-muted">{t('node.unmonitored')}</p>
    case 'CHECKING':
      return <p className="text-right text-xs whitespace-nowrap text-cyan">{t('node.checking')}</p>
  }
}
