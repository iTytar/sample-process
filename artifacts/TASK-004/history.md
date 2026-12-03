# История — TASK-004

## 2026-12-03T00:00:00Z — 00-intake
- Роль: manager
- Статус: DONE, вердикт: READY_FOR_ARCHITECTURE
- Файлы: manifest.json, 00-intake/requirements.md, 00-intake/questions.md, 00-intake/decisions.md, 00-intake/step.json
- Вопросы: Q-MGR-01..05 → DEC-001..005 (все закрыты ответами пользователя)
- Комментарий: зафиксированы полный сквозной сценарий (API списка в process-model
  + маршрут gateway → 8081), объём UI (просмотр+создание+смена состояния),
  сборка фронтенда через frontend-maven-plugin + Vite, контракт списка с пагинацией.
  Далее — 01-architecture.

## 2026-12-03T01:30:00Z — 01-architecture
- Роль: architect
- Статус: DONE, вердикт: READY_FOR_DEVELOPMENT
- Файлы: design.md, adr/ADR-001..004, tasks.md (T-01..T-06), questions-to-manager.md
- Вопросы: Q-ARCH-01 (зона фронтенда), Q-ARCH-02 (process-engine) — не блокируют
- Комментарий: дизайн покрывает FR/NFR/AC; API-контракт списка с пагинацией;
  UI на Vite+React+TS; сборка frontend-maven-plugin; маршрут gateway (без Maven-зависимости).
  Гейт architecture пройден. Далее — ARCHITECTURE_APPROVAL.

## 2026-12-03T02:10:00Z — 01-architecture_approval
- Роль: manager
- Статус: DONE, вердикт: APPROVED_BY_USER
- Файлы: 01-architecture/approval.md; 00-intake/decisions.md (DEC-006..008)
- Вопросы: пользователь запросил пояснение «почему не spring page?» → кастомный
  TaskPage подтверждён (DEC-006); согласованы зона разработчика (DEC-007) и
  process-engine вне scope (DEC-008)
- Комментарий: архитектура согласована пользователем (итерация 1/3). Далее — DEVELOPMENT.

