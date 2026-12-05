# Тест-план: TASK-008 — 03-testing, round-03 (REWORK, DEF-001)

- Роль: tester
- Раунд: 03
- Причина цикла: `REWORK` — повторное тестирование после устранения blocker
  `DEF-001` (round-02) по решению менеджера **DEC-009** (boxed `Boolean launchable`
  в record DTO `Task`).
- Входы: `00-intake/requirements.md` (AC-01..07, NFR-01..06), `00-intake/decisions.md`
  (DEC-009, DEC-008, DEC-005), `01-architecture/design.md` (§4, §5, §7, §11),
  `01-architecture/review.md` (round-01 APPROVED + round-02 APPROVED),
  `02-development/round-03/changes.md` (fix DEF-001, unit `dtoAcceptsNullLaunchable`),
  `03-testing/round-02/test-report.md` (FAIL — DEF-001), `03-testing/round-02/defects.md`.
- База round-01 (PASS 7/7) и round-02 (FAIL — единственный blocker DEF-001).
- Цель: подтвердить, что `DEF-001` закрыт, что признак `launchable` в контракте
  работает корректно (создание/чтение/список), и что доработка **не сломала**
  опорные сценарии AC-03 (запуск с `taskId`) и AC-04 (статус из события движка).
- Зона: только `*IT.java`, `src/test/resources/it/**`, `artifacts/TASK-008/03-testing/**`.
  main-код, unit-тесты, `pom.xml` — НЕ правились (зоны разработчика/архитектора).

## Объект проверки (исправление DEF-001, DEC-009)

| Было (round-02, баг) | Стало (fix, DEC-009) |
|---|---|
| record DTO `Task`: примитивный `boolean launchable` → `POST /api/v1/tasks` без поля `launchable` → 400 `Cannot map 'null' into type 'boolean'` (Jackson 3, `FAIL_ON_NULL_FOR_PRIMITIVES`) | record DTO `Task`: boxed `Boolean launchable` → отсутствующее поле в теле → `null`, Jackson 3 не падает; `null` не переносится в сущность (`fromDto` поле игнорирует), в ответе — `true`/`false` |

Ожидаемый контракт после исправления:
- `POST /api/v1/tasks` без поля `launchable` → **201** (не 400), задача создаётся;
- `POST /api/v1/tasks` с произвольными/лишними полями (в т.ч. `launchable`) — ок, `201`,
  поле на входе не участвует (асимметрия DEC-008, design §7.2);
- в ответе `GET/POST` поле `launchable` присутствует (`true` для начального состояния,
  `false` для иного);
- в списке `GET /api/v1/tasks` поле `launchable` присутствует у каждой строки и
  корректно по текущему состоянию.

## Покрытие

| Проверка | Тест / проверка | Тип | Что проверяем |
|---|---|---|---|
| R-01 (DEF-001) | `TaskApiIT.createTaskReturns201WithLocationAndSystemFields` (стандартное тело, без `launchable`) | IT (model, HTTP) | Регресс DEF-001 закрыт: `POST /api/v1/tasks` без `launchable` → **201** (ранее 400) |
| R-02 (DEF-001) | `TaskApiIT.createTaskReturnsLaunchableTrueForInitialState` | IT (model, HTTP) | POST без `launchable` → 201, `launchable=true` (новая задача в начальном состоянии) |
| R-03 | `TaskApiIT.createTaskIgnoresLaunchableFromBody` | IT (model, HTTP) | POST с `launchable:false` в теле → 201, `launchable=true` (асимметрия DEC-008: поле на вход не участвует) |
| R-04 | `TaskApiIT.launchableReflectsCurrentStateAmongCreateGetAndStateChange` | IT (model, HTTP) | `launchable` по текущему состоянию: СОЗДАНА → true, В РАБОТЕ → false, возврат в СОЗДАНА → true |
| R-05 (список) | `TaskListIT.listEntriesCarryLaunchableByCurrentState` | IT (model, HTTP) | В списке `launchable` присутствует и корректен по текущему состоянию (СОЗДАНА → true, иное → false) |
| R-06 (список) | `TaskListIT.listWithoutParamsReturnsDefaultPageOfTaskEntries` (проверка `hasNonNull("launchable")` в цикле) | IT (model, HTTP) | Каждая строка списка несёт поле `launchable` (контракт DEC-008) |
| R-07 (AC-03) | `ProcessStartWithTaskIdIT.*`, `ProcessLifecycleEventsIT` (round-01, без правок) | IT (engine) | Запуск с `{taskId}` → 202 + businessKey/переменная = id задачи; без тела → 202 (обратная совместимость). **Не сломаны** доработкой DEF-001 |
| R-08 (AC-04) | `TaskEventConsumerIT.consumerAppliesProcessEventsUpToCompletedState` (round-01, без правок) | IT (model, e2e Kafka) | Статус из события движка, финал из `PROCESS_COMPLETED`, корреляция, дедупликация. **Не сломаны** доработкой DEF-001 |
| R-09 (AC-06/NFR-01) | `./mvnw -B verify` (корень) | Сборка | BUILD SUCCESS; существующие IT (model/engine/gateway) без регресса; фронтенд-сборка process-ui в составе verify |

