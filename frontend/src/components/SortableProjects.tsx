import {
  closestCenter,
  DndContext,
  type DragEndEvent,
  KeyboardSensor,
  PointerSensor,
  useSensor,
  useSensors,
} from '@dnd-kit/core'
import { rectSortingStrategy, SortableContext, sortableKeyboardCoordinates, useSortable } from '@dnd-kit/sortable'
import { CSS } from '@dnd-kit/utilities'
import type { KeyboardEvent, ReactNode } from 'react'
import { useTranslation } from 'react-i18next'
import type { Project } from '../api/types'
import { reorder } from './reorder'

// The dashboard's cards can be dragged to change their order (@dnd-kit).
//   - Mouse and touch: the whole card. The drag only starts after 8 px of movement, so clicks on the card's
//     buttons (↻, ⋯) still work.
//   - Keyboard: focus the card itself (Tab), Space picks it up, the arrows move it, Space drops it, Esc cancels.
//     Keys pressed on the buttons inside the card do not start a drag.
// On drop, onReorder gets every id in the new order.

interface Props {
  projects: Project[]
  onReorder: (ids: string[]) => void
  children: (project: Project, index: number) => ReactNode
}

export function SortableProjects({ projects, onReorder, children }: Props) {
  const { t } = useTranslation()
  const ids = projects.map((p) => p.id)
  const nameOf = (id: string | number) => projects.find((p) => p.id === id)?.name ?? ''
  const positionOf = (id: string | number) => ids.indexOf(String(id)) + 1
  const sensors = useSensors(
    useSensor(PointerSensor, { activationConstraint: { distance: 8 } }),
    useSensor(KeyboardSensor, { coordinateGetter: sortableKeyboardCoordinates }),
  )

  const drop = ({ active, over }: DragEndEvent) => {
    const next = reorder(ids, String(active.id), over ? String(over.id) : null)
    if (next) onReorder(next)
  }

  return (
    <DndContext
      sensors={sensors}
      collisionDetection={closestCenter}
      onDragEnd={drop}
      accessibility={{
        screenReaderInstructions: { draggable: t('order.instructions') },
        announcements: {
          onDragStart: ({ active }) => t('order.picked', { name: nameOf(active.id) }),
          onDragOver: ({ active, over }) =>
            over ? t('order.over', { name: nameOf(active.id), position: positionOf(over.id), total: ids.length }) : undefined,
          onDragEnd: ({ active, over }) =>
            over
              ? t('order.dropped', { name: nameOf(active.id), position: positionOf(over.id), total: ids.length })
              : undefined,
          onDragCancel: ({ active }) => t('order.cancelled', { name: nameOf(active.id) }),
        },
      }}
    >
      <SortableContext items={ids} strategy={rectSortingStrategy}>
        {projects.map((project, i) => (
          <Sortable key={project.id} id={project.id} name={project.name}>
            {children(project, i)}
          </Sortable>
        ))}
      </SortableContext>
    </DndContext>
  )
}

function Sortable({ id, name, children }: { id: string; name: string; children: ReactNode }) {
  const { t } = useTranslation()
  const { attributes, listeners, setNodeRef, transform, transition, isDragging } = useSortable({ id })
  // only keys pressed on the card itself start a drag, not the ones on its buttons
  const onKeyDown = (e: KeyboardEvent<HTMLDivElement>) => {
    if (e.target === e.currentTarget) listeners?.onKeyDown?.(e)
  }

  return (
    <div
      ref={setNodeRef}
      {...attributes}
      {...listeners}
      onKeyDown={onKeyDown}
      aria-roledescription={t('order.role')}
      aria-label={t('order.label', { name })}
      style={{ transform: CSS.Translate.toString(transform), transition }}
      className={`relative touch-manipulation outline-offset-4 ${
        isDragging ? 'z-30 cursor-grabbing opacity-90 drop-shadow-[0_18px_40px_rgb(0_0_0/0.55)]' : 'cursor-grab'
      }`}
    >
      {children}
    </div>
  )
}
