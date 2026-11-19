import { useEffect, useState } from 'react'

// A hora atual, atualizada a cada segundo: mantém o "há 12 s" andando sem buscar nada na API
export function useAgora(intervaloMs = 1000): Date {
  const [agora, setAgora] = useState(() => new Date())
  useEffect(() => {
    const id = setInterval(() => setAgora(new Date()), intervaloMs)
    return () => clearInterval(id)
  }, [intervaloMs])
  return agora
}
