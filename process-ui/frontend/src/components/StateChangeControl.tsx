import { useState, type FormEvent } from 'react';
import { changeState } from '../api/tasksApi';

interface Props {
  taskId: string;
  currentState: string;
  onChanged: () => void;
}

/** Смена состояния задачи — инлайн-редактор ячейки (ADR-002, design.md §4.4):
 *  режим «просмотр» (текст состояния + иконка-триггер) → режим «редактирование»
 *  (input maxLength=100 + Сохранить/Enter) в той же ячейке строки.
 *  Сохранение → PUT /api/v1/tasks/{id}/state; после 200 → onChanged()
 *  (перезапрос текущей страницы) и возврат в «просмотр». Отмена/клик прочь —
 *  без отправки. Ошибки API — рядом с редактором (AC-07). */
export default function StateChangeControl({
  taskId,
  currentState,
  onChanged,
}: Props) {
  const [editing, setEditing] = useState(false);
  const [value, setValue] = useState('');
  const [error, setError] = useState<string | null>(null);
  const [busy, setBusy] = useState(false);

  function startEdit() {
    if (busy) {
      return;
    }
    setValue(currentState);
    setError(null);
    setEditing(true);
  }

  function cancelEdit() {
    if (busy) {
      return;
    }
    setEditing(false);
    setError(null);
  }

  async function handleSubmit(event: FormEvent) {
    event.preventDefault();
    if (value.trim() === '') {
      return;
    }
    setError(null);
    setBusy(true);
    try {
      await changeState(taskId, { state: value.trim() });
      setEditing(false);
      setValue('');
      onChanged();
    } catch (err) {
      setError(err instanceof Error ? err.message : 'Ошибка смены состояния');
    } finally {
      setBusy(false);
    }
  }

  if (!editing) {
    return (
      <div className="state-view">
        <span className="state-text">{currentState}</span>
        <button
          type="button"
          className="state-icon"
          onClick={startEdit}
          aria-label={`Изменить состояние: ${currentState}`}
          title="Изменить состояние"
        >
          ✎
        </button>
      </div>
    );
  }

  return (
    <form className="state-edit" onSubmit={handleSubmit}>
      <input
        value={value}
        onChange={(e) => setValue(e.target.value)}
        maxLength={100}
        required
        autoFocus
        aria-label="Новое состояние"
      />
      <button type="submit" disabled={busy}>
        {busy ? '…' : 'Сохранить'}
      </button>
      <button type="button" onClick={cancelEdit} disabled={busy}>
        Отмена
      </button>
      {error && <div className="error state-error">{error}</div>}
    </form>
  );
}
