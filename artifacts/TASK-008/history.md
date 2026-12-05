# История TASK-008

## 2026-12-03T14:30:00Z — INTAKE (начат)
- Роль: manager. Статус: IN_PROGRESS.
- Файлы: 00-intake/requirements.md (черновик).
- Вопросы Q-MGR-01..04 направлены пользователю; запущена финализация.

## 2026-12-05T09:00:00Z — INTAKE (завершён)
- Роль: manager. Статус: DONE, вердикт: READY_FOR_ARCHITECTURE.
- Файлы: 00-intake/requirements.md, questions.md, decisions.md, step.json.
- Вопросы: Q-MGR-01 → DEC-001 (статус из события движка), Q-MGR-02 → DEC-002 (businessKey + переменная), Q-MGR-03 → DEC-003 (событие → статус, Kafka consumer), Q-MGR-04 → DEC-004 (только иконка запуска для СОЗДАНА; ручная смена удаляется).
- Комментарий: событийная интеграция task↔process; корреляция по businessKey; Kafka обязателен для end-to-end (embedded @Kafka в тестах). AC-01..07 измеримы; обратная совместимость запуска процесса сохранена.

## 2026-12-05T09:10:00Z — 01-architecture
- Роль: architect. Статус: DONE, вердикт: READY_FOR_DEVELOPMENT.
- Файлы: design.md, adr/ADR-001..006, tasks.md (T-01..T-12), questions-to-manager.md, step.json.
- Q-ARCH-01..03 → DEC-005/006/007 (default eventType; PROCESS_COMPLETED добавлен; литерал СОЗДАНА в UI).

## 2026-12-05T09:30:00Z — ARCHITECTURE_APPROVAL
- Роль: manager. Итерация 1/3, вердикт: APPROVED_BY_USER.
- Файл: 01-architecture/approval.md.
- Пользователь согласовал дизайн без замечаний. Переход к DEVELOPMENT.
