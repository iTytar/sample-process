// Типы контракта списка задач (design.md §4.2, §5, ADR-001).
// Поля соответствуют JSON, который отдаёт process-model через gateway.

export type Urgency = 'LOW' | 'MEDIUM' | 'HIGH' | 'CRITICAL';

/** Состояние задачи — единый тип (TASK-013, DEC-005 п.2, ADR-006 §1):
 *  для in-process-состояний — текущий шаг процесса, для не-шаговых —
 *  системный id (см. `SYSTEM_STATE_IDS`). */
export interface ProcessStep {
  /** id состояния: activity id (`taskDefinitionKey`) для процессного шага;
   *  системный id для не-шаговых состояний; `null` — legacy-записи и ручная
   *  смена без id (design §5.2). */
  id: string | null;
  /** Текст отображения состояния (1..100). */
  name: string;
}

/** Системные id не-шаговых состояний — зафиксированы ADR-006 §5,
 *  design §5.2/§5.3: `initial` — начальное состояние, `undefined` —
 *  «между шагами» (НЕ ОПРЕДЕЛЕНО), `completed` — процесс завершён,
 *  `unknown` — fallback. Состояние с системным id НЕ кликабельно
 *  (FR-01, DEC-001). */
export const SYSTEM_STATE_IDS: readonly string[] = [
  'initial',
  'undefined',
  'completed',
  'unknown',
];

export interface Task {
  id: string;
  name: string;
  urgency: Urgency;
  assignee: string | null;
  createdAt: string;
  /** Признак «задача может быть запущена в процесс» (DEC-008): вычисляется в
   *  process-model (ADR-006 §4): `state.id == "initial" && processInstanceId
   *  == null`. UI показывает иконку «Запуск» по этому признаку, а не по
   *  литералу состояния. Переименовано из `launchable` → `acknoledged`
   *  (TASK-013, DEC-006 — чистое переименование, логика без изменений). */
  acknoledged: boolean;
  /** Ключ определения запущенного процесса (ADT-007/AC-10): `null` до запуска. */
  processKey: string | null;
  /** Идентификатор запущенного инстанса Camunda (AC-08/AC-10): `null` до запуска.
   *  После запуска записывается обратной связью `POST /api/v1/tasks/{id}/process`. */
  processInstanceId: string | null;
}

export interface TaskState {
  id: string;
  taskId: string;
  /** Состояние задачи (TASK-013, DEC-005 п.2, ADR-006 §1): было `string` —
   *  теперь единый тип `ProcessStep` (id + отображаемое имя). */
  state: ProcessStep;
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
// TASK-013 (ADR-006 §6): тело — `{"state": {"id": "…" (опц.), "name": "…"
// (обяз., 1..100)}}` (было строка). Функция `changeState` в UI не
// вызывается (проверено) — правка только типа.
export interface StateChangeRequest {
  state: ProcessStep;
}

// Тело обратной связи (POST /api/v1/tasks/{id}/process) — ревизия 2, ADR-007,
// §4.3: привязка задачи к запущенному процессу после 202 от start.
export interface TaskProcessLink {
  processKey: string;
  processInstanceId: string;
}
