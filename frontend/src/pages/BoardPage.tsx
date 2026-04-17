import { useCallback, useEffect, useRef, useState } from 'react';
import { Link, useParams } from 'react-router-dom';
import {
  DndContext,
  DragOverlay,
  PointerSensor,
  closestCenter,
  pointerWithin,
  useDroppable,
  useSensor,
  useSensors,
} from '@dnd-kit/core';
import type { CollisionDetection, DragEndEvent } from '@dnd-kit/core';
import { ApiError } from '../api/client';
import {
  createTask,
  deleteTask,
  getProject,
  getSummary,
  listProjectMembers,
  listTasks,
  updateTask,
} from '../api/tasks';
import { listMembers } from '../api/workspaces';
import ProjectMembersModal from '../components/ProjectMembersModal';
import TaskCard from '../components/TaskCard';
import TaskModal from '../components/TaskModal';
import type { AssigneeOption, TaskFormValues } from '../components/TaskModal';
import { BoardSync } from '../realtime/boardSync';
import type { SyncStatus } from '../realtime/boardSync';
import { useAuth } from '../state/AuthContext';
import { useToast } from '../state/Toast';
import { TASK_STATUSES, projectAtLeast } from '../api/types';
import type { Project, ProjectSummary, TaskResponse, TaskStatus, TaskUpdateRequest } from '../api/types';

type ModalState = { mode: 'create' } | { mode: 'edit'; task: TaskResponse } | null;

// Prefer card-level hits over the enclosing column drop zone so aiming
// between two cards picks a card; the column zone is the fallback
// (dropping on empty column space appends to the bottom).
const cardPriorityCollision: CollisionDetection = (args) => {
  const within = pointerWithin(args);
  if (within.some((c) => String(c.id).startsWith('task-'))) {
    return closestCenter({
      ...args,
      droppableContainers: args.droppableContainers.filter((d) => String(d.id).startsWith('task-')),
    });
  }
  return within.length > 0 ? within : closestCenter(args);
};

function sortColumn(tasks: TaskResponse[]): TaskResponse[] {
  return [...tasks].sort(
    (a, b) => a.position - b.position || a.createdAt.localeCompare(b.createdAt) || a.id.localeCompare(b.id),
  );
}

interface ColumnProps {
  status: TaskStatus;
  title: string;
  tasks: TaskResponse[];
  readOnly: boolean;
  assigneeLabelFor: (task: TaskResponse) => string | null;
  onOpen: (task: TaskResponse) => void;
}

function BoardColumn({ status, title, tasks, readOnly, assigneeLabelFor, onOpen }: ColumnProps) {
  const drop = useDroppable({
    id: `column-${status}`,
    disabled: readOnly,
    data: { type: 'column', status },
  });
  return (
    <section
      ref={drop.setNodeRef}
      className={`flex min-h-40 flex-col rounded-lg bg-slate-100 p-2 ${drop.isOver ? 'ring-2 ring-sky-400' : ''}`}
    >
      <h3 className="px-1 py-1 text-sm font-semibold text-slate-700">
        {title} <span className="font-normal text-slate-400">({tasks.length})</span>
      </h3>
      <div className="flex flex-col gap-2">
        {tasks.map((task) => (
          <TaskCard key={task.id} task={task} readOnly={readOnly} assigneeLabel={assigneeLabelFor(task)} onOpen={onOpen} />
        ))}
        {tasks.length === 0 && <p className="px-1 py-3 text-center text-sm text-slate-400">No tasks</p>}
      </div>
    </section>
  );
}

