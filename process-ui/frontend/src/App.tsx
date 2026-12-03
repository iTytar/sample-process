import { useCallback, useEffect, useState } from 'react';
import { listTasks } from './api/tasksApi';
import type { TaskPage } from './types/task';
import TaskListView from './components/TaskListView';
import TaskCreateForm from './components/TaskCreateForm';
import StateChangeControl from './components/StateChangeControl';

const PAGE_SIZE = 20;

/** Корневой компонент: просмотр списка + создание + смена состояния
 *  (DEC-002, design.md §7.3). Данные — через gateway (same-origin). */
export default function App() {
  const [page, setPage] = useState<TaskPage | null>(null);
  const [currentPage, setCurrentPage] = useState(0);
  const [error, setError] = useState<string | null>(null);
  const [loading, setLoading] = useState(false);

  const load = useCallback(async (pageIndex: number) => {
    setLoading(true);
    setError(null);
    try {
      const result = await listTasks(pageIndex, PAGE_SIZE);
      setPage(result);
      setCurrentPage(result.page);
    } catch (err) {
      setError(err instanceof Error ? err.message : 'Не удалось загрузить список');
    } finally {
      setLoading(false);
    }
  }, []);

  // первичная загрузка + перезагрузка при явном переключении страницы
  useEffect(() => {
    void load(currentPage);
  }, [load, currentPage]);

  const refreshFromCreate = useCallback(() => {
    void load(0); // после создания — перезапросить page=0 (design.md §7.3)
  }, [load]);

  const refreshCurrent = useCallback(() => {
    void load(currentPage); // после смены состояния — текущая страница
  }, [load, currentPage]);

  return (
    <div className="app">
      <header>
        <h1>process-ui — список задач</h1>
      </header>

      {error && (
        <div className="error" role="alert">
          {error}
        </div>
      )}

      <TaskCreateForm onCreated={refreshFromCreate} />

      <section>
        <h2>Задачи</h2>
        {loading && !page ? (
          <p>Загрузка…</p>
        ) : page ? (
          <>
            <TaskListView page={page} onPageChange={setCurrentPage} />
            <div className="state-controls">
              <h3>Сменить состояние</h3>
              <p className="hint">
                Выберите задачу из списка и введите новое состояние.
              </p>
              {page.content.map((entry) => (
                <div key={entry.task.id} className="state-row">
                  <span className="state-task">
                    {entry.task.name} ({entry.currentState.state})
                  </span>
                  <StateChangeControl
                    taskId={entry.task.id}
                    onChanged={refreshCurrent}
                  />
                </div>
              ))}
            </div>
          </>
        ) : (
          <p>Нет данных</p>
        )}
      </section>
    </div>
  );
}
