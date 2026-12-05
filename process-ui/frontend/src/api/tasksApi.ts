import type {
  Task,
  TaskCreateRequest,
  TaskPage,
  StateChangeRequest,
  TaskProcessLink,
} from '../types/task';

// Доступ к API — через process-gateway (same-origin, DEC-001, ADR-004):
// браузер обращается только к 8080 (gateway), который проксирует /api/v1/**
// на process-model (8081). Поэтому пути **относительные** — без порта, без CORS.

const TASKS_URL = '/api/v1/tasks';

/** Список задач с пагинацией — GET /api/v1/tasks?page=..&size=.. */
export async function listTasks(page: number, size: number): Promise<TaskPage> {
  const response = await fetch(
    `${TASKS_URL}?page=${encodeURIComponent(page)}&size=${encodeURIComponent(size)}`,
    { headers: { Accept: 'application/json' } },
  );
  return parseResponse<TaskPage>(response);
}

/** Создание задачи — POST /api/v1/tasks → 201, тело Task. */
export async function createTask(body: TaskCreateRequest): Promise<Task> {
  const response = await fetch(TASKS_URL, {
    method: 'POST',
    headers: { 'Content-Type': 'application/json', Accept: 'application/json' },
    body: JSON.stringify(body),
  });
  return parseResponse<Task>(response);
}

/** Обратная связь: привязка задачи к запущенному процессу (ревизия 2, ADR-007,
 *  §4.3) — POST /api/v1/tasks/{id}/process, тело `TaskProcessLink` → 200 `Task`.
 *  Пишет на задаче `processInstanceId`/`processKey` и добавляет переходное
 *  состояние «НЕ ОПРЕДЕЛЕНО»; повторный вызов при уже установленном
 *  `processInstanceId` → 409 (защита от повторного запуска, AC-08). */
export async function associateTaskProcess(
  id: string,
  body: TaskProcessLink,
): Promise<Task> {
  const response = await fetch(
    `${TASKS_URL}/${encodeURIComponent(id)}/process`,
    {
      method: 'POST',
      headers: { 'Content-Type': 'application/json', Accept: 'application/json' },
      body: JSON.stringify(body),
    },
  );
  return parseResponse<Task>(response);
}

/** Смена состояния — PUT /api/v1/tasks/{id}/state → 200, TaskState. */
export async function changeState(
  id: string,
  body: StateChangeRequest,
): Promise<void> {
  const response = await fetch(`${TASKS_URL}/${encodeURIComponent(id)}/state`, {
    method: 'PUT',
    headers: { 'Content-Type': 'application/json', Accept: 'application/json' },
    body: JSON.stringify(body),
  });
  await checkResponse(response);
}

// --- вспомогательные ---

async function parseResponse<T>(response: Response): Promise<T> {
  await checkResponse(response);
  return (await response.json()) as T;
}

/** Ошибки API (400/404/500 и др.) → человекочитаемое сообщение (design.md §7.3). */
export class ApiError extends Error {
  readonly status: number;

  constructor(status: number, message: string) {
    super(message);
    this.status = status;
  }
}

async function checkResponse(response: Response): Promise<void> {
  if (!response.ok) {
    let detail = `Ошибка API: ${response.status}`;
    try {
      const body = await response.json();
      if (body && body.message) {
        detail = String(body.message);
      }
    } catch {
      // не-JSON тело — оставляем общий текст
    }
    throw new ApiError(response.status, detail);
  }
}
