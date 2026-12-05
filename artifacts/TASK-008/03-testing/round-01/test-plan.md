# Тест-план: TASK-008 — 03-testing, round-01

- Роль: tester
- Раунд: 01
- Входы: `00-intake/requirements.md` (AC-01..07, NFR-01..06),
  `00-intake/decisions.md` (DEC-001..007),
  `01-architecture/design.md` (§4, §5, §7, §8.2, §9, §11), `tasks.md` (IT-зона),
  `01-architecture/review.md` (APPROVED; Q-DEV-01 — плановый хэндофф 4→5, DEC-006),
  `02-development/round-01/{changes,self-check}.md`,
  `02-frontend/round-01/{changes,self-check}.md`.
- Цель: подтвердить AC-01..07; обновить контракт IT движка 4→5 (плановый хэндофф,
  `tasks.md` T-04 / `DEC-006`); end-to-end сценарий AC-04 с embedded Kafka.

## Покрытие

| AC | Тест / проверка | Тип | Что проверяем |
|---|---|---|---|
| AC-01 | `LaunchControl.tsx` (`TASK_STATE_CREATED='СОЗДАНА'` → ▶, иначе текст) + `npm run build`/`tsc` | UI контракт + сборка | Иконка «Запуск» только для «СОЗДАНА»; для прочих — только текст |
| AC-02 | `App.tsx:133-141`, `LaunchProcessModal.tsx` (модал + `listProcesses()`) + `npm run build` | UI контракт + сборка | Клик по иконке → модал выбора процесса (список загруженных в Camunda) |
| AC-03 | `ProcessStartWithTaskIdIT.startWithTaskIdSendsBusinessKeyEqualToTaskIdInAllEvents` (движок, `@EmbeddedKafka`); `ProcessLifecycleEventsIT`; UI `processesApi.startProcess` (тело `{taskId}`, 202 → `refreshCurrent()`) | IT (движок) + UI контракт | Запуск с телом `{taskId}` → 202; businessKey/переменная = id задачи во всех событиях; актуально для UI — 202 → обновление списка |
| AC-04 | `TaskEventConsumerIT.consumerAppliesProcessEventsUpToCompletedState` (model, `@EmbeddedKafka` end-to-end) | IT (model, e2e Kafka) | Статус задачи из события движка; финальное состояние из `PROCESS_COMPLETED`; корреляция по businessKey; дедупликация по sourceEventId; маппинг событие→состояние |
| AC-05 | UI-разбор (`StateChangeControl` удалён, `<LaunchControl>` в строке) + `npm run build`; существующие `TaskApiIT` (PUT /state сохраняется, NFR-05) | UI контракт + сборка + IT регресс | Ручная смена статуса отсутствует; список (создание/пагинация/разделы) без регресса |
| AC-06 | `./mvnw -B verify` (корень, BUILD SUCCESS); `ProcessStartWithTaskIdIT.startWithoutBodyReturns202Legacy`; существующие IT без регресса | Сборка + IT | BUILD SUCCESS; контракт `start` обратно совместим (без тела → 202); существующие IT не регрессируют |
| AC-07 | UI-разбор `LaunchProcessModal` (пустой выбор / нет процессов / `ApiError.message`, модал не закрывается) + `npm run build` | UI контракт + сборка | Ошибки запуска отображаются пользователю |

## Нефункциональные проверки

| NFR | Проверка |
|---|---|
| NFR-01 | `./mvnw -B verify` (BUILD SUCCESS) + `npm run build` (из `process-ui/frontend`) |
| NFR-02 | git diff: new deps только `process-model` pom (`spring-boot-starter-kafka`, `spring-kafka-test`); `package.json` без новых зависимостей |
| NFR-05 | `sourceEventId` не в DTO (`TaskEventConsumerIT` проверяет отсутствие поля в `/state` и `/history`); стартовый контракт без тела → 202; `PUT /tasks/{id}/state` сохранён |

## Планируемые IT (зона тестировщика)

- `process-engine/.../it/ProcessLifecycleEventsIT` — **обновление** 4→5 событий
  (`STARTED → TASK_CREATED → TASK_COMPLETED → COMPLETED → PROCESS_COMPLETED`),
  проверка `data.businessKey` и нового события (плановый хэндофф, DEC-006).
- `process-engine/.../it/ProcessStartWithTaskIdIT` — **новый**: старт с `{taskId}` →
  202 + businessKey=id задачи во всех событиях; без тела → 202; невалидный taskId → 400.
- `process-model/.../TaskEventConsumerIT` — **новый** (end-to-end AC-04, `@EmbeddedKafka`):
  жизненный цикл до `PROCESS_COMPLETED`, дедупликация, корреляция, маппинг,
  отсутствие `sourceEventId` в DTO.

## Ограничения теста

- Сквозной жизненный цикл AC-04 проверяется в `process-model` самостоятельной
  публикацией зеркального CloudEvents-контракта движка — два модуля являются
  отдельными Spring Boot-приложениями, совместный ин-процессный запуск невозможен.
  Движковый контракт событий подтверждён отдельно (`ProcessLifecycleEventsIT`,
  `ProcessStartWithTaskIdIT`).
- Gateway автоматизированного e2e для запуска (AC-03 через `/api/v1/processes/**`)
  требует поднятия всего стека (gateway + engine + model + Kafka). Маршрут gateway
  не изменён (дизайн §3.4, TASK-007); см. Q-TEST-01 (не блокирует).
