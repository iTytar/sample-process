import { useEffect, type ReactNode } from 'react';

interface Props {
  open: boolean;
  onClose: () => void;
  title?: string;
  children: ReactNode;
}

/** Нативный модал-контейнер (ADR-001, design.md §3): overlay + затемнение,
 *  панель по центру, крестик, закрытие по Esc и клику по фону.
 *  Рендер только при open; содержимое монтируется/размонтируется вместе с панелью,
 *  поэтому поля формы при закрытии сбрасываются (FR-02, AC-03). */
export default function Modal({ open, onClose, title, children }: Props) {
  useEffect(() => {
    if (!open) {
      return;
    }
    const onKeyDown = (event: KeyboardEvent) => {
      if (event.key === 'Escape') {
        onClose();
      }
    };
    document.addEventListener('keydown', onKeyDown);
    return () => document.removeEventListener('keydown', onKeyDown);
  }, [open, onClose]);

  if (!open) {
    return null;
  }

  return (
    <div
      className="modal-overlay"
      role="dialog"
      aria-modal="true"
      aria-label={title ?? 'Диалог'}
      onClick={(event) => {
        // клик по фону (overlay), а не по панели → закрыть без сохранения
        if (event.target === event.currentTarget) {
          onClose();
        }
      }}
    >
      <div className="modal-panel">
        <button
          type="button"
          className="modal-close"
          aria-label="Закрыть"
          onClick={onClose}
        >
          ✕
        </button>
        {children}
      </div>
    </div>
  );
}
