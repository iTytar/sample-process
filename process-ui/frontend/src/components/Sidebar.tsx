import type { ActiveView } from '../types/process';

interface Props {
  activeView: ActiveView;
  onSelect: (view: ActiveView) => void;
}

/** Постоянное боковое меню «Задачи / Процессы» (FR-01, ADR-004).
 *  Нативные кнопки; активный пункт подсвечен классом `active`. */
export default function Sidebar({ activeView, onSelect }: Props) {
  const items: Array<{ view: ActiveView; label: string }> = [
    { view: 'tasks', label: 'Задачи' },
    { view: 'processes', label: 'Процессы' },
  ];

  return (
    <nav className="sidebar" aria-label="Разделы">
      <ul>
        {items.map((item) => (
          <li key={item.view}>
            <button
              type="button"
              className={activeView === item.view ? 'active' : ''}
              aria-current={activeView === item.view ? 'page' : undefined}
              onClick={() => onSelect(item.view)}
            >
              {item.label}
            </button>
          </li>
        ))}
      </ul>
    </nav>
  );
}