## Критерии приёмки — подтверждение в round-03

| AC | Статус (ожидаемо) | Чем подтверждается |
|---|---|---|
| AC-01 | ✅ | Источник признака — `task.launchable`; R-02/R-04/R-05 подтверждают корректный `launchable` от backend (ранее в round-02 блокировалось DEF-001); UI-контракт `LaunchControl` (иконка по `launchable`) от round-01/02 |
| AC-02 | ✅ (контракт) | `LaunchProcessModal` + `listProcesses()` — UI-контракт, не изменён; `npm run build` (process-ui SUCCESS) |
| AC-03 | ✅ | `ProcessStartWithTaskIdIT` (3/3) + `ProcessLifecycleEventsIT` (1/1) — R-07 |
| AC-04 | ✅ | `TaskEventConsumerIT` (3/3, `@EmbeddedKafka`) — R-08 |
| AC-05 | ✅ | Создание задачи без регресса (R-01: POST → 201); `launchable` — добавочное поле (additive), существующие поля не изменены; `StateChangeControl` не вернулся; разделы/пагинация без регресса |
| AC-06 | ✅ | `./mvnw -B verify` — BUILD SUCCESS (R-09); существующие IT без регресса; контракт `start` обратно совместим |
| AC-07 | ✅ (контракт) | `LaunchProcessModal` (пустой выбор/нет процессов/`ApiError.message`, модал не закрывается) — UI-контракт, не изменён; `npm run build` |

## Нефункциональные проверки (релевантные round-03)

| NFR | Проверка |
|---|---|
| NFR-01/AC-06 | `./mvnw -B verify` (корень) — BUILD SUCCESS (включая фронтенд-сборку process-ui) |
| NFR-04 | Секреты/реальные данные не вводились; тестовые данные — сгенерированные; локальный H2 во временном каталоге |
| NFR-05 | Контракт задач обратно совместим: `launchable` — **добавленное** поле (additive), существующие поля не изменены; отсутствие `launchable` на входе → 201 (не 400) — DEF-001 закрыт; `PUT /tasks/{id}/state` сохранён; `start` без тела → 202 |

## Критерий PASS

Вердикт **PASS** возможен только при одновременном:
- `./mvnw -B verify` → BUILD SUCCESS (R-09);
- все проверки R-01..R-08 зелёные;
- DEF-001 — подтверждён как `verified/closed`;
- нет открытых `blocker`/`major` дефектов.

(Используется в уже перепроверенных сценариях round-01/02 — без новых правок
`*IT.java`; все IT не изменяются, только подтверждаются.)

## Ограничения (наследуются из round-01/02)

- Сквозной жизненный цикл AC-04 подтверждается зеркальным CloudEvents-контрактом на
  стороне `process-model` (движок и модель — отдельные приложения); движковый
  контракт подтверждается отдельно.
- Live-e2e через `process-gateway` автоматизированно не запускается — маршрут gateway
  без изменений (см. Q-TEST-01 round-01, не блокирует).
