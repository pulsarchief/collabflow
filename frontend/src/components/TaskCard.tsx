import { useCallback } from 'react';
import { useDraggable, useDroppable } from '@dnd-kit/core';
import type { TaskResponse } from '../api/types';

const priorityStyles: Record<string, string> = {
  LOW: 'bg-slate-100 text-slate-600',
  MEDIUM: 'bg-sky-100 text-sky-800',
  HIGH: 'bg-amber-100 text-amber-800',
  URGENT: 'bg-red-100 text-red-800',
};

interface TaskCardProps {
  task: TaskResponse;
  readOnly: boolean;
  assigneeLabel: string | null;
  onOpen: (task: TaskResponse) => void;
}

export default function TaskCard({ task, readOnly, assigneeLabel, onOpen }: TaskCardProps) {
  const drag = useDraggable({
    id: task.id,
    disabled: readOnly,
    data: { type: 'task', task },
  });
  const drop = useDroppable({
    id: `task-${task.id}`,
    disabled: readOnly,
    data: { type: 'task', taskId: task.id },
  });

  // One stable callback for both hooks: an inline ref would be torn down
  // and re-attached on every render, which can cancel an in-progress drag.
  // No transform here either — the DragOverlay renders the moving copy.
  const setRefs = useCallback(
    (node: HTMLElement | null) => {
      drag.setNodeRef(node);
      drop.setNodeRef(node);
    },
    [drag.setNodeRef, drop.setNodeRef],
  );

  return (
    <div
      ref={setRefs}
      {...drag.attributes}
      {...drag.listeners}
      onClick={() => onOpen(task)}
      className={`touch-none rounded-md bg-white p-3 shadow-sm ring-1 ring-slate-200 ${
        readOnly ? 'cursor-pointer' : 'cursor-grab active:cursor-grabbing'
      } ${drag.isDragging ? 'opacity-50' : ''}`}
    >
      <p className="text-sm font-medium text-slate-900">{task.title}</p>
      {task.description && <p className="mt-1 line-clamp-2 text-sm text-slate-500">{task.description}</p>}
      <div className="mt-2 flex items-center gap-2">
        <span className={`rounded px-1.5 py-0.5 text-xs font-medium ${priorityStyles[task.priority] ?? priorityStyles.MEDIUM}`}>
          {task.priority}
        </span>
        <span className="flex-1" />
        {assigneeLabel && <span className="truncate text-xs text-slate-400">{assigneeLabel}</span>}
      </div>
    </div>
  );
}
