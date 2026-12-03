import type { TaskPage } from '../types/task';
import StateChangeControl from './StateChangeControl';

interface Props {
  page: TaskPage;
  onPageChange: (page: number) => void;
  onStateChanged: () => void;
}

/** Таблица задач + пагинация (design.md §4.5): name, urgency, assignee,
 *  createdAt, currentState.state, currentState.startedAt. Ячейка «Состояние»
 *  — интерактивная: StateChangeControl (иконка → инлайн-редактор, ADR-002).
 *  Остальные колонки и пагинация — без изменений (FR-07). */
export default function TaskListView({ page, onPageChange, onStateChanged }: Props) {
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
                <StateChangeControl
                  taskId={entry.task.id}
                  currentState={entry.currentState.state}
                  onChanged={onStateChanged}
                />
              </td>
              <td>{formatInstant(entry.currentState.startedAt)}</td>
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
