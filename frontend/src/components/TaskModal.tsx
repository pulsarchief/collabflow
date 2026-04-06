import { useState } from 'react';
import Modal from './Modal';
import { TASK_PRIORITIES, TASK_STATUSES } from '../api/types';
import type { TaskPriority, TaskResponse, TaskStatus } from '../api/types';

export interface AssigneeOption {
  userId: string;
  label: string;
}

export interface TaskFormValues {
  title: string;
  description: string;
  status: TaskStatus;
  priority: TaskPriority;
  assignedTo: string;
}

interface TaskModalProps {
  task: TaskResponse | null;
  readOnly: boolean;
  canModerate: boolean;
  assigneeOptions: AssigneeOption[];
  onClose: () => void;
  onSave: (values: TaskFormValues) => void;
  onDelete?: (task: TaskResponse) => void;
}

export default function TaskModal({
  task,
  readOnly,
  canModerate,
  assigneeOptions,
  onClose,
  onSave,
  onDelete,
}: TaskModalProps) {
  const creating = task === null;
  const [title, setTitle] = useState(task?.title ?? '');
  const [description, setDescription] = useState(task?.description ?? '');
  const [status, setStatus] = useState<TaskStatus>(task?.status ?? 'BACKLOG');
  const [priority, setPriority] = useState<TaskPriority>(task?.priority ?? 'MEDIUM');
  const [assignedTo, setAssignedTo] = useState(task?.assignedTo ?? '');
  const [confirmingDelete, setConfirmingDelete] = useState(false);

  const moderateLocked = readOnly || (!creating && !canModerate);

  const submit = () => {
    if (!title.trim()) return;
    onSave({ title: title.trim(), description, status, priority, assignedTo });
  };

  return (
    <Modal title={creating ? 'New task' : 'Task details'} onClose={onClose}>
      <div className="space-y-3">
        <label className="block text-sm text-slate-700">
          Title
          <input
            required
            disabled={readOnly}
            value={title}
            onChange={(e) => setTitle(e.target.value)}
            className="mt-1 w-full rounded border border-slate-300 px-3 py-2 disabled:bg-slate-50"
          />
        </label>
        <label className="block text-sm text-slate-700">
          Description
          <textarea
            disabled={readOnly}
            value={description}
            onChange={(e) => setDescription(e.target.value)}
            rows={3}
            className="mt-1 w-full rounded border border-slate-300 px-3 py-2 disabled:bg-slate-50"
          />
        </label>
        <div className="flex gap-3">
          {!creating && (
            <label className="block flex-1 text-sm text-slate-700">
              Status
              <select
                disabled={readOnly}
                value={status}
                onChange={(e) => setStatus(e.target.value as TaskStatus)}
                className="mt-1 w-full rounded border border-slate-300 px-2 py-2 disabled:bg-slate-50"
              >
                {TASK_STATUSES.map((s) => (
                  <option key={s} value={s}>
                    {s.replace('_', ' ')}
                  </option>
                ))}
              </select>
            </label>
          )}
          <label className="block flex-1 text-sm text-slate-700">
            Priority
            <select
              disabled={moderateLocked}
              value={priority}
              onChange={(e) => setPriority(e.target.value as TaskPriority)}
              className="mt-1 w-full rounded border border-slate-300 px-2 py-2 disabled:bg-slate-50"
            >
              {TASK_PRIORITIES.map((p) => (
                <option key={p} value={p}>
                  {p}
                </option>
              ))}
            </select>
          </label>
        </div>
        <label className="block text-sm text-slate-700">
          Assignee
          <select
            disabled={moderateLocked}
            value={assignedTo}
            onChange={(e) => setAssignedTo(e.target.value)}
            className="mt-1 w-full rounded border border-slate-300 px-2 py-2 disabled:bg-slate-50"
          >
            <option value="">Unassigned</option>
            {assigneeOptions.map((option) => (
              <option key={option.userId} value={option.userId}>
                {option.label}
              </option>
            ))}
          </select>
        </label>

        <div className="flex items-center gap-2 pt-1">
          {!creating && !readOnly && canModerate && onDelete && (
            <button
              type="button"
              onClick={() => (confirmingDelete ? onDelete(task) : setConfirmingDelete(true))}
              className="rounded border border-red-300 px-3 py-2 text-sm text-red-700 hover:bg-red-50"
            >
              {confirmingDelete ? 'Confirm delete?' : 'Delete'}
            </button>
          )}
          <span className="flex-1" />
          <button
            type="button"
            onClick={onClose}
            className="rounded border border-slate-300 px-3 py-2 text-sm"
          >
            {readOnly ? 'Close' : 'Cancel'}
          </button>
          {!readOnly && (
            <button
              type="button"
              onClick={submit}
              disabled={!title.trim()}
              className="rounded bg-slate-900 px-3 py-2 text-sm font-medium text-white disabled:opacity-50"
            >
              {creating ? 'Create task' : 'Save changes'}
            </button>
          )}
        </div>
      </div>
    </Modal>
  );
}
