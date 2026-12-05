# Дефекты: TASK-008 — 03-testing, round-03 (REWORK, DEF-001)

## Дефекты

### DEF-001 — закрыт (verified/closed)

- Severity: blocker
- Критерий: NFR-05 (контракт задач не регрессирует), AC-05 (создание задач в UI без
  регресса, разделы списка), AC-06 (существующие IT не регрессируют / контракт
  обратно совместим)
- Раунд обнаружения: round-02
- Ожидаемо: `POST /api/v1/tasks` с телом `{ name, urgency, assignee }` (без поля
  `launchable`) → **201**, задача создаётся; поле `launchable` — выводимое
  (асимметрия вход/выход, DEC-008, design §7.2) и **не участвует** во входе, поэтому
  его отсутствие в теле не должно влиять на ответ.
- Фактически (исправлено): в round-03, после применения **DEC-009**, в record DTO
  `Task` компонент `launchable` изменён на boxed `Boolean`. `POST /api/v1/tasks` без
  поля `launchable` → **201**; в ответе `launchable=true`; с произвольными полями
  (`launchable:false`) → также 201. Jackson 3 более не падает на `null → boolean`.
- Исправление (разработчик, DEC-009): `process-model/.../dto/Task.java` —
  `boolean launchable` → `Boolean launchable`; добавлен unit `dtoAcceptsNullLaunchable`.
- Шаги воспроизведения (все — зелёные в round-03):
  1. `POST /api/v1/tasks` с телом `{"name":"Тест","urgency":"LOW","assignee":null}`
     (без `launchable`) → **201** (в round-02 было 400).
  2. `GET /api/v1/tasks/{id}` → `launchable` присутствует (`true` для начального
     состояния).
  3. `GET /api/v1/tasks` → у каждой строки `launchable` присутствует и корректен по
     текущему состоянию.
- Доказательство:

  ```
  $ ./mvnw -B verify                                # BUILD SUCCESS, EXIT=0
  $ ./mvnw -B -pl process-model test \
      -Dtest='TaskApiIT#createTaskReturns201WithLocationAndSystemFields+...'
  Tests run: 4, Failures: 0, Errors: 0, Skipped: 0  → BUILD SUCCESS
  ```

  В логе round-03 (`/tmp/opencode/task008-r03-verify.log`): **0** вхождений
  `Cannot map 'null' into type 'boolean'`, **0** вхождений `expected: 201 but was: 400`.
  (В round-02: `Tests run: 41, Failures: 25` по model-IT.)
- Статус: **verified / closed** — подтверждён повторным прогоном (round-03) всех
  затронутых IT (R-01..R-06) и полной сборкой `./mvnw -B verify` (BUILD SUCCESS).

## Новых дефектов

Новых дефектов **нет**. Доработка DEF-001 (DEC-009) не выявила регресса в
опорных сценариях:
- AC-03 (запуск с `taskId`) — `ProcessStartWithTaskIdIT` 3/3, `ProcessLifecycleEventsIT` 1/1;
- AC-04 (статус из события) — `TaskEventConsumerIT` 3/3;
- список задач — `TaskListIT` 13/13.

## Примечания

- Минорные наблюдения архитектора round-02 (`01-architecture/review.md` §3.3) —
  **не дефекты**, не влияют на приёмку:
  1. `LaunchControl.tsx:8` — `'СОЗДАНА'` остаётся только в doc-комментарии.
  2. `tasksApi.ts:34` — `changeState` не вызывается (мёртвый код API-обёртки,
     сохранён для обратной совместимости NFR-05).
  3. `ProcessService.java` javadoc — устаревшая ссылка (round-01 §3), косметика.
- Наблюдение окружения (не дефект реализации): шумная `KafkaStorageException` при
  teardown `@EmbeddedKafka` (гонка закрытия встроенного брокера). На результат
  не влияет.
