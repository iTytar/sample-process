# ADR-003 (TASK-011): Раскладка редактора — canvas + свойств-панель справа, панель как DOM-библиотека в React-контейнере

- Статус: принято
- Дата: 2026-12-20
- Связь: DEC-004, FR-01, NFR-04

## Контекст

`ProcessEditorModal` (TASK-009, ADR-005) — вертикальный flex: h2 → canvas (60vh) →
actions → error → form-actions; модал `.modal-panel:has(.process-editor)`
max-width 64rem. Свойств-панель bpmn.io — не React-компонент: это
`new PropertiesPanel({ root })` (DOM-библиотека на preact, `@bpmn-io/properties-panel`),
сама подписанная на события modeler (selection/change).

## Варианты

- **A** — row-раскладка внутри существующего модала: canvas слева (flex:1),
  панель справа (22rem, свой скролл); модал расширяется (88rem/95vw). Панель
  создаётся в том же `useEffect`, что и modeler, в отдельном div (ref);
  `destroy` при размонтировании. React-состояние контента панели не ведётся.
- **B** — панель во отдельном React-модале/странице (split-view). Отклонено:
  против ADR-005 TASK-009 (единый редактор), лишняя навигация, ломает
  «выбрал узел → вижу атрибуты» на месте.
- **C** — панель поверх canvas (floating/collapsible). Отклонено: нестандартная
  стилизация поверх нативного UI, потеря рабочего места на типичных экранах.

## Решение

**A.**

```text
.process-editor (column)
├── h2
├── .process-editor-body (row)
│   ├── .process-editor-canvas   (flex:1; height:60vh — как сейчас)
│   └── .process-editor-props    (flex:0 0 22rem; height:60vh; overflow:auto)
├── .process-editor-actions      (без изменений)
├── error                        (без изменений)
└── .form-actions                (без изменений)
```

- `new PropertiesPanel({ root: panelRef.current })`; `additionalModules:
  [PropertiesPanelModule, CamundaPlatform7Module]`; `moddleExtensions: { camunda }`
  (как сейчас); cleanup: `panel.destroy()` → `modeler.destroy()` (порядок
  фиксирован).
- Модал: `max-width: 88rem; width: 95vw` (узкие экраны — панель min 18rem).
- Стили — только `.process-editor*` в `styles.css` (локализация TASK-009 §14);
  CSS панели импортируется из пакета (`@bpmn-io/properties-panel/dist/assets/…`).
- Панель доступна в **обоих** режимах (DEC-004): create — свойства диаграммы
  и выбранного узла; edit — текущие атрибуты после `importXML`.

## Последствия

- Canvas теряет ~22rem ширины — на экранах <1280px модель ужимается
  (принято: панель — цель задачи; масштаб modeler управляется пользователем).
- Нет React↔панель синхронизации (panel сама читает modeler) — меньше кода,
  но и нет React-контрола над содержимым (не требуется по FR).
- `Modal.tsx` без изменений; `App.tsx`/`ProcessListView.tsx` без изменений.
