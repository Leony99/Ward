// Ward's logo: a watchtower seen from above, a square guarding a diamond.
export function Logo({ size = 24 }: { size?: number }) {
  return (
    <svg
      width={size}
      height={size}
      viewBox="0 0 24 24"
      fill="none"
      stroke="currentColor"
      strokeWidth={1.4}
      aria-hidden="true"
      className="text-cyan"
    >
      <rect x="3" y="3" width="18" height="18" />
      <path d="M12 6.5 17.5 12 12 17.5 6.5 12Z" />
      <circle cx="12" cy="12" r="1.3" fill="currentColor" stroke="none" />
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
