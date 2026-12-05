import { useCallback, useEffect, useState } from 'react';
import { associateTaskProcess, listTasks } from './api/tasksApi';
import { listProcesses } from './api/processesApi';
import type { TaskPage } from './types/task';
import type { ActiveView, ProcessDefinition } from './types/process';
import TaskListView from './components/TaskListView';
import TaskCreateForm from './components/TaskCreateForm';
import ProcessListView from './components/ProcessListView';
import ProcessCreateModal from './components/ProcessCreateModal';
import LaunchProcessModal from './components/LaunchProcessModal';
import Sidebar from './components/Sidebar';
import Modal from './components/Modal';

const PAGE_SIZE = 20;

/** Корневой компонент (design.md §9.1, ADR-004): постоянное боковое меню
 *  «Задачи / Процессы» (Sidebar) + условный контент. Раздел «Задачи» — это
 *  существующая функциональность TASK-006 (список, модал создания) + иконка
 *  «Запуск»/модал запуска процесса (ADR-006, TASK-008) — ручная смена статуса
 *  удалена (FR-05, DEC-004). Раздел «Процессы» — ProcessListView + модал
 *  деплоя BPMN. Данные — через gateway (same-origin). */
export default function App() {
  const [activeView, setActiveView] = useState<ActiveView>('tasks');

  // --- раздел «Задачи» (TASK-006) ---
  const [page, setPage] = useState<TaskPage | null>(null);
  const [currentPage, setCurrentPage] = useState(0);
  const [error, setError] = useState<string | null>(null);
  const [loading, setLoading] = useState(false);
  const [isCreateOpen, setIsCreateOpen] = useState(false);
  const [launchTaskId, setLaunchTaskId] = useState<string | null>(null);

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
    void load(0); // после создания — перезапросить page=0 (design.md §4.2)
  }, [load]);

  const refreshCurrent = useCallback(() => {
    void load(currentPage); // после смены состояния — текущая страница
  }, [load, currentPage]);

  const closeCreate = useCallback(() => setIsCreateOpen(false), []);

  const openLaunch = useCallback((taskId: string) => setLaunchTaskId(taskId), []);
  const closeLaunch = useCallback(() => setLaunchTaskId(null), []);

  /** После успешного запуска (202, ADR-007 §4.3): привязать задачу к процессу
   *  `associateTaskProcess` (обратная связь — мгновенная блокировка повторного
   *  запуска и «НЕ ОПРЕДЕЛЕНО»), затем закрыть модал и перезапросить список
   *  (FR-07). При ошибке привязки — пробрасываем её в модал (AC-07: модал
   *  остаётся открытым с ошибкой, список не обновляется). */
  const onLaunched = useCallback(
    async (taskId: string, processKey: string, processInstanceId: string) => {
      try {
        await associateTaskProcess(taskId, { processKey, processInstanceId });
      } catch (err) {
        throw err instanceof Error
          ? err
          : new Error('Не удалось привязать процесс к задаче');
      }
      closeLaunch();
      refreshCurrent(); // после запуска — перезапрос текущей страницы (FR-07)
    },
    [closeLaunch, refreshCurrent],
  );

  // --- раздел «Процессы» (FR-03..06) ---
  const [processes, setProcesses] = useState<ProcessDefinition[] | null>(null);
  const [processError, setProcessError] = useState<string | null>(null);
  const [processLoading, setProcessLoading] = useState(false);
  const [isCreateProcessOpen, setIsCreateProcessOpen] = useState(false);

  const loadProcesses = useCallback(async () => {
    setProcessLoading(true);
    setProcessError(null);
    try {
      const result = await listProcesses();
      setProcesses(result);
    } catch (err) {
      setProcessError(
        err instanceof Error ? err.message : 'Не удалось загрузить процессы',
      );
    } finally {
      setProcessLoading(false);
    }
  }, []);

  // загрузка списка процессов при переключении на раздел «Процессы»
  useEffect(() => {
    if (activeView === 'processes') {
      void loadProcesses();
    }
  }, [activeView, loadProcesses]);

  const closeCreateProcess = useCallback(() => setIsCreateProcessOpen(false), []);

  const onProcessCreated = useCallback(() => {
    closeCreateProcess();
    void loadProcesses(); // после деплоя — перезапросить список (design.md §9.3)
  }, [closeCreateProcess, loadProcesses]);

  return (
    <div className="app">
      <header>
        <h1>process-ui</h1>
      </header>

      <div className="app-layout">
        <Sidebar activeView={activeView} onSelect={setActiveView} />

        <main className="app-content">
          {activeView === 'tasks' ? (
            <>
              {error && (
                <div className="error" role="alert">
                  {error}
                </div>
              )}

              <Modal open={isCreateOpen} onClose={closeCreate} title="Новая задача">
                <TaskCreateForm
                  onCancel={closeCreate}
                  onCreated={() => {
                    closeCreate();
                    refreshFromCreate();
                  }}
                />
              </Modal>

              <Modal open={launchTaskId !== null} onClose={closeLaunch} title="Запуск процесса">
                {launchTaskId !== null && (
                  <LaunchProcessModal
                    taskId={launchTaskId}
                    onCancel={closeLaunch}
                    onLaunched={onLaunched}
                  />
                )}
              </Modal>

              <section>
                <div className="section-head">
                  <h2>Задачи</h2>
                  <button
                    type="button"
                    className="new-task-btn"
                    onClick={() => setIsCreateOpen(true)}
                  >
                    Новая задача
                  </button>
                </div>
                {loading && !page ? (
                  <p>Загрузка…</p>
                ) : page ? (
                  <TaskListView
                    page={page}
                    onPageChange={setCurrentPage}
                    onLaunch={openLaunch}
                  />
                ) : (
                  <p>Нет данных</p>
                )}
              </section>
            </>
          ) : (
            <>
              <Modal
                open={isCreateProcessOpen}
                onClose={closeCreateProcess}
                title="Добавить процесс"
              >
                <ProcessCreateModal
                  onCancel={closeCreateProcess}
                  onCreated={onProcessCreated}
                />
              </Modal>

              <section>
                <div className="section-head">
                  <h2>Процессы</h2>
                  <button
                    type="button"
                    className="new-task-btn"
                    onClick={() => setIsCreateProcessOpen(true)}
                  >
                    Добавить процесс
                  </button>
                </div>
                <ProcessListView
                  processes={processes}
                  loading={processLoading}
                  error={processError}
                  onRefresh={loadProcesses}
                />
              </section>
            </>
          )}
        </main>
      </div>
    </div>
  );
}
