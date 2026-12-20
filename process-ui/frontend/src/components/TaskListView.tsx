import type { Task, TaskPage } from '../types/task';
import LaunchControl from './LaunchControl';

interface Props {
  page: TaskPage;
  onPageChange: (page: number) => void;
  onLaunch: (taskId: string) => void;
  /** Идентификатор задачи, чей «завершить шаг» в полёте (TASK-013, DEC-003):
   *  только её ячейка «Состояние» заблокирована. */
  completingTaskId: string | null;
  /** Клик по кликабельной ячейке «Состояние» (TASK-013, FR-02). */
  onCompleteStep: (taskId: string) => void;
}

/** Таблица задач + пагинация (design.md §4.5): name, urgency, assignee,
 *  createdAt, currentState.state, currentState.startedAt. Ячейка «Состояние»
 *  — LaunchControl (текст `state.name`; кликабельна, если процесс запущен и
 *  состояние — процессный шаг, TASK-013/ADR-006 §5; иконка «Запуск» по
 *  `task.acknoledged` — переименована из `launchable`, DEC-006).
 *  Ревизия 2 (ADR-007/AC-10): добавлена колонка «Процесс» — `processKey` +
 *  `processInstanceId`, при отсутствии процесса — `-`. Остальные колонки и
 *  пагинация — без изменений (FR-07). */
export default function TaskListView({
  page,
  onPageChange,
  onLaunch,
  completingTaskId,
  onCompleteStep,
}: Props) {
  if (page.content.length === 0) {
    return <p className="empty">Задачи не найдены</p>;
  }

  return (
    <div>
      <table className="task-table">
        <thead>
          <tr>
            <th>Название</th>
            <th>Срочность</th>
            <th>Исполнитель</th>
            <th>Создана</th>
            <th>Состояние</th>
            <th>Состояние с</th>
            <th>Процесс</th>
          </tr>
        </thead>
        <tbody>
          {page.content.map((entry) => (
            <tr key={entry.task.id}>
              <td>{entry.task.name}</td>
              <td>{entry.task.urgency}</td>
              <td>{entry.task.assignee ?? '—'}</td>
              <td>{formatInstant(entry.task.createdAt)}</td>
              <td>
                <LaunchControl
                  taskId={entry.task.id}
                  currentState={entry.currentState.state}
                  processInstanceId={entry.task.processInstanceId}
                  acknoledged={entry.task.acknoledged}
                  completing={completingTaskId === entry.task.id}
                  onLaunch={onLaunch}
                  onCompleteStep={onCompleteStep}
                />
              </td>
              <td>{formatInstant(entry.currentState.startedAt)}</td>
              <td className="process-cell">{renderProcess(entry.task)}</td>
            </tr>
          ))}
        </tbody>
      </table>

      <div className="pagination">
        <button
          type="button"
          disabled={page.page <= 0}
          onClick={() => onPageChange(page.page - 1)}
        >
          ‹ Пред.
        </button>
        <span>
          Страница {page.page + 1} из {totalPagesLabel(page.totalPages)} (
          {page.totalElements} задач)
        </span>
        <button
          type="button"
          disabled={page.page + 1 >= page.totalPages}
          onClick={() => onPageChange(page.page + 1)}
        >
          След. ›
        </button>
      </div>
    </div>
  );
}

function totalPagesLabel(totalPages: number): string {
  return totalPages > 0 ? String(totalPages) : '0';
}

function formatInstant(value: string): string {
  const date = new Date(value);
  return Number.isNaN(date.getTime()) ? value : date.toLocaleString();
}

/** Колонка «Процесс» (ADR-007/AC-10): показывает `processKey` + `processInstanceId`
 *  (например `sampleProcess — <uuid>`); при отсутствии процесса (оба поля `null`) —
 *  `-`. `processKey` может быть `null`, если инстанс записан резервно через
 *  потребителя (ADR-007 §5.5) — тогда показываем только `processInstanceId`. */
function renderProcess(task: Task): string {
  const parts: string[] = [];
  if (task.processKey) {
    parts.push(task.processKey);
  }
  if (task.processInstanceId) {
    parts.push(task.processInstanceId);
  }
  return parts.length > 0 ? parts.join(' — ') : '-';
}
