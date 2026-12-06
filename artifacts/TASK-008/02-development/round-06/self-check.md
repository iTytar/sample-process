# Self-check: TASK-008 — 02-development, round-06 (ревизия 3)

## Команды и результат

| Команда | Результат |
|---|---|
| `./mvnw -B -pl process-engine,process-model -am test` (до изменений, базовая линия) | BUILD SUCCESS (process-model 75, process-engine 51 unit-тестов) |
| `./mvnw -B -pl process-engine,process-model -am test` (после изменений) | **BUILD SUCCESS** — process-model **69**, process-engine **51** |
| `./mvnw -B -pl process-engine,process-model -am verify` | **BUILD FAILURE** (только IT тестировщика; unit-тесты зелёные) |
| `./mvnw -B -pl process-engine verify` | **BUILD FAILURE** (IT движка; unit-тесты зелёные) |

## Результат unit-тестов (после изменений)

- **process-model**: 69 unit-тестов, 0 failures, 0 errors.
- **process-engine**: 51 unit-тестов, 0 failures, 0 errors.
- Покрытие новых/изменённых точек:
  - `TaskEventService.applyProcessEvent` — источник `taskStatus`, fallback `! <key>`,
    `PROCESS_COMPLETED` → «ЗАВЕРШЕНО»; резервная запись `processInstanceId`; дедупликация; seq; 404.
  - `TaskService.associateProcess` — НЕ добавляет запись «НЕ ОПРЕДЕЛЕНО»; 200/404/409; `launchable=false`.
  - `TaskEventConsumer` — чтение/передача `taskStatus`+`taskDefinitionKey`; корреляция businessKey/processInstanceId; DEBUG-лог.
  - `TaskProperties` — удалены `eventStateMapping`/`undefinedState` (остался `initialState`).
  - process-engine — слушатели node/task/process несут `taskStatus`; `CloudEventTest`/`KafkaTaskEventPublisherTest` сериализация `taskStatus`; `SampleAutoCompleteDelegate` (бин создаётся, контекст поднимается).

## Наблюдения по `verify` (только IT тестировщика, зоны не трогал)

**contract-изменения ревизии 3, требующие обновления `*IT.java` (зона тестировщика):**

1. **Число событий демо 5 → 3** (DEC-016): `STARTED → TASK_CREATED → TASK_COMPLETED →
   COMPLETED → PROCESS_COMPLETED` (5) становится `STARTED → COMPLETED → PROCESS_COMPLETED`
   (3). `TASK_*` для serviceTask не публикуются.
2. **Источник состояния** (DEC-012/014): в `TaskEventConsumerIT` события публикуются через
   `new TaskEventPayload(...)` из 6 аргументов → `taskStatus=null` → состояние задачи
   `! sampleTask` (а не `STARTED`/`PROCESS_COMPLETED`). Нужно передавать `taskStatus`
   (напр. «На согласовании») и ожидать его как состояние.
3. **associateProcess** (AC-09 переопределён, DEC-012/015): `TaskProcessLinkIT` ожидал
   запись «НЕ ОПРЕДЕЛЕНО»; теперь состояние до первого события остаётся «СОЗДАНА».

Фактические падения (`verify`):
- **process-model** `TaskEventConsumerIT` (5 тестов): `! sampleTask` вместо `STARTED`/
  `PROCESS_COMPLETED`; `consumerUsesReserveCorrelation...` — mismatch по состоянию.
- **process-model** `TaskProcessLinkIT.associateProcessWritesProcessFieldsAndMakesTaskNonLaunchable`.
- **process-engine** `ProcessLifecycleEventsIT`, `ProcessStartWithTaskIdIT` (2),
  `ProcessesApiIT.startProcessNotRegressed`, `ProcessStartApiIT.startSampleProcessReturns202...`

Причина падений движка (помимо 5→3): **Groovy-движок отсутствует** — процесс не доходит
до завершения, потому что `scriptTask setTaskStatus` бросает
`Can't find scripting engine for 'groovy': scriptEngine is null`. Это **блокер ревизии 3**:
демо-процесс не выполняется в live/IT, т.к. нужна зависимость Groovy (JSR-223) в
`process-engine/pom.xml` — **вне моей зоны** в этом раунде. См. Q-DEV-01.

**Что НЕ трогал:** `*IT.java`, `src/test/resources/it/**`, `pom.xml`, `01-architecture/**`,
`03-testing/**`, `process-ui/**`, `process-gateway/**`.

## Известные ограничения

- Демо-процесс (авто-прогресс) не выполняется без Groovy-движка (зависимость в pom).
- `TaskEventService` сохраняет инжектируемый `TaskProperties` в конструкторе (использование
  после удаления `eventStateMapping`/`undefinedState` не требуется, но поле оставлено для
  минимального изменения public-конструктора — не является нарушением; можно удалить при
  ревизии).

## Заключение

- Unit-уровень: зелёный (BUILD SUCCESS на `-am test`).
- Полная сборка `verify`: НЕ зелёная — падения в IT тестировщика (ожидаемые, требуют
  обновления по ревизии 3) **и** блокер Groovy-движка (вне моей зоны). Вердикт раунда —
  **BLOCKED** (см. `questions-to-manager.md` Q-DEV-01), т.к. ядро ревизии 3 (работающий
  демо-процесс в live/IT) недостижимо без решения менеджера.
