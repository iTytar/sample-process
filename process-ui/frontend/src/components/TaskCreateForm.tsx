import { useState, type FormEvent } from 'react';
import { createTask } from '../api/tasksApi';
import type { Urgency } from '../types/task';

interface Props {
  onCreated: () => void;
  onCancel: () => void;
}

/** Форма создания задачи — POST /api/v1/tasks (design.md §4.3);
 *  после 201 — перезапросить список (page=0). Используется как содержимое
 *  модала; логика/валидация наследуются от TASK-004 (AC-02). */
export default function TaskCreateForm({ onCreated, onCancel }: Props) {
  const [name, setName] = useState('');
  const [urgency, setUrgency] = useState<Urgency>('MEDIUM');
  const [assignee, setAssignee] = useState('');
  const [error, setError] = useState<string | null>(null);
  const [busy, setBusy] = useState(false);

  async function handleSubmit(event: FormEvent) {
    event.preventDefault();
    setError(null);
    setBusy(true);
    try {
      await createTask({
        name,
        urgency,
        assignee: assignee.trim() === '' ? null : assignee.trim(),
      });
      setName('');
      setAssignee('');
      setUrgency('MEDIUM');
      onCreated();
    } catch (err) {
      setError(err instanceof Error ? err.message : 'Ошибка создания задачи');
    } finally {
      setBusy(false);
    }
  }

  return (
    <form className="task-create" onSubmit={handleSubmit}>
      <h2>Новая задача</h2>
      <label>
        Название
        <input
          value={name}
          onChange={(e) => setName(e.target.value)}
          required
          maxLength={255}
        />
      </label>
      <label>
        Срочность
        <select
          value={urgency}
          onChange={(e) => setUrgency(e.target.value as Urgency)}
        >
          <option value="LOW">LOW</option>
          <option value="MEDIUM">MEDIUM</option>
          <option value="HIGH">HIGH</option>
          <option value="CRITICAL">CRITICAL</option>
        </select>
      </label>
      <label>
        Исполнитель
        <input
          value={assignee}
          onChange={(e) => setAssignee(e.target.value)}
          maxLength={255}
        />
      </label>
      <div className="form-actions">
        <button type="submit" disabled={busy}>
          {busy ? 'Создание…' : 'Создать'}
        </button>
        <button type="button" onClick={onCancel} disabled={busy}>
          Отмена
        </button>
      </div>
      {error && <div className="error">{error}</div>}
    </form>
  );
}
