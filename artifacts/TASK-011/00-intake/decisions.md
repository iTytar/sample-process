# Decisions: TASK-011

| ID | Решение | Основание | Дата |
|---|---|---|---|
| DEC-001 | Подход к редактированию атрибутов: **официальная свойств-панель bpmn.io** — `bpmn-js-properties-panel` + `camunda-bpmn-js-properties-panel` (стандарт Camunda). Новые frontend-зависимости семейства bpmn.io; прочих внешних UI-библиотек не добавлять. Свойств-панель TASK-009 (DEC-009/DEC-011) пересматривается: теперь в scope | Ответ на Q-MGR-01 | 2026-12-20 |
| DEC-002 | Состав атрибутов: **стандартный набор Camunda-панели** — userTask: `assignee`, `candidateUsers`, `candidateGroups`, `formKey`; serviceTask: `type`, `class`, `delegateExpression`, `expression`, `connector`; плюс id/name/documentation. Кастомные поля не добавляются | Ответ на Q-MGR-02 | 2026-12-20 |
| DEC-003 | Новые bpmn-io-пакеты свойств-панели устанавливать **с публичного `registry.npmjs.org`** (аналогично TASK-009); ограничение внутреннего зеркала `ppod-npm-trusted` остаётся инфраструктурным (DEC-010 TASK-009) и не блокирует | Ответ на Q-MGR-03 | 2026-12-20 |
| DEC-004 | Панель атрибутов доступна **в обоих режимах** `ProcessEditorModal`: «Новый процесс» (create) и «Редактировать процесс» (edit) | Ответ на Q-MGR-04 | 2026-12-20 |
