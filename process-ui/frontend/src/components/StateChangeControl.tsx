import { useState, type FormEvent } from 'react';
import { changeState } from '../api/tasksApi';

interface Props {
  taskId: string;
  onChanged: () => void;
}

/** Смена состояния задачи — PUT /api/v1/tasks/{id}/state (design.md §7.3);
 *  поле ввода (открытое множество, state 1..100) + кнопка; после 200 —
 *  перезапросить текущую страницу (обновится currentState). */
export default function StateChangeControl({ taskId, onChanged }: Props) {
  const [state, setState] = useState('');
  const [error, setError] = useState<string | null>(null);
  const [busy, setBusy] = useState(false);

  async function handleSubmit(event: FormEvent) {
    event.preventDefault();
    if (state.trim() === '') {
      return;
    }
    setError(null);
    setBusy(true);
    try {
      await changeState(taskId, { state: state.trim() });
      setState('');
      onChanged();
    } catch (err) {
      setError(err instanceof Error ? err.message : 'Ошибка смены состояния');
    } finally {
      setBusy(false);
    }
  }

  return (
    <form className="state-change" onSubmit={handleSubmit}>
      <input
        value={state}
        onChange={(e) => setState(e.target.value)}
        placeholder="Состояние"
        maxLength={100}
        required
      />
      <button type="submit" disabled={busy}>
        {busy ? '…' : 'Сменить'}
      </button>
      {error && <div className="error">{error}</div>}
    </form>
  );
}
