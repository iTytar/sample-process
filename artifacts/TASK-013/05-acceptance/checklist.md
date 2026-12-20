# Acceptance Checklist: TASK-013

| # | Критерий | Статус | Основание |
|---|---|---|---|
| 1 | Все AC закрыты и подтверждены (AC-01..06 рев. 5, вкл. DEC-009/DEC-010/DEC-011) | ✅ | `03-testing/round-03/test-report.md`: PASS, AC 6/6; `AllTaskTypesWaitStateIT` 5/5; DEC-009 (18/18), DEC-010 (5/5) round-02; ручной сценарий (ключевой: plain-task → каждый шаг ждёт клик → «ЗАВЕРШЕНО») |
| 2 | `01-architecture/approval.md` = APPROVED_BY_USER | ✅ | approval.md (итерация 3/3), DEC-007; последующие доработки — по прямому указанию пользователя (DEC-009/DEC-011), design синхронизирован (рев. 4/5) |
| 3 | `review.md` = APPROVED (финальный) | ✅ | `01-architecture/round-03/review.md` (APPROVED, round-02/01 — APPROVED) |
| 4 | `test-report.md` = PASS (финальный) | ✅ | `03-testing/round-03/test-report.md` — PASS (round-01/02 — PASS) |
| 5 | Нет открытых blocker/major дефектов | ✅ | DEF-001 (minor) — остаточный риск, принят (DEC-012); blocker/major — 0 |
| 6 | Сборка зелёная: `./mvnw -B verify` | ✅ | BUILD SUCCESS (02:54): process-engine 153u+66i, process-model 147u+91i, process-gateway, process-ui (npm ci + build); `npx tsc --noEmit` 0 |
| 7 | Задача сдана: `delivery-report.md` = ACCEPTED_BY_USER | ✅ | `04-delivery/round-03/delivery-report.md`, DEC-013 |
| 8 | Очистка окружения подтверждена | ✅ | delivery-report round-03 §«Очистка»: compose down (0 process-контейнеров/сетей), /tmp/opencode удалён, образы — артефакты сборки; стенд до задачи был остановлен — состояние сохранено |
| 9 | Артефакты всех шагов/раундов сохранены и закоммичены | ✅ | git: коммиты по шагам TASK-013 (intake → rev. 5 → round-01/02/03 → delivery → acceptance) |
| 10 | Зоны/зависимости: 0 новых зависимостей (pom/package.json), process-gateway — 0; process-engine в scope с round-02/03 по согласованным DEC-010/DEC-011 (rev. 4/5 + ADR-007/008) | ✅ | T-08 round-01/02/03 (git-diff), review.md |

## Известные ограничения (не блокируют)

- R18: определениям, загруженным до round-03, — повторный редеплой через UI (нормализация на границе деплоя).
- R17: `receiveTask` — «ждёт клик» (message-инфраструктуры нет).
- DEF-001 (minor, DEC-012): `<documentation>` без id → доп. версия при редеплое; обход — явный id.
- DEC-008: гонка start/associate (предсуществующая) — идемпотентный associate в отдельную задачу.
- Коммиты TASK-013 включают ранее незакоммиченные изменения прошлых задач в затронутых файлах (git-механика, зафиксировано в self-check/changes).
