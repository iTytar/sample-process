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

/** Текущий BPMN-ресурс последней версии определения — зеркало dto.ProcessBpmnDto
 *  (design.md §4.1, ADR-002). Отдаётся по GET /api/v1/processes/{key}/bpmn. */
export interface ProcessBpmn {
  processKey: string;
  version: number;
  deploymentId: string;
  /** Имя BPMN-ресурса (может быть null) — используется как имя файла при
   *  обратном деплое из моделлера (ADR-001). */
  resourceName: string | null;
  /** Содержимое BPMN 2.0 XML последней версии. */
  bpmnXml: string;
}

/** Разделы приложения (боковое меню, ADR-004): 'tasks' | 'processes'. */
export type ActiveView = 'tasks' | 'processes';
