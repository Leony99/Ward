import { arrayMove } from '@dnd-kit/sortable'

// The new order after dropping "active" on the place of "over"; null when nothing changes
export function reorder(ids: string[], active: string, over: string | null): string[] | null {
  const from = ids.indexOf(active)
  const to = over === null ? -1 : ids.indexOf(over)
  if (from < 0 || to < 0 || from === to) return null
  return arrayMove(ids, from, to)
}
