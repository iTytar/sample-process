# История TASK-007

## 2026-12-03T11:20:00Z — INTAKE
- Роль: manager. Статус: DONE, вердикт: READY_FOR_ARCHITECTURE.
- Файлы: 00-intake/requirements.md, questions.md, decisions.md, step.json.
- Вопросы: Q-MGR-01 → DEC-001 (список загруженных в Camunda процессов), Q-MGR-02 → DEC-002 (деплой BPMN по файлу), Q-MGR-03 → DEC-003 (спец. маршрут gateway /api/v1/processes/** → engine), Q-MGR-04 → DEC-004 (меню слева + модал).
- Комментарий: затрагивает backend process-engine (Camunda: список определений + деплой по файлу) и process-gateway (маршрут к движку), UI (боковое меню, список процессов, модал загрузки). AC-01..07 измеримы; контракт существующего запуска процесса не ломается.
