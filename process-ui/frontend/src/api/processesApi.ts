import { ApiError } from './tasksApi';
import type { ProcessBpmn, ProcessDefinition } from '../types/process';

// Доступ к API — через process-gateway (same-origin, DEC-003, ADR-003):
// браузер обращается только к 8080 (gateway), который проксирует
// /api/v1/processes/** на process-engine (8082). Поэтому пути **относительные**
// — без порта, без CORS (NFR-03). ApiError переиспользуется из tasksApi (ADR-005).

const PROCESSES_URL = '/api/v1/processes';

/** Ответ запуска процесса — POST .../{processKey}/start → 202 (ADR-001). */
export interface StartProcessResponse {
  processInstanceId: string;
}

/** Список загруженных определений процессов — GET /api/v1/processes. */
export async function listProcesses(): Promise<ProcessDefinition[]> {
  const response = await fetch(PROCESSES_URL, {
    headers: { Accept: 'application/json' },
  });
  return parseResponse<ProcessDefinition[]>(response);
}

/** Деплой BPMN-файла — POST /api/v1/processes (multipart/form-data).
 *  Content-Type не задаём вручную: границу multipart ставит браузер (design.md §9.3). */
export async function uploadProcess(
  file: File,
  name?: string,
): Promise<ProcessDefinition> {
  const formData = new FormData();
  formData.append('file', file);
  const trimmed = name?.trim();
  if (trimmed) {
    formData.append('name', trimmed);
  }
  const response = await fetch(PROCESSES_URL, {
    method: 'POST',
    headers: { Accept: 'application/json' },
    body: formData,
  });
  return parseResponse<ProcessDefinition>(response);
}

/** Запуск процесса с передачей id задачи — POST /api/v1/processes/{key}/start
 *  (ADR-001/ADT-006): тело `{ taskId }`, → 202 `StartProcessResponse`.
 *  `response.ok` покрывает 2xx, включая 202. Пути — относительные (NFR-03). */
export async function startProcess(
  processKey: string,
  taskId: string,
): Promise<StartProcessResponse> {
  const response = await fetch(
    `${PROCESSES_URL}/${encodeURIComponent(processKey)}/start`,
    {
      method: 'POST',
      headers: { 'Content-Type': 'application/json', Accept: 'application/json' },
      body: JSON.stringify({ taskId }),
    },
  );
  return parseResponse<StartProcessResponse>(response);
}

/** Текущий BPMN-XML последней версии определения — GET /api/v1/processes/{key}/bpmn
 *  (design.md §4.1, ADR-002). Для кнопки «Редактировать». Пути — относительные (NFR-03). */
export async function getProcessBpmn(processKey: string): Promise<ProcessBpmn> {
  const response = await fetch(
    `${PROCESSES_URL}/${encodeURIComponent(processKey)}/bpmn`,
    { headers: { Accept: 'application/json' } },
  );
  return parseResponse<ProcessBpmn>(response);
}

/** Каскадное удаление всех версий процесса — DELETE /api/v1/processes/{key}
 *  (design.md §4.2, ADR-003). Успех — 204 No Content (тело отсутствует), поэтому
 *  тело не читаем: `checkResponse` (response.ok покрывает 204), 404/400/500
 *  бросают `ApiError` с сообщением. Пути — относительные (NFR-03). */
export async function deleteProcess(processKey: string): Promise<void> {
  const response = await fetch(
    `${PROCESSES_URL}/${encodeURIComponent(processKey)}`,
    { method: 'DELETE', headers: { Accept: 'application/json' } },
  );
  await checkResponse(response);
}

// --- вспомогательные (минимальная копия логики tasksApi, ADR-005) ---

async function parseResponse<T>(response: Response): Promise<T> {
  await checkResponse(response);
  return (await response.json()) as T;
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
