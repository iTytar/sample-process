// Типы контракта списка задач (design.md §4.2, §5, ADR-001).
// Поля соответствуют JSON, который отдаёт process-model через gateway.

export type Urgency = 'LOW' | 'MEDIUM' | 'HIGH' | 'CRITICAL';

export interface Task {
  id: string;
  name: string;
  urgency: Urgency;
  assignee: string | null;
  createdAt: string;
  /** Признак «может быть запущена в процесс» (DEC-008): вычисляется в
   *  process-model из `process-model.task.initial-state` (конфигурируемо, DEC-005).
   *  UI показывает иконку «Запуск» по этому признаку, а не по литералу состояния. */
  launchable: boolean;
}

export interface TaskState {
  id: string;
  taskId: string;
  state: string;
  startedAt: string;
  seq: number;
}

export interface TaskEntry {
  task: Task;
  currentState: TaskState;
}

export interface TaskPage {
  content: TaskEntry[];
  page: number;
  size: number;
  totalElements: number;
  totalPages: number;
}

// Тело создания задачи (POST /api/v1/tasks) — только name/urgency/assignee
// (создаётся задачей, а процесс-model игнорирует системные поля id/createdAt).
export interface TaskCreateRequest {
  name: string;
  urgency: Urgency;
  assignee: string | null;
}

// Тело смены состояния (PUT /api/v1/tasks/{id}/state) — только state.
export interface StateChangeRequest {
  state: string;
}
