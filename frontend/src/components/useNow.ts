import { useEffect, useState } from 'react'

// The current time, updated every second: keeps the "12 s ago" moving without fetching anything from the API
export function useNow(intervalMs = 1000): Date {
  const [now, setNow] = useState(() => new Date())
  useEffect(() => {
    const id = setInterval(() => setNow(new Date()), intervalMs)
    return () => clearInterval(id)
  }, [intervalMs])
  return now
}
