import { useCallback, useEffect, useState } from 'react';
import {
  ApiError,
  associateTaskProcess,
  completeStep,
  listTasks,
} from './api/tasksApi';
import {
  deleteProcess,
  getProcessBpmn,
  listProcesses,
} from './api/processesApi';
import type { TaskPage } from './types/task';
import type { ActiveView, ProcessBpmn, ProcessDefinition } from './types/process';
import TaskListView from './components/TaskListView';
import TaskCreateForm from './components/TaskCreateForm';
import ProcessListView from './components/ProcessListView';
import ProcessEditorModal from './components/ProcessEditorModal';
import LaunchProcessModal from './components/LaunchProcessModal';
import Sidebar from './components/Sidebar';
import Modal from './components/Modal';

const PAGE_SIZE = 20;

/** Задержка `ms` мс (TASK-013: такт опроса состояния после клика,
 *  существующие средства, без новых зависимостей — NFR-02). */
const sleep = (ms: number): Promise<void> =>
  new Promise((resolve) => setTimeout(resolve, ms));

/** Корневой компонент (design.md §9.1-/9.3, ADR-004/005): постоянное боковое
 *  меню «Задачи / Процессы» (Sidebar) + условный контент. Раздел «Задачи» — это
 *  существующая функциональность TASK-006 (список, модал создания) + иконка
 *  «Запуск»/модал запуска процесса (ADR-006, TASK-008) — без изменений.
 *  Раздел «Процессы» — ProcessListView + моделлер bpmn-js (ProcessEditorModal,
 *  create/edit) + подтверждение каскадного удаления. Данные — через gateway
 *  (same-origin). */
