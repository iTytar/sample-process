// Типы контракта «процессы» (design.md §4.1, ADR-001).
// Поля соответствуют dto/ProcessDefinition, который отдаёт process-engine
// через process-gateway (same-origin, без CORS).

/** Загруженное в Camunda определение процесса (process definition),
 *  зеркало backend DTO. */
export interface ProcessDefinition {
  processKey: string;
  name: string | null;
  version: number;
  /** ISO-8601 UTC с Z (конвенция ADR-003 TASK-002). */
  deploymentTime: string;
  deploymentId: string;
  resourceName: string | null;
}

/** Разделы приложения (боковое меню, ADR-004): 'tasks' | 'processes'. */
export type ActiveView = 'tasks' | 'processes';
