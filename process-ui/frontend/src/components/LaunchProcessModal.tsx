import { useCallback, useEffect, useState, type FormEvent } from 'react';
import { listProcesses, startProcess } from '../api/processesApi';
import type { ProcessDefinition } from '../types/process';

interface Props {
  taskId: string;
  onCancel: () => void;
  /** Вызывается после успешного `startProcess` (202) с данными запущенного
   *  процесса для обратной связи (`associateTaskProcess`, ADR-007 §4.3) и
   *  перезагрузки списка (FR-07). Ожидание промиса: при ошибке привязки модал
   *  остаётся открытым и показывает ошибку (AC-07), при успехе — закрывается. */
  onLaunched: (
    taskId: string,
    processKey: string,
    processInstanceId: string,
  ) => Promise<void>;
}

/** Модал выбора и запуска процесса для задачи (ADR-006, FR-03/FR-06/FR-07,
 *  AC-02/AC-03/AC-07): при открытии подгружает список загруженных в Camunda
 *  определений (`listProcesses`), `<select>` выбора `processKey`, кнопка
 *  «Запустить». Запуск → `startProcess(processKey, taskId)` (передаёт id задачи,
 *  DEC-002). После `202` — `onLaunched(taskId, processKey, processInstanceId)`
 *  (обратная связь + закрыть + перезапросить список, FR-07/ADR-007).
 *  Ошибки (нет процессов / пустой выбор / ApiError.message / ошибка привязки) —
 *  внутри модала, модал не закрывается (FR-06/AC-07). Используется как
 *  содержимое `Modal`. */
export default function LaunchProcessModal({
  taskId,
  onCancel,
  onLaunched,
}: Props) {
  const [processes, setProcesses] = useState<ProcessDefinition[] | null>(null);
  const [selectedKey, setSelectedKey] = useState('');
  const [error, setError] = useState<string | null>(null);
  const [busy, setBusy] = useState(false);

  const load = useCallback(async () => {
    setError(null);
    try {
      const result = await listProcesses();
      setProcesses(result);
      if (result.length > 0) {
        setSelectedKey(result[0].processKey);
      }
    } catch (err) {
      setProcesses([]);
      setError(
        err instanceof Error ? err.message : 'Не удалось загрузить процессы',
      );
    }
  }, []);

  useEffect(() => {
    void load();
  }, [load]);

  async function handleSubmit(event: FormEvent) {
    event.preventDefault();
    setError(null);
    if (!selectedKey) {
      setError('Выберите процесс для запуска');
      return;
    }
    setBusy(true);
    try {
      const result = await startProcess(selectedKey, taskId);
      // После 202 — обратная связь (associateTaskProcess) в App + закрыть + refresh.
      // Если привязка не удалась — промис отбрасывается, модал остаётся открытым
      // с ошибкой (AC-07), без обновления списка.
      await onLaunched(taskId, selectedKey, result.processInstanceId);
      setSelectedKey('');
    } catch (err) {
      setError(err instanceof Error ? err.message : 'Ошибка запуска процесса');
    } finally {
      setBusy(false);
    }
  }

  const noProcesses = processes !== null && processes.length === 0;

  return (
    <form className="task-create process-create" onSubmit={handleSubmit}>
      <h2>Запуск процесса</h2>
      <p className="launch-task">
        Задача: <span className="state-text">{taskId}</span>
      </p>

      <label>
        Процесс
        {noProcesses ? (
          <span className="empty">Процессы не найдены — загрузите BPMN сначала.</span>
        ) : (
          <select
            value={selectedKey}
            onChange={(e) => setSelectedKey(e.target.value)}
            required
            disabled={processes === null || busy}
          >
            {processes === null ? (
              <option value="">Загрузка…</option>
            ) : (
              processes.map((process) => (
                <option key={process.deploymentId} value={process.processKey}>
                  {process.processKey}
                  {process.name ? ` — ${process.name}` : ''}
                </option>
              ))
            )}
          </select>
        )}
      </label>

      <div className="form-actions">
        <button
          type="submit"
          disabled={busy || noProcesses || processes === null}
        >
          {busy ? 'Запуск…' : 'Запустить'}
        </button>
        <button type="button" onClick={onCancel} disabled={busy}>
          Отмена
        </button>
      </div>
      {error && <div className="error">{error}</div>}
    </form>
  );
}