export default function App() {
  const [activeView, setActiveView] = useState<ActiveView>('tasks');

  // --- раздел «Задачи» (TASK-006) ---
  const [page, setPage] = useState<TaskPage | null>(null);
  const [currentPage, setCurrentPage] = useState(0);
  const [error, setError] = useState<string | null>(null);
  const [loading, setLoading] = useState(false);
  const [isCreateOpen, setIsCreateOpen] = useState(false);
  const [launchTaskId, setLaunchTaskId] = useState<string | null>(null);
  /** Задача, чей «завершить шаг» в полёте (TASK-013, DEC-003): только её
   *  ячейка «Состояние» заблокирована (защита от двойного клика). */
  const [completingTaskId, setCompletingTaskId] = useState<string | null>(
    null,
  );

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

  /** Клик по ячейке «Состояние» (TASK-013, FR-02/FR-04/FR-05, design
   *  §7.1/§10): `completeStep(taskId)` (POST /tasks/{id}/complete-step,
   *  без тела) → при успехе ожидание смены состояния (события идут асинхронно
   *  через Kafka): опрос текущей страницы `listTasks` ≤ 10 × 1 s, пока
   *  `state.id` и `state.name` строки совпадают с записанными до клика →
   *  применить свежие данные. При ошибке (404/409/502/503/сеть) — видимое
   *  сообщение в существующем error-блоке, страница НЕ сбрасывается, строка
   *  остаётся кликабельной (FR-05). В полёте заблокирована только кликнувшая
   *  строка (completingTaskId, DEC-003); busy сбрасывается в finally. */
  const onCompleteStep = useCallback(
    async (taskId: string) => {
      // Состояние кликнутой строки до клика — цель ожидания смены.
      const clicked = page?.content.find((e) => e.task.id === taskId);
      const prevStateId = clicked?.currentState.state.id ?? null;
      const prevStateName = clicked?.currentState.state.name ?? '';
      const pageIndex = currentPage;

      setError(null);
      setCompletingTaskId(taskId);
      try {
        await completeStep(taskId);
        // Ожидание смены состояния: опрашиваем текущую страницу, пока id и
        // name состояния не изменятся (или строка не исчезнет из списка).
        let latest: TaskPage | null = null;
        for (let attempt = 0; attempt < 10; attempt += 1) {
          await sleep(1000);
          latest = await listTasks(pageIndex, PAGE_SIZE);
          const current = latest.content.find((e) => e.task.id === taskId);
          const state = current?.currentState.state;
          if (
            !state ||
            state.id !== prevStateId ||
            state.name !== prevStateName
          ) {
            break; // состояние сменилось — дальше обновляем по данным
          }
        }
        if (latest) {
          setPage(latest);
          setCurrentPage(latest.page);
        }
      } catch (err) {
        // Ошибка — видимая, без молчаливого бездействия; страница не сбрасывается.
        setError(
          err instanceof Error ? err.message : 'Не удалось завершить шаг',
        );
      } finally {
        setCompletingTaskId(null);
      }
    },
    [page, currentPage],
  );

  // --- раздел «Процессы» (FR-01..06) ---
  const [processes, setProcesses] = useState<ProcessDefinition[] | null>(null);
  const [processError, setProcessError] = useState<string | null>(null);
  const [processLoading, setProcessLoading] = useState(false);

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

  /** Состояние панели моделлера (design.md §3.3, ADR-005): null — закрыта;
   *  'create' — новый процесс; 'edit' — предзагрузка текущего BPMN. */
  const [editor, setEditor] = useState<{
    mode: 'create' | 'edit';
    processKey?: string;
    initialBpmn?: string;
    resourceName?: string;
  } | null>(null);
  /** Ключ процесса, ожидающего подтверждения каскадного удаления (ADR-005). */
  const [deleteKey, setDeleteKey] = useState<string | null>(null);
  const [deleteError, setDeleteError] = useState<string | null>(null);
  const [deleteBusy, setDeleteBusy] = useState(false);

  const closeEditor = useCallback(() => setEditor(null), []);
  const closeDelete = useCallback(() => {
    setDeleteKey(null);
    setDeleteError(null);
  }, []);

  /** После успешного деплоя (201): закрыть панель и обновить список (AC-02). */
  const onSaved = useCallback(() => {
    closeEditor();
    void loadProcesses();
  }, [closeEditor, loadProcesses]);

  /** «Редактировать» (DEC-003): подгрузить текущий BPMN по ключу и открыть
   *  моделлер в режиме 'edit'. Ошибка загрузки (404/500) — error-блок в списке,
   *  редактор не открывается (AC-05). */
  const onEdit = useCallback(
    async (process: ProcessDefinition) => {
      try {
        const bpmn: ProcessBpmn = await getProcessBpmn(process.processKey);
        setEditor({
          mode: 'edit',
          processKey: bpmn.processKey,
          initialBpmn: bpmn.bpmnXml,
          resourceName: bpmn.resourceName ?? undefined,
        });
      } catch (err) {
        setProcessError(
          err instanceof Error ? err.message : 'Не удалось загрузить схему',
        );
      }
    },
    [],
  );

  /** «Удалить» (DEC-004): подтверждение каскадного удаления по подтверждению. */
  const onDelete = useCallback((process: ProcessDefinition) => {
    setDeleteError(null);
    setDeleteKey(process.processKey);
  }, []);

  /** По «Удалить» в модале подтверждения: deleteProcess(key) → 204 → закрыть +
   *  refresh; 404 (уже удалено) → сообщение + перезапрос; иные → error-блок. */
  const confirmDelete = useCallback(async () => {
    if (!deleteKey) {
      return;
    }
    setDeleteBusy(true);
    setDeleteError(null);
    try {
      await deleteProcess(deleteKey);
      setDeleteKey(null);
      await loadProcesses();
    } catch (err) {
      if (err instanceof ApiError && err.status === 404) {
        // уже удалён: сообщение в списке + перезапрос списка (AC-04)
        setDeleteKey(null);
        setProcessError('Процесс уже был удалён — список обновлён.');
        await loadProcesses();
      } else {
        setDeleteError(
          err instanceof Error ? err.message : 'Ошибка удаления процесса',
        );
      }
    } finally {
      setDeleteBusy(false);
    }
  }, [deleteKey, loadProcesses]);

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
                    completingTaskId={completingTaskId}
                    onCompleteStep={onCompleteStep}
                  />
                ) : (
                  <p>Нет данных</p>
                )}
              </section>
            </>
          ) : (
            <>
              {/* Моделлер (create/edit) — поверх списка. Монтируется только при
                  открытии: моделлер переинициализируется при каждом открытии. */}
              {editor?.mode === 'create' && (
                <ProcessEditorModal
                  mode="create"
                  processKey={editor.processKey}
                  onCancel={closeEditor}
                  onSaved={onSaved}
                />
              )}
              {editor?.mode === 'edit' && (
                <ProcessEditorModal
                  mode="edit"
                  processKey={editor.processKey}
                  initialBpmn={editor.initialBpmn}
                  resourceName={editor.resourceName}
                  onCancel={closeEditor}
                  onSaved={onSaved}
                />
              )}

              {/* Подтверждение каскадного удаления (ADR-005, DEC-004) */}
              <Modal
                open={deleteKey !== null}
                onClose={closeDelete}
                title="Удалить процесс"
              >
                <div className="delete-confirm">
                  <p>
                    Удалить процесс {deleteKey}? Все версии и инстансы будут
                    удалены безвозвратно.
                  </p>
                  {deleteError && (
                    <div className="error" role="alert">
                      {deleteError}
                    </div>
                  )}
                  <div className="form-actions">
                    <button
                      type="button"
                      className="danger"
                      onClick={confirmDelete}
                      disabled={deleteBusy}
                    >
                      {deleteBusy ? 'Удаление…' : 'Удалить'}
                    </button>
                    <button
                      type="button"
                      onClick={closeDelete}
                      disabled={deleteBusy}
                    >
                      Отмена
                    </button>
                  </div>
                </div>
              </Modal>

              <section>
                <div className="section-head">
                  <h2>Процессы</h2>
                  <button
                    type="button"
                    className="new-task-btn"
                    onClick={() => setEditor({ mode: 'create' })}
                  >
                    Добавить процесс
                  </button>
                </div>
                <ProcessListView
                  processes={processes}
                  loading={processLoading}
                  error={processError}
                  onRefresh={loadProcesses}
                  onEdit={onEdit}
                  onDelete={onDelete}
                />
              </section>
            </>
          )}
        </main>
      </div>
    </div>
  );
}
