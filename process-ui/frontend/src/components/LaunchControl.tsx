import type { ReactNode } from 'react';
import { SYSTEM_STATE_IDS } from '../types/task';
import type { ProcessStep } from '../types/task';

interface Props {
  taskId: string;
  /** Текущее состояние задачи (TASK-013, DEC-005 п.2, ADR-006 §1) —
   *  единый тип `ProcessStep`; ячейка рендерит `name`. */
  currentState: ProcessStep;
  /** Идентификатор запущенного инстанса процесса: `null` до запуска. */
  processInstanceId: string | null;
  /** Признак «задача может быть запущена в процесс» (DEC-008): UI показывает
   *  иконку «Запуск» по этому признаку из контракта process-model, а не по
   *  сравнению с литералом состояния (например `'СОЗДАНА'`).
   *  Переименовано из `launchable` (TASK-013, DEC-006 — чистое
   *  переименование, поведение кнопки без изменений). */
  acknoledged: boolean;
  /** Запрос «завершить шаг» этой строки в полёте (DEC-003): кнопка состояния
   *  заблокирована (`disabled`) — защита от двойного клика. */
  completing: boolean;
  onLaunch: (taskId: string) => void;
  /** Клик по кликабельному состоянию (TASK-013, FR-02) →
   *  `onCompleteStep(taskId)` (POST /tasks/{id}/complete-step). */
  onCompleteStep: (taskId: string) => void;
}

/** Ячейка «Состояние» (TASK-013, design §10, ADR-006 §5/§7) + иконка
 *  «Запуск» (▶).
 *
 * Состояние: текст — `currentState.name`. Кликабельна
 * (`<button class="state-action">`, курсор/hover) **только** при
 * `processInstanceId !== null && currentState.id !== null &&
 * !SYSTEM_STATE_IDS.includes(currentState.id)` и не в полёте (FR-01,
 * DEC-001/DEC-005 п.3); `completing` — та же кнопка `disabled` (приглушение,
 * DEC-003); во всех остальных случаях — обычный
 * `<span class="state-text">`.
 *
 * Иконка «Запуск»: отображается при `acknoledged === true`, в прочих
 * случаях — без иконки; клик → `onLaunch(taskId)` (открытие модала выбора
 * процесса). Нативная иконка ▶, без внешних библиотек (NFR-02). */
export default function LaunchControl({
  taskId,
  currentState,
  processInstanceId,
  acknoledged,
  completing,
  onLaunch,
  onCompleteStep,
}: Props): ReactNode {
  const isProcessStep =
    processInstanceId !== null &&
    currentState.id !== null &&
    !SYSTEM_STATE_IDS.includes(currentState.id);
  return (
    <div className="state-view">
      {isProcessStep || completing ? (
        <button
          type="button"
          className="state-action"
          title="Закончить текущий шаг процесса"
          aria-label={`Закончить текущий шаг процесса: ${currentState.name}`}
          onClick={() => onCompleteStep(taskId)}
          disabled={completing}
        >
          {currentState.name}
        </button>
      ) : (
        <span className="state-text">{currentState.name}</span>
      )}
      {acknoledged ? (
        <button
          type="button"
          className="launch-icon"
          onClick={() => onLaunch(taskId)}
          aria-label={`Запустить процесс для задачи: ${taskId}`}
          title="Запустить процесс"
        >
          ▶
        </button>
      ) : null}
    </div>
  );
}
