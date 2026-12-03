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

## 2026-12-03T12:01:00Z — 02-development round-01
- Роль: developer
- Статус: DONE, вердикт: READY_FOR_REVIEW
- Файлы: 02-development/round-01/{plan,changes,self-check,questions-to-manager,step}.md|json
- Вопросы: Q-DEV-01 (неблокирующий) → DEC-009 (принять, результат корректен)
- Комментарий: T-01..T-06 закрыты. `./mvnw -B verify` — BUILD SUCCESS (reactor 5 модулей),
  unit 29 (18 TaskServiceTest), фронтенд-сборка (npm ci + vite build) → static (AC-02),
  маршрут gateway добавлен (config), скелет process-ui удалён. Далее — ARCHITECTURE_REVIEW.

## 2026-12-03T12:30:00Z — 01-architecture review round-01
- Роль: architect
- Статус: DONE, вердикт: APPROVED
- Файлы: 01-architecture/review.md; step.json (ARCHITECTURE_REVIEW); questions-to-manager.md (Q-ARCH-03)
- Вопросы: Q-ARCH-03 (не блокирующий) → DEC-010 (принять, вариант A)
- Комментарий: реализация соответствует design.md и ADR-001..004; NB-01 (сообщение 400 при
  нечисловом параметре) и NB-02 (компоновка смены состояния) — не блокируют, решение в DEC-010.
  Далее — TESTING (round-01).

## 2026-12-03T12:50:00Z — 03-testing round-01
- Роль: tester
- Статус: DONE, вердикт: PASS
- Файлы: 03-testing/round-01/{test-plan,test-report,defects,questions-to-manager}.md, step.json;
  process-model/src/test/java/.../TaskListIT.java (новый, 12 тестов)
- Вопросы: Q-TEST-01/Q-TEST-02 (не блокируют) → DEC-011 (принять, вариант A)
- Комментарий: AC-01..AC-05 — 5/5 подтверждены; `./mvnw -B verify` BUILD SUCCESS (TaskApiIT 21,
  TaskListIT 12, PersistenceIT 1, GatewayWebIT 2). Дефектов нет (blocker/major/minor = 0).
  Далее — DELIVERY (сдача пользователю).




