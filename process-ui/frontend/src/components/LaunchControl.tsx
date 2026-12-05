import type { ReactNode } from 'react';

// DEC-007: начальное состояние задачи, для которого доступна иконка «Запуск».
// Принято как константа в рамках задачи (без изменения контракта API); замечание
// о конфигурируемости `process-model.task.initial-state` — см. Q-ARCH-03 (риск).
export const TASK_STATE_CREATED = 'СОЗДАНА';

interface Props {
  taskId: string;
  currentState: string;
  onLaunch: (taskId: string) => void;
}

/** Иконка «Запуск» (▶) для задач в состоянии «СОЗДАНА» (ADR-006, FR-01/FR-02,
 *  AC-01): отображается только при `currentState === TASK_STATE_CREATED`,
 *  в прочих состояниях — только текст состояния (иконки нет). Клик →
 *  `onLaunch(taskId)` (открытие модала выбора процесса). Нативная иконка ▶,
 *  без внешних библиотек (NFR-02). */
export default function LaunchControl({
  taskId,
  currentState,
  onLaunch,
}: Props): ReactNode {
  return (
    <div className="state-view">
      <span className="state-text">{currentState}</span>
      {currentState === TASK_STATE_CREATED ? (
        <button
          type="button"
          className="launch-icon"
          onClick={() => onLaunch(taskId)}
          aria-label={`Запустить процесс для задачи: ${currentState}`}
          title="Запустить процесс"
        >
          ▶
        </button>
      ) : null}
    </div>
  );
}
