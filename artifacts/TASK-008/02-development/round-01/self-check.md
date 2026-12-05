# Self-check: TASK-008 — 02-development, round-01 (backend)

## Запущенные команды и результат

| Команда | Результат |
|---|---|
| `./mvnw -B -pl process-engine -am test` | BUILD SUCCESS, 51 unit-тест |
| `./mvnw -B -pl process-engine,process-model -am test` | **BUILD SUCCESS** (process-model + process-engine) |
| `./mvnw -B -pl process-engine,process-model -am verify` | **BUILD FAILURE — ровно 1 ошибка** (см. ниже, `ProcessLifecycleEventsIT`) |

### Детализация verify
- `process-model` (incl. failsafe IT) → **SUCCESS** (существующие `*IT.java` модели не регрессировали; Kafka-listener не сломал контекст существующих IT).
- `process-engine` → failsafe: **Tests run: 12, Failures: 1, Errors: 0**.
  - Единственный провал: `ProcessLifecycleEventsIT.startAndCompletePublishesFourHybridEventsInOrder:151` — «Expected size: 4 but was: 5».
  - Это **зона тестировщика** (`*IT.java`). По `tasks.md` T-04 контракт IT движка (TASK-003 §12.2, ожидал ровно 4 события) должен быть **обновлён до 5** тестировщиком. Разработчику править `*IT.java` ЗАПРЕЩЕНО (AGENTS.md, зоны записи). **НЕ дефект разработчика — плановый хэндофф тестировщику.**

Содержание фактически полученных 5 событий подтверждает корректность реализации движка:
`STARTED → TASK_CREATED → TASK_COMPLETED → COMPLETED → PROCESS_COMPLETED` (ожидаемый порядок §5.5 design.md), у каждого события присутствует новое поле `data.businessKey` (для запуска без задачи = `null`), у `PROCESS_COMPLETED` — `taskId`/`taskDefinitionKey` = `null`.

## Покрытие unit-тестами (зона разработчика)
- process-engine: `ProcessServiceTest` (16), `ProcessControllerTest` (11), `ListenerTest` node/task (по 4), `ProcessCompletionListenerTest` (3), `CloudEventTest`, `KafkaTaskEventPublisherTest` (5) и др. — все зелёные.
- process-model: `TaskEventServiceTest` (5), `TaskEventConsumerTest` (8), `TaskStateDtoTest` (+`sourceEventId`/отсутствие в DTO), существующие `TaskServiceTest`/`TaskDtoTest` — все зелёные.

## Известные ограничения
1. **`ProcessLifecycleEventsIT` (process-engine, зона тестировщика)** ожидает 4 события; станет 5. Обновление — задача тестировщика (tasks.md T-04, Q-ARCH-02 → DEC-006). Разработчик не трогал `*IT.java`.
2. **Источник businessKey — `getVariable("taskId")`** на `DelegateExecution`/`DelegateTask` (Camunda 7.24): API подтверждён на уровне `VariableScope` (оба интерфейса его наследуют). В интеграционном прогоне (запуск без задачи) поле `data.businessKey` присутствует и равно `null` — `getVariable("taskId")` вызовен без исключения. Сценарий с переданным `taskId` (businessKey = id задачи) покрыт unit-тестами сервиса и контрактом IT движка (зона тестировщика, AC-03/AC-04).
3. **`ddl-auto=update` + nullable `source_event_id`**: колонка добавляется как nullable (существующие строки не ломаются, ADR-004 §6.1). Жёсткого DB-уникального индекса `(task_id, sourceEventId)` нет — дедупликация на уровне приложения (транзакция) + один потребитель на партицию (ключ processInstanceId). **Риск зафиксирован в design.md §риски/ADR-004.**
4. `PROCESS_COMPLETED.subject` = `processInstanceId:null` (taskDefinitionKey = null на process-уровне) — ожидаемо (ADR-003).

## Соответствие критериям приёмки
- AC-03/AC-04: реализован запуск с `taskId` (businessKey+переменная) и событийная простановка состояния (consumer + `PROCESS_COMPLETED`) — unit-тесты движка/модели зелёные; end-to-end сценарий с @EmbeddedKafka — **зона тестировщика** (IT).
- AC-06 (часть): не-регресс существующих unit/IT-тестов подтверждён (эталон-провал только на плановом 4→5 хэндоффе); обратная совместимость `start` без тела сохраняется (`ProcessService.startProcess(key, null)` → прежний вызов).
- NFR-05: контракты задач и `start` не изменены; `sourceEventId` не выводится в DTO (`toDto()`).

## Очистка среды
Запуск Maven (unit/verify) не оставляет фоновых процессов/контейнеров/стоков. Временных файлов не создавалось. Embedded-Kafka-брокер в IT останавливается автоматически (`@EmbeddedKafka`).

## Открытые вопросы
Нет блокирующих. См. `questions-to-manager.md`.
