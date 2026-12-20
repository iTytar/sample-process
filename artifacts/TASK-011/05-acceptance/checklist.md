# Acceptance Checklist: TASK-011

| # | Критерий | Статус | Основание |
|---|---|---|---|
| 1 | Все AC-01..06 закрыты и подтверждены | ✅ | `03-testing/round-02/test-report.md`: PASS (ProcessTaskAttributesIT 7/7; таблица AC); unit frontend 16/16 |
| 2 | `01-architecture/approval.md` = APPROVED_BY_USER | ✅ | approval.md (итерация 1/3), DEC-006 |
| 3 | `01-architecture/review.md` = APPROVED | ✅ | review.md round-01 (APPROVED); round-02/review.md (APPROVED, DEC-008) |
| 4 | `test-report.md` = PASS | ✅ | `03-testing/round-02/test-report.md` — PASS без исключений (round-01 — PASS с исключением, заменён) |
| 5 | Нет открытых blocker/major дефектов | ✅ | `03-testing/round-02/defects.md`: DEF-001 (major) CLOSED, DEF-002 (minor) CLOSED; новых нет |
| 6 | Сборка зелёная: `./mvnw -B verify` | ✅ | BUILD SUCCESS, 3/3 полных прогона (process-engine 93 unit + 38 IT; process-model 80 unit + 60 IT; process-ui npm ci+build; process-gateway) |
| 7 | Задача сдана пользователю: `delivery-report.md` = ACCEPTED_BY_USER | ✅ | `04-delivery/round-01/delivery-report.md`, DEC-009 |
| 8 | Очистка окружения подтверждена | ✅ | delivery-report.md §«Очистка окружения»: новых ресурсов нет, временные файлы удалены, предзапущенный Docker-стенд не тронут |
| 9 | Артефакты всех шагов сохранены и закоммичены | ✅ | git: коммиты по шагам TASK-011 (intake → delivery); прошлые раунды не перезаписаны |

## Известные ограничения (не блокируют)

- Бандл dist +≈0,97 MB (R2 учтён в design).
- Новые npm-пакеты — только с публичного реестра (DEC-003, ограничение зеркала DEC-010 TASK-009).
- Коммиты TASK-011 включают ранее незакоммиченную работу TASK-009/010 (frontend-зона `9cddfed`; IT TASK-010 в `53ca4c5`) — зафиксировано в history.md.
- Накопление старых бандлов в `target/classes/static` (D-4, поведение с TASK-004).
- Рекомендация: формализовать `ensureHistoryTtl` в конвейер ревизией design/ADR-005 (D-1, non-blocking).
