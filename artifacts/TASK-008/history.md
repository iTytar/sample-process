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
