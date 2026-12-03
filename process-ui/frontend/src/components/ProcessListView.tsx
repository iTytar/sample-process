import type { ProcessDefinition } from '../types/process';

interface Props {
  processes: ProcessDefinition[] | null;
  loading: boolean;
  error: string | null;
  onRefresh: () => void;
}

/** Таблица загруженных определений процессов (FR-03, DESIGN.md §9.2):
 *  ключ/имя/версия/время деплоя + кнопка перезагрузки + состояния
 *  (загрузка / ошибка / пусто). */
export default function ProcessListView({
  processes,
  loading,
  error,
  onRefresh,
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
            </tr>
          </thead>
          <tbody>
            {processes.map((process) => (
              <tr key={process.deploymentId}>
                <td>{process.processKey}</td>
                <td>{process.name ?? '—'}</td>
                <td>{process.version}</td>
                <td>{formatInstant(process.deploymentTime)}</td>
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
