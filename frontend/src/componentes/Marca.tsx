// O logo do Ward: uma torre de vigia vista de cima, um quadrado guardando um losango.
export function Logo({ tamanho = 24 }: { tamanho?: number }) {
  return (
    <svg
      width={tamanho}
      height={tamanho}
      viewBox="0 0 24 24"
      fill="none"
      stroke="currentColor"
      strokeWidth={1.4}
      aria-hidden="true"
      className="text-ciano"
    >
      <rect x="3" y="3" width="18" height="18" />
      <path d="M12 6.5 17.5 12 12 17.5 6.5 12Z" />
      <circle cx="12" cy="12" r="1.3" fill="currentColor" stroke="none" />
    </svg>
  )
}

export function Marca() {
  return (
    <div className="flex items-center gap-2.5 font-titulo text-xl font-bold">
      <Logo />
      Ward
    </div>
  )
}
