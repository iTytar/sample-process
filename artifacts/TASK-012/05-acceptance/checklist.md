# Acceptance Checklist: TASK-012

| # | Критерий | Статус | Основание |
|---|---|---|---|
| 1 | Все AC-01..07 закрыты и подтверждены | ✅ | `03-testing/round-01/test-report.md`: PASS, AC 7/7 (5 новых IT: 17 тестов; обновлённые ①–⑧) |
| 2 | `01-architecture/approval.md` = APPROVED_BY_USER | ✅ | approval.md (итерация 2/3), DEC-009 |
| 3 | `01-architecture/review.md` = APPROVED | ✅ | review.md (APPROVED, T-01..T-06) |
| 4 | `test-report.md` = PASS | ✅ | `03-testing/round-01/test-report.md` — PASS |
| 5 | Нет открытых blocker/major дефектов | ✅ | `03-testing/round-01/defects.md`: DEF-001 (blocker) FIXED + verified; продуктивных нет; R1 — known recommendation (DEC-012, отдельная задача) |
| 6 | Сборка зелёная: `./mvnw -B verify` | ✅ | BUILD SUCCESS: process-engine 136 unit + 56 IT; process-model 80 unit + 60 IT; process-gateway; process-ui (npm ci + build); `npx tsc --noEmit` 0 ошибок |
| 7 | Задача сдана: `delivery-report.md` = ACCEPTED_BY_USER | ✅ | `04-delivery/round-01/delivery-report.md`, DEC-013 |
| 8 | Очистка окружения подтверждена | ✅ | delivery-report.md §«Очистка окружения»: Maven/npm-процессы завершены, /tmp/opencode удалён, Docker предзапущен — не ресурс задачи |
| 9 | Артефакты всех шагов сохранены и закоммичены | ✅ | git: коммиты по шагам TASK-012 (intake → delivery → acceptance) |
| 10 | Зоны/зависимости: process-model, process-gateway — 0 изменений; pom.xml — 0 новых зависимостей | ✅ | T-08 (git-diff), review.md |

## Известные ограничения (не блокируют)

- Демо `sampleProcess` не само-завершается (intended, DEC-008).
- `GET .../bpmn` — нормализованный XML (ADR-002).
- R1: race KIP-744/KIP-516 в kafka-clients 4.1.2 → апгрейд ≥4.2.x в отдельной задаче (DEC-012).
- Коммиты TASK-012 включают ранее незакоммиченные изменения прошлых задач в затронутых файлах (git-механика, зафиксировано).
