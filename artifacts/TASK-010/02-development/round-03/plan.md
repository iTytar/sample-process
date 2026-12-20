# План: TASK-010 — DEVELOPMENT round-03 (глобальная публикация node-level событий)

- Задача: **TASK-010** (шаг 02-development, round-03)
- Роль: developer
- Основание: `01-architecture/design.md` §3.7, `01-architecture/adr/ADR-013` (Accepted),
  `01-architecture/tasks.md` (T-13..T-15), `00-intake/decisions.md` (DEC-009/DEC-010/DEC-011/DEC-013).
- Статус: **DONE**; вердикт **READY_FOR_REVIEW**

## Закрываемые задачи

| Задача | Суть |
|---|---|
| **T-13** | `GlobalActivityNodeEventPublishingBpmnParseListener extends AbstractBpmnParseListener` (`@Component`): автопростановка node-level `ExecutionListener` `start`/`end` на все task-семантические activity-узлы; защита от дублирования. |
| **T-14** | Регистрация parse-listener в `ProcessEngineConfig.springProcessEngineConfiguration` через `setCustomPreBPMNParseListeners`. |
| **T-15** | Вычистка ручных node-listener'ов (`${taskEventPublishingListener}` start/end) из `sampleTask` в `sample-process.bpmn`; сохранение процесс-уровневого `processCompletionListener`. |

## Порядок

1. **T-13**: создать parse-listener в `config/` (DI через конструктор, `@Component`). Переопределить per-тип методы task-семантических узлов, делегирующие в общий helper `addNodeExecutionListeners(ActivityImpl)`; helper добавляет `addExecutionListener(EVENTNAME_START/END)`, предварительно проверяя `getExecutionListeners(eventName)` (не дублировать).
2. **T-14**: в `ProcessEngineConfig.springProcessEngineConfiguration(...)` добавить параметр-бин parse-listener и `cfg.setCustomPreBPMNParseListeners(List.of(...))`.
3. **T-15**: удалить ручные `camunda:executionListener` (start/end) из `sampleTask`; оставить process-уровневой `processCompletionListener` на `<process>`.
4. **Unit-тесты**: `GlobalActivityNodeEventPublishingBpmnParseListenerTest` (T-13), `ProcessEngineConfigTest` (T-14).
5. **Сборка**: `./mvnw -B -pl process-engine -am test` → BUILD SUCCESS (unit, движок).

## Затрагиваемые файлы

- `process-engine/src/main/java/net/tyt/process/engine/config/GlobalActivityNodeEventPublishingBpmnParseListener.java` — новый (T-13).
- `process-engine/src/main/java/net/tyt/process/engine/config/ProcessEngineConfig.java` — регистрация (T-14).
- `process-engine/src/main/resources/bpmn/sample-process.bpmn` — вычистка ручных node-listener'ов (T-15).
- `process-engine/src/test/java/net/tyt/process/engine/config/GlobalActivityNodeEventPublishingBpmnParseListenerTest.java` — новый (T-13).
- `process-engine/src/test/java/net/tyt/process/engine/config/ProcessEngineConfigTest.java` — новый (T-14).

## Ограничения

- Не трогаем `process-model`, `process-gateway`, `process-ui` (NFR-05), `pom.xml` (NFR-02).
- Интеграционные `*IT.java` и `src/test/resources/it/**` — зона тестировщика; здесь только unit.
