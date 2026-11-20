import type { ArrowStyle } from './status'

// The arrow between two components. "flow" has a cyan pulse running down; "broken" is dashed red.
const LINE: Record<ArrowStyle, string> = {
  flow: 'bg-line',
  neutral: 'bg-line',
  broken: 'bg-[repeating-linear-gradient(var(--color-down)_0_3px,transparent_3px_6px)]',
}

export function Arrow({ style }: { style: ArrowStyle }) {
  return (
    <div data-arrow={style} aria-hidden="true" className={`relative mx-auto h-6 w-px ${LINE[style]}`}>
      {style === 'flow' && (
        <span className="absolute -left-px h-2 w-[3px] animate-[flow_1.8s_linear_infinite] bg-cyan shadow-[0_0_8px_var(--color-cyan)]" />
      )}
      <span
        className={`absolute bottom-0 -left-1 size-[7px] rotate-45 border-r border-b ${style === 'broken' ? 'border-down' : 'border-muted'}`}
      />
    </div>
  )
}
