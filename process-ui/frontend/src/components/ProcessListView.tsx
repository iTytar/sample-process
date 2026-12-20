import type { ProcessDefinition } from '../types/process';

interface Props {
  processes: ProcessDefinition[] | null;
  loading: boolean;
  error: string | null;
  onRefresh: () => void;
  /** «Редактировать» — App подгружает текущий BPMN и открывает моделлер (DEC-003). */
  onEdit: (process: ProcessDefinition) => void;
  /** «Удалить» — App открывает подтверждение каскадного удаления (DEC-004). */
  onDelete: (process: ProcessDefinition) => void;
}

/** Таблица загруженных определений процессов (FR-03, DESIGN.md §9.2):
 *  ключ/имя/версия/время деплоя + кнопка перезагрузки + состояния
 *  (загрузка / ошибка / пусто). Нативная колонка «Действия» с кнопками
 *  «Редактировать»/«Удалить» на каждую строку (ADR-005, NFR-02 — без
 *  иконочных библиотек). */
export default function ProcessListView({
  processes,
  loading,
  error,
  onRefresh,
  onEdit,
  onDelete,
}: Props) {
  return (
    <div>
      <div className="process-toolbar">
        <button type="button" className="refresh-btn" onClick={onRefresh}>
          Обновить
        </button>
      </div>

      {error && (
        <div className="error" role="alert">
          {error}
        </div>
      )}

      {loading && !processes ? (
        <p>Загрузка…</p>
      ) : processes && processes.length === 0 ? (
        <p className="empty">Процессы не найдены</p>
      ) : processes ? (
        <table className="task-table process-table">
          <thead>
            <tr>
              <th>Ключ</th>
              <th>Имя</th>
              <th>Версия</th>
              <th>Время деплоя</th>
              <th>Действия</th>
            </tr>
          </thead>
          <tbody>
            {processes.map((process) => (
              <tr key={process.deploymentId}>
                <td>{process.processKey}</td>
                <td>{process.name ?? '—'}</td>
                <td>{process.version}</td>
                <td>{formatInstant(process.deploymentTime)}</td>
                <td className="process-actions">
                  <button
                    type="button"
                    className="action-btn"
                    onClick={() => onEdit(process)}
                  >
                    Редактировать
                  </button>
                  <button
                    type="button"
                    className="action-btn danger"
                    onClick={() => onDelete(process)}
                  >
                    Удалить
                  </button>
                </td>
              </tr>
            ))}
          </tbody>
        </table>
      ) : (
        <p>Нет данных</p>
      )}
    </div>
  );
}

function formatInstant(value: string): string {
  const date = new Date(value);
  return Number.isNaN(date.getTime()) ? value : date.toLocaleString();
}
