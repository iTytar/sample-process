# Тест-план: TASK-008 — 03-testing, round-02 (DELIVERY_REWORK, DEC-008)

- Роль: tester
- Раунд: 02
- Причина цикла: `DELIVERY_REWORK` (замечание пользователя на сдаче, DEC-008) —
  повторное тестирование после доработки.
- Входы: `00-intake/requirements.md` (AC-01..07, NFR-01..06, FR-01..07),
  `00-intake/decisions.md` (DEC-008, DEC-005), `01-architecture/design.md` (§4, §5, §7, §11),
  `01-architecture/review.md` (round-01 APPROVED + round-02 APPROVED),
  `02-development/round-02/changes.md`, `02-frontend/round-02/changes.md`,
  `03-testing/round-01/test-report.md` (PASS 7/7, база round-01).
- Цель: подтвердить, что доработка DEC-008 (`launchable` в контракте DTO задачи)
  корректно реализована и **не вызвала регресса** подтверждённых в round-01 AC-01..07.

## Объект проверки (DEC-008)

Признак `launchable: boolean` в контракте `process-model` DTO задачи:
- вычисляется в `process-model` из `process-model.task.initial-state` (DEC-005);
- новая задача (`initial-state=СОЗДАНА`) → `launchable=true`;
- задача с текущим состоянием `!= initial-state` → `launchable=false`;
- в списке `GET /api/v1/tasks` поле присутствует и корректно по каждой строке;
- `launchable` **не** участвует во входе `POST /api/v1/tasks` (асимметрия, ожидаемо);
- UI показывает иконку «Запуск» по `task.launchable` (литерал `'СОЗДАНА'` из
  исполняемого кода удалён, DEC-008).

## Покрытие

| Проверка | Тест / проверка | Тип | Что проверяем |
|---|---|---|---|
| CAST-01 | `TaskApiIT.createTaskReturnsLaunchableTrueForInitialState` | IT (model, HTTP) | POST /tasks → 201, `launchable=true` (новая задача в начальном состоянии) |
| CAST-02 | `TaskApiIT.createTaskIgnoresLaunchableFromBody` | IT (model, HTTP) | Асимметрия DEC-008: POST с `launchable=false` в теле → 201, но `launchable=true` (поле на вход не участвует) |
| CAST-03 | `TaskApiIT.launchableReflectsCurrentStateAmongCreateGetAndStateChange` | IT (model, HTTP) | `launchable` по текущему состоянию: СОЗДАНА → true, В РАБОТЕ → false, возврат в СОЗДАНА → true |
| CAST-04 | `TaskListIT.listEntriesCarryLaunchableByCurrentState` + `listWithoutParamsReturnsDefaultPageOfTaskEntries` (проверка `hasNonNull("launchable")`) | IT (model, HTTP) | В списке `GET /api/v1/tasks` поле `launchable` присутствует у каждой записи и корректно по текущему состоянию |
| CAST-05 | `TaskEventConsumerIT.consumerAppliesProcessEventsUpToCompletedState` (round-01, без правок) | IT (model, e2e Kafka) | AC-04 не сломан доработкой: статус из события движка по-прежнему работает |
| CAST-06 | `ProcessStartWithTaskIdIT.*`, `ProcessLifecycleEventsIT` (round-01, без правок) | IT (engine) | AC-03/AC-06 не сломаны: запуск с `{taskId}` → 202 + businessKey = id задачи; без тела → 202 (обратная совместимость) |
| CAST-07 | `./mvnw -B verify` (корень) | Сборка | NFR-01/AC-06: BUILD SUCCESS; существующие IT (model/engine/gateway) без регресса |
| AC-01 | `LaunchControl.tsx` (`launchable ? ▶ : null`), `TaskListView` (`launchable={entry.task.launchable}`), `npm run build`/`tsc` | UI контракт + сборка | Иконка «Запуск» показывается строго по `task.launchable`; литерал `'СОЗДАНА'` из исполняемого кода удалён |

## Критерии приёмки — подтверждение в round-02

| AC | Статус (ожидаемо) | Чем подтверждается |
|---|---|---|
| AC-01 | ✅ | Источник признака теперь из модели (`task.launchable`), а не из литерала; иконка — по `launchable` |
| AC-03 | ✅ | `ProcessStartWithTaskIdIT` (round-01) без регресса: 202 + businessKey/переменная = id задачи |
| AC-04 | ✅ | `TaskEventConsumerIT` (round-01) без регресса: статус из события, `PROCESS_COMPLETED` → финал |
| AC-05 | ✅ | `StateChangeControl` не вернулся; разделы/пагинация/создание без регресса (round-01) |
| AC-06 | ✅ | `./mvnw -B verify` — BUILD SUCCESS; существующие IT без регресса; контракт `start` обратно совместим |

## Нефункциональные проверки (релевантные round-02)

| NFR | Проверка |
|---|---|
| NFR-01/AC-06 | `./mvnw -B verify` (корень) — BUILD SUCCESS (включая фронтенд-сборку process-ui) |
| NFR-05 | Контракт задач обратно совместим: `launchable` — **добавленное** поле (additive), существующие поля (`id/name/urgency/assignee/createdAt`) не изменены; `sourceEventId` по-прежнему не выводится; `PUT /tasks/{id}/state` сохранён; `start` без тела → 202 |

## Планируемые правки зоны тестировщика (только `*IT.java`)

- `process-model/.../TaskApiIT` — **дополнено** тремя IT на `launchable`
  (CAST-01/02/03) и хелпером `getTask`.
- `process-model/.../TaskListIT` — **дополнено** проверкой `launchable` в цикле
  строк (CAST-04) и отдельным IT `listEntriesCarryLaunchableByCurrentState`.

> Зона: только `*IT.java` (тестировщик). main-код, unit-тесты, `pom.xml`
> не правились. `ProcessLifecycleEventsIT`, `ProcessStartWithTaskIdIT`,
> `TaskEventConsumerIT` (round-01) — **не изменялись** (без необходимости).

## Ограничения (наследуются из round-01)

- Сквозной жизненный цикл AC-04 подтверждается зеркальным CloudEvents-контрактом
  на стороне `process-model` (движок и модель — отдельные приложения);
  движковый контракт подтверждается отдельно.
- Live-e2e через `process-gateway` автоматизированно не запускается — маршрут
  gateway без изменений (см. Q-TEST-01 round-01, не блокирует).
