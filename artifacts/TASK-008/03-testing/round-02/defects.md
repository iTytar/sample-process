# Дефекты: TASK-008 — 03-testing, round-02 (DELIVERY_REWORK, DEC-008)

## Дефекты

### DEF-001
- Severity: **blocker**
- Критерий: NFR-05 (контракт задач не регрессирует), AC-05 (создание задач в UI без
  регресса, разделы списка), AC-06 (существующие IT не регрессируют / контракт
  обратно совместим)
- Раунд обнаружения: round-02
- Ожидаемо: `POST /api/v1/tasks` с телом `{ name, urgency, assignee }` (без поля
  `launchable`) → **201**, задача создаётся; поле `launchable` — выводимое
  (асимметрия вход/выход, DEC-008, design §7.2) и **не участвует** во входе, поэтому
  его отсутствие в теле не должно влиять на ответ (как отсутствие `id`/`createdAt`).
- Фактически: `POST /api/v1/tasks` без `launchable` → **400** `Нечитаемое тело
  запроса: JSON parse error: Cannot map 'null' into type 'boolean'`. Причина — в
  round-02 в record DTO `Task` добавлен **примитивный** `boolean launchable`
  (процесс-model, `01-architecture/review.md` round-02 §1.1). Jackson 3 отображает
  отсутствующее поле в `null`, а примитивный `boolean` не принимает `null`
  (`DeserializationFeature.FAIL_ON_NULL_FOR_PRIMITIVES` включён по умолчанию) →
  de-serialization-ошибка → 400. Любой клиент/UI, создающий задачу, получает 400.
- Шаги воспроизведения:
  1. Открыть `process-model` (порт 8081) / поднять тестовый контекст.
  2. `POST /api/v1/tasks` с телом `{"name":"Тест","urgency":"LOW","assignee":null}`
     (стандартное тело без `launchable`).
  3. Наблюдать HTTP **400** вместо ожидаемого **201**.
- Доказательство:

  ```
  $ ./mvnw -B -pl process-model test -Dtest=TaskApiIT#createTaskReturns201WithLocationAndSystemFields
  ...
  WARN ... GlobalExceptionHandler : Нечитаемое тело запроса: JSON parse error:
      Cannot map `null` into type `boolean`
      (set `DeserializationFeature.FAIL_ON_NULL_FOR_PRIMITIVES` to 'false' to allow)
  AssertionFailedError: expected: 201 but was: 400
  ```

  Полный прогон: `./mvnw -B verify` (корень) → `BUILD FAILURE`; process-model IT:
  `Tests run: 41, Failures: 25` (TaskApiIT 15/24, TaskListIT 6/13, TaskEventConsumerIT 3/3,
  PersistenceIT 1/1). Затронуты **все** IT, создающие задачу без `launchable`
  (в т.ч. круг-01 `createTaskReturns201WithLocationAndSystemFields`,
  `currentStateIsLastHistoryRecord`, `TaskEventConsumerIT.consumerAppliesProcessEventsUpToCompletedState`).
- Статус: **open**
- Рекомендация разработчику (не исправляется тестировщиком — зона main-кода):
  исключить влияние `launchable` на вход, один из вариантов:
  - A) сделать `launchable` **boxed** `Boolean` (`Boolean launchable`) — отсутствующее
     значение → `null`, «примитивную» гонку снимает (рекомендуется, минимальная
     правка; на выхооде сервис всегда заполняет значение);
  - B) включить `DeserializationFeature.FAIL_ON_NULL_FOR_PRIMITIVES=false` в
     конфигурацию ObjectMapper приложения;
  - C) не включать `launchable` в DTO входа (`POST`), разделив входной/выходной DTO
     (сложнее, противоречит ADR-008 о едином DTO).
  После исправления — новый раунд разработки (round) → повторное тестирование
  (round-02+1): все `*IT.java` (в т.ч. добавленные на `launchable`) должны стать зелёными.

## Примечания

- Минорные наблюдения архитектора round-02 (`01-architecture/review.md` §3.3) —
  **не дефекты** и не влияют на приёмку:
  1. `LaunchControl.tsx:8` — `'СОЗДАНА'` остаётся только в doc-комментарии.
  2. `tasksApi.ts:34` — `changeState` не вызывается (мёртвый код API-обёртки,
     сохранён для обратной совместимости NFR-05).
- Наблюдение окружения (не дефект реализации): шумная `KafkaStorageException`
  при teardown `@EmbeddedKafka` (снапшот метаданных при гонке закрытия встроенного
  брокера). На результат не влияет.
- `process-engine` IT в данном прогоне **не запускались** (reactor fail-fast —
  `process-model` завершился `FAILURE` до `process-engine`). Они были зелёные в
  round-01 и не затронуты доработкой DEC-008 (движок и gateway в round-02 не
  изменялись); будут перепроверены в следующем раунде после исправления DEF-001.