export default function BoardPage() {
  const { wsId = '', pid = '' } = useParams();
  const { token, user } = useAuth();
  const toast = useToast();

  const [project, setProject] = useState<Project | null>(null);
  const [tasks, setTasks] = useState<TaskResponse[]>([]);
  const [summary, setSummary] = useState<ProjectSummary | null>(null);
  const [bootError, setBootError] = useState<string | null>(null);
  const [accessLost, setAccessLost] = useState<'suspended' | 'revoked' | null>(null);
  const [syncStatus, setSyncStatus] = useState<SyncStatus>('connecting');
  const [lastSeq, setLastSeq] = useState(0);
  const [activeTask, setActiveTask] = useState<TaskResponse | null>(null);
  const [modal, setModal] = useState<ModalState>(null);
  const [membersOpen, setMembersOpen] = useState(false);
  const [assigneeOptions, setAssigneeOptions] = useState<AssigneeOption[]>([]);
  const [reloadKey, setReloadKey] = useState(0);
  // A real drag ends with a click event on the card; swallow that one
  // click so ending a drag doesn't pop the edit modal open.
  const suppressClickRef = useRef(false);

  const tasksRef = useRef<TaskResponse[]>([]);
  const commitTasks = useCallback((next: TaskResponse[]) => {
    tasksRef.current = next;
    setTasks(next);
  }, []);

  const refreshSummary = useCallback(async () => {
    try {
      setSummary(await getSummary(wsId, pid));
    } catch {
      // The next STOMP event will trigger another refresh.
    }
  }, [wsId, pid]);

  const refetchTasks = useCallback(async () => {
    try {
      commitTasks(await listTasks(wsId, pid));
    } catch {
      // Keep the current board; a later event/poll will resync.
    }
  }, [wsId, pid, commitTasks]);

  const loadAssigneeOptions = useCallback(async () => {
    const [memberResult, projectMemberResult] = await Promise.allSettled([
      listMembers(wsId),
      listProjectMembers(wsId, pid),
    ]);
    const byId = new Map<string, AssigneeOption>();
    if (memberResult.status === 'fulfilled') {
      for (const m of memberResult.value) byId.set(m.userId, { userId: m.userId, label: m.email });
    }
    if (projectMemberResult.status === 'fulfilled') {
      for (const m of projectMemberResult.value) {
        if (!byId.has(m.userId)) byId.set(m.userId, { userId: m.userId, label: m.userId.slice(0, 8) });
      }
    }
    setAssigneeOptions([...byId.values()]);
  }, [wsId, pid]);

  useEffect(() => {
    if (!token) return;
    let cancelled = false;

    const sync = new BoardSync(wsId, pid, token, {
      onTasks: commitTasks,
      onStatus: (status, seq) => {
        setSyncStatus(status);
        setLastSeq(seq);
      },
      onSummaryRefresh: () => void refreshSummary(),
      onAccessLost: (kind) => setAccessLost(kind),
    });

    void (async () => {
      try {
        const [proj, taskList, summ] = await Promise.all([
          getProject(wsId, pid),
          listTasks(wsId, pid),
          getSummary(wsId, pid),
        ]);
        if (cancelled) return;
        setProject(proj);
        commitTasks(taskList);
        setSummary(summ);
        setBootError(null);
        setAccessLost(null);
        sync.start(proj.eventSequence, taskList);
        void loadAssigneeOptions();
      } catch (e) {
        if (cancelled) return;
        if (e instanceof ApiError && e.status === 403) setAccessLost('suspended');
        else if (e instanceof ApiError && e.status === 404) setAccessLost('revoked');
        else setBootError(e instanceof ApiError ? e.message : 'Could not load this board.');
      }
    })();

    return () => {
      cancelled = true;
      sync.dispose();
    };
  }, [wsId, pid, token, reloadKey, commitTasks, refreshSummary, loadAssigneeOptions]);

  const sensors = useSensors(
    useSensor(PointerSensor, { activationConstraint: { distance: 6 } }),
  );

  const effectiveRole = project?.effectiveRole ?? null;
  const canEdit = projectAtLeast(effectiveRole, 'PROJECT_CONTRIBUTOR');
  const readOnly = !canEdit || accessLost !== null;

  const canModerate = (task: TaskResponse): boolean => {
    if (!user) return false;
    return (
      effectiveRole === 'PROJECT_OWNER' || user.userId === task.createdBy || user.userId === task.assignedTo
    );
  };

  const assigneeLabelFor = (task: TaskResponse): string | null => {
    if (!task.assignedTo) return null;
    return assigneeOptions.find((o) => o.userId === task.assignedTo)?.label ?? task.assignedTo.slice(0, 8);
  };

  const armClickSuppression = () => {
    suppressClickRef.current = true;
    window.setTimeout(() => {
      suppressClickRef.current = false;
    }, 0);
  };

  const openTask = (task: TaskResponse) => {
    if (suppressClickRef.current) return;
    setModal({ mode: 'edit', task });
  };

  const upsertTask = (incoming: TaskResponse) => {
    const exists = tasksRef.current.some((t) => t.id === incoming.id);
    commitTasks(
      exists
        ? tasksRef.current.map((t) => (t.id === incoming.id ? incoming : t))
        : [...tasksRef.current, incoming],
    );
  };

  const onDragEnd = async (event: DragEndEvent) => {
    setActiveTask(null);
    armClickSuppression();
    if (readOnly || !event.over) return;
    const dragged = tasksRef.current.find((t) => t.id === String(event.active.id));
    if (!dragged) return;

    let targetStatus: TaskStatus;
    let insertIndex: number;
    const overId = String(event.over.id);

    if (overId.startsWith('column-')) {
      const status = (event.over.data.current as { status?: TaskStatus } | undefined)?.status;
      targetStatus = status ?? (overId.replace('column-', '') as TaskStatus);
      const column = sortColumn(tasksRef.current.filter((t) => t.status === targetStatus && t.id !== dragged.id));
      insertIndex = column.length;
    } else {
      const overTaskId = overId.replace('task-', '');
      if (overTaskId === dragged.id) return;
      const overTask = tasksRef.current.find((t) => t.id === overTaskId);
      if (!overTask) return;
      targetStatus = overTask.status;
      const column = sortColumn(tasksRef.current.filter((t) => t.status === targetStatus && t.id !== dragged.id));
      const overIndex = column.findIndex((t) => t.id === overTaskId);
      const activeRect = event.active.rect.current.translated;
      const overRect = event.over.rect;
      const activeCenterY = activeRect ? activeRect.top + activeRect.height / 2 : 0;
      const overCenterY = overRect.top + overRect.height / 2;
      insertIndex = overIndex + (activeCenterY < overCenterY ? 0 : 1);
    }

    const column = sortColumn(tasksRef.current.filter((t) => t.status === targetStatus && t.id !== dragged.id));
    const prev = column[insertIndex - 1];
    const next = column[insertIndex];
    const requested = !prev && !next ? 1000 : !prev ? Math.floor(next.position / 2) : !next ? prev.position + 1000 : Math.floor((prev.position + next.position) / 2);

    if (targetStatus === dragged.status && requested === dragged.position) return;

    const previous = tasksRef.current;
    commitTasks([...previous.filter((t) => t.id !== dragged.id), { ...dragged, status: targetStatus, position: requested }]);

    try {
      const response = await updateTask(wsId, pid, dragged.id, {
        status: targetStatus,
        position: requested,
        version: dragged.version,
      });
      const current = tasksRef.current.find((t) => t.id === response.id);
      if (current && response.version >= current.version) {
        commitTasks(tasksRef.current.map((t) => (t.id === response.id ? response : t)));
      }
      if (response.position !== requested) await refetchTasks();
      void refreshSummary();
    } catch (e) {
      commitTasks(previous);
      if (e instanceof ApiError && e.status === 409) {
        toast('Task was updated by another teammate — synced latest state');
        await Promise.all([refetchTasks(), refreshSummary()]);
      } else {
        toast(e instanceof ApiError ? e.message : 'Could not move the task.', 'error');
      }
    }
  };

  const handleSave = async (values: TaskFormValues) => {
    if (!modal) return;
    try {
      if (modal.mode === 'create') {
        const created = await createTask(wsId, pid, {
          title: values.title,
          description: values.description || undefined,
          priority: values.priority,
          assignedTo: values.assignedTo || undefined,
        });
        upsertTask(created);
      } else {
        const task = modal.task;
        const payload: TaskUpdateRequest = {
          title: values.title,
          description: values.description,
          status: values.status,
          priority: values.priority,
          version: task.version,
        };
        if (values.assignedTo && values.assignedTo !== task.assignedTo) {
          payload.assignedTo = values.assignedTo;
        }
        const response = await updateTask(wsId, pid, task.id, payload);
        const current = tasksRef.current.find((t) => t.id === response.id);
        if (current && response.version >= current.version) {
          commitTasks(tasksRef.current.map((t) => (t.id === response.id ? response : t)));
        }
      }
      setModal(null);
      void refreshSummary();
    } catch (e) {
      toast(e instanceof ApiError ? e.message : 'Could not save the task.', 'error');
    }
  };

  const handleDelete = async (task: TaskResponse) => {
    try {
      await deleteTask(wsId, pid, task.id);
      commitTasks(tasksRef.current.filter((t) => t.id !== task.id));
      setModal(null);
      void refreshSummary();
    } catch (e) {
      toast(e instanceof ApiError ? e.message : 'Could not delete the task.', 'error');
    }
  };

  const statusCounts = summary?.statusCounts ?? {};
  const priorityCounts = summary?.priorityCounts ?? {};
  const localCount = (status: TaskStatus) => tasks.filter((t) => t.status === status).length;
  const summaryText =
    `Backlog: ${statusCounts.BACKLOG ?? localCount('BACKLOG')} · ` +
    `In Progress: ${statusCounts.IN_PROGRESS ?? localCount('IN_PROGRESS')} · ` +
    `Done: ${statusCounts.DONE ?? localCount('DONE')} · ` +
    `High/Urgent: ${(priorityCounts.HIGH ?? 0) + (priorityCounts.URGENT ?? 0)}`;

  const liveBadge =
    syncStatus === 'live'
      ? `● Live · Seq #${lastSeq}`
      : syncStatus === 'connecting'
        ? 'Connecting…'
        : syncStatus === 'reconnecting'
          ? 'Reconnecting…'
          : syncStatus === 'gone'
            ? 'Sync stopped'
            : 'Disconnected';

  if (!project && !accessLost && !bootError) {
    return <p className="p-8 text-center text-sm text-slate-500">Loading board…</p>;
  }

  return (
    <main className="mx-auto max-w-6xl p-4">
      <div className="mb-3 flex flex-wrap items-center gap-2">
        <Link to={`/workspaces/${wsId}`} className="text-sm text-sky-700 hover:underline">
          ← Workspace
        </Link>
        {project && (
          <>
            <h1 className="text-lg font-semibold">{project.name}</h1>
            <span className="rounded bg-slate-100 px-2 py-0.5 text-xs text-slate-700">{project.visibility}</span>
            {effectiveRole && (
              <span className="rounded bg-slate-100 px-2 py-0.5 text-xs text-slate-700">
                {effectiveRole.replace('PROJECT_', '')}
              </span>
            )}
          </>
        )}
        <span className="flex-1" />
        <span className="text-sm text-slate-500">{summaryText}</span>
        <span
          className={`rounded px-2 py-0.5 text-xs font-medium ${
            syncStatus === 'live' ? 'bg-green-100 text-green-800' : 'bg-amber-100 text-amber-800'
          }`}
        >
          {liveBadge}
        </span>
        {effectiveRole === 'PROJECT_OWNER' && accessLost === null && (
          <button
            type="button"
            onClick={() => setMembersOpen(true)}
            className="rounded border border-slate-300 bg-white px-3 py-1.5 text-sm text-slate-700 hover:bg-slate-50"
          >
            Members
          </button>
        )}
        {canEdit && accessLost === null && (
          <button
            type="button"
            onClick={() => setModal({ mode: 'create' })}
            className="rounded bg-slate-900 px-3 py-1.5 text-sm font-medium text-white"
          >
            + New Task
          </button>
        )}
      </div>

      {accessLost === 'suspended' && (
        <p className="mb-3 rounded bg-red-50 px-3 py-2 text-sm text-red-700">
          Workspace suspended — live updates are stopped and the board is read-only.{' '}
          <Link to="/" className="underline">
            Back to workspaces
          </Link>
        </p>
      )}
      {accessLost === 'revoked' && (
        <p className="mb-3 rounded bg-red-50 px-3 py-2 text-sm text-red-700">
          Access revoked — you no longer have access to this project.{' '}
          <Link to="/" className="underline">
            Back to workspaces
          </Link>
        </p>
      )}
      {syncStatus === 'gone' && accessLost === null && (
        <p className="mb-3 rounded bg-amber-50 px-3 py-2 text-sm text-amber-800">
          Live sync fell behind the event retention window.{' '}
          <button type="button" className="underline" onClick={() => setReloadKey((k) => k + 1)}>
            Reload board
          </button>
        </p>
      )}
      {bootError && <p className="mb-3 rounded bg-red-50 px-3 py-2 text-sm text-red-700">{bootError}</p>}

      {project && (
        <DndContext
          sensors={sensors}
          collisionDetection={cardPriorityCollision}
          onDragStart={(e) => {
            setActiveTask(tasksRef.current.find((t) => t.id === String(e.active.id)) ?? null);
          }}
          onDragEnd={(e) => void onDragEnd(e)}
          onDragCancel={() => {
            setActiveTask(null);
            armClickSuppression();
          }}
        >
          <div className="grid gap-3 md:grid-cols-3">
            {TASK_STATUSES.map((status) => (
              <BoardColumn
                key={status}
                status={status}
                title={status.replace('_', ' ')}
                tasks={sortColumn(tasks.filter((t) => t.status === status))}
                readOnly={readOnly}
                assigneeLabelFor={assigneeLabelFor}
                onOpen={openTask}
              />
            ))}
          </div>
          <DragOverlay>
            {activeTask ? (
              <div className="rounded-md bg-white p-3 text-sm font-medium shadow-lg ring-1 ring-slate-300">
                {activeTask.title}
              </div>
            ) : null}
          </DragOverlay>
        </DndContext>
      )}

      {membersOpen && (
        <ProjectMembersModal
          workspaceId={wsId}
          projectId={pid}
          currentUserId={user?.userId ?? null}
          onClose={() => setMembersOpen(false)}
          onChanged={() => void loadAssigneeOptions()}
        />
      )}

      {modal && (
        <TaskModal
          task={modal.mode === 'edit' ? (tasks.find((t) => t.id === modal.task.id) ?? modal.task) : null}
          readOnly={readOnly}
          canModerate={modal.mode === 'edit' ? canModerate(modal.task) : true}
          assigneeOptions={assigneeOptions}
          onClose={() => setModal(null)}
          onSave={(values) => void handleSave(values)}
          onDelete={(task) => void handleDelete(task)}
        />
      )}
    </main>
  );
}
