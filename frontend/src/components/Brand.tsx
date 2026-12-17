// Ward's symbol: a watchtower seen from above, a square guarding a diamond (from Tesseract). Drawn on a 24 grid, shown at
// 26 px: the square and the diamond with 1.4 px lines (1.5 px on screen) and a small dot, all with the same weight. The tab icon
// (public/favicon.svg) has its own 16 px drawing. The first drawing is kept in docs/frontend/brand/symbol-tesseract.svg (from the repository root); the
// eye option in symbol-eye.svg.
export function Logo({ size = 26 }: { size?: number }) {
  return (
    <svg width={size} height={size} viewBox="0 0 24 24" fill="none" stroke="currentColor" aria-hidden="true" className="block shrink-0 text-cyan">
      <rect x="3.5" y="3.5" width="17" height="17" strokeWidth={1.4} />
      <path d="M12 7 17 12 12 17 7 12Z" strokeWidth={1.4} />
      <circle cx="12" cy="12" r="1.1" fill="currentColor" stroke="none" />
    </svg>
  )
}

export function Brand() {
  return (
    <div className="flex items-center gap-2.5 font-display text-xl font-bold">
      <Logo />
      Ward
    </div>
  )
}
