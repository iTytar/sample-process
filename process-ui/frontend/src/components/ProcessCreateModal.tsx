import { useState, type FormEvent } from 'react';
import { uploadProcess } from '../api/processesApi';

const NAME_MAX = 255;

interface Props {
  onCancel: () => void;
  onCreated: () => void;
}

/** Модал деплоя BPMN (FR-04/FR-05/FR-06, DESIGN.md §9.3-9.4, ADR-004):
 *  файл (обязат., accept .bpmn/.bpmn20.xml) + опц. имя; POST /api/v1/processes
 *  (multipart). После 201 — onCreated() (закрыть + обновить список). Ошибки
 *  (400/404/500, отсутствие файла) — внутри модала, модал не закрывается.
 *  Используется как содержимое существующего `Modal`. */
export default function ProcessCreateModal({ onCancel, onCreated }: Props) {
  const [file, setFile] = useState<File | null>(null);
  const [name, setName] = useState('');
  const [error, setError] = useState<string | null>(null);
  const [busy, setBusy] = useState(false);

  async function handleSubmit(event: FormEvent) {
    event.preventDefault();
    setError(null);
    if (!file) {
      setError('Выберите BPMN-файл');
      return;
    }
    setBusy(true);
    try {
      await uploadProcess(file, name.trim() === '' ? undefined : name.trim());
      setFile(null);
      setName('');
      onCreated();
    } catch (err) {
      setError(err instanceof Error ? err.message : 'Ошибка загрузки процесса');
    } finally {
      setBusy(false);
    }
  }

  return (
    <form className="task-create process-create" onSubmit={handleSubmit}>
      <h2>Добавить процесс</h2>
      <label>
        BPMN-файл
        <input
          type="file"
          accept=".bpmn,.bpmn20.xml"
          required
          onChange={(e) => setFile(e.target.files?.[0] ?? null)}
        />
      </label>
      <label>
        Имя (опционально)
        <input
          value={name}
          onChange={(e) => setName(e.target.value)}
          maxLength={NAME_MAX}
        />
      </label>
      <div className="form-actions">
        <button type="submit" disabled={busy}>
          {busy ? 'Загрузка…' : 'Загрузить'}
        </button>
        <button type="button" onClick={onCancel} disabled={busy}>
          Отмена
        </button>
      </div>
      {error && <div className="error">{error}</div>}
    </form>
  );
}
