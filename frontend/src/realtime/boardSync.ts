import { ApiError } from '../api/client';
import { getEvents, getProject, listTasks } from '../api/tasks';
import type { TaskEvent, TaskResponse, TaskStatus, TaskPriority } from '../api/types';
import { BoardSocket } from './stompClient';

export type SyncStatus = 'connecting' | 'reconnecting' | 'live' | 'gone' | 'lost';

export interface BoardSyncCallbacks {
  onTasks: (tasks: TaskResponse[]) => void;
  onStatus: (status: SyncStatus, lastSeq: number) => void;
  onSummaryRefresh: () => void;
  onAccessLost: (kind: 'suspended' | 'revoked') => void;
}

/** Applies one task event to a task list, returning a new list. */
export function applyTaskEvent(tasks: TaskResponse[], event: TaskEvent): TaskResponse[] {
  if (event.type === 'DELETED') {
    return tasks.filter((t) => t.id !== event.taskId);
  }
  const existing = tasks.find((t) => t.id === event.taskId);
  const updated: TaskResponse = {
    id: event.taskId,
    projectId: event.projectId,
    workspaceId: event.workspaceId ?? existing?.workspaceId ?? '',
    assignedTo: event.assignedTo ?? existing?.assignedTo ?? null,
    title: event.title ?? existing?.title ?? '',
    description: event.description ?? existing?.description ?? null,
    status: (event.status as TaskStatus | null) ?? existing?.status ?? 'BACKLOG',
    priority: (event.priority as TaskPriority | null) ?? existing?.priority ?? 'MEDIUM',
    position: event.position ?? existing?.position ?? 1000,
    createdBy: existing?.createdBy ?? event.updatedBy ?? '',
    createdAt: existing?.createdAt ?? event.occurredAt,
    updatedAt: event.occurredAt ?? existing?.updatedAt ?? event.occurredAt,
    // Older replayed events predate the `version` field; keep what we have.
    version: event.version ?? existing?.version ?? 0,
  };
  if (!existing) return [...tasks, updated];
  return tasks.map((t) => (t.id === updated.id ? updated : t));
}

const MAX_410_RETRIES = 1;

/**
 * Owns the board's live state: STOMP subscription, buffered catch-up via
 * the replay endpoint, and reconnect probing. A generation counter plus a
 * disposed flag make StrictMode's mount/unmount/remount harmless: stale
 * async work and the close event from our own deactivate() are ignored.
 */
export class BoardSync {
  private readonly socket = new BoardSocket();
  private generation = 0;
  private disposed = false;
  private tasks: TaskResponse[] = [];
  private lastSeq = 0;
  private buffer: TaskEvent[] = [];
  private catchingUp = false;
  private consecutive410 = 0;
  private reconnectAttempts = 0;
  private summaryTimer: number | null = null;
  private probeTimer: number | null = null;

  constructor(
    private readonly workspaceId: string,
    private readonly projectId: string,
    private readonly token: string,
    private readonly callbacks: BoardSyncCallbacks,
  ) {}

  start(initialSeq: number, initialTasks: TaskResponse[]): void {
    this.disposed = false;
    this.generation += 1;
    this.lastSeq = initialSeq;
    this.tasks = [...initialTasks];
    this.buffer = [];
    this.consecutive410 = 0;
    this.reconnectAttempts = 0;
    this.callbacks.onStatus('connecting', this.lastSeq);
    this.openSocket(this.generation);
  }

  dispose(): void {
    this.disposed = true;
    this.generation += 1;
    if (this.summaryTimer !== null) window.clearTimeout(this.summaryTimer);
    if (this.probeTimer !== null) window.clearTimeout(this.probeTimer);
    this.socket.disconnect();
  }

  private openSocket(gen: number): void {
    this.socket.connect(this.token, `/topic/project.${this.projectId}`, {
      onConnect: () => {
        if (this.disposed || gen !== this.generation) return;
        this.reconnectAttempts = 0;
        void this.catchUp(gen);
      },
      onMessage: (body) => this.onFrame(body, gen),
      onClose: () => this.onSocketClose(gen),
    });
  }

  private onFrame(body: string, gen: number): void {
    if (this.disposed || gen !== this.generation) return;
    let event: TaskEvent;
    try {
      event = JSON.parse(body) as TaskEvent;
    } catch {
      return;
    }
    const seq = event.sequenceNumber;
    if (seq === null || seq <= this.lastSeq) return;
    if (this.catchingUp || seq > this.lastSeq + 1) {
      this.buffer.push(event);
      if (!this.catchingUp) void this.catchUp(gen);
      return;
    }
    this.applyLive(event, seq);
  }

  private applyLive(event: TaskEvent, seq: number): void {
    this.tasks = applyTaskEvent(this.tasks, event);
    this.lastSeq = seq;
    this.consecutive410 = 0;
    this.callbacks.onTasks(this.tasks);
    this.callbacks.onStatus('live', this.lastSeq);
    this.scheduleSummaryRefresh();
  }

