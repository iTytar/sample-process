import type { ReactNode } from 'react';

interface Props {
  taskId: string;
  currentState: string;
  /** Признак «задача может быть запущена в процесс» (DEC-008): UI показывает
   *  иконку «Запуск» по этому признаку из контракта process-model, а не по
   *  сравнению с литералом состояния (например `'СОЗДАНА'`). */
  launchable: boolean;
  onLaunch: (taskId: string) => void;
}

/** Иконка «Запуск» (▶) для задач, у которых `launchable` (ADR-006, FR-01/FR-02,
 *  AC-01): отображается при `launchable === true`, в прочих случаях — только
 *  текст состояния (иконки нет). Клик → `onLaunch(taskId)` (открытие модала
 *  выбора процесса). Нативная иконка ▶, без внешних библиотек (NFR-02). */
export default function LaunchControl({
  taskId,
  currentState,
  launchable,
  onLaunch,
}: Props): ReactNode {
  return (
    <div className="state-view">
      <span className="state-text">{currentState}</span>
      {launchable ? (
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