  private scheduleSummaryRefresh(): void {
    if (this.summaryTimer !== null) window.clearTimeout(this.summaryTimer);
    this.summaryTimer = window.setTimeout(() => {
      this.summaryTimer = null;
      this.callbacks.onSummaryRefresh();
    }, 300);
  }

  private async catchUp(gen: number): Promise<void> {
    if (this.catchingUp) return;
    this.catchingUp = true;
    try {
      let cursor = this.lastSeq;
      for (;;) {
        const page = await getEvents(this.workspaceId, this.projectId, cursor);
        if (this.disposed || gen !== this.generation) return;
        for (const event of page.events) {
          const seq = event.sequenceNumber;
          if (seq === null || seq <= cursor) continue;
          this.tasks = applyTaskEvent(this.tasks, event);
          cursor = seq;
        }
        this.lastSeq = page.hasMore ? cursor : page.latestSeq;
        if (!page.hasMore || page.events.length === 0) break;
      }
      this.consecutive410 = 0;
      this.callbacks.onTasks(this.tasks);
      this.drainBuffer(gen);
    } catch (e) {
      if (this.disposed || gen !== this.generation) return;
      if (e instanceof ApiError && e.status === 410) {
        await this.handleGone(gen);
      } else if (e instanceof ApiError && (e.status === 403 || e.status === 404)) {
        this.loseAccess(e.status === 403 ? 'suspended' : 'revoked');
        return;
      } else {
        // Transient failure: buffered frames trigger another catch-up pass.
        this.buffer = [];
      }
    } finally {
      if (gen === this.generation) this.catchingUp = false;
    }
  }

  private drainBuffer(gen: number): void {
    if (this.disposed || gen !== this.generation) return;
    this.buffer.sort((a, b) => (a.sequenceNumber ?? 0) - (b.sequenceNumber ?? 0));
    while (this.buffer.length > 0) {
      const event = this.buffer[0];
      const seq = event.sequenceNumber;
      if (seq === null || seq <= this.lastSeq) {
        this.buffer.shift();
        continue;
      }
      if (seq > this.lastSeq + 1) {
        // Still a gap: replay again from where we are.
        void this.catchUp(gen);
        return;
      }
      this.buffer.shift();
      this.applyLive(event, seq);
    }
    this.callbacks.onStatus('live', this.lastSeq);
  }

  private async handleGone(gen: number): Promise<void> {
    if (this.consecutive410 >= MAX_410_RETRIES) {
      this.callbacks.onStatus('gone', this.lastSeq);
      return;
    }
    this.consecutive410 += 1;
    this.buffer = [];
    try {
      const [project, fresh] = await Promise.all([
        getProject(this.workspaceId, this.projectId),
        listTasks(this.workspaceId, this.projectId),
      ]);
      if (this.disposed || gen !== this.generation) return;
      this.tasks = fresh;
      this.lastSeq = project.eventSequence;
      this.callbacks.onTasks(this.tasks);
      this.callbacks.onSummaryRefresh();
      await this.catchUp(gen);
    } catch (e) {
      if (this.disposed || gen !== this.generation) return;
      if (e instanceof ApiError && e.status === 410) {
        await this.handleGone(gen);
      }
    }
  }

  private loseAccess(kind: 'suspended' | 'revoked'): void {
    this.callbacks.onStatus('lost', this.lastSeq);
    this.callbacks.onAccessLost(kind);
    this.socket.disconnect();
  }

  private onSocketClose(gen: number): void {
    // Fires for our own deactivate() during cleanup too — disposed guard first.
    if (this.disposed || gen !== this.generation) return;
    this.callbacks.onStatus('reconnecting', this.lastSeq);
    void this.probeThenReconnect(gen);
  }

  private async probeThenReconnect(gen: number): Promise<void> {
    if (this.reconnectAttempts > 0) {
      const delayMs = Math.min(1000 * 2 ** (this.reconnectAttempts - 1), 15000);
      await new Promise((resolve) => {
        this.probeTimer = window.setTimeout(resolve, delayMs);
      });
      if (this.disposed || gen !== this.generation) return;
    }
    this.reconnectAttempts += 1;

    for (;;) {
      try {
        await getProject(this.workspaceId, this.projectId);
      } catch (e) {
        if (this.disposed || gen !== this.generation) return;
        if (e instanceof ApiError && e.status === 403) {
          this.loseAccess('suspended');
          return;
        }
        if (e instanceof ApiError && e.status === 404) {
          this.loseAccess('revoked');
          return;
        }
        await new Promise((resolve) => {
          this.probeTimer = window.setTimeout(resolve, 2000);
        });
        continue;
      }
      if (this.disposed || gen !== this.generation) return;
      this.openSocket(gen);
      return;
    }
  }
}
